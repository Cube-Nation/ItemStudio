package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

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
		private final String noun;
		private final Function<String, ItemStack> preview;

		/** @param preview id of an option to the trimmed armor */
		public TrimList(List<RegistrySearchList.Entry> entries, String noun, Function<String, ItemStack> preview) {
			super(entries);
			this.noun = noun;
			this.preview = preview;
		}

		@Override
		public Screen picker(Screen parent, String title, String selectedId, boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
			return new TrimPickerScreen(parent, title, this, selectedId, allowCustomId, onPick);
		}
	}

	private final Function<String, ItemStack> preview;
	private final Map<String, WornArmor> armor = new HashMap<>();
	private final EntityPreview view = new EntityPreview();

	public TrimPickerScreen(Screen parent, String title, TrimList entries, String selectedId, boolean allowCustomId,
							Consumer<RegistrySearchList.Entry> onPick) {
		super(parent, title, entries, entries.noun, "Search…", true, selectedId, allowCustomId, onPick);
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
		return Component.literal(entry.displayName() + "\n").append(Component.literal(entry.id()).withColor(COL_ID));
	}

	private static final int COL_ID = 0x94A3B8;
}
