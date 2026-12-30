package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** "Food & Drink" tiles: edible (food + consumable) and drinkable (consumable + potion_contents). */
final class FoodSetups {
	private FoodSetups() {
	}

	static final String GROUP = "Food & Drink";
	static final List<RegistrySearchList.Entry> ANIMATIONS = SetupKit.options(
		"eat", "Eat", "drink", "Drink", "none", "None", "block", "Block (shield pose)", "bow", "Bow", "spear", "Spear",
		"spyglass", "Spyglass", "toot_horn", "Horn", "brush", "Brush", "bundle", "Bundle");

	/** consumable fields shared by both setups. */
	static final class Consume {
		double seconds = 1.6;
		String animation = "eat";
		String sound = "minecraft:entity.generic.eat";
		boolean particles = true;
		final SetupKit.Effects effects = new SetupKit.Effects();

		void load(CompoundTag c) {
			seconds = c.getFloatOr("consume_seconds", 1.6f);
			animation = c.getStringOr("animation", "eat");
			sound = Sounds.id(c.get("sound"), sound);
			particles = c.getBooleanOr("has_consume_particles", true);
			effects.read(c.getListOrEmpty("on_consume_effects"));
		}

		CompoundTag toTag(CompoundTag base) {
			base.putFloat("consume_seconds", (float) Math.max(0, seconds));
			base.putString("animation", animation);
			base.put("sound", Sounds.tag(sound));
			base.putBoolean("has_consume_particles", particles);
			base.put("on_consume_effects", effects.toTag());
			return base;
		}

		void buildTiming(FormBuilder form, SetupContext ctx, String what) {
			form.number(what + " time (s)", "Seconds of " + what.toLowerCase() + "ing (normal food and potions: 1.6, dried kelp: 0.8).",
				seconds, 0, 3600, 0.1, false, v -> seconds = v);
			form.dropdown("Animation", "Pose while using it.", ANIMATIONS, animation, SetupKit.label(ANIMATIONS, animation), false,
				e -> animation = e.id());
			form.dropdown("Sound", "Sound played while consuming.", Sounds.ranged(null, null), sound,
				Choices.pretty(Sounds.label(sound)), true, e -> sound = e.id());
			form.toggle("Consume particles", "Show item crumbs while consuming.", particles, v -> particles = v);
		}
	}

	static ItemStack remainderOf(ItemStack s, HolderLookup.Provider r) {
		net.minecraft.world.item.component.UseRemainder u = s.get(DataComponents.USE_REMAINDER);
		return u == null ? ItemStack.EMPTY : u.convertInto().create();
	}

	static void applyRemainder(ItemStack s, ItemStack remainder, HolderLookup.Provider r) {
		if (remainder.isEmpty()) {
			s.remove(DataComponents.USE_REMAINDER);
			return;
		}
		s.set(DataComponents.USE_REMAINDER, new net.minecraft.world.item.component.UseRemainder(
			net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(remainder)));
	}

	// ================================================================ Edible

	static final class Edible extends ItemSetup {
		private int nutrition = 4;
		private double saturation = 2.4;
		private boolean alwaysEdible;
		private ItemStack remainder = ItemStack.EMPTY;
		private final Consume consume = new Consume();
		private final WhileUsing using = new WhileUsing();

		Edible() {
			super("Edible", GROUP, "Food with effects", "minecraft:apple");
		}

		@Override
		public List<net.minecraft.core.component.DataComponentType<?>> linkedComponents() {
			return List.of(DataComponents.FOOD, DataComponents.CONSUMABLE, DataComponents.USE_REMAINDER, DataComponents.USE_EFFECTS, DataComponents.USE_COOLDOWN);
		}

		@Override
		public boolean suggestedBy(net.minecraft.core.component.DataComponentType<?> type) {
			return type == DataComponents.CONSUMABLE;
		}

		@Override
		public net.minecraft.core.component.DataComponentType<?> mainComponent() {
			return DataComponents.FOOD;
		}

		@Override
		public String missing(ItemStack s) {
			return s.has(DataComponents.CONSUMABLE) ? null : "needs consumable";
		}

		@Override
		public boolean isKindOf(ItemStack s) {
			return isPresent(s);
		}

		@Override
		public boolean isPresent(ItemStack s) {
			return s.has(DataComponents.FOOD);
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			CompoundTag f = SetupKit.compound(s, DataComponents.FOOD, r);
			if (s.has(DataComponents.FOOD)) {
				nutrition = f.getIntOr("nutrition", 4);
				saturation = f.getFloatOr("saturation", 2.4f);
				alwaysEdible = f.getBooleanOr("can_always_eat", false);
			}
			if (s.has(DataComponents.CONSUMABLE)) consume.load(SetupKit.compound(s, DataComponents.CONSUMABLE, r));
			using.load(s);
			remainder = remainderOf(s, r);
		}

		private void template(String name) {
			consume.effects.clear();
			consume.seconds = 1.6;
			consume.animation = "eat";
			consume.sound = "minecraft:entity.generic.eat";
			consume.particles = true;
			alwaysEdible = false;
			remainder = ItemStack.EMPTY;
			switch (name) {
				case "Snack" -> {
					nutrition = 2;
					saturation = 0.4;
					consume.seconds = 0.8;
				}
				case "Meal" -> {
					nutrition = 8;
					saturation = 12.8;
				}
				case "Bowl Food" -> {
					nutrition = 6;
					saturation = 7.2;
					remainder = new ItemStack(net.minecraft.world.item.Items.BOWL);
				}
				case "Golden Snack" -> {
					nutrition = 4;
					saturation = 9.6;
					alwaysEdible = true;
					consume.effects.apply.add(new SetupKit.EffectRow("minecraft:regeneration", 5, 2));
					consume.effects.apply.add(new SetupKit.EffectRow("minecraft:absorption", 120, 1));
				}
				case "Teleport Fruit" -> {
					nutrition = 4;
					saturation = 2.4;
					alwaysEdible = true;
					consume.effects.teleport = true;
				}
				case "Rotten Food" -> {
					nutrition = 4;
					saturation = 0.8;
					consume.effects.apply.add(new SetupKit.EffectRow("minecraft:hunger", 30, 1));
					consume.effects.chancePercent = 80;
				}
				default -> {
				}
			}
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			SetupKit.templatePicker(form, ctx, List.of("Snack|2 hunger, eaten twice as fast", "Meal|8 hunger, like steak",
				"Bowl Food|6 hunger, gives the bowl back", "Golden Snack|Regeneration II + Absorption", "Teleport Fruit|Random teleport, like chorus fruit",
				"Rotten Food|80% chance of Hunger (30 s)"),
				this::template);
			form.heading("Food");
			form.number("Nutrition", "Hunger points restored (half drumsticks; apple: 4, steak: 8).", nutrition, 0, 1000, 1, true,
				v -> nutrition = (int) v);
			form.number("Saturation", "Saturation added (apple: 2.4, steak: 12.8, golden carrot: 14.4).", saturation, 0, 1000, 0.4, false,
				v -> saturation = v);
			form.toggle("Can always eat", "Can be eaten with a full hunger bar.", alwaysEdible, v -> alwaysEdible = v);
			form.heading("Eating");
			consume.buildTiming(form, ctx, "Eat");
			form.item("Leaves behind", "Item given back after eating (e.g. a bowl). Any item with any components; empty = nothing.",
				remainder, 99, true, st -> remainder = st);
			using.buildMovement(form, "eating");
			using.buildCooldown(form, "eating");
			form.heading("Effects when eaten");
			consume.effects.build(form, ctx, true);
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			CompoundTag f = new CompoundTag();
			f.putInt("nutrition", nutrition);
			f.putFloat("saturation", (float) saturation);
			f.putBoolean("can_always_eat", alwaysEdible);
			SetupKit.put(s, DataComponents.FOOD, f, r);
			SetupKit.put(s, DataComponents.CONSUMABLE, consume.toTag(SetupKit.compound(s, DataComponents.CONSUMABLE, r)), r);
			applyRemainder(s, remainder, r);
			using.applyMovement(s);
			using.applyCooldown(s);
		}
	}

	// ================================================================ Drinkable

	static final class Drinkable extends ItemSetup {
		private boolean showInTooltip = true;
		private static final String DEFAULT_COLOR = "#9B4DCA";
		/** Null: the color the effects give, as with normal potions. */
		private String color = DEFAULT_COLOR;
		private ItemStack remainder = new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE);
		private int nutrition;
		private double saturation;
		private int mixed;
		private final Consume consume = new Consume();
		private final WhileUsing using = new WhileUsing();

		/** potion_duration_scale of the item: lingering potions and tipped arrows shorten all effects. */
		private float durationScale = 1;

		Drinkable() {
			super("Drinkable", GROUP, "Potion-like drink", "minecraft:potion");
			drinkDefaults();
		}

		@Override
		public net.minecraft.core.component.DataComponentType<?> mainComponent() {
			return DataComponents.POTION_CONTENTS;
		}

		/** Thrown potions and tipped arrows use their contents without being drunk. */
		@Override
		public String missing(ItemStack s) {
			return s.has(DataComponents.CONSUMABLE) || s.getItem().components().has(DataComponents.POTION_CONTENTS) ? null : "needs consumable";
		}

		private void drinkDefaults() {
			consume.seconds = 1.6;
			consume.animation = "drink";
			consume.sound = "minecraft:entity.generic.drink";
			consume.particles = false;
		}

		@Override
		public List<net.minecraft.core.component.DataComponentType<?>> linkedComponents() {
			return List.of(DataComponents.CONSUMABLE, DataComponents.POTION_CONTENTS, DataComponents.FOOD, DataComponents.USE_REMAINDER,
				DataComponents.USE_EFFECTS, DataComponents.USE_COOLDOWN);
		}

		@Override
		public boolean suggestedBy(net.minecraft.core.component.DataComponentType<?> type) {
			return type == DataComponents.CONSUMABLE;
		}

		@Override
		public boolean isKindOf(ItemStack s) {
			return isPresent(s);
		}

		@Override
		public boolean isPresent(ItemStack s) {
			var c = s.get(DataComponents.CONSUMABLE);
			return c != null && "drink".equals(c.animation().getSerializedName());
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			if (s.has(DataComponents.CONSUMABLE)) consume.load(SetupKit.compound(s, DataComponents.CONSUMABLE, r));
			using.load(s);
			CompoundTag pc = SetupKit.compound(s, DataComponents.POTION_CONTENTS, r);
			showInTooltip = s.has(DataComponents.POTION_CONTENTS) || !s.has(DataComponents.CONSUMABLE);
			if (pc.contains("custom_effects")) consume.effects.apply.addAll(SetupKit.readEffects(pc.getListOrEmpty("custom_effects")));
			if (pc.contains("custom_color")) color = String.format("#%06X", pc.getIntOr("custom_color", 0) & 0xFFFFFF);
			else if (s.has(DataComponents.POTION_CONTENTS)) color = null;
			durationScale = s.getOrDefault(DataComponents.POTION_DURATION_SCALE, 1f);
			mixed = s.getOrDefault(DataComponents.POTION_CONTENTS, net.minecraft.world.item.alchemy.PotionContents.EMPTY).getColor() & 0xFFFFFF;
			CompoundTag f = SetupKit.compound(s, DataComponents.FOOD, r);
			nutrition = f.getIntOr("nutrition", 0);
			saturation = f.getFloatOr("saturation", 0f);
			ItemStack rem = remainderOf(s, r);
			if (s.has(DataComponents.CONSUMABLE) || s.has(DataComponents.USE_REMAINDER)) remainder = rem;
		}

		private void template(String name) {
			consume.effects.clear();
			drinkDefaults();
			nutrition = 0;
			saturation = 0;
			remainder = new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE);
			showInTooltip = true;
			switch (name) {
				case "Potion" -> {
					color = "#9B4DCA";
					consume.effects.apply.add(new SetupKit.EffectRow("minecraft:strength", 180, 1));
				}
				case "Cleanse" -> {
					color = "#F4F4F4";
					showInTooltip = false;
					consume.effects.clearAll = true;
				}
				case "Antidote" -> {
					color = "#4ADE80";
					showInTooltip = false;
					consume.effects.remove.add("minecraft:poison");
					consume.effects.remove.add("minecraft:wither");
				}
				case "Energy Drink" -> {
					color = "#F59E0B";
					consume.effects.apply.add(new SetupKit.EffectRow("minecraft:speed", 60, 2));
					consume.effects.apply.add(new SetupKit.EffectRow("minecraft:haste", 60, 1));
				}
				case "Bottled Drink" -> {
					color = "#38BDF8";
					showInTooltip = false;
					nutrition = 4;
					saturation = 2.4;
				}
				default -> {
				}
			}
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			SetupKit.templatePicker(form, ctx, List.of("Potion|Strength (3 min), shown in the tooltip", "Cleanse|Removes all effects, like milk",
				"Antidote|Removes Poison and Wither", "Energy Drink|Speed II + Haste (1 min)", "Bottled Drink|4 hunger, no effects"), this::template);
			form.heading("Effects");
			form.toggle("Effects in tooltip", "On: like a potion, the effects are listed in the tooltip (potion_contents). "
				+ "Off: the effects are hidden (consumable effects).", showInTooltip, v -> showInTooltip = v);
			form.color("Potion color", "Color of the liquid. Only visible on potion-like item models and with \"Effects in tooltip\" on.",
				color == null ? null : parseColor(), "from the effects", () -> mixed, v -> color = v == null ? null : ColorListEditor.hex(v));
			consume.effects.build(form, ctx, false);
			if (showInTooltip && durationScale != 1) {
				form.warning("The effects last " + FormBuilder.fmt(durationScale, false) + " × as long, because of the item's potion_duration_scale.");
			}
			form.heading("Drinking");
			consume.buildTiming(form, ctx, "Drink");
			form.item("Leaves behind", "Item given back after drinking (potion: glass bottle, milk: bucket). Any item with any components; empty = nothing.",
				remainder, 99, true, st -> remainder = st);
			using.buildMovement(form, "drinking");
			using.buildCooldown(form, "drinking");
			form.number("Nutrition", "Optional: hunger restored (0 = none). Drinks with hunger can always be drunk.", nutrition, 0, 1000, 1, true,
				v -> nutrition = (int) v);
			if (nutrition > 0) {
				form.number("Saturation", "Saturation added.", saturation, 0, 1000, 0.4, false, v -> saturation = v);
			}
		}

		private int parseColor() {
			String c = color.trim().replace("#", "");
			try {
				return Integer.parseInt(c, 16) & 0xFFFFFF;
			} catch (NumberFormatException e) {
				throw new IllegalArgumentException("Potion color must be #RRGGBB");
			}
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			SetupKit.Effects eff = consume.effects;
			CompoundTag cons = SetupKit.compound(s, DataComponents.CONSUMABLE, r);
			if (showInTooltip) {
				// potion_contents applies its effects itself when the item is consumed
				CompoundTag pc = SetupKit.compound(s, DataComponents.POTION_CONTENTS, r);
				if (color != null) pc.putInt("custom_color", parseColor());
				else pc.remove("custom_color");
				pc.put("custom_effects", SetupKit.effectList(eff.apply));
				SetupKit.put(s, DataComponents.POTION_CONTENTS, pc, r);
				List<SetupKit.EffectRow> keep = List.copyOf(eff.apply);
				eff.apply.clear();
				try {
					consume.toTag(cons);
				} finally {
					eff.apply.addAll(keep);
				}
			} else {
				s.remove(DataComponents.POTION_CONTENTS);
				consume.toTag(cons);
			}
			SetupKit.put(s, DataComponents.CONSUMABLE, cons, r);
			if (nutrition > 0) {
				CompoundTag f = new CompoundTag();
				f.putInt("nutrition", nutrition);
				f.putFloat("saturation", (float) saturation);
				f.putBoolean("can_always_eat", true);
				SetupKit.put(s, DataComponents.FOOD, f, r);
			} else {
				SetupKit.resetToDefault(s, DataComponents.FOOD);
			}
			applyRemainder(s, remainder, r);
			using.applyMovement(s);
			using.applyCooldown(s);
		}
	}
}
