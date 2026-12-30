package de.cubenation.itemstudio;

import com.google.common.collect.MapMaker;
import de.cubenation.itemstudio.mixin.CreativeModeTabsAccessor;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Spawn eggs for the entities the game has none for (displays, minecarts, TNT …), at the end of the spawn egg tab.
 * They are normal chicken eggs with other entity data and a name, so they work on every server and for players
 * without the mod. What an egg really spawns is drawn small in its corner.
 */
public final class SpawnEggs {
	private static final ResourceKey<CreativeModeTab> TAB = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("spawn_eggs"));
	/** What people look for most comes first, then minecarts and boats, then the rest in the game's order. */
	private static final List<String> FIRST = List.of("block_display", "item_display", "text_display", "interaction", "marker", "armor_stand",
		"item_frame", "glow_item_frame", "painting", "end_crystal", "tnt", "falling_block", "lightning_bolt", "giant", "illusioner");
	/** Pictures of entities that have neither a spawn egg nor an item of the same name. */
	private static final Map<String, Item> ICONS = Map.ofEntries(
		Map.entry("text_display", Items.OAK_SIGN), Map.entry("interaction", Items.STONE_BUTTON), Map.entry("marker", Items.STRUCTURE_VOID),
		Map.entry("giant", Items.ZOMBIE_HEAD), Map.entry("illusioner", Items.BOW), Map.entry("mannequin", Items.PLAYER_HEAD),
		Map.entry("lightning_bolt", Items.LIGHTNING_ROD.weathering().unaffected()), Map.entry("experience_orb", Items.EXPERIENCE_BOTTLE), Map.entry("area_effect_cloud", Items.DRAGON_BREATH),
		Map.entry("evoker_fangs", Items.EVOKER_SPAWN_EGG), Map.entry("fireball", Items.FIRE_CHARGE), Map.entry("small_fireball", Items.FIRE_CHARGE),
		Map.entry("dragon_fireball", Items.DRAGON_BREATH), Map.entry("wither_skull", Items.WITHER_SKELETON_SKULL), Map.entry("shulker_bullet", Items.SHULKER_SHELL),
		Map.entry("llama_spit", Items.LLAMA_SPAWN_EGG), Map.entry("breeze_wind_charge", Items.WIND_CHARGE), Map.entry("ominous_item_spawner", Items.OMINOUS_TRIAL_KEY),
		Map.entry("spawner_minecart", Items.SPAWNER), Map.entry("leash_knot", Items.LEAD), Map.entry("eye_of_ender", Items.ENDER_EYE),
		Map.entry("experience_bottle", Items.EXPERIENCE_BOTTLE), Map.entry("fishing_bobber", Items.FISHING_ROD), Map.entry("player", Items.PLAYER_HEAD));

	/** The picture per entity_data value (by identity, the component of a stack stays the same object). */
	private static final Map<TypedEntityData<?>, ItemStack> PICTURES = new MapMaker().weakKeys().makeMap();

	private SpawnEggs() {
	}

	static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> addSpawnedId(stack, lines));
		CreativeModeTabEvents.modifyOutputEvent(TAB).register(output -> {
			if (!ModConfig.get().enabled || !ModConfig.get().allSpawnEggs) return;
			for (EntityType<?> type : missing()) {
				if (type.isEnabled(output.getEnabledFeatures())) output.accept(egg(type, output.getContext().holders()));
			}
		});
	}

	/** Tooltip line with the id of what the egg really spawns; not stored as lore, so it stays right when the data changes. */
	private static void addSpawnedId(ItemStack stack, List<Component> lines) {
		EntityType<?> type = ModConfig.get().enabled ? spawned(stack) : null;
		if (type == null || lines.isEmpty()) return;
		lines.add(1, Component.literal("Spawns ").withColor(0xAAAAAA)
			.append(Component.literal(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString()).withColor(0x7DD3FC)));
	}

	/** Fills the creative tabs again when they are opened next, after the setting was changed. */
	static void refreshTab() {
		CreativeModeTabsAccessor.itemstudio$setCachedParameters(null);
	}

	/** Entity types without an own spawn egg that can be summoned. */
	public static List<EntityType<?>> missing() {
		List<EntityType<?>> out = new ArrayList<>();
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			if (type.canSummon() && SpawnEggItem.byId(type).isEmpty()) out.add(type);
		}
		out.sort(Comparator.comparingInt(t -> {
			String path = BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath();
			int first = FIRST.indexOf(path);
			return first >= 0 ? first : path.contains("minecart") ? 100 : path.endsWith("boat") || path.endsWith("raft") ? 101 : 102;
		}));
		return out;
	}

	public static ItemStack egg(EntityType<?> type, HolderLookup.Provider registries) {
		ItemStack egg = new ItemStack(Items.CHICKEN_SPAWN_EGG);
		egg.set(DataComponents.ENTITY_DATA, TypedEntityData.of(type, startData(type, registries)));
		egg.set(DataComponents.ITEM_NAME, Component.empty().append(type.getDescription()).append(" Spawn Egg"));
		return egg;
	}

	/** Entities that would be invisible or gone at once without data get something to start with. */
	public static CompoundTag startData(EntityType<?> type, HolderLookup.Provider registries) {
		CompoundTag tag = new CompoundTag();
		var ops = registries.createSerializationContext(NbtOps.INSTANCE);
		String path = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
		switch (path) {
			case "block_display" -> {
				BlockState.CODEC.encodeStart(NbtOps.INSTANCE, Blocks.STONE.defaultBlockState()).result().ifPresent(t -> tag.put("block_state", t));
				// a block starts at its corner: this puts it in the middle of the clicked block
				tag.put("transformation", transformation(-0.5f, 0, -0.5f));
			}
			case "item_display" -> {
				putItem(tag, "item", Items.DIAMOND_SWORD, ops);
				// an item is held in its middle: this puts it on the ground
				tag.put("transformation", transformation(0, 0.5f, 0));
			}
			case "text_display" -> {
				tag.putString("text", "Text Display");
				tag.putString("billboard", "center");
			}
			case "item" -> putItem(tag, "Item", Items.STONE, ops);
			case "ominous_item_spawner" -> putItem(tag, "item", Items.ARROW, ops);
			case "experience_orb" -> tag.putShort("Value", (short) 10);
			default -> {
			}
		}
		// eggs turn what they spawn at random, but a display should stand straight
		if (path.endsWith("_display")) tag.put("Rotation", floats(0, 0));
		return tag;
	}

	private static void putItem(CompoundTag tag, String key, Item item, com.mojang.serialization.DynamicOps<Tag> ops) {
		ItemStack.CODEC.encodeStart(ops, new ItemStack(item)).result().ifPresent(t -> tag.put(key, t));
	}

	private static CompoundTag transformation(float x, float y, float z) {
		CompoundTag t = new CompoundTag();
		t.put("translation", floats(x, y, z));
		t.put("left_rotation", floats(0, 0, 0, 1));
		t.put("scale", floats(1, 1, 1));
		t.put("right_rotation", floats(0, 0, 0, 1));
		return t;
	}

	private static ListTag floats(float... values) {
		ListTag list = new ListTag();
		for (float v : values) list.add(FloatTag.valueOf(v));
		return list;
	}

	// ------------------------------------------------------------------ pictures

	/** An item that stands for the entity: its spawn egg, the item that places it or something fitting; may be empty. */
	public static ItemStack icon(EntityType<?> type) {
		var egg = SpawnEggItem.byId(type);
		if (egg.isPresent()) return new ItemStack(egg.get().value());
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
		Item special = id.getNamespace().equals("minecraft") ? ICONS.get(id.getPath()) : null;
		if (special != null) return new ItemStack(special);
		return switch (id.getPath()) {
			case "block_display" -> new ItemStack(Items.STONE);
			case "item_display", "item" -> new ItemStack(Items.DIAMOND_SWORD);
			case "falling_block" -> new ItemStack(Items.SAND);
			case "cushion" -> new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("red_cushion")));
			default -> new ItemStack(BuiltInRegistries.ITEM.getValue(id));
		};
	}

	/** True for eggs that spawn something else than their look says. */
	public static boolean isDisguised(ItemStack stack) {
		return spawned(stack) != null;
	}

	/** Id of what a disguised egg spawns, as if it had an item of its own ("block_display_spawn_egg"), or null. */
	public static String searchPath(ItemStack stack) {
		EntityType<?> type = spawned(stack);
		return type == null ? null : BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath() + "_spawn_egg";
	}

	private static EntityType<?> spawned(ItemStack stack) {
		if (!(stack.getItem() instanceof SpawnEggItem)) return null;
		TypedEntityData<EntityType<?>> data = stack.get(DataComponents.ENTITY_DATA);
		TypedEntityData<EntityType<?>> own = stack.getPrototype().get(DataComponents.ENTITY_DATA);
		return data == null || own == null || data.type() == own.type() ? null : data.type();
	}

	/** Draws what the egg spawns in the top left corner of the item: the count is at the bottom right. */
	public static void drawPicture(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
		if (!ModConfig.get().enabled) return;
		EntityType<?> type = spawned(stack);
		if (type == null) return;
		TypedEntityData<EntityType<?>> data = stack.get(DataComponents.ENTITY_DATA);
		ItemStack picture = PICTURES.computeIfAbsent(data, d -> picture(type, data.copyTagWithoutId()));
		if (picture.isEmpty()) return;
		g.pose().pushMatrix();
		g.pose().translate(x - 1, y - 1);
		g.pose().scale(0.6f, 0.6f);
		g.fakeItem(picture, 0, 0);
		g.pose().popMatrix();
	}

	/** Displays, items and falling blocks show their own block or item. */
	private static ItemStack picture(EntityType<?> type, CompoundTag tag) {
		ItemStack content = ItemStack.EMPTY;
		switch (BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath()) {
			case "block_display" -> content = block(tag.get("block_state"));
			case "falling_block" -> content = block(tag.get("BlockState"));
			case "item_display" -> content = item(tag.get("item"));
			case "item" -> content = item(tag.get("Item"));
			default -> {
			}
		}
		return content.isEmpty() ? icon(type) : content;
	}

	private static ItemStack block(Tag state) {
		if (state == null) return ItemStack.EMPTY;
		Block block = BlockState.CODEC.parse(NbtOps.INSTANCE, state).result().map(BlockState::getBlock).orElse(Blocks.AIR);
		return new ItemStack(block);
	}

	private static ItemStack item(Tag item) {
		var level = net.minecraft.client.Minecraft.getInstance().level;
		if (item == null || level == null) return ItemStack.EMPTY;
		return ItemStack.CODEC.parse(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), item).result().orElse(ItemStack.EMPTY);
	}
}
