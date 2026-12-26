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
 * Armor stand pose: pick a body part, turn it with three sliders (X, Y, Z in degrees), start from a preset, mirror
 * left and right. The preview on the left shows the stand with the current pose; drag over it to look around.
 */
public class PoseScreen extends EntityPreviewStudio {
	private static final String[] PART_LABELS = {"Head", "Body", "Left arm", "Right arm", "Left leg", "Right leg"};
	/** Body layout of the part buttons (index into PARTS); seen from the front, so the stand's right arm is on the left. */
	private static final int[][] PART_GRID = {{-1, 0, -1}, {3, 1, 2}, {5, -1, 4}};
	private static final int[] AXIS_COLORS = {0xFFF87171, 0xFF4ADE80, 0xFF60A5FA};

	private final EntityEdit edit;
	private final Runnable onDone;
	private final float[][] pose = new float[6][3];
	private final boolean hadArms;
	private boolean showArms;
	private int part = 3;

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
	protected void init() {
		this.clearWidgets();
		previewDirty = true;
		layoutPanel();
		int right = panelX + panelW - 8;
		this.addRenderableWidget(new StyledButton(right - 62, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard the pose changes"));
		this.addRenderableWidget(new StyledButton(right - 62 - 68, panelY + 8, 62, 18, Component.literal("Done"), () -> {
			if (isDefault()) edit.remove("Pose");
			else edit.put("Pose", EntityFields.poseTag(pose));
			if (showArms != hadArms) edit.set("ShowArms", ByteTag.valueOf(showArms));
			onDone.run();
			onClose();
		}, 0xFF22C55E).withTooltipText("Keep this pose"));

		previewW = Math.max(90, Math.min(200, (panelW - 16) * 2 / 5));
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
				this.init();
			}, showArms ? 0xFF22C55E : 0).withTooltipText("Arm poses are only visible while the armor stand has arms"));
		y += 24;

		// body part buttons, laid out like the stand seen from the front
		int cellW = (w - 8) / 3;
		for (int r = 0; r < PART_GRID.length; r++) {
			for (int c = 0; c < 3; c++) {
				int idx = PART_GRID[r][c];
				if (idx < 0) continue;
				this.addRenderableWidget(new StyledButton(x + c * (cellW + 4), y + r * 21, cellW, 18, Component.literal(PART_LABELS[idx]), () -> {
					part = idx;
					this.init();
				}).setHighlighted(idx == part).withTooltipText("Edit the " + PART_LABELS[idx].toLowerCase(java.util.Locale.ROOT)));
			}
		}
		// reset sits in the free cell between the legs
		this.addRenderableWidget(new StyledButton(x + cellW + 4, y + 2 * 21, cellW, 18, Component.literal("Reset"), () -> {
			pose[part] = EntityFields.DEFAULT_POSE[part].clone();
			this.init();
		}).withTooltipText("Back to the default pose of the " + PART_LABELS[part].toLowerCase(java.util.Locale.ROOT)));
		y += PART_GRID.length * 21 + 4;

		// sliders for the selected part
		String[] axes = {"X", "Y", "Z"};
		for (int a = 0; a < 3; a++) {
			int axis = a;
			this.addRenderableWidget(new AngleSlider(x, y, w - 24, 18, axes[a], pose[part][a], AXIS_COLORS[a], v -> {
				pose[part][axis] = v;
				previewDirty = true;
			}));
			this.addRenderableWidget(new StyledButton(x + w - 20, y, 20, 18, Component.literal("0"), () -> {
				pose[part][axis] = 0;
				this.init();
			}).withTooltipText("Set " + axes[axis] + " to 0°"));
			y += 21;
		}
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
		return edit.probe().preview(previewData());
	}

	@Override
	protected int previewScale(LivingEntity living) {
		return (int) Math.max(8, Math.min(90, Math.min((contentH - 18) * 0.75f / Math.max(0.5f, living.getBbHeight()), (previewW - 12) / 1.6f)));
	}

	@Override
	protected void drawNoPreview(GuiGraphicsExtractor graphics, Entity preview) {
		graphics.centeredText(this.font, "No preview", previewX + previewW / 2, contentY + contentH / 2, COL_MUTED);
	}
}
