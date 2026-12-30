package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.editor.ItemLimits;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * "Common" tiles (components every item can use, shown first) and "For this item" tiles: the component that makes this particular item special (a head's owner, a rocket's
 * explosions, a map's markers, …). A tile opens that component's editor directly instead of a setup form.
 * A tile shows when the item is of the matching kind, or when the item already carries the component.
 */
public final class ItemShortcuts {
	/** The first group of the start page. */
	public static final String OWN_GROUP = "For this item";

	private ItemShortcuts() {
	}

	/** Opens the editor of one component; {@link #load}/{@link #build}/{@link #apply} are not used. */
	public static final class Shortcut extends ItemSetup {
		private final DataComponentType<?> type;
		private final Predicate<ItemStack> kind;
		private boolean kindOnly;

		Shortcut(String name, String description, String iconItem, DataComponentType<?> type, Predicate<ItemStack> kind) {
			this(name, OWN_GROUP, description, iconItem, type, kind);
		}

		Shortcut(String name, String group, String description, String iconItem, DataComponentType<?> type, Predicate<ItemStack> kind) {
			super(name, group, description, iconItem);
			this.type = type;
			this.kind = kind;
		}

		/** Shows only for its kind of item, not for every item that happens to carry the component. */
		Shortcut kindOnly() {
			this.kindOnly = true;
			return this;
		}

		@Override
		public boolean appliesTo(ItemStack stack) {
			return kind.test(stack) || (!kindOnly && hasContent(stack.get(type)));
		}

		@Override
		public DataComponentType<?> opensComponent() {
			return type;
		}

		@Override
		public boolean isPresent(ItemStack stack) {
			return hasContent(stack.get(type));
		}

		@Override
		public void load(ItemStack stack, HolderLookup.Provider registries) {
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
		}

		@Override
		public void apply(ItemStack stack, HolderLookup.Provider registries) {
		}
	}

	/**
	 * True if a component value actually says something. Many items carry empty defaults (no enchantments, no
	 * attribute modifiers, a spawn egg's entity_data with only its id); those don't count as "already set up".
	 */
	static boolean hasContent(Object value) {
		return switch (value) {
			case null -> false;
			case net.minecraft.world.item.enchantment.ItemEnchantments e -> !e.isEmpty();
			case net.minecraft.world.item.component.ItemAttributeModifiers a -> !a.modifiers().isEmpty();
			case net.minecraft.world.item.component.ItemContainerContents c -> !c.equals(net.minecraft.world.item.component.ItemContainerContents.EMPTY);
			case net.minecraft.world.item.component.BundleContents b -> !b.isEmpty();
			case net.minecraft.world.item.component.Bees b -> !b.bees().isEmpty();
			case net.minecraft.world.item.component.ChargedProjectiles p -> !p.isEmpty();
			case net.minecraft.world.item.alchemy.PotionContents p -> !p.equals(net.minecraft.world.item.alchemy.PotionContents.EMPTY);
			case net.minecraft.world.item.component.TypedEntityData<?> d -> !d.copyTagWithoutId().isEmpty();
			default -> true;
		};
	}

	private static boolean placesEntityItself(ItemStack s) {
		return de.cubenation.itemstudio.entity.EntityFields.placesEntityItself(s);
	}

	private static boolean isVehicle(ItemStack s) {
		return s.getItem() instanceof net.minecraft.world.item.BoatItem || s.getItem() instanceof net.minecraft.world.item.MinecartItem;
	}

	private static Predicate<ItemStack> items(Item... items) {
		return s -> {
			for (Item i : items) {
				if (s.is(i)) return true;
			}
			return false;
		};
	}

	private static Predicate<ItemStack> tag(net.minecraft.tags.TagKey<Item> tag) {
		return s -> s.typeHolder().is(tag);
	}

	/** Never matches by kind: the tile shows only when the item has the component (usually as a default). */
	private static final Predicate<ItemStack> WHEN_PRESENT = s -> false;

	private static Block block(ItemStack s) {
		return PlacedBlocks.block(s);
	}

	private static BlockEntity sampleBlockEntity(ItemStack s) {
		return PlacedBlocks.sampleBlockEntity(s);
	}

	/** Blocks whose block entity reads {@code container} when placed (checked against the game code). */
	private static boolean holdsItems(ItemStack s) {
		BlockEntity be = sampleBlockEntity(s);
		return be instanceof BaseContainerBlockEntity || be instanceof DecoratedPotBlockEntity
			|| be instanceof ChiseledBookShelfBlockEntity || be instanceof CampfireBlockEntity || be instanceof ShelfBlockEntity;
	}

	/** Block items whose block has state properties (stairs, logs, candles, ...). */
	private static boolean hasBlockState(ItemStack s) {
		Block b = block(s);
		return b != null && !b.getStateDefinition().getProperties().isEmpty();
	}

	/** The look or voice of a mob: on every item that releases this mob. */
	private static Shortcut variant(String name, String description, String iconItem, DataComponentType<?> type) {
		return new Shortcut(name, description, iconItem, type, s -> ItemLimits.fits(type, s));
	}

	private static final List<Shortcut> ALL = List.of(
		new Shortcut("Head Owner", "Player name or skin", "minecraft:player_head", DataComponents.PROFILE,
			items(Items.PLAYER_HEAD)),
		new Shortcut("Book Pages", "Write the pages", "minecraft:writable_book", DataComponents.WRITABLE_BOOK_CONTENT,
			items(Items.WRITABLE_BOOK)),
		new Shortcut("Book Contents", "Title, author, pages", "minecraft:written_book", DataComponents.WRITTEN_BOOK_CONTENT,
			items(Items.WRITTEN_BOOK)),
		new Shortcut("Rocket", "Flight and explosions", "minecraft:firework_rocket", DataComponents.FIREWORKS,
			items(Items.FIREWORK_ROCKET)),
		new Shortcut("Firework Star", "Shape, colors, trail", "minecraft:firework_star", DataComponents.FIREWORK_EXPLOSION,
			items(Items.FIREWORK_STAR)),
		new Shortcut("Potion", "Effects and color", "minecraft:potion", DataComponents.POTION_CONTENTS,
			items(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION, Items.TIPPED_ARROW)),
		new Shortcut("Stew Effects", "What the stew gives", "minecraft:suspicious_stew", DataComponents.SUSPICIOUS_STEW_EFFECTS,
			items(Items.SUSPICIOUS_STEW)),
		new Shortcut("Ominous Level", "Bad Omen strength", "minecraft:ominous_bottle", DataComponents.OMINOUS_BOTTLE_AMPLIFIER,
			items(Items.OMINOUS_BOTTLE)),
		new Shortcut("Patterns", "Banner layers", "minecraft:white_banner", DataComponents.BANNER_PATTERNS,
			tag(ItemTags.BANNERS).or(items(Items.SHIELD))),
		new Shortcut("Dye Color", "Tint the leather", "minecraft:leather_chestplate", DataComponents.DYED_COLOR,
			items(Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS,
				Items.LEATHER_HORSE_ARMOR, Items.WOLF_ARMOR)),
		new Shortcut("Armor Trim", "Pattern and material", "minecraft:sentry_armor_trim_smithing_template", DataComponents.TRIM,
			tag(ItemTags.TRIMMABLE_ARMOR)),
		new Shortcut("Map Markers", "Icons on the map", "minecraft:filled_map", DataComponents.MAP_DECORATIONS,
			items(Items.FILLED_MAP)),
		new Shortcut("Lodestone Target", "Where it points", "minecraft:compass", DataComponents.LODESTONE_TRACKER,
			tag(ItemTags.COMPASSES)),
		new Shortcut("Stored Enchants", "Applied at the anvil", "minecraft:enchanted_book", DataComponents.STORED_ENCHANTMENTS,
			items(Items.ENCHANTED_BOOK)),
		new Shortcut("Spawned Mob", "Name, behaviour, look", "minecraft:zombie_spawn_egg", DataComponents.ENTITY_DATA,
			s -> s.getItem() instanceof net.minecraft.world.item.SpawnEggItem
				|| (s.has(DataComponents.ENTITY_DATA) && !placesEntityItself(s))).kindOnly(),
		new Shortcut("Armor Stand", "Pose, arms, size", "minecraft:armor_stand", DataComponents.ENTITY_DATA,
			items(Items.ARMOR_STAND)).kindOnly(),
		new Shortcut("Item Frame", "Invisible, fixed, item", "minecraft:item_frame", DataComponents.ENTITY_DATA,
			items(Items.ITEM_FRAME, Items.GLOW_ITEM_FRAME)).kindOnly(),
		new Shortcut("Vehicle", "Name, glow, block in a minecart", "minecraft:minecart", DataComponents.ENTITY_DATA,
			ItemShortcuts::isVehicle).kindOnly(),
		new Shortcut("Placed Entity", "Name, glow, invulnerable", "minecraft:painting", DataComponents.ENTITY_DATA,
			s -> placesEntityItself(s) && !isVehicle(s) && !s.is(Items.ARMOR_STAND) && !s.is(Items.ITEM_FRAME) && !s.is(Items.GLOW_ITEM_FRAME)).kindOnly(),
		new Shortcut("Bucket Mob", "AI, glow, health of the mob", "minecraft:tropical_fish_bucket", DataComponents.BUCKET_ENTITY_DATA,
			s -> s.getItem() instanceof net.minecraft.world.item.MobBucketItem),
		new Shortcut("Pot Decorations", "Pattern on each side", "minecraft:decorated_pot", DataComponents.POT_DECORATIONS,
			items(Items.DECORATED_POT)),
		new Shortcut("Recipes", "Unlocked when used", "minecraft:knowledge_book", DataComponents.RECIPES,
			items(Items.KNOWLEDGE_BOOK)),
		new Shortcut("Contents", "Items inside when placed", "minecraft:shulker_box", DataComponents.CONTAINER,
			ItemShortcuts::holdsItems),
		new Shortcut("Loot", "Filled when opened", "minecraft:chest", DataComponents.CONTAINER_LOOT,
			s -> sampleBlockEntity(s) instanceof RandomizableContainer),
		new Shortcut("Lock", "Needs a key item", "minecraft:tripwire_hook", DataComponents.LOCK,
			s -> sampleBlockEntity(s) instanceof BaseContainerBlockEntity),
		new Shortcut("Sign Front", "Text on the front", "minecraft:oak_sign", DataComponents.SIGN_TEXT_FRONT,
			s -> block(s) instanceof SignBlock),
		new Shortcut("Sign Back", "Text on the back", "minecraft:oak_sign", DataComponents.SIGN_TEXT_BACK,
			s -> block(s) instanceof SignBlock),
		new Shortcut("Bees", "Who lives inside", "minecraft:bee_nest", DataComponents.BEES,
			s -> block(s) instanceof net.minecraft.world.level.block.BeehiveBlock),
		new Shortcut("Bundle Items", "What's inside", "minecraft:bundle", DataComponents.BUNDLE_CONTENTS,
			tag(ItemTags.BUNDLES)),
		new Shortcut("Loaded Ammo", "Arrows or rockets", "minecraft:crossbow", DataComponents.CHARGED_PROJECTILES,
			items(Items.CROSSBOW)),
		new Shortcut("Map ID", "Which map it shows", "minecraft:filled_map", DataComponents.MAP_ID,
			items(Items.FILLED_MAP)),
		new Shortcut("Note Block Sound", "Played above a note block", "minecraft:note_block", DataComponents.NOTE_BLOCK_SOUND,
			items(Items.PLAYER_HEAD)),
		new Shortcut("Base Color", "Shield background", "minecraft:shield", DataComponents.BASE_COLOR,
			items(Items.SHIELD)),
		new Shortcut("Painting", "Which motive", "minecraft:painting", DataComponents.PAINTING_VARIANT,
			items(Items.PAINTING)),
		new Shortcut("Axolotl Color", "Which axolotl", "minecraft:axolotl_bucket", DataComponents.AXOLOTL_VARIANT,
			s -> ItemLimits.fits(DataComponents.AXOLOTL_VARIANT, s)),
		new Shortcut("Fish Pattern", "Tropical fish shape", "minecraft:tropical_fish_bucket", DataComponents.TROPICAL_FISH_PATTERN,
			s -> ItemLimits.fits(DataComponents.TROPICAL_FISH_PATTERN, s)),
		new Shortcut("Fish Base Color", "Main fish color", "minecraft:tropical_fish_bucket", DataComponents.TROPICAL_FISH_BASE_COLOR,
			s -> ItemLimits.fits(DataComponents.TROPICAL_FISH_BASE_COLOR, s)),
		new Shortcut("Fish Pattern Color", "Second fish color", "minecraft:tropical_fish_bucket", DataComponents.TROPICAL_FISH_PATTERN_COLOR,
			s -> ItemLimits.fits(DataComponents.TROPICAL_FISH_PATTERN_COLOR, s)),
		new Shortcut("Salmon Size", "Small, medium, large", "minecraft:salmon_bucket", DataComponents.SALMON_SIZE,
			s -> ItemLimits.fits(DataComponents.SALMON_SIZE, s)),
		new Shortcut("Sulfur Cube Content", "Block the cube has absorbed", "minecraft:sulfur_cube_bucket", DataComponents.SULFUR_CUBE_CONTENT,
			s -> ItemLimits.fits(DataComponents.SULFUR_CUBE_CONTENT, s)),
		variant("Cat Breed", "Fur of the cat", "minecraft:cat_spawn_egg", DataComponents.CAT_VARIANT),
		variant("Cat Collar", "Shown on tamed cats", "minecraft:cat_spawn_egg", DataComponents.CAT_COLLAR),
		variant("Cat Voice", "Which sounds it makes", "minecraft:cat_spawn_egg", DataComponents.CAT_SOUND_VARIANT),
		variant("Wolf Breed", "Fur of the wolf", "minecraft:wolf_spawn_egg", DataComponents.WOLF_VARIANT),
		variant("Wolf Collar", "Shown on tamed wolves", "minecraft:wolf_spawn_egg", DataComponents.WOLF_COLLAR),
		variant("Wolf Voice", "Which sounds it makes", "minecraft:wolf_spawn_egg", DataComponents.WOLF_SOUND_VARIANT),
		variant("Cow Type", "Temperate, warm, cold", "minecraft:cow_spawn_egg", DataComponents.COW_VARIANT),
		variant("Cow Voice", "Which sounds it makes", "minecraft:cow_spawn_egg", DataComponents.COW_SOUND_VARIANT),
		variant("Chicken Type", "Temperate, warm, cold", "minecraft:chicken_spawn_egg", DataComponents.CHICKEN_VARIANT),
		variant("Chicken Voice", "Which sounds it makes", "minecraft:chicken_spawn_egg", DataComponents.CHICKEN_SOUND_VARIANT),
		variant("Pig Type", "Temperate, warm, cold", "minecraft:pig_spawn_egg", DataComponents.PIG_VARIANT),
		variant("Pig Voice", "Which sounds it makes", "minecraft:pig_spawn_egg", DataComponents.PIG_SOUND_VARIANT),
		variant("Frog Type", "Temperate, warm, cold", "minecraft:frog_spawn_egg", DataComponents.FROG_VARIANT),
		variant("Nautilus Type", "Plain, or warm with corals", "minecraft:zombie_nautilus_spawn_egg", DataComponents.ZOMBIE_NAUTILUS_VARIANT),
		variant("Villager Biome", "Clothes of the villager", "minecraft:villager_spawn_egg", DataComponents.VILLAGER_VARIANT),
		variant("Fox Color", "Red or snow", "minecraft:fox_spawn_egg", DataComponents.FOX_VARIANT),
		variant("Parrot Color", "Feathers of the parrot", "minecraft:parrot_spawn_egg", DataComponents.PARROT_VARIANT),
		variant("Mooshroom Color", "Red or brown", "minecraft:mooshroom_spawn_egg", DataComponents.MOOSHROOM_VARIANT),
		variant("Rabbit Fur", "Color of the rabbit", "minecraft:rabbit_spawn_egg", DataComponents.RABBIT_VARIANT),
		variant("Horse Color", "Coat of the horse", "minecraft:horse_spawn_egg", DataComponents.HORSE_VARIANT),
		variant("Llama Color", "Coat of the llama", "minecraft:llama_spawn_egg", DataComponents.LLAMA_VARIANT),
		variant("Sheep Color", "Color of the wool", "minecraft:sheep_spawn_egg", DataComponents.SHEEP_COLOR),
		variant("Shulker Color", "Color of the shell", "minecraft:shulker_spawn_egg", DataComponents.SHULKER_COLOR),
		variant("Cushion Color", "Color when placed", "minecraft:white_cushion", DataComponents.CUSHION_COLOR),
		new Shortcut("Horn Sound", "Which goat horn", "minecraft:goat_horn", DataComponents.INSTRUMENT,
			WHEN_PRESENT),
		new Shortcut("Loom Patterns", "Unlocked in the loom", "minecraft:flower_banner_pattern", DataComponents.PROVIDES_BANNER_PATTERNS,
			WHEN_PRESENT),
		new Shortcut("Pot Pattern", "Face on a decorated pot", "minecraft:angler_pottery_sherd", DataComponents.PROVIDES_POTTERY_PATTERN,
			WHEN_PRESENT),
		new Shortcut("Trim Material", "Color it gives a trim", "minecraft:amethyst_shard", DataComponents.PROVIDES_TRIM_MATERIAL,
			WHEN_PRESENT),
		new Shortcut("Block State", "How it is placed", "minecraft:oak_stairs", DataComponents.BLOCK_STATE,
			ItemShortcuts::hasBlockState),
		// last: the "Common" group (every item) comes after the tiles that are special to this item
		new Shortcut("Attributes", "Common", "Damage, speed, health, reach \u2026", "minecraft:diamond_sword", DataComponents.ATTRIBUTE_MODIFIERS,
			s -> true),
		new Shortcut("Enchantments", "Common", "Add, remove, set levels", "minecraft:enchanted_book", DataComponents.ENCHANTMENTS,
			s -> true)
	);

	/** The tiles that fit this item, in table order. */
	public static List<ItemSetup> forItem(ItemStack stack) {
		List<ItemSetup> out = new ArrayList<>();
		for (Shortcut s : ALL) {
			if (s.appliesTo(stack)) out.add(s);
		}
		return out;
	}
}
