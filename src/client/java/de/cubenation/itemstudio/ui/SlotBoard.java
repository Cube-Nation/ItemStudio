package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.platform.InputConstants;
import de.cubenation.itemstudio.SyncHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Inventory-style item slots, shared by every screen that edits item stacks (containers, bundles, equipment, single
 * items such as a remainder). The controls are the same everywhere and follow the creative inventory:
 * <ul>
 *   <li>Left click: pick up the stack, put it down, merge it or swap it with the one in the slot.</li>
 *   <li>Right click: pick up half, or put down one.</li>
 *   <li>Shift+click: move to the other side (edited slot → your inventory, inventory/search → first free slot).</li>
 *   <li>Middle click: a full stack. Ctrl + wheel over an edited stack: its count (the plain wheel always scrolls). Q / Delete: empty the hovered slot.</li>
 * </ul>
 * Inventory and search slots hand out copies, so taking from them never changes your inventory; putting a stack
 * into your inventory writes it there (Creative or OP). Clicking a search slot with an item on the cursor discards it.
 * <p>
 * The screen rebuilds the slots in every {@code init()}; the board keeps the cursor stack and the selection.
 */
public final class SlotBoard {
	public enum Kind { EDIT, INVENTORY, SEARCH, TRASH, BIN }

	/** Recently deleted stacks, newest first, kept for this game session so a mistake can be undone. */
	public static final java.util.LinkedList<ItemStack> DESTROYED = new java.util.LinkedList<>();
	public static final int DESTROYED_MAX = 54;

	/** Right-click on the trash can with an empty cursor: show or hide {@link #DESTROYED} (set by the palette). */
	Runnable toggleBin = () -> { };

	/** A popup (the trash list) drawn over the other slots: x, y, w, h; w = 0 for none. */
	private int popX, popY, popW, popH;

	void popup(int x, int y, int w, int h) {
		popX = x;
		popY = y;
		popW = w;
		popH = h;
	}

	public boolean inPopup(double mx, double my) {
		return popW > 0 && mx >= popX && mx < popX + popW && my >= popY && my < popY + popH;
	}

	/**
	 * Adds a deleted stack, newest first. Fills up the newest entry of the same item only to a normal stack size (more
	 * can't be sent to the server: a stack over 99 gets you disconnected), the rest becomes new entries.
	 */
	/** Takes a stack out again that was not deleted after all. */
	public static void forget(ItemStack stack) {
		int left = stack.getCount();
		for (var it = DESTROYED.iterator(); it.hasNext() && left > 0; ) {
			ItemStack in = it.next();
			if (!ItemStack.isSameItemSameComponents(in, stack)) continue;
			int n = Math.min(left, in.getCount());
			left -= n;
			if (n == in.getCount()) it.remove(); else in.shrink(n);
		}
	}

	public static void remember(ItemStack stack) {
		if (stack.isEmpty()) return;
		int max = Math.max(1, Math.max(stack.getMaxStackSize(), Math.min(99, stack.getCount())));
		int left = stack.getCount();
		ItemStack first = DESTROYED.peekFirst();
		if (first != null && ItemStack.isSameItemSameComponents(first, stack) && first.getCount() < max) {
			int n = Math.min(left, max - first.getCount());
			first.grow(n);
			left -= n;
		}
		while (left > 0) {
			int n = Math.min(left, max);
			DESTROYED.addFirst(stack.copyWithCount(n));
			left -= n;
		}
		while (DESTROYED.size() > DESTROYED_MAX) DESTROYED.removeLast();
	}

	/** What a click with a stack on a place of the {@link #DESTROYED} list does; see {@link #putDeleted}. */
	public record PutDeleted(int moved, ItemStack out) {
	}

	/**
	 * Puts a stack into the list like into a slot: on nothing it is added, on the same item it fills that stack up
	 * (right-click: one), on another item they swap. The caller takes {@code moved} items off the cursor; {@code out} is
	 * the stack swapped out (then the whole stack was moved), else empty.
	 */
	public static PutDeleted putDeleted(int index, ItemStack stack, boolean right) {
		int n = right ? 1 : stack.getCount();
		ItemStack in = index >= 0 && index < DESTROYED.size() ? DESTROYED.get(index) : ItemStack.EMPTY;
		if (in.isEmpty()) {
			remember(stack.copyWithCount(n));
			return new PutDeleted(n, ItemStack.EMPTY);
		}
		if (ItemStack.isSameItemSameComponents(in, stack)) {
			n = Math.min(n, Math.max(0, in.getMaxStackSize() - in.getCount()));
			in.grow(n);
			return new PutDeleted(n, ItemStack.EMPTY);
		}
		DESTROYED.set(index, stack.copy());
		return new PutDeleted(stack.getCount(), in);
	}

	/** Note at the bottom of the list of deleted items, as long as the popup allows. */
	public static void deletedNote(GuiGraphicsExtractor g, Font font, int x, int y, int w) {
		for (String s : new String[]{"Cleared when you quit the game", "Cleared when you quit", "Cleared on quit"}) {
			if (font.width(s) > w) continue;
			g.text(font, s, x, y, 0xFF64748B, false);
			return;
		}
	}

	public static final int CELL = 18;
	private static final int COL_SLOT = 0xFF1E293B;
	private static final int COL_SLOT_HOVER = 0xFF334155;
	private static final int COL_SLOT_EDGE = 0xFF0B1220;
	private static final int COL_SELECTED = 0xFF38BDF8;

	public static final Identifier HELMET = Identifier.withDefaultNamespace("container/slot/helmet");
	public static final Identifier CHESTPLATE = Identifier.withDefaultNamespace("container/slot/chestplate");
	public static final Identifier LEGGINGS = Identifier.withDefaultNamespace("container/slot/leggings");
	public static final Identifier BOOTS = Identifier.withDefaultNamespace("container/slot/boots");
	public static final Identifier SHIELD = Identifier.withDefaultNamespace("container/slot/shield");
	public static final Identifier SWORD = Identifier.withDefaultNamespace("container/slot/sword");
	public static final Identifier SADDLE = Identifier.withDefaultNamespace("container/slot/saddle");
	public static final Identifier HORSE_ARMOR = Identifier.withDefaultNamespace("container/slot/horse_armor");

	/** One slot on screen. {@code set} returns false when it refuses the stack (it then stays on the cursor). */
	public static final class Slot {
		final int x, y, size;
		final Kind kind;
		final int key;
		final Supplier<ItemStack> get;
		final Function<ItemStack, Boolean> set;
		Predicate<ItemStack> accepts = s -> true;
		Identifier icon;
		String emptyTip;
		String emptyText;
		int max = 99;
		boolean disabled;

		Slot(Kind kind, int key, int x, int y, int size, Supplier<ItemStack> get, Function<ItemStack, Boolean> set) {
			this.kind = kind;
			this.key = key;
			this.x = x;
			this.y = y;
			this.size = size;
			this.get = get;
			this.set = set;
		}

		/** Only stacks passing the test can be put here. */
		public Slot accepts(Predicate<ItemStack> test) {
			this.accepts = test;
			return this;
		}

		/** Vanilla slot sprite drawn while the slot is empty (e.g. {@link #HELMET}). */
		public Slot icon(Identifier sprite) {
			this.icon = sprite;
			return this;
		}

		/** Tooltip while the slot is empty. */
		public Slot emptyTip(String tip) {
			this.emptyTip = tip;
			return this;
		}

		/** Short text drawn in the empty slot (e.g. "+"). */
		public Slot emptyText(String text) {
			this.emptyText = text;
			return this;
		}

		/** Most items the slot holds (e.g. 1 for an item frame). */
		public Slot max(int max) {
			this.max = Math.max(1, max);
			return this;
		}

		/** Shown, but takes no clicks (e.g. a locked slot). */
		public Slot disabled(boolean disabled) {
			this.disabled = disabled;
			return this;
		}

		boolean contains(double mx, double my) {
			return mx >= x && mx < x + size && my >= y && my < y + size;
		}
	}

	private final List<Slot> slots = new ArrayList<>();
	private ItemStack carried = ItemStack.EMPTY;
	/** Where the cursor stack came from (null = search or nowhere): an inventory slot keeps a shadow of it. */
	private Kind originKind;
	private int originKey = -1;
	private int selectedKey = -1;
	private boolean selectFirst;
	private Runnable onChange = () -> { };
	private Consumer<ItemStack> quickAdd;
	private Function<ItemStack, Integer> quickKey = s -> -1;
	private final CountWheel wheel = new CountWheel();
	private double mouseX, mouseY;
	private String status;
	private boolean statusError;
	private long statusUntil;

	/** Called after every change made through the slots (the screen usually rebuilds). */
	public SlotBoard onChange(Runnable r) {
		this.onChange = r;
		return this;
	}

	/** Where Shift+click on an inventory or search slot puts the copy; default: the first free edited slot. */
	public SlotBoard quickAdd(Consumer<ItemStack> target) {
		this.quickAdd = target;
		return this;
	}

	/** Key of the edited slot Shift+click tries first for a stack (e.g. the head for a helmet), -1 for none. */
	public SlotBoard quickKey(Function<ItemStack, Integer> key) {
		this.quickKey = key;
		return this;
	}

	/**
	 * The first click on a filled edited slot only selects it, the next one picks the stack up: for screens where every
	 * slot has settings of its own beside the stack, so looking at them doesn't take the item out.
	 */
	public SlotBoard selectFirst() {
		this.selectFirst = true;
		return this;
	}

	/** Removes all slots (call at the start of {@code init()}). */
	public void clear() {
		slots.clear();
	}

	/** Removes the slots of one kind (the palette re-adds its slots when the search changes). */
	public void clear(Kind kind) {
		slots.removeIf(s -> s.kind == kind);
	}

	/** An edited slot; {@code key} identifies it across rebuilds (selection). */
	public Slot edit(int key, int x, int y, Supplier<ItemStack> get, Consumer<ItemStack> set) {
		return edit(key, x, y, CELL, get, set);
	}

	public Slot edit(int key, int x, int y, int size, Supplier<ItemStack> get, Consumer<ItemStack> set) {
		Slot s = new Slot(Kind.EDIT, key, x, y, size, get, stack -> {
			set.accept(stack);
			return true;
		});
		slots.add(s);
		return s;
	}

	public Slot add(Kind kind, int key, int x, int y, Supplier<ItemStack> get, Function<ItemStack, Boolean> set) {
		Slot s = new Slot(kind, key, x, y, CELL, get, set);
		slots.add(s);
		return s;
	}

	public int selected() {
		return selectedKey;
	}

	public void select(int key) {
		this.selectedKey = key;
	}

	public ItemStack carried() {
		return carried;
	}

	public boolean hasCarried() {
		return !carried.isEmpty();
	}

	/**
	 * Puts the cursor stack back where it came from: an inventory or search stack is just let go (your inventory never
	 * changed), a stack taken out of an edited slot goes back into that slot if it is still empty or holds the same item.
	 * Returns false (and keeps it on the cursor) when it can't go back.
	 */
	public boolean returnCarried() {
		if (carried.isEmpty()) return true;
		if (originKind == Kind.EDIT) {
			for (Slot t : slots) {
				if (t.kind != Kind.EDIT || t.key != originKey) continue;
				ItemStack in = t.get.get();
				if (in.isEmpty()) {
					t.set.apply(carried.copy());
				} else if (ItemStack.isSameItemSameComponents(in, carried)) {
					t.set.apply(in.copyWithCount(in.getCount() + carried.getCount()));
				} else {
					break;
				}
				clearCarried();
				onChange.run();
				return true;
			}
			status("Put the item on the cursor into a slot first (or " + de.cubenation.itemstudio.ContainerTools.deleteKeys() + " over a slot to delete it).", true);
			return false;
		}
		if (originKind == Kind.BIN) remember(carried);
		clearCarried();
		return true;
	}

	/** Puts a copy from outside the slots (the library) on the cursor; EMPTY takes it off again. */
	public void carryCopy(ItemStack copy) {
		clearCarried();
		carried = copy;
	}

	/** Lets a copy go; a stack taken out of an edited slot or the trash stays on the cursor. */
	public void letGoCopy() {
		if (originKind == null || originKind == Kind.INVENTORY || originKind == Kind.SEARCH) clearCarried();
	}

	/** Puts a copy where Shift+click on an inventory slot would: the screen's target or the first free edited slot. */
	public void quickPlace(ItemStack copy) {
		if (quickAdd == null && slots.stream().noneMatch(t -> t.kind == Kind.EDIT)) {
			toInventory(copy);
			return;
		}
		quickCopy(copy);
		onChange.run();
	}

	private void clearCarried() {
		carried = ItemStack.EMPTY;
		originKind = null;
		originKey = -1;
	}

	private boolean isOrigin(Slot s) {
		return !carried.isEmpty() && originKind == s.kind && originKey == s.key;
	}

	public void status(String msg, boolean error) {
		status = msg;
		statusError = error;
		statusUntil = System.currentTimeMillis() + 3500;
	}

	/** The last message (e.g. "Your inventory is full"), or null once it timed out. */
	public String status() {
		return status != null && System.currentTimeMillis() < statusUntil ? status : null;
	}

	public boolean statusError() {
		return statusError;
	}

	private Slot at(double mx, double my) {
		boolean pop = inPopup(mx, my);
		for (Slot s : slots) {
			if (s.contains(mx, my) && (!pop || s.kind == Kind.BIN)) return s;
		}
		return null;
	}

	public boolean contains(double mx, double my) {
		return at(mx, my) != null || inPopup(mx, my);
	}

	// ---------------------------------------------------------------- input

	public boolean mouseClicked(MouseButtonEvent event) {
		Slot s = at(event.x(), event.y());
		if (s == null) return inPopup(event.x(), event.y());
		if (s.disabled) return true;
		if (s.kind == Kind.TRASH && carried.isEmpty()) {
			toggleBin.run();
			return true;
		}
		if (s.kind == Kind.BIN) {
			if (!carried.isEmpty()) {
				PutDeleted put = putDeleted(s.key, carried, event.button() == InputConstants.MOUSE_BUTTON_RIGHT);
				takeFromOrigin(put.moved);
				carried.shrink(put.moved);
				if (!put.out.isEmpty()) {
					carried = put.out;
					originKind = Kind.BIN;
					originKey = -1;
				}
			} else if (s.key < DESTROYED.size()) {
				ItemStack in = DESTROYED.get(s.key);
				int n = event.button() == InputConstants.MOUSE_BUTTON_RIGHT ? (in.getCount() + 1) / 2 : in.getCount();
				carried = in.copyWithCount(n);
				originKind = Kind.BIN;
				originKey = -1;
				if (n >= in.getCount()) DESTROYED.remove(s.key); else in.shrink(n);
			}
			if (carried.isEmpty()) clearCarried();
			onChange.run();
			return true;
		}
		if (s.kind == Kind.TRASH) {
			destroy(event.button() == InputConstants.MOUSE_BUTTON_RIGHT ? 1 : carried.getCount());
			if (carried.isEmpty()) clearCarried();
			onChange.run();
			return true;
		}
		int button = event.button();
		boolean onlySelect = selectFirst && s.kind == Kind.EDIT && s.key != selectedKey && carried.isEmpty() && !event.hasShiftDown()
			&& (button == InputConstants.MOUSE_BUTTON_LEFT || button == InputConstants.MOUSE_BUTTON_RIGHT);
		if (s.kind == Kind.EDIT) selectedKey = s.key;
		if (onlySelect) {
			onChange.run();
			return true;
		}
		if (button == InputConstants.MOUSE_BUTTON_MIDDLE) {
			ItemStack in = s.get.get();
			if (!in.isEmpty() && carried.isEmpty()) {
				ItemStack copy = in.copyWithCount(event.hasControlDown() ? 1 : Math.max(in.getCount(), in.getMaxStackSize()));
				if (!event.hasShiftDown()) carried = copy;
				else if (s.kind == Kind.EDIT) toInventory(copy);
				else quickCopy(copy);
			}
		} else if (button == InputConstants.MOUSE_BUTTON_LEFT && event.hasShiftDown()) {
			quickMove(s);
		} else if (button == InputConstants.MOUSE_BUTTON_LEFT) {
			leftClick(s);
		} else if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
			rightClick(s);
		} else {
			return false;
		}
		if (carried.isEmpty()) clearCarried();
		onChange.run();
		return true;
	}

	private void leftClick(Slot s) {
		ItemStack in = s.get.get();
		if (carried.isEmpty()) {
			if (!in.isEmpty()) take(s, s.kind == Kind.SEARCH ? 1 : in.getCount());
			return;
		}
		if (s.kind == Kind.SEARCH) {
			carried = ItemStack.EMPTY;
			return;
		}
		if (s.kind == Kind.INVENTORY) {
			placeInInventory(s, carried.getCount());
			return;
		}
		if (!fits(s)) return;
		if (in.isEmpty()) {
			int n = Math.min(carried.getCount(), s.max);
			if (s.set.apply(carried.copyWithCount(n))) carried.shrink(n);
		} else if (ItemStack.isSameItemSameComponents(in, carried)) {
			int room = Math.min(s.max, Math.max(in.getMaxStackSize(), in.getCount())) - in.getCount();
			int n = Math.min(room, carried.getCount());
			if (n > 0 && s.set.apply(in.copyWithCount(in.getCount() + n))) carried.shrink(n);
		} else if (carried.getCount() <= s.max) {
			ItemStack old = in.copy();
			if (s.set.apply(carried.copy())) {
				carried = old;
				originKind = Kind.EDIT;
				originKey = s.key;
			}
		}
	}

	/**
	 * Puts {@code n} items of the cursor stack into an inventory slot. Back onto its own (shadowed) slot: let go, since
	 * the inventory still holds it. Onto another slot: moved there (taken out of the original slot); an occupied slot
	 * swaps with the original one. A stack from an edited slot or the search is copied into an empty inventory slot.
	 */
	private void placeInInventory(Slot s, int n) {
		ItemStack in = s.get.get();
		n = Math.min(n, carried.getCount());
		if (isOrigin(s)) {
			carried.shrink(n);
			return;
		}
		boolean fromInventory = originKind == Kind.INVENTORY;
		Slot origin = fromInventory ? find(Kind.INVENTORY, originKey) : null;
		ItemStack home = origin == null ? ItemStack.EMPTY : origin.get.get();
		if (in.isEmpty() || ItemStack.isSameItemSameComponents(in, carried)) {
			// armor slots hold one item
			int room = in.isEmpty() ? Math.min(n, s.max) : Math.min(n, Math.min(s.max, Math.max(in.getMaxStackSize(), in.getCount())) - in.getCount());
			if (room <= 0) return;
			if (!s.set.apply(carried.copyWithCount(in.getCount() + room))) return;
			if (origin != null) origin.set.apply(home.getCount() > room ? home.copyWithCount(home.getCount() - room) : ItemStack.EMPTY);
			carried.shrink(room);
			return;
		}
		if (origin != null && carried.getCount() == home.getCount() && carried.getCount() <= s.max && in.getCount() <= origin.max) {
			// different item there: swap the two inventory slots
			ItemStack other = in.copy();
			if (s.set.apply(carried.copy()) && origin.set.apply(other)) carried = ItemStack.EMPTY;
			return;
		}
		status("That slot is taken: put the item into an empty one.", true);
	}

	/**
	 * Destroy slot: throws away {@code n} items of the cursor stack. A stack taken from an edited slot is already out of
	 * it; one picked from your inventory is also taken out of its (shadowed) inventory slot, like the creative destroy slot.
	 */
	private void destroy(int n) {
		n = Math.min(n, carried.getCount());
		if (n <= 0) return;
		takeFromOrigin(n);
		remember(carried.copyWithCount(n));
		carried.shrink(n);
	}

	/** Takes {@code n} items of the cursor stack out of the inventory slot that still holds them. */
	private void takeFromOrigin(int n) {
		if (originKind == Kind.INVENTORY && n > 0) {
			Slot origin = find(Kind.INVENTORY, originKey);
			ItemStack home = origin == null ? ItemStack.EMPTY : origin.get.get();
			if (origin != null && !home.isEmpty()
				&& !origin.set.apply(home.getCount() > n ? home.copyWithCount(home.getCount() - n) : ItemStack.EMPTY)) {
				status("Your inventory can only be changed in Creative or with OP: the item stays there.", true);
			}
		}
	}

	private Slot find(Kind kind, int key) {
		for (Slot t : slots) {
			if (t.kind == kind && t.key == key) return t;
		}
		return null;
	}

	private void rightClick(Slot s) {
		ItemStack in = s.get.get();
		if (carried.isEmpty()) {
			if (in.isEmpty()) return;
			take(s, s.kind == Kind.SEARCH ? 1 : (in.getCount() + 1) / 2);
			return;
		}
		if (s.kind == Kind.SEARCH) {
			carried.shrink(1);
			return;
		}
		if (s.kind == Kind.INVENTORY) {
			placeInInventory(s, 1);
			return;
		}
		if (!fits(s)) return;
		if (in.isEmpty()) {
			if (s.set.apply(carried.copyWithCount(1))) carried.shrink(1);
		} else if (ItemStack.isSameItemSameComponents(in, carried)) {
			if (in.getCount() < Math.min(s.max, Math.max(in.getMaxStackSize(), in.getCount()))
				&& s.set.apply(in.copyWithCount(in.getCount() + 1))) carried.shrink(1);
		} else if (carried.getCount() <= s.max) {
			ItemStack old = in.copy();
			if (s.set.apply(carried.copy())) {
				carried = old;
				originKind = Kind.EDIT;
				originKey = s.key;
			}
		}
	}

	private boolean fits(Slot s) {
		if (s.accepts.test(carried)) return true;
		status(carried.getHoverName().getString() + " can't go into this slot.", true);
		return false;
	}

	/** Puts {@code n} items of the slot on the cursor: edited slots give them away, the others hand out copies. */
	private void take(Slot s, int n) {
		ItemStack in = s.get.get();
		carried = in.copyWithCount(n);
		originKind = s.kind == Kind.SEARCH ? null : s.kind;
		originKey = s.key;
		if (s.kind == Kind.EDIT) {
			int rest = in.getCount() - n;
			s.set.apply(rest > 0 ? in.copyWithCount(rest) : ItemStack.EMPTY);
		}
	}

	private void quickMove(Slot s) {
		ItemStack in = s.get.get();
		if (in.isEmpty()) return;
		if (s.kind == Kind.EDIT) {
			if (toInventory(in.copy())) s.set.apply(ItemStack.EMPTY);
			return;
		}
		quickCopy(s.kind == Kind.SEARCH ? in.copyWithCount(1) : in.copy());
	}

	private void quickCopy(ItemStack copy) {
		if (quickAdd != null) {
			quickAdd.accept(copy);
			return;
		}
		int preferred = quickKey.apply(copy);
		for (int pass = 0; pass < 2; pass++) {
			for (Slot t : slots) {
				if (t.kind != Kind.EDIT || pass == 0 && t.key != preferred || t.disabled || !t.get.get().isEmpty() || !t.accepts.test(copy)) continue;
				if (t.set.apply(copy.copyWithCount(Math.min(copy.getCount(), t.max)))) {
					selectedKey = t.key;
					return;
				}
			}
		}
		status("No free slot for " + copy.getHoverName().getString() + ".", true);
	}

	/** Copies a stack into the first free slot of the player's inventory (main rows first, then the hotbar). */
	public boolean toInventory(ItemStack stack) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return false;
		for (int pass = 0; pass < 2; pass++) {
			for (int i = pass == 0 ? 9 : 0; i < (pass == 0 ? 36 : 9); i++) {
				if (mc.player.getInventory().getItem(i).isEmpty()) {
					return writeInventory(i, stack);
				}
			}
		}
		status("Your inventory is full.", true);
		return false;
	}

	/** Writes into the player's inventory (Creative, or /item with OP rights); false with a status message otherwise. */
	boolean writeInventory(int index, ItemStack stack) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return false;
		if (!SyncHandler.canWriteInventory(mc)) {
			status("Needs Creative mode or OP rights to put items into your inventory.", true);
			return false;
		}
		SyncHandler.ApplyResult res = SyncHandler.putIntoInventory(mc, index, stack, mc.level.registryAccess());
		if (!res.success()) status(res.message(), true);
		return res.success();
	}

	/**
	 * Ctrl + wheel over a stack changes its count, up to the stack size (max_stack_size is set in the editor). In your
	 * inventory only in Creative: elsewhere every step would be a command.
	 * The plain wheel is left to the screen, so lists of slots always scroll.
	 */
	public boolean mouseScrolled(double mx, double my, double scrollY) {
		if (!Minecraft.getInstance().hasControlDown()) return false;
		Slot s = at(mx, my);
		if (s == null || s.kind != Kind.EDIT && s.kind != Kind.INVENTORY || s.disabled) return false;
		ItemStack in = s.get.get();
		if (in.isEmpty() || isOrigin(s)) return true;
		var player = Minecraft.getInstance().player;
		if (s.kind == Kind.INVENTORY && (player == null || !de.cubenation.itemstudio.SyncHandler.creativeWrites(Minecraft.getInstance()))) {
			status(player != null && player.hasInfiniteMaterials() ? "Counts can't be changed here while the menu of a plugin is open."
				: "Changing counts in your inventory needs Creative mode.", true);
			return true;
		}
		// up to the stack size only (as everywhere with Ctrl + wheel); max_stack_size is changed in the editor
		int limit = CountWheel.limit(in, s.max);
		int next = Math.min(limit, wheel.step(in.getCount(), limit, true, scrollY));
		if (next != in.getCount()) {
			ItemStack c = in.copyWithCount(next);
			if (s.kind == Kind.EDIT) selectedKey = s.key;
			boolean set = s.set.apply(c);
			if (set && s.kind == Kind.INVENTORY) de.cubenation.itemstudio.PendingWrites.own(Minecraft.getInstance(), s.key, in.copy(), c);
			onChange.run();
		}
		return true;
	}

	/** The key held down to empty slots (-1: none) and the slot it emptied last: the others follow as the mouse moves. */
	private int sweepKey = -1;
	private Slot swept;

	/** The drop key or Delete empties the hovered slot (or the selected one if the mouse is on none), held down every slot on the way. */
	public boolean keyPressed(KeyEvent event) {
		if (de.cubenation.itemstudio.ContainerTools.libraryKey != null && de.cubenation.itemstudio.ContainerTools.libraryKey.matches(event)) {
			Slot over = at(mouseX, mouseY);
			if (over == null || over.get.get().isEmpty()) return false;
			var saved = de.cubenation.itemstudio.library.Library.add(de.cubenation.itemstudio.library.Library.unsorted(), over.get.get());
			status(saved.message(), saved.error());
			return true;
		}
		if (!de.cubenation.itemstudio.ContainerTools.isDelete(event)) return false;
		// key repeat of a held key: sweep() takes the next slots
		if (sweepKey == event.key()) return true;
		Slot s = at(mouseX, mouseY);
		if (s == null) {
			for (Slot t : slots) {
				if (t.kind == Kind.EDIT && t.key == selectedKey) s = t;
			}
		}
		if (s == null || !empty(s)) return false;
		sweepKey = event.key();
		swept = s;
		return true;
	}

	/** Empties a slot of the edited item or your inventory; the stack goes to the recently deleted items. */
	private boolean empty(Slot s) {
		if (s.kind != Kind.EDIT && s.kind != Kind.INVENTORY || s.disabled || isOrigin(s) || s.get.get().isEmpty()) return false;
		ItemStack gone = s.get.get().copy();
		if (!s.set.apply(ItemStack.EMPTY)) return true;
		remember(gone);
		onChange.run();
		return true;
	}

	private void sweep() {
		if (sweepKey < 0) return;
		if (!InputConstants.isKeyDown(sweepKey)) {
			sweepKey = -1;
			swept = null;
			return;
		}
		Slot s = at(mouseX, mouseY);
		// the slots are new objects after every change; in a list the next entry moves up into the same place
		if (s == null || swept != null && s.kind == swept.kind && s.x == swept.x && s.y == swept.y || !carried.isEmpty()) return;
		swept = s;
		empty(s);
	}

	// ---------------------------------------------------------------- rendering

	/** Draws the slots; call before the widgets. */
	public void render(GuiGraphicsExtractor g, Font font, int mx, int my) {
		mouseX = mx;
		mouseY = my;
		sweep();
		boolean pop = inPopup(mx, my);
		for (int pass = 0; pass < 2; pass++) {
		if (pass == 1) {
			if (popW <= 0) break;
			// the trash popup lies over the other slots
			g.nextStratum();
			g.fill(popX, popY, popX + popW, popY + popH, 0xFF7F1D1D);
			g.fill(popX + 1, popY + 1, popX + popW - 1, popY + popH - 1, 0xF50F172A);
		}
		for (Slot s : slots) {
			if ((s.kind == Kind.BIN) != (pass == 1)) continue;
			boolean hover = s.contains(mx, my) && !s.disabled && (pass == 1 || !pop);
			if (s.kind == Kind.TRASH) {
				renderTrash(g, s, hover);
				continue;
			}
			drawSlot(g, s.x, s.y, s.size, hover);
			if (s.kind == Kind.EDIT && s.key == selectedKey) {
				g.outline(s.x, s.y, s.size, s.size, COL_SELECTED);
			}
			int ix = s.x + (s.size - 16) / 2;
			int iy = s.y + (s.size - 16) / 2;
			ItemStack st = s.get.get();
			if (!st.isEmpty()) {
				g.item(st, ix, iy);
				g.itemDecorations(font, st, ix, iy);
				if (isOrigin(s)) {
					// shadow: the stack on the cursor came from here and comes back with a click
					g.fill(s.x + 1, s.y + 1, s.x + s.size - 1, s.y + s.size - 1, 0xB01E293B);
				}
			} else if (s.icon != null) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED, s.icon, ix, iy, 16, 16);
			} else if (s.emptyText != null) {
				g.centeredText(font, s.emptyText, s.x + s.size / 2, s.y + (s.size - 8) / 2, 0xFF4ADE80);
			}
			if (s.disabled) {
				g.fill(s.x + 1, s.y + 1, s.x + s.size - 1, s.y + s.size - 1, 0x99000000);
			}
		}
		}
	}

	/** The empty square of a slot, also for overviews that only show stacks. */
	public static void drawSlot(GuiGraphicsExtractor g, int x, int y, int size, boolean hover) {
		g.fill(x, y, x + size, y + size, COL_SLOT_EDGE);
		g.fill(x + 1, y + 1, x + size - 1, y + size - 1, hover ? COL_SLOT_HOVER : COL_SLOT);
	}

	/** The hotbar of your inventory (x, y, w, h), or null if it isn't shown. */
	public int[] hotbarArea() {
		for (Slot s : slots) if (s.kind == Kind.INVENTORY && s.key == 0) return new int[]{s.x, s.y, 9 * s.size, s.size};
		return null;
	}

	/** Draws these stacks over the hotbar slots of your inventory where they differ, marked with a green frame. */
	public void previewHotbar(GuiGraphicsExtractor g, Font font, List<ItemStack> stacks) {
		g.nextStratum();
		for (Slot s : slots) {
			if (s.kind != Kind.INVENTORY || s.key < 0 || s.key >= stacks.size() || ItemStack.matches(s.get.get(), stacks.get(s.key))) continue;
			g.fill(s.x + 1, s.y + 1, s.x + s.size - 1, s.y + s.size - 1, COL_SLOT);
			g.item(stacks.get(s.key), s.x + 1, s.y + 1);
			g.itemDecorations(font, stacks.get(s.key), s.x + 1, s.y + 1);
			g.outline(s.x, s.y, s.size, s.size, 0xFF16A34A);
		}
	}

	/** Destroy slot: a trash can, red while an item is on the cursor. */
	private void renderTrash(GuiGraphicsExtractor g, Slot s, boolean hover) {
		boolean armed = !carried.isEmpty();
		g.fill(s.x, s.y, s.x + s.size, s.y + s.size, armed ? 0xFF7F1D1D : COL_SLOT_EDGE);
		g.fill(s.x + 1, s.y + 1, s.x + s.size - 1, s.y + s.size - 1, hover && armed ? 0xFF991B1B : hover ? COL_SLOT_HOVER : COL_SLOT);
		de.cubenation.itemstudio.ContainerTools.trashCan(g, s.x + (s.size - 16) / 2, s.y + (s.size - 16) / 2);
	}

	/** Draws the cursor stack or the hovered slot's tooltip; call after the widgets. */
	public void renderOverlay(GuiGraphicsExtractor g, Font font, int mx, int my) {
		if (!carried.isEmpty()) {
			g.nextStratum();
			g.item(carried, mx - 8, my - 8);
			g.itemDecorations(font, carried, mx - 8, my - 8);
			return;
		}
		Slot s = at(mx, my);
		if (s == null) return;
		ItemStack st = s.get.get();
		if (!st.isEmpty()) {
			g.setTooltipForNextFrame(font, st, mx, my);
		} else if (s.emptyTip != null && s.emptyTip.startsWith("## ")) {
			de.cubenation.itemstudio.ContainerTools.help(g, font, s.emptyTip, 240, mx, my);
		} else if (s.emptyTip != null) {
			// wrapped, \n starts a new line
			java.util.List<net.minecraft.util.FormattedCharSequence> lines = new java.util.ArrayList<>();
			lines.addAll(TooltipFit.split(font, s.emptyTip, 200));
			g.setTooltipForNextFrame(font, lines, mx, my);
		}
	}

	/** The slot controls, for a help tooltip. */
	public static String controls() {
		return "## Slots\n"
			+ "Click: Pick up, put down or swap\n"
			+ "Right-click: Take half, or put down one\n"
			+ "Shift + Click: Move to the other side\n"
			+ "Middle-click: Take a full stack\n"
			+ "Ctrl + Middle-click: Take one item\n"
			+ "Shift + Middle-click: Copy a full stack to the other side\n"
			+ "Ctrl + Wheel: Change the count\n"
			+ de.cubenation.itemstudio.ContainerTools.deleteKeys() + ": Empty the slot (hold it to sweep)\n"
			+ "## Items from your inventory\n"
			+ "Taking an item leaves a shadow in its slot.\n"
			+ "Drop: Place it on a slot to copy it (in your inventory: move it)\n"
			+ "Drop: Place it on the shadow to put it back";
	}
}
