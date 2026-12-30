package de.cubenation.itemstudio.library;

import com.mojang.blaze3d.platform.InputConstants;
import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.ContainerTools;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.HelpText;
import de.cubenation.itemstudio.ui.NbtStudioScreen;
import de.cubenation.itemstudio.ui.ScrollPane;
import de.cubenation.itemstudio.ui.StackDetails;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The item library as one panel, the same in the inventory popup, in the editors and full screen: folders on the left
 * (names, icons or, in narrow places, only a list behind the folder name), search and menus on top and
 * the folder's grid below. It draws and handles everything itself, so it works over any screen; the {@link Host} supplies
 * the cursor.
 */
public final class LibraryPanel {
	/** What the panel needs from the screen it is in. */
	public interface Host {
		Screen screen();

		/** The stack on the cursor, EMPTY if none. */
		ItemStack carried();

		/** Puts a library copy on the cursor, or (EMPTY) takes one off it. */
		void carry(ItemStack copy);

		/** Shift+click: the copy goes where it is needed (inventory, first free slot). */
		void quick(ItemStack copy);

		void say(String message, boolean error);

		/** The player's own item on the cursor was saved (a copy; it is still there). */
		default void savedOwn() {
		}

		/** The stacks of the open container, or null if there is none. */
		default List<ItemStack> container() {
			return null;
		}

		/** True if {@link #container()} has something to offer; asked every frame. */
		default boolean hasContainer() {
			return false;
		}

		/** Shows how your hotbar would look after loading a row, if it is on screen. Only drawn, nothing changes. */
		default void previewHotbar(GuiGraphicsExtractor g, List<ItemStack> stacks) {
		}

		/** Your hotbar on this screen (x, y, w, h), or null. */
		default int[] hotbarArea() {
			return null;
		}

		/** Opens the full library, or null if this is it. */
		default Runnable expand() {
			return null;
		}
	}

	private static final int CELL = 18;
	private static final int BAR = 15;
	/** The line with name and buttons above each row of the replaced hotbars. */
	private static final int CAPTION = 14;
	private static final String RESTORE = "Restore";
	/** The column of row buttons: 12 px and a gap. */
	private static final int ROW_BUTTON = 13;
	/** The column of row numbers left of the slots. */
	private static final int NUMBER = 13;
	/** Row number, nine slots, row button and scrollbar. */
	public static final int GRID_W = NUMBER + 9 * CELL + ROW_BUTTON + 3;
	/** {@link #column}s beside the slots 0–8. */
	private static final int LOAD_COLUMN = 9, NUMBER_COLUMN = 10;
	private static final int ICONS_W = 21;
	/** Width with the column of folder icons. */
	public static final int WIDTH = GRID_W + ICONS_W;
	private static final int LINE = 13;
	/** Height the button for the open container adds. */
	public static final int FOOT = 18;

	private static final int EDGE = 0xFF0B1220;
	private static final int SLOT = 0xFF1E293B;
	private static final int HOVER = 0xFF334155;
	private static final int ACCENT = 0xFF38BDF8;
	private static final int TEXT = 0xFFF1F5F9;
	private static final int MUTED = 0xFF94A3B8;
	private static final int RED = 0xFFF87171;
	private static final int GREEN = 0xFF4ADE80;

	// remembered across screens
	private static String query = "";
	private static final Map<Long, Integer> SCROLL = new HashMap<>();
	/** A menu that waits for the panel to come back from the inspector. */
	private static Consumer<LibraryPanel> pending;

	private final Host host;
	private int x, y, w, h;
	private int side, gx, gridY, rows;
	/** Height of the button that saves the open container, 0 without one. */
	private int foot;
	private int searchScroll, sideScroll, listScroll;
	private boolean listOpen;
	private EditBox search;
	private int mouseX, mouseY;

	private static final int UNDO_H = 18, UNDO_MS = 6000;
	/** What the undo bar says, the change it would undo and when it goes away. */
	private String undoText;
	private Object undoOf;
	private long undoUntil;

	/** The library copy on the cursor, to tell it from the player's own items. */
	private ItemStack taken = ItemStack.EMPTY;
	/** Where {@link #taken} came from: that place shows a ghost, and another place of the folder moves it there. */
	private Library.Ref takenFrom;
	private Library.Ref pressed;
	/** An item this server doesn't know, picked up to move it: there is no stack for the cursor, so the panel draws a "?". */
	private Library.Ref held;
	/** Row whose number is held down, or -1. */
	private int pressedRow = -1;
	private boolean draggingBar;

	/** What an entry of the row menu shows while the mouse is on it. */
	private enum Preview { NONE, LOAD, SAVE }

	/** line: a thin line above it starts a new group. items: nine to show after the label, over: those while the mouse is on it. */
	private record Action(String label, int color, Runnable run, boolean line, Preview preview, List<Library.Item> items, List<Library.Item> over) {
		Action(String label, int color, Runnable run) {
			this(label, color, run, false, Preview.NONE);
		}

		Action(String label, int color, Runnable run, boolean line, Preview preview) {
			this(label, color, run, line, preview, null, null);
		}

		Action below() {
			return new Action(label, color, run, true, preview);
		}

		Action shows(Preview preview) {
			return new Action(label, color, run, line, preview);
		}
	}

	private List<Action> menu;
	private String menuTitle;
	private int menuX, menuY, menuW, menuScroll;
	/** The row the open menu belongs to, or -1. */
	private int menuRow = -1;

	/** The open window for the look of a folder, or null. */
	private FolderLook look;

	private EditBox prompt;
	private String promptTitle;
	private Consumer<String> promptDone;

	public LibraryPanel(Host host) {
		this.host = host;
	}

	/** Takes over the scroll positions of the panel shown here before (search and folder are shared anyway). */
	public void resume(LibraryPanel before) {
		searchScroll = before.searchScroll;
		sideScroll = before.sideScroll;
	}

	/** True if the panel has something to ask when it is shown again (after the inspector). */
	public static boolean waiting() {
		return pending != null;
	}

	// ---------------------------------------------------------------- layout

	public void place(int x, int y, int w, int h) {
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		side = w >= GRID_W + 80 ? Math.min(120, w - GRID_W - 4) : w >= WIDTH ? ICONS_W : 0;
		gx = x + side;
		foot = host.hasContainer() || emptyButton() ? FOOT : 0;
		h -= foot;
		gridY = y + BAR + 3;
		rows = Math.max(1, (y + h - gridY) / pitch());
	}

	/** The replaced hotbars are listed with a line of buttons above each. */
	private static boolean captions() {
		return query.isBlank() && Library.isReplaced(Library.active());
	}

	private static int pitch() {
		return captions() ? CELL + CAPTION : CELL;
	}

	/** Where the slots of this row are drawn. */
	private int rowY(int row) {
		return gridY + (row - scroll()) * pitch() + pitch() - CELL;
	}

	/** The button at the bottom empties the replaced hotbars instead of saving a container. */
	private boolean emptyButton() {
		return !listOpen && captions() && Library.active().rowCount() > 0;
	}

	private int captionRight() {
		return gx + NUMBER + 9 * CELL + ROW_BUTTON - 1;
	}

	private int restoreX() {
		return captionRight() - 15 - font().width(RESTORE) - 8;
	}

	/** Row of the replaced hotbars under the mouse outside its slots, or -1. */
	private int captionAt(double mx, double my) {
		int row = captions() && mx >= gx && mx < captionRight() ? rowAt(my) : -1;
		return row >= 0 && row < totalRows() && (my < rowY(row) || column(mx) > 8) ? row : -1;
	}

	private boolean onRestore(double mx, double my, int row) {
		return in(mx, my, restoreX(), rowY(row) - CAPTION + 1, font().width(RESTORE) + 8, CAPTION - 2);
	}

	private boolean onRemove(double mx, double my, int row) {
		return in(mx, my, captionRight() - 13, rowY(row) - CAPTION + 1, 13, CAPTION - 2);
	}

	private void restore(Library.Folder s, int row, double mx, double my) {
		int target = Library.replacedFrom(s, row);
		if (target >= 0) say(Library.restore(row, target));
		else hotbarMenu(s, row, mx, my);
	}

	private void deleteRow(Library.Folder s, int row) {
		Library.shiftRows(s, row, -1);
		said("Deleted the row");
	}

	private void emptyReplaced() {
		Library.emptyReplaced();
		said("Emptied Replaced hotbars");
	}

	/** Width left of the row buttons for the names of rows (full screen only). */
	private int namesW() {
		int free = w - side - GRID_W;
		return free >= 40 ? free - 4 : 0;
	}

	private static boolean in(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private boolean onMenu(double mx, double my) {
		return menu != null && in(mx, my, menuX, menuY, menuW, menuHeight());
	}

	/** Nothing lies over the panel. */
	private boolean free() {
		return menu == null && prompt == null && look == null;
	}

	/** True if the point is on the panel or its open menu. */
	public boolean covers(double mx, double my) {
		return in(mx, my, x, y, w, h) || onMenu(mx, my) || look != null && look.covers(mx, my);
	}

	private static Font font() {
		return Minecraft.getInstance().font;
	}

	/** What the grid shows: the open folder, or results from all of them. */
	private String title() {
		return searching() && !listOpen ? "All folders" : Library.active().name;
	}

	private int nameW() {
		int avail = w - side - (host.expand() != null ? 17 : 0) - 17;
		return Math.min(avail * 2 / 3, font().width(title()) + 18);
	}

	private int menuButtonX() {
		return x + w - 15 - (host.expand() != null ? 17 : 0);
	}

	private boolean searching() {
		return !query.isBlank();
	}

	// ---------------------------------------------------------------- content

	private int scroll() {
		return searching() ? searchScroll : SCROLL.getOrDefault(Library.active().id, 0);
	}

	private int totalRows() {
		// one empty row more than used, so there is always a place for something new
		if (searching()) return (Library.find(query).size() + 8) / 9;
		Library.Folder s = Library.active();
		return Library.isVanilla(s) || Library.isReplaced(s) ? s.rowCount() : s.rowCount() + 1;
	}

	private void scrollTo(int to) {
		int s = Math.max(0, Math.min(totalRows() - rows, to));
		if (searching()) searchScroll = s;
		else SCROLL.put(Library.active().id, s);
	}

	private void open(Library.Folder s) {
		Library.activate(s.id);
		listOpen = false;
		setQuery("");
	}

	private void setQuery(String q) {
		query = q;
		searchScroll = 0;
		if (search != null && !search.getValue().equals(q)) search.setValue(q);
	}

	/** Shows the item in its folder. */
	private void reveal(Library.Ref ref) {
		if (ref == null) return;
		Library.Folder s = Library.byId(ref.folder());
		if (s == null) return;
		open(s);
		int row = ref.cell() / 9;
		if (row < scroll() || row >= scroll() + rows) scrollTo(row - rows / 2);
	}

	/** Column 0–8 of the slots under the mouse, {@link #LOAD_COLUMN}, {@link #NUMBER_COLUMN}, or -1 for none. */
	private int column(double mx) {
		if (mx < gx) return -1;
		if (mx < gx + NUMBER) return NUMBER_COLUMN;
		int c = (int) ((mx - gx - NUMBER) / CELL);
		if (c < 9) return c;
		return mx < gx + NUMBER + 9 * CELL + ROW_BUTTON ? LOAD_COLUMN : -1;
	}

	/** Rows of the grid on screen; the vanilla hotbars are exactly nine, and nothing is saved below the replaced ones. */
	private int shownRows() {
		return !searching() && (Library.isVanilla(Library.active()) || captions()) ? Math.min(rows, totalRows() - scroll()) : rows;
	}

	/** Row of the open folder at this height, or -1. */
	private int rowAt(double my) {
		if (listOpen || searching() || my < gridY || my >= gridY + shownRows() * pitch()) return -1;
		return scroll() + (int) ((my - gridY) / pitch());
	}

	/** The row whose button or number is under the mouse, or -1; the last one is the first unused row. */
	private int rowControl(double mx, double my) {
		int row = !captions() && column(mx) >= LOAD_COLUMN ? rowAt(my) : -1;
		return row < totalRows() ? row : -1;
	}

	/** The cell under the mouse (also an empty one), or null; in search results only cells with an item. */
	private Library.Ref cellAt(double mx, double my) {
		int c = column(mx);
		if (listOpen || c < 0 || c > 8 || onUndoBar(mx, my)) return null;
		if (my < gridY || my >= gridY + shownRows() * pitch()) return null;
		if ((my - gridY) % pitch() < pitch() - CELL) return null;
		int cell = (scroll() + (int) ((my - gridY) / pitch())) * 9 + c;
		if (!searching()) return new Library.Ref(Library.active().id, cell);
		List<Library.Ref> found = Library.find(query);
		return cell < found.size() ? found.get(cell) : null;
	}

	private static List<Library.Folder> visibleFolders() {
		return Library.folders().stream().filter(s -> !s.archived || s == Library.active()).toList();
	}

	private static List<Library.Folder> archived() {
		return Library.folders().stream().filter(s -> s.archived).toList();
	}

	/** Index of the last entry in the left column: after the folders new folder, import and, if there is one, the archive. */
	private static int sideLast(int folders) {
		return folders + (archived().isEmpty() ? 1 : 2);
	}

	private int sideLine() {
		return side > ICONS_W ? 18 : CELL + 1;
	}

	private static final int SIDE_GAP = 5;

	/** True if a line is drawn above this entry of the list with that many folders: it separates the mod's folders from yours. */
	private static boolean lineAbove(int i, int folders) {
		return i == Library.folders().stream().filter(Library::fixed).count();
	}

	/** Top of the entry (folders, then the + entry) when the list starts at {@code from}. */
	private int sideTop(int i, int from, int folders) {
		int top = y + (i - from) * sideLine();
		for (int k = from + 1; k <= i; k++) if (lineAbove(k, folders)) top += SIDE_GAP;
		return top;
	}

	private boolean sideFits(int i, int from, int folders) {
		return sideTop(i, from, folders) + sideLine() - 1 <= y + h - foot;
	}

	private void scrollSide(int to) {
		int folders = visibleFolders().size();
		int max = 0;
		while (max < folders && !sideFits(sideLast(folders), max, folders)) max++;
		sideScroll = Math.max(0, Math.min(max, to));
	}

	private boolean onFoot(double mx, double my) {
		return foot > 0 && in(mx, my, gx, y + h - BAR, w - side, BAR);
	}

	/** Index of the folder under the mouse in the left column (after the folders: new folder, import, archive), or -1. */
	private int sideAt(double mx, double my) {
		if (side == 0 || !in(mx, my, x, y, side - 2, h)) return -1;
		int folders = visibleFolders().size();
		for (int i = sideScroll; i <= sideLast(folders) && sideFits(i, sideScroll, folders); i++) {
			int top = sideTop(i, sideScroll, folders);
			if (my >= top && my < top + sideLine()) return i;
		}
		return -1;
	}

	// ---------------------------------------------------------------- mouse

	public boolean mouseClicked(MouseButtonEvent event) {
		Library.settle();
		double mx = event.x();
		double my = event.y();
		int button = event.button();
		boolean right = button == InputConstants.MOUSE_BUTTON_RIGHT;
		if (menu != null) {
			if (onMenu(mx, my)) {
				Action a = menuAt(mx, my);
				if (a != null) {
					menu = null;
					a.run.run();
				}
				return true;
			}
			menu = null;
			return covers(mx, my);
		}
		if (look != null) {
			boolean on = covers(mx, my);
			if (!look.mouseClicked(event)) look = null;
			return on;
		}
		if (!covers(mx, my)) {
			unfocus();
			return false;
		}
		if (prompt != null) {
			if (!in(mx, my, prompt.getX() - 6, prompt.getY() - 16, prompt.getWidth() + 12, 38)) prompt = null;
			return true;
		}
		if (onUndoBar(mx, my)) {
			if (!right) undo();
			return true;
		}
		if (search != null) search.setFocused(in(mx, my, search.getX(), search.getY(), search.getWidth(), search.getHeight()));
		ItemStack carried = host.carried();
		int s = sideAt(mx, my);
		if (s >= 0) {
			List<Library.Folder> folders = visibleFolders();
			if (s == folders.size()) newFolderMenu(mx, my);
			else if (s == folders.size() + 1) importMenu(mx, my);
			else if (s > folders.size()) archiveMenu(mx, my);
			else folderClicked(folders.get(s), right, carried, mx, my);
			return true;
		}
		if (my < y + BAR) {
			if (in(mx, my, gx, y, nameW(), BAR)) {
				if (right) folderMenu(mx, my);
				else listOpen = !listOpen;
				listScroll = 0;
			} else if (in(mx, my, menuButtonX(), y, BAR, BAR)) {
				folderMenu(mx, my);
			} else if (host.expand() != null && mx >= x + w - BAR) {
				host.expand().run();
			} else if (search != null && search.isFocused() && right) {
				setQuery("");
			}
			return true;
		}
		if (onFoot(mx, my) && emptyButton()) {
			if (!right) emptyReplaced();
			return true;
		}
		if (onFoot(mx, my)) {
			kit("the container", host.container());
			return true;
		}
		if (listOpen) {
			List<Library.Folder> all = listed();
			int i = listScroll + (int) ((my - y - BAR - 3) / 16);
			if (my < y + BAR + 3 || i > all.size() + 1) return true;
			if (i == all.size()) newFolderMenu(mx, my);
			else if (i > all.size()) importMenu(mx, my);
			else folderClicked(all.get(i), right, carried, mx, my);
			return true;
		}
		if (mx >= x + w - 5 - namesW() && mx < x + w - namesW() && my >= gridY && totalRows() > rows) {
			draggingBar = true;
			return true;
		}
		int caption = carried.isEmpty() ? captionAt(mx, my) : -1;
		if (caption >= 0) {
			if (right) rowMenu(Library.active(), caption, mx, my);
			else if (onRestore(mx, my, caption)) restore(Library.active(), caption, mx, my);
			else if (onRemove(mx, my, caption)) deleteRow(Library.active(), caption);
			return true;
		}
		int row = rowControl(mx, my);
		if (row >= 0) {
			Library.Folder folder = Library.active();
			if (right) rowMenu(folder, row, mx, my);
			else if (button != InputConstants.MOUSE_BUTTON_LEFT) return true;
			else if (column(mx) == NUMBER_COLUMN) pressedRow = row;
			else if (folder.rowEmpty(row)) say(Library.saveHotbar(folder, row));
			else say(Library.loadRow(folder, row));
			return true;
		}
		Library.Ref ref = cellAt(mx, my);
		if (!carried.isEmpty()) {
			dropCarried(ref, carried, right, mx, my);
			return true;
		}
		if (held != null) {
			dropHeld(ref, right);
			return true;
		}
		Library.Item item = ref == null ? null : ref.item();
		if (item == null) return true;
		if (right) {
			itemMenu(ref, mx, my);
			return true;
		}
		ItemStack stack = Library.stack(item);
		if (stack.isEmpty() && (button != InputConstants.MOUSE_BUTTON_LEFT || event.hasShiftDown())) {
			host.say("Not available on this server: " + Library.itemId(item), true);
		} else if (button == InputConstants.MOUSE_BUTTON_MIDDLE) {
			ItemStack copy = event.hasControlDown() ? stack.copyWithCount(1) : fullStack(stack);
			if (event.hasShiftDown()) host.quick(copy);
			else take(copy);
		} else if (event.hasShiftDown()) {
			host.quick(stack.copy());
		} else {
			// taken on release: dragged to another place, it moves there instead
			pressed = ref;
		}
		return true;
	}

	/** Puts the unknown item down: on its own place or with a right-click it just goes back. */
	private void dropHeld(Library.Ref ref, boolean right) {
		Library.Ref from = held;
		if (right || searching() || from.equals(ref)) {
			held = null;
			return;
		}
		if (ref == null || Library.isReplaced(Library.active())) return;
		held = null;
		if (ref.folder() == from.folder()) Library.move(from, ref);
		else say(Library.moveTo(from, Library.active(), ref.cell()));
	}

	private static ItemStack fullStack(ItemStack s) {
		return s.copyWithCount(Math.min(99, Math.max(s.getCount(), s.getMaxStackSize())));
	}

	private void take(ItemStack copy) {
		taken = copy;
		takenFrom = null;
		host.carry(copy);
	}

	/** The place the copy on the cursor was picked up from, or null (once it is put down or its item has changed). */
	private Library.Ref ghost() {
		if (takenFrom == null) return null;
		ItemStack carried = host.carried();
		Library.Item item = takenFrom.item();
		if (carried.isEmpty() || carried != taken || item == null || !ItemStack.isSameItemSameComponents(Library.stack(item), carried)) takenFrom = null;
		return takenFrom;
	}

	/** An item on the cursor clicked onto the panel: a copy is saved there. */
	private void dropCarried(Library.Ref ref, ItemStack carried, boolean right, double mx, double my) {
		Library.Item there = ref == null ? null : ref.item();
		if (right && there != null) {
			itemMenu(ref, mx, my);
			return;
		}
		boolean own = carried != taken;
		Library.Ref from = ghost();
		if (from != null && ref != null && !right && !searching() && ref.folder() == from.folder()) {
			// back onto its ghost, or moved within the folder; other folders get a copy
			host.carry(ItemStack.EMPTY);
			Library.move(from, ref);
			return;
		}
		if (!own && there != null && ItemStack.matches(Library.stack(there), carried)) {
			// put back where it came from
			host.carry(ItemStack.EMPTY);
			return;
		}
		Library.Folder target = ref == null || searching() ? looseFolder() : Library.byId(ref.folder());
		if (from != null && !right && Library.isUnsorted(Library.byId(from.folder())) && !Library.fixed(target)) {
			// sorted into a folder, so no longer unsorted
			host.carry(ItemStack.EMPTY);
			say(Library.moveTo(from, target, ref == null || searching() ? 0 : ref.cell()));
			return;
		}
		ItemStack stack = right ? carried.copyWithCount(1) : carried;
		Library.Saved saved = ref == null || searching()
			? Library.add(looseFolder(), stack) : Library.addAt(Library.byId(ref.folder()), ref.cell(), stack);
		saved(saved, own);
	}

	/** Where an item goes without a chosen place: never into some gap of a vanilla or replaced hotbar. */
	public static Library.Folder looseFolder() {
		Library.Folder s = Library.active();
		return Library.isVanilla(s) || Library.isReplaced(s) ? Library.unsorted() : s;
	}

	private void saved(Library.Saved saved, boolean own) {
		host.say(saved.message(), saved.error());
		// the player's own item stays on the cursor, only library copies are used up
		if (saved.error()) return;
		if (own) host.savedOwn();
		else host.carry(ItemStack.EMPTY);
	}

	private void folderClicked(Library.Folder s, boolean right, ItemStack carried, double mx, double my) {
		if (held != null && !right && s.id != held.folder() && !Library.isVanilla(s) && !Library.isReplaced(s)) {
			Library.Ref from = held;
			held = null;
			say(Library.moveTo(from, s));
			return;
		}
		if (!carried.isEmpty() && !Library.isVanilla(s) && !Library.isReplaced(s)) {
			Library.Ref from = ghost();
			if (from != null && Library.isUnsorted(Library.byId(from.folder())) && !Library.fixed(s)) {
				host.carry(ItemStack.EMPTY);
				say(Library.moveTo(from, s));
				return;
			}
			saved(Library.add(s, carried), carried != taken);
			return;
		}
		// with an item for the vanilla hotbars, its place is chosen there
		open(s);
		if (right) folderMenu(mx, my);
	}

	/** True if the stack is a copy taken from this panel, not the player's own item. */
	public boolean isCopy(ItemStack stack) {
		return !stack.isEmpty() && stack == taken;
	}

	/** Ends a click or drag that began on the panel. Returns false if none did. */
	public boolean mouseReleased(MouseButtonEvent event) {
		if (draggingBar) {
			draggingBar = false;
			return true;
		}
		if (pressedRow >= 0) {
			int row = pressedRow;
			pressedRow = -1;
			rowDropped(Library.active(), row, event.x(), event.y());
			return true;
		}
		if (pressed == null) return false;
		Library.Ref from = pressed;
		pressed = null;
		Library.Item item = from.item();
		if (item == null) return true;
		boolean unknown = Library.stack(item).isEmpty();
		int s = sideAt(event.x(), event.y());
		if (s >= 0) {
			if (s < visibleFolders().size()) {
				Library.Folder to = visibleFolders().get(s);
				if (to.id == from.folder()) return true;
				if (Library.isVanilla(to) || Library.isReplaced(to)) {
					// opened with a copy on the cursor, to choose the place
					open(to);
					if (unknown) held = from;
					else take(Library.stack(item).copy());
				} else {
					say(Library.moveTo(from, to));
				}
			}
			return true;
		}
		Library.Ref to = cellAt(event.x(), event.y());
		if (to != null && !to.equals(from) && !searching()) {
			Library.move(from, to);
			return true;
		}
		if (to == null && covers(event.x(), event.y())) return true;
		boolean found = searching();
		if (unknown) {
			// found by the search, it is moved from its folder ("Show in its folder")
			if (from.equals(to) && !found) held = from;
			else host.say("Not available on this server: " + Library.itemId(item), true);
			return true;
		}
		take(Library.stack(item).copy());
		if (!found) takenFrom = from;
		return true;
	}

	/** A row number let go: on itself its menu, on another row they swap, on a folder a copy goes there. */
	private void rowDropped(Library.Folder s, int row, double mx, double my) {
		int side = sideAt(mx, my);
		if (side >= 0) {
			if (side >= visibleFolders().size() || s.rowEmpty(row)) return;
			Library.Folder to = visibleFolders().get(side);
			if (Library.isVanilla(to) && !Library.isVanilla(s)) hotbarMenu(s, row, mx, my);
			else if (to.id != s.id) say(Library.moveRow(s, row, to));
			return;
		}
		int to = covers(mx, my) ? rowAt(my) : -1;
		if (to == row) rowMenu(s, row, mx, my);
		else if (to >= 0 && to < totalRows()) Library.swapRows(s, row, to);
	}

	public boolean mouseScrolled(double mx, double my, double amount) {
		int by = -(int) Math.signum(amount);
		if (onMenu(mx, my)) {
			menuScroll = Math.max(0, Math.min(menu.size() - menuLines(), menuScroll + by));
			return true;
		}
		if (!covers(mx, my)) return false;
		if (Minecraft.getInstance().hasControlDown() && free() && pressed == null && host.carried().isEmpty() && Library.countWheel(cellAt(mx, my), amount)) return true;
		if (Library.justCounted()) return true;
		if (side > 0 && mx < gx) scrollSide(sideScroll + by);
		else if (listOpen) listScroll = Math.max(0, Math.min(listed().size() + 1 - listRows(), listScroll + by));
		else scrollTo(scroll() + by);
		return true;
	}

	// ---------------------------------------------------------------- keyboard

	public boolean typing() {
		return look != null || prompt != null || search != null && search.isFocused();
	}

	public void unfocus() {
		if (search != null) search.setFocused(false);
	}

	/** Closes whatever is open on top (menu, question, list, search); false if nothing was. */
	private boolean back() {
		if (menu != null) menu = null;
		else if (held != null) held = null;
		else if (prompt != null) prompt = null;
		else if (listOpen) listOpen = false;
		else if (search != null && search.isFocused()) {
			search.setFocused(false);
		} else return false;
		return true;
	}

	public boolean keyPressed(KeyEvent event) {
		// Ctrl itself stays held while scrolling
		if (event.key() != InputConstants.KEY_LCONTROL && event.key() != InputConstants.KEY_RCONTROL) Library.settle();
		if (look != null) {
			if (!look.keyPressed(event)) look = null;
			return true;
		}
		if (event.key() == InputConstants.KEY_ESCAPE) return back();
		boolean enter = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER;
		if (prompt != null) {
			if (enter) {
				Consumer<String> done = promptDone;
				String value = prompt.getValue();
				prompt = null;
				done.accept(value);
			} else {
				prompt.keyPressed(event);
			}
			return true;
		}
		if (search != null && search.isFocused()) {
			if (enter) {
				// the first hit right onto the cursor
				List<Library.Ref> found = searching() ? Library.find(query) : List.of();
				ItemStack first = found.isEmpty() ? ItemStack.EMPTY : Library.stack(found.getFirst().item());
				search.setFocused(false);
				if (!first.isEmpty() && host.carried().isEmpty()) take(first.copy());
			} else {
				search.keyPressed(event);
			}
			return true;
		}
		// the letter, not key(): that is the place on a US keyboard, where a German one has the Y;
		// wherever the mouse is, since a menu or button that deleted something may be beside the panel
		boolean z = event.shortcutKey() == InputConstants.KEYCODE_Z;
		if (event.hasControlDown() && (z || event.shortcutKey() == InputConstants.KEYCODE_Y)) {
			if (z && !event.hasShiftDown()) undo();
			else redo();
			return true;
		}
		if (!covers(mouseX, mouseY)) return false;
		Library.Ref ref = ContainerTools.isDelete(event) ? cellAt(mouseX, mouseY) : null;
		if (ref == null || ref.item() == null) return false;
		delete(ref);
		return true;
	}

	public boolean charTyped(CharacterEvent event) {
		if (look != null) {
			look.charTyped(event);
			return true;
		}
		EditBox box = prompt != null ? prompt : search != null && search.isFocused() ? search : null;
		return box != null && (box.charTyped(event) || true);
	}

	// ---------------------------------------------------------------- actions

	private void say(Library.Result r) {
		if (r.message().endsWith(Library.UNDO_HINT)) said(r.message().substring(0, r.message().length() - Library.UNDO_HINT.length()));
		else host.say(r.message(), r.error());
	}

	/** Something is gone or replaced: says it in a bar at the bottom that offers to undo it. */
	private void said(String message) {
		undoText = message;
		undoOf = Library.lastChange();
		undoUntil = System.currentTimeMillis() + UNDO_MS;
	}

	/** The bar goes away after a while, but not under the mouse, and with the next change (it would undo that one). */
	private boolean undoBar() {
		return undoText != null && undoOf == Library.lastChange() && System.currentTimeMillis() < undoUntil;
	}

	private boolean onUndoBar(double mx, double my) {
		return undoBar() && in(mx, my, gx, undoY(), w - side, UNDO_H);
	}

	private int undoY() {
		return y + h - foot - UNDO_H;
	}

	private void renderUndoBar(GuiGraphicsExtractor g, int mx, int my) {
		if (!undoBar()) return;
		boolean over = menu == null && prompt == null && look == null && onUndoBar(mx, my);
		if (over) undoUntil = Math.max(undoUntil, System.currentTimeMillis() + 1500);
		int by = undoY();
		int bw = w - side;
		g.nextStratum();
		g.fill(gx, by, gx + bw, by + UNDO_H, over ? HOVER : 0xFF0F172A);
		g.outline(gx, by, bw, UNDO_H, over ? ACCENT : 0xFF475569);
		// the keys to press next time, drawn as in the tooltips
		ClientTooltipComponent keys = HelpText.parts(font(), "Ctrl + Z: Undo", 240).getFirst();
		int kw = keys.getWidth(font());
		keys.extractImage(font(), gx + bw - kw - 5, by + 3, kw, UNDO_H, g);
		g.text(font(), FormBuilder.cut(font(), undoText, bw - kw - 18), gx + 6, by + 5, GREEN);
	}

	private void undo() {
		String label = Library.undo();
		host.say(label == null ? "Nothing to undo." : "Undone: " + label, label == null);
	}

	private void redo() {
		String label = Library.redo();
		host.say(label == null ? "Nothing to redo." : "Redone: " + label, label == null);
	}

	private void delete(Library.Ref ref) {
		String name = Library.name(ref.item());
		Library.delete(ref);
		said("Deleted " + name);
	}

	private void ask(String title, String value, Consumer<String> done) {
		int bw = Math.min(170, w - 16);
		promptTitle = title;
		promptDone = done;
		prompt = new EditBox(font(), x + (w - bw) / 2, y + h / 2 - 4, bw, 16, Component.literal(title));
		prompt.setMaxLength(120);
		prompt.setValue(value);
		prompt.setFocused(true);
	}

	private void newFolder() {
		ask("Name of the new folder", "", name -> open(Library.newFolder(name, List.of())));
	}

	private void menu(String title, double mx, double my, List<Action> actions) {
		menu = actions;
		menuTitle = title;
		menuRow = -1;
		menuScroll = 0;
		menuW = title == null ? 60 : font().width(title) + 14;
		for (Action a : actions) menuW = Math.max(menuW, a.items != null ? 18 + 9 * CELL + 5 : font().width(a.label) + 14);
		menuW = Math.min(menuW, host.screen().width - 4);
		menuX = Math.max(2, Math.min(host.screen().width - menuW - 2, (int) mx));
		menuY = Math.max(2, Math.min(host.screen().height - menuHeight() - 2, (int) my));
	}

	/** Height of an entry: that of a slot for rows of items. */
	private int line() {
		return !menu.isEmpty() && menu.getFirst().items != null ? CELL : LINE;
	}

	private int menuLines() {
		return Math.min(menu.size(), (host.screen().height - 12 - (menuTitle == null ? 0 : LINE)) / line());
	}

	private int menuHeight() {
		return menuLines() * line() + (menuTitle == null ? 0 : LINE) + 6;
	}

	private void exportMenu(Library.Item item, ItemStack stack, double mx, double my) {
		List<Action> a = new ArrayList<>();
		a.add(copyText(() -> Library.export(item)));
		a.add(saveFile(Library.name(item), () -> Library.export(item)));
		if (!stack.isEmpty()) a.add(new Action("Copy /give command", TEXT, () -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null) return;
			mc.keyboardHandler.setClipboard(ComponentCodecHelper.buildGiveCommand(stack, mc.level.registryAccess()));
			host.say("Copied the /give command", false);
		}).below());
		menu("Export " + Library.name(item), mx, my, a);
	}

	private Action menuAt(double mx, double my) {
		int top = menuY + 3 + (menuTitle == null ? 0 : LINE);
		if (!onMenu(mx, my) || my < top) return null;
		int i = (int) ((my - top) / line());
		return i < menuLines() ? menu.get(menuScroll + i) : null;
	}

	private void itemMenu(Library.Ref ref, double mx, double my) {
		Library.Item item = ref.item();
		ItemStack stack = Library.stack(item);
		ItemStack carried = host.carried();
		List<Action> a = new ArrayList<>();
		if (!carried.isEmpty()) {
			ItemStack with = carried.copy();
			boolean own = carried != taken;
			a.add(new Action("Replace with the item on the cursor", TEXT, () -> {
				List<Library.Ref> same = Library.replace(ref, with);
				if (!own) host.carry(ItemStack.EMPTY);
				if (Library.isVanilla(Library.byId(ref.folder()))) said("Replaced");
				else host.say("Replaced; the earlier version is kept", false);
				askCopies(same, with);
			}));
		} else if (!stack.isEmpty()) {
			a.add(new Action("Take one", TEXT, () -> take(stack.copyWithCount(1))));
			if (stack.getMaxStackSize() > 1) a.add(new Action("Take a full stack", TEXT, () -> take(fullStack(stack))));
			a.add(new Action("Edit…", TEXT, () -> StackDetails.edit(host.screen(), stack.copy(), "library item", st -> {
				if (st.isEmpty()) return;
				List<Library.Ref> same = Library.replace(ref, st);
				// the panel of the screen we come back to asks about the other copies
				if (!same.isEmpty()) pending = p -> p.askCopies(same, st);
			})));
		}
		// the inspector needs a real stack, but the data can be edited, e.g. to remove an unknown enchantment
		var data = stack.isEmpty() ? Library.data(item) : null;
		if (data != null) {
			a.add(new Action("Repair…", TEXT, () -> Minecraft.getInstance().gui.setScreen(new NbtStudioScreen(host.screen(), Library.itemId(item), data,
				tag -> {
					Library.Result done = Library.repair(ref, tag);
					pending = p -> p.say(done);
				}).expandAll().markFaults(Library::problem))));
		}
		Library.Folder folder = Library.byId(ref.folder());
		if (!Library.isVanilla(folder)) a.add(new Action("Search words…", TEXT, () -> ask("Search words (to find it)", item.words, v -> Library.setWords(ref, v))).below());
		if (!item.old.isEmpty() && !Library.isVanilla(folder)) a.add(new Action("Earlier versions (" + item.old.size() + ")…", TEXT, () -> versionMenu(ref, mx, my)));
		a.add(new Action(Library.isVanilla(folder) ? "Copy to…" : "Move to…", TEXT, () -> moveMenu(ref, mx, my)));
		a.add(new Action("Export…", TEXT, () -> exportMenu(item, stack, mx, my)));
		if (searching()) a.add(new Action("Show in its folder", TEXT, () -> reveal(ref)));
		if (!stack.isEmpty() && !Library.fixed(folder)) a.add(new Action("Use as folder icon", TEXT, () -> Library.setIcon(folder, item)));
		a.add(new Action("Delete", RED, () -> delete(ref)).below());
		menu(Library.name(item), mx, my, a);
	}

	private void askCopies(List<Library.Ref> same, ItemStack stack) {
		if (same.isEmpty()) return;
		String where = String.join(", ", same.stream().map(r -> Library.byId(r.folder()).name).distinct().toList());
		menu(FormBuilder.cut(font(), "The same item is also in: " + where, host.screen().width - 30), x + 20, y + 30, List.of(
			new Action("Update the other " + (same.size() == 1 ? "copy" : same.size() + " copies") + " too", GREEN, () -> {
				Library.replaceAll(same, stack);
				host.say("Updated " + same.size() + " more", false);
			}),
			new Action("Leave them as they are", TEXT, () -> { })));
	}

	private void versionMenu(Library.Ref ref, double mx, double my) {
		Library.Item item = ref.item();
		List<Action> a = new ArrayList<>();
		for (int i = 0; i < item.old.size(); i++) {
			int version = i;
			String diff = Library.difference(item, item.old.get(i));
			a.add(new Action(date(item.old.get(i).at) + (diff.isEmpty() ? "" : "  differs: " + diff), TEXT, () -> {
				Library.restore(ref, version);
				host.say("Restored; the version before is kept", false);
			}));
		}
		menu("Restore an earlier version", mx, my, a);
	}

	private void moveMenu(Library.Ref ref, double mx, double my) {
		List<Action> a = new ArrayList<>();
		for (Library.Folder s : Library.folders()) {
			if (s.id == ref.folder() || s.archived || Library.isVanilla(s) || Library.isReplaced(s)) continue;
			a.add(new Action(s.name, TEXT, () -> say(Library.moveTo(ref, s))));
		}
		menu(Library.isVanilla(Library.byId(ref.folder())) ? "Copy to" : "Move to", mx, my, a);
	}

	private void rowMenu(Library.Folder s, int row, double mx, double my) {
		boolean vanilla = Library.isVanilla(s);
		boolean empty = s.rowEmpty(row);
		List<Action> a = new ArrayList<>();
		boolean replaced = Library.isReplaced(s);
		int from = Library.replacedFrom(s, row);
		if (from >= 0) a.add(new Action("Restore hotbar " + (from + 1), GREEN, () -> say(Library.restore(row, from))));
		if (!empty) a.add(new Action("Load into your hotbar", TEXT, () -> say(Library.loadRow(s, row))).shows(Preview.LOAD));
		if (!replaced) a.add(new Action(empty ? "Save your hotbar here" : "Replace with your hotbar", TEXT, () -> say(Library.saveHotbar(s, row))).shows(Preview.SAVE));
		if (!empty) {
			if (!vanilla) a.add(new Action("Copy to vanilla hotbar…", TEXT, () -> hotbarMenu(s, row, mx, my)));
			a.add(new Action(vanilla ? "Copy to folder…" : "Move to folder…", TEXT, () -> moveRowMenu(s, row, mx, my)));
		}
		if (!vanilla && row < s.rowCount()) {
			if (!replaced) {
				a.add(new Action("Name this row…", TEXT, () -> ask("Name of the row", s.rowName(row), v -> Library.nameRow(s, row, v))).below());
				a.add(new Action("Insert a row above", TEXT, () -> Library.shiftRows(s, row, 1)));
			}
			a.add(new Action("Delete row", RED, () -> deleteRow(s, row)).below());
		} else if (vanilla && !empty) {
			a.add(new Action("Clear this hotbar", RED, () -> {
				Library.clearRow(s, row);
				said("Cleared " + s.rowName(row));
			}).below());
		}
		menu(s.rowName(row).isEmpty() ? "Row " + (row + 1) : s.rowName(row), mx, my, a);
		menuRow = row;
		// where it covers the least of the row and the hotbar, which show what "Replace" and "Load" would do
		int top = rowY(row);
		int[] line = {gx + NUMBER, top, 9 * CELL, CELL};
		int[] bar = host.hotbarArea();
		int below = top + CELL + 1;
		int above = top - 1 - menuHeight();
		int right = gx + NUMBER + 9 * CELL + ROW_BUTTON + 1;
		int[][] places = {{menuX, below}, {menuX, above}, {right, menuY}, {right, above}, {gx - menuW - 1, menuY}};
		int best = Integer.MAX_VALUE;
		for (int[] p : places) {
			int px = Math.max(2, Math.min(host.screen().width - menuW - 2, p[0]));
			int py = Math.max(2, Math.min(host.screen().height - menuHeight() - 2, p[1]));
			int covered = overlap(px, py, line) + (bar == null ? 0 : overlap(px, py, bar))
				// of similar places the one near the mouse
				+ (int) Math.max(0, Math.max(px - mx, mx - px - menuW)) + (int) Math.max(0, Math.max(py - my, my - py - menuHeight()));
			if (covered >= best) continue;
			best = covered;
			menuX = px;
			menuY = py;
		}
	}

	/** Area of the rectangle (x, y, w, h) under a menu at this place. */
	private int overlap(int px, int py, int[] r) {
		return Math.max(0, Math.min(px + menuW, r[0] + r[2]) - Math.max(px, r[0])) * Math.max(0, Math.min(py + menuHeight(), r[1] + r[3]) - Math.max(py, r[1]));
	}

	/** Which of the nine vanilla hotbars the row is copied to, each with what it holds now. */
	private void hotbarMenu(Library.Folder s, int row, double mx, double my) {
		Library.Folder bars = Library.vanilla();
		List<Action> a = new ArrayList<>();
		for (int r = 0; r < bars.rowCount(); r++) {
			int target = r;
			a.add(new Action(String.valueOf(r + 1), TEXT, () -> say(Library.copyRow(s, row, Library.vanilla(), target)), false, Preview.NONE,
				rowItems(bars, r), rowItems(s, row)));
		}
		menu("Copy to vanilla hotbar", mx, my, a);
	}

	private static List<Library.Item> rowItems(Library.Folder s, int row) {
		List<Library.Item> out = new ArrayList<>();
		for (int i = 0; i < 9; i++) out.add(s.get(row * 9 + i));
		return out;
	}

	private void moveRowMenu(Library.Folder s, int row, double mx, double my) {
		List<Action> a = new ArrayList<>();
		for (Library.Folder to : Library.folders()) {
			if (to.id != s.id && !to.archived && !Library.isVanilla(to) && !Library.isReplaced(to)) a.add(new Action(to.name, TEXT, () -> say(Library.moveRow(s, row, to))));
		}
		menu(Library.isVanilla(s) ? "Copy as a new row to" : "Move to", mx, my, a);
	}

	private void folderMenu(double mx, double my) {
		Library.Folder s = Library.active();
		List<Action> a = new ArrayList<>();
		if (Library.undoLabel() != null) a.add(new Action("Undo: " + FormBuilder.cut(font(), Library.undoLabel(), 120), 0xFFFACC15, this::undo));
		if (s.archived) a.add(new Action("Bring back from the archive", GREEN, () -> Library.setArchived(s, false)));
		if (!Library.isVanilla(s) && !Library.isReplaced(s)) a.add(new Action("Save your hotbar as a new row", TEXT, this::saveHotbar).below());
		if (s.size() > 0) a.add(new Action("Give me all items", TEXT, () -> say(Library.giveAll(s))));
		a.add(new Action("New folder…", TEXT, () -> newFolderMenu(mx, my)));
		boolean own = !Library.fixed(s);
		if (own) a.add(new Action("Rename…", TEXT, () -> ask("Name of the folder", s.name, v -> Library.rename(s, v))).below());
		if (own) a.add(new Action("Color and icon…", TEXT, () -> look = new FolderLook(s, host.screen(), font(), mx, my)));
		Action share = new Action("Export…", TEXT, () -> menu("Export " + s.name, mx, my, List.of(
			copyText(() -> Library.export(s)), saveFile(s.name, () -> Library.export(s)))));
		a.add(own ? share : share.below());
		a.add(new Action("More…", TEXT, () -> moreMenu(s, mx, my)));
		if (Library.isUnsorted(s) && s.size() > 0) {
			int sorted = Library.sortedCount();
			if (sorted > 0) a.add(new Action("Remove " + sorted + (sorted == 1 ? " item that is" : " items that are") + " in folders", TEXT, () -> {
				Library.removeSorted();
				said("Removed " + sorted + (sorted == 1 ? " item" : " items"));
			}).below());
			Action empty = new Action("Empty Unsorted", RED, () -> {
				Library.clearUnsorted();
				said("Emptied Unsorted");
			});
			a.add(sorted > 0 ? empty : empty.below());
		}
		if (Library.isReplaced(s) && s.rowCount() > 0) a.add(new Action("Empty " + s.name, RED, this::emptyReplaced).below());
		if (own) a.add(new Action("Delete folder", RED, () -> {
			Library.deleteFolder(s);
			said("Deleted " + s.name);
		}).below());
		menu(s.name, mx, my, a);
	}

	private void saveHotbar() {
		Library.Folder s = Library.active();
		int row = s.rowCount();
		Library.Result r = Library.saveHotbar(s, row);
		if (!r.error()) {
			setQuery("");
			scrollTo(row - rows + 2);
		}
		say(r);
	}

	private void newFolderMenu(double mx, double my) {
		List<Action> a = new ArrayList<>();
		a.add(new Action("New empty folder…", TEXT, this::newFolder));
		a.add(new Action("New folder from my inventory…", TEXT, () -> kit("your inventory", Library.inventory())));
		if (host.hasContainer()) a.add(new Action("New folder from this container…", TEXT, () -> kit("the container", host.container())));
		menu(null, mx, my, a);
	}

	/** Shared folders and items, from the clipboard or a file. */
	private void archiveMenu(double mx, double my) {
		List<Action> a = new ArrayList<>();
		for (Library.Folder s : archived()) a.add(new Action(s.name, TEXT, () -> open(s)));
		menu("Open from the archive", mx, my, a);
	}

	private void importMenu(double mx, double my) {
		menu("Import folders or items", mx, my, List.of(
			new Action("From copied text", TEXT, () -> importText(Minecraft.getInstance().keyboardHandler.getClipboard())),
			new Action("From a text file…", TEXT, () -> ShareFile.open(this::importText, m -> host.say(m, true)))));
	}

	private void importText(String text) {
		Library.Imported in = Library.importAny(text, looseFolder());
		if (in.folder() != null) open(in.folder());
		host.say(in.message(), in.folder() == null);
	}

	private Action copyText(Supplier<String> text) {
		return new Action("Copy as text", TEXT, () -> {
			Minecraft.getInstance().keyboardHandler.setClipboard(text.get());
			host.say("Copied. Others add it with Import in their library.", false);
		});
	}

	private Action saveFile(String name, Supplier<String> text) {
		return new Action("Save as a text file…", TEXT, () -> ShareFile.save(name, text.get(), m -> host.say(m, false), m -> host.say(m, true)));
	}

	/** The rarely used things, to keep the folder's menu short. */
	private void moreMenu(Library.Folder s, double mx, double my) {
		List<Action> a = new ArrayList<>();
		a.add(new Action("Copy this folder", TEXT, () -> open(Library.duplicate(s))));
		if (!Library.fixed(s)) {
			a.add(new Action("Move up", TEXT, () -> Library.moveFolder(s, -1)));
			a.add(new Action("Move down", TEXT, () -> Library.moveFolder(s, 1)));
			if (!s.archived) a.add(new Action("Archive (hide, but still searchable)", TEXT, () -> {
				Library.setArchived(s, true);
				open(Library.unsorted());
				said("Archived " + s.name);
			}).below());
		}
		menu(s.name, mx, my, a);
	}

	private void kit(String what, List<ItemStack> stacks) {
		if (stacks.stream().allMatch(ItemStack::isEmpty)) {
			host.say("Nothing to save: " + what + " is empty.", true);
			return;
		}
		ask("Name of the new folder", "Kit", name -> open(Library.newFolder(name, stacks)));
	}

	/** Folders in the list: the archived ones last. */
	private static List<Library.Folder> listed() {
		List<Library.Folder> out = new ArrayList<>(Library.folders().stream().filter(s -> !s.archived).toList());
		out.addAll(Library.folders().stream().filter(s -> s.archived).toList());
		return out;
	}

	private int listRows() {
		return Math.max(1, (h - foot - BAR - 3) / 16);
	}

	private static String date(long at) {
		return at <= 0 ? "unknown date" : new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(at));
	}

	// ---------------------------------------------------------------- drawing

	private void button(GuiGraphicsExtractor g, int bx, int by, int bw, String label, boolean active) {
		boolean hover = in(mouseX, mouseY, bx, by, bw, BAR) && free();
		g.fill(bx, by, bx + bw, by + BAR, active ? ACCENT : 0xFF475569);
		g.fill(bx + 1, by + 1, bx + bw - 1, by + BAR - 1, hover ? HOVER : SLOT);
		g.centeredText(font(), label, bx + bw / 2, by + 4, TEXT);
	}

	private void slot(GuiGraphicsExtractor g, int sx, int sy, Library.Ref ref, Library.Item item, Library.Ref hovered) {
		g.fill(sx, sy, sx + CELL, sy + CELL, EDGE);
		g.fill(sx + 1, sy + 1, sx + CELL - 1, sy + CELL - 1, ref != null && ref.equals(hovered) ? HOVER : SLOT);
		if (item == null) return;
		ItemStack st = Library.shown(ref, item);
		if (st.isEmpty()) {
			g.centeredText(font(), "?", sx + CELL / 2, sy + 5, RED);
			if (ref != null && (ref.equals(pressed) || ref.equals(held))) veil(g, sx, sy, 0xB0);
			return;
		}
		g.item(st, sx + 1, sy + 1);
		g.itemDecorations(font(), st, sx + 1, sy + 1);
		// a ghost while it is dragged or on the cursor
		if (ref != null && (ref.equals(pressed) || !searching() && ref.equals(ghost()))) veil(g, sx, sy, 0xB0);
	}

	/** Fades the item of a slot, also the shadow of its count, which lies on the edge. */
	private static void veil(GuiGraphicsExtractor g, int sx, int sy, int alpha) {
		g.fill(sx + 1, sy + 1, sx + CELL - 1, sy + CELL - 1, alpha << 24 | SLOT & 0xFFFFFF);
		g.outline(sx, sy, CELL, CELL, alpha << 24 | EDGE & 0xFFFFFF);
	}

	/** A row going into the hotbar. */
	private static final String[] LOAD_ICON = {
		"....XX....",
		"....XX....",
		"..XXXXXX..",
		"...XXXX...",
		"....XX....",
		"..........",
		"XXXXXXXXXX",
		"X..X..X..X",
		"XXXXXXXXXX"};
	/** The hotbar going into the row. */
	private static final String[] SAVE_ICON = {
		"....XX....",
		"...XXXX...",
		"..XXXXXX..",
		"....XX....",
		"....XX....",
		"..........",
		"XXXXXXXXXX",
		"X..X..X..X",
		"XXXXXXXXXX"};

	/** The button of a row drawn at sy: load it, or save the hotbar into an empty one. Returns true if the mouse is on it. */
	private boolean rowButton(GuiGraphicsExtractor g, int sy, boolean empty) {
		int bx = gx + NUMBER + 9 * CELL;
		boolean hover = in(mouseX, mouseY, bx, sy, ROW_BUTTON, CELL) && free() && pressedRow < 0;
		g.fill(bx, sy + 1, bx + 12, sy + CELL - 1, empty ? hover ? 0xFF0284C7 : 0xFF0C4A6E : hover ? 0xFF16A34A : 0xFF14532D);
		pixels(g, empty ? SAVE_ICON : LOAD_ICON, bx + 1, sy + 5, empty ? 0xFFE0F2FE : 0xFFDCFCE7);
		return hover;
	}

	private static void pixels(GuiGraphicsExtractor g, String[] icon, int ix, int iy, int color) {
		for (int r = 0; r < icon.length; r++) {
			for (int from = 0; from < icon[r].length(); from++) {
				int to = from;
				while (to < icon[r].length() && icon[r].charAt(to) == 'X') to++;
				if (to > from) g.fill(ix + from, iy + r, ix + to, iy + r + 1, color);
				from = to;
			}
		}
	}

	private void rowNumber(GuiGraphicsExtractor g, int sy, int row) {
		boolean hover = in(mouseX, mouseY, gx, sy, NUMBER, CELL) && free() && host.carried().isEmpty();
		if (hover || row == pressedRow) g.fill(gx, sy + 1, gx + NUMBER - 1, sy + CELL - 1, row == pressedRow ? 0xFF0C4A6E : HOVER);
		String number = String.valueOf(row + 1);
		g.text(font(), number, gx + (NUMBER - font().width(number)) / 2, sy + 5, hover || row == pressedRow ? TEXT : MUTED);
	}

	/** Draws the panel; call after everything it lies over. The host draws the background and the cursor stack. */
	public void render(GuiGraphicsExtractor g, int mx, int my) {
		mouseX = mx;
		mouseY = my;
		// what is open decides on the height of the rows and the button below them
		place(x, y, w, h);
		if (pending != null) {
			Consumer<LibraryPanel> p = pending;
			pending = null;
			p.accept(this);
		}
		String problem = Library.takeProblem();
		if (problem != null) host.say(problem, true);
		scrollTo(scroll());
		if (draggingBar) scrollTo((int) Math.round((double) (my - gridY) / (rows * pitch()) * totalRows() - rows / 2.0));
		boolean free = free();
		Library.Ref hovered = free && covers(mx, my) ? cellAt(mx, my) : null;
		renderSide(g, free);
		renderBar(g, mx, my);
		if (listOpen) {
			renderList(g, free);
		} else {
			Library.Folder folder = Library.active();
			List<Library.Ref> found = searching() ? Library.find(query) : null;
			boolean vanilla = Library.isVanilla(folder);
			int total = totalRows();
			Action pointed = menu == null ? null : menuAt(mx, my);
			int save = pointed != null && pointed.preview == Preview.SAVE ? menuRow : -1;
			int load = pointed != null && pointed.preview == Preview.LOAD ? menuRow : -1;
			for (int r = 0; r < shownRows(); r++) {
				int row = scroll() + r;
				int sy = rowY(row);
				if (captions() && row >= total) break;
				boolean used = found == null && row < total;
				boolean empty = folder.rowEmpty(row);
				if (captions()) renderCaption(g, folder, row, sy - CAPTION);
				else if (used && rowButton(g, sy, empty)) {
					if (empty) save = row;
					else load = row;
				}
				for (int c = 0; c < 9; c++) {
					if (used && row == save) {
						// the row with your hotbar in it, instead of its items
						int sx = gx + NUMBER + c * CELL;
						ItemStack st = Library.hotbar(c);
						slot(g, sx, sy, null, null, null);
						if (st.isEmpty()) continue;
						g.item(st, sx + 1, sy + 1);
						g.itemDecorations(font(), st, sx + 1, sy + 1);
						veil(g, sx, sy, 0x60);
						continue;
					}
					int cell = row * 9 + c;
					Library.Ref ref = found == null ? new Library.Ref(folder.id, cell) : cell < found.size() ? found.get(cell) : null;
					slot(g, gx + NUMBER + c * CELL, sy, ref, ref == null ? null : ref.item(), hovered);
				}
				if (!used || captions()) continue;
				rowNumber(g, sy, row);
				if (namesW() > 0 && !vanilla) {
					boolean unused = row == folder.rowCount();
					g.text(font(), FormBuilder.cut(font(), unused ? "Save your hotbar here" : folder.rowName(row), namesW()), gx + GRID_W + 2, sy + 5,
						unused ? 0xFF64748B : MUTED);
				}
			}
			if (load >= 0 && host.carried().isEmpty()) host.previewHotbar(g, Library.loaded(folder, load));
			int over = pressedRow >= 0 && covers(mx, my) ? rowAt(my) : -1;
			if (over >= 0 && over != pressedRow && over < total) {
				g.outline(gx + NUMBER, rowY(over), 9 * CELL, CELL, ACCENT);
			}
			if (found != null && found.isEmpty()) hint(g, "Nothing matches");
			else if (found == null && folder.size() == 0) hint(g, captions() ? "No replaced hotbars" : vanilla ? "Blue arrow: save your hotbar" : "Place an item to save a copy");
			if (total > rows) ScrollPane.drawRowBar(g, gx + GRID_W - 3, gridY, gridY + rows * pitch(), scroll(), rows, total);
		}
		if (emptyButton()) button(g, gx, y + h - BAR, w - side, "Empty Replaced hotbars", false);
		else if (foot > 0) button(g, gx, y + h - BAR, w - side, "Save this container as a folder…", false);
		renderUndoBar(g, mx, my);
		if (prompt != null) renderPrompt(g, mx, my);
		if (pressed != null && pressed.item() != null && !pressed.equals(cellAt(mx, my))) {
			ItemStack st = Library.stack(pressed.item());
			g.nextStratum();
			if (st.isEmpty()) g.centeredText(font(), "?", mx, my - 4, RED);
			g.item(st, mx - 8, my - 8);
			g.itemDecorations(font(), st, mx - 8, my - 8);
		}
		// gone, or another item on the cursor
		if (held != null && (held.item() == null || !host.carried().isEmpty())) held = null;
		if (held != null) {
			g.nextStratum();
			g.centeredText(font(), "?", mx, my - 4, RED);
		}
		if (look != null) look.render(g, mx, my, this);
		if (menu != null) renderMenu(g, mx, my);
		else if (pressedRow >= 0) renderRowDrag(g, mx, my);
		else if (free && pressed == null && held == null && host.carried().isEmpty()) renderTooltip(g, mx, my, hovered);
	}

	private static String left(int days) {
		return days == 0 ? "deleted soon" : days == 1 ? "1 day left" : days + " days left";
	}

	/** Which hotbar it was and how long it is kept, with the buttons to restore and delete it. */
	private void renderCaption(GuiGraphicsExtractor g, Library.Folder s, int row, int cy) {
		boolean free = free() && host.carried().isEmpty();
		int bx = restoreX();
		int bw = font().width(RESTORE) + 8;
		boolean restore = free && onRestore(mouseX, mouseY, row);
		g.fill(bx, cy + 1, bx + bw, cy + CAPTION - 1, restore ? 0xFF16A34A : 0xFF14532D);
		g.text(font(), RESTORE, bx + 4, cy + 3, 0xFFDCFCE7);
		int dx = captionRight() - 13;
		boolean remove = free && onRemove(mouseX, mouseY, row);
		g.fill(dx, cy + 1, dx + 13, cy + CAPTION - 1, remove ? 0xFF991B1B : SLOT);
		g.centeredText(font(), "×", dx + 7, cy + 3, remove ? TEXT : RED);
		String name = s.rowName(row).isEmpty() ? "Row " + (row + 1) : s.rowName(row);
		int left = gx + 2;
		int from = Library.replacedFrom(s, row);
		int days = Library.daysLeft(s, row, System.currentTimeMillis());
		String until = days < 0 ? "" : left(days);
		String title = FormBuilder.cut(font(), from < 0 ? name : "Hotbar " + (from + 1), bx - left - 8 - font().width(until));
		g.text(font(), title, left, cy + 3, TEXT);
		g.text(font(), until, left + font().width(title) + 5, cy + 3, days <= 3 ? 0xFFFACC15 : MUTED);
	}

	/** What letting go of the row number would do. */
	private void renderRowDrag(GuiGraphicsExtractor g, int mx, int my) {
		Library.Folder s = Library.active();
		int side = sideAt(mx, my);
		int over = covers(mx, my) ? rowAt(my) : -1;
		String what = null;
		if (side >= 0 && side < visibleFolders().size()) {
			Library.Folder to = visibleFolders().get(side);
			if (to.id != s.id && !s.rowEmpty(pressedRow)) what = (Library.isVanilla(s) || Library.isVanilla(to) ? "Copy to " : "Move to ") + to.name + (Library.isVanilla(to) ? "…" : "");
		} else if (over >= 0 && over != pressedRow && over < totalRows()) {
			what = "Swap with " + Library.rowTitle(s, over);
		}
		if (what != null) help(g, mx, my, what);
	}

	private void hint(GuiGraphicsExtractor g, String text) {
		int cx = gx + NUMBER + 9 * CELL / 2;
		int cy = gridY + Math.min(rows, 3) * pitch() / 2;
		int tw = font().width(text);
		g.fill(cx - tw / 2 - 4, cy - 7, cx + tw / 2 + 4, cy + 6, 0xE00F172A);
		g.centeredText(font(), text, cx, cy - 4, MUTED);
	}

	private void renderSide(GuiGraphicsExtractor g, boolean free) {
		if (side == 0) return;
		List<Library.Folder> folders = visibleFolders();
		scrollSide(sideScroll);
		int hovered = free ? sideAt(mouseX, mouseY) : -1;
		for (int i = sideScroll; i <= sideLast(folders.size()) && sideFits(i, sideScroll, folders.size()); i++) {
			int sy = sideTop(i, sideScroll, folders.size());
			int sw = side > ICONS_W ? side - 4 : CELL;
			if (i > sideScroll && lineAbove(i, folders.size())) g.fill(x + 1, sy - 4, x + sw - 1, sy - 3, 0xFF475569);
			boolean on = i < folders.size() && folders.get(i) == Library.active() && !searching();
			g.fill(x, sy, x + sw, sy + 17, on ? ACCENT : EDGE);
			g.fill(x + 1, sy + 1, x + sw - 1, sy + 16, i == hovered ? HOVER : on ? 0xFF0C4A6E : SLOT);
			if (i == folders.size() + 2) {
				pixels(g, ARCHIVE_ICON, x + 4, sy + 4, MUTED);
				if (side > ICONS_W) g.text(font(), "Archive (" + archived().size() + ")", x + 21, sy + 5, MUTED);
				continue;
			}
			if (i > folders.size()) {
				pixels(g, IMPORT_ICON, x + 4, sy + 4, 0xFF38BDF8);
				if (side > ICONS_W) g.text(font(), "Import", x + 21, sy + 5, MUTED);
				continue;
			}
			if (i == folders.size()) {
				g.centeredText(font(), "+", x + 9, sy + 5, GREEN);
				if (side > ICONS_W) g.text(font(), "New folder", x + 21, sy + 5, MUTED);
				continue;
			}
			icon(g, folders.get(i), x + 1, sy);
			if (side > ICONS_W) g.text(font(), FormBuilder.cut(font(), folders.get(i).name, sw - 24), x + 21, sy + 5, TEXT);
		}
	}

	/** An arrow into a tray. */
	private static final String[] IMPORT_ICON = {
		"....XX....",
		"....XX....",
		"....XX....",
		"..XXXXXX..",
		"...XXXX...",
		"X...XX...X",
		"X........X",
		"XXXXXXXXXX"};

	/** A box with a lid. */
	private static final String[] ARCHIVE_ICON = {
		"XXXXXXXXXX",
		"XXXXXXXXXX",
		"..........",
		".XXXXXXXX.",
		".XXX..XXX.",
		".XXXXXXXX.",
		".XXXXXXXX.",
		".XXXXXXXX."};

	/** An arrow turning back. */
	private static final String[] BACK_ICON = {
		"X.XXX.",
		"XXX.XX",
		"XXX..X",
		".....X",
		"X...XX",
		".XXXX."};

	private static final String[] QUESTION_ICON = {
		".XXXX.",
		"XX..XX",
		"....XX",
		"...XX.",
		"..XX..",
		"......",
		"..XX.."};

	private static void folder(GuiGraphicsExtractor g, int ix, int iy, int dark, int face) {
		g.fill(ix + 1, iy + 2, ix + 7, iy + 5, dark);
		g.fill(ix + 1, iy + 4, ix + 15, iy + 15, dark);
		g.fill(ix + 1, iy + 5, ix + 15, iy + 14, face);
	}

	/** The icon of a folder, 16 x 16. */
	public static void icon(GuiGraphicsExtractor g, Library.Folder s, int ix, int iy) {
		if (Library.fixed(s)) {
			// the mod's own folders: gray, with a question mark, a grass block or an arrow back
			folder(g, ix, iy, 0xFF64748B, 0xFFA3B1C6);
			if (Library.isVanilla(s)) {
				g.fill(ix + 4, iy + 6, ix + 12, iy + 13, 0xFF866043);
				g.fill(ix + 4, iy + 6, ix + 12, iy + 9, 0xFF6AA84F);
				g.fill(ix + 5, iy + 9, ix + 6, iy + 10, 0xFF6AA84F);
				g.fill(ix + 8, iy + 9, ix + 10, iy + 10, 0xFF6AA84F);
				g.fill(ix + 5, iy + 7, ix + 7, iy + 8, 0xFF8BC96B);
				g.fill(ix + 9, iy + 6, ix + 11, iy + 7, 0xFF8BC96B);
				g.fill(ix + 6, iy + 11, ix + 7, iy + 12, 0xFF5F432D);
				g.fill(ix + 9, iy + 11, ix + 11, iy + 12, 0xFF5F432D);
			} else {
				pixels(g, Library.isReplaced(s) ? BACK_ICON : QUESTION_ICON, ix + 5, iy + 6, 0xFF1E293B);
			}
			return;
		}
		ItemStack st = Library.icon(s);
		if (!st.isEmpty()) {
			// as wide as the drawn folders (14 px), so it does not touch the frame
			g.pose().pushMatrix();
			g.pose().translate(ix + 1, iy + 1);
			g.pose().scale(14 / 16f, 14 / 16f);
			g.item(st.copyWithCount(1), 0, 0);
			g.pose().popMatrix();
			return;
		}
		// a plain folder with two letters, to tell them apart without the name
		int face = s.archived ? 0xFF64748B : FolderLook.color(s);
		folder(g, ix, iy, FolderLook.darker(face), face);
		String letters = s.letters();
		if (font().width(letters) > 14) letters = letters.substring(0, letters.offsetByCodePoints(0, 1));
		g.text(font(), letters, ix + 8 - (font().width(letters) - 1) / 2, iy + 6, FolderLook.textColor(face), false);
	}

	private void renderBar(GuiGraphicsExtractor g, int mx, int my) {
		Font font = font();
		int nw = nameW();
		button(g, gx, y, nw, FormBuilder.cut(font, title(), nw - 16) + " ▾", listOpen);
		// drawn, not written: the glyphs of the font are off-center
		int bx = menuButtonX();
		button(g, bx, y, BAR, "", false);
		for (int i = -1; i <= 1; i++) g.fill(bx + 7, y + 7 + i * 3, bx + 8, y + 8 + i * 3, TEXT);
		if (host.expand() != null) {
			button(g, x + w - BAR, y, BAR, "", false);
			expandIcon(g, x + w - BAR + 3, y + 3);
		}
		int sx = gx + nw + 3;
		int sw = menuButtonX() - 2 - sx;
		if (search == null) {
			search = new EditBox(font, sx, y, sw, BAR, Component.literal("Search the library"));
			search.setMaxLength(80);
			search.setValue(query);
			search.setResponder(v -> {
				if (v.equals(query)) return;
				query = v;
				searchScroll = 0;
				listOpen = false;
			});
		}
		de.cubenation.itemstudio.ui.FormBuilder.hint(search, font.width("Search all…") + 10 <= sw ? "Search all…" : font.width("Search") + 10 <= sw ? "Search" : "…");
		search.setPosition(sx, y);
		search.setWidth(sw);
		search.extractRenderState(g, mx, my, 0);
	}

	/** Four corners, the usual sign for full screen (9 px). */
	private static void expandIcon(GuiGraphicsExtractor g, int ix, int iy) {
		for (int cx = 0; cx <= 6; cx += 6) {
			for (int cy = 0; cy <= 6; cy += 6) {
				g.fill(ix + cx, iy + (cy == 0 ? 0 : 8), ix + cx + 3, iy + (cy == 0 ? 1 : 9), TEXT);
				g.fill(ix + (cx == 0 ? 0 : 8), iy + cy, ix + (cx == 0 ? 1 : 9), iy + cy + 3, TEXT);
			}
		}
	}

	private void renderList(GuiGraphicsExtractor g, boolean free) {
		List<Library.Folder> all = listed();
		int top = y + BAR + 3;
		int lw = w - side;
		for (int r = 0; r < listRows() && listScroll + r <= all.size() + 1; r++) {
			int i = listScroll + r;
			int sy = top + r * 16;
			if (free && in(mouseX, mouseY, gx, sy, lw, 16)) g.fill(gx, sy, gx + lw, sy + 16, HOVER);
			if (r > 0 && lineAbove(i, all.size())) g.fill(gx + 2, sy, gx + lw - 5, sy + 1, 0xFF475569);
			if (i == all.size()) {
				g.text(font(), "+ New folder", gx + 5, sy + 4, GREEN);
				continue;
			}
			if (i > all.size()) {
				g.text(font(), "Import…", gx + 5, sy + 4, 0xFF38BDF8);
				continue;
			}
			Library.Folder s = all.get(i);
			icon(g, s, gx + 1, sy);
			String count = s.archived ? "archived" : String.valueOf(s.size());
			g.text(font(), FormBuilder.cut(font(), s.name, lw - 34 - font().width(count)), gx + 21, sy + 4,
				s == Library.active() ? ACCENT : s.archived ? MUTED : TEXT);
			g.text(font(), count, gx + lw - 7 - font().width(count), sy + 4, MUTED);
		}
		if (all.size() + 2 > listRows()) {
			ScrollPane.drawRowBar(g, gx + lw - 3, top, top + listRows() * 16, listScroll, listRows(), all.size() + 2);
		}
	}

	private void renderPrompt(GuiGraphicsExtractor g, int mx, int my) {
		g.nextStratum();
		g.fill(x, y, x + w, y + h, 0xB00B1220);
		int px = prompt.getX() - 6;
		int py = prompt.getY() - 16;
		g.fill(px - 1, py - 1, px + prompt.getWidth() + 13, py + 39, ACCENT);
		g.fill(px, py, px + prompt.getWidth() + 12, py + 38, 0xFF0F172A);
		g.text(font(), FormBuilder.cut(font(), promptTitle + "  (Enter)", prompt.getWidth()), px + 6, py + 4, MUTED);
		prompt.extractRenderState(g, mx, my, 0);
	}

	/** An entry with nine items: what is there, or under the mouse what would be there. */
	private void itemLine(GuiGraphicsExtractor g, Action a, int ty, boolean over) {
		g.centeredText(font(), a.label, menuX + 10, ty + 5, over ? a.color : MUTED);
		int left = menuX + 18;
		g.fill(left, ty, left + 9 * CELL, ty + CELL, over ? 0xFF0284C7 : 0xFF0B1220);
		List<Library.Item> items = over ? a.over : a.items;
		for (int c = 0; c < 9; c++) {
			int sx = left + c * CELL;
			g.fill(sx + 1, ty + 1, sx + CELL - 1, ty + CELL - 1, over ? HOVER : SLOT);
			Library.Item item = items.get(c);
			if (item == null) continue;
			ItemStack st = Library.stack(item);
			if (st.isEmpty()) {
				g.centeredText(font(), "?", sx + CELL / 2, ty + 5, RED);
				continue;
			}
			g.item(st, sx + 1, ty + 1);
			g.itemDecorations(font(), st, sx + 1, ty + 1);
		}
	}

	private void renderMenu(GuiGraphicsExtractor g, int mx, int my) {
		g.nextStratum();
		int mh = menuHeight();
		g.fill(menuX, menuY, menuX + menuW, menuY + mh, 0xFF475569);
		g.fill(menuX + 1, menuY + 1, menuX + menuW - 1, menuY + mh - 1, 0xFF0F172A);
		int ty = menuY + 3;
		if (menuTitle != null) {
			// a header of its own color, so it doesn't look like the first entry
			g.fill(menuX + 1, menuY + 1, menuX + menuW - 1, ty + LINE - 1, 0xFF1E3A5F);
			g.text(font(), FormBuilder.cut(font(), menuTitle, menuW - 12), menuX + 6, menuY + 4, 0xFFBAE6FD);
			ty += LINE;
		}
		for (int i = 0; i < menuLines(); i++) {
			Action a = menu.get(menuScroll + i);
			if (a.line && i > 0) g.fill(menuX + 5, ty, menuX + menuW - 5, ty + 1, 0xFF334155);
			boolean over = in(mx, my, menuX, ty, menuW, line());
			if (a.items != null) {
				itemLine(g, a, ty, over);
				ty += CELL;
				continue;
			}
			if (over) g.fill(menuX + 1, ty, menuX + menuW - 1, ty + LINE, HOVER);
			g.text(font(), FormBuilder.cut(font(), a.label, menuW - 12), menuX + 6, ty + 3, a.color);
			ty += LINE;
		}
		if (menu.size() > menuLines()) {
			ScrollPane.drawRowBar(g, menuX + menuW - 4, menuY + 3, menuY + mh - 3, menuScroll, menuLines(), menu.size());
		}
	}

	private void renderTooltip(GuiGraphicsExtractor g, int mx, int my, Library.Ref hovered) {
		if (!covers(mx, my)) return;
		int s = sideAt(mx, my);
		if (s >= 0) {
			if (side > ICONS_W) return;
			List<Library.Folder> folders = visibleFolders();
			if (s == folders.size() + 2) {
				help(g, mx, my, "## Archive (" + archived().size() + ")\nHidden folders. The search finds their items too");
				return;
			}
			if (s > folders.size()) {
				help(g, mx, my, "## Import\nAdd an exported folder or item, or a /give command, from the clipboard or a text file");
				return;
			}
			help(g, mx, my, s == folders.size() ? "## New folder\nEmpty or from your inventory" : "## " + folders.get(s).name + "\n"
				+ (Library.isVanilla(folders.get(s)) ? "Minecraft's own saved hotbars. Changes here change them too."
				: Library.isReplaced(folders.get(s)) ? "Vanilla hotbars you saved over, the newest on top. Deleted after " + Library.REPLACED_DAYS + " days" : "Drop: Place to save a copy here\nRight-click: More options"));
			return;
		}
		if (my < y + BAR) {
			if (in(mx, my, gx, y, nameW(), BAR)) {
				if (!listOpen) help(g, mx, my, "## " + title() + "\nList of all folders");
			}
			else if (in(mx, my, menuButtonX(), y, BAR, BAR)) help(g, mx, my, "Undo, give all items, export this folder and more");
			else if (host.expand() != null && mx >= x + w - BAR) help(g, mx, my, "Full screen");
			else if (search != null && !search.isFocused() && query.isEmpty()) {
				help(g, mx, my, "Finds names, ids, lore, contents of boxes, search words and folder names, in all folders");
			}
			return;
		}
		if (onFoot(mx, my) && emptyButton()) return;
		if (onFoot(mx, my)) {
			help(g, mx, my, "Copies everything in this container into a new folder; the container stays as it is");
			return;
		}
		int caption = captionAt(mx, my);
		if (caption >= 0) {
			// below the row, so it can be seen
			int below = rowY(caption) + CELL + 16;
			int from = Library.replacedFrom(Library.active(), caption);
			if (onRestore(mx, my, caption)) {
				if (from < 0) help(g, mx, below, "Choose the vanilla hotbar to put it into");
				else renderCurrent(g, caption, from);
			} else if (onRemove(mx, my, caption)) help(g, mx, below, "Delete it");
			else {
				Library.Folder bars = Library.active();
				int days = Library.daysLeft(bars, caption, System.currentTimeMillis());
				help(g, mx, below, "## " + (bars.rowName(caption).isEmpty() ? "Row " + (caption + 1) : bars.rowName(caption)) + "\n"
					+ (days < 0 ? "" : "Deleted " + (days == 0 ? "at the next start" : "in " + days + (days == 1 ? " day" : " days")) + "\n") + "Right-click: More options");
			}
			return;
		}
		int row = rowControl(mx, my);
		if (row >= 0) {
			Library.Folder folder = Library.active();
			String text;
			if (column(mx) == NUMBER_COLUMN) {
				text = "## " + (folder.rowName(row).isEmpty() ? "Row " + (row + 1) : folder.rowName(row)) + "\nClick: Menu\nDrag: Swap rows, or onto a folder";
				if (Library.isVanilla(folder)) {
					var keys = Minecraft.getInstance().options;
					text += "\n" + HelpText.key(keys.keyLoadHotbarActivator) + " + " + (row + 1) + ": Load it (Creative)\n"
						+ HelpText.key(keys.keySaveHotbarActivator) + " + " + (row + 1) + ": Save your hotbar to it (Creative)";
				}
			} else {
				text = folder.rowEmpty(row) ? "Click: Save your hotbar here\nRight-click: More options" : "Click: Load into your hotbar\nRight-click: More options";
			}
			// below the row, so it can be seen
			help(g, mx, rowY(row) + CELL + 16, text);
			return;
		}
		if (hovered == null) return;
		Library.Item item = hovered.item();
		if (item == null) return;
		List<FormattedCharSequence> lines = new ArrayList<>();
		ItemStack st = Library.stack(item);
		if (st.isEmpty()) {
			lines.add(Component.literal("Not available on this server").withColor(RED).getVisualOrderText());
			String why = Library.error(item);
			// "Unknown item: …" already names it
			if (why == null || !why.contains(Library.itemId(item))) lines.add(Component.literal(Library.itemId(item)).withColor(MUTED).getVisualOrderText());
			if (why != null) lines.addAll(font().split(Component.literal(why.length() > 160 ? why.substring(0, 160) + "…" : why).withColor(0x64748B), 220));
		} else {
			for (Component line : Screen.getTooltipFromItem(Minecraft.getInstance(), st)) lines.add(line.getVisualOrderText());
		}
		String where = searching() ? Library.byId(hovered.folder()).name + (Library.byId(hovered.folder()).archived ? " (archived)" : "") : "";
		String when = item.at <= 0 ? "" : date(item.at) + (Library.isDefaultName(item.origin) ? "" : ", " + item.origin);
		for (String info : new String[]{where.isEmpty() ? "" : "Folder: " + where, item.words.isBlank() ? "" : "Search words: " + item.words,
			when.isEmpty() ? "" : "Saved " + when}) {
			if (!info.isEmpty()) lines.add(Component.literal(FormBuilder.cut(font(), info, 220)).withColor(0x64748B).getVisualOrderText());
		}
		List<ClientTooltipComponent> parts = new ArrayList<>();
		for (FormattedCharSequence line : lines) parts.add(ClientTooltipComponent.create(line));
		parts.addAll(HelpText.parts(font(), st.isEmpty() ? "Right-click: Repair and more" : "Right-click: Edit and more", 240));
		ContainerTools.tooltipParts(g, font(), parts, mx, my);
	}

	/** What is in the vanilla hotbar a replaced one goes back to, slot below slot so the two can be compared. */
	private void renderCurrent(GuiGraphicsExtractor g, int row, int target) {
		Library.Folder bars = Library.vanilla();
		boolean empty = bars.rowEmpty(target);
		int left = gx + NUMBER;
		int bh = empty ? LINE + 2 : LINE + CELL + 5;
		int top = rowY(row) + CELL + 2;
		if (top + bh > host.screen().height - 2) top = rowY(row) - CAPTION - bh - 2;
		g.nextStratum();
		g.fill(left - 4, top, left + 9 * CELL + 4, top + bh, 0xFF475569);
		g.fill(left - 3, top + 1, left + 9 * CELL + 3, top + bh - 1, 0xFF0F172A);
		String text = empty ? "Hotbar " + (target + 1) + " is empty now" : "Swaps with hotbar " + (target + 1) + ":";
		g.text(font(), FormBuilder.cut(font(), text, 9 * CELL), left, top + 4, 0xFFBAE6FD);
		if (empty) return;
		List<Library.Item> items = rowItems(bars, target);
		for (int c = 0; c < 9; c++) slot(g, left + c * CELL, top + LINE + 1, null, items.get(c), null);
	}

	private void help(GuiGraphicsExtractor g, int mx, int my, String text) {
		ContainerTools.help(g, font(), text, 240, mx, my);
	}

	/** The controls, for help tooltips. */
	public static String controls() {
		return "## Item library\n"
			+ "Drop: Place to save a copy\n"
			+ "Shift + Click: Copy to inventory\n"
			+ "Right-click: Edit and more\n"
			+ "Ctrl + Wheel: Change the count\n"
			+ ContainerTools.deleteKeys() + ": Delete it\n"
			+ "Ctrl + Z: Undo\n"
			+ "Ctrl + Y: Redo\n"
			+ "## Rows\n"
			+ "*Green arrow: Load into hotbar\n"
			+ "*Blue arrow: Save hotbar here\n"
			+ "*Number: Menu, drag to move";
	}
}
