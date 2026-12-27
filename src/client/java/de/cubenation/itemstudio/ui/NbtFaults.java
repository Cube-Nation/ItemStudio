package de.cubenation.itemstudio.ui;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Finds the entries that keep an item from being read. The game only gives one text for the whole item, so entries are
 * left out until it can be read; what can't be put back is at fault, and the same goes on inside of it. If leaving
 * entries out doesn't help (a required one is wrong), the entry around them counts.
 */
final class NbtFaults {
	/** Large data isn't searched to the last entry, so typing stays smooth. */
	private static final int MAX_CHECKS = 400;

	private final Function<CompoundTag, String> check;
	private final CompoundTag root;
	private final Map<String, String> found = new LinkedHashMap<>();
	private int checks;

	private NbtFaults(CompoundTag root, Function<CompoundTag, String> check) {
		this.root = root;
		this.check = check;
	}

	/** Path in {@link NbtStudioScreen} → what is wrong there. check: the error of an item, or null if it can be read. */
	static Map<String, String> find(CompoundTag item, Function<CompoundTag, String> check) {
		NbtFaults f = new NbtFaults(item.copy(), check);
		if (f.error() == null) return f.found;
		// without its id nothing can be read, so that is checked alone; any item can stand in for it
		CompoundTag only = new CompoundTag();
		if (item.contains("id")) only.put("id", item.get("id").copy());
		String id = check.apply(only);
		if (id != null) {
			f.found.put(item.contains("id") ? NbtStudioScreen.childPath("root", "id") : "root", id);
			f.root.put("id", StringTag.valueOf("minecraft:stone"));
			if (f.error() == null) return f.found;
		}
		f.search("root", f.root);
		return f.found;
	}

	private String error() {
		checks++;
		return check.apply(root);
	}

	/** The item can't be read because of something in this entry. */
	private void search(String path, Tag tag) {
		List<Object> keys = new ArrayList<>();
		Map<Object, Tag> all = new LinkedHashMap<>();
		if (tag instanceof CompoundTag c) {
			for (String k : c.keySet()) if (tag != root || !k.equals("id")) all.put(k, c.get(k));
		} else if (tag instanceof ListTag list) {
			for (int i = 0; i < list.size(); i++) all.put(i, list.get(i));
		}
		String error = error();
		keys.addAll(all.keySet());
		List<Object> out = new ArrayList<>();
		boolean readable = false;
		for (Object k : keys) {
			if (checks > MAX_CHECKS) break;
			out.add(k);
			show(tag, all, out);
			if (error() == null) {
				readable = true;
				break;
			}
		}
		if (!readable) {
			show(tag, all, List.of());
			found.put(path, error);
			return;
		}
		List<Object> faulty = new ArrayList<>(out);
		for (Object k : out) {
			faulty.remove(k);
			show(tag, all, faulty);
			if (error() != null) faulty.add(k);
		}
		for (Object k : keys) {
			if (!faulty.contains(k)) continue;
			// alone with the entries that are fine
			List<Object> others = new ArrayList<>(faulty);
			others.remove(k);
			show(tag, all, others);
			search(k instanceof Integer i ? path + "[" + i + "]" : NbtStudioScreen.childPath(path, (String) k), all.get(k));
		}
		show(tag, all, faulty);
	}

	/** Puts all entries in except these. */
	private static void show(Tag tag, Map<Object, Tag> all, List<Object> without) {
		if (tag instanceof CompoundTag c) {
			all.forEach((k, v) -> {
				if (without.contains(k)) c.remove((String) k);
				else c.put((String) k, v);
			});
		} else if (tag instanceof ListTag list) {
			list.clear();
			all.forEach((k, v) -> {
				if (!without.contains(k)) list.add(v);
			});
		}
	}
}
