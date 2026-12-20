package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Searchable picker over the player's own inventory: the chosen stack is copied with all its components and count,
 * so items prepared in the inventory can be put into containers, bundles, remainders etc. in one click.
 */
public final class InventoryPicker {
	private InventoryPicker() {
	}

	public static boolean available() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && !mc.player.getInventory().isEmpty();
	}

	public static void open(Consumer<ItemStack> onPick) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		Inventory inv = mc.player.getInventory();
		List<RegistrySearchList.Entry> entries = new ArrayList<>();
		List<ItemStack> stacks = new ArrayList<>();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (s.isEmpty()) {
				continue;
			}
			int changed = s.getComponentsPatch().size();
			String name = slotName(i) + " · " + s.getHoverName().getString() + " ×" + s.getCount()
				+ (changed > 0 ? "  (" + changed + " components)" : "");
			entries.add(RegistrySearchList.Entry.ofItem("inv:" + stacks.size(), name, s.copy()));
			stacks.add(s.copy());
		}
		PickerScreen.open("Take item from inventory", "Search your inventory…", entries, "", false, e -> {
			try {
				int idx = Integer.parseInt(e.id().substring(4));
				if (idx >= 0 && idx < stacks.size()) {
					onPick.accept(stacks.get(idx).copy());
				}
			} catch (NumberFormatException ignored) {
			}
		});
	}

	private static String slotName(int i) {
		if (i < 9) return "Hotbar " + (i + 1);
		if (i < 36) return "Inventory " + (i - 8);
		return switch (i) {
			case 36 -> "Feet";
			case 37 -> "Legs";
			case 38 -> "Chest";
			case 39 -> "Head";
			case 40 -> "Offhand";
			default -> "Slot " + i;
		};
	}
}
