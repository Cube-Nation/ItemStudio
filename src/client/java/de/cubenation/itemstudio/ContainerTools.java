package de.cubenation.itemstudio;

import com.mojang.blaze3d.platform.InputConstants;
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
 * </ul>
 * A container slot (chest, …) is emptied by moving its stack into a free slot of your inventory and clearing that one,
 * since only your own inventory can be written directly (Creative slot packet or /item replace).
 */
public final class ContainerTools {
	public static KeyMapping deleteKey;

	private static String message;
	private static boolean messageError;
	private static long messageUntil;

	private ContainerTools() {
	}

	public static void register(KeyMapping.Category category) {
		// no lang key: the name is shown as written
		deleteKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("Delete item in inventories", InputConstants.KEY_DELETE, category));
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!(screen instanceof AbstractContainerScreen<?> acs)) return;
			Trash trash = new Trash(acs);
			ScreenKeyboardEvents.allowKeyPress(screen).register((s, e) -> !keyPressed(mc, acs, e));
			ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> !(trash.mouseClicked(mc, e) || middleClick(mc, acs, e)));
			ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, hx, vy) -> !trash.mouseScrolled(mx, my, vy));
			// the can goes under the slots and the cursor item, its popup and tooltip over everything
			ScreenEvents.afterBackground(screen).register((s, g, mx, my, delta) -> trash.renderCan(mc, g, mx, my));
			ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> {
				sweep(mc, acs);
				trash.render(mc, g, mx, my);
			});
		});
	}

	// ---------------------------------------------------------------- delete key

	/** Delete held down: every slot the mouse passes over is deleted (see {@link #sweep}). */
	private static boolean sweeping;

	private static boolean keyPressed(Minecraft mc, AbstractContainerScreen<?> screen, KeyEvent event) {
		if (!ModConfig.get().enabled || deleteKey == null || !deleteKey.matches(event) || mc.player == null) return false;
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
		if (!ModConfig.get().enabled || event.button() != InputConstants.MOUSE_BUTTON_MIDDLE || mc.player == null) return false;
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
		boolean fromYours = invIndex(slot) >= 0;
		if (!fromYours || screen instanceof InventoryScreen || !shift) {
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

	private static void copyIntoInventory(Minecraft mc, ItemStack clone) {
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

	// ---------------------------------------------------------------- helpers

	private static Slot real(Slot slot) {
		return slot instanceof SlotWrapperAccessor wrapper ? wrapper.itemstudio$getTarget() : slot;
	}

	/** Player inventory index of a slot (0-40), -1 for a container slot. */
	private static int invIndex(Slot slot) {
		Slot r = real(slot);
		return r.container instanceof Inventory ? r.getContainerSlot() : -1;
	}

	/** A free slot of your inventory in this menu, main inventory first. */
	private static Slot freeSlot(AbstractContainerMenu menu) {
		Slot hotbar = null;
		for (Slot s : menu.slots) {
			int idx = invIndex(s);
			if (idx < 0 || idx > 35 || s.hasItem()) continue;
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
	private static void tooltip(GuiGraphicsExtractor g, Font font, List<FormattedCharSequence> lines, int mx, int my) {
		List<net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent> parts = new ArrayList<>();
		for (FormattedCharSequence line : lines) parts.add(net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent.create(line));
		g.nextStratum();
		g.tooltip(font, parts, mx, my, net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner.INSTANCE, null, false);
	}

	private static void say(String text, boolean error) {
		message = text;
		messageError = error;
		messageUntil = System.currentTimeMillis() + 3000;
	}

	// ---------------------------------------------------------------- trash can

	/** The trash can next to one inventory screen and its "recently deleted" popup. */
	private static final class Trash {
		private static final int CELL = 18;

		private final AbstractContainerScreen<?> screen;
		private final AbstractContainerScreenAccessor acc;
		private boolean open;
		private int scroll;

		Trash(AbstractContainerScreen<?> screen) {
			this.screen = screen;
			this.acc = (AbstractContainerScreenAccessor) screen;
		}

		private boolean shown(Minecraft mc) {
			ModConfig cfg = ModConfig.get();
			return cfg.enabled && cfg.containerTrash != 2 && mc.player != null && SyncHandler.canWriteInventory(mc);
		}

		/** Right of the screen's background, at the height of the hotbar; left of it if there is no room. */
		private int x() {
			int x = acc.itemstudio$leftPos() + acc.itemstudio$imageWidth() + 4;
			return x + CELL > screen.width ? acc.itemstudio$leftPos() - CELL - 4 : x;
		}

		/** In line with the hotbar row (its slot frame starts 1 px above the item). */
		private int y() {
			for (Slot s : screen.getMenu().slots) {
				if (invIndex(s) == 0) return acc.itemstudio$topPos() + s.y - 1;
			}
			return acc.itemstudio$topPos() + acc.itemstudio$imageHeight() - CELL - 4;
		}

		private boolean onTrash(double mx, double my) {
			return mx >= x() && mx < x() + CELL && my >= y() && my < y() + CELL;
		}

		/** Popup grid and place, see {@link #layout()}. */
		private int cols = 9, rows = 3, px, py;

		/**
		 * The popup opens beside the trash can, outside the screen, as wide as fits there (at least 5 columns, about 27
		 * slots); left of the screen if the right is too narrow, over the screen only if neither side has room.
		 */
		private void layout() {
			int minW = 5 * CELL + 10;
			int right = screen.width - (x() + CELL + 4) - 2;
			int left = Math.min(x(), acc.itemstudio$leftPos()) - 4 - 2;
			if (right >= minW) {
				cols = Math.min(9, (right - 10) / CELL);
				px = x() + CELL + 4;
			} else if (left >= minW) {
				cols = Math.min(9, (left - 10) / CELL);
				px = Math.min(x(), acc.itemstudio$leftPos()) - 4 - (cols * CELL + 10);
			} else {
				cols = 9;
				px = Math.max(2, Math.min(screen.width - (cols * CELL + 10) - 2, x() + CELL - (cols * CELL + 10)));
			}
			rows = Math.max(1, Math.min((27 + cols - 1) / cols, (screen.height - 4 - 21) / CELL));
			boolean beside = right >= minW || left >= minW;
			// beside: bottom in line with the trash can; over the screen: above the can
			int want = beside ? y() + CELL - popH() : y() - 4 - popH();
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
				if (i >= 0) {
					// back into your inventory
					int idx = freeIndex(mc.player.getInventory());
					if (idx < 0) {
						say("Your inventory is full.", true);
					} else if (put(mc, idx, SlotBoard.DESTROYED.get(i).copy())) {
						ItemStack back = SlotBoard.DESTROYED.remove(i);
						say("Back in your inventory: " + back.getCount() + "× " + back.getHoverName().getString(), false);
					}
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
			if (message != null && System.currentTimeMillis() < messageUntil) {
				g.nextStratum();
				int ty = Math.max(2, acc.itemstudio$topPos() - 12);
				int tw = font.width(message);
				int cx = acc.itemstudio$leftPos() + acc.itemstudio$imageWidth() / 2;
				g.fill(cx - tw / 2 - 3, ty - 2, cx + tw / 2 + 3, ty + 10, 0xE00F172A);
				g.centeredText(font, message, cx, ty, messageError ? 0xFFFCA5A5 : 0xFF86EFAC);
			}
			if (!shown(mc)) return;
			boolean armed = !screen.getMenu().getCarried().isEmpty();
			renderPopup(mc, g, font, mx, my);
			if (onTrash(mx, my) && !armed) {
				List<FormattedCharSequence> lines = new ArrayList<>();
				for (String part : ("Trash can\nPut an item on it: delete it (right-click: one)\n"
					+ "Click with an empty cursor: " + (open ? "close" : "open") + " the recently deleted items\n"
					+ "Delete key over a slot: delete that stack (rebindable)").split("\n")) {
					lines.addAll(font.split(Component.literal(part), 220));
				}
				tooltip(g, font, lines, mx, my);
			}
		}

		void renderCan(Minecraft mc, GuiGraphicsExtractor g, int mx, int my) {
			if (!shown(mc)) return;
			boolean armed = !screen.getMenu().getCarried().isEmpty();
			boolean hover = onTrash(mx, my);
			int x = x();
			int y = y();
			int bg = hover && armed ? 0xFF991B1B : hover ? 0xFF334155 : 0xFF1E293B;
			boolean framed = ModConfig.get().containerTrash == 0;
			if (framed || hover) {
				g.fill(x, y, x + CELL, y + CELL, armed ? 0xFF7F1D1D : 0xFF0B1220);
				g.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, bg);
			}
			int c = armed ? 0xFFFCA5A5 : framed ? 0xFF94A3B8 : 0xFFCBD5E1;
			int ix = x + 4;
			int iy = y + 3;
			g.fill(ix + 3, iy, ix + 7, iy + 1, c);
			g.fill(ix, iy + 1, ix + 10, iy + 3, c);
			g.fill(ix + 1, iy + 4, ix + 9, iy + 12, c);
			int gap = framed || hover ? bg : 0x00000000;
			if (gap != 0) {
				g.fill(ix + 3, iy + 5, ix + 4, iy + 11, gap);
				g.fill(ix + 6, iy + 5, ix + 7, iy + 11, gap);
			}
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
			if (total > rows) ScrollPane.drawBar(g, px + popW() - 4, py + 15, py + 15 + rows * CELL, (double) scroll, total - rows);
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
