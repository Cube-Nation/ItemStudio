package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.ComponentCodecHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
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

	private final Column form = new Column();

	private ItemStack preview = ItemStack.EMPTY;
	private String previewError;
	/** What Apply changes on the item: "+glider ~max_stack_size -lore", one entry per component. */
	private final List<Component> changes = new ArrayList<>();
	private long lastPreview = 0;
	private final TooltipPane tooltip = new TooltipPane();

	public ItemSetupScreen(Screen menu, Screen inspector, ItemSetup setup, ItemStack base, HolderLookup.Provider registries,
						   Consumer<ItemStack> onApply) {
		super(menu, Component.literal("✦ " + setup.name + " Setup"));
		this.inspector = inspector;
		this.setup = setup;
		this.base = base.copy();
		this.registries = registries;
		this.onApply = onApply;
		setup.load(this.base, registries);
	}

	@Override
	protected void init() {
		this.clearWidgets();
		layoutPanel();
		int previewW = Math.max(150, Math.min(260, panelW * 2 / 5));
		splitColumns(panelW - previewW - 24);
		addSaveAndCancel("Save & Close", "Change the item as listed below the preview",
			"Back without changes", this::applyAndClose);
		form.build(leftX, leftY, leftW, leftH, null, this::buildForm);
		lastPreview = 0;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		return tooltip.mouseScrolled(mouseX, mouseY, scrollX, scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return tooltip.mouseClicked(event) || super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		return tooltip.mouseDragged(dx, dy) || super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		return tooltip.mouseReleased() || super.mouseReleased(event);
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
			compare(result);
			previewError = null;
		} catch (RuntimeException e) {
			previewError = e.getMessage() == null ? e.toString() : e.getMessage();
		}
	}

	/** Lists the components that differ from the item before: added, changed, removed. */
	private void compare(ItemStack result) {
		changes.clear();
		List<Component> changed = new ArrayList<>(), removed = new ArrayList<>();
		Set<DataComponentType<?>> types = new LinkedHashSet<>(result.getComponents().keySet());
		types.addAll(base.getComponents().keySet());
		for (DataComponentType<?> type : types) {
			Object before = base.get(type), after = result.get(type);
			if (Objects.equals(before, after)) continue;
			String id = ComponentCodecHelper.getShortComponentId(type);
			if (before == null) changes.add(Component.literal("+" + id).withColor(COL_GREEN & 0xFFFFFF));
			else if (after == null) removed.add(Component.literal("-" + id).withColor(COL_RED & 0xFFFFFF));
			else changed.add(Component.literal("~" + id).withColor(COL_WARN & 0xFFFFFF));
		}
		changes.addAll(changed);
		changes.addAll(removed);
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
		MutableComponent list = Component.empty();
		for (Component c : changes) list.append(c).append("  ");
		List<FormattedCharSequence> changeLines = this.font.split(list, w);
		int changesH = 14 + changeLines.size() * 10 + (previewError != null ? 30 : 0);
		g.text(this.font, "Preview", x, y, COL_HEADING);
		y += 14;
		if (!preview.isEmpty()) {
			g.item(preview, x, y);
			g.itemDecorations(this.font, preview, x, y);
			y += 20;
			List<FormattedCharSequence> lines = new ArrayList<>();
			for (Component c : TextPreview.tooltip(preview)) lines.add(c.getVisualOrderText());
			tooltip.render(g, this.font, lines, -1, rightX + 1, y, rightW - 2, Math.max(20, rightY + rightH - 16 - changesH - y));
		}
		int bottom = rightY + rightH - 8;
		int wy = bottom - changesH;
		g.text(this.font, changes.isEmpty() ? "No changes yet" : "Changes " + changes.size() + (changes.size() == 1 ? " component" : " components"), x, wy, COL_HEADING);
		wy += 12;
		for (FormattedCharSequence l : changeLines) {
			g.text(this.font, l, x, wy, 0xFFFFFFFF);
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
