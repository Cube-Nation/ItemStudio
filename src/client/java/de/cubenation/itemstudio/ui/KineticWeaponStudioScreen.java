package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.component.KineticWeapon;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Studio covering all nine fields of the {@code kinetic_weapon} component (spear-style charge attacks), including the
 * three optional speed conditions for dismounting, knockback and damage.
 */
public class KineticWeaponStudioScreen extends StudioScreen {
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

	private final Consumer<KineticWeapon> onSave;

	private int contactCooldownTicks;
	private int delayTicks;
	private final KineticWeapon.Condition[] conditions = new KineticWeapon.Condition[3];
	private float forwardMovement;
	private float damageMultiplier;
	private Optional<Holder<SoundEvent>> sound;
	private Optional<Holder<SoundEvent>> hitSound;

	private Cond condTab = Cond.DAMAGE;

	private final Column general = new Column();
	private final Column condition = new Column();

	public KineticWeaponStudioScreen(Screen parent, KineticWeapon initial, Consumer<KineticWeapon> onSave) {
		super(parent, Component.literal("Kinetic Weapon Studio"));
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
	protected KineticWeapon result() {
		return build();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		layoutPanel();
		splitColumns((panelW - 24) / 2);
		rightW = leftW;
		addSaveAndCancel("Write the changes back to the item", () -> {
			onSave.accept(result());
			close();
		});
		general.build(leftX, leftY, leftW, leftH, null, this::buildGeneral);
		condition.build(rightX, rightY, rightW, rightH, condTab, this::buildCondition);
	}

	private int buildGeneral(Consumer<net.minecraft.client.gui.components.AbstractWidget> add, int scroll) {
		FormBuilder left = new FormBuilder(this.font, add, leftX + 8, leftY + 8 - scroll, leftW - 16);
		left.heading("Timing & movement");
		left.number("Delay (ticks)", "Ticks the use button must be held before the charge becomes active (20 ticks = 1 s).",
			delayTicks, 0, Integer.MAX_VALUE, 1, true, v -> delayTicks = (int) v);
		left.number("Contact cooldown", "Ticks before the same entity can be hit again during one charge. Default 10.",
			contactCooldownTicks, 0, Integer.MAX_VALUE, 1, true, v -> contactCooldownTicks = (int) v);
		left.number("Forward movement", "How far the item moves forward in the hand while charging. Only looks, the player doesn't move (spears: 0.38).",
			forwardMovement, -1000, 1000, 0.1, false, v -> forwardMovement = (float) v);
		left.number("Damage multiplier", "Multiplier applied to the speed-based damage. Default 1.",
			damageMultiplier, -1000, 1000, 0.1, false, v -> damageMultiplier = (float) v);
		left.gap(4);
		left.heading("Sounds");
		left.dropdown("Sound", "Sound played when the charge starts. None = silent.", soundOptions(),
			sound.map(Choices::id).orElse(NONE), sound.map(Choices::shortId).orElse("none"), true, e -> sound = pickSound(e.id()));
		left.dropdown("Hit sound", "Sound played when the charge hits an entity. None = silent.", chargeHitSounds(),
			hitSound.map(Choices::id).orElse(NONE), hitSound.map(Choices::shortId).orElse("none"), true, e -> hitSound = pickSound(e.id()));

		return left.y();
	}

	private int buildCondition(Consumer<net.minecraft.client.gui.components.AbstractWidget> add, int scroll) {
		int rx = rightX + 8;
		int rw = rightW - 16;
		int ry = rightY - scroll;
		add.accept(new TextLabel(rx, ry + 8, rw, 12, Component.literal("Conditions (speed in blocks/second)"), COL_HEADING));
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
			add.accept(b);
		}
		FormBuilder right = new FormBuilder(this.font, add, rx, ry + 46, rw);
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

		return right.y();
	}

	public static List<RegistrySearchList.Entry> soundOptions() {
		return Sounds.ranged(NONE, "None (no sound)");
	}

	/** Every client plays the hit sound of a charge by itself, so a range does nothing. */
	public static List<RegistrySearchList.Entry> chargeHitSounds() {
		Choices.SoundList out = Sounds.ranged(NONE, "None (no sound)");
		out.ranged = false;
		return out;
	}

	/** Maps a picked dropdown id to an optional sound ({@link #NONE} = empty). */
	public static Optional<Holder<SoundEvent>> pickSound(String id) {
		if (id == null || NONE.equals(id)) return Optional.empty();
		return Optional.ofNullable(Sounds.holder(id));
	}

	public static String describe(Optional<KineticWeapon.Condition> c) {
		return c.map(x -> "≤ " + x.maxDurationTicks() + " ticks, speed ≥ " + FormBuilder.fmt(x.minSpeed(), false)
			+ ", relative ≥ " + FormBuilder.fmt(x.minRelativeSpeed(), false)).orElse("never");
	}
}
