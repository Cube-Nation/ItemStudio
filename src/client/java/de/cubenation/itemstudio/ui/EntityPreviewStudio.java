package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/** A studio with a live preview of the edited entity in one column; drag over it to turn the entity. */
abstract class EntityPreviewStudio extends StudioScreen {
	/** Column of the preview, as high as the content area; width 0 = not shown. */
	protected int previewX, previewW;
	/** Set when the data changed: the entity is then created again. */
	protected boolean previewDirty = true;
	private Entity preview;
	protected final EntityPreview view = new EntityPreview();

	protected EntityPreviewStudio(Screen parent, Component title) {
		super(parent, title);
	}

	/** The entity with the current data (null = can't be created). */
	protected abstract Entity createPreview();

	/** Pixels per block. */
	protected abstract float previewScale(Entity entity);

	/** Height in blocks that is shown in the middle, NaN = half the entity. */
	protected float previewMiddle(Entity entity) {
		return Float.NaN;
	}

	/** There is no entity to show. */
	protected abstract void drawNoPreview(GuiGraphicsExtractor graphics);

	/** Draws on top of the entity. @return what of it is under the mouse and can be dragged itself, or null */
	protected String drawOnPreview(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		return null;
	}

	/** The renderer threw an exception; the entity is already dropped. */
	protected void previewFailed() {
	}

	@Override
	protected void renderBehind(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (previewW <= 0) return;
		if (previewDirty) {
			preview = createPreview();
			previewDirty = false;
		}
		if (preview == null) {
			drawNoPreview(graphics);
			return;
		}
		int x = previewX, w = previewW, bottom = contentY + contentH;
		float scale = previewScale(preview);
		try {
			view.render(graphics, x + 4, contentY + 4, x + w - 4, bottom - 16, scale, preview, previewMiddle(preview));
		} catch (RuntimeException e) {
			// a renderer that needs a real world must not take the game down: drop the preview instead
			preview = null;
			previewFailed();
		}
		String other = preview == null ? null : drawOnPreview(graphics, mouseX, mouseY);
		view.hint(graphics, this.font, mouseX, mouseY, x + w / 2, bottom - 12, w - 6, other);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (previewW > 0 && view.mouseClicked(event, doubleClick)) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (view.mouseDragged(dx, dy)) return true;
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (view.mouseReleased()) return true;
		return super.mouseReleased(event);
	}
}
