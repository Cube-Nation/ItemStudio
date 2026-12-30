package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;

/** A piece of armor as it looks when worn, without the one wearing it: an invisible armor stand has it on. */
public final class WornArmor implements EntityPreview.Model {
	private final ArmorStand stand;
	private final EquipmentSlot slot;
	private boolean failed;

	private WornArmor(ArmorStand stand, EquipmentSlot slot) {
		this.stand = stand;
		this.slot = slot;
	}

	/** @return null if the item has no look on the body (or there is no world) */
	public static WornArmor of(ItemStack stack) {
		EquipmentSlot slot = slotOf(stack);
		var level = Minecraft.getInstance().level;
		if (slot == null || level == null) return null;
		ArmorStand stand = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.LOAD);
		if (stand == null) return null;
		stand.setItemSlot(slot, stack.copy());
		stand.setInvisible(true);
		stand.setId(-1); // the renderer asks for an id, which only entities in the world have
		return new WornArmor(stand, slot);
	}

	/** The body slot in which armor is drawn on the wearer, or null. */
	public static EquipmentSlot slotOf(ItemStack stack) {
		for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			if (HumanoidArmorLayer.shouldRender(stack, slot)) return slot;
		}
		return null;
	}

	/** Draws the piece as large as it fits, also while it is turned. */
	@Override
	public void draw(GuiGraphicsExtractor graphics, EntityPreview view, int x0, int y0, int x1, int y1) {
		if (failed) return;
		// middle of the piece on the body and the room it takes, both in blocks
		float middle = switch (slot) {
			case HEAD -> 1.72f;
			case CHEST -> 1.25f;
			case LEGS -> 0.63f;
			default -> 0.22f;
		};
		float width = slot == EquipmentSlot.CHEST ? 1.2f : 0.85f;
		float height = switch (slot) {
			case CHEST -> 1.05f;
			case LEGS -> 1.15f;
			default -> 0.85f;
		};
		try {
			view.render(graphics, x0, y0, x1, y1, Math.min((x1 - x0) / width, (y1 - y0) / height), stand, middle);
		} catch (RuntimeException e) {
			// a broken renderer must not take the screen down
			failed = true;
		}
	}
}
