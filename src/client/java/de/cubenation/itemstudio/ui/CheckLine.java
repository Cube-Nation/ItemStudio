package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/** An option as checkbox with its text and no frame: next to a field it reads as an option, not as a button of that field. */
public final class CheckLine extends AbstractWidget {
	private static final int TEXT_X = 14;

	private final boolean checked;
	private final Runnable onToggle;

	public CheckLine(Font font, int x, int y, int h, String label, boolean checked, String tooltip, Runnable onToggle) {
		super(x, y, TEXT_X + font.width(label), h, Component.literal(label));
		this.checked = checked;
		this.onToggle = onToggle;
		this.setTooltip(Tooltip.create(Component.literal(tooltip)));
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		onToggle.run();
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		ItemComponentInspectorScreen.drawCheckbox(g, getX(), getY() + (getHeight() - 9) / 2, checked, isHovered());
		g.text(Minecraft.getInstance().font, getMessage(), getX() + TEXT_X, getY() + (getHeight() - 8) / 2, checked || isHovered() ? COL_TEXT : COL_LABEL);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
