package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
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
import java.util.function.UnaryOperator;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Studio for the {@code blocks_attacks} component (shield behaviour).
 * <p>
 * Left (tabs): blocking timing, sounds and shield durability / which damage bypasses blocking.
 * Right: the ordered list of damage reductions and an editor for the selected one.
 */
public class BlocksAttacksStudioScreen extends StudioScreen {
	private static final int ROW_H = 20;
	private static final String NONE = "<none>";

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
	private final HolderSetEditor<DamageType> bypassEditor = new HolderSetEditor<>(Registries.DAMAGE_TYPE, "damage type");
	private final HolderSetEditor<DamageType> typeEditor = new HolderSetEditor<>(Registries.DAMAGE_TYPE, "damage type");

	private final Column general = new Column();
	private final Column reduction = new Column();
	/** It is inside the scrolling right column, so this class draws, scrolls and clicks it itself. */
	private final RowList list = new ReductionList();

	public BlocksAttacksStudioScreen(Screen parent, HolderLookup.Provider registries, BlocksAttacks initial, Consumer<BlocksAttacks> onSave) {
		super(parent, Component.literal("Blocks Attacks Studio"));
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
		layoutPanel();
		splitColumns(share(0.46, 200, 320));
		addSaveAndCancel("Write the changes back to the item", () -> {
			onSave.accept(build());
			onClose();
		});

		addTabs();
		// the tab buttons stay fixed; only the form below them scrolls
		general.build(leftX, leftY + 28, leftW, leftH - 28, tab, this::buildGeneral);
		reduction.build(rightX, rightY, rightW, rightH, selected, this::buildReduction);
	}

	private BlocksAttacks build() {
		return new BlocksAttacks(blockDelaySeconds, disableCooldownScale, List.copyOf(reductions),
			new BlocksAttacks.ItemDamageFunction(dmgThreshold, dmgBase, dmgFactor), bypassedBy, blockSound, disableSound);
	}

	// ---------------------------------------------------------------- left pane

	private void addTabs() {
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
	}

	/** @return the y where the content ended */
	private int buildGeneral(Consumer<AbstractWidget> add, int scroll) {
		int x = leftX + 8;
		int w = leftW - 16;
		FormBuilder form = new FormBuilder(this.font, add, x, leftY + 32 - scroll, w, Math.min(120, w / 2));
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
				int maxY = Math.max(leftY + leftH - 8 - scroll, form.y() + 126);
				return bypassEditor.build(this.font, add, registries, x, form.y(), w, maxY,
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

	/** @return the y where the content ended */
	private int buildReduction(Consumer<AbstractWidget> add, int scroll) {
		int x = rightX + 8;
		int w = rightW - 16;
		FormBuilder head = new FormBuilder(this.font, add, x, rightY + 8 - scroll, w);
		head.heading("Damage reductions (" + reductions.size() + ")");
		list.place(x, head.y(), w, ROW_H * 3 + 2);

		int by = list.y() + list.height() + 4;
		int n = 5;
		int bw = (w - 4 * (n - 1)) / n;
		boolean has = selected >= 0 && selected < reductions.size();
		StyledButton plus = new StyledButton(x, by, bw, 18, Component.literal("+ Add"), () -> {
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
		add.accept(plus);
		add.accept(dup);
		add.accept(up);
		add.accept(down);
		add.accept(rm);

		if (!has) {
			// room for the hint text drawn below the buttons when the list is empty
			return reductions.isEmpty() ? by + 50 : by + 22;
		}
		BlocksAttacks.DamageReduction r = reductions.get(selected);
		FormBuilder form = new FormBuilder(this.font, add, x, by + 24, w);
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
			int maxY = Math.max(rightY + rightH - 8 - scroll, form.y() + 126);
			return typeEditor.build(this.font, add, registries, x, form.y(), w, maxY, r.type().get(),
				set -> replace(cur -> new BlocksAttacks.DamageReduction(cur.horizontalBlockingAngle(), Optional.of(set), cur.base(), cur.factor())),
				this::init);
		}
		return form.y();
	}

	private void replace(UnaryOperator<BlocksAttacks.DamageReduction> op) {
		if (selected >= 0 && selected < reductions.size()) {
			reductions.set(selected, op.apply(reductions.get(selected)));
		}
	}

	private void move(int delta) {
		selected = moveEntry(reductions, selected, delta);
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
	protected void renderBehind(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		reduction.pane().enableScissor(graphics);
		list.render(graphics, this.font, mouseX, mouseY);
		if (reductions.isEmpty()) {
			int ty = list.y() + list.height() + 30;
			graphics.text(this.font, "Without reductions blocking stops no damage.", rightX + 10, ty, COL_MUTED);
			graphics.text(this.font, "Use \"+ Add\" to block attacks from the front.", rightX + 10, ty + 12, COL_MUTED);
		}
		graphics.disableScissor();
	}

	/** The list is only hit where the scrolling column shows it. */
	private boolean columnContains(double mouseX, double mouseY) {
		return reduction.pane() != null && reduction.pane().contains(mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && columnContains(event.x(), event.y())
			&& list.mouseClicked(event.x(), event.y())) {
			this.init();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (columnContains(mouseX, mouseY) && list.mouseScrolled(mouseX, mouseY, scrollY)) return true;
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	private final class ReductionList extends RowList {
		ReductionList() {
			super(ROW_H);
		}

		@Override
		protected int size() {
			return reductions.size();
		}

		@Override
		protected int selected() {
			return selected;
		}

		@Override
		protected void select(int index) {
			if (index != selected) typeEditor.resetPage();
			selected = index;
		}

		@Override
		protected String emptyText() {
			return "No reductions.";
		}

		@Override
		protected void drawRow(GuiGraphicsExtractor g, Font font, int index, int x, int y, int w, boolean hovered) {
			String text = (index + 1) + ". " + summarize(reductions.get(index));
			g.text(font, font.plainSubstrByWidth(text, w - 12), x + 6, y + 6, COL_TEXT);
		}
	}
}
