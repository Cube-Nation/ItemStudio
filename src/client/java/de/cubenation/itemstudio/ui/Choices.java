package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Ready-made option lists for dropdowns (enums, built-in and dynamic registries, tags).
 */
public final class Choices {
	private static List<RegistrySearchList.Entry> itemCache;
	private static List<RegistrySearchList.Entry> blockCache;

	private Choices() {
	}

	public static <E extends Enum<E> & StringRepresentable> List<RegistrySearchList.Entry> ofEnum(E[] values) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (E e : values) {
			out.add(RegistrySearchList.Entry.of(e.getSerializedName(), pretty(e.getSerializedName())));
		}
		return out;
	}

	public static <E extends Enum<E> & StringRepresentable> E findEnum(E[] values, String id, E fallback) {
		for (E e : values) {
			if (e.getSerializedName().equals(id)) {
				return e;
			}
		}
		return fallback;
	}

	public static List<RegistrySearchList.Entry> mobEffects() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (Identifier id : BuiltInRegistries.MOB_EFFECT.keySet()) {
			MobEffect eff = BuiltInRegistries.MOB_EFFECT.getValue(id);
			if (eff != null) {
				out.add(RegistrySearchList.Entry.ofColor(id.toString(), eff.getDisplayName().getString(), eff.getColor()));
			}
		}
		out.sort((a, b) -> a.displayName().compareToIgnoreCase(b.displayName()));
		return out;
	}

	/**
	 * You first, then the real players in the tab list. Entry id = "name|uuid".
	 * Tab-list plugins fill the list with placeholder rows and NPC plugins add fake players; they are skipped:
	 * a real account has a valid Minecraft name and a version 4 (online mode) or version 3 (offline mode) UUID.
	 */
	public static List<RegistrySearchList.Entry> onlinePlayers() {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		java.util.Set<java.util.UUID> seen = new java.util.HashSet<>();
		if (mc.player != null) {
			var me = mc.player;
			out.add(RegistrySearchList.Entry.of(me.getName().getString() + "|" + me.getUUID(),
				me.getName().getString() + "  (you)"));
			seen.add(me.getUUID());
		}
		if (mc.getConnection() != null) {
			List<net.minecraft.client.multiplayer.PlayerInfo> infos = new ArrayList<>(mc.getConnection().getOnlinePlayers());
			infos.sort(java.util.Comparator.comparing(pi -> pi.getProfile().name(), String.CASE_INSENSITIVE_ORDER));
			for (var pi : infos) {
				var prof = pi.getProfile();
				if (!isRealPlayer(prof.name(), prof.id()) || !seen.add(prof.id())) continue;
				out.add(RegistrySearchList.Entry.of(prof.name() + "|" + prof.id(), prof.name()));
			}
		}
		return out;
	}

	private static final java.util.regex.Pattern PLAYER_NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_]{1,16}");

	private static boolean isRealPlayer(String name, java.util.UUID id) {
		return name != null && id != null && PLAYER_NAME.matcher(name).matches() && (id.version() == 4 || id.version() == 3);
	}

	/** Sound options: pickers given this list open the Sound Studio (waveform and preview) instead of a plain list. */
	public static final class SoundList extends ArrayList<RegistrySearchList.Entry> {
	}

	public static List<RegistrySearchList.Entry> sounds() {
		List<RegistrySearchList.Entry> out = new SoundList();
		for (Identifier id : BuiltInRegistries.SOUND_EVENT.keySet()) {
			out.add(RegistrySearchList.Entry.of(id.toString(), id.getPath()));
		}
		out.sort((a, b) -> a.id().compareTo(b.id()));
		return out;
	}

	public static List<RegistrySearchList.Entry> items() {
		if (itemCache == null) {
			List<RegistrySearchList.Entry> out = new ArrayList<>();
			for (Item item : BuiltInRegistries.ITEM) {
				Identifier id = BuiltInRegistries.ITEM.getKey(item);
				ItemStack icon = new ItemStack(item);
				out.add(RegistrySearchList.Entry.ofItem(id.toString(), icon.getHoverName().getString(), icon));
			}
			itemCache = List.copyOf(out);
		}
		return itemCache;
	}

	public static List<RegistrySearchList.Entry> blocks() {
		if (blockCache == null) {
			List<RegistrySearchList.Entry> out = new ArrayList<>();
			for (Block block : BuiltInRegistries.BLOCK) {
				Identifier id = BuiltInRegistries.BLOCK.getKey(block);
				out.add(RegistrySearchList.Entry.ofItem(id.toString(), block.getName().getString(), new ItemStack(block.asItem())));
			}
			blockCache = List.copyOf(out);
		}
		return blockCache;
	}

	/** All entries of a (built-in or data-driven) registry; paintings as the list that opens the {@link PaintingPickerScreen}. */
	public static <T> List<RegistrySearchList.Entry> registry(HolderLookup.Provider registries, ResourceKey<? extends Registry<? extends T>> key) {
		List<RegistrySearchList.Entry> out = key.equals(Registries.PAINTING_VARIANT) ? new PaintingPickerScreen.PaintingList() : new ArrayList<>();
		if (registries == null) {
			return out;
		}
		@SuppressWarnings({"unchecked", "rawtypes"})
		Optional<HolderLookup.RegistryLookup<T>> lookup = (Optional) registries.lookup((ResourceKey) key);
		lookup.ifPresent(l -> l.listElements().forEach(ref -> {
			Identifier id = ref.key().identifier();
			String name = ref.value() instanceof PaintingVariant painting ? GameNames.line(painting) : pretty(id.getPath());
			// the search also finds the id and the name in the player's language
			String search = name + " " + pretty(id.getPath()) + " " + id + " " + GameNames.entry(key.identifier(), id);
			RegistrySearchList.Entry entry = new RegistrySearchList.Entry(id.toString(), name, ItemStack.EMPTY, 0, search.toLowerCase(Locale.ROOT));
			if (out instanceof PaintingPickerScreen.PaintingList paintings && ref.value() instanceof PaintingVariant p) paintings.add(entry, p);
			else out.add(entry);
		}));
		out.sort((a, b) -> a.id().compareTo(b.id()));
		return out;
	}

	/** All tags of a registry, as "#namespace:path" ids. */
	public static <T> List<RegistrySearchList.Entry> tags(HolderLookup.Provider registries, ResourceKey<? extends Registry<? extends T>> key) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		if (registries == null) {
			return out;
		}
		@SuppressWarnings({"unchecked", "rawtypes"})
		Optional<HolderLookup.RegistryLookup<T>> lookup = (Optional) registries.lookup((ResourceKey) key);
		lookup.ifPresent(l -> l.listTags().forEach(named -> {
			Identifier id = named.key().location();
			out.add(RegistrySearchList.Entry.of("#" + id, "#" + id.getPath()));
		}));
		out.sort((a, b) -> a.id().compareTo(b.id()));
		return out;
	}

	/** Options with the tags of their registry below them, for values that take either; {@link PickerScreen} filters them. */
	public static <T> List<RegistrySearchList.Entry> withTags(List<RegistrySearchList.Entry> options, HolderLookup.Provider registries,
															  ResourceKey<? extends Registry<? extends T>> key) {
		List<RegistrySearchList.Entry> out = new ArrayList<>(options);
		out.addAll(tags(registries, key));
		return out;
	}

	public static String id(Holder<?> holder) {
		return holder == null ? "" : holder.unwrapKey().map(k -> k.identifier().toString()).orElse("");
	}

	public static String shortId(Holder<?> holder) {
		return holder == null ? "—" : holder.unwrapKey().map(k -> shortId(k.identifier().toString())).orElse("custom");
	}

	public static String shortId(String id) {
		if (id.startsWith("#")) return "#" + shortId(id.substring(1));
		return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
	}

	/** "minecraft:fire_resistance" / "fire_resistance" → "Fire Resistance". */
	public static String pretty(String raw) {
		String s = shortId(raw);
		int slash = s.lastIndexOf('/');
		if (slash >= 0) {
			s = s.substring(slash + 1);
		}
		StringBuilder out = new StringBuilder();
		for (String part : s.split("[_.]")) {
			if (part.isEmpty()) continue;
			if (!out.isEmpty()) out.append(' ');
			out.append(part.substring(0, 1).toUpperCase(Locale.ROOT)).append(part.substring(1));
		}
		return out.toString();
	}
}
