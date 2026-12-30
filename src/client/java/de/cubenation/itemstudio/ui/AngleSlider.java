package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Flat slider for an angle from -180° to 180°: click or drag to set, mouse wheel for 1° steps (with Shift 15°).
 * The value is reported while dragging, so a preview can follow.
 */
public final class AngleSlider extends AbstractWidget {
	private static final int COL_BG = 0xFF0B1120;

	private final String label;
	private final int accent;
	private final Consumer<Float> onChange;
	private float value;

	public AngleSlider(int x, int y, int w, int h, String label, float value, int accent, Consumer<Float> onChange) {
		super(x, y, w, h, Component.literal(label));
		this.label = label;
		this.value = wrap(value);
		this.accent = accent;
		this.onChange = onChange;
	}

	private String low = "", high = "";
	/** Lit from outside, e.g. while the ring for the same angle is under the mouse. */
	private boolean lit;

	/** What the angle does to the left and to the right of 0. */
	public AngleSlider withEnds(String low, String high) {
		this.low = low;
		this.high = high;
		return this;
	}

	/** Follows a change made elsewhere, without reporting it. */
	void show(float v, boolean lit) {
		this.value = wrap(v);
		this.lit = lit;
	}

	private static float wrap(float v) {
		float r = v % 360f;
		if (r > 180f) r -= 360f;
		if (r < -180f) r += 360f;
		return r;
	}

	private void set(float v) {
		float n = Math.round(Math.max(-180f, Math.min(180f, v)));
		if (n != value) {
			value = n;
			onChange.accept(value);
		}
	}

	private void setFromMouse(double mouseX) {
		double t = (mouseX - getX() - 3) / Math.max(1, getWidth() - 6);
		set((float) (t * 360.0 - 180.0));
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		setFromMouse(event.x());
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double dx, double dy) {
		setFromMouse(event.x());
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (!isMouseOver(mouseX, mouseY)) return false;
		float step = Minecraft.getInstance().hasShiftDown() ? 15f : 1f;
		set(value + (float) Math.signum(scrollY) * step);
		return true;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		var font = Minecraft.getInstance().font;
		int x = getX(), y = getY(), w = getWidth(), h = getHeight();
		g.fill(x, y, x + w, y + h, lit ? accent : isHovered() ? 0xFF475569 : COL_BORDER);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, COL_BG);
		int mid = x + w / 2;
		int pos = x + 3 + Math.round((value + 180f) / 360f * (w - 6));
		// fill from the zero mark to the value
		g.fill(Math.min(mid, pos), y + h - 4, Math.max(mid, pos), y + h - 2, accent);
		g.fill(mid, y + h - 6, mid + 1, y + h - 1, 0xFF64748B);
		// handle only in the bottom bar, so it never covers the value text
		g.fill(pos - 1, y + h - 6, pos + 2, y + h - 1, 0xFFE2E8F0);
		int ty = y + (h - 10) / 2;
		g.text(font, low, x + 5, ty, 0xFF94A3B8);
		g.text(font, high, x + w - 5 - font.width(high), ty, 0xFF94A3B8);
		String text = label + "  " + Math.round(value) + "°";
		g.centeredText(font, text, x + w / 2, y + (h - 10) / 2, 0xFFF1F5F9);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
