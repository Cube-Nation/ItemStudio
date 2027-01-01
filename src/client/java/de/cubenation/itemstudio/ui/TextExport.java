package de.cubenation.itemstudio.ui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import de.cubenation.itemstudio.MiniMessageParser;
import de.cubenation.itemstudio.ui.RichTextDocument.DocToken;
import de.cubenation.itemstudio.ui.RichTextDocument.TokenStyle;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.PlainTextContents;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/**
 * Writes a text in the formats of Text Studio with as few characters as possible: a chat command holds only 256.
 * <p>
 * Everything works on the attributes of a style (bold, color, hover …). JSON and SNBT are a tree in which children inherit
 * from their parent, MiniMessage is a row of tags that are opened and closed.
 */
final class TextExport {
	private static final int ITALIC = 1, FONT = 5, COLOR = 6, SHADOW = 7, HOVER = 8, CLICK = 9, INSERTION = 10, ATTRIBUTES = 11;
	private static final String[] FLAGS = {"b", "i", "u", "st", "obf"};
	/** Roughly the characters an attribute takes in JSON, without its value. */
	private static final int[] COST = {12, 14, 18, 21, 18, 9, 10, 15, 45, 40, 14};

	private TextExport() {
	}

	// ---------------------------------------------------------------- attributes

	/** The value of an attribute for comparing, null if it isn't set. */
	private static String value(TokenStyle s, int attribute) {
		return switch (attribute) {
			case 0 -> s.bold() ? "on" : null;
			case ITALIC -> s.italic() ? "on" : s.noItalic() ? "off" : null;
			case 2 -> s.underlined() ? "on" : null;
			case 3 -> s.strikethrough() ? "on" : null;
			case 4 -> s.obfuscated() ? "on" : null;
			case FONT -> s.fontId() == null || s.fontId().isBlank() || s.fontId().equals("minecraft:default") ? null : s.fontId();
			case COLOR -> s.colorRgb() == null ? null : hex(s.colorRgb());
			case SHADOW -> {
				if ("none".equals(s.shadowMode())) yield "none";
				Integer argb = "custom".equals(s.shadowMode()) ? RichTextDocument.parseHexArgb(s.shadowHex()) : null;
				yield argb == null ? null : argb == 0 ? "none" : String.format("#%08X", argb);
			}
			case HOVER -> s.hasHover() ? s.hoverMode() + "|" + s.hoverText() : null;
			case CLICK -> s.hasClick() ? s.clickAction() + "|" + s.clickValue() : null;
			default -> s.hasInsertion() ? s.insertion() : null;
		};
	}

	/** {@code s} with only the attributes of the mask. */
	private static TokenStyle pick(TokenStyle s, int mask) {
		TokenStyle out = TokenStyle.DEFAULT;
		if ((mask & 1) != 0) out = out.withBold(s.bold());
		if ((mask & 1 << ITALIC) != 0) out = s.italic() ? out.withItalic(true) : out.withNoItalic(s.noItalic());
		if ((mask & 4) != 0) out = out.withUnderlined(s.underlined());
		if ((mask & 8) != 0) out = out.withStrikethrough(s.strikethrough());
		if ((mask & 16) != 0) out = out.withObfuscated(s.obfuscated());
		if ((mask & 1 << FONT) != 0) out = out.withFontId(s.fontId());
		if ((mask & 1 << COLOR) != 0) out = out.withColorRgb(s.colorRgb());
		if ((mask & 1 << SHADOW) != 0) out = out.withShadow(s.shadowMode(), s.shadowHex());
		if ((mask & 1 << HOVER) != 0) out = out.withHover(s.hoverMode(), s.hoverText());
		if ((mask & 1 << CLICK) != 0) out = out.withClick(s.clickAction(), s.clickValue());
		if ((mask & 1 << INSERTION) != 0) out = out.withInsertion(s.insertion());
		return out;
	}

	private static String hex(int rgb) {
		return String.format("#%06X", rgb & 0xFFFFFF);
	}

	/**
	 * The text with spaces and line breaks in the style of what is before them, as far as that can't be seen:
	 * {@code <red>a b} instead of {@code <red>a</red> <red>b}. Null if nothing changes.
	 */
	private static List<DocToken> spacesJoined(List<DocToken> tokens) {
		List<DocToken> out = new ArrayList<>(tokens.size());
		boolean changed = false;
		int visible = 0;
		while (visible < tokens.size() && invisible(tokens.get(visible))) visible++;
		TokenStyle before = visible < tokens.size() ? tokens.get(visible).style : null;
		for (DocToken t : tokens) {
			if (before != null && invisible(t)) {
				TokenStyle b = before;
				TokenStyle s = t.style.withColorRgb(b.colorRgb()).withShadow(b.shadowMode(), b.shadowHex()).withItalic(b.italic()).withNoItalic(b.noItalic()).withObfuscated(b.obfuscated());
				if (!s.equals(t.style)) {
					changed = true;
					t = t.copy();
					t.style = s;
				}
			} else {
				before = t.style;
			}
			out.add(t);
		}
		return changed ? out : null;
	}

	private static boolean invisible(DocToken t) {
		return t.kind == DocToken.Kind.CHAR && (t.ch == ' ' || t.ch == '\n') && !t.style.underlined() && !t.style.strikethrough();
	}

	private static String shortest(List<DocToken> tokens, Function<List<DocToken>, String> write) {
		String exact = write.apply(tokens);
		List<DocToken> joined = spacesJoined(tokens);
		if (joined == null) return exact;
		String other = write.apply(joined);
		return other.length() < exact.length() ? other : exact;
	}

	// ---------------------------------------------------------------- text components

	/** Characters with the same style, or a single object. */
	private record Part(DocToken object, String text, TokenStyle style) {
		MutableComponent build(int mask) {
			var vanilla = pick(style, mask).toVanillaStyle();
			return object == null ? Component.literal(text).withStyle(vanilla) : object.toSingleComponent(vanilla);
		}
	}

	private static List<Part> parts(List<DocToken> tokens) {
		List<Part> out = new ArrayList<>();
		for (int i = 0; i < tokens.size(); ) {
			DocToken t = tokens.get(i);
			if (t.kind != DocToken.Kind.CHAR) {
				out.add(new Part(t, null, t.style));
				i++;
				continue;
			}
			StringBuilder text = new StringBuilder();
			while (i < tokens.size() && tokens.get(i).kind == DocToken.Kind.CHAR && tokens.get(i).style.equals(t.style)) text.append(tokens.get(i++).ch);
			out.add(new Part(null, text.toString(), t.style));
		}
		return out;
	}

	static MutableComponent component(List<DocToken> tokens) {
		List<Part> parts = parts(tokens);
		return parts.isEmpty() ? Component.empty() : new Tree(parts).build();
	}

	/** Finds which neighbours get a common parent, so that what they share is written only once. */
	private static final class Tree {
		/** Up to this many parts every grouping is tried, above it only short ones and those that end where an attribute ends. */
		private static final int TRY_ALL = 30, SHORT = 8;
		private final List<Part> parts;
		private final int n;
		/** Where the run with the same value ends, for each attribute and part. */
		private final int[][] runEnd;
		private final String[][] values;
		private final int[] mask;
		private final int[][] cost;
		private final Map<Long, Group> groups = new HashMap<>();

		/** Children of a group: where the one that starts at a place ends, and whether that one is led by its first part. */
		private record Group(int cost, int[] end, boolean[] led) {
		}

		Tree(List<Part> parts) {
			this.parts = parts;
			n = parts.size();
			runEnd = new int[ATTRIBUTES][n];
			values = new String[ATTRIBUTES][n];
			cost = new int[ATTRIBUTES][n];
			mask = new int[n];
			for (int a = 0; a < ATTRIBUTES; a++) {
				for (int i = n - 1; i >= 0; i--) {
					String v = value(parts.get(i).style, a);
					// equal ones are the same object, which makes comparing them quick
					if (v != null) v = v.intern();
					values[a][i] = v;
					runEnd[a][i] = v == null ? i : i + 1 < n && v == values[a][i + 1] ? runEnd[a][i + 1] : i + 1;
					if (v == null) continue;
					mask[i] |= 1 << a;
					cost[a][i] = COST[a] + (a >= FONT ? v.length() : 0);
				}
			}
		}

		/** What all parts of a span share. */
		private int common(int from, int to) {
			int m = 0;
			for (int a = 0; a < ATTRIBUTES; a++) if (runEnd[a][from] >= to) m |= 1 << a;
			return m;
		}

		/** What a part has to say itself if it inherits the attributes {@code inherited} of the part {@code base}. */
		private int own(int part, int base, int inherited) {
			int m = mask[part];
			for (int a = 0; a < ATTRIBUTES; a++) if ((m & inherited & 1 << a) != 0 && values[a][part] == values[a][base]) m &= ~(1 << a);
			return m;
		}

		private int styleCost(int part, int attributes) {
			int sum = 0;
			for (int a = 0; a < ATTRIBUTES; a++) if ((attributes & 1 << a) != 0) sum += cost[a][part];
			return sum;
		}

		private int leafCost(int i, int base, int inherited) {
			int own = own(i, base, inherited);
			return own == 0 ? 0 : (parts.get(i).object == null ? 9 : 0) + styleCost(i, own);
		}

		/**
		 * @param led the first part is the parent of the others: they have its whole style, or other values for it.
		 *            Otherwise the parent is an empty text with what all of them share
		 */
		private Group group(int from, int to, boolean led) {
			long key = ((long) from * (n + 1) + to) * 2 + (led ? 1 : 0);
			Group known = groups.get(key);
			if (known != null) return known;
			int inherited = led ? mask[from] : common(from, to);
			int first = led ? from + 1 : from;
			int[] best = new int[n + 1], end = new int[n + 1];
			boolean[] headed = new boolean[n + 1];
			for (int p = to - 1; p >= first; p--) {
				best[p] = leafCost(p, from, inherited) + best[p + 1];
				end[p] = p + 1;
				int all = mask[p];
				int leading = own(p, from, inherited);
				for (int q = p + 2; q <= to; q++) {
					// an attribute of the first part can be changed by the ones inside, but not taken away
					boolean canLead = leading != 0 && (all & ~mask[q - 1]) == 0;
					int shared = common(p, q) & leading;
					if (!canLead && shared == 0) break;
					if (p == from && q == to || n > TRY_ALL && q - p > SHORT && !endsHere(p, q)) continue;
					if (canLead) {
						int c = 11 + styleCost(p, leading) + group(p, q, true).cost + best[q];
						if (c < best[p]) {
							best[p] = c;
							end[p] = q;
							headed[p] = true;
						}
					} else {
						// nor can it for a longer span
						all = -1;
					}
					if (shared != 0) {
						int c = 13 + styleCost(p, shared) + group(p, q, false).cost + best[q];
						if (c < best[p]) {
							best[p] = c;
							end[p] = q;
							headed[p] = false;
						}
					}
				}
			}
			Group g = new Group(best[first], end, headed);
			groups.put(key, g);
			return g;
		}

		private boolean endsHere(int p, int q) {
			for (int a = 0; a < ATTRIBUTES; a++) if (runEnd[a][p] == q) return true;
			return false;
		}

		MutableComponent build() {
			if (n == 1) return parts.getFirst().build(mask[0]);
			int all = mask[0];
			boolean canLead = true;
			for (int i = 1; i < n; i++) canLead &= (all & ~mask[i]) == 0;
			boolean led = canLead && styleCost(0, all) + group(0, n, true).cost <= 3 + styleCost(0, common(0, n)) + group(0, n, false).cost;
			return build(0, n, led, all);
		}

		/** @param own what the first part has to say itself */
		private MutableComponent build(int from, int to, boolean led, int own) {
			if (to - from == 1) return parts.get(from).build(own);
			int shared = led ? mask[from] : common(from, to);
			MutableComponent out = led ? parts.get(from).build(own) : Component.empty().withStyle(pick(parts.get(from).style, shared & own).toVanillaStyle());
			Group g = group(from, to, led);
			for (int p = led ? from + 1 : from; p < to; p = g.end[p]) {
				out.append(build(p, g.end[p], g.led[p], own(p, from, shared)));
			}
			return out;
		}
	}

	// ---------------------------------------------------------------- JSON and SNBT

	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	static String json(List<DocToken> tokens, HolderLookup.Provider registries) {
		return shortest(tokens, t -> encode(component(t), registries.createSerializationContext(JsonOps.INSTANCE), TextExport::fromJson, TextExport::toJson, j -> GSON.toJson(numbersForColors(j))));
	}

	/** In JSON both have quotes, so that the number is shorter than a name with more than 7 characters. */
	private static JsonElement numbersForColors(JsonElement e) {
		if (e instanceof JsonArray a) {
			JsonArray out = new JsonArray();
			a.forEach(x -> out.add(numbersForColors(x)));
			return out;
		}
		if (!(e instanceof JsonObject o)) return e;
		JsonObject out = new JsonObject();
		o.entrySet().forEach(x -> {
			JsonElement v = x.getValue();
			var color = x.getKey().equals("color") && v instanceof JsonPrimitive p && p.isString() && p.getAsString().length() > 7
				? net.minecraft.network.chat.TextColor.parseColor(p.getAsString()).result().orElse(null) : null;
			boolean text = List.of("extra", "with", "separator").contains(x.getKey());
			if (x.getKey().equals("hover_event") && v instanceof JsonObject hover) {
				JsonObject h = new JsonObject();
				hover.entrySet().forEach(y -> h.add(y.getKey(), List.of("value", "name").contains(y.getKey()) ? numbersForColors(y.getValue()) : y.getValue()));
				v = h;
			}
			out.add(x.getKey(), color != null ? new JsonPrimitive(hex(color.getValue())) : text ? numbersForColors(v) : v);
		});
		return out;
	}

	/** @param command in a command even a single word needs no quotes; elsewhere they show that it is a text */
	static String snbt(List<DocToken> tokens, HolderLookup.Provider registries, boolean command) {
		return shortest(tokens, t -> encode(component(t), registries.createSerializationContext(NbtOps.INSTANCE), TextExport::fromTag, TextExport::toTag,
			tag -> !command && tag instanceof StringTag s ? quote(s.value()) : snbt(tag)));
	}

	/** Shortens what the game writes step by step; a step after which the game would read another text is left out. */
	private static <T> String encode(Component text, DynamicOps<T> ops, Function<T, Object> read, Function<Object, T> write, Function<T, String> print) {
		T full = ComponentSerialization.CODEC.encodeStart(ops, text).result().orElse(null);
		if (full == null) return "";
		Object tree = read.apply(full);
		T best = full;
		List<UnaryOperator<Map<String, Object>>> steps = List.of(TextExport::withoutDefaults, TextExport::shortData, TextExport::shortUuid, TextExport::shortPlayer, TextExport::asList);
		for (var step : steps) {
			Object shorter = onTexts(tree, step);
			T value = write.apply(shorter);
			if (!ComponentSerialization.CODEC.parse(ops, value).result().flatMap(t -> ComponentSerialization.CODEC.encodeStart(ops, t).result()).map(full::equals).orElse(false)) continue;
			tree = shorter;
			best = value;
		}
		return print.apply(best);
	}

	/** Applies a step to a text and all texts in it. */
	private static Object onTexts(Object text, UnaryOperator<Map<String, Object>> step) {
		if (text instanceof List<?> list) return new ArrayList<>(list.stream().map(t -> onTexts(t, step)).toList());
		if (!(text instanceof Map<?, ?> map)) return text;
		Map<String, Object> out = new LinkedHashMap<>();
		map.forEach((key, value) -> out.put((String) key, switch ((String) key) {
			case "extra", "with", "separator" -> onTexts(value, step);
			case "hover_event" -> hover(value, step);
			default -> value;
		}));
		Map<String, Object> done = step.apply(out);
		// marks a list whose first entry has the style and the others inherit it
		return done.containsKey(LIST) ? done.get(LIST) : done;
	}

	private static Object hover(Object event, UnaryOperator<Map<String, Object>> step) {
		if (!(event instanceof Map<?, ?> map)) return event;
		Map<String, Object> out = new LinkedHashMap<>();
		map.forEach((key, value) -> out.put((String) key, key.equals("value") || key.equals("name") ? onTexts(value, step) : value));
		return out;
	}

	private static final String LIST = "\0list";

	private static Map<String, Object> asList(Map<String, Object> text) {
		if (!(text.get("extra") instanceof List<?> extra)) return text;
		Map<String, Object> head = new LinkedHashMap<>(text);
		head.remove("extra");
		List<Object> list = new ArrayList<>();
		list.add(head.size() == 1 && head.get("text") instanceof String s ? s : head);
		list.addAll(extra);
		return Map.of(LIST, list);
	}

	/** Without the namespace "minecraft:" and values that are the default. */
	private static Map<String, Object> withoutDefaults(Map<String, Object> text) {
		for (String key : List.of("font", "sprite", "atlas")) text.computeIfPresent(key, (k, v) -> shortId(v));
		if (text.get("click_event") instanceof Map<?, ?> click) {
			text.put("click_event", with(click, Map.of("dialog", TextExport::shortId, "id", TextExport::shortId)));
		}
		if (text.get("hover_event") instanceof Map<?, ?> hover) {
			Map<String, Object> out = with(hover, Map.of("id", TextExport::shortId, "components", TextExport::shortKeys));
			if (out.get("count") instanceof Object c && c.toString().equals("1")) out.remove("count");
			text.put("hover_event", out);
		}
		return text;
	}

	private static Map<String, Object> with(Map<?, ?> map, Map<String, UnaryOperator<Object>> changes) {
		Map<String, Object> out = new LinkedHashMap<>();
		map.forEach((k, v) -> out.put((String) k, changes.getOrDefault((String) k, x -> x).apply(v)));
		return out;
	}

	private static Object shortId(Object id) {
		return id instanceof String s && s.startsWith("minecraft:") ? s.substring(10) : id;
	}

	private static Object shortKeys(Object components) {
		if (!(components instanceof Map<?, ?> map)) return components;
		Map<String, Object> out = new LinkedHashMap<>();
		map.forEach((k, v) -> out.put(((String) k).replaceFirst("^(!?)minecraft:", "$1"), v));
		return out;
	}

	private static Map<String, Object> shortData(Map<String, Object> text) {
		if (text.get("hover_event") instanceof Map<?, ?> hover) text.put("hover_event", with(hover, Map.of("components", TextExport::withoutNamespace)));
		return text;
	}

	/** Without "minecraft:" wherever it is. Only right if the data is still read the same. */
	private static Object withoutNamespace(Object o) {
		if (o instanceof List<?> list) return new ArrayList<>(list.stream().map(TextExport::withoutNamespace).toList());
		if (!(o instanceof Map<?, ?> map)) return shortId(o);
		Map<String, Object> out = new LinkedHashMap<>();
		map.forEach((k, v) -> out.put(((String) shortId(k)).replaceFirst("^!minecraft:", "!"), withoutNamespace(v)));
		return out;
	}

	/** A component as SNBT, without "minecraft:" if the game reads it the same. */
	private static <C> String shortValue(net.minecraft.core.component.TypedDataComponent<C> typed, HolderLookup.Provider registries) {
		var ops = registries.createSerializationContext(NbtOps.INSTANCE);
		var codec = typed.type().codecOrThrow();
		Tag full = codec.encodeStart(ops, typed.value()).result().orElse(null);
		if (full == null) return "{}";
		Tag small = toTag(withoutNamespace(fromTag(full)));
		boolean same = codec.parse(ops, small).result().flatMap(v -> codec.encodeStart(ops, v).result()).map(full::equals).orElse(false);
		return snbt(same ? small : full);
	}

	private static Map<String, Object> shortUuid(Map<String, Object> text) {
		if (text.get("hover_event") instanceof Map<?, ?> hover) text.put("hover_event", with(hover, Map.of("uuid", TextExport::uuid)));
		if (text.get("player") instanceof Map<?, ?> player) text.put("player", with(player, Map.of("id", TextExport::uuid)));
		return text;
	}

	/** A UUID as text, which is shorter than its four numbers. */
	private static Object uuid(Object value) {
		int[] ints;
		if (value instanceof net.minecraft.nbt.IntArrayTag tag) ints = tag.getAsIntArray();
		else if (value instanceof List<?> list && list.stream().allMatch(v -> v instanceof JsonPrimitive p && p.isNumber())) ints = list.stream().mapToInt(v -> ((JsonPrimitive) v).getAsInt()).toArray();
		else return value;
		return ints.length == 4 ? net.minecraft.core.UUIDUtil.uuidFromIntArray(ints).toString() : value;
	}

	private static Map<String, Object> shortPlayer(Map<String, Object> text) {
		if (text.get("player") instanceof Map<?, ?> player && player.size() == 1 && player.get("name") instanceof String name) text.put("player", name);
		return text;
	}

	private static Object fromJson(JsonElement e) {
		if (e instanceof JsonObject o) {
			Map<String, Object> out = new LinkedHashMap<>();
			o.entrySet().forEach(x -> out.put(x.getKey(), fromJson(x.getValue())));
			return out;
		}
		if (e instanceof JsonArray a) return new ArrayList<>(a.asList().stream().map(TextExport::fromJson).toList());
		return e instanceof JsonPrimitive p && p.isString() ? p.getAsString() : e;
	}

	private static JsonElement toJson(Object o) {
		if (o instanceof Map<?, ?> map) {
			JsonObject out = new JsonObject();
			map.forEach((k, v) -> out.add((String) k, toJson(v)));
			return out;
		}
		if (o instanceof List<?> list) {
			JsonArray out = new JsonArray();
			list.forEach(v -> out.add(toJson(v)));
			return out;
		}
		return o instanceof String s ? new JsonPrimitive(s) : (JsonElement) o;
	}

	private static Object fromTag(Tag tag) {
		if (tag instanceof CompoundTag c) {
			Map<String, Object> out = new LinkedHashMap<>();
			c.keySet().forEach(k -> out.put(k, fromTag(c.get(k))));
			return out;
		}
		if (tag instanceof ListTag l) return new ArrayList<>(l.stream().map(TextExport::fromTag).toList());
		return tag instanceof StringTag s ? s.value() : tag;
	}

	private static Tag toTag(Object o) {
		if (o instanceof Map<?, ?> map) {
			CompoundTag out = new CompoundTag();
			map.forEach((k, v) -> out.put((String) k, toTag(v)));
			return out;
		}
		if (o instanceof List<?> list) {
			ListTag out = new ListTag();
			list.forEach(v -> out.add(toTag(v)));
			return out;
		}
		return o instanceof String s ? StringTag.valueOf(s) : (Tag) o;
	}

	/** SNBT with quotes only where they are needed. */
	static String snbt(Tag tag) {
		if (tag instanceof CompoundTag c) {
			StringBuilder sb = new StringBuilder("{");
			for (String key : c.keySet()) {
				if (sb.length() > 1) sb.append(',');
				sb.append(word(key)).append(':').append(snbt(c.get(key)));
			}
			return sb.append('}').toString();
		}
		if (tag instanceof ListTag l) {
			StringBuilder sb = new StringBuilder("[");
			for (Tag t : l) sb.append(sb.length() > 1 ? "," : "").append(snbt(t));
			// "[I;" starts an array of numbers, a list with the text I is written [I,
			return sb.append(']').toString();
		}
		return tag instanceof StringTag s ? word(s.value()) : tag.toString();
	}

	private static String word(String s) {
		return s.matches("[A-Za-z_][A-Za-z0-9._+-]*") && !s.equalsIgnoreCase("true") && !s.equalsIgnoreCase("false") ? s : quote(s);
	}

	private static String quote(String s) {
		char q = s.chars().filter(c -> c == '"').count() > s.chars().filter(c -> c == '\'').count() ? '\'' : '"';
		StringBuilder sb = new StringBuilder().append(q);
		for (char c : s.toCharArray()) {
			if (c == q || c == '\\') sb.append('\\').append(c);
			else if (c == '\n') sb.append("\\n");
			else if (c == '\t') sb.append("\\t");
			else if (c < ' ' || c == 127) sb.append(String.format("\\u%04x", (int) c));
			else sb.append(c);
		}
		return sb.append(q).toString();
	}

	// ---------------------------------------------------------------- MiniMessage

	/** The shortest MiniMessage with the same look. */
	static String miniMessage(List<DocToken> tokens) {
		return miniMessage(tokens, Mode.SERVER);
	}

	/** MiniMessage that gives exactly the same text when it is read again. */
	static String exactMiniMessage(List<DocToken> tokens) {
		return write(tokens, Mode.EXACT);
	}

	enum Mode {
		/** Gives the same text when it is read again. */
		EXACT,
		/** Without what servers would show as text instead of reading it. */
		SERVER,
		/** Gradients that were blended in OKLab are written with just their colors, although servers blend in RGB. */
		SERVER_SHORT
	}

	static String miniMessage(List<DocToken> tokens, Mode mode) {
		return mode == Mode.EXACT ? write(tokens, mode) : shortest(tokens, t -> write(t, mode));
	}

	private static String write(List<DocToken> tokens, Mode mode) {
		if (tokens.isEmpty()) return "";
		String best = null;
		for (Gradients g : Gradients.values()) {
			for (boolean nest : new boolean[] {true, false}) {
				String s = new MiniWriter(tokens, g, nest, mode).write();
				if (best == null || s.length() < best.length()) best = s;
			}
		}
		return best;
	}

	/** A gradient may go on where another attribute changes, or ends there, or every character gets its own color. */
	private enum Gradients {
		ACROSS, APART, NONE
	}

	/** An open tag. Closing it also closes all tags that were opened after it. */
	private record Open(int attribute, String value, String name) {
	}

	private static final class MiniWriter {
		private final List<DocToken> tokens;
		private final int n;
		/** The tag of the gradient each token is in, or null. Every gradient has its own number in {@link #gradientId}. */
		private final String[] gradient;
		private final int[] gradientId;
		private final String[][] values;
		private final int[][] runEnd;
		private final List<Open> open = new ArrayList<>();
		private final StringBuilder out = new StringBuilder();

		private final Mode mode;

		private final boolean nest;

		/** @param nest another value goes into the tag with the old one, which then needs more closing tags later */
		MiniWriter(List<DocToken> tokens, Gradients gradients, boolean nest, Mode mode) {
			this.tokens = tokens;
			this.nest = nest;
			this.mode = mode;
			boolean across = gradients == Gradients.ACROSS;
			n = tokens.size();
			gradient = new String[n];
			gradientId = new int[n];
			for (int i = 0; i < n && gradients != Gradients.NONE; ) {
				int j = i;
				while (j < n && colored(j) && (across || tokens.get(j).style.withColorRgb(null).equals(tokens.get(i).style.withColorRgb(null)))) j++;
				if (j > i) findGradients(i, j);
				i = Math.max(j, i + 1);
			}
			values = new String[ATTRIBUTES][n];
			runEnd = new int[ATTRIBUTES][n];
			for (int a = 0; a < ATTRIBUTES; a++) {
				for (int i = n - 1; i >= 0; i--) {
					TokenStyle s = tokens.get(i).style;
					String v = a == COLOR && gradient[i] != null ? "gradient" + gradientId[i]
						: a == CLICK && mode != Mode.EXACT && s.clickAction().equals("show_dialog") ? null : value(s, a);
					values[a][i] = v;
					runEnd[a][i] = v == null ? i : i + 1 < n && v.equals(values[a][i + 1]) ? runEnd[a][i + 1] : i + 1;
				}
			}
		}

		private boolean colored(int i) {
			return tokens.get(i).kind == DocToken.Kind.CHAR && tokens.get(i).style.colorRgb() != null;
		}

		private Integer color(int i) {
			return tokens.get(i).style.colorRgb();
		}

		/** One gradient over all of it, or several between blocks of the same color. */
		private void findGradients(int from, int to) {
			if (mark(from, to)) return;
			int varies = from;
			for (int i = from; i < to; ) {
				int j = i + 1;
				while (j < to && color(j).equals(color(i))) j++;
				if (j - i >= 3) {
					mark(varies, i);
					varies = j;
				}
				i = j;
			}
			if (varies > from) mark(varies, to);
		}

		private boolean mark(int from, int to) {
			String tag = gradientTag(tokens.subList(from, to), mode == Mode.SERVER_SHORT);
			if (tag == null) return false;
			int plain = 0;
			for (int i = from; i < to; i++) if (i == from || !color(i).equals(color(i - 1))) plain += colorName(color(i)).length() + 2;
			if (tag.length() + 2 >= plain) return false;
			for (int i = from; i < to; i++) {
				gradient[i] = tag;
				gradientId[i] = from;
			}
			return true;
		}

		String write() {
			for (int i = 0; i < n; ) {
				int end = tokens.get(i).kind == DocToken.Kind.CHAR ? i + 1 : i;
				while (end > i && end < n && tokens.get(end).kind == DocToken.Kind.CHAR && sameStyle(i, end)) end++;
				tags(i);
				if (end == i) {
					out.append(object(tokens.get(i), mode));
					i++;
					continue;
				}
				StringBuilder text = new StringBuilder();
				for (; i < end; i++) text.append(tokens.get(i).ch);
				out.append(RichTextDocument.escapeMiniMessage(text.toString()));
			}
			// what is still open ends with the text
			return out.toString();
		}

		private boolean sameStyle(int i, int j) {
			for (int a = 0; a < ATTRIBUTES; a++) if (!Objects.equals(values[a][i], values[a][j])) return false;
			return true;
		}

		private Open current(int attribute) {
			for (int k = open.size() - 1; k >= 0; k--) if (open.get(k).attribute == attribute) return open.get(k);
			return null;
		}

		/** Closes and opens what the token needs. */
		private void tags(int i) {
			int opensGradient = gradient[i] != null && (current(COLOR) == null || !current(COLOR).value.equals(values[COLOR][i])) ? runEnd[COLOR][i] : 0;
			for (int k = 0; k < open.size(); k++) {
				Open o = open.get(k);
				String want = values[o.attribute][i];
				boolean gradientOver = o.attribute == COLOR && o.value.startsWith("gradient") && !o.value.equals(want);
				// a gradient must not be interrupted by a tag around it that ends earlier
				if (want == null || gradientOver || !nest && o.attribute != COLOR && !o.value.equals(want) || opensGradient > 0 && o.attribute != COLOR && runEnd[o.attribute][i] < opensGradient) {
					close(k);
					break;
				}
			}
			// back to the color around this one: closing can be shorter than naming it again
			while (!open.isEmpty()) {
				Open last = open.getLast();
				String want = values[last.attribute][i];
				if (last.value.equals(want)) break;
				open.removeLast();
				Open below = current(last.attribute);
				open.add(last);
				if (below == null || !below.value.equals(want) || last.name.length() + 3 > tag(last.attribute, i)[1].length()) break;
				close(open.size() - 1);
			}
			List<Integer> missing = new ArrayList<>();
			for (int a = ATTRIBUTES - 1; a >= 0; a--) {
				Open o = current(a);
				if (values[a][i] != null && (o == null || !o.value.equals(values[a][i]))) missing.add(a);
			}
			// the longest outside, a gradient inside of what ends with it
			missing.sort((a, b) -> runEnd[a][i] != runEnd[b][i] ? runEnd[b][i] - runEnd[a][i] : (a == COLOR ? 1 : 0) - (b == COLOR ? 1 : 0));
			for (int a : missing) {
				String[] tag = tag(a, i);
				out.append(tag[1]);
				open.add(new Open(a, values[a][i], tag[0]));
			}
		}

		private void close(int k) {
			// a closing tag ends the innermost one of its name
			String name = open.get(k).name;
			for (int i = k; i < open.size(); i++) if (open.get(i).name.equals(name)) out.append("</").append(name).append('>');
			open.subList(k, open.size()).clear();
		}

		/** Name for closing it, and the whole tag. */
		private String[] tag(int attribute, int i) {
			TokenStyle s = tokens.get(i).style;
			String tag = switch (attribute) {
				case ITALIC -> s.italic() ? "i" : "!i";
				case FONT -> "font:" + arg(shortId(s.fontId()).toString());
				case COLOR -> gradient[i] != null ? gradient[i] : colorName(s.colorRgb());
				case SHADOW -> shadow(values[SHADOW][i]);
				case HOVER -> "hover:" + hoverArgs(s, mode);
				case CLICK -> "click:" + clickArgs(s);
				case INSERTION -> "insert:" + arg(s.insertion());
				default -> FLAGS[attribute];
			};
			int colon = tag.indexOf(':');
			return new String[] {colon < 0 ? tag : tag.substring(0, colon), "<" + tag + ">"};
		}
	}

	/** The name of a chat color or #RRGGBB, whichever is shorter. */
	static String colorName(int rgb) {
		String name = RichTextDocument.chatColorName(rgb);
		return name != null && name.length() <= 7 ? name : hex(rgb);
	}

	private static String shadow(String value) {
		if (value.equals("none")) return "!shadow";
		int argb = (int) Long.parseLong(value.substring(1), 16);
		String name = RichTextDocument.chatColorName(argb & 0xFFFFFF);
		// #RRGGBBAA has 9 characters
		if (argb >>> 24 == 0xFF && name != null && name.length() <= 6) return "shadow:" + name + ":1";
		return String.format("shadow:#%08X", Integer.rotateLeft(argb, 8));
	}

	private static String clickArgs(TokenStyle s) {
		if (!s.clickAction().equals("custom")) return s.clickAction() + ":" + arg(s.clickAction().equals("show_dialog") ? shortId(s.clickValue()).toString() : s.clickValue());
		String[] c = s.clickValue().split("\\|", 2);
		return "custom:" + arg(c[0]) + (c.length > 1 ? ":" + arg(c[1]) : "");
	}

	private static String hoverArgs(TokenStyle s, Mode mode) {
		switch (s.hoverMode()) {
			case "item" -> {
				return "show_item:" + itemArgs(s.hoverText(), mode);
			}
			case "entity" -> {
				String[] e = s.hoverText().split("\\|", 3);
				String uuid = e.length > 1 && !e[1].isBlank() ? e[1].trim() : new java.util.UUID(0, 0).toString();
				return "show_entity:" + arg(shortId(e[0].trim()).toString()) + ":" + arg(uuid) + (e.length > 2 && !e[2].isEmpty() ? ":" + arg(shorter(e[2], mode)) : "");
			}
			default -> {
				return "show_text:" + arg(shorter(s.hoverText(), mode));
			}
		}
	}

	/** MiniMessage in an argument, rewritten if that makes it shorter. */
	private static String shorter(String mini, Mode mode) {
		List<DocToken> tokens = RichTextDocument.ofMiniMessage(mini).tokens();
		String other = miniMessage(tokens, mode);
		// what is written as the user did stays, unless a server would not understand it
		if (mode != Mode.EXACT && !other.isEmpty()) return other;
		return other.length() < mini.length() && !other.isEmpty() ? other : mini;
	}

	/** id, count, then a component and its value in turn; the /give form if components are removed, which MiniMessage can't say. */
	private static String itemArgs(String item, Mode mode) {
		var template = RichTextDocument.parseItemString(item);
		var registries = RichTextDocument.registries();
		if (template == null || registries == null) return arg(item);
		var split = template.components().split();
		if (!split.removed().isEmpty() && mode == Mode.EXACT) return arg(item);
		StringBuilder sb = new StringBuilder(arg(shortId(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(template.item().value()).toString()).toString()));
		if (template.count() > 1 || !split.added().isEmpty()) sb.append(':').append(template.count());
		for (var typed : split.added()) {
			if (typed.type().codec() == null) continue;
			sb.append(':').append(arg(de.cubenation.itemstudio.ComponentCodecHelper.getShortComponentId(typed.type())));
			sb.append(':').append(arg(shortValue(typed, registries)));
		}
		return sb.toString();
	}

	private static String object(DocToken t, Mode mode) {
		return switch (t.kind) {
			case SPRITE -> spriteTag(t.spriteTag);
			case KEYBIND -> "<key:" + arg(t.keybind == null ? "key.jump" : t.keybind) + ">";
			case SCORE -> "<score:" + arg(t.keybind == null ? "@s" : t.keybind) + ":" + arg(t.extraParam == null ? "kills" : t.extraParam) + ">";
			case SELECTOR -> "<sel:" + arg(t.keybind == null ? "@p" : t.keybind) + (t.extraParam == null ? "" : ":" + arg(shorter(t.extraParam, mode))) + ">";
			case TRANSLATABLE -> {
				StringBuilder sb = new StringBuilder(t.extraParam != null ? "<tr_or:" : "<tr:").append(arg(t.keybind == null ? "item.minecraft.diamond" : t.keybind));
				if (t.extraParam != null) sb.append(':').append(arg(t.extraParam));
				for (String a : t.args) sb.append(':').append(arg(shorter(a, mode)));
				yield sb.append('>').toString();
			}
			case HEAD -> {
				String who = t.keybind == null ? "Steve" : t.keybind;
				// servers read a texture of a resource pack in place of the name, but no skin value: that form is only for this mod
				if (RichTextDocument.isSkinPath(t.skin) && (who.isBlank() || mode != Mode.EXACT)) who = shortId(t.skin).toString();
				else if (!t.skin.isEmpty() && mode == Mode.EXACT) yield "<head:" + arg(who) + ":" + t.headHat() + ":" + arg(t.skin) + ">";
				yield "<head:" + arg(who.isBlank() ? "Steve" : who) + (t.headHat() ? "" : ":false") + ">";
			}
			default -> "";
		};
	}

	/** With the atlas, unless it is "blocks": servers take that one if nothing is said. */
	private static String spriteTag(String tag) {
		if (!(RichTextDocument.parseSpriteObject(tag).getContents() instanceof net.minecraft.network.chat.contents.ObjectContents o
			&& o.contents() instanceof net.minecraft.network.chat.contents.objects.AtlasSprite sprite)) return tag;
		String atlas = shortId(sprite.atlas().toString()).toString(), name = shortId(sprite.sprite().toString()).toString();
		return "<sprite:" + (atlas.equals("blocks") ? "" : arg(atlas) + ":") + arg(name) + ">";
	}

	/** An argument, in quotes only if it needs them. */
	static String arg(String v) {
		if (v.matches("[A-Za-z0-9_.@#/-]+") && !v.endsWith("/")) return v;
		return v.contains("'") && !v.contains("\"") ? '"' + v.replace("\\", "\\\\") + '"' : RichTextDocument.quoteArg(v);
	}

	// ---------------------------------------------------------------- gradients

	/** More than this much off in a color channel would be another gradient. */
	private static final int TOLERANCE = 2;
	private static final int MAX_STOPS = 16;

	/** The shortest tag whose colors are the ones of the characters, or null. */
	private static String gradientTag(List<DocToken> run, boolean fromOklab) {
		List<DocToken> whole = new ArrayList<>();
		for (int i = 0; i < run.size(); i++) if (i == 0 || !RichTextDocument.secondHalf(run, i)) whole.add(run.get(i));
		int[] colors = whole.stream().mapToInt(t -> t.style.colorRgb() & 0xFFFFFF).toArray();
		int n = colors.length;
		if (n < 3 || Arrays.stream(colors).allMatch(c -> c == colors[0])) return null;
		for (int phase = 0; phase < 10; phase++) {
			float shift = phase / 10f;
			String arg = phase == 0 ? "" : String.valueOf(phase);
			if (fits(colors, i -> RichTextDocument.rainbow(i, n, shift))) return "rainbow" + (phase == 0 ? "" : ":" + arg);
			if (fits(colors, i -> RichTextDocument.rainbow(n - 1 - i, n, shift))) return "rainbow:!" + arg;
		}
		String best = null;
		for (int count = 2; count <= Math.min(MAX_STOPS, n) && best == null; count++) {
			int[] stops = new int[count];
			for (int k = 0; k < count; k++) {
				float at = (float) k * (n - 1) / (count - 1);
				int low = (int) at, high = Math.min(n - 1, low + 1);
				stops[k] = RichTextDocument.sampleGradient(new int[] {colors[low], colors[high]}, at - low);
			}
			if (!fits(colors, i -> RichTextDocument.sampleGradient(stops, (float) i / (n - 1)))
				&& !(fromOklab && findOklabStops(colors, stops))) continue;
			StringBuilder tag = new StringBuilder("gradient");
			for (int c : stops) tag.append(':').append(colorName(c));
			best = tag.toString();
		}
		for (var flag : MiniMessageParser.PRIDE_FLAGS.entrySet()) {
			String tag = flag.getKey().equals("pride") ? "pride" : "pride:" + flag.getKey();
			if (best != null && tag.length() >= best.length()) continue;
			if (fits(colors, i -> RichTextDocument.sampleGradient(flag.getValue(), (float) i / (n - 1)))) best = tag;
		}
		return best;
	}

	/** Moves the stops inside, which are mostly between two characters, until the gradient in OKLab has the given colors. */
	private static boolean findOklabStops(int[] colors, int[] stops) {
		if (stops.length > 8 || stops.length > 2 && colors.length < stops.length * 2) return false;
		long error = oklabError(colors, stops);
		// far off: there are more colors than this
		if (stops.length > 2 && error > 1500L * colors.length) return false;
		for (int step = 32; step > 0 && stops.length > 2; step /= 2) {
			for (boolean better = true; better; ) {
				better = false;
				for (int k = 1; k < stops.length - 1; k++) {
					for (int shift = 0; shift <= 16; shift += 8) {
						for (int move : new int[] {step, -step}) {
							int old = stops[k], channel = Math.clamp((old >> shift & 255) + move, 0, 255);
							stops[k] = old & ~(255 << shift) | channel << shift;
							long e = oklabError(colors, stops);
							if (e < error) {
								error = e;
								better = true;
							} else {
								stops[k] = old;
							}
						}
					}
				}
			}
		}
		for (int i = 0; i < colors.length; i++) {
			int c = ColorMath.sampleGradientOklab(stops, (float) i / (colors.length - 1));
			for (int shift = 0; shift <= 16; shift += 8) if (Math.abs((c >> shift & 255) - (colors[i] >> shift & 255)) > 6) return false;
		}
		return true;
	}

	private static long oklabError(int[] colors, int[] stops) {
		long sum = 0;
		for (int i = 0; i < colors.length; i++) {
			int c = ColorMath.sampleGradientOklab(stops, (float) i / (colors.length - 1));
			for (int shift = 0; shift <= 16; shift += 8) {
				int d = (c >> shift & 255) - (colors[i] >> shift & 255);
				sum += d * d;
			}
		}
		return sum;
	}

	private static boolean fits(int[] colors, java.util.function.IntUnaryOperator wanted) {
		for (int i = 0; i < colors.length; i++) {
			int c = wanted.applyAsInt(i);
			for (int shift = 0; shift <= 16; shift += 8) if (Math.abs((c >> shift & 255) - (colors[i] >> shift & 255)) > TOLERANCE) return false;
		}
		return true;
	}

	// ---------------------------------------------------------------- & and § codes

	/**
	 * Codes with the given prefix. With {@code hex}, colors besides the 16 of the chat are written as {@code &#RRGGBB},
	 * otherwise as the nearest of the 16.
	 */
	static String codes(List<DocToken> tokens, char prefix, boolean hex) {
		return shortest(tokens, list -> codesExact(list, prefix, hex));
	}

	private static String codesExact(List<DocToken> tokens, char prefix, boolean hex) {
		StringBuilder sb = new StringBuilder();
		String color = "", formats = "";
		for (DocToken t : tokens) {
			TokenStyle s = t.style;
			String wantColor = "";
			if (s.colorRgb() != null) {
				Character exact = RichTextDocument.exactLegacyColor(s.colorRgb());
				wantColor = exact == null && hex ? hex(s.colorRgb()) : String.valueOf(exact != null ? exact : RichTextDocument.nearestLegacyColor(s.colorRgb()));
			}
			String want = (s.obfuscated() ? "k" : "") + (s.bold() ? "l" : "") + (s.strikethrough() ? "m" : "") + (s.underlined() ? "n" : "") + (s.italic() ? "o" : "");
			String missing = want;
			if (!wantColor.equals(color) || Stream.of(formats.split("")).anyMatch(f -> !want.contains(f))) {
				// a color also ends all formats
				sb.append(prefix).append(wantColor.isEmpty() ? "r" : wantColor);
			} else {
				for (char f : formats.toCharArray()) missing = missing.replace(String.valueOf(f), "");
			}
			for (char f : missing.toCharArray()) sb.append(prefix).append(f);
			color = wantColor;
			formats = want;
			if (t.kind == DocToken.Kind.CHAR) sb.append(t.ch);
			else if (t.kind != DocToken.Kind.SPRITE && t.kind != DocToken.Kind.HEAD) sb.append(t.toSingleComponent().getString());
		}
		return sb.toString();
	}
}
