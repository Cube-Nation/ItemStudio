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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lightweight, zero-dependency client-side MiniMessage compiler that converts MiniMessage tags
 * (colors, hex, gradients, rainbow, pride flags like pride:trans, styles, shadow_color, font,
 * keybind, hover, click) directly into native Vanilla Minecraft Components.
 */
public final class MiniMessageParser {
	/** The flags of MiniMessage with its colors. */
	public static final Map<String, int[]> PRIDE_FLAGS = new java.util.LinkedHashMap<>();

	static {
		flag("pride", 0xE50000, 0xFF8D00, 0xFFEE00, 0x028121, 0x004CFF, 0x770088);
		flag("progress", 0xFFFFFF, 0xFFAFC7, 0x73D7EE, 0x613915, 0x000000, 0xE50000, 0xFF8D00, 0xFFEE00, 0x028121, 0x004CFF, 0x770088);
		flag("trans", 0x5BCFFB, 0xF5ABB9, 0xFFFFFF, 0xF5ABB9, 0x5BCFFB);
		flag("bi", 0xD60270, 0x9B4F96, 0x0038A8);
		flag("pan", 0xFF1C8D, 0xFFD700, 0x1AB3FF);
		flag("nb", 0xFCF431, 0xFCFCFC, 0x9D59D2, 0x282828);
		flag("lesbian", 0xD62800, 0xFF9B56, 0xFFFFFF, 0xD462A6, 0xA40062);
		flag("ace", 0x000000, 0xA4A4A4, 0xFFFFFF, 0x810081);
		flag("agender", 0x000000, 0xBABABA, 0xFFFFFF, 0xBAF484, 0xFFFFFF, 0xBABABA, 0x000000);
		flag("demisexual", 0x000000, 0xFFFFFF, 0x6E0071, 0xD3D3D3);
		flag("genderqueer", 0xB57FDD, 0xFFFFFF, 0x49821E);
		flag("genderfluid", 0xFE76A2, 0xFFFFFF, 0xBF12D7, 0x000000, 0x303CBE);
		flag("intersex", 0xFFD800, 0x7902AA, 0xFFD800);
		flag("aro", 0x3BA740, 0xA8D47A, 0xFFFFFF, 0xABABAB, 0x000000);
		flag("baker", 0xCD66FF, 0xFF6599, 0xFE0000, 0xFE9900, 0xFFFF01, 0x009900, 0x0099CB, 0x350099, 0x990099);
		flag("philly", 0x000000, 0x784F17, 0xFE0000, 0xFD8C00, 0xFFE500, 0x119F0B, 0x0644B3, 0xC22EDC);
		flag("queer", 0x000000, 0x9AD9EA, 0x00A3E8, 0xB5E51D, 0xFFFFFF, 0xFFC90D, 0xFC6667, 0xFEAEC9, 0x000000);
		flag("gay", 0x078E70, 0x26CEAA, 0x98E8C1, 0xFFFFFF, 0x7BADE2, 0x5049CB, 0x3D1A78);
		flag("bigender", 0xC479A0, 0xECA6CB, 0xD5C7E8, 0xFFFFFF, 0xD5C7E8, 0x9AC7E8, 0x6C83CF);
		flag("demigender", 0x7F7F7F, 0xC3C3C3, 0xFBFF74, 0xFFFFFF, 0xFBFF74, 0xC3C3C3, 0x7F7F7F);
	}

	private static void flag(String name, int... colors) {
		PRIDE_FLAGS.put(name, colors);
	}

	/** Atlases that are written without their namespace; the sprites of "gui" and "blocks" are in no namespace of that name. */
	private static final java.util.Set<String> ATLASES = java.util.Set.of("blocks", "items", "gui", "particles", "paintings", "map_decorations",
		"banner_patterns", "shield_patterns", "chests", "shulker_boxes", "decorated_pot", "celestials");

	/** Color of the character at a place, of all that are in the tag. */
	private interface Effect {
		int color(int index, int count);
	}

	/** An open tag: what text in it looks like, and for a gradient where its text starts. */
	private record Scope(String name, Style style, Effect effect, int start) {
	}

	/** The open tags. Closing one also closes those opened in it; one that isn't open is shown as text, as servers do it. */
	private static final class Scopes {
		private final MutableComponent root;
		private final List<Scope> open = new ArrayList<>();

		Scopes(MutableComponent root) {
			this.root = root;
		}

		Style style() {
			return open.isEmpty() ? Style.EMPTY : open.getLast().style;
		}

		void push(String tag, Style style) {
			open.add(new Scope(name(tag), style, null, 0));
		}

		void push(String tag, Effect effect) {
			open.add(new Scope(name(tag), style(), effect, root.getSiblings().size()));
		}

		private static String name(String tag) {
			int end = tag.indexOf(':');
			String name = (end < 0 ? tag : tag.substring(0, end)).trim().toLowerCase(Locale.ROOT);
			// servers want the same name that was opened; here the other ones of the same tag do as well
			return switch (name) {
				case "bold" -> "b";
				case "italic", "em" -> "i";
				case "underlined" -> "u";
				case "strikethrough" -> "st";
				case "obfuscated" -> "obf";
				case "!bold", "!italic", "!em", "!underlined", "!strikethrough", "!obfuscated" -> "!" + name(name.substring(1));
				default -> name;
			};
		}

		boolean close(String tag) {
			String name = name(tag);
			for (int i = open.size() - 1; i >= 0; i--) {
				String other = open.get(i).name;
				if (other.equals(name) || (name.equals("color") || name.equals("colour") || name.equals("c")) && (other.startsWith("#") || parseTextColor(other) != null)) {
					closeTo(i);
					return true;
				}
			}
			return false;
		}

		void closeTo(int size) {
			while (open.size() > size) {
				Scope s = open.removeLast();
				if (s.effect != null) color(s);
			}
		}

		/** Colors the text in a gradient, by whole characters. Text with a color of its own keeps it but takes its place. */
		private void color(Scope s) {
			List<Component> all = root.getSiblings(), inside = new ArrayList<>(all.subList(s.start, all.size()));
			int count = 0, index = 0;
			for (Component c : inside) count += length(c);
			all.subList(s.start, all.size()).clear();
			for (Component c : inside) {
				if (!java.util.Objects.equals(c.getStyle().getColor(), s.style.getColor())) {
					index += length(c);
					all.add(c);
				} else if (c.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents plain) {
					for (int ch : plain.text().codePoints().toArray()) {
						all.add(Component.literal(Character.toString(ch)).withStyle(c.getStyle().withColor(TextColor.fromRgb(s.effect.color(index++, count)))));
					}
				} else {
					all.add(c.copy().setStyle(c.getStyle().withColor(TextColor.fromRgb(s.effect.color(index++, count)))));
				}
			}
		}

		private static int length(Component c) {
			return c.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents plain ? plain.text().codePointCount(0, plain.text().length()) : 1;
		}
	}

	private MiniMessageParser() {
	}

	public static MutableComponent parse(String input) {
		if (input == null || input.isEmpty()) {
			return Component.empty();
		}

		MutableComponent root = Component.empty();
		Scopes scopes = new Scopes(root);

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
						flushText(root, textBuf, scopes.style());
						if (handleTag(tag, root, scopes)) {
							i = close + 1;
							continue;
						}
					}
				}
			}
			textBuf.append(c);
			i++;
		}

		flushText(root, textBuf, scopes.style());
		scopes.closeTo(0);
		return unwrap(root);
	}

	/**
	 * Without the empty text around a single part: a plain name is then saved as "Kitty", like from an anvil, instead of
	 * {extra:["Kitty"],text:""}. The two look the same, but items with them wouldn't stack.
	 */
	public static MutableComponent unwrap(MutableComponent text) {
		while (text.getSiblings().size() == 1 && text.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents plain && plain.text().isEmpty()) {
			Component part = text.getSiblings().getFirst();
			text = part.copy().setStyle(part.getStyle().applyTo(text.getStyle()));
		}
		return text;
	}

	private static int findClosingBracket(String s, int start) {
		boolean inSingle = false;
		boolean inDouble = false;
		for (int i = start; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '\\' && (inSingle || inDouble)) {
				i++; // an escaped quote doesn't end the argument
			} else if (c == '\'' && !inDouble) {
				inSingle = !inSingle;
			} else if (c == '"' && !inSingle) {
				inDouble = !inDouble;
			} else if (c == '>' && !inSingle && !inDouble) {
				return i;
			}
		}
		return -1;
	}

	private static void flushText(MutableComponent root, StringBuilder buf, Style style) {
		if (buf.isEmpty()) return;
		root.append(Component.literal(buf.toString()).withStyle(style));
		buf.setLength(0);
	}

	private static boolean handleTag(String rawTag, MutableComponent root, Scopes scopes) {
		String lower = rawTag.toLowerCase(Locale.ROOT);

		// Tags without content may also be closed in themselves: <key:key.jump/>
		String single = rawTag.endsWith("/") ? rawTag.substring(0, rawTag.length() - 1).trim() : rawTag;

		// Closing tag
		if (lower.startsWith("/")) {
			// <reset> has no end, servers ignore it
			return lower.equals("/reset") || scopes.close(rawTag.substring(1));
		}

		if (single.equalsIgnoreCase("newline") || single.equalsIgnoreCase("br")) {
			root.append(Component.literal("\n").withStyle(scopes.style()));
			return true;
		}

		if (lower.equals("reset") || lower.equals("r")) {
			scopes.closeTo(0);
			return true;
		}

		Style current = scopes.style();

		// Negated styles (e.g. <!italic> / <!i>)
		if (lower.startsWith("!")) {
			String name = lower.substring(1);
			if (name.equals("shadow")) {
				scopes.push(rawTag, current.withShadowColor(0));
				return true;
			}
			Style updated = applyDecoration(current, name, false);
			if (updated != null) {
				scopes.push(rawTag, updated);
				return true;
			}
		}

		// Positive styles
		Style decorated = applyDecoration(current, lower, true);
		if (decorated != null) {
			scopes.push(rawTag, decorated);
			return true;
		}

		// Hex color <#RRGGBB> or <color:#RRGGBB>
		if (lower.startsWith("#") && lower.length() == 7) {
			Integer rgb = parseHexRgb(lower);
			if (rgb != null) {
				scopes.push(rawTag, current.withColor(TextColor.fromRgb(rgb)));
				return true;
			}
		}
		if (lower.startsWith("color:") || lower.startsWith("colour:") || lower.startsWith("c:")) {
			String val = rawTag.substring(rawTag.indexOf(':') + 1).trim();
			TextColor tc = parseTextColor(val);
			if (tc != null) {
				scopes.push(rawTag, current.withColor(tc));
				return true;
			}
		}

		// Named vanilla color
		TextColor namedColor = parseTextColor(lower);
		if (namedColor != null) {
			scopes.push(rawTag, current.withColor(namedColor));
			return true;
		}

		// <gradient:red:#00ff00:…>, <rainbow>, <pride:trans>, all with a phase at the end if wanted
		Effect effect = effect(lower);
		if (effect != null) {
			scopes.push(rawTag, effect);
			return true;
		}
		if (lower.startsWith("transition:")) {
			Integer color = transition(lower.substring("transition:".length()).split(":"));
			if (color != null) {
				scopes.push(rawTag, current.withColor(TextColor.fromRgb(color)));
				return true;
			}
		}

		// Shadow color <shadow:#RRGGBBAA>, or a color and how opaque it is: <shadow:#RRGGBB:0.5>, <shadow:red>
		if (lower.startsWith("shadow:")) {
			Integer argb = parseShadow(lower.substring("shadow:".length()).trim());
			if (argb != null) {
				scopes.push(rawTag, current.withShadowColor(argb));
				return true;
			}
		}

		// Font <font:minecraft:uniform>
		if (lower.startsWith("font:")) {
			String fontId = rawTag.substring("font:".length()).trim();
			Identifier id = Identifier.tryParse(fontId);
			if (id != null) {
				scopes.push(rawTag, current.withFont(new FontDescription.Resource(id)));
				return true;
			}
		}

		// Keybind <key:key.jump>
		if (lower.startsWith("key:")) {
			String keyName = String.join(":", splitArgs(single.substring("key:".length()))).trim();
			if (!keyName.isEmpty()) {
				root.append(Component.keybind(keyName).withStyle(current));
				return true;
			}
		}

		// Atlas Sprite <sprite:item/diamond> or <sprite:block/stone> or <sprite:minecraft:gui:icon/checkmark>
		if (lower.startsWith("sprite:")) {
			String spec = String.join(":", splitArgs(single.substring("sprite:".length()))).trim();
			if (!spec.isEmpty()) {
				List<String> args = splitArgs(single.substring("sprite:".length()));
				// atlas and sprite, each with or without its namespace: blocks:block/stone, minecraft:gui:icon/checkmark
				int atlasParts = args.size() > 1 && (args.get(0).contains(":") || ATLASES.contains(args.get(0))) ? 1 : args.size() > 2 ? 2 : 0;
				Identifier sprite = Identifier.tryParse(String.join(":", args.subList(atlasParts, args.size())));
				Identifier atlas = atlasParts > 0 ? Identifier.tryParse(String.join(":", args.subList(0, atlasParts)))
					: sprite != null && sprite.getPath().startsWith("item/") ? Identifier.withDefaultNamespace("items") : AtlasSprite.DEFAULT_ATLAS;
				if (atlas == null) atlas = AtlasSprite.DEFAULT_ATLAS;
				if (sprite != null) {
					root.append(Component.object(new AtlasSprite(atlas, sprite)).withStyle(current));
					return true;
				}
			}
		}

		// Insertion <insert:'text'> (shift-click inserts the text into the chat box)
		if (lower.startsWith("insert:")) {
			List<String> args = splitArgs(rawTag.substring("insert:".length()));
			scopes.push(rawTag, current.withInsertion(String.join(":", args)));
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
						yield RichTextDocument.buildHoverEvent("item", itemString(new ArrayList<>(args.subList(1, args.size()))));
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
					scopes.push(rawTag, current.withHoverEvent(ev));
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
					scopes.push(rawTag, current.withClickEvent(ev));
					return true;
				}
			}
		}

		// Player head <head:Name> / <head:uuid> / <head:Name:false> (without hat layer) / <head:texture/path>, and of this mod <head:Name:true:skin value>
		if (lower.startsWith("head:")) {
			List<String> args = splitArgs(single.substring("head:".length()));
			if (!args.isEmpty() && (!args.get(0).isBlank() || args.size() > 2)) {
				boolean hat = args.size() < 2 || !"false".equalsIgnoreCase(args.get(1));
				boolean path = args.size() < 3 && args.get(0).contains("/");
				String skin = args.size() > 2 ? args.get(2) : path ? args.get(0) : "";
				root.append(Component.object(new PlayerSprite(RichTextDocument.headProfile(path ? "" : args.get(0), skin), hat)).withStyle(current));
				return true;
			}
		}

		// Score <score:name:objective> and entity selector <selector:@e[type=pig]>
		if (lower.startsWith("score:")) {
			List<String> args = splitArgs(single.substring("score:".length()));
			if (args.size() >= 2 && !args.get(0).isBlank()) {
				root.append(RichTextDocument.DocToken.ofScore(args.get(0), args.get(1), null).toSingleComponent(current));
				return true;
			}
		}
		if (lower.startsWith("selector:") || lower.startsWith("sel:")) {
			List<String> args = splitArgs(single.substring(single.indexOf(':') + 1));
			String selector = args.get(0);
			// unquoted, ids in the brackets are split as well; what comes after them is the separator
			int next = 1;
			while (next < args.size() && selector.contains("[") && !selector.endsWith("]")) selector += ":" + args.get(next++);
			String separator = String.join(":", args.subList(next, args.size()));
			if (!selector.isBlank()) {
				root.append(RichTextDocument.DocToken.ofSelector(selector, separator, null).toSingleComponent(current));
				return true;
			}
		}

		// Translation <lang:key:'arg1':'arg2'> / <lang_or:key:'fallback':'arg1'> (also tr:/translate:)
		if (lower.startsWith("lang:") || lower.startsWith("tr:") || lower.startsWith("translate:")
			|| lower.startsWith("lang_or:") || lower.startsWith("tr_or:") || lower.startsWith("translate_or:")) {
			boolean withFallback = lower.substring(0, lower.indexOf(':')).endsWith("_or");
			List<String> args = splitArgs(single.substring(single.indexOf(':') + 1));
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

	/**
	 * The item of a show_item tag as in /give, {@code id[component=value] count}, from the arguments of MiniMessage:
	 * id, count, then a component and its value in turn. The /give form in one argument is accepted as well.
	 */
	private static String itemString(List<String> args) {
		if (args.size() > 1 && !args.get(0).contains(":") && !args.get(0).contains("[") && !args.get(1).matches("[0-9]+")) {
			args.set(0, args.get(0) + ":" + args.remove(1)); // unquoted minecraft:diamond
		}
		if (args.size() < 2 || !args.get(1).matches("[0-9]+")) return String.join(":", args);
		String count = args.get(1);
		List<String> components = new ArrayList<>();
		for (int i = 2; i + 1 < args.size(); i += 2) {
			String key = args.get(i);
			if (i + 2 < args.size() && key.equals("minecraft")) key += ":" + args.get(++i);
			components.add(key + "=" + args.get(i + 1));
		}
		return args.get(0) + (components.isEmpty() ? "" : "[" + String.join(",", components) + "]") + " " + count;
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
		if (val.equalsIgnoreCase("grey") || val.equalsIgnoreCase("dark_grey")) val = val.replaceAll("(?i)grey", "gray");
		return TextColor.parseColor(val.toLowerCase(Locale.ROOT)).result().orElse(null);
	}

	private static Integer parseHexRgb(String hex) {
		try {
			return Integer.parseInt(hex.substring(1), 16) & 0xFFFFFF;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static Effect effect(String tag) {
		String[] parts = tag.split(":");
		try {
			switch (parts[0]) {
				case "rainbow" -> {
					String arg = parts.length > 1 ? parts[1] : "";
					boolean reversed = arg.startsWith("!");
					if (reversed) arg = arg.substring(1);
					float phase = arg.isEmpty() ? 0 : Integer.parseInt(arg) / 10f;
					return (i, n) -> RichTextDocument.rainbow(reversed ? n - 1 - i : i, n, phase);
				}
				case "pride" -> {
					String arg = parts.length > 1 ? parts[1] : "pride";
					int[] flag = PRIDE_FLAGS.get(arg.equals("nonbinary") ? "nb" : arg);
					return flag != null ? gradient(flag, 0) : gradient(PRIDE_FLAGS.get("pride"), Float.parseFloat(arg));
				}
				case "gradient" -> {
					List<Integer> colors = new ArrayList<>();
					float phase = 0;
					for (int i = 1; i < parts.length; i++) {
						TextColor c = parseTextColor(parts[i].trim());
						if (c != null) colors.add(c.getValue());
						else if (i == parts.length - 1) phase = Float.parseFloat(parts[i]);
						else return null;
					}
					if (colors.isEmpty()) colors = List.of(0xFFFFFF, 0x000000);
					return colors.size() < 2 ? null : gradient(colors.stream().mapToInt(Integer::intValue).toArray(), phase);
				}
				default -> {
					return null;
				}
			}
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static int[] reversed(int[] colors) {
		int[] out = new int[colors.length];
		for (int i = 0; i < colors.length; i++) out[i] = colors[colors.length - 1 - i];
		return out;
	}

	private static Effect gradient(int[] flag, float shift) {
		if (shift == 0) return (i, n) -> RichTextDocument.sampleGradient(flag, n <= 1 ? 0 : (float) i / (n - 1));
		int[] colors = shift < 0 ? reversed(flag) : flag;
		float phase = (shift < 0 ? 1 + shift : shift) * (colors.length - 1);
		return (i, n) -> {
			float at = (n <= 1 ? 0 : (float) i * (colors.length - 1) / (n - 1)) + phase;
			int low = (int) Math.floor(at), high = (int) Math.ceil(at);
			return RichTextDocument.sampleGradient(new int[] {colors[low % colors.length], colors[high % colors.length]}, at - low);
		};
	}

	/** One color out of a gradient: {@code color:color…:phase}. */
	private static Integer transition(String[] parts) {
		try {
			List<Integer> colors = new ArrayList<>();
			float phase = 0;
			for (int i = 0; i < parts.length; i++) {
				TextColor c = parseTextColor(parts[i].trim());
				if (c != null) colors.add(c.getValue());
				else if (i == parts.length - 1) phase = Float.parseFloat(parts[i]);
				else return null;
			}
			if (colors.isEmpty()) return null;
			int[] all = colors.stream().mapToInt(Integer::intValue).toArray();
			return RichTextDocument.sampleGradient(phase < 0 ? reversed(all) : all, phase < 0 ? 1 + phase : phase);
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** ARGB of {@code #RRGGBBAA} or {@code color[:opacity]}; a quarter opaque if nothing is said, as MiniMessage does it. */
	private static Integer parseShadow(String value) {
		try {
			if (value.startsWith("#") && value.length() == 9) {
				return Integer.rotateRight((int) Long.parseLong(value.substring(1), 16), 8);
			}
			String[] parts = value.split(":", 2);
			TextColor color = parseTextColor(parts[0]);
			if (color == null) return null;
			float opacity = parts.length > 1 ? Float.parseFloat(parts[1]) : 0.25f;
			return Math.round(Math.clamp(opacity, 0f, 1f) * 255) << 24 | color.getValue() & 0xFFFFFF;
		} catch (NumberFormatException e) {
			return null;
		}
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
				if (c == '\\' && i + 1 < raw.length() && (raw.charAt(i + 1) == quote || raw.charAt(i + 1) == '\\')) {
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
}
