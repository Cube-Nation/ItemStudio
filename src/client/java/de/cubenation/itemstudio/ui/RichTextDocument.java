package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.MiniMessageParser;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.KeybindContents;
import net.minecraft.network.chat.contents.ObjectContents;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.resources.Identifier;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;

/**
 * Token-based WYSIWYG rich-text document model for {@link TextStudioScreen}.
 * Each character, inline Atlas Sprite, or inline Keybind is stored as an individual {@link DocToken}
 * carrying its own {@link TokenStyle}. On export, adjacent character tokens with identical styles
 * are run-merged into minimal Vanilla {@link MutableComponent} trees and clean MiniMessage strings.
 */
public final class RichTextDocument {
	public static final int[] VANILLA_COLORS = {
		0xFFFFFF, 0xAAAAAA, 0x555555, 0x000000,
		0xAA0000, 0xFF5555, 0xFFAA00, 0xFFFF55,
		0x00AA00, 0x55FF55, 0x55FFFF, 0x00AAAA,
		0x5555FF, 0x0000AA, 0xFF55FF, 0xAA00AA
	};

	public static final String[] VANILLA_COLOR_NAMES = {
		"White", "Gray", "Dark Gray", "Black",
		"Dark Red", "Red", "Gold", "Yellow",
		"Dark Green", "Green", "Aqua", "Dark Aqua",
		"Blue", "Dark Blue", "Light Purple", "Dark Purple"
	};

	public static final String[] PRIDE_FLAG_IDS = {
		"pride", "trans", "bi", "pan", "lesbian", "nb", "ace", "gay"
	};

	public static final String[] PRIDE_FLAG_LABELS = {
		"Pride", "Trans", "Bi", "Pan", "Lesbian", "NB", "Ace", "Gay"
	};

	public static final int[][] PRIDE_FLAG_PALETTES = {
		MiniMessageParser.PRIDE_FLAGS.get("pride"), MiniMessageParser.PRIDE_FLAGS.get("trans"), MiniMessageParser.PRIDE_FLAGS.get("bi"),
		MiniMessageParser.PRIDE_FLAGS.get("pan"), MiniMessageParser.PRIDE_FLAGS.get("lesbian"), MiniMessageParser.PRIDE_FLAGS.get("nb"),
		MiniMessageParser.PRIDE_FLAGS.get("ace"), MiniMessageParser.PRIDE_FLAGS.get("gay")
	};

	public static final String[] FONT_IDS = {
		"minecraft:default", "minecraft:uniform", "minecraft:alt", "minecraft:illageralt"
	};

	public static final String[] FONT_LABELS = {
		"Default", "Uniform", "Alt", "Illager"
	};

	/**
	 * Style of one token. {@code hoverMode} says how {@code hoverText} is read: "text" (MiniMessage),
	 * "item" (item string like {@code minecraft:diamond[...] 5}) or "entity" ({@code type|uuid|name}).
	 */
	public record TokenStyle(
		boolean bold,
		boolean italic,
		boolean noItalic,
		boolean underlined,
		boolean strikethrough,
		boolean obfuscated,
		String fontId,
		Integer colorRgb,
		String shadowMode,
		String shadowHex,
		String hoverText,
		String clickAction,
		String clickValue,
		String hoverMode,
		String insertion
	) {
		public static final TokenStyle DEFAULT = new TokenStyle(
			false, false, false, false, false, false,
			"minecraft:default", null, "default", "#FF000000",
			"", "none", "", "text", ""
		);

		public TokenStyle {
			fontId = (fontId == null || fontId.isBlank()) ? "minecraft:default" : fontId;
			shadowMode = (shadowMode == null || shadowMode.isBlank()) ? "default" : shadowMode;
			shadowHex = (shadowHex == null || shadowHex.isBlank()) ? "#FF000000" : shadowHex;
			hoverText = hoverText == null ? "" : hoverText;
			clickAction = (clickAction == null || clickAction.isBlank()) ? "none" : clickAction;
			clickValue = clickValue == null ? "" : clickValue;
			hoverMode = (hoverMode == null || hoverMode.isBlank()) ? "text" : hoverMode;
			insertion = insertion == null ? "" : insertion;
		}

		public TokenStyle withBold(boolean v) {
			return new TokenStyle(v, italic, noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue, hoverMode, insertion);
		}

		public TokenStyle withItalic(boolean v) {
			return new TokenStyle(bold, v, v ? false : noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue, hoverMode, insertion);
		}

		public TokenStyle withNoItalic(boolean v) {
			return new TokenStyle(bold, v ? false : italic, v, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue, hoverMode, insertion);
		}

		public TokenStyle withUnderlined(boolean v) {
			return new TokenStyle(bold, italic, noItalic, v, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue, hoverMode, insertion);
		}

		public TokenStyle withStrikethrough(boolean v) {
			return new TokenStyle(bold, italic, noItalic, underlined, v, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue, hoverMode, insertion);
		}

		public TokenStyle withObfuscated(boolean v) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, v, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue, hoverMode, insertion);
		}

		public TokenStyle withFontId(String v) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, v, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue, hoverMode, insertion);
		}

		public TokenStyle withColorRgb(Integer v) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, fontId, v == null ? null : (v & 0xFFFFFF), shadowMode, shadowHex, hoverText, clickAction, clickValue, hoverMode, insertion);
		}

		public TokenStyle withShadow(String mode, String hex) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, mode, hex, hoverText, clickAction, clickValue, hoverMode, insertion);
		}

		public TokenStyle withHoverText(String text) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, text == null ? "" : text, clickAction, clickValue, "text", insertion);
		}

		public TokenStyle withHover(String mode, String value) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, value == null ? "" : value, clickAction, clickValue, mode, insertion);
		}

		public TokenStyle withClick(String action, String value) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, action == null ? "none" : action, value == null ? "" : value, hoverMode, insertion);
		}

		public TokenStyle withInsertion(String v) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue, hoverMode, v == null ? "" : v);
		}

		/** Removes all visual formatting but keeps hover/click/insertion. */
		public TokenStyle clearedFormatting() {
			return new TokenStyle(false, false, false, false, false, false, "minecraft:default", null, "default", "#FF000000",
				hoverText, clickAction, clickValue, hoverMode, insertion);
		}

		/** Only the visual formatting (no hover/click/insertion). */
		public TokenStyle visualOnly() {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, "", "none", "", "text", "");
		}

		public boolean hasInsertion() {
			return insertion != null && !insertion.isEmpty();
		}

		public boolean hasHover() {
			return hoverText != null && !hoverText.isBlank();
		}

		public boolean hasClick() {
			return clickAction != null && !"none".equals(clickAction) && clickValue != null && !clickValue.isBlank();
		}

		public Style toVanillaStyle() {
			Style s = Style.EMPTY;
			if (italic) {
				s = s.withItalic(true);
			} else if (noItalic) {
				s = s.withItalic(false);
			}
			if (bold) s = s.withBold(true);
			if (underlined) s = s.withUnderlined(true);
			if (strikethrough) s = s.withStrikethrough(true);
			if (obfuscated) s = s.withObfuscated(true);
			if (colorRgb != null) {
				s = s.withColor(textColor(colorRgb & 0xFFFFFF));
			}
			if (fontId != null && !fontId.isBlank() && !"minecraft:default".equals(fontId)) {
				Identifier id = Identifier.tryParse(fontId);
				if (id != null) {
					s = s.withFont(new FontDescription.Resource(id));
				}
			}
			if ("none".equals(shadowMode)) {
				s = s.withoutShadow();
			} else if ("custom".equals(shadowMode)) {
				Integer argb = parseHexArgb(shadowHex);
				if (argb != null) {
					s = s.withShadowColor(argb);
				}
			}
			if (hasHover()) {
				HoverEvent he = buildHoverEvent(hoverMode, hoverText);
				if (he != null) {
					s = s.withHoverEvent(he);
				}
			}
			if (hasInsertion()) {
				s = s.withInsertion(insertion);
			}
			if (hasClick()) {
				ClickEvent ev = buildClickEvent(clickAction, clickValue);
				if (ev != null) {
					s = s.withClickEvent(ev);
				}
			}
			return s;
		}
	}

	public static final class DocToken {
		public enum Kind {
			CHAR,
			SPRITE,
			KEYBIND,
			SCORE,
			SELECTOR,
			TRANSLATABLE,
			/** Player head object: keybind = player name or UUID, extraParam = "false" hides the hat layer, skin = other skin. */
			HEAD
		}

		public final Kind kind;
		public final char ch;
		public String spriteTag;
		public String keybind;
		public String extraParam;
		/** Translation arguments as MiniMessage strings (TRANSLATABLE only). extraParam holds the fallback. */
		public List<String> args = List.of();
		/** HEAD: a skin of its own instead of the player's, as base64 value or as a texture of a resource pack; empty if none. */
		public String skin = "";
		public TokenStyle style;

		private DocToken(Kind kind, char ch, String spriteTag, String keybind, String extraParam, TokenStyle style) {
			this.kind = kind;
			this.ch = ch;
			this.spriteTag = spriteTag;
			this.keybind = keybind;
			this.extraParam = extraParam;
			this.style = style == null ? TokenStyle.DEFAULT : style;
		}

		public static DocToken ofChar(char ch, TokenStyle style) {
			return new DocToken(Kind.CHAR, ch, null, null, null, style);
		}

		/** A sprite or head: the color of the text tints it, white shows it as it is. */
		public boolean picture() {
			return kind == Kind.SPRITE || kind == Kind.HEAD;
		}

		public static DocToken ofSprite(String spriteTag, TokenStyle style) {
			return new DocToken(Kind.SPRITE, '\0', spriteTag, null, null, style);
		}

		public static DocToken ofKeybind(String keybind, TokenStyle style) {
			return new DocToken(Kind.KEYBIND, '\0', null, keybind, null, style);
		}

		public static DocToken ofScore(String target, String objective, TokenStyle style) {
			return new DocToken(Kind.SCORE, '\0', null, target, objective, style);
		}

		public static DocToken ofSelector(String selector, TokenStyle style) {
			return ofSelector(selector, null, style);
		}

		/** @param separator MiniMessage between several names; null for the usual gray comma */
		public static DocToken ofSelector(String selector, String separator, TokenStyle style) {
			return new DocToken(Kind.SELECTOR, '\0', null, selector, separator == null || separator.isEmpty() ? null : separator, style);
		}

		public static DocToken ofTranslatable(String key, TokenStyle style) {
			return new DocToken(Kind.TRANSLATABLE, '\0', null, key, null, style);
		}

		public static DocToken ofTranslatable(String key, String fallback, List<String> args, TokenStyle style) {
			DocToken t = new DocToken(Kind.TRANSLATABLE, '\0', null, key, fallback == null || fallback.isEmpty() ? null : fallback, style);
			t.args = args == null ? List.of() : List.copyOf(args);
			return t;
		}

		public static DocToken ofHead(String player, boolean hat, TokenStyle style) {
			return new DocToken(Kind.HEAD, '\0', null, player, hat ? null : "false", style);
		}

		public static DocToken ofHead(String player, boolean hat, String skin, TokenStyle style) {
			DocToken t = ofHead(player, hat, style);
			t.skin = skin == null ? "" : skin;
			return t;
		}

		public boolean headHat() {
			return !"false".equals(extraParam);
		}

		public DocToken copy() {
			DocToken t = new DocToken(kind, ch, spriteTag, keybind, extraParam, style);
			t.args = args;
			t.skin = skin;
			return t;
		}

		public MutableComponent toSingleComponent() {
			return toSingleComponent(style.toVanillaStyle());
		}

		/** This token's contents with the given style (used when a parent already carries part of the style). */
		public MutableComponent toSingleComponent(Style vanilla) {
			return switch (kind) {
				case CHAR -> Component.literal(String.valueOf(ch)).withStyle(vanilla);
				case SPRITE -> parseSpriteObject(spriteTag).withStyle(vanilla);
				case KEYBIND -> Component.keybind(keybind == null ? "key.jump" : keybind).withStyle(vanilla);
				case SCORE -> {
					String target = keybind == null ? "@s" : keybind, objective = extraParam == null ? "kills" : extraParam;
					// as text, @s would be a player with this name, who has no score
					var parsed = selector(target);
					yield (parsed != null ? Component.score(parsed, objective) : Component.score(target, objective)).withStyle(vanilla);
				}
				case SELECTOR -> {
					String sel = keybind == null ? "@p" : keybind;
					var parsed = selector(sel);
					yield parsed != null
						? Component.selector(parsed, java.util.Optional.ofNullable(extraParam).map(MiniMessageParser::parse)).withStyle(vanilla)
						: Component.literal("[" + sel + "]").withStyle(vanilla);
				}
				case TRANSLATABLE -> {
					String key = keybind == null ? "item.minecraft.diamond" : keybind;
					Object[] parsedArgs = args.stream().map(a -> (Object) MiniMessageParser.parse(a)).toArray();
					yield (extraParam != null
						? Component.translatableWithFallback(key, extraParam, parsedArgs)
						: Component.translatable(key, parsedArgs)).withStyle(vanilla);
				}
				case HEAD -> Component.object(new net.minecraft.network.chat.contents.objects.PlayerSprite(headProfile(keybind, skin), headHat())).withStyle(vanilla);
			};
		}

		/**
		 * Component used for WYSIWYG canvas rendering so unresolved server-side tokens
		 * (Score, Selector) still appear as readable inline chips.
		 */
		public MutableComponent toPreviewComponent() {
			Style vanilla = style.toVanillaStyle();
			return switch (kind) {
				case SCORE -> Component.literal("[" + (keybind == null ? "@s" : keybind) + ":" + (extraParam == null ? "obj" : extraParam) + "]").withStyle(vanilla);
				case SELECTOR -> Component.literal("[" + (keybind == null ? "@p" : keybind) + "]").withStyle(vanilla);
				default -> toSingleComponent();
			};
		}
	}

	/** Whether the server has to fill something in: scores and selectors, also in the arguments of a translation. */
	public boolean needsResolving() {
		return tokens.stream().anyMatch(t -> t.kind == DocToken.Kind.SCORE || t.kind == DocToken.Kind.SELECTOR
			|| t.args.stream().anyMatch(a -> a.contains("<score:") || a.contains("<sel:") || a.contains("<selector:")));
	}

	/** The selector or player name as the game reads it, or null. */
	static net.minecraft.util.CompilableString<net.minecraft.commands.arguments.selector.EntitySelector> selector(String text) {
		return net.minecraft.commands.arguments.selector.EntitySelector.COMPILABLE_CODEC.parse(com.mojang.serialization.JavaOps.INSTANCE, text).result().orElse(null);
	}

	/** For previews: scores and selectors, which only the server can fill in, as the value if the client knows it, or else as what they are. */
	public static Component withPlaceholders(Component text) {
		ComponentContents contents = text.getContents();
		MutableComponent out;
		if (contents instanceof net.minecraft.network.chat.contents.ScoreContents score) {
			out = Component.literal(scorePlaceholder(score.name().map(s -> s.source(), s -> s), score.objective()));
		} else if (contents instanceof net.minecraft.network.chat.contents.SelectorContents selector) {
			String name = viewerName(selector.selector().source());
			out = Component.literal(name != null ? name : "[" + selector.selector().source() + "]");
		} else if (contents instanceof net.minecraft.network.chat.contents.TranslatableContents tr) {
			Object[] args = java.util.Arrays.stream(tr.getArgs()).map(a -> a instanceof Component c ? withPlaceholders(c) : a).toArray();
			out = MutableComponent.create(new net.minecraft.network.chat.contents.TranslatableContents(tr.getKey(), tr.getFallback(), args));
		} else {
			out = MutableComponent.create(contents);
		}
		out.setStyle(text.getStyle());
		text.getSiblings().forEach(s -> out.append(withPlaceholders(s)));
		return out;
	}

	/** The player's own name for a selector that most likely means them, or null. */
	private static String viewerName(String target) {
		var player = net.minecraft.client.Minecraft.getInstance().player;
		return player != null && List.of("@s", "@p", "@a", "@r").contains(target) ? player.getScoreboardName() : null;
	}

	private static String scorePlaceholder(String target, String objective) {
		var level = net.minecraft.client.Minecraft.getInstance().level;
		// servers only tell the objectives that are displayed somewhere
		var known = level == null ? null : level.getScoreboard().getObjective(objective);
		if (known != null) {
			String name = target.equals("*") ? viewerName("@s") : viewerName(target);
			var score = level.getScoreboard().getPlayerScoreInfo(net.minecraft.world.scores.ScoreHolder.forNameOnly(name != null ? name : target), known);
			if (score != null) return String.valueOf(score.value());
		}
		return "[" + objective + "]";
	}

	private record HistorySnapshot(List<DocToken> tokens, int cursor, int selectionAnchor, TokenStyle activeStyle) {
	}

	private static final int MAX_HISTORY = 100;

	private final List<DocToken> tokens = new ArrayList<>();
	private final java.util.ArrayDeque<HistorySnapshot> undoStack = new java.util.ArrayDeque<>();
	private final java.util.ArrayDeque<HistorySnapshot> redoStack = new java.util.ArrayDeque<>();
	private int cursor = 0;
	private int selectionAnchor = -1;
	private TokenStyle activeStyle = TokenStyle.DEFAULT;

	private HistorySnapshot captureSnapshot() {
		List<DocToken> copy = new ArrayList<>(tokens.size());
		for (DocToken t : tokens) {
			copy.add(t.copy());
		}
		return new HistorySnapshot(copy, cursor, selectionAnchor, getActiveStyle());
	}

	private void restoreSnapshot(HistorySnapshot snap) {
		tokens.clear();
		for (DocToken t : snap.tokens()) {
			tokens.add(t.copy());
		}
		cursor = snap.cursor();
		selectionAnchor = snap.selectionAnchor();
		activeStyle = snap.activeStyle();
		clampCursor();
	}

	public void pushUndo() {
		undoStack.push(captureSnapshot());
		while (undoStack.size() > MAX_HISTORY) {
			undoStack.removeLast();
		}
		redoStack.clear();
	}

	public boolean canUndo() {
		return !undoStack.isEmpty();
	}

	public boolean canRedo() {
		return !redoStack.isEmpty();
	}

	public boolean undo() {
		if (undoStack.isEmpty()) return false;
		redoStack.push(captureSnapshot());
		restoreSnapshot(undoStack.pop());
		return true;
	}

	public boolean redo() {
		if (redoStack.isEmpty()) return false;
		undoStack.push(captureSnapshot());
		restoreSnapshot(redoStack.pop());
		return true;
	}

	public RichTextDocument() {
		loadDefaultWelcome();
	}

	/** A new document with the given MiniMessage, without anything to undo. */
	public static RichTextDocument ofMiniMessage(String mini) {
		RichTextDocument doc = ofLegacy("");
		doc.tokens.addAll(parseMiniMessageToTokens(mini));
		doc.cursor = doc.tokens.size();
		return doc;
	}

	/** Shows the MiniMessage of a saved text. Unlike an import it is taken as it is: "[Shop]" and "R&D" are no codes. */
	void openText(String mini) {
		if (mini.indexOf('\u00a7') >= 0 && !looksLikeMiniMessage(mini)) {
			// names of old plugins have their codes in the text
			importLegacyString(mini);
			return;
		}
		tokens.clear();
		tokens.addAll(parseMiniMessageToTokens(mini));
		cursor = tokens.size();
		selectionAnchor = -1;
		syncActiveStyleFromCursor();
	}

	/** A new document with the given text with section-sign codes, without anything to undo. */
	public static RichTextDocument ofLegacy(String text) {
		RichTextDocument doc = new RichTextDocument();
		doc.importLegacyString(text);
		return doc;
	}

	public void loadDefaultWelcome() {
		tokens.clear();
		String welcome = "Hello from Item Studio! ";
		int[] trans = PRIDE_FLAG_PALETTES[1];
		for (int i = 0; i < welcome.length(); i++) {
			float t = welcome.length() <= 1 ? 0f : (float) i / (float) (welcome.length() - 1);
			int rgb = sampleGradient(trans, t);
			tokens.add(DocToken.ofChar(welcome.charAt(i), TokenStyle.DEFAULT.withColorRgb(rgb)));
		}
		tokens.add(DocToken.ofSprite("<sprite:item/diamond>", TokenStyle.DEFAULT));
		cursor = tokens.size();
		selectionAnchor = -1;
		activeStyle = TokenStyle.DEFAULT;
	}

	public List<DocToken> tokens() {
		return tokens;
	}

	/** Whether the text is still the given copy of it. */
	boolean sameTokens(List<DocToken> copy) {
		if (copy.size() != tokens.size()) return false;
		for (int i = 0; i < copy.size(); i++) {
			DocToken a = tokens.get(i), b = copy.get(i);
			if (a.kind != b.kind || a.ch != b.ch || !a.style.equals(b.style) || !Objects.equals(a.spriteTag, b.spriteTag) || !Objects.equals(a.keybind, b.keybind)
				|| !Objects.equals(a.extraParam, b.extraParam) || !a.args.equals(b.args) || !a.skin.equals(b.skin)) return false;
		}
		return true;
	}

	public int size() {
		return tokens.size();
	}

	public int getCursor() {
		clampCursor();
		return cursor;
	}

	public boolean hasSelection() {
		clampCursor();
		return selectionAnchor >= 0 && selectionAnchor != cursor;
	}

	public int getSelectionStart() {
		clampCursor();
		return hasSelection() ? Math.min(cursor, selectionAnchor) : cursor;
	}

	public int getSelectionEnd() {
		clampCursor();
		return hasSelection() ? Math.max(cursor, selectionAnchor) : cursor;
	}

	public int getSelectionLength() {
		return getSelectionEnd() - getSelectionStart();
	}

	public void clearSelection() {
		selectionAnchor = -1;
	}

	public void selectAll() {
		if (tokens.isEmpty()) {
			cursor = 0;
			selectionAnchor = -1;
			return;
		}
		selectionAnchor = 0;
		cursor = tokens.size();
		syncActiveStyleFromCursor();
	}

	public void selectRange(int start, int end) {
		int s = Math.max(0, Math.min(start, tokens.size()));
		int e = Math.max(0, Math.min(end, tokens.size()));
		selectionAnchor = s;
		cursor = e;
		syncActiveStyleFromCursor();
	}

	public void setCursor(int pos, boolean extendSelection) {
		int clamped = Math.max(0, Math.min(pos, tokens.size()));
		// never between the two halves of an emoji
		if (secondHalf(tokens, clamped)) clamped += clamped < cursor ? -1 : 1;
		if (extendSelection) {
			if (selectionAnchor < 0) {
				selectionAnchor = cursor;
			}
		} else {
			selectionAnchor = -1;
		}
		cursor = clamped;
		if (!hasSelection()) {
			syncActiveStyleFromCursor();
		}
	}

	public void moveCursorLeft(boolean shift, boolean byWord) {
		clampCursor();
		if (!shift && hasSelection()) {
			setCursor(getSelectionStart(), false);
			return;
		}
		int target = cursor - 1;
		if (byWord && cursor > 0) {
			target = findWordBoundaryLeft(cursor);
		}
		setCursor(target, shift);
	}

	public void moveCursorRight(boolean shift, boolean byWord) {
		clampCursor();
		if (!shift && hasSelection()) {
			setCursor(getSelectionEnd(), false);
			return;
		}
		int target = cursor + 1;
		if (byWord && cursor < tokens.size()) {
			target = findWordBoundaryRight(cursor);
		}
		setCursor(target, shift);
	}

	public void moveCursorHome(boolean shift) {
		setCursor(0, shift);
	}

	public void moveCursorEnd(boolean shift) {
		setCursor(tokens.size(), shift);
	}

	public void selectWordAt(int tokenIdx) {
		if (tokenIdx < 0 || tokenIdx >= tokens.size()) return;
		DocToken t = tokens.get(tokenIdx);
		if (t.kind != DocToken.Kind.CHAR) {
			selectRange(tokenIdx, tokenIdx + 1);
			return;
		}
		boolean isSpace = Character.isWhitespace(t.ch);
		int start = tokenIdx;
		while (start > 0 && tokens.get(start - 1).kind == DocToken.Kind.CHAR
			&& Character.isWhitespace(tokens.get(start - 1).ch) == isSpace) {
			start--;
		}
		int end = tokenIdx + 1;
		while (end < tokens.size() && tokens.get(end).kind == DocToken.Kind.CHAR
			&& Character.isWhitespace(tokens.get(end).ch) == isSpace) {
			end++;
		}
		selectRange(start, end);
	}

	/** What a click or hover event consists of, null if the text has none. */
	private static List<String> eventOf(TokenStyle s, boolean hover) {
		if (hover) return s.hasHover() ? List.of(s.hoverMode(), s.hoverText()) : null;
		return s.hasClick() || s.hasInsertion() ? List.of(s.hasClick() ? s.clickAction() + "|" + s.clickValue() : "", s.insertion()) : null;
	}

	/** Start and end of the text around a token with the same hover or click event, or null if the token has none. */
	public int[] eventRange(int idx, boolean hover) {
		if (idx < 0 || idx >= tokens.size()) return null;
		List<String> event = eventOf(tokens.get(idx).style, hover);
		if (event == null) return null;
		int from = idx, to = idx + 1;
		while (from > 0 && event.equals(eventOf(tokens.get(from - 1).style, hover))) from--;
		while (to < tokens.size() && event.equals(eventOf(tokens.get(to).style, hover))) to++;
		return new int[] {from, to};
	}

	/** With the cursor inside a text with an event and nothing selected: selects that text, so that its event is edited. */
	public void selectEventAtCursor(boolean hover) {
		if (hasSelection()) return;
		int[] range = eventRange(cursor, hover);
		// at its edges the next typed text is meant
		if (range != null && range[0] < cursor) selectRange(range[0], range[1]);
	}

	public TokenStyle getActiveStyle() {
		return activeStyle == null ? TokenStyle.DEFAULT : activeStyle;
	}

	public TokenStyle getToolbarStyle() {
		clampCursor();
		if (hasSelection()) {
			int start = getSelectionStart();
			if (start >= 0 && start < tokens.size()) {
				// the text counts, pictures have a color of their own
				for (DocToken t : tokens.subList(start, Math.min(getSelectionEnd(), tokens.size()))) if (!t.picture()) return t.style;
				return tokens.get(start).style;
			}
		}
		return getActiveStyle();
	}

	public void insertChar(char c) {
		clampCursor();
		pushUndo();
		deleteSelectionInternal();
		clampCursor();
		tokens.add(cursor, DocToken.ofChar(c, getActiveStyle()));
		cursor++;
	}

	public void insertPlainText(String text) {
		if (text == null || text.isEmpty()) return;
		clampCursor();
		pushUndo();
		deleteSelectionInternal();
		clampCursor();
		TokenStyle style = getActiveStyle();
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '\r') continue;
			tokens.add(cursor++, DocToken.ofChar(c, style));
		}
	}

	/** @param color the one that shows the picture as it is */
	public void insertSprite(String spriteTag, Integer color) {
		if (spriteTag == null || spriteTag.isBlank()) return;
		pushUndo();
		deleteSelectionInternal();
		tokens.add(cursor, DocToken.ofSprite(spriteTag, getActiveStyle().withColorRgb(color)));
		cursor++;
	}

	public void insertKeybind(String keybind) {
		if (keybind == null || keybind.isBlank()) return;
		pushUndo();
		deleteSelectionInternal();
		tokens.add(cursor, DocToken.ofKeybind(keybind.trim(), getActiveStyle()));
		cursor++;
	}

	public void insertScore(String target, String objective) {
		if (target == null || target.isBlank() || objective == null || objective.isBlank()) return;
		pushUndo();
		deleteSelectionInternal();
		tokens.add(cursor, DocToken.ofScore(target.trim(), objective.trim(), getActiveStyle()));
		cursor++;
	}

	public void insertSelector(String selector, String separator) {
		if (selector == null || selector.isBlank()) return;
		pushUndo();
		deleteSelectionInternal();
		tokens.add(cursor, DocToken.ofSelector(selector.trim(), separator, getActiveStyle()));
		cursor++;
	}

	public void insertTranslatable(String key, String fallback, List<String> args) {
		if (key == null || key.isBlank()) return;
		pushUndo();
		deleteSelectionInternal();
		tokens.add(cursor, DocToken.ofTranslatable(key.trim(), fallback, args, getActiveStyle()));
		cursor++;
	}

	/** @param color the one that shows the picture as it is */
	public void insertHead(String player, boolean hat, String skin, Integer color) {
		if (player == null || player.isBlank() && skin.isEmpty()) return;
		pushUndo();
		deleteSelectionInternal();
		tokens.add(cursor, DocToken.ofHead(player.trim(), hat, skin, getActiveStyle().withColorRgb(color)));
		cursor++;
	}

	/** Replaces a non-text token in place (used by "Edit…" on heads and translations). */
	public void replaceToken(int idx, DocToken replacement) {
		if (idx < 0 || idx >= tokens.size() || replacement == null) return;
		pushUndo();
		replacement.style = tokens.get(idx).style;
		tokens.set(idx, replacement);
	}

	/** Inserts MiniMessage at the cursor (templates). */
	public void insertMiniMessage(String mini) {
		if (mini == null || mini.isEmpty()) return;
		pushUndo();
		deleteSelectionInternal();
		List<DocToken> parsed = parseMiniMessageToTokens(mini);
		tokens.addAll(cursor, parsed);
		cursor += parsed.size();
		syncActiveStyleFromCursor();
	}

	/** Replaces the whole document with MiniMessage (undoable). */
	public void loadMiniMessage(String mini) {
		pushUndo();
		tokens.clear();
		tokens.addAll(parseMiniMessageToTokens(mini == null ? "" : mini));
		cursor = tokens.size();
		selectionAnchor = -1;
		syncActiveStyleFromCursor();
	}

	public void insertTranslatable(String key) {
		if (key == null || key.isBlank()) return;
		pushUndo();
		deleteSelectionInternal();
		tokens.add(cursor, DocToken.ofTranslatable(key.trim(), getActiveStyle()));
		cursor++;
	}

	private boolean deleteSelectionInternal() {
		if (!hasSelection()) return false;
		int start = getSelectionStart();
		int end = getSelectionEnd();
		tokens.subList(start, end).clear();
		cursor = start;
		selectionAnchor = -1;
		syncActiveStyleFromCursor();
		return true;
	}

	public boolean deleteSelection() {
		if (!hasSelection()) return false;
		pushUndo();
		return deleteSelectionInternal();
	}

	public void backspace() {
		if (hasSelection()) {
			deleteSelection();
			return;
		}
		clampCursor();
		if (cursor > 0) {
			pushUndo();
			boolean emoji = secondHalf(tokens, cursor - 1);
			tokens.remove(--cursor);
			if (emoji) tokens.remove(--cursor);
			syncActiveStyleFromCursor();
		}
	}

	public void deleteForward() {
		if (hasSelection()) {
			deleteSelection();
			return;
		}
		clampCursor();
		if (cursor < tokens.size()) {
			pushUndo();
			if (secondHalf(tokens, cursor + 1)) tokens.remove(cursor);
			tokens.remove(cursor);
			syncActiveStyleFromCursor();
		}
	}

	private boolean isBreak(int idx) {
		DocToken t = tokens.get(idx);
		return t.kind == DocToken.Kind.CHAR && t.ch == '\n';
	}

	private int lineStart(int pos) {
		while (pos > 0 && !isBreak(pos - 1)) pos--;
		return pos;
	}

	private int lineEnd(int pos) {
		while (pos < tokens.size() && !isBreak(pos)) pos++;
		return pos;
	}

	/** First token and end of the lines with the cursor or the selection, without the line break behind them. */
	private int[] currentLines() {
		int from = getSelectionStart(), to = getSelectionEnd();
		// a selection that ends at the start of a line doesn't mean that line
		if (to > from && isBreak(to - 1)) to--;
		return new int[]{lineStart(from), lineEnd(to)};
	}

	public boolean canMoveLines(int dir) {
		int[] cur = currentLines();
		return dir < 0 ? cur[0] > 0 : cur[1] < tokens.size();
	}

	/** Swaps the lines with the cursor or the selection with the line above (-1) or below (1); cursor and selection go with them. */
	public boolean moveLines(int dir) {
		if (!canMoveLines(dir)) return false;
		pushUndo();
		int[] cur = currentLines();
		int from = dir < 0 ? lineStart(cur[0] - 1) : cur[0];
		int to = dir < 0 ? cur[1] : lineEnd(cur[1] + 1);
		// the line break between the two parts
		int middle = dir < 0 ? cur[0] - 1 : cur[1];
		List<DocToken> moved = new ArrayList<>(tokens.subList(middle + 1, to));
		moved.add(tokens.get(middle));
		moved.addAll(tokens.subList(from, middle));
		for (int i = 0; i < moved.size(); i++) tokens.set(from + i, moved.get(i));
		int by = dir < 0 ? from - cur[0] : to - cur[1];
		cursor += by;
		if (selectionAnchor >= 0) selectionAnchor += by;
		clampCursor();
		return true;
	}

	/** Deletes the rest of the word before (-1) or behind (1) the cursor; a line break is only deleted on its own. */
	public void deleteWord(int dir) {
		clampCursor();
		if (deleteSelection() || (dir < 0 ? cursor == 0 : cursor == tokens.size())) return;
		pushUndo();
		int from = cursor, to = cursor;
		if (dir < 0) from = isBreak(cursor - 1) ? cursor - 1 : Math.max(lineStart(cursor), findWordBoundaryLeft(cursor));
		else to = isBreak(cursor) ? cursor + 1 : Math.min(lineEnd(cursor), findWordBoundaryRight(cursor));
		tokens.subList(from, to).clear();
		cursor = from;
		syncActiveStyleFromCursor();
	}

	/** Puts a copy of the selection behind it and selects that, or a copy of the line below it if nothing is selected. */
	public void duplicate() {
		pushUndo();
		clampCursor();
		List<DocToken> copy = new ArrayList<>();
		if (hasSelection()) {
			int from = getSelectionStart(), to = getSelectionEnd();
			for (DocToken t : tokens.subList(from, to)) copy.add(t.copy());
			tokens.addAll(to, copy);
			selectRange(to, to + copy.size());
			return;
		}
		int end = lineEnd(cursor);
		copy.add(DocToken.ofChar('\n', getActiveStyle()));
		for (DocToken t : tokens.subList(lineStart(cursor), end)) copy.add(t.copy());
		tokens.addAll(end, copy);
		cursor += copy.size();
	}

	private boolean inWord(int idx) {
		DocToken t = tokens.get(idx);
		return t.kind != DocToken.Kind.CHAR || !Character.isWhitespace(t.ch);
	}

	/** Selects the word, then the line, then everything. */
	public void extendSelection() {
		int from = getSelectionStart(), to = getSelectionEnd();
		int a = from, b = to;
		while (a > 0 && inWord(a - 1)) a--;
		while (b < tokens.size() && inWord(b)) b++;
		if (a == from && b == to) {
			a = lineStart(from);
			b = lineEnd(to);
		}
		if (a == from && b == to) selectAll();
		else selectRange(a, b);
	}

	/** The line that was copied or cut as a whole last, and how it is written in the clipboard. */
	private static List<DocToken> copiedLine;
	private static String copiedLineText;

	/** For the clipboard: the line with the cursor, which {@link #pasteFromClipboard} then puts above another line. "" if it is empty. */
	public String copyLine() {
		int from = lineStart(getSelectionStart()), to = lineEnd(from);
		if (from == to) return "";
		copiedLine = new ArrayList<>();
		for (DocToken t : tokens.subList(from, to)) copiedLine.add(t.copy());
		copiedLineText = toMiniMessageRange(from, to);
		copiedText = null;
		return copiedLineText;
	}

	public void deleteLine() {
		if (tokens.isEmpty()) return;
		pushUndo();
		int from = lineStart(getSelectionStart()), to = lineEnd(from);
		if (to < tokens.size()) to++;
		else if (from > 0) from--;
		tokens.subList(from, to).clear();
		cursor = from;
		selectionAnchor = -1;
		syncActiveStyleFromCursor();
	}

	public void deleteTokenAt(int idx) {
		if (idx < 0 || idx >= tokens.size()) return;
		pushUndo();
		tokens.remove(idx);
		if (cursor > idx) cursor--;
		selectionAnchor = -1;
		clampCursor();
		syncActiveStyleFromCursor();
	}

	public void applyStyle(UnaryOperator<TokenStyle> mutator) {
		if (mutator == null) return;
		if (hasSelection()) {
			pushUndo();
			int start = getSelectionStart();
			int end = getSelectionEnd();
			for (int i = start; i < end; i++) {
				DocToken tok = tokens.get(i);
				tok.style = mutator.apply(tok.style);
			}
			activeStyle = tokens.get(start).style;
		} else {
			activeStyle = mutator.apply(getActiveStyle());
		}
	}

	/** Whether only sprites and heads are selected. */
	public boolean onlyPicturesSelected() {
		return hasSelection() && tokens.subList(getSelectionStart(), getSelectionEnd()).stream().allMatch(DocToken::picture);
	}

	/** Colors the selected text. Pictures in it stay as they are; they are only tinted if nothing else is selected. */
	public void applyColor(Integer rgb) {
		if (!hasSelection() || onlyPicturesSelected()) {
			applyStyle(s -> s.withColorRgb(rgb));
			return;
		}
		pushUndo();
		for (DocToken t : tokens.subList(getSelectionStart(), getSelectionEnd())) if (!t.picture()) t.style = t.style.withColorRgb(rgb);
		activeStyle = getToolbarStyle();
	}

	/** @param pictureColor the one that shows pictures as they are */
	public void clearFormatting(Integer pictureColor) {
		applyStyle(TokenStyle::clearedFormatting);
		if (!hasSelection()) return;
		for (DocToken t : tokens.subList(getSelectionStart(), getSelectionEnd())) if (t.picture()) t.style = t.style.withColorRgb(pictureColor);
		activeStyle = getToolbarStyle();
	}

	public void applyStyleToToken(int idx, UnaryOperator<TokenStyle> mutator) {
		if (idx < 0 || idx >= tokens.size() || mutator == null) return;
		pushUndo();
		DocToken tok = tokens.get(idx);
		tok.style = mutator.apply(tok.style);
		activeStyle = tok.style;
	}

	/**
	 * Applies an interpolated per-character hex color gradient (or rainbow) across the selected range.
	 * Returns true if applied to a selection, false if there was no selection.
	 */
	public boolean applyGradientToSelection(int[] palette, boolean rainbow) {
		return applyGradientToSelection(palette, rainbow, false);
	}

	/** @param oklab interpolate in OKLab (perceptually even) instead of RGB */
	public boolean applyGradientToSelection(int[] palette, boolean rainbow, boolean oklab) {
		if (!hasSelection()) {
			if (rainbow) {
				activeStyle = getActiveStyle().withColorRgb(rainbow(0, 1, 0));
			} else if (palette != null && palette.length > 0) {
				activeStyle = getActiveStyle().withColorRgb(palette[0]);
			}
			return false;
		}
		return colorSelection(palette, rainbow, oklab, TokenStyle::withColorRgb);
	}

	/**
	 * Applies an interpolated per-character ARGB shadow_color gradient (or rainbow) across the selected range.
	 */
	public boolean applyShadowGradientToSelection(int[] palette, boolean rainbow) {
		return applyShadowGradientToSelection(palette, rainbow, false);
	}

	public boolean applyShadowGradientToSelection(int[] palette, boolean rainbow, boolean oklab) {
		if (!hasSelection()) {
			int rgb = rainbow ? rainbow(0, 1, 0) : (palette != null && palette.length > 0 ? palette[0] : 0x000000);
			activeStyle = getActiveStyle().withShadow("custom", String.format("#FF%06X", rgb & 0xFFFFFF));
			return false;
		}
		return colorSelection(palette, rainbow, oklab, (style, rgb) -> style.withShadow("custom", String.format("#FF%06X", rgb & 0xFFFFFF)));
	}

	/** An emoji is two chars that must keep the same style; true for the second of them. */
	static boolean secondHalf(List<DocToken> list, int i) {
		return i > 0 && i < list.size() && list.get(i).kind == DocToken.Kind.CHAR && Character.isLowSurrogate(list.get(i).ch)
			&& list.get(i - 1).kind == DocToken.Kind.CHAR && Character.isHighSurrogate(list.get(i - 1).ch);
	}

	/** Gives every selected character its color of the gradient. @return false if the selection has no characters */
	private boolean colorSelection(int[] palette, boolean rainbow, boolean oklab, BiFunction<TokenStyle, Integer, TokenStyle> apply) {
		pushUndo();
		int start = getSelectionStart();
		int end = getSelectionEnd();
		List<DocToken> charTokens = new ArrayList<>();
		for (int i = start; i < end; i++) {
			DocToken t = tokens.get(i);
			// line breaks count as well, as in the gradients of MiniMessage
			if (t.kind == DocToken.Kind.CHAR && !secondHalf(tokens, i)) {
				charTokens.add(t);
			}
		}
		int n = charTokens.size();
		if (n == 0) return false;
		for (int i = 0; i < n; i++) {
			float frac = n <= 1 ? 0f : (float) i / (float) (n - 1);
			int rgb = rainbow ? rainbow(i, n, 0) : ColorMath.sampleGradient(palette, frac, oklab);
			DocToken tok = charTokens.get(i);
			tok.style = apply.apply(tok.style, rgb);
		}
		for (int i = start + 1; i < end; i++) if (secondHalf(tokens, i)) tokens.get(i).style = tokens.get(i - 1).style;
		activeStyle = charTokens.get(n - 1).style;
		return true;
	}

	/** The text as a component, what neighbours share written only once. */
	public MutableComponent toComponent() {
		return TextExport.component(tokens);
	}

	// ---------------------------------------------------------------- legacy § strings (plain text fields)

	/** The 16 legacy chat colors: code char and RGB (ChatFormatting no longer exposes them in 26.x). */
	private static final char[] LEGACY_CODES = "0123456789abcdef".toCharArray();
	private static final int[] LEGACY_RGB = {
		0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
		0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

	/** Legacy color code char with exactly this RGB, or null. */
	public static Character exactLegacyColor(int rgb) {
		for (int i = 0; i < LEGACY_RGB.length; i++) {
			if (LEGACY_RGB[i] == (rgb & 0xFFFFFF)) return LEGACY_CODES[i];
		}
		return null;
	}

	private static final String[] CHAT_COLOR_NAMES = {"black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray",
		"dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white"};

	/** The name of a chat color with exactly this RGB, or null. */
	static String chatColorName(int rgb) {
		for (int i = 0; i < LEGACY_RGB.length; i++) if (LEGACY_RGB[i] == rgb) return CHAT_COLOR_NAMES[i];
		return null;
	}

	/** A color the game saves with its name if that is shorter than the number. */
	private static TextColor textColor(int rgb) {
		// in SNBT only the number needs quotes
		String name = chatColorName(rgb);
		return name == null || name.length() > 9 ? TextColor.fromRgb(rgb) : TextColor.parseColor(name).result().orElseGet(() -> TextColor.fromRgb(rgb));
	}

	/** The color of the {@code i}th of {@code n} characters in {@code <rainbow>}, as servers write it. */
	public static int rainbow(int i, int n, float phase) {
		float hue = ((float) i / n + phase) % 1f;
		return hsvToRgb(hue < 0 ? hue + 1 : hue, 1f, 1f);
	}

	/** Code char of the nearest of the 16 legacy chat colors (RGB distance). */
	public static char nearestLegacyColor(int rgb) {
		int best = 15;
		long bestD = Long.MAX_VALUE;
		for (int i = 0; i < LEGACY_RGB.length; i++) {
			int c = LEGACY_RGB[i];
			long dr = ((c >> 16) & 0xFF) - ((rgb >> 16) & 0xFF);
			long dg = ((c >> 8) & 0xFF) - ((rgb >> 8) & 0xFF);
			long db = (c & 0xFF) - (rgb & 0xFF);
			long d = dr * dr + dg * dg + db * db;
			if (d < bestD) {
				bestD = d;
				best = i;
			}
		}
		return LEGACY_CODES[best];
	}

	/** The text with section-sign codes: colors rounded to the 16 of the chat, objects as what they show. */
	public String toLegacyString() {
		return toLegacyString('\u00a7', false);
	}

	/** @param hex other colors as {@code &#RRGGBB}, as most plugins read them, instead of rounding them */
	public String toLegacyString(char prefix, boolean hex) {
		return TextExport.codes(tokens, prefix, hex);
	}

	/** True if the text contains at least one valid legacy code with § or & (incl. hex forms). */
	public static boolean looksLikeLegacy(String raw) {
		if (raw == null) return false;
		for (int i = 0; i + 1 < raw.length(); i++) {
			char c = raw.charAt(i);
			if ((c == '\u00a7' || c == '&') && legacyCodeLength(raw, i) > 0) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Length of the legacy code starting at {@code i} (prefix included), or 0 if there is none:
	 * {@code &a} (2), {@code &#RRGGBB} (8), Bungee {@code &x&R&R&G&G&B&B} (14).
	 */
	private static int legacyCodeLength(String raw, int i) {
		char prefix = raw.charAt(i);
		if (i + 1 >= raw.length()) return 0;
		char code = Character.toLowerCase(raw.charAt(i + 1));
		if (code == '#' && i + 8 <= raw.length() && isHex(raw.substring(i + 2, i + 8))) {
			return 8;
		}
		if (code == 'x' && i + 14 <= raw.length()) {
			boolean ok = true;
			for (int k = 0; k < 6 && ok; k++) {
				ok = raw.charAt(i + 2 + k * 2) == prefix && isHex(String.valueOf(raw.charAt(i + 3 + k * 2)));
			}
			if (ok) return 14;
		}
		return "0123456789abcdefklmnor".indexOf(code) >= 0 ? 2 : 0;
	}

	private static boolean isHex(String s) {
		for (int i = 0; i < s.length(); i++) {
			if (Character.digit(s.charAt(i), 16) < 0) return false;
		}
		return !s.isEmpty();
	}

	/** Parses a string with legacy § or & codes into tokens. Text that is not a valid code stays literal. */
	public static List<DocToken> parseLegacyToTokens(String raw) {
		List<DocToken> out = new ArrayList<>();
		if (raw == null) return out;
		TokenStyle st = TokenStyle.DEFAULT;
		int i = 0;
		while (i < raw.length()) {
			char c = raw.charAt(i);
			int len = (c == '\u00a7' || c == '&') ? legacyCodeLength(raw, i) : 0;
			if (len == 8) {
				st = TokenStyle.DEFAULT.withColorRgb(Integer.parseInt(raw.substring(i + 2, i + 8), 16));
			} else if (len == 14) {
				StringBuilder hexDigits = new StringBuilder();
				for (int k = 0; k < 6; k++) hexDigits.append(raw.charAt(i + 3 + k * 2));
				st = TokenStyle.DEFAULT.withColorRgb(Integer.parseInt(hexDigits.toString(), 16));
			} else if (len == 2) {
				char code = Character.toLowerCase(raw.charAt(i + 1));
				int colorIdx = new String(LEGACY_CODES).indexOf(code);
				if (colorIdx >= 0) {
					st = TokenStyle.DEFAULT.withColorRgb(LEGACY_RGB[colorIdx]);
				} else {
					st = switch (code) {
						case 'r' -> TokenStyle.DEFAULT;
						case 'l' -> st.withBold(true);
						case 'o' -> st.withItalic(true);
						case 'n' -> st.withUnderlined(true);
						case 'm' -> st.withStrikethrough(true);
						case 'k' -> st.withObfuscated(true);
						default -> st;
					};
				}
			} else {
				if (c != '\r') out.add(DocToken.ofChar(c, st));
				i++;
				continue;
			}
			i += len;
		}
		return out;
	}

	/** Replaces the document with a plain string that may contain legacy § or & codes. */
	public void importLegacyString(String raw) {
		tokens.clear();
		tokens.addAll(parseLegacyToTokens(raw));
		cursor = tokens.size();
		selectionAnchor = -1;
	}

	/** MiniMessage that gives exactly this text again. For others, {@link TextExport#miniMessage} can be shorter. */
	public String toMiniMessage() {
		return TextExport.exactMiniMessage(tokens);
	}

	public String toMiniMessageRange(int start, int end) {
		return TextExport.exactMiniMessage(tokens.subList(start, end));
	}

	public String getSelectedMiniMessage() {
		if (!hasSelection()) return "";
		return toMiniMessageRange(getSelectionStart(), getSelectionEnd());
	}

	/** The selected text that was copied last and how it is written in the clipboard: pasted here again, nothing of it is taken for a code. */
	private static List<DocToken> copied;
	private static String copiedText;

	/** The selection as MiniMessage for the clipboard. */
	public String copySelection() {
		copied = new ArrayList<>();
		for (DocToken t : tokens.subList(getSelectionStart(), getSelectionEnd())) copied.add(t.copy());
		copiedText = getSelectedMiniMessage();
		copiedLineText = null;
		return copiedText;
	}

	public void pasteFromClipboard(String clip) {
		if (clip == null || clip.isEmpty()) return;
		if (clip.equals(copiedText)) {
			if (!deleteSelection()) pushUndo();
			for (DocToken t : copied) tokens.add(cursor++, t.copy());
			syncActiveStyleFromCursor();
			return;
		}
		if (!hasSelection() && clip.equals(copiedLineText)) {
			pushUndo();
			int start = lineStart(getSelectionStart());
			List<DocToken> line = new ArrayList<>();
			for (DocToken t : copiedLine) line.add(t.copy());
			line.add(DocToken.ofChar('\n', TokenStyle.DEFAULT));
			tokens.addAll(start, line);
			cursor += line.size();
			return;
		}
		// plain text takes its own undo step
		boolean mini = looksLikeMiniMessage(clip), styled = mini || looksLikeLegacy(clip);
		if (!deleteSelection() && styled) pushUndo();
		if (!mini && styled) {
			List<DocToken> parsed = parseLegacyToTokens(clip);
			tokens.addAll(cursor, parsed);
			cursor += parsed.size();
			syncActiveStyleFromCursor();
			return;
		}
		if (mini) {
			List<DocToken> parsed = parseMiniMessageToTokens(clip);
			if (!parsed.isEmpty()) {
				tokens.addAll(cursor, parsed);
				cursor += parsed.size();
				syncActiveStyleFromCursor();
				return;
			}
		}
		insertPlainText(clip);
	}

	private static final java.util.regex.Pattern TEXT_COMMAND = java.util.regex.Pattern.compile(
		"\\s*/(?:minecraft:)?(?:tellraw\\s+\\S+|title\\s+\\S+\\s+(?:title|subtitle|actionbar))\\s+(.*)", java.util.regex.Pattern.DOTALL);

	/** With tags, or with a backslash that MiniMessage writes before a character that would start one. */
	private static boolean looksLikeMiniMessage(String s) {
		return s.contains("<") && s.contains(">") || s.contains("\\<") || s.contains("\\\\");
	}

	public void importFromClipboard(String raw) {
		if (raw == null || raw.isBlank()) return;
		// spaces belong to the text, a line break at the end usually only to the file it was copied from
		String text = raw.replaceAll("[\r\n]+$", "");
		var command = TEXT_COMMAND.matcher(text);
		if (command.matches()) text = command.group(1);
		tokens.clear();
		List<DocToken> json = parseJsonToTokens(text.trim());
		if (json != null) {
			tokens.addAll(json);
		} else if (looksLikeMiniMessage(text)) {
			tokens.addAll(parseMiniMessageToTokens(text));
		} else if (looksLikeLegacy(text)) {
			tokens.addAll(parseLegacyToTokens(text));
		} else {
			for (int i = 0; i < text.length(); i++) {
				char c = text.charAt(i);
				if (c != '\r') {
					tokens.add(DocToken.ofChar(c, TokenStyle.DEFAULT));
				}
			}
		}
		cursor = tokens.size();
		selectionAnchor = -1;
		syncActiveStyleFromCursor();
	}

	/**
	 * Serializes item text (custom_name / lore line) to MiniMessage while keeping colors and formatting.
	 * Explicit italic:false is dropped because "Apply to Item" re-adds it once at the root.
	 */
	public static String itemComponentToMiniMessage(Component comp) {
		return componentToMiniMessage(comp, false);
	}

	/** {@code keepNoItalic}: explicit italic:false is written too, for text that is stored exactly as typed. */
	public static String componentToMiniMessage(Component comp, boolean keepNoItalic) {
		if (comp == null) return "";
		RichTextDocument doc = new RichTextDocument();
		doc.tokens.clear(); // the constructor loads the welcome sample text
		flattenComponent(comp, Style.EMPTY, doc.tokens);
		for (DocToken tok : doc.tokens) {
			if (tok.style.noItalic() && !keepNoItalic) {
				tok.style = tok.style.withNoItalic(false);
			}
		}
		return doc.toMiniMessage();
	}

	/** Parses a text component in JSON or SNBT ({...}, [...] or "...") if the input is one; null otherwise. */
	private static List<DocToken> parseJsonToTokens(String input) {
		// a list starts with a quote or bracket, or with a word in SNBT if something styled follows: "[Shop]" is just text
		if (!input.matches("(?s)[{\"'].*|\\[\\s*[{\"'\\[].*|\\[\\s*[A-Za-z_][\\w.+-]*\\s*,\\s*[{\\[].*")) return null;
		Component text = null;
		// SNBT first, as commands read JSON as well: it keeps the kind of numbers in the data of a custom click
		try {
			var tag = net.minecraft.nbt.TagParser.parseCompoundFully("{v:" + input + "}");
			if (tag.size() == 1) text = decodeText(net.minecraft.nbt.NbtOps.INSTANCE, tag.get("v"));
		} catch (Exception e) {
			// not SNBT
		}
		if (text == null) {
			try {
				var reader = new com.google.gson.stream.JsonReader(new java.io.StringReader(input));
				var json = new com.google.gson.Gson().getAdapter(com.google.gson.JsonElement.class).read(reader);
				if (reader.peek() == com.google.gson.stream.JsonToken.END_DOCUMENT) text = decodeText(com.mojang.serialization.JsonOps.INSTANCE, json);
			} catch (Exception e) {
				// not JSON either
			}
		}
		if (text == null) return null;
		List<DocToken> out = new ArrayList<>();
		flattenComponent(text, Style.EMPTY, out);
		return out;
	}

	private static <T> Component decodeText(com.mojang.serialization.DynamicOps<T> ops, T value) {
		var reg = registries();
		return net.minecraft.network.chat.ComponentSerialization.CODEC.parse(reg != null ? reg.createSerializationContext(ops) : ops, value).result().orElse(null);
	}

	private static List<DocToken> parseMiniMessageToTokens(String input) {
		Component parsed = MiniMessageParser.parse(input);
		List<DocToken> out = new ArrayList<>();
		flattenComponent(parsed, Style.EMPTY, out);
		return out;
	}

	private static void flattenComponent(Component comp, Style inherited, List<DocToken> out) {
		Style effective = comp.getStyle().applyTo(inherited);
		TokenStyle ts = fromVanillaStyle(effective);
		ComponentContents contents = comp.getContents();

		if (contents instanceof PlainTextContents plain) {
			String text = plain.text();
			for (int i = 0; i < text.length(); i++) {
				char c = text.charAt(i);
				if (c != '\r') {
					out.add(DocToken.ofChar(c, ts));
				}
			}
		} else if (contents instanceof KeybindContents kb) {
			out.add(DocToken.ofKeybind(kb.getName(), ts));
		} else if (contents instanceof ObjectContents obj && obj.contents() instanceof AtlasSprite sprite) {
			out.add(DocToken.ofSprite(buildSpriteTag(sprite.atlas(), sprite.sprite()), ts));
		} else if (contents instanceof ObjectContents obj && obj.contents() instanceof net.minecraft.network.chat.contents.objects.PlayerSprite head) {
			var id = head.player().partialProfile().id();
			String who = head.player().name().orElseGet(() -> id == null || id.equals(net.minecraft.util.Util.NIL_UUID) ? "" : id.toString());
			out.add(DocToken.ofHead(who, head.hat(), skinOf(head.player()), ts));
		} else if (contents instanceof net.minecraft.network.chat.contents.TranslatableContents tr) {
			List<String> args = new ArrayList<>();
			for (Object a : tr.getArgs()) {
				args.add(a instanceof Component c ? componentToMiniMessage(c, true) : escapeMiniMessage(String.valueOf(a)));
			}
			out.add(DocToken.ofTranslatable(tr.getKey(), tr.getFallback(), args, ts));
		} else if (contents instanceof net.minecraft.network.chat.contents.ScoreContents sc) {
			String name = sc.name().map(cs -> cs.source(), str -> str);
			out.add(DocToken.ofScore(name, sc.objective(), ts));
		} else if (contents instanceof net.minecraft.network.chat.contents.SelectorContents sel) {
			out.add(DocToken.ofSelector(sel.selector().source(), sel.separator().map(s -> componentToMiniMessage(s, true)).orElse(null), ts));
		}

		for (Component sib : comp.getSiblings()) {
			flattenComponent(sib, effective, out);
		}
	}

	private static TokenStyle fromVanillaStyle(Style s) {
		boolean bold = s.isBold();
		boolean italic = s.isItalic();
		// Only treat as "no italic" when the style explicitly sets italic:false (not merely unset).
		boolean noItalic = !italic && !s.equals(s.withItalic(null));
		boolean underlined = s.isUnderlined();
		boolean strikethrough = s.isStrikethrough();
		boolean obfuscated = s.isObfuscated();

		String fontId = "minecraft:default";
		FontDescription fd = s.getFont();
		if (fd instanceof FontDescription.Resource res) {
			fontId = res.id().toString();
		}

		Integer colorRgb = s.getColor() != null ? (s.getColor().getValue() & 0xFFFFFF) : null;

		String shadowMode = "default";
		String shadowHex = "#FF000000";
		Integer sh = s.getShadowColor();
		if (sh != null) {
			if (sh == 0) {
				shadowMode = "none";
			} else {
				shadowMode = "custom";
				shadowHex = String.format("#%08X", sh);
			}
		}

		String hoverText = "";
		String hoverMode = "text";
		HoverEvent he = s.getHoverEvent();
		if (he instanceof HoverEvent.ShowText showText) {
			hoverText = componentToMiniMessage(showText.value(), true);
		} else if (he instanceof HoverEvent.ShowItem showItem) {
			hoverMode = "item";
			hoverText = itemTemplateToString(showItem.item());
		} else if (he instanceof HoverEvent.ShowEntity showEntity) {
			hoverMode = "entity";
			var info = showEntity.entity();
			hoverText = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(info.type) + "|" + info.uuid
				+ "|" + info.name.map(n -> componentToMiniMessage(n, true)).orElse("");
		}

		String clickAction = "none";
		String clickValue = "";
		ClickEvent ce = s.getClickEvent();
		if (ce instanceof ClickEvent.RunCommand rc) {
			clickAction = "run_command";
			clickValue = rc.command();
		} else if (ce instanceof ClickEvent.SuggestCommand sc) {
			clickAction = "suggest_command";
			clickValue = sc.command();
		} else if (ce instanceof ClickEvent.CopyToClipboard cc) {
			clickAction = "copy_to_clipboard";
			clickValue = cc.value();
		} else if (ce instanceof ClickEvent.OpenUrl ou) {
			clickAction = "open_url";
			clickValue = ou.uri().toString();
		} else if (ce instanceof ClickEvent.ChangePage cp) {
			clickAction = "change_page";
			clickValue = String.valueOf(cp.page());
		} else if (ce instanceof ClickEvent.ShowDialog sd) {
			clickAction = "show_dialog";
			clickValue = sd.dialog().unwrapKey().map(k -> k.identifier().toString()).orElse("");
		} else if (ce instanceof ClickEvent.Custom cu) {
			clickAction = "custom";
			clickValue = cu.id() + cu.payload().map(t -> "|" + t).orElse("");
		}

		return new TokenStyle(
			bold, italic, noItalic, underlined, strikethrough, obfuscated,
			fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue, hoverMode, s.getInsertion()
		);
	}

	static String escapeMiniMessage(String text) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			// a backslash only needs another one where it would escape what follows; at the end that can be a tag
			if (c == '<' || c == '\\' && (i + 1 == text.length() || text.charAt(i + 1) == '<' || text.charAt(i + 1) == '\\')) sb.append('\\');
			sb.append(c);
		}
		return sb.toString();
	}

	private void clampCursor() {
		cursor = Math.max(0, Math.min(cursor, tokens.size()));
		if (selectionAnchor > tokens.size()) {
			selectionAnchor = tokens.size();
		}
	}

	private void syncActiveStyleFromCursor() {
		if (tokens.isEmpty()) return;
		int at = cursor > 0 && cursor - 1 < tokens.size() ? cursor - 1 : cursor;
		if (at >= tokens.size()) return;
		activeStyle = tokens.get(at).style;
		if (tokens.get(at).picture()) activeStyle = activeStyle.withColorRgb(textColorAround(at));
	}

	/** The color to type with next to a picture: the one of the text before it, or else after it. */
	private Integer textColorAround(int picture) {
		for (int i = picture - 1; i >= 0; i--) if (!tokens.get(i).picture()) return tokens.get(i).style.colorRgb();
		for (int i = picture + 1; i < tokens.size(); i++) if (!tokens.get(i).picture()) return tokens.get(i).style.colorRgb();
		return null;
	}

	private int findWordBoundaryLeft(int from) {
		int i = from - 1;
		while (i > 0 && tokens.get(i).kind == DocToken.Kind.CHAR && Character.isWhitespace(tokens.get(i).ch)) {
			i--;
		}
		while (i > 0 && tokens.get(i - 1).kind == DocToken.Kind.CHAR && !Character.isWhitespace(tokens.get(i - 1).ch)) {
			i--;
		}
		return Math.max(0, i);
	}

	private int findWordBoundaryRight(int from) {
		int i = from;
		while (i < tokens.size() && tokens.get(i).kind == DocToken.Kind.CHAR && !Character.isWhitespace(tokens.get(i).ch)) {
			i++;
		}
		while (i < tokens.size() && tokens.get(i).kind == DocToken.Kind.CHAR && Character.isWhitespace(tokens.get(i).ch)) {
			i++;
		}
		// over a sprite or another single object
		return Math.min(tokens.size(), Math.max(i, from + 1));
	}

	public static MutableComponent parseSpriteObject(String spriteTag) {
		if (spriteTag == null || spriteTag.isBlank()) {
			return Component.object(new AtlasSprite(Identifier.withDefaultNamespace("items"), Identifier.withDefaultNamespace("item/diamond")));
		}
		return MiniMessageParser.parse(spriteTag);
	}

	private static String buildSpriteTag(Identifier atlasId, Identifier spriteId) {
		String spriteStr = "minecraft".equals(spriteId.getNamespace()) ? spriteId.getPath() : spriteId.toString();
		if (atlasId.equals(Identifier.withDefaultNamespace("items")) && spriteId.getPath().startsWith("item/")) {
			return "<sprite:" + spriteStr + ">";
		}
		if (atlasId.equals(AtlasSprite.DEFAULT_ATLAS) && !spriteId.getPath().startsWith("item/")) {
			return "<sprite:" + spriteStr + ">";
		}
		return "<sprite:" + atlasId + ":" + spriteStr + ">";
	}

	/** Quotes a MiniMessage tag argument with ' (escaping ' and backslash inside). */
	public static String quoteArg(String v) {
		return "'" + v.replace("\\", "\\\\").replace("'", "\\'") + "'";
	}

	/** Profile for a player head object: a UUID string or a player name. */
	public static net.minecraft.world.item.component.ResolvableProfile headProfile(String who) {
		String w = who == null || who.isBlank() ? "Steve" : who.trim();
		java.util.UUID uuid = parseFlexibleUuid(w);
		return uuid != null
			? net.minecraft.world.item.component.ResolvableProfile.createUnresolved(uuid)
			: net.minecraft.world.item.component.ResolvableProfile.createUnresolved(w);
	}

	/** @param skin base64 value of a skin, or a texture of a resource pack (a path with "/"), which replaces the one of the player */
	public static net.minecraft.world.item.component.ResolvableProfile headProfile(String who, String skin) {
		if (skin == null || skin.isEmpty()) return headProfile(who);
		net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
		java.util.UUID uuid = parseFlexibleUuid(who);
		if (uuid != null) tag.put("id", new net.minecraft.nbt.IntArrayTag(net.minecraft.core.UUIDUtil.uuidToIntArray(uuid)));
		else if (who != null && !who.isBlank()) tag.putString("name", who.trim());
		if (isSkinPath(skin)) {
			tag.putString("texture", skin);
		} else {
			net.minecraft.nbt.CompoundTag property = new net.minecraft.nbt.CompoundTag();
			property.putString("name", "textures");
			property.putString("value", skin);
			net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
			list.add(property);
			tag.put("properties", list);
		}
		return net.minecraft.world.item.component.ResolvableProfile.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag).result().orElseGet(() -> headProfile(who));
	}

	/** A texture of a resource pack such as entity/player/wide/steve, and not a base64 value: those start with {" in base64. */
	static boolean isSkinPath(String skin) {
		return skin.contains("/") && !skin.startsWith("ey") && Identifier.tryParse(skin) != null;
	}

	/** The skin of its own a profile has; one from Mojang (signed) belongs to the player and is looked up again. */
	private static String skinOf(net.minecraft.world.item.component.ResolvableProfile profile) {
		var texture = profile.skinPatch().body();
		if (texture.isPresent()) return texture.get().id().toString();
		for (var p : profile.partialProfile().properties().get("textures")) if (!p.hasSignature()) return p.value();
		return "";
	}

	/** UUID with or without dashes (32 hex digits), or null. Player names are at most 16 chars, so this is unambiguous. */
	public static java.util.UUID parseFlexibleUuid(String v) {
		if (v == null) return null;
		String t = v.trim();
		if (t.length() == 32 && t.chars().allMatch(c -> Character.digit(c, 16) >= 0)) {
			t = t.substring(0, 8) + "-" + t.substring(8, 12) + "-" + t.substring(12, 16) + "-" + t.substring(16, 20) + "-" + t.substring(20);
		}
		if (t.length() != 36) return null;
		try {
			return java.util.UUID.fromString(t);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** Registries of the current world, or null in menus. */
	public static net.minecraft.core.HolderLookup.Provider registries() {
		var mc = net.minecraft.client.Minecraft.getInstance();
		return mc.level != null ? mc.level.registryAccess() : null;
	}

	/** Item string like {@code minecraft:diamond[custom_name='x'] 5} (the format of /give). */
	public static String itemTemplateToString(net.minecraft.world.item.ItemStackTemplate template) {
		var reg = registries();
		var stack = template.create();
		if (reg == null) {
			String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
			return template.count() > 1 ? id + " " + template.count() : id;
		}
		String give = de.cubenation.itemstudio.ComponentCodecHelper.buildGiveCommand(stack, reg);
		String body = give.startsWith("/give @s ") ? give.substring(9) : give;
		return body.endsWith(" 1") ? body.substring(0, body.length() - 2) : body;
	}

	/** Parses {@code id[components] count}; null if the item is unknown. */
	public static net.minecraft.world.item.ItemStackTemplate parseItemString(String value) {
		if (value == null || value.isBlank()) return null;
		String v = value.trim();
		var reg = registries();
		try {
			var reader = new com.mojang.brigadier.StringReader(v);
			net.minecraft.core.Holder<net.minecraft.world.item.Item> item;
			net.minecraft.core.component.DataComponentPatch patch = net.minecraft.core.component.DataComponentPatch.EMPTY;
			if (reg != null) {
				var input = new net.minecraft.commands.arguments.item.ItemParser(reg).parse(reader);
				item = input.item();
				patch = input.components();
			} else {
				Identifier id = Identifier.read(reader);
				var ref = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
				if (ref.isEmpty()) return null;
				item = ref.get();
			}
			int count = 1;
			String rest = v.substring(reader.getCursor()).trim();
			if (!rest.isEmpty()) {
				count = Math.max(1, Math.min(99, Integer.parseInt(rest)));
			}
			return new net.minecraft.world.item.ItemStackTemplate(item, count, patch);
		} catch (Exception e) {
			return null;
		}
	}

	/** Builds the hover event for a token style; null if the value is invalid. */
	public static HoverEvent buildHoverEvent(String mode, String value) {
		if (value == null || value.isBlank()) return null;
		switch (mode == null ? "text" : mode) {
			case "item" -> {
				var t = parseItemString(value);
				return t == null ? null : new HoverEvent.ShowItem(t);
			}
			case "entity" -> {
				String[] p = value.split("\\|", 3);
				Identifier typeId = Identifier.tryParse(p[0].trim());
				if (typeId == null) return null;
				var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(typeId);
				if (type.isEmpty()) return null;
				java.util.UUID uuid;
				if (p.length > 1 && !p[1].isBlank()) {
					uuid = parseFlexibleUuid(p[1]);
					if (uuid == null) return null;
				} else {
					uuid = new java.util.UUID(0L, 0L);
				}
				java.util.Optional<Component> name = p.length > 2 && !p[2].isBlank()
					? java.util.Optional.of(MiniMessageParser.parse(p[2])) : java.util.Optional.empty();
				return new HoverEvent.ShowEntity(new HoverEvent.EntityTooltipInfo(type.get(), uuid, name));
			}
			default -> {
				return new HoverEvent.ShowText(MiniMessageParser.parse(value));
			}
		}
	}

	/** The click event, or null if the game wouldn't accept it (page 0, a link without http); an item with it can't be sent. */
	public static ClickEvent buildClickEvent(String action, String value) {
		ClickEvent event = readClickEvent(action, value);
		// dialogs come from the registry and need no check
		if (event == null || event instanceof ClickEvent.ShowDialog) return event;
		var ops = net.minecraft.nbt.NbtOps.INSTANCE;
		return ClickEvent.CODEC.encodeStart(ops, event).flatMap(tag -> ClickEvent.CODEC.parse(ops, tag)).isSuccess() ? event : null;
	}

	private static ClickEvent readClickEvent(String action, String value) {
		if (action == null || value == null || value.isBlank()) return null;
		return switch (action.toLowerCase(Locale.ROOT)) {
			case "run_command" -> new ClickEvent.RunCommand(value);
			case "suggest_command" -> new ClickEvent.SuggestCommand(value);
			case "copy_to_clipboard" -> new ClickEvent.CopyToClipboard(value);
			case "change_page" -> {
				try {
					yield new ClickEvent.ChangePage(Integer.parseInt(value.trim()));
				} catch (Exception e) {
					yield null;
				}
			}
			case "open_url" -> {
				try {
					yield new ClickEvent.OpenUrl(URI.create(value.trim()));
				} catch (Exception e) {
					yield null;
				}
			}
			case "show_dialog" -> {
				Identifier id = Identifier.tryParse(value.trim());
				var reg = registries();
				if (id == null || reg == null) yield null;
				var holder = reg.lookup(net.minecraft.core.registries.Registries.DIALOG)
					.flatMap(l -> l.get(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIALOG, id)));
				yield holder.<ClickEvent>map(ClickEvent.ShowDialog::new).orElse(null);
			}
			case "custom" -> {
				String[] p = value.split("\\|", 2);
				Identifier id = Identifier.tryParse(p[0].trim());
				if (id == null) yield null;
				java.util.Optional<net.minecraft.nbt.Tag> payload = java.util.Optional.empty();
				if (p.length > 1 && !p[1].isBlank()) {
					try {
						payload = java.util.Optional.ofNullable(net.minecraft.nbt.TagParser.parseCompoundFully("{v:" + p[1].trim() + "}").get("v"));
					} catch (Exception e) {
						yield null;
					}
				}
				yield new ClickEvent.Custom(id, payload);
			}
			default -> null;
		};
	}

	public static Integer parseHexRgb(String hex) {
		if (hex == null) return null;
		String clean = hex.trim();
		if (clean.startsWith("#")) clean = clean.substring(1);
		if (clean.length() != 6) return null;
		try {
			return Integer.parseInt(clean, 16) & 0xFFFFFF;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	public static Integer parseHexArgb(String hex) {
		if (hex == null) return null;
		String clean = hex.trim();
		if (clean.startsWith("#")) clean = clean.substring(1);
		try {
			if (clean.length() == 6) {
				return 0xFF000000 | (int) Long.parseLong(clean, 16);
			}
			if (clean.length() == 8) {
				return (int) Long.parseLong(clean, 16);
			}
		} catch (NumberFormatException ignored) {
		}
		return null;
	}

	public static int sampleGradient(int[] colors, float t) {
		if (colors == null || colors.length == 0) return 0xFFFFFF;
		if (colors.length == 1) return colors[0];
		float clamped = Math.max(0f, Math.min(1f, t));
		float scaled = clamped * (colors.length - 1);
		int idx = Math.min(colors.length - 2, (int) scaled);
		float frac = scaled - idx;
		int c1 = colors[idx];
		int c2 = colors[idx + 1];
		int r = (int) (((c1 >> 16) & 0xFF) * (1 - frac) + ((c2 >> 16) & 0xFF) * frac);
		int g = (int) (((c1 >> 8) & 0xFF) * (1 - frac) + ((c2 >> 8) & 0xFF) * frac);
		int b = (int) ((c1 & 0xFF) * (1 - frac) + (c2 & 0xFF) * frac);
		return (r << 16) | (g << 8) | b;
	}

	public static int hsvToRgb(float h, float s, float v) {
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
