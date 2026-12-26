package de.cubenation.itemstudio.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** Tooltips made of drawn parts instead of text lines, shown like every other tooltip. */
@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsExtractorAccessor {
	@Invoker("setTooltipForNextFrameInternal")
	void itemstudio$setTooltip(Font font, List<ClientTooltipComponent> parts, int x, int y, ClientTooltipPositioner positioner, Identifier style, boolean replace);
}
