package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Studio for the {@code tool} component.
 * <p>
 * Left: general values and the ordered rule list (select, add, duplicate, reorder, remove).
 * Right: the selected rule: mining speed override, "correct tool for drops" override and the blocks it applies to.
 */
public class ToolStudioScreen extends StudioScreen {
	private static final int ROW_H = 20;

	private final HolderLookup.Provider registries;
	private final Consumer<Tool> onSave;

	private float defaultMiningSpeed;
	private int damagePerBlock;
	private boolean canDestroyInCreative;
	private final List<Tool.Rule> rules;
	private int selected;
	private final HolderSetEditor<Block> blocksEditor = new HolderSetEditor<>(Registries.BLOCK, "block");

	private final Column general = new Column();
	private final Column details = new Column();
	private final RowList list = addList(new RuleList());

	public ToolStudioScreen(Screen parent, HolderLookup.Provider registries, Tool initial, Consumer<Tool> onSave) {
		super(parent, Component.literal("Tool Studio"));
		this.registries = registries;
		this.onSave = onSave;
		Tool t = initial != null ? initial : new Tool(List.of(), 1.0f, 1, true);
		this.defaultMiningSpeed = t.defaultMiningSpeed();
		this.damagePerBlock = t.damagePerBlock();
		this.canDestroyInCreative = t.canDestroyBlocksInCreative();
		this.rules = new ArrayList<>(t.rules());
		this.selected = rules.isEmpty() ? -1 : 0;
	}

	@Override
	protected Tool result() {
		return new Tool(List.copyOf(rules), defaultMiningSpeed, damagePerBlock, canDestroyInCreative);
	}

	@Override
	protected void init() {
		this.clearWidgets();
		layoutPanel();
		splitColumns(share(0.44, 190, 300));
		addSaveAndCancel("Write the changes back to the item", () -> {
			onSave.accept(result());
			close();
		});

		general.build(leftX, leftY, leftW, leftH, 0, this::buildLeftPane);
		details.build(rightX, rightY, rightW, rightH, selected, this::buildDetails);
	}

	// ---------------------------------------------------------------- left pane

	/** @return the y where the content ended */
	private int buildLeftPane(Consumer<AbstractWidget> add, int scroll) {
		int x = leftX + 8;
		int w = leftW - 16;
		FormBuilder form = new FormBuilder(this.font, add, x, leftY + 8 - scroll, w, Math.min(110, w / 2));
		form.heading("General");
		form.number("Default mining speed", "Mining speed for blocks that no rule matches. 1 = like an empty hand. "
				+ "Vanilla tools: wood 2, stone 4, iron 6, diamond 8, netherite 9, gold 12.",
			defaultMiningSpeed, 0, 1024, 0.5, false, v -> defaultMiningSpeed = (float) v);
		form.number("Damage per block", "Durability lost for every block mined (only blocks that take time to break). "
				+ "Tools: 1, swords: 2, 0 = never wears out from mining.",
			damagePerBlock, 0, Integer.MAX_VALUE, 1, true, v -> damagePerBlock = (int) v);
		form.toggle("Destroy in Creative", "Whether a Creative-mode player can break blocks while holding this item. "
			+ "Swords, tridents and maces turn this off.", canDestroyInCreative, v -> canDestroyInCreative = v);
		form.gap(2);
		form.heading("Rules (first matching rule wins)");

		int listY = form.y();
		int listH = Math.max(ROW_H * 2, leftY + leftH - (listY + scroll) - 56);
		list.place(x, listY, w, listH, leftY + 1, leftY + leftH - 1);

		int by = listY + listH + 6;
		int half = (w - 4) / 2;
		add.accept(FormBuilder.actionDropdown(this.font, x, by, half, "rule preset", presetEntries(), "+ Add rule", false, e -> {
			rules.add(createPreset(e.id()));
			selected = rules.size() - 1;
		}).withTooltipText("Add a new rule from a preset; set its blocks on the right"));

		StyledButton remove = new StyledButton(x + half + 4, by, w - half - 4, 18, Component.literal("Remove"), () -> {
			if (selected >= 0 && selected < rules.size()) {
				rules.remove(selected);
				selected = Math.min(selected, rules.size() - 1);
				this.init();
			}
		}, COL_RED).withTooltipText("Remove the selected rule");
		remove.active = selected >= 0 && selected < rules.size();
		add.accept(remove);

		addMoveButtons(add, x, by + 22, w, selected, rules.size(), this::move, () -> {
			if (selected >= 0 && selected < rules.size()) {
				rules.add(selected + 1, rules.get(selected));
				selected++;
				this.init();
			}
		}, "Move the selected rule up. Rules are checked top to bottom; the first one whose blocks match is used.",
			"Move the selected rule down", "Copy the selected rule");
		return by + 40;
	}

	private void move(int delta) {
		selected = moveEntry(rules, selected, delta);
		this.init();
	}

	private static List<RegistrySearchList.Entry> presetEntries() {
		return List.of(
			RegistrySearchList.Entry.of("mine", "Mine fast & drop — speed 8, correct tool (like a pickaxe on stone)"),
			RegistrySearchList.Entry.of("speed", "Only change speed — speed 8, drops unchanged"),
			RegistrySearchList.Entry.of("deny", "Deny drops — matching blocks drop nothing (like wood pickaxe on diamond ore)"),
			RegistrySearchList.Entry.of("empty", "Empty rule — no overrides")
		);
	}

	private static Tool.Rule createPreset(String id) {
		HolderSet<Block> none = HolderSet.direct(List.of());
		return switch (id) {
			case "mine" -> Tool.Rule.minesAndDrops(none, 8f);
			case "speed" -> Tool.Rule.overrideSpeed(none, 8f);
			case "deny" -> Tool.Rule.deniesDrops(none);
			default -> new Tool.Rule(none, Optional.empty(), Optional.empty());
		};
	}

	// ---------------------------------------------------------------- right pane

	/** @return the y where the content ended */
	private int buildDetails(Consumer<AbstractWidget> add, int scroll) {
		if (selected < 0 || selected >= rules.size()) {
			return rightY;
		}
		int x = rightX + 8;
		int w = rightW - 16;
		Tool.Rule rule = rules.get(selected);
		FormBuilder form = new FormBuilder(this.font, add, x, rightY + 8 - scroll, w);
		form.heading("Rule #" + (selected + 1));

		boolean customSpeed = rule.speed().isPresent();
		form.toggle("Custom speed", "ON: blocks matched by this rule are mined at the speed below. "
			+ "OFF: this rule does not set a speed (a later matching rule or the default speed decides).", customSpeed, v -> {
			Tool.Rule r = current();
			replace(new Tool.Rule(r.blocks(), v ? Optional.of(r.speed().orElse(defaultMiningSpeed > 1 ? defaultMiningSpeed : 8f)) : Optional.empty(), r.correctForDrops()));
			this.init();
		});
		if (customSpeed) {
			form.number("Speed", "Speed multiplier for the matched blocks. 1 = hand. "
					+ "Wood 2, stone 4, iron 6, diamond 8, netherite 9, gold 12. Efficiency adds to this.",
				rule.speed().get(), 0, 1024, 0.5, false, v -> {
					Tool.Rule r = current();
					replace(new Tool.Rule(r.blocks(), Optional.of((float) v), r.correctForDrops()));
				});
		}
		String dropsId = rule.correctForDrops().map(b -> b ? "yes" : "no").orElse("unchanged");
		form.dropdown("Correct for drops", "Whether this tool counts as the right tool for the matched blocks, i.e. whether "
				+ "blocks that require a tool (stone, ores, ...) drop their items.\nUnchanged: decided by later rules / not correct.\n"
				+ "Yes: drops items. No: drops nothing (even if a later rule would say yes).",
			dropOptions(), dropsId, Choices.pretty(dropsId), false, e -> {
				Tool.Rule r = current();
				Optional<Boolean> v = switch (e.id()) {
					case "yes" -> Optional.of(true);
					case "no" -> Optional.of(false);
					default -> Optional.empty();
				};
				replace(new Tool.Rule(r.blocks(), r.speed(), v));
			});
		form.gap(2);
		form.heading("Blocks this rule applies to");
		return blocksEditor.build(this.font, add, registries, x, form.y(), w, rule.blocks(), set -> {
			Tool.Rule r = current();
			replace(new Tool.Rule(set, r.speed(), r.correctForDrops()));
		}, this::init);
	}

	private static List<RegistrySearchList.Entry> dropOptions() {
		return List.of(
			RegistrySearchList.Entry.of("unchanged", "Unchanged — this rule does not decide drops"),
			RegistrySearchList.Entry.of("yes", "Yes — correct tool, blocks drop their items"),
			RegistrySearchList.Entry.of("no", "No — wrong tool, blocks drop nothing")
		);
	}

	private Tool.Rule current() {
		return rules.get(selected);
	}

	private void replace(Tool.Rule r) {
		if (selected >= 0 && selected < rules.size()) {
			rules.set(selected, r);
		}
	}

	/** Short one-line description of a rule, also used by the summary module. */
	public static String summarize(Tool.Rule r) {
		StringBuilder sb = new StringBuilder(HolderSetEditor.describe(r.blocks(), 2));
		sb.append(" → ");
		List<String> parts = new ArrayList<>();
		r.speed().ifPresent(s -> parts.add("speed " + FormBuilder.fmt(s, false)));
		r.correctForDrops().ifPresent(b -> parts.add(b ? "drops ✓" : "no drops ✗"));
		sb.append(parts.isEmpty() ? "no effect" : String.join(", ", parts));
		return sb.toString();
	}

	// ---------------------------------------------------------------- rendering & input

	@Override
	protected void renderBehind(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (selected < 0 || selected >= rules.size()) {
			graphics.text(this.font, rules.isEmpty() ? "No rules yet." : "Select a rule on the left.", rightX + 10, rightY + 10, COL_MUTED);
			graphics.text(this.font, "Without rules every block uses the default speed", rightX + 10, rightY + 24, COL_MUTED);
			graphics.text(this.font, "and no tool-requiring block drops anything.", rightX + 10, rightY + 36, COL_MUTED);
		}
	}

	private final class RuleList extends RowList {
		RuleList() {
			super(ROW_H);
		}

		@Override
		protected int size() {
			return rules.size();
		}

		@Override
		protected int selected() {
			return selected;
		}

		@Override
		protected int firstMovable() {
			return 0;
		}

		@Override
		protected void moveSelected(int by) {
			move(by);
		}

		@Override
		protected void select(int index) {
			selected = index;
		}

		@Override
		protected String emptyText() {
			return "No rules — use \"+ Add rule\".";
		}

		@Override
		protected void drawRow(GuiGraphicsExtractor g, Font font, int index, int x, int y, int w, boolean hovered) {
			Tool.Rule r = rules.get(index);
			int dot = r.correctForDrops().map(b -> b ? 0xFF4ADE80 : 0xFFF87171).orElse(0xFF64748B);
			g.fill(x + 5, y + 6, x + 11, y + 12, dot);
			String text = (index + 1) + ". " + summarize(r);
			g.text(font, font.plainSubstrByWidth(text, w - 20), x + 15, y + 6, COL_TEXT);
		}
	}
}
