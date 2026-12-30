package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.SpawnEggs;
import de.cubenation.itemstudio.editor.ItemLimits;
import de.cubenation.itemstudio.editor.RegistrySearchList;
import de.cubenation.itemstudio.entity.EntityEdit;
import de.cubenation.itemstudio.entity.EntityFields;
import de.cubenation.itemstudio.entity.EntityProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/** Picker for the look of a mob (variant, color, profession): every option is shown on the mob itself. */
public final class MobPickerScreen extends PicturePickerScreen {
	/** Every entity type on its own picture, as large as it fits; what the game doesn't draw (marker, interaction …) shows its icon. */
	public static MobList allTypes(List<RegistrySearchList.Entry> entries) {
		MobList list = new MobList(entries, id -> {
			EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.tryParse(id)).orElse(null);
			var mc = Minecraft.getInstance();
			if (type == null || mc.level == null || type == EntityTypes.LIGHTNING_BOLT || type == EntityTypes.EVOKER_FANGS) return null;
			Entity entity = EntityProbe.of(type).preview(SpawnEggs.startData(type, mc.level.registryAccess()));
			return entity == null || mc.getEntityRenderDispatcher().getRenderer(entity) instanceof NoopRenderer ? null : show(entity, false);
		});
		list.ownSizes = new HashMap<>();
		return list;
	}

	/** Looks of a mob together with the mob as it would be with each of them. */
	public static final class MobList extends ArrayList<RegistrySearchList.Entry> implements Pictures {
		private final transient Function<String, Entity> create;
		private final transient Map<String, Entity> mobs = new HashMap<>();
		/** Room of the largest option, so a small salmon looks smaller than a large one; null = not known yet. */
		private transient EntityPreview.Bounds bounds;
		/** Set if every option is shown as large as it fits instead: the room each one takes. */
		private transient Map<String, EntityPreview.Bounds> ownSizes;

		private MobList(List<RegistrySearchList.Entry> entries, Function<String, Entity> create) {
			super(entries);
			this.create = create;
		}

		private Entity mob(String id) {
			// not computeIfAbsent: an option without a mob would be tried again every frame
			if (!mobs.containsKey(id)) mobs.put(id, create.apply(id));
			return mobs.get(id);
		}

		/** True if there is a mob to show for this option. */
		public boolean shows(String id) {
			return mob(id) != null;
		}

		private void measure() {
			for (RegistrySearchList.Entry entry : subList(0, Math.min(64, size()))) {
				if (!(mob(entry.id()) instanceof Entity mob)) continue;
				EntityPreview.Bounds own = EntityPreview.Bounds.of(mob);
				bounds = bounds == null ? own : bounds.and(own);
			}
		}

		/** The mob with this option, as large as it fits. */
		public EntityPreview.Model model(String id) {
			return (graphics, view, x0, y0, x1, y1) -> {
				Entity mob = mob(id);
				if (mob == null) return;
				EntityPreview.Bounds room;
				if (ownSizes != null) {
					room = ownSizes.computeIfAbsent(id, i -> EntityPreview.Bounds.of(mob));
				} else {
					if (bounds == null) measure();
					room = bounds == null ? EntityPreview.Bounds.of(mob) : bounds;
				}
				try {
					view.render(graphics, x0, y0, x1, y1, room.scale(x1 - x0, y1 - y0), mob, room.middle());
				} catch (RuntimeException e) {
					// a broken renderer must not take the screen down
					mobs.put(id, null);
				}
			};
		}

		@Override
		public Screen picker(Screen parent, String title, String selectedId, boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
			// the mob may have changed since the last time
			mobs.clear();
			bounds = null;
			if (ownSizes != null) ownSizes.clear();
			return new MobPickerScreen(parent, title, this, selectedId, allowCustomId, onPick);
		}
	}

	/**
	 * Values of a component that changes the look of a mob. The mob is the one the item releases, with everything else
	 * the item says about it. @return null if the component has nothing to do with the look of a mob
	 */
	public static MobList forComponent(List<RegistrySearchList.Entry> entries, DataComponentType<?> type, ItemStack stack, HolderLookup.Provider registries) {
		// paintings have their own pictures
		if (entries instanceof Pictures) return null;
		EntityType<?> mobType = ItemLimits.lookOf(type, stack);
		if (mobType == null) return null;
		var stored = stack.get(DataComponents.ENTITY_DATA);
		CompoundTag data = stored == null || EntityFields.impliedType(stack) != mobType ? new CompoundTag()
			: EntityFields.clean(BuiltInRegistries.ENTITY_TYPE.getKey(mobType).getPath(), stored.copyTagWithoutId());
		return new MobList(entries, id -> {
			if (!(EntityProbe.of(mobType).preview(data, stack) instanceof Entity mob)) return null;
			try {
				ComponentCodecHelper.decodeFromSnbt(type, "\"" + id + "\"", registries).result().ifPresent(value -> set(mob, type, value));
			} catch (RuntimeException e) {
				return null;
			}
			return show(mob, type == DataComponents.CAT_COLLAR || type == DataComponents.WOLF_COLLAR);
		});
	}

	/** Values of a field in the entity data. @param tag id of an option to its value, null = not set */
	public static MobList forField(List<RegistrySearchList.Entry> entries, EntityEdit edit, String key, Function<String, Tag> tag) {
		return new MobList(entries, id -> {
			EntityEdit copy = edit.with(edit.data().copy());
			Tag value = tag.apply(id);
			if (value == null) copy.remove(key);
			else copy.put(key, value);
			return copy.preview() instanceof Entity mob ? show(mob, key.equals("CollarColor")) : null;
		});
	}

	@SuppressWarnings("unchecked")
	private static <T> void set(Entity mob, DataComponentType<T> type, Object value) {
		mob.setComponent(type, (T) value);
	}

	/** @param tame only tamed animals wear their collar */
	private static Entity show(Entity mob, boolean tame) {
		if (tame && mob instanceof TamableAnimal pet) pet.setTame(true, false);
		mob.setCustomName(null);
		return mob;
	}

	private final MobList mobs;
	private final EntityPreview view = new EntityPreview();

	private MobPickerScreen(Screen parent, String title, MobList entries, String selectedId, boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
		super(parent, title, entries, entries.ownSizes != null ? "entities" : "options", "Search…", true, selectedId, allowCustomId, onPick);
		this.mobs = entries;
	}

	@Override
	protected void drawPicture(GuiGraphicsExtractor graphics, RegistrySearchList.Entry entry, int x, int y, int size) {
		if (!entry.icon().isEmpty() && !mobs.shows(entry.id())) {
			float scale = size / 32f;
			graphics.pose().pushMatrix();
			graphics.pose().translate(x + size / 4f, y + size / 4f);
			graphics.pose().scale(scale, scale);
			graphics.fakeItem(entry.icon(), 0, 0);
			graphics.pose().popMatrix();
			return;
		}
		mobs.model(entry.id()).draw(graphics, view, x, y, x + size, y + size);
	}

	@Override
	protected EntityPreview turned() {
		return view;
	}

	@Override
	protected Component tooltip(RegistrySearchList.Entry entry) {
		Component name = Component.literal(entry.displayName());
		// the options of plain lists are only numbered
		return entry.id().indexOf(':') < 0 ? name : Component.literal(entry.displayName() + "\n").append(Component.literal(entry.id()).withColor(0x94A3B8));
	}
}
