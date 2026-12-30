package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The "Wearable" tile and what it shares with {@link HandItemSetup}: durability, enchanting and repair. */
final class GearSetups {
	private GearSetups() {
	}

	static final String GROUP = "Gear";
	static final String DAMAGE = "minecraft:attack_damage";
	static final String SPEED = "minecraft:attack_speed";
	static final String DAMAGE_ID = "minecraft:base_attack_damage";
	static final String SPEED_ID = "minecraft:base_attack_speed";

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

		/** In a few words, e.g. "250 uses". */
		String summary() {
			return !wears ? "doesn't wear out" : form.unbreakable() ? "unbreakable" : form.max() + " uses";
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
			sound = Sounds.id(eq.get("equip_sound"), "minecraft:item.armor.equip_generic");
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
			form.dropdown("Equip sound", "Sound when it is put on.", Sounds.ranged(null, null), sound, Choices.pretty(Sounds.label(sound)), true,
				e -> sound = e.id());
			form.heading("Protection");
			form.number("Armor", "Armor points (iron chestplate: 6, diamond: 8).", armor, 0, 100, 1, false, v -> armor = v);
			form.number("Toughness", "Armor toughness (diamond: 2, netherite: 3).", toughness, 0, 100, 1, false, v -> toughness = v);
			form.number("Knockback resist.", "0-1; netherite pieces: 0.1 each.", knockback, 0, 1, 0.05, false, v -> knockback = v);
			form.heading("Durability");
			durability.build(form, ctx);
			if (!durability.unbreakable()) {
				form.toggle("Damage on hurt", "Loses durability when the wearer takes damage.", damageOnHurt, v -> damageOnHurt = v);
			}
			form.toggle("Swappable", HelpText.withKeys("Using it in the hand ({use}) swaps it with the worn item."), swappable, v -> swappable = v);
			form.heading("Enchanting & repair");
			er.build(form, ctx);
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			CompoundTag eq = SetupKit.compound(s, DataComponents.EQUIPPABLE, r);
			eq.putString("slot", slot);
			if (!sound.equals(loadedSound)) eq.put("equip_sound", Sounds.tag(sound));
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

	/** can_break for the blocks a tool type mines. */
	static net.minecraft.world.item.AdventureModePredicate minedBlocks(String type, HolderLookup.Provider r) {
		if (!java.util.List.of("pickaxe", "axe", "shovel", "hoe").contains(type)) return null;
		ListTag preds = new ListTag();
		CompoundTag p = new CompoundTag();
		p.putString("blocks", "#minecraft:mineable/" + type);
		preds.add(p);
		ItemStack probe = SetupKit.proto("minecraft:stick");
		SetupKit.put(probe, DataComponents.CAN_BREAK, preds, r);
		return probe.get(DataComponents.CAN_BREAK);
	}
}
