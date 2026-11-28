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
				return Component.translatable(descriptionKey).getString();
			}
			return id;
		}
	}

	private static final Map<DataComponentType<?>, Entry> FEATURED = new LinkedHashMap<>();

	static {
		register(DataComponents.CUSTOM_NAME, "ici.cat.text", "ici.desc.custom_name", "\"My Item\"");
		register(DataComponents.ITEM_NAME, "ici.cat.text", "ici.desc.item_name", "\"Base Name\"");
		register(DataComponents.LORE, "ici.cat.text", "ici.desc.lore", "[\"First line\"]");
		register(DataComponents.UNBREAKABLE, "ici.cat.gameplay", "ici.desc.unbreakable", "{}");
		register(DataComponents.DAMAGE, "ici.cat.gameplay", "ici.desc.damage", "0");
		register(DataComponents.MAX_DAMAGE, "ici.cat.gameplay", "ici.desc.max_damage", "500");
		register(DataComponents.MAX_STACK_SIZE, "ici.cat.gameplay", "ici.desc.max_stack_size", "64");
		register(DataComponents.REPAIR_COST, "ici.cat.gameplay", "ici.desc.repair_cost", "0");
		register(DataComponents.RARITY, "ici.cat.visual", "ici.desc.rarity", "\"epic\"");
		register(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, "ici.cat.visual", "ici.desc.enchantment_glint_override", "true");
		register(DataComponents.CUSTOM_MODEL_DATA, "ici.cat.visual", "ici.desc.custom_model_data", "{floats:[1.0f]}");
		register(DataComponents.DYED_COLOR, "ici.cat.visual", "ici.desc.dyed_color", "16711680");
		register(DataComponents.ENCHANTMENTS, "ici.cat.combat", "ici.desc.enchantments", "{\"minecraft:sharpness\":5}");
		register(DataComponents.ATTRIBUTE_MODIFIERS, "ici.cat.combat", "ici.desc.attribute_modifiers", "[]");
		register(DataComponents.FOOD, "ici.cat.food", "ici.desc.food", "{nutrition:4,saturation:2.4f}");
		register(DataComponents.CUSTOM_DATA, "ici.cat.data", "ici.desc.custom_data", "{}");
	}

	private static void register(DataComponentType<?> type, String categoryKey, String descriptionKey, String defaultSnbt) {
		String id = ComponentCodecHelper.getComponentId(type);
		String shortId = ComponentCodecHelper.getShortComponentId(type);
		FEATURED.put(type, new Entry(type, id, shortId, categoryKey, descriptionKey, defaultSnbt, true));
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
