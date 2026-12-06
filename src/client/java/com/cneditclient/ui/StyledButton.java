package com.cneditclient.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/**
 * Sleek, flat dark-UI button matching CNEditClient's modern translucent panel aesthetic.
 */
public class StyledButton extends AbstractButton {
	private static final int BG_NORMAL = 0xCC1E293B;
	private static final int BG_HOVER = 0xEE334155;
	private static final int BG_DISABLED = 0x661E293B;
	private static final int BORDER_NORMAL = 0xFF475569;
	private static final int BORDER_HOVER = 0xFF60A5FA;
	private static final int BORDER_DISABLED = 0xFF334155;

	private final Runnable onPressAction;
	private int accentColor;
	private boolean highlighted = false;

	public StyledButton(int x, int y, int width, int height, Component label, Runnable onPress) {
		this(x, y, width, height, label, onPress, 0);
	}

	public StyledButton(int x, int y, int width, int height, Component label, Runnable onPress, int accentColor) {
		super(x, y, width, height, label);
		this.onPressAction = onPress;
		this.accentColor = accentColor;
	}

	public StyledButton withTooltipText(String text) {
		this.setTooltip(Tooltip.create(Component.literal(text)));
		return this;
	}

	public StyledButton withTooltipComponent(Component text) {
		this.setTooltip(Tooltip.create(text));
		return this;
	}

	private java.util.function.IntConsumer wheelHandler;

	/** Mouse wheel over the button calls {@code handler} with -1 (wheel up) or +1 (wheel down). */
	public StyledButton onWheel(java.util.function.IntConsumer handler) {
		this.wheelHandler = handler;
		return this;
	}

	public boolean hasWheel() {
		return wheelHandler != null;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (wheelHandler != null && this.active && this.visible && scrollY != 0 && this.isMouseOver(mouseX, mouseY)) {
			wheelHandler.accept(scrollY > 0 ? -1 : 1);
			return true;
		}
		return false;
	}

	/** Changes the accent (border) color, e.g. amber for a capability warning. */
	public StyledButton withAccent(int accentColor) {
		this.accentColor = accentColor;
		return this;
	}

	private String rawLabel;
	private String[] pixelIcon;

	/** Small pixel-art gear (11x11, eight teeth), crisper than the font's tiny gear glyph. */
	public static final String[] ICON_GEAR = {
		"....###....",
		".##.###.##.",
		".#########.",
		"..#######..",
		"####...####",
		"####...####",
		"####...####",
		"..#######..",
		".#########.",
		".##.###.##.",
		"....###....",
	};

	/** Draws the given pixel mask ('#' = pixel, one GUI pixel each) centered instead of the label. */
	public StyledButton withPixelIcon(String[] rows) {
		this.pixelIcon = rows;
		return this;
	}

	/**
	 * Draws the label exactly as written. Normal text rendering treats the section sign as a formatting code and
	 * swallows it together with the next character, so labels that must show it literally use this.
	 */
	public StyledButton withRawLabel(String label) {
		this.rawLabel = label;
		return this;
	}

	public StyledButton setHighlighted(boolean highlighted) {
		this.highlighted = highlighted;
		return this;
	}

	@Override
	public void onPress(InputWithModifiers input) {
		if (this.active && this.onPressAction != null) {
			this.onPressAction.run();
		}
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		int x = this.getX();
		int y = this.getY();
		int w = this.getWidth();
		int h = this.getHeight();

		int bg;
		int border;
		if (!this.active) {
			bg = BG_DISABLED;
			border = BORDER_DISABLED;
		} else if (highlighted) {
			bg = 0x553B82F6;
			border = accentColor != 0 ? accentColor : BORDER_HOVER;
		} else if (this.isHoveredOrFocused()) {
			bg = BG_HOVER;
			border = accentColor != 0 ? accentColor : BORDER_HOVER;
		} else {
			bg = BG_NORMAL;
			border = accentColor != 0 ? (0xAA000000 | (accentColor & 0x00FFFFFF)) : BORDER_NORMAL;
		}

		graphics.fill(x, y, x + w, y + h, bg);
		graphics.fill(x, y, x + w, y + 1, border);
		graphics.fill(x, y + h - 1, x + w, y + h, border);
		graphics.fill(x, y, x + 1, y + h, border);
		graphics.fill(x + w - 1, y, x + w, y + h, border);

		Font font = Minecraft.getInstance().font;
		int textColor = this.active ? 0xFFF8FAFC : 0xFF64748B;
		int textY = y + (h - 8) / 2;
		if (pixelIcon != null) {
			int ih = pixelIcon.length;
			int iw = pixelIcon[0].length();
			int ix = x + (w - iw) / 2;
			int iy = y + (h - ih) / 2;
			int iconColor = this.active ? (this.isHoveredOrFocused() ? 0xFFFFFFFF : 0xFFCBD5E1) : 0xFF64748B;
			for (int r = 0; r < ih; r++) {
				String row = pixelIcon[r];
				int c = 0;
				while (c < row.length()) {
					if (row.charAt(c) != '#') { c++; continue; }
					int start = c;
					while (c < row.length() && row.charAt(c) == '#') c++;
					graphics.fill(ix + start, iy + r, ix + c, iy + r + 1, iconColor);
				}
			}
		} else if (rawLabel != null) {
			net.minecraft.util.FormattedCharSequence seq = net.minecraft.util.FormattedCharSequence.forward(rawLabel, net.minecraft.network.chat.Style.EMPTY);
			graphics.text(font, seq, x + (w - font.width(seq)) / 2, textY, textColor);
		} else {
			graphics.centeredText(font, this.getMessage(), x + w / 2, textY, textColor);
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
