package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Dragging a row of a list to another place: press on a row, a line shows where it will go, releasing moves it.
 * {@link RowList} has it built in; lists that are drawn differently use it directly.
 */
final class RowDrag {
	/** Added to the tooltips of the ▲ and ▼ buttons. */
	static final String HINT = "\nYou can also drag it in the list.";
	private static final int THRESHOLD = 3;
	private static final long SCROLL_MS = 90;

	/** Room for the {@link #grip} before a label, as spaces in its text. */
	static final String GRIP_SPACE = "  ";

	private int from = -1;
	private double startY;
	private boolean moving;
	private long lastScroll;

	/** The mouse was pressed on this row. */
	void start(int row, double mouseY) {
		from = row;
		startY = mouseY;
		moving = false;
	}

	void stop() {
		from = -1;
		moving = false;
	}

	/** @return true while a row is dragged; a press that hardly moves is still a click */
	boolean drag(double mouseY) {
		if (from >= 0 && Math.abs(mouseY - startY) >= THRESHOLD) moving = true;
		return moving;
	}

	/** -1 or 1 if the list should scroll a row up or down, because the mouse is above {@code top} or below {@code bottom}. */
	int scrollStep(double mouseY, int top, int bottom) {
		int step = !moving ? 0 : mouseY < top ? -1 : mouseY > bottom ? 1 : 0;
		long now = System.currentTimeMillis();
		if (step == 0 || now - lastScroll < SCROLL_MS) return 0;
		lastScroll = now;
		return step;
	}

	/** The gap between two rows that is closest to the mouse: {@code i} = above row i. */
	private static int gap(double mouseY, int firstRowY, int rowH, int first, int size) {
		return Math.max(first, Math.min(size, (int) Math.round((mouseY - firstRowY) / rowH)));
	}

	/**
	 * The mouse was released.
	 *
	 * @param firstRowY where row 0 is with the current scrolling
	 * @param first     rows before this one keep their place
	 * @return how far the row moves, e.g. -2 = two rows up; 0 = not at all
	 */
	int release(double mouseY, int firstRowY, int rowH, int first, int size) {
		int row = from;
		boolean moved = moving;
		stop();
		if (!moved || row >= size) return 0;
		int gap = gap(mouseY, firstRowY, rowH, first, size);
		return (gap > row ? gap - 1 : gap) - row;
	}

	/** The usual grip of six dots at the left of something that can be dragged. {@code h} is the height it is centered in. */
	static void grip(GuiGraphicsExtractor g, int x, int y, int h, boolean hovered) {
		dots(g, x, y, h, hovered ? 0xFFFFFFFF : 0xFF94A3B8);
		dots(g, x + 3, y, h, hovered ? 0xFFFFFFFF : 0xFF94A3B8);
	}

	/** One column of dots: the hovered row of a list that can be dragged as a whole, where there is little room. */
	static void dots(GuiGraphicsExtractor g, int x, int y, int h, int color) {
		int top = y + (h - 7) / 2;
		for (int i = 0; i < 3; i++) g.fill(x, top + i * 3, x + 1, top + i * 3 + 1, color);
	}

	/** Dims the dragged row and draws the line where it will go; call after the rows, inside their scissor. */
	void render(GuiGraphicsExtractor g, int x, int w, double mouseY, int firstRowY, int rowH, int first, int size) {
		if (!moving || from >= size) return;
		g.requestCursor(CursorTypes.RESIZE_NS);
		int row = firstRowY + from * rowH;
		g.fill(x, row, x + w, row + rowH, 0x990F172A);
		int gap = gap(mouseY, firstRowY, rowH, first, size);
		if (gap == from || gap == from + 1) return;
		// the outermost lines would lie half outside the list
		int y = firstRowY + gap * rowH + (gap == 0 ? 0 : gap == size ? -2 : -1);
		g.fill(x, y, x + w, y + 2, 0xFF38BDF8);
	}
}
