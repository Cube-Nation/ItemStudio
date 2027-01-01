package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Lets the rows of a form be dragged at their labels, see {@link RowDrag}. Lies over the labels, which leave
 * {@link RowDrag#GRIP_SPACE} for the grip; add it after the rows, so that its line is drawn above them.
 */
public final class RowHandles extends AbstractWidget {
	/** Moves a row to another place and rebuilds the form. */
	public interface Move {
		void move(int from, int to);
	}

	private final int rowW, rowH, rows;
	private final Move move;
	private final RowDrag drag = new RowDrag();
	private int from;

	/** @param w width of the labels  @param rowW width of a whole row  @param rowH distance between two rows */
	public RowHandles(int x, int y, int w, int rowW, int rowH, int rows, Move move) {
		super(x, y, w, rowH * rows, Component.empty());
		this.rowW = rowW;
		this.rowH = rowH;
		this.rows = rows;
		this.move = move;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		from = Math.clamp((int) ((event.y() - getY()) / rowH), 0, rows - 1);
		drag.start(from, event.y());
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double dx, double dy) {
		drag.drag(event.y());
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		int by = drag.release(event.y(), getY(), rowH, 0, rows);
		if (by != 0) move.move(from, from + by);
	}

	@Override
	public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		for (int i = 0; i < rows; i++) {
			int y = getY() + i * rowH;
			RowDrag.grip(g, getX(), y, rowH - 4, isHovered() && mouseY >= y && mouseY < y + rowH);
		}
		if (isHovered()) HelpText.show(g, net.minecraft.client.Minecraft.getInstance().font, java.util.List.of(), "Drag: Move the line", mouseX, mouseY);
		// the rows have their gap below them
		drag.render(g, getX(), rowW, mouseY, getY() - 1, rowH, 0, rows);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
	}
}
