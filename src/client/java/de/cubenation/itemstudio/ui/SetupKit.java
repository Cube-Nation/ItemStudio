package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAssets;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/** Shared helpers for the "Make item" setups: component (de)coding as NBT, vanilla prototypes, effect lists. */
public final class SetupKit {
	public static final String NONE = "<none>";

	private SetupKit() {
	}

	// ---------------------------------------------------------------- encoding

	@SuppressWarnings("unchecked")
	public static Tag encode(DataComponentType<?> type, Object value, HolderLookup.Provider r) {
		if (value == null) return null;
		return ComponentCodecHelper.encodeToNbt((DataComponentType<Object>) type, value, r).result().orElse(null);
	}

	/** The item's component as a compound tag (copy), or an empty compound. */
	public static CompoundTag compound(ItemStack s, DataComponentType<?> type, HolderLookup.Provider r) {
		return encode(type, s.get(type), r) instanceof CompoundTag c ? c.copy() : new CompoundTag();
	}

	/** The item's component as a list tag (copy), or an empty list. */
	public static ListTag list(ItemStack s, DataComponentType<?> type, HolderLookup.Provider r) {
		return encode(type, s.get(type), r) instanceof ListTag l ? l.copy() : new ListTag();
	}

	/** Decodes the tag with the component codec and sets it; throws with a readable message if the game rejects it. */
	public static <T> void put(ItemStack s, DataComponentType<T> type, Tag tag, HolderLookup.Provider r) {
		var res = ComponentCodecHelper.decodeFromSnbt(type, tag.toString(), r);
		if (res.result().isEmpty()) {
			throw new IllegalArgumentException(ComponentCodecHelper.getShortComponentId(type) + ": "
				+ ComponentCodecHelper.shortError(res.error().map(e -> e.message()).orElse(null)));
		}
		s.set(type, res.result().get());
	}

	@SuppressWarnings("unchecked")
	private static void setRaw(ItemStack s, DataComponentType<?> type, Object value) {
		s.set((DataComponentType<Object>) type, value);
	}

	// ---------------------------------------------------------------- vanilla prototypes

	public static Item item(String id) {
		Identifier rl = Identifier.tryParse(id);
		if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) return null;
		return BuiltInRegistries.ITEM.getValue(rl);
	}

	public static ItemStack proto(String id) {
		Item it = item(id);
		return it == null ? ItemStack.EMPTY : new ItemStack(it);
	}

	/** Copies these components (the vanilla item's default values) onto the stack; components the prototype lacks are left alone. */
	public static void copyFrom(ItemStack s, String protoId, DataComponentType<?>... types) {
		ItemStack p = proto(protoId);
		if (p.isEmpty()) return;
		for (DataComponentType<?> t : types) {
			Object v = p.get(t);
			if (v != null) setRaw(s, t, v);
		}
	}

	/** A vanilla item's default value of this component as NBT (copy), or null. */
	public static Tag protoTag(String protoId, DataComponentType<?> type, HolderLookup.Provider r) {
		ItemStack p = proto(protoId);
		Tag t = p.isEmpty() ? null : encode(type, p.get(type), r);
		return t == null ? null : t.copy();
	}

	/** Puts the item type's own default value back (or removes the component if the type has none). */
	public static void resetToDefault(ItemStack s, DataComponentType<?> type) {
		Object def = s.getItem().components().get(type);
		if (def == null) s.remove(type);
		else setRaw(s, type, def);
	}

	/** Copies every behaviour component of a vanilla item (not its name, model, lore, enchantments, ...). */
	public static void copyBehaviour(ItemStack s, String protoId, HolderLookup.Provider r) {
		ItemStack p = proto(protoId);
		if (p.isEmpty()) return;
		Set<DataComponentType<?>> skip = Set.of(DataComponents.ITEM_NAME, DataComponents.ITEM_MODEL, DataComponents.LORE,
			DataComponents.RARITY, DataComponents.ENCHANTMENTS, DataComponents.REPAIR_COST, DataComponents.TOOLTIP_DISPLAY,
			DataComponents.CUSTOM_NAME, DataComponents.DAMAGE, DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.BREAK_SOUND, DataComponents.BANNER_PATTERNS);
		for (var typed : p.getComponents()) {
			if (skip.contains(typed.type())) continue;
			setRaw(s, typed.type(), typed.value());
		}
		Tag mods = encode(DataComponents.ATTRIBUTE_MODIFIERS, p.get(DataComponents.ATTRIBUTE_MODIFIERS), r);
		if (mods instanceof ListTag l && !l.isEmpty()) {
			List<CompoundTag> add = new ArrayList<>();
			for (Tag t : l) if (t instanceof CompoundTag c) add.add(c.copy());
			mergeModifiers(s, add, r);
		}
	}

	/** Warning if holding use does something else first; null if it is free. @param what e.g. "blocks" */
	static String useTaken(ItemStack s, String what) {
		if (s.has(DataComponents.CONSUMABLE)) return "Right-click eats or drinks this item, so it never " + what + ". Remove consumable first.";
		var equippable = s.get(DataComponents.EQUIPPABLE);
		if (equippable != null && equippable.swappable()) return "Right-click puts this item on, so it never " + what + ". Turn off \"swappable\" in equippable first.";
		return null;
	}

	/** True if the stack's value differs from the item type's default (the component is "set" on this item). */
	public static boolean changed(ItemStack s, DataComponentType<?> type) {
		return !java.util.Objects.equals(s.get(type), s.getItem().components().get(type));
	}

	/** Puts a string-valued component (identifier, enum name, ...) through the codec. */
	public static <T> void putString(ItemStack s, DataComponentType<T> type, String value, HolderLookup.Provider r) {
		put(s, type, StringTag.valueOf(value), r);
	}

	public static String stringOf(ItemStack s, DataComponentType<?> type, HolderLookup.Provider r, String def) {
		return encode(type, s.get(type), r) instanceof StringTag st ? st.value() : def;
	}

	/** Options from id/label pairs. */
	public static List<RegistrySearchList.Entry> options(String... idLabel) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (int i = 0; i + 1 < idLabel.length; i += 2) out.add(RegistrySearchList.Entry.of(idLabel[i], idLabel[i + 1]));
		return out;
	}

	public static String label(List<RegistrySearchList.Entry> options, String id) {
		for (RegistrySearchList.Entry e : options) if (e.id().equals(id)) return e.displayName();
		return id;
	}

	/**
	 * "Start from template" picker: pick → apply preset → rebuild the form.
	 *
	 * @param templates "name|what it does"; {@code pick} gets the name
	 */
	public static void templatePicker(FormBuilder form, SetupContext ctx, List<String> templates, java.util.function.Consumer<String> pick) {
		List<RegistrySearchList.Entry> opts = new ArrayList<>();
		for (String t : templates) opts.add(RegistrySearchList.Entry.of(t, t.substring(0, t.indexOf('|'))));
		ctx.add().accept(FormBuilder.actionDropdown(ctx.font(), form.x(), form.y(), form.width(), "template", opts,
			"Start from a template…", false, e -> {
				pick.accept(e.displayName());
				ctx.rebuild().run();
			}).withTooltipText("Fills the form with typical values; you can change everything afterwards"));
		form.gap(24);
	}

	/** Attribute ids with or without the minecraft: namespace compare equal. */
	public static String norm(String id) {
		return id == null ? "" : id.startsWith("minecraft:") ? id.substring(10) : id;
	}

	public static String itemName(String id) {
		Item it = item(id);
		return it == null ? Choices.pretty(Choices.shortId(id)) : new ItemStack(it).getHoverName().getString();
	}

	public static List<RegistrySearchList.Entry> itemEntries(List<String> ids) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (String id : ids) {
			Item it = item(id);
			if (it != null) {
				ItemStack icon = new ItemStack(it);
				out.add(RegistrySearchList.Entry.ofItem(id, icon.getHoverName().getString(), icon));
			}
		}
		return out;
	}

	// ---------------------------------------------------------------- attribute modifiers

	public static CompoundTag modifier(String type, String id, double amount, String slot) {
		CompoundTag t = new CompoundTag();
		t.putString("type", type);
		t.putString("id", id);
		t.putDouble("amount", amount);
		t.putString("operation", "add_value");
		t.putString("slot", slot);
		return t;
	}

	/** Amount of the first add_value modifier of this attribute type in the list (default if none). */
	public static double amount(ListTag list, String type, double def) {
		CompoundTag first = first(list, type);
		return first == null ? def : first.getDoubleOr("amount", def);
	}

	private static CompoundTag first(ListTag list, String type) {
		for (Tag t : list) {
			if (t instanceof CompoundTag c && norm(type).equals(norm(c.getStringOr("type", ""))) && "add_value".equals(c.getStringOr("operation", "add_value"))) return c;
		}
		return null;
	}

	/** Replaces all modifiers of the attribute types in {@code add} (keeps the others) and stores the list. */
	public static void mergeModifiers(ItemStack s, List<CompoundTag> add, HolderLookup.Provider r) {
		Set<String> types = new HashSet<>();
		for (CompoundTag c : add) types.add(norm(c.getStringOr("type", "")));
		ListTag out = new ListTag();
		for (Tag t : list(s, DataComponents.ATTRIBUTE_MODIFIERS, r)) {
			if (t instanceof CompoundTag c && types.contains(norm(c.getStringOr("type", "")))) continue;
			out.add(t);
		}
		out.addAll(add);
		put(s, DataComponents.ATTRIBUTE_MODIFIERS, out, r);
	}

	/**
	 * Changes the modifier that {@link #amount} reads, or adds one for the main hand. All others stay (percentages, other
	 * slots), and so do its slot and tooltip display.
	 */
	public static void setAmount(ItemStack s, String type, String id, double amount, HolderLookup.Provider r) {
		ListTag list = list(s, DataComponents.ATTRIBUTE_MODIFIERS, r);
		CompoundTag first = first(list, type);
		if (first != null) first.putDouble("amount", amount);
		else list.add(modifier(type, id, amount, "mainhand"));
		put(s, DataComponents.ATTRIBUTE_MODIFIERS, list, r);
	}

	/** Removes the modifier that {@link #amount} reads. */
	public static void removeAmount(ItemStack s, String type, HolderLookup.Provider r) {
		ListTag list = list(s, DataComponents.ATTRIBUTE_MODIFIERS, r);
		CompoundTag first = first(list, type);
		if (first == null) return;
		list.removeIf(t -> t == first);
		put(s, DataComponents.ATTRIBUTE_MODIFIERS, list, r);
	}

	/** Removes all modifiers of these attribute types. */
	public static void removeModifiers(ItemStack s, Set<String> types, HolderLookup.Provider r) {
		if (!s.has(DataComponents.ATTRIBUTE_MODIFIERS)) return;
		Set<String> normTypes = new HashSet<>();
		for (String t : types) normTypes.add(norm(t));
		ListTag out = new ListTag();
		for (Tag t : list(s, DataComponents.ATTRIBUTE_MODIFIERS, r)) {
			if (t instanceof CompoundTag c && normTypes.contains(norm(c.getStringOr("type", "")))) continue;
			out.add(t);
		}
		put(s, DataComponents.ATTRIBUTE_MODIFIERS, out, r);
	}

	// ---------------------------------------------------------------- durability / repair

	/** Repair material: an item id, an item tag (#...) or NONE. */
	public static void setRepair(ItemStack s, String idOrTag, HolderLookup.Provider r) {
		// also keeps a list of several materials, of which only the first is shown
		if (s.has(DataComponents.REPAIRABLE) && repairOf(s, r).equals(idOrTag)) return;
		if (idOrTag == null || idOrTag.isEmpty() || NONE.equals(idOrTag)) {
			s.remove(DataComponents.REPAIRABLE);
			return;
		}
		CompoundTag t = new CompoundTag();
		t.putString("items", idOrTag);
		put(s, DataComponents.REPAIRABLE, t, r);
	}

	public static String repairOf(ItemStack s, HolderLookup.Provider r) {
		Tag items = compound(s, DataComponents.REPAIRABLE, r).get("items");
		if (items instanceof StringTag st) return st.value();
		if (items instanceof ListTag l && !l.isEmpty() && l.get(0) instanceof StringTag st) return st.value();
		return NONE;
	}

	public static List<RegistrySearchList.Entry> repairOptions(HolderLookup.Provider r) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		out.add(RegistrySearchList.Entry.of(NONE, "None (cannot be repaired)"));
		out.addAll(itemEntries(List.of("minecraft:iron_ingot", "minecraft:gold_ingot", "minecraft:diamond", "minecraft:netherite_ingot",
			"minecraft:copper_ingot", "minecraft:leather", "minecraft:phantom_membrane", "minecraft:turtle_scute", "minecraft:breeze_rod")));
		List<RegistrySearchList.Entry> tags = Choices.tags(r, Registries.ITEM);
		for (RegistrySearchList.Entry e : tags) {
			if (e.id().contains("repair")) out.add(e);
		}
		Set<String> first = new HashSet<>();
		for (RegistrySearchList.Entry e : out) first.add(e.id());
		for (RegistrySearchList.Entry e : Choices.items()) if (!first.contains(e.id())) out.add(e);
		for (RegistrySearchList.Entry e : tags) if (!first.contains(e.id())) out.add(e);
		return out;
	}

	public static void setEnchantability(ItemStack s, int value, HolderLookup.Provider r) {
		if (value <= 0) {
			s.remove(DataComponents.ENCHANTABLE);
			return;
		}
		CompoundTag t = new CompoundTag();
		t.putInt("value", value);
		put(s, DataComponents.ENCHANTABLE, t, r);
	}

	public static int enchantabilityOf(ItemStack s, HolderLookup.Provider r) {
		return compound(s, DataComponents.ENCHANTABLE, r).getIntOr("value", 0);
	}

	// ---------------------------------------------------------------- equipment assets

	public static List<RegistrySearchList.Entry> assetOptions(String noneLabel) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		out.add(RegistrySearchList.Entry.of(NONE, noneLabel));
		for (Field f : EquipmentAssets.class.getFields()) {
			if (!Modifier.isStatic(f.getModifiers()) || f.getType() != ResourceKey.class || "ROOT_ID".equals(f.getName())) continue;
			try {
				if (f.get(null) instanceof ResourceKey<?> k) {
					out.add(RegistrySearchList.Entry.of(k.identifier().toString(), Choices.pretty(k.identifier().getPath())));
				}
			} catch (IllegalAccessException ignored) {
			}
		}
		return out;
	}

	// ---------------------------------------------------------------- status effects

	/** One status effect row of a form (duration in seconds, level starting at 1). */
	public static final class EffectRow {
		public String id;
		public int seconds;
		public int level;

		public EffectRow(String id, int seconds, int level) {
			this.id = id;
			this.seconds = seconds;
			this.level = level;
		}
	}

	public static ListTag effectList(List<EffectRow> rows) {
		ListTag out = new ListTag();
		for (EffectRow e : rows) {
			CompoundTag t = new CompoundTag();
			t.putString("id", e.id);
			t.putInt("duration", Math.max(1, e.seconds) * 20);
			t.putInt("amplifier", Math.max(0, e.level - 1));
			out.add(t);
		}
		return out;
	}

	public static List<EffectRow> readEffects(ListTag list) {
		List<EffectRow> out = new ArrayList<>();
		for (Tag t : list) {
			if (t instanceof CompoundTag c && c.contains("id")) {
				out.add(new EffectRow(c.getStringOr("id", "minecraft:speed"), Math.max(1, c.getIntOr("duration", 200) / 20),
					c.getIntOr("amplifier", 0) + 1));
			}
		}
		return out;
	}

	private static String effectName(String id) {
		if (id.startsWith("#")) return Choices.shortId(id);
		for (RegistrySearchList.Entry e : Choices.mobEffects()) {
			if (e.id().equals(id)) return e.displayName();
		}
		return Choices.pretty(Choices.shortId(id));
	}

	/** Effect list with one row per effect (effect, seconds, level, remove) and a button to choose them. */
	public static void effectEditor(FormBuilder form, SetupContext ctx, List<EffectRow> rows) {
		int x = form.x();
		int w = form.width();
		int secW = Math.max(40, ctx.font().width("Seconds") + 2), lvlW = Math.max(30, ctx.font().width("Level") + 2), delW = 18;
		int effW = w - secW - lvlW - delW - 12;
		if (!rows.isEmpty()) {
			ctx.add().accept(new TextLabel(x, form.y(), effW, 10, Component.literal("Effect"), COL_MUTED));
			ctx.add().accept(new TextLabel(x + effW + 4, form.y(), secW, 10, Component.literal("Seconds"), COL_MUTED));
			ctx.add().accept(new TextLabel(x + effW + secW + 8, form.y(), lvlW, 10, Component.literal("Level"), COL_MUTED));
			form.gap(12);
		}
		for (int i = 0; i < rows.size(); i++) {
			EffectRow row = rows.get(i);
			int ry = form.y();
			ctx.add().accept(FormBuilder.dropdownButton(ctx.font(), x, ry, effW, "effect", Choices.mobEffects(), row.id, effectName(row.id), true,
				e -> row.id = e.id()));
			EditBox sec = new EditBox(ctx.font(), x + effW + 4, ry, secW, 18, Component.literal("Seconds"));
			sec.setValue(String.valueOf(row.seconds));
			sec.setResponder(v -> row.seconds = parseInt(v, row.seconds, 1, 1_000_000));
			ctx.add().accept(sec);
			EditBox lvl = new EditBox(ctx.font(), x + effW + secW + 8, ry, lvlW, 18, Component.literal("Level"));
			lvl.setValue(String.valueOf(row.level));
			lvl.setResponder(v -> row.level = parseInt(v, row.level, 1, 256));
			ctx.add().accept(lvl);
			final int idx = i;
			ctx.add().accept(new StyledButton(x + w - delW, ry, delW, 18, Component.literal("×"), () -> {
				rows.remove(idx);
				ctx.rebuild().run();
			}, 0xFFF87171).withTooltipText("Remove this effect"));
			form.gap(20);
		}
		ctx.add().accept(FormBuilder.severalDropdown(ctx.font(), x, form.y(), w, "Choose effects", Choices.mobEffects(), "Choose effects…",
			rows.stream().map(row -> row.id).toList(), null, ids -> {
				List<EffectRow> next = Several.merge(rows, row -> row.id, ids, id -> new EffectRow(id, 10, 1));
				rows.clear();
				rows.addAll(next);
				ctx.rebuild().run();
			}).withTooltipText("Choose the status effects; new ones last 10 seconds"));
		form.gap(22);
	}

	public static int parseInt(String v, int fallback, int min, int max) {
		try {
			return Math.max(min, Math.min(max, Integer.parseInt(v.trim())));
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	// ---------------------------------------------------------------- consume effects (consumable / death_protection)

	/** The on-consume / on-death effect list in form terms. */
	public static final class Effects {
		public final List<EffectRow> apply = new ArrayList<>();
		public int chancePercent = 100;
		public boolean clearAll;
		public final List<String> remove = new ArrayList<>();
		public boolean teleport;
		public int teleportDiameter = 16;
		/** Entries of other types (play_sound, ...): kept as they are. */
		public final ListTag extra = new ListTag();

		public void clear() {
			extra.clear();
			apply.clear();
			chancePercent = 100;
			clearAll = false;
			remove.clear();
			teleport = false;
			teleportDiameter = 16;
		}

		public ListTag toTag() {
			ListTag out = new ListTag();
			if (clearAll) {
				CompoundTag t = new CompoundTag();
				t.putString("type", "minecraft:clear_all_effects");
				out.add(t);
			}
			if (!remove.isEmpty()) {
				CompoundTag t = new CompoundTag();
				t.putString("type", "minecraft:remove_effects");
				ListTag ids = new ListTag();
				for (String id : remove) ids.add(StringTag.valueOf(id));
				// a tag stands alone, without a list
				t.put("effects", remove.getFirst().startsWith("#") ? StringTag.valueOf(remove.getFirst()) : ids);
				out.add(t);
			}
			if (!apply.isEmpty()) {
				CompoundTag t = new CompoundTag();
				t.putString("type", "minecraft:apply_effects");
				t.put("effects", effectList(apply));
				t.putFloat("probability", Math.max(0, Math.min(100, chancePercent)) / 100f);
				out.add(t);
			}
			if (teleport) {
				CompoundTag t = new CompoundTag();
				t.putString("type", "minecraft:teleport_randomly");
				t.putFloat("diameter", Math.max(1, teleportDiameter));
				out.add(t);
			}
			for (Tag t : extra) out.add(t.copy());
			return out;
		}

		public boolean isEmpty() {
			return apply.isEmpty() && !clearAll && remove.isEmpty() && !teleport && extra.isEmpty();
		}

		/** Reads the known effect types; returns false if the list contains other types (they would be dropped). */
		public boolean read(ListTag list) {
			clear();
			boolean allKnown = true;
			for (Tag t : list) {
				if (!(t instanceof CompoundTag c)) continue;
				switch (c.getStringOr("type", "").replace("minecraft:", "")) {
					case "clear_all_effects" -> clearAll = true;
					case "remove_effects" -> {
						Tag e = c.get("effects");
						if (e instanceof StringTag s) remove.add(s.value());
						else if (e instanceof ListTag l) for (Tag x : l) if (x instanceof StringTag s) remove.add(s.value());
					}
					case "apply_effects" -> {
						apply.addAll(readEffects(c.getListOrEmpty("effects")));
						chancePercent = Math.round(c.getFloatOr("probability", 1f) * 100);
					}
					case "teleport_randomly" -> {
						teleport = true;
						teleportDiameter = Math.round(c.getFloatOr("diameter", 16f));
					}
					default -> {
						allKnown = false;
						extra.add(c.copy());
					}
				}
			}
			return allKnown;
		}

		/** Form rows: effects with chance, remove/clear, teleport. */
		public void build(FormBuilder form, SetupContext ctx, boolean withTeleport) {
			effectEditor(form, ctx, apply);
			if (!apply.isEmpty()) {
				form.number("Chance %", "Chance that the effects above are applied.", chancePercent, 0, 100, 5, true,
					v -> chancePercent = (int) v);
			}
			form.toggle("Clear all effects", "Removes every active effect first (like milk).", clearAll, v -> clearAll = v);
			String removed = remove.isEmpty() ? "None" : String.join(", ", remove.stream().map(SetupKit::effectName).toList());
			int x = form.x();
			int w = form.width();
			TextLabel removes = new TextLabel(x, form.y(), w - 70, 18, Component.literal("Removes: " + removed), COL_LABEL);
			removes.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
				"Takes away only these effects, e.g. poison like honey does.\nNow: " + removed)));
			ctx.add().accept(removes);
			ctx.add().accept(FormBuilder.severalDropdown(ctx.font(), x + w - 66, form.y(), 44, "Choose effects to remove",
				Choices.withTags(Choices.mobEffects(), ctx.registries(), Registries.MOB_EFFECT), "…", List.copyOf(remove), null, ids -> {
					remove.clear();
					remove.addAll(ids);
					ctx.rebuild().run();
				}).withTooltipText("Choose the effects to remove (e.g. poison, like honey)"));
			ctx.add().accept(new StyledButton(x + w - 18, form.y(), 18, 18, Component.literal("×"), () -> {
				remove.clear();
				ctx.rebuild().run();
			}, 0xFFF87171).withTooltipText("Remove none"));
			form.gap(22);
			if (withTeleport) {
				form.toggle("Random teleport", "Teleports the player to a random spot nearby (like a chorus fruit).", teleport, v -> {
					teleport = v;
					ctx.rebuild().run();
				});
				if (teleport) {
					form.number("Teleport range", "Diameter of the area in blocks (chorus fruit: 16).", teleportDiameter, 1, 512, 4, true,
						v -> teleportDiameter = (int) v);
				}
			}
		}
	}
}
