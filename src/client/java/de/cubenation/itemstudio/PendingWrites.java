package de.cubenation.itemstudio;

import de.cubenation.itemstudio.ui.SlotBoard;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Slots that were just written through a borrowed hotbar slot (see {@code ContainerTools.writeContainer}). While the
 * server works through the steps it also sends the states in between: those are not shown (no flicker) and never taken
 * for your own item. If the last thing the server said is something else, the change was refused (a protected chest, the
 * menu of a plugin): then the real state is shown, and a borrowed slot that stayed empty gets its item back.
 */
public final class PendingWrites {
	/** How long the server's answers are awaited, plus the ping. */
	private static final long WAIT = 1000;

	private static final class Write {
		Slot slot;
		/** Inventory index of a borrowed slot, else -1. */
		int idx;
		/** The window of a container slot, null for a slot of yours: that one doesn't depend on the window. */
		AbstractContainerMenu menu;
		ItemStack wanted;
		/** A container slot's stack before the write. */
		ItemStack was;
		/** What the server last sent if it is not the wanted stack, else null. */
		ItemStack other;
		long until;
		boolean retried;
		Runnable refused;
	}

	private static final List<Write> WRITES = new ArrayList<>();
	private static final Map<Slot, ItemStack> BEFORE = new IdentityHashMap<>();
	/** The open window that refused a change: nothing more is tried there. */
	private static AbstractContainerMenu refusing;

	private PendingWrites() {
	}

	static boolean refuses(AbstractContainerMenu menu) {
		return refusing == menu;
	}

	/** A borrowed slot of your inventory that must end up with this stack again. */
	static void borrowed(Minecraft mc, int idx, ItemStack own) {
		add(mc, mc.player.inventoryMenu.getSlot(SyncHandler.SlotTarget.forInventoryIndex(idx).inventoryMenuSlot()), idx, own, null);
	}

	/** A container slot that should end up with this stack; {@code refused} runs if it doesn't. */
	static void container(Minecraft mc, Slot slot, ItemStack was, ItemStack stack, Runnable refused) {
		add(mc, slot, -1, stack, refused).was = was;
	}

	/** A slot of your own inventory after its count was scrolled: late answers to earlier steps don't set it back. */
	public static void own(Minecraft mc, int idx, ItemStack was, ItemStack stack) {
		Write w = add(mc, mc.player.inventoryMenu.getSlot(SyncHandler.SlotTarget.forInventoryIndex(idx).inventoryMenuSlot()), -1, stack, null);
		w.was = was;
		w.menu = null;
	}

	private static Write add(Minecraft mc, Slot slot, int idx, ItemStack wanted, Runnable refused) {
		drop(slot);
		Write w = new Write();
		w.slot = slot;
		w.idx = idx;
		w.menu = mc.player.containerMenu;
		w.wanted = wanted.copy();
		var info = mc.player.connection.getPlayerInfo(mc.player.getUUID());
		w.until = System.currentTimeMillis() + WAIT + (info == null ? 0 : Math.max(0, Math.min(3000, info.getLatency())));
		w.refused = refused;
		WRITES.add(w);
		return w;
	}

	/** The slot is changed by something else now (a click, another write). */
	static void drop(Slot slot) {
		WRITES.removeIf(w -> w.slot == slot || slot.container == w.slot.container && slot.getContainerSlot() == w.slot.getContainerSlot());
	}

	static void dropAll() {
		WRITES.clear();
	}

	/** Before a packet from the server changes slots. */
	public static void beforeUpdate() {
		Slot scrolled = ContainerTools.scrolledSlot();
		if (WRITES.isEmpty() && scrolled == null || !Minecraft.getInstance().isSameThread()) return;
		BEFORE.clear();
		if (scrolled != null) BEFORE.put(scrolled, scrolled.getItem());
		for (Write w : WRITES) BEFORE.put(w.slot, w.slot.getItem());
	}

	/**
	 * After it: remembers what the server said, and keeps showing what was there. The value comes from the packet: an
	 * empty slot looks the same before and after, so the slot itself doesn't tell whether the server confirmed it.
	 *
	 * @param sent the stack the packet has for a slot, null if it says nothing about it
	 */
	public static void afterUpdate(Function<Slot, ItemStack> sent) {
		if (BEFORE.isEmpty()) return;
		Slot scrolled = ContainerTools.scrolledSlot();
		if (scrolled != null && BEFORE.containsKey(scrolled) && WRITES.stream().noneMatch(w -> w.slot == scrolled)) {
			ItemStack now = sent.apply(scrolled);
			if (now != null) ContainerTools.keepScrolled(BEFORE.get(scrolled), now);
		}
		for (Write w : WRITES) {
			ItemStack before = BEFORE.get(w.slot);
			ItemStack now = before == null ? null : sent.apply(w.slot);
			if (now == null) continue;
			w.other = ItemStack.matches(now, w.wanted) ? null : now.copy();
			w.slot.set(before);
		}
		BEFORE.clear();
	}

	/** Place of a slot in the window a packet is about (by its container: the same slot of yours is in every window), or -1. */
	public static int indexIn(int containerId, Slot slot) {
		var player = Minecraft.getInstance().player;
		if (player == null) return -1;
		AbstractContainerMenu menu = containerId == 0 ? player.inventoryMenu : player.containerMenu;
		if (menu.containerId != containerId) return -1;
		for (Slot s : menu.slots) {
			if (s.container == slot.container && s.getContainerSlot() == slot.getContainerSlot()) return s.index;
		}
		return -1;
	}

	/** Every tick: looks at the writes the server had enough time for. */
	static void tick(Minecraft mc) {
		if (mc.player == null) {
			WRITES.clear();
			refusing = null;
			return;
		}
		if (refusing != null && refusing != mc.player.containerMenu) refusing = null;
		long now = System.currentTimeMillis();
		for (Write w : List.copyOf(WRITES)) {
			if (w.idx < 0 && w.menu != null && w.menu != mc.player.containerMenu) WRITES.remove(w);
			if (now < w.until || !WRITES.remove(w) || w.other == null) continue;
			w.slot.set(w.other);
			if (w.idx < 0) {
				// something new in the slot (a hopper, another player) is no refusal
				if (!ItemStack.matches(w.other, w.was)) continue;
				if (w.menu != null) refusing = w.menu;
				if (w.refused != null) w.refused.run();
				ContainerTools.say("The server refused the change.", true);
			} else {
				restore(mc, w);
			}
		}
	}

	private static void restore(Minecraft mc, Write w) {
		if (w.wanted.isEmpty()) return;
		if (!w.retried && w.other.isEmpty() && mc.player.hasInfiniteMaterials() && ContainerTools.put(mc, w.idx, w.wanted)) {
			add(mc, w.slot, w.idx, w.wanted, null).retried = true;
			return;
		}
		SlotBoard.remember(w.wanted);
		ContainerTools.say("Your " + w.wanted.getHoverName().getString() + " could not be put back: it is in the trash can.", true);
	}
}
