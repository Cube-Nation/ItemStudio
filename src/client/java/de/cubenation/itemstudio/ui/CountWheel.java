package de.cubenation.itemstudio.ui;

/**
 * Mouse-wheel stepping for stack counts, shared by the inspector's count field and the item list studio.
 * <ul>
 *   <li>Speed-based steps: the step depends only on the gap to the previous wheel step, so spinning fast takes big
 *   steps, slowing down is precise again, and nothing continues after the wheel stops.</li>
 *   <li>A fast scroll stops at the max stack size; a new wheel motion goes past it (up to 99), unless the item
 *   cannot stack above its max (damageable items).</li>
 * </ul>
 * One instance per control, since it remembers the last wheel step.
 */
public final class CountWheel {
	private long lastMs;
	private int lastDir;

	/**
	 * @param shown      the count shown now
	 * @param max        the item's max stack size
	 * @param capAtMax   true = never go above {@code max}
	 * @return the next count (1 – 99); equal to {@code shown} when nothing should change
	 */
	/**
	 * Highest count Ctrl + wheel goes to for a stack: its max stack size (never raised), or the count it already has
	 * when that is higher, and at most {@code slotMax}.
	 */
	public static int limit(net.minecraft.world.item.ItemStack stack, int slotMax) {
		return Math.max(1, Math.min(slotMax, Math.max(stack.getMaxStackSize(), stack.getCount())));
	}

	public int step(int shown, int max, boolean capAtMax, double scrollY) {
		if (scrollY == 0) return shown;
		int dir = scrollY > 0 ? 1 : -1;
		long now = System.currentTimeMillis();
		long gap = dir == lastDir ? now - lastMs : Long.MAX_VALUE;
		lastMs = now;
		lastDir = dir;
		int step = gap < 35 ? 8 : gap < 60 ? 4 : gap < 100 ? 2 : 1;
		int next = shown + dir * step;
		if (dir > 0 && shown < max && next > max) next = max;
		if (dir > 0 && shown == max && gap < 300) return shown;
		if (dir > 0 && next > max && capAtMax) next = max;
		return Math.max(1, Math.min(99, next));
	}
}
