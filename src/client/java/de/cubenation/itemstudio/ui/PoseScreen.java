package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import de.cubenation.itemstudio.entity.EntityEdit;
import de.cubenation.itemstudio.entity.EntityFields;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Armor stand pose, edited on the 3D model: drag a body part and it follows the mouse, or turn it around one axis with
 * the colored rings ({@link PoseGizmo}); dragging beside the stand looks around. On the right the same with buttons
 * and three sliders in degrees, plus presets and mirroring.
 */
public class PoseScreen extends EntityPreviewStudio {
	private static final String[] PART_LABELS = {"Head", "Body", "Left arm", "Right arm", "Left leg", "Right leg"};
	/** Body layout of the part buttons (index into PARTS); seen from the front, so the stand's right arm is on the left. */
	private static final int[][] PART_GRID = {{-1, 0, -1}, {3, 1, 2}, {5, -1, 4}};
	/** What the X, Y and Z angle of head, body and limbs do: name, below 0°, above 0°. Left and right are the stand's own. */
	private static final String[][] HEAD_AXES = {{"Nod", "Up", "Down"}, {"Turn", "Left", "Right"}, {"Tilt", "Right", "Left"}};
	private static final String[][] BODY_AXES = {{"Lean", "Back", "Front"}, {"Turn", "Left", "Right"}, {"Tilt", "Right", "Left"}};
	private static final String[][] LEFT_AXES = {{"Swing", "Front", "Back"}, {"Twist", "Left", "Right"}, {"Spread", "Out", "In"}};
	private static final String[][] RIGHT_AXES = {{"Swing", "Front", "Back"}, {"Twist", "Left", "Right"}, {"Spread", "In", "Out"}};
	private static final String[] RING_NAMES = {"red", "green", "blue"};
	private static final int[] AXIS_COLORS = {0xFFF87171, 0xFF4ADE80, 0xFF60A5FA};

	private final EntityEdit edit;
	private final Runnable onDone;
	private final float[][] pose = new float[6][3];
	private final boolean hadArms;
	private boolean showArms;
	private int part = 3;
	private final PoseGizmo gizmo = new PoseGizmo();
	private final AngleSlider[] sliders = new AngleSlider[3];
	private final StyledButton[] partButtons = new StyledButton[6];
	/** The left button was seen pressed while dragging on the model, so its release can be seen too. */
	private boolean dragSeen;

	private String[][] axes() {
		return part == 0 ? HEAD_AXES : part == 1 ? BODY_AXES : part % 2 == 0 ? LEFT_AXES : RIGHT_AXES;
	}

	private static boolean isArm(int part) {
		return part == 2 || part == 3;
	}

	/** Edits the pose in {@code edit} (written on Done). */
	public PoseScreen(Screen parent, EntityEdit edit, Runnable onDone) {
		super(parent, Component.literal("Pose Studio"));
		this.edit = edit;
		this.onDone = onDone;
		CompoundTag stored = edit.stored("Pose") instanceof CompoundTag c ? c : new CompoundTag();
		for (int i = 0; i < 6; i++) {
			pose[i] = EntityFields.DEFAULT_POSE[i].clone();
			if (stored.get(EntityFields.PARTS[i]) instanceof ListTag l && l.size() == 3) {
				for (int a = 0; a < 3; a++) {
					if (l.get(a) instanceof NumericTag n) pose[i][a] = n.floatValue();
				}
			}
		}
		this.hadArms = edit.effective("ShowArms") instanceof NumericTag n && n.intValue() != 0;
		this.showArms = hadArms;
	}

	private CompoundTag previewData() {
		CompoundTag d = edit.data().copy();
		d.put("Pose", EntityFields.poseTag(pose));
		d.putBoolean("ShowArms", showArms);
		return d;
	}

	@Override
	protected Object result() {
		return List.of(EntityFields.poseTag(pose), showArms);
	}

	@Override
	protected void init() {
		this.clearWidgets();
		previewDirty = true;
		layoutPanel();
		int right = panelX + panelW - 8;
		this.addRenderableWidget(new Unsaved.CancelButton(right - 62, panelY + 8, 62, 18, Component.literal("Cancel"), "Discard the pose changes",
			this::onClose, unsaved));
		this.addRenderableWidget(new StyledButton(right - 62 - 68, panelY + 8, 62, 18, Component.literal("Done"), () -> {
			if (isDefault()) edit.remove("Pose");
			else edit.put("Pose", EntityFields.poseTag(pose));
			if (showArms != hadArms) edit.set("ShowArms", ByteTag.valueOf(showArms));
			onDone.run();
			close();
		}, 0xFF22C55E).withTooltipText("Keep this pose"));

		previewW = Math.max(90, Math.min(300, (panelW - 16) * (panelW < 500 ? 8 : 9) / 20));
		splitColumns(previewW);
		previewX = leftX;

		int y = rightY + 4;
		int x = rightX + 6;
		int w = rightW - 12;
		// presets, mirror, arms
		List<RegistrySearchList.Entry> presets = new ArrayList<>();
		presets.add(RegistrySearchList.Entry.of("default", "Default"));
		for (int i = 0; i < EntityFields.POSE_NAMES.size(); i++) {
			presets.add(RegistrySearchList.Entry.of(Integer.toString(i), EntityFields.POSE_NAMES.get(i)));
		}
		int third = (w - 8) / 3;
		this.addRenderableWidget(FormBuilder.actionDropdown(this.font, x, y, third, "pose preset", presets, "Preset", false, e -> {
			float[][] src = e.id().equals("default") ? EntityFields.DEFAULT_POSE : EntityFields.POSES[Integer.parseInt(e.id())];
			for (int i = 0; i < 6; i++) pose[i] = src[i].clone();
		}).withTooltipText("Start from a preset pose"));
		this.addRenderableWidget(new StyledButton(x + third + 4, y, third, 18, Component.literal("Mirror"), () -> {
			mirror();
			this.init();
		}).withTooltipText("Swap left and right (arms and legs) and mirror head and body"));
		this.addRenderableWidget(new StyledButton(x + (third + 4) * 2, y, w - (third + 4) * 2, 18,
			Component.literal(showArms ? "Arms: on" : "Arms: off"), () -> {
				showArms = !showArms;
				if (!showArms && isArm(part)) part = 0;
				this.init();
			}, showArms ? 0xFF22C55E : 0).withTooltipText("Arm poses are only visible while the armor stand has arms"));
		y += 24;

		// body part buttons, laid out like the stand seen from the front
		int cellW = (w - 8) / 3;
		for (int r = 0; r < PART_GRID.length; r++) {
			for (int c = 0; c < 3; c++) {
				int idx = PART_GRID[r][c];
				if (idx < 0) continue;
				boolean off = isArm(idx) && !showArms;
				partButtons[idx] = this.addRenderableWidget(new StyledButton(x + c * (cellW + 4), y + r * 20, cellW, 18, Component.literal(PART_LABELS[idx]), () -> {
					part = idx;
					if (isArm(idx)) showArms = true;
					this.init();
				}).setHighlighted(idx == part).withTooltipText(off ? "Turns the arms on and selects the " + PART_LABELS[idx].toLowerCase(java.util.Locale.ROOT)
					: "Select the " + PART_LABELS[idx].toLowerCase(java.util.Locale.ROOT) + ", or click it on the model"));
			}
		}
		y += PART_GRID.length * 20 + 4;

		// the selected part
		String name = PART_LABELS[part].toLowerCase(java.util.Locale.ROOT);
		int resetW = this.font.width("Reset") + 14;
		this.addRenderableWidget(new TextLabel(x, y, w - resetW - 4, 18, Component.literal(PART_LABELS[part]), COL_HEADING));
		this.addRenderableWidget(new StyledButton(x + w - resetW, y, resetW, 18, Component.literal("Reset"), () -> {
			pose[part] = EntityFields.DEFAULT_POSE[part].clone();
			this.init();
		}).withTooltipText("Back to the default pose of the " + name + " only"));
		y += 20;
		String[][] axes = axes();
		for (int a = 0; a < 3; a++) {
			int axis = a;
			sliders[a] = this.addRenderableWidget(new AngleSlider(x, y, w - 24, 18, axes[a][0], pose[part][a], AXIS_COLORS[a], v -> {
				pose[part][axis] = v;
				previewDirty = true;
			}).withEnds(axes[a][1], axes[a][2]));
			sliders[a].setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("The " + RING_NAMES[a] + " ring ("
				+ "XYZ".charAt(a) + " axis)\nWheel: 1\u00b0 (Shift: 15\u00b0)")));
			this.addRenderableWidget(new StyledButton(x + w - 20, y, 20, 18, Component.literal("0"), () -> {
				pose[part][axis] = 0;
				this.init();
			}).withTooltipText("Set " + axes[axis][0] + " to 0\u00b0"));
			y += 20;
		}
	}

	// ---------------------------------------------------------------- posing on the model

	@Override
	protected String drawOnPreview(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		gizmo.update(view.toScreen(), pose, edit.effective("Small") instanceof NumericTag n && n.intValue() != 0, showArms, part);
		if (gizmo.dragging()) {
			// from the real mouse, in case another mod swallows the drag events
			var mc = net.minecraft.client.Minecraft.getInstance();
			if (EntityPreview.leftDown()) {
				dragSeen = true;
				dragTo(mc.mouseHandler.getScaledXPos(mc.getWindow()), mc.mouseHandler.getScaledYPos(mc.getWindow()));
			} else if (dragSeen) {
				endDrag();
			}
		}
		boolean over = view.contains(mouseX, mouseY);
		int ring = gizmo.dragging() ? gizmo.dragAxis() : over ? gizmo.ringAt(mouseX, mouseY) : -1;
		int hovered = gizmo.dragging() || ring >= 0 || !over ? -1 : gizmo.partAt(mouseX, mouseY);
		int shown = hovered;
		for (int i = 0; i < 6; i++) if (partButtons[i] != null && partButtons[i].isHovered()) shown = i;
		int lit = ring;
		for (int a = 0; a < 3; a++) {
			if (sliders[a] == null) continue;
			sliders[a].show(pose[part][a], ring == a);
			if (ring < 0 && sliders[a].isHovered()) lit = a;
		}

		g.nextStratum();
		g.enableScissor(previewX + 1, contentY + 1, previewX + previewW - 1, contentY + contentH - 14);
		if (shown >= 0) gizmo.drawPart(g, shown, 0xAAFFFFFF);
		gizmo.drawRings(g, AXIS_COLORS, lit);
		g.disableScissor();

		if (ring >= 0) return axes()[ring][0] + " " + Math.round(pose[part][ring]) + "\u00b0";
		if (gizmo.dragging()) return PART_LABELS[part];
		return hovered >= 0 ? "Drag: " + PART_LABELS[hovered] : null;
	}

	private void dragTo(double mx, double my) {
		gizmo.drag(mx, my, net.minecraft.client.Minecraft.getInstance().hasShiftDown());
		previewDirty = true;
	}

	private void endDrag() {
		gizmo.release();
		dragSeen = false;
		this.init();
	}

	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && view.contains(event.x(), event.y())) {
			boolean ring = gizmo.ringAt(event.x(), event.y()) >= 0;
			int hit = ring ? part : gizmo.partAt(event.x(), event.y());
			if (hit >= 0 && gizmo.grab(event.x(), event.y())) {
				dragSeen = false;
				if (hit != part) {
					part = hit;
					this.init();
				}
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
		if (gizmo.dragging()) {
			dragTo(event.x(), event.y());
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
		if (gizmo.dragging()) {
			endDrag();
			return true;
		}
		return super.mouseReleased(event);
	}

	private boolean isDefault() {
		for (int i = 0; i < 6; i++) {
			for (int a = 0; a < 3; a++) {
				if (pose[i][a] != EntityFields.DEFAULT_POSE[i][a]) return false;
			}
		}
		return true;
	}

	private void mirror() {
		float[][] m = new float[6][];
		// x stays, y and z flip; left and right swap
		int[] swap = {0, 1, 3, 2, 5, 4};
		for (int i = 0; i < 6; i++) {
			float[] src = pose[swap[i]];
			m[i] = new float[]{src[0], -src[1], -src[2]};
		}
		for (int i = 0; i < 6; i++) pose[i] = m[i];
	}

	@Override
	protected Entity createPreview() {
		return edit.with(previewData()).preview();
	}

	@Override
	protected float previewScale(Entity living) {
		return (int) Math.max(8, Math.min(90, Math.min((contentH - 18) * 0.75f / Math.max(0.5f, living.getBbHeight()), (previewW - 12) / 1.6f)));
	}

	@Override
	protected void drawNoPreview(GuiGraphicsExtractor graphics) {
		graphics.centeredText(this.font, "No preview", previewX + previewW / 2, contentY + contentH / 2, COL_MUTED);
	}
}
