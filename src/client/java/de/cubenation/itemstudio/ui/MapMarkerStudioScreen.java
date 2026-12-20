package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.MapMarkerCanvas;
import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.MapDecorations;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Studio for {@code map_decorations}: marker list and details on the left, the map with draggable markers and an icon
 * palette on the right.
 * <p>
 * Several markers can be selected (Ctrl/Shift+click in the list or on the map, or a box drawn on the map); moving,
 * rotating, re-icon, duplicating and removing then act on all of them. Drag an icon from the palette onto the map to
 * add a marker; click one to change the icon of the selection.
 */
public class MapMarkerStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_GREEN = 0xFF22C55E;
	private static final int COL_RED = 0xFFEF4444;
	private static final int ROW_H = 18;
	/** Palette cell size: shrinks from max to min when the window is too small for both map and palette. */
	private static final int CELL_MAX = 18, CELL_MIN = 12;

	private final Screen parent;
	private final HolderLookup.Provider registries;
	private final ItemStack stack;
	private final Consumer<MapDecorations> onSave;
	private final Map<String, MapDecorations.Entry> markers;
	private final List<Holder<MapDecorationType>> types = new ArrayList<>();
	/** Shared with the canvas, so both always show the same selection. */
	private final Set<String> selection = new LinkedHashSet<>();
	/** Anchor for Shift+click ranges in the list. */
	private String anchor;
	private double listScroll;
	private boolean pendingInit;

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listX, listY, listW, listH;
	private int paletteX, paletteY, paletteCols, cell = CELL_MAX;
	private MapMarkerCanvas canvas;
	private String hoverRow;
	private int paletteDrag = -1;
	private boolean paletteMoved;

	public MapMarkerStudioScreen(Screen parent, HolderLookup.Provider registries, ItemStack stack, MapDecorations initial,
								 Consumer<MapDecorations> onSave) {
		super(Component.literal("Map Marker Studio"));
		this.parent = parent;
		this.registries = registries;
		this.stack = stack;
		this.onSave = onSave;
		this.markers = new LinkedHashMap<>(initial != null ? initial.decorations() : Map.of());
		if (!markers.isEmpty()) selection.add(markers.keySet().iterator().next());
		registries.lookupOrThrow(Registries.MAP_DECORATION_TYPE).listElements().forEach(types::add);
	}

	@Override
	protected void init() {
		this.clearWidgets();
		pendingInit = false;
		selection.retainAll(markers.keySet());
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int contentY = panelY + 34;
		int contentH = panelH - 42;
		leftW = Math.max(170, Math.min(230, (int) (panelW * 0.32)));
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;
		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), () -> {
			onSave.accept(new MapDecorations(new LinkedHashMap<>(markers)));
			onClose();
		}, COL_GREEN).withTooltipText("Write the markers back to the item"));

		// the canvas first: the left side's buttons act through it
		buildRight();
		buildLeft();
	}

	// ---------------------------------------------------------------- left: list + details

	private ScrollPane detailPane;
	private int detailScroll;

	private void buildLeft() {
		int x = leftX + 6;
		int w = leftW - 12;
		listX = x;
		listY = leftY + 20;
		listW = w;
		listH = Math.max(ROW_H * 3, (int) ((leftH - 20) * 0.42));

		int by = listY + listH + 4;
		int third = (w - 8) / 3;
		int n = selection.size();
		this.addRenderableWidget(new StyledButton(x, by, third, 18, Component.literal("+ Add"), () -> {
			double[] p = defaultSpot();
			add(MapDecorationTypes.RED_X, p[0], p[1]);
		}, 0xFF4ADE80).withTooltipText("New red X where you stand (or in the map centre). Tip: drag an icon from the palette onto the map."));
		StyledButton dup = new StyledButton(x + third + 4, by, third, 18, Component.literal("Duplicate"), canvas::duplicateSelected)
			.withTooltipText(n > 1 ? "Copy the " + n + " selected markers (Ctrl+D)" : "Copy the selected marker (Ctrl+D)");
		StyledButton del = new StyledButton(x + (third + 4) * 2, by, w - (third + 4) * 2, 18, Component.literal("Remove"), canvas::removeSelected, COL_RED)
			.withTooltipText(n > 1 ? "Remove the " + n + " selected markers (Del)" : "Remove the selected marker (Del)");
		dup.active = del.active = n > 0;
		this.addRenderableWidget(dup);
		this.addRenderableWidget(del);

		int top = by + 24;
		detailPane = new ScrollPane(leftX, top, leftW, leftY + leftH - top);
		FormBuilder form = new FormBuilder(this.font, detailPane.adder(this::addRenderableWidget), x, top + 4 - detailScroll, w - 6);
		MapDecorations.Entry e = sel();
		if (n == 0) {
			form.heading("No marker selected");
			form.note(markers.isEmpty() ? "Drag an icon from the palette onto the map, or use + Add."
				: "Click one in the list or on the map. Ctrl/Shift+click or drag a box on the map to select several.");
		} else if (e != null) {
			String key = selection.iterator().next();
			form.heading("Selected marker");
			form.text("Name", "Internal key of the marker (unique on this item, not shown in game).", key, "key", 64, v -> rename(v.trim()));
			String typeId = Choices.id(e.type());
			form.dropdown("Icon", "Which map icon is drawn", typeOptions(), typeId, Choices.pretty(Choices.shortId(typeId)), false, pick -> {
				Holder<MapDecorationType> h = type(pick.id());
				if (h != null) canvas.setTypeOfSelected(h);
			});
			form.number("X", "World X coordinate (arrow keys nudge, Shift = 8 blocks)", e.x(), -30_000_000, 30_000_000, 1, false,
				v -> update(new MapDecorations.Entry(sel().type(), v, sel().z(), sel().rotation())));
			form.number("Z", "World Z coordinate", e.z(), -30_000_000, 30_000_000, 1, false,
				v -> update(new MapDecorations.Entry(sel().type(), sel().x(), v, sel().rotation())));
			form.number("Rotation", "Degrees clockwise; the game snaps to 22.5° steps. Mouse wheel on the map turns the marker.",
				e.rotation(), 0, 360, 22.5, false,
				v -> update(new MapDecorations.Entry(sel().type(), sel().x(), sel().z(), (float) v)));
			form.button("⌖ Move to my position", "Put this marker where you stand", 0xFF60A5FA, this::moveSelectionToPlayer);
		} else {
			form.heading(n + " markers selected");
			String common = commonTypeId();
			form.dropdown("Icon", "Give all selected markers this icon", typeOptions(), common == null ? "" : common,
				common == null ? "(mixed)" : Choices.pretty(Choices.shortId(common)), false, pick -> {
					Holder<MapDecorationType> h = type(pick.id());
					if (h != null) canvas.setTypeOfSelected(h);
				});
			form.button("↻ Rotate all right", "Turn every selected marker by 45° (R, or the mouse wheel on one of them)", 0xFFE2E8F0,
				() -> canvas.rotateSelected(45));
			form.button("↺ Rotate all left", "Turn every selected marker back by 45° (Shift+R)", 0xFFE2E8F0,
				() -> canvas.rotateSelected(-45));
			form.button("⌖ Move group to my position", "Shift the group so its centre is where you stand; spacing stays", 0xFF60A5FA,
				this::moveSelectionToPlayer);
			form.button("Select none", "Clear the selection (click an empty spot on the map does the same)", 0xFF94A3B8, () -> {
				selection.clear();
				pendingInit = true;
			});
			form.note("Drag one of them on the map to move the whole group; arrow keys nudge all.");
		}
		int clamped = detailPane.finish(form.y(), detailScroll, v -> {
			detailScroll = v;
			this.init();
		});
		if (clamped != detailScroll) {
			detailScroll = clamped;
			pendingInit = true;
		}
	}

	// ---------------------------------------------------------------- right: map + palette

	private void buildRight() {
		int availW = rightW - 16;
		int availH = rightH - 30;
		int n = Math.max(1, types.size());
		// The palette uses the full height, the map gets the rest of the width. Smaller cells (fewer columns) only when
		// the map would otherwise get too little of it.
		int size = 0;
		for (int c = CELL_MAX; c >= CELL_MIN; c -= 2) {
			int cols = (int) Math.ceil(n / (double) Math.max(1, availH / c));
			int s = Math.min(availH, availW - 10 - cols * c);
			if (s > size) {
				size = s;
				cell = c;
				paletteCols = cols;
			}
			if (size >= Math.min(availH, availW * 3 / 5)) break;
		}
		size = Math.max(64, size);
		int mapX = rightX + 8;
		int mapY = rightY + 24;
		paletteX = mapX + size + 10;
		paletteY = mapY;
		canvas = new MapMarkerCanvas(mapX, mapY, size, markers, stack, new MapMarkerCanvas.Host() {
			@Override
			public void live() {
			}

			@Override
			public void commit() {
				pendingInit = true;
			}

			@Override
			public void pickIcon(String currentTypeId, Consumer<Holder<MapDecorationType>> onPick) {
				PickerScreen.open("Select map icon", "Search…", typeOptions(), currentTypeId, false, pick -> {
					Holder<MapDecorationType> h = type(pick.id());
					if (h != null) onPick.accept(h);
				});
			}

			@Override
			public Holder<MapDecorationType> defaultType() {
				return MapDecorationTypes.RED_X;
			}

			@Override
			public Set<String> selection() {
				return selection;
			}

			@Override
			public void selectionChanged() {
				if (selection.size() == 1) anchor = selection.iterator().next();
				detailScroll = 0;
				pendingInit = true;
			}

			@Override
			public String highlighted() {
				return hoverRow;
			}
		});
		this.addRenderableWidget(canvas);
		boolean unsure = canvas.centerUncertain();
		int bw = 84;
		this.addRenderableWidget(new StyledButton(rightX + rightW - 8 - bw, rightY + 3, bw, 18, Component.literal("Map centre"),
			() -> canvas.openCenterMenu(canvas.getRight(), canvas.getY()), unsure ? 0xFFF59E0B : 0xFF38BDF8).withDropdownArrow()
			.withTooltipText("Where the map lies in the world. The server never tells the client, so it is worked out from "
				+ "your icon, item frames or markers the server shows; otherwise guessed. Set or shift it here, or move "
				+ "markers that ended up outside onto the map."));
	}

	// ---------------------------------------------------------------- model helpers

	/** The entry if exactly one marker is selected. */
	private MapDecorations.Entry sel() {
		return selection.size() == 1 ? markers.get(selection.iterator().next()) : null;
	}

	/** Shared icon of all selected markers, or null if they differ. */
	private String commonTypeId() {
		String common = null;
		for (String k : selection) {
			var e = markers.get(k);
			if (e == null) continue;
			String id = Choices.id(e.type());
			if (common == null) common = id;
			else if (!common.equals(id)) return null;
		}
		return common;
	}

	/** Replaces the single selected marker (number fields: no rebuild, to keep typing focus). */
	private void update(MapDecorations.Entry e) {
		if (selection.size() != 1) return;
		markers.put(selection.iterator().next(), e);
	}

	private void add(Holder<MapDecorationType> type, double x, double z) {
		String key = freeKey();
		markers.put(key, new MapDecorations.Entry(type, x, z, 0f));
		selection.clear();
		selection.add(key);
		anchor = key;
		pendingInit = true;
	}

	/** Moves the selection so its centre lands where the player stands; the spacing between markers stays. */
	private void moveSelectionToPlayer() {
		double[] p = playerSpot();
		if (p == null || selection.isEmpty()) return;
		double sx = 0, sz = 0;
		int n = 0;
		for (String k : selection) {
			var e = markers.get(k);
			if (e == null) continue;
			sx += e.x();
			sz += e.z();
			n++;
		}
		if (n == 0) return;
		canvas.nudgeSelected(p[0] - Math.floor(sx / n) - 0.5, p[1] - Math.floor(sz / n) - 0.5);
	}

	/** Renames the single selected marker, keeping its place in the list. Ignored if empty or taken. */
	private void rename(String key) {
		if (selection.size() != 1) return;
		String old = selection.iterator().next();
		if (key.isEmpty() || key.equals(old) || markers.containsKey(key)) return;
		Map<String, MapDecorations.Entry> copy = new LinkedHashMap<>(markers);
		markers.clear();
		for (var en : copy.entrySet()) markers.put(en.getKey().equals(old) ? key : en.getKey(), en.getValue());
		selection.clear();
		selection.add(key);
		anchor = key;
	}

	private String freeKey() {
		int n = 1;
		while (markers.containsKey("marker_" + n)) n++;
		return "marker_" + n;
	}

	private static double[] playerSpot() {
		var p = Minecraft.getInstance().player;
		return p == null ? null : new double[]{Math.floor(p.getX()) + 0.5, Math.floor(p.getZ()) + 0.5};
	}

	private double[] defaultSpot() {
		double[] p = playerSpot();
		if (p != null) return p;
		double[] c = canvas == null ? null : canvas.worldAt(canvas.getX() + canvas.getWidth() / 2.0, canvas.getY() + canvas.getHeight() / 2.0);
		return c != null ? c : new double[]{0.5, 0.5};
	}

	private List<RegistrySearchList.Entry> typeOptions() {
		return Choices.registry(registries, Registries.MAP_DECORATION_TYPE);
	}

	private Holder<MapDecorationType> type(String id) {
		Identifier rl = Identifier.tryParse(id);
		if (rl == null) return null;
		return registries.lookupOrThrow(Registries.MAP_DECORATION_TYPE)
			.get(ResourceKey.create(Registries.MAP_DECORATION_TYPE, rl)).map(r -> (Holder<MapDecorationType>) r).orElse(null);
	}

	// ---------------------------------------------------------------- rendering

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (pendingInit && !canvasBusy()) this.init();
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER);
		graphics.text(this.font, this.title, panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE);
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE);
		String head = "Markers (" + markers.size() + ")" + (selection.size() > 1 ? " · " + selection.size() + " selected" : "");
		graphics.text(this.font, head, leftX + 6, leftY + 7, FormBuilder.COL_HEADING);
		if (canvas != null) {
			graphics.text(this.font, FormBuilder.cut(this.font, canvas.areaInfo(), rightW - 16 - 90), rightX + 8, rightY + 8, COL_MUTED);
		}
		renderList(graphics, mouseX, mouseY);
		renderPalette(graphics, mouseX, mouseY);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (detailPane != null) detailPane.renderScrollbar(graphics, detailScroll);
		if (paletteDrag >= 0 && paletteMoved && paletteDrag < types.size()) {
			graphics.nextStratum();
			// over the map: show it exactly where it will land (block centre, same size as the markers)
			double[] at = canvas == null ? null : canvas.worldAt(mouseX, mouseY);
			float[] p = at == null ? new float[]{mouseX, mouseY} : canvas.screenPos(at[0], at[1]);
			int size = canvas != null ? canvas.iconSize() : 16;
			MapMarkerCanvas.drawIcon(graphics, types.get(paletteDrag), p[0], p[1], size, 0, at == null ? 0x99FFFFFF : 0xEEFFFFFF);
		}
	}

	private boolean canvasBusy() {
		return canvas != null && (canvas.isDragging() || canvas.menuOpen());
	}

	private void renderList(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		g.fill(listX, listY, listX + listW, listY + listH, 0x66000000);
		g.outline(listX, listY, listW, listH, COL_BORDER);
		hoverRow = null;
		if (markers.isEmpty()) {
			g.text(this.font, "No markers yet.", listX + 6, listY + 6, COL_MUTED);
			return;
		}
		int maxScroll = Math.max(0, markers.size() * ROW_H - (listH - 2));
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		g.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
		int i = 0;
		for (var en : markers.entrySet()) {
			int ry = listY + 1 + i++ * ROW_H - (int) listScroll;
			if (ry + ROW_H < listY || ry > listY + listH) continue;
			boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_H && mouseY >= listY && mouseY < listY + listH;
			if (hov) hoverRow = en.getKey();
			int bg = selection.contains(en.getKey()) ? 0x772563EB : hov ? 0x44334155 : 0;
			if (bg != 0) g.fill(listX + 1, ry, listX + listW - 1, ry + ROW_H, bg);
			MapDecorations.Entry e = en.getValue();
			MapMarkerCanvas.drawIcon(g, e.type(), listX + 10, ry + ROW_H / 2f, 12, e.rotation(), 0xFFFFFFFF);
			String type = Choices.pretty(Choices.shortId(Choices.id(e.type())));
			int textX = listX + 20;
			int avail = listW - 24;
			String name = FormBuilder.cut(this.font, en.getKey(), avail);
			g.text(this.font, name, textX, ry + 5, COL_TEXT);
			int restX = textX + this.font.width(name) + 6;
			if (restX < listX + listW - 10) {
				g.text(this.font, FormBuilder.cut(this.font, type, listX + listW - 7 - restX), restX, ry + 5, COL_MUTED);
			}
		}
		g.disableScissor();
		ScrollPane.drawBar(g, listX + listW - 5, listY + 2, listY + listH - 2, listScroll, maxScroll);
	}

	private int paletteIndexAt(double mx, double my) {
		if (mx < paletteX || my < paletteY) return -1;
		int c = (int) ((mx - paletteX) / cell), r = (int) ((my - paletteY) / cell);
		if (c >= paletteCols) return -1;
		int i = r * paletteCols + c;
		return i < types.size() ? i : -1;
	}

	private void renderPalette(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		String common = commonTypeId();
		int hover = paletteIndexAt(mouseX, mouseY);
		for (int i = 0; i < types.size(); i++) {
			int cx = paletteX + (i % paletteCols) * cell, cy = paletteY + (i / paletteCols) * cell;
			boolean current = common != null && common.equals(Choices.id(types.get(i)));
			g.fill(cx, cy, cx + cell - 2, cy + cell - 2, current ? 0x772563EB : i == hover ? 0x55334155 : 0x33000000);
			if (current) g.outline(cx, cy, cell - 2, cell - 2, 0xFFFACC15);
			MapMarkerCanvas.drawIcon(g, types.get(i), cx + (cell - 2) / 2f, cy + (cell - 2) / 2f, cell - 4, 0, 0xFFFFFFFF);
		}
		if (hover >= 0 && paletteDrag < 0) {
			int n = selection.size();
			List<Component> tip = new ArrayList<>();
			tip.add(Component.literal(Choices.pretty(Choices.shortId(Choices.id(types.get(hover))))));
			tip.add(Component.literal(n > 1 ? "Click: use for the " + n + " selected markers"
					: n == 1 ? "Click: use for the selected marker" : "Click: add a marker with this icon")
				.withStyle(net.minecraft.ChatFormatting.GRAY));
			tip.add(Component.literal("Drag onto the map: new marker there").withStyle(net.minecraft.ChatFormatting.GRAY));
			g.setComponentTooltipForNextFrame(this.font, tip, mouseX, mouseY);
		}
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		if (canvas != null && canvas.menuOpen() && !canvas.isMouseOver(mx, my)) {
			canvas.closeMenu();
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int p = paletteIndexAt(mx, my);
			if (p >= 0) {
				paletteDrag = p;
				paletteMoved = false;
				return true;
			}
			if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
				int idx = (int) ((my - listY - 1 + listScroll) / ROW_H);
				List<String> keys = new ArrayList<>(markers.keySet());
				if (idx >= 0 && idx < keys.size()) {
					clickRow(keys, idx, event.hasControlDown(), event.hasShiftDown());
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	/** Click = only this row, Ctrl = toggle it, Shift = range from the last clicked row. */
	private void clickRow(List<String> keys, int idx, boolean ctrl, boolean shift) {
		String key = keys.get(idx);
		if (shift && anchor != null && keys.contains(anchor)) {
			int a = keys.indexOf(anchor);
			if (!ctrl) selection.clear();
			for (int i = Math.min(a, idx); i <= Math.max(a, idx); i++) selection.add(keys.get(i));
		} else if (ctrl) {
			if (!selection.remove(key)) selection.add(key);
			anchor = key;
		} else {
			selection.clear();
			selection.add(key);
			anchor = key;
		}
		detailScroll = 0;
		pendingInit = true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (paletteDrag >= 0) {
			paletteMoved = true;
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (paletteDrag >= 0) {
			int idx = paletteDrag;
			paletteDrag = -1;
			Holder<MapDecorationType> type = types.get(idx);
			double[] at = canvas == null ? null : canvas.worldAt(event.x(), event.y());
			if (at != null) {
				add(type, at[0], at[1]);
			} else if (paletteIndexAt(event.x(), event.y()) == idx) {
				if (!selection.isEmpty()) {
					canvas.setTypeOfSelected(type);
				} else {
					double[] p = defaultSpot();
					add(type, p[0], p[1]);
				}
			}
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			int maxScroll = Math.max(0, markers.size() * ROW_H - (listH - 2));
			listScroll = Math.max(0, Math.min(maxScroll, listScroll - scrollY * ROW_H));
			return true;
		}
		if (detailPane != null && detailPane.contains(mouseX, mouseY) && detailPane.maxScroll() > 0) {
			int next = detailPane.scrollBy(detailScroll, scrollY);
			if (next != detailScroll) {
				detailScroll = next;
				this.init();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		boolean typing = this.getFocused() instanceof EditBox box && box.isFocused();
		if (!typing && canvas != null) {
			if (event.key() == InputConstants.KEY_A && event.hasControlDown()) {
				canvas.selectAll();
				return true;
			}
			if (!selection.isEmpty()) {
				int step = event.hasShiftDown() ? 8 : 1;
				if (event.isLeft() || event.isRight() || event.isUp() || event.isDown()) {
					canvas.nudgeSelected(event.isLeft() ? -step : event.isRight() ? step : 0, event.isUp() ? -step : event.isDown() ? step : 0);
					return true;
				}
				if (event.key() == InputConstants.KEY_DELETE) {
					canvas.removeSelected();
					return true;
				}
				if (event.key() == InputConstants.KEY_D && event.hasControlDown()) {
					canvas.duplicateSelected();
					return true;
				}
				if (event.key() == InputConstants.KEY_R) {
					canvas.rotateSelected(event.hasShiftDown() ? -22.5f : 22.5f);
					return true;
				}
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	private static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg) {
		g.fill(x, y, x + w, y + h, bg);
		g.outline(x, y, w, h, COL_BORDER);
	}
}
