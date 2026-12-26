package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.IntConsumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Segmented switch: one pill with equal segments; the selected one is filled in its accent color. {@code selected}
 * may be -1 (no segment active, e.g. while another view is shown).
 */
public final class TabSwitch extends AbstractWidget {
	public record Tab(String label, String shortLabel, int accent, String tooltip) {
	}

	private static final int COL_BG = 0xFF0B1120;

	private final List<Tab> tabs;
	private final int selected;
	private final IntConsumer onSelect;

	public TabSwitch(int x, int y, int w, int h, List<Tab> tabs, int selected, IntConsumer onSelect) {
		super(x, y, w, h, Component.literal(selected >= 0 ? tabs.get(selected).label() : tabs.get(0).label()));
		this.tabs = tabs;
		this.selected = selected;
		this.onSelect = onSelect;
	}

	private int segX(int i) {
		return getX() + 2 + (getWidth() - 4) * i / tabs.size();
	}

	private int segAt(double mouseX) {
		for (int i = 0; i < tabs.size(); i++) {
			if (mouseX >= segX(i) && mouseX < segX(i + 1)) return i;
		}
		return -1;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		int i = segAt(event.x());
		if (i >= 0 && i != selected) onSelect.accept(i);
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		var font = Minecraft.getInstance().font;
		int x = getX(), y = getY(), w = getWidth(), h = getHeight();
		// pill: frame with cut corners
		g.fill(x + 1, y, x + w - 1, y + h, COL_BORDER);
		g.fill(x, y + 1, x + w, y + h - 1, COL_BORDER);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, COL_BG);
		int hover = this.isHovered() ? segAt(mouseX) : -1;
		Tab tip = null;
		// all segments use the short labels as soon as one long label does not fit (consistent look)
		boolean useLong = true;
		for (int i = 0; i < tabs.size(); i++) {
			if (font.width(tabs.get(i).label()) + 8 > segX(i + 1) - segX(i)) useLong = false;
		}
		for (int i = 0; i < tabs.size(); i++) {
			Tab t = tabs.get(i);
			int sx = segX(i), ex = segX(i + 1);
			boolean sel = i == selected;
			if (sel) {
				g.fill(sx, y + 2, ex, y + h - 2, (t.accent() & 0x00FFFFFF) | 0x66000000);
				g.outline(sx, y + 2, ex - sx, h - 4, t.accent());
			} else if (i == hover) {
				g.fill(sx, y + 2, ex, y + h - 2, 0xFF1E293B);
			}
			if (i == hover) tip = t;
			String label = useLong ? t.label() : t.shortLabel();
			int color = sel ? 0xFFFFFFFF : (i == hover ? 0xFFE2E8F0 : 0xFF94A3B8);
			g.centeredText(font, label, (sx + ex) / 2, y + (h - 8) / 2, color);
		}
		if (tip != null && tip.tooltip() != null) {
			this.setTooltip(Tooltip.create(Component.literal(tip.tooltip())));
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
