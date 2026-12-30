package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.DisplayEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 3D entity preview that is turned by dragging (left/right: around, up/down: tilt) instead of following the mouse.
 * Keeps its angles across rebuilds of the screen. Rendering follows the vanilla inventory preview.
 */
public final class EntityPreview {
	/** Something that can be shown and turned: a mob or a worn piece of armor. */
	public interface Model {
		void draw(GuiGraphicsExtractor graphics, EntityPreview view, int x0, int y0, int x1, int y1);
	}

	private static final float DEFAULT_YAW = -25f;
	private static final float DEFAULT_PITCH = 8f;

	private float yaw = DEFAULT_YAW;
	private float pitch = DEFAULT_PITCH;
	private boolean dragging;
	/** Color of the outline, null = doesn't glow. */
	Integer glow;
	private final org.joml.Matrix4f toScreen = new org.joml.Matrix4f();
	private int x0, y0, x1, y1;

	/** Draws the entity into the box; scale in pixels per block. Throws if the renderer fails (caller drops it). */
	public void render(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, float scale, Entity entity) {
		render(graphics, x0, y0, x1, y1, scale, entity, Float.NaN);
	}

	/** @param middle height in blocks that is shown in the middle of the box and turned around, NaN = half the entity */
	void render(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, float scale, Entity entity, float middle) {
		this.x0 = x0;
		this.y0 = y0;
		this.x1 = x1;
		this.y1 = y1;
		if (entity instanceof de.cubenation.itemstudio.entity.SkinPoller poller) {
			poller.itemstudio$pollSkin();
		}
		EntityRenderState state = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity).createRenderState(entity, 1.0f);
		state.shadowPieces.clear();
		// the outline of the game only works in the world
		state.outlineColor = 0;
		state.setData(EntityOutline.COLOR, glow);
		if (state instanceof DisplayEntityRenderState display) {
			// "turns to player" turns to the viewer of the preview
			display.cameraYRot = 180.0f - yaw;
			display.cameraXRot = -pitch;
		}
		if (state instanceof LivingEntityRenderState living) {
			living.bodyRot = 180.0f + yaw;
			living.yRot = 0.0f;
			living.xRot = 0.0f;
			living.boundingBoxWidth /= living.scale;
			living.boundingBoxHeight /= living.scale;
			living.scale = 1.0f;
		}
		// boats, carts and cushions say more from above; what hangs on a wall is seen from the front
		boolean flat = !(state instanceof LivingEntityRenderState) && !(entity instanceof net.minecraft.world.entity.decoration.HangingEntity)
			&& !(entity instanceof Display.ItemDisplay) && !(entity instanceof Display.TextDisplay);
		Quaternionf camera = new Quaternionf().rotateX((flat ? pitch - 33f : pitch) * ((float) Math.PI / 180f));
		Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI).mul(camera);
		// the renderer turns around the feet: shift by the rotated half height so the model turns around its middle
		Vector3f offset;
		if (state instanceof LivingEntityRenderState) {
			offset = rotation.transform(new Vector3f(0.0f, Float.isNaN(middle) ? -state.boundingBoxHeight / 2.0f : -middle, 0.0f));
			if (Float.isNaN(middle)) offset.y += 0.0625f;
		} else {
			// boats, frames, cushions … have no body to turn, so everything is turned; frames and paintings are not above their position
			var center = box(entity).getCenter().subtract(entity.position());
			rotation.rotateY((180.0f - yaw) * ((float) Math.PI / 180f));
			offset = rotation.transform(new Vector3f((float) -center.x, (float) -center.y, (float) -center.z));
		}
		toScreen.translation((x0 + x1) / 2f, (y0 + y1) / 2f, 0).scale(scale).translate(offset).rotate(rotation).rotateY(-yaw * ((float) Math.PI / 180f));
		graphics.entity(state, scale, offset, rotation, camera, x0, y0, x1, y1);
	}

	/** The box of the entity; displays have none, so it is worked out from what they show. */
	private static AABB box(Entity entity) {
		if (!(entity instanceof Display display) || display.renderState() == null) return entity.getBoundingBox();
		// blocks start at their corner, items at their middle, text stands on its bottom line
		Vector3f from = new Vector3f(0, 0, 0), to = new Vector3f(1, 1, 1);
		if (display instanceof Display.ItemDisplay) {
			from.set(-0.5f);
			to.set(0.5f);
		} else if (display instanceof Display.TextDisplay text && text.textRenderState() != null) {
			var font = Minecraft.getInstance().font;
			var lines = font.split(text.textRenderState().text(), text.textRenderState().lineWidth());
			float half = Math.max(4, lines.stream().mapToInt(font::width).max().orElse(0)) * 0.0125f;
			from.set(-half, 0, 0);
			to.set(half, Math.max(1, lines.size()) * 0.25f, 0);
		}
		var matrix = display.renderState().transformation().get(1).getMatrix();
		Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
		for (int i = 0; i < 8; i++) {
			Vector3f corner = matrix.transformPosition(new Vector3f((i & 1) == 0 ? from.x : to.x, (i & 2) == 0 ? from.y : to.y, (i & 4) == 0 ? from.z : to.z));
			min.min(corner);
			max.max(corner);
		}
		return new AABB(min.x, min.y, min.z, max.x, max.y, max.z).move(entity.position());
	}

	/**
	 * Room an entity takes in blocks: the model can be larger than the hitbox (the head of a horse).
	 *
	 * @param radius around the axis it is turned by
	 */
	record Bounds(float radius, float bottom, float top) {
		static Bounds of(Entity entity) {
			if (!(entity instanceof LivingEntity)) {
				var box = box(entity);
				float width = (float) Math.max(entity.getBbWidth(), Math.max(box.getXsize(), box.getZsize()));
				// looked at from above, so the depth takes height as well
				return new Bounds(width * (entity instanceof Display.TextDisplay ? 0.55f : 0.95f), 0, (float) Math.max(entity.getBbHeight(), box.getYsize()) + width * 0.3f);
			}
			float[] b = {entity.getBbWidth() / 2, 0, entity.getBbHeight()};
			try {
				if (Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity) instanceof LivingEntityRenderer<?, ?, ?> renderer) {
					// large salmon and slimes are drawn larger than their model
					float size = Math.max(1, entity.getBbWidth() / Math.max(0.1f, entity.getType().getWidth()));
					renderer.getModel().root().getExtentsForGui(new com.mojang.blaze3d.vertex.PoseStack(), p -> {
						// models hang upside down from 1.5 blocks above the ground
						float y = (1.501f - p.y()) * size;
						b[0] = Math.max(b[0], (float) Math.hypot(p.x(), p.z()) * size);
						b[1] = Math.min(b[1], y);
						b[2] = Math.max(b[2], y);
					});
				}
			} catch (RuntimeException e) {
				// a model of another mod: the hitbox has to do
			}
			return new Bounds(b[0], b[1], b[2]);
		}

		Bounds and(Bounds o) {
			return new Bounds(Math.max(radius, o.radius), Math.min(bottom, o.bottom), Math.max(top, o.top));
		}

		float middle() {
			return (bottom + top) / 2;
		}

		/** Pixels per block so that it fits, also while it is turned around. */
		float scale(float width, float height) {
			return Math.max(4, Math.min(height / Math.max(0.6f, top - bottom + radius * 0.3f), width / Math.max(0.9f, radius * 2)) * 0.95f);
		}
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
