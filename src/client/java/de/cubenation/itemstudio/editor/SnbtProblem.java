package de.cubenation.itemstudio.editor;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.HelpText;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * What is wrong with an SNBT text, in words and (for syntax errors) where. Drawn as a short status text whose pop-out
 * holds the whole message and the place; {@link FastMultiLineEditBox#setProblem} marks the place in the text.
 *
 * @param pos index in the text, -1 if the text can be read but its content does not fit
 */
public record SnbtProblem(String message, String text, int pos) {
	private static final int RED = 0xFFF87171;

	/** @param otherwise the codec's message, used if the syntax is fine */
	public static SnbtProblem of(String text, String otherwise) {
		if (text.isBlank()) return new SnbtProblem("Nothing entered", text, -1);
		try {
			TagParser.create(NbtOps.INSTANCE).parseFully(text);
		} catch (CommandSyntaxException e) {
			String m = HelpText.english(e.getRawMessage()).replaceFirst("^Expected literal (.+)$", "Expected '$1'").replace("''", "'");
			int pos = Math.max(0, Math.min(text.length(), e.getCursor()));
			// after a complete value the game only names the first of many possible signs, the decimal point
			if (m.equals("Expected '.'")) m = pos >= text.stripTrailing().length() ? "Closing bracket missing" : "Expected ',' or a closing bracket";
			return new SnbtProblem(m, text, pos);
		} catch (RuntimeException e) {
			// the codec's message then
		}
		return new SnbtProblem(ComponentCodecHelper.shortError(otherwise), text, -1);
	}

	private int lineStart() {
		return pos <= 0 ? 0 : text.lastIndexOf('\n', pos - 1) + 1;
	}

	/** One line: "Expected ':' (line 2, column 5)"; the message first, it is what counts if there is little room. */
	public String summary() {
		if (pos < 0) return message;
		if (text.indexOf('\n') < 0) return message + " (column " + (pos + 1) + ")";
		return message + " (line " + (text.substring(0, pos).chars().filter(c -> c == '\n').count() + 1) + ", column " + (pos - lineStart() + 1) + ")";
	}

	/** Draws the summary in at most this many lines; under the mouse a pop-out shows everything. */
	public void draw(GuiGraphicsExtractor g, Font font, int x, int y, int width, int lines, int mouseX, int mouseY) {
		List<String> shown = new ArrayList<>();
		String rest = "✗ " + summary();
		while (shown.size() < lines - 1 && font.width(rest) > width) {
			String part = font.plainSubstrByWidth(rest, width);
			int space = part.lastIndexOf(' ');
			if (space > 2) part = part.substring(0, space);
			shown.add(part);
			rest = rest.substring(part.length()).stripLeading();
		}
		shown.add(FormBuilder.cut(font, rest, width));
		for (int i = 0; i < shown.size(); i++) g.text(font, shown.get(i), x, y + i * 9, RED);
		if (mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + shown.size() * 9) popOut(g, font, mouseX, mouseY);
	}

	private void popOut(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
		List<FormattedCharSequence> out = new ArrayList<>(font.split(Component.literal(summary()).withColor(RED), 240));
		if (pos >= 0) {
			int end = text.indexOf('\n', pos);
			if (end < 0) end = text.length();
			// the text around the place, the wrong character red and underlined
			int from = Math.max(lineStart(), pos - 18), to = Math.min(end, pos + 14);
			String wrong = pos < to ? text.substring(pos, pos + 1) : " ";
			out.add(FormattedCharSequence.EMPTY);
			out.add(Component.literal((from > lineStart() ? "…" : "") + text.substring(from, pos)).withColor(0xE2E8F0)
				.append(Component.literal(wrong).withStyle(s -> s.withColor(RED & 0xFFFFFF).withUnderlined(true)))
				.append(Component.literal(pos < to ? text.substring(pos + 1, to) + (to < end ? "…" : "") : "")).getVisualOrderText());
		}
		g.setTooltipForNextFrame(font, out, mouseX, mouseY);
	}
}
