package de.cubenation.itemstudio.mixin;

import de.cubenation.itemstudio.SpawnEggs;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Spawn eggs that spawn something else than their look says show it in the corner. */
@Mixin(GuiGraphicsExtractor.class)
public abstract class SpawnEggPictureMixin {
	@Inject(method = "itemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V", at = @At("HEAD"))
	private void itemstudio$spawnEggPicture(Font font, ItemStack stack, int x, int y, String count, CallbackInfo ci) {
		if (!stack.isEmpty()) SpawnEggs.drawPicture((GuiGraphicsExtractor) (Object) this, stack, x, y);
	}
}
