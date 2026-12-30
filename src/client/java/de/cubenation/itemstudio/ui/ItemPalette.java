package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.library.LibraryPanel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The bottom part of every slot screen: the player's inventory or a search over all items (like the creative search
 * tab, potions and enchanted books included), as {@link SlotBoard} slots. The tab and the search text are remembered
 * across screens.
 */
public final class ItemPalette {
	public static final int ROWS = 4;
	/** Tab row + gap + four slot rows + the gap before the hotbar. */
	public static final int HEIGHT = 16 + 3 + ROWS * SlotBoard.CELL + 4;
	public static final int WIDTH = 9 * SlotBoard.CELL;

	/** Width with your armor and off hand beside the inventory. */
	public static final int WIDTH_WORN = WIDTH + 2 * (SlotBoard.CELL + 4);
	private static final int OFFHAND = Inventory.SLOT_OFFHAND;
	/** Inventory indices from head to feet, then the off hand. */
	private static final int[] WORN = {39, 38, 37, 36, OFFHAND};
	private static final Identifier[] WORN_ICONS = {SlotBoard.HELMET, SlotBoard.CHESTPLATE, SlotBoard.LEGGINGS, SlotBoard.BOOTS, SlotBoard.SHIELD};
	private static final String[] WORN_TIPS = {"Your head", "Your chest", "Your legs", "Your feet", "Your off hand"};

	private static boolean searchTab;
	/** The Library tab (the {@link LibraryPanel}); {@link #searchTab} wins if both are set. */
	private static boolean libraryTab;
	/** No Library tab (the library screen itself). */
	private boolean noLibrary;
	private LibraryPanel panel;
	/** The recently deleted items popup above the trash can (click it with an empty cursor). */
	private boolean binOpen;
	private int binScroll, popX, popY, popCols, popRows;
	/** The popup may grow up to here (the top of the screen's slot area). */
	private int popupTop;
	/** Set by the Search tab: the screen focuses the new search box after the click (see {@link #takeFocusRequest}). */
	private boolean focusSearch;
	private static String query = "";
	private static List<ItemStack> allItems;

	private final SlotBoard board;
	private int x, y, w, h, gridY;
	/** Search grid: columns and rows that fit the area, and its left edge. */
	private int cols = 9, rows = ROWS, searchX;
	private int trashX;
	private int scroll;
	private List<ItemStack> results = List.of();
	private EditBox box;

	public ItemPalette(SlotBoard board) {
		this.board = board;
	}

	/** Leaves out the Library tab (used by the library screen, which shows the library itself). */
	public ItemPalette withoutLibrary() {
		this.noLibrary = true;
		return this;
	}

	/** The panel shown in the Library tab. */
	void libraryPanel(LibraryPanel panel) {
		this.panel = panel;
	}

	boolean showLibrary() {
		return libraryTab && !searchTab && !noLibrary && panel != null;
	}

	/**
	 * Adds the tab buttons, the search box and the slots in the area (x, y, w, h), at least {@link #WIDTH} ×
	 * {@link #HEIGHT}. The inventory is centered, with your armor and off hand where there is room; the search uses every column and row that fits.
	 * {@code rebuild} re-runs the screen's init after a tab switch.
	 */
	public void build(Font font, Consumer<AbstractWidget> add, int x, int y, int w, int h, Runnable rebuild) {
		this.x = x;
		this.y = y;
		this.w = Math.max(WIDTH, w);
		this.h = Math.max(HEIGHT, h);
		this.gridY = y + 19;
		this.cols = Math.max(9, (this.w - 6) / SlotBoard.CELL);
		this.rows = Math.max(ROWS, (this.h - 19) / SlotBoard.CELL);
		this.searchX = x + (this.w - 6 - cols * SlotBoard.CELL) / 2;
		this.trashX = x + this.w - SlotBoard.CELL;
		// full labels if the search box keeps some room, short ones otherwise (the tooltip says it in full)
		boolean full = this.w - SlotBoard.CELL - 4 - (font.width("Inventory") + font.width("Search")
			+ (noLibrary ? 0 : font.width("Library") + 14) + 28) >= 60;
		String invL = full ? "Inventory" : "Inv";
		String searchL = full ? "Search" : "Find";
		String libL = full ? "Library" : "Lib";
		int tabW = font.width(invL) + 12;
		int searchW = font.width(searchL) + 12;
		int libW = noLibrary ? -2 : font.width(libL) + 12;
		boolean lib = showLibrary();
		add.accept(new StyledButton(x, y, tabW, 15, Component.literal(invL), () -> {
			searchTab = false;
			libraryTab = false;
			rebuildSlots();
			rebuild.run();
		}).setHighlighted(!searchTab && !lib).withHelp("## Your inventory\nClick: Take a copy\nDrop: Place an item to put it in (Creative or OP)"));
		add.accept(new StyledButton(x + tabW + 2, y, searchW, 15, Component.literal(searchL), () -> {
			searchTab = true;
			focusSearch = true;
			rebuildSlots();
			rebuild.run();
		}).setHighlighted(searchTab).withHelp("## Search\nAll items, like the creative search tab\nClick: Take one\nMiddle-click: Take a full stack"));
		if (!noLibrary) {
			add.accept(new StyledButton(x + tabW + searchW + 4, y, libW, 15, Component.literal(libL), () -> {
				searchTab = false;
				libraryTab = true;
				rebuildSlots();
				rebuild.run();
			}).setHighlighted(lib).withHelp("## Library\nYour saved items, kept across sessions and servers\nDrop: Place to save a copy"));
		}
		board.toggleBin = () -> {
			binOpen = !binOpen;
			binScroll = 0;
			rebuildSlots();
		};
		box = null;
		if (lib) {
			panel.place(x, gridY, this.w, this.h - 19);
		} else if (searchTab) {
			int bx = x + tabW + searchW + libW + 8;
			box = new EditBox(font, bx, y + 1, trashX - 4 - bx, 13, Component.literal("Search items"));
			FormBuilder.hint(box, "Search by name or id…");
			box.setMaxLength(64);
			box.setValue(query);
			box.setResponder(v -> {
				query = v;
				scroll = 0;
				filter();
				rebuildSlots();
			});
			add.accept(box);
			filter();
		}
		rebuildSlots();
	}

	/** True once after a switch to the Search tab, so the screen can focus the search box for typing. */
	public boolean takeFocusRequest() {
		boolean r = focusSearch;
		focusSearch = false;
		return r && box != null;
	}

	public EditBox searchBox() {
		return box;
	}

	/** Top limit for the trash popup (it opens upwards from the trash can, over the edited slots). */
	public void popupTop(int top) {
		this.popupTop = top;
	}

	private void rebuildSlots() {
		board.clear(SlotBoard.Kind.INVENTORY);
		board.clear(SlotBoard.Kind.SEARCH);
		board.clear(SlotBoard.Kind.TRASH);
		board.clear(SlotBoard.Kind.BIN);
		board.popup(0, 0, 0, 0);
		board.add(SlotBoard.Kind.TRASH, -1, trashX, y - 2, () -> ItemStack.EMPTY, st -> false).emptyTip =
			binOpen ? null : "## Trash can\nClick: Show deleted items\nDrop: Place to delete\nQ / Delete: Empty the slot under the mouse";
		if (binOpen) buildPopup();
		if (showLibrary()) return;
		if (searchTab) {
			for (int i = 0; i < rows * cols; i++) {
				int idx = scroll * cols + i;
				if (idx >= results.size()) break;
				int sx = searchX + (i % cols) * SlotBoard.CELL;
				int sy = gridY + (i / cols) * SlotBoard.CELL;
				board.add(SlotBoard.Kind.SEARCH, -1, sx, sy, () -> idx < results.size() ? results.get(idx) : ItemStack.EMPTY,
					s -> false);
			}
			return;
		}
		int invX = x + (w - WIDTH) / 2;
		for (int k = 0; k < 36; k++) {
			int idx = k;
			int sx = invX + (k % 9) * SlotBoard.CELL;
			int sy = k < 9 ? gridY + 3 * SlotBoard.CELL + 4 : gridY + ((k - 9) / 9) * SlotBoard.CELL;
			board.add(SlotBoard.Kind.INVENTORY, idx, sx, sy, () -> invStack(idx), s -> board.writeInventory(idx, s));
		}
		// what you wear: armor left of the four rows and the off hand right of the hotbar, or all in a row below
		int hotbarY = gridY + 3 * SlotBoard.CELL + 4;
		boolean beside = w >= WIDTH_WORN;
		if (!beside && h < HEIGHT + SlotBoard.CELL + 4) return;
		for (int i = 0; i < WORN.length; i++) {
			int idx = WORN[i];
			int sx = !beside ? invX + i * SlotBoard.CELL : idx == OFFHAND ? invX + WIDTH + 4 : invX - SlotBoard.CELL - 4;
			int sy = !beside ? hotbarY + SlotBoard.CELL + 4 : idx == OFFHAND || i == 3 ? hotbarY : gridY + i * SlotBoard.CELL;
			board.add(SlotBoard.Kind.INVENTORY, idx, sx, sy, () -> invStack(idx), s -> board.writeInventory(idx, s))
				.max(idx == OFFHAND ? 99 : 1).icon(WORN_ICONS[i]).emptyTip(WORN_TIPS[i]);
		}
	}

	/** Popup with the recently deleted items, opening upwards from the trash can (downwards if there is no room). */
	private void buildPopup() {
		popCols = Math.max(1, Math.min(9, (w - 10) / SlotBoard.CELL));
		int room = y - 4 - popupTop - 26;
		popRows = Math.max(1, Math.min(3, room / SlotBoard.CELL));
		int pw = popCols * SlotBoard.CELL + 10;
		int ph = 16 + popRows * SlotBoard.CELL + 14;
		popX = Math.max(x, trashX + SlotBoard.CELL - pw);
		popY = room >= SlotBoard.CELL ? y - 4 - ph : y + 16;
		board.popup(popX, popY, pw, ph);
		for (int i = 0; i < popRows * popCols; i++) {
			int idx = binScroll * popCols + i;
			board.add(SlotBoard.Kind.BIN, idx, popX + 5 + (i % popCols) * SlotBoard.CELL, popY + 15 + (i / popCols) * SlotBoard.CELL,
				() -> idx < SlotBoard.DESTROYED.size() ? SlotBoard.DESTROYED.get(idx) : ItemStack.EMPTY, st -> false);
		}
	}

	private static ItemStack invStack(int idx) {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null ? ItemStack.EMPTY : mc.player.getInventory().getItem(idx);
	}

	private void filter() {
		String q = query.trim();
		if (q.isEmpty()) {
			results = new ArrayList<>(all());
			return;
		}
		record Found(ItemStack stack, int rank) {
		}
		List<Found> found = new ArrayList<>();
		for (ItemStack s : all()) {
			var id = BuiltInRegistries.ITEM.getKey(s.getItem());
			int rank = de.cubenation.itemstudio.SearchRank.of(q, s.getHoverName().getString(), id.getPath(), id.toString());
			if (rank < de.cubenation.itemstudio.SearchRank.NONE) found.add(new Found(s, rank));
		}
		// items that fit equally well stay in the order of the creative menu
		found.sort(java.util.Comparator.comparingInt(Found::rank));
		results = new ArrayList<>(found.stream().map(Found::stack).toList());
	}

	/** The creative search tab's items (with potions, enchanted books, …); every item once if that tab can't be built. */
	private static List<ItemStack> all() {
		if (allItems != null) return allItems;
		List<ItemStack> list = new ArrayList<>();
		Minecraft mc = Minecraft.getInstance();
		try {
			if (mc.player != null && mc.level != null) {
				CreativeModeTabs.tryRebuildTabContents(mc.player.connection.enabledFeatures(), true, mc.level.registryAccess());
				for (ItemStack s : CreativeModeTabs.searchTab().getDisplayItems()) list.add(s.copy());
			}
		} catch (RuntimeException ignored) {
			list.clear();
		}
		if (list.isEmpty()) {
			for (Item item : BuiltInRegistries.ITEM) {
				if (item != Items.AIR) list.add(new ItemStack(item));
			}
		}
		allItems = list;
		return list;
	}

	public boolean contains(double mx, double my) {
		return mx >= x && mx < x + w && my >= gridY && my < gridY + rows * SlotBoard.CELL + 4;
	}

	/** Wheel over the search results scrolls them. */
	public boolean mouseScrolled(double mx, double my, double scrollY) {
		if (binOpen && board.inPopup(mx, my)) {
			int total = (SlotBoard.DESTROYED.size() + popCols - 1) / popCols;
			int next = Math.max(0, Math.min(Math.max(0, total - popRows), binScroll - (int) Math.signum(scrollY)));
			if (next != binScroll) {
				binScroll = next;
				rebuildSlots();
			}
			return true;
		}
		if (!searchTab || !contains(mx, my)) return false;
		int total = (results.size() + cols - 1) / cols;
		int next = Math.max(0, Math.min(Math.max(0, total - rows), scroll - (int) Math.signum(scrollY)));
		if (next != scroll) {
			scroll = next;
			rebuildSlots();
		}
		return true;
	}

	/** Scrollbar of the search results and the "no match" note; call after {@link SlotBoard#render}. */
	public void render(GuiGraphicsExtractor g, Font font) {
		renderSearch(g, font);
		if (!binOpen) return;
		int pw = popCols * SlotBoard.CELL + 10;
		g.text(font, "Recently deleted", popX + 5, popY + 4, 0xFFFCA5A5);
		SlotBoard.deletedNote(g, font, popX + 5, popY + 15 + popRows * SlotBoard.CELL + 4, pw - 8);
		int total = (SlotBoard.DESTROYED.size() + popCols - 1) / popCols;
		if (SlotBoard.DESTROYED.isEmpty()) {
			g.centeredText(font, "Nothing deleted yet", popX + pw / 2, popY + 15 + popRows * SlotBoard.CELL / 2 - 4, 0xFF94A3B8);
		} else if (total > popRows) {
			ScrollPane.drawRowBar(g, popX + pw - 4, popY + 15, popY + 15 + popRows * SlotBoard.CELL, binScroll, popRows, total);
		}
	}

	private void renderSearch(GuiGraphicsExtractor g, Font font) {
		if (!searchTab) return;
		int total = (results.size() + cols - 1) / cols;
		if (results.isEmpty()) {
			g.centeredText(font, "No item matches", x + w / 2, gridY + rows * SlotBoard.CELL / 2 - 4, 0xFF94A3B8);
		} else if (total > rows) {
			// (double) picks the overload that takes a scroll offset, not a pixel position
			ScrollPane.drawRowBar(g, searchX + cols * SlotBoard.CELL + 3, gridY, gridY + rows * SlotBoard.CELL, scroll, rows, total);
		}
	}
}
