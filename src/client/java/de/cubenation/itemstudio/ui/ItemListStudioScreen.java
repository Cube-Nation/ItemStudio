package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.SyncHandler;
import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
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
 * {@code bundle_contents} and {@code charged_projectiles} (ordered lists).
 * <p>
 * Left: the stacks as an inventory-style grid (click to select, hover for the item tooltip).
 * Right: item dropdown, count, "Edit components…" (opens a nested item inspector) and list actions.
 */
public class ItemListStudioScreen extends Screen {
	public enum Mode {
		CONTAINER("Container Studio", "Slot"),
		BUNDLE("Bundle Studio", "Entry"),
		PROJECTILES("Charged Projectiles Studio", "Projectile");

		final String title;
		final String unit;

		Mode(String title, String unit) {
			this.title = title;
			this.unit = unit;
		}
	}

	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_SLOT = 0xFF1E293B;
	private static final int COL_SLOT_HOVER = 0xFF334155;
	private static final int COL_SELECTED = 0xFF38BDF8;
	private static final int CELL = 20;
	private static final int COLS = 9;
	public static final int MAX_CONTAINER = 256;

	private final Screen parent;
	private final Mode mode;
	private final Consumer<List<ItemStack>> onSave;
	/** CONTAINER: one entry per slot (may be EMPTY). Lists: only non-empty stacks. */
	private final List<ItemStack> stacks;
	private int containerSize;
	/** Slots of the placed block, 0 if unknown. */
	private final int blockSlots;
	private int selected = -1;
	private int scrollRows = 0;

	private int panelX, panelY, panelW, panelH;
	private int leftX, rightX, colY, colW, colH;
	private int gridX, gridY, gridRows;

	private int rightScroll = 0;
	private int rightScrollFor = -1;
	private ScrollPane rightPane;
	private Consumer<net.minecraft.client.gui.components.AbstractWidget> rightAdd = this::addRenderableWidget;

	public ItemListStudioScreen(Screen parent, Mode mode, List<ItemStack> initial, Consumer<List<ItemStack>> onSave) {
		this(parent, mode, initial, 0, onSave);
	}

	/** @param blockSlots CONTAINER: slots of the block the item places (0 = unknown, then 27 or what is used) */
	public ItemListStudioScreen(Screen parent, Mode mode, List<ItemStack> initial, int blockSlots, Consumer<List<ItemStack>> onSave) {
		super(Component.literal(mode.title));
		this.blockSlots = blockSlots;
		this.parent = parent;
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
		if (!stacks.isEmpty() && (mode != Mode.CONTAINER || !stacks.getFirst().isEmpty())) {
			selected = 0;
		}
	}

	private int lastUsedSlot() {
		for (int i = stacks.size() - 1; i >= 0; i--) {
			if (!stacks.get(i).isEmpty()) {
				return i;
			}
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

	private List<ItemStack> result() {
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
	protected void init() {
		this.clearWidgets();
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;
		colY = panelY + 34;
		colH = panelH - 42;
		int leftW = Math.max(COLS * CELL + 24, (panelW - 24) * 2 / 5);
		colW = panelW - 24 - leftW;
		leftX = panelX + 8;
		rightX = leftX + leftW + 8;

		gridX = leftX + 10;
		gridY = colY + 30;
		// Player inventory (3 rows + hotbar) at the bottom of the left pane, for drag & drop in both directions
		invY = colY + colH - 8 - 14 - (4 * CELL + 4);
		invLabelY = invY - 13;
		gridRows = Math.max(2, (invLabelY - 6 - gridY) / CELL);
		int totalRows = (cellCount() + COLS - 1) / COLS;
		scrollRows = Math.max(0, Math.min(scrollRows, totalRows - gridRows));

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), () -> {
			onSave.accept(result());
			onClose();
		}, 0xFF22C55E).withTooltipText("Write the items back to the component"));

		this.addRenderableWidget(new TextLabel(leftX + 10, colY + 8, leftW - 20, 12, this::gridHeader, FormBuilder.COL_HEADING));

		if (rightScrollFor != selected) {
			rightScroll = 0;
			rightScrollFor = selected;
		}
		rightPane = new ScrollPane(rightX, colY, colW, colH);
		rightAdd = rightPane.adder(this::addRenderableWidget);
		FormBuilder form = new FormBuilder(this.font, rightAdd, rightX + 8, colY + 8 - rightScroll, colW - 16);
		buildModeSettings(form);
		buildSelectionEditor(form);
		int clamped = rightPane.finish(form.y(), rightScroll, v -> { rightScroll = v; this.init(); });
		if (clamped != rightScroll) {
			rightScroll = clamped;
			this.init();
		}
	}

	private Component gridHeader() {
		return switch (mode) {
			case CONTAINER -> Component.literal(countNonEmpty() + " / " + containerSize + " slots filled");
			case BUNDLE -> Component.literal(stacks.size() + " entries — fill " + bundleFillText());
			case PROJECTILES -> Component.literal(stacks.size() + " loaded projectile" + (stacks.size() == 1 ? "" : "s"));
		};
	}

	private int countNonEmpty() {
		int n = 0;
		for (ItemStack s : stacks) {
			if (!s.isEmpty()) n++;
		}
		return n;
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
				return units + " / 64" + (f.compareTo(Fraction.ONE) > 0 ? " ⚠ over capacity" : "");
			}
			return "⚠ " + w.error().map(e -> e.message()).orElse("invalid");
		} catch (RuntimeException e) {
			return "?";
		}
	}

	private void buildModeSettings(FormBuilder form) {
		switch (mode) {
			case CONTAINER -> {
				form.heading("Container");
				form.number("Shown slots", "How many slots the grid shows (max 256). Chests, barrels and shulker boxes have 27, "
						+ "hoppers 5, dispensers/droppers/crafters 9. Only filled slots are stored; slots beyond this number are dropped on save.",
					containerSize, 1, MAX_CONTAINER, COLS, true, v -> {
						int n = (int) v;
						if (n != containerSize) {
							containerSize = n;
							while (stacks.size() < containerSize) {
								stacks.add(ItemStack.EMPTY);
							}
							if (selected >= containerSize) {
								selected = -1;
							}
						}
					});
				if (blockSlots > 0) {
					form.note("This block has " + blockSlots + " slot" + (blockSlots == 1 ? "" : "s") + ".");
					int over = 0;
					for (int i = blockSlots; i < stacks.size(); i++) {
						if (!stacks.get(i).isEmpty()) over++;
					}
					if (over > 0) form.note("⚠ " + over + " item(s) lie beyond slot " + blockSlots + "; the placed block drops or ignores them.");
				}
				int lost = 0;
				for (int i = containerSize; i < stacks.size(); i++) {
					if (!stacks.get(i).isEmpty()) lost++;
				}
				if (lost > 0) {
					form.note("⚠ " + lost + " item(s) lie beyond the shown slots and will be removed on save.");
				}
			}
			case BUNDLE -> form.note("A bundle holds 64 units: a stack of 64 items fills it, items that stack to 16 count 4 each, "
				+ "unstackable items 64 each. The game shows entries in this order; the last one is taken out first.");
			case PROJECTILES -> form.note("A crossbow fires every loaded projectile at once. Vanilla loads 1, or 3 with Multishot. "
				+ "Arrows (incl. tipped/spectral) and firework rockets are valid; other items may behave oddly.");
		}
		form.gap(4);
	}

	private void buildSelectionEditor(FormBuilder form) {
		int cellsTotal = cellCount();
		if (selected < 0 || selected >= cellsTotal) {
			form.note(mode == Mode.CONTAINER ? "Click a slot on the left to fill or edit it." : "Click an entry on the left, or + to add one.");
			form.note("Right-click a slot for more. Wheel over a stack: count (fast = big steps, again at the max = above it). "
				+ "Middle-click: full stack. Q or Delete: empty the selected slot. Shift+click: copy to your inventory.");
			if (mode != Mode.CONTAINER) {
				addItemDropdown(form, "Add item", ItemStack.EMPTY, picked -> {
					stacks.add(picked);
					selected = stacks.size() - 1;
				});
			}
			return;
		}
		ItemStack cur = stackAt(selected);
		form.heading(mode.unit + " " + (selected + 1));
		if (cur.isEmpty()) {
			form.note(mode == Mode.CONTAINER ? "This slot is empty." : "Pick an item to add a new entry.");
			addItemDropdown(form, "Item", cur, picked -> {
				if (mode == Mode.CONTAINER) {
					stacks.set(selected, picked);
				} else {
					stacks.add(picked);
					selected = stacks.size() - 1;
				}
			});
			return;
		}

		addItemDropdown(form, "Item", cur, picked -> stacks.set(selected, withItem(stacks.get(selected), picked.getItem())),
			fromInv -> stacks.set(selected, fromInv));
		int idx = selected;
		form.number("Count", "Stack size of this " + mode.unit.toLowerCase() + " (1 – 99).", cur.getCount(), 1, 99, 1, true, v -> {
			ItemStack s = stacks.get(idx).copy();
			s.setCount((int) v);
			stacks.set(idx, s);
		});
		int patchSize = cur.getComponentsPatch().size();
		form.button("Edit components… (" + patchSize + " changed)", "Open this stack in a nested inspector to change its name, "
			+ "enchantments, contents and so on. Use \"Save to parent\" there to come back.", 0xFF38BDF8, () -> {
			String label = mode.unit + " " + (idx + 1) + " of " + mode.title.replace(" Studio", "").toLowerCase();
			Minecraft.getInstance().gui.setScreen(new ItemComponentInspectorScreen(this, stacks.get(idx), label, edited -> {
				if (idx < stacks.size()) {
					stacks.set(idx, edited);
				}
			}));
		});

		int bw = (form.width() - 12) / 4;
		int by = form.y();
		int bx = form.x();
		rightAdd.accept(new StyledButton(bx, by, bw, 18, Component.literal("◀"), () -> move(-1))
			.withTooltipText(mode == Mode.CONTAINER ? "Swap with the previous slot" : "Move one position earlier"));
		rightAdd.accept(new StyledButton(bx + bw + 4, by, bw, 18, Component.literal("▶"), () -> move(1))
			.withTooltipText(mode == Mode.CONTAINER ? "Swap with the next slot" : "Move one position later"));
		rightAdd.accept(new StyledButton(bx + (bw + 4) * 2, by, bw, 18, Component.literal("Copy"), this::duplicate, 0xFF4ADE80)
			.withTooltipText(mode == Mode.CONTAINER ? "Copy into the next empty slot" : "Insert a copy after this entry"));
		rightAdd.accept(new StyledButton(bx + (bw + 4) * 3, by, form.width() - (bw + 4) * 3, 18,
			Component.literal(mode == Mode.CONTAINER ? "× Clear" : "× Remove"), this::removeSelected, 0xFFF87171)
			.withTooltipText(mode == Mode.CONTAINER ? "Empty this slot" : "Remove this entry"));
		form.gap(26);
		if (mode == Mode.PROJECTILES && !(cur.is(Items.ARROW) || cur.is(Items.TIPPED_ARROW) || cur.is(Items.SPECTRAL_ARROW)
			|| cur.is(Items.FIREWORK_ROCKET))) {
			form.note("⚠ Not an arrow or firework rocket — the crossbow may not fire it as expected.");
		}
		if (mode == Mode.BUNDLE && !BundleContents.canItemBeInBundle(cur)) {
			form.note("⚠ Vanilla does not allow this item in a bundle (e.g. shulker boxes or non-empty bundles).");
		}
	}

	private void addItemDropdown(FormBuilder form, String label, ItemStack cur, Consumer<ItemStack> onPicked) {
		addItemDropdown(form, label, cur, onPicked, onPicked);
	}

	/** Item dropdown plus a "From inventory" button; {@code onInventory} receives the full inventory stack (count + components). */
	private void addItemDropdown(FormBuilder form, String label, ItemStack cur, Consumer<ItemStack> onPicked, Consumer<ItemStack> onInventory) {
		addItemIdDropdown(form, label, cur, onPicked);
		StyledButton inv = form.button("⬇ From inventory…", cur.isEmpty()
				? "Put a copy of a stack from your inventory here — count and all components included"
				: "Replace this stack with a copy of a stack from your inventory (count and components included)",
			0xFF4ADE80, () -> InventoryPicker.open(onInventory));
		inv.active = InventoryPicker.available();
	}

	private void addItemIdDropdown(FormBuilder form, String label, ItemStack cur, Consumer<ItemStack> onPicked) {
		String id = cur.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(cur.getItem()).toString();
		form.dropdown(label, "Choose the item (search by name or id).", options(), id,
			cur.isEmpty() ? null : cur.getHoverName().getString(), false, e -> {
				Identifier rl = Identifier.tryParse(e.id());
				if (rl == null) return;
				BuiltInRegistries.ITEM.getOptional(rl).ifPresent(item -> {
					if (item != Items.AIR) {
						onPicked.accept(new ItemStack(item));
					}
				});
			});
	}

	private List<RegistrySearchList.Entry> options() {
		List<RegistrySearchList.Entry> all = Choices.items();
		if (mode != Mode.PROJECTILES) {
			return all;
		}
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		List<RegistrySearchList.Entry> rest = new ArrayList<>();
		for (RegistrySearchList.Entry e : all) {
			String p = e.id();
			if (p.endsWith("arrow") || p.equals("minecraft:firework_rocket")) out.add(e);
			else rest.add(e);
		}
		out.addAll(rest);
		return out;
	}

	private static ItemStack withItem(ItemStack old, Item item) {
		Holder<Item> holder = BuiltInRegistries.ITEM.wrapAsHolder(item);
		return new ItemStack(holder, old.getCount(), old.getComponentsPatch());
	}

	private void move(int dir) {
		int to = selected + dir;
		int limit = mode == Mode.CONTAINER ? containerSize : stacks.size();
		if (selected < 0 || to < 0 || to >= limit) return;
		ItemStack a = stacks.get(selected);
		stacks.set(selected, stacks.get(to));
		stacks.set(to, a);
		selected = to;
		this.init();
	}

	private void duplicate() {
		if (selected < 0 || selected >= stacks.size()) return;
		ItemStack copy = stacks.get(selected).copy();
		if (mode == Mode.CONTAINER) {
			for (int i = 0; i < containerSize; i++) {
				if (stacks.get(i).isEmpty()) {
					stacks.set(i, copy);
					selected = i;
					this.init();
					return;
				}
			}
			return;
		}
		stacks.add(selected + 1, copy);
		selected++;
		this.init();
	}

	private void removeSelected() {
		if (selected < 0 || selected >= stacks.size()) return;
		if (mode == Mode.CONTAINER) {
			stacks.set(selected, ItemStack.EMPTY);
		} else {
			stacks.remove(selected);
			if (selected >= stacks.size()) selected = stacks.size() - 1;
		}
		this.init();
	}

	// ---------------------------------------------------------------- slot actions: right-click menu, keys, wheel

	private record MenuItem(String label, int color, Runnable action) {
	}

	private List<MenuItem> menu;
	private int menuX, menuY;
	private static final int MENU_ROW = 12;
	private final CountWheel countWheel = new CountWheel();

	private static int maxOf(ItemStack s) {
		return Math.max(1, s.getMaxStackSize());
	}

	/** Sets a stack's count; above its max stack size the stack's max_stack_size is raised too (like Apply does). */
	private void setCount(int idx, int n) {
		ItemStack cur = stackAt(idx);
		if (cur.isEmpty()) return;
		ItemStack s = cur.copy();
		if (n > maxOf(s)) {
			if (s.has(net.minecraft.core.component.DataComponents.MAX_DAMAGE)) {
				status("Damageable items can't stack above 1.", true);
				return;
			}
			s.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, n);
			status("Count " + n + ": max_stack_size of this stack raised to " + n + ".", false);
		}
		s.setCount(n);
		stacks.set(idx, s);
	}

	private void openSlotMenu(int i, double mx, double my) {
		selected = i;
		ItemStack s = stackAt(i);
		List<MenuItem> items = new ArrayList<>();
		if (!s.isEmpty()) {
			int n = s.getCount(), max = maxOf(s);
			if (n > 1) items.add(new MenuItem("Half (" + Math.max(1, n / 2) + ")", 0xFFE2E8F0, () -> setCount(i, Math.max(1, n / 2))));
			if (n > 1) items.add(new MenuItem("Count 1", 0xFFE2E8F0, () -> setCount(i, 1)));
			if (n < max) items.add(new MenuItem("Fill to " + max, 0xFFE2E8F0, () -> setCount(i, max)));
			items.add(new MenuItem(mode == Mode.CONTAINER ? "Copy into next free slot" : "Duplicate", 0xFF4ADE80, this::duplicate));
			items.add(new MenuItem("Copy to my inventory", 0xFFE2E8F0, () -> copyToInventory(i, -1)));
			items.add(new MenuItem("Edit components…", 0xFF60A5FA, () -> {
				String label = mode.unit + " " + (i + 1) + " of " + mode.title.replace(" Studio", "").toLowerCase();
				Minecraft.getInstance().gui.setScreen(new ItemComponentInspectorScreen(this, stacks.get(i), label, edited -> {
					if (i < stacks.size()) stacks.set(i, edited);
				}));
			}));
			items.add(new MenuItem("", 0, null));
			items.add(new MenuItem(mode == Mode.CONTAINER ? "× Clear slot" : "× Remove", 0xFFF87171, this::removeSelected));
		} else {
			Consumer<ItemStack> put = picked -> {
				if (mode == Mode.CONTAINER) {
					stacks.set(i, picked);
					selected = i;
				} else {
					stacks.add(picked);
					selected = stacks.size() - 1;
				}
			};
			items.add(new MenuItem("+ Item…", 0xFF4ADE80, () -> PickerScreen.open("Select item", "Search…", options(), "", false, e -> {
				Identifier rl = Identifier.tryParse(e.id());
				if (rl != null) BuiltInRegistries.ITEM.getOptional(rl).filter(it -> it != Items.AIR).ifPresent(it -> put.accept(new ItemStack(it)));
			})));
			if (InventoryPicker.available()) items.add(new MenuItem("+ From inventory…", 0xFF4ADE80, () -> InventoryPicker.open(put)));
		}
		int w = menuWidth(items);
		menu = items;
		menuX = (int) Math.min(mx, this.width - w - 2);
		menuY = (int) Math.min(my, this.height - items.size() * MENU_ROW - 6);
	}

	private int menuWidth(List<MenuItem> items) {
		int w = 0;
		for (MenuItem m : items) w = Math.max(w, this.font.width(m.label()));
		return w + 12;
	}

	private int menuIndex(double mx, double my) {
		if (menu == null) return -1;
		if (mx < menuX || mx >= menuX + menuWidth(menu) || my < menuY + 2) return -1;
		int i = (int) ((my - menuY - 2) / MENU_ROW);
		return i < menu.size() ? i : -1;
	}

	private void renderMenu(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		if (menu == null) return;
		g.nextStratum();
		int w = menuWidth(menu), h = menu.size() * MENU_ROW + 4;
		g.fill(menuX, menuY, menuX + w, menuY + h, 0xF00F172A);
		g.outline(menuX, menuY, w, h, 0xFF475569);
		int hi = menuIndex(mouseX, mouseY);
		for (int i = 0; i < menu.size(); i++) {
			int ry = menuY + 2 + i * MENU_ROW;
			MenuItem m = menu.get(i);
			if (m.action() == null) {
				g.fill(menuX + 4, ry + MENU_ROW / 2, menuX + w - 4, ry + MENU_ROW / 2 + 1, 0xFF475569);
				continue;
			}
			if (i == hi) g.fill(menuX + 1, ry, menuX + w - 1, ry + MENU_ROW, 0xFF334155);
			g.text(this.font, m.label(), menuX + 6, ry + 2, m.color());
		}
	}

	/** Q or Delete empties the selected slot (Q throws an item out in the inventory); Escape closes the menu. */
	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		if (menu != null && event.key() == InputConstants.KEY_ESCAPE) {
			menu = null;
			return true;
		}
		boolean typing = this.getFocused() instanceof net.minecraft.client.gui.components.EditBox;
		if (!typing && (event.key() == InputConstants.KEY_Q || event.key() == InputConstants.KEY_DELETE)
			&& selected >= 0 && !stackAt(selected).isEmpty()) {
			removeSelected();
			return true;
		}
		return super.keyPressed(event);
	}

	// ---------------------------------------------------------------- player inventory & drag and drop

	private int invY, invLabelY;
	private int pressContainer = -1, pressInv = -1;
	private double pressX, pressY;
	private boolean dragging;
	private String status;
	private boolean statusError;
	private long statusUntil;

	private void status(String msg, boolean error) {
		status = msg;
		statusError = error;
		statusUntil = System.currentTimeMillis() + 3500;
	}

	/** Inventory index (0-8 hotbar, 9-35 main) under the mouse, or -1. */
	private int invCellAt(double mx, double my) {
		if (mx < gridX || mx >= gridX + COLS * CELL || my < invY) return -1;
		int c = (int) ((mx - gridX) / CELL);
		double ry = my - invY;
		if (ry < 3 * CELL) {
			return 9 + (int) (ry / CELL) * 9 + c;
		}
		ry -= 3 * CELL + 4;
		if (ry >= 0 && ry < CELL) return c;
		return -1;
	}

	private int invCellX(int invIdx) {
		return gridX + (invIdx % 9) * CELL;
	}

	private int invCellY(int invIdx) {
		return invIdx < 9 ? invY + 3 * CELL + 4 : invY + ((invIdx - 9) / 9) * CELL;
	}

	private static ItemStack invStack(int invIdx) {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null ? ItemStack.EMPTY : mc.player.getInventory().getItem(invIdx);
	}

	/** Copies an inventory stack into the selected empty slot, else the first free slot (container) or the end (lists). */
	private void addFromInventory(int invIdx) {
		ItemStack s = invStack(invIdx);
		if (s.isEmpty()) return;
		placeAt(-1, s.copy());
	}

	/** Puts a stack at a target cell (-1 = selected empty slot / first free slot / end of list). */
	private void placeAt(int target, ItemStack stack) {
		if (mode == Mode.CONTAINER) {
			int t = target;
			if (t < 0) {
				t = selected >= 0 && selected < containerSize && stacks.get(selected).isEmpty() ? selected : -1;
				for (int i = 0; t < 0 && i < containerSize; i++) {
					if (stacks.get(i).isEmpty()) t = i;
				}
			}
			if (t < 0 || t >= containerSize) {
				status("Container is full: raise Shown slots or clear a slot.", true);
				return;
			}
			stacks.set(t, stack);
			selected = t;
		} else {
			int t = target < 0 || target > stacks.size() ? stacks.size() : target;
			stacks.add(t, stack);
			selected = t;
		}
		status("Added " + stack.getHoverName().getString() + " x" + stack.getCount() + ".", false);
	}

	private void copyToInventory(int containerIdx, int invIdx) {
		ItemStack s = stackAt(containerIdx);
		if (s.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (!SyncHandler.canWriteInventory(mc)) {
			status("Needs Creative mode or OP rights to put items into your inventory.", true);
			return;
		}
		int target = invIdx;
		if (target < 0) {
			for (int i = 0; i < 36 && target < 0; i++) {
				if (invStack(i).isEmpty()) target = i;
			}
			if (target < 0) {
				status("Your inventory is full.", true);
				return;
			}
		}
		if (mc.level == null) return;
		SyncHandler.ApplyResult res = SyncHandler.putIntoInventory(mc, target, s, mc.level.registryAccess());
		status(res.success() ? s.getHoverName().getString() + " \u2192 " + (target < 9 ? "hotbar " + (target + 1) : "inventory slot " + (target - 8))
			: res.message(), !res.success());
	}

	private void moveWithin(int from, int to) {
		if (from == to || from < 0) return;
		if (mode == Mode.CONTAINER) {
			if (to < 0 || to >= containerSize) return;
			ItemStack a = stacks.get(from);
			stacks.set(from, stacks.get(to));
			stacks.set(to, a);
			selected = to;
		} else {
			if (from >= stacks.size()) return;
			ItemStack a = stacks.remove(from);
			int t = Math.min(Math.max(0, to > from ? to - 1 : to), stacks.size());
			stacks.add(t, a);
			selected = t;
		}
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (pressContainer >= 0 || pressInv >= 0) {
			if (!dragging && Math.abs(event.x() - pressX) + Math.abs(event.y() - pressY) > 4) {
				dragging = true;
			}
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (pressContainer >= 0 || pressInv >= 0) {
			int fromC = pressContainer, fromI = pressInv;
			boolean wasDrag = dragging;
			pressContainer = -1;
			pressInv = -1;
			dragging = false;
			int toC = cellAt(event.x(), event.y());
			int toI = invCellAt(event.x(), event.y());
			if (wasDrag) {
				if (fromC >= 0 && toC >= 0) {
					moveWithin(fromC, toC);
				} else if (fromC >= 0 && toI >= 0) {
					copyToInventory(fromC, toI);
				} else if (fromI >= 0 && toC >= 0) {
					ItemStack s = invStack(fromI);
					if (!s.isEmpty()) placeAt(toC, s.copy());
				}
			} else if (fromI >= 0) {
				addFromInventory(fromI);
			}
			this.init();
			super.mouseReleased(event);
			return true;
		}
		return super.mouseReleased(event);
	}

	private int cellAt(double mx, double my) {
		if (mx < gridX || my < gridY) return -1;
		int c = (int) ((mx - gridX) / CELL);
		int r = (int) ((my - gridY) / CELL);
		if (c >= COLS || r >= gridRows) return -1;
		int i = (r + scrollRows) * COLS + c;
		return i < cellCount() ? i : -1;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (menu != null) {
			int mi = menuIndex(event.x(), event.y());
			List<MenuItem> m = menu;
			menu = null;
			if (mi >= 0 && m.get(mi).action() != null) {
				m.get(mi).action().run();
				if (Minecraft.getInstance().gui.screen() == this) this.init();
			}
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			int i = cellAt(event.x(), event.y());
			if (i >= 0) {
				openSlotMenu(i, event.x(), event.y());
				this.init();
				return true;
			}
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_MIDDLE) {
			int i = cellAt(event.x(), event.y());
			if (i >= 0 && !stackAt(i).isEmpty()) {
				// like middle-click in creative: a full stack
				selected = i;
				setCount(i, maxOf(stackAt(i)));
				this.init();
				return true;
			}
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int i = cellAt(event.x(), event.y());
			if (i >= 0) {
				if (event.hasShiftDown()) {
					copyToInventory(i, -1);
					return true;
				}
				selected = i;
				if (!stackAt(i).isEmpty()) {
					pressContainer = i;
					pressX = event.x();
					pressY = event.y();
				}
				this.init();
				return true;
			}
			int k = invCellAt(event.x(), event.y());
			if (k >= 0 && !invStack(k).isEmpty()) {
				pressInv = k;
				pressX = event.x();
				pressY = event.y();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (menu != null) return true;
		int ci = cellAt(mouseX, mouseY);
		if (ci >= 0 && !stackAt(ci).isEmpty()) {
			ItemStack s = stackAt(ci);
			int next = countWheel.step(s.getCount(), maxOf(s),
				s.has(net.minecraft.core.component.DataComponents.MAX_DAMAGE), scrollY);
			if (next != s.getCount()) {
				selected = ci;
				setCount(ci, next);
				this.init();
			}
			return true;
		}
		if (mouseX >= leftX && mouseX < leftX + COLS * CELL + 24 && mouseY >= colY && mouseY < invLabelY) {
			int totalRows = (cellCount() + COLS - 1) / COLS;
			scrollRows = Math.max(0, Math.min(totalRows - gridRows, scrollRows - (int) Math.signum(scrollY)));
			return true;
		}
		if (rightPane != null && rightPane.contains(mouseX, mouseY) && rightPane.maxScroll() > 0) {
			int next = rightPane.scrollBy(rightScroll, scrollY);
			if (next != rightScroll) {
				rightScroll = next;
				this.init();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG_OUTER);
		graphics.outline(panelX, panelY, panelW, panelH, COL_BORDER);
		graphics.text(this.font, mode.title, panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		int leftW = rightX - 8 - leftX;
		graphics.fill(leftX, colY, leftX + leftW, colY + colH, COL_BG_PANE);
		graphics.outline(leftX, colY, leftW, colH, COL_BORDER);
		graphics.fill(rightX, colY, rightX + colW, colY + colH, COL_BG_PANE);
		graphics.outline(rightX, colY, colW, colH, COL_BORDER);

		int hovered = cellAt(mouseX, mouseY);
		int total = cellCount();
		for (int r = 0; r < gridRows; r++) {
			for (int c = 0; c < COLS; c++) {
				int i = (r + scrollRows) * COLS + c;
				if (i >= total) break;
				int x = gridX + c * CELL;
				int y = gridY + r * CELL;
				graphics.fill(x, y, x + CELL - 2, y + CELL - 2, i == hovered ? COL_SLOT_HOVER : COL_SLOT);
				if (i == selected) {
					graphics.outline(x - 1, y - 1, CELL, CELL, COL_SELECTED);
				}
				if (mode != Mode.CONTAINER && i == stacks.size()) {
					graphics.text(this.font, "+", x + 6, y + 5, 0xFF4ADE80);
					continue;
				}
				ItemStack s = stackAt(i);
				if (!s.isEmpty()) {
					graphics.item(s, x + 1, y + 1);
					graphics.itemDecorations(this.font, s, x + 1, y + 1);
				}
			}
		}
		int totalRows = (total + COLS - 1) / COLS;
		String rowsInfo = totalRows > gridRows
			? "  \u00b7  rows " + (scrollRows + 1) + "-" + Math.min(totalRows, scrollRows + gridRows) + "/" + totalRows : "";

		// Player inventory
		graphics.fill(leftX + 4, invLabelY - 4, leftX + leftW - 4, invLabelY - 3, COL_BORDER);
		graphics.text(this.font, this.font.plainSubstrByWidth("Your inventory \u2014 drag \u21c4" + rowsInfo, leftW - 20), gridX, invLabelY, FormBuilder.COL_HEADING);
		int hoveredInv = invCellAt(mouseX, mouseY);
		for (int k = 0; k < 36; k++) {
			int x = invCellX(k);
			int y = invCellY(k);
			graphics.fill(x, y, x + CELL - 2, y + CELL - 2, k == hoveredInv ? COL_SLOT_HOVER : COL_SLOT);
			ItemStack s = invStack(k);
			if (!s.isEmpty()) {
				graphics.item(s, x + 1, y + 1);
				graphics.itemDecorations(this.font, s, x + 1, y + 1);
			}
		}
		boolean showStatus = status != null && System.currentTimeMillis() < statusUntil;
		String hint = showStatus ? status : "Click = add \u00b7 Shift+click slot = copy to inventory";
		graphics.text(this.font, this.font.plainSubstrByWidth(hint, leftW - 20), gridX, colY + colH - 12,
			showStatus ? (statusError ? FormBuilder.COL_ERROR : FormBuilder.COL_OK) : FormBuilder.COL_MUTED);
		if (dragging) {
			int dropC = cellAt(mouseX, mouseY);
			if (dropC >= 0) {
				int r = dropC / COLS - scrollRows;
				graphics.outline(gridX + (dropC % COLS) * CELL - 1, gridY + r * CELL - 1, CELL, CELL, 0xFF4ADE80);
			} else if (hoveredInv >= 0 && pressContainer >= 0) {
				graphics.outline(invCellX(hoveredInv) - 1, invCellY(hoveredInv) - 1, CELL, CELL, 0xFF4ADE80);
			}
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}
		if (dragging) {
			ItemStack d = pressContainer >= 0 ? stackAt(pressContainer) : invStack(pressInv);
			if (!d.isEmpty()) {
				graphics.item(d, mouseX - 8, mouseY - 8);
				graphics.itemDecorations(this.font, d, mouseX - 8, mouseY - 8);
			}
			return;
		}
		if (menu != null) {
			renderMenu(graphics, mouseX, mouseY);
			return;
		}
		if (hoveredInv >= 0 && !invStack(hoveredInv).isEmpty()) {
			graphics.setTooltipForNextFrame(this.font, invStack(hoveredInv), mouseX, mouseY);
		}
		if (hovered >= 0) {
			ItemStack s = stackAt(hovered);
			if (!s.isEmpty()) {
				graphics.setTooltipForNextFrame(this.font, s, mouseX, mouseY);
			} else {
				graphics.setTooltipForNextFrame(this.font, Component.literal(mode == Mode.CONTAINER
					? "Empty slot " + (hovered + 1) + " (right-click: add)" : "Add an item"), mouseX, mouseY);
			}
		}
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
