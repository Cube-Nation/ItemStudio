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
	/** Language of the names in the caches. */
	private static net.minecraft.locale.Language cacheLanguage;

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
		private final java.util.Map<String, Identifier> sounds;
		/** The Sound Studio also offers how far the sound is heard; ids can then end with it, see {@link Sounds}. */
		public boolean ranged;

		public SoundList() {
			this(null);
		}

		/** @param sounds id of each option to the sound it plays, for options that are not sounds themselves; null = they are */
		SoundList(java.util.Map<String, Identifier> sounds) {
			this.sounds = sounds;
		}

		public java.util.Map<String, Identifier> sounds() {
			return sounds;
		}
	}

	/** The sound that a sound event, goat horn or music disc plays, or null. */
	public static Identifier soundOf(Object value) {
		return switch (value) {
			case net.minecraft.sounds.SoundEvent sound -> sound.location();
			case net.minecraft.world.item.Instrument horn -> horn.soundEvent().value().location();
			case net.minecraft.world.item.JukeboxSong song -> song.soundEvent().value().location();
			case null, default -> null;
		};
	}

	public static List<RegistrySearchList.Entry> sounds() {
		List<RegistrySearchList.Entry> out = new SoundList();
		for (Identifier id : BuiltInRegistries.SOUND_EVENT.keySet()) {
			out.add(RegistrySearchList.Entry.of(id.toString(), id.getPath()));
		}
		out.sort((a, b) -> a.id().compareTo(b.id()));
		return out;
	}

	/** The player can change the language while the game runs. */
	private static void checkLanguage() {
		if (cacheLanguage == net.minecraft.locale.Language.getInstance()) return;
		cacheLanguage = net.minecraft.locale.Language.getInstance();
		itemCache = null;
		blockCache = null;
	}

	public static List<RegistrySearchList.Entry> items() {
		checkLanguage();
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
		checkLanguage();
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

	/** All entries of a (built-in or data-driven) registry; some as lists that open a picker with pictures or sounds. */
	public static <T> List<RegistrySearchList.Entry> registry(HolderLookup.Provider registries, ResourceKey<? extends Registry<? extends T>> key) {
		List<RegistrySearchList.Entry> out = key.equals(Registries.PAINTING_VARIANT) ? new PaintingPickerScreen.PaintingList()
			: key.equals(Registries.INSTRUMENT) || key.equals(Registries.JUKEBOX_SONG) ? new SoundList(new java.util.HashMap<>())
			: key.equals(Registries.DAMAGE_TYPE) ? new DamagePickerScreen.DamageList() : new ArrayList<>();
		if (registries == null) {
			return out;
		}
		@SuppressWarnings({"unchecked", "rawtypes"})
		Optional<HolderLookup.RegistryLookup<T>> lookup = (Optional) registries.lookup((ResourceKey) key);
		lookup.ifPresent(l -> l.listElements().forEach(ref -> {
			Identifier id = ref.key().identifier();
			String name = ref.value() instanceof PaintingVariant painting ? GameNames.line(painting) : GameNames.of(ref);
			// the search also finds the id and the name in the player's language
			String search = name + " " + pretty(id.getPath()) + " " + id + " " + GameNames.entry(key.identifier(), id);
			@SuppressWarnings("unchecked")
			var damage = ref.value() instanceof net.minecraft.world.damagesource.DamageType ? (Holder<net.minecraft.world.damagesource.DamageType>) (Holder<?>) ref : null;
			String note = damage == null ? null : DamageInfo.effects(damage);
			RegistrySearchList.Entry entry = new RegistrySearchList.Entry(id.toString(), name, ItemStack.EMPTY, 0, (note == null ? search : search + " " + note).toLowerCase(Locale.ROOT), note);
			if (out instanceof PaintingPickerScreen.PaintingList paintings && ref.value() instanceof PaintingVariant p) paintings.add(entry, p);
			else if (out instanceof DamagePickerScreen.DamageList list) list.add(entry, damage);
			else out.add(entry);
			if (out instanceof SoundList list) list.sounds.put(entry.id(), soundOf(ref.value()));
		}));
		out.sort((a, b) -> a.displayName().compareToIgnoreCase(b.displayName()));
		return withPictures(out, registries, key);
	}

	/** Patterns and trims are picked by their pictures. */
	private static List<RegistrySearchList.Entry> withPictures(List<RegistrySearchList.Entry> entries, HolderLookup.Provider registries, ResourceKey<?> key) {
		if (key.equals(Registries.BANNER_PATTERN)) return PictureList.banners(entries, registries.lookupOrThrow(Registries.BANNER_PATTERN));
		if (key.equals(Registries.DECORATED_POT_PATTERN)) {
			var patterns = registries.lookupOrThrow(Registries.DECORATED_POT_PATTERN);
			return PictureList.potSides(entries, "patterns",
				id -> patterns.get(ResourceKey.create(Registries.DECORATED_POT_PATTERN, Identifier.parse(id))).map(p -> p.value().assetId()).orElse(null));
		}
		if (key.equals(Registries.TRIM_MATERIAL) || key.equals(Registries.TRIM_PATTERN)) return TrimPickerScreen.TrimList.sample(entries, registries, key.equals(Registries.TRIM_PATTERN));
		return entries;
	}

	private record TagCache(HolderLookup.Provider registries, net.minecraft.locale.Language language, long made, List<RegistrySearchList.Entry> tags) {
	}

	private static final java.util.Map<ResourceKey<?>, TagCache> TAGS = new java.util.HashMap<>();

	/**
	 * All tags of a registry, as "#namespace:path" ids. Kept for a few seconds: forms ask on every scroll step, and naming all members takes
	 * a while.
	 */
	public static <T> List<RegistrySearchList.Entry> tags(HolderLookup.Provider registries, ResourceKey<? extends Registry<? extends T>> key) {
		if (registries == null) return List.of();
		var language = net.minecraft.locale.Language.getInstance();
		long now = System.currentTimeMillis();
		TagCache cached = TAGS.get(key);
		if (cached == null || cached.registries() != registries || cached.language() != language || now - cached.made() > 5000) {
			cached = new TagCache(registries, language, now, List.copyOf(readTags(registries, key)));
			TAGS.put(key, cached);
		}
		return cached.tags();
	}

	private static <T> List<RegistrySearchList.Entry> readTags(HolderLookup.Provider registries, ResourceKey<? extends Registry<? extends T>> key) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		@SuppressWarnings({"unchecked", "rawtypes"})
		Optional<HolderLookup.RegistryLookup<T>> lookup = (Optional) registries.lookup((ResourceKey) key);
		lookup.ifPresent(l -> l.listTags().forEach(named -> {
			Identifier id = named.key().location();
			// what is in it, as the name alone often says little
			List<String> names = named.stream().map(GameNames::of).toList();
			String note = (named.size() > 3 ? named.size() + ": " : "") + String.join(", ", names.subList(0, Math.min(3, names.size()))) + (named.size() > 3 ? ", …" : "");
			out.add(new RegistrySearchList.Entry("#" + id, "#" + id.getPath(), ItemStack.EMPTY, 0,
				("#" + id + " " + String.join(" ", names)).toLowerCase(Locale.ROOT), names.isEmpty() ? "empty" : note,
				// up to three names are in the row already, unless they are long
				names.size() > 3 || note.length() > 30 ? "#" + id + " (" + names.size() + ")\n" + members(names, 40) : null));
		}));
		out.sort((a, b) -> a.id().compareTo(b.id()));
		return out;
	}

	/** The names in one text for a tooltip or note; only the first {@code max} of very large tags. */
	public static String members(List<String> names, int max) {
		return names.size() <= max ? String.join(", ", names) : String.join(", ", names.subList(0, max)) + " … and " + (names.size() - max) + " more";
	}

	/** Options with the tags of their registry below them, for values that take either; {@link PickerScreen} filters them. */
	public static <T> List<RegistrySearchList.Entry> withTags(List<RegistrySearchList.Entry> options, HolderLookup.Provider registries,
															  ResourceKey<? extends Registry<? extends T>> key) {
		List<RegistrySearchList.Entry> out = new ArrayList<>(options);
		out.addAll(tags(registries, key));
		return out;
	}

	/** Name to show for an entry, in the player's language if the game has one. */
	public static String name(Holder<?> holder) {
		if (holder.unwrapKey().isEmpty() && holder.value() instanceof net.minecraft.sounds.SoundEvent) return shortId(holder);
		return GameNames.of(holder);
	}

	/** {@link #name(Holder)} by id; "#tag" stays as it is, unknown ids give a readable form of the id. */
	public static <T> String name(HolderLookup.Provider registries, ResourceKey<? extends Registry<? extends T>> key, String id) {
		if (id.startsWith("#")) return shortId(id);
		Identifier parsed = Identifier.tryParse(id);
		if (registries == null || parsed == null) return pretty(id);
		@SuppressWarnings({"unchecked", "rawtypes"})
		Optional<HolderLookup.RegistryLookup<T>> lookup = (Optional) registries.lookup((ResourceKey) key);
		return lookup.flatMap(l -> l.listElements().filter(ref -> ref.key().identifier().equals(parsed)).findFirst()).map(GameNames::of).orElseGet(() -> pretty(id));
	}

	public static String name(net.minecraft.world.item.DyeColor color) {
		return net.minecraft.locale.Language.getInstance().getOrDefault("color.minecraft." + color.getSerializedName(), pretty(color.getSerializedName()));
	}

	/** Empty for a value written directly into the item, except a sound: it still has the id of a sound in a resource pack. */
	public static String id(Holder<?> holder) {
		return holder == null ? "" : holder.unwrapKey().map(k -> k.identifier().toString())
			.orElseGet(() -> holder.value() instanceof net.minecraft.sounds.SoundEvent sound ? Sounds.id(sound) : "");
	}

	public static String shortId(Holder<?> holder) {
		if (holder == null) return "—";
		String id = id(holder);
		return id.isEmpty() ? "custom" : holder.value() instanceof net.minecraft.sounds.SoundEvent ? Sounds.label(id) : shortId(id);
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

	/** The loot tables of the game, the ones in {@code folder} first. */
	public static List<RegistrySearchList.Entry> lootTables(String folder) {
		return net.minecraft.world.level.storage.loot.BuiltInLootTables.all().stream().map(k -> k.identifier().toString())
			.sorted(java.util.Comparator.comparing((String id) -> !id.contains(":" + folder + "/")).thenComparing(java.util.Comparator.naturalOrder()))
			.map(id -> RegistrySearchList.Entry.of(id, shortId(id))).toList();
	}
}
