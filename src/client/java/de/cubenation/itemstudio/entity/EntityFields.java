package de.cubenation.itemstudio.entity;

import com.mojang.serialization.Codec;
import de.cubenation.itemstudio.editor.RegistrySearchList;
import de.cubenation.itemstudio.entity.EntityField.Choice;
import de.cubenation.itemstudio.entity.EntityField.Kind;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.InventoryPicker;
import de.cubenation.itemstudio.ui.ProfileForm;
import de.cubenation.itemstudio.ui.StyledButton;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.cow.MushroomCow;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.equine.Markings;
import net.minecraft.world.entity.animal.equine.Variant;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.panda.Panda;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The table of entity data fields the Entity Studio offers. Everything not listed here stays editable in the NBT
 * Studio. Keys were checked against the game's save code (Entity, LivingEntity, Mob, ArmorStand, ItemFrame,
 * Mannequin and the listed mobs).
 */
public final class EntityFields {
	public static final String GENERAL = "General";
	public static final String LIVING = "Living";
	public static final String MOB = "Mob";

	private static final Predicate<EntityProbe> ALL = p -> true;
	private static final Predicate<EntityProbe> IS_LIVING = p -> p.is(LivingEntity.class);
	private static final Predicate<EntityProbe> IS_MOB = p -> p.is(Mob.class);

	/** Keys the editor never stores: ignored by the game, or harmful (they move the entity or break placement). */
	private static final List<String> ALWAYS_STRIPPED = List.of("Pos", "Motion", "UUID", "Passengers");
	private static final Set<String> HANGING = Set.of("item_frame", "glow_item_frame", "painting");

	private static final ProfileForm MANNEQUIN_PROFILE = new ProfileForm();

	private EntityFields() {
	}

	public static final List<EntityField> ALL_FIELDS = build();

	/**
	 * The entity type the item spawns without data: the spawn egg's type, or the entity with the item's id (armor
	 * stand, item frames, painting, minecarts, boats). Null if the item spawns no entity.
	 */
	public static net.minecraft.world.entity.EntityType<?> impliedType(ItemStack stack) {
		if (stack.getItem() instanceof net.minecraft.world.item.SpawnEggItem) {
			return net.minecraft.world.item.SpawnEggItem.getType(stack);
		}
		if (stack.getItem() instanceof net.minecraft.world.item.CushionItem) {
			return net.minecraft.world.entity.EntityTypes.CUSHION;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
	}

	/**
	 * True for items that place their own entity and apply entity_data to it (checked in the game code: they call
	 * EntityType.createDefaultStackConfig): armor stand, item frames, painting, boats and rafts, minecarts, cushions.
	 * Their type is fixed; only spawn eggs can spawn any entity.
	 */
	public static boolean placesEntityItself(ItemStack stack) {
		var item = stack.getItem();
		return item instanceof net.minecraft.world.item.ArmorStandItem || item instanceof net.minecraft.world.item.HangingEntityItem
			|| item instanceof net.minecraft.world.item.BoatItem || item instanceof net.minecraft.world.item.MinecartItem
			|| item instanceof net.minecraft.world.item.CushionItem;
	}

	/** The mob in a mob bucket (cod_bucket → cod), or null. */
	public static net.minecraft.world.entity.EntityType<?> bucketType(ItemStack stack) {
		if (!(stack.getItem() instanceof net.minecraft.world.item.MobBucketItem)) return null;
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (!id.getPath().endsWith("_bucket")) return null;
		Identifier mob = Identifier.fromNamespaceAndPath(id.getNamespace(), id.getPath().substring(0, id.getPath().length() - "_bucket".length()));
		return BuiltInRegistries.ENTITY_TYPE.getOptional(mob).orElse(null);
	}

	/** Keys a mob takes over from bucket_entity_data when poured out (Bucketable.loadDefaultDataFromBucketTag). */
	public static final Set<String> BUCKET_KEYS = Set.of("NoAI", "Silent", "NoGravity", "Glowing", "Invulnerable", "Health", "PersistenceRequired");

	/** Removes keys that must not be in item entity data for this type. */
	public static CompoundTag clean(String typePath, CompoundTag tag) {
		CompoundTag out = tag.copy();
		ALWAYS_STRIPPED.forEach(out::remove);
		if (HANGING.contains(typePath)) {
			out.remove("block_pos");
			out.remove("Facing");
			out.remove("facing");
		}
		if ("armor_stand".equals(typePath)) {
			out.remove("Rotation");
		}
		return out;
	}

	/** Fields that apply to the probe's type, in table order. */
	public static List<EntityField> applicable(EntityProbe probe) {
		List<EntityField> out = new ArrayList<>();
		for (EntityField f : ALL_FIELDS) {
			if (f.applies().test(probe)) out.add(f);
		}
		return out;
	}

	/** Section names in display order for the given fields. */
	public static List<String> sections(List<EntityField> fields) {
		Set<String> out = new LinkedHashSet<>();
		fields.forEach(f -> out.add(f.section()));
		return new ArrayList<>(out);
	}

	private static List<EntityField> build() {
		List<EntityField> f = new ArrayList<>();

		// ---- General (every entity)
		f.add(text(GENERAL, "CustomName", "Name", "Name shown above the entity. The item's own name (custom_name) also names it; this one wins.", ALL));
		f.add(toggle(GENERAL, "CustomNameVisible", "Name always visible", "Show the name without looking at the entity.", ALL));
		f.add(toggle(GENERAL, "Glowing", "Glowing", "Outline visible through walls.", ALL));
		f.add(toggle(GENERAL, "Silent", "Silent", "Makes no sounds.", ALL));
		f.add(toggle(GENERAL, "NoGravity", "No gravity", "Floats where it is placed.", ALL));
		f.add(toggle(GENERAL, "Invulnerable", "Invulnerable", "Takes no damage except from players in creative mode and /kill.", ALL));
		f.add(toggle(GENERAL, "HasVisualFire", "Looks on fire", "Shows fire without burning.", ALL));
		f.add(custom(GENERAL, "Tags", "Scoreboard tags, for commands like @e[tag=…].", ALL, EntityFields::tags));
		f.add(choice(GENERAL, "Rotation", "Facing", "Direction the mob faces when spawned. Default: random.", IS_MOB, () -> List.of(
			new Choice("South", rotation(0)), new Choice("West", rotation(90)), new Choice("North", rotation(180)), new Choice("East", rotation(-90)))));

		// ---- Living
		f.add(number(LIVING, "Health", "Health", "Health when spawned (2 = one heart). Above the maximum only works with a higher Max health.", IS_LIVING, Kind.FLOAT, 0, 1024));
		f.add(custom(LIVING, "equipment", "Items the entity wears and holds.", EntityFields::hasSlots, EntityFields::equipment));
		f.add(custom(LIVING, "active_effects", "Status effects the entity spawns with.", IS_LIVING, EntityFields::effects));
		f.add(attribute("minecraft:scale", "Scale", "Size multiplier of the entity (1 = normal).", 0.0625, 16, IS_LIVING));
		f.add(attribute("minecraft:max_health", "Max health", "Maximum health (20 = ten hearts).", 1, 1024, IS_LIVING));
		f.add(attribute("minecraft:movement_speed", "Movement speed", "Walking speed (players: 0.1, zombie: 0.23).", 0, 2, IS_LIVING));
		f.add(attribute("minecraft:knockback_resistance", "Knockback resistance", "0 = normal, 1 = no knockback.", 0, 1, IS_LIVING));
		f.add(attribute("minecraft:attack_damage", "Attack damage", "Damage of the entity's attacks.", 0, 2048, p -> p.is(Mob.class) && hasDefaultAttribute(p, "minecraft:attack_damage")));

		// ---- Mob
		f.add(toggle(MOB, "NoAI", "No AI", "Doesn't move, look around or attack: a statue.", IS_MOB));
		f.add(toggle(MOB, "PersistenceRequired", "Never despawns", "Stays when no player is near.", IS_MOB));
		// the allay picks up items by its own rules and always saves false here
		f.add(toggle(MOB, "CanPickUpLoot", "Picks up items", "Picks up and wears items lying around.", IS_MOB.and(type("allay").negate())));
		f.add(toggle(MOB, "LeftHanded", "Left-handed", "Holds its main item in the left hand.", IS_MOB));
		f.add(custom(MOB, "Age", "Baby or adult. Default: as the game decides (eggs spawn adults, some mobs are sometimes babies).",
			p -> p.is(AgeableMob.class) || p.is(Zombie.class) || p.is(Piglin.class), EntityFields::age));

		// ---- Armor stand
		String stand = "Armor stand";
		Predicate<EntityProbe> isStand = type("armor_stand");
		f.add(toggle(stand, "Invisible", "Invisible", "Only the items it wears are visible.", isStand));
		f.add(toggle(stand, "Small", "Small", "Half size.", isStand));
		f.add(toggle(stand, "ShowArms", "Arms", "Shows the arms; needed to hold items in the hands.", isStand));
		f.add(toggle(stand, "NoBasePlate", "No base plate", "Hides the stone plate.", isStand));
		f.add(toggle(stand, "Marker", "Marker", "Tiny hitbox: can't be hit or interacted with.", isStand));
		f.add(custom(stand, "DisabledSlots", "Stops players from taking or adding the items it wears.", isStand, EntityFields::disabledSlots));
		f.add(custom(stand, "Pose", "Pose of head, body, arms and legs.", isStand, EntityFields::pose));

		// ---- Item frame
		String frame = "Item frame";
		Predicate<EntityProbe> isFrame = type("item_frame", "glow_item_frame");
		f.add(custom(frame, "Item", "Item shown in the frame.", isFrame, EntityFields::frameItem));
		f.add(choice(frame, "ItemRotation", "Item rotation", "Rotation of the item in 45° steps.", isFrame, () -> {
			List<Choice> out = new ArrayList<>();
			for (int i = 0; i < 8; i++) out.add(new Choice(i * 45 + "°", ByteTag.valueOf((byte) i)));
			return out;
		}));
		f.add(toggle(frame, "Invisible", "Invisible frame", "Only the item is visible.", isFrame));
		f.add(toggle(frame, "Fixed", "Fixed", "Can't be broken, rotated or emptied (except in creative mode).", isFrame));
		f.add(number(frame, "ItemDropChance", "Item drop chance", "Chance that the item drops when the frame breaks (0–1).", isFrame, Kind.FLOAT, 0, 1));

		// ---- Mannequin
		String man = "Mannequin";
		Predicate<EntityProbe> isMan = type("mannequin");
		f.add(custom(man, "profile", "Player whose skin the mannequin shows.", isMan, EntityFields::mannequinProfile));
		f.add(custom(man, "hidden_layers", "Parts of the skin's outer layer that are shown.", isMan, EntityFields::skinLayers));
		f.add(choice(man, "main_hand", "Main hand", "Which hand holds the main hand item.", isMan, () -> List.of(
			new Choice("Right", StringTag.valueOf("right")), new Choice("Left", StringTag.valueOf("left")))));
		f.add(choice(man, "pose", "Pose", "Body pose.", isMan, () -> List.of(
			new Choice("Standing", StringTag.valueOf("standing")), new Choice("Crouching", StringTag.valueOf("crouching")),
			new Choice("Swimming", StringTag.valueOf("swimming")), new Choice("Gliding", StringTag.valueOf("fall_flying")),
			new Choice("Sleeping", StringTag.valueOf("sleeping")))));
		f.add(toggle(man, "immovable", "Immovable", "Can't be pushed.", isMan));
		f.add(text(man, "description", "Description", "Text under the name (default: \"NPC\").", isMan));
		f.add(toggle(man, "hide_description", "Hide description", "Shows no text under the name.", isMan));

		// ---- Minecart (AbstractMinecart, MinecartTNT)
		String cart = "Minecart";
		Predicate<EntityProbe> isCart = p -> p.is(net.minecraft.world.entity.vehicle.minecart.AbstractMinecart.class);
		f.add(custom(cart, "DisplayState", "Block shown inside the minecart; any block works.", isCart, EntityFields::minecartBlock));
		f.add(choice(cart, "DisplayOffset", "Block height", "How high the block sits, in pixels. Only used with a custom block.", isCart, () -> {
			List<Choice> out = new ArrayList<>();
			for (int px : new int[]{-8, 0, 2, 4, 6, 8, 10, 12, 16, 24}) out.add(new Choice(px + " px" + (px == 6 ? " (normal)" : ""), IntTag.valueOf(px)));
			return out;
		}));
		f.add(number(cart, "fuse", "Lit fuse", "Ticks until it explodes after being placed (20 = 1 s). -1 = not lit, explodes only when activated.",
			type("tnt_minecart"), Kind.INT, -1, 2000));
		f.add(number(cart, "explosion_power", "Explosion power", "Strength of the explosion (normal: 4).", type("tnt_minecart"), Kind.FLOAT, 0, 128));

		// ---- Variants of popular mobs (section named after the mob)
		f.add(registry("variant", "Variant", "wolf", Registries.WOLF_VARIANT));
		f.add(registry("sound_variant", "Sounds", "wolf", Registries.WOLF_SOUND_VARIANT));
		f.add(choice("CollarColor", "Collar color", "wolf", dyes(false)));
		f.add(registry("variant", "Variant", "cat", Registries.CAT_VARIANT));
		f.add(registry("sound_variant", "Sounds", "cat", Registries.CAT_SOUND_VARIANT));
		f.add(choice("CollarColor", "Collar color", "cat", dyes(false)));
		f.add(registry("variant", "Variant", "pig", Registries.PIG_VARIANT));
		f.add(registry("sound_variant", "Sounds", "pig", Registries.PIG_SOUND_VARIANT));
		f.add(registry("variant", "Variant", "cow", Registries.COW_VARIANT));
		f.add(registry("sound_variant", "Sounds", "cow", Registries.COW_SOUND_VARIANT));
		f.add(registry("variant", "Variant", "chicken", Registries.CHICKEN_VARIANT));
		f.add(registry("sound_variant", "Sounds", "chicken", Registries.CHICKEN_SOUND_VARIANT));
		f.add(registry("variant", "Variant", "frog", Registries.FROG_VARIANT));
		f.add(registry("variant", "Variant", "zombie_nautilus", Registries.ZOMBIE_NAUTILUS_VARIANT));
		f.add(choice("Color", "Wool color", "sheep", dyes(false)));
		f.add(toggle(variantSection("sheep"), "Sheared", "Sheared", "Spawns without wool.", type("sheep")));
		f.add(custom(variantSection("horse"), "Variant", "Coat color and markings.", type("horse"), EntityFields::horseVariant));
		f.add(choice("Variant", "Color", "llama", codecChoices(Llama.Variant.LEGACY_CODEC, Llama.Variant.values())));
		f.add(number(variantSection("llama"), "Strength", "Strength", "Carrying strength (1–5): 3 × strength chest slots.", type("llama"), Kind.INT, 1, 5));
		f.add(choice("Variant", "Color", "trader_llama", codecChoices(Llama.Variant.LEGACY_CODEC, Llama.Variant.values())));
		f.add(choice("Variant", "Color", "parrot", codecChoices(Parrot.Variant.LEGACY_CODEC, Parrot.Variant.values())));
		f.add(choice("Variant", "Color", "axolotl", codecChoices(Axolotl.Variant.LEGACY_CODEC, Axolotl.Variant.values())));
		f.add(choice("RabbitType", "Type", "rabbit", codecChoices(Rabbit.Variant.LEGACY_CODEC, Rabbit.Variant.values())));
		f.add(choice("Type", "Type", "fox", codecChoices(Fox.Variant.CODEC, Fox.Variant.values())));
		f.add(choice("Type", "Type", "mooshroom", codecChoices(MushroomCow.Variant.CODEC, MushroomCow.Variant.values())));
		f.add(choice("MainGene", "Main gene", "panda", codecChoices(Panda.Gene.CODEC, Panda.Gene.values())));
		f.add(choice("HiddenGene", "Hidden gene", "panda", codecChoices(Panda.Gene.CODEC, Panda.Gene.values())));
		f.add(custom(variantSection("slime"), "Size", "Size (1 = smallest, vanilla spawns 1, 2 or 4).", type("slime", "magma_cube"), EntityFields::cubeSize));
		f.add(toggle(variantSection("creeper"), "powered", "Charged", "Charged creeper (bigger explosion).", type("creeper")));
		f.add(number(variantSection("creeper"), "Fuse", "Fuse (ticks)", "Ticks from hissing to explosion (default 30).", type("creeper"), Kind.SHORT, 0, 32767));
		f.add(number(variantSection("creeper"), "ExplosionRadius", "Explosion radius", "Explosion power (default 3).", type("creeper"), Kind.BYTE, 0, 127));
		f.add(registry("VillagerData.profession", "Profession", "villager", Registries.VILLAGER_PROFESSION));
		f.add(registry("VillagerData.type", "Biome type", "villager", Registries.VILLAGER_TYPE));
		f.add(number(variantSection("villager"), "VillagerData.level", "Level", "Trade level (1 = novice, 5 = master).", type("villager"), Kind.INT, 1, 5));
		f.add(registry("VillagerData.profession", "Profession", "zombie_villager", Registries.VILLAGER_PROFESSION));
		f.add(registry("VillagerData.type", "Biome type", "zombie_villager", Registries.VILLAGER_TYPE));
		f.add(choice("Color", "Color", "shulker", dyes(false)));
		f.add(toggle(variantSection("goat"), "HasLeftHorn", "Left horn", "Has its left horn.", type("goat")));
		f.add(toggle(variantSection("goat"), "HasRightHorn", "Right horn", "Has its right horn.", type("goat")));
		f.add(toggle(variantSection("goat"), "IsScreamingGoat", "Screaming goat", "Uses the screaming sounds.", type("goat")));
		f.add(toggle(variantSection("snow_golem"), "Pumpkin", "Pumpkin", "Wears its pumpkin.", type("snow_golem")));
		f.add(toggle(variantSection("iron_golem"), "PlayerCreated", "Built by a player", "Doesn't attack players.", type("iron_golem")));
		return f;
	}

	// ------------------------------------------------------------------ table helpers

	private static String variantSection(String typePath) {
		return Choices.pretty(typePath);
	}

	private static Predicate<EntityProbe> type(String... paths) {
		Set<String> set = Set.of(paths);
		return p -> {
			Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(p.type());
			return id != null && id.getNamespace().equals("minecraft") && set.contains(id.getPath());
		};
	}

	private static EntityField toggle(String section, String key, String label, String tip, Predicate<EntityProbe> applies) {
		return new EntityField(section, key, label, tip, applies, Kind.TOGGLE, null, 0, 1);
	}

	private static EntityField number(String section, String key, String label, String tip, Predicate<EntityProbe> applies, Kind kind, double min, double max) {
		return new EntityField(section, key, label, tip, applies, kind, null, min, max);
	}

	private static EntityField choice(String section, String key, String label, String tip, Predicate<EntityProbe> applies, Supplier<List<Choice>> choices) {
		return new EntityField(section, key, label, tip, applies, Kind.CHOICE, choices, 0, 0);
	}

	/** A choice in the section of one mob type. */
	private static EntityField choice(String key, String label, String typePath, Supplier<List<Choice>> choices) {
		return choice(variantSection(typePath), key, label, label + " of the " + Choices.pretty(typePath).toLowerCase(Locale.ROOT) + ". Default: random or as the game decides.",
			type(typePath), choices);
	}

	private static EntityField registry(String key, String label, String typePath, ResourceKey<? extends Registry<?>> registry) {
		return new EntityField(variantSection(typePath), key, label, label + ". Default: as the game decides (usually by biome).",
			type(typePath), Kind.REGISTRY, registry, 0, 0);
	}

	private static EntityField text(String section, String key, String label, String tip, Predicate<EntityProbe> applies) {
		return new EntityField(section, key, label, tip, applies, Kind.TEXT, null, 0, 0);
	}

	private static EntityField custom(String section, String key, String tip, Predicate<EntityProbe> applies, EntityField.Custom builder) {
		return new EntityField(section, key, key, tip, applies, Kind.CUSTOM, builder, 0, 0);
	}

	private static Tag rotation(float yaw) {
		ListTag list = new ListTag();
		list.add(FloatTag.valueOf(yaw));
		list.add(FloatTag.valueOf(0f));
		return list;
	}

	/** Choices from a vanilla codec, so the stored form (name or legacy number) is always the game's own. */
	private static <E> Supplier<List<Choice>> codecChoices(Codec<E> codec, E[] values) {
		return () -> {
			List<Choice> out = new ArrayList<>();
			for (E v : values) {
				codec.encodeStart(NbtOps.INSTANCE, v).result().ifPresent(tag -> out.add(new Choice(nameOf(v), tag)));
			}
			return out;
		};
	}

	private static Supplier<List<Choice>> dyes(boolean unused) {
		return codecChoices(DyeColor.LEGACY_ID_CODEC, DyeColor.values());
	}

	private static String nameOf(Object v) {
		String raw = v instanceof StringRepresentable s ? s.getSerializedName() : v.toString().toLowerCase(Locale.ROOT);
		return Choices.pretty(raw);
	}

	// ------------------------------------------------------------------ attributes (base values)

	private static EntityField attribute(String id, String label, String tip, double min, double max, Predicate<EntityProbe> applies) {
		return custom(LIVING, label, tip, applies, (form, edit, changed, rebuild) ->
			form.number(label, tip, attributeBase(edit, id), min, max, max <= 2 ? 0.01 : 1, false, v -> {
				setAttributeBase(edit, id, v);
				changed.run();
			}));
	}

	private static boolean hasDefaultAttribute(EntityProbe probe, String id) {
		return findAttribute(probe.defaults().get("attributes"), id) != null;
	}

	private static CompoundTag findAttribute(Tag list, String id) {
		if (list instanceof ListTag l) {
			for (Tag t : l) {
				if (t instanceof CompoundTag c && id.equals(c.getString("id").orElse(""))) return c;
			}
		}
		return null;
	}

	private static double defaultBase(EntityEdit edit, String id) {
		CompoundTag d = findAttribute(edit.probe().defaults().get("attributes"), id);
		if (d != null) return d.getDouble("base").orElse(0.0);
		Attribute a = BuiltInRegistries.ATTRIBUTE.getValue(Identifier.parse(id));
		return a == null ? 0 : a.getDefaultValue();
	}

	private static double attributeBase(EntityEdit edit, String id) {
		CompoundTag c = findAttribute(edit.data().get("attributes"), id);
		return c != null ? c.getDouble("base").orElse(0.0) : defaultBase(edit, id);
	}

	private static void setAttributeBase(EntityEdit edit, String id, double value) {
		ListTag list = edit.data().get("attributes") instanceof ListTag l ? l : new ListTag();
		CompoundTag entry = findAttribute(list, id);
		if (Math.abs(value - defaultBase(edit, id)) < 1e-9) {
			if (entry != null) list.remove(entry);
		} else {
			if (entry == null) {
				entry = new CompoundTag();
				entry.putString("id", id);
				list.add(entry);
			}
			entry.put("base", DoubleTag.valueOf(value));
		}
		if (list.isEmpty()) edit.data().remove("attributes");
		else edit.data().put("attributes", list);
	}

	// ------------------------------------------------------------------ custom rows

	private static void tags(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		List<String> current = new ArrayList<>();
		if (edit.stored("Tags") instanceof ListTag l) l.forEach(t -> t.asString().ifPresent(current::add));
		form.text("Tags", "Scoreboard tags, separated by commas. Commands select them with @e[tag=…].",
			String.join(", ", current), "tag1, tag2", 1024, v -> {
				ListTag list = new ListTag();
				for (String part : v.split(",")) {
					String t = part.trim();
					if (!t.isEmpty()) list.add(StringTag.valueOf(t));
				}
				if (list.isEmpty()) edit.remove("Tags");
				else edit.put("Tags", list);
				changed.run();
			});
	}

	private static void age(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		boolean ageable = edit.probe().is(AgeableMob.class);
		List<RegistrySearchList.Entry> opts = new ArrayList<>();
		opts.add(RegistrySearchList.Entry.of("", "Default"));
		opts.add(RegistrySearchList.Entry.of("baby", ageable ? "Baby (stays a baby)" : "Baby"));
		if (ageable) opts.add(RegistrySearchList.Entry.of("baby_grows", "Baby (grows up)"));
		opts.add(RegistrySearchList.Entry.of("adult", "Adult"));
		String sel;
		if (ageable) {
			int age = edit.stored("Age") instanceof NumericTag n ? n.intValue() : 0;
			boolean locked = edit.stored("AgeLocked") instanceof NumericTag n && n.intValue() != 0;
			sel = !edit.has("Age") ? "" : age < 0 ? (locked ? "baby" : "baby_grows") : "adult";
		} else {
			sel = !edit.has("IsBaby") ? "" : ((NumericTag) edit.stored("IsBaby")).intValue() != 0 ? "baby" : "adult";
		}
		String shown = opts.stream().filter(e -> e.id().equals(sel)).findFirst().map(RegistrySearchList.Entry::displayName).orElse("Default");
		form.dropdown("Age", "Baby or adult. Default: as the game decides (eggs spawn adults, some mobs are sometimes babies).",
			opts, sel, shown, false, e -> {
				edit.remove("Age");
				edit.remove("AgeLocked");
				edit.remove("IsBaby");
				if (ageable) {
					switch (e.id()) {
						case "baby" -> { edit.put("Age", IntTag.valueOf(-24000)); edit.put("AgeLocked", ByteTag.valueOf(true)); }
						case "baby_grows" -> edit.put("Age", IntTag.valueOf(-24000));
						case "adult" -> edit.put("Age", IntTag.valueOf(0));
						default -> { }
					}
				} else if (!e.id().isEmpty()) {
					edit.put("IsBaby", ByteTag.valueOf(e.id().startsWith("baby")));
				}
				rebuild.run();
			});
	}

	private static void cubeSize(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		// stored 0-based
		int stored = edit.stored("Size") instanceof NumericTag n ? n.intValue() + 1 : 0;
		form.number("Size", "Size (1 = smallest; vanilla spawns 1, 2 or 4). 0 = random.", stored, 0, 127, 1, true, v -> {
			if (v < 1) edit.remove("Size");
			else edit.put("Size", IntTag.valueOf((int) v - 1));
			changed.run();
		});
	}

	private static void horseVariant(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		boolean set = edit.has("Variant");
		int v = set ? ((NumericTag) edit.stored("Variant")).intValue() : 0;
		Variant color = Variant.byId(v & 0xFF);
		Markings markings = Markings.byId((v >> 8) & 0xFF);
		List<RegistrySearchList.Entry> colors = new ArrayList<>();
		colors.add(RegistrySearchList.Entry.of("", "Random"));
		for (Variant c : Variant.values()) colors.add(RegistrySearchList.Entry.of(Integer.toString(c.getId()), nameOf(c)));
		List<RegistrySearchList.Entry> marks = new ArrayList<>();
		for (Markings m : Markings.values()) marks.add(RegistrySearchList.Entry.of(Integer.toString(m.getId()), Choices.pretty(m.name().toLowerCase(Locale.ROOT))));
		form.dropdown("Coat", "Coat color. Random = as the game decides.", colors, set ? Integer.toString(color.getId()) : "",
			set ? nameOf(color) : "Random", false, e -> {
				if (e.id().isEmpty()) edit.remove("Variant");
				else edit.put("Variant", IntTag.valueOf(Integer.parseInt(e.id()) | (markings.getId() << 8)));
				rebuild.run();
			});
		if (set) {
			form.dropdown("Markings", "White patches on the coat.", marks, Integer.toString(markings.getId()),
				Choices.pretty(markings.name().toLowerCase(Locale.ROOT)), false, e -> {
					edit.put("Variant", IntTag.valueOf(color.getId() | (Integer.parseInt(e.id()) << 8)));
					rebuild.run();
				});
		}
	}

	private static final int LOCK_ALL = 0x3F3F3F;
	private static final int LOCK_TAKE = 0x3F00;
	private static final int LOCK_PUT = 0x3F0000;

	private static void disabledSlots(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		int v = edit.stored("DisabledSlots") instanceof NumericTag n ? n.intValue() : 0;
		List<RegistrySearchList.Entry> opts = new ArrayList<>(List.of(
			RegistrySearchList.Entry.of("0", "Free (players can swap items)"),
			RegistrySearchList.Entry.of(Integer.toString(LOCK_ALL), "Locked (no taking, no adding)"),
			RegistrySearchList.Entry.of(Integer.toString(LOCK_TAKE), "Can't take items out"),
			RegistrySearchList.Entry.of(Integer.toString(LOCK_PUT), "Can't put items in")));
		String sel = Integer.toString(v);
		String shown = opts.stream().filter(e -> e.id().equals(sel)).findFirst().map(RegistrySearchList.Entry::displayName)
			.orElse("Custom (" + v + ")");
		form.dropdown("Slots", "Stops players from taking or adding the items it wears (all slots).", opts, sel, shown, false, e -> {
			int n = Integer.parseInt(e.id());
			if (n == 0) edit.remove("DisabledSlots");
			else edit.put("DisabledSlots", IntTag.valueOf(n));
			rebuild.run();
		});
	}

	/** Armor stand poses as {Head, Body, LeftArm, RightArm, LeftLeg, RightLeg} in degrees [x, y, z]. */
	public static final String[] PARTS = {"Head", "Body", "LeftArm", "RightArm", "LeftLeg", "RightLeg"};
	public static final float[][] DEFAULT_POSE = {{0, 0, 0}, {0, 0, 0}, {-10, 0, -10}, {-15, 0, 10}, {-1, 0, -1}, {1, 0, 1}};
	public static final List<String> POSE_NAMES = List.of("Zero", "Wave", "Point", "Walk", "Arms forward", "Salute");
	public static final float[][][] POSES = {
		{{0, 0, 0}, {0, 0, 0}, {0, 0, 0}, {0, 0, 0}, {0, 0, 0}, {0, 0, 0}},
		{{0, 0, 0}, {0, 0, 0}, {-10, 0, -10}, {-160, 0, 20}, {-1, 0, -1}, {1, 0, 1}},
		{{0, -20, 0}, {0, 0, 0}, {-10, 0, -10}, {-90, -20, 0}, {-1, 0, -1}, {1, 0, 1}},
		{{0, 0, 0}, {0, 0, 0}, {25, 0, -5}, {-25, 0, 5}, {-25, 0, 0}, {25, 0, 0}},
		{{0, 0, 0}, {0, 0, 0}, {-90, 0, 0}, {-90, 0, 0}, {-1, 0, -1}, {1, 0, 1}},
		{{0, 0, 0}, {0, 0, 0}, {-10, 0, -10}, {-125, -45, 0}, {-1, 0, -1}, {1, 0, 1}},
	};

	public static CompoundTag poseTag(float[][] pose) {
		CompoundTag c = new CompoundTag();
		for (int i = 0; i < PARTS.length; i++) {
			ListTag l = new ListTag();
			for (float v : pose[i]) l.add(FloatTag.valueOf(v));
			c.put(PARTS[i], l);
		}
		return c;
	}

	private static void pose(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		List<RegistrySearchList.Entry> opts = new ArrayList<>();
		opts.add(RegistrySearchList.Entry.of("", "Default"));
		for (int i = 0; i < POSE_NAMES.size(); i++) opts.add(RegistrySearchList.Entry.of(Integer.toString(i), POSE_NAMES.get(i)));
		String sel = "";
		String shown = "Default";
		if (edit.stored("Pose") instanceof CompoundTag current) {
			shown = "Custom";
			for (int i = 0; i < POSES.length; i++) {
				if (poseTag(POSES[i]).equals(current)) {
					sel = Integer.toString(i);
					shown = POSE_NAMES.get(i);
				}
			}
		}
		form.dropdown("Pose", "Preset pose for head, body, arms and legs. Turn on Arms to see the arm poses.", opts, sel, shown, false, e -> {
			if (e.id().isEmpty()) edit.remove("Pose");
			else edit.put("Pose", poseTag(POSES[Integer.parseInt(e.id())]));
			rebuild.run();
		});
		form.button("✦ Pose Studio…", "Turn head, body, arms and legs with sliders, with a live preview", 0xFFA78BFA, () -> {
			net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
			mc.gui.setScreen(new de.cubenation.itemstudio.ui.PoseScreen(mc.gui.screen(), edit, rebuild));
		});
	}

	private static void minecartBlock(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		// block states go through the game's codec: their key names changed in 26.3 (Name -> id)
		Tag stored = edit.stored("DisplayState");
		String current = stored == null ? "" : net.minecraft.world.level.block.state.BlockState.CODEC.parse(NbtOps.INSTANCE, stored).result()
			.map(state -> BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString()).orElse("");
		List<RegistrySearchList.Entry> opts = new ArrayList<>();
		opts.add(RegistrySearchList.Entry.of("", "Default"));
		opts.addAll(Choices.blocks());
		form.dropdown("Block inside", "Block shown inside the minecart; any block works. Default: the minecart's own (chest, hopper, …).",
			opts, current, current.isEmpty() ? "Default" : Choices.pretty(Choices.shortId(current)), true, e -> {
				if (e.id().isEmpty()) {
					edit.remove("DisplayState");
				} else {
					Identifier blockId = Identifier.tryParse(e.id());
					if (blockId != null) {
						net.minecraft.world.level.block.state.BlockState.CODEC.encodeStart(NbtOps.INSTANCE,
								BuiltInRegistries.BLOCK.getValue(blockId).defaultBlockState()).result()
							.ifPresent(tag -> edit.put("DisplayState", tag));
					}
				}
				rebuild.run();
			});
	}

	private static void frameItem(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		ItemStack current = edit.stored("Item") instanceof CompoundTag c
			? ItemStack.CODEC.parse(edit.registries().createSerializationContext(NbtOps.INSTANCE), c).result().orElse(ItemStack.EMPTY)
			: ItemStack.EMPTY;
		String shown = current.isEmpty() ? "Empty" : current.getHoverName().getString();
		form.dropdown("Item", "Item shown in the frame.", Choices.items(),
			current.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(current.getItem()).toString(), shown, false, e -> {
				Identifier id = Identifier.tryParse(e.id());
				if (id != null) setFrameItem(edit, new ItemStack(BuiltInRegistries.ITEM.getValue(id)));
				rebuild.run();
			});
		int x = form.x();
		int w = form.width();
		int half = (w - 4) / 2;
		if (InventoryPicker.available()) {
			form.adder().accept(new StyledButton(x, form.y(), half, 18, Component.literal("From inventory…"), () ->
				InventoryPicker.open(picked -> {
					setFrameItem(edit, picked.copyWithCount(1));
					rebuild.run();
				}), 0xFF4ADE80).withTooltipText("Use an item from your inventory, with all its components"));
		}
		form.adder().accept(new StyledButton(x + half + 4, form.y(), w - half - 4, 18, Component.literal("Empty"), () -> {
			edit.remove("Item");
			rebuild.run();
		}, 0xFFF87171).withTooltipText("No item in the frame"));
		form.gap(22);
	}

	private static void setFrameItem(EntityEdit edit, ItemStack stack) {
		if (stack.isEmpty()) {
			edit.remove("Item");
			return;
		}
		ItemStack.CODEC.encodeStart(edit.registries().createSerializationContext(NbtOps.INSTANCE), stack).result()
			.ifPresent(tag -> edit.put("Item", tag));
	}

	private static void mannequinProfile(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		CompoundTag tag;
		Tag stored = edit.stored("profile");
		if (stored instanceof CompoundTag c) {
			tag = c.copy();
		} else {
			tag = new CompoundTag();
			if (stored instanceof StringTag s) tag.putString("name", s.value());
		}
		MANNEQUIN_PROFILE.build(form, form.font(), form.adder(), edit.registries(), tag, (updated, rb) -> {
			if (updated.isEmpty()) edit.remove("profile");
			else edit.put("profile", updated.copy());
			if (rb) rebuild.run();
			else changed.run();
		});
		form.heading("Look");
	}

	private static final String[] LAYERS = {"hat", "jacket", "left_sleeve", "right_sleeve", "left_pants_leg", "right_pants_leg", "cape"};

	private static void skinLayers(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		Set<String> hidden = new LinkedHashSet<>();
		if (edit.stored("hidden_layers") instanceof ListTag l) l.forEach(t -> t.asString().ifPresent(hidden::add));
		for (String layer : LAYERS) {
			form.toggle("Show " + Choices.pretty(layer).toLowerCase(Locale.ROOT), "Outer skin layer: " + Choices.pretty(layer) + ".",
				!hidden.contains(layer), v -> {
					if (v) hidden.remove(layer);
					else hidden.add(layer);
					ListTag list = new ListTag();
					for (String h : LAYERS) {
						if (hidden.contains(h)) list.add(StringTag.valueOf(h));
					}
					if (list.isEmpty()) edit.remove("hidden_layers");
					else edit.put("hidden_layers", list);
					changed.run();
				});
		}
	}

	private static boolean hasSlots(EntityProbe p) {
		for (net.minecraft.world.entity.EquipmentSlot s : net.minecraft.world.entity.EquipmentSlot.values()) {
			if (p.canUseSlot(s)) return true;
		}
		return false;
	}

	private static void equipment(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		int n = edit.stored("equipment") instanceof CompoundTag c ? c.size() : 0;
		boolean stand = type("armor_stand").test(edit.probe());
		form.valueButton("Equipment", "Items it wears and holds" + (stand ? ", and which slots players may change." : ", with drop chances."),
			n == 0 ? "None — click to add" : n + " item" + (n == 1 ? "" : "s"), 0xFF38BDF8, () -> {
				net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
				mc.gui.setScreen(new de.cubenation.itemstudio.ui.EquipmentScreen(mc.gui.screen(), edit, stand, updated -> {
					for (String key : List.of("equipment", "drop_chances", "DisabledSlots")) {
						Tag t = updated.get(key);
						if (t == null) edit.data().remove(key);
						else edit.data().put(key, t.copy());
					}
					rebuild.run();
				}));
			});
	}

	private static final Codec<List<net.minecraft.world.effect.MobEffectInstance>> EFFECTS = net.minecraft.world.effect.MobEffectInstance.CODEC.listOf();

	private static void effects(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		var ops = edit.registries().createSerializationContext(NbtOps.INSTANCE);
		List<net.minecraft.world.effect.MobEffectInstance> current = edit.stored("active_effects") instanceof ListTag l
			? EFFECTS.parse(ops, l).result().orElse(List.of()) : List.of();
		form.valueButton("Effects", "Status effects it has when spawned (duration counts from the spawn).",
			current.isEmpty() ? "None — click to add" : current.size() + " effect" + (current.size() == 1 ? "" : "s"), 0xFF38BDF8, () -> {
				net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
				mc.gui.setScreen(de.cubenation.itemstudio.ui.PotionStudioScreen.forEffects(mc.gui.screen(), "Effects", current, updated -> {
					if (updated.isEmpty()) edit.remove("active_effects");
					else EFFECTS.encodeStart(ops, updated).result().ifPresent(t -> edit.put("active_effects", t));
					rebuild.run();
				}));
			});
	}

	/** Display text for a stored component, for buttons. */
	public static String plainText(EntityEdit edit, String key) {
		Tag t = edit.stored(key);
		if (t == null) return "";
		return net.minecraft.network.chat.ComponentSerialization.CODEC
			.parse(edit.registries().createSerializationContext(NbtOps.INSTANCE), t).result().map(Component::getString).orElse("");
	}

	public static Function<Component, Tag> componentEncoder(EntityEdit edit) {
		return c -> net.minecraft.network.chat.ComponentSerialization.CODEC
			.encodeStart(edit.registries().createSerializationContext(NbtOps.INSTANCE), c).result().orElse(null);
	}
}
