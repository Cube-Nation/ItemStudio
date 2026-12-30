package de.cubenation.itemstudio;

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
			// the keys are filled in here, as the player can change them at any time
			return de.cubenation.itemstudio.ui.HelpText.withKeys(text());
		}

		private String text() {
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

	/*
	 * The SNBT is what a component starts with when it is added: the value the game uses without the component, or else what vanilla items
	 * have, never something made up. Where one of many options has to be chosen, the editor starts with nothing chosen
	 * (startsUnset in the inspector) and the SNBT here only is a sample. DefaultsTest lists them beside the vanilla values.
	 */
	private static final Map<DataComponentType<?>, Entry> FEATURED = new LinkedHashMap<>();
	private static final Map<DataComponentType<?>, String> DESCRIPTION_FALLBACKS = new LinkedHashMap<>();

	static {
		register(DataComponents.CUSTOM_NAME, "ici.cat.text", "ici.desc.custom_name", "\"My Item\"");
		register(DataComponents.ITEM_NAME, "ici.cat.text", "ici.desc.item_name", "\"Base Name\"");
		register(DataComponents.LORE, "ici.cat.text", "ici.desc.lore", "[]");
		register(DataComponents.UNBREAKABLE, "ici.cat.gameplay", "ici.desc.unbreakable", "{}");
		register(DataComponents.DAMAGE, "ici.cat.gameplay", "ici.desc.damage", "0");
		register(DataComponents.MAX_DAMAGE, "ici.cat.gameplay", "ici.desc.max_damage", "250");
		register(DataComponents.MAX_STACK_SIZE, "ici.cat.gameplay", "ici.desc.max_stack_size", "64");
		register(DataComponents.REPAIR_COST, "ici.cat.gameplay", "ici.desc.repair_cost", "0");
		register(DataComponents.EQUIPPABLE, "ici.cat.gameplay", "ici.desc.equippable", "Makes the item equippable in an equipment slot", "{slot:\"head\"}");
		register(DataComponents.USE_COOLDOWN, "ici.cat.gameplay", "ici.desc.use_cooldown", "Adds a cooldown after using the item", "{seconds:1.0f}");
		register(DataComponents.GLIDER, "ici.cat.gameplay", "ici.desc.glider", "Allows gliding like an Elytra when equipped", "{}");
		register(DataComponents.RARITY, "ici.cat.visual", "ici.desc.rarity", "\"common\"");
		register(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, "ici.cat.visual", "ici.desc.enchantment_glint_override", "true");
		register(DataComponents.CUSTOM_MODEL_DATA, "ici.cat.visual", "ici.desc.custom_model_data", "{}");
		register(DataComponents.ITEM_MODEL, "ici.cat.visual", "ici.desc.item_model", "Overrides the rendered item model ID", "\"minecraft:diamond\"");
		register(DataComponents.TOOLTIP_STYLE, "ici.cat.visual", "ici.desc.tooltip_style", "Custom tooltip border & background style ID", "\"minecraft:default\"");
		register(DataComponents.TOOLTIP_DISPLAY, "ici.cat.visual", "ici.desc.tooltip_display", "Hides the entire tooltip or specific component sections", "{hide_tooltip:false,hidden_components:[]}");
		register(DataComponents.DYED_COLOR, "ici.cat.visual", "ici.desc.dyed_color", "10511680");
		register(DataComponents.ENCHANTMENTS, "ici.cat.combat", "ici.desc.enchantments", "{}");
		register(DataComponents.ENCHANTABLE, "ici.cat.combat", "ici.desc.enchantable", "Allows enchanting at an enchanting table (higher = better)", "{value:15}");
		register(DataComponents.ATTRIBUTE_MODIFIERS, "ici.cat.combat", "ici.desc.attribute_modifiers", "[]");
		register(DataComponents.WEAPON, "ici.cat.combat", "ici.desc.weapon", "Weapon durability damage per attack & shield disable duration", "{item_damage_per_attack:1,disable_blocking_for_seconds:0.0f}");
		register(DataComponents.ATTACK_RANGE, "ici.cat.combat", "ici.desc.attack_range", "Custom min/max attack reach for Survival and Creative", "{}");
		register(DataComponents.DEATH_PROTECTION, "ici.cat.combat", "ici.desc.death_protection", "Totem-like death protection with custom effects on death", "{death_effects:[{type:\"minecraft:clear_all_effects\"},{type:\"minecraft:apply_effects\",effects:[{id:\"minecraft:regeneration\",amplifier:1,duration:900,show_icon:1b},{id:\"minecraft:absorption\",amplifier:1,duration:100,show_icon:1b},{id:\"minecraft:fire_resistance\",amplifier:0,duration:800,show_icon:1b}]}]}");
		register(DataComponents.TRIM, "ici.cat.visual", "ici.desc.trim", "Armor trim pattern and material", "{material:\"minecraft:gold\",pattern:\"minecraft:sentry\"}");
		register(DataComponents.PROFILE, "ici.cat.visual", "ici.desc.profile", "Player head profile / username", "{}");
		register(DataComponents.CAN_BREAK, "ici.cat.gameplay", "ici.desc.can_break", "Blocks this item is allowed to break in Adventure mode", "[{blocks:\"minecraft:stone\"}]");
		register(DataComponents.CAN_PLACE_ON, "ici.cat.gameplay", "ici.desc.can_place_on", "Blocks this item can be placed on in Adventure mode", "[{blocks:\"minecraft:stone\"}]");
		register(DataComponents.FOOD, "ici.cat.food", "ici.desc.food", "{nutrition:4,saturation:2.4f}");
		register(DataComponents.CONSUMABLE, "ici.cat.food", "ici.desc.consumable", "Makes the item consumable (time, animation, particles)", "{consume_seconds:1.6f,animation:\"eat\"}");
		register(DataComponents.POTION_CONTENTS, "ici.cat.food", "ici.desc.potion_contents", "Base potion, custom color, and custom mob effects", "{}");
		register(DataComponents.CUSTOM_DATA, "ici.cat.data", "ici.desc.custom_data", "{}");

		// Templates for every other item component, so "add" yields a valid value (and the matching editor)
		// instead of an empty SNBT fallback.
		template(DataComponents.USE_EFFECTS, "ici.cat.gameplay", "Movement speed, sprinting and vibrations while using the item", "{can_sprint:false,interact_vibrations:true,speed_multiplier:0.2f}");
		template(DataComponents.USE_REMAINDER, "ici.cat.food", "Item left behind after use (e.g. bowl after stew)", "{id:\"minecraft:bowl\"}");
		template(DataComponents.MINIMUM_ATTACK_CHARGE, "ici.cat.combat", "Attack charge needed before the item can attack", "1.0f");
		template(DataComponents.DAMAGE_TYPE, "ici.cat.combat", "Kind of damage a hit with this item deals", "\"minecraft:player_attack\"");
		template(DataComponents.DAMAGE_RESISTANT, "ici.cat.gameplay", "Damage the dropped item and worn armor withstand (e.g. fire)", "{types:\"#minecraft:is_fire\"}");
		template(DataComponents.TOOL, "ici.cat.gameplay", "Mining rules, speeds and durability cost per block", "{rules:[],default_mining_speed:1.0f,damage_per_block:1}");
		template(DataComponents.REPAIRABLE, "ici.cat.gameplay", "Items that repair this one in an anvil", "{items:\"minecraft:diamond\"}");
		template(DataComponents.BLOCKS_ATTACKS, "ici.cat.combat", "Shield-like blocking behaviour", "{}");
		template(DataComponents.PIERCING_WEAPON, "ici.cat.combat", "Spear-like piercing attack", "{}");
		template(DataComponents.KINETIC_WEAPON, "ici.cat.combat", "Charged spear attack based on movement speed", "{}");
		template(DataComponents.ATTACK_ANIMATION, "ici.cat.visual", "Arm animation when hitting or mining ({attack})", "{type:\"whack\",duration:6}");
		template(DataComponents.INTERACT_ANIMATION, "ici.cat.visual", "Arm animation when using or placing ({use})", "{type:\"whack\",duration:6}");
		template(DataComponents.INTANGIBLE_PROJECTILE, "ici.cat.combat", "Projectile cannot be picked up", "{}");
		template(DataComponents.DYE, "ici.cat.visual", "Dye colour this item provides", "\"white\"");
		template(DataComponents.MAP_ID, "ici.cat.other", "Map ID", "0");
		template(DataComponents.MAP_DECORATIONS, "ici.cat.visual", "Markers drawn on a filled map", "{}");
		template(DataComponents.CHARGED_PROJECTILES, "ici.cat.combat", "Projectiles loaded in a crossbow", "[]");
		template(DataComponents.BUNDLE_CONTENTS, "ici.cat.data", "Items stored in a bundle", "[]");
		template(DataComponents.POTION_DURATION_SCALE, "ici.cat.food", "Multiplier for potion effect durations", "1.0f");
		template(DataComponents.SUSPICIOUS_STEW_EFFECTS, "ici.cat.food", "Extra effects of any item that is eaten or drunk, always level I", "[]");
		template(DataComponents.WRITABLE_BOOK_CONTENT, "ici.cat.text", "Pages of a book and quill", "{pages:[]}");
		template(DataComponents.WRITTEN_BOOK_CONTENT, "ici.cat.text", "Title, author and pages of a written book", "{title:\"\",author:\"\",pages:[]}");
		template(DataComponents.ENTITY_DATA, "ici.cat.data", "Entity spawned by this item (spawn eggs, armor stands)", "{id:\"minecraft:pig\"}");
		template(DataComponents.BLOCK_ENTITY_DATA, "ici.cat.data", "Block entity data applied when placed", "{id:\"minecraft:chest\"}");
		template(DataComponents.BUCKET_ENTITY_DATA, "ici.cat.data", "Mob data stored in a bucket", "{}");
		template(DataComponents.INSTRUMENT, "ici.cat.other", "Sound of a goat horn", "\"minecraft:ponder_goat_horn\"");
		template(DataComponents.PROVIDES_TRIM_MATERIAL, "ici.cat.visual", "Trim material this item provides at the smithing table", "\"minecraft:gold\"");
		template(DataComponents.OMINOUS_BOTTLE_AMPLIFIER, "ici.cat.food", "Gives Bad Omen when the item is eaten or drunk (level 0-4)", "0");
		template(DataComponents.JUKEBOX_PLAYABLE, "ici.cat.other", "Music disc song", "\"minecraft:cat\"");
		template(DataComponents.PROVIDES_BANNER_PATTERNS, "ici.cat.visual", "Banner patterns this item unlocks in the loom", "[]");
		template(DataComponents.RECIPES, "ici.cat.other", "Recipes unlocked by a knowledge book", "[]");
		template(DataComponents.LODESTONE_TRACKER, "ici.cat.other", "Lodestone compass target", "{}");
		template(DataComponents.FIREWORK_EXPLOSION, "ici.cat.visual", "Firework star explosion", "{shape:\"small_ball\"}");
		template(DataComponents.FIREWORKS, "ici.cat.visual", "Firework rocket flight and explosions", "{flight_duration:1,explosions:[]}");
		template(DataComponents.NOTE_BLOCK_SOUND, "ici.cat.other", "Sound a player head plays on a note block", "\"minecraft:block.note_block.harp\"");
		template(DataComponents.BANNER_PATTERNS, "ici.cat.visual", "Banner pattern layers", "[]");
		template(DataComponents.BASE_COLOR, "ici.cat.visual", "Shield / banner base colour", "\"white\"");
		template(DataComponents.POT_DECORATIONS, "ici.cat.visual", "Pattern on each side of a decorated pot", "{}");
		template(DataComponents.CONTAINER, "ici.cat.data", "Items inside a container item (shulker box, chest)", "[]");
		template(DataComponents.BLOCK_STATE, "ici.cat.data", "Block state properties when placed", "{}");
		template(DataComponents.SIGN_TEXT_FRONT, "ici.cat.data", "Text on the front of a placed sign", "{messages:[\"\",\"\",\"\",\"\"]}");
		template(DataComponents.SIGN_TEXT_BACK, "ici.cat.data", "Text on the back of a placed sign", "{messages:[\"\",\"\",\"\",\"\"]}");
		template(DataComponents.BEES, "ici.cat.data", "Bees inside a beehive / nest", "[]");
		template(DataComponents.LOCK, "ici.cat.data", "Only a matching key item opens the placed container", "{}");
		template(DataComponents.CONTAINER_LOOT, "ici.cat.data", "Loot table of a container item", "{loot_table:\"minecraft:chests/simple_dungeon\"}");
		template(DataComponents.BREAK_SOUND, "ici.cat.other", "Sound when the item breaks", "\"minecraft:entity.item.break\"");
		template(DataComponents.PROVIDES_POTTERY_PATTERN, "ici.cat.visual", "Pottery pattern this sherd provides", "\"minecraft:blade\"");
		template(DataComponents.COMPOSTABLE, "ici.cat.gameplay", "Item can be put into a composter", "{layers:1}");
		template(DataComponents.COOKING_FUEL, "ici.cat.gameplay", "Item can fuel furnaces (burn time, speed)", "{burn_time:200,speed_multiplier:1.0f}");
		template(DataComponents.BREWING_FUEL, "ici.cat.gameplay", "Item can fuel brewing stands", "{uses:20,speed_multiplier:1.0f}");
		template(DataComponents.VILLAGER_FOOD, "ici.cat.food", "Villagers pick up and eat this item", "{nutrition:1}");
		template(DataComponents.SULFUR_CUBE_CONTENT, "ici.cat.data", "Block item absorbed by a sulfur cube", "{id:\"minecraft:stone\"}");
		template(DataComponents.MOB_VISIBILITY, "ici.cat.gameplay", "Changes how visible the wearer is to certain mobs", "{targeting_entity_types:[],visibility:0.5f}");
		template(DataComponents.BLOCK_TRANSFORMER, "ici.cat.gameplay", "Converts blocks with {use} (axe stripping, shovel paths, hoe tilling)", "\"minecraft:axe\"");
		template(DataComponents.PAINTING_VARIANT, "ici.cat.visual", "Motive of the painting when placed", "\"minecraft:kebab\"");
		template(DataComponents.AXOLOTL_VARIANT, "ici.cat.visual", "Axolotl color (bucket)", "\"lucy\"");
		template(DataComponents.TROPICAL_FISH_PATTERN, "ici.cat.visual", "Tropical fish shape (bucket)", "\"kob\"");
		template(DataComponents.TROPICAL_FISH_BASE_COLOR, "ici.cat.visual", "Tropical fish main color (bucket)", "\"white\"");
		template(DataComponents.TROPICAL_FISH_PATTERN_COLOR, "ici.cat.visual", "Tropical fish second color (bucket)", "\"white\"");
		template(DataComponents.SALMON_SIZE, "ici.cat.visual", "Salmon size (bucket)", "\"medium\"");
		template(DataComponents.CAT_VARIANT, "ici.cat.visual", "Breed of the spawned cat", "\"minecraft:tabby\"");
		template(DataComponents.CAT_COLLAR, "ici.cat.visual", "Collar color of the spawned cat (shown once it is tamed)", "\"red\"");
		template(DataComponents.CAT_SOUND_VARIANT, "ici.cat.visual", "Voice of the spawned cat", "\"minecraft:classic\"");
		template(DataComponents.WOLF_VARIANT, "ici.cat.visual", "Breed of the spawned wolf", "\"minecraft:pale\"");
		template(DataComponents.WOLF_COLLAR, "ici.cat.visual", "Collar color of the spawned wolf (shown once it is tamed)", "\"red\"");
		template(DataComponents.WOLF_SOUND_VARIANT, "ici.cat.visual", "Voice of the spawned wolf", "\"minecraft:classic\"");
		template(DataComponents.COW_VARIANT, "ici.cat.visual", "Climate look of the spawned cow", "\"minecraft:temperate\"");
		template(DataComponents.COW_SOUND_VARIANT, "ici.cat.visual", "Voice of the spawned cow", "\"minecraft:classic\"");
		template(DataComponents.CHICKEN_VARIANT, "ici.cat.visual", "Climate look of the chicken from a spawn egg or thrown egg", "\"minecraft:temperate\"");
		template(DataComponents.CHICKEN_SOUND_VARIANT, "ici.cat.visual", "Voice of the spawned chicken", "\"minecraft:classic\"");
		template(DataComponents.PIG_VARIANT, "ici.cat.visual", "Climate look of the spawned pig", "\"minecraft:temperate\"");
		template(DataComponents.PIG_SOUND_VARIANT, "ici.cat.visual", "Voice of the spawned pig", "\"minecraft:classic\"");
		template(DataComponents.FROG_VARIANT, "ici.cat.visual", "Climate look of the spawned frog", "\"minecraft:temperate\"");
		template(DataComponents.ZOMBIE_NAUTILUS_VARIANT, "ici.cat.visual", "Look of the spawned zombie nautilus: warm has corals", "\"minecraft:temperate\"");
		template(DataComponents.VILLAGER_VARIANT, "ici.cat.visual", "Biome clothes of the spawned villager", "\"minecraft:plains\"");
		template(DataComponents.FOX_VARIANT, "ici.cat.visual", "Fur color of the spawned fox", "\"red\"");
		template(DataComponents.PARROT_VARIANT, "ici.cat.visual", "Color of the spawned parrot", "\"red_blue\"");
		template(DataComponents.MOOSHROOM_VARIANT, "ici.cat.visual", "Color of the spawned mooshroom", "\"red\"");
		template(DataComponents.RABBIT_VARIANT, "ici.cat.visual", "Fur of the spawned rabbit", "\"brown\"");
		template(DataComponents.HORSE_VARIANT, "ici.cat.visual", "Coat color of the spawned horse", "\"brown\"");
		template(DataComponents.LLAMA_VARIANT, "ici.cat.visual", "Coat color of the spawned llama", "\"creamy\"");
		template(DataComponents.SHEEP_COLOR, "ici.cat.visual", "Wool color of the spawned sheep", "\"white\"");
		template(DataComponents.SHULKER_COLOR, "ici.cat.visual", "Shell color of the spawned shulker", "\"purple\"");
		template(DataComponents.CUSHION_COLOR, "ici.cat.visual", "Color of the placed cushion", "\"white\"");
		template(DataComponents.STORED_ENCHANTMENTS, "ici.cat.combat", "Enchantments a book passes on in an anvil", "{}");
		template(DataComponents.DEBUG_STICK_STATE, "ici.cat.data", "Block property the debug stick has selected per block", "{}");
		template(DataComponents.WAXED, "ici.cat.other", "Marks the item as waxed", "{}");
	}

	private static void template(DataComponentType<?> type, String categoryKey, String description, String defaultSnbt) {
		String id = ComponentCodecHelper.getComponentId(type);
		String shortId = ComponentCodecHelper.getShortComponentId(type);
		FEATURED.put(type, new Entry(type, id, shortId, categoryKey, "ici.desc." + shortId, defaultSnbt, false));
		DESCRIPTION_FALLBACKS.put(type, description);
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
		String q = query == null ? "" : query.trim();
		List<Entry> featuredMatches = new ArrayList<>();
		List<Entry> otherMatches = new ArrayList<>();

		for (DataComponentType<?> type : BuiltInRegistries.DATA_COMPONENT_TYPE) {
			if (ComponentCodecHelper.isInternal(type)) {
				continue;
			}
			Entry entry = getInfo(type);
			if (q.isEmpty() || rank(q, entry) < SearchRank.NONE) {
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
		if (!q.isEmpty()) result.sort(Comparator.comparingInt(e -> rank(q, e)));
		return result;
	}

	/** The name counts before the description and the category. */
	private static int rank(String query, Entry entry) {
		int name = SearchRank.of(query, entry.shortId(), entry.id());
		if (name < SearchRank.NONE) return name;
		int text = SearchRank.of(query, entry.description(), entry.category());
		return text < SearchRank.NONE ? 10 + text : SearchRank.NONE;
	}
}
