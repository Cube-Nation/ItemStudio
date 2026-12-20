package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.component.KineticWeapon;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Studio covering all nine fields of the {@code kinetic_weapon} component (spear-style charge attacks), including the
 * three optional speed conditions for dismounting, knockback and damage.
 */
public class KineticWeaponStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	public static final String NONE = "<none>";

	private enum Cond {
		DISMOUNT("Dismount", "Knock the target off its mount when these conditions are met."),
		KNOCKBACK("Knockback", "Apply knockback to the target when these conditions are met."),
		DAMAGE("Damage", "Deal damage to the target when these conditions are met.");

		final String label;
		final String help;

		Cond(String label, String help) {
			this.label = label;
			this.help = help;
		}
	}

	private final Screen parent;
	private final Consumer<KineticWeapon> onSave;

	private int contactCooldownTicks;
	private int delayTicks;
	private final KineticWeapon.Condition[] conditions = new KineticWeapon.Condition[3];
	private float forwardMovement;
	private float damageMultiplier;
	private Optional<Holder<SoundEvent>> sound;
	private Optional<Holder<SoundEvent>> hitSound;

	private Cond condTab = Cond.DAMAGE;

	private int panelX, panelY, panelW, panelH;
	private int leftX, rightX, colY, colW, colH;

	private int leftScroll = 0;
	private int rightScroll = 0;
	private Cond rightScrollFor = null;
	private ScrollPane leftPane;
	private ScrollPane rightPane;

	public KineticWeaponStudioScreen(Screen parent, KineticWeapon initial, Consumer<KineticWeapon> onSave) {
		super(Component.literal("Kinetic Weapon Studio"));
		this.parent = parent;
		this.onSave = onSave;
		KineticWeapon k = initial != null ? initial : defaultValue();
		this.contactCooldownTicks = k.contactCooldownTicks();
		this.delayTicks = k.delayTicks();
		this.conditions[0] = k.dismountConditions().orElse(null);
		this.conditions[1] = k.knockbackConditions().orElse(null);
		this.conditions[2] = k.damageConditions().orElse(null);
		this.forwardMovement = k.forwardMovement();
		this.damageMultiplier = k.damageMultiplier();
		this.sound = k.sound();
		this.hitSound = k.hitSound();
	}

	/** Codec defaults: 10 ticks contact cooldown, no delay, no conditions, no movement, ×1 damage, no sounds. */
	public static KineticWeapon defaultValue() {
		return new KineticWeapon(10, 0, Optional.empty(), Optional.empty(), Optional.empty(), 0f, 1f, Optional.empty(), Optional.empty());
	}

	private KineticWeapon build() {
		return new KineticWeapon(contactCooldownTicks, delayTicks, Optional.ofNullable(conditions[0]), Optional.ofNullable(conditions[1]),
			Optional.ofNullable(conditions[2]), forwardMovement, damageMultiplier, sound, hitSound);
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
		colY = panelY + 34;
		colH = panelH - 42;
		colW = (panelW - 24) / 2;
		leftX = panelX + 8;
		rightX = leftX + colW + 8;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), () -> {
			onSave.accept(build());
			onClose();
		}, 0xFF22C55E).withTooltipText("Write the changes back to the item"));

		if (rightScrollFor != condTab) {
			rightScroll = 0;
			rightScrollFor = condTab;
		}
		leftPane = new ScrollPane(leftX, colY, colW, colH);
		rightPane = new ScrollPane(rightX, colY, colW, colH);
		Consumer<net.minecraft.client.gui.components.AbstractWidget> leftAdd = leftPane.adder(this::addRenderableWidget);
		Consumer<net.minecraft.client.gui.components.AbstractWidget> rightAdd = rightPane.adder(this::addRenderableWidget);

		FormBuilder left = new FormBuilder(this.font, leftAdd, leftX + 8, colY + 8 - leftScroll, colW - 16);
		left.heading("Timing & movement");
		left.number("Delay (ticks)", "Ticks the use button must be held before the charge becomes active (20 ticks = 1 s).",
			delayTicks, 0, Integer.MAX_VALUE, 1, true, v -> delayTicks = (int) v);
		left.number("Contact cooldown", "Ticks before the same entity can be hit again during one charge. Default 10.",
			contactCooldownTicks, 0, Integer.MAX_VALUE, 1, true, v -> contactCooldownTicks = (int) v);
		left.number("Forward movement", "How far the user lunges forward when starting the charge. 0 = none.",
			forwardMovement, -1000, 1000, 0.1, false, v -> forwardMovement = (float) v);
		left.number("Damage ×", "Multiplier applied to the speed-based damage. Default 1.",
			damageMultiplier, -1000, 1000, 0.1, false, v -> damageMultiplier = (float) v);
		left.gap(4);
		left.heading("Sounds");
		left.dropdown("Charge sound", "Sound played when the charge starts. None = silent.", soundOptions(),
			sound.map(Choices::id).orElse(NONE), sound.map(Choices::shortId).orElse("none"), true, e -> sound = pickSound(e.id()));
		left.dropdown("Hit sound", "Sound played when the charge hits an entity. None = silent.", soundOptions(),
			hitSound.map(Choices::id).orElse(NONE), hitSound.map(Choices::shortId).orElse("none"), true, e -> hitSound = pickSound(e.id()));

		int rx = rightX + 8;
		int rw = colW - 16;
		int ry = colY - rightScroll;
		rightAdd.accept(new TextLabel(rx, ry + 8, rw, 12, Component.literal("Conditions (speed in blocks/second)"), FormBuilder.COL_HEADING));
		int tabW = (rw - 8) / 3;
		Cond[] all = Cond.values();
		for (int i = 0; i < all.length; i++) {
			Cond c = all[i];
			boolean on = conditions[c.ordinal()] != null;
			int tw = i == all.length - 1 ? rw - (tabW + 4) * 2 : tabW;
			StyledButton b = new StyledButton(rx + (tabW + 4) * i, ry + 22, tw, 18,
				Component.literal((on ? "● " : "○ ") + c.label), () -> {
					condTab = c;
					this.init();
				}, 0xFF38BDF8).setHighlighted(c == condTab);
			b.withTooltipText(c.help + (on ? " (enabled)" : " (disabled)"));
			rightAdd.accept(b);
		}
		FormBuilder right = new FormBuilder(this.font, rightAdd, rx, ry + 46, rw);
		int ci = condTab.ordinal();
		right.note(condTab.help);
		right.toggle("Enabled", "OFF = this effect never happens. ON = it happens while every limit below is met.",
			conditions[ci] != null, v -> {
				conditions[ci] = v ? new KineticWeapon.Condition(100, 0f, 0f) : null;
				this.init();
			});
		KineticWeapon.Condition cond = conditions[ci];
		if (cond != null) {
			right.number("Max duration (ticks)", "The effect only applies within this many ticks after the charge became active.",
				cond.maxDurationTicks(), 0, Integer.MAX_VALUE, 5, true,
				v -> conditions[ci] = new KineticWeapon.Condition((int) v, conditions[ci].minSpeed(), conditions[ci].minRelativeSpeed()));
			right.number("Min speed", "Minimum speed of the attacker (blocks/second) along its look direction.",
				cond.minSpeed(), -1000, 1000, 0.5, false,
				v -> conditions[ci] = new KineticWeapon.Condition(conditions[ci].maxDurationTicks(), (float) v, conditions[ci].minRelativeSpeed()));
			right.number("Min relative speed", "Minimum speed of the attacker relative to the target (blocks/second).",
				cond.minRelativeSpeed(), -1000, 1000, 0.5, false,
				v -> conditions[ci] = new KineticWeapon.Condition(conditions[ci].maxDurationTicks(), conditions[ci].minSpeed(), (float) v));
		}

		int leftClamped = leftPane.finish(left.y(), leftScroll, v -> { leftScroll = v; this.init(); });
		int rightClamped = rightPane.finish(right.y(), rightScroll, v -> { rightScroll = v; this.init(); });
		if (leftClamped != leftScroll || rightClamped != rightScroll) {
			leftScroll = leftClamped;
			rightScroll = rightClamped;
			this.init();
		}
	}

	public static List<RegistrySearchList.Entry> soundOptions() {
		List<RegistrySearchList.Entry> out = new Choices.SoundList();
		out.add(RegistrySearchList.Entry.of(NONE, "None (no sound)"));
		out.addAll(Choices.sounds());
		return out;
	}

	/** Maps a picked dropdown id to an optional sound ({@link #NONE} = empty). */
	public static Optional<Holder<SoundEvent>> pickSound(String id) {
		if (id == null || NONE.equals(id)) return Optional.empty();
		Identifier rl = Identifier.tryParse(id);
		if (rl == null) return Optional.empty();
		return Optional.of(BuiltInRegistries.SOUND_EVENT.get(rl).map(r -> (Holder<SoundEvent>) r)
			.orElseGet(() -> Holder.direct(SoundEvent.createVariableRangeEvent(rl))));
	}

	public static String describe(Optional<KineticWeapon.Condition> c) {
		return c.map(x -> "≤ " + x.maxDurationTicks() + " ticks, speed ≥ " + FormBuilder.fmt(x.minSpeed(), false)
			+ ", relative ≥ " + FormBuilder.fmt(x.minRelativeSpeed(), false)).orElse("never");
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG_OUTER);
		graphics.outline(panelX, panelY, panelW, panelH, COL_BORDER);
		graphics.text(this.font, "Kinetic Weapon Studio", panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		for (int x : new int[]{leftX, rightX}) {
			graphics.fill(x, colY, x + colW, colY + colH, COL_BG_PANE);
			graphics.outline(x, colY, colW, colH, COL_BORDER);
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (leftPane != null) {
			leftPane.renderScrollbar(graphics, leftScroll);
		}
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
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
}
