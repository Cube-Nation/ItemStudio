package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/**
 * Sleek, flat dark-UI button matching Item Studio's modern translucent panel aesthetic.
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

	private String help;

	/** Tooltip in the format of {@link HelpText}, with drawn keys and mice. */
	public StyledButton withHelp(String help) {
		this.help = help;
		return this;
	}

	/** Under the mouse, or reached with the keyboard: a click with the mouse alone doesn't leave a widget lit. */
	static boolean lit(net.minecraft.client.gui.components.AbstractWidget widget) {
		return widget.isHovered() || widget.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
	}

	private boolean controlsIcon;

	/** The mouse icon that lists the controls while hovered, as next to inventories: there is nothing to click. */
	public StyledButton asControlsIcon() {
		this.controlsIcon = true;
		return this;
	}

	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		return !controlsIcon && super.mouseClicked(event, doubleClick);
	}

	@Override
	public net.minecraft.client.gui.ComponentPath nextFocusPath(net.minecraft.client.gui.navigation.FocusNavigationEvent event) {
		return controlsIcon ? null : super.nextFocusPath(event);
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

	/** Small pixel-art funnel (filter). */
	public static final String[] ICON_FILTER = {
		"#########",
		".#######.",
		"..#####..",
		"...###...",
		"...###...",
		"...###...",
		"...##....",
	};

	/** Small pixel-art cross (close / clear). */
	public static final String[] ICON_CLOSE = {
		"#.....#",
		".#...#.",
		"..#.#..",
		"...#...",
		"..#.#..",
		".#...#.",
		"#.....#",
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

	/** Small chevron, drawn as pixels at the right edge of dropdown buttons. */
	private static final String[] ICON_CHEVRON = {
		"##...##",
		".##.##.",
		"..###..",
		"...#...",
	};
	private boolean dropdownArrow;

	/** Marks the button as a dropdown: a chevron sits at the right edge behind a thin divider. */
	public StyledButton withDropdownArrow() {
		this.dropdownArrow = true;
		return this;
	}

	private net.minecraft.world.item.ItemStack itemIcon;
	/** The item is only an icon: no item tooltip, and centered when the button has no label. */
	private boolean iconOnly;

	/** Draws the item as the button's icon (centered without a label), keeping the button's own tooltip. */
	public StyledButton withItemIcon(net.minecraft.world.item.ItemStack stack) {
		withItem(stack);
		this.iconOnly = true;
		return this;
	}

	/** Draws the item at the left edge (label moves right) and shows its tooltip while hovered. */
	public StyledButton withItem(net.minecraft.world.item.ItemStack stack) {
		this.itemIcon = stack == null || stack.isEmpty() ? null : stack;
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

	private Component tooltipAbove;

	/**
	 * Tooltip shown above the button instead of at the mouse (for buttons right above content the tooltip
	 * should not cover, e.g. a gradient bar). Wrapped at 220 px.
	 */
	public StyledButton withTooltipAbove(Component text) {
		this.tooltipAbove = text;
		this.setTooltip(null);
		return this;
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (tooltipAbove != null && this.isHovered()) {
			Font f = Minecraft.getInstance().font;
			int bx = this.getX(), by = this.getY();
			graphics.setTooltipForNextFrame(f, TooltipFit.split(f, tooltipAbove, 220), (screenW, screenH, mx, my, tw, th) ->
				new org.joml.Vector2i(Math.max(4, Math.min(bx, screenW - tw - 4)), Math.max(4, by - th - 6)), mouseX, mouseY, false);
		}
		if (help != null && this.isHovered()) HelpText.show(graphics, Minecraft.getInstance().font, java.util.List.of(), help, mouseX, mouseY);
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
		} else if (lit(this)) {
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
		int iconColor = this.active ? (lit(this) ? 0xFFFFFFFF : 0xFFCBD5E1) : 0xFF64748B;
		if (dropdownArrow) {
			// label area ends before the divider; chevron centered in the 14 px on the right
			int divX = x + w - 15;
			graphics.fill(divX, y + 4, divX + 1, y + h - 4, 0x40FFFFFF);
			int cw = ICON_CHEVRON[0].length();
			drawPixels(graphics, ICON_CHEVRON, divX + 1 + (14 - cw) / 2, y + (h - ICON_CHEVRON.length) / 2,
				this.active ? (lit(this) ? 0xFFFFFFFF : 0xFF94A3B8) : 0xFF64748B);
			w -= 15;
		}
		if (itemIcon != null) {
			boolean centered = iconOnly && this.getMessage().getString().isEmpty();
			int iconX = centered ? x + (w - 16) / 2 : x + 2, iconY = y + (h - 16) / 2;
			graphics.item(itemIcon, iconX, iconY);
			// the durability bar, but no count: the form has its own field for it
			graphics.itemDecorations(font, itemIcon, iconX, iconY, "");
			if (this.isHovered() && !iconOnly) graphics.setTooltipForNextFrame(font, itemIcon, mouseX, mouseY);
			x += 18;
			w -= 18;
		}
		if (controlsIcon) {
			de.cubenation.itemstudio.ContainerTools.controlsIcon(graphics, x + (w - 16) / 2, y + (h - 16) / 2);
		} else if (pixelIcon != null) {
			drawPixels(graphics, pixelIcon, x + (w - pixelIcon[0].length()) / 2, y + (h - pixelIcon.length) / 2, iconColor);
		} else if (rawLabel != null) {
			net.minecraft.util.FormattedCharSequence seq = net.minecraft.util.FormattedCharSequence.forward(rawLabel, net.minecraft.network.chat.Style.EMPTY);
			graphics.text(font, seq, x + (w - font.width(seq)) / 2, textY, textColor);
		} else if (font.width(this.getMessage()) > w - 6 && w > 16) {
			// Label wider than the button (narrow windows): cut it with "…" instead of drawing over the neighbors
			int ellipsisW = font.width("…");
			net.minecraft.network.chat.FormattedText cut = font.substrByWidth(this.getMessage(), w - 6 - ellipsisW);
			net.minecraft.util.FormattedCharSequence seq = net.minecraft.locale.Language.getInstance().getVisualOrder(
				net.minecraft.network.chat.FormattedText.composite(cut, net.minecraft.network.chat.FormattedText.of("…")));
			graphics.text(font, seq, x + (w - font.width(seq)) / 2, textY, textColor);
		} else {
			graphics.centeredText(font, this.getMessage(), x + w / 2, textY, textColor);
		}
	}

	/** Draws a pixel mask ('#' = one GUI pixel), merging runs into single fills. */
	private static void drawPixels(GuiGraphicsExtractor graphics, String[] rows, int ix, int iy, int color) {
		for (int r = 0; r < rows.length; r++) {
			String row = rows[r];
			int c = 0;
			while (c < row.length()) {
				if (row.charAt(c) != '#') { c++; continue; }
				int start = c;
				while (c < row.length() && row.charAt(c) == '#') c++;
				graphics.fill(ix + start, iy + r, ix + c, iy + r + 1, color);
			}
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
