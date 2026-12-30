package de.cubenation.itemstudio.entity;

import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
import de.cubenation.itemstudio.editor.RegistrySearchList;
import de.cubenation.itemstudio.entity.EntityField.Choice;
import de.cubenation.itemstudio.entity.EntityField.Kind;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.ProfileForm;
import de.cubenation.itemstudio.ui.StyledButton;
import net.minecraft.client.gui.components.EditBox;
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
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.cow.MushroomCow;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.equine.Markings;
import net.minecraft.world.entity.animal.equine.Variant;
import net.minecraft.world.entity.animal.fish.Salmon;
import net.minecraft.world.entity.animal.fish.TropicalFish;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.panda.Panda;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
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
	public static final String DISPLAY = "Display";
	public static final String TRANSFORM = "Transform";
	public static final String LOOK = "Effects";

	private static final Predicate<EntityProbe> ALL = p -> true;
	private static final Predicate<EntityProbe> IS_LIVING = p -> p.is(LivingEntity.class);
	private static final Predicate<EntityProbe> IS_MOB = p -> p.is(Mob.class);

	/** Keys the editor never stores: ignored by the game, or harmful (they move the entity or break placement). */
	private static final List<String> ALWAYS_STRIPPED = List.of("Pos", "Motion", "UUID", "Passengers");
	private static final Set<String> HANGING = Set.of("item_frame", "glow_item_frame", "painting");

	private static final ProfileForm MANNEQUIN_PROFILE = new ProfileForm();

	private EntityFields() {
	}

	/** For switches the game sets by itself when spawning: here "no" has to be stored as well. Has to stand before the table. */
	private static final Supplier<List<Choice>> NO_YES = () -> List.of(new Choice("No", ByteTag.valueOf(false)), new Choice("Yes", ByteTag.valueOf(true)));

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
		f.add(custom(GENERAL, "Team", "Scoreboard team: color of the outline and name, collision, friendly fire.", ALL, EntityFields::team));
		f.add(choice(GENERAL, "Rotation", "Facing", "Direction it faces when spawned. Default: random.", IS_MOB.or(p -> p.is(Display.class)).or(type("mannequin")), () -> List.of(
			new Choice("South", rotation(0)), new Choice("West", rotation(90)), new Choice("North", rotation(180)), new Choice("East", rotation(-90)))));

		// ---- Living
		f.add(number(LIVING, "Health", "Health", "Health when spawned (2 = one heart). Above the maximum only works with a higher Max health.", IS_LIVING, Kind.FLOAT, 0, 1024));
		f.add(custom(LIVING, "equipment", "Items the entity wears and holds.", EntityFields::hasSlots, EntityFields::equipment));
		f.add(custom(LIVING, "active_effects", "Status effects the entity spawns with.", IS_LIVING, EntityFields::effects));
		f.add(attribute("minecraft:scale", "Scale", "Size multiplier of the entity (1 = normal).", 0.0625, 16, IS_LIVING));
		f.add(attribute("minecraft:max_health", "Max health", "Maximum health (20 = ten hearts).", 1, 1024, IS_LIVING));
		f.add(attribute("minecraft:movement_speed", "Movement speed", "Walking speed (players: 0.1, zombie: 0.23).", 0, 2, IS_LIVING));
		f.add(attribute("minecraft:knockback_resistance", "Knockback resistance", "0 = normal, 1 = no knockback.", 0, 1, IS_LIVING));
		f.add(attribute("minecraft:attack_damage", "Attack damage", "Damage of the entity's attacks.", 0, 2048, p -> p.is(Mob.class) && p.attribute("minecraft:attack_damage") != null));

		// ---- Mob
		f.add(toggle(MOB, "NoAI", "No AI", "Doesn't move, look around or attack: a statue.", IS_MOB));
		f.add(toggle(MOB, "PersistenceRequired", "Never despawns", "Stays when no player is near.", IS_MOB));
		// the allay and the pillager set it themselves
		f.add(choice(MOB, "CanPickUpLoot", "Can pick up loot", "Picks up and wears items lying around. Default: some mobs do, some at random.", IS_MOB.and(type("allay", "pillager").negate()), NO_YES));
		f.add(choice(MOB, "LeftHanded", "Left handed", "Holds its main item in the left hand. Default: 1 in 20.", IS_MOB, NO_YES));
		f.add(custom(MOB, "DeathLootTable", "What it drops when it dies.", IS_MOB, EntityFields::deathLoot));
		f.add(custom(MOB, "Age", "Baby or adult. Default: as the game decides (eggs spawn adults, some mobs are sometimes babies).",
			IS_MOB.and(p -> p.defaults().contains("Age") || p.defaults().contains("IsBaby")).and(type("tadpole").negate()), EntityFields::age));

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
		f.add(custom(frame, "Item", "Item shown in the frame.", isFrame, itemField("Item", "Item shown in the frame (one item; it keeps all its components).")));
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
		f.add(custom(cart, "DisplayState", "Block shown inside the minecart; any block works.", isCart, blockField("DisplayState", "Block inside", "Block shown inside the minecart; any block works. Default: the minecart's own (chest, hopper, …).")));
		f.add(choice(cart, "DisplayOffset", "Block height", "How high the block sits, in pixels. Only used with a custom block.", isCart, () -> {
			List<Choice> out = new ArrayList<>();
			for (int px : new int[]{-8, 0, 2, 4, 6, 8, 10, 12, 16, 24}) out.add(new Choice(px + " px" + (px == 6 ? " (normal)" : ""), IntTag.valueOf(px)));
			return out;
		}));
		f.add(number(cart, "fuse", "Lit fuse", "Ticks until it explodes after being placed (20 = 1 s). -1 = not lit, explodes only when activated.",
			type("tnt_minecart"), Kind.INT, -1, 2000));
		f.add(number(cart, "explosion_power", "Explosion power", "Strength of the explosion (normal: 4).", type("tnt_minecart"), Kind.FLOAT, 0, 128));

		f.add(custom("Contents", "Items", "Items inside.", p -> p.containerSize() > 0, EntityFields::vehicleContents));
		f.add(custom("Contents", "LootTable", "Filled when it is opened for the first time.", p -> p.containerSize() > 0, EntityFields::vehicleLoot));

		// ---- Displays (Display and its three kinds)
		Predicate<EntityProbe> isDisplay = p -> p.is(Display.class);
		Predicate<EntityProbe> isText = p -> p.is(Display.TextDisplay.class);
		f.add(custom(DISPLAY, "block_state", "Block that is shown; any block works.", p -> p.is(Display.BlockDisplay.class),
			blockField("block_state", "Block", "Block that is shown; any block works. Without one nothing is visible.")));
		f.add(custom(DISPLAY, "item", "Item that is shown.", p -> p.is(Display.ItemDisplay.class),
			itemField("item", "Item that is shown (it keeps all its components). Without one nothing is visible.")));
		f.add(choice(DISPLAY, "item_display", "Shown like", "How the item is held: like in an item frame, on the ground, in a hand …", p -> p.is(Display.ItemDisplay.class),
			codecChoices(ItemDisplayContext.CODEC, ItemDisplayContext.values())));
		f.add(text(DISPLAY, "text", "Text", "Text that is shown, also with several lines.", isText));
		f.add(choice(DISPLAY, "alignment", "Alignment", "Where lines of different length start.", isText, codecChoices(Display.TextDisplay.Align.CODEC, Display.TextDisplay.Align.values())));
		f.add(number(DISPLAY, "line_width", "Line width", "Longer lines are wrapped, in pixels of the font (normal: 200).", isText, Kind.INT, 1, 10000));
		f.add(custom(DISPLAY, "background", "Box behind the text.", isText, EntityFields::textBackground));
		f.add(toggle(DISPLAY, "default_background", "Chat background", "Uses the background each player has set for the chat instead of the one above.", isText));
		f.add(custom(DISPLAY, "text_opacity", "How solid the text is.", isText, EntityFields::textOpacity));
		f.add(toggle(DISPLAY, "shadow", "Text shadow", "Shadow like in the chat.", isText));
		f.add(toggle(DISPLAY, "see_through", "See through walls", "The text is visible through blocks.", isText));
		f.add(choice(TRANSFORM, "billboard", "Turns to player", "Whether it always faces whoever looks at it. Default: no.", isDisplay, () -> List.of(
			new Choice("No", StringTag.valueOf("fixed")), new Choice("Fully", StringTag.valueOf("center")),
			new Choice("Left and right", StringTag.valueOf("vertical")), new Choice("Up and down", StringTag.valueOf("horizontal")))));
		f.add(custom(TRANSFORM, "transformation", "Size, rotation and offset.", isDisplay, EntityFields::displayTransformation));
		f.add(choice(LOOK, "brightness", "Light", "Default: as bright as its surroundings.", isDisplay, () -> List.of(
			new Choice("Always bright", light(15)), new Choice("Dim", light(7)), new Choice("Dark", light(0)))));
		f.add(custom(LOOK, "glow_color_override", "Color of the outline.", isDisplay, EntityFields::glowColor));
		f.add(number(LOOK, "view_range", "View range", "How far away it is visible (1 = normal, 2 = twice as far).", isDisplay, Kind.FLOAT, 0, 128));
		f.add(number(LOOK, "shadow_radius", "Shadow size", "Radius of the shadow on the ground (0 = none).", isDisplay, Kind.FLOAT, 0, 64));
		f.add(number(LOOK, "shadow_strength", "Shadow strength", "How dark the shadow is (1 = normal).", isDisplay, Kind.FLOAT, 0, 64));
		f.add(number(LOOK, "teleport_duration", "Smooth teleport", "Ticks it glides to a new place when a command teleports it (0 = jumps, 20 = 1 s).", isDisplay, Kind.INT, 0, 59));
		f.add(number(LOOK, "interpolation_duration", "Smooth changes", "Ticks a later change of size, rotation or colors by command takes (0 = at once, 20 = 1 s).", isDisplay, Kind.INT, 0, 72000));

		// ---- Interaction
		String inter = "Interaction";
		f.add(number(inter, "width", "Width", "Width of the invisible hitbox in blocks.", type("interaction"), Kind.FLOAT, 0, 64));
		f.add(number(inter, "height", "Height", "Height of the invisible hitbox in blocks.", type("interaction"), Kind.FLOAT, 0, 64));
		f.add(toggle(inter, "response", "Hand swings", "The player's hand swings when clicking it.", type("interaction")));

		// ---- TNT
		String tnt = "Primed TNT";
		f.add(custom(tnt, "block_state", "Block the TNT looks like.", type("tnt"), blockField("block_state", "Looks like", "Any block. Default: TNT.")));
		f.add(number(tnt, "fuse", "Fuse (ticks)", "Ticks until it explodes (20 = 1 s, normal: 80).", type("tnt"), Kind.SHORT, 0, 32767));
		f.add(number(tnt, "explosion_power", "Explosion power", "Strength of the explosion (normal: 4).", type("tnt"), Kind.FLOAT, 0, 128));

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
		f.add(registry("variant", "Variant", "zombie_nautilus", Registries.ZOMBIE_NAUTILUS_VARIANT, "Warm has corals."));
		f.add(choice("Color", "Wool color", "sheep", dyes(false)));
		f.add(toggle(variantSection("sheep"), "Sheared", "Sheared", "Spawns without wool.", type("sheep")));
		f.add(custom(variantSection("horse"), "Variant", "Coat color and markings.", type("horse"), EntityFields::horseVariant));
		f.add(choice("Variant", "Color", "llama", codecChoices(Llama.Variant.LEGACY_CODEC, Llama.Variant.values())));
		f.add(number(variantSection("llama"), "Strength", "Strength", "Slots of its chest: 3 × strength. Does nothing without a chest.", type("llama"), Kind.INT, 1, 5));
		f.add(choice("Variant", "Color", "trader_llama", codecChoices(Llama.Variant.LEGACY_CODEC, Llama.Variant.values())));
		f.add(choice("Variant", "Color", "parrot", codecChoices(Parrot.Variant.LEGACY_CODEC, Parrot.Variant.values())));
		f.add(choice("Variant", "Color", "axolotl", codecChoices(Axolotl.Variant.LEGACY_CODEC, Axolotl.Variant.values())));
		f.add(choice("RabbitType", "Type", "rabbit", "Color of the rabbit. Evil is the killer bunny: it attacks players.", codecChoices(Rabbit.Variant.LEGACY_CODEC, Rabbit.Variant.values())));
		f.add(choice("Type", "Type", "fox", "Red or snow fox.", codecChoices(Fox.Variant.CODEC, Fox.Variant.values())));
		f.add(choice("Type", "Type", "mooshroom", "Red or brown mooshroom.", codecChoices(MushroomCow.Variant.CODEC, MushroomCow.Variant.values())));
		f.add(choice("MainGene", "Main gene", "panda", "Decides look and character. Weak and brown only show if both genes are the same.", codecChoices(Panda.Gene.CODEC, Panda.Gene.values())));
		f.add(choice("HiddenGene", "Hidden gene", "panda", "Passed on to cubs. Weak and brown only show if both genes are the same.", codecChoices(Panda.Gene.CODEC, Panda.Gene.values())));
		f.add(custom(variantSection("slime"), "Size", "Size (1 = smallest, vanilla spawns 1, 2 or 4).", type("slime", "magma_cube"), EntityFields::cubeSize));
		f.add(toggle(variantSection("creeper"), "powered", "Charged", "Charged creeper (bigger explosion).", type("creeper")));
		f.add(number(variantSection("creeper"), "Fuse", "Fuse (ticks)", "Ticks from hissing to explosion (default 30).", type("creeper"), Kind.SHORT, 0, 32767));
		f.add(number(variantSection("creeper"), "ExplosionRadius", "Explosion radius", "Explosion power (default 3).", type("creeper"), Kind.BYTE, 0, 127));
		f.add(registry("VillagerData.profession", "Profession", "villager", Registries.VILLAGER_PROFESSION, "Keeps it also without a workstation (stores Xp 1 with it)."));
		f.add(registry("VillagerData.type", "Biome type", "villager", Registries.VILLAGER_TYPE));
		f.add(number(variantSection("villager"), "VillagerData.level", "Level", "Trade level (1 = novice, 5 = master).", type("villager"), Kind.INT, 1, 5));
		f.add(registry("VillagerData.profession", "Profession", "zombie_villager", Registries.VILLAGER_PROFESSION));
		f.add(registry("VillagerData.type", "Biome type", "zombie_villager", Registries.VILLAGER_TYPE));
		f.add(choice("Color", "Color", "shulker", dyes(true)));
		f.add(choice("type", "Size", "salmon", codecChoices(Salmon.Variant.CODEC, Salmon.Variant.values())));
		f.add(custom(variantSection("tropical_fish"), "Variant", "Pattern and its two colors.", type("tropical_fish"), EntityFields::tropicalFish));
		f.add(registry("variant", "Picture", "painting", Registries.PAINTING_VARIANT));
		f.add(choice("color", "Color", "cushion", codecChoices(DyeColor.CODEC, DyeColor.values())));
		f.add(toggle(variantSection("goat"), "HasLeftHorn", "Left horn", "Has its left horn.", type("goat")));
		f.add(toggle(variantSection("goat"), "HasRightHorn", "Right horn", "Has its right horn.", type("goat")));
		f.add(choice(variantSection("goat"), "IsScreamingGoat", "Screaming goat", "Uses the screaming sounds. Default: 1 in 50.", type("goat"), NO_YES));
		f.add(toggle(variantSection("snow_golem"), "Pumpkin", "Pumpkin", "Off = sheared: its face is visible.", type("snow_golem")));
		f.add(toggle(variantSection("iron_golem"), "PlayerCreated", "Player created", "Never attacks players, like a golem built by one.", type("iron_golem")));
		for (String horse : List.of("horse", "donkey", "mule", "llama", "trader_llama", "skeleton_horse", "zombie_horse")) {
			f.add(toggle(variantSection(horse), "Tame", "Tame", "Can be ridden or led at once, without taming it first.", type(horse)));
		}
		for (String chested : List.of("donkey", "mule", "llama", "trader_llama")) {
			if (chested.equals("trader_llama")) f.add(number(variantSection(chested), "Strength", "Strength", "Slots of its chest: 3 × strength. Does nothing without a chest.", type(chested), Kind.INT, 1, 5));
			f.add(custom(variantSection(chested), "ChestedHorse", "Chest and the items in it.", type(chested), EntityFields::chestedHorse));
		}
		for (String pet : List.of("wolf", "cat", "parrot")) {
			f.add(toggle(variantSection(pet), "Sitting", "Sitting", "Stays seated, also without an owner.", type(pet)));
		}
		for (String pet : List.of("wolf", "cat", "parrot", "nautilus", "zombie_nautilus")) {
			f.add(custom(variantSection(pet), "Owner", "Tamed and belongs to this player.", type(pet), EntityFields::owner));
		}
		f.add(toggle(variantSection("tadpole"), "AgeLocked", "Age locked", "Stays a tadpole and never becomes a frog.", type("tadpole")));
		f.add(choice(variantSection("copper_golem"), "weather_state", "Weather state", "How oxidized it is.", type("copper_golem"),
			codecChoices(net.minecraft.world.level.block.WeatheringCopper.WeatherState.CODEC, net.minecraft.world.level.block.WeatheringCopper.WeatherState.values())));
		f.add(custom(variantSection("copper_golem"), "next_weather_age", "Waxed: never oxidizes further.", type("copper_golem"), EntityFields::waxed));
		f.add(custom(variantSection("enderman"), "carriedBlockState", "Block it carries.", type("enderman"),
			blockField("carriedBlockState", "Carried block", "Any block. It may put it down if mobs can change blocks (game rule); with a block it never despawns.")));
		f.add(number(variantSection("phantom"), "size", "Size", "Larger phantoms also deal more damage (normal: 0).", type("phantom"), Kind.INT, 0, 64));
		f.add(number(variantSection("ghast"), "ExplosionPower", "Explosion power", "Strength of its fireballs (normal: 1).", type("ghast"), Kind.BYTE, 0, 127));
		f.add(toggle(variantSection("bogged"), "sheared", "Sheared", "Without mushrooms on its head.", type("bogged")));
		for (String nether : List.of("piglin", "piglin_brute", "hoglin")) {
			f.add(toggle(variantSection(nether), "IsImmuneToZombification", "Immune to zombification", "Stays as it is outside the Nether.", type(nether)));
		}
		f.add(toggle(variantSection("piglin"), "CannotHunt", "Cannot hunt", "Doesn't attack hoglins.", type("piglin")));
		f.add(toggle(variantSection("hoglin"), "CannotBeHunted", "Cannot be hunted", "Piglins leave it alone.", type("hoglin")));
		f.add(toggle(variantSection("ocelot"), "Trusting", "Trusting", "Doesn't run away from players.", type("ocelot")));
		f.add(toggle(variantSection("vindicator"), "Johnny", "Johnny", "Attacks every mob, like one named Johnny.", type("vindicator")));
		f.add(toggle(variantSection("end_crystal"), "ShowBottom", "Show bottom", "The bedrock plate below it.", type("end_crystal")));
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

	private static EntityField choice(String key, String label, String typePath, String tip, Supplier<List<Choice>> choices) {
		return choice(variantSection(typePath), key, label, tip + " Default: as the game decides.", type(typePath), choices);
	}

	private static EntityField registry(String key, String label, String typePath, ResourceKey<? extends Registry<?>> registry, String tip) {
		return new EntityField(variantSection(typePath), key, label, tip + " Default: as the game decides.", type(typePath), Kind.REGISTRY, registry, 0, 0);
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

	/** @param none true if the entity can also be undyed (only the shulker, Shulker.NO_COLOR) */
	private static Supplier<List<Choice>> dyes(boolean none) {
		Supplier<List<Choice>> colors = codecChoices(DyeColor.LEGACY_ID_CODEC, DyeColor.values());
		if (!none) return colors;
		return () -> {
			List<Choice> out = new ArrayList<>(List.of(new Choice("None", ByteTag.valueOf((byte) 16))));
			out.addAll(colors.get());
			return out;
		};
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
		// the entity saves only the attributes it has used so far
		Double ofType = edit.probe().attribute(id);
		if (ofType != null) return ofType;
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
		// the empty list of a slime with a size is needed, see setCubeSize
		if (list.isEmpty() && !(isCube(edit) && edit.has("Size"))) edit.data().remove("attributes");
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
		boolean ageable = edit.probe().defaults().contains("Age");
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
		form.number("Size", "Size (1 = smallest; vanilla spawns 1, 2 or 4). Health, speed and damage follow. 0 = random.", stored, 0, 127, 1, true, v -> {
			setCubeSize(edit, (int) v);
			changed.run();
		});
	}

	private static boolean isCube(EntityEdit edit) {
		return type("slime", "magma_cube").test(edit.probe());
	}

	/**
	 * The game sets health, speed and damage for the size, but then loads the attributes of the random size it spawned with over
	 * them. A list of its own, also an empty one, replaces those.
	 */
	public static void setCubeSize(EntityEdit edit, int size) {
		int before = edit.stored("Size") instanceof NumericTag n ? n.intValue() + 1 : 0;
		boolean ownHealth = edit.stored("Health") instanceof NumericTag h && (before == 0 || h.floatValue() != before * before);
		if (size < 1) {
			edit.remove("Size");
			if (edit.stored("attributes") instanceof ListTag l && l.isEmpty()) edit.remove("attributes");
			if (!ownHealth) edit.remove("Health");
			return;
		}
		edit.put("Size", IntTag.valueOf(size - 1));
		if (!edit.has("attributes")) edit.put("attributes", new ListTag());
		if (!ownHealth) edit.put("Health", FloatTag.valueOf(size * size));
	}

	/** Values that belong to another one, after {@code key} was changed. */
	public static void follow(EntityEdit edit, String key) {
		if (!key.startsWith("VillagerData.") || !type("villager").test(edit.probe())) return;
		// a villager without experience and workstation loses its profession at once
		boolean job = edit.stored("VillagerData.profession") instanceof StringTag s && !List.of("minecraft:none", "minecraft:nitwit").contains(s.value());
		if (job && !edit.has("Xp")) edit.put("Xp", IntTag.valueOf(1));
		else if (!job && edit.stored("Xp") instanceof NumericTag n && n.intValue() == 1) edit.remove("Xp");
	}

	private static void team(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		var connection = net.minecraft.client.Minecraft.getInstance().getConnection();
		List<String> teams = connection == null ? List.of() : connection.scoreboard().getTeamNames().stream().sorted().toList();
		form.text("Team", "Name of a scoreboard team: decides the color of the outline and name, collision and friendly fire. The team has to exist when it spawns."
				+ (teams.isEmpty() ? "" : "\nTeams here: " + String.join(", ", teams.subList(0, Math.min(12, teams.size()))) + (teams.size() > 12 ? ", …" : "")),
			edit.stored("Team") instanceof StringTag s ? s.value() : "", "none", 256, v -> {
				if (v.isBlank()) edit.remove("Team");
				else edit.put("Team", StringTag.valueOf(v.trim()));
				changed.run();
			});
	}

	private static void lootTable(FormBuilder form, EntityEdit edit, String key, String label, String tip, String none, String empty, String folder, Consumer<String> pick) {
		List<RegistrySearchList.Entry> options = new ArrayList<>();
		options.add(RegistrySearchList.Entry.of("", none));
		if (empty != null) options.add(RegistrySearchList.Entry.of("minecraft:empty", empty));
		options.addAll(Choices.lootTables(folder));
		String now = edit.stored(key) instanceof StringTag s ? s.value() : "";
		form.dropdown(label, tip, options, now, options.stream().filter(e -> e.id().equals(now)).findFirst().map(RegistrySearchList.Entry::displayName).orElse(now), true,
			e -> pick.accept(e.id()));
	}

	private static void deathLoot(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		lootTable(form, edit, "DeathLootTable", "Death loot table", "What it drops when it dies, besides its equipment. Loot tables of data packs can be typed.", "Default", "No drops", "entities", id -> {
			if (id.isEmpty()) edit.remove("DeathLootTable");
			else edit.put("DeathLootTable", StringTag.valueOf(id));
			rebuild.run();
		});
	}

	private static final Codec<List<net.minecraft.world.ItemStackWithSlot>> SLOTS = net.minecraft.world.ItemStackWithSlot.CODEC.listOf();

	/** Button to the slots of {@code Items}. */
	private static void contents(FormBuilder form, EntityEdit edit, int size, Runnable rebuild) {
		var ops = edit.registries().createSerializationContext(NbtOps.INSTANCE);
		List<net.minecraft.world.ItemStackWithSlot> now = edit.stored("Items") instanceof ListTag l ? SLOTS.parse(ops, l).resultOrPartial().orElse(List.of()) : List.of();
		form.valueButton("Items", "Items inside (" + size + " slots).", now.isEmpty() ? "None — click to add" : now.size() + (now.size() == 1 ? " stack" : " stacks"), 0xFF38BDF8, () -> {
			int last = now.stream().mapToInt(net.minecraft.world.ItemStackWithSlot::slot).max().orElse(-1);
			List<ItemStack> stacks = new ArrayList<>(java.util.Collections.nCopies(Math.max(size, last + 1), ItemStack.EMPTY));
			now.forEach(s -> stacks.set(s.slot(), s.stack()));
			var mc = net.minecraft.client.Minecraft.getInstance();
			mc.gui.setScreen(new de.cubenation.itemstudio.ui.ItemListStudioScreen(mc.gui.screen(), de.cubenation.itemstudio.ui.ItemListStudioScreen.Mode.CONTAINER, stacks, size, saved -> {
				List<net.minecraft.world.ItemStackWithSlot> out = new ArrayList<>();
				for (int i = 0; i < saved.size(); i++) if (!saved.get(i).isEmpty()) out.add(new net.minecraft.world.ItemStackWithSlot(i, saved.get(i)));
				if (out.isEmpty()) {
					edit.remove("Items");
				} else {
					SLOTS.encodeStart(ops, out).result().ifPresent(t -> edit.put("Items", t));
					// the game ignores the items as long as there is a loot table
					edit.remove("LootTable");
					edit.remove("LootTableSeed");
				}
				rebuild.run();
			}));
		});
	}

	private static void vehicleContents(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		contents(form, edit, edit.probe().containerSize(), rebuild);
	}

	private static void vehicleLoot(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		lootTable(form, edit, "LootTable", "Loot table", "Filled with this loot when it is opened for the first time, instead of the items above.", "None", null, "chests", id -> {
			if (id.isEmpty()) {
				edit.remove("LootTable");
				edit.remove("LootTableSeed");
			} else {
				edit.put("LootTable", StringTag.valueOf(id));
				edit.remove("Items");
			}
			rebuild.run();
		});
	}

	private static void chestedHorse(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		boolean chest = edit.stored("ChestedHorse") instanceof NumericTag n && n.intValue() != 0;
		form.toggle("Chested horse", "Carries a chest. Players open it when the animal is tame.", chest, v -> {
			if (v) {
				edit.put("ChestedHorse", ByteTag.valueOf(true));
			} else {
				edit.remove("ChestedHorse");
				edit.remove("Items");
			}
			rebuild.run();
		});
		if (!chest) return;
		boolean llama = edit.probe().is(Llama.class);
		int strength = edit.stored("Strength") instanceof NumericTag n ? n.intValue() : 0;
		if (llama && strength == 0) form.note("Choose a Strength for the number of slots; otherwise it is random.");
		contents(form, edit, llama && strength > 0 ? 3 * strength : 15, rebuild);
	}

	private static void waxed(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		form.toggle("Waxed", "Never oxidizes further (next_weather_age = -2).", edit.stored("next_weather_age") instanceof NumericTag n && n.longValue() == -2, v -> {
			if (v) edit.put("next_weather_age", net.minecraft.nbt.LongTag.valueOf(-2));
			else edit.remove("next_weather_age");
			changed.run();
		});
	}

	private static void owner(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		var mc = net.minecraft.client.Minecraft.getInstance();
		String now = edit.stored("Owner") == null ? "" : net.minecraft.core.UUIDUtil.CODEC.parse(NbtOps.INSTANCE, edit.stored("Owner")).result().map(java.util.UUID::toString).orElse("?");
		List<RegistrySearchList.Entry> options = new ArrayList<>();
		options.add(RegistrySearchList.Entry.of("", "None (wild)"));
		if (mc.player != null) options.add(RegistrySearchList.Entry.of(mc.player.getUUID().toString(), mc.player.getGameProfile().name() + " (you)"));
		if (mc.getConnection() != null) {
			mc.getConnection().getOnlinePlayers().stream().map(p -> p.getProfile()).filter(p -> mc.player == null || !p.id().equals(mc.player.getUUID()))
				.sorted(java.util.Comparator.comparing(p -> p.name().toLowerCase(Locale.ROOT))).forEach(p -> options.add(RegistrySearchList.Entry.of(p.id().toString(), p.name())));
		}
		form.dropdown("Owner", "Tamed and belongs to this player, who has to be online to be chosen here.", options, now,
			options.stream().filter(e -> e.id().equals(now)).findFirst().map(RegistrySearchList.Entry::displayName).orElse("Another player"), false, e -> {
				setOwner(edit, e.id().isEmpty() ? null : java.util.UUID.fromString(e.id()));
				rebuild.run();
			});
	}

	public static void setOwner(EntityEdit edit, java.util.UUID owner) {
		if (owner == null) edit.remove("Owner");
		else net.minecraft.core.UUIDUtil.CODEC.encodeStart(NbtOps.INSTANCE, owner).result().ifPresent(t -> edit.put("Owner", t));
		if (!type("wolf").test(edit.probe())) return;
		// a wolf tamed in the game gets this health; loaded data doesn't change it
		String health = "minecraft:max_health";
		double normal = defaultBase(edit, health);
		if (owner != null && attributeBase(edit, health) == normal) {
			setAttributeBase(edit, health, 40);
			if (!edit.has("Health")) edit.put("Health", FloatTag.valueOf(40));
		} else if (owner == null && attributeBase(edit, health) == 40) {
			setAttributeBase(edit, health, normal);
			if (edit.stored("Health") instanceof NumericTag n && n.floatValue() == 40) edit.remove("Health");
		}
	}

	private static void horseVariant(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		boolean set = edit.has("Variant");
		int v = set ? ((NumericTag) edit.stored("Variant")).intValue() : 0;
		String itemValue = edit.fromItem("Variant") instanceof NumericTag n ? nameOf(Variant.byId(n.intValue() & 0xFF)) : null;
		String none = itemValue == null ? "Random" : itemValue + " (from item)";
		Variant color = Variant.byId(v & 0xFF);
		Markings markings = Markings.byId((v >> 8) & 0xFF);
		List<RegistrySearchList.Entry> colors = new ArrayList<>();
		colors.add(itemValue == null ? RegistrySearchList.Entry.of("", none) : edit.keepOption("Variant", itemValue));
		for (Variant c : Variant.values()) colors.add(RegistrySearchList.Entry.of(Integer.toString(c.getId()), nameOf(c)));
		List<RegistrySearchList.Entry> marks = new ArrayList<>();
		for (Markings m : Markings.values()) marks.add(RegistrySearchList.Entry.of(Integer.toString(m.getId()), Choices.pretty(m.name().toLowerCase(Locale.ROOT))));
		form.dropdown("Coat", "Coat color. Random = as the game decides.", de.cubenation.itemstudio.ui.MobPickerScreen.forField(colors, edit, "Variant",
			id -> id.isEmpty() ? null : IntTag.valueOf(Integer.parseInt(id) | (markings.getId() << 8))), set ? Integer.toString(color.getId()) : "",
			set ? nameOf(color) : none, false, e -> {
				if (e.id().isEmpty()) edit.remove("Variant");
				else edit.put("Variant", IntTag.valueOf(Integer.parseInt(e.id()) | (markings.getId() << 8)));
				rebuild.run();
			});
		if (set) {
			form.dropdown("Markings", "White patches on the coat.", de.cubenation.itemstudio.ui.MobPickerScreen.forField(marks, edit, "Variant",
				id -> IntTag.valueOf(color.getId() | (Integer.parseInt(id) << 8))), Integer.toString(markings.getId()),
				Choices.pretty(markings.name().toLowerCase(Locale.ROOT)), false, e -> {
					edit.put("Variant", IntTag.valueOf(color.getId() | (Integer.parseInt(e.id()) << 8)));
					rebuild.run();
				});
		}
	}

	private static void tropicalFish(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		Tag stored = edit.stored("Variant");
		Tag fromItem = edit.fromItem("Variant");
		Tag now = stored != null ? stored : fromItem != null ? fromItem : edit.effective("Variant");
		TropicalFish.Variant fish = now == null ? TropicalFish.DEFAULT_VARIANT
			: TropicalFish.Variant.CODEC.parse(NbtOps.INSTANCE, now).result().orElse(TropicalFish.DEFAULT_VARIANT);
		fishPart(form, edit, rebuild, "Pattern", TropicalFish.Pattern.values(), fish.pattern(),
			p -> new TropicalFish.Variant(p, fish.baseColor(), fish.patternColor()));
		fishPart(form, edit, rebuild, "Body color", DyeColor.values(), fish.baseColor(),
			c -> new TropicalFish.Variant(fish.pattern(), c, fish.patternColor()));
		fishPart(form, edit, rebuild, "Pattern color", DyeColor.values(), fish.patternColor(),
			c -> new TropicalFish.Variant(fish.pattern(), fish.baseColor(), c));
	}

	/** Pattern and colors are one number, so setting one of them sets all three. */
	private static <E extends StringRepresentable> void fishPart(FormBuilder form, EntityEdit edit, Runnable rebuild, String label, E[] values, E now,
			Function<E, TropicalFish.Variant> with) {
		E current = edit.has("Variant") ? now : null;
		boolean ofItem = edit.fromItem("Variant") != null;
		// what the item says is only known here while the data sets nothing
		String none = !ofItem ? "Random" : current == null ? nameOf(now) + " (from item)" : "From item";
		List<RegistrySearchList.Entry> options = new ArrayList<>();
		options.add(ofItem ? edit.keepOption("Variant", current == null ? nameOf(now) : "pattern and colors") : RegistrySearchList.Entry.of("", none));
		for (E v : values) options.add(RegistrySearchList.Entry.of(v.getSerializedName(), nameOf(v)));
		Function<String, Tag> tag = id -> {
			for (E v : values) {
				if (v.getSerializedName().equals(id)) return TropicalFish.Variant.CODEC.encodeStart(NbtOps.INSTANCE, with.apply(v)).result().orElse(null);
			}
			return null;
		};
		form.dropdown(label, "The first option of the list sets pattern and both colors back.", de.cubenation.itemstudio.ui.MobPickerScreen.forField(options, edit, "Variant", tag),
			current == null ? "" : current.getSerializedName(), current == null ? none : nameOf(current), false, e -> {
				Tag value = tag.apply(e.id());
				if (value == null) edit.remove("Variant");
				else edit.put("Variant", value);
				rebuild.run();
			});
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
		form.button("✦ Pose Studio…", "Pose head, body, arms and legs directly on the 3D model", 0xFFA78BFA, () -> {
			net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
			mc.gui.setScreen(new de.cubenation.itemstudio.ui.PoseScreen(mc.gui.screen(), edit, rebuild));
		});
	}

	private static EntityField.Custom blockField(String key, String label, String tip) {
		return (form, edit, changed, rebuild) -> {
			// block states go through the game's codec: their key names changed in 26.3 (Name -> id)
			Tag stored = edit.stored(key);
			String current = stored == null ? "" : BlockState.CODEC.parse(NbtOps.INSTANCE, stored).result()
				.map(state -> BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString()).orElse("");
			List<RegistrySearchList.Entry> opts = new ArrayList<>();
			opts.add(RegistrySearchList.Entry.of("", "Default"));
			opts.addAll(Choices.blocks());
			form.dropdown(label, tip, opts, current, current.isEmpty() ? "Default" : BuiltInRegistries.BLOCK.getValue(Identifier.parse(current)).getName().getString(), true, e -> {
				Identifier blockId = Identifier.tryParse(e.id());
				if (e.id().isEmpty()) {
					edit.remove(key);
				} else if (blockId != null) {
					BlockState.CODEC.encodeStart(NbtOps.INSTANCE, BuiltInRegistries.BLOCK.getValue(blockId).defaultBlockState()).result()
						.ifPresent(tag -> edit.put(key, tag));
				}
				rebuild.run();
			});
		};
	}

	private static EntityField.Custom itemField(String key, String tip) {
		return (form, edit, changed, rebuild) -> {
			var ops = edit.registries().createSerializationContext(NbtOps.INSTANCE);
			ItemStack current = edit.stored(key) instanceof CompoundTag c ? ItemStack.CODEC.parse(ops, c).result().orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
			form.item("Item", tip, current, 1, true, picked -> {
				if (picked.isEmpty()) edit.remove(key);
				else ItemStack.CODEC.encodeStart(ops, picked).result().ifPresent(tag -> edit.put(key, tag));
				rebuild.run();
			});
		};
	}

	/** Size, rotation and offset of a display. A rotation set before the scaling (right_rotation) is kept as it is. */
	private static void displayTransformation(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		Transformation now = edit.stored("transformation") instanceof Tag t
			? Transformation.EXTENDED_CODEC.parse(NbtOps.INSTANCE, t).result().orElse(Transformation.IDENTITY) : Transformation.IDENTITY;
		Vector3f scale = new Vector3f(now.scale());
		Vector3f offset = new Vector3f(now.translation());
		Vector3f angles = new Quaternionf(now.leftRotation()).getEulerAnglesYXZ(new Vector3f()).mul((float) (180 / Math.PI));
		Quaternionf rotation = new Quaternionf(now.leftRotation());
		boolean block = edit.probe().is(Display.BlockDisplay.class);
		EditBox[] sizes = new EditBox[3], offsets = new EditBox[3];
		// fields that change together must not answer each other
		boolean[] syncing = {false};
		Runnable store = () -> {
			Transformation next = new Transformation(offset, rotation, scale, now.rightRotation());
			if (next.equals(Transformation.IDENTITY)) edit.remove("transformation");
			else Transformation.EXTENDED_CODEC.encodeStart(NbtOps.INSTANCE, next).result().ifPresent(tag -> edit.put("transformation", tag));
			changed.run();
		};
		// blocks grow and turn from their corner: the offset follows so that a point inside the block (the anchor) stays where it is
		BiConsumer<Vector3f, Runnable> around = (anchor, change) -> {
			Function<Vector3f, Vector3f> place = p -> new Quaternionf(rotation).transform(new Quaternionf(now.rightRotation()).transform(new Vector3f(p)).mul(scale));
			Vector3f before = place.apply(anchor);
			change.run();
			if (block) offset.add(before).sub(place.apply(anchor));
			store.run();
			syncing[0] = true;
			for (int i = 0; i < 3; i++) {
				if (sizes[i] != null && !sizes[i].isFocused()) sizes[i].setValue(FormBuilder.fmt(scale.get(i), false));
				if (offsets[i] != null) offsets[i].setValue(FormBuilder.fmt(Math.round(offset.get(i) * 1000) / 1000.0, false));
			}
			syncing[0] = false;
		};
		Vector3f bottom = new Vector3f(0.5f, 0, 0.5f), middle = new Vector3f(0.5f, 0.5f, 0.5f);

		form.number("Size", "Size of the whole display (1 = normal).", scale.x, -64, 64, 0.25, false, v ->
			around.accept(bottom, () -> scale.set((float) v)));
		String[] names = {"Width (X)", "Height (Y)", "Depth (Z)"};
		String[] ways = {"X", "Y", "Z"};
		for (int i = 0; i < 3; i++) {
			int axis = i;
			sizes[i] = form.number(names[i], "Size along this axis (1 = normal).", scale.get(i), -64, 64, 0.25, false, v -> {
				if (!syncing[0]) around.accept(bottom, () -> scale.setComponent(axis, (float) v));
			});
		}
		String[] turns = {"Tilts it forwards or backwards", "Turns it left or right", "Rolls it to the side"};
		for (int i = 0; i < 3; i++) {
			int axis = i;
			form.number("Rotation " + ways[i], turns[i] + ", in degrees.", Math.round(angles.get(i) * 100) / 100.0, -360, 360, 15, false, v ->
				around.accept(middle, () -> {
					angles.setComponent(axis, (float) v);
					rotation.rotationYXZ((float) Math.toRadians(angles.y), (float) Math.toRadians(angles.x), (float) Math.toRadians(angles.z));
				}));
		}
		for (int i = 0; i < 3; i++) {
			int axis = i;
			offsets[i] = form.number("Offset " + ways[i], "Moves it by this many blocks from where it was placed.",
				Math.round(offset.get(i) * 1000) / 1000.0, -64, 64, 0.25, false, v -> {
					if (syncing[0]) return;
					offset.setComponent(axis, (float) v);
					store.run();
				});
		}
	}

	private static void textOpacity(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		int now = edit.effective("text_opacity") instanceof NumericTag n ? n.intValue() & 0xFF : 255;
		form.number("Text opacity", "In percent. Below 10 the game doesn't draw the text at all.", Math.round(now / 2.55f), 0, 100, 5, true, v -> {
			if (v == 100) edit.remove("text_opacity");
			else edit.put("text_opacity", ByteTag.valueOf((byte) Math.round(v * 2.55)));
			changed.run();
		});
	}

	private static Tag light(int level) {
		CompoundTag t = new CompoundTag();
		t.putInt("sky", level);
		t.putInt("block", level);
		return t;
	}

	/** Color of the outline the entity has when it spawns, or null: its own, the one of its team or white. */
	public static Integer outline(EntityEdit edit) {
		boolean glows = edit.stored("Glowing") instanceof NumericTag n && n.intValue() != 0
			|| edit.stored("active_effects") instanceof ListTag l && l.stream().anyMatch(t -> t instanceof CompoundTag c && c.getStringOr("id", "").equals("minecraft:glowing"));
		if (!glows) return null;
		// -1 = no color of its own
		if (edit.probe().is(Display.class) && edit.stored("glow_color_override") instanceof NumericTag n && n.intValue() != -1) return n.intValue() & 0xFFFFFF;
		var connection = net.minecraft.client.Minecraft.getInstance().getConnection();
		if (connection == null || !(edit.stored("Team") instanceof StringTag s)) return 0xFFFFFF;
		var team = connection.scoreboard().getPlayerTeam(s.value());
		return team == null ? Integer.valueOf(0xFFFFFF) : team.getColor().map(c -> c.rgb() & 0xFFFFFF).orElse(0xFFFFFF);
	}

	private static void glowColor(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		Integer rgb = edit.stored("glow_color_override") instanceof NumericTag n ? n.intValue() & 0xFFFFFF : null;
		form.color("Glow color", "Color of the outline. Needs Glowing (General).", rgb, "Team color", () -> 0xFFFFFF, v -> {
			if (v == null) edit.remove("glow_color_override");
			else edit.put("glow_color_override", IntTag.valueOf(v));
			changed.run();
		});
	}

	/** Color and opacity of the box behind the text, stored as one number. */
	private static void textBackground(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild) {
		int[] argb = {edit.effective("background") instanceof NumericTag n ? n.intValue() : Display.TextDisplay.INITIAL_BACKGROUND};
		Runnable store = () -> {
			if (argb[0] == Display.TextDisplay.INITIAL_BACKGROUND) edit.remove("background");
			else edit.put("background", IntTag.valueOf(argb[0]));
			changed.run();
		};
		form.color("Background", "Color of the box behind the text.", argb[0] & 0xFFFFFF, null, () -> 0, v -> {
			argb[0] = argb[0] & 0xFF000000 | v & 0xFFFFFF;
			store.run();
		});
		form.number("Background opacity", "In percent: 0 = no background, 25 = normal.", Math.round((argb[0] >>> 24) / 2.55f), 0, 100, 5, true, v -> {
			argb[0] = argb[0] & 0xFFFFFF | (int) Math.round(v * 2.55) << 24;
			store.run();
		});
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
