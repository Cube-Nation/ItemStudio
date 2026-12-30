package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.entity.EntityFields;
import de.cubenation.itemstudio.entity.EntityProbe;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.EntityDataStudioScreen;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.ItemListStudioScreen;
import de.cubenation.itemstudio.ui.PickerScreen;
import de.cubenation.itemstudio.ui.StyledButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.Bees;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity.Occupant;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;

/** {@code bees}: a table with one row per bee; the bee itself is edited in Entity Studio. */
final class BeesModule implements ComponentEditorModule {
	/** Times the game uses for a bee that flies in (BeehiveBlockEntity.Occupant.of). */
	private static final int MIN_TICKS = 600, MIN_TICKS_NECTAR = 2400;
	/** What the hive takes off a bee before it comes out (BeehiveBlockEntity.IGNORED_BEE_TAGS). */
	private static final Set<String> IGNORED = Set.of("Air", "drop_chances", "equipment", "Brain", "CanPickUpLoot", "DeathTime", "fall_distance", "FallFlying",
		"Fire", "HurtTime", "LeftHanded", "Motion", "NoGravity", "OnGround", "PortalCooldown", "Pos", "Rotation", "sleeping_pos", "CannotEnterHiveTicks",
		"TicksSincePollination", "CropsGrownSincePollination", "hive_pos", "Passengers", "leash", "UUID");

	@Override
	public boolean supports(DataComponentType<?> type, Object currentValue) {
		return type == DataComponents.BEES;
	}

	@Override
	public void build(EditorContext ctx, int x, int y, int width, int height) {
		// changed in place while typing a number, so that every button sees the current values
		List<Occupant> bees = new ArrayList<>(ctx.currentValue() instanceof Bees b ? b.bees() : List.of());
		Runnable commit = () -> ctx.commitAndRebuild(new Bees(List.copyOf(bees)));
		FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);

		String[] adds = {"+ Bee", "+ With nectar", "+ Spawn egg…"};
		int text = 0;
		for (String s : adds) text += ctx.font().width(s);
		int pad = (width - 8 - text) / 3;
		int beeW = ctx.font().width(adds[0]) + pad, nectarBeeW = ctx.font().width(adds[1]) + pad, eggX = x + beeW + nectarBeeW + 8;
		ctx.addWidget().accept(new StyledButton(x, y, beeW, 18, Component.literal(adds[0]), () -> {
			bees.add(Occupant.create(0));
			commit.run();
		}, 0xFF4ADE80).withTooltipText("Adds a bee that may come out after 30 seconds"));
		ctx.addWidget().accept(new StyledButton(x + beeW + 4, y, nectarBeeW, 18, Component.literal(adds[1]), () -> {
			bees.add(new Occupant(TypedEntityData.of(EntityTypes.BEE, nectar(new CompoundTag(), true)), 0, MIN_TICKS_NECTAR));
			commit.run();
		}, 0xFF4ADE80).withTooltipText("Adds a bee that may come out after 2 minutes and then fills the hive with honey by one level"));
		ctx.addWidget().accept(new StyledButton(eggX, y, x + width - eggX, 18, Component.literal(adds[2]), () -> {
			Minecraft mc = Minecraft.getInstance();
			mc.gui.setScreen(new ItemListStudioScreen(mc.gui.screen(), ItemListStudioScreen.Mode.SPAWN_EGGS, List.of(), eggs -> {
				List<Occupant> added = eggs.stream().map(s -> fromEgg(s, ctx.registries())).filter(Objects::nonNull).toList();
				if (added.isEmpty()) return;
				bees.addAll(added);
				commit.run();
			}).accepting(s -> fromEgg(s, ctx.registries()) != null, "Only spawn eggs of mobs that come out of a hive again (normally just bees)."));
		}, 0xFF38BDF8).withTooltipText("Takes over bees from spawn eggs with their name and entity data; several at once are possible"));
		form.gap(22);

		// data packs can let other mobs live in hives; the game never lets anything else out again
		List<RegistrySearchList.Entry> others = EntityDataStudioScreen.entityTypeEntries(t -> t != EntityTypes.BEE && comesOut(t));
		if (!others.isEmpty()) {
			form.button("+ Other entity…", "Entity types the server allows in hives (tag #beehive_inhabitors)", 0xFF4ADE80, () ->
				PickerScreen.open("Entity type", "Search…", others, null, false, e -> {
					bees.add(new Occupant(TypedEntityData.of(BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(e.id())), new CompoundTag()), 0, MIN_TICKS));
					commit.run();
				}));
		}
		if (bees.isEmpty()) {
			form.note("No bees inside");
			return;
		}

		int tickW = Math.clamp(width / 6, 36, 60), nectarW = 40, delW = 18, gap = 3;
		int delX = x + width - delW, minX = delX - gap - tickW, ticksX = minX - gap - tickW, nectarX = ticksX - gap - nectarW;
		int headY = form.y();
		label(ctx, x, headY, nectarX - gap - x, "Inside");
		label(ctx, nectarX, headY, nectarW, "Nectar");
		label(ctx, ticksX, headY, tickW, "Ticks");
		label(ctx, minX, headY, tickW + gap + delW, "Min ticks");
		form.gap(12);
		boolean stuck = false;
		for (int i = 0; i < bees.size(); i++) {
			int idx = i, cy = form.y();
			Occupant bee = bees.get(i);
			EntityType<?> type = bee.entityData().type();
			boolean out = comesOut(type);
			stuck |= !out;
			String name = name(ctx, bee);
			ctx.addWidget().accept(new StyledButton(x, cy, nectarX - gap - x, 18, Component.literal((out ? "✦ " : "⚠ ") + name), () -> edit(ctx, bees, idx, commit), out ? 0xFFA78BFA : 0xFFFBBF24)
				.withTooltipText(name + "\nOpens Entity Studio: name, age, health and more" + (out ? "" : "\n⚠ Never comes out of the hive: the server does not allow this type in #beehive_inhabitors")));
			boolean hasNectar = bee.entityData().copyTagWithoutId().getBooleanOr("HasNectar", false);
			ctx.addWidget().accept(new StyledButton(nectarX, cy, nectarW, 18, FormBuilder.onOff(hasNectar), () -> {
				Occupant b = bees.get(idx);
				int usual = hasNectar ? MIN_TICKS_NECTAR : MIN_TICKS;
				// the time follows as in the game, unless it was set by hand
				int min = b.minTicksInHive() != usual ? b.minTicksInHive() : hasNectar ? MIN_TICKS : MIN_TICKS_NECTAR;
				bees.set(idx, new Occupant(TypedEntityData.of(b.entityData().type(), nectar(b.entityData().copyTagWithoutId(), !hasNectar)), b.ticksInHive(), min));
				commit.run();
			}, 0xFF4ADE80).setHighlighted(hasNectar).withTooltipText("HasNectar: the honey level rises by one when the bee comes out"));
			ticks(ctx, ticksX, cy, tickW, "ticks_in_hive: how long the bee has already been inside (20 ticks = 1 second)", bee.ticksInHive(), v -> {
				Occupant b = bees.get(idx);
				bees.set(idx, new Occupant(b.entityData(), v, b.minTicksInHive()));
				ctx.onValueChanged().accept(new Bees(List.copyOf(bees)));
			});
			ticks(ctx, minX, cy, tickW, "min_ticks_in_hive: the bee stays inside at least this long (20 ticks = 1 second).\nIn the game 600, with nectar 2400. At night and in the rain it stays longer.", bee.minTicksInHive(), v -> {
				Occupant b = bees.get(idx);
				bees.set(idx, new Occupant(b.entityData(), b.ticksInHive(), v));
				ctx.onValueChanged().accept(new Bees(List.copyOf(bees)));
			});
			ctx.addWidget().accept(new StyledButton(delX, cy, delW, 18, Component.literal("×"), () -> {
				bees.remove(idx);
				commit.run();
			}, 0xFFF87171).withTooltipText("Remove"));
			form.gap(21);
		}
		if (stuck) form.warning("Only types in the tag #beehive_inhabitors come out (normally just bees). Others stay inside and take up a place.");
		if (bees.size() > 3) form.note("More than 3 work: all of them come out, but no other bee flies in until fewer than 3 are left.");
	}

	private static void edit(EditorContext ctx, List<Occupant> bees, int idx, Runnable commit) {
		Occupant bee = bees.get(idx);
		EntityType<?> type = bee.entityData().type();
		Set<String> keys = EntityFields.applicable(EntityProbe.of(type)).stream().map(f -> f.key()).filter(k -> !IGNORED.contains(k)).collect(Collectors.toSet());
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(new EntityDataStudioScreen(mc.gui.screen(), ctx.registries(), type, bee.entityData().copyTagWithoutId(), data -> {
			Occupant b = bees.get(idx);
			bees.set(idx, new Occupant(TypedEntityData.of(type, data), b.ticksInHive(), b.minTicksInHive()));
			commit.run();
		}).onlyKeys(keys, "The hive drops equipment, gravity, fire and a few other values, so they are not offered here."));
	}

	/** The mob of a spawn egg as it would spawn; null if the item is no spawn egg or its mob would never come out. */
	static Occupant fromEgg(ItemStack egg, HolderLookup.Provider registries) {
		if (!(egg.getItem() instanceof SpawnEggItem)) return null;
		EntityType<?> type = SpawnEggItem.getType(egg);
		if (type == null || !comesOut(type)) return null;
		var stored = egg.get(DataComponents.ENTITY_DATA);
		CompoundTag data = stored == null ? new CompoundTag() : stored.copyTagWithoutId();
		IGNORED.forEach(data::remove);
		// the egg's own name also names the mob, unless its data has one
		Component name = egg.get(DataComponents.CUSTOM_NAME);
		if (name != null && !data.contains("CustomName")) {
			data.store("CustomName", ComponentSerialization.CODEC, registries.createSerializationContext(NbtOps.INSTANCE), name);
		}
		return new Occupant(TypedEntityData.of(type, data), 0, data.getBooleanOr("HasNectar", false) ? MIN_TICKS_NECTAR : MIN_TICKS);
	}

	private static boolean comesOut(EntityType<?> type) {
		return BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(type).is(EntityTypeTags.BEEHIVE_INHABITORS);
	}

	private static CompoundTag nectar(CompoundTag tag, boolean on) {
		if (on) tag.putBoolean("HasNectar", true);
		else tag.remove("HasNectar");
		return tag;
	}

	private static String name(EditorContext ctx, Occupant bee) {
		CompoundTag tag = bee.entityData().copyTagWithoutId();
		String type = Choices.name(ctx.registries(), Registries.ENTITY_TYPE, BuiltInRegistries.ENTITY_TYPE.getKey(bee.entityData().type()).toString());
		String name = tag.read("CustomName", ComponentSerialization.CODEC, ctx.registries().createSerializationContext(NbtOps.INSTANCE)).map(Component::getString).orElse(type);
		return tag.getIntOr("Age", 0) < 0 ? name + " (baby)" : name;
	}

	private static void label(EditorContext ctx, int x, int y, int w, String text) {
		ctx.addWidget().accept(FormBuilder.columnLabel(x, y, w, text));
	}

	private static void ticks(EditorContext ctx, int x, int y, int w, String tooltip, int value, IntConsumer onChange) {
		EditBox box = new EditBox(ctx.font(), x, y, w, 18, Component.literal(tooltip));
		box.setMaxLength(10);
		box.setValue(Integer.toString(value));
		box.setTooltip(Tooltip.create(Component.literal(tooltip)));
		box.setResponder(t -> {
			try {
				int v = Integer.parseInt(t.trim());
				if (v < 0) throw new NumberFormatException();
				box.setTextColor(0xFFE0E0E0);
				onChange.accept(v);
			} catch (NumberFormatException e) {
				box.setTextColor(0xFFF87171);
			}
		});
		ctx.addWidget().accept(box);
	}
}
