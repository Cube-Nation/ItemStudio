package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Form of one "Make item" setup: the form on the left, a live preview of the finished item (icon + tooltip) on the
 * right. Apply writes all components onto the item and returns to the inspector.
 */
public class ItemSetupScreen extends StudioScreen {
	private static final long PREVIEW_INTERVAL_NS = 200_000_000L;

	private final Screen inspector;
	private final ItemSetup setup;
	private final ItemStack base;
	private final HolderLookup.Provider registries;
	private final Consumer<ItemStack> onApply;
	private final boolean editing;

	private final Column form = new Column();

	private ItemStack preview = ItemStack.EMPTY;
	private String previewError;
	private long lastPreview = 0;

	public ItemSetupScreen(Screen menu, Screen inspector, ItemSetup setup, ItemStack base, HolderLookup.Provider registries,
						   Consumer<ItemStack> onApply) {
		super(menu, Component.literal("✦ " + (setup.isPresent(base) ? "Edit: " : "Make: ") + setup.name));
		this.inspector = inspector;
		this.setup = setup;
		this.base = base.copy();
		this.registries = registries;
		this.onApply = onApply;
		this.editing = setup.isPresent(base);
		setup.load(this.base, registries);
	}

	@Override
	protected void init() {
		this.clearWidgets();
		layoutPanel();
		int previewW = Math.max(150, Math.min(260, panelW * 2 / 5));
		splitColumns(panelW - previewW - 24);
		addSaveAndCancel(editing ? "Apply changes" : "Apply", "Write these components to the item: " + String.join(", ", setup.writes()),
			"Back without changes", this::applyAndClose);
		form.build(leftX, leftY, leftW, leftH, null, this::buildForm);
		lastPreview = 0;
	}

	private int buildForm(Consumer<AbstractWidget> add, int scroll) {
		FormBuilder form = new FormBuilder(this.font, add, leftX + 8, leftY + 8 - scroll, leftW - 16);
		if (setup.note() != null) form.note(setup.note());
		setup.build(form, new SetupContext(this.font, add, registries, this, this::init));
		return form.y();
	}

	private void applyAndClose() {
		ItemStack result = base.copy();
		try {
			setup.apply(result, registries);
		} catch (RuntimeException e) {
			previewError = e.getMessage() == null ? e.toString() : e.getMessage();
			return;
		}
		onApply.accept(result);
		Minecraft.getInstance().gui.setScreen(inspector);
	}

	private void updatePreview() {
		long now = System.nanoTime();
		if (now - lastPreview < PREVIEW_INTERVAL_NS) return;
		lastPreview = now;
		ItemStack result = base.copy();
		try {
			setup.apply(result, registries);
			preview = result;
			previewError = null;
		} catch (RuntimeException e) {
			previewError = e.getMessage() == null ? e.toString() : e.getMessage();
		}
	}

	@Override
	protected void renderBehind(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		updatePreview();
		int descX = panelX + 18 + this.font.width(this.title);
		graphics.text(this.font, this.font.plainSubstrByWidth(setup.description, Math.max(0, panelX + panelW - 176 - descX)),
			descX, panelY + 13, COL_MUTED);
		renderPreview(graphics);
	}

	private void renderPreview(GuiGraphicsExtractor g) {
		int x = rightX + 8;
		int y = rightY + 8;
		int w = rightW - 16;
		g.text(this.font, "Preview", x, y, COL_HEADING);
		y += 14;
		if (!preview.isEmpty()) {
			g.item(preview, x, y);
			g.itemDecorations(this.font, preview, x, y);
			y += 20;
			List<FormattedCharSequence> lines = new ArrayList<>();
			for (Component c : TextPreview.tooltip(preview)) lines.addAll(this.font.split(c, w - 8));
			int boxH = lines.size() * 10 + 6;
			int maxH = rightY + rightH - 70 - y;
			g.fill(x, y, x + w, y + Math.min(boxH, Math.max(20, maxH)), 0xF0100010);
			g.outline(x, y, w, Math.min(boxH, Math.max(20, maxH)), 0xFF5000B0);
			int ly = y + 4;
			for (FormattedCharSequence line : lines) {
				if (ly + 9 > y + Math.max(20, maxH)) break;
				g.text(this.font, line, x + 4, ly, 0xFFFFFFFF);
				ly += 10;
			}
			y += Math.min(boxH, Math.max(20, maxH)) + 8;
		}
		int bottom = rightY + rightH - 8;
		List<FormattedCharSequence> writes = this.font.split(Component.literal("Writes: " + String.join(", ", setup.writes())), w);
		int wy = bottom - writes.size() * 10 - (previewError != null ? 30 : 0);
		for (FormattedCharSequence l : writes) {
			g.text(this.font, l, x, wy, COL_MUTED);
			wy += 10;
		}
		if (previewError != null) {
			List<FormattedCharSequence> err = this.font.split(Component.literal("⚠ " + previewError), w);
			int ey = bottom - 28;
			for (int i = 0; i < Math.min(3, err.size()); i++) {
				g.text(this.font, err.get(i), x, ey + i * 10, COL_ERROR);
			}
		}
	}
}
