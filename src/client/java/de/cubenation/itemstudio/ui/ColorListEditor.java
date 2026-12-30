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
 * Shows one swatch chip per colour (with its dye name and an × to remove it), a dropdown offering
 * the 16 dye firework colours with colour dots, and a button for any other colour. A click on a chip's square changes it.
 * The host screen must re-run {@code init()} after a change; picks from the dropdown do this automatically
 * (the picker returns to its parent), the × button calls the given {@code rebuild} runnable.
 */
public final class ColorListEditor {
	private static final int CHIP_H = 16;
	private static final int CHIP_GAP = 2;
	private static final int MIN_CHIP_W = 108;

	private ColorListEditor() {
	}

	/**
	 * Adds the widgets for one colour list to the form and advances the form below them.
	 *
	 * @param colors   current colours (not modified)
	 * @param onChange receives the new list after every change
	 * @param rebuild  re-inits the host screen (called after ×)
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

		if (colors.isEmpty()) {
			adder.accept(new TextLabel(x + 4, y, w - 4, 12, Component.literal("(no colours)"), COL_MUTED));
			y += 14;
		} else {
			int cols = Math.max(1, Math.min(4, (w + CHIP_GAP) / (MIN_CHIP_W + CHIP_GAP)));
			int chipW = (w - CHIP_GAP * (cols - 1)) / cols;
			for (int i = 0; i < colors.size(); i++) {
				int rgb = colors.getInt(i) & 0xFFFFFF;
				int idx = i;
				int cx = x + (i % cols) * (chipW + CHIP_GAP);
				int cy = y + (i / cols) * (CHIP_H + CHIP_GAP);
				ColorButton sw = ColorButton.picker(cx, cy + 2, 12, 12, title, () -> rgb, c -> {
					IntList next = new IntArrayList(colors);
					if (idx < next.size()) next.set(idx, c);
					onChange.accept(next);
				});
				sw.setTooltip(Tooltip.create(Component.literal(describe(rgb))));
				adder.accept(sw);
				adder.accept(new TextLabel(cx + 15, cy, chipW - 15 - 16, CHIP_H, Component.literal(shortName(rgb)), 0xFFE2E8F0));
				adder.accept(new StyledButton(cx + chipW - 14, cy + 1, 14, 14, Component.literal("×"), () -> {
					IntList next = new IntArrayList(colors);
					if (idx < next.size()) {
						next.removeInt(idx);
						onChange.accept(next);
						rebuild.run();
					}
				}, 0xFFF87171).withTooltipText("Remove " + describe(rgb)));
			}
			int rows = (colors.size() + cols - 1) / cols;
			y += rows * (CHIP_H + CHIP_GAP) + 2;
		}

		int addW = Math.max(70, Math.min(120, w * 2 / 5));
		List<RegistrySearchList.Entry> dyes = dyeOptions(DyeColor::getFireworkColor);
		java.util.function.Function<Integer, String> dyeId = rgb -> dyes.stream().map(RegistrySearchList.Entry::id).filter(id -> id.equals(hex(rgb))).findFirst().orElse("");
		adder.accept(FormBuilder.severalDropdown(font, x, y, addW, "Choose colours", dyes, "Dye colours…",
			colors.intStream().mapToObj(dyeId::apply).filter(id -> !id.isEmpty()).toList(), null, ids ->
				onChange.accept(new IntArrayList(Several.merge(new ArrayList<Integer>(colors), dyeId, ids, ColorListEditor::parseHex)))
		).withTooltipText("Choose any of the 16 dye colours (as used by firework stars)"));

		adder.accept(new StyledButton(x + addW + 4, y, Math.min(120, w - addW - 4), 18, Component.literal("+ Custom…"), () -> {
			net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
			int start = colors.isEmpty() ? 0xFF0000 : colors.getInt(colors.size() - 1);
			mc.gui.setScreen(new ColorPickerScreen(mc.gui.screen(), title, start, DyeColor::getFireworkColor, c -> {
				IntList next = new IntArrayList(colors);
				next.add(c);
				onChange.accept(next);
			}));
		}, 0xFF38BDF8).withTooltipText("Add any other colour"));
		y += 22;

		form.gap(y - form.y());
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
