package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/** One of the places Text Studio can save to: radio mark, item, label and what sets it apart, in the colour of the target. */
final class TargetCard extends StyledButton {
	/** Label and hint below each other. */
	static final int TALL = 26;
	/** One line for low windows. */
	static final int LOW = 18;

	private final TextStudioScreen.Target target;
	private final boolean selected;

	TargetCard(int x, int y, int w, int h, TextStudioScreen.Target target, boolean selected, Runnable onPick) {
		super(x, y, w, h, Component.literal(target.label()), onPick);
		this.target = target;
		this.selected = selected;
		this.active = target.active();
		withTooltipText(target.tooltip());
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		int x = getX(), y = getY(), w = getWidth(), h = getHeight();
		int color = target.color();
		g.fill(x, y, x + w, y + h, selected ? 0xFF111827 : 0xFF0B1220);
		if (selected) g.fill(x, y, x + w, y + h, 0x30000000 | color & 0xFFFFFF);
		g.outline(x, y, w, h, selected ? color : active && lit(this) ? COL_MUTED : COL_BORDER);
		if (selected) g.fill(x, y, x + 3, y + h, color);

		int ry = y + (h - 7) / 2;
		int ring = selected ? color : active ? COL_MUTED : COL_BORDER;
		g.fill(x + 9, ry, x + 14, ry + 1, ring);
		g.fill(x + 9, ry + 6, x + 14, ry + 7, ring);
		g.fill(x + 8, ry + 1, x + 9, ry + 6, ring);
		g.fill(x + 14, ry + 1, x + 15, ry + 6, ring);
		if (selected) g.fill(x + 10, ry + 2, x + 13, ry + 5, color);
		g.item(target.icon(), x + 19, y + (h - 16) / 2);

		Font font = Minecraft.getInstance().font;
		int textX = x + 39;
		boolean tall = h >= TALL;
		int labelY = tall ? y + 4 : y + (h - 8) / 2;
		g.text(font, target.label(), textX, labelY, !active ? COL_BORDER : selected ? 0xFFFFFFFF : COL_LABEL);
		int hintX = tall ? textX : textX + font.width(target.label()) + 6;
		target.hints().stream().filter(t -> hintX + font.width(t) <= x + w - 4).findFirst()
			.ifPresent(t -> g.text(font, t, hintX, tall ? y + 14 : labelY, !active ? COL_BORDER : selected ? color : COL_MUTED));
	}
}
