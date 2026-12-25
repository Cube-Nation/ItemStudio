package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Wraps tooltip text so it fits on the screen: at the usual width when it is short enough, wider (up to the screen
 * width) when the lines would run off the top or bottom. Used for every widget tooltip (see TooltipMixin) and for the
 * tooltips the mod draws itself.
 */
public final class TooltipFit {
	/** Height of one line plus the tooltip frame. */
	private static final int LINE = 10;
	private static final int FRAME = 8;

	private TooltipFit() {
	}

	/** Lines of {@code text}, wrapped at {@code width} or wider if they would not fit the screen height. */
	public static List<FormattedCharSequence> split(Font font, FormattedText text, int width) {
		return split(font, List.of(text), width);
	}

	/** Several paragraphs (each starts a new line), as for a text with "\n". */
	public static List<FormattedCharSequence> split(Font font, List<? extends FormattedText> parts, int width) {
		Minecraft mc = Minecraft.getInstance();
		int screenH = mc.getWindow().getGuiScaledHeight();
		int screenW = mc.getWindow().getGuiScaledWidth();
		int maxW = Math.max(width, screenW - 24);
		int w = width;
		while (true) {
			List<FormattedCharSequence> lines = new ArrayList<>();
			for (FormattedText p : parts) lines.addAll(font.split(p, w));
			if (lines.size() * LINE + FRAME <= screenH - 8 || w >= maxW) return lines;
			w = Math.min(maxW, w + 40);
		}
	}

	/** A plain text whose "\n" start new lines. */
	public static List<FormattedCharSequence> split(Font font, String text, int width) {
		List<Component> parts = new ArrayList<>();
		for (String p : text.split("\n", -1)) parts.add(Component.literal(p));
		return split(font, parts, width);
	}
}
