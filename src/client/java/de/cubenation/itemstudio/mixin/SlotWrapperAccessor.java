package de.cubenation.itemstudio.mixin;

import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The creative inventory shows the player's slots as {@code SlotWrapper}s whose container slot is the menu index
 * (armor 5-8, hotbar 36-44), not the inventory index. The wrapped slot has the real one.
 */
@Mixin(targets = "net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen$SlotWrapper")
public interface SlotWrapperAccessor {
	@Accessor("target")
	Slot itemstudio$getTarget();
}
