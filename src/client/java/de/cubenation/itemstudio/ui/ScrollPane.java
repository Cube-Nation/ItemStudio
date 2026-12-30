package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Vertical scrolling for a pane whose widgets are rebuilt on every {@code init()} (the studio pattern).
 * <p>
 * Usage: the owner keeps the scroll offset in a field, builds its form starting at {@code top - scroll} through
 * {@link #adder}, then calls {@link #finish}. Widgets cut by the pane edge stay visible but are clipped to the pane
 * ({@link WidgetClip}); the owner re-inits on {@link #scrollBy} and draws {@link #renderScrollbar}.
 */
public final class ScrollPane {
	public static final int STEP = 22;

	private final int x, y, w, h;
	private final List<AbstractWidget> widgets = new ArrayList<>();
	private int maxScroll;
	private Scrollbar scrollbar;
	private Consumer<AbstractWidget> realAdder;
	public int top() {
		return y;
	}

	public int bottom() {
		return y + h;
	}

	public ScrollPane(int x, int y, int w, int h) {
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
	}

	public Consumer<AbstractWidget> adder(Consumer<AbstractWidget> real) {
		this.realAdder = real;
		return widget -> {
			widgets.add(widget);
			real.accept(widget);
		};
	}

	/**
	 * @param contentBottom y where the content ended (as built with the current scroll)
	 * @param scroll        the scroll the content was built with
	 * @return the scroll clamped to the content; if it differs from {@code scroll}, the owner should re-init
	 */
	public int finish(int contentBottom, int scroll) {
		int contentHeight = contentBottom + scroll - y;
		maxScroll = Math.max(0, contentHeight - h + 8);
		for (AbstractWidget widget : widgets) {
			WidgetClip.set(widget, x, y + 1, x + w, y + h - 1);
			hideOutside(widget);
		}
		return Math.max(0, Math.min(scroll, maxScroll));
	}

	private void hideOutside(AbstractWidget widget) {
		widget.visible = widget.getY() + widget.getHeight() > y + 1 && widget.getY() < y + h - 1;
	}

	/**
	 * Scrolls by moving the widgets, for owners that don't need to build anything again. Unlike a rebuild this keeps the
	 * scrollbar, so it isn't lost while it is dragged.
	 */
	public void move(int from, int to) {
		for (AbstractWidget widget : widgets) {
			widget.setY(widget.getY() + from - to);
			hideOutside(widget);
		}
		if (scrollbar != null) scrollbar.shown = to;
	}

	/**
	 * Like {@link #finish(int, int)}, and also adds a draggable scrollbar (click the track to jump, drag the thumb).
	 * {@code onScroll} must store the new offset and re-init the screen.
	 */
	public int finish(int contentBottom, int scroll, IntConsumer onScroll) {
		int clamped = finish(contentBottom, scroll);
		if (maxScroll > 0 && realAdder != null) {
			scrollbar = new Scrollbar(clamped, onScroll);
			realAdder.accept(scrollbar);
		}
		return clamped;
	}

	private int thumbHeight() {
		int track = h - 4;
		return Math.max(16, track * h / (h + maxScroll));
	}

	private int thumbY(int scroll) {
		int track = h - 4;
		return y + 2 + (int) ((long) (track - thumbHeight()) * scroll / Math.max(1, maxScroll));
	}

	/** Invisible hit area over the scrollbar track; the bar itself is drawn by {@link #renderScrollbar}. */
	private final class Scrollbar extends AbstractWidget {
		private final IntConsumer onScroll;
		private int shown;
		private final int max = maxScroll;
		private double grabOffset;

		Scrollbar(int scroll, IntConsumer onScroll) {
			super(ScrollPane.this.x + ScrollPane.this.w - 7, ScrollPane.this.y + 1, 7, ScrollPane.this.h - 2, net.minecraft.network.chat.Component.literal("Scrollbar"));
			this.onScroll = onScroll;
			this.shown = scroll;
		}

		@Override
		public void onClick(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
			int ty = thumbY(shown);
			int th = thumbHeight();
			if (event.y() >= ty && event.y() < ty + th) {
				grabOffset = event.y() - ty;
			} else {
				grabOffset = th / 2.0;
				apply(event.y());
			}
		}

		@Override
		protected void onDrag(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
			apply(event.y());
		}

		private void apply(double mouseY) {
			int track = ScrollPane.this.h - 4 - thumbHeight();
			if (track <= 0) return;
			double frac = (mouseY - grabOffset - (ScrollPane.this.y + 2)) / track;
			int next = (int) Math.round(Math.max(0, Math.min(1, frac)) * max);
			if (next != shown) {
				shown = next;
				onScroll.accept(next);
			}
		}

		@Override
		public void playDownSound(net.minecraft.client.sounds.SoundManager soundManager) {
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			ScrollIntent.mouseAt(mouseX, mouseY);
			if (isHovered()) {
				graphics.fill(getX() + 1, getY() + 1, getX() + getWidth(), getY() + getHeight() - 1, 0x22FFFFFF);
			}
		}

		@Override
		protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
		}
	}

	public boolean contains(double mx, double my) {
		if (!(mx >= x && mx < x + w && my >= y && my < y + h)) {
			return false;
		}
		ScrollIntent.mouseAt(mx, my);
		// A hovered wheel-enabled dropdown or durability bar takes the wheel instead of the pane, unless it only came
		// under the mouse by scrolling
		if (ScrollIntent.stillScrolling()) return true;
		for (AbstractWidget widget : widgets) {
			boolean wheel = widget instanceof StyledButton b && b.hasWheel() || widget instanceof DurabilityForm.Bar;
			if (wheel && widget.visible && widget.isMouseOver(mx, my)) {
				return false;
			}
		}
		return true;
	}

	public int maxScroll() {
		return maxScroll;
	}

	/** New scroll offset after a mouse wheel step. */
	public int scrollBy(int scroll, double wheel) {
		if (maxScroll > 0) ScrollIntent.paneScrolled();
		return Math.max(0, Math.min(maxScroll, scroll - (int) Math.round(wheel * STEP)));
	}

	/** Region that custom-drawn content inside the pane should be clipped to. */
	public void enableScissor(GuiGraphicsExtractor graphics) {
		graphics.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
	}

	public void renderScrollbar(GuiGraphicsExtractor graphics, int scroll) {
		if (maxScroll <= 0) {
			return;
		}
		drawBar(graphics, x + w - 5, y + 2, y + h - 2, thumbY(scroll), thumbHeight());
	}

	/**
	 * The one scrollbar look of the mod: 3 px wide, placed 2 px inside the right border of the scrolled area
	 * ({@code trackX = paneRight - 5}). Every list/pane draws its bar through this.
	 */
	public static void drawBar(GuiGraphicsExtractor graphics, int trackX, int top, int bottom, int thumbY, int thumbH) {
		graphics.fill(trackX, top, trackX + 3, bottom, 0x33FFFFFF);
		graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xCC60A5FA);
	}

	/** {@link #drawBar} with the thumb computed from a scroll offset. */
	public static void drawBar(GuiGraphicsExtractor graphics, int trackX, int top, int bottom, double scroll, int maxScroll) {
		if (maxScroll <= 0 || bottom - top <= 10) return;
		int h = bottom - top;
		int thumbH = Math.max(16, (int) ((double) h * h / (h + maxScroll)));
		int thumbY = top + (int) ((scroll / maxScroll) * (h - thumbH));
		drawBar(graphics, trackX, top, bottom, thumbY, thumbH);
	}

	/** The same for lists that scroll by whole rows: {@code visible} of {@code total} rows fit, {@code scroll} is the first one. */
	public static void drawRowBar(GuiGraphicsExtractor graphics, int trackX, int top, int bottom, int scroll, int visible, int total) {
		int h = bottom - top;
		if (total <= visible || h <= 10) return;
		int thumbH = Math.max(10, h * visible / total);
		int thumbY = top + (h - thumbH) * Math.min(scroll, total - visible) / (total - visible);
		drawBar(graphics, trackX, top, bottom, thumbY, thumbH);
	}
}
