package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** "Special Items" tiles: totem, custom look, durability & stacking, glider, usable as…, music disc. */
final class SpecialSetups {
	private SpecialSetups() {
	}

	static final String GROUP = "Special Items";

	// ================================================================ Totem

	static final class Totem extends ItemSetup {
		private final SetupKit.Effects effects = new SetupKit.Effects();

		Totem() {
			super("Totem", GROUP, "Saves from death", "minecraft:totem_of_undying");
		}

		@Override
		public boolean isKindOf(ItemStack s) {
			return isPresent(s);
		}

		@Override
		public boolean isPresent(ItemStack s) {
			return s.has(DataComponents.DEATH_PROTECTION);
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			ItemStack src = s.has(DataComponents.DEATH_PROTECTION) ? s : SetupKit.proto("minecraft:totem_of_undying");
			effects.read(SetupKit.compound(src, DataComponents.DEATH_PROTECTION, r).getListOrEmpty("death_effects"));
		}

		@Override
		public String note() {
			return "Works like a Totem of Undying: it must be held in the main or off hand and is used up.";
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			form.heading("Effects when it saves you");
			effects.build(form, ctx, true);
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			CompoundTag t = new CompoundTag();
			t.put("death_effects", effects.toTag());
			SetupKit.put(s, DataComponents.DEATH_PROTECTION, t, r);
			s.set(DataComponents.MAX_STACK_SIZE, 1);
		}
	}

	// ================================================================ Custom Look

	static final class CustomLook extends ItemSetup {
		private static final List<RegistrySearchList.Entry> RARITIES = SetupKit.options(
			"keep", "Item default", "common", "Common (white)", "uncommon", "Uncommon (yellow)", "rare", "Rare (aqua)", "epic", "Epic (purple)");
		private static final List<RegistrySearchList.Entry> GLINT = SetupKit.options(
			"default", "Default (when enchanted)", "on", "Always glint", "off", "Never glint");

		private ItemStack base = ItemStack.EMPTY;
		private Component name;
		private ItemLore lore = ItemLore.EMPTY;
		private String rarity = "keep";
		private String glint = "default";
		private String model = SetupKit.NONE;
		private String tooltipStyle = SetupKit.NONE;
		private boolean hideTooltip, hideAttributes, hideEnchantments, hideUnbreakable;
		private final Set<String> hiddenOther = new LinkedHashSet<>();
		private final DurabilityForm durability = new DurabilityForm();

		private CustomModelData modelData = CustomModelData.EMPTY;

		CustomLook() {
			super("Custom Look", GROUP, "Name, lore, model", "minecraft:name_tag");
		}

		@Override
		public boolean isPresent(ItemStack s) {
			return SetupKit.changed(s, DataComponents.ITEM_NAME) || s.has(DataComponents.LORE) && SetupKit.changed(s, DataComponents.LORE)
				|| SetupKit.changed(s, DataComponents.ITEM_MODEL) || SetupKit.changed(s, DataComponents.CUSTOM_MODEL_DATA) || s.has(DataComponents.ENCHANTMENT_GLINT_OVERRIDE)
				|| s.has(DataComponents.TOOLTIP_STYLE) || SetupKit.changed(s, DataComponents.TOOLTIP_DISPLAY);
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			base = s.copy();
			durability.load(s, 250);
			name = SetupKit.changed(s, DataComponents.ITEM_NAME) ? s.get(DataComponents.ITEM_NAME) : null;
			ItemLore l = s.get(DataComponents.LORE);
			lore = l == null ? ItemLore.EMPTY : l;
			rarity = SetupKit.changed(s, DataComponents.RARITY) ? SetupKit.stringOf(s, DataComponents.RARITY, r, "keep") : "keep";
			Boolean g = s.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
			glint = g == null ? "default" : g ? "on" : "off";
			model = SetupKit.changed(s, DataComponents.ITEM_MODEL) ? SetupKit.stringOf(s, DataComponents.ITEM_MODEL, r, SetupKit.NONE) : SetupKit.NONE;
			modelData = s.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY);
			tooltipStyle = SetupKit.stringOf(s, DataComponents.TOOLTIP_STYLE, r, SetupKit.NONE);
			CompoundTag td = SetupKit.compound(s, DataComponents.TOOLTIP_DISPLAY, r);
			hideTooltip = td.getBooleanOr("hide_tooltip", false);
			hiddenOther.clear();
			for (Tag t : td.getListOrEmpty("hidden_components")) if (t instanceof StringTag st) hiddenOther.add(st.value());
			hideAttributes = hiddenOther.remove("minecraft:attribute_modifiers");
			hideEnchantments = hiddenOther.remove("minecraft:enchantments");
			hideUnbreakable = hiddenOther.remove("minecraft:unbreakable");
		}

		@Override
		public String note() {
			return "Custom models and tooltip styles need a resource pack that provides them.";
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			form.heading("Text");
			String nameLabel = name == null ? "✎ Name… (item default)" : "✎ Name: " + name.getString();
			form.button(nameLabel, "Item name with colors and formatting (item_name: not italic, the item's own name).", 0xFF38BDF8, () -> {
				ItemStack previewBase = base.copy();
				String mm = name != null ? RichTextDocument.itemComponentToMiniMessage(name) : base.getItem().getName(base).getString();
				Minecraft.getInstance().gui.setScreen(new TextStudioScreen(ctx.screen(), mm, TextCapabilities.ITEM_NAME, c -> name = c)
					.withPreview(TextPreview.itemComponent(previewBase, DataComponents.ITEM_NAME)));
			});
			if (name != null) {
				form.button("Reset name", "Use the item's default name again.", 0xFFF87171, () -> {
					name = null;
					ctx.rebuild().run();
				});
			}
			form.button("✎ Lore… (" + lore.lines().size() + " lines)", "Extra tooltip lines below the name.", 0xFF38BDF8, () ->
				Minecraft.getInstance().gui.setScreen(new LoreStudioScreen(ctx.screen(), lore, l -> lore = l).withPreviewBase(base.copy())));
			if (base.has(DataComponents.CUSTOM_NAME)) {
				form.note("This item has a custom name (renamed), which is shown instead of the item name.");
			}
			form.dropdown("Rarity", "Name color when the name has no color of its own.", RARITIES, rarity, SetupKit.label(RARITIES, rarity),
				false, e -> rarity = e.id());
			form.heading("Look");
			List<RegistrySearchList.Entry> models = new ArrayList<>();
			models.add(RegistrySearchList.Entry.of(SetupKit.NONE, "Item default"));
			models.addAll(Choices.items());
			form.dropdown("Model", "Look like another item, or a custom model id from a resource pack (namespace:name).", models, model,
				SetupKit.NONE.equals(model) ? "Item default" : SetupKit.itemName(model), true, e -> model = e.id());
			int values = modelData.floats().size() + modelData.flags().size() + modelData.strings().size() + modelData.colors().size();
			form.button("✦ Custom model data… (" + (values == 0 ? "none" : values == 1 ? "1 value" : values + " values") + ")",
				"Values a resource pack model can choose its look by (custom_model_data).", 0xFF38BDF8, () ->
					Minecraft.getInstance().gui.setScreen(new CustomModelDataStudioScreen(ctx.screen(), modelData, v -> modelData = v)));
			form.dropdown("Glint", "Enchantment shimmer.", GLINT, glint, SetupKit.label(GLINT, glint), false, e -> glint = e.id());
			List<RegistrySearchList.Entry> styles = new ArrayList<>(TooltipStyles.entries(TooltipStyles.load()));
			String styleTip = styles.isEmpty() ? TooltipStyles.NONE_FOUND : "Tooltip background and frame from a resource pack, or type an id (namespace:name).";
			styles.addFirst(RegistrySearchList.Entry.of(SetupKit.NONE, styles.isEmpty() ? "Default (no styles in your packs)" : "Default"));
			form.dropdown("Tooltip style", styleTip, styles,
				tooltipStyle, SetupKit.NONE.equals(tooltipStyle) ? "Default" : tooltipStyle, true, e -> tooltipStyle = e.id());
			if (base.has(DataComponents.MAX_DAMAGE)) {
				form.heading("Durability bar");
				durability.build(form, () -> { });
			}
			form.heading("Tooltip");
			form.toggle("Hide whole tooltip", "No tooltip at all when hovering.", hideTooltip, v -> {
				hideTooltip = v;
				ctx.rebuild().run();
			});
			if (!hideTooltip) {
				form.toggle("Hide attributes", "Hide the \"When in main hand\" stat lines.", hideAttributes, v -> hideAttributes = v);
				form.toggle("Hide enchantments", "Hide the enchantment list (the glint stays).", hideEnchantments, v -> hideEnchantments = v);
				form.toggle("Hide \"Unbreakable\"", "Hide the Unbreakable line.", hideUnbreakable, v -> hideUnbreakable = v);
			}
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			if (name != null) s.set(DataComponents.ITEM_NAME, name);
			else SetupKit.resetToDefault(s, DataComponents.ITEM_NAME);
			if (lore.lines().isEmpty()) SetupKit.resetToDefault(s, DataComponents.LORE);
			else s.set(DataComponents.LORE, lore);
			if ("keep".equals(rarity)) SetupKit.resetToDefault(s, DataComponents.RARITY);
			else SetupKit.putString(s, DataComponents.RARITY, rarity, r);
			if (s.has(DataComponents.MAX_DAMAGE)) durability.apply(s);
			switch (glint) {
				case "on" -> s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
				case "off" -> s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
				default -> s.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
			}
			if (SetupKit.NONE.equals(model)) SetupKit.resetToDefault(s, DataComponents.ITEM_MODEL);
			else SetupKit.putString(s, DataComponents.ITEM_MODEL, model, r);
			if (modelData.equals(CustomModelData.EMPTY)) SetupKit.resetToDefault(s, DataComponents.CUSTOM_MODEL_DATA);
			else s.set(DataComponents.CUSTOM_MODEL_DATA, modelData);
			if (SetupKit.NONE.equals(tooltipStyle)) s.remove(DataComponents.TOOLTIP_STYLE);
			else SetupKit.putString(s, DataComponents.TOOLTIP_STYLE, tooltipStyle, r);
			Set<String> hidden = new LinkedHashSet<>(hiddenOther);
			if (hideAttributes) hidden.add("minecraft:attribute_modifiers");
			if (hideEnchantments) hidden.add("minecraft:enchantments");
			if (hideUnbreakable) hidden.add("minecraft:unbreakable");
			if (!hideTooltip && hidden.isEmpty()) {
				SetupKit.resetToDefault(s, DataComponents.TOOLTIP_DISPLAY);
			} else {
				CompoundTag td = new CompoundTag();
				td.putBoolean("hide_tooltip", hideTooltip);
				ListTag list = new ListTag();
				for (String h : hidden) list.add(StringTag.valueOf(h));
				td.put("hidden_components", list);
				SetupKit.put(s, DataComponents.TOOLTIP_DISPLAY, td, r);
			}
		}
	}

	// ================================================================ Durability & Stacking

	static final class DurabilityStacking extends ItemSetup {
		private boolean durabilityMode;
		private int stackSize = 64;
		private boolean armor;
		private final DurabilityForm durability = new DurabilityForm();
		/** A list of damage types made elsewhere: stays as it is unless another option is picked. */
		private static final String SEVERAL = "<several>";
		private String resistant = SetupKit.NONE;
		private String repair = SetupKit.NONE;

		DurabilityStacking() {
			super("Durability & Stacking", GROUP, "Stack or wear out", "minecraft:anvil");
		}

		@Override
		public List<net.minecraft.core.component.DataComponentType<?>> linkedComponents() {
			return List.of(DataComponents.MAX_DAMAGE, DataComponents.MAX_STACK_SIZE);
		}

		@Override
		public boolean suggestedBy(net.minecraft.core.component.DataComponentType<?> type) {
			return true;
		}

		@Override
		public boolean isPresent(ItemStack s) {
			return SetupKit.changed(s, DataComponents.MAX_STACK_SIZE) || SetupKit.changed(s, DataComponents.MAX_DAMAGE)
				|| s.has(DataComponents.DAMAGE_RESISTANT) || s.has(DataComponents.UNBREAKABLE);
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			durabilityMode = s.has(DataComponents.MAX_DAMAGE);
			armor = DamageInfo.isArmor(s);
			stackSize = s.getMaxStackSize();
			durability.load(s, 250);
			Tag types = SetupKit.compound(s, DataComponents.DAMAGE_RESISTANT, r).get("types");
			resistant = types instanceof StringTag st ? st.value() : types == null ? SetupKit.NONE : SEVERAL;
			repair = SetupKit.repairOf(s, r);
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			List<RegistrySearchList.Entry> modes = SetupKit.options("stack", "Stackable", "durability", "Has durability");
			String mode = durabilityMode ? "durability" : "stack";
			form.dropdown("Mode", "Whether the item wears out. Commands refuse items that wear out and stack, Creative mode allows both.", modes, mode, SetupKit.label(modes, mode),
				false, e -> {
					boolean wears = "durability".equals(e.id());
					if (wears && !durabilityMode) stackSize = 1;
					durabilityMode = wears;
					ctx.rebuild().run();
				});
			if (durabilityMode) {
				form.toggle("Unbreakable", "Never loses durability and shows no bar.", durability.unbreakable(), durability::setUnbreakable);
				durability.build(form, () -> { });
				List<RegistrySearchList.Entry> opts = SetupKit.repairOptions(ctx.registries());
				form.dropdown("Repair with", "Material that repairs it in an anvil.", opts, repair, SetupKit.label(opts, repair), true,
					e -> repair = e.id());
			}
			form.number("Stack size", "How many fit in one slot (1-99)." + (durabilityMode ? " Above 1 only in Creative mode, commands refuse it." : ""),
				stackSize, 1, 99, 1, true, v -> stackSize = (int) v);
			form.heading("Dropped item");
			List<RegistrySearchList.Entry> res = new ArrayList<>();
			res.add(RegistrySearchList.Entry.of(SetupKit.NONE, "Not immune"));
			res.add(RegistrySearchList.Entry.of("#minecraft:is_fire", "Fire & lava (like netherite)"));
			res.add(RegistrySearchList.Entry.of("#minecraft:is_explosion", "Explosions"));
			if (SEVERAL.equals(resistant)) res.add(RegistrySearchList.Entry.of(SEVERAL, "Several damage types"));
			List<RegistrySearchList.Entry> others = new ArrayList<>(DamageInfo.resistanceTags(Choices.tags(ctx.registries(), Registries.DAMAGE_TYPE), armor));
			others.addAll(DamageInfo.resistanceTypes(Choices.registry(ctx.registries(), Registries.DAMAGE_TYPE), armor));
			for (RegistrySearchList.Entry e : others) {
				if (!e.id().equals("#minecraft:is_fire") && !e.id().equals("#minecraft:is_explosion")) res.add(e);
			}
			form.dropdown("Immune to", "The dropped item cannot be destroyed by this damage." + (armor ? " Worn, it also doesn't lose durability from it." : ""), res,
				resistant, SetupKit.label(res, resistant), true, e -> resistant = e.id());
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			if (durabilityMode) {
				durability.apply(s);
				if (s.getMaxStackSize() != stackSize) s.set(DataComponents.MAX_STACK_SIZE, stackSize);
				if (durability.unbreakable()) s.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
				else s.remove(DataComponents.UNBREAKABLE);
				SetupKit.setRepair(s, repair, r);
			} else {
				s.remove(DataComponents.MAX_DAMAGE);
				s.remove(DataComponents.DAMAGE);
				s.remove(DataComponents.UNBREAKABLE);
				s.set(DataComponents.MAX_STACK_SIZE, stackSize);
			}
			if (SetupKit.NONE.equals(resistant)) {
				s.remove(DataComponents.DAMAGE_RESISTANT);
			} else if (!SEVERAL.equals(resistant)) {
				CompoundTag t = new CompoundTag();
				t.putString("types", resistant);
				SetupKit.put(s, DataComponents.DAMAGE_RESISTANT, t, r);
			}
		}
	}

	// ================================================================ Glider

	static final class Glider extends ItemSetup {
		/** The look the item already has when worn on the chest, e.g. of a chestplate. */
		private static final RegistrySearchList.Entry KEEP = RegistrySearchList.Entry.of("keep", "Keep this item's look");
		private static final List<RegistrySearchList.Entry> LOOKS = List.of(RegistrySearchList.Entry.of("wings", "Elytra wings"),
			RegistrySearchList.Entry.of(SetupKit.NONE, "Not visible"));
		private String look = "wings";
		/** Already worn on the chest: its equippable, durability and repair material stay. */
		private boolean chest;
		private final GearSetups.Durability durability = new GearSetups.Durability();
		private String repair = "minecraft:phantom_membrane";

		Glider() {
			super("Glider", GROUP, "Fly like an elytra", "minecraft:elytra");
		}

		@Override
		public List<net.minecraft.core.component.DataComponentType<?>> linkedComponents() {
			return List.of(DataComponents.GLIDER, DataComponents.EQUIPPABLE);
		}

		@Override
		public net.minecraft.core.component.DataComponentType<?> mainComponent() {
			return DataComponents.GLIDER;
		}

		@Override
		public String missing(ItemStack s) {
			return s.has(DataComponents.EQUIPPABLE) ? null : "needs equippable";
		}

		@Override
		public boolean isKindOf(ItemStack s) {
			return isPresent(s);
		}

		@Override
		public boolean isPresent(ItemStack s) {
			return s.has(DataComponents.GLIDER);
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			chest = SetupKit.compound(s, DataComponents.EQUIPPABLE, r).getStringOr("slot", "").equals("chest");
			look = chest ? "keep" : "wings";
			ItemStack src = chest || s.has(DataComponents.GLIDER) ? s : SetupKit.proto("minecraft:elytra");
			durability.load(s, src, 432);
			repair = SetupKit.repairOf(src, r);
		}

		@Override
		public String note() {
			return "Worn in the chest slot. Like an elytra it stops working at 1 durability left.";
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			List<RegistrySearchList.Entry> looks = new ArrayList<>(LOOKS);
			if (chest) looks.add(0, KEEP);
			form.dropdown("Look when worn", "What others see on the player.", looks, look, SetupKit.label(looks, look), false, e -> look = e.id());
			form.heading("Durability");
			durability.build(form, ctx);
			List<RegistrySearchList.Entry> opts = SetupKit.repairOptions(ctx.registries());
			form.dropdown("Repair with", "Material that repairs it in an anvil.", opts, repair, SetupKit.label(opts, repair), true,
				e -> repair = e.id());
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			s.set(DataComponents.GLIDER, Unit.INSTANCE);
			CompoundTag elytra = SetupKit.protoTag("minecraft:elytra", DataComponents.EQUIPPABLE, r) instanceof CompoundTag c ? c : new CompoundTag();
			CompoundTag eq = chest ? SetupKit.compound(s, DataComponents.EQUIPPABLE, r) : elytra.copy();
			eq.putString("slot", "chest");
			if (look.equals("wings")) eq.putString("asset_id", elytra.getStringOr("asset_id", "minecraft:elytra"));
			else if (look.equals(SetupKit.NONE)) eq.remove("asset_id");
			SetupKit.put(s, DataComponents.EQUIPPABLE, eq, r);
			durability.apply(s);
			SetupKit.setRepair(s, repair, r);
		}
	}

	// ================================================================ Usable as…

	static final class UsableAs extends ItemSetup {
		private boolean fuel, brewing, compost, villager;
		private double burnSeconds = 10, fuelSpeed = 1;
		private int brewUses = 20;
		private double brewSpeed = 1;
		private int layers = 1;
		private int villagerNutrition = 1;

		UsableAs() {
			super("Usable as…", GROUP, "Fuel, compost, …", "minecraft:coal");
		}

		@Override
		public boolean isPresent(ItemStack s) {
			return SetupKit.changed(s, DataComponents.COOKING_FUEL) || SetupKit.changed(s, DataComponents.BREWING_FUEL)
				|| SetupKit.changed(s, DataComponents.COMPOSTABLE) || SetupKit.changed(s, DataComponents.VILLAGER_FOOD);
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			fuel = s.has(DataComponents.COOKING_FUEL);
			CompoundTag f = SetupKit.compound(s, DataComponents.COOKING_FUEL, r);
			burnSeconds = f.getIntOr("burn_time", 200) / 20.0;
			fuelSpeed = f.getFloatOr("speed_multiplier", 1f);
			brewing = s.has(DataComponents.BREWING_FUEL);
			CompoundTag b = SetupKit.compound(s, DataComponents.BREWING_FUEL, r);
			brewUses = b.getIntOr("uses", 20);
			brewSpeed = b.getFloatOr("speed_multiplier", 1f);
			compost = s.has(DataComponents.COMPOSTABLE);
			layers = SetupKit.compound(s, DataComponents.COMPOSTABLE, r).getIntOr("layers", 1);
			villager = s.has(DataComponents.VILLAGER_FOOD);
			villagerNutrition = SetupKit.compound(s, DataComponents.VILLAGER_FOOD, r).getIntOr("nutrition", 1);
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			form.toggle("Furnace fuel", "Burns in furnaces, smokers and blast furnaces.", fuel, v -> {
				fuel = v;
				ctx.rebuild().run();
			});
			if (fuel) {
				form.number("Burn time (s)", "Seconds it burns (one item smelts in 10 s; coal: 80).", burnSeconds, 0.05, 50_000, 5, false,
					v -> burnSeconds = v);
				form.number("Smelting speed", "Speed multiplier while it burns (1 = normal).", fuelSpeed, 0, 100, 0.25, false,
					v -> fuelSpeed = v);
			}
			form.toggle("Brewing fuel", "Fuels brewing stands (like blaze powder).", brewing, v -> {
				brewing = v;
				ctx.rebuild().run();
			});
			if (brewing) {
				form.number("Brewing uses", "Brews per item (blaze powder: 20).", brewUses, 1, 1_000_000, 1, true, v -> brewUses = (int) v);
				form.number("Brewing speed", "Speed multiplier (1 = normal).", brewSpeed, 0, 100, 0.25, false, v -> brewSpeed = v);
			}
			form.toggle("Compostable", "Can be put into a composter.", compost, v -> {
				compost = v;
				ctx.rebuild().run();
			});
			if (compost) {
				form.number("Compost layers", "Layers added per item (a full composter has 7).", layers, 1, 7, 1, true, v -> layers = (int) v);
			}
			form.toggle("Villager food", "Villagers pick it up, share it and use it to breed.", villager, v -> {
				villager = v;
				ctx.rebuild().run();
			});
			if (villager) {
				form.number("Nutrition", "Food points for a villager (bread: 4, carrot: 1).", villagerNutrition, 1, 100, 1, true,
					v -> villagerNutrition = (int) v);
			}
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			if (fuel) {
				CompoundTag t = new CompoundTag();
				t.putInt("burn_time", (int) Math.max(1, Math.round(burnSeconds * 20)));
				t.putFloat("speed_multiplier", (float) fuelSpeed);
				SetupKit.put(s, DataComponents.COOKING_FUEL, t, r);
			} else {
				s.remove(DataComponents.COOKING_FUEL);
			}
			if (brewing) {
				CompoundTag t = new CompoundTag();
				t.putInt("uses", brewUses);
				t.putFloat("speed_multiplier", (float) brewSpeed);
				SetupKit.put(s, DataComponents.BREWING_FUEL, t, r);
			} else {
				s.remove(DataComponents.BREWING_FUEL);
			}
			if (compost) {
				CompoundTag t = new CompoundTag();
				t.putInt("layers", layers);
				SetupKit.put(s, DataComponents.COMPOSTABLE, t, r);
			} else {
				s.remove(DataComponents.COMPOSTABLE);
			}
			if (villager) {
				CompoundTag t = new CompoundTag();
				t.putInt("nutrition", villagerNutrition);
				SetupKit.put(s, DataComponents.VILLAGER_FOOD, t, r);
			} else {
				s.remove(DataComponents.VILLAGER_FOOD);
			}
		}
	}

	// ================================================================ Music Disc

	static final class MusicDisc extends ItemSetup {
		private String song = "minecraft:cat";

		MusicDisc() {
			super("Music Disc", GROUP, "Plays in a jukebox", "minecraft:music_disc_cat");
		}

		@Override
		public boolean isKindOf(ItemStack s) {
			return isPresent(s);
		}

		@Override
		public boolean isPresent(ItemStack s) {
			return s.has(DataComponents.JUKEBOX_PLAYABLE);
		}

		@Override
		public void load(ItemStack s, HolderLookup.Provider r) {
			Tag t = SetupKit.encode(DataComponents.JUKEBOX_PLAYABLE, s.get(DataComponents.JUKEBOX_PLAYABLE), r);
			if (t instanceof StringTag st) song = st.value();
			else if (t instanceof CompoundTag c) song = c.getStringOr("song", song);
		}

		@Override
		public String note() {
			return "Custom songs need a data pack (song) and a resource pack (sound).";
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			form.dropdown("Song", "Jukebox song (also sets the comparator signal and tooltip line).",
				Choices.registry(ctx.registries(), Registries.JUKEBOX_SONG), song, Choices.name(ctx.registries(), Registries.JUKEBOX_SONG, song), true,
				e -> song = e.id());
		}

		@Override
		public void apply(ItemStack s, HolderLookup.Provider r) {
			try {
				SetupKit.putString(s, DataComponents.JUKEBOX_PLAYABLE, song, r);
			} catch (IllegalArgumentException e) {
				CompoundTag t = new CompoundTag();
				t.putString("song", song);
				SetupKit.put(s, DataComponents.JUKEBOX_PLAYABLE, t, r);
			}
			s.set(DataComponents.MAX_STACK_SIZE, 1);
		}
	}
}
