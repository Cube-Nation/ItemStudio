package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Lore Studio: edits the lines of {@code lore} (vanilla max {@link ItemLore#MAX_LINES} lines).
 * <p>
 * Lines are previewed with the vanilla lore style (purple italic unless the line overrides it). A toolbar acts on the
 * selected line (add / insert above / duplicate / move / remove / edit in Text Studio) and every visible row also
 * has its own explicit ✎ and × buttons. Clicking a row only selects it.
 */
public class LoreStudioScreen extends StudioScreen {
	private static final int ROW_H = 20;
	/** Default style vanilla applies to lore lines (ItemLore.LORE_STYLE is private). */
	private static final Style LORE_STYLE = Style.EMPTY.withColor(ChatFormatting.DARK_PURPLE).withItalic(true);

	private final Consumer<ItemLore> onSave;
	private final List<Component> lines;
	private int selectedIdx;
	/** First visible row (scrolling is row-based so the per-row buttons stay aligned). */
	private int scrollRow = 0;
	private final RowDrag drag = new RowDrag();

	private int listX, listY, listW, listH;

	/** Item used for the tooltip preview in Text Studio (null = no item preview). */
	private net.minecraft.world.item.ItemStack previewBase;

	public LoreStudioScreen withPreviewBase(net.minecraft.world.item.ItemStack stack) {
		this.previewBase = stack == null ? null : stack.copy();
		return this;
	}

	public LoreStudioScreen(Screen parent, ItemLore initial, Consumer<ItemLore> onSave) {
		super(parent, Component.literal("Lore Studio"));
		this.onSave = onSave;
		this.lines = new ArrayList<>(initial != null ? initial.lines() : List.of());
		this.selectedIdx = lines.isEmpty() ? -1 : 0;
	}

	/** Wider margins than the other studios. */
	@Override
	protected void layoutPanel() {
		int marginX = Math.max(8, Math.min(40, this.width / 12));
		int marginY = Math.max(8, Math.min(24, this.height / 16));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;
	}

	private int visibleRows() {
		return Math.max(1, (listH - 4) / ROW_H);
	}

	private boolean full() {
		return lines.size() >= ItemLore.MAX_LINES;
	}

	@Override
	protected ItemLore result() {
		return new ItemLore(List.copyOf(lines));
	}

	@Override
	protected void init() {
		this.clearWidgets();
		layoutPanel();
		if (selectedIdx >= lines.size()) selectedIdx = lines.size() - 1;

		this.addRenderableWidget(new Unsaved.CancelButton(panelX + panelW - 70, panelY + 6, 62, 18, Component.literal("Cancel"),
			"Discard all changes made in this studio", this::onClose, unsaved));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 6, 92, 18, Component.literal("Save & Close"), () -> {
			if (onSave != null) onSave.accept(result());
			close();
		}, COL_GREEN).withTooltipText("Write the lore lines back to the item"));

		boolean hasSel = selectedIdx >= 0 && selectedIdx < lines.size();
		String fullMsg = "Vanilla allows at most " + ItemLore.MAX_LINES + " lore lines.";
		List<StyledButton> bar = new ArrayList<>();

		StyledButton all = new StyledButton(0, 0, 0, 18, Component.literal("✎ Edit all…"), () ->
			LoreText.openStudio(this, previewBase, lines, edited -> {
				lines.clear();
				lines.addAll(edited);
				selectedIdx = lines.isEmpty() ? -1 : Math.min(Math.max(0, selectedIdx), lines.size() - 1);
				scrollRow = 0;
			}), COL_BLUE)
			.withTooltipText("Edit all lines in one Text Studio: Enter starts a new lore line, Alt+↑/↓ moves it");
		bar.add(all);

		StyledButton add = new StyledButton(0, 0, 0, 18, Component.literal("+ Add line…"), () -> openEditor(lines.size(), null), COL_GREEN)
			.withTooltipText(full() ? fullMsg : "Write a new line in Text Studio and append it at the end");
		add.active = !full();
		bar.add(add);

		StyledButton blank = new StyledButton(0, 0, 0, 18, Component.literal("+ Empty line"), () -> {
			int at = hasSel ? selectedIdx + 1 : lines.size();
			lines.add(at, Component.empty());
			select(at);
		}, COL_GREEN).withTooltipText(full() ? fullMsg : "Insert an empty spacer line below the selected line (or at the end)");
		blank.active = !full();
		bar.add(blank);

		StyledButton insert = new StyledButton(0, 0, 0, 18, Component.literal("Insert above…"), () -> openEditor(selectedIdx, null), COL_GREEN)
			.withTooltipText(full() ? fullMsg : "Write a new line in Text Studio and insert it above the selected line");
		insert.active = hasSel && !full();
		bar.add(insert);

		StyledButton edit = new StyledButton(0, 0, 0, 18, Component.literal("✎ Edit…"), () -> {
			if (selectedIdx >= 0 && selectedIdx < lines.size()) openEditor(selectedIdx, lines.get(selectedIdx));
		}, COL_BLUE).withTooltipText("Edit the selected line in Text Studio (colours, gradients, fonts, …)");
		edit.active = hasSel;
		bar.add(edit);

		StyledButton dup = new StyledButton(0, 0, 0, 18, Component.literal("Duplicate"), () -> {
			if (selectedIdx >= 0 && selectedIdx < lines.size() && !full()) {
				lines.add(selectedIdx + 1, lines.get(selectedIdx).copy());
				select(selectedIdx + 1);
			}
		}).withTooltipText(full() ? fullMsg : "Copy the selected line directly below it");
		dup.active = hasSel && !full();
		bar.add(dup);

		StyledButton up = new StyledButton(0, 0, 0, 18, Component.literal("▲"), () -> moveLine(selectedIdx, selectedIdx - 1))
			.withTooltipText("Move the selected line up" + RowDrag.HINT);
		up.active = hasSel && selectedIdx > 0;
		bar.add(up);

		StyledButton down = new StyledButton(0, 0, 0, 18, Component.literal("▼"), () -> moveLine(selectedIdx, selectedIdx + 1))
			.withTooltipText("Move the selected line down" + RowDrag.HINT);
		down.active = hasSel && selectedIdx < lines.size() - 1;
		bar.add(down);

		StyledButton del = new StyledButton(0, 0, 0, 18, Component.literal("× Remove"), () -> remove(selectedIdx), COL_RED)
			.withTooltipText("Remove the selected line");
		del.active = hasSel;
		bar.add(del);

		layoutBar(bar, panelX + 8, panelY + 36, panelW - 16);

		listX = panelX + 8;
		listY = panelY + 60;
		listW = panelW - 16;
		listH = Math.max(ROW_H + 4, panelY + panelH - listY - 22);

		int maxScroll = Math.max(0, lines.size() - visibleRows());
		scrollRow = Math.max(0, Math.min(scrollRow, maxScroll));

		// Explicit per-row buttons for the visible rows.
		int rows = visibleRows();
		for (int r = 0; r < rows; r++) {
			int i = scrollRow + r;
			if (i >= lines.size()) break;
			int ry = listY + 2 + r * ROW_H;
			int idx = i;
			this.addRenderableWidget(new StyledButton(listX + listW - 44, ry + 1, 20, 17, Component.literal("✎"),
				() -> openEditor(idx, lines.get(idx)), COL_BLUE).withTooltipText("Edit line " + (i + 1) + " in Text Studio"));
			this.addRenderableWidget(new StyledButton(listX + listW - 22, ry + 1, 20, 17, Component.literal("×"),
				() -> remove(idx), COL_RED).withTooltipText("Remove line " + (i + 1)));
		}
	}

	/** Distributes the buttons over the available width, proportional to their label width. */
	private void layoutBar(List<StyledButton> bar, int x, int y, int w) {
		int gap = 3;
		int[] want = new int[bar.size()];
		int total = 0;
		for (int i = 0; i < bar.size(); i++) {
			want[i] = this.font.width(bar.get(i).getMessage()) + 12;
			total += want[i];
		}
		int avail = w - gap * (bar.size() - 1);
		double scale = total > avail ? avail / (double) total : 1.0;
		int cx = x;
		for (int i = 0; i < bar.size(); i++) {
			int bw = Math.max(14, (int) Math.floor(want[i] * scale));
			StyledButton b = bar.get(i);
			b.setX(cx);
			b.setY(y);
			b.setWidth(bw);
			this.addRenderableWidget(b);
			cx += bw + gap;
		}
	}

	private void select(int idx) {
		selectedIdx = idx;
		int rows = visibleRows();
		if (idx < scrollRow) scrollRow = idx;
		else if (idx >= scrollRow + rows) scrollRow = idx - rows + 1;
		this.init();
	}

	private void moveLine(int from, int to) {
		select(moveEntry(lines, from, to - from));
	}

	private void remove(int idx) {
		if (idx < 0 || idx >= lines.size()) return;
		lines.remove(idx);
		if (lines.isEmpty()) {
			selectedIdx = -1;
			this.init();
		} else {
			select(Math.min(idx, lines.size() - 1));
		}
	}

	/**
	 * Opens Text Studio. With {@code existing == null} a new line is inserted at {@code index} when the user
	 * applies; otherwise line {@code index} is replaced. Cancelling Text Studio changes nothing.
	 */
	private void openEditor(int index, Component existing) {
		if (existing == null && full()) return;
		String mm = existing == null ? "" : RichTextDocument.itemComponentToMiniMessage(existing);
		TextStudioScreen studio = new TextStudioScreen(this, mm, TextCapabilities.LORE_LINE, updated -> {
			if (existing == null) {
				int at = Math.max(0, Math.min(index, lines.size()));
				if (!full()) {
					lines.add(at, updated);
					selectedIdx = at;
					int rows = visibleRows();
					if (at < scrollRow) scrollRow = at;
					else if (at >= scrollRow + rows) scrollRow = at - rows + 1;
				}
			} else if (index >= 0 && index < lines.size()) {
				lines.set(index, updated);
				selectedIdx = index;
			}
		});
		if (previewBase != null) {
			studio.withPreview(TextPreview.loreLine(previewBase, lines, index, existing == null));
		}
		Minecraft.getInstance().gui.setScreen(studio);
	}

	/** One list over the whole width. */
	@Override
	protected void drawColumns(GuiGraphicsExtractor graphics) {
		drawPanel(graphics, listX, listY, listW, listH, COL_BG_PANE);
	}

	@Override
	protected void drawTitle(GuiGraphicsExtractor graphics) {
		graphics.text(this.font, "Lore Studio", panelX + 10, panelY + 11, COL_TEXT);
		String count = lines.size() + " / " + ItemLore.MAX_LINES + " lines";
		graphics.text(this.font, count, panelX + 10 + this.font.width("Lore Studio") + 10, panelY + 11, full() ? COL_RED : COL_MUTED);
	}

	@Override
	protected void renderBehind(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {

		if (lines.isEmpty()) {
			graphics.centeredText(this.font, "No lore lines yet. Use \"+ Add line…\" above.", listX + listW / 2, listY + 18, COL_MUTED);
		} else {
			int rows = visibleRows();
			int step = drag.scrollStep(mouseY, listY, listY + listH);
			if (step != 0 && scrollRow + step >= 0 && scrollRow + step + rows <= lines.size()) {
				scrollRow += step;
				this.init();
			}
			int numW = this.font.width(lines.size() + ".") + 4;
			int textX = listX + 8 + numW;
			int textMaxW = listW - 8 - numW - 60;
			graphics.enableScissor(listX + 2, listY + 2, listX + listW - 48, listY + listH - 2);
			for (int r = 0; r < rows; r++) {
				int i = scrollRow + r;
				if (i >= lines.size()) break;
				int ry = listY + 2 + r * ROW_H;
				boolean sel = i == selectedIdx;
				boolean hov = mouseX >= listX + 2 && mouseX < listX + listW - 48 && mouseY >= ry && mouseY < ry + ROW_H;
				graphics.fill(listX + 3, ry, listX + listW - 3, ry + ROW_H - 1, sel ? 0x662563EB : (hov ? 0x443B82F6 : 0x441E293B));
				graphics.text(this.font, (i + 1) + ".", listX + 8, ry + 6, COL_MUTED);
				if (hov && lines.size() > 1) RowDrag.dots(graphics, listX + 5, ry, ROW_H - 1, 0xFFCBD5E1);
				Component line = lines.get(i);
				if (line.getString().isEmpty()) {
					graphics.text(this.font, "(empty line)", textX, ry + 6, 0xFF64748B);
				} else {
					Component styled = Component.empty().withStyle(LORE_STYLE).append(line);
					var parts = this.font.split(styled, Math.max(20, textMaxW));
					if (!parts.isEmpty()) {
						graphics.text(this.font, parts.getFirst(), textX, ry + 6, 0xFFFFFFFF);
						if (parts.size() > 1) {
							graphics.text(this.font, "…", textX + Math.max(20, textMaxW), ry + 6, COL_MUTED);
						}
					}
				}
			}
			drag.render(graphics, listX + 3, listW - 6, mouseY, listY + 2 - scrollRow * ROW_H, ROW_H, 0, lines.size());
			graphics.disableScissor();
			if (lines.size() > rows) {
				String more = "Lines " + (scrollRow + 1) + "–" + Math.min(lines.size(), scrollRow + rows) + " of " + lines.size() + " (scroll)";
				graphics.text(this.font, more, listX + listW - this.font.width(more) - 4, listY + listH + 4, COL_MUTED);
			}
		}
		graphics.text(this.font, this.font.plainSubstrByWidth(
				"Click a line to select it; double-click or ✎ edits it. Preview uses the default lore style (purple italic).", listW - 130),
			listX, listY + listH + 4, COL_MUTED);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (event.x() >= listX + 2 && event.x() < listX + listW - 48 && event.y() >= listY + 2 && event.y() < listY + listH - 2) {
				int idx = scrollRow + (int) ((event.y() - (listY + 2)) / ROW_H);
				if (idx >= 0 && idx < lines.size()) {
					if (doubleClick) {
						selectedIdx = idx;
						openEditor(idx, lines.get(idx));
						return true;
					}
					select(idx);
					drag.start(idx, event.y());
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		return drag.drag(event.y()) || super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int by = drag.release(event.y(), listY + 2 - scrollRow * ROW_H, ROW_H, 0, lines.size());
			if (by != 0) moveLine(selectedIdx, selectedIdx + by);
		}
		return super.mouseReleased(event);
	}

	@Override
	public void added() {
		super.added();
		drag.stop();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollYDelta) {
		if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			int maxScroll = Math.max(0, lines.size() - visibleRows());
			int next = Math.max(0, Math.min(maxScroll, scrollRow - (int) Math.signum(scrollYDelta)));
			if (next != scrollRow) {
				scrollRow = next;
				this.init();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollYDelta);
	}
}
