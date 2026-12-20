package de.cubenation.itemstudio.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Position, size and hovered slot of any inventory screen, for the inventory tools (ContainerTools). */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
	@Accessor("hoveredSlot")
	Slot itemstudio$hoveredSlot();

	@Accessor("leftPos")
	int itemstudio$leftPos();

	@Accessor("topPos")
	int itemstudio$topPos();

	@Accessor("imageWidth")
	int itemstudio$imageWidth();

	@Accessor("imageHeight")
	int itemstudio$imageHeight();
}
