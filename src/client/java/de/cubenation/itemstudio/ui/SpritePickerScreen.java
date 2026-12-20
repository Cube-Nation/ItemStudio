package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.mixin.TextureAtlasAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Visual, searchable & filterable Atlas Sprite picker grid reading real loaded sprites
 * directly from Minecraft's AtlasManager (all atlases, zero missing textures).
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

	private static final List<String> PREFERRED_ORDER = List.of(
		"minecraft:items",
		"minecraft:blocks",
		"minecraft:gui",
		"minecraft:particles",
		"minecraft:map_decorations",
		"minecraft:paintings",
		"minecraft:banner_patterns",
		"minecraft:shield_patterns",
		"minecraft:chest",
		"minecraft:shulker_boxes",
		"minecraft:decorated_pot",
		"minecraft:celestials"
	);

	private record AtlasCategory(Identifier atlasId, String label, List<SpriteEntry> sprites) {
	}

	private record SpriteEntry(String tag, Component preview, String searchKey) {
	}

	private static int savedCategoryIdx = 0;
	private static String savedSearchQuery = "";
	private static double savedScrollY = 0;

	private final Screen parent;
	private final Consumer<String> onSelectTag;

	private final List<AtlasCategory> categories = new ArrayList<>();
	private int activeCategoryIdx = savedCategoryIdx;
	private String searchQuery = savedSearchQuery;
	private double scrollY = savedScrollY;
	private String toastMessage = null;
	private long toastUntilMs = 0;

	private List<SpriteEntry> filtered = List.of();
	private SpriteEntry hoveredEntry = null;

	private int panelX, panelY, panelW, panelH;
	private int gridX, gridY, gridW, gridH;
	private int cols = 1;

	public SpritePickerScreen(Screen parent, Consumer<String> onSelectTag) {
		super(Component.literal("Sprite Picker"));
		this.parent = parent;
		this.onSelectTag = onSelectTag;
		loadRealAtlases();
	}

	private void loadRealAtlases() {
		categories.clear();
		Minecraft mc = Minecraft.getInstance();
		if (mc.getAtlasManager() == null) {
			return;
		}

		Map<String, AtlasCategory> byId = new LinkedHashMap<>();
		mc.getAtlasManager().forEach((atlasId, atlas) -> {
			List<SpriteEntry> entries = collectSprites(atlasId, atlas);
			if (!entries.isEmpty()) {
				byId.put(atlasId.toString(), new AtlasCategory(atlasId, formatAtlasLabel(atlasId), entries));
			}
		});

		// Sort preferred atlases first, then any additional/modded atlases alphabetically
		for (String pref : PREFERRED_ORDER) {
			AtlasCategory cat = byId.remove(pref);
			if (cat != null) {
				categories.add(cat);
			}
		}
		List<AtlasCategory> remaining = new ArrayList<>(byId.values());
		remaining.sort(Comparator.comparing(AtlasCategory::label));
		categories.addAll(remaining);

		// Add an "All" category at the end so users can also search across all atlases at once
		List<SpriteEntry> allSprites = new ArrayList<>();
		for (AtlasCategory c : categories) {
			allSprites.addAll(c.sprites());
		}
		if (!allSprites.isEmpty()) {
			categories.add(new AtlasCategory(null, "All", allSprites));
		}
	}

	private static List<SpriteEntry> collectSprites(Identifier atlasId, TextureAtlas atlas) {
		Map<Identifier, ?> map = ((TextureAtlasAccessor) atlas).itemstudio$getTexturesByName();
		if (map == null || map.isEmpty()) {
			return List.of();
		}
		List<SpriteEntry> list = new ArrayList<>(map.size());
		for (Identifier spriteId : map.keySet()) {
			if (spriteId == null || "missingno".equals(spriteId.getPath())) {
				continue;
			}
			String tag = buildSpriteTag(atlasId, spriteId);
			Component preview = Component.object(new AtlasSprite(atlasId, spriteId));
			list.add(new SpriteEntry(tag, preview, spriteId.getPath() + " " + atlasId.getPath()));
		}
		list.sort(Comparator.comparing(SpriteEntry::searchKey));
		return list;
	}

	private static String buildSpriteTag(Identifier atlasId, Identifier spriteId) {
		String spriteStr = "minecraft".equals(spriteId.getNamespace()) ? spriteId.getPath() : spriteId.toString();
		if (atlasId.equals(Identifier.withDefaultNamespace("items")) && spriteId.getPath().startsWith("item/")) {
			return "<sprite:" + spriteStr + ">";
		}
		if (atlasId.equals(AtlasSprite.DEFAULT_ATLAS) && !spriteId.getPath().startsWith("item/")) {
			return "<sprite:" + spriteStr + ">";
		}
		return "<sprite:" + atlasId + ":" + spriteStr + ">";
	}

	private static String formatAtlasLabel(Identifier atlasId) {
		return switch (atlasId.getPath()) {
			case "items" -> "Items";
			case "blocks" -> "Blocks";
			case "gui" -> "GUI";
			case "particles" -> "Particles";
			case "map_decorations" -> "Map Icons";
			case "paintings" -> "Paintings";
			case "banner_patterns" -> "Banners";
			case "shield_patterns" -> "Shields";
			case "chest" -> "Chests";
			case "shulker_boxes" -> "Shulkers";
			case "decorated_pot" -> "Pots";
			case "celestials" -> "Sky";
			default -> {
				String p = atlasId.getPath().replace('_', ' ');
				yield p.isEmpty() ? atlasId.toString() : Character.toUpperCase(p.charAt(0)) + p.substring(1);
			}
		};
	}

	@Override
	protected void init() {
		this.clearWidgets();

		int marginX = Math.max(18, Math.min(44, this.width / 10));
		int marginY = Math.max(14, Math.min(28, this.height / 14));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int innerX = panelX + 12;
		int innerW = panelW - 24;

		// Search box in header right
		int searchW = Math.min(240, Math.max(130, innerW / 2));
		EditBox searchBox = new EditBox(this.font, panelX + panelW - 12 - searchW, panelY + 8, searchW, 18, Component.literal("Search"));
		searchBox.setHint(Component.literal("Search sprites (diamond, heart, creeper)..."));
		searchBox.setValue(searchQuery);
		searchBox.setResponder(q -> {
			searchQuery = q;
			scrollY = 0;
			rebuildFiltered();
		});
		this.addRenderableWidget(searchBox);

		// Multi-row wrapping Atlas category tabs
		int tx = innerX;
		int ty = panelY + 32;
		for (int i = 0; i < categories.size(); i++) {
			final int idx = i;
			AtlasCategory cat = categories.get(i);
			int bw = Math.max(36, this.font.width(cat.label()) + 12);
			if (tx + bw > innerX + innerW) {
				tx = innerX;
				ty += 20;
			}
			this.addRenderableWidget(
				new StyledButton(tx, ty, bw, 17, Component.literal(cat.label()), () -> {
					activeCategoryIdx = idx;
					scrollY = 0;
					rebuildFiltered();
					this.init();
				}).setHighlighted(i == activeCategoryIdx)
			);
			tx += bw + 4;
		}

		gridX = innerX;
		gridY = ty + 24;
		gridW = innerW;
		gridH = Math.max(60, (panelY + panelH - 36) - gridY);
		cols = Math.max(1, (gridW + TILE_GAP) / (TILE_SIZE + TILE_GAP));

		rebuildFiltered();

		this.addRenderableWidget(
			new StyledButton(panelX + panelW - 82, panelY + panelH - 28, 70, 20, Component.translatable("ici.button.close"), this::onClose)
		);
	}

	private void rebuildFiltered() {
		if (categories.isEmpty()) {
			filtered = List.of();
			return;
		}
		activeCategoryIdx = Math.max(0, Math.min(activeCategoryIdx, categories.size() - 1));
		List<SpriteEntry> source = categories.get(activeCategoryIdx).sprites();
		String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
		if (q.isEmpty()) {
			filtered = source;
			return;
		}
		List<SpriteEntry> out = new ArrayList<>();
		for (SpriteEntry e : source) {
			if (e.searchKey().toLowerCase(Locale.ROOT).contains(q) || e.tag().toLowerCase(Locale.ROOT).contains(q)) {
				out.add(e);
			}
		}
		filtered = out;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);

		String catName = categories.isEmpty() ? "" : categories.get(activeCategoryIdx).label() + " · ";
		graphics.text(this.font, "Atlas Sprite Picker — " + catName + filtered.size() + " sprites", panelX + 12, panelY + 13, COL_TEXT_PRIMARY);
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

		if (maxScroll > 0 && gridH > 10) {
			int sx = gridX + gridW - 3;
			graphics.fill(sx, gridY, sx + 3, gridY + gridH, 0x33000000);
			int thumbH = Math.max(16, (int) ((double) gridH * gridH / (gridH + maxScroll)));
			int thumbY = gridY + (int) ((scrollY / maxScroll) * (gridH - thumbH));
			graphics.fill(sx, thumbY, sx + 3, thumbY + thumbH, 0xAA60A5FA);
		}

		String footerInfo = hoveredEntry != null
			? hoveredEntry.tag() + "  (Click: insert · Shift+Click: keep open)"
			: "Click: insert & close · Shift+Click: insert & keep open";
		graphics.text(this.font, footerInfo, panelX + 12, panelY + panelH - 22, hoveredEntry != null ? 0xFF4ADE80 : COL_TEXT_MUTED);

		super.extractRenderState(graphics, mouseX, mouseY, partialTick);

		if (toastMessage != null && System.currentTimeMillis() < toastUntilMs) {
			int tw = Math.min(panelW - 40, this.font.width(toastMessage) + 20);
			int tx = panelX + (panelW - tw) / 2;
			int ty = panelY + panelH - 52;
			drawPanel(graphics, tx, ty, tw, 18, 0xEE14532D, 0xFF4ADE80);
			graphics.centeredText(this.font, toastMessage, tx + tw / 2, ty + 5, COL_TEXT_PRIMARY);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			double mx = event.x();
			double my = event.y();
			if (mx >= gridX && mx <= gridX + gridW && my >= gridY && my <= gridY + gridH) {
				int cellStep = TILE_SIZE + TILE_GAP;
				int col = (int) ((mx - gridX) / cellStep);
				int row = (int) ((my - gridY + scrollY) / cellStep);
				int idx = row * cols + col;
				if (col >= 0 && col < cols && idx >= 0 && idx < filtered.size()) {
					String tag = filtered.get(idx).tag();
					saveState();
					onSelectTag.accept(tag);
					if (event.hasShiftDown()) {
						toastMessage = "Inserted: " + tag;
						toastUntilMs = System.currentTimeMillis() + 2500L;
					} else {
						this.onClose();
					}
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void saveState() {
		savedCategoryIdx = activeCategoryIdx;
		savedSearchQuery = searchQuery;
		savedScrollY = scrollY;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollYDelta) {
		if (mouseX >= gridX && mouseX <= gridX + gridW && mouseY >= gridY && mouseY <= gridY + gridH) {
			scrollY -= scrollYDelta * 64.0;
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
		saveState();
		this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
