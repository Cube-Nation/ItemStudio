package com.cneditclient.ui;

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
 * {@link #adder}, then calls {@link #finish}. Widgets that do not fully fit inside the pane are hidden, the
 * owner re-inits on {@link #scrollBy} and draws {@link #renderScrollbar}.
 */
public final class ScrollPane {
	public static final int STEP = 22;

	private final int x, y, w, h;
	private final List<AbstractWidget> widgets = new ArrayList<>();
	private int maxScroll;
	private Consumer<AbstractWidget> realAdder;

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
			widget.visible = widget.getY() >= y + 1 && widget.getY() + widget.getHeight() <= y + h - 1;
		}
		return Math.max(0, Math.min(scroll, maxScroll));
	}

	/**
	 * Like {@link #finish(int, int)}, and also adds a draggable scrollbar (click the track to jump, drag the thumb).
	 * {@code onScroll} must store the new offset and re-init the screen.
	 */
	public int finish(int contentBottom, int scroll, IntConsumer onScroll) {
		int clamped = finish(contentBottom, scroll);
		if (maxScroll > 0 && realAdder != null) {
			realAdder.accept(new Scrollbar(clamped, onScroll));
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
		private final int scrollAtBuild;
		private final int max = maxScroll;
		private double grabOffset;
		private int lastSent;

		Scrollbar(int scroll, IntConsumer onScroll) {
			super(ScrollPane.this.x + ScrollPane.this.w - 7, ScrollPane.this.y + 1, 7, ScrollPane.this.h - 2, net.minecraft.network.chat.Component.literal("Scrollbar"));
			this.onScroll = onScroll;
			this.scrollAtBuild = scroll;
			this.lastSent = scroll;
		}

		@Override
		public void onClick(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
			int ty = thumbY(scrollAtBuild);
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
			if (next != lastSent) {
				lastSent = next;
				onScroll.accept(next);
			}
		}

		@Override
		public void playDownSound(net.minecraft.client.sounds.SoundManager soundManager) {
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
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
		// A hovered wheel-enabled dropdown takes the wheel instead of the pane
		for (AbstractWidget widget : widgets) {
			if (widget instanceof StyledButton b && b.hasWheel() && b.visible && b.isMouseOver(mx, my)) {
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
		int trackX = x + w - 5;
		graphics.fill(trackX, y + 2, trackX + 3, y + h - 2, 0x33FFFFFF);
		int ty = thumbY(scroll);
		graphics.fill(trackX, ty, trackX + 3, ty + thumbHeight(), 0xCC60A5FA);
	}
}
