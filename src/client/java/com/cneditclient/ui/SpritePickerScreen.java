package com.cneditclient.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Visual, searchable & filterable Atlas Sprite picker grid for inserting <sprite:...> tags.
 */
public class SpritePickerScreen extends Screen {
	private static final int COL_BG_OUTER = 0xE60F172A;
	private static final int COL_BG_PANEL = 0xCC1E293B;
	private static final int COL_BG_TILE_HOVER = 0x883B82F6;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT_PRIMARY = 0xFFF8FAFC;
	private static final int COL_TEXT_MUTED = 0xFF94A3B8;

	private static final int TILE_SIZE = 24;
	private static final int TILE_GAP = 4;

	private enum Category {
		ITEMS("Items"),
		BLOCKS("Blocks"),
		GUI("GUI");

		final String label;
		Category(String label) {
			this.label = label;
		}
	}

	private record SpriteEntry(String tag, Component preview, String searchKey) {
	}

	private static final List<String> CURATED_GUI_SPRITES = List.of(
		"hud/heart/full", "hud/heart/half", "hud/heart/container", "hud/heart/withered_full",
		"hud/armor_full", "hud/armor_half", "hud/food_full", "hud/food_half", "hud/air",
		"icon/checkmark", "icon/cross", "icon/info", "icon/search", "icon/link",
		"icon/ping_5", "icon/ping_3", "icon/ping_1", "icon/unseen_notification",
		"container/beacon/confirm", "container/beacon/cancel", "container/anvil/error",
		"toast/advancement", "toast/recipe", "toast/system", "toast/tutorial",
		"widget/checkbox_selected", "widget/checkbox"
	);

	private final Screen parent;
	private final Consumer<String> onSelectTag;

	private Category activeCategory = Category.ITEMS;
	private String searchQuery = "";
	private double scrollY = 0;

	private List<SpriteEntry> filtered = List.of();
	private SpriteEntry hoveredEntry = null;

	private int panelX, panelY, panelW, panelH;
	private int gridX, gridY, gridW, gridH;
	private int cols = 1;

	public SpritePickerScreen(Screen parent, Consumer<String> onSelectTag) {
		super(Component.literal("Sprite Picker"));
		this.parent = parent;
		this.onSelectTag = onSelectTag;
	}

	@Override
	protected void init() {
		this.clearWidgets();

		int marginX = Math.max(20, Math.min(48, this.width / 10));
		int marginY = Math.max(16, Math.min(32, this.height / 12));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int innerX = panelX + 12;
		int innerW = panelW - 24;

		// Category filter tabs
		int tx = innerX;
		int ty = panelY + 34;
		for (Category cat : Category.values()) {
			int bw = 64;
			StyledButton btn = new StyledButton(tx, ty, bw, 18, Component.literal(cat.label), () -> {
				activeCategory = cat;
				scrollY = 0;
				rebuildEntries();
				this.init();
			}).setHighlighted(cat == activeCategory);
			this.addRenderableWidget(btn);
			tx += bw + 4;
		}

		// Search box next to tabs
		int searchX = tx + 6;
		int searchW = Math.max(100, panelX + panelW - 12 - searchX);
		EditBox searchBox = new EditBox(this.font, searchX, ty, searchW, 18, Component.literal("Search"));
		searchBox.setHint(Component.literal("Search sprites (e.g. diamond, sword, heart)..."));
		searchBox.setValue(searchQuery);
		searchBox.setResponder(q -> {
			searchQuery = q;
			scrollY = 0;
			rebuildEntries();
		});
		this.addRenderableWidget(searchBox);

		gridX = innerX;
		gridY = ty + 26;
		gridW = innerW;
		gridH = Math.max(60, panelH - 102);
		cols = Math.max(1, (gridW + TILE_GAP) / (TILE_SIZE + TILE_GAP));

		rebuildEntries();

		// Close button
		this.addRenderableWidget(
			new StyledButton(panelX + panelW - 82, panelY + panelH - 28, 70, 20, Component.translatable("ici.button.close"), this::onClose)
		);
	}

	private void rebuildEntries() {
		String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
		List<SpriteEntry> list = new ArrayList<>();

		if (activeCategory == Category.ITEMS) {
			Identifier itemsAtlas = Identifier.withDefaultNamespace("items");
			for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
				String path = "item/" + id.getPath();
				if (q.isEmpty() || id.getPath().toLowerCase(Locale.ROOT).contains(q)) {
					Identifier spriteId = Identifier.fromNamespaceAndPath(id.getNamespace(), path);
					String tag = "<sprite:" + path + ">";
					list.add(new SpriteEntry(tag, Component.object(new AtlasSprite(itemsAtlas, spriteId)), id.getPath()));
				}
			}
			list.sort(Comparator.comparing(SpriteEntry::searchKey));
		} else if (activeCategory == Category.BLOCKS) {
			Identifier blocksAtlas = AtlasSprite.DEFAULT_ATLAS;
			for (Identifier id : BuiltInRegistries.BLOCK.keySet()) {
				String path = "block/" + id.getPath();
				if (q.isEmpty() || id.getPath().toLowerCase(Locale.ROOT).contains(q)) {
					Identifier spriteId = Identifier.fromNamespaceAndPath(id.getNamespace(), path);
					String tag = "<sprite:" + path + ">";
					list.add(new SpriteEntry(tag, Component.object(new AtlasSprite(blocksAtlas, spriteId)), id.getPath()));
				}
			}
			list.sort(Comparator.comparing(SpriteEntry::searchKey));
		} else {
			Identifier guiAtlas = Identifier.withDefaultNamespace("gui");
			for (String path : CURATED_GUI_SPRITES) {
				if (q.isEmpty() || path.toLowerCase(Locale.ROOT).contains(q)) {
					Identifier spriteId = Identifier.withDefaultNamespace(path);
					String tag = "<sprite:minecraft:gui:" + path + ">";
					list.add(new SpriteEntry(tag, Component.object(new AtlasSprite(guiAtlas, spriteId)), path));
				}
			}
		}

		filtered = list;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);

		graphics.text(this.font, "Atlas Sprite Picker (" + filtered.size() + " sprites)", panelX + 12, panelY + 12, COL_TEXT_PRIMARY);
		drawPanel(graphics, gridX - 2, gridY - 2, gridW + 4, gridH + 4, COL_BG_PANEL, COL_BORDER);

		hoveredEntry = null;
		int totalRows = (filtered.size() + cols - 1) / cols;
		int cellStep = TILE_SIZE + TILE_GAP;
		int maxScroll = Math.max(0, totalRows * cellStep - gridH);
		scrollY = Math.max(0, Math.min(scrollY, maxScroll));

		graphics.enableScissor(gridX, gridY, gridX + gridW, gridY + gridH);
		int startRow = Math.max(0, (int) (scrollY / cellStep));
		int endRow = Math.min(totalRows - 1, (int) ((scrollY + gridH) / cellStep) + 1);

		for (int r = startRow; r <= endRow; r++) {
			int y = gridY + r * cellStep - (int) scrollY;
			for (int c = 0; c < cols; c++) {
				int idx = r * cols + c;
				if (idx >= filtered.size()) {
					break;
				}
				int x = gridX + c * cellStep;
				SpriteEntry entry = filtered.get(idx);
				boolean hovered = mouseX >= x && mouseX < x + TILE_SIZE && mouseY >= Math.max(y, gridY) && mouseY < Math.min(y + TILE_SIZE, gridY + gridH);
				if (hovered) {
					hoveredEntry = entry;
					graphics.fill(x, y, x + TILE_SIZE, y + TILE_SIZE, COL_BG_TILE_HOVER);
				} else {
					graphics.fill(x, y, x + TILE_SIZE, y + TILE_SIZE, 0x440F172A);
				}
				graphics.centeredText(this.font, entry.preview(), x + TILE_SIZE / 2, y + (TILE_SIZE - 8) / 2, COL_TEXT_PRIMARY);
			}
		}
		graphics.disableScissor();

		// Footer hover preview bar
		String footerInfo = hoveredEntry != null ? hoveredEntry.tag() + "  (Click to insert)" : "Hover a sprite to inspect, click to insert.";
		graphics.text(this.font, footerInfo, panelX + 12, panelY + panelH - 22, hoveredEntry != null ? 0xFF4ADE80 : COL_TEXT_MUTED);

		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 0 && hoveredEntry != null) {
			String tag = hoveredEntry.tag();
			this.onClose();
			onSelectTag.accept(tag);
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollYDelta) {
		if (mouseX >= gridX && mouseX <= gridX + gridW && mouseY >= gridY && mouseY <= gridY + gridH) {
			scrollY -= scrollYDelta * 28.0;
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollYDelta);
	}

	private static void drawPanel(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int bgColor, int borderColor) {
		graphics.fill(x, y, x + w, y + h, bgColor);
		graphics.fill(x, y, x + w, y + 1, borderColor);
		graphics.fill(x, y + h - 1, x + w, y + h, borderColor);
		graphics.fill(x, y, x + 1, y + h, borderColor);
		graphics.fill(x + w - 1, y, x + w, y + h, borderColor);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
