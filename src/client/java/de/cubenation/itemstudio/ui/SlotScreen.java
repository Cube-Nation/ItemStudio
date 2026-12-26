package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.library.LibraryPanel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

/**
 * Base of every screen that edits item stacks in slots (container, bundle, equipment, a single item): the edited
 * slots top left, the {@link ItemPalette} (your inventory or a search over all items) below them, details of the
 * selected slot on the right, Save and Cancel top right. All slots use the {@link SlotBoard} controls.
 */
public abstract class SlotScreen extends Screen {
	protected static final int COL_BG_OUTER = 0xEE0F172A;
	protected static final int COL_BG_PANE = 0xDD111827;
	protected static final int COL_BORDER = 0xFF334155;
	protected static final int COL_TEXT = 0xFFF1F5F9;
	protected static final int COL_MUTED = 0xFF94A3B8;

	protected final Screen parent;
	protected final SlotBoard board = new SlotBoard();
	private final ItemPalette palette = new ItemPalette(board);
	private final LibraryPanel library = new LibraryPanel(new LibraryPanel.Host() {
		@Override
		public Screen screen() {
			return SlotScreen.this;
		}

		@Override
		public ItemStack carried() {
			return board.carried();
		}

		@Override
		public void previewHotbar(GuiGraphicsExtractor g, java.util.List<ItemStack> stacks) {
			board.previewHotbar(g, SlotScreen.this.font, stacks);
		}

		@Override
		public int[] hotbarArea() {
			return board.hotbarArea();
		}

		@Override
		public void carry(ItemStack copy) {
			board.carryCopy(copy);
		}

		@Override
		public void quick(ItemStack copy) {
			// in the library itself Shift+click goes into the inventory, elsewhere into the edited slots
			if (isLibrary()) board.toInventory(copy);
			else board.quickPlace(copy);
		}

		@Override
		public void say(String message, boolean error) {
			board.status(message, error);
		}

		@Override
		public void savedOwn() {
			board.letGoCopy();
		}
	});

	protected int panelX, panelY, panelW, panelH;
	protected int colY, colH;
	protected int leftX, leftW, rightX, rightW;
	/** Area for the edited slots: left pane above the palette. */
	protected int editX, editY, editW, editH;
	private int paletteY;

	private int rightScroll;
	private ScrollPane rightPane;
	protected Consumer<AbstractWidget> rightAdd = this::addRenderableWidget;

	protected SlotScreen(Screen parent, Component title) {
		super(title);
		this.parent = parent;
		palette.libraryPanel(library);
		board.onChange(this::rebuild);
	}

	/** Rebuilds the widgets (after a change through the slots). */
	protected void rebuild() {
		this.init();
	}

	/** Adds the edited slots to {@link #board} inside the edit area. */
	protected abstract void buildSlots();

	/** Fills the details column (usually the selected slot, see {@link StackDetails}). */
	protected abstract void buildDetails(FormBuilder form);

	/** Writes the result back; called by Save. */
	protected abstract void save();

	/** True for the library screen: the panel takes the left side, inventory and search the right one. */
	protected boolean isLibrary() {
		return false;
	}

	protected LibraryPanel libraryPanel() {
		return library;
	}

	private boolean libraryShown() {
		return isLibrary() || palette.showLibrary();
	}

	protected ItemPalette palette() {
		return palette;
	}

	/** False for screens whose changes apply right away: only the primary button (e.g. "Done"), no Cancel. */
	protected boolean hasCancel() {
		return true;
	}

	/** Width of the buttons top right (Cancel, primary, help) with their gaps. */
	private int buttonsWidth() {
		return (hasCancel() ? 58 + 4 : 0) + Math.max(54, this.font.width(saveLabel()) + 16) + 22;
	}

	/** Label of the primary button. */
	protected String saveLabel() {
		return "Save & Close";
	}

	/** Height the edited slots need; the palette sits right below them (default: as much as there is). */
	protected int wantedEditHeight() {
		return Integer.MAX_VALUE / 2;
	}

	private StyledButton helpButton;

	/** Text of the "?" button, in the format of {@link HelpText}. */
	protected String help() {
		return SlotBoard.HELP;
	}

	/** Small text right of the title (e.g. "12 / 27 slots filled"). */
	protected String subtitle() {
		return "";
	}

	@Override
	protected void init() {
		this.clearWidgets();
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(6, Math.min(20, this.height / 18));
		// the library needs a little more in the smallest window
		if (isLibrary()) marginX = Math.min(marginX, Math.max(4, (this.width - 396) / 2));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;
		colY = panelY + 32;
		colH = panelH - 38;
		leftX = panelX + 6;
		// the slots are what this screen is about: they get most of the width, the details a column of ~150-220 px
		int minLeft = ItemPalette.WIDTH + 22;
		int details = Math.max(150, Math.min(230, (panelW - 18) * 2 / 5));
		leftW = Math.max(minLeft, panelW - 18 - details);
		if (isLibrary()) leftW = panelW - 18 - Math.max(ItemPalette.WIDTH + 8, Math.min(230, panelW / 3));
		rightX = leftX + leftW + 6;
		rightW = panelX + panelW - 6 - rightX;

		int right = panelX + panelW - 8;
		if (hasCancel()) {
			this.addRenderableWidget(new StyledButton(right - 58, panelY + 7, 58, 18, Component.literal("Cancel"), this::onClose)
				.withTooltipText("Discard the changes made here"));
			right -= 58 + 4;
		}
		int saveW = Math.max(54, this.font.width(saveLabel()) + 16);
		this.addRenderableWidget(new StyledButton(right - saveW, panelY + 7, saveW, 18, Component.literal(saveLabel()), () -> {
			// an item still on the cursor goes back first, so Save never loses it
			if (!board.returnCarried()) return;
			save();
			onClose();
		}, 0xFF22C55E).withTooltipText(hasCancel() ? "Keep the changes" : "Close"));
		helpButton = this.addRenderableWidget(new StyledButton(right - saveW - 22, panelY + 7, 18, 18, Component.literal("?"), () -> { }));

		editX = leftX + 8;
		editY = colY + 6;
		paletteY = Math.min(colY + colH - 4 - ItemPalette.HEIGHT, editY + wantedEditHeight() + 12);
		editW = leftW - 16;
		editH = paletteY - 6 - editY;
		board.clear();
		if (isLibrary()) {
			buildLibrary();
			return;
		}
		buildSlots();
		palette.popupTop(colY + 4);
		palette.build(this.font, this::addRenderableWidget, leftX + 8, paletteY, leftW - 16, colY + colH - 4 - paletteY, this::rebuild);

		rightPane = new ScrollPane(rightX, colY, rightW, colH);
		rightAdd = rightPane.adder(this::addRenderableWidget);
		FormBuilder form = new FormBuilder(this.font, rightAdd, rightX + 8, colY + 8 - rightScroll, rightW - 16);
		buildDetails(form);
		int clamped = rightPane.finish(form.y(), rightScroll, v -> {
			rightScroll = v;
			this.init();
		});
		if (clamped != rightScroll) {
			rightScroll = clamped;
			this.init();
		}
	}

	/** Library screen: the panel left, notes and the palette right. */
	private void buildLibrary() {
		editX = leftX + 4;
		editY = colY + 5;
		editW = leftW - 7;
		editH = colH - 9;
		buildSlots();
		paletteY = colY + Math.max(6, Math.min(80, colH - 6 - ItemPalette.HEIGHT));
		rightPane = null;
		palette.popupTop(colY + 4);
		palette.build(this.font, this::addRenderableWidget, rightX + 4, paletteY, rightW - 8, colY + colH - 4 - paletteY, this::rebuild);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		return libraryShown() && library.mouseReleased(event) || super.mouseReleased(event);
	}

	@Override
	public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
		return libraryShown() && library.charTyped(event) || super.charTyped(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (libraryShown() && !board.inPopup(event.x(), event.y()) && library.mouseClicked(event)) {
			this.setFocused(null);
			return true;
		}
		if (board.mouseClicked(event)) {
			if (this.getFocused() instanceof EditBox box && box != palette.searchBox()) this.setFocused(null);
			return true;
		}
		boolean handled = super.mouseClicked(event, doubleClick);
		if (palette.takeFocusRequest()) {
			// switched to Search: type right away (after super, which focuses the clicked tab button)
			this.setFocused(palette.searchBox());
		}
		boolean inPanel = event.x() >= panelX && event.x() < panelX + panelW && event.y() >= panelY && event.y() < panelY + panelH;
		if (!handled && !inPanel && board.hasCarried()) {
			// nothing gets lost by a stray click: the stack goes back where it came from
			board.returnCarried();
			return true;
		}
		return handled;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (libraryShown() && !board.inPopup(mouseX, mouseY) && library.mouseScrolled(mouseX, mouseY, scrollY)) return true;
		if (palette.mouseScrolled(mouseX, mouseY, scrollY) || board.mouseScrolled(mouseX, mouseY, scrollY)) return true;
		if (scrollEdit(mouseX, mouseY, scrollY)) return true;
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

	/** Wheel over the edit area outside a stack (e.g. scrolling a large container); true if used. */
	protected boolean scrollEdit(double mouseX, double mouseY, double scrollY) {
		return false;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (libraryShown() && !(this.getFocused() instanceof EditBox) && library.keyPressed(event)) return true;
		if (!(this.getFocused() instanceof EditBox) && board.keyPressed(event)) return true;
		return super.keyPressed(event);
	}

	/** Extra drawing in the edit area before the slots (e.g. labels). */
	protected void renderEdit(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG_OUTER);
		graphics.outline(panelX, panelY, panelW, panelH, COL_BORDER);
		graphics.text(this.font, this.title, panelX + 10, panelY + 8, COL_TEXT);
		String status = board.status();
		String sub = status != null ? status : subtitle();
		int subColor = status != null ? (board.statusError() ? FormBuilder.COL_ERROR : FormBuilder.COL_OK) : COL_MUTED;
		int buttonsLeft = panelX + panelW - 8 - buttonsWidth();
		graphics.text(this.font, FormBuilder.cut(this.font, sub, buttonsLeft - panelX - 16), panelX + 10, panelY + 18, subColor);
		graphics.fill(panelX + 1, panelY + 28, panelX + panelW - 1, panelY + 29, COL_BORDER);
		graphics.fill(leftX, colY, leftX + leftW, colY + colH, COL_BG_PANE);
		graphics.outline(leftX, colY, leftW, colH, COL_BORDER);
		graphics.fill(rightX, colY, rightX + rightW, colY + colH, COL_BG_PANE);
		graphics.outline(rightX, colY, rightW, colH, COL_BORDER);
		if (isLibrary()) {
			int ty = colY + 6;
			for (var line : HelpText.parts(this.font, "Click: Move or copy it\nRight-click: Edit and more\nDrop: Place to save a copy", rightW - 12)) {
				int h = line.getHeight(this.font);
				if (ty + h > paletteY - 4) break;
				line.extractImage(this.font, rightX + 6, ty, rightW - 12, h, graphics);
				ty += h;
			}
		} else {
			graphics.fill(leftX + 4, paletteY - 4, leftX + leftW - 4, paletteY - 3, COL_BORDER);
		}
		renderEdit(graphics, mouseX, mouseY);
		board.render(graphics, this.font, mouseX, mouseY);
		palette.render(graphics, this.font);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (rightPane != null) rightPane.renderScrollbar(graphics, rightScroll);
		boolean overLibrary = libraryShown() && library.covers(mouseX, mouseY) && !board.inPopup(mouseX, mouseY);
		if (libraryShown()) library.render(graphics, board.inPopup(mouseX, mouseY) ? -1 : mouseX, mouseY);
		// no tooltip of a slot below a menu of the library
		if (!overLibrary || board.hasCarried()) board.renderOverlay(graphics, this.font, mouseX, mouseY);
		if (helpButton != null && helpButton.isHovered() && !board.hasCarried()) {
			de.cubenation.itemstudio.ContainerTools.help(graphics, this.font, help(), 260, mouseX, mouseY);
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
