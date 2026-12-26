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

/**
 * Form of one "Make item" setup: the form on the left, a live preview of the finished item (icon + tooltip) on the
 * right. Apply writes all components onto the item and returns to the inspector.
 */
public class ItemSetupScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final long PREVIEW_INTERVAL_NS = 200_000_000L;

	private final Screen menu;
	private final Screen inspector;
	private final ItemSetup setup;
	private final ItemStack base;
	private final HolderLookup.Provider registries;
	private final Consumer<ItemStack> onApply;
	private final boolean editing;

	private int panelX, panelY, panelW, panelH;
	private int formX, formW, previewX, previewW, bodyY, bodyH;
	private int scroll = 0;
	private ScrollPane pane;

	private ItemStack preview = ItemStack.EMPTY;
	private String previewError;
	private long lastPreview = 0;

	public ItemSetupScreen(Screen menu, Screen inspector, ItemSetup setup, ItemStack base, HolderLookup.Provider registries,
						   Consumer<ItemStack> onApply) {
		super(Component.literal(setup.name));
		this.menu = menu;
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
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;
		bodyY = panelY + 34;
		bodyH = panelH - 42;
		previewW = Math.max(150, Math.min(260, panelW * 2 / 5));
		formX = panelX + 8;
		formW = panelW - previewW - 24;
		previewX = formX + formW + 8;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Back without changes"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18,
			Component.literal(editing ? "Apply changes" : "Apply"), this::applyAndClose, 0xFF22C55E)
			.withTooltipText("Write these components to the item: " + String.join(", ", setup.writes())));

		pane = new ScrollPane(formX, bodyY, formW, bodyH);
		Consumer<AbstractWidget> add = pane.adder(this::addRenderableWidget);
		FormBuilder form = new FormBuilder(this.font, add, formX + 8, bodyY + 8 - scroll, formW - 16);
		if (setup.note() != null) form.note(setup.note());
		setup.build(form, new SetupContext(this.font, add, registries, this, this::rebuild));
		int clamped = pane.finish(form.y(), scroll, v -> { scroll = v; this.init(); });
		if (clamped != scroll) {
			scroll = clamped;
			this.init();
		}
		lastPreview = 0;
	}

	private void rebuild() {
		this.init();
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
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		updatePreview();
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG_OUTER);
		graphics.outline(panelX, panelY, panelW, panelH, COL_BORDER);
		String title = "✦ " + (editing ? "Edit: " : "Make: ") + setup.name;
		graphics.text(this.font, title, panelX + 10, panelY + 13, COL_TEXT);
		int descX = panelX + 18 + this.font.width(title);
		graphics.text(this.font, this.font.plainSubstrByWidth(setup.description, Math.max(0, panelX + panelW - 176 - descX)),
			descX, panelY + 13, FormBuilder.COL_MUTED);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		graphics.fill(formX, bodyY, formX + formW, bodyY + bodyH, COL_BG_PANE);
		graphics.outline(formX, bodyY, formW, bodyH, COL_BORDER);
		graphics.fill(previewX, bodyY, previewX + previewW, bodyY + bodyH, COL_BG_PANE);
		graphics.outline(previewX, bodyY, previewW, bodyH, COL_BORDER);
		renderPreview(graphics);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (pane != null) pane.renderScrollbar(graphics, scroll);
	}

	private void renderPreview(GuiGraphicsExtractor g) {
		int x = previewX + 8;
		int y = bodyY + 8;
		int w = previewW - 16;
		g.text(this.font, "Preview", x, y, FormBuilder.COL_HEADING);
		y += 14;
		if (!preview.isEmpty()) {
			g.item(preview, x, y);
			g.itemDecorations(this.font, preview, x, y);
			y += 20;
			List<FormattedCharSequence> lines = new ArrayList<>();
			for (Component c : TextPreview.tooltip(preview)) lines.addAll(this.font.split(c, w - 8));
			int boxH = lines.size() * 10 + 6;
			int maxH = bodyY + bodyH - 70 - y;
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
		int bottom = bodyY + bodyH - 8;
		List<FormattedCharSequence> writes = this.font.split(Component.literal("Writes: " + String.join(", ", setup.writes())), w);
		int wy = bottom - writes.size() * 10 - (previewError != null ? 30 : 0);
		for (FormattedCharSequence l : writes) {
			g.text(this.font, l, x, wy, FormBuilder.COL_MUTED);
			wy += 10;
		}
		if (previewError != null) {
			List<FormattedCharSequence> err = this.font.split(Component.literal("⚠ " + previewError), w);
			int ey = bottom - 28;
			for (int i = 0; i < Math.min(3, err.size()); i++) {
				g.text(this.font, err.get(i), x, ey + i * 10, FormBuilder.COL_ERROR);
			}
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (pane != null && pane.contains(mouseX, mouseY) && pane.maxScroll() > 0) {
			int next = pane.scrollBy(scroll, scrollY);
			if (next != scroll) {
				scroll = next;
				this.init();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(menu);
	}
}
