package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Supplier;

/**
 * Non-interactive text widget, so labels live next to their controls instead of being drawn at
 * hand-computed offsets in a separate render pass. The text may be dynamic (e.g. validation errors).
 * Text that is too long takes a second line if the label is high enough, and is cut with "…" otherwise.
 */
public class TextLabel extends AbstractWidget {
	private final Supplier<Component> text;
	private final int color;
	private String help;

	public TextLabel(int x, int y, int width, int height, Component text, int color) {
		this(x, y, width, height, () -> text, color);
	}

	public TextLabel(int x, int y, int width, int height, Supplier<Component> text, int color) {
		super(x, y, width, height, Component.empty());
		this.text = text;
		this.color = color;
		this.active = false;
	}

	/** Tooltip in the format of {@link HelpText}. */
	public TextLabel withHelp(String help) {
		this.help = help;
		return this;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		Component t = text.get();
		if (t == null) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		String s = t.getString();
		int y = this.getY() + Math.max(0, (this.getHeight() - 8) / 2);
		if (font.width(t) <= this.getWidth()) {
			graphics.text(font, t, this.getX(), y, color);
		} else if (this.getHeight() >= 18 && lineBreak(font, s) > 0) {
			int end = lineBreak(font, s);
			int top = this.getY() + (this.getHeight() - 18) / 2;
			graphics.text(font, s.substring(0, end), this.getX(), top, color);
			graphics.text(font, FormBuilder.cut(font, s.substring(end + 1), this.getWidth()), this.getX(), top + 9, color);
		} else {
			graphics.text(font, font.plainSubstrByWidth(s, Math.max(8, this.getWidth() - font.width("…"))) + "…", this.getX(), y, color);
			if (help == null && this.isHovered()) graphics.setTooltipForNextFrame(font, font.split(t, 240), mouseX, mouseY);
		}
		if (help != null && this.isHovered()) HelpText.show(graphics, font, java.util.List.of(), help, mouseX, mouseY);
	}

	/** The last space with the text before it fitting in the label, or -1. */
	private int lineBreak(Font font, String s) {
		int end = s.lastIndexOf(' ');
		while (end > 0 && font.width(s.substring(0, end)) > this.getWidth()) end = s.lastIndexOf(' ', end - 1);
		return end;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return false;
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
	}
}
