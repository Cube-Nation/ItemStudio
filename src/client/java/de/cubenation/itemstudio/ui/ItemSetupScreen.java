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
 * right. A setup with {@link ItemSetup#sections sections} lists them on the left and shows the fields of one; the preview then
 * is a third column, or in the title bar if there is no room for it. Apply writes all components onto the item and returns to the inspector.
 */
public class ItemSetupScreen extends StudioScreen {
	private static final long PREVIEW_INTERVAL_NS = 200_000_000L;

	private final Screen inspector;
	private final ItemSetup setup;
	private final ItemStack base;
	private final HolderLookup.Provider registries;
	private final Consumer<ItemStack> onApply;

	private final Column form = new Column();
	private final Column fields = new Column();
	/** The second section if both are {@link ItemSetup#sideBySide side by side}. */
	private final Column fields2 = new Column();
	/** Height of the row above two sections. */
	private static final int TOP_ROW = 24;
	private final RowList sections = new SectionList();
	private int tabH = SectionList.MIN_H;
	/** The preview's column; its width is 0 while the preview is in the title bar. */
	private int previewX, previewW;

	{
		addList(sections);
	}

	private ItemStack preview = ItemStack.EMPTY;
	private String previewError;
	/** What Apply changes on the item: "+glider ~max_stack_size -lore", one entry per component. */
	private final List<Component> changes = new ArrayList<>();
	private long lastPreview = 0;
	private final TooltipPane tooltip = new TooltipPane();

	public ItemSetupScreen(Screen menu, Screen inspector, ItemSetup setup, ItemStack base, HolderLookup.Provider registries,
						   Consumer<ItemStack> onApply) {
		super(menu, Component.literal("✦ " + setup.title() + " Setup"));
		this.inspector = inspector;
		this.setup = setup;
		this.base = base.copy();
		this.registries = registries;
		this.onApply = onApply;
		setup.load(this.base, registries);
	}

	@Override
	protected Object result() {
		ItemStack result = base.copy();
		setup.apply(result, registries);
		return result;
	}

	@Override
	protected void init() {
		this.clearWidgets();
		layoutPanel();
		boolean split = !setup.sections().isEmpty();
		if (setup.sideBySide()) {
			initSideBySide();
			return;
		}
		if (split) {
			splitColumns(share(0.28, 140, 200));
			previewW = panelW >= 620 ? share(0.28, 170, 240) : 0;
			if (previewW > 0) rightW -= previewW + 8;
			previewX = rightX + rightW + 8;
		} else {
			splitColumns(panelW - Math.max(150, Math.min(260, panelW * 2 / 5)) - 24);
			previewX = rightX;
			previewW = rightW;
		}
		addSaveAndCancel("Save & Close", previewW > 0 ? "Change the item as listed below the preview" : "Change the item",
			"Back without changes", this::applyAndClose);
		form.build(leftX, leftY, leftW, leftH, null, this::buildForm);
		if (split) fields.build(rightX, rightY, rightW, rightH, setup.selectedSection(), this::buildSection);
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

	private void initSideBySide() {
		previewW = panelW >= 620 ? share(0.28, 170, 240) : 0;
		int w = panelW - 16 - (previewW > 0 ? previewW + 8 : 0);
		leftX = panelX + 8;
		leftW = (w - 8) / 2;
		rightX = leftX + leftW + 8;
		rightW = w - leftW - 8;
		leftY = rightY = contentY + TOP_ROW;
		leftH = rightH = contentH - TOP_ROW;
		previewX = rightX + rightW + 8;
		addSaveAndCancel("Save & Close", previewW > 0 ? "Change the item as listed below the preview" : "Change the item",
			"Back without changes", this::applyAndClose);
		form.build(leftX - 1, contentY - 2, w + 2, TOP_ROW, null, (add, scroll) -> {
			setup.build(new FormBuilder(this.font, add, leftX + 8, contentY, w - 8, 40), new SetupContext(this.font, add, registries, this, this::init));
			return contentY;
		});
		fields.build(leftX, leftY, leftW, leftH, null, (add, scroll) -> buildSide(0, add, leftX, leftW, scroll));
		fields2.build(rightX, rightY, rightW, rightH, null, (add, scroll) -> buildSide(1, add, rightX, rightW, scroll));
		lastPreview = 0;
	}

	private int buildSide(int index, Consumer<AbstractWidget> add, int x, int w, int scroll) {
		ItemSetup.Section section = setup.sections().get(index);
		FormBuilder form = new FormBuilder(this.font, add, x + 8, leftY + 6 - scroll, w - 16);
		TextLabel heading = new TextLabel(form.x(), form.y(), this.font.width(section.name), 12, Component.literal(section.name), COL_HEADING);
		heading.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(section.help)));
		add.accept(heading);
		form.gap(15);
		section.build(form, new SetupContext(this.font, add, registries, this, this::init));
		return form.y() - 8;
	}

	private int buildForm(Consumer<AbstractWidget> add, int scroll) {
		FormBuilder form = new FormBuilder(this.font, add, leftX + 8, leftY + 8 - scroll, leftW - 16);
		boolean split = !setup.sections().isEmpty();
		// a setup with sections has its notes there
		if (!split && setup.note() != null) form.note(setup.note());
		setup.build(form, new SetupContext(this.font, add, registries, this, this::init));
		if (!split) return form.y();
		// higher tabs in a high window
		tabH = Math.clamp((leftH - 4 - (form.y() + scroll - leftY)) / setup.sections().size(), SectionList.MIN_H, SectionList.MAX_H);
		int h = setup.sections().size() * tabH;
		sections.place(leftX + 5, form.y(), leftW - 10, h, leftY + 1, leftY + leftH - 1);
		return form.y() + h;
	}

	private int buildSection(Consumer<AbstractWidget> add, int scroll) {
		FormBuilder form = new FormBuilder(this.font, add, rightX + 8, rightY + 8 - scroll, rightW - 16);
		ItemSetup.Section section = setup.sections().get(setup.selectedSection());
		form.heading(section.name);
		form.note(section.help);
		if (section.warning() != null) form.warning(section.warning());
		if (Boolean.FALSE.equals(section.isOn())) {
			form.button("Switch on", "Gives the item this ability; its values then appear here.", COL_GREEN, () -> {
				section.setOn(true, registries);
				this.init();
			});
		} else {
			if (section.isOn() != null) {
				add.accept(new StyledButton(rightX + rightW - 66, rightY + 5 - scroll, 58, 14, Component.literal("Switch off"), () -> {
					section.setOn(false, registries);
					this.init();
				}, COL_RED).withTooltipText("Takes this ability off the item"));
			}
			section.build(form, new SetupContext(this.font, add, registries, this, this::init));
		}
		return form.y();
	}

	/** The sections as tabs: the selected one is joined with the fields at the right. */
	private final class SectionList extends RowList {
		/** All tabs fit without scrolling from 480x270. */
		private static final int MIN_H = 20, MAX_H = 26;

		SectionList() {
			super(MIN_H);
		}

		@Override
		protected int size() {
			return setup.sections().size();
		}

		@Override
		protected int selected() {
			return setup.selectedSection();
		}

		@Override
		protected void select(int index) {
			setup.selectSection(index);
		}

		@Override
		public boolean mouseClicked(double mouseX, double mouseY) {
			int index = contains(mouseX, mouseY) ? (int) (mouseY - y()) / tabH : -1;
			if (index < 0 || index >= size()) return false;
			select(index);
			return true;
		}

		@Override
		public void render(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, int mouseX, int mouseY) {
			g.enableScissor(x(), leftY + 1, rightX + 1, leftY + leftH - 1);
			for (int i = 0; i < size(); i++) {
				int ty = y() + i * tabH, h = tabH - 1, w = width();
				boolean hovered = contains(mouseX, mouseY) && mouseY >= ty && mouseY < ty + tabH;
				if (i == selected()) {
					// over the gap up to the panel at the right, without a line between them
					int end = rightX + 1;
					g.fill(x(), ty, end, ty + h, COL_BG_PANE | 0xFF000000);
					g.fill(x(), ty, end, ty + 1, COL_ACCENT);
					g.fill(x(), ty + h - 1, end, ty + h, COL_ACCENT);
					g.fill(x(), ty, x() + 2, ty + h, COL_ACCENT);
				} else {
					g.fill(x(), ty, x() + w, ty + h, hovered ? 0xFF334155 : 0xFF1E293B);
					g.outline(x(), ty, w, h, hovered ? COL_MUTED : COL_BORDER);
				}
				drawRow(g, font, i, x(), ty, w, hovered);
			}
			g.disableScissor();
		}

		@Override
		protected void drawRow(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, int index, int x, int y, int w, boolean hovered) {
			ItemSetup.Section section = setup.sections().get(index);
			boolean on = !Boolean.FALSE.equals(section.isOn());
			int top = y + (tabH - 1 - 16) / 2;
			g.text(font, FormBuilder.cut(font, (section.warning() != null ? "⚠ " : "") + section.name, w - 10), x + 6, top, section.warning() != null ? COL_WARN : on ? COL_TEXT : COL_MUTED);
			g.text(font, FormBuilder.cut(font, on ? section.summary() : "off", w - 10), x + 6, top + 9, on ? COL_MUTED : 0xFF64748B);
		}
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
		if (previewW == 0) {
			renderInTitle(graphics, mouseX, mouseY);
			return;
		}
		if (setup.sections().isEmpty()) {
			int descX = panelX + 18 + this.font.width(this.title);
			graphics.text(this.font, this.font.plainSubstrByWidth(setup.description, Math.max(0, panelX + panelW - 176 - descX)),
				descX, panelY + 13, COL_MUTED);
		}
		renderPreview(graphics);
	}

	/** The finished item and the number of changes in the title bar; the tooltip and the changes show on hover. */
	private void renderInTitle(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int x = panelX + 18 + this.font.width(this.title), end = panelX + panelW - 174;
		if (!preview.isEmpty()) g.item(preview, x, panelY + 9);
		String text = previewError != null ? "⚠ " + previewError : changes.isEmpty() ? "No changes" : changes.size() + (changes.size() == 1 ? " change" : " changes");
		g.text(this.font, FormBuilder.cut(this.font, text, end - x - 20), x + 20, panelY + 13, previewError != null ? COL_ERROR : COL_MUTED);
		if (mouseX < x || mouseX >= end || mouseY < panelY + 4 || mouseY >= panelY + 28) return;
		List<Component> lines = new ArrayList<>();
		if (previewError != null) lines.add(Component.literal("⚠ " + previewError).withColor(COL_ERROR & 0xFFFFFF));
		else lines.addAll(TextPreview.tooltip(preview));
		if (!changes.isEmpty()) {
			lines.add(Component.empty());
			lines.addAll(changes);
		}
		g.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
	}

	@Override
	protected void drawColumns(GuiGraphicsExtractor g) {
		super.drawColumns(g);
		// the fields belong to the selected tab
		if (!setup.sections().isEmpty() && !setup.sideBySide()) g.outline(rightX, rightY, rightW, rightH, COL_ACCENT);
		if (previewW > 0 && previewX != rightX) drawPanel(g, previewX, rightY, previewW, rightH, COL_BG_PANE);
	}

	private void renderPreview(GuiGraphicsExtractor g) {
		int x = previewX + 8;
		int y = rightY + 8;
		int w = previewW - 16;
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
			tooltip.render(g, this.font, lines, -1, previewX + 1, y, previewW - 2, Math.max(20, rightY + rightH - 16 - changesH - y));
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
