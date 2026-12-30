package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import org.apache.commons.lang3.math.Fraction;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Studio for components that hold several item stacks: {@code container} (slot grid with empty slots),
 * {@code bundle_contents} and {@code charged_projectiles} (ordered lists, the last cell adds an entry). It also collects
 * spawn eggs whose mobs are taken over ({@link Mode#SPAWN_EGGS}).
 * The slots work like an inventory ({@link SlotBoard}); the right side shows the selected stack.
 */
public class ItemListStudioScreen extends SlotScreen {
	public enum Mode {
		CONTAINER("Container Studio", "Slot"),
		BUNDLE("Bundle Studio", "Entry"),
		PROJECTILES("Charged Projectiles Studio", "Projectile"),
		SPAWN_EGGS("Add from Spawn Eggs", "Egg");

		final String title;
		final String unit;

		Mode(String title, String unit) {
			this.title = title;
			this.unit = unit;
		}
	}

	private static final int COLS = 9;
	private static final int CELL = SlotBoard.CELL;
	public static final int MAX_CONTAINER = 256;

	private final Mode mode;
	private final Consumer<List<ItemStack>> onSave;
	/** CONTAINER: one entry per slot (may be EMPTY). Lists: only non-empty stacks. */
	private final List<ItemStack> stacks;
	private int containerSize;
	private java.util.function.Predicate<ItemStack> accepts = s -> true;
	private String accepted = "";
	/** Slots of the placed block, 0 if unknown. */
	private final int blockSlots;
	private int scrollRows;
	private int gridRows;

	public ItemListStudioScreen(Screen parent, Mode mode, List<ItemStack> initial, Consumer<List<ItemStack>> onSave) {
		this(parent, mode, initial, 0, onSave);
	}

	/** @param blockSlots CONTAINER: slots of the block the item places (0 = unknown, then 27 or what is used) */
	public ItemListStudioScreen(Screen parent, Mode mode, List<ItemStack> initial, int blockSlots, Consumer<List<ItemStack>> onSave) {
		super(parent, Component.literal(mode.title));
		this.blockSlots = blockSlots;
		this.mode = mode;
		this.onSave = onSave;
		this.stacks = new ArrayList<>();
		for (ItemStack s : initial) {
			this.stacks.add(s == null ? ItemStack.EMPTY : s.copy());
		}
		if (mode == Mode.CONTAINER) {
			int used = lastUsedSlot() + 1;
			// the block's real size; items beyond it are kept visible (and warned about) instead of dropped silently
			containerSize = blockSlots > 0 ? Math.min(MAX_CONTAINER, Math.max(blockSlots, used))
				: Math.min(MAX_CONTAINER, Math.max(27, ((used + COLS - 1) / COLS) * COLS));
			while (stacks.size() < containerSize) {
				stacks.add(ItemStack.EMPTY);
			}
		} else {
			stacks.removeIf(ItemStack::isEmpty);
		}
		board.select(0);
		board.quickAdd(this::quickAdd);
	}

	/** Only these stacks can be put in, one item each; {@code what} says which ones. */
	public ItemListStudioScreen accepting(java.util.function.Predicate<ItemStack> test, String what) {
		this.accepts = test;
		this.accepted = what;
		return this;
	}

	private int lastUsedSlot() {
		for (int i = stacks.size() - 1; i >= 0; i--) {
			if (!stacks.get(i).isEmpty()) return i;
		}
		return -1;
	}

	/** Number of grid cells: container slots, or list entries plus one "+" cell. */
	private int cellCount() {
		return mode == Mode.CONTAINER ? containerSize : stacks.size() + 1;
	}

	private ItemStack stackAt(int i) {
		return i >= 0 && i < stacks.size() ? stacks.get(i) : ItemStack.EMPTY;
	}

	/** Stores a stack in a cell; in lists EMPTY removes the entry and the "+" cell appends. */
	private void setAt(int i, ItemStack s) {
		if (mode == Mode.CONTAINER) {
			if (i < stacks.size()) stacks.set(i, s);
			return;
		}
		if (i >= stacks.size()) {
			if (!s.isEmpty()) stacks.add(s);
		} else if (s.isEmpty()) {
			stacks.remove(i);
		} else {
			stacks.set(i, s);
		}
	}

	/** Shift+click from the inventory or search: first free slot, or the end of the list. */
	private void quickAdd(ItemStack s) {
		if (!accepts.test(s)) {
			board.status(accepted, true);
			return;
		}
		if (mode == Mode.SPAWN_EGGS) s = s.copyWithCount(1);
		if (mode != Mode.CONTAINER) {
			stacks.add(s);
			board.select(stacks.size() - 1);
			scrollTo(stacks.size() - 1);
			return;
		}
		for (int i = 0; i < containerSize; i++) {
			if (stacks.get(i).isEmpty()) {
				stacks.set(i, s);
				board.select(i);
				scrollTo(i);
				return;
			}
		}
		board.status("Container is full: raise Shown slots or clear a slot.", true);
	}

	private void scrollTo(int cell) {
		int row = cell / COLS;
		if (row < scrollRows) scrollRows = row;
		else if (gridRows > 0 && row >= scrollRows + gridRows) scrollRows = row - gridRows + 1;
	}

	private List<ItemStack> stacksToSave() {
		if (mode == Mode.CONTAINER) {
			List<ItemStack> out = new ArrayList<>(stacks.subList(0, Math.min(containerSize, stacks.size())));
			while (!out.isEmpty() && out.getLast().isEmpty()) {
				out.removeLast();
			}
			return out;
		}
		return new ArrayList<>(stacks);
	}

	@Override
	protected Object result() {
		return stacksToSave().stream().map(ItemStack::copy).toList();
	}

	@Override
	protected void save() {
		onSave.accept(stacksToSave());
	}

	@Override
	protected String subtitle() {
		return switch (mode) {
			case CONTAINER -> {
				int n = 0;
				for (ItemStack s : stacks) {
					if (!s.isEmpty()) n++;
				}
				yield n + " / " + containerSize + " slots filled";
			}
			case BUNDLE -> stacks.size() + " entries \u2014 fill " + bundleFillText();
			case SPAWN_EGGS -> stacks.size() + " to add";
			case PROJECTILES -> stacks.size() + " loaded projectile" + (stacks.size() == 1 ? "" : "s");
		};
	}

	private String bundleFillText() {
		try {
			List<ItemStackTemplate> list = new ArrayList<>();
			for (ItemStack s : stacks) {
				list.add(ItemStackTemplate.fromNonEmptyStack(s));
			}
			var w = new BundleContents(list).weight();
			if (w.result().isPresent()) {
				Fraction f = w.result().get();
				int units = f.multiplyBy(Fraction.getFraction(64, 1)).intValue();
				return units + " / 64" + (f.compareTo(Fraction.ONE) > 0 ? " \u26a0 over capacity" : "");
			}
			return "\u26a0 " + w.error().map(e -> e.message()).orElse("invalid");
		} catch (RuntimeException e) {
			return "?";
		}
	}

	@Override
	protected int wantedEditHeight() {
		return ((cellCount() + COLS - 1) / COLS) * CELL;
	}

	@Override
	protected void buildSlots() {
		gridRows = Math.max(1, editH / CELL);
		int total = cellCount();
		int totalRows = (total + COLS - 1) / COLS;
		scrollRows = Math.max(0, Math.min(scrollRows, totalRows - gridRows));
		int gx = editX + (editW - 6 - COLS * CELL) / 2;
		for (int r = 0; r < gridRows; r++) {
			for (int c = 0; c < COLS; c++) {
				int i = (r + scrollRows) * COLS + c;
				if (i >= total) return;
				SlotBoard.Slot slot = board.edit(i, gx + c * CELL, editY + r * CELL, () -> stackAt(i), s -> setAt(i, s)).accepts(accepts);
				if (mode == Mode.SPAWN_EGGS) slot.max(1);
				if (mode != Mode.CONTAINER && i == stacks.size()) {
					slot.emptyText("+").emptyTip("Click an item here to add it");
				} else if (mode == Mode.CONTAINER) {
					slot.emptyTip("Empty slot " + (i + 1));
				}
			}
		}
	}

	@Override
	protected boolean scrollEdit(double mouseX, double mouseY, double scrollY) {
		if (mouseX < editX || mouseX >= editX + editW || mouseY < editY || mouseY >= editY + editH) return false;
		int totalRows = (cellCount() + COLS - 1) / COLS;
		int next = Math.max(0, Math.min(totalRows - gridRows, scrollRows - (int) Math.signum(scrollY)));
		if (next != scrollRows) {
			scrollRows = next;
			this.init();
		}
		return true;
	}

	@Override
	protected void renderEdit(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int totalRows = (cellCount() + COLS - 1) / COLS;
		if (totalRows > gridRows) {
			ScrollPane.drawRowBar(graphics, editX + editW - 3, editY, editY + gridRows * CELL, scrollRows, gridRows, totalRows);
		}
	}

	@Override
	protected void buildDetails(FormBuilder form) {
		buildModeSettings(form);
		int sel = board.selected();
		if (sel < 0 || sel >= cellCount() || (mode != Mode.CONTAINER && sel >= stacks.size())) {
			form.note(mode == Mode.CONTAINER ? "Click a slot to see it here." : "Click an entry to see it here; the + cell adds one.");
			return;
		}
		ItemStack cur = stackAt(sel);
		form.heading(mode.unit + " " + (sel + 1));
		StackDetails.build(form, this, cur, mode.unit.toLowerCase() + " " + (sel + 1) + " of " + mode.title.replace(" Studio", "").toLowerCase(),
			mode == Mode.SPAWN_EGGS ? 1 : 99, s -> setAt(sel, s), this::rebuild);
		if (cur.isEmpty()) return;
		int bw = (form.width() - 8) / 3;
		int bx = form.x();
		int by = form.y();
		rightAdd.accept(new StyledButton(bx, by, bw, 18, Component.literal("\u25c0"), () -> move(-1))
			.withTooltipText(mode == Mode.CONTAINER ? "Swap with the previous slot" : "Move one position earlier"));
		rightAdd.accept(new StyledButton(bx + bw + 4, by, bw, 18, Component.literal("\u25b6"), () -> move(1))
			.withTooltipText(mode == Mode.CONTAINER ? "Swap with the next slot" : "Move one position later"));
		rightAdd.accept(new StyledButton(bx + (bw + 4) * 2, by, form.width() - (bw + 4) * 2, 18, Component.literal("Copy"), this::duplicate, 0xFF4ADE80)
			.withTooltipText(mode == Mode.CONTAINER ? "Copy into the next empty slot" : "Insert a copy after this entry"));
		form.gap(22);
		if (mode == Mode.PROJECTILES && !(cur.is(Items.ARROW) || cur.is(Items.TIPPED_ARROW) || cur.is(Items.SPECTRAL_ARROW)
			|| cur.is(Items.FIREWORK_ROCKET))) {
			form.note("\u26a0 Not an arrow or firework rocket \u2014 the crossbow may not fire it as expected.");
		}
		if (mode == Mode.BUNDLE && !BundleContents.canItemBeInBundle(cur)) {
			form.note("\u26a0 Vanilla does not allow this item in a bundle (e.g. shulker boxes or non-empty bundles).");
		}
	}

	private void buildModeSettings(FormBuilder form) {
		switch (mode) {
			case CONTAINER -> {
				form.number("Shown slots", "How many slots the grid shows (max 256). Chests, barrels and shulker boxes have 27, "
						+ "hoppers 5, dispensers/droppers/crafters 9. Only filled slots are stored; slots beyond this number are dropped on save.",
					containerSize, 1, MAX_CONTAINER, COLS, true, v -> {
						int n = (int) v;
						if (n != containerSize) {
							containerSize = n;
							while (stacks.size() < containerSize) {
								stacks.add(ItemStack.EMPTY);
							}
						}
					});
				if (blockSlots > 0) {
					form.note("This block has " + blockSlots + " slot" + (blockSlots == 1 ? "" : "s") + ".");
					int over = 0;
					for (int i = blockSlots; i < stacks.size(); i++) {
						if (!stacks.get(i).isEmpty()) over++;
					}
					if (over > 0) form.note("\u26a0 " + over + " item(s) lie beyond slot " + blockSlots + "; the placed block drops or ignores them.");
				}
				int lost = 0;
				for (int i = containerSize; i < stacks.size(); i++) {
					if (!stacks.get(i).isEmpty()) lost++;
				}
				if (lost > 0) form.note("\u26a0 " + lost + " item(s) lie beyond the shown slots and will be removed on save.");
			}
			case BUNDLE -> form.note("A bundle holds 64 units: a stack of 64 fills it, items that stack to 16 count 4 each, "
				+ "unstackable items 64 each. The last entry is taken out first.");
			case SPAWN_EGGS -> form.note(accepted + " Name and entity data are copied; the eggs in your inventory stay.");
			case PROJECTILES -> form.note("A crossbow fires every loaded projectile at once. Vanilla loads 1, or 3 with Multishot. "
				+ "Arrows (incl. tipped/spectral) and firework rockets are valid.");
		}
		form.gap(4);
	}

	private void move(int dir) {
		int sel = board.selected();
		int to = sel + dir;
		int limit = mode == Mode.CONTAINER ? containerSize : stacks.size();
		if (sel < 0 || to < 0 || to >= limit) return;
		ItemStack a = stacks.get(sel);
		stacks.set(sel, stacks.get(to));
		stacks.set(to, a);
		board.select(to);
		scrollTo(to);
		this.init();
	}

	private void duplicate() {
		int sel = board.selected();
		if (sel < 0 || sel >= stacks.size()) return;
		ItemStack copy = stacks.get(sel).copy();
		if (mode == Mode.CONTAINER) {
			for (int i = 0; i < containerSize; i++) {
				if (stacks.get(i).isEmpty()) {
					stacks.set(i, copy);
					board.select(i);
					scrollTo(i);
					this.init();
					return;
				}
			}
			board.status("Container is full.", true);
			return;
		}
		stacks.add(sel + 1, copy);
		board.select(sel + 1);
		this.init();
	}
}
