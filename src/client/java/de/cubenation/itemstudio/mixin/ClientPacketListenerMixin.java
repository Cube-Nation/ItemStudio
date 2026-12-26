package de.cubenation.itemstudio.mixin;

import de.cubenation.itemstudio.PendingWrites;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.world.entity.player.Inventory;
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

	@Inject(method = "handleContainerSetSlot", at = @At("RETURN"))
	private void itemstudio$afterSlot(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
		PendingWrites.afterUpdate(slot -> PendingWrites.indexIn(packet.getContainerId(), slot) == packet.getSlot() ? packet.getItem() : null);
	}

	@Inject(method = "handleContainerContent", at = @At("RETURN"))
	private void itemstudio$afterContent(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
		PendingWrites.afterUpdate(slot -> {
			int i = PendingWrites.indexIn(packet.containerId(), slot);
			return i >= 0 && i < packet.items().size() ? packet.items().get(i) : null;
		});
	}

	@Inject(method = "handleSetPlayerInventory", at = @At("RETURN"))
	private void itemstudio$afterInventory(ClientboundSetPlayerInventoryPacket packet, CallbackInfo ci) {
		PendingWrites.afterUpdate(slot -> slot.container instanceof Inventory && slot.getContainerSlot() == packet.slot() ? packet.contents() : null);
	}
}
