package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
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
 * Shows one swatch chip per colour (with its dye name and an × to remove it), a "+ Add colour" dropdown offering
 * the 16 dye firework colours with colour dots, and a {@code #RRGGBB} input for any custom colour.
 * The host screen must re-run {@code init()} after a change; picks from the dropdown do this automatically
 * (the picker returns to its parent), the × and hex "Add" buttons call the given {@code rebuild} runnable.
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
	 * @param rebuild  re-inits the host screen (called after × / hex add)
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
				Swatch sw = new Swatch(cx, cy + 2, 12, 12, rgb);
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
		adder.accept(FormBuilder.actionDropdown(font, x, y, addW, "colour", dyeOptions(), "+ Add colour", false, e -> {
			Integer rgb = parseHex(e.id());
			if (rgb != null) {
				IntList next = new IntArrayList(colors);
				next.add(rgb.intValue());
				onChange.accept(next);
			}
		}).withTooltipText("Add one of the 16 dye colours (as used by firework stars)"));

		int boxX = x + addW + 4;
		int addBtnW = 30;
		int boxW = Math.max(40, w - addW - 4 - addBtnW - 2);
		EditBox hex = new EditBox(font, boxX, y, boxW, 18, Component.literal("Custom colour"));
		hex.setMaxLength(7);
		hex.setHint(Component.literal("#RRGGBB").withStyle(ChatFormatting.DARK_GRAY));
		hex.setTooltip(Tooltip.create(Component.literal("Custom colour as hex, e.g. #FF8800, then press Add")));
		hex.setResponder(t -> hex.setTextColor(t.isBlank() || parseHex(t) != null ? 0xFFE0E0E0 : COL_ERROR));
		adder.accept(hex);
		adder.accept(new StyledButton(boxX + boxW + 2, y, addBtnW, 18, Component.literal("Add"), () -> {
			Integer rgb = parseHex(hex.getValue());
			if (rgb == null) {
				hex.setTextColor(COL_ERROR);
				return;
			}
			IntList next = new IntArrayList(colors);
			next.add(rgb.intValue());
			onChange.accept(next);
			rebuild.run();
		}, 0xFF4ADE80).withTooltipText("Add the typed #RRGGBB colour"));
		y += 22;

		form.gap(y - form.y());
	}

	/** The 16 dye firework colours as dropdown entries with colour dots; ids are "#RRGGBB". */
	public static List<RegistrySearchList.Entry> dyeOptions() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (DyeColor dc : DyeColor.values()) {
			int rgb = dc.getFireworkColor() & 0xFFFFFF;
			out.add(RegistrySearchList.Entry.ofColor(hex(rgb), Choices.pretty(dc.getSerializedName()) + "  " + hex(rgb), rgb));
		}
		return out;
	}

	public static String hex(int rgb) {
		return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
	}

	/** Dye name if the colour is a vanilla firework colour, otherwise the hex code. */
	public static String shortName(int rgb) {
		DyeColor dc = DyeColor.byFireworkColor(rgb & 0xFFFFFF);
		return dc != null ? Choices.pretty(dc.getSerializedName()) : hex(rgb);
	}

	public static String describe(int rgb) {
		DyeColor dc = DyeColor.byFireworkColor(rgb & 0xFFFFFF);
		return dc != null ? Choices.pretty(dc.getSerializedName()) + " (" + hex(rgb) + ")" : "Custom " + hex(rgb);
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

	/** Small filled colour square. */
	public static final class Swatch extends AbstractWidget {
		private final int rgb;

		public Swatch(int x, int y, int w, int h, int rgb) {
			super(x, y, w, h, Component.empty());
			this.rgb = rgb & 0xFFFFFF;
			this.active = false;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			int x = getX();
			int y = getY();
			graphics.fill(x, y, x + getWidth(), y + getHeight(), 0xFF0F172A);
			graphics.fill(x + 1, y + 1, x + getWidth() - 1, y + getHeight() - 1, 0xFF000000 | rgb);
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			return false;
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
		}
	}
}
