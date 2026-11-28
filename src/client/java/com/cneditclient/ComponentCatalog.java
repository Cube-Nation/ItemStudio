package com.cneditclient;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Curated catalog of popular Data Components with localized categories & descriptions,
 * ready-to-use default SNBT templates, and full discovery of all registered components.
 */
public final class ComponentCatalog {
	public record Entry(
		DataComponentType<?> type,
		String id,
		String shortId,
		String categoryKey,
		String descriptionKey,
		String defaultSnbt,
		boolean featured
	) {
		public String category() {
			return Component.translatable(categoryKey).getString();
		}

		public String description() {
			if (descriptionKey != null) {
				String fallback = DESCRIPTION_FALLBACKS.get(type);
				if (fallback != null) {
					return Component.translatableWithFallback(descriptionKey, fallback).getString();
				}
				return Component.translatable(descriptionKey).getString();
			}
			return id;
		}
	}

	private static final Map<DataComponentType<?>, Entry> FEATURED = new LinkedHashMap<>();
	private static final Map<DataComponentType<?>, String> DESCRIPTION_FALLBACKS = new LinkedHashMap<>();

	static {
		register(DataComponents.CUSTOM_NAME, "ici.cat.text", "ici.desc.custom_name", "\"My Item\"");
		register(DataComponents.ITEM_NAME, "ici.cat.text", "ici.desc.item_name", "\"Base Name\"");
		register(DataComponents.LORE, "ici.cat.text", "ici.desc.lore", "[\"First line\"]");
		register(DataComponents.UNBREAKABLE, "ici.cat.gameplay", "ici.desc.unbreakable", "{}");
		register(DataComponents.DAMAGE, "ici.cat.gameplay", "ici.desc.damage", "0");
		register(DataComponents.MAX_DAMAGE, "ici.cat.gameplay", "ici.desc.max_damage", "500");
		register(DataComponents.MAX_STACK_SIZE, "ici.cat.gameplay", "ici.desc.max_stack_size", "64");
		register(DataComponents.REPAIR_COST, "ici.cat.gameplay", "ici.desc.repair_cost", "0");
		register(DataComponents.EQUIPPABLE, "ici.cat.gameplay", "ici.desc.equippable", "Makes the item equippable in an equipment slot", "{slot:\"head\"}");
		register(DataComponents.USE_COOLDOWN, "ici.cat.gameplay", "ici.desc.use_cooldown", "Adds a cooldown after using the item", "{seconds:1.0f}");
		register(DataComponents.GLIDER, "ici.cat.gameplay", "ici.desc.glider", "Allows gliding like an Elytra when equipped", "{}");
		register(DataComponents.RARITY, "ici.cat.visual", "ici.desc.rarity", "\"epic\"");
		register(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, "ici.cat.visual", "ici.desc.enchantment_glint_override", "true");
		register(DataComponents.CUSTOM_MODEL_DATA, "ici.cat.visual", "ici.desc.custom_model_data", "{floats:[1.0f]}");
		register(DataComponents.ITEM_MODEL, "ici.cat.visual", "ici.desc.item_model", "Overrides the rendered item model ID", "\"minecraft:diamond\"");
		register(DataComponents.TOOLTIP_STYLE, "ici.cat.visual", "ici.desc.tooltip_style", "Custom tooltip border & background style ID", "\"minecraft:default\"");
		register(DataComponents.TOOLTIP_DISPLAY, "ici.cat.visual", "ici.desc.tooltip_display", "Hides the entire tooltip or specific component sections", "{hide_tooltip:false,hidden_components:[]}");
		register(DataComponents.DYED_COLOR, "ici.cat.visual", "ici.desc.dyed_color", "16711680");
		register(DataComponents.ENCHANTMENTS, "ici.cat.combat", "ici.desc.enchantments", "{\"minecraft:sharpness\":5}");
		register(DataComponents.ENCHANTABLE, "ici.cat.combat", "ici.desc.enchantable", "Allows enchanting at an enchanting table (higher = better)", "{value:15}");
		register(DataComponents.ATTRIBUTE_MODIFIERS, "ici.cat.combat", "ici.desc.attribute_modifiers", "[]");
		register(DataComponents.WEAPON, "ici.cat.combat", "ici.desc.weapon", "Weapon durability damage per attack & shield disable duration", "{item_damage_per_attack:1,disable_blocking_for_seconds:0.0f}");
		register(DataComponents.ATTACK_RANGE, "ici.cat.combat", "ici.desc.attack_range", "Custom min/max attack reach for Survival and Creative", "{min_reach:0.0f,max_reach:4.5f,min_creative_reach:0.0f,max_creative_reach:6.0f,hitbox_margin:0.3f,mob_factor:1.0f}");
		register(DataComponents.DEATH_PROTECTION, "ici.cat.combat", "ici.desc.death_protection", "Totem-like death protection with custom effects on death", "{death_effects:[{type:\"minecraft:clear_all_effects\"}]}");
		register(DataComponents.TRIM, "ici.cat.visual", "ici.desc.trim", "Armor trim pattern and material", "{material:\"minecraft:gold\",pattern:\"minecraft:sentry\"}");
		register(DataComponents.PROFILE, "ici.cat.visual", "ici.desc.profile", "Player head profile / username", "{name:\"Notch\"}");
		register(DataComponents.CAN_BREAK, "ici.cat.gameplay", "ici.desc.can_break", "Blocks this item is allowed to break in Adventure mode", "[{blocks:\"minecraft:stone\"}]");
		register(DataComponents.CAN_PLACE_ON, "ici.cat.gameplay", "ici.desc.can_place_on", "Blocks this item can be placed on in Adventure mode", "[{blocks:\"minecraft:stone\"}]");
		register(DataComponents.FOOD, "ici.cat.food", "ici.desc.food", "{nutrition:4,saturation:2.4f}");
		register(DataComponents.CONSUMABLE, "ici.cat.food", "ici.desc.consumable", "Makes the item consumable (time, animation, particles)", "{consume_seconds:1.6f,animation:\"eat\"}");
		register(DataComponents.POTION_CONTENTS, "ici.cat.food", "ici.desc.potion_contents", "Base potion, custom color, and custom mob effects", "{potion:\"minecraft:swiftness\"}");
		register(DataComponents.CUSTOM_DATA, "ici.cat.data", "ici.desc.custom_data", "{}");
	}

	private static void register(DataComponentType<?> type, String categoryKey, String descriptionKey, String defaultSnbt) {
		register(type, categoryKey, descriptionKey, null, defaultSnbt);
	}

	private static void register(DataComponentType<?> type, String categoryKey, String descriptionKey, String descriptionFallback, String defaultSnbt) {
		String id = ComponentCodecHelper.getComponentId(type);
		String shortId = ComponentCodecHelper.getShortComponentId(type);
		FEATURED.put(type, new Entry(type, id, shortId, categoryKey, descriptionKey, defaultSnbt, true));
		if (descriptionFallback != null) {
			DESCRIPTION_FALLBACKS.put(type, descriptionFallback);
		}
	}

	private ComponentCatalog() {
	}

	public static Entry getInfo(DataComponentType<?> type) {
		Entry featured = FEATURED.get(type);
		if (featured != null) {
			return featured;
		}
		String id = ComponentCodecHelper.getComponentId(type);
		String shortId = ComponentCodecHelper.getShortComponentId(type);
		String catKey = id.startsWith("minecraft:") ? "ici.cat.other" : "ici.cat.mod";
		return new Entry(type, id, shortId, catKey, null, "{}", false);
	}

	public static List<Entry> search(String query) {
		String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
		List<Entry> featuredMatches = new ArrayList<>();
		List<Entry> otherMatches = new ArrayList<>();

		for (DataComponentType<?> type : BuiltInRegistries.DATA_COMPONENT_TYPE) {
			if (type.codec() == null) {
				continue;
			}
			Entry entry = getInfo(type);
			if (q.isEmpty()
				|| entry.shortId().toLowerCase(Locale.ROOT).contains(q)
				|| entry.id().toLowerCase(Locale.ROOT).contains(q)
				|| entry.category().toLowerCase(Locale.ROOT).contains(q)
				|| entry.description().toLowerCase(Locale.ROOT).contains(q)) {
				if (entry.featured()) {
					featuredMatches.add(entry);
				} else {
					otherMatches.add(entry);
				}
			}
		}

		otherMatches.sort(Comparator.comparing(Entry::shortId));
		List<Entry> result = new ArrayList<>(featuredMatches.size() + otherMatches.size());
		result.addAll(featuredMatches);
		result.addAll(otherMatches);
		return result;
	}
}
