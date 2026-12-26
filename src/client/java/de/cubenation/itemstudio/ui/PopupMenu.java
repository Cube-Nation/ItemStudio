package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/** A small right-click menu drawn over a screen, in the look of the item library's menus. */
public final class PopupMenu {
	public static final int TEXT = 0xFFF1F5F9;
	public static final int RED = 0xFFF87171;
	private static final int LINE = 13;

	/** line: a thin line above it starts a new group. */
	public record Entry(String label, int color, boolean line, Runnable run) {
	}

	private final Font font;
	private final String title;
	private final List<Entry> entries;
	private final int x, y, w, h;

	public PopupMenu(Font font, String title, List<Entry> entries, double mx, double my, int screenW, int screenH) {
		this.font = font;
		this.title = title;
		this.entries = entries;
		int width = font.width(title);
		for (Entry e : entries) width = Math.max(width, font.width(e.label));
		w = Math.min(width + 14, screenW - 4);
		h = (entries.size() + 1) * LINE + 6;
		x = Math.max(2, Math.min(screenW - w - 2, (int) mx));
		y = Math.max(2, Math.min(screenH - h - 2, (int) my));
	}

	public boolean contains(double mx, double my) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private int at(double mx, double my) {
		int top = y + 3 + LINE;
		if (!contains(mx, my) || my < top) return -1;
		int i = (int) ((my - top) / LINE);
		return i < entries.size() ? i : -1;
	}

	/** The entry clicked, or null (beside the menu, or on its title). */
	public Entry click(double mx, double my) {
		int i = at(mx, my);
		return i < 0 ? null : entries.get(i);
	}

	public void render(GuiGraphicsExtractor g, int mx, int my) {
		g.nextStratum();
		g.fill(x, y, x + w, y + h, 0xFF475569);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF0F172A);
		g.fill(x + 1, y + 1, x + w - 1, y + 2 + LINE, 0xFF1E3A5F);
		g.text(font, FormBuilder.cut(font, title, w - 12), x + 6, y + 4, 0xFFBAE6FD);
		int hovered = at(mx, my);
		for (int i = 0; i < entries.size(); i++) {
			Entry e = entries.get(i);
			int ty = y + 3 + (i + 1) * LINE;
			if (e.line) g.fill(x + 5, ty, x + w - 5, ty + 1, 0xFF334155);
			if (i == hovered) g.fill(x + 1, ty, x + w - 1, ty + LINE, 0xFF334155);
			g.text(font, FormBuilder.cut(font, e.label, w - 12), x + 6, ty + 3, e.color);
		}
	}
}
