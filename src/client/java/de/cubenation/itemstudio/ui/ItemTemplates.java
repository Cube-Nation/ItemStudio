package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The game's items that the setups offer as templates. They are found by their default components instead of by name,
 * so weapons, tiers and armor added by a Minecraft update show up without a change here.
 */
public final class ItemTemplates {
	/** What makes a weapon behave in its own way; not taken over from the item when it is based on another weapon. */
	static final List<DataComponentType<?>> COMBAT = List.of(DataComponents.KINETIC_WEAPON, DataComponents.PIERCING_WEAPON,
		DataComponents.ATTACK_RANGE, DataComponents.MINIMUM_ATTACK_CHARGE, DataComponents.DAMAGE_TYPE, DataComponents.BLOCK_TRANSFORMER);

	private ItemTemplates() {
	}

	/** Swords, axes, spears, mace, trident, …: everything made for fighting, but no other tools. */
	public static boolean isWeapon(Item item) {
		var c = item.components();
		if (!c.has(DataComponents.WEAPON) && !isSpear(item) && !c.has(DataComponents.PIERCING_WEAPON) && !modifies(item, Attributes.ATTACK_DAMAGE)) return false;
		ItemStack s = new ItemStack(item);
		return !s.is(ItemTags.PICKAXES) && !s.is(ItemTags.SHOVELS) && !s.is(ItemTags.HOES);
	}

	/** Has the charge attack. */
	public static boolean isSpear(Item item) {
		return item.components().has(DataComponents.KINETIC_WEAPON);
	}

	public static List<RegistrySearchList.Entry> weapons() {
		return entries(ItemTemplates::isWeapon);
	}

	/** Weapons, tools and shields. */
	public static List<RegistrySearchList.Entry> handItems() {
		return entries(item -> {
			ItemStack s = new ItemStack(item);
			return isWeapon(item) || s.has(DataComponents.BLOCKS_ATTACKS) || s.is(ItemTags.PICKAXES) || s.is(ItemTags.SHOVELS) || s.is(ItemTags.HOES);
		});
	}

	/** Armor pieces for a slot (head, chest, legs, feet). */
	public static List<RegistrySearchList.Entry> armor(String slot) {
		return entries(item -> {
			var eq = item.components().get(DataComponents.EQUIPPABLE);
			return eq != null && eq.slot().getName().equals(slot) && modifies(item, Attributes.ARMOR);
		});
	}

	/** The materials a kind of tool exists in, e.g. "wooden", "stone", … for "pickaxe". */
	public static List<String> tiers(String kind) {
		List<String> out = new ArrayList<>();
		for (Item item : BuiltInRegistries.ITEM) {
			var id = BuiltInRegistries.ITEM.getKey(item);
			if (id.getNamespace().equals("minecraft") && id.getPath().endsWith("_" + kind)) {
				out.add(id.getPath().substring(0, id.getPath().length() - kind.length() - 1));
			}
		}
		return out;
	}

	private static boolean modifies(Item item, Holder<Attribute> attribute) {
		var mods = item.components().get(DataComponents.ATTRIBUTE_MODIFIERS);
		return mods != null && mods.modifiers().stream().anyMatch(m -> m.attribute().equals(attribute));
	}

	/** In the order of the game, but items of one kind (…_sword) together and single ones (mace) last. */
	private static List<RegistrySearchList.Entry> entries(Predicate<Item> wanted) {
		Map<String, List<String>> kinds = new LinkedHashMap<>();
		// the registry itself is in the order of the game, its keySet() isn't
		for (Item item : BuiltInRegistries.ITEM) {
			if (!wanted.test(item)) continue;
			var id = BuiltInRegistries.ITEM.getKey(item);
			String path = id.getPath();
			kinds.computeIfAbsent(path.substring(path.lastIndexOf('_') + 1), k -> new ArrayList<>()).add(id.toString());
		}
		List<String> ids = new ArrayList<>();
		kinds.values().stream().filter(k -> k.size() > 1).forEach(ids::addAll);
		kinds.values().stream().filter(k -> k.size() == 1).forEach(ids::addAll);
		return SetupKit.itemEntries(ids);
	}
}
