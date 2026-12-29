package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/** Picker for paintings: shows the pictures, small ones first; title, artist, size and id are in the tooltip. */
public class PaintingPickerScreen extends PopupScreen {
	/** Options of the painting registry; {@link PickerScreen#open} shows them in this screen. */
	public static final class PaintingList extends ArrayList<RegistrySearchList.Entry> {
		private final Map<String, PaintingVariant> variants = new HashMap<>();

		void add(RegistrySearchList.Entry entry, PaintingVariant variant) {
			add(entry);
			variants.put(entry.id(), variant);
		}
	}

	private static final int GAP = 4;

	private final PaintingList entries;
	private final List<RegistrySearchList.Entry> sorted;
	private final String selectedId;
	private final boolean allowCustomId;
	private final Consumer<RegistrySearchList.Entry> onPick;

	private String query = "";
	private EditBox search;
	private List<RegistrySearchList.Entry> found = List.of();
	private final List<AbstractWidget> gridWidgets = new ArrayList<>();
	private ScrollPane pane;
	private int scroll;
	/** Scrolls to the chosen painting when the screen opens. */
	private boolean showSelected = true;

	public PaintingPickerScreen(Screen parent, String title, PaintingList entries, String selectedId, boolean allowCustomId,
								Consumer<RegistrySearchList.Entry> onPick) {
		super(parent, Component.literal(title));
		this.entries = entries;
		this.selectedId = selectedId == null ? "" : selectedId;
		this.allowCustomId = allowCustomId;
		this.onPick = onPick;
		sorted = new ArrayList<>(entries);
		sorted.sort(Comparator.comparingInt((RegistrySearchList.Entry e) -> entries.variants.get(e.id()).area())
			.thenComparing(e -> entries.variants.get(e.id()).width()).thenComparing(RegistrySearchList.Entry::displayName));
	}

	@Override
	protected void init() {
		this.clearWidgets();
		gridWidgets.clear();
		layoutPanel(Math.min(480, this.width - 24), Math.min(340, this.height - 20));
		titleOffset = 11;
		this.addRenderableWidget(new StyledButton(px + pw - 66, py + 6, 58, 18, Component.literal("Cancel"), this::onClose));

		int idW = allowCustomId ? 82 : 0;
		search = new EditBox(this.font, px + 8, py + 28, pw - 16 - (idW > 0 ? idW + 4 : 0), 18, Component.literal("Search"));
		search.setMaxLength(256);
		search.setHint(Component.literal("Title, artist, size…"));
		search.setValue(query);
		search.setResponder(q -> {
			query = q;
			scroll = 0;
			buildGrid();
		});
		this.addRenderableWidget(search);
		this.setInitialFocus(search);
		if (allowCustomId) {
			this.addRenderableWidget(new StyledButton(px + pw - 8 - idW, py + 28, idW, 18, Component.literal("Use typed ID"), () -> {
				String typed = query.trim();
				Identifier id = typed.isEmpty() ? null : Identifier.tryParse(typed.contains(":") ? typed : "minecraft:" + typed);
				if (id != null) pick(RegistrySearchList.Entry.of(id.toString(), id.toString()));
			}, COL_GREEN).withTooltipText("Use exactly what you typed as namespace:path (e.g. for datapack content)"));
		}
		buildGrid();
	}

	/** The pictures only, so the search box keeps its focus while typing. */
	private void buildGrid() {
		gridWidgets.forEach(this::removeWidget);
		gridWidgets.clear();
		String[] words = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
		found = sorted.stream().filter(e -> {
			for (String word : words) if (!e.searchBlob().contains(word)) return false;
			return true;
		}).toList();

		int x = px + 8, y = py + 51, w = pw - 16, h = ph - 51 - 8;
		int tile = this.width >= 600 ? 72 : 54;
		int cols = Math.max(1, (w - 12 + GAP) / (tile + GAP));
		int left = x + 4 + (w - 12 - (cols * (tile + GAP) - GAP)) / 2;
		if (showSelected) {
			showSelected = false;
			for (int i = 0; i < found.size(); i++) {
				if (found.get(i).id().equals(selectedId)) scroll = Math.max(0, i / cols * (tile + GAP) - (h - tile) / 2);
			}
		}
		pane = new ScrollPane(x, y, w, h);
		Consumer<AbstractWidget> add = pane.adder(widget -> {
			gridWidgets.add(widget);
			this.addRenderableWidget(widget);
		});
		for (int i = 0; i < found.size(); i++) {
			add.accept(new Tile(found.get(i), left + i % cols * (tile + GAP), y + 4 + i / cols * (tile + GAP) - scroll, tile));
		}
		int rows = (found.size() + cols - 1) / cols;
		int clamped = pane.finish(y + 4 + rows * (tile + GAP) - GAP - 4 - scroll, scroll, this::scrollTo);
		if (clamped != scroll) scrollTo(clamped);
	}

	private void scrollTo(int next) {
		scroll = next;
		buildGrid();
	}

	private void pick(RegistrySearchList.Entry entry) {
		onPick.accept(entry);
		onClose();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (pane != null && pane.contains(mouseX, mouseY)) {
			int next = pane.scrollBy(scroll, scrollY);
			if (next != scroll) scrollTo(next);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isConfirmation() && this.getFocused() == search && found.size() == 1) {
			pick(found.getFirst());
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	protected void renderPanel(GuiGraphicsExtractor graphics) {
		graphics.text(this.font, found.size() + " paintings", px + 8 + this.font.width(this.title) + 8, py + titleOffset, COL_MUTED);
		StudioScreen.drawPanel(graphics, px + 8, py + 51, pw - 16, ph - 51 - 8, COL_BG_PANE);
		if (found.isEmpty()) {
			graphics.centeredText(this.font, "No painting found", px + pw / 2, py + 51 + (ph - 59) / 2 - 4, COL_MUTED);
		}
		pane.renderScrollbar(graphics, scroll);
	}

	/** One painting, as large as it fits with its real proportions. */
	private final class Tile extends AbstractWidget {
		private final RegistrySearchList.Entry entry;
		private final PaintingVariant painting;
		private final TextureAtlasSprite sprite;

		Tile(RegistrySearchList.Entry entry, int x, int y, int size) {
			super(x, y, size, size, Component.literal(entry.displayName()));
			this.entry = entry;
			this.painting = entries.variants.get(entry.id());
			this.sprite = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.PAINTINGS).getSprite(painting.assetId());
			setTooltip(Tooltip.create(ComponentUtils.formatList(GameNames.tooltip(painting, Identifier.parse(entry.id())), Component.literal("\n"))));
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			pick(entry);
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			if (!event.isSelection()) return false;
			pick(entry);
			return true;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			boolean selected = entry.id().equals(selectedId);
			boolean hovered = isHoveredOrFocused();
			graphics.fill(getX(), getY(), getX() + width, getY() + height, hovered ? 0x883B82F6 : selected ? 0x552563EB : 0x440F172A);
			if (hovered || selected) graphics.outline(getX(), getY(), width, height, selected ? COL_ACCENT : COL_HEADING);
			int box = width - 8;
			int longest = Math.max(painting.width(), painting.height());
			int w = Math.max(1, box * painting.width() / longest);
			int h = Math.max(1, box * painting.height() / longest);
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, getX() + (width - w) / 2, getY() + (height - h) / 2, w, h);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			defaultButtonNarrationText(output);
		}
	}
}
