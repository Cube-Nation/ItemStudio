package de.cubenation.itemstudio.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Safety net for every tooltip (item tooltips with long lore included): its position is kept inside the screen (a
 * widget tooltip placed above its widget could start above the top edge), and one still taller than the screen (after
 * wrapping it wider, see TooltipFit) is drawn scaled down so it fits.
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiTooltipFitMixin {
	@Unique
	private boolean itemstudio$scaling;

	@Shadow
	public abstract int guiHeight();

	@Shadow
	public abstract org.joml.Matrix3x2fStack pose();

	@Shadow
	public abstract void tooltip(Font font, List<ClientTooltipComponent> lines, int x, int y, ClientTooltipPositioner positioner,
								 Identifier style, boolean focused);

	/** No tooltips of the inventory (its tabs, buttons, …) while the mouse is on one of our popups over it. */
	@Inject(method = "setTooltipForNextFrameInternal*", at = @At("HEAD"), cancellable = true)
	private void itemstudio$underPopup(CallbackInfo ci) {
		if (de.cubenation.itemstudio.ContainerTools.coversMouse()) ci.cancel();
	}

	@Inject(method = "tooltip", at = @At("HEAD"), cancellable = true)
	private void itemstudio$fitHeight(Font font, List<ClientTooltipComponent> lines, int x, int y, ClientTooltipPositioner positioner,
									  Identifier style, boolean focused, CallbackInfo ci) {
		if (itemstudio$scaling || lines.isEmpty()) return;
		var cfg = de.cubenation.itemstudio.ModConfig.get();
		if (!cfg.enabled || !cfg.fitTooltips) return;
		int h = 8;
		for (ClientTooltipComponent c : lines) h += c.getHeight(font);
		int room = guiHeight() - 8;
		if (room <= 0) return;
		float s = h <= room ? 1f : Math.max(0.3f, room / (float) h);
		ci.cancel();
		itemstudio$scaling = true;
		pose().pushMatrix();
		if (s < 1f) pose().scale(s, s);
		try {
			// the positioner works in the scaled space, where the screen is 1/s as large; the result is kept on screen
			tooltip(font, lines, Math.round(x / s), Math.round(y / s), (sw, sh, mx, my, tw, th) -> {
				int w = Math.round(sw / s);
				int hh = Math.round(sh / s);
				org.joml.Vector2ic p = positioner.positionTooltip(w, hh, mx, my, tw, th);
				int px = Math.max(4, Math.min(p.x(), w - tw - 4));
				int py = Math.max(4, Math.min(p.y(), hh - th - 4));
				return new org.joml.Vector2i(px, py);
			}, style, focused);
		} finally {
			pose().popMatrix();
			itemstudio$scaling = false;
		}
	}
}
