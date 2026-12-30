package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.trim.ArmorTrim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/** Picker for trim patterns and materials: every option is shown on the worn piece of armor. */
public class TrimPickerScreen extends PicturePickerScreen {
	/** Trim patterns or materials together with the item as it would be with each of them. */
	public static final class TrimList extends ArrayList<RegistrySearchList.Entry> implements Pictures {
		private final ResourceKey<? extends Registry<?>> registry;
		private final Function<String, ItemStack> preview;

		/** @param preview id of an option to the trimmed armor */
		public TrimList(List<RegistrySearchList.Entry> entries, ResourceKey<? extends Registry<?>> registry, Function<String, ItemStack> preview) {
			super(entries);
			this.registry = registry;
			this.preview = preview;
		}

		/** The armor with this option. */
		public ItemStack stack(String id) {
			return preview.apply(id);
		}

		/** Shown on an iron chestplate, for lists that are not about one piece of armor. */
		static TrimList sample(List<RegistrySearchList.Entry> entries, HolderLookup.Provider registries, boolean patterns) {
			var materials = registries.lookupOrThrow(Registries.TRIM_MATERIAL);
			var shapes = registries.lookupOrThrow(Registries.TRIM_PATTERN);
			return new TrimList(entries, patterns ? Registries.TRIM_PATTERN : Registries.TRIM_MATERIAL, id -> {
				Identifier chosen = Identifier.parse(id);
				var material = materials.get(ResourceKey.create(Registries.TRIM_MATERIAL, patterns ? Identifier.withDefaultNamespace("gold") : chosen));
				// the pattern that covers most of the armor
				var shape = shapes.get(ResourceKey.create(Registries.TRIM_PATTERN, patterns ? chosen : Identifier.withDefaultNamespace("silence")));
				ItemStack stack = new ItemStack(Items.IRON_CHESTPLATE);
				if (material.isPresent() && shape.isPresent()) stack.set(DataComponents.TRIM, new ArmorTrim(material.get(), shape.get()));
				return stack;
			});
		}

		@Override
		public Screen picker(Screen parent, String title, String selectedId, boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
			return new TrimPickerScreen(parent, title, this, selectedId, allowCustomId, onPick);
		}
	}

	private final ResourceKey<? extends Registry<?>> registry;
	private final Function<String, ItemStack> preview;
	private final Map<String, WornArmor> armor = new HashMap<>();
	private final EntityPreview view = new EntityPreview();

	public TrimPickerScreen(Screen parent, String title, TrimList entries, String selectedId, boolean allowCustomId,
							Consumer<RegistrySearchList.Entry> onPick) {
		super(parent, title, entries, entries.registry.equals(Registries.TRIM_PATTERN) ? "patterns" : "materials", "Search…", true, selectedId, allowCustomId, onPick);
		this.registry = entries.registry;
		this.preview = entries.preview;
	}

	@Override
	protected void drawPicture(GuiGraphicsExtractor graphics, RegistrySearchList.Entry entry, int x, int y, int size) {
		if (!armor.containsKey(entry.id())) armor.put(entry.id(), WornArmor.of(preview.apply(entry.id())));
		WornArmor worn = armor.get(entry.id());
		if (worn != null) worn.draw(graphics, view, x, y, x + size, y + size);
	}

	@Override
	protected EntityPreview turned() {
		return view;
	}

	@Override
	protected Component tooltip(RegistrySearchList.Entry entry) {
		// the tiles have a short form of the name
		String full = GameNames.entry(registry.identifier(), Identifier.parse(entry.id()));
		return Component.literal((full.isEmpty() ? entry.displayName() : full) + "\n").append(Component.literal(entry.id()).withColor(COL_ID));
	}

	private static final int COL_ID = 0x94A3B8;
}
