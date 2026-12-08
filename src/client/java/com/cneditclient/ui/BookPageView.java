package com.cneditclient.ui;

import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * A book page drawn like the vanilla book screen: the real book texture, text wrapped at 114 px, 14 visible lines,
 * the "Page x of y" indicator and the page arrows. Hover events show their real tooltip.
 * <p>
 * Below the page a footer shows what a click on the hovered text does, and the lines that do not fit on the page
 * (the game cuts them off). Used by the Book Studio and by Text Studio's book preview.
 */
public final class BookPageView {
	/** Part of book.png that holds the page (the texture is 192 × 192 with transparent margins). */
	private static final int TEX_U = 20, TEX_V = 1;
	public static final int W = 146, H = 180;
	private static final int TEXT_X = 16, TEXT_Y = 29, INDICATOR_RIGHT = 128, INDICATOR_Y = 15;
	private static final int BACK_X = 23, FORWARD_X = 96, ARROW_Y = 156, ARROW_W = 23, ARROW_H = 13;
	public static final int TEXT_W = 114;
	public static final int LINES = 128 / 9;
	private static final Style PAGE_STYLE = Style.EMPTY.withoutShadow().withColor(0xFF000000);

	private static final Identifier BOOK = Identifier.withDefaultNamespace("textures/gui/book.png");
	private static final Identifier FORWARD = Identifier.withDefaultNamespace("widget/page_forward");
	private static final Identifier FORWARD_HI = Identifier.withDefaultNamespace("widget/page_forward_highlighted");
	private static final Identifier BACK = Identifier.withDefaultNamespace("widget/page_backward");
	private static final Identifier BACK_HI = Identifier.withDefaultNamespace("widget/page_backward_highlighted");

	private static final int FOOTER_LINE = 11;

	private BookPageView() {
	}

	/** The page wrapped like in game (all lines, including those cut off). */
	public static List<FormattedCharSequence> lines(Font font, Component page) {
		return font.split(ComponentUtils.mergeStyles(page, PAGE_STYLE), TEXT_W);
	}

	/** Number of lines the game does not show (more than 14). */
	public static int cutLines(Font font, Component page) {
		return Math.max(0, lines(font, page).size() - LINES);
	}

	/** Book & quill pages are plain strings; section-sign codes format them like after signing. */
	public static Component plain(String page) {
		return Component.literal(page == null ? "" : page);
	}

	/** Scale that fits the page (and its footer) into {@code w × h}, between 0.5 and 1. */
	public static float fit(Font font, Component page, int w, int h) {
		float s = Math.min(1f, Math.min(w / (float) W, h / (float) height(font, page, 1f)));
		return Math.max(0.5f, s);
	}

	/** Height of page plus footer at {@code scale}. */
	public static int height(Font font, Component page, float scale) {
		int cut = cutLines(font, page);
		int footer = FOOTER_LINE + (cut > 0 ? FOOTER_LINE + Math.round(cut * 9 * scale) + 6 : 0);
		return Math.round(H * scale) + 2 + footer;
	}

	/**
	 * Draws the page at {@code x, y}. {@code index}/{@code count} feed the page indicator; arrows are drawn
	 * where a page exists in that direction. Returns the style under the mouse (or null).
	 */
	public static Style render(GuiGraphicsExtractor g, Font font, int x, int y, float scale, Component page, int index, int count,
							   int mouseX, int mouseY) {
		return render(g, font, x, y, scale, page, index, count, mouseX, mouseY, true);
	}

	/** Same as above; {@code arrows} false hides the page arrows (a single page without page turning). */
	public static Style render(GuiGraphicsExtractor g, Font font, int x, int y, float scale, Component page, int index, int count,
							   int mouseX, int mouseY, boolean arrows) {
		List<FormattedCharSequence> lines = lines(font, page);
		Style[] hovered = {null};
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		g.blit(RenderPipelines.GUI_TEXTURED, BOOK, 0, 0, TEX_U, TEX_V, W, H, 256, 256);
		ActiveTextCollector text = g.textRenderer(GuiGraphicsExtractor.HoveredTextEffects.TOOLTIP_AND_CURSOR, s -> hovered[0] = s);
		text.accept(TextAlignment.RIGHT, INDICATOR_RIGHT, INDICATOR_Y,
			Component.translatable("book.pageIndicator", index + 1, Math.max(count, 1)).withStyle(PAGE_STYLE));
		for (int i = 0; i < Math.min(LINES, lines.size()); i++) {
			text.accept(TEXT_X, TEXT_Y + i * 9, lines.get(i));
		}
		int arrow = arrows ? arrowAt(x, y, scale, index, count, mouseX, mouseY) : 0;
		if (arrows && index > 0) {
			g.blitSprite(RenderPipelines.GUI_TEXTURED, arrow < 0 ? BACK_HI : BACK, BACK_X, ARROW_Y, ARROW_W, ARROW_H);
		}
		if (arrows && index < count - 1) {
			g.blitSprite(RenderPipelines.GUI_TEXTURED, arrow > 0 ? FORWARD_HI : FORWARD, FORWARD_X, ARROW_Y, ARROW_W, ARROW_H);
		}
		g.pose().popMatrix();

		int fy = y + Math.round(H * scale) + 2;
		Style h = hovered[0];
		ClickEvent click = h == null ? null : h.getClickEvent();
		if (click != null) {
			String what = describe(click);
			g.text(font, font.plainSubstrByWidth(what, Math.max(40, Math.round(W * scale) + 120)), x, fy + 1, 0xFF38BDF8);
		} else if (h != null && h.getInsertion() != null) {
			g.text(font, "Shift-click inserts: " + h.getInsertion(), x, fy + 1, 0xFF38BDF8);
		}
		fy += FOOTER_LINE;
		if (lines.size() > LINES) {
			int cut = lines.size() - LINES;
			g.text(font, "⚠ " + cut + (cut == 1 ? " line is" : " lines are") + " cut off in game:", x, fy + 1, 0xFFFBBF24);
			fy += FOOTER_LINE;
			int bw = Math.round((TEXT_W + 8) * scale);
			int bh = Math.round((cut * 9 + 4) * scale);
			g.fill(x, fy, x + bw, fy + bh, 0xFFE8DCC0);
			g.pose().pushMatrix();
			g.pose().translate(x + 4 * scale, fy + 2 * scale);
			g.pose().scale(scale, scale);
			for (int i = LINES; i < lines.size(); i++) {
				g.text(font, lines.get(i), 0, (i - LINES) * 9, 0xFF000000, false);
			}
			g.pose().popMatrix();
			// faded: these lines are not visible in game
			g.fill(x, fy, x + bw, fy + bh, 0x88111827);
		}
		return h;
	}

	/** -1 over the back arrow, +1 over the forward arrow (when drawn), else 0. */
	public static int arrowAt(int x, int y, float scale, int index, int count, double mouseX, double mouseY) {
		double lx = (mouseX - x) / scale;
		double ly = (mouseY - y) / scale;
		if (ly < ARROW_Y || ly >= ARROW_Y + ARROW_H) return 0;
		if (index > 0 && lx >= BACK_X && lx < BACK_X + ARROW_W) return -1;
		if (index < count - 1 && lx >= FORWARD_X && lx < FORWARD_X + ARROW_W) return 1;
		return 0;
	}

	/** True when the mouse is over the page itself. */
	public static boolean contains(int x, int y, float scale, double mouseX, double mouseY) {
		return mouseX >= x && mouseX < x + W * scale && mouseY >= y && mouseY < y + H * scale;
	}

	private static String describe(ClickEvent click) {
		String action = click.action().getSerializedName();
		String value = switch (click) {
			case ClickEvent.RunCommand c -> c.command();
			case ClickEvent.SuggestCommand c -> c.command();
			case ClickEvent.OpenUrl c -> c.uri().toString();
			case ClickEvent.ChangePage c -> "page " + c.page();
			case ClickEvent.CopyToClipboard c -> c.value();
			case ClickEvent.OpenFile c -> c.path();
			default -> "";
		};
		return "Click: " + action.replace('_', ' ') + (value.isEmpty() ? "" : " → " + value);
	}
}
