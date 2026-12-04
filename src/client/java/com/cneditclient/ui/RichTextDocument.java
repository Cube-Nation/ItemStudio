package com.cneditclient.ui;

import com.cneditclient.MiniMessageParser;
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
		String clickValue
	) {
		public static final TokenStyle DEFAULT = new TokenStyle(
			false, false, true, false, false, false,
			"minecraft:default", null, "default", "#FF000000",
			"", "none", ""
		);

		public TokenStyle {
			fontId = (fontId == null || fontId.isBlank()) ? "minecraft:default" : fontId;
			shadowMode = (shadowMode == null || shadowMode.isBlank()) ? "default" : shadowMode;
			shadowHex = (shadowHex == null || shadowHex.isBlank()) ? "#FF000000" : shadowHex;
			hoverText = hoverText == null ? "" : hoverText;
			clickAction = (clickAction == null || clickAction.isBlank()) ? "none" : clickAction;
			clickValue = clickValue == null ? "" : clickValue;
		}

		public TokenStyle withBold(boolean v) {
			return new TokenStyle(v, italic, noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue);
		}

		public TokenStyle withItalic(boolean v) {
			return new TokenStyle(bold, v, v ? false : noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue);
		}

		public TokenStyle withNoItalic(boolean v) {
			return new TokenStyle(bold, v ? false : italic, v, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue);
		}

		public TokenStyle withUnderlined(boolean v) {
			return new TokenStyle(bold, italic, noItalic, v, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue);
		}

		public TokenStyle withStrikethrough(boolean v) {
			return new TokenStyle(bold, italic, noItalic, underlined, v, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue);
		}

		public TokenStyle withObfuscated(boolean v) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, v, fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue);
		}

		public TokenStyle withFontId(String v) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, v, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue);
		}

		public TokenStyle withColorRgb(Integer v) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, fontId, v == null ? null : (v & 0xFFFFFF), shadowMode, shadowHex, hoverText, clickAction, clickValue);
		}

		public TokenStyle withShadow(String mode, String hex) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, mode, hex, hoverText, clickAction, clickValue);
		}

		public TokenStyle withHoverText(String text) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, text == null ? "" : text, clickAction, clickValue);
		}

		public TokenStyle withClick(String action, String value) {
			return new TokenStyle(bold, italic, noItalic, underlined, strikethrough, obfuscated, fontId, colorRgb, shadowMode, shadowHex, hoverText, action == null ? "none" : action, value == null ? "" : value);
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
				s = s.withHoverEvent(new HoverEvent.ShowText(MiniMessageParser.parse(hoverText)));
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
			TRANSLATABLE
		}

		public final Kind kind;
		public final char ch;
		public String spriteTag;
		public String keybind;
		public String extraParam;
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

		public DocToken copy() {
			return new DocToken(kind, ch, spriteTag, keybind, extraParam, style);
		}

		public MutableComponent toSingleComponent() {
			Style vanilla = style.toVanillaStyle();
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
				case TRANSLATABLE -> Component.translatable(keybind == null ? "item.minecraft.diamond" : keybind).withStyle(vanilla);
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

	public void loadDefaultWelcome() {
		tokens.clear();
		String welcome = "Hello from CNEditClient! ";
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
		if (!hasSelection()) {
			if (rainbow) {
				activeStyle = getActiveStyle().withColorRgb(hsvToRgb(0f, 0.85f, 1.0f));
			} else if (palette != null && palette.length > 0) {
				activeStyle = getActiveStyle().withColorRgb(palette[0]);
			}
			return false;
		}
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
			int rgb = rainbow
				? hsvToRgb(frac, 0.85f, 1.0f)
				: sampleGradient(palette, frac);
			charTokens.get(i).style = charTokens.get(i).style.withColorRgb(rgb);
		}
		activeStyle = charTokens.get(n - 1).style;
		return true;
	}

	/**
	 * Applies an interpolated per-character ARGB shadow_color gradient (or rainbow) across the selected range.
	 */
	public boolean applyShadowGradientToSelection(int[] palette, boolean rainbow) {
		if (!hasSelection()) {
			int rgb = rainbow ? hsvToRgb(0f, 0.85f, 1.0f) : (palette != null && palette.length > 0 ? palette[0] : 0x000000);
			activeStyle = getActiveStyle().withShadow("custom", String.format("#FF%06X", rgb & 0xFFFFFF));
			return false;
		}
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
			int rgb = rainbow ? hsvToRgb(frac, 0.85f, 1.0f) : sampleGradient(palette, frac);
			String argbHex = String.format("#FF%06X", rgb & 0xFFFFFF);
			charTokens.get(i).style = charTokens.get(i).style.withShadow("custom", argbHex);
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
		MutableComponent root = Component.empty();
		StringBuilder runText = new StringBuilder();
		TokenStyle runStyle = null;

		for (int i = s; i < e; i++) {
			DocToken tok = tokens.get(i);
			if (tok.kind == DocToken.Kind.CHAR) {
				if (runStyle != null && !Objects.equals(runStyle, tok.style)) {
					flushRunComponent(root, runText, runStyle);
				}
				runStyle = tok.style;
				runText.append(tok.ch);
			} else {
				flushRunComponent(root, runText, runStyle);
				runStyle = null;
				root.append(tok.toSingleComponent());
			}
		}
		flushRunComponent(root, runText, runStyle);
		return root;
	}

	private static void flushRunComponent(MutableComponent root, StringBuilder buf, TokenStyle style) {
		if (buf.isEmpty() || style == null) {
			buf.setLength(0);
			return;
		}
		root.append(Component.literal(buf.toString()).withStyle(style.toVanillaStyle()));
		buf.setLength(0);
	}

	/**
	 * Run-merges adjacent character tokens with identical {@link TokenStyle} into a minimal MiniMessage string.
	 */
	public String toMiniMessage() {
		return toMiniMessageRange(0, tokens.size());
	}

	public String toMiniMessageRange(int start, int end) {
		int s = Math.max(0, Math.min(start, tokens.size()));
		int e = Math.max(s, Math.min(end, tokens.size()));
		StringBuilder out = new StringBuilder();
		StringBuilder runText = new StringBuilder();
		TokenStyle runStyle = null;

		for (int i = s; i < e; i++) {
			DocToken tok = tokens.get(i);
			if (tok.kind == DocToken.Kind.CHAR) {
				if (runStyle != null && !Objects.equals(runStyle, tok.style)) {
					out.append(formatStyledMiniMessage(escapeMiniMessage(runText.toString()), runStyle));
					runText.setLength(0);
				}
				runStyle = tok.style;
				runText.append(tok.ch);
			} else {
				if (!runText.isEmpty() && runStyle != null) {
					out.append(formatStyledMiniMessage(escapeMiniMessage(runText.toString()), runStyle));
					runText.setLength(0);
					runStyle = null;
				}
				String inner = switch (tok.kind) {
					case SPRITE -> tok.spriteTag == null ? "<sprite:item/diamond>" : tok.spriteTag;
					case KEYBIND -> "<key:" + (tok.keybind == null ? "key.jump" : tok.keybind) + ">";
					case SCORE -> "<score:" + (tok.keybind == null ? "@s" : tok.keybind) + ":" + (tok.extraParam == null ? "kills" : tok.extraParam) + ">";
					case SELECTOR -> "<selector:" + (tok.keybind == null ? "@p" : tok.keybind) + ">";
					case TRANSLATABLE -> "<lang:" + (tok.keybind == null ? "item.minecraft.diamond" : tok.keybind) + ">";
					default -> "";
				};
				out.append(formatStyledMiniMessage(inner, tok.style));
			}
		}
		if (!runText.isEmpty() && runStyle != null) {
			out.append(formatStyledMiniMessage(escapeMiniMessage(runText.toString()), runStyle));
		}
		return out.toString();
	}

	public String getSelectedMiniMessage() {
		if (!hasSelection()) return "";
		return toMiniMessageRange(getSelectionStart(), getSelectionEnd());
	}

	public void pasteFromClipboard(String clip) {
		if (clip == null || clip.isEmpty()) return;
		deleteSelection();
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
		if (trimmed.contains("<") && trimmed.contains(">")) {
			tokens.addAll(parseMiniMessageToTokens(trimmed));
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
		}

		for (Component sib : comp.getSiblings()) {
			flattenComponent(sib, effective, out);
		}
	}

	private static TokenStyle fromVanillaStyle(Style s) {
		boolean bold = s.isBold();
		boolean italic = s.isItalic();
		boolean noItalic = !italic;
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
		HoverEvent he = s.getHoverEvent();
		if (he instanceof HoverEvent.ShowText showText) {
			hoverText = showText.value().getString();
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
		}

		return new TokenStyle(
			bold, italic, noItalic, underlined, strikethrough, obfuscated,
			fontId, colorRgb, shadowMode, shadowHex, hoverText, clickAction, clickValue
		);
	}

	private static String formatStyledMiniMessage(String inner, TokenStyle st) {
		StringBuilder open = new StringBuilder();
		StringBuilder close = new StringBuilder();

		if (st.hasClick()) {
			open.append("<click:").append(st.clickAction()).append(":'").append(st.clickValue().replace("'", "")).append("'>");
			close.insert(0, "</click>");
		}
		if (st.hasHover()) {
			open.append("<hover:show_text:'").append(st.hoverText().replace("'", "")).append("'>");
			close.insert(0, "</hover>");
		}
		if (st.noItalic() && !st.italic()) {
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
