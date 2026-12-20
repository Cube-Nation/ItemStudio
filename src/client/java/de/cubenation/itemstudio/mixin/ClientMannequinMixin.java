package de.cubenation.itemstudio.mixin;

import de.cubenation.itemstudio.entity.SkinPoller;
import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Lets the Entity Studio preview pick up the mannequin's skin without ticking the entity (same steps as tick()). */
@Mixin(ClientMannequin.class)
public abstract class ClientMannequinMixin implements SkinPoller {
	@Shadow
	private CompletableFuture<Optional<PlayerSkin>> skinLookup;

	@Shadow
	private void setSkin(PlayerSkin skin) {
	}

	@Override
	public void itemstudio$pollSkin() {
		if (skinLookup != null && skinLookup.isDone()) {
			try {
				skinLookup.get().ifPresent(this::setSkin);
			} catch (Exception ignored) {
				// lookup failed: keep the default skin
			}
			skinLookup = null;
		}
	}
}
