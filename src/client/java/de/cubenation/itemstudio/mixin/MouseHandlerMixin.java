package de.cubenation.itemstudio.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import de.cubenation.itemstudio.ContainerTools;
import de.cubenation.itemstudio.InspectKey;
import de.cubenation.itemstudio.ItemStudio;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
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
	/** A mouse button can be part of a shortcut too, or be the inspect key itself. */
	@Inject(method = "onButton", at = @At("HEAD"))
	private void itemstudio$watchShortcuts(long window, MouseButtonInfo button, int action, CallbackInfo ci) {
		if (action == InputConstants.PRESS && ItemStudio.inspectKey != null) {
			InputConstants.Key pressed = InputConstants.Type.MOUSE.getOrCreate(button.button());
			InspectKey.pressed(ItemStudio.inspectKey.matches(pressed), key -> key.matches(pressed));
		}
	}

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void itemstudio$countWheel(long window, double xOffset, double yOffset, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (yOffset != 0 && ContainerTools.countWheel(mc, mc.gui.screen(), yOffset)) ci.cancel();
	}
}
