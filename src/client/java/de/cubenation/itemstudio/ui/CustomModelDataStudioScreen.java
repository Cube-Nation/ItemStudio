package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.component.CustomModelData;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Studio for {@code custom_model_data}: four independent lists (floats, flags, strings, colours), one tab each.
 * Item model definitions read entries by their index, so every row shows its index and can be reordered.
 */
public class CustomModelDataStudioScreen extends StudioScreen {
	private static final int ROW_H = 22;
	/** The part with the number, which can be dragged. */
	private static final int INDEX_W = 40;

	private enum Tab {
		FLOATS("Floats", "Numbers, read by the \"custom_model_data\" range_dispatch property (index = entry number)."),
		FLAGS("Flags", "true/false values, read by the \"custom_model_data\" condition property (index = entry number)."),
		STRINGS("Strings", "Text values, read by the \"custom_model_data\" select property (index = entry number)."),
		COLORS("Colors", "RGB colours, read by the \"custom_model_data\" tint source (index = entry number).");

		final String label;
		final String help;

		Tab(String label, String help) {
			this.label = label;
			this.help = help;
		}
	}

	private final Consumer<CustomModelData> onSave;
	private final List<Float> floats;
	private final List<Boolean> flags;
	private final List<String> strings;
	private final List<Integer> colors;

	private Tab tab = Tab.FLOATS;
	private int firstRow = 0;

	/** One pane instead of two columns. */
	private int paneX, paneW;
	private int rowsX, rowsY, rowsW, rowsH, visibleRows;

	public CustomModelDataStudioScreen(Screen parent, CustomModelData initial, Consumer<CustomModelData> onSave) {
		super(parent, Component.literal("Custom Model Data Studio"));
		this.onSave = onSave;
		CustomModelData c = initial == null ? CustomModelData.EMPTY : initial;
		this.floats = new ArrayList<>(c.floats());
		this.flags = new ArrayList<>(c.flags());
		this.strings = new ArrayList<>(c.strings());
		this.colors = new ArrayList<>(c.colors());
	}

	private final RowDrag drag = new RowDrag();
	private int dragged;

	private List<?> list() {
		return switch (tab) {
			case FLOATS -> floats;
			case FLAGS -> flags;
			case STRINGS -> strings;
			case COLORS -> colors;
		};
	}

	private int size(Tab t) {
		return switch (t) {
			case FLOATS -> floats.size();
			case FLAGS -> flags.size();
			case STRINGS -> strings.size();
			case COLORS -> colors.size();
		};
	}

	@Override
	protected CustomModelData result() {
		return new CustomModelData(List.copyOf(floats), List.copyOf(flags), List.copyOf(strings), List.copyOf(colors));
	}

	@Override
	protected void init() {
		this.clearWidgets();
		layoutPanel();
		paneX = panelX + 8;
		paneW = panelW - 16;
		addSaveAndCancel("Write the changes back to the item", () -> {
			onSave.accept(result());
			close();
		});

		// tab bar
		int x = paneX + 8;
		int w = paneW - 16;
		int tabW = (w - 12) / 4;
		Tab[] tabs = Tab.values();
		for (int i = 0; i < tabs.length; i++) {
			Tab t = tabs[i];
			int tw = i == tabs.length - 1 ? w - (tabW + 4) * 3 : tabW;
			StyledButton b = new StyledButton(x + (tabW + 4) * i, contentY + 8, tw, 18, Component.literal(t.label + " (" + size(t) + ")"), () -> {
				tab = t;
				firstRow = 0;
				this.init();
			}, 0xFF38BDF8).setHighlighted(t == tab);
			b.withTooltipText(t.help);
			this.addRenderableWidget(b);
		}

		FormBuilder form = new FormBuilder(this.font, this::addRenderableWidget, x, contentY + 32, w);
		form.note(tab.help);

		rowsX = x;
		rowsY = form.y();
		rowsW = w;
		rowsH = Math.max(ROW_H, contentY + contentH - rowsY - 30);
		visibleRows = Math.max(1, rowsH / ROW_H);
		int n = list().size();
		firstRow = Math.max(0, Math.min(firstRow, Math.max(0, n - visibleRows)));
		for (int r = 0; r < visibleRows && firstRow + r < n; r++) {
			buildRow(firstRow + r, rowsY + r * ROW_H);
		}

		int by = contentY + contentH - 26;
		if (n > visibleRows) {
			String range = "Entries " + firstRow + "–" + Math.min(n - 1, firstRow + visibleRows - 1) + " of " + n + " · scroll to see more";
			this.addRenderableWidget(new TextLabel(x, by - 12, w, 10, Component.literal(range), COL_MUTED));
		}
		int addW = Math.min(140, (w - 4) / 2);
		if (tab == Tab.COLORS) {
			this.addRenderableWidget(FormBuilder.actionDropdown(this.font, x, by, addW, "colour to add", dyeEntries(), "+ Add colour", true, e -> {
				Integer c = parseColor(e.id());
				if (c != null) {
					colors.add(c);
					scrollToEnd();
				}
			}).withTooltipText("Append a colour (choose a dye colour or type a hex value like #FF8800)"));
		} else {
			this.addRenderableWidget(new StyledButton(x, by, addW, 18, Component.literal("+ Add entry"), () -> {
				switch (tab) {
					case FLOATS -> floats.add(0f);
					case FLAGS -> flags.add(false);
					case STRINGS -> strings.add("");
					default -> {
					}
				}
				scrollToEnd();
				this.init();
			}, COL_GREEN).withTooltipText("Append a new entry at index " + n));
		}
		StyledButton clear = new StyledButton(x + w - addW, by, addW, 18, Component.literal("Clear " + tab.label.toLowerCase(Locale.ROOT)), () -> {
			list().clear();
			firstRow = 0;
			this.init();
		}, COL_RED).withTooltipText("Remove every entry of this list");
		clear.active = n > 0;
		this.addRenderableWidget(clear);
	}

	private void scrollToEnd() {
		firstRow = Math.max(0, list().size() - visibleRows);
	}

	private void buildRow(int i, int y) {
		int x = rowsX;
		int w = rowsW;
		int idxW = INDEX_W;
		int btnW = 18;
		int btnsW = btnW * 3 + 4;
		int cx = x + idxW;
		int cw = w - idxW - btnsW - 6;
		TextLabel idx = new TextLabel(x, y, idxW - 4, 18, Component.literal(RowDrag.GRIP_SPACE + "#" + i), COL_HEADING);
		idx.withHelp("> Index " + i + " — use \"index\": " + i + " in the item model definition.\nDrag: Move the entry");
		this.addRenderableWidget(idx);

		switch (tab) {
			case FLOATS -> {
				EditBox box = new EditBox(this.font, cx, y, cw, 18, Component.literal("Float #" + i));
				box.setMaxLength(32);
				box.setValue(FormBuilder.fmt(floats.get(i), false));
				box.setTooltip(Tooltip.create(Component.literal("Float value at index " + i + " (any decimal number)")));
				box.setResponder(t -> {
					try {
						float f = Float.parseFloat(t.trim().replace(',', '.'));
						if (!Float.isFinite(f)) throw new NumberFormatException();
						floats.set(i, f);
						box.setTextColor(0xFFE0E0E0);
					} catch (NumberFormatException e) {
						box.setTextColor(COL_ERROR);
					}
				});
				this.addRenderableWidget(box);
			}
			case FLAGS -> {
				boolean v = flags.get(i);
				StyledButton[] holder = new StyledButton[1];
				holder[0] = new StyledButton(cx, y, Math.min(90, cw), 18, flagText(v), () -> {
					boolean nv = !flags.get(i);
					flags.set(i, nv);
					holder[0].setMessage(flagText(nv));
					holder[0].setHighlighted(nv);
				}, 0xFF4ADE80).setHighlighted(v).withTooltipText("Flag at index " + i);
				this.addRenderableWidget(holder[0]);
			}
			case STRINGS -> {
				EditBox box = new EditBox(this.font, cx, y, cw, 18, Component.literal("String #" + i));
				box.setMaxLength(32767);
				box.setValue(strings.get(i));
				box.setTooltip(Tooltip.create(Component.literal("String value at index " + i)));
				box.setResponder(t -> strings.set(i, t));
				this.addRenderableWidget(box);
			}
			case COLORS -> {
				int hexX = cx + 22;
				int presetW = Math.min(70, Math.max(30, cw / 3));
				int hexW = Math.max(50, cw - 22 - presetW - 4);
				EditBox box = new EditBox(this.font, hexX, y, hexW, 18, Component.literal("Colour #" + i));
				box.setMaxLength(9);
				box.setValue(hex(colors.get(i)));
				box.setTooltip(Tooltip.create(Component.literal("Colour at index " + i + " as hex (#RRGGBB)")));
				box.setResponder(t -> {
					Integer c = parseColor(t);
					if (c != null) {
						colors.set(i, c);
						box.setTextColor(0xFFE0E0E0);
					} else {
						box.setTextColor(COL_ERROR);
					}
				});
				this.addRenderableWidget(box);
				this.addRenderableWidget(ColorButton.picker(cx, y, 18, 18, "Colour " + i, () -> i < colors.size() ? colors.get(i) : 0, c -> colors.set(i, c)));
				this.addRenderableWidget(FormBuilder.dropdownButton(this.font, hexX + hexW + 4, y, cw - 22 - hexW - 4, "colour", dyeEntries(),
					hex(colors.get(i)), "Dye", true, e -> {
						Integer c = parseColor(e.id());
						if (c != null) colors.set(i, c);
					}).withTooltipText("Pick a dye colour or type a hex value"));
			}
		}

		int bx = x + w - btnsW;
		int n = list().size();
		StyledButton up = new StyledButton(bx, y, btnW, 18, Component.literal("▲"), () -> moveRow(i, i - 1))
			.withTooltipText("Move up (entry becomes index " + (i - 1) + ")");
		StyledButton down = new StyledButton(bx + btnW + 2, y, btnW, 18, Component.literal("▼"), () -> moveRow(i, i + 1))
			.withTooltipText("Move down (entry becomes index " + (i + 1) + ")");
		StyledButton rm = new StyledButton(bx + (btnW + 2) * 2, y, btnW, 18, Component.literal("×"), () -> {
			list().remove(i);
			this.init();
		}, COL_RED).withTooltipText("Remove — later entries shift down by one index");
		up.active = i > 0;
		down.active = i < n - 1;
		this.addRenderableWidget(up);
		this.addRenderableWidget(down);
		this.addRenderableWidget(rm);
	}

	private void moveRow(int from, int to) {
		int row = moveEntry(list(), from, to - from);
		if (row < firstRow) firstRow = row;
		if (row >= firstRow + visibleRows) firstRow = row - visibleRows + 1;
		this.init();
	}

	private static Component flagText(boolean v) {
		return Component.literal(v ? "true" : "false").withStyle(v ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED);
	}

	static String hex(int c) {
		return String.format(Locale.ROOT, "#%06X", c & 0xFFFFFF);
	}

	static Integer parseColor(String s) {
		if (s == null) return null;
		String t = s.trim();
		if (t.startsWith("#")) t = t.substring(1);
		else if (t.startsWith("0x") || t.startsWith("0X")) t = t.substring(2);
		if (t.length() != 6) return null;
		try {
			return Integer.parseInt(t, 16);
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static List<RegistrySearchList.Entry> dyeEntries() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (DyeColor d : DyeColor.values()) {
			int c = d.getTextureDiffuseColor() & 0xFFFFFF;
			out.add(RegistrySearchList.Entry.ofColor(hex(c), Choices.name(d) + "  " + hex(c), c));
		}
		out.add(RegistrySearchList.Entry.ofColor("#FFFFFF", "Pure white  #FFFFFF", 0xFFFFFF));
		out.add(RegistrySearchList.Entry.ofColor("#000000", "Pure black  #000000", 0x000000));
		return out;
	}

	// ---------------------------------------------------------------- rendering & input

	@Override
	protected void drawColumns(GuiGraphicsExtractor g) {
		drawPanel(g, paneX, contentY, paneW, contentH, COL_BG_PANE);
	}

	@Override
	protected void renderBehind(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (list().isEmpty()) {
			graphics.text(this.font, "No " + tab.label.toLowerCase(Locale.ROOT) + " yet — add one below.", rowsX + 4, rowsY + 6, COL_MUTED);
		}
	}

	@Override
	protected void renderAbove(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		int step = drag.scrollStep(mouseY, rowsY, rowsY + visibleRows * ROW_H);
		if (step != 0 && firstRow + step >= 0 && firstRow + step + visibleRows <= list().size()) {
			firstRow += step;
			this.init();
		}
		for (int i = firstRow; i < Math.min(list().size(), firstRow + visibleRows); i++) {
			int y = rowsY + (i - firstRow) * ROW_H;
			RowDrag.grip(graphics, rowsX, y, 18, mouseX >= rowsX && mouseX < rowsX + INDEX_W - 4 && mouseY >= y && mouseY < y + 18);
		}
		graphics.enableScissor(rowsX, rowsY - 2, rowsX + rowsW, rowsY + visibleRows * ROW_H);
		drag.render(graphics, rowsX, rowsW, mouseY, firstRowY(), ROW_H, 0, list().size());
		graphics.disableScissor();
	}

	/** Where entry 0 is, or would be if it wasn't scrolled away; rows have a gap below them. */
	private int firstRowY() {
		return rowsY - 1 - firstRow * ROW_H;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int row = (int) Math.floor((event.y() - firstRowY()) / ROW_H);
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && event.x() >= rowsX && event.x() < rowsX + INDEX_W - 4
			&& event.y() >= rowsY && row < Math.min(list().size(), firstRow + visibleRows)) {
			this.setFocused(null);
			dragged = row;
			drag.start(row, event.y());
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		return drag.drag(event.y()) || super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int by = drag.release(event.y(), firstRowY(), ROW_H, 0, list().size());
			if (by != 0) moveRow(dragged, dragged + by);
		}
		return super.mouseReleased(event);
	}

	@Override
	public void added() {
		super.added();
		drag.stop();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= rowsX && mouseX <= rowsX + rowsW && mouseY >= rowsY && mouseY <= rowsY + rowsH) {
			int n = list().size();
			int next = Math.max(0, Math.min(Math.max(0, n - visibleRows), firstRow - (int) Math.signum(scrollY)));
			if (next != firstRow) {
				firstRow = next;
				this.init();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}
}
