package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.entity.EntityFields;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Components that the game only uses on certain items, whatever their value is (checked in the game code: they are read
 * by the class of the item, its block or its entity, or the item needs a tag).
 */
public final class ItemLimits {
	/** Many of them are still listed in the tooltip of any item, so not "does nothing". */
	private static String only(String items) {
		return "Only works on " + items + ". On this item it is at most a line in the tooltip.";
	}

	private record Limit(Predicate<ItemStack> works, String warning, List<String> mobs) {
	}

	private static final Map<DataComponentType<?>, Limit> LIMITS = new HashMap<>();

	private static void limit(DataComponentType<?> type, Predicate<ItemStack> works, String warning) {
		LIMITS.put(type, new Limit(works, warning, List.of()));
	}

	/** Read by the item itself. */
	private static void item(DataComponentType<?> type, String only, Predicate<ItemStack> works) {
		limit(type, works, only(only));
	}

	/** Also drawn by a model, so it works as well on an item with a changed item_model. */
	private static void look(DataComponentType<?> type, String only, Predicate<ItemStack> works) {
		limit(type, s -> works.test(s) || s.hasNonDefault(DataComponents.ITEM_MODEL), only(only));
	}

	/** Taken over by the block when the item is placed. */
	private static void block(DataComponentType<?> type, String only, Predicate<ItemStack> works) {
		limit(type, works, only(only));
	}

	/** Taken over by the mob that a spawn egg or bucket releases. */
	private static void mob(String mob, List<String> entities, DataComponentType<?>... types) {
		for (DataComponentType<?> type : types) {
			LIMITS.put(type, new Limit(s -> spawns(s, entities), only(mob), entities));
		}
	}

	static {
		limit(DataComponents.PROVIDES_BANNER_PATTERNS, s -> s.is(ItemTags.LOOM_PATTERNS),
			"A loom does not accept this item, only banner pattern items. They can look like any item with item_model.");
		limit(DataComponents.PROVIDES_TRIM_MATERIAL, s -> s.is(ItemTags.TRIM_MATERIALS),
			"A smithing table does not accept this item, only trim materials such as amethyst shards. They can look like any item with item_model.");
		limit(DataComponents.PROVIDES_POTTERY_PATTERN, s -> s.is(ItemTags.DECORATED_POT_INGREDIENTS),
			"Pots can't be crafted with this item, only with pottery sherds. They can look like any item with item_model.");

		item(DataComponents.INSTRUMENT, "a goat horn", s -> s.getItem() instanceof InstrumentItem);
		item(DataComponents.BUNDLE_CONTENTS, "a bundle", s -> s.getItem() instanceof BundleItem);
		item(DataComponents.CHARGED_PROJECTILES, "a crossbow", s -> s.getItem() instanceof CrossbowItem);
		item(DataComponents.WRITABLE_BOOK_CONTENT, "a book and quill", s -> s.getItem() instanceof WritableBookItem);
		limit(DataComponents.WRITTEN_BOOK_CONTENT, s -> s.getItem() instanceof WrittenBookItem,
			"Only a written book opens. This item just takes over the title and author.");
		item(DataComponents.RECIPES, "a knowledge book", s -> s.getItem() instanceof KnowledgeBookItem);
		item(DataComponents.DEBUG_STICK_STATE, "a debug stick", s -> s.getItem() instanceof DebugStickItem);
		item(DataComponents.FIREWORKS, "a firework rocket", s -> s.getItem() instanceof FireworkRocketItem);
		item(DataComponents.FIREWORK_EXPLOSION, "a firework star", s -> s.is(Items.FIREWORK_STAR));
		limit(DataComponents.STORED_ENCHANTMENTS, s -> s.is(Items.ENCHANTED_BOOK), "Only an enchanted book passes these on in an anvil.");
		item(DataComponents.INTANGIBLE_PROJECTILE, "arrows and tridents", s -> s.getItem() instanceof ArrowItem || s.getItem() instanceof TridentItem);
		item(DataComponents.BUCKET_ENTITY_DATA, "a bucket with a mob", s -> s.getItem() instanceof MobBucketItem);
		item(DataComponents.ENTITY_DATA, "spawn eggs, mob buckets and items that place an entity", s -> EntityFields.impliedType(s) != null || s.getItem() instanceof MobBucketItem);

		look(DataComponents.LODESTONE_TRACKER, "a compass", s -> s.getItem() instanceof CompassItem);
		look(DataComponents.PROFILE, "a player head and a mannequin's spawn egg", s -> s.is(Items.PLAYER_HEAD) || spawns(s, List.of("mannequin")));
		look(DataComponents.BANNER_PATTERNS, "banners and shields", s -> s.getItem() instanceof BannerItem || s.getItem() instanceof ShieldItem);
		look(DataComponents.BASE_COLOR, "a shield", s -> s.getItem() instanceof ShieldItem);
		look(DataComponents.POT_DECORATIONS, "a decorated pot", s -> blockOf(s) instanceof DecoratedPotBlock);

		block(DataComponents.BLOCK_STATE, "blocks", s -> blockOf(s) != null);
		block(DataComponents.BLOCK_ENTITY_DATA, "blocks that store data, such as chests or signs", s -> blockOf(s) instanceof EntityBlock);
		block(DataComponents.BEES, "beehives and bee nests", s -> blockOf(s) instanceof BeehiveBlock);
		block(DataComponents.NOTE_BLOCK_SOUND, "a player head", s -> s.is(Items.PLAYER_HEAD));
		for (DataComponentType<?> sign : List.of(DataComponents.SIGN_TEXT_FRONT, DataComponents.SIGN_TEXT_BACK, DataComponents.WAXED)) {
			block(sign, "signs", s -> blockOf(s) instanceof SignBlock);
		}
		block(DataComponents.CONTAINER, "blocks that hold items, such as chests", s -> {
			BlockEntity stored = blockEntityOf(s);
			return stored instanceof BaseContainerBlockEntity || stored instanceof CampfireBlockEntity || stored instanceof ChiseledBookShelfBlockEntity
				|| stored instanceof DecoratedPotBlockEntity || stored instanceof ShelfBlockEntity;
		});
		block(DataComponents.CONTAINER_LOOT, "containers such as chests, barrels or dispensers", s -> blockEntityOf(s) instanceof RandomizableContainerBlockEntity);
		block(DataComponents.LOCK, "containers and beacons", s -> blockEntityOf(s) instanceof BaseContainerBlockEntity || blockEntityOf(s) instanceof BeaconBlockEntity);

		mob("an axolotl's spawn egg or bucket", List.of("axolotl"), DataComponents.AXOLOTL_VARIANT);
		mob("a cat spawn egg", List.of("cat"), DataComponents.CAT_VARIANT, DataComponents.CAT_COLLAR, DataComponents.CAT_SOUND_VARIANT);
		mob("a cow spawn egg", List.of("cow"), DataComponents.COW_VARIANT, DataComponents.COW_SOUND_VARIANT);
		mob("a chicken spawn egg", List.of("chicken"), DataComponents.CHICKEN_SOUND_VARIANT);
		LIMITS.put(DataComponents.CHICKEN_VARIANT, new Limit(s -> s.is(ItemTags.EGGS) || spawns(s, List.of("chicken")), only("a chicken spawn egg and throwable eggs"), List.of("chicken")));
		mob("a fox spawn egg", List.of("fox"), DataComponents.FOX_VARIANT);
		mob("a frog spawn egg", List.of("frog"), DataComponents.FROG_VARIANT);
		mob("a horse spawn egg", List.of("horse"), DataComponents.HORSE_VARIANT);
		mob("a llama spawn egg", List.of("llama", "trader_llama"), DataComponents.LLAMA_VARIANT);
		mob("a mooshroom spawn egg", List.of("mooshroom"), DataComponents.MOOSHROOM_VARIANT);
		mob("a painting", List.of("painting"), DataComponents.PAINTING_VARIANT);
		mob("a parrot spawn egg", List.of("parrot"), DataComponents.PARROT_VARIANT);
		mob("a pig spawn egg", List.of("pig"), DataComponents.PIG_VARIANT, DataComponents.PIG_SOUND_VARIANT);
		mob("a rabbit spawn egg", List.of("rabbit"), DataComponents.RABBIT_VARIANT);
		mob("a salmon spawn egg or bucket", List.of("salmon"), DataComponents.SALMON_SIZE);
		mob("a sheep spawn egg", List.of("sheep"), DataComponents.SHEEP_COLOR);
		mob("a shulker spawn egg", List.of("shulker"), DataComponents.SHULKER_COLOR);
		mob("a sulfur cube spawn egg or bucket", List.of("sulfur_cube"), DataComponents.SULFUR_CUBE_CONTENT);
		mob("a tropical fish spawn egg or bucket", List.of("tropical_fish"), DataComponents.TROPICAL_FISH_PATTERN,
			DataComponents.TROPICAL_FISH_BASE_COLOR, DataComponents.TROPICAL_FISH_PATTERN_COLOR);
		mob("a villager or zombie villager spawn egg", List.of("villager", "zombie_villager"), DataComponents.VILLAGER_VARIANT);
		mob("a wolf spawn egg", List.of("wolf"), DataComponents.WOLF_VARIANT, DataComponents.WOLF_COLLAR, DataComponents.WOLF_SOUND_VARIANT);
		mob("a zombie nautilus spawn egg", List.of("zombie_nautilus"), DataComponents.ZOMBIE_NAUTILUS_VARIANT);
		mob("a cushion", List.of("cushion"), DataComponents.CUSHION_COLOR);
	}

	private ItemLimits() {
	}

	/** Why the component does nothing on this item and where it works, or null if it works. */
	public static String warning(DataComponentType<?> type, ItemStack stack) {
		Limit limit = LIMITS.get(type);
		return limit == null || limit.works().test(stack) ? null : limit.warning();
	}

	/** True if the component is made for certain items and this is one of them. */
	public static boolean fits(DataComponentType<?> type, ItemStack stack) {
		Limit limit = LIMITS.get(type);
		return limit != null && limit.works().test(stack);
	}

	/** The mob whose look the component changes: the one the item releases, else the usual one; null if it changes none. */
	public static EntityType<?> lookOf(DataComponentType<?> type, ItemStack stack) {
		Limit limit = LIMITS.get(type);
		if (limit == null || limit.mobs().isEmpty() || ComponentCodecHelper.getComponentId(type).endsWith("sound_variant")) return null;
		return spawns(stack, limit.mobs()) ? released(stack) : BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace(limit.mobs().getFirst()));
	}

	private static Block blockOf(ItemStack stack) {
		return stack.getItem() instanceof BlockItem item ? item.getBlock() : null;
	}

	private static BlockEntity blockEntityOf(ItemStack stack) {
		return blockOf(stack) instanceof EntityBlock block ? block.newBlockEntity(BlockPos.ZERO, ((Block) block).defaultBlockState()) : null;
	}

	/** Ids of the entities whose look or sound the component changes. */
	public static List<String> mobsOf(DataComponentType<?> type) {
		Limit limit = LIMITS.get(type);
		return limit == null ? List.of() : limit.mobs();
	}

	/** True if the entity that this item releases takes the component over. */
	public static boolean changesEntity(DataComponentType<?> type, ItemStack stack) {
		return spawns(stack, mobsOf(type));
	}

	/** The entity the item releases or places, or null. */
	public static EntityType<?> released(ItemStack stack) {
		EntityType<?> bucket = EntityFields.bucketType(stack);
		return bucket != null ? bucket : EntityFields.impliedType(stack);
	}

	private static boolean spawns(ItemStack stack, List<String> entities) {
		EntityType<?> type = released(stack);
		return type != null && entities.contains(BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath());
	}
}
