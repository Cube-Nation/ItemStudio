package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * Full-screen studio for {@code enchantments} / {@code stored_enchantments}.
 * <p>
 * Left: enchantments on the item (click a row to select it, × to remove it), "+ Add enchantment" searchable dropdown.
 * Right: editor for the selected enchantment: type (dropdown), level 1–255 (typed, with I–V / max / 10 / 255 presets),
 * plus hints for the vanilla max level, supported items and incompatibilities.
 */
public class EnchantmentStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_GREEN = 0xFF22C55E;
	private static final int COL_RED = 0xFFEF4444;
	private static final int COL_PURPLE = 0xFFA855F7;
	private static final int COL_WARN = 0xFFFBBF24;
	private static final int ROW_H = 20;
	private static final int X_W = 14;
	private static final int MAX_LEVEL = 255;

	private static final class Row {
		Holder<Enchantment> holder;
		int level;

		Row(Holder<Enchantment> holder, int level) {
			this.holder = holder;
			this.level = level;
		}
	}

	private final Screen parent;
	private final HolderLookup.Provider registries;
	private final Consumer<ItemEnchantments> onSave;
	private final List<Row> rows = new ArrayList<>();

	private int selected;
	private double listScroll = 0;

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listX, listY, listW, listH;

	public EnchantmentStudioScreen(Screen parent, HolderLookup.Provider registries, ItemEnchantments initial, Consumer<ItemEnchantments> onSave) {
		super(Component.literal("Enchantment Studio"));
		this.parent = parent;
		HolderLookup.Provider reg = registries;
		if (reg == null && Minecraft.getInstance().level != null) {
			reg = Minecraft.getInstance().level.registryAccess();
		}
		this.registries = reg;
		this.onSave = onSave;
		if (initial != null) {
			for (var entry : initial.entrySet()) {
				rows.add(new Row(entry.getKey(), entry.getIntValue()));
			}
		}
		this.selected = rows.isEmpty() ? -1 : 0;
	}

	// ---------------------------------------------------------------- model helpers

	private List<Holder.Reference<Enchantment>> allEnchantments() {
		if (registries == null) return List.of();
		return registries.lookup(Registries.ENCHANTMENT)
			.map(lookup -> lookup.listElements()
				.sorted(Comparator.comparing(h -> h.value().description().getString()))
				.toList())
			.orElse(List.of());
	}

	private Holder<Enchantment> holder(String id) {
		for (var h : allEnchantments()) {
			if (h.key().identifier().toString().equals(id)) return h;
		}
		return null;
	}

	private int indexOf(String id) {
		for (int i = 0; i < rows.size(); i++) {
			if (Choices.id(rows.get(i).holder).equals(id)) return i;
		}
		return -1;
	}

	private boolean hasSelection() {
		return selected >= 0 && selected < rows.size();
	}

	private static String name(Holder<Enchantment> h) {
		return h.value().description().getString();
	}

	public static String roman(int level) {
		String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
		return level >= 1 && level <= 10 ? r[level] : String.valueOf(level);
	}

	/** Names of enchantments currently on the item that cannot normally be combined with {@code h}. */
	private List<String> conflictsOnItem(Holder<Enchantment> h) {
		List<String> out = new ArrayList<>();
		String id = Choices.id(h);
		for (Row r : rows) {
			if (Choices.id(r.holder).equals(id)) continue;
			try {
				if (!Enchantment.areCompatible(h, r.holder)) out.add(name(r.holder));
			} catch (RuntimeException ignored) {
				// unbound tag in exclusive set — treat as compatible
			}
		}
		return out;
	}

	private static List<String> exclusiveNames(Holder<Enchantment> h) {
		List<String> out = new ArrayList<>();
		try {
			var set = h.value().exclusiveSet();
			set.stream().forEach(o -> {
				if (!Choices.id(o).equals(Choices.id(h))) out.add(o.value().description().getString());
			});
			if (out.isEmpty() && set.unwrapKey().isPresent()) {
				out.add("#" + set.unwrapKey().get().location());
			}
		} catch (RuntimeException ignored) {
		}
		return out;
	}

	private static String supportedItems(Holder<Enchantment> h) {
		var set = h.value().getSupportedItems();
		return set.unwrapKey().map(k -> "#" + Choices.shortId(k.location().toString()))
			.orElse(set.size() + " item" + (set.size() == 1 ? "" : "s"));
	}

	private ItemEnchantments buildResult() {
		ItemEnchantments.Mutable mut = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		for (Row r : rows) {
			mut.set(r.holder, Math.max(1, Math.min(MAX_LEVEL, r.level)));
		}
		return mut.toImmutable();
	}

	private List<RegistrySearchList.Entry> pickerEntries(String forReplacingId) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (var h : allEnchantments()) {
			String id = h.key().identifier().toString();
			String label = name(h) + "  (max " + roman(h.value().getMaxLevel()) + ")";
			if (indexOf(id) >= 0 && !id.equals(forReplacingId)) {
				label += "  ✓ on item";
			} else {
				List<String> c = conflictsOnItem(h);
				if (forReplacingId != null) {
					c.removeIf(n -> hasSelection() && n.equals(name(rows.get(selected).holder)));
				}
				if (!c.isEmpty()) label += "  ⚠ conflicts with " + String.join(", ", c);
			}
			out.add(RegistrySearchList.Entry.of(id, label));
		}
		return out;
	}

	// ---------------------------------------------------------------- layout

	@Override
	protected void init() {
		this.clearWidgets();
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int contentY = panelY + 34;
		int contentH = panelH - 42;
		leftW = Math.max(170, Math.min(260, (int) (panelW * 0.38)));
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;
		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), () -> {
			if (onSave != null) onSave.accept(buildResult());
			onClose();
		}, COL_GREEN).withTooltipText("Write the enchantments back to the item"));

		buildLeftPane();
		buildRightPane();
	}

	private void buildLeftPane() {
		int x = leftX + 8;
		int w = leftW - 16;
		this.addRenderableWidget(new TextLabel(x, leftY + 6, w, 12, Component.literal("Enchantments (" + rows.size() + ")"), FormBuilder.COL_HEADING));
		listX = x;
		listY = leftY + 22;
		listW = w;
		listH = Math.max(ROW_H * 2, leftY + leftH - listY - 30);

		int by = listY + listH + 6;
		int clearW = 64;
		StyledButton add = FormBuilder.actionDropdown(this.font, x, by, w - clearW - 4, "enchantment to add", pickerEntries(null),
			"+ Add enchantment", false, pick -> {
				int existing = indexOf(pick.id());
				if (existing >= 0) {
					selected = existing;
					return;
				}
				Holder<Enchantment> h = holder(pick.id());
				if (h == null) return;
				rows.add(new Row(h, Math.max(1, h.value().getMaxLevel())));
				selected = rows.size() - 1;
				listScroll = Double.MAX_VALUE;
			});
		add.withTooltipText("Pick an enchantment to add. It is added at its vanilla max level; change the level on the right.\n"
			+ "Picking one that is already on the item selects it.");
		add.active = registries != null;
		this.addRenderableWidget(add);
		StyledButton clear = new StyledButton(x + w - clearW, by, clearW, 18, Component.literal("Clear all"), () -> {
			rows.clear();
			selected = -1;
			this.init();
		}, COL_RED).withTooltipText("Remove every enchantment from the list (Cancel still discards this)");
		clear.active = !rows.isEmpty();
		this.addRenderableWidget(clear);
	}

	private int rightScroll = 0;
	private int rightScrollFor = -1;
	private ScrollPane rightPane;
	private java.util.function.Consumer<net.minecraft.client.gui.components.AbstractWidget> rightAdd = this::addRenderableWidget;

	private void buildRightPane() {
		if (rightScrollFor != selected) {
			rightScroll = 0;
			rightScrollFor = selected;
		}
		rightPane = new ScrollPane(rightX, rightY, rightW, rightH);
		rightAdd = rightPane.adder(this::addRenderableWidget);
		int bottom = buildRightPaneContent();
		int clamped = rightPane.finish(bottom, rightScroll, v -> { rightScroll = v; this.init(); });
		if (clamped != rightScroll) {
			rightScroll = clamped;
			this.init();
		}
	}

	/** @return the y where the content ended */
	private int buildRightPaneContent() {
		int x = rightX + 8;
		int w = rightW - 16;
		FormBuilder form = new FormBuilder(this.font, rightAdd, x, rightY + 8 - rightScroll, w, Math.min(100, w * 2 / 5));
		if (registries == null) {
			form.heading("Enchantments unavailable");
			form.note("No registry access (not in a world). Enchantments are data-driven and can only be listed while connected to a world.");
			return form.y();
		}
		if (!hasSelection()) return form.y();
		Row row = rows.get(selected);
		Holder<Enchantment> h = row.holder;
		Enchantment ench = h.value();
		int max = ench.getMaxLevel();

		form.heading(name(h) + "   (" + Choices.id(h) + ")");

		form.dropdown("Enchantment", "Which enchantment this entry is. Switching keeps the level.", pickerEntries(Choices.id(h)),
			Choices.id(h), name(h), false, pick -> {
				if (!hasSelection()) return;
				int existing = indexOf(pick.id());
				if (existing >= 0 && existing != selected) {
					selected = existing; // already on the item: just jump to it
					return;
				}
				Holder<Enchantment> nh = holder(pick.id());
				if (nh != null) rows.get(selected).holder = nh;
			});

		form.number("Level", "Enchantment level, 1 – 255. Vanilla max for " + name(h) + " is " + max + " (" + roman(max) + ").",
			row.level, 1, MAX_LEVEL, 1, true, v -> {
				if (hasSelection()) rows.get(selected).level = (int) v;
			});

		// Presets: I..V, max, 10, 255
		int[] presets = {1, 2, 3, 4, 5, max, 10, MAX_LEVEL};
		String[] labels = {"I", "II", "III", "IV", "V", "Max " + roman(max), "10", "255"};
		int gap = 3;
		int py = form.y();
		int px = x;
		for (int i = 0; i < presets.length; i++) {
			int lvl = presets[i];
			int bw = Math.max(22, this.font.width(labels[i]) + 10);
			if (px + bw > x + w) {
				px = x;
				py += 21;
			}
			String tip = i == 5 ? "Set to the vanilla max level (" + max + ")"
				: lvl > max ? "Set level to " + lvl + " (above vanilla max " + max + ")" : "Set level to " + lvl;
			rightAdd.accept(new StyledButton(px, py, bw, 18, Component.literal(labels[i]), () -> {
				if (hasSelection()) rows.get(selected).level = lvl;
				this.init();
			}, lvl > max ? COL_PURPLE : 0).setHighlighted(row.level == lvl).withTooltipText(tip));
			px += bw + gap;
		}
		form.gap(py - form.y() + 24);

		form.dynamicNote(() -> {
			if (!hasSelection()) return null;
			int lvl = rows.get(selected).level;
			int m = rows.get(selected).holder.value().getMaxLevel();
			return lvl > m
				? Component.literal("⚠ Level " + lvl + " is above the vanilla max of " + m + " — it works, but survival can't produce it.").withStyle(ChatFormatting.GOLD)
				: Component.literal("Vanilla max level: " + m + " (" + roman(m) + ")").withStyle(ChatFormatting.GRAY);
		});
		form.note("Applies to: " + supportedItems(h) + " · min level " + ench.getMinLevel());
		List<String> excl = exclusiveNames(h);
		form.note("Incompatible with: " + (excl.isEmpty() ? "nothing" : String.join(", ", excl)));
		List<String> conflicts = conflictsOnItem(h);
		if (!conflicts.isEmpty()) {
			rightAdd.accept(new TextLabel(x, form.y(), w, 10,
				Component.literal("⚠ Conflicts with " + String.join(", ", conflicts) + " on this item (allowed via commands, impossible in survival)"),
				COL_WARN));
			return form.y() + 12;
		}
		return form.y();
	}

	// ---------------------------------------------------------------- rendering & input

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER);
		graphics.text(this.font, "Enchantment Studio", panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE);
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE);

		renderList(graphics, mouseX, mouseY);
		if (registries != null && !hasSelection()) {
			graphics.text(this.font, rows.isEmpty() ? "No enchantments yet." : "Select an enchantment on the left.", rightX + 10, rightY + 10, COL_MUTED);
			graphics.text(this.font, "Use \"+ Add enchantment\" to add one.", rightX + 10, rightY + 24, COL_MUTED);
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}
	}

	private void renderList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.fill(listX, listY, listX + listW, listY + listH, 0x66000000);
		graphics.outline(listX, listY, listW, listH, COL_BORDER);
		if (rows.isEmpty()) {
			graphics.text(this.font, "No enchantments on this item.", listX + 6, listY + 6, COL_MUTED);
			return;
		}
		int maxScroll = Math.max(0, rows.size() * ROW_H - (listH - 2));
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		graphics.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
		boolean inList = mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH;
		for (int i = 0; i < rows.size(); i++) {
			int ry = listY + 1 + i * ROW_H - (int) listScroll;
			if (ry + ROW_H < listY || ry > listY + listH) continue;
			boolean hov = inList && mouseY >= ry && mouseY < ry + ROW_H;
			int bg = i == selected ? 0x772563EB : hov ? 0x44334155 : 0;
			if (bg != 0) graphics.fill(listX + 1, ry, listX + listW - 1, ry + ROW_H, bg);
			Row r = rows.get(i);
			boolean warn = r.level > r.holder.value().getMaxLevel() || !conflictsOnItem(r.holder).isEmpty();
			String lvl = roman(r.level);
			int lvlW = this.font.width(lvl);
			int bx = listX + listW - X_W - 4;
			int lvlX = bx - 6 - lvlW;
			int nameX = listX + 5;
			if (warn) {
				graphics.text(this.font, "⚠", nameX, ry + 6, COL_WARN);
				nameX += 10;
			}
			graphics.text(this.font, this.font.plainSubstrByWidth(name(r.holder), lvlX - nameX - 4), nameX, ry + 6, COL_TEXT);
			graphics.text(this.font, lvl, lvlX, ry + 6, r.level > r.holder.value().getMaxLevel() ? COL_PURPLE : 0xFFC4B5FD);
			int byy = ry + (ROW_H - X_W) / 2;
			boolean xHov = hov && mouseX >= bx && mouseX < bx + X_W && mouseY >= byy && mouseY < byy + X_W;
			graphics.fill(bx, byy, bx + X_W, byy + X_W, xHov ? 0xCCEF4444 : 0x66EF4444);
			graphics.centeredText(this.font, "×", bx + X_W / 2, byy + 3, COL_TEXT);
		}
		graphics.disableScissor();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			double mx = event.x();
			double my = event.y();
			if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
				int idx = (int) ((my - listY - 1 + listScroll) / ROW_H);
				if (idx >= 0 && idx < rows.size()) {
					int ry = listY + 1 + idx * ROW_H - (int) listScroll;
					int bx = listX + listW - X_W - 4;
					int byy = ry + (ROW_H - X_W) / 2;
					if (mx >= bx && mx < bx + X_W && my >= byy && my < byy + X_W) {
						rows.remove(idx);
						if (selected >= rows.size() || selected > idx) selected--;
						if (selected < 0 && !rows.isEmpty()) selected = 0;
					} else {
						selected = idx;
					}
					this.init();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			int maxScroll = Math.max(0, rows.size() * ROW_H - (listH - 2));
			listScroll = Math.max(0, Math.min(maxScroll, listScroll - scrollY * ROW_H));
			return true;
		}
		if (rightPane != null && rightPane.contains(mouseX, mouseY) && rightPane.maxScroll() > 0) {
			int next = rightPane.scrollBy(rightScroll, scrollY);
			if (next != rightScroll) {
				rightScroll = next;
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

	private static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg) {
		g.fill(x, y, x + w, y + h, bg);
		g.outline(x, y, w, h, COL_BORDER);
	}
}
