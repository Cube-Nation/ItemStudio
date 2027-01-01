package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ui.Choices;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.MapDecorations;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The map with its markers, drawn like in game.
 * <ul>
 *   <li>Click selects a marker, Ctrl/Shift+click adds or removes it from the selection.</li>
 *   <li>Drag a marker to move it (with all other selected markers); drag on an empty spot to box-select.</li>
 *   <li>Wheel turns the marker under the cursor (or the whole selection, if it is part of it).</li>
 *   <li>Right-click: rotate / icon / duplicate / remove for the marker or the selection, plus "add marker here".</li>
 * </ul>
 * Shows the real map picture when the map ({@code map_id}) is loaded on this client; otherwise a plain sheet covering
 * the map area around the player, at scale 0.
 */
public final class MapMarkerCanvas extends AbstractWidget {
	/** Things the canvas cannot do itself (they need a picker screen or the editor rebuild). */
	public interface Host {
		/** The markers changed while dragging (no rebuild). */
		void live();

		/** The markers changed for good: store and rebuild the form. */
		void commit();

		/** Pick an icon; {@code onPick} receives the chosen type. */
		void pickIcon(String currentTypeId, java.util.function.Consumer<Holder<MapDecorationType>> onPick);

		/** The plain red X type used for quick adds. */
		Holder<MapDecorationType> defaultType();

		/** The selection, kept by the owner so it survives rebuilds (null = the canvas keeps its own). */
		default Set<String> selection() {
			return null;
		}

		/** The selection changed without changing any marker. */
		default void selectionChanged() {
		}

		/** A marker highlighted from outside, e.g. a hovered list row (null = none). */
		default String highlighted() {
			return null;
		}
	}

	private record MenuItem(String label, int color, Runnable action, String keys) {
		MenuItem(String label, int color, Runnable action) {
			this(label, color, action, null);
		}

		int width(Font font) {
			return font.width(label) + (keys == null ? 0 : 10 + de.cubenation.itemstudio.ui.HelpText.keysWidth(font, keys));
		}
	}

	private final Map<String, MapDecorations.Entry> markers;
	private final Host host;
	private final ItemStack stack;
	private final Set<String> selection;

	/** Marker under the cursor when the drag started (null = no marker drag). */
	private String dragging;
	private boolean dragMoved;
	private double[] grabWorld;
	private final Map<String, double[]> dragStart = new HashMap<>();
	/** Box selection: corners in screen space; {@code boxBase} = selection before the box (Ctrl/Shift adds). */
	private boolean boxing;
	private double boxX0, boxY0, boxX1, boxY1;
	private final Set<String> boxBase = new LinkedHashSet<>();

	private String hoverKey;
	private int hoverGhost = -1;
	private static final String GHOST_PREFIX = "\u0000ghost:";
	/** Hover info shows after a moment on a marker, so it doesn't flash while passing over, never while a button is held. */
	private String tipKey;
	private long tipSince;
	private List<MenuItem> menu;
	private int menuX, menuY;
	private static final int MENU_ROW = 13;

	public MapMarkerCanvas(int x, int y, int size, Map<String, MapDecorations.Entry> markers, ItemStack stack, Host host) {
		super(x, y, size, size, Component.literal("Map"));
		this.markers = markers;
		this.stack = stack;
		this.host = host;
		Set<String> s = host.selection();
		this.selection = s != null ? s : new LinkedHashSet<>();
		this.selection.retainAll(markers.keySet());
	}

	// ---------------------------------------------------------------- map area

	/** {@code center}: where the map lies (the client does not get that from the server, see {@link MapCenters}). */
	private record View(Identifier texture, MapItemSavedData data, MapCenters.Center center) {
		double centerX() {
			return center.x();
		}

		double centerZ() {
			return center.z();
		}

		int scale() {
			return center.scale();
		}

		double blocksPerPixel() {
			return 1 << center.scale();
		}
	}

	/** The centre is worked out from icons; once per few frames is plenty (and cheaper with many entities). */
	private MapCenters.Center cachedCenter;
	private long cachedAt;
	private int cachedHash;

	private View view() {
		Minecraft mc = Minecraft.getInstance();
		MapId id = stack.get(DataComponents.MAP_ID);
		MapItemSavedData data = id != null && mc.level != null ? mc.level.getMapData(id) : null;
		Identifier tex = data != null ? mc.getMapTextureManager().prepareMapTexture(id, data) : null;
		long now = System.currentTimeMillis();
		int hash = markers.hashCode() * 31 + (data != null ? data.getDecorations().hashCode() : 0);
		// keep the centre fixed while dragging: markers moving must not move the map under them
		if (cachedCenter == null || (!isDragging() && (now - cachedAt > 250 || hash != cachedHash))) {
			cachedCenter = MapCenters.resolve(id, data, markers.values());
			cachedAt = now;
			cachedHash = hash;
		}
		return new View(tex, data, cachedCenter);
	}

	private void recenter() {
		cachedCenter = null;
	}

	private double k() {
		return getWidth() / 128.0;
	}

	private double screenX(View v, double worldX) {
		return getX() + getWidth() / 2.0 + (worldX - v.centerX()) / v.blocksPerPixel() * k();
	}

	private double screenY(View v, double worldZ) {
		return getY() + getHeight() / 2.0 + (worldZ - v.centerZ()) / v.blocksPerPixel() * k();
	}

	private double worldX(View v, double sx) {
		return Math.floor(v.centerX() + (sx - getX() - getWidth() / 2.0) / k() * v.blocksPerPixel()) + 0.5;
	}

	private double worldZ(View v, double sy) {
		return Math.floor(v.centerZ() + (sy - getY() - getHeight() / 2.0) / k() * v.blocksPerPixel()) + 0.5;
	}

	/** Same bounds the game uses: markers outside are not drawn on the map. */
	private static boolean inside(View v, MapDecorations.Entry e) {
		double fx = (e.x() - v.centerX()) / v.blocksPerPixel(), fz = (e.z() - v.centerZ()) / v.blocksPerPixel();
		return fx >= -63 && fx <= 63 && fz >= -63 && fz <= 63;
	}

	/**
	 * A marker the server's copy of this map shows that the item does not have (the server only ever adds item markers,
	 * it never removes or moves them until it restarts), or a live one from the world (player, item frame, banner).
	 */
	private record Ghost(net.minecraft.world.level.saveddata.maps.MapDecoration d, double wx, double wz) {
	}

	/** Server markers (as sent to this client) not matched by an item marker of the same icon at the same spot. */
	private List<Ghost> ghosts(View v) {
		if (v.data() == null) return List.of();
		List<Ghost> out = new ArrayList<>();
		for (var d : v.data().getDecorations()) {
			boolean matched = false;
			for (var e : markers.values()) {
				if (!e.type().equals(d.type())) continue;
				double f = (e.x() - v.centerX()) / v.blocksPerPixel(), g = (e.z() - v.centerZ()) / v.blocksPerPixel();
				int bx = (int) (f * 2 + 0.5), by = (int) (g * 2 + 0.5);
				if (Math.abs(bx - d.x()) <= 1 && Math.abs(by - d.y()) <= 1) {
					matched = true;
					break;
				}
			}
			if (!matched) {
				out.add(new Ghost(d, Math.floor(v.centerX() + d.x() / 2.0 * v.blocksPerPixel()) + 0.5,
					Math.floor(v.centerZ() + d.y() / 2.0 * v.blocksPerPixel()) + 0.5));
			}
		}
		return out;
	}

	private double ghostScreenX(Ghost gh) {
		return getX() + (gh.d().x() / 2.0 + 64) * k();
	}

	private double ghostScreenY(Ghost gh) {
		return getY() + (gh.d().y() / 2.0 + 64) * k();
	}

	private int ghostAt(List<Ghost> gs, double mx, double my) {
		int best = -1;
		double bestD = 6 * k() * 6 * k();
		for (int i = 0; i < gs.size(); i++) {
			double dx = ghostScreenX(gs.get(i)) - mx, dy = ghostScreenY(gs.get(i)) - my;
			double d = dx * dx + dy * dy;
			if (d <= bestD) {
				bestD = d;
				best = i;
			}
		}
		return best;
	}

	private static boolean isLive(Holder<MapDecorationType> t) {
		return MapCenters.isLive(t);
	}

	private static String typeId(Holder<MapDecorationType> t) {
		return t.unwrapKey().map(k -> k.identifier().toString()).orElse("");
	}

	private String markerAt(View v, double mx, double my) {
		String best = null;
		double bestD = 6 * k() * 6 * k();
		for (var en : markers.entrySet()) {
			double sx = clampX(screenX(v, en.getValue().x())), sy = clampY(screenY(v, en.getValue().z()));
			double d = (sx - mx) * (sx - mx) + (sy - my) * (sy - my);
			if (d <= bestD) {
				bestD = d;
				best = en.getKey();
			}
		}
		return best;
	}

	private double clampX(double sx) {
		return Math.max(getX() + 4 * k(), Math.min(getRight() - 4 * k(), sx));
	}

	private double clampY(double sy) {
		return Math.max(getY() + 4 * k(), Math.min(getBottom() - 4 * k(), sy));
	}

	// ---------------------------------------------------------------- input

	@Override
	protected boolean isValidClickButton(MouseButtonInfo info) {
		return info.button() == InputConstants.MOUSE_BUTTON_LEFT || info.button() == InputConstants.MOUSE_BUTTON_RIGHT;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		if (menu != null) {
			int i = menuIndex(mx, my);
			List<MenuItem> m = menu;
			menu = null;
			if (i >= 0 && m.get(i).action() != null) m.get(i).action().run();
			return;
		}
		View v = view();
		String key = markerAt(v, mx, my);
		boolean additive = event.hasControlDown() || event.hasShiftDown();
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			if (key != null && !selection.contains(key)) setSelection(Set.of(key));
			openMenu(v, key, mx, my);
			return;
		}
		if (key == null) {
			// start a box selection
			boxing = true;
			boxX0 = boxX1 = mx;
			boxY0 = boxY1 = my;
			boxBase.clear();
			if (additive) boxBase.addAll(selection);
			setSelection(boxBase);
			return;
		}
		if (additive) {
			Set<String> next = new LinkedHashSet<>(selection);
			if (!next.remove(key)) next.add(key);
			setSelection(next);
			return;
		}
		if (!selection.contains(key)) setSelection(Set.of(key));
		// drag the whole selection
		dragging = key;
		dragMoved = false;
		grabWorld = new double[]{worldX(v, mx), worldZ(v, my)};
		dragStart.clear();
		for (String k : selection) {
			var e = markers.get(k);
			if (e != null) dragStart.put(k, new double[]{e.x(), e.z()});
		}
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double dx, double dy) {
		double mx = Math.max(getX(), Math.min(getRight() - 1, event.x()));
		double my = Math.max(getY(), Math.min(getBottom() - 1, event.y()));
		View v = view();
		if (boxing) {
			boxX1 = mx;
			boxY1 = my;
			Set<String> next = new LinkedHashSet<>(boxBase);
			double x0 = Math.min(boxX0, boxX1), x1 = Math.max(boxX0, boxX1), y0 = Math.min(boxY0, boxY1), y1 = Math.max(boxY0, boxY1);
			for (var en : markers.entrySet()) {
				double sx = clampX(screenX(v, en.getValue().x())), sy = clampY(screenY(v, en.getValue().z()));
				if (sx >= x0 && sx <= x1 && sy >= y0 && sy <= y1) next.add(en.getKey());
			}
			if (!next.equals(selection)) setSelection(next);
			return;
		}
		if (dragging == null || grabWorld == null) return;
		double ddx = worldX(v, mx) - grabWorld[0], ddz = worldZ(v, my) - grabWorld[1];
		boolean changed = false;
		for (var en : dragStart.entrySet()) {
			var e = markers.get(en.getKey());
			if (e == null) continue;
			double nx = en.getValue()[0] + ddx, nz = en.getValue()[1] + ddz;
			if (nx != e.x() || nz != e.z()) {
				markers.put(en.getKey(), new MapDecorations.Entry(e.type(), nx, nz, e.rotation()));
				changed = true;
			}
		}
		if (changed) {
			dragMoved = true;
			host.live();
		}
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		if (boxing) {
			boxing = false;
			return;
		}
		if (dragging != null) {
			String key = dragging;
			dragging = null;
			dragStart.clear();
			if (dragMoved) {
				host.commit();
			} else if (selection.size() > 1) {
				// a plain click on one marker of a group selects just that one
				setSelection(Set.of(key));
			}
		}
	}

	/** Mouse wheel over a marker turns it (or the whole selection, if it is part of it) by one game step. */
	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (!visible || scrollY == 0 || !isMouseOver(mouseX, mouseY)) return false;
		if (menu != null) {
			// the menu of a marker shows the wheel, so it works right there
			if (menu.stream().noneMatch(m -> m.keys() != null)) return false;
			rotateSelected(scrollY > 0 ? -22.5f : 22.5f);
			return true;
		}
		String key = markerAt(view(), mouseX, mouseY);
		if (key == null) return false;
		if (!selection.contains(key)) setSelection(Set.of(key));
		rotateSelected(scrollY > 0 ? -22.5f : 22.5f);
		return true;
	}

	/** True while a marker is dragged or a box is drawn (the owner must not rebuild then). */
	public boolean isDragging() {
		return dragging != null || boxing;
	}

	@Override
	public void playDownSound(net.minecraft.client.sounds.SoundManager soundManager) {
	}

	// ---------------------------------------------------------------- selection actions (also used by the studio)

	private void setSelection(Set<String> keys) {
		if (keys == selection) return;
		Set<String> copy = new LinkedHashSet<>(keys);
		selection.clear();
		selection.addAll(copy);
		host.selectionChanged();
	}

	public void selectAll() {
		setSelection(markers.keySet());
	}

	public void rotateSelected(float by) {
		for (String key : selection) {
			var e = markers.get(key);
			if (e == null) continue;
			float r = ((e.rotation() + by) % 360 + 360) % 360;
			markers.put(key, new MapDecorations.Entry(e.type(), e.x(), e.z(), r));
		}
		host.commit();
	}

	public void nudgeSelected(double dx, double dz) {
		for (String key : selection) {
			var e = markers.get(key);
			if (e != null) markers.put(key, new MapDecorations.Entry(e.type(), e.x() + dx, e.z() + dz, e.rotation()));
		}
		host.commit();
	}

	public void setTypeOfSelected(Holder<MapDecorationType> type) {
		for (String key : selection) {
			var e = markers.get(key);
			if (e != null) markers.put(key, new MapDecorations.Entry(type, e.x(), e.z(), e.rotation()));
		}
		host.commit();
	}

	public void removeSelected() {
		for (String key : selection) markers.remove(key);
		setSelection(Set.of());
		host.commit();
	}

	/** Copies the selection a few map pixels down-right; the copies become the new selection. */
	public void duplicateSelected() {
		double off = 4 * view().blocksPerPixel();
		Set<String> copies = new LinkedHashSet<>();
		for (String key : new ArrayList<>(selection)) {
			var e = markers.get(key);
			if (e == null) continue;
			String k = freeKey();
			markers.put(k, new MapDecorations.Entry(e.type(), e.x() + off, e.z() + off, e.rotation()));
			copies.add(k);
		}
		setSelection(copies);
		host.commit();
	}

	private void addMarker(MapDecorations.Entry e) {
		String k = freeKey();
		markers.put(k, e);
		setSelection(Set.of(k));
		host.commit();
	}

	private String freeKey() {
		int n = 1;
		while (markers.containsKey("marker_" + n)) n++;
		return "marker_" + n;
	}

	// ---------------------------------------------------------------- context menu

	private void openMenu(View v, String key, double mx, double my) {
		List<MenuItem> items = new ArrayList<>();
		if (key != null) {
			int n = selection.size();
			String what = n > 1 ? " " + n + " markers" : "";
			items.add(new MenuItem("↻ Rotate right" + (n > 1 ? " (all)" : ""), 0xFFE2E8F0, () -> rotateSelected(45), "Wheel down"));
			items.add(new MenuItem("↺ Rotate left" + (n > 1 ? " (all)" : ""), 0xFFE2E8F0, () -> rotateSelected(-45), "Wheel up"));
			items.add(new MenuItem(n > 1 ? "Change icon of all…" : "Change icon…", 0xFF60A5FA,
				() -> host.pickIcon(typeId(markers.get(key)), this::setTypeOfSelected)));
			items.add(new MenuItem("Duplicate" + what, 0xFFE2E8F0, this::duplicateSelected));
			items.add(new MenuItem("✕ Remove" + what, 0xFFF87171, this::removeSelected));
			items.add(new MenuItem("", 0, null));
		}
		if (key == null) {
			List<Ghost> gs = ghosts(v);
			int gi = ghostAt(gs, mx, my);
			if (gi >= 0) {
				Ghost gh = gs.get(gi);
				float rot = gh.d().rot() * 360f / 16f;
				items.add(new MenuItem("+ Copy this server marker onto the item", 0xFFFBBF24,
					() -> addMarker(new MapDecorations.Entry(gh.d().type(), gh.wx(), gh.wz(), rot))));
				items.add(new MenuItem("", 0, null));
			}
		}
		double wx = worldX(v, mx), wz = worldZ(v, my);
		items.add(new MenuItem("+ Red X here", 0xFF4ADE80, () -> addMarker(new MapDecorations.Entry(host.defaultType(), wx, wz, 0f))));
		items.add(new MenuItem("+ Marker here…", 0xFF4ADE80, () -> host.pickIcon("", h -> addMarker(new MapDecorations.Entry(h, wx, wz, 0f)))));
		if (key == null && markers.size() > 1) {
			items.add(new MenuItem("", 0, null));
			items.add(new MenuItem("Select all (" + markers.size() + ")", 0xFFE2E8F0, this::selectAll));
		}
		items.add(new MenuItem("", 0, null));
		items.add(new MenuItem((v.center().exact() ? "" : "⚠ ") + "Map centre…", v.center().exact() ? 0xFF94A3B8 : 0xFFFBBF24,
			() -> openCenterMenu(mx, my)));
		showMenu(items, mx, my);
	}

	private void showMenu(List<MenuItem> items, double mx, double my) {
		Font font = Minecraft.getInstance().font;
		int w = menuWidth(font, items);
		menu = items;
		menuX = (int) Math.min(mx, getRight() - w - 1);
		menuY = (int) Math.min(my, getBottom() - items.size() * MENU_ROW - 5);
		menuX = Math.max(getX() + 1, menuX);
		menuY = Math.max(getY() + 1, menuY);
	}

	private static int menuWidth(Font font, List<MenuItem> items) {
		int w = 0;
		for (MenuItem m : items) w = Math.max(w, m.width(font));
		return w + 12;
	}

	private int menuIndex(double mx, double my) {
		int w = menuWidth(Minecraft.getInstance().font, menu);
		if (mx < menuX || mx >= menuX + w || my < menuY + 2) return -1;
		int i = (int) ((my - menuY - 2) / MENU_ROW);
		return i < menu.size() ? i : -1;
	}

	public boolean menuOpen() {
		return menu != null;
	}

	public void closeMenu() {
		menu = null;
	}

	private static String typeId(MapDecorations.Entry e) {
		return e == null ? "" : e.type().unwrapKey().map(k -> k.identifier().toString()).orElse("");
	}

	// ---------------------------------------------------------------- helpers for owners

	/** World x/z (block centre) under a screen point, or null outside the map. */
	public double[] worldAt(double mx, double my) {
		if (mx < getX() || mx >= getRight() || my < getY() || my >= getBottom()) return null;
		View v = view();
		return new double[]{worldX(v, mx), worldZ(v, my)};
	}

	/** Where a marker at this world position is drawn (screen x/y, kept inside the map like the markers). */
	public float[] screenPos(double worldX, double worldZ) {
		View v = view();
		return new float[]{(float) clampX(screenX(v, worldX)), (float) clampY(screenY(v, worldZ))};
	}

	/** Icon size of markers on this map, in screen pixels. */
	public int iconSize() {
		return (int) Math.round(8 * k());
	}

	/** One-line description of the shown area, e.g. "Map #3 · 1:2 · ✔ centre 64, -64 (from your icon on the map)". */
	public String areaInfo() {
		View v = view();
		MapCenters.Center c = v.center();
		String where = (c.exact() ? "" : c.manual() ? "✎ " : "⚠ ") + "centre " + fmt(c.x()) + ", " + fmt(c.z());
		MapId id = stack.get(DataComponents.MAP_ID);
		String head = id == null ? "No map_id" : v.texture() == null ? "Map #" + id.id() + " not loaded" : "Map #" + id.id();
		int out = outsideCount(v);
		return head + " · 1:" + (1 << c.scale()) + " · " + where
			+ (out > 0 ? " · " + out + " outside" : "");
	}

	/** The details of {@link #areaInfo} for a tooltip, in the format of {@link de.cubenation.itemstudio.ui.HelpText}. */
	public String areaHelp() {
		View v = view();
		MapCenters.Center c = v.center();
		MapId id = stack.get(DataComponents.MAP_ID);
		int out = outsideCount(v);
		int ghosts = ghosts(v).size();
		StringBuilder s = new StringBuilder("*Map: ").append(id == null ? "no map_id" : "#" + id.id() + (v.texture() == null ? ", not loaded" : ""))
			.append(", scale 1:").append(1 << c.scale())
			.append("\n*Centre: ").append(fmt(c.x())).append(", ").append(fmt(c.z())).append(" (").append(c.source()).append(")");
		if (out > 0) s.append("\n*Outside: ").append(out).append(out == 1 ? " marker lies" : " markers lie").append(" outside the map and won't show in game");
		if (ghosts > 0) s.append("\n*Server: ").append(ghosts).append(ghosts == 1 ? " marker is" : " markers are").append(" only on the server's map, not on this item");
		if (centerUncertain()) s.append("\nNot sure about the centre? Right-click the map and choose \"Map centre…\"");
		return s.toString();
	}

	/** True when the shown centre is only a guess or a user setting (not detected). */
	public boolean centerUncertain() {
		return !view().center().exact();
	}

	private int outsideCount(View v) {
		int n = 0;
		for (var e : markers.values()) if (!inside(v, e)) n++;
		return n;
	}

	// ---------------------------------------------------------------- map centre

	/** Opens the "map centre" menu at a screen point (kept inside the map). */
	public void openCenterMenu(double mx, double my) {
		showMenu(centerMenuItems(view()), mx, my);
	}

	private List<MenuItem> centerMenuItems(View v) {
		MapCenters.Center c = v.center();
		MapId id = stack.get(DataComponents.MAP_ID);
		int span = c.span();
		List<MenuItem> items = new ArrayList<>();
		items.add(new MenuItem("Map centre " + fmt(c.x()) + ", " + fmt(c.z()) + " · " + span + " blocks wide", 0xFF94A3B8, null));
		items.add(new MenuItem((c.exact() ? "✔ " : "⚠ ") + c.source(), c.exact() ? 0xFF4ADE80 : 0xFFFBBF24, null));
		if (!c.exact() && id != null) {
			items.add(new MenuItem("", 0, null));
			var p = Minecraft.getInstance().player;
			if (p != null) {
				items.add(new MenuItem("⌖ Use the map cell I'm standing in", 0xFFE2E8F0, () -> setCenter(id,
					MapCenters.gridCenter(p.getX(), span), MapCenters.gridCenter(p.getZ(), span), c.scale())));
			}
			items.add(new MenuItem("↑ One map north", 0xFFE2E8F0, () -> setCenter(id, c.x(), c.z() - span, c.scale())));
			items.add(new MenuItem("↓ One map south", 0xFFE2E8F0, () -> setCenter(id, c.x(), c.z() + span, c.scale())));
			items.add(new MenuItem("← One map west", 0xFFE2E8F0, () -> setCenter(id, c.x() - span, c.z(), c.scale())));
			items.add(new MenuItem("→ One map east", 0xFFE2E8F0, () -> setCenter(id, c.x() + span, c.z(), c.scale())));
			if (v.data() == null) {
				// without the map picture the scale is unknown too
				if (c.scale() < 4) {
					items.add(new MenuItem("Zoom out: scale 1:" + (2 << c.scale()), 0xFFE2E8F0, () -> setCenter(id,
						MapCenters.gridCenter(c.x(), span * 2), MapCenters.gridCenter(c.z(), span * 2), c.scale() + 1)));
				}
				if (c.scale() > 0) {
					items.add(new MenuItem("Zoom in: scale 1:" + (1 << (c.scale() - 1)), 0xFFE2E8F0, () -> setCenter(id,
						MapCenters.gridCenter(c.x(), span / 2), MapCenters.gridCenter(c.z(), span / 2), c.scale() - 1)));
				}
			}
			if (c.manual()) {
				items.add(new MenuItem("Forget my setting (guess again)", 0xFFE2E8F0, () -> {
					MapCenters.forget(id);
					recenter();
				}));
			}
			items.add(new MenuItem("Exact: hold the map while standing in its area", 0xFF64748B, null));
		}
		int out = outsideCount(v);
		if (out > 0) {
			items.add(new MenuItem("", 0, null));
			items.add(new MenuItem("⇲ Move " + out + " outside marker" + (out == 1 ? "" : "s") + " onto this map", 0xFF60A5FA,
				() -> wrapOutsideIntoMap(v)));
		}
		return items;
	}

	private void setCenter(MapId id, double x, double z, int scale) {
		MapCenters.setManual(id, x, z, scale);
		recenter();
	}

	/**
	 * Moves markers outside the shown map by whole map widths until they lie on it: each keeps its spot within its
	 * own map cell. Fixes markers placed while the editor assumed the wrong map.
	 */
	private void wrapOutsideIntoMap(View v) {
		long span = v.center().span();
		double left = v.centerX() - span / 2.0, top = v.centerZ() - span / 2.0;
		boolean changed = false;
		for (var en : new ArrayList<>(markers.entrySet())) {
			var e = en.getValue();
			if (inside(v, e)) continue;
			double nx = left + Math.floorMod((long) Math.floor(e.x() - left), span) + (e.x() - Math.floor(e.x()));
			double nz = top + Math.floorMod((long) Math.floor(e.z() - top), span) + (e.z() - Math.floor(e.z()));
			// the game hides markers on the outermost pixel row: pull those in by one pixel
			double bpp = v.blocksPerPixel();
			nx = Math.max(left + bpp, Math.min(left + span - bpp, nx));
			nz = Math.max(top + bpp, Math.min(top + span - bpp, nz));
			markers.put(en.getKey(), new MapDecorations.Entry(e.type(), nx, nz, e.rotation()));
			changed = true;
		}
		if (changed) host.commit();
	}

	/** Draws a map icon (the game's sprite) centred at x/y, turned like on the map. */
	public static void drawIcon(GuiGraphicsExtractor g, Holder<MapDecorationType> type, float cx, float cy, int size, float rotation, int color) {
		TextureAtlasSprite sprite = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.MAP_DECORATIONS)
			.getSprite(type.value().assetId());
		float deg = (int) (rotation * 16 / 360f) * 360f / 16f;
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		if (deg != 0) g.pose().rotate((float) Math.toRadians(deg));
		g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, -size / 2, -size / 2, size, size, color);
		g.pose().popMatrix();
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		View v = view();
		int x = getX(), y = getY(), s = getWidth();
		Font font = Minecraft.getInstance().font;
		g.fill(x - 1, y - 1, x + s + 1, y + s + 1, 0xFF6B5636);
		if (v.texture() != null) {
			g.blit(RenderPipelines.GUI_TEXTURED, v.texture(), x, y, 0, 0, s, s, 128, 128, 128, 128);
		} else {
			g.fill(x, y, x + s, y + s, 0xFFD9C9A3);
			for (int i = 1; i < 8; i++) {
				int p = (int) Math.round(i * 16 * k());
				g.fill(x + p, y, x + p + 1, y + s, 0x22000000);
				g.fill(x, y + p, x + s, y + p + 1, 0x22000000);
			}
			g.centeredText(font, "No map picture", x + s / 2, y + s / 2 - 10, 0xFF6B5636);
			g.centeredText(font, "(map not loaded here)", x + s / 2, y + s / 2 + 2, 0xFF8A7552);
		}

		hoverKey = menu == null && !isDragging() && isHovered() ? markerAt(v, mouseX, mouseY) : null;
		String lit = host.highlighted();
		int icon = (int) Math.round(8 * k());
		List<Ghost> gs = ghosts(v);
		hoverGhost = hoverKey == null && menu == null && !isDragging() && isHovered() ? ghostAt(gs, mouseX, mouseY) : -1;
		for (int i = 0; i < gs.size(); i++) {
			Ghost gh = gs.get(i);
			float gx = (float) ghostScreenX(gh), gy = (float) ghostScreenY(gh);
			int bx = (int) gx - icon / 2 - 2, by = (int) gy - icon / 2 - 2;
			if (i == hoverGhost) g.fill(bx, by, bx + icon + 4, by + icon + 4, 0x55F59E0B);
			g.outline(bx, by, icon + 4, icon + 4, 0x99F59E0B);
			drawIcon(g, gh.d().type(), gx, gy, icon, gh.d().rot() * 360f / 16f, 0x88FFFFFF);
		}
		List<String> keys = new ArrayList<>(markers.keySet());
		keys.sort(null);
		for (String key : keys) {
			var e = markers.get(key);
			boolean in = inside(v, e);
			double sx = clampX(screenX(v, e.x())), sy = clampY(screenY(v, e.z()));
			int bx = (int) sx - icon / 2 - 2, by = (int) sy - icon / 2 - 2;
			if (key.equals(hoverKey) || key.equals(lit)) {
				g.fill(bx, by, bx + icon + 4, by + icon + 4, 0x6660A5FA);
			}
			if (selection.contains(key)) {
				g.outline(bx, by, icon + 4, icon + 4, 0xFFFACC15);
			}
			drawIcon(g, e.type(), (float) sx, (float) sy, icon, e.rotation(), in ? 0xFFFFFFFF : 0x77FFFFFF);
		}
		if (boxing) {
			int x0 = (int) Math.min(boxX0, boxX1), x1 = (int) Math.max(boxX0, boxX1);
			int y0 = (int) Math.min(boxY0, boxY1), y1 = (int) Math.max(boxY0, boxY1);
			g.fill(x0, y0, x1, y1, 0x3360A5FA);
			g.outline(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0), 0xCC60A5FA);
		}
		if (isHovered() && menu == null) {
			String pos = "X " + fmt(worldX(v, mouseX)) + "  Z " + fmt(worldZ(v, mouseY))
				+ (selection.size() > 1 ? "  ·  " + selection.size() + " selected" : "");
			int tw = font.width(pos);
			g.fill(x + 2, y + s - 12, x + tw + 6, y + s - 2, 0xAA000000);
			g.text(font, pos, x + 4, y + s - 11, 0xFFE2E8F0);
		}

		if (menu != null) {
			int w = menuWidth(font, menu);
			int h = menu.size() * MENU_ROW + 4;
			g.fill(menuX, menuY, menuX + w, menuY + h, 0xF00F172A);
			g.outline(menuX, menuY, w, h, 0xFF475569);
			int hi = menuIndex(mouseX, mouseY);
			for (int i = 0; i < menu.size(); i++) {
				int ry = menuY + 2 + i * MENU_ROW;
				if (menu.get(i).action() == null && !menu.get(i).label().isEmpty()) {
					g.text(font, menu.get(i).label(), menuX + 6, ry + 2, menu.get(i).color());
					continue;
				}
				if (menu.get(i).action() == null) {
					g.fill(menuX + 4, ry + MENU_ROW / 2, menuX + w - 4, ry + MENU_ROW / 2 + 1, 0xFF475569);
					continue;
				}
				if (i == hi) g.fill(menuX + 1, ry, menuX + w - 1, ry + MENU_ROW, 0xFF334155);
				g.text(font, menu.get(i).label(), menuX + 6, ry + 2, menu.get(i).color());
				String hint = menu.get(i).keys();
				if (hint != null) de.cubenation.itemstudio.ui.HelpText.drawKeys(g, font, hint, menuX + w - 5 - de.cubenation.itemstudio.ui.HelpText.keysWidth(font, hint), ry);
			}
		}
		renderHoverInfo(g, font, v, mouseX, mouseY, gs);
	}

	private void renderHoverInfo(GuiGraphicsExtractor g, Font font, View v, int mouseX, int mouseY, List<Ghost> gs) {
		var mouse = Minecraft.getInstance().mouseHandler;
		boolean held = mouse.isLeftPressed() || mouse.isRightPressed();
		String hoverId = hoverKey != null ? hoverKey : hoverGhost >= 0 ? GHOST_PREFIX + hoverGhost : null;
		if (hoverId == null || held || !Objects.equals(hoverId, tipKey)) {
			tipKey = held ? null : hoverId;
			tipSince = System.currentTimeMillis();
		}
		if (menu != null || tipKey == null || held || System.currentTimeMillis() - tipSince <= 200) return;
		if (tipKey.startsWith(GHOST_PREFIX) && hoverGhost >= 0 && hoverGhost < gs.size()) {
			Ghost gh = gs.get(hoverGhost);
			List<Component> tip = new ArrayList<>();
			tip.add(Component.literal("Only on the server's map").withStyle(ChatFormatting.GOLD));
			tip.add(Component.literal(Choices.pretty(Choices.shortId(typeId(gh.d().type()))))
				.append(gh.d().name().map(n -> Component.literal(" \u201c").append(n).append("\u201d")).orElse(Component.empty()))
				.withStyle(ChatFormatting.GRAY));
			tip.add(Component.literal("about X " + fmt(gh.wx()) + "  Z " + fmt(gh.wz())).withStyle(ChatFormatting.GRAY));
			String why = isLive(gh.d().type()) ? "A player, item frame or banner in the world, or left over from an older version of this item."
				: "Left over from an older version of this item. The server keeps such markers until it restarts.";
			de.cubenation.itemstudio.ui.HelpText.show(g, font, tip, "> " + why + "\nRight-click: Copy it onto the item", 190, mouseX, mouseY);
			return;
		}
		if (!markers.containsKey(tipKey)) return;
		var e = markers.get(tipKey);
		List<Component> tip = new ArrayList<>();
		tip.add(Component.literal(tipKey));
		tip.add(Component.literal(Choices.pretty(Choices.shortId(typeId(e)))).withStyle(ChatFormatting.GRAY));
		tip.add(Component.literal("X " + fmt(e.x()) + "  Z " + fmt(e.z()) + "  ↻ " + fmt(e.rotation()) + "°").withStyle(ChatFormatting.GRAY));
		if (!inside(v, e)) tip.add(Component.literal("Outside the map: not shown in game").withStyle(ChatFormatting.GOLD));
		de.cubenation.itemstudio.ui.HelpText.show(g, font, tip,
			"Drag: Move it\nWheel: Turn it\nCtrl + Click: Select more (or drag a box)\nRight-click: More options", mouseX, mouseY);
	}

	private static String fmt(double d) {
		return d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
