package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.component.CustomModelData;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Studio for {@code custom_model_data}: four independent lists (floats, flags, strings, colours), one tab each.
 * Item model definitions read entries by their index, so every row shows its index and can be reordered.
 */
public class CustomModelDataStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_GREEN = 0xFF22C55E;
	private static final int COL_RED = 0xFFEF4444;
	private static final int ROW_H = 22;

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

	private final Screen parent;
	private final Consumer<CustomModelData> onSave;
	private final List<Float> floats;
	private final List<Boolean> flags;
	private final List<String> strings;
	private final List<Integer> colors;

	private Tab tab = Tab.FLOATS;
	private int firstRow = 0;

	private int panelX, panelY, panelW, panelH;
	private int paneX, paneY, paneW, paneH;
	private int rowsX, rowsY, rowsW, rowsH, visibleRows;
	private final List<int[]> swatches = new ArrayList<>();

	public CustomModelDataStudioScreen(Screen parent, CustomModelData initial, Consumer<CustomModelData> onSave) {
		super(Component.literal("Custom Model Data Studio"));
		this.parent = parent;
		this.onSave = onSave;
		CustomModelData c = initial == null ? CustomModelData.EMPTY : initial;
		this.floats = new ArrayList<>(c.floats());
		this.flags = new ArrayList<>(c.flags());
		this.strings = new ArrayList<>(c.strings());
		this.colors = new ArrayList<>(c.colors());
	}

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
	protected void init() {
		this.clearWidgets();
		swatches.clear();
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;
		paneX = panelX + 8;
		paneY = panelY + 34;
		paneW = panelW - 16;
		paneH = panelH - 42;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), () -> {
			onSave.accept(new CustomModelData(List.copyOf(floats), List.copyOf(flags), List.copyOf(strings), List.copyOf(colors)));
			onClose();
		}, COL_GREEN).withTooltipText("Write the changes back to the item"));

		// tab bar
		int x = paneX + 8;
		int w = paneW - 16;
		int tabW = (w - 12) / 4;
		Tab[] tabs = Tab.values();
		for (int i = 0; i < tabs.length; i++) {
			Tab t = tabs[i];
			int tw = i == tabs.length - 1 ? w - (tabW + 4) * 3 : tabW;
			StyledButton b = new StyledButton(x + (tabW + 4) * i, paneY + 8, tw, 18, Component.literal(t.label + " (" + size(t) + ")"), () -> {
				tab = t;
				firstRow = 0;
				this.init();
			}, 0xFF38BDF8).setHighlighted(t == tab);
			b.withTooltipText(t.help);
			this.addRenderableWidget(b);
		}

		FormBuilder form = new FormBuilder(this.font, this::addRenderableWidget, x, paneY + 32, w);
		form.note(tab.help);

		rowsX = x;
		rowsY = form.y();
		rowsW = w;
		rowsH = Math.max(ROW_H, paneY + paneH - rowsY - 30);
		visibleRows = Math.max(1, rowsH / ROW_H);
		int n = list().size();
		firstRow = Math.max(0, Math.min(firstRow, Math.max(0, n - visibleRows)));
		for (int r = 0; r < visibleRows && firstRow + r < n; r++) {
			buildRow(firstRow + r, rowsY + r * ROW_H);
		}

		int by = paneY + paneH - 26;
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
		int idxW = 34;
		int btnW = 18;
		int btnsW = btnW * 3 + 4;
		int cx = x + idxW;
		int cw = w - idxW - btnsW - 6;
		TextLabel idx = new TextLabel(x, y, idxW - 4, 18, Component.literal("#" + i), FormBuilder.COL_HEADING);
		idx.setTooltip(Tooltip.create(Component.literal("Index " + i + " — use \"index\": " + i + " in the item model definition")));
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
						box.setTextColor(FormBuilder.COL_ERROR);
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
				}, 0xFF4ADE80).setHighlighted(v).withTooltipText("Flag at index " + i + " — click to toggle true/false");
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
				swatches.add(new int[]{cx, y, i});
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
						box.setTextColor(FormBuilder.COL_ERROR);
					}
				});
				this.addRenderableWidget(box);
				this.addRenderableWidget(FormBuilder.dropdownButton(this.font, hexX + hexW + 4, y, cw - 22 - hexW - 4, "colour", dyeEntries(),
					hex(colors.get(i)), "Dye", true, e -> {
						Integer c = parseColor(e.id());
						if (c != null) colors.set(i, c);
					}).withTooltipText("Pick a dye colour or type a hex value"));
			}
		}

		int bx = x + w - btnsW;
		int n = list().size();
		StyledButton up = new StyledButton(bx, y, btnW, 18, Component.literal("▲"), () -> swap(i, i - 1))
			.withTooltipText("Move up (entry becomes index " + (i - 1) + ")");
		StyledButton down = new StyledButton(bx + btnW + 2, y, btnW, 18, Component.literal("▼"), () -> swap(i, i + 1))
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

	@SuppressWarnings({"unchecked", "rawtypes"})
	private void swap(int a, int b) {
		List l = list();
		if (a < 0 || b < 0 || a >= l.size() || b >= l.size()) return;
		Object tmp = l.get(a);
		l.set(a, l.get(b));
		l.set(b, tmp);
		if (b < firstRow) firstRow = b;
		if (b >= firstRow + visibleRows) firstRow = b - visibleRows + 1;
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
			out.add(RegistrySearchList.Entry.ofColor(hex(c), Choices.pretty(d.getSerializedName()) + "  " + hex(c), c));
		}
		out.add(RegistrySearchList.Entry.ofColor("#FFFFFF", "Pure white  #FFFFFF", 0xFFFFFF));
		out.add(RegistrySearchList.Entry.ofColor("#000000", "Pure black  #000000", 0x000000));
		return out;
	}

	// ---------------------------------------------------------------- rendering & input

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG_OUTER);
		graphics.outline(panelX, panelY, panelW, panelH, COL_BORDER);
		graphics.text(this.font, "Custom Model Data Studio", panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		graphics.fill(paneX, paneY, paneX + paneW, paneY + paneH, COL_BG_PANE);
		graphics.outline(paneX, paneY, paneW, paneH, COL_BORDER);
		if (list().isEmpty()) {
			graphics.text(this.font, "No " + tab.label.toLowerCase(Locale.ROOT) + " yet — add one below.", rowsX + 4, rowsY + 6, COL_MUTED);
		}
		for (int[] s : swatches) {
			if (s[2] >= colors.size()) continue;
			graphics.fill(s[0], s[1], s[0] + 18, s[1] + 18, 0xFF000000 | colors.get(s[2]));
			graphics.outline(s[0], s[1], 18, 18, 0xFF94A3B8);
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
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

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
