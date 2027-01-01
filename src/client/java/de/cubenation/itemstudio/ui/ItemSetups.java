package de.cubenation.itemstudio.ui;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** All "Make item" tiles in menu order (fresh instances: setups keep form state). */
public final class ItemSetups {
	private ItemSetups() {
	}

	public static List<ItemSetup> all() {
		return List.of(
			new HandItemSetup(HandItemSetup.Kind.WEAPON),
			new GearSetups.Wearable(),
			new HandItemSetup(HandItemSetup.Kind.TOOL),
			new HandItemSetup(HandItemSetup.Kind.SHIELD),
			new HandItemSetup(HandItemSetup.Kind.SPEAR),
			new FoodSetups.Edible(),
			new FoodSetups.Drinkable(),
			new SpecialSetups.Totem(),
			new SpecialSetups.CustomLook(),
			new SpecialSetups.DurabilityStacking(),
			new SpecialSetups.Glider(),
			new SpecialSetups.UsableAs(),
			new SpecialSetups.MusicDisc(),
			new SignSetup());
	}

	/** Setups to link from the editor of a component: what the item is about, else what it became, else what it could be. */
	static List<ItemSetup> linkedTo(DataComponentType<?> type, ItemStack stack) {
		List<ItemSetup> linked = all().stream().filter(st -> st.linkedComponents().contains(type)).toList();
		List<ItemSetup> out = linked.stream().filter(st -> st.isKindOf(stack)).toList();
		if (out.isEmpty()) out = linked.stream().filter(st -> st.isPresent(stack)).toList();
		if (out.isEmpty()) out = linked.stream().filter(st -> st.suggestedBy(type)).toList();
		return out;
	}
}
