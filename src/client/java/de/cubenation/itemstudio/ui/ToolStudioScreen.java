package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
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

/**
 * Studio for the {@code tool} component.
 * <p>
 * Left: general values and the ordered rule list (select, add, duplicate, reorder, remove).
 * Right: the selected rule: mining speed override, "correct tool for drops" override and the blocks it applies to.
 */
public class ToolStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_GREEN = 0xFF22C55E;
	private static final int COL_RED = 0xFFEF4444;
	private static final int ROW_H = 20;

	private final Screen parent;
	private final HolderLookup.Provider registries;
	private final Consumer<Tool> onSave;

	private float defaultMiningSpeed;
	private int damagePerBlock;
	private boolean canDestroyInCreative;
	private final List<Tool.Rule> rules;
	private int selected;
	private double listScroll = 0;
	private final HolderSetEditor<Block> blocksEditor = new HolderSetEditor<>(Registries.BLOCK, "block");

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listX, listY, listW, listH;

	public ToolStudioScreen(Screen parent, HolderLookup.Provider registries, Tool initial, Consumer<Tool> onSave) {
		super(Component.literal("Tool Studio"));
		this.parent = parent;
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
	protected void init() {
		this.clearWidgets();
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int contentY = panelY + 34;
		int contentH = panelH - 42;
		leftW = Math.max(190, Math.min(300, (int) (panelW * 0.44)));
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;
		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), () -> {
			onSave.accept(new Tool(List.copyOf(rules), defaultMiningSpeed, damagePerBlock, canDestroyInCreative));
			onClose();
		}, COL_GREEN).withTooltipText("Write the changes back to the item"));

		buildLeftPane();
		buildRightPane();
	}

	// ---------------------------------------------------------------- left pane

	private void buildLeftPane() {
		int x = leftX + 8;
		int w = leftW - 16;
		FormBuilder form = new FormBuilder(this.font, this::addRenderableWidget, x, leftY + 8, w, Math.min(110, w / 2));
		form.heading("General");
		form.number("Default speed", "Mining speed for blocks that no rule matches. 1 = like an empty hand. "
				+ "Vanilla tools: wood 2, stone 4, iron 6, diamond 8, netherite 9, gold 12.",
			defaultMiningSpeed, 0, 1024, 0.5, false, v -> defaultMiningSpeed = (float) v);
		form.number("Durability per block", "Durability lost for every block mined (only blocks that take time to break). "
				+ "Tools: 1, swords: 2, 0 = never wears out from mining.",
			damagePerBlock, 0, Integer.MAX_VALUE, 1, true, v -> damagePerBlock = (int) v);
		form.toggle("Break in Creative", "Whether a Creative-mode player can break blocks while holding this item. "
			+ "Swords, tridents and maces turn this off.", canDestroyInCreative, v -> canDestroyInCreative = v);
		form.gap(2);
		form.heading("Rules (first matching rule wins)");

		listX = x;
		listY = form.y();
		listW = w;
		listH = Math.max(ROW_H * 2, leftY + leftH - listY - 52);

		int by = listY + listH + 6;
		int half = (w - 4) / 2;
		this.addRenderableWidget(FormBuilder.actionDropdown(this.font, x, by, half, "rule preset", presetEntries(), "+ Add rule", false, e -> {
			rules.add(createPreset(e.id()));
			selected = rules.size() - 1;
			blocksEditor.resetPage();
		}).withTooltipText("Add a new rule from a preset; set its blocks on the right"));

		boolean has = selected >= 0 && selected < rules.size();
		StyledButton remove = new StyledButton(x + half + 4, by, w - half - 4, 18, Component.literal("Remove"), () -> {
			if (selected >= 0 && selected < rules.size()) {
				rules.remove(selected);
				selected = Math.min(selected, rules.size() - 1);
				blocksEditor.resetPage();
				this.init();
			}
		}, COL_RED).withTooltipText("Remove the selected rule");
		remove.active = has;
		this.addRenderableWidget(remove);

		int by2 = by + 22;
		int third = (w - 8) / 3;
		StyledButton up = new StyledButton(x, by2, third, 18, Component.literal("▲ Up"), () -> move(-1))
			.withTooltipText("Move the selected rule up. Rules are checked top to bottom; the first one whose blocks match is used.");
		StyledButton down = new StyledButton(x + third + 4, by2, third, 18, Component.literal("▼ Down"), () -> move(1))
			.withTooltipText("Move the selected rule down");
		StyledButton dup = new StyledButton(x + (third + 4) * 2, by2, w - (third + 4) * 2, 18, Component.literal("Duplicate"), () -> {
			if (selected >= 0 && selected < rules.size()) {
				rules.add(selected + 1, rules.get(selected));
				selected++;
				this.init();
			}
		}).withTooltipText("Copy the selected rule");
		up.active = has && selected > 0;
		down.active = has && selected < rules.size() - 1;
		dup.active = has;
		this.addRenderableWidget(up);
		this.addRenderableWidget(down);
		this.addRenderableWidget(dup);
	}

	private void move(int delta) {
		int target = selected + delta;
		if (selected < 0 || target < 0 || target >= rules.size()) return;
		Tool.Rule r = rules.remove(selected);
		rules.add(target, r);
		selected = target;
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

	private int rightScroll = 0;
	private int rightScrollFor = -1;
	private ScrollPane rightPane;
	private java.util.function.Consumer<net.minecraft.client.gui.components.AbstractWidget> rightAdd = this::addRenderableWidget;

	private void buildRightPane() {
		if (rightScrollFor != selected) {
			rightScroll = 0;
			rightScrollFor = selected;
		}
		rightPane = new ScrollPane(rightX, rightY, rightW, rightH);
		rightAdd = rightPane.adder(this::addRenderableWidget);
		int bottom = buildRightPaneContent();
		int clamped = rightPane.finish(bottom, rightScroll, v -> { rightScroll = v; this.init(); });
		if (clamped != rightScroll) {
			rightScroll = clamped;
			this.init();
		}
	}

	/** @return the y where the content ended */
	private int buildRightPaneContent() {
		if (selected < 0 || selected >= rules.size()) {
			return rightY;
		}
		int x = rightX + 8;
		int w = rightW - 16;
		Tool.Rule rule = rules.get(selected);
		FormBuilder form = new FormBuilder(this.font, rightAdd, x, rightY + 8 - rightScroll, w);
		form.heading("Rule #" + (selected + 1));

		boolean customSpeed = rule.speed().isPresent();
		form.toggle("Custom speed", "ON: blocks matched by this rule are mined at the speed below. "
			+ "OFF: this rule does not set a speed (a later matching rule or the default speed decides).", customSpeed, v -> {
			Tool.Rule r = current();
			replace(new Tool.Rule(r.blocks(), v ? Optional.of(r.speed().orElse(defaultMiningSpeed > 1 ? defaultMiningSpeed : 8f)) : Optional.empty(), r.correctForDrops()));
			this.init();
		});
		if (customSpeed) {
			form.number("Mining speed", "Speed multiplier for the matched blocks. 1 = hand. "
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
		// page size follows the pane height (independent of the scroll), but always shows at least 3 rows
		int maxY = Math.max(rightY + rightH - 8 - rightScroll, form.y() + 126);
		return blocksEditor.build(this.font, rightAdd, registries, x, form.y(), w, maxY, rule.blocks(), set -> {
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
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER);
		graphics.text(this.font, "Tool Studio", panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE);
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE);
		renderRuleList(graphics, mouseX, mouseY);
		if (selected < 0 || selected >= rules.size()) {
			graphics.text(this.font, rules.isEmpty() ? "No rules yet." : "Select a rule on the left.", rightX + 10, rightY + 10, COL_MUTED);
			graphics.text(this.font, "Without rules every block uses the default speed", rightX + 10, rightY + 24, COL_MUTED);
			graphics.text(this.font, "and no tool-requiring block drops anything.", rightX + 10, rightY + 36, COL_MUTED);
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}
	}

	private void renderRuleList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.fill(listX, listY, listX + listW, listY + listH, 0x66000000);
		graphics.outline(listX, listY, listW, listH, COL_BORDER);
		if (rules.isEmpty()) {
			graphics.text(this.font, "No rules — use \"+ Add rule\".", listX + 6, listY + 6, COL_MUTED);
			return;
		}
		int maxScroll = Math.max(0, rules.size() * ROW_H - (listH - 2));
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		graphics.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
		for (int i = 0; i < rules.size(); i++) {
			int ry = listY + 1 + i * ROW_H - (int) listScroll;
			if (ry + ROW_H < listY || ry > listY + listH) continue;
			boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_H && mouseY >= listY && mouseY < listY + listH;
			int bg = i == selected ? 0x772563EB : hov ? 0x44334155 : 0;
			if (bg != 0) graphics.fill(listX + 1, ry, listX + listW - 1, ry + ROW_H, bg);
			Tool.Rule r = rules.get(i);
			int dot = r.correctForDrops().map(b -> b ? 0xFF4ADE80 : 0xFFF87171).orElse(0xFF64748B);
			graphics.fill(listX + 5, ry + 6, listX + 11, ry + 12, dot);
			String text = (i + 1) + ". " + summarize(r);
			graphics.text(this.font, this.font.plainSubstrByWidth(text, listW - 20), listX + 15, ry + 6, COL_TEXT);
		}
		graphics.disableScissor();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			double mx = event.x();
			double my = event.y();
			if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
				int idx = (int) ((my - listY - 1 + listScroll) / ROW_H);
				if (idx >= 0 && idx < rules.size()) {
					if (idx != selected) blocksEditor.resetPage();
					selected = idx;
					this.init();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			int maxScroll = Math.max(0, rules.size() * ROW_H - (listH - 2));
			listScroll = Math.max(0, Math.min(maxScroll, listScroll - scrollY * ROW_H));
			return true;
		}
		if (rightPane != null && rightPane.contains(mouseX, mouseY) && rightPane.maxScroll() > 0) {
			int next = rightPane.scrollBy(rightScroll, scrollY);
			if (next != rightScroll) {
				rightScroll = next;
				this.init();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	private static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg) {
		g.fill(x, y, x + w, y + h, bg);
		g.outline(x, y, w, h, COL_BORDER);
	}
}
