package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Base of the popups: a framed panel in the middle with a title, the parent screen dimmed behind it. Closing returns
 * to the parent. {@code init()} calls {@link #layoutPanel} and then adds its widgets.
 */
public abstract class PopupScreen extends Screen {
	private static final int COL_DIM = 0x99000000;
	private static final int COL_PANEL = 0xF00F172A;

	protected final Screen parent;
	protected int px, py, pw, ph;
	/** Pixels from the top of the panel to the title. */
	protected int titleOffset = 8;

	protected PopupScreen(Screen parent, Component title) {
		super(title);
		this.parent = parent;
	}

	/** Centers a panel of this size; call first in {@code init()}. */
	protected void layoutPanel(int w, int h) {
		pw = w;
		ph = h;
		px = (this.width - w) / 2;
		py = (this.height - h) / 2;
	}

	protected boolean dimsParent() {
		return true;
	}

	/** Draws on the panel, below the widgets. */
	protected void renderPanel(GuiGraphicsExtractor graphics) {
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (parent != null) {
			try {
				parent.extractRenderState(graphics, -1, -1, partialTick);
			} catch (RuntimeException ignored) {
				// the parent behind the popup is only decoration
			}
		}
		if (dimsParent()) graphics.fill(0, 0, this.width, this.height, COL_DIM);
		StudioScreen.drawPanel(graphics, px, py, pw, ph, COL_PANEL, COL_BLUE);
		graphics.text(this.font, this.title, px + 8, py + titleOffset, COL_TEXT);
		renderPanel(graphics);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
