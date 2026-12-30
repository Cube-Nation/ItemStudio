package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * The color picking area of Text Studio and {@link ColorPickerScreen}: a saturation/brightness field with a hue bar
 * (HSV), or three sliders (RGB, OKLCH). The mode is remembered for both. Holds the color, so keep one instance across
 * {@code init()} and place it with {@link #place}.
 */
final class ColorField extends AbstractWidget {
	private static final String[] MODES = {"HSV", "RGB", "OKLCH"};
	private static final int BAR = 12, GAP = 5, LABEL = 14;

	private final Runnable onChange;
	private int rgb;
	/** Kept beside the color: gray has no hue and black no saturation, but the markers shouldn't jump. */
	private float hue, saturation, value;
	private float light, chroma, oklchHue;
	/** The dragged control: 0 the field or slider 0, 1 the hue bar or slider 1, 2 slider 2; -1 none. */
	private int control = -1;

	/** @param onChange called after a change with the mouse */
	ColorField(int rgb, Runnable onChange) {
		super(0, 0, 0, 0, Component.literal("Color"));
		this.onChange = onChange;
		setRgb(rgb);
	}

	ColorField place(int x, int y, int w, int h) {
		setX(x);
		setY(y);
		setWidth(w);
		setHeight(h);
		return this;
	}

	int rgb() {
		return rgb;
	}

	void setRgb(int c) {
		rgb = c & 0xFFFFFF;
		readHsv();
		readOklch();
	}

	private void readHsv() {
		float[] hsv = ColorMath.rgbToHsv(rgb);
		value = hsv[2];
		if (value > 0.001f) saturation = hsv[1];
		if (value > 0.001f && hsv[1] > 0.001f) hue = hsv[0];
	}

	private void readOklch() {
		float[] lch = ColorMath.rgbToOklch(rgb);
		light = lch[0];
		chroma = lch[1];
		if (chroma > 0.002f) oklchHue = lch[2];
	}

	// ---------------------------------------------------------------- mode

	static int mode() {
		return Math.max(0, Math.min(2, ModConfig.get().colorPickerMode));
	}

	/** The three buttons to switch the mode, 132 pixels wide. */
	static void modeButtons(int x, int y, Consumer<AbstractWidget> adder, Runnable rebuild) {
		String[] help = {"HSV: Saturation and brightness in the field, hue on the bar",
			"RGB: Set red, green and blue exactly (0-255)",
			"OKLCH: Perceptual lightness, chroma and hue.\nColors with the same L look equally bright; great for matching palettes."};
		for (int i = 0; i < MODES.length; i++) {
			int m = i;
			adder.accept(new StyledButton(x + i * 45, y, 42, 14, Component.literal(MODES[i]), () -> {
				ModConfig.get().colorPickerMode = m;
				ModConfig.save();
				rebuild.run();
			}).setHighlighted(mode() == m).withTooltipText(help[m]));
		}
	}

	/** The color in numbers of the current mode. */
	String values() {
		return switch (mode()) {
			case 0 -> String.format("H %d\u00b0  S %d%%  V %d%%", Math.round(hue * 360f), Math.round(saturation * 100f), Math.round(value * 100f));
			case 1 -> String.format("R %d  G %d  B %d", channel(0), channel(1), channel(2));
			default -> String.format(Locale.ROOT, "L %.2f  C %.3f  H %d\u00b0", light, chroma, Math.round(oklchHue))
				+ (ColorMath.oklchInGamut(light, chroma, oklchHue) ? "" : "  (clipped)");
		};
	}

	private int channel(int ch) {
		return rgb >> 16 - 8 * ch & 0xFF;
	}

	// ---------------------------------------------------------------- mouse

	private int fieldW() {
		return getWidth() - BAR - GAP;
	}

	private int rowH() {
		return getHeight() / 3;
	}

	/** Starts to drag the control under the mouse; false if there is none. */
	boolean grab(double mx, double my) {
		control = -1;
		if (!isMouseOver(mx, my)) return false;
		if (mode() == 0) control = mx < getX() + fieldW() ? 0 : mx >= getX() + fieldW() + GAP - 2 ? 1 : -1;
		else control = Math.min(2, (int) (my - getY()) / rowH());
		if (control < 0) return false;
		dragTo(mx, my);
		return true;
	}

	void dragTo(double mx, double my) {
		if (control < 0) return;
		if (mode() == 0) {
			float ty = ColorMath.clamp01((float) (my - getY() - 1) / (getHeight() - 3));
			if (control == 1) {
				hue = ty;
			} else {
				saturation = ColorMath.clamp01((float) (mx - getX() - 1) / (fieldW() - 3));
				value = 1 - ty;
			}
			rgb = ColorMath.hsvToRgb(hue, saturation, value) & 0xFFFFFF;
			readOklch();
		} else {
			float t = ColorMath.clamp01((float) (mx - getX() - LABEL - 1) / (getWidth() - LABEL - 3));
			rgb = sliderColor(control, t) & 0xFFFFFF;
			if (mode() == 2) {
				if (control == 0) light = t;
				if (control == 1) chroma = t * ColorMath.OKLCH_MAX_CHROMA;
				if (control == 2) oklchHue = t * 360f;
			} else {
				readOklch();
			}
			readHsv();
		}
		onChange.run();
	}

	/** Color of slider {@code ch} at position t (0..1) with the other channels fixed. */
	private int sliderColor(int ch, float t) {
		if (mode() == 1) {
			int v = Math.round(t * 255f);
			return ColorMath.rgb(ch == 0 ? v : channel(0), ch == 1 ? v : channel(1), ch == 2 ? v : channel(2));
		}
		return ColorMath.oklchToRgb(ch == 0 ? t : light, ch == 1 ? t * ColorMath.OKLCH_MAX_CHROMA : chroma, ch == 2 ? t * 360f : oklchHue);
	}

	private float sliderValue(int ch) {
		if (mode() == 1) return channel(ch) / 255f;
		return ch == 0 ? light : ch == 1 ? chroma / ColorMath.OKLCH_MAX_CHROMA : oklchHue / 360f;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		grab(event.x(), event.y());
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double dx, double dy) {
		dragTo(event.x(), event.y());
	}

	@Override
	public void playDownSound(net.minecraft.client.sounds.SoundManager soundManager) {
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		draw(g);
	}

	void draw(GuiGraphicsExtractor g) {
		if (mode() == 0) drawHsv(g);
		else for (int ch = 0; ch < 3; ch++) drawSlider(g, ch);
	}

	private void drawHsv(GuiGraphicsExtractor g) {
		int x = getX() + 1, y = getY() + 1, w = fieldW() - 2, h = getHeight() - 2;
		// brightness falls evenly to black, so one gradient per column is exact
		for (int i = 0; i < w; i++) {
			g.fillGradient(x + i, y, x + i + 1, y + h, 0xFF000000 | ColorMath.hsvToRgb(hue, i / (w - 1f), 1), 0xFF000000);
		}
		g.outline(getX(), getY(), fieldW(), getHeight(), COL_BORDER);
		int mx = x + Math.round(saturation * (w - 1)), my = y + Math.round((1 - value) * (h - 1));
		g.enableScissor(x, y, x + w, y + h);
		g.outline(mx - 3, my - 3, 7, 7, ColorMath.contrastText(rgb));
		g.disableScissor();

		int bx = getX() + fieldW() + GAP;
		for (int i = 0; i < h; i++) g.fill(bx + 1, y + i, bx + BAR - 1, y + i + 1, 0xFF000000 | ColorMath.hsvToRgb(Math.min(0.9999f, i / (h - 1f)), 1, 1));
		g.outline(bx, getY(), BAR, getHeight(), COL_BORDER);
		int hy = y + Math.round(hue * (h - 1));
		g.fill(bx - 1, hy - 1, bx + BAR + 1, hy + 2, 0xFF000000);
		g.fill(bx, hy, bx + BAR, hy + 1, 0xFFFFFFFF);
	}

	private void drawSlider(GuiGraphicsExtractor g, int ch) {
		int h = Math.min(16, rowH() - 4), y = getY() + ch * rowH() + (rowH() - h) / 2;
		int x = getX() + LABEL, w = getWidth() - LABEL;
		g.text(Minecraft.getInstance().font, (mode() == 1 ? "RGB" : "LCH").substring(ch, ch + 1), getX(), y + (h - 8) / 2, COL_MUTED);
		for (int i = 0; i < w - 2; i += 2) {
			g.fill(x + 1 + i, y + 1, Math.min(x + 3 + i, x + w - 1), y + h - 1, 0xFF000000 | sliderColor(ch, i / (w - 3f)));
		}
		g.outline(x, y, w, h, COL_BORDER);
		int kx = x + 1 + Math.round(ColorMath.clamp01(sliderValue(ch)) * (w - 3));
		g.fill(kx - 1, y - 1, kx + 2, y + h + 1, 0xFFFFFFFF);
		g.fill(kx, y, kx + 1, y + h, 0xFF000000);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
