package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.component.KineticWeapon;
import net.minecraft.world.item.component.PiercingWeapon;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** "Gear" tiles: weapon, wearable, tool, shield, spear. */
final class GearSetups {
	private GearSetups() {
	}

	static final String GROUP = "Gear";
	static final String DAMAGE = "minecraft:attack_damage";
	static final String SPEED = "minecraft:attack_speed";
	static final String DAMAGE_ID = "minecraft:base_attack_damage";
	static final String SPEED_ID = "minecraft:base_attack_speed";

	/** Templates with the choice to change only the values below. */
	private static List<RegistrySearchList.Entry> withKeep(List<RegistrySearchList.Entry> templates) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		out.add(RegistrySearchList.Entry.of(SetupKit.NONE, "Keep this item's behaviour"));
		out.addAll(templates);
		return out;
	}

	/** Makes the item behave like the vanilla weapon, also if it was another kind of weapon before. */
	private static void copyWeapon(ItemStack s, String protoId, HolderLookup.Provider r) {
		ItemStack p = SetupKit.proto(protoId);
		if (p.isEmpty()) return;
		for (var type : ItemTemplates.COMBAT) if (!p.has(type)) s.remove(type);
		SetupKit.copyBehaviour(s, protoId, r);
	}

	/** Shared durability rows: unbreakable toggle and {@link DurabilityForm}. */
	static final class Durability {
		private final DurabilityForm form = new DurabilityForm();
		/** False: the item has no durability (e.g. a head) and keeps it that way. */
		private boolean wears = true;
		/** Only items without durability get the toggle for it. */
		private boolean askWears;

		/**
		 * @param item the edited item, for the damage
		 * @param src  the same item, or the vanilla template if the item isn't of this kind yet
		 */
		void load(ItemStack item, ItemStack src, int fallback) {
			form.load(item, fallback);
			form.loadMax(src, fallback);
			wears = item != src || item.has(DataComponents.MAX_DAMAGE);
			askWears = !wears;
		}

		/** Only the maximum; damage and Unbreakable always stay the item's own. */
		void loadTemplate(ItemStack src, int fallback) {
			form.loadMax(src, fallback);
			if (src.has(DataComponents.MAX_DAMAGE)) wears = true;
		}

		/** Nothing the item does costs durability. */
		boolean unbreakable() {
			return !wears || form.unbreakable();
		}

		void build(FormBuilder builder, SetupContext ctx) {
			if (askWears) {
				builder.toggle("Wears out", "Gives the item durability, so that it can break. It then doesn't stack.", wears, v -> {
					wears = v;
					ctx.rebuild().run();
				});
				if (!wears) return;
			}
			builder.toggle("Unbreakable", "Never loses durability.", form.unbreakable(), v -> {
				form.setUnbreakable(v);
				ctx.rebuild().run();
			});
			if (!form.unbreakable()) form.build(builder, () -> { });
		}

		void apply(ItemStack s) {
			if (!wears) return;
			form.apply(s);
			if (form.unbreakable()) s.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
			else s.remove(DataComponents.UNBREAKABLE);
		}
	}

	/** Shared rows: enchantability + repair material. */
	static final class EnchantRepair {
		int enchantability;
		String repair = SetupKit.NONE;

		void load(ItemStack s, HolderLookup.Provider r) {
			enchantability = SetupKit.enchantabilityOf(s, r);
			repair = SetupKit.repairOf(s, r);
		}

		void loadFrom(String protoId, HolderLookup.Provider r) {
			ItemStack p = SetupKit.proto(protoId);
			if (!p.isEmpty()) load(p, r);
		}

		void build(FormBuilder form, SetupContext ctx) {
			form.number("Enchantability", "How good enchantments from the enchanting table are (0 = cannot be enchanted there; iron: 14, gold: 22).",
				enchantability, 0, 100, 1, true, v -> enchantability = (int) v);
			List<RegistrySearchList.Entry> opts = SetupKit.repairOptions(ctx.registries());
			form.dropdown("Repair with", "Material that repairs it in an anvil.", opts, repair, SetupKit.label(opts, repair), true,
				e -> repair = e.id());
		}

		void apply(ItemStack s, HolderLookup.Provider r) {
			SetupKit.setEnchantability(s, enchantability, r);
			SetupKit.setRepair(s, repair, r);
		}
	}

	// ================================================================ Weapon

	static final class Weapon extends ItemSetup {
		private double damage, speed;
		private int damagePerHit;
		private double disableShield;
		private String basedOn = SetupKit.NONE;
		private final Durability durability = new Durability();
		private final EnchantRepair er = new EnchantRepair();

		Weapon() {
			super("Weapon", GROUP, "Damage and speed", "minecraft:iron_sword");
		}

		@Override
		public List<net.minecraft.core.component.DataComponentType<?>> linkedComponents() {
			return List.of(DataComponents.WEAPON, DataComponents.ATTRIBUTE_MODIFIERS);
		}

		@Override
		public boolean isKindOf(ItemStack s) {
			return ItemTemplates.isWeapon(s.getItem()) && !s.has(DataComponents.KINETIC_WEAPON);
		}

		@Override
		public boolean isPresent(ItemStack s) {
			return SetupKit.changed(s, DataComponents.WEAPON) || (SetupKit.changed(s, DataComponents.ATTRIBUTE_MODIFIERS)
				&& s.has(DataComponents.ATTRIBUTE_MODIFIERS) && s.get(DataComponents.ATTRIBUTE_MODIFIERS).toString().contains("attack_damage"));
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			boolean has = isPresent(s) || s.has(DataComponents.WEAPON);
			ItemStack src = has ? s : SetupKit.proto("minecraft:iron_sword");
			readStats(src, r);
			durability.load(s, src, 250);
			if (has) er.load(s, r);
			else er.loadFrom("minecraft:iron_sword", r);
		}

		private void readStats(ItemStack src, HolderLookup.Provider r) {
			ListTag mods = SetupKit.list(src, DataComponents.ATTRIBUTE_MODIFIERS, r);
			damage = SetupKit.amount(mods, DAMAGE, 0) + 1;
			speed = SetupKit.amount(mods, SPEED, 0) + 4;
			CompoundTag w = SetupKit.compound(src, DataComponents.WEAPON, r);
			damagePerHit = w.getIntOr("item_damage_per_attack", 1);
			disableShield = w.getFloatOr("disable_blocking_for_seconds", 0f);
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			List<RegistrySearchList.Entry> bases = withKeep(ItemTemplates.weapons());
			form.dropdown("Based on", "Copies the stats and behaviour of a vanilla weapon, e.g. the charge attack of a spear. "
				+ "Sweeping, throwing and the mace's smash only work if the item itself is such a weapon.",
				bases, basedOn, SetupKit.label(bases, basedOn), false, e -> {
					basedOn = e.id();
					if (!SetupKit.NONE.equals(basedOn)) {
						ItemStack p = SetupKit.proto(basedOn);
						readStats(p, ctx.registries());
						durability.loadTemplate(p, 250);
						er.load(p, ctx.registries());
					}
					ctx.rebuild().run();
				});
			form.heading("Combat");
			form.number("Attack damage", "Damage per hit including the player's base damage of 1 (iron sword: 6, diamond sword: 7).",
				damage, 0, 2048, 0.5, false, v -> damage = v);
			form.number("Attack speed", "Full-strength attacks per second (sword: 1.6, axe: 0.8-1.0, fist: 4).",
				speed, 0, 1024, 0.1, false, v -> speed = v);
			form.number("Disable shields (s)", "Seconds a blocking shield is disabled when hit (axe: 5, 0 = never).",
				disableShield, 0, 1000, 0.5, false, v -> disableShield = v);
			form.heading("Durability");
			durability.build(form, ctx);
			if (!durability.unbreakable()) {
				form.number("Durability per hit", "Durability lost per attack (sword: 1, tools: 2).", damagePerHit, 0, 1000, 1, true,
					v -> damagePerHit = (int) v);
			}
			form.heading("Enchanting & repair");
			er.build(form, ctx);
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			if (!SetupKit.NONE.equals(basedOn)) copyWeapon(s, basedOn, r);
			SetupKit.mergeModifiers(s, List.of(
				SetupKit.modifier(DAMAGE, DAMAGE_ID, damage - 1, "mainhand"),
				SetupKit.modifier(SPEED, SPEED_ID, speed - 4, "mainhand")), r);
			CompoundTag w = SetupKit.compound(s, DataComponents.WEAPON, r);
			w.putInt("item_damage_per_attack", damagePerHit);
			w.putFloat("disable_blocking_for_seconds", (float) disableShield);
			SetupKit.put(s, DataComponents.WEAPON, w, r);
			durability.apply(s);
			er.apply(s, r);
		}
	}

	// ================================================================ Wearable

	static final class Wearable extends ItemSetup {
		private static final List<RegistrySearchList.Entry> SLOTS = SetupKit.options(
			"head", "Head (helmet)", "chest", "Chest (chestplate)", "legs", "Legs (leggings)", "feet", "Feet (boots)");

		private String slot = "head";
		private String asset = SetupKit.NONE;
		private String sound = "minecraft:item.armor.equip_generic";
		private double armor, toughness, knockback;
		private boolean swappable = true, damageOnHurt = true;
		/** Stats and sound of the item when the setup was opened: only changed ones are written. Null: write all. */
		private String loadedStats, loadedSound;
		private final Durability durability = new Durability();
		private final EnchantRepair er = new EnchantRepair();

		Wearable() {
			super("Wearable", GROUP, "Armor and look", "minecraft:iron_chestplate");
		}

		private static String piece(String slot) {
			return switch (slot) {
				case "chest" -> "chestplate";
				case "legs" -> "leggings";
				case "feet" -> "boots";
				default -> "helmet";
			};
		}

		@Override
		public List<net.minecraft.core.component.DataComponentType<?>> linkedComponents() {
			return List.of(DataComponents.EQUIPPABLE, DataComponents.ATTRIBUTE_MODIFIERS);
		}

		@Override
		public boolean isKindOf(ItemStack s) {
			return isPresent(s);
		}

		@Override
		public boolean isPresent(ItemStack s) {
			var eq = s.get(DataComponents.EQUIPPABLE);
			return eq != null && eq.slot().getType() == net.minecraft.world.entity.EquipmentSlot.Type.HUMANOID_ARMOR
				&& !s.has(DataComponents.GLIDER);
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			CompoundTag eq = SetupKit.compound(s, DataComponents.EQUIPPABLE, r);
			boolean has = Set.of("head", "chest", "legs", "feet").contains(eq.getStringOr("slot", ""));
			ItemStack src = has ? s : SetupKit.proto("minecraft:iron_helmet");
			readFrom(src, r);
			durability.load(s, src, 165);
			if (has) {
				slot = eq.getStringOr("slot", "head");
				loadedStats = stats();
				loadedSound = sound;
				er.load(s, r);
			} else {
				slot = "head";
				er.loadFrom("minecraft:iron_helmet", r);
			}
		}

		private String stats() {
			return slot + " " + armor + " " + toughness + " " + knockback;
		}

		private void readFrom(ItemStack src, HolderLookup.Provider r) {
			CompoundTag eq = SetupKit.compound(src, DataComponents.EQUIPPABLE, r);
			asset = eq.getStringOr("asset_id", SetupKit.NONE);
			Tag snd = eq.get("equip_sound");
			sound = snd instanceof StringTag st ? st.value() : "minecraft:item.armor.equip_generic";
			swappable = eq.getBooleanOr("swappable", true);
			damageOnHurt = eq.getBooleanOr("damage_on_hurt", true);
			ListTag mods = SetupKit.list(src, DataComponents.ATTRIBUTE_MODIFIERS, r);
			armor = SetupKit.amount(mods, "minecraft:armor", 0);
			toughness = SetupKit.amount(mods, "minecraft:armor_toughness", 0);
			knockback = SetupKit.amount(mods, "minecraft:knockback_resistance", 0);
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			form.slotPicker("Slot", "Where it is worn. Head items can be any item (e.g. a block or a flower as a hat).",
				java.util.Set.of(slot), false, java.util.Set.of("head", "chest", "legs", "feet"), set -> {
					slot = set.iterator().next();
					ctx.rebuild().run();
				});
			ctx.add().accept(FormBuilder.actionDropdown(ctx.font(), form.x(), form.y(), form.width(), "material", ItemTemplates.armor(slot),
				"Copy stats & look from a vanilla armor piece…", false, e -> {
					ItemStack p = SetupKit.proto(e.id());
					readFrom(p, ctx.registries());
					durability.loadTemplate(p, 165);
					er.load(p, ctx.registries());
					ctx.rebuild().run();
				}).withTooltipText("Fills armor, toughness, durability, look, sound and repair material"));
			form.gap(24);
			form.heading("Look");
			List<RegistrySearchList.Entry> assets = SetupKit.assetOptions("Item model only (no armor texture)");
			form.dropdown("Armor texture", "Equipment asset drawn on the player. Custom assets need a resource pack.", assets, asset,
				SetupKit.label(assets, asset), true, e -> asset = e.id());
			form.dropdown("Equip sound", "Sound when it is put on.", Choices.sounds(), sound, Choices.pretty(Choices.shortId(sound)), true,
				e -> sound = e.id());
			form.heading("Protection");
			form.number("Armor", "Armor points (iron chestplate: 6, diamond: 8).", armor, 0, 100, 1, false, v -> armor = v);
			form.number("Toughness", "Armor toughness (diamond: 2, netherite: 3).", toughness, 0, 100, 1, false, v -> toughness = v);
			form.number("Knockback resist.", "0-1; netherite pieces: 0.1 each.", knockback, 0, 1, 0.05, false, v -> knockback = v);
			form.heading("Durability");
			durability.build(form, ctx);
			if (!durability.unbreakable()) {
				form.toggle("Damaged when hit", "Loses durability when the wearer takes damage.", damageOnHurt, v -> damageOnHurt = v);
			}
			form.toggle("Swap from the hand", HelpText.withKeys("Using it in the hand ({use}) swaps it with the worn item."), swappable, v -> swappable = v);
			form.heading("Enchanting & repair");
			er.build(form, ctx);
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			CompoundTag eq = SetupKit.compound(s, DataComponents.EQUIPPABLE, r);
			eq.putString("slot", slot);
			if (!sound.equals(loadedSound)) eq.putString("equip_sound", sound);
			if (SetupKit.NONE.equals(asset)) eq.remove("asset_id");
			else eq.putString("asset_id", asset);
			eq.putBoolean("swappable", swappable);
			eq.putBoolean("damage_on_hurt", damageOnHurt);
			SetupKit.put(s, DataComponents.EQUIPPABLE, eq, r);
			if (!stats().equals(loadedStats)) applyStats(s, r);
			durability.apply(s);
			er.apply(s, r);
		}

		private void applyStats(ItemStack s, HolderLookup.Provider r) {
			String id = "minecraft:armor." + piece(slot);
			SetupKit.removeModifiers(s, Set.of("minecraft:armor", "minecraft:armor_toughness", "minecraft:knockback_resistance"), r);
			List<CompoundTag> mods = new ArrayList<>();
			if (armor != 0) mods.add(SetupKit.modifier("minecraft:armor", id, armor, slot));
			if (toughness != 0) mods.add(SetupKit.modifier("minecraft:armor_toughness", id, toughness, slot));
			if (knockback != 0) mods.add(SetupKit.modifier("minecraft:knockback_resistance", id, knockback, slot));
			if (!mods.isEmpty()) SetupKit.mergeModifiers(s, mods, r);
		}
	}

	// ================================================================ Tool

	static final class Tool extends ItemSetup {
		private static final List<RegistrySearchList.Entry> TYPES = SetupKit.itemEntries(List.of(
			"minecraft:iron_pickaxe", "minecraft:iron_axe", "minecraft:iron_shovel", "minecraft:iron_hoe"));

		private String type = "pickaxe";
		private String tier = "iron";
		private double miningSpeed = 6;
		private int damagePerBlock = 1;
		private boolean adventure, adventureLoaded;
		/** Rules made elsewhere that match no vanilla tool. */
		private static final String CUSTOM = "custom";
		/** Copy the vanilla tool: the item was none yet, or type or tier were picked. Otherwise its own rules stay. */
		private boolean copyTool;
		private String loadedType;
		private double loadedSpeed;
		private final Durability durability = new Durability();
		private final EnchantRepair er = new EnchantRepair();

		Tool() {
			super("Tool", GROUP, "Mines blocks", "minecraft:iron_pickaxe");
		}

		private String protoId() {
			return "minecraft:" + tier + "_" + type;
		}

		@Override
		public List<net.minecraft.core.component.DataComponentType<?>> linkedComponents() {
			return List.of(DataComponents.TOOL, DataComponents.CAN_BREAK);
		}

		@Override
		public boolean isKindOf(ItemStack s) {
			return s.is(net.minecraft.tags.ItemTags.PICKAXES) || s.is(net.minecraft.tags.ItemTags.AXES) || s.is(net.minecraft.tags.ItemTags.SHOVELS) || s.is(net.minecraft.tags.ItemTags.HOES);
		}

		@Override
		public boolean isPresent(ItemStack s) {
			return SetupKit.changed(s, DataComponents.TOOL);
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			CompoundTag tool = SetupKit.compound(s, DataComponents.TOOL, r);
			boolean known = false;
			String rules = tool.getListOrEmpty("rules").toString();
			for (String t : List.of("pickaxe", "axe", "shovel", "hoe")) {
				if (rules.contains("mineable/" + t + "\"")) {
					type = t;
					known = true;
				}
			}
			if (!known && isPresent(s)) type = CUSTOM;
			copyTool = !known && !type.equals(CUSTOM);
			loadedType = type;
			for (String t : ItemTemplates.tiers(type)) {
				if (rules.contains("incorrect_for_" + t + "_tool")) tier = t;
			}
			if (rules.contains("incorrect_for_gold_tool")) tier = "golden";
			if (rules.contains("incorrect_for_wooden_tool")) tier = "wooden";
			ItemStack src = copyTool ? SetupKit.proto(protoId()) : s;
			CompoundTag t = SetupKit.compound(src, DataComponents.TOOL, r);
			miningSpeed = 0;
			for (Tag rule : t.getListOrEmpty("rules")) {
				if (rule instanceof CompoundTag c && c.contains("speed")) miningSpeed = Math.max(miningSpeed, c.getFloatOr("speed", 1f));
			}
			if (miningSpeed == 0) miningSpeed = 6;
			loadedSpeed = miningSpeed;
			damagePerBlock = t.getIntOr("damage_per_block", 1);
			durability.load(s, src, 250);
			er.load(src, r);
			adventure = adventureLoaded = s.has(DataComponents.CAN_BREAK);
		}

		private void readTier(HolderLookup.Provider r) {
			copyTool = true;
			ItemStack p = SetupKit.proto(protoId());
			CompoundTag t = SetupKit.compound(p, DataComponents.TOOL, r);
			for (Tag rule : t.getListOrEmpty("rules")) {
				if (rule instanceof CompoundTag c && c.contains("speed")) miningSpeed = c.getFloatOr("speed", 1f);
			}
			damagePerBlock = t.getIntOr("damage_per_block", 1);
			durability.loadTemplate(p, 250);
			er.load(p, r);
		}

		@Override
		public String note() {
			return "Works on any item. Picking a type also sets what it does to blocks when used: axes strip logs, hoes till, shovels make paths.";
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			List<RegistrySearchList.Entry> types = new ArrayList<>();
			for (RegistrySearchList.Entry e : TYPES) {
				String t = e.id().substring(e.id().indexOf('_') + 1);
				types.add(RegistrySearchList.Entry.ofItem(t, Choices.pretty(t), e.icon()));
			}
			boolean custom = type.equals(CUSTOM);
			form.dropdown("Tool type", "Which blocks it mines fast.", types, type, custom ? "Keep own rules" : Choices.pretty(type), false, e -> {
				type = e.id();
				readTier(ctx.registries());
				ctx.rebuild().run();
			});
			List<RegistrySearchList.Entry> tiers = new ArrayList<>();
			for (String t : custom ? List.<String>of() : ItemTemplates.tiers(type)) {
				ItemStack p = SetupKit.proto("minecraft:" + t + "_" + type);
				if (!p.isEmpty()) tiers.add(RegistrySearchList.Entry.ofItem(t, Choices.pretty(t), p));
			}
			if (!custom) form.dropdown("Tier", "Which blocks drop items (e.g. diamond ore needs iron or better). Fills speed, durability and repair.",
				tiers, tier, Choices.pretty(tier), false, e -> {
					tier = e.id();
					readTier(ctx.registries());
					ctx.rebuild().run();
				});
			form.number("Mining speed", "Speed on matching blocks (iron: 6, diamond: 8, netherite: 9, gold: 12).", miningSpeed, 0, 1000, 1,
				false, v -> miningSpeed = v);
			form.heading("Durability");
			durability.build(form, ctx);
			if (!durability.unbreakable()) {
				form.number("Durability per block", "Durability lost per mined block.", damagePerBlock, 0, 1000, 1, true,
					v -> damagePerBlock = (int) v);
			}
			if (!custom || adventureLoaded) {
				form.heading("Adventure mode");
				form.toggle("Can break in Adventure", adventureLoaded ? "Players in Adventure mode may break blocks with it. Its own list (can_break) stays as it is."
					: "Players in Adventure mode may break the blocks this tool mines (writes can_break).", adventure, v -> adventure = v);
			}
			form.heading("Enchanting & repair");
			er.build(form, ctx);
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			boolean ownBlocks = adventureLoaded && !s.get(DataComponents.CAN_BREAK).equals(minedBlocks(loadedType, r));
			if (copyTool) {
				SetupKit.copyBehaviour(s, protoId(), r);
				if (!SetupKit.proto(protoId()).has(DataComponents.BLOCK_TRANSFORMER)) s.remove(DataComponents.BLOCK_TRANSFORMER);
			}
			CompoundTag tool = SetupKit.compound(s, DataComponents.TOOL, r);
			if (copyTool || miningSpeed != loadedSpeed) {
				// slower rules for other blocks keep their speed
				ListTag rules = tool.getListOrEmpty("rules").copy();
				float fastest = 0;
				for (Tag rule : rules) if (rule instanceof CompoundTag c) fastest = Math.max(fastest, c.getFloatOr("speed", 0));
				for (Tag rule : rules) {
					if (rule instanceof CompoundTag c && c.contains("speed") && c.getFloatOr("speed", 0) == fastest) c.putFloat("speed", (float) miningSpeed);
				}
				tool.put("rules", rules);
			}
			tool.putInt("damage_per_block", damagePerBlock);
			SetupKit.put(s, DataComponents.TOOL, tool, r);
			if (adventure) {
				if (!ownBlocks && !type.equals(CUSTOM)) s.set(DataComponents.CAN_BREAK, minedBlocks(type, r));
			} else if (adventureLoaded) {
				s.remove(DataComponents.CAN_BREAK);
			}
			durability.apply(s);
			er.apply(s, r);
		}
	}

	/** can_break for the blocks a tool type mines. */
	private static net.minecraft.world.item.AdventureModePredicate minedBlocks(String type, HolderLookup.Provider r) {
		if (type.equals("custom")) return null;
		ListTag preds = new ListTag();
		CompoundTag p = new CompoundTag();
		p.putString("blocks", "#minecraft:mineable/" + type);
		preds.add(p);
		ItemStack probe = SetupKit.proto("minecraft:stick");
		SetupKit.put(probe, DataComponents.CAN_BREAK, preds, r);
		return probe.get(DataComponents.CAN_BREAK);
	}

	// ================================================================ Shield

	static final class Shield extends ItemSetup {
		private String note;
		private double delay = 0.25, blockedPercent = 100, cooldownScale = 1;
		private final Durability durability = new Durability();
		private final EnchantRepair er = new EnchantRepair();

		Shield() {
			super("Shield", GROUP, "Blocks attacks", "minecraft:shield");
		}

		@Override
		public List<net.minecraft.core.component.DataComponentType<?>> linkedComponents() {
			return List.of(DataComponents.BLOCKS_ATTACKS);
		}

		@Override
		public String note() {
			return note;
		}

		@Override
		public boolean isKindOf(ItemStack s) {
			return s.has(DataComponents.BLOCKS_ATTACKS);
		}

		@Override
		public boolean isPresent(ItemStack s) {
			return SetupKit.changed(s, DataComponents.BLOCKS_ATTACKS);
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			note = SetupKit.useTaken(s, false);
			ItemStack src = s.has(DataComponents.BLOCKS_ATTACKS) ? s : SetupKit.proto("minecraft:shield");
			CompoundTag b = SetupKit.compound(src, DataComponents.BLOCKS_ATTACKS, r);
			delay = b.getFloatOr("block_delay_seconds", 0.25f);
			cooldownScale = b.getFloatOr("disable_cooldown_scale", 1f);
			ListTag red = b.getListOrEmpty("damage_reductions");
			blockedPercent = red.isEmpty() || !(red.get(0) instanceof CompoundTag c) ? 100 : Math.round(c.getFloatOr("factor", 1f) * 100);
			durability.load(s, src, 336);
			er.load(src, r);
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			form.number("Raise delay (s)", "Seconds after raising until it blocks (shield: 0.25).", delay, 0, 60, 0.05, false, v -> delay = v);
			form.number("Damage blocked %", "Share of the damage from the front that is blocked (shield: 100).", blockedPercent, 0, 100, 5,
				true, v -> blockedPercent = v);
			form.number("Disable time scale", "Multiplier for how long axes disable it (0 = axes cannot disable it).", cooldownScale, 0, 100,
				0.25, false, v -> cooldownScale = v);
			form.heading("Durability");
			durability.build(form, ctx);
			form.heading("Enchanting & repair");
			er.build(form, ctx);
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			CompoundTag b = s.has(DataComponents.BLOCKS_ATTACKS) ? SetupKit.compound(s, DataComponents.BLOCKS_ATTACKS, r)
				: SetupKit.protoTag("minecraft:shield", DataComponents.BLOCKS_ATTACKS, r) instanceof CompoundTag c ? c : new CompoundTag();
			b.putFloat("block_delay_seconds", (float) delay);
			b.putFloat("disable_cooldown_scale", (float) cooldownScale);
			ListTag red = b.getListOrEmpty("damage_reductions").copy();
			if (red.isEmpty()) {
				CompoundTag c = new CompoundTag();
				c.putFloat("base", 0);
				c.putFloat("horizontal_blocking_angle", 90);
				red.add(c);
			}
			if (red.get(0) instanceof CompoundTag c) c.putFloat("factor", (float) (blockedPercent / 100.0));
			b.put("damage_reductions", red);
			SetupKit.put(s, DataComponents.BLOCKS_ATTACKS, b, r);
			durability.apply(s);
			er.apply(s, r);
		}
	}

	// ================================================================ Spear

	static final class Spear extends ItemSetup {
		private String note;
		private String basedOn = SetupKit.NONE;
		private double damage, speed;
		private int damagePerHit;
		private boolean knockback, dismounts;
		private double minReach, reach;
		private KineticWeapon charge;
		/** Whether the item already is a spear, so that its own behaviour can be kept. */
		private boolean isSpear;
		private final Durability durability = new Durability();
		private final EnchantRepair er = new EnchantRepair();

		Spear() {
			super("Spear", GROUP, "Charge attack, reach", "minecraft:iron_spear");
		}

		@Override
		public String note() {
			return note;
		}

		@Override
		public List<net.minecraft.core.component.DataComponentType<?>> linkedComponents() {
			return List.of(DataComponents.KINETIC_WEAPON, DataComponents.PIERCING_WEAPON, DataComponents.ATTACK_RANGE, DataComponents.WEAPON, DataComponents.ATTRIBUTE_MODIFIERS);
		}

		@Override
		public boolean isKindOf(ItemStack s) {
			return s.has(DataComponents.KINETIC_WEAPON);
		}

		@Override
		public boolean isPresent(ItemStack s) {
			return SetupKit.changed(s, DataComponents.KINETIC_WEAPON);
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			note = SetupKit.useTaken(s, true);
			isSpear = s.has(DataComponents.KINETIC_WEAPON);
			basedOn = isSpear ? SetupKit.NONE : "minecraft:iron_spear";
			ItemStack src = isSpear ? s : SetupKit.proto(basedOn);
			read(src, r);
			durability.load(s, src, 250);
		}

		private void read(ItemStack src, HolderLookup.Provider r) {
			ListTag mods = SetupKit.list(src, DataComponents.ATTRIBUTE_MODIFIERS, r);
			damage = SetupKit.amount(mods, DAMAGE, 0) + 1;
			speed = SetupKit.amount(mods, SPEED, 0) + 4;
			damagePerHit = SetupKit.compound(src, DataComponents.WEAPON, r).getIntOr("item_damage_per_attack", 1);
			PiercingWeapon jab = src.get(DataComponents.PIERCING_WEAPON);
			knockback = jab == null || jab.dealsKnockback();
			dismounts = jab != null && jab.dismounts();
			AttackRange range = src.get(DataComponents.ATTACK_RANGE);
			minReach = range == null ? 0 : range.minReach();
			reach = range == null ? 3 : range.maxReach();
			charge = src.getOrDefault(DataComponents.KINETIC_WEAPON, KineticWeaponStudioScreen.defaultValue());
			er.load(src, r);
		}

		/** The charge with other values for the fields shown in the form. */
		private void setCharge(int delay, float multiplier, java.util.Optional<KineticWeapon.Condition> hit) {
			charge = new KineticWeapon(charge.contactCooldownTicks(), delay, charge.dismountConditions(), charge.knockbackConditions(), hit,
				charge.forwardMovement(), multiplier, charge.sound(), charge.hitSound());
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			List<RegistrySearchList.Entry> spears = ItemTemplates.spears();
			List<RegistrySearchList.Entry> bases = isSpear ? withKeep(spears) : spears;
			form.dropdown("Based on", "Copies all values, sounds and the animation of a vanilla spear.", bases,
				basedOn, SetupKit.label(bases, basedOn), false, e -> {
					basedOn = e.id();
					if (!SetupKit.NONE.equals(basedOn)) {
						ItemStack p = SetupKit.proto(basedOn);
						read(p, ctx.registries());
						durability.loadTemplate(p, 250);
					}
					ctx.rebuild().run();
				});
			form.heading("Jab (attack)");
			form.number("Attack damage", "Damage of a jab including the player's base damage of 1. The charge adds it to its own damage.", damage, 0, 2048, 0.5, false,
				v -> damage = v);
			form.number("Attack speed", "Full-strength jabs per second (wooden spear: 1.54, netherite: 0.87).", speed, 0, 1024, 0.1, false, v -> speed = v);
			form.toggle("Knockback", "A jab pushes back everything it hits.", knockback, v -> knockback = v);
			form.toggle("Dismounts", "A jab knocks riders off their mount.", dismounts, v -> dismounts = v);
			form.heading("Reach");
			form.number("Min reach", "Closer targets are not hit (vanilla: 2 blocks).", minReach, 0, 64, 0.5, false, v -> minReach = v);
			form.number("Max reach", "How far it hits (vanilla: 4.5 blocks). Creative mode reaches a bit further.", reach, 0, 64, 0.5, false, v -> reach = v);
			form.heading("Charge (hold use)");
			form.number("Delay (ticks)", "How long to hold it before the charge hits (20 ticks = 1 s).", charge.delayTicks(), 0, 72000, 1, true,
				v -> setCharge((int) v, charge.damageMultiplier(), charge.damageConditions()));
			form.number("Damage \u00d7", "Multiplies the damage, which grows with the speed towards the target.", charge.damageMultiplier(), -1000, 1000, 0.1, false,
				v -> setCharge(charge.delayTicks(), (float) v, charge.damageConditions()));
			charge.damageConditions().ifPresent(c -> {
				form.number("Hits for (ticks)", "How long the charge deals damage before you have to start again (20 ticks = 1 s).", c.maxDurationTicks(), 0, 72000, 5, true,
					v -> setCharge(charge.delayTicks(), charge.damageMultiplier(), charge.damageConditions().map(o -> new KineticWeapon.Condition((int) v, o.minSpeed(), o.minRelativeSpeed()))));
				form.number("Min speed", "Speed towards the target needed for damage (blocks per second).", c.minRelativeSpeed(), 0, 1000, 0.5, false,
					v -> setCharge(charge.delayTicks(), charge.damageMultiplier(), charge.damageConditions().map(o -> new KineticWeapon.Condition(o.maxDurationTicks(), o.minSpeed(), (float) v))));
			});
			form.button("\u2726 All charge settings\u2026", "Knockback, dismounting, lunge, cooldown and sounds in the Kinetic Weapon Studio.", 0xFF38BDF8, () -> {
				var mc = net.minecraft.client.Minecraft.getInstance();
				mc.gui.setScreen(new KineticWeaponStudioScreen(mc.gui.screen(), charge, v -> charge = v));
			});
			form.heading("Durability");
			durability.build(form, ctx);
			if (!durability.unbreakable()) {
				form.number("Durability per hit", "Durability lost per attack (vanilla: 1).", damagePerHit, 0, 1000, 1, true, v -> damagePerHit = (int) v);
			}
			form.heading("Enchanting & repair");
			er.build(form, ctx);
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			if (!SetupKit.NONE.equals(basedOn)) copyWeapon(s, basedOn, r);
			SetupKit.mergeModifiers(s, List.of(
				SetupKit.modifier(DAMAGE, DAMAGE_ID, damage - 1, "mainhand"),
				SetupKit.modifier(SPEED, SPEED_ID, speed - 4, "mainhand")), r);
			PiercingWeapon jab = s.get(DataComponents.PIERCING_WEAPON);
			s.set(DataComponents.PIERCING_WEAPON, new PiercingWeapon(knockback, dismounts,
				jab == null ? java.util.Optional.empty() : jab.sound(), jab == null ? java.util.Optional.empty() : jab.hitSound()));
			if (minReach > reach) throw new IllegalArgumentException("Min reach is above max reach");
			AttackRange old = s.getOrDefault(DataComponents.ATTACK_RANGE, new AttackRange(2, 4.5f, 2, 6.5f, 0.125f, 0.5f));
			// Creative has its own values: they keep their distance to the normal ones
			s.set(DataComponents.ATTACK_RANGE, new AttackRange((float) minReach, (float) reach,
				Mth.clamp((float) minReach + old.minCreativeReach() - old.minReach(), 0, 64),
				Mth.clamp((float) reach + old.maxCreativeReach() - old.maxReach(), 0, 64), old.hitboxMargin(), old.mobFactor()));
			s.set(DataComponents.KINETIC_WEAPON, charge);
			CompoundTag w = SetupKit.compound(s, DataComponents.WEAPON, r);
			w.putInt("item_damage_per_attack", damagePerHit);
			SetupKit.put(s, DataComponents.WEAPON, w, r);
			durability.apply(s);
			er.apply(s, r);
		}
	}
}
