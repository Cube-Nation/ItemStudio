package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Whole lore as one text: lines joined with line breaks for Text Studio, and split back into lore lines on Apply.
 * Splitting keeps the component tree (a line starting inside a styled part gets that part's style), so translations,
 * keybinds and sprites stay what they are.
 */
public final class LoreText {
	private LoreText() {
	}

	/** One component with a line break between the lines. */
	public static Component join(List<Component> lines) {
		MutableComponent out = Component.empty();
		for (int i = 0; i < lines.size(); i++) {
			if (i > 0) out.append("\n");
			out.append(lines.get(i));
		}
		return out;
	}

	/** Splits at line breaks in literal text. An empty text gives no lines. */
	public static List<Component> split(Component text) {
		List<MutableComponent> parts = splitNode(text);
		List<Component> out = new ArrayList<>(parts);
		if (out.size() == 1 && out.getFirst().getString().isEmpty()) return List.of();
		return out;
	}

	private static List<MutableComponent> splitNode(Component c) {
		List<MutableComponent> out = new ArrayList<>();
		if (c.getContents() instanceof PlainTextContents p && p.text().indexOf('\n') >= 0) {
			for (String part : p.text().split("\n", -1)) {
				out.add(Component.literal(part).setStyle(c.getStyle()));
			}
		} else {
			out.add(MutableComponent.create(c.getContents()).setStyle(c.getStyle()));
		}
		for (Component child : c.getSiblings()) {
			List<MutableComponent> childLines = splitNode(child);
			out.getLast().append(childLines.getFirst());
			for (int k = 1; k < childLines.size(); k++) {
				// the new line continues inside this node: keep its style for what follows
				out.add(Component.empty().setStyle(c.getStyle()).append(childLines.get(k)));
			}
		}
		return out;
	}

	/**
	 * Opens Text Studio on all lore lines at once (Enter makes a new line) with the real tooltip as preview.
	 * {@code onApply} gets the new lines (empty = no lore), cut to the vanilla maximum.
	 */
	public static void openStudio(Screen parent, ItemStack previewBase, List<Component> lines, Consumer<List<Component>> onApply) {
		String mm = lines.isEmpty() ? "" : RichTextDocument.itemComponentToMiniMessage(join(lines));
		TextStudioScreen studio = new TextStudioScreen(parent, mm, TextCapabilities.LORE, text -> {
			List<Component> l = split(text);
			onApply.accept(l.size() > ItemLore.MAX_LINES ? List.copyOf(l.subList(0, ItemLore.MAX_LINES)) : l);
		});
		if (previewBase != null && !previewBase.isEmpty()) {
			studio.withPreview(TextPreview.lore(previewBase));
		}
		Minecraft.getInstance().gui.setScreen(studio);
	}
}
