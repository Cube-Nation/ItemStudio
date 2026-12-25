package de.cubenation.itemstudio.mixin;

import de.cubenation.itemstudio.editor.FastMultiLineEditBox;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import de.cubenation.itemstudio.ContainerTools;
import net.minecraft.client.input.CharacterEvent;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla toggles the narrator on Ctrl+B unless a single-line EditBox has the focus. In this mod's editors
 * Ctrl+B means bold (Text Studio) or the user is typing in a multi-line box, so the narrator hotkey is skipped there.
 */
@Mixin(KeyboardHandler.class)
public class KeyboardHandlerMixin {
	@ModifyExpressionValue(method = "keyPress", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/GameNarrator;isActive()Z"))
	private boolean itemstudio$skipNarratorHotkey(boolean active) {
		if (!active) return false;
		Screen screen = Minecraft.getInstance().gui.screen();
		if (screen == null || !screen.getClass().getName().startsWith("de.cubenation.itemstudio.")) return active;
		if (screen instanceof de.cubenation.itemstudio.ui.TextStudioScreen) return false;
		GuiEventListener focused = screen.getFocused();
		if (focused instanceof FastMultiLineEditBox || focused instanceof MultiLineEditBox) return false;
		return active;
	}

	/** Typed characters go to the search box of the library popup (it is not a widget of the screen below it). */
	@Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
	private void itemstudio$typeIntoPopup(long window, CharacterEvent event, CallbackInfo ci) {
		if (ContainerTools.charTyped(event)) ci.cancel();
	}
}
