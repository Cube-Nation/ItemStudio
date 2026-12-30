package de.cubenation.itemstudio.ui;

/**
 * Remembers that the mouse wheel is scrolling a pane: a dropdown or bar with its own wheel function that moves under the
 * resting mouse meanwhile doesn't take the wheel. However long the pause, it only gets it after the mouse was moved.
 */
final class ScrollIntent {
	/** Smaller movements come from turning the wheel. */
	private static final double MOVE = 4;

	private static boolean scrolling;
	private static double x, y;
	private static double mouseX, mouseY;

	private ScrollIntent() {
	}

	/** Where the mouse is; called each frame and before {@link #paneScrolled}. */
	static void mouseAt(double mx, double my) {
		mouseX = mx;
		mouseY = my;
		if (Math.hypot(mx - x, my - y) >= MOVE) scrolling = false;
	}

	/** The wheel has just been used for a pane, also when that was already at its end. */
	static void paneScrolled() {
		scrolling = true;
		x = mouseX;
		y = mouseY;
	}

	static boolean stillScrolling() {
		return scrolling;
	}
}
