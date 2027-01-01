package de.cubenation.itemstudio.ui;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a text target (item name, lore line, book page, plain string field, chat command...) can actually display.
 * <p>
 * Profiles list the <b>supported</b> features (allowlist). A feature that is not listed counts as unsupported, so a
 * feature added to Text Studio later shows a warning everywhere until someone confirms it for a target, instead of
 * silently being treated as working. {@code notes} explains why a feature is not supported (or what happens to it).
 * <p>
 * Text Studio never blocks anything based on this: unsupported tools stay usable but are marked with ⚠ and the
 * note, and a live warning lists unsupported features used in the document. If our assumption about a target
 * is wrong, users can still use every feature.
 */
public record TextCapabilities(String targetName, Set<Feature> supported, Map<Feature, String> notes, boolean plainString, boolean itemText) {

	public enum Feature {
		FORMATTING("bold/italic/underline/strikethrough/obfuscated"),
		COLOR("colors"),
		HEX_COLOR("hex colors & gradients"),
		SHADOW("text shadow"),
		FONT("fonts"),
		HOVER_CLICK("hover / click / insertion"),
		SPRITE("sprites / player heads"),
		KEYBIND("keybinds"),
		RESOLVED("score / selector"),
		TRANSLATE("translations"),
		NEWLINE("line breaks");

		public final String label;

		Feature(String label) {
			this.label = label;
		}
	}

	public boolean supports(Feature f) {
		return supported.contains(f);
	}

	/** What text without a color looks like there. */
	public String defaultColor() {
		if (this == SIGN || this == BOOK_PAGE) return "black";
		if (this == LORE || this == LORE_LINE) return "purple";
		if (this == ITEM_NAME) return "the color of the item's rarity";
		return whiteText() ? "white" : "depends on the place";
	}

	/** Whether text without a color is white. Only then the game shows pictures in it as they are: it multiplies them with the color. */
	public boolean whiteText() {
		return this == FULL || this == TEXT_DISPLAY;
	}

	public String reason(Feature f) {
		String note = notes.get(f);
		return note != null ? note : "Not confirmed to work in " + targetName + ".";
	}

	private static final String NOT_INTERACTIVE = "Item tooltips are not interactive: hover and click events are ignored.";
	private static final String NOT_RESOLVED = "Score and selector components are only resolved by commands like /tellraw, books and signs; in item text they show up empty.";
	private static final String NO_NEWLINE_ITEM = "Item names and single lore lines do not wrap; a line break shows as nothing or a box. Use separate lore lines instead.";

	/** Everything (chat via /tellraw, /title, JSON/SNBT export). */
	public static final TextCapabilities FULL = new TextCapabilities("Text", EnumSet.allOf(Feature.class), Map.of(), false, false);

	public static TextCapabilities itemName(String target) {
		return new TextCapabilities(target,
			EnumSet.of(Feature.FORMATTING, Feature.COLOR, Feature.HEX_COLOR, Feature.SHADOW, Feature.FONT,
				Feature.SPRITE, Feature.KEYBIND, Feature.TRANSLATE),
			map(Feature.HOVER_CLICK, NOT_INTERACTIVE,
				Feature.RESOLVED, NOT_RESOLVED,
				Feature.NEWLINE, NO_NEWLINE_ITEM), false, true);
	}

	public static final TextCapabilities ITEM_NAME = itemName("Item name");
	public static final TextCapabilities LORE_LINE = itemName("Lore line");
	/** The four lines of a sign in one text. Click events run when the sign is clicked; hover is not shown. */
	public static final TextCapabilities SIGN = new TextCapabilities("Sign",
		EnumSet.of(Feature.FORMATTING, Feature.COLOR, Feature.HEX_COLOR, Feature.SHADOW, Feature.FONT,
			Feature.SPRITE, Feature.KEYBIND, Feature.TRANSLATE, Feature.NEWLINE, Feature.HOVER_CLICK),
		map(), false, false);

	/** Text display entity: score and selector are resolved when it spawns; nothing reacts to the mouse. */
	public static final TextCapabilities TEXT_DISPLAY = new TextCapabilities("Text display",
		EnumSet.complementOf(EnumSet.of(Feature.HOVER_CLICK)),
		map(Feature.HOVER_CLICK, "Text displays are not interactive: hover and click events are ignored."), false, false);

	/** All lore lines in one text: a line break starts the next lore line. */
	public static final TextCapabilities LORE = new TextCapabilities("Lore",
		EnumSet.of(Feature.FORMATTING, Feature.COLOR, Feature.HEX_COLOR, Feature.SHADOW, Feature.FONT,
			Feature.SPRITE, Feature.KEYBIND, Feature.TRANSLATE, Feature.NEWLINE),
		map(Feature.HOVER_CLICK, NOT_INTERACTIVE,
			Feature.RESOLVED, NOT_RESOLVED), false, true);
	public static final TextCapabilities TOOLTIP_LINE = itemName("Tooltip line");

	/** Written book page: everything works; score/selector are resolved when the book is first opened. */
	public static final TextCapabilities BOOK_PAGE = new TextCapabilities("Book page", EnumSet.allOf(Feature.class), Map.of(), false, false);

	/**
	 * Plain string field (book title, author, book &amp; quill page): only legacy § formatting codes survive.
	 * Hex colors are rounded to the nearest of the 16 chat colors.
	 */
	public static TextCapabilities plainString(String target, boolean multiline) {
		Set<Feature> ok = EnumSet.of(Feature.FORMATTING, Feature.COLOR);
		if (multiline) {
			ok.add(Feature.NEWLINE);
		}
		String plain = target + " is a plain text field, not a text component.";
		Map<Feature, String> m = new EnumMap<>(Feature.class);
		m.put(Feature.HEX_COLOR, plain + " Hex colors and gradients are rounded to the nearest of the 16 chat colors.");
		m.put(Feature.SHADOW, plain + " Text shadow cannot be stored.");
		m.put(Feature.FONT, plain + " Fonts cannot be stored.");
		m.put(Feature.HOVER_CLICK, plain + " Hover and click events cannot be stored.");
		m.put(Feature.SPRITE, plain + " Sprites cannot be stored.");
		m.put(Feature.KEYBIND, plain + " The keybind is written as its current key name.");
		m.put(Feature.RESOLVED, plain + " Score/selector cannot be stored.");
		m.put(Feature.TRANSLATE, plain + " The translation is written in your current language.");
		m.put(Feature.NEWLINE, plain + " Line breaks are not shown.");
		return new TextCapabilities(target, Set.copyOf(ok), Map.copyOf(m), true, false);
	}

	/** Unsupported features that the given document actually uses. */
	public Set<Feature> usedUnsupported(RichTextDocument doc) {
		Set<Feature> out = EnumSet.noneOf(Feature.class);
		if (supported.size() == Feature.values().length) {
			return out;
		}
		for (RichTextDocument.DocToken t : doc.tokens()) {
			RichTextDocument.TokenStyle st = t.style;
			if (st.bold() || st.italic() || st.underlined() || st.strikethrough() || st.obfuscated()) out.add(Feature.FORMATTING);
			if (st.colorRgb() != null) {
				out.add(Feature.COLOR);
				if (RichTextDocument.exactLegacyColor(st.colorRgb()) == null) out.add(Feature.HEX_COLOR);
			}
			if (!"default".equals(st.shadowMode())) out.add(Feature.SHADOW);
			if (!"minecraft:default".equals(st.fontId())) out.add(Feature.FONT);
			if (st.hasHover() || st.hasClick() || st.hasInsertion()) out.add(Feature.HOVER_CLICK);
			switch (t.kind) {
				case SPRITE, HEAD -> out.add(Feature.SPRITE);
				case KEYBIND -> out.add(Feature.KEYBIND);
				case SCORE, SELECTOR -> out.add(Feature.RESOLVED);
				case TRANSLATABLE -> out.add(Feature.TRANSLATE);
				case CHAR -> {
					if (t.ch == '\n') out.add(Feature.NEWLINE);
				}
			}
		}
		out.removeIf(this::supports);
		return out;
	}

	private static Map<Feature, String> map(Object... kv) {
		Map<Feature, String> m = new EnumMap<>(Feature.class);
		for (int i = 0; i < kv.length; i += 2) {
			m.put((Feature) kv[i], (String) kv[i + 1]);
		}
		return Map.copyOf(m);
	}

	public static String labels(Set<Feature> features) {
		return String.join(", ", features.stream().map(f -> f.label).toList());
	}

	static List<Feature> all() {
		return List.of(Feature.values());
	}
}
