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
		ItemStack look = new ItemStack(Items.STICK);
		set(look, DataComponents.CUSTOM_MODEL_DATA, "{floats:[3f],strings:[\"a\"]}", r);
		look.set(DataComponents.CUSTOM_NAME, MiniMessageParser.parse("<red>Wand"));
		check(setup("Custom Look"), look, r, problems);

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

		problems.forEach((k, v) -> System.out.println("[setups-test] " + k + ": " + v.size() + " items, e.g. " + v.subList(0, Math.min(4, v.size()))));
		System.out.println("[setups-test] " + checked + " combinations");
		if (!problems.isEmpty()) throw new AssertionError("Setups change items without being told to: " + problems.keySet());
		System.out.println("[setups-test] passed");
	}

	private static void check(ItemSetup setup, ItemStack stack, HolderLookup.Provider r, TreeMap<String, List<String>> problems) {
		ItemStack after = stack.copy();
		setup.load(after, r);
		setup.apply(after, r);
		for (DataComponentType<?> type : BuiltInRegistries.DATA_COMPONENT_TYPE) {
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
