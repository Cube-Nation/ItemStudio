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
		"pride", "trans", "bi", "pan", "lesbian", "nonbinary", "ace", "gay"
	};

	public static final String[] PRIDE_FLAG_LABELS = {
		"Pride", "Trans", "Bi", "Pan", "Lesbian", "NB", "Ace", "Gay"
	};

	public static final int[][] PRIDE_FLAG_PALETTES = {
		{0xE40303, 0xFF8C00, 0xFFED00, 0x008026, 0x24408E, 0x732982},
		{0x5BCEFA, 0xF5A9B8, 0xFFFFFF, 0xF5A9B8, 0x5BCEFA},
		{0xD60270, 0x9B4F96, 0x0038A8},
		{0xFF218C, 0xFFD800, 0x21B1FF},
		{0xD52D00, 0xEF7627, 0xFF9A56, 0xFFFFFF, 0xD162A4, 0xB55690, 0xA30262},
		{0xFCF434, 0xFFFFFF, 0x9C59D1, 0x2C2C2C},
		{0x000000, 0xA3A3A3, 0xFFFFFF, 0x800080},
		{0x078D70, 0x26CEAA, 0x98E8C1, 0xFFFFFF, 0x7BADE2, 0x5049CC, 0x3D1A78}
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
				s = s.withColor(TextColor.fromRgb(colorRgb & 0xFFFFFF));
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
			/** Player head object: keybind = player name or UUID, extraParam = "false" hides the hat layer. */
			HEAD
		}

		public final Kind kind;
		public final char ch;
		public String spriteTag;
		public String keybind;
		public String extraParam;
		/** Translation arguments as MiniMessage strings (TRANSLATABLE only). extraParam holds the fallback. */
		public List<String> args = List.of();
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
			return new DocToken(Kind.SELECTOR, '\0', null, selector, null, style);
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

		public boolean headHat() {
			return !"false".equals(extraParam);
		}

		public DocToken copy() {
			DocToken t = new DocToken(kind, ch, spriteTag, keybind, extraParam, style);
			t.args = args;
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
				case SCORE -> Component.score(keybind == null ? "@s" : keybind, extraParam == null ? "kills" : extraParam).withStyle(vanilla);
				case SELECTOR -> {
					String sel = keybind == null ? "@p" : keybind;
					var parsed = net.minecraft.commands.arguments.selector.EntitySelector.COMPILABLE_CODEC
						.parse(com.mojang.serialization.JavaOps.INSTANCE, sel)
						.result();
					yield parsed.isPresent()
						? Component.selector(parsed.get(), java.util.Optional.empty()).withStyle(vanilla)
						: Component.literal("[" + sel + "]").withStyle(vanilla);
				}
				case TRANSLATABLE -> {
					String key = keybind == null ? "item.minecraft.diamond" : keybind;
					Object[] parsedArgs = args.stream().map(a -> (Object) MiniMessageParser.parse(a)).toArray();
					yield (extraParam != null
						? Component.translatableWithFallback(key, extraParam, parsedArgs)
						: Component.translatable(key, parsedArgs)).withStyle(vanilla);
				}
				case HEAD -> Component.object(new net.minecraft.network.chat.contents.objects.PlayerSprite(headProfile(keybind), headHat())).withStyle(vanilla);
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

	public TokenStyle getActiveStyle() {
		return activeStyle == null ? TokenStyle.DEFAULT : activeStyle;
	}

	public TokenStyle getToolbarStyle() {
		clampCursor();
		if (hasSelection()) {
			int start = getSelectionStart();
			if (start >= 0 && start < tokens.size()) {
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

	public void insertSprite(String spriteTag) {
		if (spriteTag == null || spriteTag.isBlank()) return;
		pushUndo();
		deleteSelectionInternal();
		tokens.add(cursor, DocToken.ofSprite(spriteTag, getActiveStyle()));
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

	public void insertSelector(String selector) {
		if (selector == null || selector.isBlank()) return;
		pushUndo();
		deleteSelectionInternal();
		tokens.add(cursor, DocToken.ofSelector(selector.trim(), getActiveStyle()));
		cursor++;
	}

	public void insertTranslatable(String key, String fallback, List<String> args) {
		if (key == null || key.isBlank()) return;
		pushUndo();
		deleteSelectionInternal();
		tokens.add(cursor, DocToken.ofTranslatable(key.trim(), fallback, args, getActiveStyle()));
		cursor++;
	}

	public void insertHead(String player, boolean hat) {
		if (player == null || player.isBlank()) return;
		pushUndo();
		deleteSelectionInternal();
		tokens.add(cursor, DocToken.ofHead(player.trim(), hat, getActiveStyle()));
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
			tokens.remove(cursor - 1);
			cursor--;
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
			tokens.remove(cursor);
			syncActiveStyleFromCursor();
		}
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
				activeStyle = getActiveStyle().withColorRgb(hsvToRgb(0f, 0.85f, 1.0f));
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
			int rgb = rainbow ? hsvToRgb(0f, 0.85f, 1.0f) : (palette != null && palette.length > 0 ? palette[0] : 0x000000);
			activeStyle = getActiveStyle().withShadow("custom", String.format("#FF%06X", rgb & 0xFFFFFF));
			return false;
		}
		return colorSelection(palette, rainbow, oklab, (style, rgb) -> style.withShadow("custom", String.format("#FF%06X", rgb & 0xFFFFFF)));
	}

	/** Gives every selected character its color of the gradient. @return false if the selection has no characters */
	private boolean colorSelection(int[] palette, boolean rainbow, boolean oklab, BiFunction<TokenStyle, Integer, TokenStyle> apply) {
		pushUndo();
		int start = getSelectionStart();
		int end = getSelectionEnd();
		List<DocToken> charTokens = new ArrayList<>();
		for (int i = start; i < end; i++) {
			DocToken t = tokens.get(i);
			if (t.kind == DocToken.Kind.CHAR && t.ch != '\n') {
				charTokens.add(t);
			}
		}
		int n = charTokens.size();
		if (n == 0) return false;
		for (int i = 0; i < n; i++) {
			float frac = n <= 1 ? 0f : (float) i / (float) (n - 1);
			int rgb = rainbow ? hsvToRgb(frac, 0.85f, 1.0f) : ColorMath.sampleGradient(palette, frac, oklab);
			DocToken tok = charTokens.get(i);
			tok.style = apply.apply(tok.style, rgb);
		}
		activeStyle = charTokens.get(n - 1).style;
		return true;
	}

	/**
	 * Run-merges adjacent character tokens with identical {@link TokenStyle} into a minimal Vanilla Component.
	 */
	public MutableComponent toComponent() {
		return toComponentRange(0, tokens.size());
	}

	public MutableComponent toComponentRange(int start, int end) {
		int s = Math.max(0, Math.min(start, tokens.size()));
		int e = Math.max(s, Math.min(end, tokens.size()));
		// 1. Segments: runs of characters with the same style, and single non-text tokens
		List<Segment> segs = new ArrayList<>();
		StringBuilder runText = new StringBuilder();
		TokenStyle runStyle = null;
		for (int i = s; i < e; i++) {
			DocToken tok = tokens.get(i);
			if (tok.kind == DocToken.Kind.CHAR) {
				if (runStyle != null && !Objects.equals(runStyle, tok.style)) {
					segs.add(new Segment(null, runText.toString(), runStyle));
					runText.setLength(0);
				}
				runStyle = tok.style;
				runText.append(tok.ch);
			} else {
				if (!runText.isEmpty()) segs.add(new Segment(null, runText.toString(), runStyle));
				runText.setLength(0);
				runStyle = null;
				segs.add(new Segment(tok, null, tok.style));
			}
		}
		if (!runText.isEmpty() && runStyle != null) segs.add(new Segment(null, runText.toString(), runStyle));

		// 2. Neighbours that share formatting (e.g. bold + hover over a gradient) get one parent carrying it;
		//    children inherit it, so JSON/SNBT write it once instead of in every part
		List<MutableComponent> parts = new ArrayList<>();
		int i = 0;
		while (i < segs.size()) {
			TokenStyle common = segs.get(i).style;
			int j = i + 1;
			while (j < segs.size()) {
				TokenStyle next = StyleFactoring.common(common, segs.get(j).style);
				if (StyleFactoring.isEmpty(next)) break;
				// Keep the group while the shared part stays the same; a lone segment may narrow it
				if (j - i >= 2 && !next.equals(common)) break;
				common = next;
				j++;
			}
			if (j - i >= 2) {
				List<MutableComponent> children = new ArrayList<>();
				for (int k = i; k < j; k++) {
					children.add(segs.get(k).build(StyleFactoring.minus(segs.get(k).style, common)));
				}
				parts.add(join(Component.empty().withStyle(common.toVanillaStyle()), children));
			} else {
				parts.add(segs.get(i).build(segs.get(i).style));
			}
			i = j;
		}
		// 3. No empty wrapper around a single part: {"text":"Test","bold":true} instead of {"text":"","extra":[...]}
		if (parts.size() == 1) {
			return parts.get(0);
		}
		return join(Component.empty(), parts);
	}

	/**
	 * Appends the children to the (empty-text) parent. If the first child is plain text without own style or
	 * children, its text becomes the parent's text, which saves one nesting level.
	 */
	private static MutableComponent join(MutableComponent parent, List<MutableComponent> children) {
		int from = 0;
		MutableComponent out = parent;
		if (!children.isEmpty()) {
			MutableComponent first = children.get(0);
			if (first.getStyle().isEmpty() && first.getSiblings().isEmpty()
				&& first.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents plain) {
				out = Component.literal(plain.text()).withStyle(parent.getStyle());
				from = 1;
			}
		}
		for (int k = from; k < children.size(); k++) {
			out.append(children.get(k));
		}
		return out;
	}

	/** A run of equally styled characters (tok == null) or one non-text token. */
	private record Segment(DocToken tok, String text, TokenStyle style) {
		MutableComponent build(TokenStyle st) {
			if (tok == null) {
				return Component.literal(text).withStyle(st.toVanillaStyle());
			}
			return tok.toSingleComponent(st.toVanillaStyle());
		}
	}

	/**
	 * Splits a {@link TokenStyle} into the attributes that are actually set on a vanilla Style (italic state,
	 * bold, underline, strikethrough, obfuscated, font, color, shadow, hover, click, insertion), so shared ones can
	 * move to a parent component. Only attributes set to the same value everywhere are shared: an unset attribute
	 * in a child would otherwise inherit the parent's value.
	 */
	static final class StyleFactoring {
		private StyleFactoring() {
		}

		private static String italicState(TokenStyle s) {
			return s.italic() ? "on" : s.noItalic() ? "off" : null;
		}

		private static String font(TokenStyle s) {
			return "minecraft:default".equals(s.fontId()) ? null : s.fontId();
		}

		private static String shadow(TokenStyle s) {
			return "default".equals(s.shadowMode()) ? null : s.shadowMode() + "|" + s.shadowHex();
		}

		private static String hover(TokenStyle s) {
			return s.hasHover() ? s.hoverMode() + "|" + s.hoverText() : null;
		}

		private static String click(TokenStyle s) {
			return s.hasClick() ? s.clickAction() + "|" + s.clickValue() : null;
		}

		/** Attributes set to the same value in both (everything else left at default). */
		static TokenStyle common(TokenStyle a, TokenStyle b) {
			TokenStyle c = TokenStyle.DEFAULT;
			String it = italicState(a);
			if (it != null && it.equals(italicState(b))) c = "on".equals(it) ? c.withItalic(true) : c.withNoItalic(true);
			if (a.bold() && b.bold()) c = c.withBold(true);
			if (a.underlined() && b.underlined()) c = c.withUnderlined(true);
			if (a.strikethrough() && b.strikethrough()) c = c.withStrikethrough(true);
			if (a.obfuscated() && b.obfuscated()) c = c.withObfuscated(true);
			if (font(a) != null && font(a).equals(font(b))) c = c.withFontId(a.fontId());
			if (a.colorRgb() != null && a.colorRgb().equals(b.colorRgb())) c = c.withColorRgb(a.colorRgb());
			if (shadow(a) != null && shadow(a).equals(shadow(b))) c = c.withShadow(a.shadowMode(), a.shadowHex());
			if (hover(a) != null && hover(a).equals(hover(b))) c = c.withHover(a.hoverMode(), a.hoverText());
			if (click(a) != null && click(a).equals(click(b))) c = c.withClick(a.clickAction(), a.clickValue());
			if (a.hasInsertion() && a.insertion().equals(b.insertion())) c = c.withInsertion(a.insertion());
			return c;
		}

		static boolean isEmpty(TokenStyle c) {
			return italicState(c) == null && !c.bold() && !c.underlined() && !c.strikethrough() && !c.obfuscated()
				&& font(c) == null && c.colorRgb() == null && shadow(c) == null && hover(c) == null && click(c) == null
				&& !c.hasInsertion();
		}

		/** {@code s} without the attributes the parent {@code c} already sets. */
		static TokenStyle minus(TokenStyle s, TokenStyle c) {
			TokenStyle r = s;
			if (italicState(c) != null) r = r.withItalic(false).withNoItalic(false);
			if (c.bold()) r = r.withBold(false);
			if (c.underlined()) r = r.withUnderlined(false);
			if (c.strikethrough()) r = r.withStrikethrough(false);
			if (c.obfuscated()) r = r.withObfuscated(false);
			if (font(c) != null) r = r.withFontId(null);
			if (c.colorRgb() != null) r = r.withColorRgb(null);
			if (shadow(c) != null) r = r.withShadow(null, null);
			if (hover(c) != null) r = r.withHover(null, null);
			if (click(c) != null) r = r.withClick(null, null);
			if (c.hasInsertion()) r = r.withInsertion(null);
			return r;
		}
	}

	/**
	 * Run-merges adjacent character tokens with identical {@link TokenStyle} into a minimal MiniMessage string.
	 */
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

	/**
	 * Serializes the document as a plain string with legacy § codes (colors rounded to the 16 chat colors,
	 * bold/italic/underline/strikethrough/obfuscated kept). Non-text tokens are written as their current display text.
	 */
	public String toLegacyString() {
		return toLegacyString('\u00a7', false);
	}

	/**
	 * Legacy formatting codes with the given prefix ({@code §} for vanilla plain strings, {@code &} for chat plugins).
	 * With {@code hex}, colors that are not one of the 16 chat colors are written as {@code <prefix>#RRGGBB}
	 * (the common plugin format, e.g. EssentialsX/Paper); otherwise they are rounded to the nearest chat color.
	 */
	public String toLegacyString(char prefix, boolean hex) {
		StringBuilder sb = new StringBuilder();
		String active = "";
		for (DocToken t : tokens) {
			TokenStyle st = t.style;
			StringBuilder codes = new StringBuilder();
			if (st.colorRgb() != null) {
				Character exact = exactLegacyColor(st.colorRgb());
				if (exact != null || !hex) {
					codes.append(prefix).append(exact != null ? exact : nearestLegacyColor(st.colorRgb()));
				} else {
					codes.append(prefix).append(String.format("#%06X", st.colorRgb() & 0xFFFFFF));
				}
			}
			if (st.obfuscated()) codes.append(prefix).append('k');
			if (st.bold()) codes.append(prefix).append('l');
			if (st.strikethrough()) codes.append(prefix).append('m');
			if (st.underlined()) codes.append(prefix).append('n');
			if (st.italic()) codes.append(prefix).append('o');
			String want = codes.toString();
			if (!want.equals(active)) {
				// A color code resets formatting, so restart from a reset (or a color) whenever the style changes
				sb.append(st.colorRgb() != null ? want : prefix + "r" + want);
				active = want;
			}
			if (t.kind == DocToken.Kind.CHAR) {
				sb.append(t.ch);
			} else if (t.kind != DocToken.Kind.SPRITE && t.kind != DocToken.Kind.HEAD) {
				sb.append(t.toSingleComponent().getString());
			}
		}
		String out = sb.toString();
		String reset = prefix + "r";
		return out.startsWith(reset) ? out.substring(2) : out;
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

	public String toMiniMessage() {
		return toMiniMessageRange(0, tokens.size());
	}

	public String toMiniMessageRange(int start, int end) {
		int s = Math.max(0, Math.min(start, tokens.size()));
		int e = Math.max(s, Math.min(end, tokens.size()));
		NoItalicWriter out = new NoItalicWriter();
		List<DocToken> run = new ArrayList<>();
		TokenStyle runKey = null;

		for (int i = s; i < e; i++) {
			DocToken tok = tokens.get(i);
			if (tok.kind == DocToken.Kind.CHAR) {
				// Runs share everything but the color, so per-character colors can become one <gradient>
				TokenStyle key = tok.style.withColorRgb(null);
				if (runKey != null && !Objects.equals(runKey, key)) {
					writeCharRun(out, run);
					run.clear();
				}
				runKey = key;
				run.add(tok);
			} else {
				if (!run.isEmpty()) {
					writeCharRun(out, run);
					run.clear();
					runKey = null;
				}
				String inner = switch (tok.kind) {
					case SPRITE -> tok.spriteTag == null ? "<sprite:item/diamond>" : tok.spriteTag;
					case KEYBIND -> "<key:" + (tok.keybind == null ? "key.jump" : tok.keybind) + ">";
					case SCORE -> "<score:" + (tok.keybind == null ? "@s" : tok.keybind) + ":" + (tok.extraParam == null ? "kills" : tok.extraParam) + ">";
					case SELECTOR -> "<selector:" + (tok.keybind == null ? "@p" : tok.keybind) + ">";
					case TRANSLATABLE -> translatableTag(tok);
					case HEAD -> "<head:" + (tok.keybind == null ? "Steve" : tok.keybind) + (tok.headHat() ? "" : ":false") + ">";
					default -> "";
				};
				out.append(inner, tok.style);
			}
		}
		if (!run.isEmpty()) {
			writeCharRun(out, run);
		}
		return out.finish();
	}

	/** Max difference per color channel for a {@code <gradient>} to count as identical to the stored colors. */
	private static final int GRADIENT_TOLERANCE = 2;
	private static final int GRADIENT_MAX_STOPS = 16;

	/**
	 * Writes characters that share all style except the color. Spans whose colors follow a gradient are written as
	 * {@code <gradient:#a:#b:...>text</gradient>} (as few stops as reproduce the colors); everything else as
	 * {@code <#RRGGBB>} runs.
	 */
	private static void writeCharRun(NoItalicWriter out, List<DocToken> run) {
		if (run.isEmpty()) return;
		int[] stops = fitGradient(run, 0, run.size());
		if (stops != null) {
			writeGradient(out, run, 0, run.size(), stops);
			return;
		}
		// Not one gradient: split at blocks of 3+ equal colors and try the varying parts in between
		int i = 0;
		int n = run.size();
		int varStart = -1;
		while (i < n) {
			int j = i + 1;
			while (j < n && Objects.equals(run.get(j).style.colorRgb(), run.get(i).style.colorRgb())) j++;
			if (j - i >= 3) {
				if (varStart >= 0) {
					writeVarying(out, run, varStart, i);
					varStart = -1;
				}
				writePlain(out, run, i, j);
			} else if (varStart < 0) {
				varStart = i;
			}
			i = j;
		}
		if (varStart >= 0) {
			writeVarying(out, run, varStart, n);
		}
	}

	private static void writeVarying(NoItalicWriter out, List<DocToken> run, int from, int to) {
		int[] stops = fitGradient(run, from, to);
		if (stops != null) {
			writeGradient(out, run, from, to, stops);
		} else {
			writePlain(out, run, from, to);
		}
	}

	/** Same-color sub-runs as {@code <#RRGGBB>text</color>}. */
	private static void writePlain(NoItalicWriter out, List<DocToken> run, int from, int to) {
		StringBuilder text = new StringBuilder();
		TokenStyle style = null;
		for (int i = from; i < to; i++) {
			DocToken t = run.get(i);
			if (style != null && !Objects.equals(style, t.style)) {
				out.append(escapeMiniMessage(text.toString()), style);
				text.setLength(0);
			}
			style = t.style;
			text.append(t.ch);
		}
		if (style != null) out.append(escapeMiniMessage(text.toString()), style);
	}

	private static void writeGradient(NoItalicWriter out, List<DocToken> run, int from, int to, int[] stops) {
		StringBuilder text = new StringBuilder();
		for (int i = from; i < to; i++) text.append(run.get(i).ch);
		StringBuilder tag = new StringBuilder("<gradient");
		for (int c : stops) tag.append(String.format(":#%06X", c & 0xFFFFFF));
		tag.append('>');
		out.append(tag + escapeMiniMessage(text.toString()) + "</gradient>", run.get(from).style.withColorRgb(null));
	}

	/**
	 * Finds the fewest evenly spaced stops whose plain RGB interpolation (as MiniMessage draws {@code <gradient>})
	 * reproduces the colors of run[from, to). Null if the span has no gradient (too short, uncolored, one color)
	 * or none with up to {@value #GRADIENT_MAX_STOPS} stops matches.
	 */
	private static int[] fitGradient(List<DocToken> run, int from, int to) {
		int len = to - from;
		if (len < 3) return null;
		int[] cols = new int[len];
		boolean varies = false;
		for (int i = 0; i < len; i++) {
			Integer c = run.get(from + i).style.colorRgb();
			if (c == null) return null;
			cols[i] = c & 0xFFFFFF;
			if (cols[i] != cols[0]) varies = true;
		}
		if (!varies) return null;
		int maxStops = Math.min(GRADIENT_MAX_STOPS, len);
		for (int n = 2; n <= maxStops; n++) {
			int[] stops = new int[n];
			for (int k = 0; k < n; k++) {
				float pos = (float) k * (len - 1) / (n - 1);
				int lo = (int) Math.floor(pos);
				int hi = Math.min(len - 1, lo + 1);
				stops[k] = lerpRgb(cols[lo], cols[hi], pos - lo);
			}
			boolean ok = true;
			for (int i = 0; i < len && ok; i++) {
				int c = sampleRgbGradient(stops, (float) i / (len - 1));
				ok = channelDiff(c, cols[i]) <= GRADIENT_TOLERANCE;
			}
			if (ok) return stops;
		}
		return null;
	}

	/** Same interpolation as MiniMessageParser's gradient (truncating linear RGB). */
	private static int sampleRgbGradient(int[] colors, float t) {
		float scaled = t * (colors.length - 1);
		int idx = Math.min(colors.length - 2, (int) scaled);
		return lerpRgb(colors[idx], colors[idx + 1], scaled - idx);
	}

	private static int lerpRgb(int c1, int c2, float f) {
		int r = (int) (((c1 >> 16) & 0xFF) * (1 - f) + ((c2 >> 16) & 0xFF) * f);
		int g = (int) (((c1 >> 8) & 0xFF) * (1 - f) + ((c2 >> 8) & 0xFF) * f);
		int b = (int) ((c1 & 0xFF) * (1 - f) + (c2 & 0xFF) * f);
		return (r << 16) | (g << 8) | b;
	}

	private static int channelDiff(int a, int b) {
		int dr = Math.abs(((a >> 16) & 0xFF) - ((b >> 16) & 0xFF));
		int dg = Math.abs(((a >> 8) & 0xFF) - ((b >> 8) & 0xFF));
		int db = Math.abs((a & 0xFF) - (b & 0xFF));
		return Math.max(dr, Math.max(dg, db));
	}

	/**
	 * Groups consecutive segments that need {@code <!i>} under a single shared tag instead of wrapping each
	 * segment individually. The trailing {@code </!i>} is omitted because MiniMessage auto-closes at the end.
	 */
	private static final class NoItalicWriter {
		private final StringBuilder sb = new StringBuilder();
		private boolean inNoItalic;

		void append(String inner, TokenStyle st) {
			boolean wantNoItalic = st.noItalic() && !st.italic();
			if (wantNoItalic && !inNoItalic) {
				sb.append("<!i>");
				inNoItalic = true;
			} else if (!wantNoItalic && inNoItalic) {
				sb.append("</!i>");
				inNoItalic = false;
			}
			sb.append(formatStyledMiniMessage(inner, st, false));
		}

		String finish() {
			return sb.toString();
		}
	}

	public String getSelectedMiniMessage() {
		if (!hasSelection()) return "";
		return toMiniMessageRange(getSelectionStart(), getSelectionEnd());
	}

	public void pasteFromClipboard(String clip) {
		if (clip == null || clip.isEmpty()) return;
		deleteSelection();
		if (looksLikeLegacy(clip) && !(clip.contains("<") && clip.contains(">"))) {
			List<DocToken> parsed = parseLegacyToTokens(clip);
			tokens.addAll(cursor, parsed);
			cursor += parsed.size();
			syncActiveStyleFromCursor();
			return;
		}
		if (clip.contains("<") && clip.contains(">")) {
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

	public void importFromClipboard(String raw) {
		if (raw == null || raw.isBlank()) return;
		String trimmed = raw.trim();
		if (trimmed.startsWith("/tellraw ")) {
			String[] p = trimmed.split("\\s+", 3);
			if (p.length == 3) trimmed = p[2];
		} else if (trimmed.startsWith("/title ")) {
			String[] p = trimmed.split("\\s+", 4);
			if (p.length == 4) trimmed = p[3];
		}
		tokens.clear();
		List<DocToken> json = parseJsonToTokens(trimmed);
		if (json != null) {
			tokens.addAll(json);
		} else if (trimmed.contains("<") && trimmed.contains(">")) {
			tokens.addAll(parseMiniMessageToTokens(trimmed));
		} else if (looksLikeLegacy(trimmed)) {
			tokens.addAll(parseLegacyToTokens(trimmed));
		} else {
			for (int i = 0; i < trimmed.length(); i++) {
				char c = trimmed.charAt(i);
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

	/** Parses a JSON text component ({...}, [...] or "...") if the input is one; null otherwise. */
	private static List<DocToken> parseJsonToTokens(String input) {
		if (input.isEmpty() || "{[\"".indexOf(input.charAt(0)) < 0) return null;
		try {
			var json = com.google.gson.JsonParser.parseString(input);
			var reg = registries();
			var ops = reg != null ? reg.createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE) : com.mojang.serialization.JsonOps.INSTANCE;
			var parsed = net.minecraft.network.chat.ComponentSerialization.CODEC.parse(ops, json).result();
			if (parsed.isEmpty()) return null;
			List<DocToken> out = new ArrayList<>();
			flattenComponent(parsed.get(), Style.EMPTY, out);
			return out;
		} catch (Exception e) {
			return null;
		}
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
			String who = head.player().name().orElseGet(() -> String.valueOf(head.player().partialProfile().id()));
			out.add(DocToken.ofHead(who, head.hat(), ts));
		} else if (contents instanceof net.minecraft.network.chat.contents.TranslatableContents tr) {
			List<String> args = new ArrayList<>();
			for (Object a : tr.getArgs()) {
				args.add(a instanceof Component c ? itemComponentToMiniMessage(c) : escapeMiniMessage(String.valueOf(a)));
			}
			out.add(DocToken.ofTranslatable(tr.getKey(), tr.getFallback(), args, ts));
		} else if (contents instanceof net.minecraft.network.chat.contents.ScoreContents sc) {
			String name = sc.name().map(cs -> cs.source(), str -> str);
			out.add(DocToken.ofScore(name, sc.objective(), ts));
		} else if (contents instanceof net.minecraft.network.chat.contents.SelectorContents sel) {
			out.add(DocToken.ofSelector(sel.selector().source(), ts));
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
			hoverText = itemComponentToMiniMessage(showText.value());
		} else if (he instanceof HoverEvent.ShowItem showItem) {
			hoverMode = "item";
			hoverText = itemTemplateToString(showItem.item());
		} else if (he instanceof HoverEvent.ShowEntity showEntity) {
			hoverMode = "entity";
			var info = showEntity.entity();
			hoverText = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(info.type) + "|" + info.uuid
				+ "|" + info.name.map(Component::getString).orElse("");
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

	private static String formatStyledMiniMessage(String inner, TokenStyle st, boolean includeNoItalic) {
		StringBuilder open = new StringBuilder();
		StringBuilder close = new StringBuilder();

		if (st.hasClick()) {
			if ("custom".equals(st.clickAction())) {
				String[] c = st.clickValue().split("\\|", 2);
				open.append("<click:custom:").append(quoteArg(c[0]));
				if (c.length > 1) open.append(':').append(quoteArg(c[1]));
				open.append(">");
			} else {
				open.append("<click:").append(st.clickAction()).append(":").append(quoteArg(st.clickValue())).append(">");
			}
			close.insert(0, "</click>");
		}
		if (st.hasHover()) {
			switch (st.hoverMode()) {
				case "item" -> open.append("<hover:show_item:").append(quoteArg(st.hoverText())).append(">");
				case "entity" -> {
					String[] e = st.hoverText().split("\\|", 3);
					open.append("<hover:show_entity:").append(quoteArg(e[0]));
					if (e.length > 1) open.append(':').append(quoteArg(e[1]));
					if (e.length > 2 && !e[2].isEmpty()) open.append(':').append(quoteArg(e[2]));
					open.append(">");
				}
				default -> open.append("<hover:show_text:").append(quoteArg(st.hoverText())).append(">");
			}
			close.insert(0, "</hover>");
		}
		if (st.hasInsertion()) {
			open.append("<insert:").append(quoteArg(st.insertion())).append(">");
			close.insert(0, "</insert>");
		}
		if (includeNoItalic && st.noItalic() && !st.italic()) {
			open.append("<!i>");
			close.insert(0, "</!i>");
		}
		if (st.bold()) {
			open.append("<b>");
			close.insert(0, "</b>");
		}
		if (st.italic()) {
			open.append("<i>");
			close.insert(0, "</i>");
		}
		if (st.underlined()) {
			open.append("<u>");
			close.insert(0, "</u>");
		}
		if (st.strikethrough()) {
			open.append("<st>");
			close.insert(0, "</st>");
		}
		if (st.obfuscated()) {
			open.append("<obf>");
			close.insert(0, "</obf>");
		}
		if (st.fontId() != null && !st.fontId().isBlank() && !"minecraft:default".equals(st.fontId())) {
			open.append("<font:").append(st.fontId()).append(">");
			close.insert(0, "</font>");
		}
		if ("none".equals(st.shadowMode())) {
			open.append("<shadow:#00000000>");
			close.insert(0, "</shadow>");
		} else if ("custom".equals(st.shadowMode()) && !st.shadowHex().isBlank()) {
			String sh = st.shadowHex().startsWith("#") ? st.shadowHex() : "#" + st.shadowHex();
			open.append("<shadow:").append(sh).append(">");
			close.insert(0, "</shadow>");
		}
		if (st.colorRgb() != null) {
			open.append(String.format("<#%06X>", st.colorRgb() & 0xFFFFFF));
			close.insert(0, "</color>");
		}
		return open + inner + close;
	}

	private static String escapeMiniMessage(String text) {
		return text.replace("\\", "\\\\").replace("<", "\\<");
	}

	private void clampCursor() {
		cursor = Math.max(0, Math.min(cursor, tokens.size()));
		if (selectionAnchor > tokens.size()) {
			selectionAnchor = tokens.size();
		}
	}

	private void syncActiveStyleFromCursor() {
		if (tokens.isEmpty()) return;
		if (cursor > 0 && cursor - 1 < tokens.size()) {
			activeStyle = tokens.get(cursor - 1).style;
		} else if (cursor < tokens.size()) {
			activeStyle = tokens.get(cursor).style;
		}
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
		return Math.min(tokens.size(), i);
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

	private static String translatableTag(DocToken tok) {
		String key = tok.keybind == null ? "item.minecraft.diamond" : tok.keybind;
		StringBuilder sb = new StringBuilder(tok.extraParam != null ? "<lang_or:" : "<lang:");
		sb.append(key);
		if (tok.extraParam != null) sb.append(':').append(quoteArg(tok.extraParam));
		for (String a : tok.args) sb.append(':').append(quoteArg(a));
		return sb.append('>').toString();
	}

	/** Profile for a player head object: a UUID string or a player name. */
	public static net.minecraft.world.item.component.ResolvableProfile headProfile(String who) {
		String w = who == null || who.isBlank() ? "Steve" : who.trim();
		java.util.UUID uuid = parseFlexibleUuid(w);
		return uuid != null
			? net.minecraft.world.item.component.ResolvableProfile.createUnresolved(uuid)
			: net.minecraft.world.item.component.ResolvableProfile.createUnresolved(w);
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

	public static ClickEvent buildClickEvent(String action, String value) {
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
