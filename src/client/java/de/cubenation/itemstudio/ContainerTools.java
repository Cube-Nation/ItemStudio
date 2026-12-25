package de.cubenation.itemstudio;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.CharacterEvent;
import de.cubenation.itemstudio.mixin.AbstractContainerScreenAccessor;
import de.cubenation.itemstudio.mixin.SlotWrapperAccessor;
import de.cubenation.itemstudio.ui.ScrollPane;
import de.cubenation.itemstudio.ui.SlotBoard;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Tools for every inventory screen (chests, the creative inventory, …), Creative mode or OP:
 * <ul>
 *   <li>Delete key (rebindable): deletes the hovered stack.</li>
 *   <li>Ctrl + middle click: one item of the hovered stack (creative inventory: on the cursor, elsewhere: into your
 *       inventory; vanilla middle click: a full stack on the cursor).</li>
 *   <li>Shift + middle click: a full-stack copy into the other inventory; Ctrl + Shift + middle click: one item.</li>
 *   <li>Trash can next to the screen (setting {@link ModConfig#containerTrash}): drop the cursor stack on it to delete
 *       it; clicked with an empty cursor it shows the recently deleted items ({@link SlotBoard#DESTROYED}).</li>
 *   <li>Library button left of the screen ({@link LibraryPopup}): folders of saved items.</li>
 * </ul>
 * A container slot (chest, …) is emptied by moving its stack into a free slot of your inventory and clearing that one,
 * since only your own inventory can be written directly (Creative slot packet or /item replace).
 */
public final class ContainerTools {
	public static KeyMapping deleteKey;
	public static KeyMapping libraryKey;

	private static String message;
	private static boolean messageError;
	private static long messageUntil;

	private ContainerTools() {
	}

	/** The library popup of the screen that is open. */
	private static LibraryPopup popup;
	private static Trash can;
	private static int mouseX, mouseY;

	/**
	 * True if the point is on one of the popups or buttons of this screen: the slot under it is then not hovered (no
	 * vanilla tooltip or highlight through a popup).
	 */
	public static boolean covers(Object screen, double x, double y) {
		Minecraft mc = Minecraft.getInstance();
		return popup != null && popup.screen() == screen && (popup.covers(mc, x, y) || can.covers(mc, x, y));
	}

	/** Typed characters for the popup's search box (from the KeyboardHandlerMixin). */
	public static boolean charTyped(CharacterEvent event) {
		return popup != null && Minecraft.getInstance().gui.screen() == popup.screen() && popup.charTyped(event);
	}

	public static void register(KeyMapping.Category category) {
		// no lang key: the name is shown as written
		deleteKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("Delete item in inventories", InputConstants.KEY_DELETE, category));
		libraryKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("Save item to library", InputConstants.KEY_K, category));
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!(screen instanceof AbstractContainerScreen<?> acs)) return;
			Held held = new Held(acs);
			Trash trash = new Trash(acs, held);
			LibraryPopup library = new LibraryPopup(acs, held);
			popup = library;
			can = trash;
			ScreenKeyboardEvents.allowKeyPress(screen).register((s, e) -> !(library.keyPressed(mc, e) || keyPressed(mc, acs, e)));
			ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> {
				boolean overUi = library.covers(mc, e.x(), e.y()) || trash.covers(mc, e.x(), e.y());
				if (!held.isEmpty() && !library.covers(mc, e.x(), e.y())) return !held.click(mc, e, overUi);
				// only one of the two popups at a time
				boolean wasOpen = library.open;
				if (library.mouseClicked(mc, e)) {
					if (library.open && !wasOpen) trash.open = false;
					return false;
				}
				if (trash.mouseClicked(mc, e)) {
					if (trash.open) library.setOpen(false);
					return false;
				}
				return !middleClick(mc, acs, e);
			});
			// releasing a button outside the window would throw the cursor stack out
			ScreenMouseEvents.allowMouseRelease(screen).register((s, e) -> !(library.mouseReleased(e) || library.covers(mc, e.x(), e.y())
				|| trash.covers(mc, e.x(), e.y())));
			ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, hx, vy) ->
				!(library.mouseScrolled(mc, mx, my, vy) || trash.mouseScrolled(mx, my, vy)));
			// the buttons go under the slots and the cursor item, popups and tooltips over everything
			ScreenEvents.afterBackground(screen).register((s, g, mx, my, delta) -> {
				trash.renderCan(mc, g, mx, my);
				library.renderButton(mc, g, mx, my);
			});
			ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> {
				mouseX = mx;
				mouseY = my;
				sweep(mc, acs);
				trash.render(mc, g, mx, my);
				library.render(mc, g, mx, my);
				held.render(mc, g, mx, my);
				renderMessage(mc, g, acs);
			});
			// nothing taken out of the trash gets lost when the screen closes
			ScreenEvents.remove(screen).register(s -> held.drop());
		});
	}

	/** Top of the hotbar row's slot frames: where the trash can and the library button sit. */
	static int hotbarY(AbstractContainerScreen<?> screen) {
		AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) screen;
		for (Slot s : screen.getMenu().slots) {
			if (invIndex(s) == 0) return acc.itemstudio$topPos() + s.y - 1;
		}
		return acc.itemstudio$topPos() + acc.itemstudio$imageHeight() - 22;
	}

	/**
	 * The library keys in an inventory: save the hovered item, or open the popup. Called from the screen's own
	 * keyPressed, so not while something is typed into a search box.
	 */
	public static boolean libraryKeys(AbstractContainerScreen<?> screen, KeyEvent event) {
		Minecraft mc = Minecraft.getInstance();
		if (!ModConfig.get().enabled || mc.player == null || popup == null || popup.screen() != screen) return false;
		if (ItemStudio.libraryKey != null && ItemStudio.libraryKey.matches(event)) {
			popup.toggle(mc);
			return true;
		}
		if (libraryKey == null || !libraryKey.matches(event)) return false;
		Slot hovered = ((AbstractContainerScreenAccessor) screen).itemstudio$hoveredSlot();
		if (hovered == null || !hovered.hasItem()) return false;
		popup.save(hovered.getItem());
		return true;
	}

	/** Name of the key that saves the hovered item, or null if it is unbound. */
	static String saveKeyName() {
		return KeyMappingHelper.getBoundKeyOf(libraryKey).equals(InputConstants.UNKNOWN) ? null : keyName(libraryKey);
	}

	// ---------------------------------------------------------------- delete key

	/** Delete held down: every slot the mouse passes over is deleted (see {@link #sweep}). */
	private static boolean sweeping;

	private static boolean keyPressed(Minecraft mc, AbstractContainerScreen<?> screen, KeyEvent event) {
		if (!ModConfig.get().enabled || mc.player == null) return false;
		if (deleteKey == null || !deleteKey.matches(event)) return false;
		// key repeat of a held key: the sweep already handles it, every frame instead of every repeat
		if (sweeping) return true;
		Slot slot = ((AbstractContainerScreenAccessor) screen).itemstudio$hoveredSlot();
		if (slot == null || !slot.hasItem()) return false;
		sweeping = true;
		return delete(mc, screen, slot);
	}

	/**
	 * While Delete stays held down, deletes the stack in every slot the mouse moves over, each frame: smooth, unlike the
	 * keyboard's key repeat (a pause, then a fixed rate that skips slots when the mouse moves faster).
	 */
	private static void sweep(Minecraft mc, AbstractContainerScreen<?> screen) {
		if (!sweeping) return;
		InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(deleteKey);
		if (key.getType() != InputConstants.Type.KEYBOARD || !InputConstants.isKeyDown(key.getValue())) {
			sweeping = false;
			return;
		}
		Slot slot = ((AbstractContainerScreenAccessor) screen).itemstudio$hoveredSlot();
		if (slot != null && slot.hasItem() && screen.getMenu().getCarried().isEmpty()) delete(mc, screen, slot);
	}

	/**
	 * Deletes the stack in {@code slot} (it goes to the recently deleted items). False for a slot that holds nothing of
	 * yours (the creative item picker), so the key goes on to the screen.
	 */
	static boolean delete(Minecraft mc, AbstractContainerScreen<?> screen, Slot slot) {
		ItemStack stack = slot.getItem().copy();
		int idx = invIndex(slot);
		if (idx < 0 && screen instanceof CreativeModeInventoryScreen) return false;
		if (!SyncHandler.canWriteInventory(mc)) {
			say("Deleting items needs Creative mode or OP.", true);
			return true;
		}
		if (idx < 0) {
			// container slot: move it into a free slot of yours, then empty that one
			AbstractContainerMenu menu = screen.getMenu();
			if (!menu.getCarried().isEmpty()) {
				say("Put down the item on your cursor first.", true);
				return true;
			}
			if (!slot.mayPickup(mc.player) || !slot.mayPlace(stack)) {
				say("This slot can't be emptied.", true);
				return true;
			}
			Slot free = freeSlot(menu);
			if (free == null) {
				say("Deleting from a container needs one free slot in your inventory.", true);
				return true;
			}
			click(mc, menu, slot, 0, ContainerInput.PICKUP);
			click(mc, menu, free, 0, ContainerInput.PICKUP);
			idx = invIndex(free);
		}
		if (put(mc, idx, ItemStack.EMPTY)) {
			SlotBoard.remember(stack);
			say("Deleted " + stack.getCount() + "× " + stack.getHoverName().getString() + " (trash can: get it back)", false);
		}
		return true;
	}

	// ---------------------------------------------------------------- middle click

	private static long lastMiddle;

	private static boolean middleClick(Minecraft mc, AbstractContainerScreen<?> screen, MouseButtonEvent event) {
		if (!ModConfig.get().enabled || !ModConfig.get().inventoryMiddleClick || event.button() != InputConstants.MOUSE_BUTTON_MIDDLE
			|| mc.player == null) return false;
		boolean ctrl = event.hasControlDown();
		boolean shift = event.hasShiftDown();
		if (!ctrl && !shift) return false;
		Slot slot = ((AbstractContainerScreenAccessor) screen).itemstudio$hoveredSlot();
		if (slot == null || !slot.hasItem()) return false;
		// a bouncing middle button sends two clicks: only the first one counts
		long now = System.currentTimeMillis();
		if (now - lastMiddle < 250) return true;
		lastMiddle = now;
		if (!mc.player.hasInfiniteMaterials()) {
			say("Copying items needs Creative mode.", true);
			return true;
		}
		ItemStack src = slot.getItem();
		ItemStack clone = src.copyWithCount(ctrl ? 1 : Math.min(99, Math.max(src.getCount(), src.getMaxStackSize())));
		AbstractContainerMenu menu = screen.getMenu();
		if (!menu.getCarried().isEmpty()) return false;
		if (screen instanceof CreativeModeInventoryScreen) {
			if (!shift) {
				// the creative screen keeps its cursor on the client
				menu.setCarried(clone);
			} else {
				copyIntoInventory(mc, clone);
			}
			return true;
		}
		if (!shift) {
			// Ctrl + middle: one item on the cursor, with vanilla clicks only: clone the stack onto the cursor, put one into
			// free slot A and the rest into free slot B, take the one back from A, then empty B
			Slot a = freeSlot(menu, null);
			Slot b = a == null ? null : freeSlot(menu, a);
			if (b == null) {
				say("One item on the cursor needs two free slots in your inventory: copied into your inventory instead.", true);
				copyIntoInventory(mc, clone);
				return true;
			}
			click(mc, menu, slot, 2, ContainerInput.CLONE);
			click(mc, menu, a, 1, ContainerInput.PICKUP);
			click(mc, menu, b, 0, ContainerInput.PICKUP);
			click(mc, menu, a, 0, ContainerInput.PICKUP);
			put(mc, invIndex(b), ItemStack.EMPTY);
			return true;
		}
		boolean fromYours = invIndex(slot) >= 0;
		if (!fromYours || screen instanceof InventoryScreen) {
			// into your own inventory: the Creative slot packet alone, nothing moves it on afterwards
			copyIntoInventory(mc, clone);
			return true;
		}
		// from your inventory into the open container: vanilla clicks only (clone onto the cursor, put it down)
		Slot target = freeContainerSlot(menu, clone);
		if (target == null) {
			say("The container has no free slot.", true);
			return true;
		}
		click(mc, menu, slot, 2, ContainerInput.CLONE);
		click(mc, menu, target, ctrl ? 1 : 0, ContainerInput.PICKUP);
		if (ctrl) {
			// one item placed: the rest of the cloned stack goes away through a free slot of yours
			Slot free = freeSlot(menu);
			if (free != null) {
				click(mc, menu, free, 0, ContainerInput.PICKUP);
				put(mc, invIndex(free), ItemStack.EMPTY);
			}
		}
		say("Copied " + clone.getCount() + "× " + clone.getHoverName().getString() + " into the container", false);
		return true;
	}

	static void copyIntoInventory(Minecraft mc, ItemStack clone) {
		int idx = freeIndex(mc.player.getInventory());
		if (idx < 0) {
			say("Your inventory is full.", true);
		} else if (put(mc, idx, clone)) {
			say("Copied " + clone.getCount() + "× " + clone.getHoverName().getString() + " into your inventory", false);
		}
	}

	/** The first empty slot of the open container (not yours) that takes this stack. */
	private static Slot freeContainerSlot(AbstractContainerMenu menu, ItemStack stack) {
		for (Slot s : menu.slots) {
			if (invIndex(s) < 0 && !s.hasItem() && s.mayPlace(stack)) return s;
		}
		return null;
	}

	private static String keyName(KeyMapping key) {
		return key == null ? "?" : key.getTranslatedKeyMessage().getString();
	}

	// ---------------------------------------------------------------- Ctrl + wheel: count

	private static final de.cubenation.itemstudio.ui.CountWheel WHEEL = new de.cubenation.itemstudio.ui.CountWheel();

	/**
	 * Ctrl + wheel over a stack of your inventory changes its count, up to the stack size, as in the Item Studio
	 * screens. Only in creative (the game takes counts from the client only there) and never without Ctrl, so the
	 * plain wheel stays free for the screen and other mods. Called from MouseHandlerMixin, before other mods see the
	 * wheel.
	 */
	public static boolean countWheel(Minecraft mc, net.minecraft.client.gui.screens.Screen current, double scrollY) {
		if (!(current instanceof AbstractContainerScreen<?> screen) || !ModConfig.get().enabled || !ModConfig.get().inventoryCountWheel) return false;
		if (!mc.hasControlDown() || mc.player == null || !mc.player.hasInfiniteMaterials()) return false;
		Slot slot = ((AbstractContainerScreenAccessor) screen).itemstudio$hoveredSlot();
		if (slot == null || popup != null && popup.screen() == screen && popup.covers(mc, mouseX, mouseY)) return false;
		int idx = invIndex(slot);
		ItemStack in = slot.getItem();
		if (idx < 0 || in.isEmpty()) return false;
		int limit = de.cubenation.itemstudio.ui.CountWheel.limit(in, 99);
		int next = Math.min(limit, WHEEL.step(in.getCount(), limit, true, scrollY));
		if (next != in.getCount()) put(mc, idx, in.copyWithCount(next));
		return true;
	}

	// ---------------------------------------------------------------- helpers

	private static Slot real(Slot slot) {
		return slot instanceof SlotWrapperAccessor wrapper ? wrapper.itemstudio$getTarget() : slot;
	}

	/** Player inventory index of a slot (0-40), -1 for a container slot. */
	static int invIndex(Slot slot) {
		Slot r = real(slot);
		return r.container instanceof Inventory ? r.getContainerSlot() : -1;
	}

	/** A free slot of your inventory in this menu, main inventory first. */
	private static Slot freeSlot(AbstractContainerMenu menu) {
		return freeSlot(menu, null);
	}

	/** A free slot of your inventory other than {@code not}. */
	private static Slot freeSlot(AbstractContainerMenu menu, Slot not) {
		Slot hotbar = null;
		for (Slot s : menu.slots) {
			int idx = invIndex(s);
			if (idx < 0 || idx > 35 || s.hasItem() || s == not) continue;
			if (idx >= 9) return s;
			if (hotbar == null) hotbar = s;
		}
		return hotbar;
	}

	private static int freeIndex(Inventory inv) {
		for (int i = 9; i < 36; i++) {
			if (inv.getItem(i).isEmpty()) return i;
		}
		for (int i = 0; i < 9; i++) {
			if (inv.getItem(i).isEmpty()) return i;
		}
		return -1;
	}

	private static void click(Minecraft mc, AbstractContainerMenu menu, Slot slot, int button, ContainerInput input) {
		if (mc.gameMode != null && mc.player != null) mc.gameMode.handleContainerInput(menu.containerId, slot.index, button, input, mc.player);
	}

	private static boolean put(Minecraft mc, int invIdx, ItemStack stack) {
		if (mc.level == null) return false;
		SyncHandler.ApplyResult r = SyncHandler.putIntoInventory(mc, invIdx, stack, mc.level.registryAccess());
		if (!r.success()) say(r.message(), true);
		return r.success();
	}

	/**
	 * Draws a tooltip right away: this runs after the screen, when the tooltips of the frame (setTooltipForNextFrame)
	 * are already drawn.
	 */
	public static void tooltip(GuiGraphicsExtractor g, Font font, List<FormattedCharSequence> lines, int mx, int my) {
		List<net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent> parts = new ArrayList<>();
		for (FormattedCharSequence line : lines) parts.add(net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent.create(line));
		g.nextStratum();
		g.tooltip(font, parts, mx, my, net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner.INSTANCE, null, false);
	}

	static void say(String text, boolean error) {
		message = text;
		messageError = error;
		messageUntil = System.currentTimeMillis() + 3000;
	}

	/** Edge of the buttons beside a window around their 18 px face, and their distance from the window (edge included). */
	static final int FRAME = 2;
	static final int GAP = FRAME + 2;

	/** True if the mouse is on such a button, its edge included. */
	static boolean onButton(double mx, double my, int x, int y) {
		return mx >= x - FRAME && mx < x + 18 + FRAME && my >= y - FRAME && my < y + 18 + FRAME;
	}

	/**
	 * A button beside the window in the look of the game's recipe book button: blueish under the mouse, pressed in while
	 * its popup is open. x, y: its face; tint: color of the face while an item can be dropped there, 0 for none.
	 */
	static void button(GuiGraphicsExtractor g, int x, int y, boolean hover, boolean open, int tint) {
		int edge = hover ? 0xFF00073E : 0xFF000000;
		int face = tint != 0 ? tint : hover ? 0xFF8892C9 : open ? 0xFFA0A0A0 : 0xFFC6C6C6;
		int light = 0xFFFFFFFF;
		int dark = hover ? 0xFF343E75 : 0xFF555555;
		// rounded outline
		g.fill(x, y - 2, x + 18, y + 20, edge);
		g.fill(x - 2, y, x + 20, y + 18, edge);
		g.fill(x - 1, y - 1, x + 19, y + 19, edge);
		g.fill(x, y - 1, x + 18, y, open ? dark : light);
		g.fill(x - 1, y, x, y + 18, open ? dark : light);
		g.fill(x, y + 18, x + 18, y + 19, open ? light : dark);
		g.fill(x + 18, y, x + 19, y + 18, open ? light : dark);
		g.fill(x, y, x + 18, y + 18, face);
	}

	private static final net.minecraft.resources.Identifier TRASH_CAN = net.minecraft.resources.Identifier.fromNamespaceAndPath("itemstudio", "trash_can");

	/** The 16 px icon of the trash can, in inventories and in the mod's own screens. */
	public static void trashCan(GuiGraphicsExtractor g, int x, int y) {
		g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, TRASH_CAN, x, y, 16, 16);
	}

	/** The last message above the window, over everything else. */
	private static void renderMessage(Minecraft mc, GuiGraphicsExtractor g, AbstractContainerScreen<?> screen) {
		if (message == null || System.currentTimeMillis() >= messageUntil) return;
		AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) screen;
		Font font = mc.font;
		String text = de.cubenation.itemstudio.ui.FormBuilder.cut(font, message, screen.width - 12);
		int tw = font.width(text);
		int cx = Math.max(tw / 2 + 5, Math.min(screen.width - tw / 2 - 5, acc.itemstudio$leftPos() + acc.itemstudio$imageWidth() / 2));
		int ty = Math.max(3, acc.itemstudio$topPos() - (screen instanceof CreativeModeInventoryScreen ? 40 : 12));
		if (popup != null && popup.screen() == screen && popup.open) {
			// not over the library: above it, or at the bottom of the screen
			ty = Math.min(ty, popup.top() - 12);
			if (ty < 3) ty = screen.height - 12;
		}
		g.nextStratum();
		g.fill(cx - tw / 2 - 3, ty - 2, cx + tw / 2 + 3, ty + 10, 0xF00F172A);
		g.centeredText(font, text, cx, ty, messageError ? 0xFFFCA5A5 : 0xFF86EFAC);
	}

	// ---------------------------------------------------------------- held stack

	/**
	 * A stack taken out of the trash or the library in a screen whose cursor lives on the server (chests, …): held here
	 * and put down into a slot of yours with the Creative slot packet.
	 */
	static final class Held {
		private final AbstractContainerScreen<?> screen;
		private ItemStack stack = ItemStack.EMPTY;
		private boolean fromTrash;

		Held(AbstractContainerScreen<?> screen) {
			this.screen = screen;
		}

		boolean isEmpty() {
			return stack.isEmpty();
		}

		ItemStack stack() {
			return stack;
		}

		void take(ItemStack taken, boolean fromTrash) {
			this.stack = taken;
			this.fromTrash = fromTrash;
		}

		/** Puts it down into a slot of your inventory; anywhere else lets it go. Always uses the click. */
		boolean click(Minecraft mc, MouseButtonEvent event, boolean overUi) {
			Slot slot = ((AbstractContainerScreenAccessor) screen).itemstudio$hoveredSlot();
			int idx = slot == null || overUi ? -1 : invIndex(slot);
			if (slot != null && !overUi && idx < 0) {
				say("Put it into your inventory first: container slots can't be written directly.", true);
				return true;
			}
			if (idx < 0 || idx > 40) {
				drop();
				return true;
			}
			ItemStack in = slot.getItem();
			int n = event.button() == InputConstants.MOUSE_BUTTON_RIGHT ? 1 : stack.getCount();
			if (in.isEmpty()) {
				if (put(mc, idx, stack.copyWithCount(n))) stack.shrink(n);
			} else if (ItemStack.isSameItemSameComponents(in, stack)) {
				int room = Math.max(0, Math.min(99, in.getMaxStackSize()) - in.getCount());
				n = Math.min(n, room);
				if (n > 0 && put(mc, idx, in.copyWithCount(in.getCount() + n))) stack.shrink(n);
			} else {
				say("That slot is taken: put it into an empty one.", true);
			}
			return true;
		}

		/** A stack from the trash goes back there; a library copy just disappears. */
		void drop() {
			if (stack.isEmpty()) return;
			if (fromTrash) SlotBoard.remember(stack);
			stack = ItemStack.EMPTY;
		}

		void render(Minecraft mc, GuiGraphicsExtractor g, int mx, int my) {
			if (stack.isEmpty()) return;
			// follows the mouse like a cursor stack
			g.nextStratum();
			g.item(stack, mx - 8, my - 8);
			g.itemDecorations(mc.font, stack, mx - 8, my - 8);
		}
	}

	// ---------------------------------------------------------------- trash can

	/** The trash can next to one inventory screen and its "recently deleted" popup. */
	private static final class Trash {
		private static final int CELL = 18;

		private final AbstractContainerScreen<?> screen;
		private final AbstractContainerScreenAccessor acc;
		private final Held held;
		boolean open;
		private int scroll;
		Trash(AbstractContainerScreen<?> screen, Held held) {
			this.held = held;
			this.screen = screen;
			this.acc = (AbstractContainerScreenAccessor) screen;
		}

		private boolean shown(Minecraft mc) {
			ModConfig cfg = ModConfig.get();
			return cfg.enabled && cfg.containerTrash != 2 && mc.player != null && SyncHandler.canWriteInventory(mc);
		}

		/** Right of the screen's background, at the height of the hotbar; left of it if there is no room. */
		private int x() {
			int x = acc.itemstudio$leftPos() + acc.itemstudio$imageWidth() + GAP;
			return x + CELL + FRAME > screen.width ? acc.itemstudio$leftPos() - CELL - GAP : x;
		}

		private int y() {
			return hotbarY(screen);
		}

		/** True if the mouse is on the can or its popup. */
		boolean covers(Minecraft mc, double mx, double my) {
			if (!shown(mc)) return false;
			layout();
			return onTrash(mx, my) || inPopup(mx, my);
		}

		private boolean onTrash(double mx, double my) {
			return onButton(mx, my, x(), y());
		}

		/** Popup grid and place, see {@link #layout()}. */
		private int cols = 9, rows = 3, px, py;

		/**
		 * The popup opens beside the trash can, outside the screen, as wide as fits there (at least 5 columns, about 27
		 * slots); left of the screen if the right is too narrow, over the screen only if neither side has room.
		 */
		private void layout() {
			int minW = 5 * CELL + 10;
			int right = screen.width - (x() + CELL + GAP) - 2;
			int left = Math.min(x(), acc.itemstudio$leftPos()) - GAP - 2;
			if (right >= minW) {
				cols = Math.min(9, (right - 10) / CELL);
				px = x() + CELL + GAP;
			} else if (left >= minW) {
				cols = Math.min(9, (left - 10) / CELL);
				px = Math.min(x(), acc.itemstudio$leftPos()) - GAP - (cols * CELL + 10);
			} else {
				cols = 9;
				px = Math.max(2, Math.min(screen.width - (cols * CELL + 10) - 2, x() + CELL - (cols * CELL + 10)));
			}
			rows = Math.max(1, Math.min((27 + cols - 1) / cols, (screen.height - 4 - 21) / CELL));
			boolean beside = right >= minW || left >= minW;
			// beside: bottom in line with the trash can; over the screen: above the can
			int want = beside ? y() + CELL + FRAME - popH() : y() - GAP - popH();
			py = Math.max(2, Math.min(screen.height - popH() - 2, want));
		}

		private int popW() {
			return cols * CELL + 10;
		}

		private int popH() {
			return 16 + rows * CELL + 5;
		}

		private int popX() {
			return px;
		}

		private int popY() {
			return py;
		}

		private boolean inPopup(double mx, double my) {
			return open && mx >= popX() && mx < popX() + popW() && my >= popY() && my < popY() + popH();
		}

		/** Index into {@link SlotBoard#DESTROYED} under the mouse, or -1. */
		private int cellAt(double mx, double my) {
			int cx = (int) Math.floor((mx - popX() - 5) / CELL);
			int cy = (int) Math.floor((my - popY() - 15) / CELL);
			if (cx < 0 || cx >= cols || cy < 0 || cy >= rows) return -1;
			int i = (scroll + cy) * cols + cx;
			return i < SlotBoard.DESTROYED.size() ? i : -1;
		}

		boolean mouseClicked(Minecraft mc, MouseButtonEvent event) {
			if (!shown(mc)) return false;
			layout();
			double mx = event.x();
			double my = event.y();
			boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
			if (inPopup(mx, my)) {
				int i = cellAt(mx, my);
				if (i < 0) return true;
				ItemStack in = SlotBoard.DESTROYED.get(i);
				if (event.hasShiftDown()) {
					// Shift: straight back into your inventory
					int idx = freeIndex(mc.player.getInventory());
					if (idx < 0) {
						say("Your inventory is full.", true);
					} else if (put(mc, idx, in.copy())) {
						SlotBoard.DESTROYED.remove(i);
						say("Back in your inventory: " + in.getCount() + "× " + in.getHoverName().getString(), false);
					}
					return true;
				}
				// click: onto the cursor (right-click: half), to put it down where you want
				int n = right ? (in.getCount() + 1) / 2 : in.getCount();
				ItemStack taken = in.copyWithCount(n);
				if (n >= in.getCount()) SlotBoard.DESTROYED.remove(i); else in.shrink(n);
				if (screen instanceof CreativeModeInventoryScreen) {
					// the creative screen keeps its cursor on the client: a real cursor stack
					screen.getMenu().setCarried(taken);
				} else {
					held.take(taken, true);
				}
				return true;
			}
			if (!onTrash(mx, my)) return false;
			AbstractContainerMenu menu = screen.getMenu();
			ItemStack carried = menu.getCarried();
			if (carried.isEmpty()) {
				open = !open;
				scroll = 0;
				return true;
			}
			int n = right ? 1 : carried.getCount();
			if (screen instanceof CreativeModeInventoryScreen) {
				SlotBoard.remember(carried.copyWithCount(n));
				carried.shrink(n);
				menu.setCarried(carried.isEmpty() ? ItemStack.EMPTY : carried);
				return true;
			}
			Slot free = freeSlot(menu);
			if (free == null) {
				say("Deleting needs one free slot in your inventory.", true);
				return true;
			}
			ItemStack gone = carried.copyWithCount(n);
			click(mc, menu, free, right ? 1 : 0, ContainerInput.PICKUP);
			if (put(mc, invIndex(free), ItemStack.EMPTY)) SlotBoard.remember(gone);
			return true;
		}

		boolean mouseScrolled(double mx, double my, double amount) {
			layout();
			if (!inPopup(mx, my)) return false;
			int total = (SlotBoard.DESTROYED.size() + cols - 1) / cols;
			scroll = Math.max(0, Math.min(Math.max(0, total - rows), scroll - (int) Math.signum(amount)));
			return true;
		}

		void render(Minecraft mc, GuiGraphicsExtractor g, int mx, int my) {
			Font font = mc.font;
			if (!shown(mc)) return;
			boolean armed = !screen.getMenu().getCarried().isEmpty() || !held.isEmpty();
			renderPopup(mc, g, font, mx, my);
			if (onTrash(mx, my) && !armed) {
				List<FormattedCharSequence> lines = de.cubenation.itemstudio.ui.HelpText.lines(font, "## Trash can\n"
					+ "Drop an item on it: delete the item (right-click deletes one)\n"
					+ "Click it with an empty cursor: " + (open ? "close" : "open") + " the list of deleted items\n"
					+ "In that list: click to take an item out, Shift-click to put it into your inventory\n"
					+ "## In every inventory (Creative)\n"
					+ keyName(deleteKey) + ": delete the stack under the mouse (hold it and move over more slots)\n"
					+ (ModConfig.get().inventoryMiddleClick ? "Ctrl + middle-click: put a copy of one item on the cursor\n"
						+ "Shift + middle-click: copy the full stack into the other inventory\n"
						+ "Ctrl + Shift + middle-click: copy one item into the other inventory\n" : "")
					+ (ModConfig.get().inventoryCountWheel ? "Ctrl + wheel: change the count of a stack in your inventory" : "")
					+ (saveKeyName() == null ? "" : "\n" + saveKeyName() + ": save the item under the mouse to the library"), 320);
				tooltip(g, font, lines, mx, my);
			}
		}

		void renderCan(Minecraft mc, GuiGraphicsExtractor g, int mx, int my) {
			if (!shown(mc)) return;
			boolean armed = !screen.getMenu().getCarried().isEmpty() || !held.isEmpty();
			boolean hover = onTrash(mx, my);
			int x = x();
			int y = y();
			boolean framed = ModConfig.get().containerTrash == 0;
			if (framed || hover) button(g, x, y, hover, open, armed ? hover ? 0xFFF87171 : 0xFFE0A0A0 : 0);
			trashCan(g, x + 1, y + 1);
		}

		private void renderPopup(Minecraft mc, GuiGraphicsExtractor g, Font font, int mx, int my) {
			if (!open) return;
			layout();
			g.nextStratum();
			int px = popX();
			int py = popY();
			g.fill(px, py, px + popW(), py + popH(), 0xFF7F1D1D);
			g.fill(px + 1, py + 1, px + popW() - 1, py + popH() - 1, 0xF50F172A);
			g.text(font, "Recently deleted", px + 5, py + 4, 0xFFFCA5A5);
			int hovered = inPopup(mx, my) ? cellAt(mx, my) : -1;
			for (int i = 0; i < cols * rows; i++) {
				int sx = px + 5 + (i % cols) * CELL;
				int sy = py + 15 + (i / cols) * CELL;
				int idx = scroll * cols + i;
				g.fill(sx, sy, sx + CELL, sy + CELL, 0xFF0B1220);
				g.fill(sx + 1, sy + 1, sx + CELL - 1, sy + CELL - 1, idx == hovered ? 0xFF334155 : 0xFF1E293B);
				if (idx < SlotBoard.DESTROYED.size()) {
					ItemStack st = SlotBoard.DESTROYED.get(idx);
					g.item(st, sx + 1, sy + 1);
					g.itemDecorations(font, st, sx + 1, sy + 1);
				}
			}
			if (SlotBoard.DESTROYED.isEmpty()) {
				g.centeredText(font, "Nothing deleted yet", px + popW() / 2, py + 15 + rows * CELL / 2 - 4, 0xFF94A3B8);
			}
			int total = (SlotBoard.DESTROYED.size() + cols - 1) / cols;
			if (total > rows) ScrollPane.drawRowBar(g, px + popW() - 4, py + 15, py + 15 + rows * CELL, scroll, rows, total);
			if (hovered >= 0) {
				List<FormattedCharSequence> lines = new ArrayList<>();
				for (Component c : net.minecraft.client.gui.screens.Screen.getTooltipFromItem(mc, SlotBoard.DESTROYED.get(hovered))) {
					lines.add(c.getVisualOrderText());
				}
				tooltip(g, font, lines, mx, my);
			}
		}
	}
}
