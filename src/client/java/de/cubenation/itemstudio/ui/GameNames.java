package de.cubenation.itemstudio.ui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Instrument;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.DecoratedPotPattern;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Names of the game in the player's language, so searches find things by them and not only by their English id. */
final class GameNames {
	/** Language keys that may name a texture; %1$s = namespace, %2$s = name. */
	private static final String[] SPRITE_KEYS = {"item.%1$s.%2$s", "block.%1$s.%2$s", "entity.%1$s.%2$s", "effect.%1$s.%2$s",
		"painting.%1$s.%2$s.title", "block.%1$s.banner.%2$s.white", "trim_material.%1$s.%2$s", "trim_pattern.%1$s.%2$s"};

	private GameNames() {
	}

	/** Name of a registry entry (e.g. "Schutz" for minecraft:protection of the enchantments), "" if the game has none. */
	static String entry(Identifier registry, Identifier id) {
		String kind = registry.getPath().substring(registry.getPath().lastIndexOf('/') + 1);
		String path = id.getPath().replace('/', '.');
		Language lang = Language.getInstance();
		for (String key : List.of(kind + "." + id.getNamespace() + "." + path, "block." + id.getNamespace() + ".banner." + path + ".white")) {
			if ((!key.startsWith("block.") || kind.equals("banner_pattern")) && lang.has(key)) return lang.getOrDefault(key);
		}
		return "";
	}

	/** Name to show for an entry, in the player's language if the game has one, else from the id; trims in their short form. */
	static String of(Holder<?> holder) {
		String id = Choices.id(holder);
		if (!holder.isBound()) return Choices.pretty(id);
		String name = switch (holder.value()) {
			case Block b -> b.getName().getString();
			case Item i -> new ItemStack(i).getHoverName().getString();
			case EntityType<?> t -> t.getDescription().getString();
			case MobEffect e -> e.getDisplayName().getString();
			case PaintingVariant p -> p.title().map(GameNames::known).orElse("");
			case JukeboxSong s -> known(s.description());
			case Instrument i -> known(i.description());
			case TrimPattern p -> shorten(known(p.description()), "trim_pattern.minecraft.%s", "sentry", "coast", "vex", "wild", "rib", "tide");
			case TrimMaterial m -> shorten(known(m.description()), "trim_material.minecraft.%s", "gold", "amethyst", "quartz", "iron", "redstone");
			case BannerPattern b -> pattern(b);
			// they have no name themselves, but the sherd has: "Angler Pottery Sherd"
			case DecoratedPotPattern p -> shorten(holder.unwrapKey().map(k -> sherd(k.identifier())).orElse(""), "item.minecraft.%s_pottery_sherd",
				"angler", "archer", "blade", "heart", "skull", "prize");
			default -> holder.unwrapKey().map(k -> entry(k.registry(), k.identifier())).orElse("");
		};
		return !name.isEmpty() ? name : id.isEmpty() ? "custom" : Choices.pretty(id);
	}

	/**
	 * Banner patterns only have names with a color ("Weißer Bord", "Roter Bord"): the words that are the same in all
	 * colors are the pattern. English keeps the ids ("Stripe Bottom"), which say more than its heraldic names ("Base").
	 */
	private static String pattern(BannerPattern pattern) {
		if (Minecraft.getInstance().getLanguageManager().getSelected().startsWith("en_")) return "";
		List<String> first = null;
		int start = 0, end = 0;
		for (DyeColor color : DyeColor.values()) {
			String key = pattern.translationKey() + "." + color.getSerializedName();
			if (!Language.getInstance().has(key)) return "";
			List<String> words = List.of(Language.getInstance().getOrDefault(key).split(" "));
			if (first == null) {
				first = words;
				start = end = words.size();
			}
			int same = 0;
			while (same < Math.min(start, words.size()) && words.get(same).equals(first.get(same))) same++;
			start = same;
			same = 0;
			while (same < Math.min(end, words.size() - start) && words.get(words.size() - 1 - same).equals(first.get(first.size() - 1 - same))) same++;
			end = same;
		}
		List<String> out = new ArrayList<>(first.subList(0, start));
		out.addAll(first.subList(Math.max(start, first.size() - end), first.size()));
		String name = String.join(" ", out);
		return name.isEmpty() ? "" : name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
	}

	/** The text, "" if it is a language key without a translation. */
	private static String known(Component text) {
		boolean missing = text.getContents() instanceof TranslatableContents t && t.getFallback() == null && !Language.getInstance().has(t.getKey());
		return missing ? "" : text.getString();
	}

	private static String sherd(Identifier pattern) {
		String key = "item." + pattern.getNamespace() + "." + pattern.getPath().replace("_pottery_pattern", "") + "_pottery_sherd";
		return Language.getInstance().has(key) ? Language.getInstance().getOrDefault(key) : "";
	}

	/**
	 * Without the words all names of the kind have: "Sentry Armor Trim" is "Sentry", "Wachen-Rüstungsbesatz" is "Wachen".
	 *
	 * @param samples some entries of the kind, whose names are compared to find these words
	 */
	private static String shorten(String name, String keyFormat, String... samples) {
		List<String> names = new ArrayList<>();
		for (String sample : samples) {
			String key = keyFormat.formatted(sample);
			if (Language.getInstance().has(key)) names.add(Language.getInstance().getOrDefault(key));
		}
		if (names.size() < 2) return name;
		String start = names.getFirst(), end = names.getFirst();
		for (String other : names) {
			while (!other.startsWith(start)) start = start.substring(0, start.length() - 1);
			while (!other.endsWith(end)) end = end.substring(1);
		}
		// only whole words
		start = start.substring(0, start.lastIndexOf(' ') + 1);
		int word = 0;
		while (word < end.length() && end.charAt(word) != ' ' && end.charAt(word) != '-') word++;
		end = end.substring(word);
		if (name.length() <= start.length() + end.length() || !name.startsWith(start) || !name.endsWith(end)) return name;
		String rest = name.substring(start.length(), name.length() - end.length());
		return rest.substring(0, 1).toUpperCase(Locale.ROOT) + rest.substring(1);
	}

	/**
	 * Names of the things a texture belongs to, "" if none is known. Textures carry the id of their item, block, … with
	 * additions ("block/oak_log_top", "item/clock_13", "entity/cat/cat_red"): the last part of the path is shortened
	 * until the game knows it, then the folders are tried.
	 */
	static String sprite(Identifier texture) {
		Language lang = Language.getInstance();
		String[] parts = texture.getPath().split("/");
		for (int i = parts.length - 1; i >= 0; i--) {
			for (String name = parts[i]; !name.isEmpty(); name = name.substring(0, Math.max(0, name.lastIndexOf('_')))) {
				Set<String> found = new LinkedHashSet<>();
				for (String pattern : SPRITE_KEYS) {
					String key = pattern.replace("%1$s", texture.getNamespace()).replace("%2$s", name);
					if (lang.has(key)) found.add(lang.getOrDefault(key));
				}
				if (!found.isEmpty()) return String.join(" ", found);
			}
		}
		return "";
	}

	/** Paintings of the current world (also those of datapacks) by their texture. */
	static Map<Identifier, Holder.Reference<PaintingVariant>> paintings() {
		Map<Identifier, Holder.Reference<PaintingVariant>> out = new HashMap<>();
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) {
			mc.level.registryAccess().lookup(Registries.PAINTING_VARIANT)
				.ifPresent(r -> r.listElements().forEach(ref -> out.put(ref.value().assetId(), ref)));
		}
		return out;
	}

	/** {@link #describe} for a tooltip, with the id below, which is close to the English title. */
	static List<Component> tooltip(PaintingVariant painting, Identifier id) {
		List<Component> out = describe(painting);
		out.add(Component.literal(id.toString()).withStyle(ChatFormatting.DARK_GRAY));
		return out;
	}

	/** Title, artist and size of a painting, like the tooltip of the item. */
	static List<Component> describe(PaintingVariant painting) {
		List<Component> out = new ArrayList<>();
		painting.title().ifPresent(out::add);
		painting.author().ifPresent(out::add);
		out.add(Component.literal(painting.width() + "×" + painting.height() + " blocks"));
		return out;
	}

	/** {@link #describe} in one line. */
	static String line(PaintingVariant painting) {
		return String.join(" · ", describe(painting).stream().map(Component::getString).toList());
	}
}
