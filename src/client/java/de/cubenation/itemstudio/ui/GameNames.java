package de.cubenation.itemstudio.ui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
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
