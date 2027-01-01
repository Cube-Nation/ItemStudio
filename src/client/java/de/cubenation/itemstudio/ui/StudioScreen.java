package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Base of the studios: a panel with the title top left, Save and Cancel top right and usually two columns below.
 * <p>
 * {@code init()} calls {@link #layoutPanel}, {@link #splitColumns} and {@link #addSaveAndCancel}, then builds its
 * widgets. Scrolling content goes through a {@link Column}, lists through a {@link RowList} added with {@link #addList};
 * both are then drawn, scrolled and clicked by this class.
 */
public abstract class StudioScreen extends Screen {
	protected final Screen parent;

	protected int panelX, panelY, panelW, panelH;
	/** Area below the title bar. */
	protected int contentY, contentH;
	protected int leftX, leftY, leftW, leftH;
	protected int rightX, rightY, rightW, rightH;

	private final List<Column> columns = new ArrayList<>();
	private final List<RowList> lists = new ArrayList<>();
	/** The lists above and those the screen draws and clicks itself. */
	private final List<RowList> draggable = new ArrayList<>();

	protected StudioScreen(Screen parent, Component title) {
		super(title);
		this.parent = parent;
	}

	// ---------------------------------------------------------------- layout

	/** Places the panel; call first in {@code init()}. */
	protected void layoutPanel() {
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;
		contentY = panelY + 34;
		contentH = panelH - 42;
	}

	/** Two columns below the title bar; the right one takes what the left one leaves. */
	protected void splitColumns(int leftWidth) {
		leftW = leftWidth;
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;
		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;
	}

	/** {@code part} of the panel width, but at least {@code min} and at most {@code max}. */
	protected int share(double part, int min, int max) {
		return Math.max(min, Math.min(max, (int) (panelW * part)));
	}

	/**
	 * "Save & Close" and "Cancel" top right.
	 *
	 * @param save writes the result and closes the screen
	 * @return the save button, e.g. to disable it
	 */
	protected StyledButton addSaveAndCancel(String saveTooltip, Runnable save) {
		return addSaveAndCancel("Save & Close", saveTooltip, "Discard all changes made in this studio", save);
	}

	/** Same with other texts, e.g. "Apply". */
	protected StyledButton addSaveAndCancel(String label, String saveTooltip, String cancelTooltip, Runnable save) {
		this.addRenderableWidget(new Unsaved.CancelButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), cancelTooltip, this::onClose, unsaved));
		return this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal(label),
			save, COL_GREEN).withTooltipText(saveTooltip));
	}

	/** "Up", "Down" and "Duplicate" for the selected entry of a list. */
	protected void addMoveButtons(Consumer<AbstractWidget> add, int x, int y, int w, int selected, int size, IntConsumer move, Runnable duplicate,
								  String upTooltip, String downTooltip, String duplicateTooltip) {
		boolean has = selected >= 0 && selected < size;
		int third = (w - 8) / 3;
		StyledButton up = new StyledButton(x, y, third, 18, Component.literal("▲ Up"), () -> move.accept(-1)).withTooltipText(upTooltip + RowDrag.HINT);
		StyledButton down = new StyledButton(x + third + 4, y, third, 18, Component.literal("▼ Down"), () -> move.accept(1))
			.withTooltipText(downTooltip + RowDrag.HINT);
		StyledButton dup = new StyledButton(x + (third + 4) * 2, y, w - (third + 4) * 2, 18, Component.literal("Duplicate"), duplicate)
			.withTooltipText(duplicateTooltip);
		up.active = has && selected > 0;
		down.active = has && selected < size - 1;
		dup.active = has;
		add.accept(up);
		add.accept(down);
		add.accept(dup);
	}

	/** Moves an entry by that many places: up (-1), down (1) or further. @return its new index, or the old one if it can't move */
	protected static <T> int moveEntry(List<T> entries, int index, int delta) {
		int target = index + delta;
		if (index < 0 || index >= entries.size() || target < 0 || target >= entries.size()) return index;
		entries.add(target, entries.remove(index));
		return target;
	}

	/** Lets this class draw, scroll and click the list; call once, e.g. from a field initializer. */
	protected <L extends RowList> L addList(L list) {
		lists.add(list);
		return addDragging(list);
	}

	/** Only lets the rows be dragged; the screen draws, scrolls and clicks the list itself. */
	protected <L extends RowList> L addDragging(L list) {
		draggable.add(list);
		return list;
	}

	// ---------------------------------------------------------------- scrolling columns

	/** Builds widgets of a column. */
	public interface Content {
		/**
		 * @param add    adds a widget to the column
		 * @param scroll subtract this from every y
		 * @return the y where the content ended
		 */
		int build(Consumer<AbstractWidget> add, int scroll);
	}

	/** A scrolling part of the screen. Create it once as a field, {@link #build} it in every {@code init()}. */
	protected final class Column {
		private int scroll;
		private Object shownFor;
		private ScrollPane pane;

		public Column() {
			columns.add(this);
		}

		/** @param shows what the column shows, e.g. the selected index: when it changes, the column starts at the top again */
		public void build(int x, int y, int w, int h, Object shows, Content content) {
			if (!java.util.Objects.equals(shows, shownFor)) {
				scroll = 0;
				shownFor = shows;
			}
			List<AbstractWidget> added = new ArrayList<>();
			int clamped = fill(new ScrollPane(x, y, w, h), content, added);
			if (clamped != scroll) {
				// the content got shorter: build this column again, further up
				added.forEach(StudioScreen.this::removeWidget);
				scroll = clamped;
				fill(new ScrollPane(x, y, w, h), content, added);
			}
		}

		private int fill(ScrollPane built, Content content, List<AbstractWidget> added) {
			pane = built;
			int bottom = content.build(built.adder(widget -> {
				added.add(widget);
				StudioScreen.this.addRenderableWidget(widget);
			}), scroll);
			return built.finish(bottom, scroll, this::scrollTo);
		}

		/** The column isn't shown in this layout. */
		public void hide() {
			pane = null;
		}

		private void scrollTo(int to) {
			scroll = to;
			StudioScreen.this.init();
		}

		public int scroll() {
			return scroll;
		}

		/** For things drawn by hand in the column (null before the first {@link #build}). */
		public ScrollPane pane() {
			return pane;
		}

		private boolean mouseScrolled(double mouseX, double mouseY, double amount) {
			if (pane == null || !pane.contains(mouseX, mouseY) || pane.maxScroll() <= 0) return false;
			int next = pane.scrollBy(scroll, amount);
			if (next != scroll) scrollTo(next);
			return true;
		}
	}

	// ---------------------------------------------------------------- drawing

	public static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg) {
		drawPanel(g, x, y, w, h, bg, COL_BORDER);
	}

	public static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg, int border) {
		g.fill(x, y, x + w, y + h, bg);
		g.outline(x, y, w, h, border);
	}

	/**
	 * A short message at the bottom of a screen. What doesn't fit into a line is wrapped, the box grows upwards
	 * from {@code bottom}; the message of an error has a red box.
	 */
	public static void drawToast(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, String msg, int centerX, int bottom, int maxW, boolean error) {
		int maxLines = 5;
		var lines = font.split(Component.literal(msg), maxW - 20);
		int w = 0;
		for (int i = 0; i < Math.min(maxLines, lines.size()); i++) w = Math.max(w, font.width(lines.get(i)));
		int shown = Math.min(maxLines, lines.size());
		boolean cut = lines.size() > maxLines;
		w += 20;
		int h = 8 + shown * 10 + (cut ? 6 : 0);
		int top = bottom - h;
		drawPanel(g, centerX - w / 2, top, w, h, error ? 0xF47F1D1D : 0xF414532D, error ? COL_ERROR : COL_OK);
		for (int i = 0; i < shown; i++) g.centeredText(font, lines.get(i), centerX, top + 5 + i * 10, COL_TEXT);
		if (cut) g.centeredText(font, "\u2026", centerX, top + 1 + shown * 10, COL_TEXT);
	}

	/** The title in the title bar; override to place it differently or to add something. */
	protected void drawTitle(GuiGraphicsExtractor g) {
		g.text(this.font, this.title, panelX + 10, panelY + 13, COL_TEXT);
	}

	/** The backgrounds of the columns; override for another layout. */
	protected void drawColumns(GuiGraphicsExtractor g) {
		drawPanel(g, leftX, leftY, leftW, leftH, COL_BG_PANE);
		drawPanel(g, rightX, rightY, rightW, rightH, COL_BG_PANE);
	}

	/** Draws below the widgets, above the panel. */
	protected void renderBehind(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
	}

	/** Draws above the widgets. */
	protected void renderAbove(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		g.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(g, panelX, panelY, panelW, panelH, COL_BG_OUTER);
		drawTitle(g);
		g.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		drawColumns(g);
		for (RowList list : lists) list.render(g, this.font, mouseX, mouseY);
		renderBehind(g, mouseX, mouseY, partialTick);
		super.extractRenderState(g, mouseX, mouseY, partialTick);
		for (Column c : columns) if (c.pane != null) c.pane.renderScrollbar(g, c.scroll);
		renderAbove(g, mouseX, mouseY, partialTick);
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (RowList list : lists) {
				if (list.mouseClicked(event.x(), event.y())) {
					this.init();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		for (RowList list : draggable) if (list.mouseDragged(event.y())) return true;
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (RowList list : draggable) list.mouseReleased(event.y());
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		for (RowList list : lists) if (list.mouseScrolled(mouseX, mouseY, scrollY)) return true;
		for (Column c : columns) if (c.mouseScrolled(mouseX, mouseY, scrollY)) return true;
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	protected final Unsaved unsaved = new Unsaved(this::result);

	/** What Save would write, as a copy; Cancel and Escape ask if it changed since the studio was opened. Null: they never ask. */
	protected Object result() {
		return null;
	}

	@Override
	public void added() {
		super.added();
		draggable.forEach(RowList::stopDrag);
		unsaved.opened();
	}

	/** Cancel and Escape; after saving call {@link #close}. */
	@Override
	public void onClose() {
		if (unsaved.mayClose()) close();
	}

	/** Back to the parent without a question. */
	protected void close() {
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
