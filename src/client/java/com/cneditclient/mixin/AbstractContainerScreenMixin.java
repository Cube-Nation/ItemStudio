package com.cneditclient.mixin;

import com.cneditclient.CNEditClient;
import com.cneditclient.ModConfig;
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

	@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
	private void ici$onKeyPressed(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
		if (!ModConfig.get().enabled || CNEditClient.inspectKey == null) {
			return;
		}
		if (CNEditClient.textStudioKey != null && CNEditClient.textStudioKey.matches(event)) {
			CNEditClient.openForSlot(this.minecraft, this, null);
			cir.setReturnValue(true);
			return;
		}
		if (CNEditClient.inspectKey.matches(event)) {
			CNEditClient.openForSlot(this.minecraft, this, this.hoveredSlot);
			cir.setReturnValue(true);
		}
	}
}
