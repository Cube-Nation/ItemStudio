package com.cneditclient.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * How Text Studio previews the result "at its destination" (Preview tab in the export footer).
 * The caller knows the destination, so it passes a preview: e.g. the real item tooltip with the edited name.
 *
 * @param frame how the lines are drawn (chat background, item tooltip box, book page)
 * @param lines builds the preview lines from the edited text (as it would be applied)
 * @param markLine index of the line that is being edited (highlighted), or -1
 */
public record TextPreview(Frame frame, Function<Component, List<Component>> lines, int markLine) {
	public enum Frame {
		CHAT,
		TOOLTIP,
		BOOK
	}

	/** Book page width in pixels (vanilla wraps pages at 114 px). */
	public static final int BOOK_PAGE_WIDTH = 114;

	public static TextPreview chat() {
		return new TextPreview(Frame.CHAT, List::of, -1);
	}

	public static TextPreview bookPage() {
		return new TextPreview(Frame.BOOK, List::of, -1);
	}

	/** Real tooltip of {@code base} with the edited text as custom name. */
	public static TextPreview itemName(ItemStack base) {
		return itemComponent(base, DataComponents.CUSTOM_NAME);
	}

	/** Real tooltip of {@code base} with the edited text stored in a text component (custom_name, item_name). */
	public static TextPreview itemComponent(ItemStack base, net.minecraft.core.component.DataComponentType<Component> type) {
		if (base == null || base.isEmpty()) return chat();
		ItemStack copy = base.copy();
		return new TextPreview(Frame.TOOLTIP, text -> {
			copy.set(type, text);
			return tooltip(copy);
		}, 0);
	}

	/**
	 * Real tooltip of {@code base} with lore line {@code lineIdx} replaced (or appended when it is the next index).
	 * Lore is rendered with the vanilla lore style (dark purple, italic) underneath the edited style.
	 */
	public static TextPreview loreLine(ItemStack base, List<Component> lore, int lineIdx, boolean insert) {
		ItemStack copy = base.copy();
		List<Component> snapshot = List.copyOf(lore);
		return new TextPreview(Frame.TOOLTIP, line -> {
			List<Component> l = new ArrayList<>(snapshot);
			if (insert) {
				l.add(Math.max(0, Math.min(lineIdx, l.size())), line);
			} else if (lineIdx >= 0 && lineIdx < l.size()) {
				l.set(lineIdx, line);
			} else {
				l.add(line);
			}
			copy.set(DataComponents.LORE, new ItemLore(l));
			List<Component> out = tooltip(copy);
			return out;
		}, -1);
	}

	/** Generic tooltip line (e.g. attribute modifier display): shown inside a tooltip frame under the item name. */
	public static TextPreview tooltipLine(ItemStack base) {
		return new TextPreview(Frame.TOOLTIP, line -> {
			List<Component> out = new ArrayList<>();
			out.add(base.getHoverName());
			out.add(line);
			return out;
		}, 1);
	}

	static List<Component> tooltip(ItemStack stack) {
		Minecraft mc = Minecraft.getInstance();
		try {
			Item.TooltipContext ctx = mc.level != null ? Item.TooltipContext.of(mc.level) : Item.TooltipContext.EMPTY;
			return stack.getTooltipLines(ctx, mc.player, TooltipFlag.NORMAL);
		} catch (Exception e) {
			List<Component> out = new ArrayList<>();
			out.add(stack.getHoverName());
			return out;
		}
	}

	/** Lore style used by vanilla for lore lines (so a lore preview without explicit color looks right). */
	public static final Style LORE_STYLE = Style.EMPTY.withColor(net.minecraft.ChatFormatting.DARK_PURPLE).withItalic(true);
}
