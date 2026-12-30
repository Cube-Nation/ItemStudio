package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/** Framed 3D preview that is turned by dragging. */
public final class ModelWidget extends AbstractWidget {
	private final EntityPreview.Model model;
	private final EntityPreview view;

	/** @param view keeps the angles, so pass the same one after a rebuild */
	public ModelWidget(int x, int y, int w, int h, EntityPreview.Model model, EntityPreview view) {
		super(x, y, w, h, Component.literal("Preview"));
		this.model = model;
		this.view = view;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		StudioScreen.drawPanel(graphics, getX(), getY(), width, height, COL_BG_PANE);
		model.draw(graphics, view, getX() + 3, getY() + 3, getX() + width - 3, getY() + height - 13);
		view.hint(graphics, Minecraft.getInstance().font, mouseX, mouseY, getX() + width / 2, getY() + height - 11, width - 6, null);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		view.mouseClicked(event, doubleClick);
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double dx, double dy) {
		view.mouseDragged(dx, dy);
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		view.mouseReleased();
	}

	@Override
	public void playDownSound(SoundManager sounds) {
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
