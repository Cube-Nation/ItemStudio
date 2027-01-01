package de.cubenation.itemstudio.gametest;

import de.cubenation.itemstudio.MiniMessageParser;
import de.cubenation.itemstudio.ui.ItemSetup;
import de.cubenation.itemstudio.ui.ItemSetups;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;

/** Setups must not lose what an item already has: opened and applied without a change, the item stays the same. */
final class SetupsTest {
	private SetupsTest() {
	}

	static void run(HolderLookup.Provider r) {
		TreeMap<String, List<String>> problems = new TreeMap<>();
		int checked = 0;
		for (Item item : BuiltInRegistries.ITEM) {
			for (ItemSetup setup : ItemSetups.all()) {
				ItemStack stack = new ItemStack(item);
				if (!setup.isKindOf(stack) && !setup.isPresent(stack)) continue;
				if (setup.missing(stack) != null) continue; // adds what the item lacks
				checked++;
				check(setup, stack, r, problems);
			}
		}
		// made by hand: values no vanilla item has
		ItemStack chestplate = new ItemStack(Items.DIAMOND_CHESTPLATE);
		chestplate.set(DataComponents.GLIDER, net.minecraft.util.Unit.INSTANCE);
		check(setup("Glider"), chestplate, r, problems);
		ItemStack adventure = new ItemStack(Items.IRON_PICKAXE);
		set(adventure, DataComponents.CAN_BREAK, "{blocks:\"minecraft:stone\"}", r);
		check(setup("Tool"), adventure, r, problems);
		ItemStack rules = new ItemStack(Items.STICK);
		set(rules, DataComponents.TOOL, "{rules:[{blocks:\"minecraft:stone\",speed:8f},{blocks:\"minecraft:dirt\",speed:2f}]}", r);
		set(rules, DataComponents.MAX_STACK_SIZE, "1", r);
		set(rules, DataComponents.MAX_DAMAGE, "100", r);
		set(rules, DataComponents.DAMAGE, "0", r);
		check(setup("Tool"), rules, r, problems);
		ItemStack several = new ItemStack(Items.DIAMOND_SWORD);
		several.set(DataComponents.MAX_STACK_SIZE, 16);
		several.set(DataComponents.DAMAGE, 40);
		several.setCount(5);
		for (ItemSetup setup : ItemSetups.all()) {
			if (setup.isKindOf(several) && setup.missing(several) == null) check(setup, several, r, problems);
		}
		check(setup("Durability & Stacking"), several, r, problems);
		ItemStack look = new ItemStack(Items.STICK);
		set(look, DataComponents.CUSTOM_MODEL_DATA, "{floats:[3f],strings:[\"a\"]}", r);
		look.set(DataComponents.CUSTOM_NAME, MiniMessageParser.parse("<red>Wand"));
		check(setup("Custom Look"), look, r, problems);
		for (Item used : List.of(Items.APPLE, Items.POTION, Items.SHIELD, Items.IRON_SPEAR)) {
			ItemStack stack = new ItemStack(used);
			set(stack, DataComponents.USE_EFFECTS, "{can_sprint:true,interact_vibrations:false,speed_multiplier:0.7f}", r);
			set(stack, DataComponents.USE_COOLDOWN, "{seconds:2.5f,cooldown_group:\"test:shared\"}", r);
			check(setup(used == Items.APPLE ? "Edible" : used == Items.POTION ? "Drinkable" : used == Items.SHIELD ? "Shield" : "Spear"), stack, r, problems);
		}

		// percentages, other slots and hidden lines of modifiers; a shield that blocks nothing or at once
		ItemStack modified = new ItemStack(Items.STICK);
		set(modified, DataComponents.ATTRIBUTE_MODIFIERS, "[{type:\"minecraft:attack_damage\",id:\"test:a\",amount:0.5d,operation:\"add_multiplied_base\",slot:\"mainhand\"},"
			+ "{type:\"minecraft:attack_damage\",id:\"test:b\",amount:3d,operation:\"add_value\",slot:\"offhand\",display:{type:\"hidden\"}}]", r);
		check(setup("Weapon"), modified, r, problems);
		applyWith(setup("Weapon"), "hit.damage", 9, modified, r);
		var kept = modified.get(DataComponents.ATTRIBUTE_MODIFIERS).modifiers();
		if (kept.stream().noneMatch(m -> m.modifier().is(net.minecraft.resources.Identifier.parse("test:a")))
			|| kept.stream().noneMatch(m -> m.modifier().is(net.minecraft.resources.Identifier.parse("test:b")) && m.modifier().amount() == 8)) throw new AssertionError("Weapon drops modifiers: " + kept);
		ItemStack open = new ItemStack(Items.SHIELD);
		set(open, DataComponents.BLOCKS_ATTACKS, "{damage_reductions:[]}", r);
		check(setup("Shield"), open, r, problems);
		ItemStack partly = new ItemStack(Items.SHIELD);
		set(partly, DataComponents.BLOCKS_ATTACKS, "{block_delay_seconds:0.5f,damage_reductions:[{base:1f,factor:0.33333f}]}", r);
		check(setup("Shield"), partly, r, problems);
		ItemStack sign = new ItemStack(Items.OAK_SIGN);
		set(sign, DataComponents.SIGN_TEXT_BACK, "{messages:[\"\",{text:\"Hi\",color:\"red\"},\"\",\"\"],filtered_messages:[\"\",\"*\",\"\",\"\"],color:\"blue\"}", r);
		set(sign, DataComponents.WAXED, "{}", r);
		check(setup("Sign"), sign, r, problems);
		checkSearchAndNames();
		checkBeeEggs(r);

		// a new glider keeps the armor it is made from
		ItemStack made = new ItemStack(Items.DIAMOND_CHESTPLATE);
		ItemSetup glider = setup("Glider");
		glider.load(made, r);
		glider.apply(made, r);
		ItemStack plain = new ItemStack(Items.DIAMOND_CHESTPLATE);
		for (var type : List.of(DataComponents.EQUIPPABLE, DataComponents.MAX_DAMAGE, DataComponents.REPAIRABLE)) {
			if (!Objects.equals(made.get(type), plain.get(type))) throw new AssertionError("Glider changes " + type + " of a chestplate");
		}
		if (!made.has(DataComponents.GLIDER)) throw new AssertionError("No glider");
		// a setup on a plain stick still makes the whole thing
		ItemStack stick = new ItemStack(Items.STICK);
		ItemSetup tool = setup("Tool");
		tool.load(stick, r);
		tool.apply(stick, r);
		if (!Objects.equals(stick.get(DataComponents.TOOL), new ItemStack(Items.IRON_PICKAXE).get(DataComponents.TOOL))) throw new AssertionError("Stick is no pickaxe: " + stick.get(DataComponents.TOOL));
		for (Item free : List.of(Items.SHIELD, Items.IRON_SPEAR)) {
			ItemSetup s = setup(free == Items.SHIELD ? "Shield" : "Spear");
			s.load(new ItemStack(free), r);
			if (s.note() != null) throw new AssertionError(free + " warns: " + s.note());
		}
		ItemSetup shield = setup("Shield");
		shield.load(new ItemStack(Items.APPLE), r);
		if (shield.note() == null) throw new AssertionError("No warning that an apple is eaten instead of blocking");

		checkReach(r);

		problems.forEach((k, v) -> System.out.println("[setups-test] " + k + ": " + v.size() + " items, e.g. " + v.subList(0, Math.min(4, v.size()))));
		System.out.println("[setups-test] " + checked + " combinations");
		if (!problems.isEmpty()) throw new AssertionError("Setups change items without being told to: " + problems.keySet());
		System.out.println("[setups-test] passed");
	}

	/** Weapon writes attack_range, Tool an attribute modifier; back at the normal value the modifier is gone. */
	private static void checkReach(HolderLookup.Provider r) {
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		ItemStack plain = sword.copy();
		applyWith(setup("Weapon"), "reach.max", 6, sword, r);
		var range = sword.get(DataComponents.ATTACK_RANGE);
		if (range == null || range.minReach() != 0 || range.maxReach() != 6 || range.maxCreativeReach() != 8) throw new AssertionError("Weapon reach: " + range);
		ItemStack pickaxe = new ItemStack(Items.IRON_PICKAXE);
		ItemStack before = pickaxe.copy();
		applyWith(setup("Tool"), "reach.blocks", 7, pickaxe, r);
		var modifiers = pickaxe.get(DataComponents.ATTRIBUTE_MODIFIERS);
		double added = modifiers.modifiers().stream().filter(m -> m.attribute().is(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE))
			.mapToDouble(m -> m.modifier().amount()).sum();
		if (added != 2.5 || modifiers.modifiers().size() != before.get(DataComponents.ATTRIBUTE_MODIFIERS).modifiers().size() + 1) throw new AssertionError("Tool range: " + modifiers);
		applyWith(setup("Tool"), "reach.blocks", 4.5, pickaxe, r);
		if (!ItemStack.isSameItemSameComponents(pickaxe, before)) throw new AssertionError("Tool range isn't reset: " + pickaxe.getComponentsPatch());
		ItemStack stab = new ItemStack(Items.IRON_SWORD);
		applyWith(setup("Weapon"), "stab.on", true, stab, r);
		if (!stab.has(DataComponents.PIERCING_WEAPON) || stab.getAttackAnimation().type() != net.minecraft.world.item.SwingAnimationType.STAB) throw new AssertionError("No stab: " + stab.getComponentsPatch());
		applyWith(setup("Weapon"), "stab.on", false, stab, r);
		if (!ItemStack.isSameItemSameComponents(stab, plain)) throw new AssertionError("Piercing isn't reset: " + stab.getComponentsPatch());
		applyWith(setup("Weapon"), "hit.minCharge", 0.5, stab, r);
		if (stab.get(DataComponents.MINIMUM_ATTACK_CHARGE) != 0.5f) throw new AssertionError("Minimum attack charge: " + stab.getComponentsPatch());
		System.out.println("[setups-test] reach passed" + (plain.has(DataComponents.ATTACK_RANGE) ? " (swords have attack_range now)" : ""));
	}

	/** The component itself comes first in a search, and a plain name is saved like one from an anvil. */
	/** Bees from spawn eggs keep name and data; other mobs would never leave the hive. */
	private static void checkBeeEggs(net.minecraft.core.HolderLookup.Provider r) {
		try {
			var method = Class.forName("de.cubenation.itemstudio.editor.BeesModule").getDeclaredMethod("fromEgg", ItemStack.class, net.minecraft.core.HolderLookup.Provider.class);
			method.setAccessible(true);
			ItemStack egg = new ItemStack(Items.BEE_SPAWN_EGG);
			var data = new net.minecraft.nbt.CompoundTag();
			data.putBoolean("HasNectar", true);
			data.putBoolean("NoGravity", true);
			egg.set(DataComponents.ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(net.minecraft.world.entity.EntityTypes.BEE, data));
			egg.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Maja"));
			var bee = (net.minecraft.world.level.block.entity.BeehiveBlockEntity.Occupant) method.invoke(null, egg, r);
			var tag = bee.entityData().copyTagWithoutId();
			if (!"Maja".equals(tag.getStringOr("CustomName", "")) || !tag.getBooleanOr("HasNectar", false) || tag.contains("NoGravity") || bee.minTicksInHive() != 2400) {
				throw new AssertionError("Bee from spawn egg: " + bee);
			}
			if (method.invoke(null, new ItemStack(Items.BEE_SPAWN_EGG), r) == null) throw new AssertionError("Plain bee spawn egg refused");
			if (method.invoke(null, new ItemStack(Items.COW_SPAWN_EGG), r) != null) throw new AssertionError("Cow spawn egg accepted");
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void checkSearchAndNames() {
		for (String id : List.of("lock", "food", "tool", "damage", "custom_name", "custom name")) {
			var first = de.cubenation.itemstudio.ComponentCatalog.search(id).getFirst();
			if (!first.shortId().equals(id.replace(' ', '_'))) throw new AssertionError("Search for " + id + " finds first: " + first.shortId());
		}
		var entries = List.of("minecraft:cow_spawner", "minecraft:mooshroom_cow", "minecraft:cow").stream()
			.map(id -> de.cubenation.itemstudio.editor.RegistrySearchList.Entry.of(id, "Name")).toList();
		var sorted = de.cubenation.itemstudio.editor.RegistrySearchList.bestFirst(entries, "Cow").stream().map(e -> e.id()).toList();
		if (!sorted.equals(List.of("minecraft:cow", "minecraft:cow_spawner", "minecraft:mooshroom_cow"))) throw new AssertionError("Best first: " + sorted);
		if (!MiniMessageParser.parse("Kitty").equals(net.minecraft.network.chat.Component.literal("Kitty"))) throw new AssertionError("Plain name: " + MiniMessageParser.parse("Kitty"));
		var red = MiniMessageParser.parse("<red>Kitty");
		if (!red.getSiblings().isEmpty() || red.getStyle().getColor() == null) throw new AssertionError("Red name: " + red);
		System.out.println("[setups-test] search and names passed");
	}

	private static void applyWith(ItemSetup setup, String field, Object value, ItemStack stack, HolderLookup.Provider r) {
		setup.load(stack, r);
		try {
			// "ability.field"; the switch is in the class above the ability
			var part = setup.getClass().getDeclaredField(field.substring(0, field.indexOf('.')));
			part.setAccessible(true);
			Object ability = part.get(setup);
			String name = field.substring(field.indexOf('.') + 1);
			var f = (name.equals("on") ? ability.getClass().getSuperclass() : ability.getClass()).getDeclaredField(name);
			f.setAccessible(true);
			f.set(ability, value instanceof Integer i ? Double.valueOf(i) : value);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
		setup.apply(stack, r);
	}

	private static void check(ItemSetup setup, ItemStack stack, HolderLookup.Provider r, TreeMap<String, List<String>> problems) {
		ItemStack after = stack.copy();
		setup.load(after, r);
		setup.apply(after, r);
		for (DataComponentType<?> type : BuiltInRegistries.DATA_COMPONENT_TYPE) {
			if (stack.getCount() != after.getCount()) problems.computeIfAbsent(setup.name + " changes the count", k -> new ArrayList<>()).add(stack.toString());
			Object a = stack.get(type), b = after.get(type);
			if (!Objects.equals(a, b)) {
				problems.computeIfAbsent(setup.name + " changes " + type, k -> new ArrayList<>()).add(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath() + " " + a + " -> " + b);
			}
		}
	}

	private static ItemSetup setup(String name) {
		return ItemSetups.all().stream().filter(st -> st.name.equals(name)).findFirst().orElseThrow();
	}

	private static <T> void set(ItemStack stack, DataComponentType<T> type, String snbt, HolderLookup.Provider r) {
		try {
			var tag = TagParser.create(NbtOps.INSTANCE).parseFully(snbt);
			stack.set(type, type.codecOrThrow().parse(r.createSerializationContext(NbtOps.INSTANCE), tag).getOrThrow());
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
			throw new IllegalStateException(e);
		}
	}
}
