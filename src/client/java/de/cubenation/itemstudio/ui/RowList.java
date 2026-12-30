package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * A list with rows of one height: click selects a row, the wheel scrolls, "×" at the end of a row removes it (if
 * {@link #removable}). The screen says what the rows are and how they look; {@link StudioScreen#addList} does the rest.
 */
public abstract class RowList {
	/** Size of the "×" button. */
	public static final int X_W = 14;

	private final int rowH;
	private int x, y, w, h;
	/** The visible part when the list is in a scrolling column. */
	private int clipTop = Integer.MIN_VALUE, clipBottom = Integer.MAX_VALUE;
	private double scroll;

	protected RowList(int rowH) {
		this.rowH = rowH;
	}

	/** Where the list is in the current layout. */
	public void place(int x, int y, int w, int h) {
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		clipTop = Integer.MIN_VALUE;
		clipBottom = Integer.MAX_VALUE;
	}

	/** Same in a scrolling column that shows only {@code top} to {@code bottom}. */
	public void place(int x, int y, int w, int h, int top, int bottom) {
		place(x, y, w, h);
		clipTop = top;
		clipBottom = bottom;
	}

	protected abstract int size();

	protected abstract int selected();

	protected abstract void select(int index);

	/** Draws one row; the background is already there. {@code w} is what is left beside the "×". */
	protected abstract void drawRow(GuiGraphicsExtractor g, Font font, int index, int x, int y, int w, boolean hovered);

	/** Shown while there are no rows (null = nothing). */
	protected String emptyText() {
		return null;
	}

	protected boolean removable() {
		return false;
	}

	/** Removes a row and fixes the selection, see {@link #selectionAfterRemove}. */
	protected void remove(int index) {
	}

	/** The selection after row {@code removed} is gone: the same entry, else the one before, else the first (-1 = none). */
	public static int selectionAfterRemove(int selected, int removed, int newSize) {
		if (selected >= newSize || selected > removed) selected--;
		return selected < 0 && newSize > 0 ? 0 : selected;
	}

	/** Shows the last rows, e.g. after adding one. */
	public void scrollToEnd() {
		scroll = Double.MAX_VALUE;
	}

	public int x() {
		return x;
	}

	public int y() {
		return y;
	}

	public int width() {
		return w;
	}

	public int height() {
		return h;
	}

	public boolean contains(double mouseX, double mouseY) {
		return mouseX >= x && mouseX < x + w && mouseY >= Math.max(y, clipTop) && mouseY < Math.min(y + h, clipBottom);
	}

	private int maxScroll() {
		return Math.max(0, size() * rowH - (h - 2));
	}

	private int rowY(int index) {
		return y + 1 + index * rowH - (int) scroll;
	}

	private boolean overX(int rowY, double mouseX, double mouseY) {
		int bx = x + w - X_W - 4, by = rowY + (rowH - X_W) / 2;
		return mouseX >= bx && mouseX < bx + X_W && mouseY >= by && mouseY < by + X_W;
	}

	public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
		int top = Math.max(y, clipTop), bottom = Math.min(y + h, clipBottom);
		if (bottom <= top) return;
		g.enableScissor(x, top, x + w, bottom);
		draw(g, font, mouseX, mouseY);
		g.disableScissor();
	}

	private void draw(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
		g.fill(x, y, x + w, y + h, 0x66000000);
		g.outline(x, y, w, h, COL_BORDER);
		if (size() == 0) {
			if (emptyText() != null) g.text(font, font.plainSubstrByWidth(emptyText(), w - 12), x + 6, y + 6, COL_MUTED);
			return;
		}
		scroll = Math.max(0, Math.min(scroll, maxScroll()));
		g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
		boolean inside = contains(mouseX, mouseY);
		for (int i = 0; i < size(); i++) {
			int ry = rowY(i);
			if (ry + rowH < y || ry > y + h) continue;
			boolean hovered = inside && mouseY >= ry && mouseY < ry + rowH;
			int bg = i == selected() ? 0x772563EB : hovered ? 0x44334155 : 0;
			if (bg != 0) g.fill(x + 1, ry, x + w - 1, ry + rowH, bg);
			drawRow(g, font, i, x, ry, removable() ? w - X_W - 4 : w, hovered);
			if (removable()) {
				int bx = x + w - X_W - 4, by = ry + (rowH - X_W) / 2;
				g.fill(bx, by, bx + X_W, by + X_W, hovered && overX(ry, mouseX, mouseY) ? 0xCCEF4444 : 0x66EF4444);
				g.centeredText(font, "×", bx + X_W / 2, by + 3, COL_TEXT);
			}
		}
		g.disableScissor();
	}

	/** @return true if a row was selected or removed; the screen then rebuilds */
	public boolean mouseClicked(double mouseX, double mouseY) {
		if (!contains(mouseX, mouseY)) return false;
		int index = (int) ((mouseY - y - 1 + scroll) / rowH);
		if (index < 0 || index >= size()) return false;
		if (removable() && overX(rowY(index), mouseX, mouseY)) remove(index);
		else select(index);
		return true;
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
		// nothing to scroll here: the column around it scrolls
		if (!contains(mouseX, mouseY) || maxScroll() == 0) return false;
		scroll = Math.max(0, Math.min(maxScroll(), scroll - amount * rowH));
		return true;
	}
}
