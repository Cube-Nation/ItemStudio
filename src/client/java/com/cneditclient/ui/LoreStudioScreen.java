package com.cneditclient.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Full-screen Lore Studio:
 * - Renders every lore line with its real formatted Component
 * - Supports reordering (↑ / ↓), adding, duplicating, deleting, and opening any line in TextStudioScreen!
 */
public class LoreStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT_PRIMARY = 0xFFF1F5F9;
	private static final int COL_TEXT_MUTED = 0xFF94A3B8;
	private static final int COL_ACCENT_BLUE = 0xFF3B82F6;
	private static final int COL_ACCENT_GREEN = 0xFF22C55E;
	private static final int COL_ACCENT_RED = 0xFFEF4444;
	private static final int ROW_H = 22;

	private final Screen parent;
	private final Consumer<ItemLore> onSave;
	private final List<Component> lines;
	private int selectedIdx = 0;
	private double scrollY = 0;

	private int panelX, panelY, panelW, panelH;
	private int listX, listY, listW, listH;

	public LoreStudioScreen(Screen parent, ItemLore initial, Consumer<ItemLore> onSave) {
		super(Component.literal("Lore Studio"));
		this.parent = parent;
		this.onSave = onSave;
		this.lines = new ArrayList<>(initial != null ? initial.lines() : List.of());
	}

	@Override
	protected void init() {
		this.clearWidgets();

		int marginX = Math.max(16, Math.min(60, this.width / 10));
		int marginY = Math.max(12, Math.min(30, this.height / 14));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int cancelW = 62;
		int saveW = 92;
		this.addRenderableWidget(
			new StyledButton(panelX + panelW - cancelW - 8, panelY + 6, cancelW, 18, Component.literal("Cancel"), this::onClose)
		);
		this.addRenderableWidget(
			new StyledButton(panelX + panelW - cancelW - saveW - 14, panelY + 6, saveW, 18, Component.literal("Save & Close"), () -> {
				if (onSave != null) onSave.accept(new ItemLore(List.copyOf(lines)));
				this.onClose();
			}, COL_ACCENT_GREEN)
		);

		// Action bar
		int barY = panelY + 36;
		int bx = panelX + 8;
		this.addRenderableWidget(
			new StyledButton(bx, barY, 72, 18, Component.literal("+ Add Line"), () -> {
				lines.add(Component.literal("New lore line"));
				selectedIdx = lines.size() - 1;
				this.init();
			}, COL_ACCENT_GREEN)
		);
		bx += 76;

		boolean hasSel = selectedIdx >= 0 && selectedIdx < lines.size();
		StyledButton editBtn = new StyledButton(bx, barY, 126, 18, Component.literal("✦ Edit in Text Studio…"), () -> {
			if (selectedIdx >= 0 && selectedIdx < lines.size()) {
				final int idx = selectedIdx;
				Minecraft.getInstance().gui.setScreen(new TextStudioScreen(this, lines.get(idx).getString(), updated -> {
					if (idx >= 0 && idx < lines.size()) {
						lines.set(idx, updated);
					}
				}));
			}
		}, COL_ACCENT_BLUE);
		editBtn.active = hasSel;
		this.addRenderableWidget(editBtn);
		bx += 130;

		StyledButton upBtn = new StyledButton(bx, barY, 22, 18, Component.literal("↑"), () -> {
			if (selectedIdx > 0 && selectedIdx < lines.size()) {
				Component tmp = lines.get(selectedIdx - 1);
				lines.set(selectedIdx - 1, lines.get(selectedIdx));
				lines.set(selectedIdx, tmp);
				selectedIdx--;
				this.init();
			}
		}).withTooltipText("Move line up");
		upBtn.active = hasSel && selectedIdx > 0;
		this.addRenderableWidget(upBtn);
		bx += 25;

		StyledButton downBtn = new StyledButton(bx, barY, 22, 18, Component.literal("↓"), () -> {
			if (selectedIdx >= 0 && selectedIdx < lines.size() - 1) {
				Component tmp = lines.get(selectedIdx + 1);
				lines.set(selectedIdx + 1, lines.get(selectedIdx));
				lines.set(selectedIdx, tmp);
				selectedIdx++;
				this.init();
			}
		}).withTooltipText("Move line down");
		downBtn.active = hasSel && selectedIdx < lines.size() - 1;
		this.addRenderableWidget(downBtn);
		bx += 25;

		StyledButton delBtn = new StyledButton(panelX + panelW - 64, barY, 56, 18, Component.literal("Delete"), () -> {
			if (selectedIdx >= 0 && selectedIdx < lines.size()) {
				lines.remove(selectedIdx);
				selectedIdx = Math.min(selectedIdx, lines.size() - 1);
				this.init();
			}
		}, COL_ACCENT_RED);
		delBtn.active = hasSel;
		this.addRenderableWidget(delBtn);

		listX = panelX + 8;
		listY = barY + 24;
		listW = panelW - 16;
		listH = Math.max(40, panelY + panelH - listY - 10);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);
		graphics.text(this.font, "Lore Studio  (" + lines.size() + " lines)", panelX + 10, panelY + 11, COL_TEXT_PRIMARY);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);

		drawPanel(graphics, listX, listY, listW, listH, COL_BG_PANE, COL_BORDER);
		if (lines.isEmpty()) {
			graphics.centeredText(this.font, "No lore lines yet. Click '+ Add Line' above.", listX + listW / 2, listY + 18, COL_TEXT_MUTED);
		} else {
			int maxScroll = Math.max(0, lines.size() * ROW_H - (listH - 6));
			scrollY = Math.max(0, Math.min(scrollY, maxScroll));
			graphics.enableScissor(listX + 2, listY + 2, listX + listW - 2, listY + listH - 2);
			for (int i = 0; i < lines.size(); i++) {
				int ry = listY + 3 + i * ROW_H - (int) scrollY;
				if (ry + ROW_H < listY || ry > listY + listH) continue;
				boolean sel = i == selectedIdx;
				boolean hov = mouseX >= listX + 2 && mouseX < listX + listW - 2 && mouseY >= Math.max(listY + 2, ry) && mouseY < Math.min(listY + listH - 2, ry + ROW_H);
				graphics.fill(listX + 3, ry, listX + listW - 3, ry + ROW_H - 2, sel ? 0x662563EB : (hov ? 0x443B82F6 : 0x441E293B));
				graphics.text(this.font, (i + 1) + ".", listX + 8, ry + 6, COL_TEXT_MUTED);
				graphics.text(this.font, lines.get(i), listX + 26, ry + 6, COL_TEXT_PRIMARY);
			}
			graphics.disableScissor();
		}

		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (event.x() >= listX + 2 && event.x() < listX + listW - 2 && event.y() >= listY + 2 && event.y() < listY + listH - 2) {
				int idx = (int) ((event.y() - (listY + 3) + scrollY) / ROW_H);
				if (idx >= 0 && idx < lines.size()) {
					selectedIdx = idx;
					if (doubleClick) {
						final int editIdx = idx;
						Minecraft.getInstance().gui.setScreen(new TextStudioScreen(this, lines.get(editIdx).getString(), updated -> {
							if (editIdx >= 0 && editIdx < lines.size()) lines.set(editIdx, updated);
						}));
						return true;
					}
					this.init();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollYDelta) {
		if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			int maxScroll = Math.max(0, lines.size() * ROW_H - (listH - 6));
			if (maxScroll > 0) {
				scrollY = Math.max(0, Math.min(maxScroll, scrollY - scrollYDelta * ROW_H));
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollYDelta);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	private static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg, int border) {
		g.fill(x, y, x + w, y + h, bg);
		g.fill(x, y, x + w, y + 1, border);
		g.fill(x, y + h - 1, x + w, y + h, border);
		g.fill(x, y, x + 1, y + h, border);
		g.fill(x + w - 1, y, x + w, y + h, border);
	}
}
