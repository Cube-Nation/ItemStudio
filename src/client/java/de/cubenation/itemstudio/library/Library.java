package de.cubenation.itemstudio.library;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Dynamic;
import de.cubenation.itemstudio.ItemStudio;
import de.cubenation.itemstudio.ui.CountWheel;
import de.cubenation.itemstudio.SyncHandler;
import de.cubenation.itemstudio.mixin.HotbarAccessor;
import de.cubenation.itemstudio.ui.SlotBoard;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The item library: saved item stacks in named folders, kept in {@code config/itemstudio-library.json} across sessions
 * and servers. A folder is a grid nine wide in which every item keeps its place, so a row doubles as a hotbar and a whole
 * folder as a kit. {@link #unsorted()} takes items saved without choosing a folder.
 * {@link #vanilla()} is a live view of the nine vanilla saved hotbars: they stay in vanilla's own file.
 * <p>
 * Stacks are stored as SNBT with plain ids, never as live values, so the library works on every server. An item the
 * current server doesn't know is kept as it is and shown as unavailable.
 * <p>
 * Folders are addressed by id and cell index, never by object: {@link #undo} replaces all objects.
 */
public final class Library {
	public static final int COLS = 9;
	private static final long UNSORTED = 1;
	/** A row shown above every folder in earlier versions; its items move to the unsorted ones. */
	private static final long PINNED = 2;
	private static final long VANILLA = -1;
	private static final int VANILLA_ROWS = 9;
	/** The folder made when a vanilla hotbar is first replaced; a usual one with this name in earlier versions. */
	private static final long REPLACED_ID = -2;
	private static final String REPLACED = "Replaced hotbars";
	/** Replaced hotbars older than this are deleted when the game starts. */
	public static final int REPLACED_DAYS = 30;
	private static final int MAX_VERSIONS = 10;
	private static final int MAX_UNDO = 20;
	/** Highest cell index accepted from a file or the clipboard. */
	private static final int MAX_CELL = COLS * 500;
	private static final String EXPORT_PREFIX = "itemstudio-folder:1:";
	private static final String ITEM_PREFIX = "itemstudio-item:1:";
	/**
	 * An exported folder or item in a longer text; a terminal or chat may have broken it into several
	 * lines (an item id on the next line has no capital letters or digits up to its end, so it stays one of its own).
	 */
	private static final java.util.regex.Pattern SHARED = java.util.regex.Pattern.compile(
		"itemstudio-(?:folder|item):1:[A-Za-z0-9+/]++(?:\\r?\\n(?=[a-z/]*[A-Z0-9+=])[A-Za-z0-9+/]++)*+={0,2}");
	private static final Gson GSON = new GsonBuilder().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("itemstudio-library.json");

	private static Data data;
	/** Registries the cached stacks were decoded with (a server switch decodes them again). */
	private static HolderLookup.Provider decodedWith;
	private static int generation;
	private static final Deque<Undo> UNDO = new ArrayDeque<>();
	/** What was undone, until the next change. */
	private static final Deque<Undo> REDO = new ArrayDeque<>();
	private static boolean backedUp;

	/** The vanilla hotbars as a folder, never part of {@link #data}, and the raw rows it was read from. */
	private static final Folder HOTBARS = new Folder();
	private static final List<?>[] HOTBAR_ROWS = new List<?>[VANILLA_ROWS];
	private static boolean hotbarsBackedUp;
	/** Why the vanilla hotbars couldn't be changed last, or null. */
	private static String hotbarsProblem;

	/** hotbars: changed places of the vanilla hotbars, each with its item before and after ("": empty). */
	private record Undo(String label, String json, Map<Integer, String[]> hotbars) {
	}

	/** An earlier state of an item, kept when it is edited or replaced. */
	public static final class Version {
		public String item = "";
		public long at;
	}

	public static final class Item {
		/** The stack as SNBT (item id, count, components). */
		String item = "";
		/** Free search words, only for finding the item. */
		public String words = "";
		public long at;
		/** Server or world it was saved on. */
		public String origin = "";
		/** Earlier versions, newest first. */
		public List<Version> old = new ArrayList<>();

		private transient int decoded;
		private transient ItemStack stack;
		private transient String error;
		private transient String text;
	}

	public static final class Folder {
		public long id;
		public String name = "";
		/** SNBT of the icon; empty: a plain folder. */
		String icon = "";
		/** Name of a dye color; empty: the usual folder color. */
		String color = "";
		/** One or two letters on the folder; empty: those of the name. */
		String letters = "";
		public boolean archived;
		TreeMap<Integer, Item> cells = new TreeMap<>();
		TreeMap<Integer, String> rows = new TreeMap<>();

		private transient Item iconItem;

		public String letters() {
			return letters.isEmpty() ? firstTwo(name) : letters;
		}

		public Item get(int cell) {
			return cells.get(cell);
		}

		public int size() {
			return cells.size();
		}

		/** Rows in use (up to the last item or row name). */
		public int rowCount() {
			int last = cells.isEmpty() ? 0 : cells.lastKey() / COLS + 1;
			return Math.max(last, rows.isEmpty() ? 0 : rows.lastKey() + 1);
		}

		public boolean rowEmpty(int row) {
			return cells.subMap(row * COLS, (row + 1) * COLS).isEmpty();
		}

		public String rowName(int row) {
			return rows.getOrDefault(row, "");
		}
	}

	private static final class Data {
		int version = 2;
		long nextId = 3;
		long active = UNSORTED;
		/** Folders were called shelves in the first files. */
		@com.google.gson.annotations.SerializedName("shelves")
		List<Folder> folders = new ArrayList<>();
	}

	/** A cell of a folder. */
	public record Ref(long folder, int cell) {
		public Item item() {
			Folder s = byId(folder);
			return s == null ? null : s.get(cell);
		}
	}

	private Library() {
	}

	// ---------------------------------------------------------------- storage

	private static Data data() {
		if (data == null) load();
		return data;
	}

	public static void load() {
		data = null;
		boolean first = !Files.exists(FILE);
		if (!first) {
			try {
				JsonObject json = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
				if (!json.has("version") || json.get("version").getAsInt() < 2) {
					Files.copy(FILE, FILE.resolveSibling("itemstudio-library.v1.json"), StandardCopyOption.REPLACE_EXISTING);
					data = LibraryMigration.fromV1(json);
				} else {
					data = GSON.fromJson(json, Data.class);
				}
			} catch (IOException | RuntimeException e) {
				ItemStudio.LOGGER.error("Could not read the item library {}", FILE, e);
				try {
					// keep the broken file, never overwrite it with an empty library
					Files.copy(FILE, FILE.resolveSibling("itemstudio-library.broken.json"), StandardCopyOption.REPLACE_EXISTING);
				} catch (IOException ignored) {
				}
			}
		}
		if (data == null) data = new Data();
		tidy(data);
		if (first) addStart();
	}

	/**
	 * A folder for players who open the library for the first time: items that say what they are for, and a hotbar to load.
	 * Made only while there is no file, so it doesn't come back once deleted.
	 */
	private static void addStart() {
		Folder s = create("Start here");
		s.color = "lime";
		s.letters = "Hi";
		s.rows.put(0, "Point at these");
		s.rows.put(1, "A hotbar to try");
		String[][] tips = {
			{"apple", "Click me", "Click another place to move me,", "or your inventory to get a copy."},
			{"writable_book", "Right-click me", "Edit an item, give it search words,", "go back to earlier versions."},
			{"chest", "Place your items here", "The library keeps a copy", "for every world and server."},
			{"arrow", "Rows are hotbars", "Green arrow: load the row.", "Blue arrow: save your hotbar.", "Row number: more."},
			{"lava_bucket", "Done? Delete this folder", "Right-click it on the left.", "Ctrl + Z brings it back."},
		};
		for (int i = 0; i < tips.length; i++) {
			StringBuilder lore = new StringBuilder();
			for (int l = 2; l < tips[i].length; l++) lore.append(l == 2 ? "" : ",").append("{text:\"").append(tips[i][l]).append("\",color:\"gray\",italic:0b}");
			put(s, i, tips[i][0], 1, ",components:{\"minecraft:custom_name\":{text:\"" + tips[i][1] + "\",color:\"aqua\",italic:0b},\"minecraft:lore\":[" + lore + "]}");
		}
		String[] blocks = {"stone_bricks", "stone_brick_stairs", "stone_brick_slab", "stone_brick_wall", "spruce_planks", "spruce_stairs", "glass", "lantern"};
		for (int i = 0; i < blocks.length; i++) put(s, COLS + i, blocks[i], 64, "");
		data.active = s.id;
	}

	private static void put(Folder s, int cell, String id, int count, String components) {
		Item i = new Item();
		i.item = "{count:" + count + ",id:\"minecraft:" + id + "\"" + components + "}";
		s.cells.put(cell, i);
	}

	/** Fills in whatever is missing after reading (hand-edited files, new fields). */
	private static void tidy(Data d) {
		if (d.folders == null) d.folders = new ArrayList<>();
		d.folders.removeIf(java.util.Objects::isNull);
		long max = 2;
		for (Folder s : d.folders) {
			tidy(s);
			max = Math.max(max, s.id);
		}
		Folder unsorted = d.folders.stream().filter(s -> s.id == UNSORTED).findFirst().orElse(null);
		if (unsorted == null) {
			unsorted = new Folder();
			unsorted.id = UNSORTED;
			d.folders.addFirst(unsorted);
		}
		unsorted.name = "Unsorted";
		for (Folder s : List.copyOf(d.folders)) {
			if (s.id != PINNED) continue;
			for (Item i : s.cells.values()) unsorted.cells.put(free(unsorted, 0), i);
			d.folders.remove(s);
		}
		if (d.folders.stream().noneMatch(Library::isReplaced)) {
			d.folders.stream().filter(s -> s.name.equals(REPLACED)).findFirst().ifPresent(s -> {
				if (d.active == s.id) d.active = REPLACED_ID;
				s.id = REPLACED_ID;
				s.icon = "";
				s.archived = false;
			});
		}
		d.folders.stream().filter(Library::isReplaced).forEach(s -> expire(s, System.currentTimeMillis()));
		d.nextId = Math.max(d.nextId, max + 1);
		generation++;
	}

	/** Days until a replaced hotbar is deleted (it goes at the next start of the game after that), or -1 if it stays. */
	public static int daysLeft(Folder s, int row, long now) {
		long day = 86_400_000L;
		long newest = 0;
		for (Item i : s.cells.subMap(row * COLS, (row + 1) * COLS).values()) {
			if (i.at <= 0) return -1;
			newest = Math.max(newest, i.at);
		}
		return (int) Math.max(0, Math.ceilDiv(newest + REPLACED_DAYS * day - now, day));
	}

	/** Deletes the rows that have no days left. */
	public static void expire(Folder s, long now) {
		TreeMap<Integer, Item> cells = new TreeMap<>();
		TreeMap<Integer, String> rows = new TreeMap<>();
		int to = 0;
		for (int row = 0; row < s.rowCount(); row++) {
			int first = row * COLS;
			var items = s.cells.subMap(first, first + COLS);
			if (daysLeft(s, row, now) == 0) continue;
			for (var e : items.entrySet()) cells.put(e.getKey() - first + to * COLS, e.getValue());
			if (s.rows.containsKey(row)) rows.put(to, s.rows.get(row));
			to++;
		}
		s.cells = cells;
		s.rows = rows;
	}

	private static void tidy(Folder s) {
		if (s.name == null || s.name.isBlank()) s.name = "Folder";
		if (s.icon == null) s.icon = "";
		if (s.color == null) s.color = "";
		s.letters = s.letters == null ? "" : firstTwo(s.letters);
		if (s.cells == null) s.cells = new TreeMap<>();
		if (s.rows == null) s.rows = new TreeMap<>();
		s.rows.entrySet().removeIf(e -> e.getValue() == null || e.getKey() < 0 || e.getKey() >= MAX_CELL / COLS);
		s.cells.entrySet().removeIf(e -> e.getValue() == null || e.getValue().item == null || e.getValue().item.isEmpty()
			|| e.getKey() < 0 || e.getKey() >= MAX_CELL);
		for (Item i : s.cells.values()) {
			if (i.words == null) i.words = "";
			if (i.origin == null) i.origin = "";
			if (i.old == null) i.old = new ArrayList<>();
			i.old.removeIf(v -> v == null || v.item == null);
		}
	}

	public static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			if (!backedUp && Files.exists(FILE)) {
				// the state before this session, in case something goes wrong
				Files.copy(FILE, FILE.resolveSibling("itemstudio-library.backup.json"), StandardCopyOption.REPLACE_EXISTING);
			}
			backedUp = true;
			String json = GSON.toJson(data());
			Path tmp = FILE.resolveSibling("itemstudio-library.json.tmp");
			Files.writeString(tmp, json);
			try {
				Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (IOException busy) {
				// Windows refuses the replace while something (virus scanner, indexer) has the file open: write it directly
				Files.writeString(FILE, json);
				Files.deleteIfExists(tmp);
			}
		} catch (IOException e) {
			ItemStudio.LOGGER.error("Could not save the item library {}", FILE, e);
		}
	}

	/** Every change goes through here: it can be undone and is written right away. */
	private static void change(String label, Runnable change) {
		String json = GSON.toJson(data());
		TreeMap<Integer, String> before = raw(vanilla());
		change.run();
		TreeMap<Integer, String> after = raw(HOTBARS);
		Map<Integer, String[]> hotbars = new TreeMap<>();
		for (int cell = 0; cell < VANILLA_ROWS * COLS; cell++) {
			String a = before.getOrDefault(cell, "");
			String b = after.getOrDefault(cell, "");
			if (!a.equals(b)) hotbars.put(cell, new String[]{a, b});
		}
		if (!hotbars.isEmpty()) {
			Map<Integer, String> write = new TreeMap<>();
			hotbars.forEach((cell, x) -> write.put(cell, x[1]));
			writeVanilla(write);
		}
		UNDO.addFirst(new Undo(label, json, hotbars));
		REDO.clear();
		while (UNDO.size() > MAX_UNDO) UNDO.removeLast();
		save();
	}

	/** An error of the last change to tell the player instead of its result, or null. */
	public static String takeProblem() {
		String p = hotbarsProblem;
		hotbarsProblem = null;
		return p;
	}

	/** What {@link #undo} would take back (e.g. "delete Torch"), or null. */
	public static String undoLabel() {
		return UNDO.isEmpty() ? null : UNDO.peekFirst().label;
	}

	/** Ends a message about a change that takes something away; the library shows its undo bar instead. */
	static final String UNDO_HINT = " (Ctrl + Z: undo)";

	/** Identifies the last change, null if there is none to undo. */
	static Object lastChange() {
		return UNDO.peekFirst();
	}

	/** Takes back the last change of this session; returns what it was, or null. */
	public static String undo() {
		return step(UNDO, REDO);
	}

	/** Does the last undone change again; returns what it was, or null. */
	public static String redo() {
		return step(REDO, UNDO);
	}

	/** Goes back to the first state in {@code from} and puts the way back into {@code to}. */
	private static String step(Deque<Undo> from, Deque<Undo> to) {
		settle();
		if (from.isEmpty()) return null;
		Undo u = from.removeFirst();
		String current = GSON.toJson(data());
		long active = data().active;
		data = GSON.fromJson(u.json, Data.class);
		tidy(data);
		data.active = active;
		save();
		TreeMap<Integer, String> now = raw(vanilla());
		Map<Integer, String> write = new TreeMap<>();
		Map<Integer, String[]> back = new TreeMap<>();
		u.hotbars.forEach((cell, x) -> {
			// a place saved over with vanilla's own keys since then stays as it is
			if (now.getOrDefault(cell, "").equals(x[1])) {
				write.put(cell, x[0]);
				back.put(cell, new String[]{x[1], x[0]});
			} else hotbarsProblem = "Hotbar " + (cell / COLS + 1) + " was saved again since then and stays as it is.";
		});
		if (!write.isEmpty()) writeVanilla(write);
		to.addFirst(new Undo(u.label, current, back));
		return u.label;
	}

	/** Empties the library (tests). */
	public static void clear() {
		data = new Data();
		tidy(data);
		UNDO.clear();
		REDO.clear();
	}

	// ---------------------------------------------------------------- vanilla hotbars

	/** Minecraft's nine saved hotbars, one per row; changes are written to them right away. */
	public static Folder vanilla() {
		HOTBARS.id = VANILLA;
		HOTBARS.name = "Vanilla Hotbars";
		var manager = Minecraft.getInstance().getHotbarManager();
		for (int row = 0; row < VANILLA_ROWS; row++) {
			List<Dynamic<?>> raw = ((HotbarAccessor) manager.get(row)).itemstudio$items();
			// every save, ours or vanilla's, puts in a new list
			if (raw == HOTBAR_ROWS[row]) continue;
			HOTBAR_ROWS[row] = raw;
			HOTBARS.rows.put(row, "Hotbar " + (row + 1));
			for (int i = 0; i < COLS; i++) {
				HOTBARS.cells.remove(row * COLS + i);
				Tag tag = i < raw.size() ? raw.get(i).convert(NbtOps.INSTANCE).getValue() : null;
				if (!(tag instanceof CompoundTag stack) || stack.isEmpty()) continue;
				Item item = new Item();
				item.item = stack.toString();
				HOTBARS.cells.put(row * COLS + i, item);
			}
		}
		return HOTBARS;
	}

	public static boolean isVanilla(Folder s) {
		return s.id == VANILLA;
	}

	private static TreeMap<Integer, String> raw(Folder s) {
		TreeMap<Integer, String> out = new TreeMap<>();
		s.cells.forEach((cell, i) -> out.put(cell, i.item));
		return out;
	}

	/** Writes only these places ("": empty), so stacks unknown to this server or version stay as they are. */
	private static void writeVanilla(Map<Integer, String> cells) {
		Path file = FabricLoader.getInstance().getGameDir().resolve("hotbar.nbt");
		if (!hotbarsBackedUp && Files.exists(file)) {
			try {
				// vanilla shows a file it can't read as empty; writing would lose what is in it
				NbtIo.read(file);
				// the state before this session, in case something goes wrong
				Files.copy(file, FILE.resolveSibling("itemstudio-hotbar.backup.nbt"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException | RuntimeException e) {
				ItemStudio.LOGGER.error("Could not read or back up the saved hotbars, they stay as they are", e);
				hotbarsProblem = "Could not change the vanilla hotbars: hotbar.nbt can't be read.";
				java.util.Arrays.fill(HOTBAR_ROWS, null);
				vanilla();
				return;
			}
		}
		hotbarsBackedUp = true;
		var manager = Minecraft.getInstance().getHotbarManager();
		for (int row = 0; row < VANILLA_ROWS; row++) {
			HotbarAccessor bar = (HotbarAccessor) manager.get(row);
			List<Dynamic<?>> raw = new ArrayList<>(bar.itemstudio$items());
			boolean changed = false;
			for (int i = 0; i < COLS && i < raw.size(); i++) {
				String snbt = cells.get(row * COLS + i);
				if (snbt == null) continue;
				try {
					raw.set(i, new Dynamic<>(NbtOps.INSTANCE, snbt.isEmpty() ? new CompoundTag() : TagParser.parseCompoundFully(snbt)));
					changed = true;
				} catch (Exception e) {
					ItemStudio.LOGGER.error("Could not save an item in hotbar {}", row + 1, e);
				}
			}
			if (changed) bar.itemstudio$setItems(List.copyOf(raw));
		}
		manager.save();
		// vanilla fills its tab of saved hotbars only when it is opened
		if (Minecraft.getInstance().gui.screen() instanceof HotbarTab creative) creative.itemstudio$refreshHotbars();
		// what was really stored, without earlier versions and the like
		vanilla();
	}

	// ---------------------------------------------------------------- stacks

	private static HolderLookup.Provider registries() {
		Minecraft mc = Minecraft.getInstance();
		return mc.level == null ? null : mc.level.registryAccess();
	}

	private static void decode(Item i) {
		HolderLookup.Provider reg = registries();
		if (reg != decodedWith) {
			decodedWith = reg;
			generation++;
		}
		if (i.stack != null && i.decoded == generation) return;
		i.decoded = generation;
		i.text = null;
		i.error = null;
		i.stack = ItemStack.EMPTY;
		if (reg == null) return;
		try {
			var res = ItemStack.CODEC.parse(reg.createSerializationContext(NbtOps.INSTANCE), TagParser.parseCompoundFully(i.item));
			i.stack = res.result().orElse(ItemStack.EMPTY);
			i.error = res.error().map(e -> plain(e.message())).orElse(null);
		} catch (Exception e) {
			i.error = String.valueOf(e.getMessage());
		}
	}

	private static final java.util.regex.Pattern UNKNOWN = java.util.regex.Pattern.compile(
		"(?:Failed to get element (\\S+) from registry \\S+?:(\\S+)|Unknown registry key in ResourceKey\\[\\S+ / \\S+?:([^\\]]+)]: (\\S+)).*", java.util.regex.Pattern.DOTALL);

	/** The game's error text without the data it repeats at the end, and shorter for ids this server doesn't have. */
	private static String plain(String error) {
		var m = UNKNOWN.matcher(error);
		if (m.matches()) {
			return "Unknown " + (m.group(2) != null ? m.group(2) : m.group(3)).replace('_', ' ') + ": " + (m.group(1) != null ? m.group(1) : m.group(4));
		}
		int input = error.indexOf(" missed input");
		// the same reason can come more than once
		return String.join("; ", new java.util.LinkedHashSet<>(List.of((input > 0 ? error.substring(0, input) : error).split("; "))));
	}

	/** Why an item with this data can't be used on this server, or null. */
	public static String problem(CompoundTag data) {
		HolderLookup.Provider reg = registries();
		if (reg == null) return null;
		try {
			return ItemStack.CODEC.parse(reg.createSerializationContext(NbtOps.INSTANCE), data).error().map(e -> plain(e.message())).orElse(null);
		} catch (RuntimeException e) {
			return String.valueOf(e.getMessage());
		}
	}

	/** The item's stack for the current server (don't change it); EMPTY if it can't be read here. */
	public static ItemStack stack(Item i) {
		if (i == null) return ItemStack.EMPTY;
		decode(i);
		return i.stack;
	}

	/** Why the item can't be used on this server, or null. */
	public static String error(Item i) {
		decode(i);
		return i.error;
	}

	public static String name(Item i) {
		ItemStack s = stack(i);
		return s.isEmpty() ? itemId(i) : s.getHoverName().getString();
	}

	/** The item id as stored (also when it can't be read here). */
	public static String itemId(Item i) {
		int at = i.item.indexOf("id:\"");
		int end = at < 0 ? -1 : i.item.indexOf('"', at + 4);
		return end < 0 ? "?" : i.item.substring(at + 4, end);
	}

	private static String encode(ItemStack stack) {
		HolderLookup.Provider reg = registries();
		if (reg == null || stack.isEmpty()) return null;
		return ItemStack.CODEC.encodeStart(reg.createSerializationContext(NbtOps.INSTANCE), stack).result().map(Tag::toString).orElse(null);
	}

	private static Item item(ItemStack stack) {
		String snbt = encode(stack);
		if (snbt == null) return null;
		Item i = new Item();
		i.item = snbt;
		i.at = System.currentTimeMillis();
		i.origin = origin();
		return i;
	}

	/** Where an item was saved: the world, or the server's name or address. Never part of an export. */
	private static String origin() {
		Minecraft mc = Minecraft.getInstance();
		var server = mc.getCurrentServer();
		if (server != null) return serverLabel(server.name, server.isRealm() ? "" : server.ip);
		return mc.getSingleplayerServer() != null ? mc.getSingleplayerServer().getWorldData().getLevelName() : "";
	}

	/** The name given to the server, or its address if the name was left as Minecraft suggests it. */
	public static String serverLabel(String name, String address) {
		return isDefaultName(name) ? address.replaceFirst(":25565$", "") : name;
	}

	/**
	 * Minecraft's own name for a new server ("Minecraft Server", in the game's language or English) says nothing.
	 * Compared by its letters only: the server list keeps names of older versions, which had another hyphen in German.
	 */
	public static boolean isDefaultName(String name) {
		if (name == null || name.isBlank()) return true;
		String letters = letters(name);
		return letters.equals("minecraftserver")
			|| letters.equals(letters(net.minecraft.network.chat.Component.translatable("selectServer.defaultName").getString()));
	}

	private static String letters(String name) {
		return name.replaceAll("[\\s\\p{Pd}]+", "").toLowerCase(java.util.Locale.ROOT);
	}

	// ---------------------------------------------------------------- folders

	/** All folders in order, first the {@link #fixed} ones: unsorted items, vanilla hotbars, replaced hotbars if any. */
	public static List<Folder> folders() {
		List<Folder> out = new ArrayList<>(data().folders);
		Folder replaced = byId(REPLACED_ID);
		if (replaced != null) out.remove(replaced);
		// empty, it is only there as long as it is open
		if (replaced != null && replaced.rowCount() == 0 && data().active != REPLACED_ID) replaced = null;
		int at = out.indexOf(unsorted()) + 1;
		out.add(at, vanilla());
		if (replaced != null) out.add(at + 1, replaced);
		return out;
	}

	public static Folder byId(long id) {
		if (id == VANILLA) return vanilla();
		for (Folder s : data().folders) {
			if (s.id == id) return s;
		}
		return null;
	}

	public static Folder unsorted() {
		return byId(UNSORTED);
	}

	/** The mod's own folders can't be renamed or archived, and only the replaced hotbars can be deleted. */
	public static boolean fixed(Folder s) {
		return s.id == UNSORTED || isVanilla(s) || isReplaced(s);
	}

	public static boolean isReplaced(Folder s) {
		return s.id == REPLACED_ID;
	}

	/** The folder shown last, remembered across sessions. */
	public static Folder active() {
		Folder s = byId(data().active);
		return s == null ? unsorted() : s;
	}

	public static void activate(long id) {
		if (data().active == id) return;
		data().active = id;
		save();
	}

	/** Stack chosen as the icon of the folder, or EMPTY. */
	public static ItemStack icon(Folder s) {
		if (!s.icon.isEmpty()) {
			if (s.iconItem == null || !s.iconItem.item.equals(s.icon)) {
				s.iconItem = new Item();
				s.iconItem.item = s.icon;
			}
			return stack(s.iconItem);
		}
		return ItemStack.EMPTY;
	}

	private static Folder create(String name) {
		Folder s = new Folder();
		s.id = data().nextId++;
		String base = name == null || name.isBlank() ? "Folder" : name.trim();
		String unique = base;
		for (int n = 2; hasName(unique); n++) unique = base + " " + n;
		s.name = unique;
		data().folders.add(s);
		return s;
	}

	private static boolean hasName(String name) {
		return data().folders.stream().anyMatch(s -> s.name.equalsIgnoreCase(name));
	}

	/** Adds a folder with these stacks at the same places (nine per row) and opens it. */
	public static Folder newFolder(String name, List<ItemStack> stacks) {
		Folder[] out = new Folder[1];
		change("new folder", () -> {
			out[0] = create(name);
			for (int i = 0; i < stacks.size(); i++) {
				Item item = item(stacks.get(i));
				if (item != null) out[0].cells.put(i, item);
			}
			data().active = out[0].id;
		});
		return out[0];
	}

	public static void rename(Folder s, String name) {
		if (!name.isBlank() && !fixed(s)) change("rename " + s.name, () -> s.name = name.trim());
	}

	private static String firstTwo(String text) {
		String t = text.trim();
		return t.substring(0, t.offsetByCodePoints(0, Math.min(2, t.codePointCount(0, t.length())))).trim();
	}

	/** Color and letters of the plain folder, which replaces an item as its icon. */
	public static void setLook(Folder s, String color, String letters) {
		if (fixed(s)) return;
		change("look of " + s.name, () -> {
			s.color = color;
			s.letters = firstTwo(letters);
			s.icon = "";
		});
	}

	public static void setIcon(Folder s, Item i) {
		change("icon of " + s.name, () -> s.icon = i.item);
	}

	/** EMPTY: back to the plain folder. */
	public static void setIcon(Folder s, ItemStack stack) {
		String snbt = encode(stack);
		change("icon of " + s.name, () -> s.icon = snbt == null ? "" : snbt);
	}

	public static void setArchived(Folder s, boolean archived) {
		if (!fixed(s)) change((archived ? "archive " : "unarchive ") + s.name, () -> s.archived = archived);
	}

	public static Folder duplicate(Folder s) {
		Folder[] out = new Folder[1];
		change("duplicate " + s.name, () -> {
			Folder copy = GSON.fromJson(GSON.toJson(s), Folder.class);
			tidy(copy);
			out[0] = create(s.name);
			out[0].icon = copy.icon;
			out[0].color = copy.color;
			out[0].letters = copy.letters;
			out[0].cells = copy.cells;
			out[0].rows = copy.rows;
			// names only for the hotbars that hold something
			if (isVanilla(s)) copy.rows.keySet().removeIf(copy::rowEmpty);
			data().active = out[0].id;
		});
		return out[0];
	}

	/** Moves the folder among the visible ones. */
	public static void moveFolder(Folder s, int by) {
		List<Folder> visible = folders().stream().filter(x -> !fixed(x) && x.archived == s.archived).toList();
		int to = visible.indexOf(s) + by;
		if (fixed(s) || to < 0 || to >= visible.size()) return;
		change("move " + s.name, () -> Collections.swap(data().folders, data().folders.indexOf(s), data().folders.indexOf(visible.get(to))));
	}

	public static void deleteFolder(Folder s) {
		if (!fixed(s)) change("delete folder " + s.name, () -> data().folders.remove(s));
	}

	// ---------------------------------------------------------------- items

	/** First free cell from {@code from} on. */
	private static int free(Folder s, int from) {
		int i = from;
		while (s.cells.containsKey(i)) i++;
		return i;
	}

	private static boolean room(Folder s, int cell) {
		return cell < (isVanilla(s) ? VANILLA_ROWS * COLS : MAX_CELL);
	}

	/** Message of a save; {@code ref} is null if nothing is in the folder. */
	public record Saved(Ref ref, String message, boolean error) {
	}

	/** Saves a copy at the first free place, unless the folder already has exactly this stack. */
	public static Saved add(Folder s, ItemStack stack) {
		int at = cellOf(s, stack);
		return at >= 0 ? new Saved(new Ref(s.id, at), "Already in " + s.name, false) : addAt(s, 0, stack);
	}

	/** True if the folder already has exactly this stack. */
	public static boolean has(Folder s, ItemStack stack) {
		return cellOf(s, stack) >= 0;
	}

	private static int cellOf(Folder s, ItemStack stack) {
		String snbt = encode(stack);
		for (Map.Entry<Integer, Item> e : s.cells.entrySet()) {
			if (e.getValue().item.equals(snbt)) return e.getKey();
		}
		return -1;
	}

	/** Saves a copy at the cell, or at the next free one after it. */
	public static Saved addAt(Folder s, int cell, ItemStack stack) {
		Item i = item(stack);
		if (i == null) return new Saved(null, "This item can't be saved.", true);
		int at = free(s, cell);
		if (isVanilla(s) && cell > 0 && at / COLS != cell / COLS) return new Saved(null, s.rowName(cell / COLS) + " has no free place after this one.", true);
		if (!room(s, at)) at = free(s, 0);
		if (!room(s, at)) return new Saved(null, s.name + " is full.", true);
		int target = at;
		String name = stack.getHoverName().getString();
		change("save " + name, () -> s.cells.put(target, i));
		return new Saved(new Ref(s.id, target), "Saved in " + (isVanilla(s) ? s.rowName(target / COLS) : s.name) + ": " + name, false);
	}

	/** Moves an item; an occupied target swaps places. */
	public static void move(Ref from, Ref to) {
		Folder a = byId(from.folder);
		Folder b = byId(to.folder);
		if (a == null || b == null || from.equals(to) || a.get(from.cell) == null || !room(b, to.cell)) return;
		change("move " + name(a.get(from.cell)), () -> {
			Item moved = a.cells.remove(from.cell);
			Item other = b.cells.remove(to.cell);
			b.cells.put(to.cell, moved);
			if (other != null) a.cells.put(from.cell, other);
		});
	}

	/** Moves an item to the first free place of another folder; out of the vanilla hotbars it is copied, their keys still give it. */
	public static Result moveTo(Ref from, Folder to) {
		return moveTo(from, to, 0);
	}

	/** The same with the cell to go to, or the next free one after it. */
	public static Result moveTo(Ref from, Folder to, int cell) {
		int at = free(to, cell);
		if (!room(to, at)) at = free(to, 0);
		int target = at;
		Item i = from.item();
		if (i == null || from.folder == to.id) return new Result("Already in " + to.name, false);
		if (!room(to, at)) return new Result(to.name + " is full.", true);
		if (from.folder != VANILLA) {
			move(from, new Ref(to.id, target));
			return new Result("Moved to " + to.name, false);
		}
		change("copy " + name(i), () -> to.cells.put(target, copy(i)));
		return new Result("Copied to " + to.name, false);
	}

	public static boolean isUnsorted(Folder s) {
		return s.id == UNSORTED;
	}

	/** Cells of Unsorted whose item (in any count) is in one of your folders too. */
	private static List<Integer> sorted() {
		List<Integer> out = new ArrayList<>();
		for (Map.Entry<Integer, Item> e : unsorted().cells.entrySet()) {
			ItemStack stack = stack(e.getValue());
			boolean found = data().folders.stream().filter(s -> !fixed(s)).flatMap(s -> s.cells.values().stream())
				.anyMatch(i -> i.item.equals(e.getValue().item) || !stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, stack(i)));
			if (found) out.add(e.getKey());
		}
		return out;
	}

	public static int sortedCount() {
		return sorted().size();
	}

	/** Leaves only what is in none of your folders. */
	public static void removeSorted() {
		List<Integer> cells = sorted();
		if (!cells.isEmpty()) change("remove sorted items", () -> unsorted().cells.keySet().removeAll(cells));
	}

	public static void clearUnsorted() {
		change("empty Unsorted", () -> {
			unsorted().cells.clear();
			unsorted().rows.clear();
		});
	}

	public static void delete(Ref ref) {
		Folder s = byId(ref.folder);
		Item i = ref.item();
		if (i == null) return;
		change("delete " + name(i), () -> s.cells.remove(ref.cell));
		SlotBoard.remember(stack(i).copy());
	}

	public static void setWords(Ref ref, String words) {
		Item i = ref.item();
		if (i == null) return;
		change("keywords of " + name(i), () -> {
			i.words = words.trim();
			i.text = null;
		});
	}

	private static void put(Item i, String snbt) {
		Version v = new Version();
		v.item = i.item;
		v.at = i.at;
		i.old.addFirst(v);
		while (i.old.size() > MAX_VERSIONS) i.old.removeLast();
		i.item = snbt;
		i.at = System.currentTimeMillis();
		i.origin = origin();
		i.stack = null;
	}

	/**
	 * Replaces the item, keeping its earlier version. Returns the other places that hold exactly the replaced stack
	 * (see {@link #replaceAll}).
	 */
	public static List<Ref> replace(Ref ref, ItemStack stack) {
		Item i = ref.item();
		String snbt = encode(stack);
		if (i == null || snbt == null || snbt.equals(i.item)) return List.of();
		String before = i.item;
		change("edit " + name(i), () -> put(i, snbt));
		List<Ref> same = new ArrayList<>();
		for (Folder s : folders()) {
			s.cells.forEach((cell, x) -> {
				if (x != i && x.item.equals(before)) same.add(new Ref(s.id, cell));
			});
		}
		return same;
	}

	/** The stored data of an item, also of one this server doesn't know; null if it can't be read. */
	public static CompoundTag data(Item i) {
		try {
			return TagParser.parseCompoundFully(i.item);
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
			return null;
		}
	}

	/** Replaces the stored data, keeping the earlier version; says if the item can be used on this server now. */
	public static Result repair(Ref ref, CompoundTag data) {
		Item i = ref.item();
		String snbt = data.toString();
		if (i == null || snbt.equals(i.item)) return new Result("Nothing changed", false);
		change("repair " + name(i), () -> put(i, snbt));
		// vanilla's hotbars are read again after a change
		Item now = ref.item();
		return now == null || stack(now).isEmpty() ? new Result("Saved, but still not available on this server", true)
			: new Result("Repaired: " + name(now) + (now.old.isEmpty() ? "" : ". The earlier version is kept"), false);
	}

	public static void replaceAll(List<Ref> refs, ItemStack stack) {
		String snbt = encode(stack);
		if (snbt == null) return;
		change("edit " + refs.size() + " copies", () -> {
			for (Ref r : refs) {
				if (r.item() != null) put(r.item(), snbt);
			}
		});
	}

	private static final CountWheel WHEEL = new CountWheel();
	/** The item whose count is being scrolled: already shown, but saved (and undone) as one change when the wheel rests. */
	private static Ref counting;
	private static String countingItem;
	private static int count;
	private static long countedAt;
	/** The last count change and its item. */
	private static Undo countChange;
	private static Ref countChangeOf;

	/** Ctrl + wheel over an item changes its count, up to its stack size; false if there is nothing to change here. */
	public static boolean countWheel(Ref ref, double scrollY) {
		Item i = ref == null ? null : ref.item();
		if (i == null || isReplaced(byId(ref.folder())) || stack(i).isEmpty()) return false;
		ItemStack shown = shown(ref, i);
		int limit = CountWheel.limit(shown, 99);
		int next = WHEEL.step(shown.getCount(), limit, true, scrollY);
		if (!ref.equals(counting)) settle();
		counting = ref;
		countingItem = i.item;
		count = next;
		countedAt = System.currentTimeMillis();
		return true;
	}

	/** The wheel still turns after changing a count (e.g. Ctrl was let go first): that must not scroll the rows. */
	static boolean justCounted() {
		return System.currentTimeMillis() - countedAt < 250;
	}

	/** The stack as it is drawn, with the count that is being scrolled. */
	static ItemStack shown(Ref ref, Item i) {
		ItemStack st = stack(i);
		return counting != null && counting.equals(ref) && i.item.equals(countingItem) ? st.copyWithCount(count) : st;
	}

	/** Saves a scrolled count now, before anything else happens to the item. */
	public static void settle() {
		Ref ref = counting;
		counting = null;
		Item i = ref == null ? null : ref.item();
		// replaced in the meantime (vanilla's own keys)
		if (i == null || !i.item.equals(countingItem) || stack(i).getCount() == count) return;
		String snbt = encode(stack(i).copyWithCount(count));
		if (snbt == null) return;
		// scrolling on at the same item, with nothing else changed in between, stays one change
		Undo before = countChange != null && UNDO.peekFirst() == countChange && ref.equals(countChangeOf) ? UNDO.removeFirst() : null;
		change("count of " + name(i), () -> {
			i.item = snbt;
			i.stack = null;
		});
		if (before != null) {
			Map<Integer, String[]> hotbars = new TreeMap<>(before.hotbars);
			UNDO.removeFirst().hotbars.forEach((cell, x) -> hotbars.merge(cell, x, (a, b) -> new String[]{a[0], b[1]}));
			UNDO.addFirst(new Undo(before.label, before.json, hotbars));
		}
		countChange = UNDO.peekFirst();
		countChangeOf = ref;
	}

	/** Every client tick, so a scrolled count is also saved when the screen is closed right after. */
	public static void tick() {
		if (counting != null && System.currentTimeMillis() - countedAt > 300) settle();
	}

	/** Goes back to an earlier version; the current one becomes an earlier version itself. */
	public static void restore(Ref ref, int version) {
		Item i = ref.item();
		if (i == null || version >= i.old.size()) return;
		change("restore " + name(i), () -> put(i, i.old.remove(version).item));
	}

	/** The components that differ between an earlier version and the item now, e.g. "lore, damage". */
	public static String difference(Item i, Version v) {
		try {
			CompoundTag a = TagParser.parseCompoundFully(i.item);
			CompoundTag b = TagParser.parseCompoundFully(v.item);
			TreeSet<String> out = new TreeSet<>();
			for (String key : List.of("id", "count")) {
				if (!java.util.Objects.equals(a.get(key), b.get(key))) out.add(key);
			}
			CompoundTag ca = a.getCompoundOrEmpty("components");
			CompoundTag cb = b.getCompoundOrEmpty("components");
			TreeSet<String> keys = new TreeSet<>(ca.keySet());
			keys.addAll(cb.keySet());
			for (String key : keys) {
				if (!java.util.Objects.equals(ca.get(key), cb.get(key))) out.add(key.replace("minecraft:", ""));
			}
			return String.join(", ", out);
		} catch (Exception e) {
			return "";
		}
	}

	// ---------------------------------------------------------------- search

	private static String text(Item i) {
		decode(i);
		if (i.text == null) {
			StringBuilder sb = new StringBuilder(itemId(i)).append(' ').append(i.words).append(' ');
			describe(sb, i.stack, 0);
			// ids of plugins and models are found too
			var custom = i.stack.get(DataComponents.CUSTOM_DATA);
			if (custom != null) sb.append(custom).append(' ');
			i.text = sb.toString().toLowerCase(Locale.ROOT);
		}
		return i.text;
	}

	/** Name, id and lore of the stack and of everything inside it. */
	private static void describe(StringBuilder sb, ItemStack s, int depth) {
		if (s.isEmpty()) return;
		sb.append(s.getHoverName().getString()).append(' ').append(s.getItemName().getString()).append(' ')
			.append(BuiltInRegistries.ITEM.getKey(s.getItem()).getPath()).append(' ');
		var lore = s.get(DataComponents.LORE);
		if (lore != null) for (Component line : lore.lines()) sb.append(line.getString()).append(' ');
		if (depth >= 2) return;
		var box = s.get(DataComponents.CONTAINER);
		if (box != null) box.nonEmptyItemCopyStream().forEach(x -> describe(sb, x, depth + 1));
		var bundle = s.get(DataComponents.BUNDLE_CONTENTS);
		if (bundle != null) bundle.itemCopies().forEach(x -> describe(sb, x, depth + 1));
	}

	/**
	 * Items matching every word in their name, id, lore, contents, keywords, or the name of their folder or row, in folder
	 * order; archived folders last.
	 */
	public static List<Ref> find(String query) {
		String[] words = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
		List<Ref> out = new ArrayList<>();
		List<Ref> archived = new ArrayList<>();
		for (Folder s : folders()) {
			String folder = " " + s.name.toLowerCase(Locale.ROOT) + " ";
			s.cells.forEach((cell, i) -> {
				String hay = text(i) + folder + s.rowName(cell / COLS).toLowerCase(Locale.ROOT);
				for (String w : words) {
					if (!hay.contains(w)) return;
				}
				(s.archived ? archived : out).add(new Ref(s.id, cell));
			});
		}
		out.addAll(archived);
		return out;
	}

	// ---------------------------------------------------------------- rows and kits

	private static List<ItemStack> hotbar() {
		Minecraft mc = Minecraft.getInstance();
		List<ItemStack> out = new ArrayList<>();
		if (mc.player != null) {
			for (int i = 0; i < COLS; i++) out.add(mc.player.getInventory().getItem(i).copy());
		}
		return out;
	}

	/** Your inventory as a kit: the three main rows, then the hotbar. */
	public static List<ItemStack> inventory() {
		Minecraft mc = Minecraft.getInstance();
		List<ItemStack> out = new ArrayList<>();
		if (mc.player != null) {
			for (int i = COLS; i < Inventory.INVENTORY_SIZE; i++) out.add(mc.player.getInventory().getItem(i).copy());
			out.addAll(hotbar());
		}
		return out;
	}

	/** Puts your hotbar into the row, replacing what is there. */
	public static Result saveHotbar(Folder s, int row) {
		if (!room(s, (row + 1) * COLS - 1)) return new Result(s.name + " is full.", true);
		List<ItemStack> now = hotbar();
		if (now.stream().allMatch(ItemStack::isEmpty)) return new Result("Your hotbar is empty.", true);
		for (ItemStack stack : now) {
			if (!stack.isEmpty() && encode(stack) == null) return new Result(stack.getHoverName().getString() + " can't be saved.", true);
		}
		boolean[] kept = {false};
		change("save hotbar", () -> {
			if (isVanilla(s)) kept[0] = keep(row, now.stream().map(Library::encode).map(x -> x == null ? "" : x).toList());
			for (int i = 0; i < COLS; i++) s.cells.remove(row * COLS + i);
			fill(s, row, now);
		});
		return new Result("Saved your hotbar to " + rowTitle(s, row) + kept(kept[0]), false);
	}

	/** Name of the row, or its number. */
	public static String rowTitle(Folder s, int row) {
		return s.rowName(row).isEmpty() ? "row " + (row + 1) : s.rowName(row);
	}

	/** Your hotbar as it would be saved, for a preview. */
	public static ItemStack hotbar(int i) {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null ? ItemStack.EMPTY : mc.player.getInventory().getItem(i);
	}

	private static String kept(boolean kept) {
		return kept ? ". The old one is in \"" + REPLACED + "\"" : UNDO_HINT;
	}

	/**
	 * Before a vanilla hotbar is replaced: puts it into its own folder, unless it is the same as the new one or some folder
	 * already has that row. Call inside {@link #change}.
	 */
	private static boolean keep(int row, List<String> replacement) {
		List<String> old = rowItems(vanilla(), row);
		if (vanilla().rowEmpty(row) || old.equals(replacement)) return false;
		for (Folder s : data().folders) {
			for (int r = 0; r < s.rowCount(); r++) if (rowItems(s, r).equals(old)) return false;
		}
		Folder to = byId(REPLACED_ID);
		if (to == null) {
			to = create(REPLACED);
			to.id = REPLACED_ID;
			to.name = REPLACED;
		}
		if (!room(to, (to.rowCount() + 1) * COLS - 1)) return false;
		// the newest on top
		int at = 0;
		if (to.rowCount() > 0) shift(to, at, 1);
		for (int i = 0; i < COLS; i++) {
			Item item = vanilla().get(row * COLS + i);
			if (item != null) to.cells.put(at * COLS + i, copy(item));
		}
		to.rows.put(at, vanilla().rowName(row) + ", " + java.time.LocalDate.now());
		return true;
	}

	/** Vanilla's own key is about to save your hotbar over this one. */
	public static void beforeVanillaSave(int row) {
		if (row < 0 || row >= VANILLA_ROWS || registries() == null) return;
		List<String> now = hotbar().stream().map(Library::encode).map(x -> x == null ? "" : x).toList();
		String json = GSON.toJson(data());
		if (!keep(row, now)) return;
		UNDO.addFirst(new Undo("keep replaced hotbar", json, Map.of()));
		REDO.clear();
		save();
	}

	private static List<String> rowItems(Folder s, int row) {
		List<String> out = new ArrayList<>();
		for (int i = 0; i < COLS; i++) {
			Item item = s.get(row * COLS + i);
			out.add(item == null ? "" : item.item);
		}
		return out;
	}

	/** Moves the row to the end of another folder; out of the vanilla hotbars it is copied. */
	public static Result moveRow(Folder from, int row, Folder to) {
		if (isVanilla(from)) return copyRow(from, row, to, to.rowCount());
		int target = to.rowCount();
		if (!room(to, (target + 1) * COLS - 1)) return new Result(to.name + " is full.", true);
		change("move row", () -> {
			for (int i = 0; i < COLS; i++) {
				Item item = from.cells.remove(row * COLS + i);
				if (item != null) to.cells.put(target * COLS + i, item);
			}
			if (!from.rowName(row).isEmpty()) to.rows.put(target, from.rowName(row));
			shift(from, row, -1);
		});
		return new Result("Moved to " + to.name + UNDO_HINT, false);
	}

	/** Your hotbar as {@link #loadRow} would leave it. */
	public static List<ItemStack> loaded(Folder s, int row) {
		List<ItemStack> out = new ArrayList<>();
		for (int i = 0; i < COLS; i++) {
			Item item = s.get(row * COLS + i);
			ItemStack stack = stack(item);
			out.add(item != null && stack.isEmpty() ? hotbar(i) : sendable(stack));
		}
		return out;
	}

	/** Copies the whole row over another one, also with items this server doesn't know. */
	public static Result copyRow(Folder from, int row, Folder to, int target) {
		if (!room(to, (target + 1) * COLS - 1)) return new Result(to.name + " is full.", true);
		boolean[] kept = {false};
		change("copy row", () -> {
			if (isVanilla(to)) kept[0] = keep(target, rowItems(from, row));
			for (int i = 0; i < COLS; i++) {
				Item item = from.get(row * COLS + i);
				to.cells.remove(target * COLS + i);
				if (item != null) to.cells.put(target * COLS + i, copy(item));
			}
			if (!isVanilla(to) && !isVanilla(from) && !from.rowName(row).isEmpty()) to.rows.put(target, from.rowName(row));
		});
		return new Result("Copied to " + (isVanilla(to) ? rowTitle(to, target) : to.name) + kept(kept[0]), false);
	}

	/** The number of the vanilla hotbar a replaced one was (0–8), or -1 if its row was renamed. */
	public static int replacedFrom(Folder s, int row) {
		var m = java.util.regex.Pattern.compile("Hotbar ([1-9])(, .*)?").matcher(s.rowName(row));
		return isReplaced(s) && m.matches() ? Integer.parseInt(m.group(1)) - 1 : -1;
	}

	/** Puts a replaced hotbar back to where it was; what is there now is kept in its stead. */
	public static Result restore(int row, int target) {
		Folder from = byId(REPLACED_ID);
		if (from == null || row >= from.rowCount()) return new Result("Nothing to restore.", true);
		boolean[] kept = {false};
		change("restore hotbar " + (target + 1), () -> {
			List<Item> items = new ArrayList<>();
			for (int i = 0; i < COLS; i++) items.add(from.cells.remove(row * COLS + i));
			shift(from, row, -1);
			kept[0] = keep(target, items.stream().map(i -> i == null ? "" : i.item).toList());
			for (int i = 0; i < COLS; i++) {
				vanilla().cells.remove(target * COLS + i);
				if (items.get(i) != null) vanilla().cells.put(target * COLS + i, copy(items.get(i)));
			}
		});
		return new Result("Restored hotbar " + (target + 1) + (kept[0] ? ", kept the one it replaced" : "") + UNDO_HINT, false);
	}

	public static void emptyReplaced() {
		Folder s = byId(REPLACED_ID);
		if (s != null) change("empty " + s.name, () -> {
			s.cells.clear();
			s.rows.clear();
		});
	}

	private static Item copy(Item i) {
		Item copy = new Item();
		copy.item = i.item;
		copy.words = i.words;
		copy.at = System.currentTimeMillis();
		copy.origin = i.origin;
		return copy;
	}

	/** Swaps two rows with their names (the vanilla hotbars keep their numbers). */
	public static void swapRows(Folder s, int a, int b) {
		if (a == b || a < 0 || b < 0 || !room(s, (Math.max(a, b) + 1) * COLS - 1)) return;
		change("move row", () -> {
			for (int i = 0; i < COLS; i++) {
				Item x = s.cells.remove(a * COLS + i);
				Item y = s.cells.remove(b * COLS + i);
				if (x != null) s.cells.put(b * COLS + i, x);
				if (y != null) s.cells.put(a * COLS + i, y);
			}
			if (isVanilla(s)) return;
			String x = s.rows.remove(a);
			String y = s.rows.remove(b);
			if (x != null) s.rows.put(b, x);
			if (y != null) s.rows.put(a, y);
		});
	}

	/** Deletes the items of a row; the row stays. */
	public static void clearRow(Folder s, int row) {
		change("clear row", () -> {
			for (int i = 0; i < COLS; i++) {
				Item item = s.cells.remove(row * COLS + i);
				if (item != null) SlotBoard.remember(stack(item).copy());
			}
		});
	}

	private static void fill(Folder s, int row, List<ItemStack> stacks) {
		for (int i = 0; i < COLS && i < stacks.size(); i++) {
			Item item = item(stacks.get(i));
			if (item != null) s.cells.put(row * COLS + i, item);
		}
	}

	public static void nameRow(Folder s, int row, String name) {
		change("name row", () -> {
			if (name.isBlank()) s.rows.remove(row);
			else s.rows.put(row, name.trim());
		});
	}

	/** Inserts an empty row ({@code by} = 1) at {@code row}, or removes that row with its items ({@code by} = -1). */
	public static void shiftRows(Folder s, int row, int by) {
		if (by > 0 && !room(s, (s.rowCount() + 1) * COLS - 1)) return;
		change(by > 0 ? "insert row" : "delete row", () -> shift(s, row, by));
	}

	private static void shift(Folder s, int row, int by) {
		TreeMap<Integer, Item> cells = new TreeMap<>();
		s.cells.forEach((cell, i) -> {
			int r = cell / COLS;
			if (by < 0 && r == row) SlotBoard.remember(stack(i).copy());
			else cells.put(r >= row ? cell + by * COLS : cell, i);
		});
		TreeMap<Integer, String> rows = new TreeMap<>();
		s.rows.forEach((r, name) -> {
			if (by > 0 || r != row) rows.put(r >= row ? r + by : r, name);
		});
		s.cells = cells;
		s.rows = rows;
	}

	/** Result text for the player. */
	public record Result(String message, boolean error) {
	}

	private static Result refuse(Minecraft mc) {
		return mc.player == null || mc.level == null || !SyncHandler.canWriteInventory(mc)
			? new Result("Taking items out needs Creative mode or OP.", true) : null;
	}

	/** Copy of the stack in a size that can be sent (at most 99). */
	private static ItemStack sendable(ItemStack stack) {
		return stack.copyWithCount(Math.min(99, stack.getCount()));
	}

	/**
	 * Makes your hotbar look like the row, empty places too, as loading a vanilla hotbar does. Your own items move into
	 * the inventory while there is room, then to the recently deleted ones.
	 */
	public static Result loadRow(Folder s, int row) {
		Minecraft mc = Minecraft.getInstance();
		Result no = refuse(mc);
		if (no != null) return no;
		if (s.rowEmpty(row)) return new Result("This row is empty.", true);
		int missing = 0;
		int moved = 0;
		int trashed = 0;
		// collected first: with /item (OP in Survival) the inventory changes only after the server answers
		Deque<Integer> free = new ArrayDeque<>();
		for (int i = COLS; i < Inventory.INVENTORY_SIZE; i++) if (mc.player.getInventory().getItem(i).isEmpty()) free.add(i);
		for (int i = 0; i < COLS; i++) {
			Item item = s.get(row * COLS + i);
			ItemStack stack = stack(item);
			if (item != null && stack.isEmpty()) {
				missing++;
				continue;
			}
			ItemStack old = mc.player.getInventory().getItem(i).copy();
			if (ItemStack.matches(old, sendable(stack))) continue;
			// your own item moves to a free slot first; copies of saved items would only fill the inventory
			boolean keep = !old.isEmpty() && !free.isEmpty() && !saved(old);
			if (keep) {
				SyncHandler.ApplyResult r = SyncHandler.putIntoInventory(mc, free.poll(), old.copy(), mc.level.registryAccess());
				if (!r.success()) return new Result(r.message(), true);
				moved++;
			}
			SyncHandler.ApplyResult r = SyncHandler.putIntoInventory(mc, i, sendable(stack), mc.level.registryAccess());
			if (!r.success()) return new Result(r.message(), true);
			if (!keep && !old.isEmpty()) {
				SlotBoard.remember(old);
				trashed++;
			}
		}
		return new Result("Loaded " + rowTitle(s, row)
			+ (moved == 0 ? "" : ". Moved " + moved + (moved == 1 ? " item" : " items") + " into your inventory")
			+ (trashed == 0 ? "" : ". " + trashed + " replaced: see the trash can") + missing(missing), missing > 0);
	}

	/** True if the library holds the same stack, so it can be had again any time. */
	private static boolean saved(ItemStack stack) {
		for (Ref ref : find("")) if (ItemStack.matches(stack(ref.item()), stack)) return true;
		return false;
	}

	private static String missing(int n) {
		return n == 0 ? "" : " (" + n + " not available on this server)";
	}

	/** Gives every item of the folder into free inventory slots, never replacing anything. */
	public static Result giveAll(Folder s) {
		Minecraft mc = Minecraft.getInstance();
		Result no = refuse(mc);
		if (no != null) return no;
		// collected first: with /item (OP in Survival) the inventory changes only after the server answers
		Deque<Integer> free = new ArrayDeque<>();
		for (int i = COLS; i < Inventory.INVENTORY_SIZE; i++) if (mc.player.getInventory().getItem(i).isEmpty()) free.add(i);
		for (int i = 0; i < COLS; i++) if (mc.player.getInventory().getItem(i).isEmpty()) free.add(i);
		int given = 0;
		int full = 0;
		int missing = 0;
		for (Item item : s.cells.values()) {
			ItemStack stack = stack(item);
			if (stack.isEmpty()) {
				missing++;
			} else if (free.isEmpty()) {
				full++;
			} else {
				SyncHandler.ApplyResult r = SyncHandler.putIntoInventory(mc, free.poll(), sendable(stack), mc.level.registryAccess());
				if (!r.success()) return new Result(r.message(), true);
				given++;
			}
		}
		return new Result("Gave " + given + " item(s) of " + s.name + (full > 0 ? ", no room for " + full : "") + missing(missing), full + missing > 0);
	}

	// ---------------------------------------------------------------- sharing

	/** The folder as one line of text for the clipboard, without earlier versions and where items came from. */
	public static String export(Folder s) {
		Folder copy = GSON.fromJson(GSON.toJson(s), Folder.class);
		tidy(copy);
		copy.id = 0;
		copy.archived = false;
		for (Item i : copy.cells.values()) {
			i.old.clear();
			i.origin = "";
		}
		return EXPORT_PREFIX + pack(copy);
	}

	/** One item with its search words, like {@link #export(Folder)}. */
	public static String export(Item i) {
		Item copy = new Item();
		copy.item = i.item;
		copy.words = i.words;
		copy.at = i.at;
		return ITEM_PREFIX + pack(copy);
	}

	private static String pack(Object value) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (GZIPOutputStream zip = new GZIPOutputStream(out)) {
			zip.write(GSON.toJson(value).getBytes(StandardCharsets.UTF_8));
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		return Base64.getEncoder().encodeToString(out.toByteArray());
	}

	private static <T> T unpack(String text, Class<T> type) {
		try (GZIPInputStream zip = new GZIPInputStream(new ByteArrayInputStream(Base64.getMimeDecoder().decode(text)))) {
			// a limit, so a crafted text can't fill the memory
			byte[] bytes = zip.readNBytes(16 << 20);
			if (zip.read() >= 0) return null;
			return GSON.fromJson(new String(bytes, StandardCharsets.UTF_8), type);
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	/** folder: the one to show, null if nothing was added. */
	public record Imported(Folder folder, String message) {
	}

	/**
	 * Adds whatever the text holds: a shared folder, a shared item, a /give command or an item as in commands; also
	 * several of them, one per line. Items go into {@code to}.
	 */
	public static Imported importAny(String text, Folder to) {
		String t = text == null ? "" : text.strip();
		if (t.startsWith("\uFEFF")) t = t.substring(1);
		List<Item> items = new ArrayList<>();
		List<String> folders = new ArrayList<>();
		int failed = 0;
		// shared folders and items first, whatever is around them on their lines (quotes, a chat name, …)
		List<String> shared = new ArrayList<>();
		String rest = SHARED.matcher(t).replaceAll(m -> {
			shared.add(m.group());
			return "\0";
		});
		for (String s : shared) {
			if (s.startsWith(EXPORT_PREFIX)) {
				folders.add(s);
				continue;
			}
			Item i = readItem(s);
			if (i != null) items.add(i);
			else failed++;
		}
		Item whole = shared.isEmpty() ? readItem(t) : null;
		if (whole != null) {
			items.add(whole);
		} else {
			for (String line : rest.lines().map(String::strip).filter(l -> !l.isEmpty() && l.indexOf('\0') < 0).limit(5000).toList()) {
				Item i = readItem(line);
				if (i != null) items.add(i);
				else failed++;
			}
		}
		Folder last = null;
		int added = 0;
		for (String f : folders) {
			Folder in = importText(f);
			if (in == null) failed++;
			else {
				last = in;
				added++;
			}
		}
		int[] put = new int[1];
		if (!items.isEmpty()) {
			change(items.size() == 1 ? "import " + name(items.getFirst()) : "import " + items.size() + " items", () -> {
				for (Item i : items) {
					int at = free(to, 0);
					if (!room(to, at)) break;
					to.cells.put(at, i);
					put[0]++;
				}
			});
			if (last == null && put[0] > 0) last = to;
			failed += items.size() - put[0];
		}
		if (last == null) return new Imported(null, "No folder or item found in that text.");
		List<String> parts = new ArrayList<>();
		if (added > 0) parts.add(added == 1 ? "folder " + last.name : added + " folders");
		if (put[0] > 0) parts.add((put[0] == 1 ? name(items.getFirst()) : put[0] + " items") + " to " + to.name);
		return new Imported(last, "Added " + String.join(", ", parts) + (failed > 0 ? " (" + failed + " could not be read)" : ""));
	}

	private static Item readItem(String t) {
		if (t.startsWith(ITEM_PREFIX)) {
			Item i = unpack(t.substring(ITEM_PREFIX.length()), Item.class);
			if (i == null || i.item == null || i.item.isEmpty()) return null;
			if (i.words == null) i.words = "";
			i.origin = "";
			i.old = new ArrayList<>();
			return i;
		}
		HolderLookup.Provider reg = registries();
		if (reg == null || t.isEmpty()) return null;
		String command = t.replaceFirst("^/?(minecraft:)?give\\s+(@\\w(\\[[^\\]]*])?|\\S+)\\s+", "");
		try {
			var reader = new com.mojang.brigadier.StringReader(command);
			var input = new net.minecraft.commands.arguments.item.ItemParser(reg).parse(reader);
			String rest = command.substring(reader.getCursor()).strip();
			int count = rest.isEmpty() ? 1 : Integer.parseInt(rest);
			ItemStack stack = input.createItemStack(1);
			stack.setCount(Math.max(1, Math.min(count, Math.max(1, stack.getMaxStackSize()))));
			return item(stack);
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException e) {
			return null;
		}
	}

	/** Adds a folder from {@link #export} text and opens it; null if the text isn't one. */
	public static Folder importText(String text) {
		String t = text == null ? "" : text.trim();
		if (!t.startsWith(EXPORT_PREFIX)) return null;
		Folder read = unpack(t.substring(EXPORT_PREFIX.length()), Folder.class);
		if (read == null) return null;
		tidy(read);
		Folder[] out = new Folder[1];
		change("import " + read.name, () -> {
			out[0] = create(read.name);
			out[0].icon = read.icon;
			out[0].color = read.color;
			out[0].letters = read.letters;
			out[0].cells = read.cells;
			out[0].rows = read.rows;
			data().active = out[0].id;
		});
		return out[0];
	}

	// ---------------------------------------------------------------- earlier file format

	/** Reads the first library (one pool of tagged items plus hotbars): items go to the unsorted ones, tags become keywords. */
	private static final class LibraryMigration {
		static Data fromV1(JsonObject json) {
			Data d = new Data();
			tidy(d);
			Folder unsorted = d.folders.getFirst();
			Map<Long, Item> byId = new java.util.HashMap<>();
			int cell = 0;
			for (JsonElement el : array(json, "entries")) {
				JsonObject o = el.getAsJsonObject();
				Item i = new Item();
				i.item = o.get("item").getAsString();
				List<String> words = new ArrayList<>();
				for (JsonElement tag : array(o, "tags")) words.add(tag.getAsString());
				if (o.has("favorite") && o.get("favorite").getAsBoolean()) words.add("favorite");
				if (o.has("note") && !o.get("note").getAsString().isBlank()) words.add(o.get("note").getAsString());
				i.words = String.join(" ", words);
				i.at = o.has("added") ? o.get("added").getAsLong() : 0;
				unsorted.cells.put(cell++, i);
				if (o.has("id")) byId.put(o.get("id").getAsLong(), i);
			}
			Folder bars = new Folder();
			bars.id = d.nextId++;
			bars.name = "Hotbars";
			// hotbars as nine numbered rows of entry ids, later as named rows with their own items
			int number = 0;
			for (JsonElement row : array(json, "hotbars")) {
				number++;
				List<String> items = new ArrayList<>();
				for (JsonElement id : row.getAsJsonArray()) {
					Item i = byId.get(id.getAsLong());
					items.add(i == null ? "" : i.item);
				}
				row(bars, "Hotbar " + number, items);
			}
			for (JsonElement el : array(json, "sets")) {
				List<String> items = new ArrayList<>();
				for (JsonElement i : array(el.getAsJsonObject(), "items")) items.add(i.isJsonNull() ? "" : i.getAsString());
				row(bars, el.getAsJsonObject().get("name").getAsString(), items);
			}
			if (!bars.cells.isEmpty()) d.folders.add(bars);
			return d;
		}

		private static void row(Folder s, String name, List<String> items) {
			int row = s.rowCount();
			boolean any = false;
			for (int i = 0; i < Math.min(COLS, items.size()); i++) {
				if (items.get(i).isEmpty()) continue;
				Item item = new Item();
				item.item = items.get(i);
				s.cells.put(row * COLS + i, item);
				any = true;
			}
			if (any) s.rows.put(row, name);
		}

		private static Iterable<JsonElement> array(JsonObject o, String key) {
			return o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : List.of();
		}
	}
}
