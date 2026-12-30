package de.cubenation.itemstudio.mixin;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import de.cubenation.itemstudio.ui.EntityOutline;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Glowing entities in a preview get their outline. */
@Mixin(PictureInPictureRenderer.class)
public abstract class PictureInPictureRendererMixin {
	@Shadow
	private GpuTextureView textureView;

	@Inject(method = "blitTexture", at = @At("TAIL"))
	private void itemstudio$outline(PictureInPictureRenderState state, GuiRenderState gui, CallbackInfo ci) {
		if (state instanceof GuiEntityRenderState entity) EntityOutline.draw(entity, textureView, gui);
	}
}
