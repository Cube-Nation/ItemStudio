package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Full-screen studio for {@code enchantments} / {@code stored_enchantments}.
 * <p>
 * Left: enchantments on the item (click a row to select it, × to remove it), a picker for several enchantments.
 * Right: editor for the selected enchantment: type (dropdown), level 1–255 (typed, with I–V / max / 10 / 255 presets),
 * plus hints for the vanilla max level, supported items and incompatibilities.
 */
public class EnchantmentStudioScreen extends StudioScreen {
	private static final int COL_PURPLE = 0xFFA855F7;
	private static final int ROW_H = 20;
	private static final int MAX_LEVEL = 255;

	private static final class Row {
		Holder<Enchantment> holder;
		int level;

		Row(Holder<Enchantment> holder, int level) {
			this.holder = holder;
			this.level = level;
		}
	}

	private final HolderLookup.Provider registries;
	private final Consumer<ItemEnchantments> onSave;
	private final List<Row> rows = new ArrayList<>();

	private int selected;

	private final Column details = new Column();
	private final RowList list = addList(new EnchantmentList());

	public EnchantmentStudioScreen(Screen parent, HolderLookup.Provider registries, ItemEnchantments initial, Consumer<ItemEnchantments> onSave) {
		super(parent, Component.literal("Enchantment Studio"));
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
	protected ItemEnchantments result() {
		return buildResult();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		layoutPanel();
		splitColumns(share(0.38, 170, 260));
		addSaveAndCancel("Write the enchantments back to the item", () -> {
			if (onSave != null) onSave.accept(result());
			close();
		});

		buildLeftPane();
		details.build(rightX, rightY, rightW, rightH, selected, this::buildDetails);
	}

	private void buildLeftPane() {
		int x = leftX + 8;
		int w = leftW - 16;
		this.addRenderableWidget(new TextLabel(x, leftY + 6, w, 12, Component.literal("Enchantments (" + rows.size() + ")"), COL_HEADING));
		int listY = leftY + 22;
		int listH = Math.max(ROW_H * 2, leftY + leftH - listY - 30);
		list.place(x, listY, w, listH);

		int by = listY + listH + 6;
		int clearW = 64;
		StyledButton add = FormBuilder.severalDropdown(this.font, x, by, w - clearW - 4, "Choose enchantments", pickerEntries(null), "Choose enchantments…",
			rows.stream().map(row -> Choices.id(row.holder)).toList(), null, ids -> {
				List<Row> next = Several.merge(rows, row -> Choices.id(row.holder), ids, id -> {
					Holder<Enchantment> h = holder(id);
					return h == null ? null : new Row(h, Math.max(1, h.value().getMaxLevel()));
				});
				boolean added = !next.isEmpty() && !rows.contains(next.getLast());
				rows.clear();
				rows.addAll(next);
				selected = added ? rows.size() - 1 : Math.min(selected, rows.size() - 1);
				if (added) list.scrollToEnd();
			});
		add.withTooltipText("Choose the enchantments of the item. New ones get their vanilla max level; change it on the right.");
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

	/** @return the y where the content ended */
	private int buildDetails(Consumer<AbstractWidget> add, int scroll) {
		int x = rightX + 8;
		int w = rightW - 16;
		FormBuilder form = new FormBuilder(this.font, add, x, rightY + 8 - scroll, w, Math.min(100, w * 2 / 5));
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

		Runnable[] showPreset = new Runnable[1];
		form.number("Level", "Enchantment level, 1 – 255. Vanilla max for " + name(h) + " is " + max + " (" + roman(max) + ").",
			row.level, 1, MAX_LEVEL, 1, true, v -> {
				if (hasSelection()) rows.get(selected).level = (int) v;
				showPreset[0].run();
			});

		// up to V even if vanilla stops earlier, then two common ones above
		java.util.TreeSet<Integer> levels = new java.util.TreeSet<>(List.of(1, 2, 3, 4, 5, max, 10, MAX_LEVEL));
		List<RegistrySearchList.Entry> presets = new ArrayList<>();
		for (int lvl : levels) {
			String label = roman(lvl).equals(Integer.toString(lvl)) ? "Level " + lvl : "Level " + lvl + " (" + roman(lvl) + ")";
			presets.add(new RegistrySearchList.Entry(Integer.toString(lvl), label, ItemStack.EMPTY, 0, label.toLowerCase(Locale.ROOT),
				lvl == max ? "vanilla max" : lvl > max ? "above vanilla max" : ""));
		}
		showPreset[0] = form.presets("Level preset", "Common levels. Sets the level above.", presets,
			() -> hasSelection() ? Integer.toString(rows.get(selected).level) : "", e -> {
				if (hasSelection()) rows.get(selected).level = Integer.parseInt(e.id());
			});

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
			add.accept(new TextLabel(x, form.y(), w, 10,
				Component.literal("⚠ Conflicts with " + String.join(", ", conflicts) + " on this item (allowed via commands, impossible in survival)"),
				COL_WARN));
			return form.y() + 12;
		}
		return form.y();
	}

	// ---------------------------------------------------------------- rendering & input

	@Override
	protected void renderBehind(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (rows.isEmpty()) {
			// not RowList.emptyText(): that would cut the last letter in the narrowest layout
			graphics.text(this.font, "No enchantments on this item.", list.x() + 6, list.y() + 6, COL_MUTED);
		}
		if (registries != null && !hasSelection()) {
			graphics.text(this.font, rows.isEmpty() ? "No enchantments yet." : "Select an enchantment on the left.", rightX + 10, rightY + 10, COL_MUTED);
			graphics.text(this.font, "Use \"Choose enchantments…\" to add some.", rightX + 10, rightY + 24, COL_MUTED);
		}
	}

	private final class EnchantmentList extends RowList {
		EnchantmentList() {
			super(ROW_H);
		}

		@Override
		protected int size() {
			return rows.size();
		}

		@Override
		protected int selected() {
			return selected;
		}

		@Override
		protected void select(int index) {
			selected = index;
		}

		@Override
		protected boolean removable() {
			return true;
		}

		@Override
		protected void remove(int index) {
			rows.remove(index);
			selected = selectionAfterRemove(selected, index, rows.size());
		}

		@Override
		protected void drawRow(GuiGraphicsExtractor g, Font font, int index, int x, int y, int w, boolean hovered) {
			Row r = rows.get(index);
			boolean aboveMax = r.level > r.holder.value().getMaxLevel();
			String lvl = roman(r.level);
			int lvlX = x + w - 6 - font.width(lvl);
			int nameX = x + 5;
			if (aboveMax || !conflictsOnItem(r.holder).isEmpty()) {
				g.text(font, "⚠", nameX, y + 6, COL_WARN);
				nameX += 10;
			}
			g.text(font, font.plainSubstrByWidth(name(r.holder), lvlX - nameX - 4), nameX, y + 6, COL_TEXT);
			g.text(font, lvl, lvlX, y + 6, aboveMax ? COL_PURPLE : 0xFFC4B5FD);
		}
	}
}
