package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Short, styled help tooltips instead of a wall of text. The text is written in a tiny format, one line each:
 * <ul>
 *   <li>{@code ## Heading}: a section title (with a gap above, except at the start)</li>
 *   <li>{@code Key: what it does}: the key or action highlighted, the description grey</li>
 *   <li>anything else: a plain grey line</li>
 * </ul>
 * In sections of short lines the descriptions are lined up in a column of their own.
 */
public final class HelpText {
	private static final int HEADING = 0xFF7DD3FC;
	private static final int KEY = 0xFFFDE68A;
	private static final int TEXT = 0xFFCBD5E1;

	/** Widest line that still fits a vanilla tooltip. */
	private static final int COLUMNS_W = 170;

	private HelpText() {
	}

	/** The paragraphs, styled (each one starts a new line). */
	public static List<Component> parts(String text) {
		List<Component> out = new ArrayList<>();
		String[] all = text.split("\n");
		int column = 0;
		for (int n = 0; n < all.length; n++) {
			String line = all[n];
			if (n == 0 || line.startsWith("## ")) column = column(all, line.startsWith("## ") ? n + 1 : n);
			if (line.startsWith("## ")) {
				if (!out.isEmpty()) out.add(Component.empty());
				out.add(Component.literal(line.substring(3)).withStyle(Style.EMPTY.withColor(HEADING).withBold(true)));
				continue;
			}
			int colon = colon(line);
			if (colon > 0) {
				MutableComponent c = Component.literal(line.substring(0, colon)).withStyle(Style.EMPTY.withColor(KEY));
				out.add(c.append(gap(font().width(line.substring(0, colon)), column).append(line.substring(colon + 2)).withStyle(Style.EMPTY.withColor(TEXT))));
			} else {
				out.add(Component.literal(line).withStyle(Style.EMPTY.withColor(TEXT)));
			}
		}
		return out;
	}

	/** End of the key of a line, or -1. */
	private static int colon(String line) {
		int colon = line.indexOf(": ");
		return colon <= 28 ? colon : -1;
	}

	private static Font font() {
		return net.minecraft.client.Minecraft.getInstance().font;
	}

	/** Where the descriptions of the section starting at this line begin, or 0 if they are too long for a column. */
	private static int column(String[] lines, int from) {
		int keys = 0;
		int texts = 0;
		int count = 0;
		for (int i = from; i < lines.length && !lines[i].startsWith("## "); i++) {
			int colon = colon(lines[i]);
			if (colon <= 0) continue;
			count++;
			keys = Math.max(keys, font().width(lines[i].substring(0, colon)));
			texts = Math.max(texts, font().width(lines[i].substring(colon + 2)));
		}
		// at least 12 px: every width from there on can be made of the two kinds of spaces
		return count > 1 && keys + 12 + texts <= COLUMNS_W ? keys + 12 : 0;
	}

	/** Spaces (4 px, bold ones 5 px) from the end of the key to the column. */
	private static MutableComponent gap(int key, int column) {
		int width = column - key;
		if (width < 12) return Component.literal("  ");
		int bold = width % 4;
		return Component.literal(" ".repeat((width - bold * 5) / 4)).append(Component.literal(" ".repeat(bold)).withStyle(Style.EMPTY.withBold(true)));
	}

	/** As one component with line breaks (for {@link StyledButton#withTooltipComponent}). */
	public static Component component(String text) {
		MutableComponent all = Component.empty();
		List<Component> parts = parts(text);
		for (int i = 0; i < parts.size(); i++) {
			if (i > 0) all.append("\n");
			all.append(parts.get(i));
		}
		return all;
	}

	/** Wrapped lines for a tooltip the mod draws itself. */
	public static List<FormattedCharSequence> lines(Font font, String text, int width) {
		return TooltipFit.split(font, parts(text), width);
	}
}
