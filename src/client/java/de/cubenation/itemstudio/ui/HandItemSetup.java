package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.AdventureModePredicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.component.KineticWeapon;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.item.component.SwingAnimation;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Weapons, tools, spears and shields in one form: what the item can do is a list of abilities that are switched on and
 * off and combined freely. The four tiles open the same form and only differ in the ability they start with.
 * <p>
 * An ability writes only what differs from the item, so that opening and saving changes nothing.
 */
final class HandItemSetup extends ItemSetup {
	enum Kind {
		WEAPON("Weapon", "Damage and speed", "minecraft:iron_sword"),
		TOOL("Tool", "Mines blocks", "minecraft:iron_pickaxe"),
		SHIELD("Shield", "Blocks attacks", "minecraft:shield"),
		SPEAR("Spear", "Charge attack, reach", "minecraft:iron_spear");

		final String name, description, template;

		Kind(String name, String description, String template) {
			this.name = name;
			this.description = description;
			this.template = template;
		}
	}

	private static final String RANGE = "minecraft:block_interaction_range";
	/** What a player has without modifiers. */
	private static final double NORMAL_BLOCK_RANGE = 4.5;
	/** The player's own reach, which counts without attack_range. */
	private static final AttackRange NORMAL_REACH = new AttackRange(0, 3, 0, 5, 0, 1);

	private final Kind kind;
	/** The item before the setup. */
	private ItemStack base = ItemStack.EMPTY;
	private String basedOn = SetupKit.NONE;
	private int selected;

	private final Hit hit = new Hit();
	private final Reach reach = new Reach();
	private final Stab stab = new Stab();
	private final Charge charge = new Charge();
	private final Block block = new Block();
	private final Mine mine = new Mine();
	private final Wear wear = new Wear();
	private final List<Ability> abilities = List.of(hit, stab, charge, block, mine, reach, wear);

	private final WhileUsing using = new WhileUsing();
	private final GearSetups.Durability durability = new GearSetups.Durability();
	private final GearSetups.EnchantRepair er = new GearSetups.EnchantRepair();

	HandItemSetup(Kind kind) {
		super(kind.name, GearSetups.GROUP, kind.description, kind.template);
		this.kind = kind;
	}

	// ---------------------------------------------------------------- which tile

	/** The tile that fits the item best, null if it is nothing to hold in the hand and use. */
	private static Kind kindOf(ItemStack s) {
		if (s.has(DataComponents.KINETIC_WEAPON)) return Kind.SPEAR;
		if (s.has(DataComponents.BLOCKS_ATTACKS)) return Kind.SHIELD;
		if (minesLikeTool(s) || s.is(net.minecraft.tags.ItemTags.PICKAXES) || s.is(net.minecraft.tags.ItemTags.AXES) || s.is(net.minecraft.tags.ItemTags.SHOVELS)
			|| s.is(net.minecraft.tags.ItemTags.HOES)) return Kind.TOOL;
		if (SetupKit.changed(s, DataComponents.TOOL) && s.has(DataComponents.TOOL) && !hits(s)) return Kind.TOOL;
		return ItemTemplates.isWeapon(s.getItem()) || hits(s) ? Kind.WEAPON : null;
	}

	/** Has the rules of a pickaxe, axe, shovel or hoe; those of a sword don't count. */
	private static boolean minesLikeTool(ItemStack s) {
		var tool = s.get(DataComponents.TOOL);
		return tool != null && tool.rules().stream().anyMatch(rule -> rule.blocks().unwrapKey().filter(k -> k.location().getPath().startsWith("mineable/")).isPresent());
	}

	private static boolean hits(ItemStack s) {
		var modifiers = s.get(DataComponents.ATTRIBUTE_MODIFIERS);
		return s.has(DataComponents.WEAPON) || s.has(DataComponents.PIERCING_WEAPON) || modifiers != null && modifiers.modifiers().stream()
			.anyMatch(m -> m.attribute().is(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE));
	}

	@Override
	public boolean isKindOf(ItemStack s) {
		return kindOf(s) == kind;
	}

	@Override
	public boolean isPresent(ItemStack s) {
		if (kindOf(s) != kind) return false;
		for (Ability a : abilities) {
			if (!a.switchable) continue;
			for (var type : a.components) if (SetupKit.changed(s, type)) return true;
		}
		return false;
	}

	@Override
	public List<DataComponentType<?>> linkedComponents() {
		List<DataComponentType<?>> out = new ArrayList<>();
		for (Ability a : abilities) out.addAll(a.components);
		if (kind == Kind.SPEAR || kind == Kind.SHIELD) out.add(DataComponents.USE_EFFECTS);
		return out;
	}

	// ---------------------------------------------------------------- the form

	@Override
	public String title() {
		return "Weapon & Tool";
	}

	@Override
	public List<? extends Section> sections() {
		return abilities;
	}

	@Override
	public int selectedSection() {
		return selected;
	}

	@Override
	public void selectSection(int index) {
		selected = index;
	}

	@Override
	public void focus(DataComponentType<?> type) {
		for (Ability a : abilities) if (a.components.contains(type)) selected = abilities.indexOf(a);
		if (type == DataComponents.USE_EFFECTS) selected = abilities.indexOf(charge.on ? charge : block);
	}

	/** The ability the tile is about. */
	private Ability main() {
		return switch (kind) {
			case WEAPON -> hit;
			case TOOL -> mine;
			case SHIELD -> block;
			case SPEAR -> charge;
		};
	}

	@Override
	public String note() {
		return main().warning();
	}

	@Override
	public void load(ItemStack s, HolderLookup.Provider r) {
		base = s.copy();
		basedOn = SetupKit.NONE;
		readBase(r);
		selected = abilities.indexOf(main());
		if (main().on && (kind != Kind.TOOL || mine.isTool())) return;
		if (abilities.stream().noneMatch(a -> a.switchable && a.on)) {
			pickBase(kind.template, r);
		} else {
			// it stays what it is and learns something new
			main().switchOn(r);
			if (kind == Kind.SPEAR) {
				if (!stab.on) stab.switchOn(r);
				reach.read(SetupKit.proto(kind.template), r);
			}
		}
	}

	private void readBase(HolderLookup.Provider r) {
		for (Ability a : abilities) a.read(base, r);
		using.load(base);
		durability.load(base, base, 250);
		er.load(base, r);
	}

	/** Takes over everything a vanilla item can do; {@link SetupKit#NONE} = what the item could do before. */
	private void pickBase(String id, HolderLookup.Provider r) {
		basedOn = id;
		for (Ability a : abilities) a.filled = false;
		if (SetupKit.NONE.equals(id)) {
			readBase(r);
			return;
		}
		ItemStack p = SetupKit.proto(id);
		for (Ability a : abilities) a.read(p, r);
		using.load(p);
		durability.loadTemplate(p, 250);
		er.load(p, r);
	}

	@Override
	public void build(FormBuilder form, SetupContext ctx) {
		List<RegistrySearchList.Entry> bases = new ArrayList<>();
		bases.add(RegistrySearchList.Entry.of(SetupKit.NONE, "This item"));
		bases.addAll(ItemTemplates.handItems());
		form.dropdown("Based on", "Copies everything a vanilla item can do and its values. Sweeping, throwing and the mace's smash only work if the item itself is such a weapon.",
			bases, basedOn, SetupKit.label(bases, basedOn), false, e -> {
				pickBase(e.id(), ctx.registries());
				ctx.rebuild().run();
			});
	}

	@Override
	public void apply(ItemStack s, HolderLookup.Provider r) {
		if (!SetupKit.NONE.equals(basedOn)) {
			ItemStack p = SetupKit.proto(basedOn);
			for (var type : ItemTemplates.COMBAT) if (!p.has(type)) s.remove(type);
			for (var type : List.of(DataComponents.WEAPON, DataComponents.TOOL, DataComponents.BLOCKS_ATTACKS)) if (!p.has(type)) s.remove(type);
			if (!hits(p)) SetupKit.removeModifiers(s, Set.of(GearSetups.DAMAGE, GearSetups.SPEED), r);
			SetupKit.copyBehaviour(s, basedOn, r);
			// a chestplate that blocks is still worn
			if (base.has(DataComponents.EQUIPPABLE)) s.set(DataComponents.EQUIPPABLE, base.get(DataComponents.EQUIPPABLE));
			if (!base.has(DataComponents.MAX_DAMAGE)) s.setCount(1);
		}
		for (Ability a : abilities) {
			if (a.on) a.write(s, r);
			else a.remove(s, r);
		}
		if (charge.on || block.on) using.applyMovement(s);
	}

	private static String num(double v) {
		return FormBuilder.fmt(v, false);
	}

	// ---------------------------------------------------------------- abilities

	private abstract class Ability extends Section {
		final List<DataComponentType<?>> components;
		final boolean switchable;
		boolean on = true;
		/** Was on before: switching it on again brings the values back. */
		private boolean filled;

		Ability(String name, String help, boolean switchable, DataComponentType<?>... components) {
			super(name, help);
			this.switchable = switchable;
			this.components = List.of(components);
		}

		@Override
		public Boolean isOn() {
			return switchable ? on : null;
		}

		@Override
		public void setOn(boolean on, HolderLookup.Provider r) {
			if (this.on) filled = true;
			if (on && !filled) switchOn(r);
			this.on = on;
		}

		/** Takes over whether the item can do this, and how. */
		abstract void read(ItemStack s, HolderLookup.Provider r);

		/** Values to start with: of the item if it had the ability, else of a vanilla one. */
		void switchOn(HolderLookup.Provider r) {
			read(base, r);
			if (!on) read(SetupKit.proto(template()), r);
			on = true;
		}

		String template() {
			return "minecraft:iron_sword";
		}

		abstract void write(ItemStack s, HolderLookup.Provider r);

		void remove(ItemStack s, HolderLookup.Provider r) {
		}
	}

	private final class Hit extends Ability {
		private double damage, speed, disableShield, minCharge;
		private int damagePerHit;

		Hit() {
			super("Hit", "Damage and speed of a normal attack.", true, DataComponents.WEAPON, DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.MINIMUM_ATTACK_CHARGE);
		}

		@Override
		public String summary() {
			return num(damage) + " damage, " + num(speed) + "/s";
		}

		private static double damageOf(ItemStack s, HolderLookup.Provider r) {
			return SetupKit.amount(SetupKit.list(s, DataComponents.ATTRIBUTE_MODIFIERS, r), GearSetups.DAMAGE, 0) + 1;
		}

		private static double speedOf(ItemStack s, HolderLookup.Provider r) {
			return SetupKit.amount(SetupKit.list(s, DataComponents.ATTRIBUTE_MODIFIERS, r), GearSetups.SPEED, 0) + 4;
		}

		@Override
		void read(ItemStack s, HolderLookup.Provider r) {
			on = hits(s);
			damage = damageOf(s, r);
			speed = speedOf(s, r);
			CompoundTag w = SetupKit.compound(s, DataComponents.WEAPON, r);
			damagePerHit = w.getIntOr("item_damage_per_attack", 1);
			disableShield = w.getFloatOr("disable_blocking_for_seconds", 0f);
			minCharge = s.getOrDefault(DataComponents.MINIMUM_ATTACK_CHARGE, 0f);
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			form.number("Attack damage", "Damage per hit including the player's base damage of 1 (iron sword: 6, diamond sword: 7). A charge doesn't use it, its damage comes from the speed.",
				damage, 0, 2048, 0.5, false, v -> damage = v);
			form.number("Attack speed", "Full-strength attacks per second (sword: 1.6, axe: 0.8-1.0, fist: 4).",
				speed, 0, 1024, 0.1, false, v -> speed = v);
			form.number("Minimum attack charge", "How far the attack cooldown must be recharged before you can hit again (0 = always, like a sword; 1 = fully, like a spear).",
				minCharge, 0, 1, 0.1, false, v -> minCharge = v);
			form.number("Disable blocking (s)", "Seconds a blocking shield is disabled when hit (axe: 5, 0 = never).",
				disableShield, 0, 1000, 0.5, false, v -> disableShield = v);
			if (!durability.unbreakable()) {
				form.number("Item damage per attack", "Durability lost per attack (sword: 1, tools: 2).", damagePerHit, 0, 1000, 1, true, v -> damagePerHit = (int) v);
			}
		}

		@Override
		void write(ItemStack s, HolderLookup.Provider r) {
			boolean was = hits(s);
			if (!was || damage != damageOf(s, r) || speed != speedOf(s, r)) {
				SetupKit.setAmount(s, GearSetups.DAMAGE, GearSetups.DAMAGE_ID, damage - 1, r);
				SetupKit.setAmount(s, GearSetups.SPEED, GearSetups.SPEED_ID, speed - 4, r);
			}
			if (!was || s.has(DataComponents.WEAPON) || damagePerHit != 1 || disableShield != 0) {
				CompoundTag w = SetupKit.compound(s, DataComponents.WEAPON, r);
				w.putInt("item_damage_per_attack", damagePerHit);
				w.putFloat("disable_blocking_for_seconds", (float) disableShield);
				SetupKit.put(s, DataComponents.WEAPON, w, r);
			}
			if ((float) minCharge != s.getOrDefault(DataComponents.MINIMUM_ATTACK_CHARGE, 0f)) {
				if (minCharge == 0) s.remove(DataComponents.MINIMUM_ATTACK_CHARGE);
				else s.set(DataComponents.MINIMUM_ATTACK_CHARGE, (float) minCharge);
			}
		}

		@Override
		void remove(ItemStack s, HolderLookup.Provider r) {
			if (!hits(s)) return;
			s.remove(DataComponents.WEAPON);
			s.remove(DataComponents.MINIMUM_ATTACK_CHARGE);
			SetupKit.removeModifiers(s, Set.of(GearSetups.DAMAGE, GearSetups.SPEED), r);
		}
	}

	private final class Stab extends Ability {
		private boolean knockback, dismounts;
		private Optional<Holder<SoundEvent>> sound = Optional.empty(), hitSound = Optional.empty();

		Stab() {
			super("Stab", "Attacks like a spear: hits everything in a line instead of one target. No critical or sweeping hits.", true, DataComponents.PIERCING_WEAPON);
		}

		@Override
		public String summary() {
			return "hits all in a line";
		}

		@Override
		public String warning() {
			return on && mine.isTool() ? "An item that stabs can't mine blocks." : null;
		}

		@Override
		void read(ItemStack s, HolderLookup.Provider r) {
			PiercingWeapon stab = s.get(DataComponents.PIERCING_WEAPON);
			on = stab != null;
			knockback = stab == null || stab.dealsKnockback();
			dismounts = stab != null && stab.dismounts();
			sound = stab == null ? Optional.of(SoundEvents.SPEAR_ATTACK) : stab.sound();
			hitSound = stab == null ? Optional.of(SoundEvents.SPEAR_HIT) : stab.hitSound();
		}

		@Override
		String template() {
			return Kind.SPEAR.template;
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			form.toggle("Deals knockback", "Pushes back everything it hits.", knockback, v -> knockback = v);
			form.toggle("Dismounts", "Knocks riders off their mount.", dismounts, v -> dismounts = v);
			form.dropdown("Sound", "Sound of the stab.", KineticWeaponStudioScreen.soundOptions(), sound.map(Choices::id).orElse(KineticWeaponStudioScreen.NONE),
				sound.map(Choices::shortId).orElse("none"), true, e -> sound = KineticWeaponStudioScreen.pickSound(e.id()));
			form.dropdown("Hit sound", "Sound when the stab hits something.", KineticWeaponStudioScreen.soundOptions(), hitSound.map(Choices::id).orElse(KineticWeaponStudioScreen.NONE),
				hitSound.map(Choices::shortId).orElse("none"), true, e -> hitSound = KineticWeaponStudioScreen.pickSound(e.id()));
			form.note("Damage and speed are under Hit, how far it goes under Reach.");
		}

		@Override
		void write(ItemStack s, HolderLookup.Provider r) {
			boolean was = s.has(DataComponents.PIERCING_WEAPON);
			s.set(DataComponents.PIERCING_WEAPON, new PiercingWeapon(knockback, dismounts, sound, hitSound));
			// it also moves like a spear
			if (!was) s.set(DataComponents.ATTACK_ANIMATION, new SwingAnimation(SwingAnimationType.STAB, s.getAttackAnimation().duration()));
		}

		@Override
		void remove(ItemStack s, HolderLookup.Provider r) {
			if (!s.has(DataComponents.PIERCING_WEAPON)) return;
			s.remove(DataComponents.PIERCING_WEAPON);
			SwingAnimation swing = s.getAttackAnimation();
			if (swing.type() == SwingAnimationType.STAB) s.set(DataComponents.ATTACK_ANIMATION, new SwingAnimation(SwingAnimationType.WHACK, swing.duration()));
		}
	}

	private final class Charge extends Ability {
		private KineticWeapon charge = KineticWeaponStudioScreen.defaultValue();

		Charge() {
			super("Charge", HelpText.withKeys("Hold {use} and run or ride into a target: the faster you are, the more damage."), true, DataComponents.KINETIC_WEAPON);
		}

		@Override
		public String summary() {
			return "×" + num(charge.damageMultiplier()) + " with speed";
		}

		@Override
		public String warning() {
			if (!on) return null;
			String taken = SetupKit.useTaken(base, "charges");
			return taken != null ? taken : block.on ? "Block uses the same key and comes first, so it never charges." : null;
		}

		@Override
		void read(ItemStack s, HolderLookup.Provider r) {
			on = s.has(DataComponents.KINETIC_WEAPON);
			charge = s.getOrDefault(DataComponents.KINETIC_WEAPON, KineticWeaponStudioScreen.defaultValue());
		}

		@Override
		String template() {
			return Kind.SPEAR.template;
		}

		@Override
		void switchOn(HolderLookup.Provider r) {
			boolean had = base.has(DataComponents.KINETIC_WEAPON);
			super.switchOn(r);
			// a charge without speed does no damage
			if (!had && !block.on) using.load(SetupKit.proto(template()));
		}

		/** The charge with other values for the fields shown in the form. */
		private void set(int delay, float multiplier, Optional<KineticWeapon.Condition> hit) {
			charge = new KineticWeapon(charge.contactCooldownTicks(), delay, charge.dismountConditions(), charge.knockbackConditions(), hit,
				charge.forwardMovement(), multiplier, charge.sound(), charge.hitSound());
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			form.number("Delay (ticks)", "How long to hold it before the charge hits (20 ticks = 1 s).", charge.delayTicks(), 0, 72000, 1, true,
				v -> set((int) v, charge.damageMultiplier(), charge.damageConditions()));
			form.number("Damage multiplier", "Multiplies the damage, which grows with the speed towards the target.", charge.damageMultiplier(), -1000, 1000, 0.1, false,
				v -> set(charge.delayTicks(), (float) v, charge.damageConditions()));
			charge.damageConditions().ifPresent(c -> {
				form.number("Max duration (ticks)", "How long the charge deals damage before you have to start again (20 ticks = 1 s).", c.maxDurationTicks(), 0, 72000, 5, true,
					v -> set(charge.delayTicks(), charge.damageMultiplier(), charge.damageConditions().map(o -> new KineticWeapon.Condition((int) v, o.minSpeed(), o.minRelativeSpeed()))));
				form.number("Min relative speed", "Speed towards the target needed for damage (blocks per second).", c.minRelativeSpeed(), 0, 1000, 0.5, false,
					v -> set(charge.delayTicks(), charge.damageMultiplier(), charge.damageConditions().map(o -> new KineticWeapon.Condition(o.maxDurationTicks(), o.minSpeed(), (float) v))));
			});
			using.buildMovement(form, "charging");
			form.button("\u2726 All charge settings\u2026", "Knockback, dismounting, cooldown and sounds in the Kinetic Weapon Studio.", 0xFF38BDF8, () -> {
				var mc = net.minecraft.client.Minecraft.getInstance();
				mc.gui.setScreen(new KineticWeaponStudioScreen(mc.gui.screen(), charge, v -> charge = v));
			});
		}

		@Override
		void write(ItemStack s, HolderLookup.Provider r) {
			s.set(DataComponents.KINETIC_WEAPON, charge);
		}

		@Override
		void remove(ItemStack s, HolderLookup.Provider r) {
			s.remove(DataComponents.KINETIC_WEAPON);
		}
	}

	private final class Block extends Ability {
		private double delay, blockedPercent, loadedPercent, cooldownScale;

		Block() {
			super("Block", HelpText.withKeys("Hold {use} to block attacks from the front."), true, DataComponents.BLOCKS_ATTACKS);
		}

		@Override
		public String summary() {
			return num(blockedPercent) + "% from the front";
		}

		@Override
		public String warning() {
			return on ? SetupKit.useTaken(base, "blocks") : null;
		}

		private static CompoundTag valueOf(ItemStack s, HolderLookup.Provider r) {
			return s.has(DataComponents.BLOCKS_ATTACKS) ? SetupKit.compound(s, DataComponents.BLOCKS_ATTACKS, r)
				: SetupKit.protoTag(Kind.SHIELD.template, DataComponents.BLOCKS_ATTACKS, r) instanceof CompoundTag c ? c : new CompoundTag();
		}

		@Override
		void read(ItemStack s, HolderLookup.Provider r) {
			on = s.has(DataComponents.BLOCKS_ATTACKS);
			CompoundTag b = valueOf(s, r);
			delay = b.getFloatOr("block_delay_seconds", 0f);
			cooldownScale = b.getFloatOr("disable_cooldown_scale", 1f);
			// left out = blocks everything, an empty list = nothing
			ListTag red = b.getListOrEmpty("damage_reductions");
			double factor = !b.contains("damage_reductions") ? 1 : !red.isEmpty() && red.get(0) instanceof CompoundTag c ? c.getFloatOr("factor", 1f) : 0;
			blockedPercent = loadedPercent = Math.round(factor * 10000) / 100.0;
		}

		@Override
		String template() {
			return Kind.SHIELD.template;
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			form.number("Block delay (s)", "Seconds after raising until it blocks (shield: 0.25).", delay, 0, 60, 0.05, false, v -> delay = v);
			form.number("Damage blocked %", "Share of the damage from the front that is blocked (shield: 100).", blockedPercent, 0, 100, 5,
				false, v -> blockedPercent = v);
			form.number("Disable cooldown ×", "Multiplier for how long axes disable it (0 = axes cannot disable it).", cooldownScale, 0, 100,
				0.25, false, v -> cooldownScale = v);
			using.buildMovement(form, "blocking");
		}

		@Override
		void write(ItemStack s, HolderLookup.Provider r) {
			CompoundTag b = valueOf(s, r);
			b.putFloat("block_delay_seconds", (float) delay);
			b.putFloat("disable_cooldown_scale", (float) cooldownScale);
			if (blockedPercent != loadedPercent) {
				ListTag red = b.getListOrEmpty("damage_reductions").copy();
				if (red.isEmpty()) {
					CompoundTag c = new CompoundTag();
					c.putFloat("base", 0);
					c.putFloat("horizontal_blocking_angle", 90);
					red.add(c);
				}
				if (red.get(0) instanceof CompoundTag c) c.putFloat("factor", (float) (blockedPercent / 100.0));
				b.put("damage_reductions", red);
			}
			SetupKit.put(s, DataComponents.BLOCKS_ATTACKS, b, r);
		}

		@Override
		void remove(ItemStack s, HolderLookup.Provider r) {
			s.remove(DataComponents.BLOCKS_ATTACKS);
		}
	}

	private final class Mine extends Ability {
		private static final List<RegistrySearchList.Entry> TYPES = SetupKit.itemEntries(List.of(
			"minecraft:iron_pickaxe", "minecraft:iron_axe", "minecraft:iron_shovel", "minecraft:iron_hoe", "minecraft:iron_sword", "minecraft:shears"));
		/** Rules that match no vanilla tool, e.g. those of a sword. */
		private static final String CUSTOM = "custom";

		private String type = "pickaxe";
		private String tier = "iron";
		private double miningSpeed = 6;
		private int damagePerBlock = 1;
		private boolean adventure, adventureLoaded;
		/** Copy the vanilla tool: type or tier were picked. Otherwise the item's own rules stay. */
		private boolean copyTool;
		private String loadedType;
		private double loadedSpeed;

		Mine() {
			super("Mine", "Which blocks it mines fast and which ones drop something.", true, DataComponents.TOOL, DataComponents.CAN_BREAK);
		}

		@Override
		public String summary() {
			return type.equals(CUSTOM) ? "own rules" : !tiered() ? "like " + (type.equals("sword") ? "a sword" : "shears") : Choices.pretty(tier) + " " + Choices.pretty(type);
		}

		/** Pickaxe, axe, shovel and hoe; the rules of swords and shears are the same for every material. */
		private boolean tiered() {
			return !List.of(CUSTOM, "sword", "shears").contains(type);
		}

		/** Made for mining, unlike a sword that also has a few rules. */
		private boolean isTool() {
			return on && (!type.equals(CUSTOM) && !type.equals("sword") || SetupKit.changed(base, DataComponents.TOOL));
		}

		@Override
		public String warning() {
			return stab.warning();
		}

		private String protoId() {
			return type.equals("shears") ? "minecraft:shears" : "minecraft:" + (tiered() ? tier : "iron") + "_" + type;
		}

		@Override
		String template() {
			return Kind.TOOL.template;
		}

		@Override
		void read(ItemStack s, HolderLookup.Provider r) {
			on = s.has(DataComponents.TOOL);
			copyTool = false;
			CompoundTag tool = SetupKit.compound(s, DataComponents.TOOL, r);
			String rules = tool.getListOrEmpty("rules").toString();
			type = CUSTOM;
			for (String t : List.of("pickaxe", "axe", "shovel", "hoe")) if (rules.contains("mineable/" + t + "\"")) type = t;
			if (rules.contains("sword_efficient")) type = "sword";
			if (rules.contains("shears_major_breaking_speed")) type = "shears";
			loadedType = type;
			for (String t : ItemTemplates.tiers("pickaxe")) if (rules.contains("incorrect_for_" + t + "_tool")) tier = t;
			if (rules.contains("incorrect_for_gold_tool")) tier = "golden";
			if (rules.contains("incorrect_for_wooden_tool")) tier = "wooden";
			readSpeed(tool);
			loadedSpeed = miningSpeed;
			adventure = adventureLoaded = base.has(DataComponents.CAN_BREAK);
		}

		@Override
		void switchOn(HolderLookup.Provider r) {
			super.switchOn(r);
			// only rules of a sword or the like: the tile is about a real tool
			if (!isTool()) {
				type = "pickaxe";
				tier = "iron";
			}
			if (!base.has(DataComponents.TOOL) || !type.equals(loadedType)) pickTool(r);
		}

		/** Speed of a rule; blocks that break at once (bamboo with a sword) don't count. */
		private static float finite(CompoundTag rule) {
			float speed = rule.getFloatOr("speed", 0);
			return speed < 1e6f ? speed : 0;
		}

		private void readSpeed(CompoundTag tool) {
			miningSpeed = 0;
			for (Tag rule : tool.getListOrEmpty("rules")) {
				if (rule instanceof CompoundTag c && c.contains("speed")) miningSpeed = Math.max(miningSpeed, finite(c));
			}
			if (miningSpeed == 0) miningSpeed = tool.getFloatOr("default_mining_speed", 1f);
			damagePerBlock = tool.getIntOr("damage_per_block", 1);
		}

		private void pickTool(HolderLookup.Provider r) {
			copyTool = true;
			readSpeed(SetupKit.compound(SetupKit.proto(protoId()), DataComponents.TOOL, r));
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			List<RegistrySearchList.Entry> types = new ArrayList<>();
			for (RegistrySearchList.Entry e : TYPES) {
				String t = e.id().substring(e.id().indexOf('_') + 1);
				types.add(RegistrySearchList.Entry.ofItem(t, Choices.pretty(t), e.icon()));
			}
			boolean custom = type.equals(CUSTOM);
			form.dropdown("Tool type", "Which blocks it mines fast. Also sets what it does to blocks when used: axes strip logs, hoes till, shovels make paths. Swords are fast on cobwebs and bamboo, shears on cobwebs, leaves and wool.",
				types, type, custom ? "Own rules" : Choices.pretty(type), false, e -> {
					type = e.id();
					pickTool(ctx.registries());
					ctx.rebuild().run();
				});
			List<RegistrySearchList.Entry> tiers = new ArrayList<>();
			for (String t : !tiered() ? List.<String>of() : ItemTemplates.tiers(type)) {
				ItemStack p = SetupKit.proto("minecraft:" + t + "_" + type);
				if (!p.isEmpty()) tiers.add(RegistrySearchList.Entry.ofItem(t, Choices.pretty(t), p));
			}
			if (tiered()) form.dropdown("Tier", "Which blocks drop items (e.g. diamond ore needs iron or better). Also sets the speed; for damage and durability too, use \"Based on\".",
				tiers, tier, Choices.pretty(tier), false, e -> {
					tier = e.id();
					pickTool(ctx.registries());
					ctx.rebuild().run();
				});
			form.number("Mining speed", tiered() ? "Speed on matching blocks (iron: 6, diamond: 8, netherite: 9, gold: 12)." : "Speed on the blocks it is fastest on; slower ones keep theirs.", miningSpeed, 0, 1000, 1,
				false, v -> miningSpeed = v);
			if (!durability.unbreakable()) {
				form.number("Damage per block", "Durability lost per mined block.", damagePerBlock, 0, 1000, 1, true, v -> damagePerBlock = (int) v);
			}
			if (tiered() || adventureLoaded) {
				form.toggle("Can break in Adventure", adventureLoaded ? "Players in Adventure mode may break blocks with it. Its own list (can_break) stays as it is."
					: "Players in Adventure mode may break the blocks this tool mines (writes can_break).", adventure, v -> adventure = v);
			}
		}

		@Override
		void write(ItemStack s, HolderLookup.Provider r) {
			boolean ownBlocks = adventureLoaded && !base.get(DataComponents.CAN_BREAK).equals(GearSetups.minedBlocks(loadedType, r));
			if (copyTool) {
				SetupKit.copyFrom(s, protoId(), DataComponents.TOOL, DataComponents.BLOCK_TRANSFORMER);
				if (!SetupKit.proto(protoId()).has(DataComponents.BLOCK_TRANSFORMER)) s.remove(DataComponents.BLOCK_TRANSFORMER);
			}
			CompoundTag tool = SetupKit.compound(s, DataComponents.TOOL, r);
			if (copyTool || miningSpeed != loadedSpeed) {
				// slower rules for other blocks keep their speed
				ListTag rules = tool.getListOrEmpty("rules").copy();
				float fastest = 0;
				for (Tag rule : rules) if (rule instanceof CompoundTag c) fastest = Math.max(fastest, finite(c));
				for (Tag rule : rules) {
					if (rule instanceof CompoundTag c && c.contains("speed") && c.getFloatOr("speed", 0) == fastest) c.putFloat("speed", (float) miningSpeed);
				}
				if (fastest == 0) tool.putFloat("default_mining_speed", (float) miningSpeed);
				tool.put("rules", rules);
			}
			tool.putInt("damage_per_block", damagePerBlock);
			SetupKit.put(s, DataComponents.TOOL, tool, r);
			if (adventure) {
				AdventureModePredicate mined = tiered() ? GearSetups.minedBlocks(type, r) : null;
				if (!ownBlocks && mined != null) s.set(DataComponents.CAN_BREAK, mined);
			} else if (adventureLoaded) {
				s.remove(DataComponents.CAN_BREAK);
			}
		}

		@Override
		void remove(ItemStack s, HolderLookup.Provider r) {
			if (!s.has(DataComponents.TOOL)) return;
			s.remove(DataComponents.TOOL);
			s.remove(DataComponents.BLOCK_TRANSFORMER);
		}
	}

	private final class Reach extends Ability {
		private double min, max, blocks;
		/** Also has the values that aren't in the form: Creative, hitbox margin and mob factor. */
		private AttackRange from = NORMAL_REACH;

		Reach() {
			super("Reach", "How far away it hits and mines.", false, DataComponents.ATTACK_RANGE);
		}

		@Override
		public String summary() {
			return "hits " + (min > 0 ? num(min) + "-" : "") + num(max) + ", mines " + num(blocks);
		}

		private static double blocksOf(ItemStack s, HolderLookup.Provider r) {
			return NORMAL_BLOCK_RANGE + SetupKit.amount(SetupKit.list(s, DataComponents.ATTRIBUTE_MODIFIERS, r), RANGE, 0);
		}

		@Override
		void read(ItemStack s, HolderLookup.Provider r) {
			// without attack_range the player's own reach counts
			from = s.getOrDefault(DataComponents.ATTACK_RANGE, NORMAL_REACH);
			min = from.minReach();
			max = from.maxReach();
			blocks = blocksOf(s, r);
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			form.number("Min reach", "Closer targets are not hit (normal: 0, spears: 2).", min, 0, 64, 0.5, false, v -> min = v);
			form.number("Max reach", "How many blocks away it hits (normal: 3, spears: 4.5). Creative mode reaches 2 blocks further.", max, 0, 64, 0.5, false, v -> max = v);
			form.number("Block interaction range", "How many blocks away you can mine and place blocks while holding it (normal: 4.5). Creative mode reaches 0.5 further. "
				+ "Writes an attribute modifier.", blocks, 0, 64, 0.5, false, v -> blocks = v);
		}

		@Override
		void write(ItemStack s, HolderLookup.Provider r) {
			AttackRange range = from;
			if (min != from.minReach() || max != from.maxReach()) {
				if (min > max) throw new IllegalArgumentException("Min reach is above max reach");
				// Creative has its own values: they keep their distance to the normal ones
				range = new AttackRange((float) min, (float) max,
					Mth.clamp((float) min + from.minCreativeReach() - from.minReach(), 0, 64),
					Mth.clamp((float) max + from.maxCreativeReach() - from.maxReach(), 0, 64), from.hitboxMargin(), from.mobFactor());
			}
			if (!range.equals(s.getOrDefault(DataComponents.ATTACK_RANGE, NORMAL_REACH))) {
				if (range.equals(NORMAL_REACH)) s.remove(DataComponents.ATTACK_RANGE);
				else s.set(DataComponents.ATTACK_RANGE, range);
			}
			if (blocks != blocksOf(s, r)) {
				if (blocks == NORMAL_BLOCK_RANGE) SetupKit.removeAmount(s, RANGE, r);
				else SetupKit.setAmount(s, RANGE, "itemstudio:block_interaction_range", blocks - NORMAL_BLOCK_RANGE, r);
			}
		}
	}

	/** The state is in {@link #durability} and {@link #er}: their maximum comes from the template, the damage never. */
	private final class Wear extends Ability {
		Wear() {
			super("Durability & repair", "How long it lasts, how it is repaired and enchanted.", false);
		}

		@Override
		public String summary() {
			return durability.summary();
		}

		@Override
		void read(ItemStack s, HolderLookup.Provider r) {
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			durability.build(form, ctx);
			er.build(form, ctx);
		}

		@Override
		void write(ItemStack s, HolderLookup.Provider r) {
			durability.apply(s);
			er.apply(s, r);
		}
	}
}
