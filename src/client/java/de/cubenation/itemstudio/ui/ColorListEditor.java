package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Reusable editor for a list of RGB colours (firework colours, fade colours, ...) inside a studio screen.
 * <p>
 * Shows a dropdown offering the 16 dye firework colours with colour dots, a button for any other colour, and below
 * them one square per colour, side by side, so that long lists stay short (name in the tooltip). A click on a square changes the colour, a right-click removes it.
 * The host screen must re-run {@code init()} after a change; picks from the dropdown do this automatically
 * (the picker returns to its parent), the right-click calls the given {@code rebuild} runnable.
 */
public final class ColorListEditor {
	private static final int GAP = 2;

	private ColorListEditor() {
	}

	/**
	 * Adds the widgets for one colour list to the form and advances the form below them.
	 *
	 * @param colors   current colours (not modified)
	 * @param onChange receives the new list after every change
	 * @param rebuild  re-inits the host screen (called after removing a colour)
	 */
	public static void build(FormBuilder form, Font font, Consumer<AbstractWidget> adder, String title, String tooltip,
							 IntList colors, Consumer<IntList> onChange, Runnable rebuild) {
		int x = form.x();
		int w = form.width();
		int y = form.y();

		TextLabel heading = new TextLabel(x, y, w, 12, Component.literal(title + " (" + colors.size() + ")"), COL_HEADING);
		if (tooltip != null) {
			heading.setTooltip(Tooltip.create(Component.literal(tooltip)));
		}
		adder.accept(heading);
		y += 14;

		// above the list, so that they stay in place while colours are added
		boolean narrow = w < 150;
		int addW = narrow ? w / 2 - 2 : Math.max(70, Math.min(120, w * 2 / 5));
		List<RegistrySearchList.Entry> dyes = dyeOptions(DyeColor::getFireworkColor);
		java.util.function.Function<Integer, String> dyeId = rgb -> dyes.stream().map(RegistrySearchList.Entry::id).filter(id -> id.equals(hex(rgb))).findFirst().orElse("");
		adder.accept(FormBuilder.severalDropdown(font, x, y, addW, "Choose colours", dyes, narrow ? "Dyes…" : "Dye colours…",
			colors.intStream().mapToObj(dyeId::apply).filter(id -> !id.isEmpty()).toList(), null, ids ->
				onChange.accept(new IntArrayList(Several.merge(new ArrayList<Integer>(colors), dyeId, ids, ColorListEditor::parseHex)))
		).withTooltipText("Choose any of the 16 dye colours (as used by firework stars)"));

		adder.accept(new StyledButton(x + addW + 4, y, Math.min(120, w - addW - 4), 18, Component.literal(narrow ? "+ Custom" : "+ Custom…"), () -> {
			net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
			int start = colors.isEmpty() ? 0xFF0000 : colors.getInt(colors.size() - 1);
			mc.gui.setScreen(new ColorPickerScreen(mc.gui.screen(), title, start, DyeColor::getFireworkColor, c -> {
				IntList next = new IntArrayList(colors);
				next.add(c);
				onChange.accept(next);
			}));
		}, 0xFF38BDF8).withTooltipText("Add any other colour"));
		y += 22;

		if (colors.isEmpty()) {
			adder.accept(new TextLabel(x + 4, y, w - 4, 12, Component.literal("(no colours)"), COL_MUTED));
			y += 14;
		} else {
			int size = narrow ? 14 : 18;
			int cols = Math.max(1, (w + GAP) / (size + GAP));
			for (int i = 0; i < colors.size(); i++) {
				int rgb = colors.getInt(i) & 0xFFFFFF;
				int idx = i;
				ColorButton square = ColorButton.picker(x + (i % cols) * (size + GAP), y + (i / cols) * (size + GAP), size, size, title, () -> rgb, c -> {
					IntList next = new IntArrayList(colors);
					if (idx < next.size()) next.set(idx, c);
					onChange.accept(next);
				}).onRightClick(() -> {
					IntList next = new IntArrayList(colors);
					if (idx < next.size()) {
						next.removeInt(idx);
						onChange.accept(next);
						rebuild.run();
					}
				});
				adder.accept(square.withHelp("## " + describe(rgb) + "\nClick: change\nRight-click: remove"));
			}
			int rows = (colors.size() + cols - 1) / cols;
			y += rows * (size + GAP) + 2;
		}

		form.gap(y + 2 - form.y());
	}

	/** The 16 dyes with their colour hex as id; {@code color} = which of their colours counts (fireworks, leather …). */
	public static List<RegistrySearchList.Entry> dyeOptions(java.util.function.ToIntFunction<DyeColor> color) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (DyeColor dc : DyeColor.values()) {
			int rgb = color.applyAsInt(dc) & 0xFFFFFF;
			out.add(RegistrySearchList.Entry.ofColor(hex(rgb), Choices.name(dc) + "  " + hex(rgb), rgb));
		}
		return out;
	}

	public static String hex(int rgb) {
		return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
	}

	/** Dye name if the colour is a vanilla firework colour, otherwise the hex code. */
	public static String shortName(int rgb) {
		DyeColor dc = DyeColor.byFireworkColor(rgb & 0xFFFFFF);
		return dc != null ? Choices.name(dc) : hex(rgb);
	}

	public static String describe(int rgb) {
		DyeColor dc = DyeColor.byFireworkColor(rgb & 0xFFFFFF);
		return dc != null ? Choices.name(dc) + " (" + hex(rgb) + ")" : "Custom " + hex(rgb);
	}

	/** Comma-separated short names, e.g. "Red, Blue, #FF8800". */
	public static String join(IntList colors) {
		if (colors.isEmpty()) {
			return "none";
		}
		List<String> names = new ArrayList<>();
		for (int i = 0; i < colors.size(); i++) {
			names.add(shortName(colors.getInt(i)));
		}
		return String.join(", ", names);
	}

	/** Parses "#RRGGBB", "RRGGBB" or "0xRRGGBB"; null when invalid. */
	public static Integer parseHex(String text) {
		if (text == null) {
			return null;
		}
		String s = text.trim();
		if (s.startsWith("#")) {
			s = s.substring(1);
		} else if (s.startsWith("0x") || s.startsWith("0X")) {
			s = s.substring(2);
		}
		if (s.length() != 6) {
			return null;
		}
		try {
			return Integer.parseInt(s, 16) & 0xFFFFFF;
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
