package de.cubenation.itemstudio;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.CharacterEvent;
import de.cubenation.itemstudio.mixin.AbstractContainerScreenAccessor;
import de.cubenation.itemstudio.mixin.SlotWrapperAccessor;
import de.cubenation.itemstudio.ui.HelpText;
import de.cubenation.itemstudio.ui.ScrollPane;
import de.cubenation.itemstudio.ui.PopupMenu;
import de.cubenation.itemstudio.ui.SlotBoard;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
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
 * Only your own inventory can be written directly (Creative slot packet or /item replace). In Creative a container slot
 * (chest, …) is written through a borrowed hotbar slot; with OP it is emptied through the cursor. Menus of plugins get no
 * Creative packets at all, see {@link PluginMenu}.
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
	private static Info info;
	/** The open right-click menu of one of the buttons, or null. */
	private static PopupMenu menu;
	private static int mouseX, mouseY;

	/**
	 * True if the point is on one of the popups or buttons of this screen: the slot under it is then not hovered (no
	 * vanilla tooltip or highlight through a popup).
	 */
	public static boolean covers(Object screen, double x, double y) {
		Minecraft mc = Minecraft.getInstance();
		return popup != null && popup.screen() == screen && (popup.covers(mc, x, y) || can.covers(mc, x, y) || info.covers(mc, x, y)
			|| menu != null && menu.contains(x, y));
	}

	/** True if the mouse is on one of the popups or buttons of the open screen. */
	public static boolean coversMouse() {
		Minecraft mc = Minecraft.getInstance();
		if (popup == null || popup.screen() != mc.gui.screen()) return false;
		double scale = mc.getWindow().getGuiScale();
		return covers(popup.screen(), mc.mouseHandler.xpos() / scale, mc.mouseHandler.ypos() / scale);
	}

	/** Typed characters for the popup's search box (from the KeyboardHandlerMixin). */
	public static boolean charTyped(CharacterEvent event) {
		return popup != null && Minecraft.getInstance().gui.screen() == popup.screen() && popup.charTyped(event);
	}

	public static void register(KeyMapping.Category category) {
		// no lang key: the name is shown as written; L also opens the advancements, but only outside of inventories
		deleteKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("Delete item in inventories", InputConstants.KEY_DELETE, category));
		libraryKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("Save item to library", InputConstants.KEY_L, category));
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!(screen instanceof AbstractContainerScreen<?> acs)) return;
			// in Creative the inventory key opens the survival inventory, whose init() opens the creative one: this event
			// then comes for the creative screen first and for the already replaced one last
			if (mc.gui.screen() != screen) return;
			PluginMenu.opened(mc, acs);
			Held held = new Held(acs);
			LibraryPopup library = new LibraryPopup(acs, held, popup);
			Trash trash = new Trash(acs, held, library);
			popup = library;
			can = trash;
			Info controls = new Info(acs, trash, library);
			info = controls;
			menu = null;
			ScreenKeyboardEvents.allowKeyPress(screen).register((s, e) -> {
				// before the key does anything (Delete, close, …); Ctrl itself stays held while scrolling
				if (e.key() != InputConstants.KEY_LCONTROL && e.key() != InputConstants.KEY_RCONTROL) sendWheel(mc);
				if (mc.options.keySwapOffhand.matches(e) || mc.options.keyDrop.matches(e)
					|| java.util.Arrays.stream(mc.options.keyHotbarSlots).anyMatch(k -> k.matches(e))) PendingWrites.dropAll();
				return !(closeMenu(e) || library.keyPressed(mc, e) || keyPressed(mc, acs, e));
			});
			ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> {
				sendWheel(mc);
				Slot clicked = ((AbstractContainerScreenAccessor) acs).itemstudio$hoveredSlot();
				if (clicked != null) PendingWrites.drop(real(clicked));
				if (menu != null) {
					PopupMenu.Entry entry = menu.click(e.x(), e.y());
					if (entry == null && menu.contains(e.x(), e.y())) return false;
					menu = null;
					if (entry != null) entry.run().run();
					return false;
				}
				if (held.isEmpty() && acs.getMenu().getCarried().isEmpty() && openMenu(mc, acs, trash, library, controls, e)) return false;
				boolean overUi = library.covers(mc, e.x(), e.y()) || trash.covers(mc, e.x(), e.y());
				if (!held.isEmpty() && !library.covers(mc, e.x(), e.y())) {
					return !(trash.putIn(mc, e) || held.click(mc, e, overUi));
				}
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
				|| trash.covers(mc, e.x(), e.y()) || controls.covers(mc, e.x(), e.y()) || menu != null && menu.contains(e.x(), e.y())));
			ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, hx, vy) ->
				!(menu != null || library.mouseScrolled(mc, mx, my, vy) || trash.mouseScrolled(mx, my, vy)));
			// the buttons go under the slots and the cursor item, popups and tooltips over everything
			ScreenEvents.afterBackground(screen).register((s, g, mx, my, delta) -> {
				trash.renderCan(mc, g, mx, my);
				library.renderButton(mc, g, mx, my);
				controls.renderButton(mc, g, mx, my);
			});
			ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> {
				mouseX = mx;
				mouseY = my;
				if (wheeled != null && System.currentTimeMillis() - wheeled.last > WHEEL_PAUSE) sendWheel(mc);
				sweep(mc, acs);
				trash.render(mc, g, mx, my);
				library.render(mc, g, mx, my);
				controls.render(mc, g, mx, my);
				ItemStack carried = acs.getMenu().getCarried();
				if (!carried.isEmpty() && (touches(trash::inPopup, mx, my) || touches(library::inPopup, mx, my))) {
					// the screen drew the cursor stack before the popups: once more on top of them
					cursorStack(g, mc.font, carried, mx, my);
				}
				held.render(mc, g, mx, my);
				renderMessage(mc, g, acs);
				if (menu != null) menu.render(g, mx, my);
			});
			// nothing taken out of the trash gets lost when the screen closes
			ScreenEvents.remove(screen).register(s -> {
				held.drop();
				if (wheeled != null && wheeled.screen == s) sendWheel(mc);
			});
		});
	}

	// ---------------------------------------------------------------- menus of the buttons

	static boolean menuOpen() {
		return menu != null;
	}

	private static boolean closeMenu(KeyEvent event) {
		if (menu == null || event.key() != InputConstants.KEY_ESCAPE) return false;
		menu = null;
		return true;
	}

	/** Right-click on a button beside the window (the controls button also by a normal click). */
	private static boolean openMenu(Minecraft mc, AbstractContainerScreen<?> screen, Trash trash, LibraryPopup library, Info controls,
									MouseButtonEvent event) {
		boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		if (!right && event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		double mx = event.x();
		double my = event.y();
		if (library.inPopup(mx, my) || trash.inPopup(mx, my)) return false;
		ModConfig cfg = ModConfig.get();
		List<PopupMenu.Entry> a = new ArrayList<>();
		String title;
		String hide;
		Runnable hidden;
		if (right && library.atButton(mc, mx, my)) {
			title = "Item library";
			a.add(new PopupMenu.Entry(library.open ? "Close the item library" : "Show the item library", PopupMenu.TEXT, false, () -> {
				library.setOpen(!library.open);
				if (library.open) trash.open = false;
			}));
			a.add(new PopupMenu.Entry("Full screen", PopupMenu.TEXT, false, library.expand()));
			hide = "Hide the library button";
			hidden = () -> {
				cfg.libraryButton = false;
				library.setOpen(false);
			};
		} else if (right && trash.shown(mc) && trash.onTrash(mx, my)) {
			title = "Trash can";
			int n = SlotBoard.DESTROYED.size();
			a.add(new PopupMenu.Entry(trash.open ? "Close the deleted items" : "Show the deleted items", PopupMenu.TEXT, false, () -> {
				trash.open = !trash.open;
				if (trash.open) library.setOpen(false);
			}));
			if (n > 0) a.add(new PopupMenu.Entry("Clear the deleted items (" + n + ")", PopupMenu.RED, false, () -> {
				SlotBoard.DESTROYED.clear();
				say("Cleared the deleted items.", false);
			}));
			hide = "Hide the trash can";
			hidden = () -> {
				cfg.containerTrash = 2;
				trash.open = false;
			};
		} else if (controls.covers(mc, mx, my)) {
			title = "Controls";
			a.add(new PopupMenu.Entry("Change keys…", PopupMenu.TEXT, false,
				() -> mc.gui.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(screen, mc.options))));
			hide = "Hide this button";
			hidden = () -> cfg.controlsButton = false;
		} else {
			return false;
		}
		a.add(new PopupMenu.Entry("Settings…", PopupMenu.TEXT, false, () -> mc.gui.setScreen(new ModConfigScreen(screen, ModConfigScreen.TAB_INVENTORIES))));
		if (!cfg.controlsButton) a.add(new PopupMenu.Entry("Show the controls button", PopupMenu.TEXT, true, () -> {
			cfg.controlsButton = true;
			ModConfig.save();
		}));
		a.add(new PopupMenu.Entry(hide, PopupMenu.TEXT, cfg.controlsButton, () -> {
			hidden.run();
			ModConfig.save();
			boolean others = cfg.libraryButton || cfg.containerTrash != 2;
			say(!cfg.controlsButton && others && title.equals("Controls") ? "Hidden. Right-click the " + (cfg.containerTrash != 2 ? "trash can" : "library button") + " to show it again."
				: "Hidden. Turn it on again in the Item Studio settings.", false);
		}));
		menu = new PopupMenu(mc.font, title, a, mx, my, screen.width, screen.height);
		return true;
	}

	/** True if the buttons beside the window may show in this game mode (each can also be turned off on its own). */
	static boolean buttonsAllowed(Minecraft mc) {
		ModConfig cfg = ModConfig.get();
		return cfg.enabled && mc.player != null
			&& (cfg.buttonsCreativeOnly ? mc.player.hasInfiniteMaterials() : SyncHandler.canWriteInventory(mc));
	}

	/** The button above the trash can: lists the extra controls in inventories. */
	private static final class Info {
		private final AbstractContainerScreen<?> screen;
		private final Trash trash;
		private final LibraryPopup library;

		Info(AbstractContainerScreen<?> screen, Trash trash, LibraryPopup library) {
			this.screen = screen;
			this.trash = trash;
			this.library = library;
		}

		private boolean shown(Minecraft mc) {
			return ModConfig.get().controlsButton && buttonsAllowed(mc)
				// not half under an open library
				&& !library.inPopup(x() - FRAME, y() + 9) && !library.inPopup(x() + 18, y() + 9);
		}

		private int x() {
			return buttonX(screen);
		}

		/** Top of the column, above the library button and the trash can. */
		private int y() {
			Minecraft mc = Minecraft.getInstance();
			return hotbarY(screen) - ((library.shown(mc) ? 1 : 0) + (trash.shown(mc) ? 1 : 0)) * STEP;
		}

		boolean covers(Minecraft mc, double mx, double my) {
			return shown(mc) && onButton(mx, my, x(), y());
		}

		void renderButton(Minecraft mc, GuiGraphicsExtractor g, int mx, int my) {
			if (!shown(mc)) return;
			boolean hover = covers(mc, mx, my);
			if (hover || ModConfig.get().containerTrash != 1) button(g, x(), y(), hover, false, 0);
			controlsIcon(g, x() + 1, y() + 1);
		}

		void render(Minecraft mc, GuiGraphicsExtractor g, int mx, int my) {
			if (menu != null || !covers(mc, mx, my) || library.inPopup(mx, my) || trash.inPopup(mx, my)
				|| !screen.getMenu().getCarried().isEmpty() || !trash.held.isEmpty()) return;
			ModConfig cfg = ModConfig.get();
			buttonHelp(g, mc.font, screen, "## Items\n"
				+ keyLine(deleteKey, "Delete (hold it to sweep)")
				+ (cfg.inventoryMiddleClick ? "Ctrl + Middle-click: Copy one item\n" : "")
				+ (cfg.inventoryCountWheel ? "Ctrl + Wheel: Change the count\n" : "")
				+ keyLine(libraryKey, "Save to the library")
				+ (cfg.inventoryMiddleClick ? "## Between two inventories\n"
					+ "Shift + Middle-click: Copy a full stack to the other one\n"
					+ "Ctrl + Shift + Middle-click: Copy one item to the other one" : ""), 340, mx, my);
		}
	}

	private interface Area {
		boolean contains(double x, double y);
	}

	/** True if a stack at the mouse reaches into the area. */
	private static boolean touches(Area area, int mx, int my) {
		return area.contains(mx - 8, my - 8) || area.contains(mx + 7, my - 8) || area.contains(mx - 8, my + 7) || area.contains(mx + 7, my + 7);
	}

	private static void cursorStack(GuiGraphicsExtractor g, Font font, ItemStack stack, int mx, int my) {
		g.nextStratum();
		g.item(stack, mx - 8, my - 8);
		g.itemDecorations(font, stack, mx - 8, my - 8);
	}

	/** Distance between two buttons of the column. */
	static final int STEP = 18 + 2 * 2 + 1;

	/** True if the buttons sit left of the window: status effects are on the right. An open recipe book takes the left side. */
	static boolean buttonsLeft(AbstractContainerScreen<?> screen) {
		AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) screen;
		boolean book = acc.itemstudio$leftPos() > (screen.width - acc.itemstudio$imageWidth()) / 2 + 2;
		return !book && leftColumn(screen) >= FRAME;
	}

	/** Left edge of the column of buttons beside the window: from the hotbar row up library, trash can, controls. */
	static int buttonX(AbstractContainerScreen<?> screen) {
		AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) screen;
		if (buttonsLeft(screen)) return leftColumn(screen);
		int beside = acc.itemstudio$leftPos() + acc.itemstudio$imageWidth() + GAP;
		int x = beside;
		for (AbstractWidget other; (other = inColumn(screen, x)) != null; ) x = other.getRight() + GAP;
		return x + 18 + FRAME <= screen.width ? x : beside;
	}

	/** The free place next to the window, further left if another mod has its buttons there (Axiom in Creative). */
	private static int leftColumn(AbstractContainerScreen<?> screen) {
		int x = ((AbstractContainerScreenAccessor) screen).itemstudio$leftPos() - 18 - GAP;
		for (AbstractWidget other; (other = inColumn(screen, x)) != null; ) x = other.getX() - 18 - GAP;
		return x;
	}

	/** A button of the screen or another mod where the column of our three buttons would be, or null. */
	private static AbstractWidget inColumn(AbstractContainerScreen<?> screen, int x) {
		int bottom = hotbarY(screen) + 18 + FRAME, top = bottom - 2 * STEP - 18 - 2 * FRAME;
		for (var child : screen.children()) {
			// large widgets are areas, not buttons
			if (child instanceof AbstractWidget w && w.visible && w.getWidth() > 0 && w.getWidth() <= 100 && w.getX() < x + 18 + FRAME && w.getRight() > x - FRAME
				&& w.getY() < bottom && w.getBottom() > top) return w;
		}
		return null;
	}

	/** Top of the hotbar row's slot frames: where the lowest button sits. */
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

	// ---------------------------------------------------------------- delete key

	/** Delete held down: every slot the mouse passes over is deleted (see {@link #sweep}). */
	private static boolean sweeping;
	/** The slot Delete was last used on: not again before the mouse was elsewhere, even if the server puts the item back. */
	private static Slot swept;

	private static boolean keyPressed(Minecraft mc, AbstractContainerScreen<?> screen, KeyEvent event) {
		if (!ModConfig.get().enabled || mc.player == null) return false;
		if (deleteKey == null || !deleteKey.matches(event)) return false;
		// key repeat of a held key: the sweep already handles it, every frame instead of every repeat
		if (sweeping) return true;
		Slot slot = ((AbstractContainerScreenAccessor) screen).itemstudio$hoveredSlot();
		if (slot == null || !slot.hasItem()) return false;
		sweeping = true;
		swept = slot;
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
		if (slot != swept) swept = null;
		if (slot == null || swept != null || !slot.hasItem() || !screen.getMenu().getCarried().isEmpty()) return;
		swept = slot;
		delete(mc, screen, slot);
	}

	/**
	 * Deletes the stack in {@code slot} (it goes to the recently deleted items). False for a slot that holds nothing of
	 * yours (the creative item picker), so the key goes on to the screen.
	 */
	static boolean delete(Minecraft mc, AbstractContainerScreen<?> screen, Slot slot) {
		ItemStack stack = slot.getItem().copy();
		int idx = invIndex(slot);
		if (idx < 0 && screen instanceof CreativeModeInventoryScreen) return false;
		if (idx < 0 && PluginMenu.isOpen(mc) && mc.player.hasInfiniteMaterials()) {
			if (PluginMenu.setCount(mc, screen.getMenu(), slot, 0, () -> SlotBoard.forget(stack))) deleted(stack);
			return true;
		}
		if (!SyncHandler.canWriteInventory(mc)) {
			say(PluginMenu.isOpen(mc) ? PluginMenu.NEEDS_OP : "Deleting items needs Creative mode or OP.", true);
			return true;
		}
		if (idx < 0) {
			AbstractContainerMenu menu = screen.getMenu();
			if (mc.player.hasInfiniteMaterials()) {
				if (writeContainer(mc, menu, slot, ItemStack.EMPTY, () -> SlotBoard.forget(stack))) deleted(stack);
				return true;
			}
			// with OP: onto the cursor, which a command can empty
			if (!menu.getCarried().isEmpty()) {
				say("Put down the item on your cursor first.", true);
				return true;
			}
			if (!slot.mayPickup(mc.player) || !slot.mayPlace(stack)) {
				say("This slot can't be emptied.", true);
				return true;
			}
			click(mc, menu, slot, 0, ContainerInput.PICKUP);
			if (SyncHandler.deleteFromCursor(mc, false)) deleted(stack);
			return true;
		}
		if (put(mc, idx, ItemStack.EMPTY)) deleted(stack);
		return true;
	}

	private static void deleted(ItemStack stack) {
		SlotBoard.remember(stack);
		say("Deleted " + stack.getCount() + "× " + stack.getHoverName().getString() + " (trash can: get it back)", false);
	}

	// ---------------------------------------------------------------- container slots in Creative

	/**
	 * Writes a stack into a container slot. The Creative slot packet only reaches your own inventory, so a hotbar slot is
	 * borrowed for a moment: the stack goes in there, swaps places with the container slot (like a number key) and the
	 * hotbar slot gets its own stack back. Needs no free slot and leaves the cursor alone.
	 */
	private static boolean writeContainer(Minecraft mc, AbstractContainerMenu menu, Slot slot, ItemStack stack) {
		return writeContainer(mc, menu, slot, stack, null);
	}

	/** @param refused runs if the server turns out to refuse the change */
	private static boolean writeContainer(Minecraft mc, AbstractContainerMenu menu, Slot slot, ItemStack stack, Runnable refused) {
		if (PluginMenu.isOpen(mc)) {
			say("Items can't be put directly into the menu of a plugin.", true);
			return false;
		}
		if (PendingWrites.refuses(menu)) {
			say("The server doesn't allow changes here.", true);
			return false;
		}
		ItemStack in = slot.getItem();
		if (!in.isEmpty() && (!slot.mayPickup(mc.player) || !slot.mayPlace(in))
			|| !stack.isEmpty() && (!slot.mayPlace(stack) || stack.getCount() > slot.getMaxStackSize(stack))) {
			say("This slot can't be changed.", true);
			return false;
		}
		int idx = borrowedSlot(mc);
		// checked before anything is sent: a refused stack would swap the wrong one
		if (idx < 0 || !SyncHandler.creativeAccepts(mc, stack)) {
			say("The server would not accept this change.", true);
			return false;
		}
		ItemStack own = mc.player.getInventory().getItem(idx).copy();
		if (!put(mc, idx, stack)) return false;
		ItemStack was = in.copy();
		click(mc, menu, slot, idx, ContainerInput.SWAP);
		put(mc, idx, own);
		PendingWrites.borrowed(mc, idx, own);
		PendingWrites.container(mc, slot, was, stack, refused);
		return true;
	}

	/** The slot of this inventory index in the open window, or null. */
	static Slot menuSlot(AbstractContainerMenu menu, int idx) {
		return idx < 0 ? null : menu.slots.stream().filter(s -> invIndex(s) == idx).findFirst().orElse(null);
	}

	/** The hotbar slot to borrow: an empty one if there is one, then one that is not in the hand; -1 if none can be restored. */
	private static int borrowedSlot(Minecraft mc) {
		Inventory inv = mc.player.getInventory();
		int best = -1;
		for (int i = 0; i < 9; i++) {
			if (inv.getItem(i).isEmpty()) return i;
			if ((best < 0 || best == inv.getSelectedSlot()) && SyncHandler.creativeAccepts(mc, inv.getItem(i))) best = i;
		}
		return best;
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
		if (PluginMenu.isOpen(mc) && (!shift || invIndex(slot) < 0)) {
			PluginMenu.copy(mc, menu, slot, ctrl, !shift);
			return true;
		}
		if (!shift) {
			// Ctrl + middle: one item on the cursor, picked up from a borrowed slot (see writeContainer)
			int idx = borrowedSlot(mc);
			Slot borrowed = menuSlot(menu, idx);
			if (borrowed == null || PendingWrites.refuses(menu) || !SyncHandler.creativeAccepts(mc, clone)) {
				copyIntoInventory(mc, clone);
				return true;
			}
			ItemStack own = mc.player.getInventory().getItem(idx).copy();
			if (!put(mc, idx, clone)) return true;
			click(mc, menu, borrowed, 0, ContainerInput.PICKUP);
			put(mc, idx, own);
			PendingWrites.borrowed(mc, idx, own);
			return true;
		}
		boolean fromYours = invIndex(slot) >= 0;
		if (!fromYours || screen instanceof InventoryScreen) {
			// into your own inventory: the Creative slot packet alone, nothing moves it on afterwards
			copyIntoInventory(mc, clone);
			return true;
		}
		Slot target = freeContainerSlot(menu, clone);
		if (target == null) {
			say("The container has no free slot.", true);
			return true;
		}
		clone.setCount(Math.min(clone.getCount(), target.getMaxStackSize(clone)));
		if (writeContainer(mc, menu, target, clone)) {
			say("Copied " + clone.getCount() + "× " + clone.getHoverName().getString() + " into the container", false);
		}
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

	/** A line of help for a key that can be changed in the controls, or nothing if it is unbound. */
	/** The keys that delete the stack under the mouse: the game's drop key, Delete and the key set for it. */
	public static boolean isDelete(KeyEvent event) {
		return Minecraft.getInstance().options.keyDrop.matches(event) || event.key() == InputConstants.KEY_DELETE
			|| deleteKey != null && deleteKey.matches(event);
	}

	/** Those keys for a help tooltip, as they are named on this keyboard. */
	public static String deleteKeys() {
		KeyMapping drop = Minecraft.getInstance().options.keyDrop;
		return drop.isUnbound() ? "Delete" : HelpText.key(drop) + " / Delete";
	}

	static String keyLine(KeyMapping key, String what) {
		return key == null || key.isUnbound() ? "" : HelpText.key(key) + ": " + what + "\n";
	}

	// ---------------------------------------------------------------- Ctrl + wheel: count

	private static final de.cubenation.itemstudio.ui.CountWheel WHEEL = new de.cubenation.itemstudio.ui.CountWheel();

	/**
	 * Ctrl + wheel over a stack of your inventory or the open container changes its count, up to the stack size, as in the
	 * Item Studio screens. Only in creative (the game takes counts from the client only there) and never without Ctrl, so the
	 * plain wheel stays free for the screen and other mods. Called from MouseHandlerMixin, before other mods see the
	 * wheel.
	 */
	public static boolean countWheel(Minecraft mc, net.minecraft.client.gui.screens.Screen current, double scrollY) {
		boolean counted = changeCount(mc, current, scrollY);
		// a wheel that still turns when Ctrl is let go (or the mouse leaves the slot) belongs to the count: other mods
		// would move items with the rest of it
		if (!counted && !(current instanceof AbstractContainerScreen<?> && System.currentTimeMillis() - lastCounted < WHEEL_TAIL)) {
			// whoever takes the wheel now starts from the new count
			sendWheel(mc);
			return false;
		}
		lastCounted = System.currentTimeMillis();
		return true;
	}

	/** The wheel has to rest this long after changing a count before it does anything else. */
	private static final long WHEEL_TAIL = 250;
	private static long lastCounted;

	private static boolean changeCount(Minecraft mc, net.minecraft.client.gui.screens.Screen current, double scrollY) {
		// over the library popup it belongs to the library, before other mods use it for the slot below
		if (mc.hasControlDown() && ModConfig.get().enabled && menu == null && popup != null && popup.screen() == current && popup.inPopup(mouseX, mouseY)) {
			return popup.mouseScrolled(mc, mouseX, mouseY, scrollY);
		}
		if (!(current instanceof AbstractContainerScreen<?> screen) || !ModConfig.get().enabled || !ModConfig.get().inventoryCountWheel) return false;
		if (!mc.hasControlDown() || mc.player == null || !mc.player.hasInfiniteMaterials()) return false;
		Slot slot = ((AbstractContainerScreenAccessor) screen).itemstudio$hoveredSlot();
		if (slot == null || popup != null && popup.screen() == screen && popup.covers(mc, mouseX, mouseY)) return false;
		int idx = invIndex(slot);
		ItemStack in = slot.getItem();
		if (in.isEmpty()) return false;
		if (idx < 0 && (screen instanceof CreativeModeInventoryScreen || !ModConfig.get().containerCountWheel)) return false;
		int limit = de.cubenation.itemstudio.ui.CountWheel.limit(in, idx < 0 ? slot.getMaxStackSize(in) : 99);
		int next = Math.min(limit, WHEEL.step(in.getCount(), limit, true, scrollY));
		if (next == in.getCount()) return true;
		// a slot of yours is the same one in every window
		wheelTo(mc, screen, idx < 0 ? slot : mc.player.inventoryMenu.getSlot(SyncHandler.SlotTarget.forInventoryIndex(idx).inventoryMenuSlot()), in, next);
		return true;
	}

	/** Pause after the last wheel step before the new count is sent. */
	private static final long WHEEL_PAUSE = 150;

	/** A slot whose count was just scrolled: already shown, but not sent yet. */
	private static final class Wheeled {
		final AbstractContainerScreen<?> screen;
		final Slot slot;
		/** What the server has. */
		ItemStack before;
		long last;

		Wheeled(AbstractContainerScreen<?> screen, Slot slot, ItemStack before) {
			this.screen = screen;
			this.slot = slot;
			this.before = before;
		}
	}

	private static Wheeled wheeled;

	/**
	 * Shows the new count right away and sends only the last one: every write into a container is three packets, and the
	 * server's answers to the steps in between would set the count back while you scroll.
	 */
	private static void wheelTo(Minecraft mc, AbstractContainerScreen<?> screen, Slot slot, ItemStack in, int count) {
		if (wheeled != null && (wheeled.screen != screen || wheeled.slot != slot || !ItemStack.isSameItemSameComponents(wheeled.before, in))) sendWheel(mc);
		if (wheeled == null) wheeled = new Wheeled(screen, slot, in.copy());
		wheeled.last = System.currentTimeMillis();
		slot.set(in.copyWithCount(count));
	}

	/** The slot whose new count is shown but not sent yet, or null. */
	static Slot scrolledSlot() {
		return wheeled == null ? null : wheeled.slot;
	}

	/** The server sent the slot in the middle of it: the count you scrolled to stays, unless there is another item now. */
	static void keepScrolled(ItemStack shown, ItemStack sent) {
		if (!ItemStack.isSameItemSameComponents(shown, sent)) return;
		wheeled.before = sent.copy();
		wheeled.slot.set(shown);
	}

	private static void sendWheel(Minecraft mc) {
		Wheeled w = wheeled;
		wheeled = null;
		if (w == null || mc.player == null) return;
		int idx = invIndex(w.slot);
		if (idx < 0 && mc.player.containerMenu != w.screen.getMenu()) return;
		ItemStack now = w.slot.getItem();
		// something else (a hopper, another player) changed the slot meanwhile: leave it
		if (!ItemStack.isSameItemSameComponents(now, w.before) || now.getCount() == w.before.getCount()) return;
		// back to what the server has: the write starts from there
		w.slot.set(w.before);
		if (!mc.player.hasInfiniteMaterials()) return;
		if (PluginMenu.isOpen(mc)) {
			AbstractContainerMenu open = mc.player.containerMenu;
			PluginMenu.setCount(mc, open, idx < 0 ? w.slot : menuSlot(open, idx), now.getCount(), null);
		} else if (idx < 0) writeContainer(mc, w.screen.getMenu(), w.slot, now.copy());
		else if (put(mc, idx, now)) PendingWrites.own(mc, idx, w.before, now);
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

	private static int freeIndex(Inventory inv) {
		for (int i = 9; i < 36; i++) {
			if (inv.getItem(i).isEmpty()) return i;
		}
		for (int i = 0; i < 9; i++) {
			if (inv.getItem(i).isEmpty()) return i;
		}
		return -1;
	}

	static void click(Minecraft mc, AbstractContainerMenu menu, Slot slot, int button, ContainerInput input) {
		if (mc.gameMode != null && mc.player != null) mc.gameMode.handleContainerInput(menu.containerId, slot.index, button, input, mc.player);
	}

	static boolean put(Minecraft mc, int invIdx, ItemStack stack) {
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
		tooltipParts(g, font, parts, mx, my);
	}

	/** Help in the format of {@link HelpText}. */
	public static void help(GuiGraphicsExtractor g, Font font, String text, int width, int mx, int my) {
		tooltipParts(g, font, HelpText.parts(font, text, width), mx, my);
	}

	/**
	 * Tooltip of a button beside the window: opens away from the window, so that stays visible, or over it if there is no
	 * room.
	 */
	static void buttonHelp(GuiGraphicsExtractor g, Font font, AbstractContainerScreen<?> screen, String text, int width, int mx, int my) {
		int x = buttonX(screen);
		boolean left = buttonsLeft(screen);
		g.nextStratum();
		g.tooltip(font, HelpText.parts(font, text, width), mx, my, (sw, sh, tx, ty, tw, th) -> {
			// 4 px frame around the text
			int outside = left ? x - GAP - 4 - tw : x + 18 + GAP + 4;
			boolean fits = left ? outside >= 4 : outside + tw + 4 <= sw;
			int px = fits ? outside : left ? x + 18 + GAP + 4 : x - GAP - 4 - tw;
			return new org.joml.Vector2i(Math.max(4, Math.min(px, sw - tw - 4)), Math.max(4, Math.min(ty - 12, sh - th - 4)));
		}, null, false);
	}

	public static void tooltipParts(GuiGraphicsExtractor g, Font font, List<net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent> parts, int mx, int my) {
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

	private static final net.minecraft.resources.Identifier CONTROLS = net.minecraft.resources.Identifier.fromNamespaceAndPath("itemstudio", "controls");

	/** The 16 px mouse icon of the controls button, in inventories and in the mod's own screens. */
	public static void controlsIcon(GuiGraphicsExtractor g, int x, int y) {
		g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, CONTROLS, x, y, 16, 16);
	}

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
	 * and put down into a slot of yours or (in Creative) of the container.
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

		/** Puts it down into a slot; anywhere else lets it go. Always uses the click. */
		boolean click(Minecraft mc, MouseButtonEvent event, boolean overUi) {
			Slot slot = ((AbstractContainerScreenAccessor) screen).itemstudio$hoveredSlot();
			int idx = slot == null || overUi ? -1 : invIndex(slot);
			boolean container = slot != null && !overUi && idx < 0 && !(screen instanceof CreativeModeInventoryScreen);
			if (container && !SyncHandler.creativeWrites(mc)) {
				say(PluginMenu.isOpen(mc) ? "Items can't be put directly into the menu of a plugin: put it into your inventory first." : "Put it into your inventory first: containers can only be filled directly in Creative mode.", true);
				return true;
			}
			if (!container && (idx < 0 || idx > 40)) {
				drop();
				return true;
			}
			ItemStack in = slot.getItem();
			int max = container ? slot.getMaxStackSize(stack) : 99;
			int n = event.button() == InputConstants.MOUSE_BUTTON_RIGHT ? 1 : Math.min(max, stack.getCount());
			if (in.isEmpty()) {
				if (write(mc, slot, stack.copyWithCount(n))) stack.shrink(n);
			} else if (ItemStack.isSameItemSameComponents(in, stack)) {
				int room = Math.max(0, Math.min(max, in.getMaxStackSize()) - in.getCount());
				n = Math.min(n, room);
				if (n > 0 && write(mc, slot, in.copyWithCount(in.getCount() + n))) stack.shrink(n);
			} else {
				say("That slot is taken: put it into an empty one.", true);
			}
			return true;
		}

		private boolean write(Minecraft mc, Slot slot, ItemStack to) {
			int idx = invIndex(slot);
			return idx >= 0 ? put(mc, idx, to) : writeContainer(mc, screen.getMenu(), slot, to);
		}

		/** Lets {@code n} items of it go without putting them anywhere. */
		void shrink(int n) {
			stack.shrink(n);
			if (stack.isEmpty()) stack = ItemStack.EMPTY;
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
			cursorStack(g, mc.font, stack, mx, my);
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
		private final LibraryPopup library;

		Trash(AbstractContainerScreen<?> screen, Held held, LibraryPopup library) {
			this.held = held;
			this.library = library;
			this.screen = screen;
			this.acc = (AbstractContainerScreenAccessor) screen;
		}

		private boolean shown(Minecraft mc) {
			return ModConfig.get().containerTrash != 2 && buttonsAllowed(mc);
		}

		private int x() {
			return buttonX(screen);
		}

		/** Above the library button, if that is shown. */
		private int y() {
			return hotbarY(screen) - (library.shown(Minecraft.getInstance()) ? STEP : 0);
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
		 * The popup opens beside the trash can, outside the window, as wide as fits there (at least 5 columns, about 27
		 * slots); on the other side of the window if there is no room, over the window only
		 * if neither side has room.
		 */
		private void layout() {
			int minW = 5 * CELL + 10;
			boolean onLeft = buttonsLeft(screen);
			int windowLeft = acc.itemstudio$leftPos();
			int windowRight = windowLeft + acc.itemstudio$imageWidth();
			int left = (onLeft ? x() : windowLeft) - GAP - 2;
			int right = screen.width - (onLeft ? windowRight : x() + CELL) - GAP - 2;
			boolean leftFits = left >= minW;
			boolean rightFits = right >= minW;
			boolean toLeft = leftFits && (onLeft || !rightFits);
			boolean beside = leftFits || rightFits;
			cols = beside ? Math.min(9, ((toLeft ? left : right) - 10) / CELL) : 9;
			int w = cols * CELL + 10;
			if (toLeft) px = left + 2 - w;
			else if (rightFits) px = screen.width - right - 2;
			else px = Math.max(2, Math.min(screen.width - w - 2, onLeft ? windowLeft : x() - GAP - w));
			rows = Math.max(1, Math.min((27 + cols - 1) / cols, (screen.height - 4 - 30) / CELL));
			// beside: bottom in line with the hotbar row; over the window: above that row
			int want = beside ? hotbarY(screen) + CELL + FRAME - popH() : hotbarY(screen) - GAP - popH();
			py = Math.max(2, Math.min(screen.height - popH() - 2, want));
		}

		private int popW() {
			return cols * CELL + 10;
		}

		private int popH() {
			return 16 + rows * CELL + 14;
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

		/** Place in {@link SlotBoard#DESTROYED} under the mouse, also past its end, or -1. */
		private int cellAt(double mx, double my) {
			int cx = (int) Math.floor((mx - popX() - 5) / CELL);
			int cy = (int) Math.floor((my - popY() - 15) / CELL);
			if (cx < 0 || cx >= cols || cy < 0 || cy >= rows) return -1;
			return (scroll + cy) * cols + cx;
		}

		boolean mouseClicked(Minecraft mc, MouseButtonEvent event) {
			if (!shown(mc)) return false;
			layout();
			double mx = event.x();
			double my = event.y();
			boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
			if (inPopup(mx, my)) {
				if (putIn(mc, event)) return true;
				int i = cellAt(mx, my);
				if (i < 0 || i >= SlotBoard.DESTROYED.size()) return true;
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
			ItemStack gone = carried.copyWithCount(right ? 1 : carried.getCount());
			if (takeOff(mc, right)) SlotBoard.remember(gone);
			return true;
		}

		/** Deletes the cursor stack, or one item of it. */
		private boolean takeOff(Minecraft mc, boolean one) {
			AbstractContainerMenu menu = screen.getMenu();
			ItemStack carried = menu.getCarried();
			if (screen instanceof CreativeModeInventoryScreen) {
				carried.shrink(one ? 1 : carried.getCount());
				menu.setCarried(carried.isEmpty() ? ItemStack.EMPTY : carried);
				return true;
			}
			if (PluginMenu.isOpen(mc) && mc.player.hasInfiniteMaterials()) return PluginMenu.park(mc, menu, one);
			if (!mc.player.hasInfiniteMaterials()) return SyncHandler.deleteFromCursor(mc, one && carried.getCount() > 1);
			int idx = borrowedSlot(mc);
			Slot borrowed = menuSlot(menu, idx);
			if (borrowed == null) {
				say("The server would not accept this change.", true);
				return false;
			}
			// put down into a borrowed slot (see writeContainer), which then gets its own stack back
			ItemStack own = mc.player.getInventory().getItem(idx).copy();
			if (!put(mc, idx, ItemStack.EMPTY)) return false;
			click(mc, menu, borrowed, one ? 1 : 0, ContainerInput.PICKUP);
			put(mc, idx, own);
			PendingWrites.borrowed(mc, idx, own);
			return true;
		}

		/** A click on the list with a stack on the cursor: put it in, fill up or swap. False if there is none or it's elsewhere. */
		boolean putIn(Minecraft mc, MouseButtonEvent event) {
			if (!shown(mc)) return false;
			layout();
			if (!inPopup(event.x(), event.y())) return false;
			ItemStack carried = held.isEmpty() ? screen.getMenu().getCarried() : held.stack();
			if (carried.isEmpty()) return false;
			int i = cellAt(event.x(), event.y());
			if (i < 0) return true;
			boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
			if (!held.isEmpty()) {
				SlotBoard.PutDeleted put = SlotBoard.putDeleted(i, carried, right);
				held.shrink(put.moved());
				if (!put.out().isEmpty()) held.take(put.out(), true);
				return true;
			}
			ItemStack in = i < SlotBoard.DESTROYED.size() ? SlotBoard.DESTROYED.get(i) : ItemStack.EMPTY;
			boolean same = !in.isEmpty() && ItemStack.isSameItemSameComponents(in, carried);
			if (same && in.getCount() >= in.getMaxStackSize()) return true;
			ItemStack stack = carried.copy();
			// off the real cursor first: only what is gone there may show up here
			boolean one = right && (in.isEmpty() || same);
			if (!takeOff(mc, one)) return true;
			SlotBoard.PutDeleted put = SlotBoard.putDeleted(i, stack, one);
			ItemStack rest = !put.out().isEmpty() ? put.out() : one ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - put.moved());
			if (rest.isEmpty()) return true;
			if (screen instanceof CreativeModeInventoryScreen) screen.getMenu().setCarried(rest);
			else held.take(rest, true);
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
			if (onTrash(mx, my) && !open && !armed && menu == null) {
				buttonHelp(g, font, screen, "## Trash can\n"
					+ "Click: Show deleted items\n"
					+ "Drop: Place to delete\n"
					+ keyLine(deleteKey, "Delete the item under the mouse")
					+ "Right-click: More options", 240, mx, my);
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
			SlotBoard.deletedNote(g, font, px + 5, py + 15 + rows * CELL + 4, popW() - 8);
			if (hovered >= 0 && hovered < SlotBoard.DESTROYED.size() && screen.getMenu().getCarried().isEmpty() && held.isEmpty()) {
				List<FormattedCharSequence> lines = new ArrayList<>();
				for (Component c : net.minecraft.client.gui.screens.Screen.getTooltipFromItem(mc, SlotBoard.DESTROYED.get(hovered))) {
					lines.add(c.getVisualOrderText());
				}
				tooltip(g, font, lines, mx, my);
			}
		}
	}
}
