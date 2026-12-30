package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.model.object.banner.BannerFlagModel;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BannerRenderer;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.sprite.SpriteGetter;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import org.jspecify.annotations.Nullable;

/**
 * Banner flag in the GUI at any size. Vanilla's {@code GuiGraphicsExtractor.bannerPattern} (loom result slot) always
 * renders at 20x40; this draws the same flag, base colour and layers scaled to the given box (width : height = 1 : 2).
 */
public final class BannerPreviewRenderer extends PictureInPictureRenderer<BannerPreviewRenderer.State> {
	/** Vanilla scale for a 20 px wide flag. */
	private static final float BASE_SCALE = 16.0F;

	private final SpriteGetter sprites;

	private BannerPreviewRenderer(SpriteGetter sprites) {
		this.sprites = sprites;
	}

	/** Registers the renderer; call once from the client initializer. */
	public static void register() {
		PictureInPictureRendererRegistry.register(ctx -> new BannerPreviewRenderer(ctx.minecraft().getAtlasManager()));
	}

	/** Draws the banner into the box x..x+width, y..y+2*width. */
	public static void draw(GuiGraphicsExtractor graphics, BannerFlagModel flag, DyeColor base, BannerPatternLayers layers,
							int x, int y, int width) {
		int x1 = x + width;
		int y1 = y + width * 2;
		ScreenRectangle scissor = ((de.cubenation.itemstudio.mixin.GuiGraphicsExtractorAccessor) graphics).itemstudio$getScissorStack().peek();
		graphics.guiRenderState.addPicturesInPictureState(new State(flag, base, layers, x, y, x1, y1,
			BASE_SCALE * width / 20.0F, scissor, PictureInPictureRenderState.getBounds(x, y, x1, y1, scissor)));
	}

	public record State(BannerFlagModel flag, DyeColor baseColor, BannerPatternLayers layers, int x0, int y0, int x1, int y1,
						float scale, @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds)
		implements PictureInPictureRenderState {
	}

	@Override
	public Class<State> getRenderStateClass() {
		return State.class;
	}

	@Override
	protected void renderToTexture(State state, PoseStack poseStack, SubmitNodeCollector collector) {
		// same as vanilla's GuiBannerResultRenderer
		Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_FLAT);
		poseStack.translate(0.0F, 0.25F, 0.0F);
		collector.submitModel(state.flag(), 0.0F, poseStack, 15728880, OverlayTexture.NO_OVERLAY, -1, Sheets.BANNER_BASE, this.sprites, 0);
		BannerRenderer.submitPatterns(this.sprites, poseStack, collector, 15728880, OverlayTexture.NO_OVERLAY, state.flag(), 0.0F, true,
			state.baseColor(), state.layers());
	}

	@Override
	protected String getTextureLabel() {
		return "itemstudio banner preview";
	}
}
