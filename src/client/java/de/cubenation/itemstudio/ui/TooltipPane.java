package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * A preview area showing an item tooltip as the game draws it, without wrapping its lines. A wide one shrinks a little (to
 * three quarters, so it stays readable); what still doesn't fit is moved with the wheel (Shift: sideways) or by dragging.
 */
final class TooltipPane {
	private static final int PAD = 8;
	private static final int BAR = 2;
	private static final int STEP = 20;

	private int x, y, w, h;
	private double scrollX, scrollY;
	private int maxX, maxY;
	private boolean dragging;

	/** Not drawn in this frame: takes no mouse input. */
	void hide() {
		w = h = 0;
	}

	private static float scale(Font font, List<FormattedCharSequence> rows, int w) {
		return Math.max(0.75f, Math.min(1f, (w - 2 * PAD) / (float) Math.max(1, width(font, rows) + 8)));
	}

	private static int width(Font font, List<FormattedCharSequence> rows) {
		int out = 0;
		for (FormattedCharSequence row : rows) out = Math.max(out, font.width(row));
		return out;
	}

	/** Height in which the whole tooltip is visible in an area of this width. */
	static int height(Font font, List<FormattedCharSequence> rows, int w) {
		return Math.round((rows.size() * 10 + 8) * scale(font, rows, w)) + 8;
	}

	/** @param markLine row with a mark at its left (the one being edited), or -1 */
	void render(GuiGraphicsExtractor g, Font font, List<FormattedCharSequence> rows, int markLine, int x, int y, int w, int h) {
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		float scale = scale(font, rows, w);
		maxX = Math.max(0, Math.round((width(font, rows) + 8) * scale) + 2 * PAD - w);
		maxY = Math.max(0, height(font, rows, w) - h);
		scrollX = Math.clamp(scrollX, 0, maxX);
		scrollY = Math.clamp(scrollY, 0, maxY);
		g.enableScissor(x, y, x + w, y + h);
		g.pose().pushMatrix();
		g.pose().translate((float) (x + PAD + 4 * scale - scrollX), (float) (y + 6 - scrollY));
		g.pose().scale(scale, scale);
		drawTooltip(g, font, rows, markLine);
		g.pose().popMatrix();
		if (maxY > 0) bar(g, x + w - BAR - 1, y, BAR, h, (int) (scrollY * (h - thumb(h, maxY)) / maxY), thumb(h, maxY), true);
		if (maxX > 0) bar(g, x, y + h - BAR - 1, w, BAR, (int) (scrollX * (w - thumb(w, maxX)) / maxX), thumb(w, maxX), false);
		g.disableScissor();
	}

	private static int thumb(int size, int max) {
		return Math.max(12, size * size / (size + max));
	}

	private static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, int at, int thumb, boolean vertical) {
		g.fill(x, y, x + w, y + h, COL_BORDER);
		if (vertical) g.fill(x, y + at, x + w, y + at + thumb, COL_ACCENT);
		else g.fill(x + at, y, x + at + thumb, y + h, COL_ACCENT);
	}

	/** Vanilla-like tooltip box: dark violet background with a purple gradient border. */
	private static void drawTooltip(GuiGraphicsExtractor g, Font font, List<FormattedCharSequence> rows, int markLine) {
		int w = width(font, rows);
		int th = rows.size() * 10 + (rows.size() > 1 ? 2 : 0) - 2;
		g.fill(-3, -4, w + 3, -3, 0xF0100010);
		g.fill(-3, th + 3, w + 3, th + 4, 0xF0100010);
		g.fill(-4, -3, w + 4, th + 3, 0xF0100010);
		g.fillGradient(-3, -2, -2, th + 2, 0x505000FF, 0x5028007F);
		g.fillGradient(w + 2, -2, w + 3, th + 2, 0x505000FF, 0x5028007F);
		g.fill(-3, -3, w + 3, -2, 0x505000FF);
		g.fill(-3, th + 2, w + 3, th + 3, 0x5028007F);
		int ly = 0;
		for (int i = 0; i < rows.size(); i++) {
			if (i == markLine) g.fill(-2, ly - 1, -1, ly + 8, 0xAAA855F7);
			g.text(font, rows.get(i), 0, ly, 0xFFFFFFFF);
			ly += i == 0 ? 12 : 10;
		}
	}

	private boolean contains(double mx, double my) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	boolean mouseScrolled(double mx, double my, double dx, double dy) {
		if (!contains(mx, my) || maxX == 0 && maxY == 0) return false;
		boolean sideways = maxY == 0 || maxX > 0 && Minecraft.getInstance().hasShiftDown();
		if (sideways) scrollX -= (dy != 0 ? dy : dx) * STEP;
		else {
			scrollX -= dx * STEP;
			scrollY -= dy * STEP;
		}
		return true;
	}

	boolean mouseClicked(MouseButtonEvent event) {
		dragging = event.button() == InputConstants.MOUSE_BUTTON_LEFT && contains(event.x(), event.y()) && (maxX > 0 || maxY > 0);
		return dragging;
	}

	boolean mouseDragged(double dx, double dy) {
		if (!dragging) return false;
		scrollX -= dx;
		scrollY -= dy;
		return true;
	}

	boolean mouseReleased() {
		boolean was = dragging;
		dragging = false;
		return was;
	}
}
