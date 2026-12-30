package de.cubenation.itemstudio.ui;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.function.Predicate;

/** Components that affect each other without a setup for both: their editors link to each other. */
final class RelatedComponents {
	private static final Predicate<ItemStack> ALWAYS = s -> true;
	private static final Predicate<ItemStack> NEVER = s -> false;
	private static final Predicate<ItemStack> HEAD = s -> s.is(Items.PLAYER_HEAD);

	/**
	 * @param why how the two work together, for the tooltip of the link
	 * @param add items on which the link also offers to add the other one if it is missing
	 */
	private record Pair(DataComponentType<?> a, DataComponentType<?> b, String why, Predicate<ItemStack> add) {
	}

	record Related(DataComponentType<?> type, String why, boolean addable) {
	}

	private static final List<Pair> PAIRS = List.of(
		new Pair(DataComponents.CUSTOM_NAME, DataComponents.ITEM_NAME, "The custom name covers the item name.", ALWAYS),
		new Pair(DataComponents.ITEM_MODEL, DataComponents.CUSTOM_MODEL_DATA, "The item model can choose its look from custom_model_data.", ALWAYS),
		new Pair(DataComponents.CAN_BREAK, DataComponents.CAN_PLACE_ON, "Both set what players in Adventure mode may do with the item.", ALWAYS),
		new Pair(DataComponents.BASE_COLOR, DataComponents.BANNER_PATTERNS, "A shield shows its patterns on the base color.", s -> s.is(Items.SHIELD)),
		new Pair(DataComponents.PROFILE, DataComponents.NOTE_BLOCK_SOUND, "Both belong to player heads: whose head it is, and the sound of a note block below it.", HEAD),
		new Pair(DataComponents.CONTAINER, DataComponents.CONTAINER_LOOT, "A loot table fills the container when it is opened.", ALWAYS),
		new Pair(DataComponents.MAP_ID, DataComponents.MAP_DECORATIONS, "Markers shown on the map.", ALWAYS),
		new Pair(DataComponents.ENCHANTMENTS, DataComponents.ENCHANTMENT_GLINT_OVERRIDE, "Turns the glint on or off, whatever the enchantments are.", ALWAYS),
		new Pair(DataComponents.POTION_CONTENTS, DataComponents.POTION_DURATION_SCALE, "Scales how long the potion effects last.", ALWAYS),
		new Pair(DataComponents.REPAIRABLE, DataComponents.REPAIR_COST, "The material that repairs it, and the extra levels any work in an anvil costs.", ALWAYS),
		new Pair(DataComponents.TOOL, DataComponents.BLOCK_TRANSFORMER, "Mining, and what a right-click turns blocks into (stripping, tilling, paths).", NEVER),
		new Pair(DataComponents.MINIMUM_ATTACK_CHARGE, DataComponents.ATTRIBUTE_MODIFIERS, "The attack speed decides how long the attack takes to charge.", NEVER));

	private RelatedComponents() {
	}

	static List<Related> of(DataComponentType<?> type, ItemStack stack) {
		return PAIRS.stream().filter(p -> p.a == type || p.b == type).map(p -> new Related(p.a == type ? p.b : p.a, p.why, p.add.test(stack))).toList();
	}

	/** The component without which this one does nothing on the item, or null. */
	static Related missing(DataComponentType<?> type, ItemStack stack) {
		boolean consumable = stack.has(DataComponents.CONSUMABLE);
		if (type == DataComponents.UNBREAKABLE && !stack.has(DataComponents.MAX_DAMAGE)) {
			return new Related(DataComponents.MAX_DAMAGE, "Does nothing yet: this item has no durability to lose.", true);
		}
		if (type == DataComponents.BREAK_SOUND && SetupKit.changed(stack, type) && !stack.has(DataComponents.MAX_DAMAGE)) {
			return new Related(DataComponents.MAX_DAMAGE, "Does nothing yet: without durability this item never breaks.", true);
		}
		if ((type == DataComponents.SUSPICIOUS_STEW_EFFECTS || type == DataComponents.OMINOUS_BOTTLE_AMPLIFIER) && !consumable) {
			return new Related(DataComponents.CONSUMABLE, "Does nothing yet: the effect comes when the item is eaten or drunk.", true);
		}
		// items without a use of their own; others (buckets, ender pearls, blocks) may use it up another way
		if ((type == DataComponents.USE_REMAINDER || type == DataComponents.USE_COOLDOWN) && !consumable && !stack.has(DataComponents.EQUIPPABLE)
			&& stack.getItem().getClass() == Item.class) {
			return new Related(DataComponents.CONSUMABLE, "Does nothing yet: this item cannot be used.", true);
		}
		return null;
	}
}
