package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.component.MapDecorations;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Where a map lies in the world.
 * <p>
 * The server never sends a map's centre to the client (client map data always says 0, 0): it converts every icon to map
 * coordinates itself. The centre is therefore worked out backwards from icons whose world position we also know, in
 * this order:
 * <ol>
 *   <li>our own player icon (our position is known),</li>
 *   <li>the frame icon of a loaded item frame holding this map (the frame's block is known),</li>
 *   <li>item markers the server already shows (the item has their world position),</li>
 *   <li>in singleplayer: the world's own map data, read on the server thread,</li>
 *   <li>a centre found earlier or set by the user (kept in the config, per world and map),</li>
 *   <li>a guess: the map cell holding the item's markers, or the one the player stands in.</li>
 * </ol>
 * Maps are laid out on a fixed grid ({@link #gridCenter}), which makes the backward calculation exact: a candidate is
 * only accepted when it lands on that grid.
 */
public final class MapCenters {
	/** {@code exact}: certainly right (detected or read); otherwise a guess or a user setting. */
	public record Center(double x, double z, int scale, String source, boolean exact, boolean manual) {
		public int span() {
			return 128 << scale;
		}
	}

	private static final Set<String> askedServer = new HashSet<>();

	private MapCenters() {
	}

	public static Center resolve(MapId id, MapItemSavedData data, Collection<MapDecorations.Entry> markers) {
		Minecraft mc = Minecraft.getInstance();
		ModConfig.MapCenter saved = id != null ? ModConfig.get().mapCenters.get(key(id)) : null;
		int scale = data != null ? data.scale : saved != null ? saved.scale : 0;
		if (data != null) {
			double[] c = fromPlayerIcon(data);
			String src = "from your icon on the map";
			if (c == null) {
				c = fromFrames(id, data);
				src = "from an item frame holding it";
			}
			if (c == null) {
				c = fromItemMarkers(data, markers);
				src = "from markers the server shows";
			}
			if (c != null) {
				remember(id, c[0], c[1], scale, "detected");
				return new Center(c[0], c[1], scale, src, true, false);
			}
		}
		if (id != null) askIntegratedServer(id);
		if (saved != null) {
			return switch (Objects.requireNonNullElse(saved.kind, "")) {
				case "world" -> new Center(saved.x, saved.z, scale, "read from this world", true, false);
				case "manual" -> new Center(saved.x, saved.z, scale, "set by you", false, true);
				default -> new Center(saved.x, saved.z, scale, "remembered from earlier", true, false);
			};
		}
		int span = 128 << scale;
		double[] c = markerCell(markers, span);
		if (c != null) return new Center(c[0], c[1], scale, "guessed from the markers", false, false);
		var p = mc.player;
		return new Center(gridCenter(p != null ? p.getX() : 0, span), gridCenter(p != null ? p.getZ() : 0, span), scale,
			"guessed: area around you", false, false);
	}

	// ---------------------------------------------------------------- user settings

	public static void setManual(MapId id, double x, double z, int scale) {
		if (id != null) remember(id, x, z, scale, "manual");
	}

	public static void forget(MapId id) {
		if (id != null && ModConfig.get().mapCenters.remove(key(id)) != null) ModConfig.save();
	}

	private static void remember(MapId id, double x, double z, int scale, String kind) {
		if (id == null) return;
		var map = ModConfig.get().mapCenters;
		var old = map.get(key(id));
		if (old != null && old.x == x && old.z == z && old.scale == scale && kind.equals(old.kind)) return;
		map.put(key(id), new ModConfig.MapCenter(x, z, scale, kind));
		ModConfig.save();
	}

	/** Map ids only mean something within one world or server. */
	private static String key(MapId id) {
		Minecraft mc = Minecraft.getInstance();
		String world;
		if (mc.getSingleplayerServer() != null) world = "sp:" + mc.getSingleplayerServer().getWorldData().getLevelName();
		else if (mc.getCurrentServer() != null) world = "mp:" + mc.getCurrentServer().ip;
		else world = "?";
		return world + "|" + id.id();
	}

	// ---------------------------------------------------------------- detection

	/** Centre of the map cell (as the game lays maps out) holding this world coordinate. */
	public static double gridCenter(double v, int span) {
		return Math.floor((v + 64.0) / span) * span + span / 2.0 - 64;
	}

	/**
	 * Centre implied by an icon at {@code d} that stands at world x/z, snapped to the map grid; null when it does not
	 * land on the grid (then the icon was not at that spot). The server rounds positions to half map pixels, so a
	 * little slack is allowed.
	 */
	private static double[] fit(double wx, double wz, MapDecoration d, int scale) {
		double bpp = 1 << scale;
		int span = 128 << scale;
		double cx = wx - d.x() / 2.0 * bpp, cz = wz - d.y() / 2.0 * bpp;
		double gx = gridCenter(cx, span), gz = gridCenter(cz, span);
		double err = Math.abs(gx - cx) + Math.abs(gz - cz);
		return err <= 3 * bpp + 2 ? new double[]{gx, gz, err} : null;
	}

	private static double[] fromPlayerIcon(MapItemSavedData data) {
		var player = Minecraft.getInstance().player;
		if (player == null) return null;
		double[] best = null;
		for (var d : data.getDecorations()) {
			if (!d.type().is(MapDecorationTypes.PLAYER)) continue;
			double[] c = fit(player.getX(), player.getZ(), d, data.scale);
			if (c != null && (best == null || c[2] < best[2])) best = c;
		}
		return best;
	}

	private static double[] fromFrames(MapId id, MapItemSavedData data) {
		var level = Minecraft.getInstance().level;
		if (level == null || id == null) return null;
		boolean anyFrameIcon = false;
		for (var d : data.getDecorations()) anyFrameIcon |= d.type().is(MapDecorationTypes.FRAME);
		if (!anyFrameIcon) return null;
		double[] best = null;
		for (var entity : level.entitiesForRendering()) {
			if (!(entity instanceof ItemFrame frame) || !id.equals(frame.getItem().get(DataComponents.MAP_ID))) continue;
			var pos = frame.getPos();
			for (var d : data.getDecorations()) {
				if (!d.type().is(MapDecorationTypes.FRAME)) continue;
				double[] c = fit(pos.getX(), pos.getZ(), d, data.scale);
				if (c != null && (best == null || c[2] < best[2])) best = c;
			}
		}
		return best;
	}

	/** Every pairing of an item marker with a server icon of the same type votes for a centre; most votes wins. */
	private static double[] fromItemMarkers(MapItemSavedData data, Collection<MapDecorations.Entry> markers) {
		if (markers.isEmpty()) return null;
		Map<String, double[]> found = new HashMap<>();
		Map<String, Integer> votes = new HashMap<>();
		for (var d : data.getDecorations()) {
			if (isLive(d.type())) continue;
			for (var e : markers) {
				if (!e.type().equals(d.type())) continue;
				double[] c = fit(e.x(), e.z(), d, data.scale);
				if (c == null) continue;
				String k = c[0] + "," + c[1];
				found.putIfAbsent(k, c);
				votes.merge(k, 1, Integer::sum);
			}
		}
		return votes.entrySet().stream().max(Map.Entry.comparingByValue()).map(en -> found.get(en.getKey())).orElse(null);
	}

	/** Singleplayer: the integrated server knows the real centre. Asked once per map and session. */
	private static void askIntegratedServer(MapId id) {
		Minecraft mc = Minecraft.getInstance();
		var server = mc.getSingleplayerServer();
		if (server == null || !askedServer.add(key(id))) return;
		server.execute(() -> {
			MapItemSavedData real = server.overworld().getMapData(id);
			if (real == null) return;
			int x = real.centerX, z = real.centerZ, s = real.scale;
			mc.execute(() -> remember(id, x, z, s, "world"));
		});
	}

	private static double[] markerCell(Collection<MapDecorations.Entry> markers, int span) {
		if (markers.isEmpty()) return null;
		double sx = 0, sz = 0;
		for (var e : markers) {
			sx += e.x();
			sz += e.z();
		}
		return new double[]{gridCenter(sx / markers.size(), span), gridCenter(sz / markers.size(), span)};
	}

	/** Icons the world adds by itself (players, item frames, banners), as opposed to item markers. */
	static boolean isLive(Holder<MapDecorationType> t) {
		String id = t.unwrapKey().map(k -> k.identifier().toString()).orElse("");
		return id.startsWith("minecraft:player") || id.equals("minecraft:frame") || id.endsWith("_banner");
	}
}
