package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.components.AbstractWidget;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Clip rectangles for widgets inside scrolled panes. A widget with a clip draws only inside it (scissor) and
 * ignores the mouse outside it, so rows cut by the pane edge can stay visible while scrolling.
 * Applied by {@code AbstractWidgetClipMixin}.
 */
public final class WidgetClip {
	private static final Map<AbstractWidget, int[]> CLIPS = new WeakHashMap<>();

	private WidgetClip() {
	}

	public static void set(AbstractWidget widget, int left, int top, int right, int bottom) {
		CLIPS.put(widget, new int[]{left, top, right, bottom});
	}

	/** {left, top, right, bottom} or null. */
	public static int[] get(AbstractWidget widget) {
		return CLIPS.get(widget);
	}

	/** True if the widget is clipped and the point lies outside its clip. */
	public static boolean outside(AbstractWidget widget, double mx, double my) {
		int[] c = CLIPS.get(widget);
		return c != null && (mx < c[0] || mx >= c[2] || my < c[1] || my >= c[3]);
	}

	/** True if the widget is clipped and not fully inside its clip (then it needs the scissor). */
	public static boolean cut(AbstractWidget widget, int[] c) {
		return widget.getX() < c[0] || widget.getY() < c[1] || widget.getRight() > c[2] || widget.getBottom() > c[3];
	}
}
