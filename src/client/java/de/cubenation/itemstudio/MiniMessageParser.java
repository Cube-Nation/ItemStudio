package de.cubenation.itemstudio;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import de.cubenation.itemstudio.ui.RichTextDocument;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import net.minecraft.resources.Identifier;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lightweight, zero-dependency client-side MiniMessage compiler that converts MiniMessage tags
 * (colors, hex, gradients, rainbow, pride flags like pride:trans, styles, shadow_color, font,
 * keybind, hover, click) directly into native Vanilla Minecraft Components.
 */
public final class MiniMessageParser {
	private static final Map<String, int[]> PRIDE_FLAGS = Map.ofEntries(
		Map.entry("pride", new int[]{0xE40303, 0xFF8C00, 0xFFED00, 0x008026, 0x24408E, 0x732982}),
		Map.entry("rainbow", new int[]{0xE40303, 0xFF8C00, 0xFFED00, 0x008026, 0x24408E, 0x732982}),
		Map.entry("trans", new int[]{0x5BCEFA, 0xF5A9B8, 0xFFFFFF, 0xF5A9B8, 0x5BCEFA}),
		Map.entry("bi", new int[]{0xD60270, 0x9B4F96, 0x0038A8}),
		Map.entry("pan", new int[]{0xFF218C, 0xFFD800, 0x21B1FF}),
		Map.entry("lesbian", new int[]{0xD52D00, 0xEF7627, 0xFF9A56, 0xFFFFFF, 0xD162A4, 0xB55690, 0xA30262}),
		Map.entry("nonbinary", new int[]{0xFCF434, 0xFFFFFF, 0x9C59D1, 0x2C2C2C}),
		Map.entry("nb", new int[]{0xFCF434, 0xFFFFFF, 0x9C59D1, 0x2C2C2C}),
		Map.entry("ace", new int[]{0x000000, 0xA3A3A3, 0xFFFFFF, 0x800080}),
		Map.entry("gay", new int[]{0x078D70, 0x26CEAA, 0x98E8C1, 0xFFFFFF, 0x7BADE2, 0x5049CC, 0x3D1A78})
	);

	private record ActiveEffect(String tagName, int[] gradientColors, boolean rainbow) {
	}

	private MiniMessageParser() {
	}

	public static MutableComponent parse(String input) {
		if (input == null || input.isEmpty()) {
			return Component.empty();
		}

		MutableComponent root = Component.empty();
		Deque<Style> styleStack = new ArrayDeque<>();
		styleStack.push(Style.EMPTY);
		Deque<ActiveEffect> effectStack = new ArrayDeque<>();

		StringBuilder textBuf = new StringBuilder();
		int i = 0;
		int len = input.length();

		while (i < len) {
			char c = input.charAt(i);
			if (c == '\\' && i + 1 < len && (input.charAt(i + 1) == '<' || input.charAt(i + 1) == '\\')) {
				textBuf.append(input.charAt(i + 1));
				i += 2;
				continue;
			}
			if (c == '<') {
				int close = findClosingBracket(input, i + 1);
				if (close != -1) {
					String tag = input.substring(i + 1, close).trim();
					if (!tag.isEmpty()) {
						flushText(root, textBuf, styleStack.peek(), effectStack.peek());
						if (handleTag(tag, root, styleStack, effectStack)) {
							i = close + 1;
							continue;
						}
					}
				}
			}
			textBuf.append(c);
			i++;
		}

		flushText(root, textBuf, styleStack.peek(), effectStack.peek());
		return root;
	}

	private static int findClosingBracket(String s, int start) {
		boolean inSingle = false;
		boolean inDouble = false;
		for (int i = start; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '\'' && !inDouble) {
				inSingle = !inSingle;
			} else if (c == '"' && !inSingle) {
				inDouble = !inDouble;
			} else if (c == '>' && !inSingle && !inDouble) {
				return i;
			}
		}
		return -1;
	}

	private static void flushText(MutableComponent root, StringBuilder buf, Style style, ActiveEffect effect) {
		if (buf.isEmpty()) {
			return;
		}
		String text = buf.toString();
		buf.setLength(0);

		if (effect == null) {
			root.append(Component.literal(text).withStyle(style));
			return;
		}

		int n = text.length();
		for (int idx = 0; idx < n; idx++) {
			float t = n <= 1 ? 0.0f : (float) idx / (float) (n - 1);
			int rgb = effect.rainbow()
				? hsvToRgb(t, 0.85f, 1.0f)
				: sampleGradient(effect.gradientColors(), t);
			Style charStyle = style.withColor(TextColor.fromRgb(rgb));
			root.append(Component.literal(String.valueOf(text.charAt(idx))).withStyle(charStyle));
		}
	}

	private static boolean handleTag(String rawTag, MutableComponent root, Deque<Style> styleStack, Deque<ActiveEffect> effectStack) {
		String lower = rawTag.toLowerCase(Locale.ROOT);

		// Closing tag
		if (lower.startsWith("/")) {
			String name = lower.substring(1);
			if (!effectStack.isEmpty() && (effectStack.peek().tagName().equals(name) || name.equals("gradient") || name.equals("pride") || name.equals("rainbow"))) {
				effectStack.pop();
				return true;
			}
			if (styleStack.size() > 1) {
				styleStack.pop();
			}
			return true;
		}

		if (lower.equals("reset") || lower.equals("r")) {
			styleStack.clear();
			styleStack.push(Style.EMPTY);
			effectStack.clear();
			return true;
		}

		Style current = styleStack.peek();

		// Negated styles (e.g. <!italic> / <!i>)
		if (lower.startsWith("!")) {
			String name = lower.substring(1);
			Style updated = applyDecoration(current, name, false);
			if (updated != null) {
				styleStack.push(updated);
				return true;
			}
		}

		// Positive styles
		Style decorated = applyDecoration(current, lower, true);
		if (decorated != null) {
			styleStack.push(decorated);
			return true;
		}

		// Hex color <#RRGGBB> or <color:#RRGGBB>
		if (lower.startsWith("#") && lower.length() == 7) {
			Integer rgb = parseHexRgb(lower);
			if (rgb != null) {
				styleStack.push(current.withColor(TextColor.fromRgb(rgb)));
				return true;
			}
		}
		if (lower.startsWith("color:") || lower.startsWith("c:")) {
			String val = rawTag.substring(rawTag.indexOf(':') + 1).trim();
			TextColor tc = parseTextColor(val);
			if (tc != null) {
				styleStack.push(current.withColor(tc));
				return true;
			}
		}

		// Named vanilla color
		TextColor namedColor = parseTextColor(lower);
		if (namedColor != null) {
			styleStack.push(current.withColor(namedColor));
			return true;
		}

		// Gradient <gradient:#ff0000:#00ff00:...>
		if (lower.startsWith("gradient:")) {
			String[] parts = rawTag.substring("gradient:".length()).split(":");
			List<Integer> colors = new ArrayList<>();
			for (String p : parts) {
				TextColor tc = parseTextColor(p.trim());
				if (tc != null) {
					colors.add(tc.getValue());
				}
			}
			if (colors.size() >= 2) {
				int[] arr = colors.stream().mapToInt(Integer::intValue).toArray();
				effectStack.push(new ActiveEffect("gradient", arr, false));
				return true;
			}
		}

		// Rainbow <rainbow>
		if (lower.equals("rainbow") || lower.startsWith("rainbow:")) {
			effectStack.push(new ActiveEffect("rainbow", null, true));
			return true;
		}

		// Pride <pride> or <pride:trans>
		if (lower.equals("pride") || lower.startsWith("pride:")) {
			String flag = lower.equals("pride") ? "pride" : lower.substring("pride:".length());
			int[] colors = PRIDE_FLAGS.getOrDefault(flag, PRIDE_FLAGS.get("pride"));
			effectStack.push(new ActiveEffect("pride", colors, false));
			return true;
		}

		// Shadow color <shadow:#RRGGBB> or <shadow:#AARRGGBB>
		if (lower.startsWith("shadow:")) {
			String hex = rawTag.substring("shadow:".length()).trim();
			Integer argb = parseHexArgb(hex);
			if (argb != null) {
				styleStack.push(current.withShadowColor(argb));
				return true;
			}
		}

		// Font <font:minecraft:uniform>
		if (lower.startsWith("font:")) {
			String fontId = rawTag.substring("font:".length()).trim();
			Identifier id = Identifier.tryParse(fontId);
			if (id != null) {
				styleStack.push(current.withFont(new FontDescription.Resource(id)));
				return true;
			}
		}

		// Keybind <key:key.jump>
		if (lower.startsWith("key:")) {
			String keyName = rawTag.substring("key:".length()).trim();
			if (!keyName.isEmpty()) {
				root.append(Component.keybind(keyName).withStyle(current));
				return true;
			}
		}

		// Atlas Sprite <sprite:item/diamond> or <sprite:block/stone> or <sprite:minecraft:gui:icon/checkmark>
		if (lower.startsWith("sprite:")) {
			String spec = rawTag.substring("sprite:".length()).trim();
			if (!spec.isEmpty()) {
				Identifier atlas = AtlasSprite.DEFAULT_ATLAS;
				Identifier sprite;
				int firstColon = spec.indexOf(':');
				int secondColon = firstColon >= 0 ? spec.indexOf(':', firstColon + 1) : -1;
				if (secondColon > 0) {
					Identifier parsedAtlas = Identifier.tryParse(spec.substring(0, secondColon));
					if (parsedAtlas != null) {
						atlas = parsedAtlas;
					}
					sprite = Identifier.tryParse(spec.substring(secondColon + 1));
				} else {
					sprite = Identifier.tryParse(spec);
					if (sprite != null && sprite.getPath().startsWith("item/")) {
						atlas = Identifier.withDefaultNamespace("items");
					}
				}
				if (sprite != null) {
					root.append(Component.object(new AtlasSprite(atlas, sprite)).withStyle(current));
					return true;
				}
			}
		}

		// Insertion <insert:'text'> (shift-click inserts the text into the chat box)
		if (lower.startsWith("insert:")) {
			List<String> args = splitArgs(rawTag.substring("insert:".length()));
			styleStack.push(current.withInsertion(String.join(":", args)));
			return true;
		}

		// Hover <hover:show_text:'...'>, <hover:show_item:'id[...] count'>, <hover:show_entity:type:uuid:'name'>
		if (lower.startsWith("hover:")) {
			List<String> args = splitArgs(rawTag.substring("hover:".length()));
			if (args.size() >= 2) {
				String action = args.get(0).toLowerCase(Locale.ROOT);
				HoverEvent ev = switch (action) {
					case "show_text" -> new HoverEvent.ShowText(parse(String.join(":", args.subList(1, args.size()))));
					case "show_item" -> {
						// unquoted ids are split at ':' -> re-join; a trailing number is the count
						List<String> rest = new ArrayList<>(args.subList(1, args.size()));
						String count = rest.size() > 1 && rest.get(rest.size() - 1).matches("[0-9]+") ? rest.remove(rest.size() - 1) : null;
						String item = String.join(":", rest);
						yield RichTextDocument.buildHoverEvent("item", count != null ? item + " " + count : item);
					}
					case "show_entity" -> {
						List<String> rest = new ArrayList<>(args.subList(1, args.size()));
						if (rest.size() > 1 && !rest.get(0).contains(":") && rest.get(1).length() != 36) {
							rest.set(0, rest.get(0) + ":" + rest.remove(1)); // unquoted minecraft:zombie
						}
						yield RichTextDocument.buildHoverEvent("entity", String.join("|", rest));
					}
					default -> null;
				};
				if (ev != null) {
					styleStack.push(current.withHoverEvent(ev));
					return true;
				}
			}
		}

		// Click <click:run_command:'...'> / suggest_command / open_url / copy_to_clipboard / change_page /
		// show_dialog:'id' / custom:'id':'payload'
		if (lower.startsWith("click:")) {
			List<String> args = splitArgs(rawTag.substring("click:".length()));
			if (args.size() >= 2) {
				String action = args.get(0).toLowerCase(Locale.ROOT);
				String value;
				if ("custom".equals(action)) {
					// <click:custom:'ns:id':'payload'>; an unquoted id arrives split at ':' and is re-joined
					List<String> rest = new ArrayList<>(args.subList(1, args.size()));
					if (rest.size() >= 2 && !rest.get(0).contains(":")) {
						rest.set(0, rest.get(0) + ":" + rest.remove(1));
					}
					value = rest.get(0) + (rest.size() > 1 ? "|" + String.join(":", rest.subList(1, rest.size())) : "");
				} else {
					// unquoted values such as https://example.com contain ':'
					value = String.join(":", args.subList(1, args.size()));
				}
				ClickEvent ev = RichTextDocument.buildClickEvent(action, value);
				if (ev != null) {
					styleStack.push(current.withClickEvent(ev));
					return true;
				}
			}
		}

		// Player head <head:Name> / <head:uuid> / <head:Name:false> (without hat layer)
		if (lower.startsWith("head:")) {
			List<String> args = splitArgs(rawTag.substring("head:".length()));
			if (!args.isEmpty() && !args.get(0).isBlank()) {
				boolean hat = args.size() < 2 || !"false".equalsIgnoreCase(args.get(1));
				root.append(Component.object(new PlayerSprite(RichTextDocument.headProfile(args.get(0)), hat)).withStyle(current));
				return true;
			}
		}

		// Translation <lang:key:'arg1':'arg2'> / <lang_or:key:'fallback':'arg1'> (also tr:/translate:)
		if (lower.startsWith("lang:") || lower.startsWith("tr:") || lower.startsWith("translate:")
			|| lower.startsWith("lang_or:") || lower.startsWith("tr_or:") || lower.startsWith("translate_or:")) {
			boolean withFallback = lower.substring(0, lower.indexOf(':')).endsWith("_or");
			List<String> args = splitArgs(rawTag.substring(rawTag.indexOf(':') + 1));
			if (!args.isEmpty() && !args.get(0).isBlank()) {
				String key = args.get(0);
				int argStart = withFallback ? 2 : 1;
				Object[] parsed = args.size() > argStart
					? args.subList(argStart, args.size()).stream().map(x -> (Object) parse(x)).toArray()
					: new Object[0];
				MutableComponent tr = withFallback && args.size() > 1
					? Component.translatableWithFallback(key, args.get(1), parsed)
					: Component.translatable(key, parsed);
				root.append(tr.withStyle(current));
				return true;
			}
		}

		return false;
	}

	private static Style applyDecoration(Style base, String name, boolean value) {
		return switch (name) {
			case "bold", "b" -> base.withBold(value);
			case "italic", "i", "em" -> base.withItalic(value);
			case "underlined", "u" -> base.withUnderlined(value);
			case "strikethrough", "st" -> base.withStrikethrough(value);
			case "obfuscated", "obf" -> base.withObfuscated(value);
			default -> null;
		};
	}

	private static TextColor parseTextColor(String val) {
		return TextColor.parseColor(val.toLowerCase(Locale.ROOT)).result().orElse(null);
	}

	private static Integer parseHexRgb(String hex) {
		try {
			return Integer.parseInt(hex.substring(1), 16) & 0xFFFFFF;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static Integer parseHexArgb(String hex) {
		if (!hex.startsWith("#")) {
			return null;
		}
		String digits = hex.substring(1);
		try {
			if (digits.length() == 6) {
				return 0xFF000000 | (int) Long.parseLong(digits, 16);
			}
			if (digits.length() == 8) {
				return (int) Long.parseLong(digits, 16);
			}
		} catch (NumberFormatException ignored) {
		}
		return null;
	}

	/**
	 * Splits tag arguments on ':' outside of quotes. Quoted arguments ('...' or "...") are unquoted and
	 * backslash escapes inside them are resolved, so namespaced ids stay one argument when quoted.
	 */
	static List<String> splitArgs(String raw) {
		List<String> out = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		char quote = 0;
		boolean wasQuoted = false;
		for (int i = 0; i < raw.length(); i++) {
			char c = raw.charAt(i);
			if (quote != 0) {
				if (c == '\\' && i + 1 < raw.length()) {
					cur.append(raw.charAt(++i));
				} else if (c == quote) {
					quote = 0;
				} else {
					cur.append(c);
				}
			} else if ((c == '\'' || c == '"') && cur.isEmpty() && !wasQuoted) {
				quote = c;
				wasQuoted = true;
			} else if (c == ':') {
				out.add(cur.toString());
				cur.setLength(0);
				wasQuoted = false;
			} else {
				cur.append(c);
			}
		}
		out.add(cur.toString());
		return out;
	}

	private static String stripQuotes(String s) {
		if (s.length() >= 2) {
			char first = s.charAt(0);
			char last = s.charAt(s.length() - 1);
			if ((first == '\'' && last == '\'') || (first == '"' && last == '"')) {
				return s.substring(1, s.length() - 1);
			}
		}
		return s;
	}

	private static int sampleGradient(int[] colors, float t) {
		if (colors.length == 1) {
			return colors[0];
		}
		float scaled = t * (colors.length - 1);
		int idx = Math.min(colors.length - 2, (int) scaled);
		float frac = scaled - idx;
		int c1 = colors[idx];
		int c2 = colors[idx + 1];
		int r = (int) (((c1 >> 16) & 0xFF) * (1 - frac) + ((c2 >> 16) & 0xFF) * frac);
		int g = (int) (((c1 >> 8) & 0xFF) * (1 - frac) + ((c2 >> 8) & 0xFF) * frac);
		int b = (int) ((c1 & 0xFF) * (1 - frac) + (c2 & 0xFF) * frac);
		return (r << 16) | (g << 8) | b;
	}

	private static int hsvToRgb(float h, float s, float v) {
		float f = h * 6.0f;
		int i = (int) Math.floor(f);
		float p = v * (1 - s);
		float q = v * (1 - (f - i) * s);
		float t = v * (1 - (1 - (f - i)) * s);
		float r, g, b;
		switch (i % 6) {
			case 0 -> { r = v; g = t; b = p; }
			case 1 -> { r = q; g = v; b = p; }
			case 2 -> { r = p; g = v; b = t; }
			case 3 -> { r = p; g = q; b = v; }
			case 4 -> { r = t; g = p; b = v; }
			default -> { r = v; g = p; b = q; }
		}
		return ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
	}
}
