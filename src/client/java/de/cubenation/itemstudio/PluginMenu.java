package de.cubenation.itemstudio;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Menus of server plugins (shops, …). A Creative slot packet always counts as a click in your own inventory there, even
 * while another window is open: Shopkeepers takes that for a wrong window and closes its editor without saving. So no
 * such packet is sent while one is open: counts are changed with the ordinary clicks of Creative mode, all sent at once.
 * Clicks can't destroy items, so what is left over waits in a free slot of your inventory until the menu is closed.
 */
public final class PluginMenu {
	/** What is needed instead, for messages. */
	static final String NEEDS_OP = "Changing items in the menu of a plugin needs OP.";
	/** A window that opens this long after a click on a container is that container. */
	private static final long OPENS = 5000;

	private static AbstractContainerMenu checked;
	private static boolean plugin;
	private static long containerUsed;
	/** Leftovers by inventory index, as they were put there: deleted once the menu is closed. */
	private static final Map<Integer, ItemStack> PARKED = new HashMap<>();
	private static boolean told;
	/** When clicks were sent: Paper kicks at 500 packets in 7 seconds, so there is a limit well below that. */
	private static final java.util.ArrayDeque<Long> SENT = new java.util.ArrayDeque<>();
	private static final int MOST_CLICKS = 250;

	private PluginMenu() {
	}

	static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide()) used(level.getBlockEntity(hit.getBlockPos()) instanceof Container);
			return InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide()) used(entity instanceof Container);
			return InteractionResult.PASS;
		});
	}

	private static void used(boolean container) {
		containerUsed = container ? System.currentTimeMillis() : 0;
	}

	/**
	 * A window was opened. The game's own windows have translated titles; one with a written title is a renamed container
	 * if you just clicked one, else the menu of a plugin.
	 */
	static void opened(Minecraft mc, AbstractContainerScreen<?> screen) {
		AbstractContainerMenu menu = screen.getMenu();
		// again after resizing the window or coming back from another screen
		if (menu == checked) return;
		checked = menu;
		plugin = mc.player != null && menu.containerId != 0 && menu == mc.player.containerMenu
			&& !(screen.getTitle().getContents() instanceof TranslatableContents)
			&& System.currentTimeMillis() - containerUsed > OPENS;
		containerUsed = 0;
		told = false;
	}

	/** True while the menu of a plugin is open, also behind a screen of this mod. */
	public static boolean isOpen(Minecraft mc) {
		return plugin && mc.player != null && mc.player.containerMenu == checked;
	}

	/** Every tick: the leftovers go as soon as no such menu is open any more, unless you did something with them. */
	static void tick(Minecraft mc) {
		if (mc.player == null) PARKED.clear();
		if (PARKED.isEmpty() || isOpen(mc)) return;
		if (mc.player.hasInfiniteMaterials()) {
			PARKED.forEach((idx, stack) -> {
				if (ItemStack.matches(mc.player.getInventory().getItem(idx), stack)) ContainerTools.put(mc, idx, ItemStack.EMPTY);
			});
		}
		PARKED.clear();
	}

	/** A slot for {@code stack} as a leftover: one that already holds such leftovers and has room, else a free one; -1 if there is none. */
	private static int parkingSlot(Minecraft mc, AbstractContainerMenu menu, ItemStack stack, int room) {
		Inventory inv = mc.player.getInventory();
		PARKED.entrySet().removeIf(e -> !ItemStack.matches(inv.getItem(e.getKey()), e.getValue()));
		for (var e : PARKED.entrySet()) {
			if (ItemStack.isSameItemSameComponents(e.getValue(), stack) && e.getValue().getCount() + room <= stack.getMaxStackSize()
				&& ContainerTools.menuSlot(menu, e.getKey()) != null) return e.getKey();
		}
		return freeSlot(mc, menu, -1);
	}

	/** The last free slot, away from where you usually put things. */
	private static int freeSlot(Minecraft mc, AbstractContainerMenu menu, int not) {
		for (int i = 35; i >= 0; i--) {
			if (i != not && mc.player.getInventory().getItem(i).isEmpty() && ContainerTools.menuSlot(menu, i) != null) return i;
		}
		return -1;
	}

	/** Remembers what is a leftover in this slot now. */
	private static void parked(Minecraft mc, int idx, ItemStack before) {
		ItemStack now = mc.player.getInventory().getItem(idx).copy();
		if (now.isEmpty()) PARKED.remove(idx);
		else PARKED.put(idx, now);
		if (!ItemStack.matches(before, now)) PendingWrites.own(mc, idx, before, now);
		if (!now.isEmpty() && !told) {
			told = true;
			ContainerTools.say("Leftover items stay in your inventory until you close this menu.", false);
		}
	}

	/**
	 * Changes the count of a slot of the menu or of your inventory below it, 0 empties it.
	 *
	 * @param refused runs if the server turns out to refuse the change, may be null
	 * @return false (with a message) if nothing was done
	 */
	static boolean setCount(Minecraft mc, AbstractContainerMenu menu, Slot slot, int count, Runnable refused) {
		ItemStack in = slot.getItem().copy();
		if (PendingWrites.refuses(menu)) {
			ContainerTools.say("The server doesn't allow changes here.", true);
			return false;
		}
		if (!menu.getCarried().isEmpty()) {
			ContainerTools.say("Put down the item on your cursor first.", true);
			return false;
		}
		if (!slot.mayPickup(mc.player) || !slot.mayPlace(in)) {
			ContainerTools.say("This slot can't be changed.", true);
			return false;
		}
		int own = ContainerTools.invIndex(slot);
		int max = Math.min(in.getMaxStackSize(), slot.getMaxStackSize(in));
		int idx = parkingSlot(mc, menu, in, 0);
		if (idx == own) idx = freeSlot(mc, menu, own);
		ItemStack before = idx < 0 ? ItemStack.EMPTY : mc.player.getInventory().getItem(idx).copy();
		int[] steps = plan(in.getCount(), before.getCount(), count, in.getMaxStackSize(), max, idx >= 0);
		if (steps == null && !before.isEmpty()) {
			// the leftovers don't fit there any more
			idx = freeSlot(mc, menu, own);
			before = ItemStack.EMPTY;
			if (idx >= 0) steps = plan(in.getCount(), 0, count, in.getMaxStackSize(), max, true);
		}
		if (steps == null) {
			ContainerTools.say(idx < 0 ? "This needs a free slot in your inventory." : "This count can't be set here.", true);
			return false;
		}
		long now = System.currentTimeMillis();
		while (!SENT.isEmpty() && now - SENT.peek() > 7000) SENT.poll();
		if (SENT.size() + steps.length > MOST_CLICKS) {
			ContainerTools.say("Too many changes at once: wait a few seconds.", true);
			return false;
		}
		for (int i = 0; i < steps.length; i++) SENT.add(now);
		Slot spare = ContainerTools.menuSlot(menu, idx);
		for (int step : steps) {
			Slot at = step % 2 == 0 ? slot : spare;
			switch (step / 2) {
				case 0 -> ContainerTools.click(mc, menu, at, 0, ContainerInput.PICKUP);
				case 1 -> ContainerTools.click(mc, menu, at, 1, ContainerInput.PICKUP);
				default -> ContainerTools.click(mc, menu, at, 2, ContainerInput.CLONE);
			}
		}
		ItemStack wanted = count == 0 ? ItemStack.EMPTY : in.copyWithCount(count);
		if (own < 0) PendingWrites.container(mc, slot, in, wanted, refused);
		else PendingWrites.own(mc, own, in, wanted);
		if (idx >= 0) parked(mc, idx, before);
		return true;
	}

	/**
	 * The fewest clicks that set the slot from {@code from} to {@code to} and leave the cursor empty: left click (0),
	 * right click (2) and Creative middle click (4) on the slot, one more for the spare slot. The slot is never empty on
	 * the way, as a plugin might fill it with something else. Of ways about as short, the one with the fewest leftovers.
	 *
	 * @param max     stack size of the item, which is what a middle click gives
	 * @param slotMax most the slot takes
	 * @return null if there is no way
	 */
	static int[] plan(int from, int spare, int to, int max, int slotMax, boolean hasSpare) {
		int d = Math.max(Math.max(from, spare), max) + 1;
		int[] came = new int[d * d * d];
		int start = from * d + spare;
		came[start] = -1;
		List<Integer> now = List.of(start);
		int best = -1;
		for (int depth = 0, last = Integer.MAX_VALUE; !now.isEmpty() && depth <= last; depth++) {
			List<Integer> next = new ArrayList<>();
			for (int state : now) {
				int cursor = state / d / d, s = state / d % d, e = state % d;
				if (cursor == 0 && s == to) {
					if (last == Integer.MAX_VALUE) last = depth + 2;
					if (best < 0 || e < best % d) best = state;
				}
				for (int step = 0; step < 6; step++) {
					boolean main = step % 2 == 0;
					if (!main && !hasSpare) continue;
					int in = main ? s : e, c = cursor;
					int room = Math.max(0, (main ? slotMax : max) - in);
					int moved = switch (step / 2) {
						// down into the slot, or up from it
						case 0 -> c > 0 ? Math.min(c, room) : -in;
						case 1 -> c > 0 ? Math.min(1, room) : -(in + 1) / 2;
						default -> 0;
					};
					if (step >= 4) {
						if (c > 0 || in == 0) continue;
						c = max;
					} else {
						if (moved == 0) continue;
						c -= moved;
						in += moved;
					}
					if (main && in == 0 && to > 0) continue;
					int then = (c * d + (main ? in : s)) * d + (main ? e : in);
					if (came[then] != 0) continue;
					came[then] = state * 6 + step + 1;
					next.add(then);
				}
			}
			now = next;
		}
		if (best < 0) return null;
		ArrayList<Integer> steps = new ArrayList<>();
		for (int state = best; came[state] > 0; state = (came[state] - 1) / 6) steps.addFirst((came[state] - 1) % 6);
		return steps.stream().mapToInt(Integer::intValue).toArray();
	}

	/**
	 * Copies the stack of a slot with a Creative middle click: into a free slot of your inventory, or a single one onto the
	 * cursor.
	 */
	static void copy(Minecraft mc, AbstractContainerMenu menu, Slot slot, boolean one, boolean toCursor) {
		ItemStack in = slot.getItem().copy();
		int rest = one ? in.getMaxStackSize() - 1 : 0;
		int spare = rest == 0 ? -1 : parkingSlot(mc, menu, in, rest);
		int idx = freeSlot(mc, menu, spare);
		if (idx < 0 || rest > 0 && spare < 0) {
			ContainerTools.say("Your inventory is full.", true);
			return;
		}
		Slot to = ContainerTools.menuSlot(menu, idx);
		ContainerTools.click(mc, menu, slot, 2, ContainerInput.CLONE);
		if (rest == 0 && toCursor) return;
		ContainerTools.click(mc, menu, to, one ? 1 : 0, ContainerInput.PICKUP);
		if (rest > 0) {
			ItemStack before = mc.player.getInventory().getItem(spare).copy();
			ContainerTools.click(mc, menu, ContainerTools.menuSlot(menu, spare), 0, ContainerInput.PICKUP);
			parked(mc, spare, before);
		}
		if (toCursor) ContainerTools.click(mc, menu, to, 0, ContainerInput.PICKUP);
		else ContainerTools.say("Copied " + (one ? 1 : in.getMaxStackSize()) + "× " + in.getHoverName().getString() + " into your inventory", false);
	}

	/** Takes the cursor stack, or one item of it, out of the way: it is a leftover then. */
	static boolean park(Minecraft mc, AbstractContainerMenu menu, boolean one) {
		ItemStack carried = menu.getCarried();
		int idx = parkingSlot(mc, menu, carried, one ? 1 : carried.getCount());
		if (idx < 0) {
			ContainerTools.say("This needs a free slot in your inventory.", true);
			return false;
		}
		ItemStack before = mc.player.getInventory().getItem(idx).copy();
		ContainerTools.click(mc, menu, ContainerTools.menuSlot(menu, idx), one ? 1 : 0, ContainerInput.PICKUP);
		parked(mc, idx, before);
		return true;
	}
}
