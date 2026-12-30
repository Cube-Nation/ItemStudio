package de.cubenation.itemstudio.gametest;

import de.cubenation.itemstudio.entity.EntityEdit;
import de.cubenation.itemstudio.entity.EntityFields;
import de.cubenation.itemstudio.entity.EntityProbe;
import de.cubenation.itemstudio.ui.PoseScreen;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityTypes;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.lang.reflect.Method;

/**
 * Pose Studio on the 3D model: a dragged body part stays under the mouse, a ring turns only its own axis and by the
 * angle it was dragged. Normal and small armor stand; takes a picture of each ({@code pose_drag_*}).
 */
final class PoseTest {
	private static final int LEFT = 1;
	private static final int RIGHT_ARM = 3;

	private PoseTest() {
	}

	static void run(ClientGameTestContext context) {
		for (boolean small : new boolean[]{false, true}) {
			context.runOnClient(mc -> {
				CompoundTag stand = new CompoundTag();
				stand.putBoolean("ShowArms", true);
				stand.putBoolean("Small", small);
				mc.gui.setScreen(new PoseScreen(null, new EntityEdit(stand, EntityProbe.of(EntityTypes.ARMOR_STAND), mc.level.registryAccess()), () -> { }));
			});
			context.waitTicks(10);
			dragArm(context, small);
			for (int axis = 0; axis < 3; axis++) dragRing(context, axis);
			context.runOnClient(mc -> mc.gui.setScreen(null));
		}
	}

	private static void dragArm(ClientGameTestContext context, boolean small) {
		Vector3f hand = context.computeOnClient(mc -> parts()[RIGHT_ARM].transformPosition(new Vector3f(-1 / 16f, 9 / 16f, 0)));
		int hit = context.computeOnClient(mc -> (int) call("partAt", new Class[]{double.class, double.class}, (double) hand.x, (double) hand.y));
		if (hit != RIGHT_ARM) throw new AssertionError("Part under the hand is " + hit);
		cursor(context, hand.x, hand.y);
		context.waitTicks(2);
		context.takeScreenshot(small ? "pose_hover_small" : "pose_hover");
		context.getInput().holdMouse(LEFT);
		context.waitTick();
		Vector3f held = context.computeOnClient(mc -> new Matrix4f(parts()[RIGHT_ARM]).invert().transformPosition(
			parts()[RIGHT_ARM].transformPosition(new Vector3f()).add((Vector3f) PreviewInteractionTest.get(gizmo(), "grabbed"))));
		float reach = small ? 5 : 10;
		for (int i = 1; i <= 5; i++) {
			cursor(context, hand.x - reach * i / 5, hand.y - reach * i / 5);
			context.waitTick();
		}
		context.waitTicks(2);
		context.takeScreenshot(small ? "pose_drag_small" : "pose_drag");
		Vector3f now = context.computeOnClient(mc -> parts()[RIGHT_ARM].transformPosition(new Vector3f(held)));
		context.getInput().releaseMouse(LEFT);
		context.waitTicks(2);
		double off = Math.hypot(now.x - (hand.x - reach), now.y - (hand.y - reach));
		System.out.println("[pose-test] small " + small + ": arm " + java.util.Arrays.toString(pose(context)[RIGHT_ARM]) + ", " + off + " px off the mouse");
		if (off > 1.5) throw new AssertionError("The dragged arm is " + off + " px away from the mouse");
	}

	private static void dragRing(ClientGameTestContext context, int axis) {
		context.runOnClient(mc -> {
			float[][] pose = (float[][]) PreviewInteractionTest.get(mc.gui.screen(), "pose");
			pose[RIGHT_ARM] = new float[]{-30, 20, 15};
		});
		context.waitTicks(3);
		// where the ring runs across the screen and no other ring is in the way
		double from = context.computeOnClient(mc -> {
			double best = -1, longest = 0;
			for (int i = 0; i < 96; i++) {
				double a = Math.PI * i / 48;
				Vector3f p = ring(axis, a), q = ring(axis, a + 0.5);
				if ((int) call("ringAt", new Class[]{double.class, double.class}, (double) p.x, (double) p.y) != axis) continue;
				double length = Math.hypot(q.x - p.x, q.y - p.y);
				if (length > longest) {
					longest = length;
					best = a;
				}
			}
			return best;
		});
		Vector3f start = context.computeOnClient(mc -> ring(axis, from));
		cursor(context, start.x, start.y);
		context.waitTick();
		context.getInput().holdMouse(LEFT);
		context.waitTick();
		for (int i = 1; i <= 5; i++) {
			double a = from + 0.1 * i;
			// the ring itself doesn't move while it is dragged
			Vector3f to = context.computeOnClient(mc -> ring(axis, a));
			cursor(context, to.x, to.y);
			context.waitTick();
		}
		context.getInput().releaseMouse(LEFT);
		context.waitTicks(2);
		float[] now = pose(context)[RIGHT_ARM];
		System.out.println("[pose-test] ring " + axis + ": " + java.util.Arrays.toString(now));
		float[] want = {-30, 20, 15};
		want[axis] += (float) Math.toDegrees(0.5);
		for (int i = 0; i < 3; i++) {
			if (Math.abs(now[i] - want[i]) > (i == axis ? 6 : 0.01)) {
				throw new AssertionError("Ring " + axis + " gave " + java.util.Arrays.toString(now) + " instead of " + java.util.Arrays.toString(want));
			}
		}
	}

	private static float[][] pose(ClientGameTestContext context) {
		return context.computeOnClient(mc -> (float[][]) PreviewInteractionTest.get(mc.gui.screen(), "pose"));
	}

	private static void cursor(ClientGameTestContext context, double x, double y) {
		double scale = context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
		context.getInput().setCursorPos(x * scale, y * scale);
	}

	private static Object gizmo() {
		return PreviewInteractionTest.get(Minecraft.getInstance().gui.screen(), "gizmo");
	}

	private static Matrix4f[] parts() {
		return (Matrix4f[]) PreviewInteractionTest.get(gizmo(), "parts");
	}

	private static Vector3f ring(int axis, double angle) {
		return (Vector3f) call("ringPoint", new Class[]{int.class, double.class}, axis, angle);
	}

	private static Object call(String name, Class<?>[] types, Object... args) {
		try {
			Object gizmo = gizmo();
			Method m = gizmo.getClass().getDeclaredMethod(name, types);
			m.setAccessible(true);
			return m.invoke(gizmo, args);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}
}
