package de.cubenation.itemstudio.mixin;

import de.cubenation.itemstudio.ItemStudio;
import de.cubenation.itemstudio.ModConfig;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Allows pressing the Inspect keybind while hovering any slot in an inventory or container screen.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin extends Screen {
	@Shadow
	protected Slot hoveredSlot;

	protected AbstractContainerScreenMixin(Component title) {
		super(title);
	}

	@Inject(method = "getHoveredSlot", at = @At("HEAD"), cancellable = true)
	private void itemstudio$nothingUnderPopups(double x, double y, CallbackInfoReturnable<Slot> cir) {
		if (de.cubenation.itemstudio.ContainerTools.covers(this, x, y)) cir.setReturnValue(null);
	}

	@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
	private void ici$onKeyPressed(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
		if (!ModConfig.get().enabled || ItemStudio.inspectKey == null) {
			return;
		}
		if (de.cubenation.itemstudio.ContainerTools.libraryKeys((AbstractContainerScreen<?>) (Object) this, event)) {
			cir.setReturnValue(true);
			return;
		}
		if (ItemStudio.textStudioKey != null && ItemStudio.textStudioKey.matches(event)) {
			ItemStudio.openForSlot(this.minecraft, this, null);
			cir.setReturnValue(true);
			return;
		}
		// In inventories the inspect key only opens the inspector for the hovered item (never Text Studio).
		if (ItemStudio.inspectKey.matches(event) && this.hoveredSlot != null && this.hoveredSlot.hasItem()) {
			ItemStudio.openForSlot(this.minecraft, this, this.hoveredSlot);
			cir.setReturnValue(true);
		}
	}
}
