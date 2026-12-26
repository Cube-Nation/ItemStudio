package de.cubenation.itemstudio.mixin;

import de.cubenation.itemstudio.PendingWrites;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Slot updates from the server, for changes that take the server several steps (see {@link PendingWrites}). */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@Inject(method = {"handleContainerSetSlot", "handleContainerContent", "handleSetPlayerInventory"}, at = @At("HEAD"))
	private void itemstudio$beforeSlots(CallbackInfo ci) {
		PendingWrites.beforeUpdate();
	}

	@Inject(method = {"handleContainerSetSlot", "handleContainerContent", "handleSetPlayerInventory"}, at = @At("RETURN"))
	private void itemstudio$afterSlots(CallbackInfo ci) {
		PendingWrites.afterUpdate();
	}
}
