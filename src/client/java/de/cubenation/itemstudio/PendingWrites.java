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
		/** Inventory index of a borrowed slot, -1 for a container slot. */
		int idx;
		AbstractContainerMenu menu;
		ItemStack wanted;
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
	static void container(Minecraft mc, Slot slot, ItemStack stack, Runnable refused) {
		add(mc, slot, -1, stack, refused);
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
		if (WRITES.isEmpty() || !Minecraft.getInstance().isSameThread()) return;
		BEFORE.clear();
		for (Write w : WRITES) BEFORE.put(w.slot, w.slot.getItem());
	}

	/** After it: remembers what the server said, and keeps showing what was there. */
	public static void afterUpdate() {
		if (BEFORE.isEmpty()) return;
		for (Write w : WRITES) {
			ItemStack before = BEFORE.get(w.slot);
			ItemStack now = w.slot.getItem();
			if (before == null || now == before) continue;
			w.other = ItemStack.matches(now, w.wanted) ? null : now;
			w.slot.set(before);
		}
		BEFORE.clear();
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
			if (w.idx < 0 && w.menu != mc.player.containerMenu) WRITES.remove(w);
			if (now < w.until || !WRITES.remove(w) || w.other == null) continue;
			w.slot.set(w.other);
			if (w.idx < 0) {
				refusing = w.menu;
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
