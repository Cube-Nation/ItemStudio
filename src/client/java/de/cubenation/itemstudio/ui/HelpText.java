package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Short help tooltips with drawn keys and mice instead of a wall of text. The text is written in a tiny format, one
 * line each:
 * <ul>
 *   <li>{@code ## Heading}: a section title (with a gap above, except at the start)</li>
 *   <li>{@code Ctrl + Middle-click: what it does}: the keys to press together, or {@code Q / Delete} for either one.
 *       Click, Right-click, Middle-click, Wheel (up, down), Drag and Drop are drawn as pictures, everything else as a key</li>
 *   <li>{@code *Label: what it is}: a highlighted word instead of a key</li>
 *   <li>{@code > Text}: a grey line that may contain a colon, with a gap before the keys below it</li>
 *   <li>{@code * Text}: the same, highlighted</li>
 *   <li>anything else: a plain grey line</li>
 * </ul>
 * The descriptions are lined up in a column of their own. A plain click is only worth a line if the element also reacts
 * to something else; a button that only does one thing just says what it does.
 */
public final class HelpText {
	private static final int HEADING = 0xFF7DD3FC, LABEL = 0xFFFDE68A, TEXT = 0xFFCBD5E1, PLAIN = 0xFF94A3B8;
	private static final int CAP = 0xFFCBD5E1, CAP_EDGE = 0xFF64748B, INK = 0xFF1E293B, BLUE = 0xFF4F9DF0;

	/** Height of a key without its lower edge, distance between keys and between the keys and the description. */
	private static final int CAP_H = 11, KEY_GAP = 3, TEXT_GAP = 8;
	private static final int MOUSE_W = 9;

	private HelpText() {
	}

	/** The tooltip lines, wrapped at {@code width}. */
	public static List<ClientTooltipComponent> parts(Font font, String text, int width) {
		String[] all = text.split("\n");
		int column = 0;
		for (String line : all) {
			if (keyEnd(line) > 0) column = Math.max(column, keysWidth(font, line.substring(0, keyEnd(line))));
		}
		List<ClientTooltipComponent> out = new ArrayList<>();
		boolean prose = false;
		for (String line : all) {
			int end = keyEnd(line);
			boolean afterProse = prose;
			prose = isProse(line);
			if (line.startsWith("## ")) {
				out.add(new Row(null, 0, List.of(Component.literal(line.substring(3)).withStyle(Style.EMPTY.withBold(true)).getVisualOrderText()), HEADING, out.isEmpty() ? 0 : 4));
			} else if (prose) {
				out.add(new Row(null, 0, font.split(Component.literal(line.substring(2)), width), line.startsWith("*") ? LABEL : TEXT, 0));
			} else if (end > 0) {
				var lines = font.split(Component.literal(line.substring(end + 2)), Math.max(80, width - column - TEXT_GAP));
				out.add(new Row(line.substring(0, end), column + TEXT_GAP, lines, TEXT, afterProse ? 4 : 0));
			} else {
				out.add(new Row(null, 0, font.split(Component.literal(line), width), PLAIN, 0));
			}
		}
		return out;
	}

	/** Shows a tooltip of some lines (may be empty) and help in this format below them, like a widget's tooltip. */
	public static void show(GuiGraphicsExtractor g, Font font, List<Component> lines, String help, int mx, int my) {
		show(g, font, lines, help, 240, mx, my);
	}

	/** @param width the help is wrapped at */
	public static void show(GuiGraphicsExtractor g, Font font, List<Component> lines, String help, int width, int mx, int my) {
		List<ClientTooltipComponent> all = new ArrayList<>();
		int max = Math.max(100, g.guiWidth() - 24);
		for (Component line : lines) {
			if (line.getString().isEmpty()) all.add(ClientTooltipComponent.create(line.getVisualOrderText()));
			else for (FormattedCharSequence part : font.split(line, max)) all.add(ClientTooltipComponent.create(part));
		}
		all.addAll(parts(font, help, width));
		((de.cubenation.itemstudio.mixin.GuiGraphicsExtractorAccessor) g).itemstudio$setTooltip(font, all, mx, my,
			net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner.INSTANCE, null, false);
	}

	/** Minecraft's English texts, whatever language the game is set to. */
	private static java.util.Map<String, String> english;

	/** Name of the bound key in English like the rest of the mod; letters and signs as they are on this keyboard. */
	public static String key(net.minecraft.client.KeyMapping mapping) {
		var key = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.getBoundKeyOf(mapping);
		String shown = key.getDisplayName().getString();
		if (shown.length() == 1) return shown;
		return english().getOrDefault(key.getName(), shown);
	}

	/**
	 * Puts the player's keys into a text: {attack} and {use} become "left-click" and "right-click", or for example
	 * "the G key" if the player has set another one.
	 */
	public static String withKeys(String text) {
		if (!text.contains("{attack}") && !text.contains("{use}")) return text;
		var options = net.minecraft.client.Minecraft.getInstance().options;
		return text.replace("{attack}", press(options.keyAttack)).replace("{use}", press(options.keyUse));
	}

	private static String press(net.minecraft.client.KeyMapping mapping) {
		if (mapping.isUnbound()) return "no key set";
		String id = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.getBoundKeyOf(mapping).getName();
		return switch (id) {
			case "key.mouse.left" -> "left-click";
			case "key.mouse.right" -> "right-click";
			case "key.mouse.middle" -> "middle-click";
			default -> id.startsWith("key.mouse.") ? key(mapping) : "the " + key(mapping) + " key";
		};
	}

	/** A message of the game in English, whatever language the game is set to. */
	public static String english(com.mojang.brigadier.Message message) {
		if (message instanceof Component c && c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t) {
			String format = english().get(t.getKey());
			Object[] args = java.util.Arrays.stream(t.getArgs()).map(a -> a instanceof Component part ? english(part) : a).toArray();
			try {
				if (format != null) return String.format(java.util.Locale.ROOT, format, args);
			} catch (java.util.IllegalFormatException e) {
				// as shown by the game then
			}
		}
		return message.getString();
	}

	private static java.util.Map<String, String> english() {
		if (english == null) {
			java.util.Map<String, String> all = new java.util.HashMap<>();
			try (var in = net.minecraft.locale.Language.class.getResourceAsStream("/assets/minecraft/lang/en_us.json")) {
				if (in != null) net.minecraft.locale.Language.loadFromJson(in, all::put);
			} catch (java.io.IOException | RuntimeException e) {
				// the game's own name then
			}
			english = all;
		}
		return english;
	}

	private static boolean isProse(String line) {
		return line.startsWith("> ") || line.startsWith("* ");
	}

	/** End of the keys of a line, or -1. */
	private static int keyEnd(String line) {
		if (line.startsWith("## ") || isProse(line)) return -1;
		int colon = line.indexOf(": ");
		return colon <= 28 ? colon : -1;
	}

	/** The keys with "+" (none drawn) or "/" (drawn) between them. */
	private static String[] split(String keys) {
		return keys.replace(" / ", " + / + ").split(" \\+ ");
	}

	public static int keysWidth(Font font, String keys) {
		int w = -KEY_GAP;
		for (String key : split(keys)) w += keyWidth(font, key) + KEY_GAP;
		return w;
	}

	/** Draws keys written as in a help line, for example at the right edge of a menu entry. 12 pixels high. */
	public static void drawKeys(GuiGraphicsExtractor g, Font font, String keys, int x, int y) {
		for (String key : split(keys)) {
			key(g, font, key, x, y);
			x += keyWidth(font, key) + KEY_GAP;
		}
	}

	private static int keyWidth(Font font, String key) {
		if (key.startsWith("*")) return font.width(key.substring(1));
		return switch (key) {
			case "Click", "Right-click", "Middle-click" -> MOUSE_W;
			case "Wheel", "Wheel up", "Wheel down" -> MOUSE_W + 7;
			case "Drag" -> MOUSE_W + 10;
			case "Drop" -> 11;
			case "/" -> font.width("/");
			default -> font.width(key) + 7;
		};
	}

	private static void key(GuiGraphicsExtractor g, Font font, String key, int x, int y) {
		if (key.startsWith("*")) {
			g.text(font, key.substring(1), x, y + 2, LABEL, true);
			return;
		}
		switch (key) {
			case "Click" -> mouse(g, x, y, 1, 4);
			case "Right-click" -> mouse(g, x, y, 5, 8);
			case "Middle-click" -> mouse(g, x, y, 3, 6);
			case "Wheel", "Wheel up", "Wheel down" -> {
				mouse(g, x, y, 3, 6);
				for (int i = 0; i < 3; i++) {
					if (!key.endsWith("down")) g.fill(x + MOUSE_W + 4 - i, y + 2 + i, x + MOUSE_W + 5 + i, y + 3 + i, BLUE);
					if (!key.endsWith("up")) g.fill(x + MOUSE_W + 4 - i, y + 9 - i, x + MOUSE_W + 5 + i, y + 10 - i, BLUE);
				}
			}
			case "Drag" -> {
				mouse(g, x, y, 1, 4);
				for (int i = 0; i < 3; i++) {
					g.fill(x + MOUSE_W + 2 + i, y + 6 - i, x + MOUSE_W + 3 + i, y + 7 + i, BLUE);
					g.fill(x + MOUSE_W + 9 - i, y + 6 - i, x + MOUSE_W + 10 - i, y + 7 + i, BLUE);
				}
			}
			case "Drop" -> {
				// an arrow down into a slot
				g.fill(x, y + 6, x + 1, y + 12, CAP);
				g.fill(x + 10, y + 6, x + 11, y + 12, CAP);
				g.fill(x, y + 11, x + 11, y + 12, CAP);
				g.fill(x + 4, y, x + 7, y + 5, BLUE);
				for (int i = 0; i < 4; i++) g.fill(x + 2 + i, y + 5 + i, x + 9 - i, y + 6 + i, BLUE);
			}
			case "/" -> g.text(font, "/", x, y + 2, PLAIN, true);
			default -> {
				int w = keyWidth(font, key);
				g.fill(x + 1, y, x + w - 1, y + CAP_H + 1, CAP_EDGE);
				g.fill(x, y + 1, x + w, y + CAP_H, CAP_EDGE);
				g.fill(x + 1, y, x + w - 1, y + CAP_H - 1, CAP);
				g.fill(x, y + 1, x + w, y + CAP_H - 2, CAP);
				g.text(font, key, x + 4, y + 2, INK, false);
			}
		}
	}

	/** A mouse whose button between these two columns is highlighted. */
	private static void mouse(GuiGraphicsExtractor g, int x, int y, int from, int to) {
		g.fill(x + 1, y, x + MOUSE_W - 1, y + CAP_H + 1, CAP);
		g.fill(x, y + 1, x + MOUSE_W, y + CAP_H, CAP);
		g.fill(x + 1, y + 1, x + MOUSE_W - 1, y + CAP_H, INK);
		g.fill(x + 1, y + 6, x + MOUSE_W - 1, y + 7, CAP);
		g.fill(x + 4, y + 1, x + 5, y + 6, CAP);
		g.fill(x + from, y + 1, x + to, y + 6, BLUE);
	}

	/** One entry: keys (or null) and the lines of text beside them. */
	private record Row(String keys, int textX, List<FormattedCharSequence> lines, int color, int gap) implements ClientTooltipComponent {
		@Override
		public int getHeight(Font font) {
			return gap + (keys == null ? lines.size() * 10 : Math.max(CAP_H + 3, lines.size() * 10 + 3));
		}

		@Override
		public int getWidth(Font font) {
			int w = 0;
			for (FormattedCharSequence line : lines) w = Math.max(w, font.width(line));
			return textX + w;
		}

		@Override
		public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor g) {
			int top = y + gap;
			if (keys != null) {
				int kx = x;
				for (String key : split(keys)) {
					key(g, font, key, kx, top);
					kx += keyWidth(font, key) + KEY_GAP;
				}
			}
			for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), x + textX, top + (keys == null ? 0 : 2) + i * 10, color, true);
		}
	}
}
