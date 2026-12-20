package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.item.component.BlocksAttacks;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Studio for the {@code blocks_attacks} component (shield behaviour).
 * <p>
 * Left (tabs): blocking timing, sounds and shield durability / which damage bypasses blocking.
 * Right: the ordered list of damage reductions and an editor for the selected one.
 */
public class BlocksAttacksStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_GREEN = 0xFF22C55E;
	private static final int COL_RED = 0xFFEF4444;
	private static final int ROW_H = 20;
	private static final String NONE = "<none>";

	private final Screen parent;
	private final HolderLookup.Provider registries;
	private final Consumer<BlocksAttacks> onSave;

	private float blockDelaySeconds;
	private float disableCooldownScale;
	private final List<BlocksAttacks.DamageReduction> reductions;
	private float dmgThreshold, dmgBase, dmgFactor;
	private Optional<HolderSet<DamageType>> bypassedBy;
	private Optional<Holder<SoundEvent>> blockSound;
	private Optional<Holder<SoundEvent>> disableSound;

	private int tab = 0;
	private int selected;
	private double listScroll = 0;
	private final HolderSetEditor<DamageType> bypassEditor = new HolderSetEditor<>(Registries.DAMAGE_TYPE, "damage type");
	private final HolderSetEditor<DamageType> typeEditor = new HolderSetEditor<>(Registries.DAMAGE_TYPE, "damage type");

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listX, listY, listW, listH;
	private int leftScroll = 0;
	private int leftScrollFor = -1;
	private ScrollPane leftPane;
	private int rightScroll = 0;
	private int rightScrollFor = -1;
	private ScrollPane rightPane;

	public BlocksAttacksStudioScreen(Screen parent, HolderLookup.Provider registries, BlocksAttacks initial, Consumer<BlocksAttacks> onSave) {
		super(Component.literal("Blocks Attacks Studio"));
		this.parent = parent;
		this.registries = registries;
		this.onSave = onSave;
		BlocksAttacks b = initial != null ? initial : defaultValue();
		this.blockDelaySeconds = b.blockDelaySeconds();
		this.disableCooldownScale = b.disableCooldownScale();
		this.reductions = new ArrayList<>(b.damageReductions());
		this.dmgThreshold = b.itemDamage().threshold();
		this.dmgBase = b.itemDamage().base();
		this.dmgFactor = b.itemDamage().factor();
		this.bypassedBy = b.bypassedBy();
		this.blockSound = b.blockSound();
		this.disableSound = b.disableSound();
		this.selected = reductions.isEmpty() ? -1 : 0;
	}

	/** A plain shield-like value without registry-dependent parts. */
	public static BlocksAttacks defaultValue() {
		return new BlocksAttacks(0.25f, 1.0f, List.of(new BlocksAttacks.DamageReduction(90f, Optional.empty(), 0f, 1f)),
			BlocksAttacks.ItemDamageFunction.DEFAULT, Optional.empty(), Optional.empty(), Optional.empty());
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
		leftW = Math.max(200, Math.min(320, (int) (panelW * 0.46)));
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
			onSave.accept(build());
			onClose();
		}, COL_GREEN).withTooltipText("Write the changes back to the item"));

		buildLeftPane();
		buildRightPane();
	}

	private BlocksAttacks build() {
		return new BlocksAttacks(blockDelaySeconds, disableCooldownScale, List.copyOf(reductions),
			new BlocksAttacks.ItemDamageFunction(dmgThreshold, dmgBase, dmgFactor), bypassedBy, blockSound, disableSound);
	}

	// ---------------------------------------------------------------- left pane

	private void buildLeftPane() {
		int x = leftX + 8;
		int w = leftW - 16;
		int half = (w - 4) / 2;
		String[] tabs = {"Blocking & durability", "Bypassed by"};
		String[] tips = {"Block delay, disable time, sounds and how much durability the item loses",
			"Damage types that ignore blocking completely"};
		for (int i = 0; i < 2; i++) {
			int idx = i;
			this.addRenderableWidget(new StyledButton(x + i * (half + 4), leftY + 8, i == 0 ? half : w - half - 4, 18,
				Component.literal(tabs[i]), () -> {
				tab = idx;
				this.init();
			}, 0xFF38BDF8).setHighlighted(tab == i).withTooltipText(tips[i]));
		}
		if (leftScrollFor != tab) {
			leftScroll = 0;
			leftScrollFor = tab;
		}
		// the tab buttons stay fixed; only the form below them scrolls
		leftPane = new ScrollPane(leftX, leftY + 28, leftW, leftH - 28);
		java.util.function.Consumer<net.minecraft.client.gui.components.AbstractWidget> leftAdd = leftPane.adder(this::addRenderableWidget);
		FormBuilder form = new FormBuilder(this.font, leftAdd, x, leftY + 32 - leftScroll, w, Math.min(120, w / 2));
		int bottom = buildLeftForm(form, leftAdd, x, w);
		int clamped = leftPane.finish(bottom, leftScroll, v -> { leftScroll = v; this.init(); });
		if (clamped != leftScroll) {
			leftScroll = clamped;
			this.init();
		}
	}

	/** @return the y where the content ended */
	private int buildLeftForm(FormBuilder form, java.util.function.Consumer<net.minecraft.client.gui.components.AbstractWidget> leftAdd, int x, int w) {
		if (tab == 0) {
			form.heading("Blocking");
			form.number("Block delay (s)", "How long the use button must be held before the item starts blocking. Shield: 0.25. "
					+ "0 = blocks instantly.",
				blockDelaySeconds, 0, 3600, 0.05, false, v -> blockDelaySeconds = (float) v);
			form.number("Disable time ×", "Multiplier for how long blocking is disabled when hit by a shield-disabling attack "
					+ "(e.g. an axe: 5 s × this value). Shield: 1. 0 = can never be disabled.",
				disableCooldownScale, 0, 1000, 0.25, false, v -> disableCooldownScale = (float) v);
			form.dropdown("Block sound", "Sound played when an attack is successfully blocked. None = silent. Shield: item.shield.block.",
				soundOptions(), blockSound.map(Choices::id).orElse(NONE), blockSound.map(Choices::shortId).orElse("none"), true,
				e -> blockSound = soundFor(e.id()));
			form.dropdown("Disable sound", "Sound played when blocking gets disabled (e.g. by an axe). None = silent. Shield: item.shield.break.",
				soundOptions(), disableSound.map(Choices::id).orElse(NONE), disableSound.map(Choices::shortId).orElse("none"), true,
				e -> disableSound = soundFor(e.id()));
			form.gap(2);
			form.heading("Durability lost per block");
			form.number("Min. damage", "Threshold: attacks dealing less damage than this cost no durability. Shield: 3.",
				dmgThreshold, 0, 1_000_000, 0.5, false, v -> dmgThreshold = (float) v);
			form.number("Base", "Flat durability lost per blocked attack (at or above the threshold). Shield: 1.\n"
					+ "Durability lost = floor(base + factor × blocked damage).",
				dmgBase, -1_000_000, 1_000_000, 0.5, false, v -> dmgBase = (float) v);
			form.number("Factor", "Extra durability lost per point of blocked damage. Shield: 1.\n"
					+ "Durability lost = floor(base + factor × blocked damage).",
				dmgFactor, -1000, 1000, 0.1, false, v -> dmgFactor = (float) v);
		} else {
			form.heading("Damage that ignores blocking");
			form.note("Attacks of these damage types go straight through, as if the item was not blocking. "
				+ "Shield: #bypasses_shield (e.g. falling anvils, magic, starvation).");
			boolean on = bypassedBy.isPresent();
			form.toggle("Bypass list", "ON: the damage types below bypass blocking. OFF: every damage type can be blocked "
				+ "(still limited by the damage reductions).", on, v -> {
				if (v) {
					bypassedBy = Optional.of(bypassEditor.resolveTag(registries, "#minecraft:bypasses_shield")
						.orElseGet(() -> HolderSet.direct(List.of())));
				} else {
					bypassedBy = Optional.empty();
				}
				bypassEditor.resetPage();
				this.init();
			});
			if (on) {
				// page size follows the pane height (independent of the scroll), but always shows at least 3 rows
				int maxY = Math.max(leftY + leftH - 8 - leftScroll, form.y() + 126);
				return bypassEditor.build(this.font, leftAdd, registries, x, form.y(), w, maxY,
					bypassedBy.get(), set -> bypassedBy = Optional.of(set), this::init);
			}
		}
		return form.y();
	}

	private static List<RegistrySearchList.Entry> soundOptions() {
		List<RegistrySearchList.Entry> out = new Choices.SoundList();
		out.add(RegistrySearchList.Entry.of(NONE, "None (silent)"));
		out.addAll(Choices.sounds());
		return out;
	}

	private static Optional<Holder<SoundEvent>> soundFor(String id) {
		if (NONE.equals(id)) return Optional.empty();
		Identifier rl = Identifier.tryParse(id);
		if (rl == null) return Optional.empty();
		return Optional.of(BuiltInRegistries.SOUND_EVENT.get(rl).map(r -> (Holder<SoundEvent>) r)
			.orElseGet(() -> Holder.direct(SoundEvent.createVariableRangeEvent(rl))));
	}

	// ---------------------------------------------------------------- right pane

	private void buildRightPane() {
		if (rightScrollFor != selected) {
			rightScroll = 0;
			rightScrollFor = selected;
		}
		rightPane = new ScrollPane(rightX, rightY, rightW, rightH);
		int bottom = buildRightPaneContent(rightPane.adder(this::addRenderableWidget));
		int clamped = rightPane.finish(bottom, rightScroll, v -> { rightScroll = v; this.init(); });
		if (clamped != rightScroll) {
			rightScroll = clamped;
			this.init();
		}
	}

	/** @return the y where the content ended */
	private int buildRightPaneContent(java.util.function.Consumer<net.minecraft.client.gui.components.AbstractWidget> rightAdd) {
		int x = rightX + 8;
		int w = rightW - 16;
		FormBuilder head = new FormBuilder(this.font, rightAdd, x, rightY + 8 - rightScroll, w);
		head.heading("Damage reductions (" + reductions.size() + ")");
		listX = x;
		listY = head.y();
		listW = w;
		listH = ROW_H * 3 + 2;

		int by = listY + listH + 4;
		int n = 5;
		int bw = (w - 4 * (n - 1)) / n;
		boolean has = selected >= 0 && selected < reductions.size();
		StyledButton add = new StyledButton(x, by, bw, 18, Component.literal("+ Add"), () -> {
			reductions.add(new BlocksAttacks.DamageReduction(90f, Optional.empty(), 0f, 1f));
			selected = reductions.size() - 1;
			typeEditor.resetPage();
			this.init();
		}, COL_GREEN).withTooltipText("Add a reduction that blocks all damage from the front (90°)");
		StyledButton dup = new StyledButton(x + (bw + 4), by, bw, 18, Component.literal("Copy"), () -> {
			if (selected >= 0 && selected < reductions.size()) {
				reductions.add(selected + 1, reductions.get(selected));
				selected++;
				this.init();
			}
		}).withTooltipText("Duplicate the selected reduction");
		StyledButton up = new StyledButton(x + (bw + 4) * 2, by, bw, 18, Component.literal("▲"), () -> move(-1))
			.withTooltipText("Move up. Reductions are applied in order, each to the damage left over by the previous ones.");
		StyledButton down = new StyledButton(x + (bw + 4) * 3, by, bw, 18, Component.literal("▼"), () -> move(1))
			.withTooltipText("Move down");
		StyledButton rm = new StyledButton(x + (bw + 4) * 4, by, w - (bw + 4) * 4, 18, Component.literal("×"), () -> {
			if (selected >= 0 && selected < reductions.size()) {
				reductions.remove(selected);
				selected = Math.min(selected, reductions.size() - 1);
				typeEditor.resetPage();
				this.init();
			}
		}, COL_RED).withTooltipText("Remove the selected reduction");
		dup.active = has;
		up.active = has && selected > 0;
		down.active = has && selected < reductions.size() - 1;
		rm.active = has;
		rightAdd.accept(add);
		rightAdd.accept(dup);
		rightAdd.accept(up);
		rightAdd.accept(down);
		rightAdd.accept(rm);

		if (!has) {
			// room for the hint text drawn below the buttons when the list is empty
			return reductions.isEmpty() ? by + 50 : by + 22;
		}
		BlocksAttacks.DamageReduction r = reductions.get(selected);
		FormBuilder form = new FormBuilder(this.font, rightAdd, x, by + 24, w);
		form.heading("Reduction #" + (selected + 1));
		form.number("Angle (°)", "How far to the side an attack may come from and still be blocked, measured from the "
				+ "direction you are looking. Shield: 90 (whole front half). 180 = from every direction.",
			r.horizontalBlockingAngle(), 0.1, 180, 15, false,
			v -> replace(cur -> new BlocksAttacks.DamageReduction((float) v, cur.type(), cur.base(), cur.factor())));
		form.number("Base", "Flat amount of damage blocked per hit. The blocked amount is clamped between 0 and the incoming damage. "
				+ "Shield: 0.",
			r.base(), -1_000_000, 1_000_000, 0.5, false,
			v -> replace(cur -> new BlocksAttacks.DamageReduction(cur.horizontalBlockingAngle(), cur.type(), (float) v, cur.factor())));
		form.number("Factor", "Fraction of the incoming damage that is blocked (1 = all of it, 0.5 = half). Shield: 1.",
			r.factor(), -1000, 1000, 0.05, false,
			v -> replace(cur -> new BlocksAttacks.DamageReduction(cur.horizontalBlockingAngle(), cur.type(), cur.base(), (float) v)));
		boolean allTypes = r.type().isEmpty();
		form.toggle("All damage types", "ON: this reduction applies to every kind of damage. "
			+ "OFF: only to the damage types chosen below (e.g. only projectiles).", allTypes, v -> {
			replace(cur -> new BlocksAttacks.DamageReduction(cur.horizontalBlockingAngle(),
				v ? Optional.empty() : Optional.of(typeEditor.resolveTag(registries, "#minecraft:is_projectile").orElseGet(() -> HolderSet.direct(List.of()))),
				cur.base(), cur.factor()));
			typeEditor.resetPage();
			this.init();
		});
		if (!allTypes) {
			// page size follows the pane height (independent of the scroll), but always shows at least 3 rows
			int maxY = Math.max(rightY + rightH - 8 - rightScroll, form.y() + 126);
			return typeEditor.build(this.font, rightAdd, registries, x, form.y(), w, maxY, r.type().get(),
				set -> replace(cur -> new BlocksAttacks.DamageReduction(cur.horizontalBlockingAngle(), Optional.of(set), cur.base(), cur.factor())),
				this::init);
		}
		return form.y();
	}

	private void replace(java.util.function.UnaryOperator<BlocksAttacks.DamageReduction> op) {
		if (selected >= 0 && selected < reductions.size()) {
			reductions.set(selected, op.apply(reductions.get(selected)));
		}
	}

	private void move(int delta) {
		int target = selected + delta;
		if (selected < 0 || target < 0 || target >= reductions.size()) return;
		BlocksAttacks.DamageReduction r = reductions.remove(selected);
		reductions.add(target, r);
		selected = target;
		this.init();
	}

	/** One-line description of a damage reduction, also used by the summary module. */
	public static String summarize(BlocksAttacks.DamageReduction r) {
		String types = r.type().map(s -> HolderSetEditor.describe(s, 2)).orElse("all damage");
		String amount;
		if (Math.abs(r.base()) < 1e-6 && Math.abs(r.factor() - 1f) < 1e-6) {
			amount = "blocks 100%";
		} else if (Math.abs(r.base()) < 1e-6) {
			amount = "blocks " + FormBuilder.fmt(r.factor() * 100, false) + "%";
		} else {
			amount = "blocks " + FormBuilder.fmt(r.base(), false) + " + " + FormBuilder.fmt(r.factor(), false) + "×dmg";
		}
		return types + " · " + FormBuilder.fmt(r.horizontalBlockingAngle(), false) + "° · " + amount;
	}

	// ---------------------------------------------------------------- rendering & input

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER);
		graphics.text(this.font, "Blocks Attacks Studio", panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE);
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE);
		if (rightPane != null) {
			rightPane.enableScissor(graphics);
		}
		renderList(graphics, mouseX, mouseY);
		if (reductions.isEmpty()) {
			int ty = listY + listH + 30;
			graphics.text(this.font, "Without reductions blocking stops no damage.", rightX + 10, ty, COL_MUTED);
			graphics.text(this.font, "Use \"+ Add\" to block attacks from the front.", rightX + 10, ty + 12, COL_MUTED);
		}
		if (rightPane != null) {
			graphics.disableScissor();
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (leftPane != null) {
			leftPane.renderScrollbar(graphics, leftScroll);
		}
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}
	}

	private void renderList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.fill(listX, listY, listX + listW, listY + listH, 0x66000000);
		graphics.outline(listX, listY, listW, listH, COL_BORDER);
		if (reductions.isEmpty()) {
			graphics.text(this.font, "No reductions.", listX + 6, listY + 6, COL_MUTED);
			return;
		}
		int maxScroll = Math.max(0, reductions.size() * ROW_H - (listH - 2));
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		graphics.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
		for (int i = 0; i < reductions.size(); i++) {
			int ry = listY + 1 + i * ROW_H - (int) listScroll;
			if (ry + ROW_H < listY || ry > listY + listH) continue;
			boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_H && mouseY >= listY && mouseY < listY + listH;
			int bg = i == selected ? 0x772563EB : hov ? 0x44334155 : 0;
			if (bg != 0) graphics.fill(listX + 1, ry, listX + listW - 1, ry + ROW_H, bg);
			String text = (i + 1) + ". " + summarize(reductions.get(i));
			graphics.text(this.font, this.font.plainSubstrByWidth(text, listW - 12), listX + 6, ry + 6, COL_TEXT);
		}
		graphics.disableScissor();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			double mx = event.x();
			double my = event.y();
			if ((rightPane == null || rightPane.contains(mx, my))
				&& mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
				int idx = (int) ((my - listY - 1 + listScroll) / ROW_H);
				if (idx >= 0 && idx < reductions.size()) {
					if (idx != selected) typeEditor.resetPage();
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
		if ((rightPane == null || rightPane.contains(mouseX, mouseY))
			&& mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			int maxScroll = Math.max(0, reductions.size() * ROW_H - (listH - 2));
			listScroll = Math.max(0, Math.min(maxScroll, listScroll - scrollY * ROW_H));
			return true;
		}
		if (leftPane != null && leftPane.contains(mouseX, mouseY) && leftPane.maxScroll() > 0) {
			int next = leftPane.scrollBy(leftScroll, scrollY);
			if (next != leftScroll) {
				leftScroll = next;
				this.init();
			}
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
