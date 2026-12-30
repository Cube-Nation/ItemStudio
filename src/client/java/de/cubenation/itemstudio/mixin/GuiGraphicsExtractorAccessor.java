package de.cubenation.itemstudio.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** Drawing that the game has no public method for. */
@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsExtractorAccessor {
	/** Tooltips made of drawn parts instead of text lines, shown like every other tooltip. */
	@Invoker("setTooltipForNextFrameInternal")
	void itemstudio$setTooltip(Font font, List<ClientTooltipComponent> parts, int x, int y, ClientTooltipPositioner positioner, Identifier style, boolean replace);

	/** The area drawing is limited to at the moment, for own 3D pictures inside scrolling lists. */
	@Accessor("scissorStack")
	GuiGraphicsExtractor.ScissorStack itemstudio$getScissorStack();
}
