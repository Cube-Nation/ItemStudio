package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.armorstand.ArmorStandModel;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

/**
 * Posing an armor stand on its 3D preview: which body part is under the mouse, dragging a part so that it follows the
 * mouse, and three rings around the selected part that turn it around one axis each. Uses the game's own model for the
 * joints, so it also fits small armor stands. Angles are those of the {@code Pose} data, in degrees.
 */
final class PoseGizmo {
	private static final float RAD = (float) Math.PI / 180f;
	private static final int STEPS = 48;
	/** How far beside a ring it can still be grabbed, in GUI pixels. */
	private static final double RING_GRAB = 3.5;
	/** Boxes around the parts (head, body, left arm, right arm, left leg, right leg), in model pixels from the joint. */
	private static final float[][] BOXES = {
		{-4, -8, -4, 4, 0, 4}, {-4, 0, -2, 4, 12, 2}, {-1, -2, -2, 3, 10, 2}, {-3, -2, -2, 1, 10, 2}, {-2, 0, -2, 2, 12, 2}, {-2, 0, -2, 2, 12, 2},
	};

	private ArmorStandModel normal, little;
	private float[][] pose;
	private boolean arms;
	/** Model (blocks) to screen, without and with the turn of each part. */
	private final Matrix4f model = new Matrix4f();
	private final Matrix4f[] parts = new Matrix4f[6];
	private float ringRadius;
	private int selected;

	// what is being dragged
	private int dragPart = -1, dragAxis = -1;
	private double ringAngle, ringValue;
	private final Vector3f grabbed = new Vector3f();
	private final Quaternionf grabbedTurn = new Quaternionf();
	private double grabX, grabY;

	/** @param view entity space to screen, see {@link EntityPreview#toScreen()} */
	void update(Matrix4f view, float[][] pose, boolean small, boolean arms, int selected) {
		this.pose = pose;
		this.arms = arms;
		this.selected = selected;
		var models = Minecraft.getInstance().getEntityModels();
		if (small && little == null) little = new ArmorStandModel(models.bakeLayer(ModelLayers.ARMOR_STAND_SMALL));
		if (!small && normal == null) normal = new ArmorStandModel(models.bakeLayer(ModelLayers.ARMOR_STAND));
		ArmorStandModel m = small ? little : normal;
		ringRadius = small ? 0.36f : 0.6f;

		// as LivingEntityRenderer does it
		PoseStack stack = new PoseStack();
		stack.scale(-1, -1, 1);
		stack.translate(0, -1.501f, 0);
		m.root().translateAndRotate(stack);
		model.set(view).mul(stack.last().pose());
		ModelPart[] joints = {m.head, m.body, m.leftArm, m.rightArm, m.leftLeg, m.rightLeg};
		for (int i = 0; i < 6; i++) {
			joints[i].setRotation(pose[i][0] * RAD, pose[i][1] * RAD, pose[i][2] * RAD);
			stack.pushPose();
			joints[i].translateAndRotate(stack);
			parts[i] = new Matrix4f(view).mul(stack.last().pose());
			stack.popPose();
		}
	}

	private boolean shown(int part) {
		return arms || part != 2 && part != 3;
	}

	// ---------------------------------------------------------------- picking

	/** The part under the mouse, or -1. */
	int partAt(double mx, double my) {
		return hit(mx, my, null);
	}

	/** @param at receives the point that was hit, on the screen (z: depth, smaller is closer) */
	private int hit(double mx, double my, Vector3f at) {
		int best = -1;
		float bestZ = Float.MAX_VALUE;
		if (parts[0] == null) return -1;
		for (int i = 0; i < 6; i++) {
			if (!shown(i)) continue;
			Matrix4f inverse = new Matrix4f(parts[i]).invert();
			Vector3f a = inverse.transformPosition(new Vector3f((float) mx, (float) my, 0));
			Vector3f d = inverse.transformDirection(new Vector3f(0, 0, 1));
			float near = -Float.MAX_VALUE, far = Float.MAX_VALUE;
			for (int c = 0; c < 3; c++) {
				float lo = BOXES[i][c] / 16f, hi = BOXES[i][c + 3] / 16f;
				if (Math.abs(d.get(c)) < 1e-9f) {
					if (a.get(c) < lo || a.get(c) > hi) far = -Float.MAX_VALUE;
					continue;
				}
				float t0 = (lo - a.get(c)) / d.get(c), t1 = (hi - a.get(c)) / d.get(c);
				near = Math.max(near, Math.min(t0, t1));
				far = Math.min(far, Math.max(t0, t1));
			}
			if (near <= far && near < bestZ) {
				bestZ = near;
				best = i;
			}
		}
		if (best >= 0 && at != null) at.set((float) mx, (float) my, bestZ);
		return best;
	}

	/** The ring of the selected part under the mouse (0 = X, 1 = Y, 2 = Z), or -1. */
	int ringAt(double mx, double my) {
		return ring(mx, my, null);
	}

	private int ring(double mx, double my, double[] angle) {
		int best = -1;
		double bestDist = RING_GRAB;
		if (parts[0] == null || !shown(selected)) return -1;
		for (int axis = 0; axis < 3; axis++) {
			for (int i = 0; i < STEPS * 2; i++) {
				double a = Math.PI * i / STEPS;
				Vector3f p = ringPoint(axis, a);
				// the front half first where both are under the mouse
				double dist = Math.hypot(p.x - mx, p.y - my) + (p.z > joint(selected).z ? 0.5 : 0);
				if (dist < bestDist) {
					bestDist = dist;
					best = axis;
					if (angle != null) angle[0] = a;
				}
			}
		}
		return best;
	}

	private Vector3f joint(int part) {
		return parts[part].transformPosition(new Vector3f());
	}

	/** The game turns parts around Z, then Y, then X: each axis is carried along by the ones before it. */
	private Vector3f ringPoint(int axis, double angle) {
		Quaternionf frame = new Quaternionf();
		if (axis < 2) frame.rotateZ(pose[selected][2] * RAD);
		if (axis < 1) frame.rotateY(pose[selected][1] * RAD);
		float c = (float) Math.cos(angle) * ringRadius, s = (float) Math.sin(angle) * ringRadius;
		Vector3f p = axis == 0 ? new Vector3f(0, c, s) : axis == 1 ? new Vector3f(s, 0, c) : new Vector3f(c, s, 0);
		return model.transformDirection(frame.transform(p)).add(joint(selected));
	}

	// ---------------------------------------------------------------- dragging

	boolean dragging() {
		return dragPart >= 0 || dragAxis >= 0;
	}

	/** The dragged ring, or -1. */
	int dragAxis() {
		return dragAxis;
	}

	/** Starts to drag the ring or the part under the mouse; false if there is none. */
	boolean grab(double mx, double my) {
		double[] angle = new double[1];
		dragAxis = ring(mx, my, angle);
		if (dragAxis >= 0) {
			ringAngle = angle[0];
			ringValue = pose[selected][dragAxis];
			return true;
		}
		Vector3f at = new Vector3f();
		dragPart = hit(mx, my, at);
		if (dragPart < 0) return false;
		selected = dragPart;
		float[] p = pose[dragPart];
		grabbedTurn.rotationZYX(p[2] * RAD, p[1] * RAD, p[0] * RAD);
		at.sub(joint(dragPart), grabbed);
		// close to the joint a small movement would turn it wildly
		float min = 0.3f * model.getScale(new Vector3f()).x;
		if (grabbed.length() < min) grabbed.normalize(min);
		grabX = mx;
		grabY = my;
		return true;
	}

	/** Moves what is dragged to the mouse; the pose array gets the new angles. */
	void drag(double mx, double my, boolean snap) {
		if (dragAxis >= 0) dragRing(mx, my, snap);
		else if (dragPart >= 0) dragPart(mx, my, snap);
	}

	void release() {
		dragPart = dragAxis = -1;
	}

	/** The grabbed point of the ring goes along the ring to the place closest to the mouse. */
	private void dragRing(double mx, double my, boolean snap) {
		for (int i = 0; i < 8; i++) {
			Vector3f at = ringPoint(dragAxis, ringAngle), next = ringPoint(dragAxis, ringAngle + 0.01);
			double tx = (next.x - at.x) / 0.01, ty = (next.y - at.y) / 0.01;
			double size = tx * tx + ty * ty;
			double soft = 4; // where the ring points at the viewer it would jump
			double step = Mth.clamp(((mx - at.x) * tx + (my - at.y) * ty) / (size + soft), -0.4, 0.4);
			ringAngle += step;
			ringValue += step / RAD;
			if (Math.abs(step) < 0.002) break;
		}
		pose[selected][dragAxis] = round(ringValue, snap);
	}

	/** The grabbed point stays under the mouse, on a sphere around the joint. */
	private void dragPart(double mx, double my, boolean snap) {
		if (Math.hypot(mx - grabX, my - grabY) < 1) return;
		float length = grabbed.length();
		Vector3f to = new Vector3f(grabbed).add((float) (mx - grabX), (float) (my - grabY), 0);
		float flat = new Vector2f(to.x, to.y).length();
		if (flat >= length) to.set(to.x * length / flat, to.y * length / flat, 0);
		else to.z = Math.copySign((float) Math.sqrt(length * length - flat * flat), grabbed.z);
		Quaternionf screen = new Quaternionf().rotationTo(grabbed, to);
		Quaternionf view = model.getUnnormalizedRotation(new Quaternionf());
		Quaternionf turn = new Quaternionf(view).conjugate().mul(screen).mul(view).mul(grabbedTurn);
		Vector3f euler = turn.getEulerAnglesZYX(new Vector3f());
		float[] a = {euler.x / RAD, euler.y / RAD, euler.z / RAD};
		// the same turn can be written in two ways: take the one closer to the angles so far
		float[] b = {a[0] + 180, 180 - a[1], a[2] + 180};
		float[] now = pose[dragPart];
		float[] use = distance(a, now) <= distance(b, now) ? a : b;
		for (int i = 0; i < 3; i++) now[i] = round(use[i], snap);
	}

	private static float distance(float[] a, float[] b) {
		float sum = 0;
		for (int i = 0; i < 3; i++) sum += Math.abs(Mth.wrapDegrees(a[i] - b[i]));
		return sum;
	}

	private static float round(double angle, boolean snap) {
		return Mth.wrapDegrees((float) (snap ? Math.round(angle / 15) * 15 : Math.round(angle)));
	}

	// ---------------------------------------------------------------- drawing

	/** A box around a part. */
	void drawPart(GuiGraphicsExtractor g, int part, int color) {
		if (parts[0] == null || !shown(part)) return;
		float[] b = BOXES[part];
		Vector3f[] corner = new Vector3f[8];
		for (int i = 0; i < 8; i++) {
			corner[i] = parts[part].transformPosition(new Vector3f(b[(i & 1) * 3] / 16f, b[1 + (i >> 1 & 1) * 3] / 16f, b[2 + (i >> 2 & 1) * 3] / 16f));
		}
		for (int i = 0; i < 8; i++) {
			for (int bit = 1; bit < 8; bit <<= 1) if ((i & bit) == 0) line(g, corner[i], corner[i | bit], 1, color);
		}
	}

	/** @param lit the ring to emphasize, or -1 */
	void drawRings(GuiGraphicsExtractor g, int[] colors, int lit) {
		if (parts[0] == null || !shown(selected)) return;
		float middle = joint(selected).z;
		// the far halves first
		for (int half = 0; half < 2; half++) {
			for (int axis = 0; axis < 3; axis++) {
				if (dragAxis >= 0 && dragAxis != axis) continue;
				int rgb = colors[axis] & 0xFFFFFF;
				Vector3f last = ringPoint(axis, 0);
				for (int i = 1; i <= STEPS; i++) {
					Vector3f p = ringPoint(axis, 2 * Math.PI * i / STEPS);
					boolean front = last.z + p.z <= 2 * middle;
					if (front == (half == 1)) line(g, last, p, axis == lit ? 2 : 1, (front ? 0xFF000000 : 0x55000000) | rgb);
					last = p;
				}
			}
		}
		if (dragAxis >= 0) {
			Vector3f at = ringPoint(dragAxis, ringAngle);
			line(g, joint(selected), at, 1, 0xAAFFFFFF);
			g.fill(Math.round(at.x) - 2, Math.round(at.y) - 2, Math.round(at.x) + 2, Math.round(at.y) + 2, 0xFFFFFFFF);
		}
	}

	private static void line(GuiGraphicsExtractor g, Vector3f a, Vector3f b, float width, int color) {
		float length = (float) Math.hypot(b.x - a.x, b.y - a.y);
		if (length < 0.01f) return;
		var stack = g.pose();
		stack.pushMatrix();
		stack.translate(a.x, a.y);
		stack.rotate((float) Math.atan2(b.y - a.y, b.x - a.x));
		stack.scale(length + 0.3f, width);
		stack.translate(0, -0.5f);
		g.fill(0, 0, 1, 1, color);
		stack.popMatrix();
	}
}
