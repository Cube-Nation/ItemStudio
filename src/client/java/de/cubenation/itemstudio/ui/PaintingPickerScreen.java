package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Picker for paintings: shows the pictures, small ones first; title, artist, size and id are in the tooltip. */
public class PaintingPickerScreen extends PicturePickerScreen {
	/** Options of the painting registry. */
	public static final class PaintingList extends ArrayList<RegistrySearchList.Entry> implements Pictures {
		private final Map<String, PaintingVariant> variants = new HashMap<>();

		void add(RegistrySearchList.Entry entry, PaintingVariant variant) {
			add(entry);
			variants.put(entry.id(), variant);
		}

		@Override
		public Screen picker(Screen parent, String title, String selectedId, boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
			return new PaintingPickerScreen(parent, title, this, selectedId, allowCustomId, onPick);
		}

		private List<RegistrySearchList.Entry> bySize() {
			List<RegistrySearchList.Entry> sorted = new ArrayList<>(this);
			sorted.sort(Comparator.comparingInt((RegistrySearchList.Entry e) -> variants.get(e.id()).area())
				.thenComparing(e -> variants.get(e.id()).width()).thenComparing(RegistrySearchList.Entry::displayName));
			return sorted;
		}
	}

	private final Map<String, PaintingVariant> variants;

	public PaintingPickerScreen(Screen parent, String title, PaintingList entries, String selectedId, boolean allowCustomId,
								Consumer<RegistrySearchList.Entry> onPick) {
		super(parent, title, entries.bySize(), "paintings", "Title, artist, size…", false, selectedId, allowCustomId, onPick);
		this.variants = entries.variants;
	}

	/** As large as it fits with its real proportions. */
	@Override
	protected void drawPicture(GuiGraphicsExtractor graphics, RegistrySearchList.Entry entry, int x, int y, int size) {
		PaintingVariant painting = variants.get(entry.id());
		var sprite = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.PAINTINGS).getSprite(painting.assetId());
		int longest = Math.max(painting.width(), painting.height());
		int w = Math.max(1, size * painting.width() / longest);
		int h = Math.max(1, size * painting.height() / longest);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x + (size - w) / 2, y + (size - h) / 2, w, h);
	}

	@Override
	protected Component tooltip(RegistrySearchList.Entry entry) {
		return ComponentUtils.formatList(GameNames.tooltip(variants.get(entry.id()), Identifier.parse(entry.id())), Component.literal("\n"));
	}
}
