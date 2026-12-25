package de.cubenation.itemstudio.mixin;

import de.cubenation.itemstudio.ui.TooltipFit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Widget tooltips that would be taller than the screen are wrapped wider, so they never run off it. */
@Mixin(Tooltip.class)
public abstract class TooltipMixin {
	@Inject(method = "splitTooltip", at = @At("RETURN"), cancellable = true)
	private static void itemstudio$fitScreen(Minecraft mc, Component message, CallbackInfoReturnable<List<FormattedCharSequence>> cir) {
		var cfg = de.cubenation.itemstudio.ModConfig.get();
		if (!cfg.enabled || !cfg.fitTooltips) return;
		List<FormattedCharSequence> lines = cir.getReturnValue();
		if (lines.size() * 10 + 16 > mc.getWindow().getGuiScaledHeight()) cir.setReturnValue(TooltipFit.split(mc.font, message, 170));
	}
}
