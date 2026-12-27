package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Popup for choosing equipment slots, laid out like a body: head on top, main hand | chest | off hand, then
 * body | legs | saddle, feet at the bottom. Slot ids are the serialized names of {@code EquipmentSlot}, so the same
 * popup serves every slot field. Multi mode toggles slots and offers quick picks (either hand, any armor, any slot);
 * single mode applies the clicked slot at once.
 */
public class SlotPickerScreen extends PopupScreen {
	public static final List<String> ALL = List.of("mainhand", "offhand", "head", "chest", "legs", "feet", "body", "saddle");
	private static final List<String> HANDS = List.of("mainhand", "offhand");
	private static final List<String> ARMOR = List.of("head", "chest", "legs", "feet");

	/** Grid cell (row, column) of each slot. */
	private static final String[][] GRID = {
		{null, "head", null},
		{"mainhand", "chest", "offhand"},
		{"body", "legs", "saddle"},
		{null, "feet", null},
	};

	private final boolean multi;
	private final Set<String> allowed;
	private final Set<String> selected;
	private final Consumer<Set<String>> onApply;

	private int resultY;

	public SlotPickerScreen(Screen parent, String title, Set<String> initial, boolean multi, Set<String> allowed,
							Consumer<Set<String>> onApply) {
		super(parent, Component.literal(title));
		this.multi = multi;
		this.allowed = allowed == null ? new LinkedHashSet<>(ALL) : allowed;
		this.selected = new LinkedHashSet<>(initial);
		this.onApply = onApply;
	}

	/** Opens the picker on top of the currently open screen. */
	public static void open(String title, Set<String> initial, boolean multi, Set<String> allowed, Consumer<Set<String>> onApply) {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(new SlotPickerScreen(mc.gui.screen(), title, initial, multi, allowed, onApply));
	}

	// ---------------------------------------------------------------- slot model

	public static String label(String id) {
		return switch (id) {
			case "mainhand" -> "Main hand";
			case "offhand" -> "Off hand";
			case "head" -> "Head";
			case "chest" -> "Chest";
			case "legs" -> "Legs";
			case "feet" -> "Feet";
			case "body" -> "Body";
			case "saddle" -> "Saddle";
			case "hand" -> "Either hand";
			case "armor" -> "Any armor";
			case "any" -> "Any slot";
			default -> id;
		};
	}

	/** The single slots a slot id covers ("hand" = both hands, "armor" = the four armor slots, "any" = all). */
	public static Set<String> expand(String id) {
		return switch (id) {
			case "hand" -> new LinkedHashSet<>(HANDS);
			case "armor" -> new LinkedHashSet<>(ARMOR);
			case "any" -> new LinkedHashSet<>(ALL);
			default -> new LinkedHashSet<>(List.of(id));
		};
	}

	/** The fewest slot ids that cover exactly these slots: both hands become "hand", the four armor slots "armor", all of them "any". */
	public static List<String> groups(Set<String> slots) {
		List<String> out = new ArrayList<>();
		if (slots.containsAll(ALL)) {
			out.add("any");
			return out;
		}
		if (slots.containsAll(HANDS)) {
			out.add("hand");
		} else {
			HANDS.stream().filter(slots::contains).forEach(out::add);
		}
		if (slots.containsAll(ARMOR)) {
			out.add("armor");
		} else {
			ARMOR.stream().filter(slots::contains).forEach(out::add);
		}
		out.add("body");
		out.add("saddle");
		out.removeIf(g -> (g.equals("body") || g.equals("saddle")) && !slots.contains(g));
		return out;
	}

	/** Short text for a field showing these slots, e.g. "Either hand, Head". */
	public static String summary(Set<String> slots) {
		List<String> parts = new ArrayList<>();
		for (String g : groups(slots)) parts.add(label(g));
		return parts.isEmpty() ? "— choose —" : String.join(", ", parts);
	}

	/** Why a slot can't be chosen: a limited choice is always the armor of a player. */
	private static String whyNot(String id) {
		return switch (id) {
			case "mainhand" -> "Every item can be held here anyway.";
			case "offhand" -> "Every item can be held here anyway. To equip it here with a right-click, like a shield, use the Equippable Studio.";
			case "body" -> "Only for animals, such as horse armor. Use the Equippable Studio for it.";
			case "saddle" -> "Only for animals you can ride. Use the Equippable Studio for it.";
			default -> "Not possible here.";
		};
	}

	// ---------------------------------------------------------------- layout

	@Override
	protected void init() {
		this.clearWidgets();
		int rows = GRID.length;
		int gap = 4;
		int tileW = Math.max(64, Math.min(96, (this.width - 60) / 3));
		int fixed = 18 + (multi ? 24 : 0) + (multi ? 22 : 8) + 26 + 12;
		int tileH = Math.max(16, Math.min(24, (this.height - 24 - fixed - (rows - 1) * gap) / rows));
		layoutPanel(tileW * 3 + gap * 2 + 24, fixed + rows * tileH + (rows - 1) * gap);

		int cy = py + 22;
		if (multi) {
			String[][] chips = {{"Either hand", "hand"}, {"Any armor", "armor"}, {"Any slot", "any"}, {"Clear", ""}};
			int cw = (pw - 16 - gap * 3) / 4;
			for (int i = 0; i < chips.length; i++) {
				String id = chips[i][1];
				Set<String> set = id.isEmpty() ? new LinkedHashSet<>() : expand(id);
				StyledButton chip = new StyledButton(px + 8 + i * (cw + gap), cy, cw, 18, Component.literal(chips[i][0]), () -> {
					selected.clear();
					selected.addAll(set);
					this.init();
				}).setHighlighted(!set.isEmpty() && selected.equals(set));
				this.addRenderableWidget(chip);
			}
			cy += 24;
		}
		int gridX = px + (pw - (tileW * 3 + gap * 2)) / 2;
		for (int r = 0; r < rows; r++) {
			for (int c = 0; c < 3; c++) {
				String id = GRID[r][c];
				if (id == null) continue;
				StyledButton b = new StyledButton(gridX + c * (tileW + gap), cy + r * (tileH + gap), tileW, tileH,
					Component.literal(label(id)), () -> pick(id)).setHighlighted(selected.contains(id));
				b.active = allowed.contains(id);
				b.withTooltipText(b.active ? id : id + "\n" + whyNot(id));
				this.addRenderableWidget(b);
			}
		}
		resultY = cy + rows * tileH + (rows - 1) * gap + 6;

		int by = py + ph - 24;
		this.addRenderableWidget(new StyledButton(px + pw - 78, by, 70, 18, Component.literal("Cancel"), this::onClose));
		if (multi) {
			StyledButton apply = new StyledButton(px + pw - 78 - 78, by, 70, 18, Component.literal("Apply"), this::apply, COL_GREEN);
			apply.active = !selected.isEmpty();
			this.addRenderableWidget(apply);
		}
	}

	private void pick(String id) {
		if (multi) {
			if (!selected.remove(id)) selected.add(id);
			this.init();
		} else {
			selected.clear();
			selected.add(id);
			apply();
		}
	}

	private void apply() {
		if (onApply != null && !selected.isEmpty()) {
			onApply.accept(new LinkedHashSet<>(selected));
		}
		onClose();
	}

	@Override
	protected void renderPanel(GuiGraphicsExtractor graphics) {
		if (!multi) graphics.text(this.font, FormBuilder.cut(this.font, "One slot per item", pw - 98), px + 10, py + ph - 19, COL_MUTED);
		if (multi) {
			List<String> g = groups(selected);
			String text = g.isEmpty() ? "Nothing selected" : "Saved as: " + String.join(" · ", g);
			graphics.text(this.font, FormBuilder.cut(this.font, text, pw - 16), px + 8, resultY, g.isEmpty() ? 0xFFF87171 : COL_MUTED);
		}
	}
}
