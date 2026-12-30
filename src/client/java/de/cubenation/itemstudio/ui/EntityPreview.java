package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 3D entity preview that is turned by dragging (left/right: around, up/down: tilt) instead of following the mouse.
 * Keeps its angles across rebuilds of the screen. Rendering follows the vanilla inventory preview.
 */
public final class EntityPreview {
	private static final float DEFAULT_YAW = -25f;
	private static final float DEFAULT_PITCH = 8f;

	private float yaw = DEFAULT_YAW;
	private float pitch = DEFAULT_PITCH;
	private boolean dragging;
	private final org.joml.Matrix4f toScreen = new org.joml.Matrix4f();
	private int x0, y0, x1, y1;

	/** Draws the entity into the box; scale in pixels per block. Throws if the renderer fails (caller drops it). */
	public void render(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int scale, LivingEntity entity) {
		render(graphics, x0, y0, x1, y1, scale, entity, Float.NaN);
	}

	/** @param middle height in blocks that is shown in the middle of the box and turned around, NaN = half the entity */
	void render(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, float scale, LivingEntity entity, float middle) {
		this.x0 = x0;
		this.y0 = y0;
		this.x1 = x1;
		this.y1 = y1;
		if (entity instanceof de.cubenation.itemstudio.entity.SkinPoller poller) {
			poller.itemstudio$pollSkin();
		}
		EntityRenderState state = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity).createRenderState(entity, 1.0f);
		state.shadowPieces.clear();
		state.outlineColor = 0;
		if (state instanceof LivingEntityRenderState living) {
			living.bodyRot = 180.0f + yaw;
			living.yRot = 0.0f;
			living.xRot = 0.0f;
			living.boundingBoxWidth /= living.scale;
			living.boundingBoxHeight /= living.scale;
			living.scale = 1.0f;
		}
		Quaternionf camera = new Quaternionf().rotateX(pitch * ((float) Math.PI / 180f));
		Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI).mul(camera);
		// the renderer turns around the feet: shift by the rotated half height so the model turns around its middle
		Vector3f offset = rotation.transform(new Vector3f(0.0f, Float.isNaN(middle) ? -state.boundingBoxHeight / 2.0f : -middle, 0.0f));
		if (Float.isNaN(middle)) offset.y += 0.0625f;
		toScreen.translation((x0 + x1) / 2f, (y0 + y1) / 2f, 0).scale(scale).translate(offset).rotate(rotation).rotateY(-yaw * ((float) Math.PI / 180f));
		graphics.entity(state, scale, offset, rotation, camera, x0, y0, x1, y1);
	}

	/** From the entity (in blocks, turned as in the last frame) to the screen; a smaller z is closer to the viewer. */
	org.joml.Matrix4f toScreen() {
		return toScreen;
	}

	/**
	 * Hint line under the preview ("◀ Drag to turn ▶", brighter while hovered) and the move cursor over the preview,
	 * so it is clear the model can be turned.
	 *
	 * @param other what else the mouse is on (shown instead, and dragging doesn't turn the model), or null
	 */
	public void hint(GuiGraphicsExtractor graphics, net.minecraft.client.gui.Font font, int mouseX, int mouseY, int centerX, int y, int width, String other) {
		pollDrag(mouseX, mouseY, other != null);
		if (other != null) {
			graphics.requestCursor(com.mojang.blaze3d.platform.cursor.CursorTypes.POINTING_HAND);
			graphics.centeredText(font, FormBuilder.cut(font, other, width), centerX, y, 0xFFE2E8F0);
			return;
		}
		boolean active = dragging || polling || contains(mouseX, mouseY);
		if (active) graphics.requestCursor(com.mojang.blaze3d.platform.cursor.CursorTypes.RESIZE_ALL);
		String text = font.width("◀ Drag to turn ▶") <= width ? "◀ Drag to turn ▶" : FormBuilder.cut(font, "Drag to turn", width);
		graphics.centeredText(font, text, centerX, y, active ? 0xFFE2E8F0 : 0xFF94A3B8);
	}

	/** Turns the model by this many pixels of mouse movement. */
	void turn(double dx, double dy) {
		yaw = (yaw - (float) dx * 1.5f) % 360f;
		pitch = Math.max(-60f, Math.min(60f, pitch - (float) dy));
	}

	private boolean wasDown;
	private boolean polling;
	private int lastX, lastY;

	/**
	 * Turns the model from the real button state (SDL) each frame, so turning works even where another mod swallows
	 * the screen's drag events. While this drives the model, the drag events are ignored so nothing turns twice;
	 * input that bypasses SDL (the game tests) still turns it through the events.
	 */
	private void pollDrag(int mouseX, int mouseY, boolean taken) {
		boolean down = leftDown();
		if (down && !wasDown) polling = !taken && contains(mouseX, mouseY);
		else if (!down) polling = false;
		if (polling && wasDown) {
			turn(mouseX - lastX, mouseY - lastY);
		}
		wasDown = down;
		lastX = mouseX;
		lastY = mouseY;
	}

	static boolean leftDown() {
		try {
			return (org.lwjgl.sdl.SDLMouse.SDL_GetMouseState(null, null) & org.lwjgl.sdl.SDLMouse.SDL_BUTTON_LMASK) != 0;
		} catch (Throwable t) {
			return false;
		}
	}

	public boolean contains(double mx, double my) {
		return mx >= x0 && mx < x1 && my >= y0 && my < y1;
	}

	/** Starts a drag on a left click inside the preview; a double click resets the view. */
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT || !contains(event.x(), event.y())) return false;
		if (doubleClick) {
			yaw = DEFAULT_YAW;
			pitch = DEFAULT_PITCH;
		}
		dragging = true;
		return true;
	}

	public boolean mouseDragged(double dx, double dy) {
		if (!dragging) return false;
		if (polling) return true;
		turn(dx, dy);
		return true;
	}

	public boolean mouseReleased() {
		boolean was = dragging;
		dragging = false;
		return was;
	}
}
