package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import net.minecraft.resources.Identifier;

/** Outline of glowing entities in a preview: the game draws it only in the world, as an effect over the whole screen. */
public final class EntityOutline {
	/** RGB of the outline, set on the render state of the entity. */
	static final RenderStateDataKey<Integer> COLOR = RenderStateDataKey.create(() -> "itemstudio:outline");

	private static final RenderPipeline PIPELINE = RenderPipeline.builder()
		.withLocation(Identifier.fromNamespaceAndPath("itemstudio", "pipeline/entity_outline"))
		.withBindGroupLayout(BindGroupLayouts.PROJECTION)
		.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
		.withVertexShader("core/position_tex_color")
		.withFragmentShader(Identifier.fromNamespaceAndPath("itemstudio", "core/entity_outline"))
		.withBindGroupLayout(BindGroupLayouts.SAMPLER0)
		.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
		.withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
		.withPrimitiveTopology(PrimitiveTopology.QUADS)
		.build();

	private EntityOutline() {
	}

	/** @param picture the entity as it was drawn for the GUI */
	public static void draw(GuiEntityRenderState state, GpuTextureView picture, GuiRenderState gui) {
		Integer color = state.renderState().getData(COLOR);
		if (color == null) return;
		gui.addBlitToCurrentLayer(new BlitRenderState(PIPELINE,
			TextureSetup.singleTexture(picture, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST)),
			state.pose(), state.x0(), state.y0(), state.x1(), state.y1(), 0, 1, 1, 0, 0xFF000000 | color, state.scissorArea(), null));
	}
}
