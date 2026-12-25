package de.cubenation.itemstudio.mixin;

import de.cubenation.itemstudio.ContainerTools;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ctrl + wheel over a stack in an inventory screen changes its count. It is handled at the very start of the wheel
 * input (low priority = runs first), before mods that hook the wheel there too (Item Scroller moves items with it), so
 * only the count changes. Without Ctrl nothing is taken.
 */
@Mixin(value = MouseHandler.class, priority = 100)
public abstract class MouseHandlerMixin {
	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void itemstudio$countWheel(long window, double xOffset, double yOffset, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (yOffset != 0 && ContainerTools.countWheel(mc, mc.gui.screen(), yOffset)) ci.cancel();
	}
}
