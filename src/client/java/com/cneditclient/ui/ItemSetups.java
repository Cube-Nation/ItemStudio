package com.cneditclient.ui;

import java.util.List;

/** All "Make item" tiles in menu order (fresh instances: setups keep form state). */
final class ItemSetups {
	private ItemSetups() {
	}

	static List<ItemSetup> all() {
		return List.of(
			new GearSetups.Weapon(),
			new GearSetups.Wearable(),
			new GearSetups.Tool(),
			new GearSetups.Shield(),
			new GearSetups.Spear(),
			new FoodSetups.Edible(),
			new FoodSetups.Drinkable(),
			new SpecialSetups.Totem(),
			new SpecialSetups.CustomLook(),
			new SpecialSetups.DurabilityStacking(),
			new SpecialSetups.Glider(),
			new SpecialSetups.UsableAs(),
			new SpecialSetups.MusicDisc());
	}
}
