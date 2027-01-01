package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Lays out labelled form rows (label on the left, control on the right; stacked when narrow).
 * Every control gets a visible label and a tooltip, numbers are validated with an inline error.
 */
public class FormBuilder {
	public static final int ROW_H = 22;
	/** Dropdowns with at most this many options can be changed with the mouse wheel. */
	public static final int WHEEL_MAX_OPTIONS = 40;

	private final Font font;
	private final Consumer<AbstractWidget> adder;
	private final int x;
	private final int width;
	private final int labelW;
	private final boolean stacked;
	private int y;

	public FormBuilder(Font font, Consumer<AbstractWidget> adder, int x, int y, int width) {
		this(font, adder, x, y, width, Math.min(130, Math.max(80, width * 2 / 5)));
	}

	public FormBuilder(Font font, Consumer<AbstractWidget> adder, int x, int y, int width, int labelW) {
		// a short label leaves enough room beside it in a narrow form, too
		this(font, adder, x, y, width, labelW, width < 230 && width - labelW < 138);
	}

	/** @param stacked labels above the fields instead of beside them */
	FormBuilder(Font font, Consumer<AbstractWidget> adder, int x, int y, int width, int labelW, boolean stacked) {
		this.font = font;
		this.adder = adder;
		this.x = x;
		this.y = y;
		this.width = width;
		this.stacked = stacked;
		this.labelW = stacked ? width : labelW;
	}

	/** The text, cut with "…" when it is wider than {@code maxWidth}. */
	/** Sets the text of an empty field, cut to its width: the game would draw it past the edge. */
	public static void hint(EditBox box, String text) {
		Font font = net.minecraft.client.Minecraft.getInstance().font;
		int room = box.getWidth() - 6;
		if (text.endsWith("…") && font.width(text) > room) text = text.substring(0, text.length() - 1);
		box.setHint(Component.literal(cut(font, text, room)).withStyle(ChatFormatting.DARK_GRAY));
	}

	public static String cut(Font font, String text, int maxWidth) {
		if (font.width(text) <= maxWidth) return text;
		return font.plainSubstrByWidth(text, Math.max(0, maxWidth - font.width("…"))) + "…";
	}

	public int y() {
		return y;
	}

	public int x() {
		return x;
	}

	public int width() {
		return width;
	}

	public Font font() {
		return font;
	}

	/** Adds widgets the same way the form does (e.g. into its scroll pane). */
	public Consumer<AbstractWidget> adder() {
		return adder;
	}

	public FormBuilder gap(int px) {
		y += px;
		return this;
	}

	/** Left edge of the controls beside the labels. */
	int controlX() {
		return stacked ? x : x + labelW + 6;
	}

	private int controlW() {
		return stacked ? width : width - labelW - 6;
	}

	/** Places the label and returns the y of the control. */
	private int beginRow(String label, String tooltip) {
		// Stacked (narrow) layout: label on its own line with a small gap above the control
		TextLabel l = new TextLabel(x, y, labelW, stacked ? 10 : 18, Component.literal(label), COL_LABEL);
		if (tooltip != null) {
			l.setTooltip(Tooltip.create(Component.literal(tooltip)));
		}
		adder.accept(l);
		if (stacked) {
			y += 13;
		}
		return y;
	}

	private void endRow() {
		y += ROW_H;
	}

	public FormBuilder heading(String text) {
		adder.accept(new TextLabel(x, y, width, 12, Component.literal(text), COL_HEADING));
		y += 14;
		return this;
	}

	public FormBuilder note(String text) {
		return note(text, COL_MUTED);
	}

	/** The heading of a column, for editors that place their fields as a table. */
	public static AbstractWidget columnLabel(int x, int y, int w, String text) {
		return new TextLabel(x, y, w, 10, Component.literal(text), COL_MUTED);
	}

	/** A note in amber: something does not work as it is set. */
	public FormBuilder warning(String text) {
		return note("⚠ " + text, StudioColors.COL_WARN);
	}

	private FormBuilder note(String text, int color) {
		List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(text), width);
		for (var line : lines) {
			StringBuilder sb = new StringBuilder();
			line.accept((idx, style, cp) -> {
				sb.appendCodePoint(cp);
				return true;
			});
			adder.accept(new TextLabel(x, y, width, 10, Component.literal(sb.toString()), color));
			y += 10;
		}
		y += 4;
		return this;
	}

	/** One line that never wraps; the details are in the tooltip, see {@link HelpText}. */
	public FormBuilder hint(String text, String help) {
		adder.accept(new TextLabel(x, y, width, 10, Component.literal(text), COL_MUTED).withHelp(help));
		y += 12;
		return this;
	}

	public FormBuilder dynamicNote(Supplier<Component> text) {
		adder.accept(new TextLabel(x, y, width, 10, text, COL_MUTED));
		y += 12;
		return this;
	}

	/**
	 * Number input with -/+ step buttons, clamped to [min, max]. Invalid input turns red and shows the reason
	 * instead of being silently ignored.
	 */
	public EditBox number(String label, String tooltip, double value, double min, double max, double step, boolean integer, DoubleConsumer onChange) {
		int cy = beginRow(label, tooltip);
		int cw = controlW();
		int btnW = 18;
		int fieldW = Math.max(40, Math.min(90, cw - (btnW + 2) * 2 - 4));
		int cx = controlX();
		EditBox box = new EditBox(font, cx, cy, fieldW, 18, Component.literal(label));
		box.setMaxLength(24);
		box.setValue(fmt(value, integer));
		if (tooltip != null) {
			box.setTooltip(Tooltip.create(Component.literal(tooltip + "\nRange: " + fmt(min, integer) + " – " + (max >= Integer.MAX_VALUE ? "∞" : fmt(max, integer)))));
		}
		String[] error = {null};
		box.setResponder(t -> {
			Double parsed = parse(t, integer);
			if (parsed == null) {
				error[0] = integer ? "whole number" : "number";
				box.setTextColor(COL_ERROR);
				return;
			}
			if (parsed < min || parsed > max) {
				error[0] = fmt(min, integer) + " – " + (max >= Integer.MAX_VALUE ? "∞" : fmt(max, integer));
				box.setTextColor(COL_ERROR);
				return;
			}
			error[0] = null;
			box.setTextColor(0xFFE0E0E0);
			onChange.accept(parsed);
		});
		adder.accept(box);
		int bx = cx + fieldW + 3;
		adder.accept(new StyledButton(bx, cy, btnW, 18, Component.literal("−"), () -> {
			Double cur = parse(box.getValue(), integer);
			double next = Math.max(min, (cur == null ? min : cur) - step);
			box.setValue(fmt(round(next), integer));
		}, 0xFFF87171).withTooltipText("−" + fmt(step, integer)));
		adder.accept(new StyledButton(bx + btnW + 2, cy, btnW, 18, Component.literal("+"), () -> {
			Double cur = parse(box.getValue(), integer);
			double next = Math.min(max, (cur == null ? min : cur) + step);
			box.setValue(fmt(round(next), integer));
		}, 0xFF4ADE80).withTooltipText("+" + fmt(step, integer)));
		int ex = bx + (btnW + 2) * 2 + 4;
		if (ex + 30 < x + width) {
			adder.accept(new TextLabel(ex, cy, x + width - ex, 18,
				() -> error[0] == null ? null : Component.literal("✗ " + error[0]), COL_ERROR));
		}
		endRow();
		return box;
	}

	public StyledButton toggle(String label, String tooltip, boolean value, Consumer<Boolean> onChange) {
		int cy = beginRow(label, tooltip);
		boolean[] state = {value};
		StyledButton[] holder = new StyledButton[1];
		holder[0] = new StyledButton(controlX(), cy, Math.min(90, controlW()), 18, onOff(value), () -> {
			state[0] = !state[0];
			holder[0].setMessage(onOff(state[0]));
			holder[0].setHighlighted(state[0]);
			onChange.accept(state[0]);
		}, 0xFF4ADE80).setHighlighted(value);
		if (tooltip != null) {
			holder[0].withTooltipText(tooltip);
		}
		adder.accept(holder[0]);
		endRow();
		return holder[0];
	}

	/** Dropdown that opens a searchable {@link PickerScreen}. */
	public StyledButton dropdown(String label, String tooltip, List<RegistrySearchList.Entry> options, String selectedId,
								 String displayValue, boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
		int cy = beginRow(label, tooltip);
		StyledButton btn = dropdownButton(font, controlX(), cy, controlW(), label, options, selectedId, displayValue, allowCustomId, onPick);
		if (tooltip != null) {
			btn.withTooltipText(tooltip);
		}
		adder.accept(btn);
		endRow();
		return btn;
	}

	/**
	 * Dropdown of presets for a value that can also be typed elsewhere: shows the preset that is set now or "Custom".
	 * {@code current} = id of that preset, "" for none. Run the result after the value was typed.
	 */
	public Runnable presets(String label, String tooltip, List<RegistrySearchList.Entry> options, java.util.function.Supplier<String> current,
							Consumer<RegistrySearchList.Entry> onPick) {
		java.util.function.IntSupplier index = () -> {
			String id = current.get();
			for (int i = 0; i < options.size(); i++) if (options.get(i).id().equals(id)) return i;
			return -1;
		};
		int cy = beginRow(label, tooltip);
		int w = controlW();
		StyledButton btn = new StyledButton(controlX(), cy, w, 18, Component.empty(),
			() -> PickerScreen.open("Select " + label.toLowerCase(java.util.Locale.ROOT), "Search…", options, current.get(), false, onPick), 0xFF38BDF8)
			.withDropdownArrow();
		btn.onWheel(dir -> {
			int at = index.getAsInt();
			int next = at + dir;
			if (at < 0 || next < 0 || next >= options.size()) return;
			onPick.accept(options.get(next));
			net.minecraft.client.gui.screens.Screen screen = net.minecraft.client.Minecraft.getInstance().gui.screen();
			if (screen != null) screen.resize(screen.width, screen.height);
		});
		if (tooltip != null) btn.withTooltipText(tooltip);
		Runnable refresh = () -> {
			int at = index.getAsInt();
			btn.setMessage(Component.literal(cut(font, at < 0 ? "Custom" : options.get(at).displayName(), w - 24)));
		};
		refresh.run();
		adder.accept(btn);
		endRow();
		return refresh;
	}

	/**
	 * Slot field: shows the chosen slots and opens the {@link SlotPickerScreen}. {@code multi} allows several slots;
	 * {@code allowed} limits the choice (null = all slots).
	 */
	public StyledButton slotPicker(String label, String tooltip, java.util.Set<String> selected, boolean multi,
								   java.util.Set<String> allowed, Consumer<java.util.Set<String>> onApply) {
		int cy = beginRow(label, tooltip);
		int w = controlW();
		String shown = SlotPickerScreen.summary(selected);
		String text = font.plainSubstrByWidth(shown, Math.max(10, w - 24));
		StyledButton btn = new StyledButton(controlX(), cy, w, 18, Component.literal(text + (text.length() < shown.length() ? "…" : "")),
			() -> SlotPickerScreen.open("Select " + label.toLowerCase(java.util.Locale.ROOT), selected, multi, allowed, onApply), 0xFF38BDF8)
			.withDropdownArrow();
		if (tooltip != null) {
			btn.withTooltipText(tooltip);
		}
		adder.accept(btn);
		endRow();
		return btn;
	}

	/**
	 * Picker button for an action such as "+ Add effect": it has no current value, so it never reacts to the mouse
	 * wheel (a wheel step must not add anything). Use {@link #dropdownButton} for buttons that show a value.
	 */
	public static StyledButton actionDropdown(Font font, int x, int y, int w, String title, List<RegistrySearchList.Entry> options,
											  String label, boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
		String text = font.plainSubstrByWidth(label, Math.max(10, w - 24));
		Component msg = Component.literal(text + (text.length() < label.length() ? "…" : ""));
		return new StyledButton(x, y, w, 18, msg, () -> PickerScreen.open(
			"Select " + title, "Search…", options, "", allowCustomId, onPick), 0xFF38BDF8).withDropdownArrow();
	}

	/** Button for a list: opens a picker in which any number of options can be chosen. See {@link PickerScreen#openSeveral}. */
	public static StyledButton severalDropdown(Font font, int x, int y, int w, String title, List<RegistrySearchList.Entry> options, String label,
											   java.util.Collection<String> chosen, java.util.function.Predicate<String> typed, Consumer<java.util.Set<String>> onApply) {
		return new StyledButton(x, y, w, 18, Component.literal(cut(font, label, Math.max(10, w - 24))),
			() -> PickerScreen.openSeveral(title, options, chosen, typed, onApply), 0xFF38BDF8).withDropdownArrow();
	}

	public static StyledButton dropdownButton(Font font, int x, int y, int w, String title, List<RegistrySearchList.Entry> options,
											  String selectedId, String displayValue, boolean allowCustomId,
											  Consumer<RegistrySearchList.Entry> onPick) {
		String shown = displayValue == null || displayValue.isBlank() ? "— choose —" : displayValue;
		String text = font.plainSubstrByWidth(shown, Math.max(10, w - 24));
		Component msg = Component.literal(text + (text.length() < shown.length() ? "…" : ""));
		StyledButton btn = new StyledButton(x, y, w, 18, msg, () -> PickerScreen.open(
			"Select " + title, "Search…", options, selectedId, allowCustomId, onPick), 0xFF38BDF8).withDropdownArrow();
		// Short value lists: the mouse wheel steps to the previous/next option directly (not for "+ Add…" buttons,
		// which have no current value, and not for huge registries where a wheel step would be meaningless).
		int idx = -1;
		for (int i = 0; i < options.size(); i++) {
			if (options.get(i).id().equals(selectedId)) {
				idx = i;
				break;
			}
		}
		if (idx >= 0 && options.size() > 1 && options.size() <= WHEEL_MAX_OPTIONS) {
			int current = idx;
			btn.onWheel(dir -> {
				int next = current + dir;
				if (next < 0 || next >= options.size()) {
					return;
				}
				onPick.accept(options.get(next));
				net.minecraft.client.gui.screens.Screen screen = net.minecraft.client.Minecraft.getInstance().gui.screen();
				if (screen != null) {
					screen.resize(screen.width, screen.height);
				}
			});
		}
		return btn;
	}

	public EditBox text(String label, String tooltip, String value, String hint, int maxLen, Consumer<String> onChange) {
		int cy = beginRow(label, tooltip);
		EditBox box = new EditBox(font, controlX(), cy, controlW(), 18, Component.literal(label));
		box.setMaxLength(maxLen);
		box.setValue(value == null ? "" : value);
		if (hint != null) {
			hint(box, hint);
		}
		if (tooltip != null) {
			box.setTooltip(Tooltip.create(Component.literal(tooltip)));
		}
		box.setResponder(onChange);
		adder.accept(box);
		endRow();
		return box;
	}

	/**
	 * Row for an RGB color: a hex field and a square in the color that opens the {@link ColorPickerScreen}.
	 *
	 * @param value     0xRRGGBB, or null for none
	 * @param emptyHint shown in the empty field; null if a color is needed
	 * @param ifEmpty   color of the square while there is none
	 * @param onChange  gets every valid color, or null when the field was emptied and may be empty
	 */
	public EditBox color(String label, String tooltip, Integer value, String emptyHint, java.util.function.IntSupplier ifEmpty, Consumer<Integer> onChange) {
		int cy = beginRow(label, tooltip);
		Integer[] now = {value};
		EditBox box = new EditBox(font, controlX(), cy, controlW() - 21, 18, Component.literal(label));
		box.setMaxLength(7);
		box.setValue(value == null ? "" : ColorListEditor.hex(value));
		hint(box, emptyHint == null ? "#RRGGBB" : emptyHint);
		if (tooltip != null) box.setTooltip(Tooltip.create(Component.literal(tooltip)));
		box.setResponder(t -> {
			Integer rgb = ColorListEditor.parseHex(t);
			boolean ok = rgb != null || emptyHint != null && t.isBlank();
			box.setTextColor(ok ? 0xFFE0E0E0 : COL_ERROR);
			if (!ok) return;
			now[0] = rgb;
			onChange.accept(rgb);
		});
		adder.accept(box);
		adder.accept(ColorButton.picker(controlX() + controlW() - 18, cy, 18, 18, label, () -> now[0] != null ? now[0] : ifEmpty.getAsInt(), onChange::accept));
		endRow();
		return box;
	}

	/**
	 * Text field for a plain string that may carry formatting (book title, author, …): the field plus a small
	 * "\u270e" button that opens Text Studio and writes the result back as section-sign codes.
	 */
	public EditBox formattedText(String label, String tooltip, String value, String hint, int maxLen,
								 TextCapabilities caps, Consumer<String> onChange) {
		int cy = beginRow(label, tooltip);
		int bw = 18;
		EditBox box = new EditBox(font, controlX(), cy, controlW() - bw - 2, 18, Component.literal(label));
		box.setMaxLength(maxLen);
		box.setValue(value == null ? "" : value);
		if (hint != null) {
			hint(box, hint);
		}
		if (tooltip != null) {
			box.setTooltip(Tooltip.create(Component.literal(tooltip)));
		}
		box.setResponder(onChange);
		adder.accept(box);
		adder.accept(TextStudioLink.plainStringButton(controlX() + controlW() - bw, cy, bw, 18, "\u270e",
			box::getValue, caps, maxLen, null, onChange));
		endRow();
		return box;
	}

	/**
	 * Row with an item stack: shows the item (its tooltip on hover). Clicking it opens an {@link ItemSlotScreen} with the
	 * usual slot controls (inventory, search, count); ✎ opens the stack in a nested inspector right away.
	 * {@code onChange} gets the new stack (EMPTY if cleared and {@code allowEmpty}).
	 */
	public StyledButton item(String label, String tooltip, net.minecraft.world.item.ItemStack current, int max, boolean allowEmpty,
							 Consumer<net.minecraft.world.item.ItemStack> onChange) {
		int cy = beginRow(label, tooltip);
		int w = controlW();
		boolean has = current != null && !current.isEmpty();
		int editW = has ? 20 : 0;
		String name = has ? current.getHoverName().getString() + (current.getCount() > 1 ? " ×" + current.getCount() : "") : "Empty — choose…";
		StyledButton btn = new StyledButton(controlX(), cy, w - editW, 18, Component.literal(cut(font, name, w - editW - 26)),
			() -> ItemSlotScreen.open(label, tooltip, current, max, allowEmpty, onChange), 0xFF38BDF8).withItem(current);
		if (!has && tooltip != null) btn.withTooltipText(tooltip);
		adder.accept(btn);
		if (has) {
			adder.accept(new StyledButton(controlX() + w - 18, cy, 18, 18, Component.literal("✎"),
				() -> StackDetails.edit(net.minecraft.client.Minecraft.getInstance().gui.screen(), current, label.toLowerCase(Locale.ROOT), onChange), 0xFF38BDF8)
				.withTooltipText("Edit this item’s components (name, enchantments, …) in a nested inspector"));
		}
		endRow();
		return btn;
	}

	/** Row with a button that shows the current value and opens an editor for it (e.g. Text Studio). */
	public StyledButton valueButton(String label, String tooltip, String value, int accent, Runnable onClick) {
		int cy = beginRow(label, tooltip);
		StyledButton btn = new StyledButton(controlX(), cy, controlW(), 18, Component.literal(cut(font, value, controlW() - 10)), onClick, accent);
		if (tooltip != null) {
			btn.withTooltipText(tooltip);
		}
		adder.accept(btn);
		endRow();
		return btn;
	}

	public StyledButton button(String text, String tooltip, int accent, Runnable action) {
		StyledButton b = new StyledButton(x, y, width, 20, Component.literal(text), action, accent);
		if (tooltip != null) {
			b.withTooltipText(tooltip);
		}
		adder.accept(b);
		y += 24;
		return b;
	}

	public static Component onOff(boolean v) {
		return Component.literal(v ? "ON" : "OFF").withStyle(v ? ChatFormatting.GREEN : ChatFormatting.RED);
	}

	public static String fmt(double v, boolean integer) {
		if (integer || Math.abs(v - Math.rint(v)) < 1e-9) {
			return Long.toString(Math.round(v));
		}
		return String.format(Locale.ROOT, "%.3f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	private static double round(double v) {
		return Math.round(v * 1000.0) / 1000.0;
	}

	private static Double parse(String t, boolean integer) {
		try {
			String s = t.trim().replace(',', '.');
			if (s.isEmpty()) {
				return null;
			}
			double d = integer ? Long.parseLong(s) : Double.parseDouble(s);
			return Double.isFinite(d) ? d : null;
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
