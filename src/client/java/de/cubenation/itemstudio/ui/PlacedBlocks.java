package de.cubenation.itemstudio.ui;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * What a block item turns into when placed. A sample block entity per item (made once, never added to a world) tells
 * which components the placed block reads and how many slots it has, straight from the game code, so mod blocks work
 * too.
 */
public final class PlacedBlocks {
	private static final Map<Item, Optional<BlockEntity>> SAMPLE = new HashMap<>();

	private PlacedBlocks() {
	}

	public static Block block(ItemStack s) {
		return s.getItem() instanceof BlockItem bi ? bi.getBlock() : null;
	}

	/** The block entity the placed block would have, or null (no block, or no block entity). */
	public static BlockEntity sampleBlockEntity(ItemStack s) {
		return SAMPLE.computeIfAbsent(s.getItem(), item -> {
			Block b = block(s);
			if (!(b instanceof EntityBlock eb)) return Optional.empty();
			try {
				return Optional.ofNullable(eb.newBlockEntity(BlockPos.ZERO, b.defaultBlockState()));
			} catch (RuntimeException e) {
				return Optional.empty();
			}
		}).orElse(null);
	}

	/** Slots of the placed block (chest 27, hopper 5, shelf 3, ...), or 0 if unknown. */
	public static int slotCount(ItemStack s) {
		BlockEntity be = sampleBlockEntity(s);
		if (be instanceof Container c) return c.getContainerSize();
		// the campfire keeps its four cooking slots in a list, not as a Container
		if (be instanceof CampfireBlockEntity) return 4;
		return 0;
	}
}
