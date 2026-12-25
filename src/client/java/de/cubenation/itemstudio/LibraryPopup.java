package de.cubenation.itemstudio;

import com.mojang.blaze3d.platform.InputConstants;
import de.cubenation.itemstudio.library.Library;
import de.cubenation.itemstudio.library.LibraryPanel;
import de.cubenation.itemstudio.library.LibraryScreen;
import de.cubenation.itemstudio.mixin.AbstractContainerScreenAccessor;
import de.cubenation.itemstudio.ui.HelpText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * The item library in an inventory screen (Creative or OP, like the trash can): a bookshelf button left of the window,
 * mirroring the can on the right, and a popup with the {@link LibraryPanel}.
 */
final class LibraryPopup implements LibraryPanel.Host {
	private static final int CELL = 18;
	private static final int PAD = 5;
	private static final int WIDTH = LibraryPanel.WIDTH + PAD * 2;
	/** Bar and nine rows: all vanilla hotbars. */
	private static final int HEIGHT = 15 + 3 + 9 * CELL + PAD * 2;

	/** Left open beside the last inventory: the next one opens with it. */
	private static boolean stayOpen;

	private final AbstractContainerScreen<?> screen;
	private final AbstractContainerScreenAccessor acc;
	private final ContainerTools.Held held;
	private final LibraryPanel panel = new LibraryPanel(this);
	boolean open;
	/** With a copy on the cursor, a popup over the window makes way once the mouse leaves it. */
	private boolean closeOnLeave;
	private int px, py, height;

	LibraryPopup(AbstractContainerScreen<?> screen, ContainerTools.Held held) {
		this.screen = screen;
		this.acc = (AbstractContainerScreenAccessor) screen;
		this.held = held;
		layout();
		open = stayOpen && !coversWindow() || LibraryPanel.waiting();
	}

	private boolean shown(Minecraft mc) {
		ModConfig cfg = ModConfig.get();
		return cfg.enabled && cfg.libraryButton && mc.player != null && SyncHandler.canWriteInventory(mc);
	}

	// ---------------------------------------------------------------- places

	/** An open recipe book takes the left side. */
	private boolean leftTaken() {
		return acc.itemstudio$leftPos() > (screen.width - acc.itemstudio$imageWidth()) / 2 + 2;
	}

	private int buttonX() {
		int x = acc.itemstudio$leftPos() - CELL - ContainerTools.GAP;
		return leftTaken() || x < ContainerTools.FRAME ? acc.itemstudio$leftPos() + acc.itemstudio$imageWidth() + ContainerTools.GAP : x;
	}

	private int buttonY() {
		int y = ContainerTools.hotbarY(screen);
		// on the same side as the trash can: above it
		return buttonX() > acc.itemstudio$leftPos() ? y - CELL - 2 * ContainerTools.FRAME - 1 : y;
	}

	private boolean onButton(double mx, double my) {
		return ContainerTools.onButton(mx, my, buttonX(), buttonY());
	}

	/** Left of the window if there is room, else over it, above the hotbar row so that stays free. */
	private void layout() {
		int room = buttonX() - ContainerTools.GAP;
		height = Math.min(HEIGHT + (hasContainer() ? LibraryPanel.FOOT : 0), screen.height - 4);
		if (buttonX() < acc.itemstudio$leftPos() && room >= WIDTH + 2) {
			px = room - WIDTH;
			py = buttonY() + CELL + ContainerTools.FRAME - height;
		} else {
			px = Math.max(2, Math.min(screen.width - WIDTH - 2, buttonX()));
			height = Math.min(height, Math.max(80, buttonY() - ContainerTools.GAP - 2));
			py = buttonY() - ContainerTools.GAP - height;
		}
		py = Math.max(2, Math.min(screen.height - height - 2, py));
		panel.place(px + PAD, py + PAD, WIDTH - PAD * 2, height - PAD * 2);
	}

	int top() {
		return py;
	}

	private boolean coversWindow() {
		return px + WIDTH > acc.itemstudio$leftPos() && px < acc.itemstudio$leftPos() + acc.itemstudio$imageWidth();
	}

	private boolean inPopup(double mx, double my) {
		return open && (mx >= px && mx < px + WIDTH && my >= py && my < py + height || panel.covers(mx, my));
	}

	/** True if the mouse is on the button or the popup. */
	boolean covers(Minecraft mc, double mx, double my) {
		if (!shown(mc)) return false;
		layout();
		return onButton(mx, my) || inPopup(mx, my);
	}

	// ---------------------------------------------------------------- host

	@Override
	public Screen screen() {
		return screen;
	}

	@Override
	public ItemStack carried() {
		return held.isEmpty() ? screen.getMenu().getCarried() : held.stack();
	}

	@Override
	public void carry(ItemStack copy) {
		if (screen instanceof CreativeModeInventoryScreen) {
			// the creative screen keeps its cursor on the client: a real cursor stack
			screen.getMenu().setCarried(copy);
		} else if (copy.isEmpty()) {
			held.drop();
		} else {
			held.take(copy, false);
		}
		closeOnLeave = !copy.isEmpty() && coversWindow();
	}

	@Override
	public void quick(ItemStack copy) {
		ContainerTools.copyIntoInventory(Minecraft.getInstance(), copy);
	}

	@Override
	public void say(String message, boolean error) {
		ContainerTools.say(message, error);
	}

	@Override
	public boolean hasContainer() {
		if (screen instanceof CreativeModeInventoryScreen || screen instanceof InventoryScreen) return false;
		for (Slot s : screen.getMenu().slots) if (ContainerTools.invIndex(s) < 0) return true;
		return false;
	}

	@Override
	public List<ItemStack> container() {
		if (!hasContainer()) return null;
		List<ItemStack> out = new ArrayList<>();
		for (Slot s : screen.getMenu().slots) {
			if (ContainerTools.invIndex(s) < 0) out.add(s.getItem().copy());
		}
		return out.isEmpty() ? null : out;
	}

	@Override
	public Runnable expand() {
		return () -> LibraryScreen.open(screen);
	}

	// ---------------------------------------------------------------- input

	void setOpen(boolean open) {
		this.open = open;
		stayOpen = open;
		if (!open) panel.unfocus();
	}

	void toggle(Minecraft mc) {
		if (shown(mc)) setOpen(!open);
	}

	/** Saves a copy: in the open folder if the popup shows one, else in the unsorted ones. */
	void save(ItemStack stack) {
		Library.Saved saved = Library.add(open ? LibraryPanel.looseFolder() : Library.unsorted(), stack);
		ContainerTools.say(saved.message(), saved.error());
	}

	boolean mouseClicked(Minecraft mc, MouseButtonEvent event) {
		if (!shown(mc)) return false;
		layout();
		if (onButton(event.x(), event.y()) && !(open && panel.covers(event.x(), event.y()))) {
			if (carried().isEmpty()) setOpen(!open);
			else if (panel.isCopy(carried())) carry(ItemStack.EMPTY);
			else if (!held.isEmpty()) held.drop();
			else save(carried());
			return true;
		}
		if (!open) return false;
		return panel.mouseClicked(event) || inPopup(event.x(), event.y());
	}

	boolean mouseReleased(MouseButtonEvent event) {
		return open && panel.mouseReleased(event);
	}

	boolean mouseScrolled(Minecraft mc, double mx, double my, double amount) {
		if (!shown(mc) || !open) return false;
		layout();
		return panel.mouseScrolled(mx, my, amount) || inPopup(mx, my);
	}

	boolean keyPressed(Minecraft mc, KeyEvent event) {
		if (!shown(mc) || !open) return false;
		if (panel.keyPressed(event)) return true;
		// over the window, Escape closes the popup first
		if (event.key() == InputConstants.KEY_ESCAPE && coversWindow()) {
			setOpen(false);
			return true;
		}
		return false;
	}

	boolean charTyped(CharacterEvent event) {
		return open && panel.charTyped(event);
	}

	// ---------------------------------------------------------------- drawing

	void renderButton(Minecraft mc, GuiGraphicsExtractor g, int mx, int my) {
		if (!shown(mc)) return;
		int x = buttonX();
		int y = buttonY();
		boolean hover = onButton(mx, my);
		boolean armed = !carried().isEmpty();
		ContainerTools.button(g, x, y, hover, open, armed ? hover ? 0xFF4ADE80 : 0xFFA0D8A8 : 0);
		g.item(new ItemStack(Items.BOOKSHELF), x + 1, y + 1);
	}

	void render(Minecraft mc, GuiGraphicsExtractor g, int mx, int my) {
		if (!shown(mc)) return;
		layout();
		if (closeOnLeave && (carried().isEmpty() || !inPopup(mx, my))) {
			if (!carried().isEmpty()) open = false;
			closeOnLeave = false;
		}
		if (open) {
			g.nextStratum();
			g.fill(px, py, px + WIDTH, py + height, 0xFF0369A1);
			g.fill(px + 1, py + 1, px + WIDTH - 1, py + height - 1, 0xF50F172A);
			panel.render(g, mx, my);
			ItemStack carried = screen.getMenu().getCarried();
			if (!carried.isEmpty() && inPopup(mx, my)) {
				// the cursor stack stays on top of the popup
				g.nextStratum();
				g.item(carried, mx - 8, my - 8);
				g.itemDecorations(mc.font, carried, mx - 8, my - 8);
			}
		} else if (onButton(mx, my) && carried().isEmpty()) {
			ContainerTools.tooltip(g, mc.font, HelpText.lines(mc.font, "## Item library\n"
				+ "Click: your folders of saved items, hotbars and kits\n"
				+ "Drop an item on it: save a copy to Unsorted"
				+ (ContainerTools.saveKeyName() == null ? "" : "\n" + ContainerTools.saveKeyName() + ": save a copy of the item under the mouse"), 260), mx, my);
		}
	}
}
