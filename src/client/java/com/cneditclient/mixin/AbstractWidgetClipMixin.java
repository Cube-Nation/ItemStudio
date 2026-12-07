package com.cneditclient.mixin;

import com.cneditclient.ui.WidgetClip;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Applies {@link WidgetClip}: scissor while drawing, no mouse hits outside the clip. */
@Mixin(AbstractWidget.class)
public abstract class AbstractWidgetClipMixin {
	@Unique
	private boolean cnedit$scissored;

	@Inject(method = "extractRenderState", at = @At("HEAD"))
	private void cnedit$clipStart(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		AbstractWidget self = (AbstractWidget) (Object) this;
		int[] c = WidgetClip.get(self);
		cnedit$scissored = c != null && self.visible && WidgetClip.cut(self, c);
		if (cnedit$scissored) graphics.enableScissor(c[0], c[1], c[2], c[3]);
	}

	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void cnedit$clipEnd(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		if (cnedit$scissored) {
			cnedit$scissored = false;
			graphics.disableScissor();
		}
	}

	@Inject(method = "isMouseOver", at = @At("HEAD"), cancellable = true)
	private void cnedit$clipMouse(double mouseX, double mouseY, CallbackInfoReturnable<Boolean> cir) {
		if (WidgetClip.outside((AbstractWidget) (Object) this, mouseX, mouseY)) cir.setReturnValue(false);
	}
}
