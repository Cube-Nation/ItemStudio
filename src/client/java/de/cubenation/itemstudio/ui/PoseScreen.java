package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import de.cubenation.itemstudio.entity.EntityEdit;
import de.cubenation.itemstudio.entity.EntityFields;
import net.minecraft.client.Minecraft;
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

/**
 * Armor stand pose: pick a body part, turn it with three sliders (X, Y, Z in degrees), start from a preset, mirror
 * left and right. The preview on the left shows the stand with the current pose; drag over it to look around.
 */
public class PoseScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final String[] PART_LABELS = {"Head", "Body", "Left arm", "Right arm", "Left leg", "Right leg"};
	/** Body layout of the part buttons (index into PARTS); seen from the front, so the stand's right arm is on the left. */
	private static final int[][] PART_GRID = {{-1, 0, -1}, {3, 1, 2}, {5, -1, 4}};
	private static final int[] AXIS_COLORS = {0xFFF87171, 0xFF4ADE80, 0xFF60A5FA};

	private final Screen parent;
	private final EntityEdit edit;
	private final Runnable onDone;
	private final float[][] pose = new float[6][3];
	private final boolean hadArms;
	private boolean showArms;
	private int part = 3;

	private int panelX, panelY, panelW, panelH;
	private int previewX, previewY, previewW, previewH;
	private int ctrlX, ctrlW;
	private Entity preview;
	private boolean previewDirty = true;
	private final EntityPreview view = new EntityPreview();

	/** Edits the pose in {@code edit} (written on Done). */
	public PoseScreen(Screen parent, EntityEdit edit, Runnable onDone) {
		super(Component.literal("Pose"));
		this.parent = parent;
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
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;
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

		int bodyY = panelY + 34;
		int bodyH = panelY + panelH - 8 - bodyY;
		previewW = Math.max(90, Math.min(200, (panelW - 16) * 2 / 5));
		previewX = panelX + 8;
		previewY = bodyY;
		previewH = bodyH;
		ctrlX = previewX + previewW + 8;
		ctrlW = right - ctrlX;

		int y = bodyY + 4;
		int x = ctrlX + 6;
		int w = ctrlW - 12;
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
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG_OUTER);
		graphics.outline(panelX, panelY, panelW, panelH, COL_BORDER);
		graphics.text(this.font, "Pose Studio", panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		graphics.fill(previewX, previewY, previewX + previewW, previewY + previewH, COL_BG_PANE);
		graphics.outline(previewX, previewY, previewW, previewH, COL_BORDER);
		graphics.fill(ctrlX, previewY, ctrlX + ctrlW, previewY + previewH, COL_BG_PANE);
		graphics.outline(ctrlX, previewY, ctrlW, previewH, COL_BORDER);
		renderPreview(graphics, mouseX, mouseY);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	private void renderPreview(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (previewDirty) {
			preview = edit.probe().preview(previewData());
			previewDirty = false;
		}
		if (!(preview instanceof LivingEntity living)) {
			graphics.centeredText(this.font, "No preview", previewX + previewW / 2, previewY + previewH / 2, COL_MUTED);
			return;
		}
		int h = previewH - 18;
		int scale = (int) Math.max(8, Math.min(90, Math.min(h * 0.75f / Math.max(0.5f, living.getBbHeight()), (previewW - 12) / 1.6f)));
		try {
			view.render(graphics, previewX + 4, previewY + 4, previewX + previewW - 4, previewY + previewH - 16, scale, living);
		} catch (RuntimeException e) {
			preview = null;
		}
		view.hint(graphics, this.font, mouseX, mouseY, previewX + previewW / 2, previewY + previewH - 12, previewW - 6);
	}

	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		if (view.mouseClicked(event, doubleClick)) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
		if (view.mouseDragged(dx, dy)) return true;
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
		if (view.mouseReleased()) return true;
		return super.mouseReleased(event);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
