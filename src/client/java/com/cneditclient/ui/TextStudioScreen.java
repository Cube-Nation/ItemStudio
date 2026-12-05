package com.cneditclient.ui;

import com.cneditclient.ComponentCodecHelper;
import com.cneditclient.MiniMessageParser;
import com.cneditclient.ui.RichTextDocument.DocToken;
import com.cneditclient.ui.RichTextDocument.TokenStyle;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Ground-up Microsoft Word-style WYSIWYG Rich-Text Editor for CNEditClient:
 * - Zero top tabs: everything lives in a clean, non-overlapping 2-row Toolbar with full tooltips.
 * - True WYSIWYG Document Canvas: click directly to place the blinking cursor, type, select with mouse drag
 *   or Shift+Arrows/Home/End or Ctrl+A, copy/paste, and apply styles/colors/gradients/hover/click inline.
 * - Clear Highlighter (Textmarker) indicators for Hover (purple) & Click (green) with zero collision with underline.
 * - Clean Export Footer with @a scope toggle, /tellraw, /title, JSON, SNBT, MiniMessage, and Close.
 */
public class TextStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEA0F172A;
	private static final int COL_BG_TOOLBAR = 0xDD1E293B;
	private static final int COL_BG_CANVAS = 0xF20B1120;
	private static final int COL_BG_FOOTER = 0xEE111827;
	private static final int COL_BG_POPOVER = 0xF70F172A;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_DIVIDER = 0xFF475569;
	private static final int COL_TEXT_PRIMARY = 0xFFF8FAFC;
	private static final int COL_TEXT_MUTED = 0xFF94A3B8;
	private static final int COL_ACCENT_BLUE = 0xFF38BDF8;
	private static final int COL_ACCENT_GREEN = 0xFF4ADE80;
	private static final int COL_ACCENT_RED = 0xFFF87171;
	private static final int COL_HIGHLIGHT_HOVER = 0x2638BDF8;
	private static final int COL_HIGHLIGHT_CLICK = 0x26FBBF24;
	private static final int COL_LEGEND_HOVER = 0xFF38BDF8;
	private static final int COL_LEGEND_CLICK = 0xFFFBBF24;
	private static final int COL_SELECTION_BG = 0x663B82F6;

	private static final String[] TARGET_SCOPES = {"@a", "@s", "@p", "@r"};

	private static String[] exportFormats() {
		return new String[]{"/tellraw", "/title", "JSON", "SNBT", "MiniMsg"};
	}
	private static final String[][] CLICK_ACTIONS = {
		{"Off", "none"},
		{"Run", "run_command"},
		{"Suggest", "suggest_command"},
		{"URL", "open_url"},
		{"Copy", "copy_to_clipboard"},
		{"Page", "change_page"}
	};
	private static final String[] KEYBIND_PRESETS = {
		"key.jump", "key.use", "key.attack", "key.inventory", "key.sneak", "key.sprint"
	};

	private static final int LINE_HEIGHT = 18;

	private enum PopoverKind {
		NONE,
		HEX,
		GRADIENT,
		PRIDE,
		SHADOW,
		KEYBIND,
		SCORE,
		SELECTOR,
		TRANSLATABLE,
		HOVER,
		CLICK
	}

	private record ContextAction(String label, int color, Runnable action) {
	}

	private record TokenLayout(int idx, int x, int y, int w, int h, int lineIdx) {
		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y - 2 && my < y + h;
		}
	}

	private record LineLayout(int lineIdx, int y, int startTokenIdx, int endTokenIdx, int endX) {
	}

	private final Screen parent;
	private final Consumer<Component> onApplyToItem;
	private RichTextDocument doc;
	private int targetScopeIdx = 0;
	private int exportFormatIdx = 0; // 0=/tellraw, 1=/title, 2=JSON, 3=SNBT, 4=MiniMsg
	private int exportPreviewHeight = 36;
	private double exportScrollY = 0;
	private boolean draggingSplitter = false;
	private boolean popoverForShadow = false;
	private int shadowSwatchStartX = -1, shadowSwatchStartY = -1;
	private int hoveredShadowSwatchIdx = -1;

	// Popover state
	private PopoverKind activePopover = PopoverKind.NONE;
	private int popTargetTokenIdx = -1; // >= 0 when editing a single token via right-click context menu
	private int popX, popY, popW, popH;
	private String draftHex = "#5BCEFA";
	private String draftGradStart = "#FF5555";
	private String draftGradEnd = "#5555FF";
	private String draftShadowMode = "default";
	private String draftShadowHex = "#FF000000";
	private String draftKeybind = "key.jump";
	private String draftScoreTarget = "@s";
	private String draftScoreObj = "kills";
	private String draftSelector = "@p";
	private String draftTransKey = "item.minecraft.diamond_sword";
	private String draftHoverText = "";
	private String draftClickAction = "run_command";
	private String draftClickValue = "";
	private int insertRowY = -1;

	// Canvas interaction state
	private List<TokenLayout> tokenLayouts = new ArrayList<>();
	private List<LineLayout> lineLayouts = new ArrayList<>();
	private boolean draggingSelection = false;
	private double dragStartX = 0;
	private double dragStartY = 0;
	private boolean dragThresholdPassed = false;
	private double canvasScrollY = 0;
	private int canvasContentH = LINE_HEIGHT;
	private int hoveredTokenIdx = -1;
	private int hoveredSwatchIdx = -1;

	// Floating right-click context menu
	private boolean contextMenuOpen = false;
	private int ctxMenuX, ctxMenuY, ctxMenuW;
	private List<ContextAction> ctxMenuActions = List.of();

	// Layout metrics
	private int panelX, panelY, panelW, panelH;
	private int toolbarY, toolbarH;
	private int canvasX, canvasY, canvasW, canvasH;
	private int footerY, footerH;
	private int swatchStartX = -1, swatchStartY = -1, swatchSize = 11, swatchStep = 12;
	private final List<Integer> row1Dividers = new ArrayList<>();

	private String toastMessage = null;
	private long toastUntilMs = 0;

	public TextStudioScreen(Screen parent) {
		this(parent, null, null);
	}

	public TextStudioScreen(Screen parent, String initialMiniMessage, Consumer<Component> onApplyToItem) {
		super(Component.literal("Text Studio"));
		this.parent = parent;
		this.onApplyToItem = onApplyToItem;
		ensureInitialized();
		if (initialMiniMessage != null && !initialMiniMessage.isEmpty()) {
			this.doc.importFromClipboard(initialMiniMessage);
		}
	}

	/**
	 * Hotswap-safe lazy init so DCEVM hot-reloading while the screen is open never throws NPEs.
	 */
	private void ensureInitialized() {
		if (doc == null) {
			doc = new RichTextDocument();
		}
		if (activePopover == null) {
			activePopover = PopoverKind.NONE;
		}
		if (tokenLayouts == null) {
			tokenLayouts = new ArrayList<>();
		}
		if (lineLayouts == null) {
			lineLayouts = new ArrayList<>();
		}
		if (ctxMenuActions == null) {
			ctxMenuActions = List.of();
		}
		if (draftHex == null) draftHex = "#5BCEFA";
		if (draftGradStart == null) draftGradStart = "#FF5555";
		if (draftGradEnd == null) draftGradEnd = "#5555FF";
		if (draftShadowMode == null) draftShadowMode = "default";
		if (draftShadowHex == null) draftShadowHex = "#FF000000";
		if (draftKeybind == null) draftKeybind = "key.jump";
		if (draftHoverText == null) draftHoverText = "";
		if (draftClickAction == null) draftClickAction = "run_command";
		if (draftClickValue == null) draftClickValue = "";
	}

	private void showToast(String msg) {
		this.toastMessage = msg;
		this.toastUntilMs = System.currentTimeMillis() + 3000L;
	}

	private void closePopover() {
		activePopover = PopoverKind.NONE;
		popTargetTokenIdx = -1;
		this.init();
	}

	private void togglePopover(PopoverKind kind, int targetTokenIdx) {
		ensureInitialized();
		if (activePopover == kind && popTargetTokenIdx == targetTokenIdx) {
			closePopover();
			return;
		}
		activePopover = kind;
		popTargetTokenIdx = targetTokenIdx;
		contextMenuOpen = false;

		TokenStyle st = (targetTokenIdx >= 0 && targetTokenIdx < doc.size())
			? doc.tokens().get(targetTokenIdx).style
			: doc.getToolbarStyle();

		switch (kind) {
			case HEX -> {
				if (st.colorRgb() != null) {
					draftHex = String.format("#%06X", st.colorRgb() & 0xFFFFFF);
				}
			}
			case SHADOW -> {
				draftShadowMode = st.shadowMode();
				draftShadowHex = st.shadowHex();
			}
			case HOVER -> draftHoverText = st.hoverText();
			case CLICK -> {
				draftClickAction = st.hasClick() ? st.clickAction() : "run_command";
				draftClickValue = st.clickValue();
			}
			default -> {}
		}
		this.init();
	}

	private void applyTargetStyle(UnaryOperator<TokenStyle> mutator) {
		ensureInitialized();
		if (popTargetTokenIdx >= 0 && popTargetTokenIdx < doc.size()) {
			doc.applyStyleToToken(popTargetTokenIdx, mutator);
		} else {
			doc.applyStyle(mutator);
		}
	}

	@Override
	protected void init() {
		ensureInitialized();
		this.clearWidgets();
		row1Dividers.clear();
		contextMenuOpen = false;

		int marginX = Math.max(10, Math.min(28, this.width / 18));
		int marginY = Math.max(8, Math.min(16, this.height / 20));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		TokenStyle st = doc.getToolbarStyle();
		int innerX = panelX + 8;
		int innerW = panelW - 16;

		// Responsive breakpoints:
		// - wideRow1 (>= 690px): Insert tools + Import fit cleanly in Row 1 with balanced spacing
		// - ultraWideColors (>= 920px): Text & Shadow color bars sit side-by-side on Row 2 (2 rows total!)
		boolean wideRow1 = innerW >= 690;
		boolean ultraWideColors = innerW >= 920;

		toolbarY = panelY + 4;
		if (wideRow1 && ultraWideColors) {
			toolbarH = 45; // 2 rows
		} else if (wideRow1) {
			toolbarH = 65; // 3 rows
		} else {
			toolbarH = 85; // 4 rows
		}

		int maxExportH = Math.max(36, panelH - toolbarH - 120);
		exportPreviewHeight = Math.max(24, Math.min(exportPreviewHeight, maxExportH));
		footerH = 28 + exportPreviewHeight;
		footerY = panelY + panelH - footerH;

		canvasX = panelX + 8;
		canvasY = toolbarY + toolbarH + 4;
		canvasW = panelW - 16;
		canvasH = Math.max(48, footerY - canvasY - 5);

		buildToolbarRow1(st, innerX, toolbarY + 4, innerW, wideRow1);
		if (ultraWideColors) {
			int halfW = (innerW - 12) / 2;
			buildToolbarRow2(st, innerX, toolbarY + 24, halfW);
			buildToolbarRow3Shadow(st, innerX + halfW + 12, toolbarY + 24, innerW - halfW - 12);
		} else {
			buildToolbarRow2(st, innerX, toolbarY + 24, innerW);
			buildToolbarRow3Shadow(st, innerX, toolbarY + 44, innerW);
		}
		if (!wideRow1) {
			insertRowY = toolbarY + 64;
			buildToolbarRow4Insert(innerX, insertRowY, innerW);
		} else {
			insertRowY = -1;
		}
		buildExportFooter(innerX, footerY + 4, innerW);

		if (activePopover != PopoverKind.NONE) {
			buildActivePopover();
		}
	}

	private void buildToolbarRow1(TokenStyle st, int x, int y, int width, boolean wideRow1) {
		int cx = x;
		int maxRight = x + width;
		int h = 17;

		// Formatting group: B, I, ¬I, U, S, Obf
		cx = addToolBtn(cx, y, 17, h, Component.literal("B").withStyle(ChatFormatting.BOLD), st.bold(), 0,
			"Bold (applies to selection or typing)", () -> {
				doc.applyStyle(s -> s.withBold(!st.bold()));
				this.init();
			});
		cx = addToolBtn(cx, y, 16, h, Component.literal("I").withStyle(ChatFormatting.ITALIC), st.italic(), 0,
			"Italic (applies to selection or typing)", () -> {
				doc.applyStyle(s -> s.withItalic(!st.italic()));
				this.init();
			});
		cx = addToolBtn(cx, y, 22, h, Component.literal("¬I"), st.noItalic() && !st.italic(), 0,
			"Disable Italic (<!i> — prevents default item-name italics)", () -> {
				doc.applyStyle(s -> s.withNoItalic(!(st.noItalic() && !st.italic())));
				this.init();
			});
		cx = addToolBtn(cx, y, 17, h, Component.literal("U").withStyle(ChatFormatting.UNDERLINE), st.underlined(), 0,
			"Underlined (applies to selection or typing)", () -> {
				doc.applyStyle(s -> s.withUnderlined(!st.underlined()));
				this.init();
			});
		cx = addToolBtn(cx, y, 17, h, Component.literal("S").withStyle(ChatFormatting.STRIKETHROUGH), st.strikethrough(), 0,
			"Strikethrough (applies to selection or typing)", () -> {
				doc.applyStyle(s -> s.withStrikethrough(!st.strikethrough()));
				this.init();
			});
		cx = addToolBtn(cx, y, 25, h, Component.literal("Obf"), st.obfuscated(), 0,
			"Obfuscated / magic scrambling text", () -> {
				doc.applyStyle(s -> s.withObfuscated(!st.obfuscated()));
				this.init();
			});

		cx = addDivider(cx);

		// Font cycle group
		int fontIdx = getFontIdx(st.fontId());
		String fontText = width >= 470 ? ("Font: " + RichTextDocument.FONT_LABELS[fontIdx]) : RichTextDocument.FONT_LABELS[fontIdx];
		int fontW = Math.max(44, this.font.width(fontText) + 10);
		cx = addToolBtn(cx, y, fontW, h, Component.literal(fontText), fontIdx != 0, 0,
			"Cycle font: Default / Uniform / Alt / Illager", () -> {
				int next = (fontIdx + 1) % RichTextDocument.FONT_IDS.length;
				doc.applyStyle(s -> s.withFontId(RichTextDocument.FONT_IDS[next]));
				this.init();
			});

		cx = addDivider(cx);

		// Interactive group: Hover…, Click… (now has plenty of room on Row 1!)
		int hoverW = Math.max(46, this.font.width("Hover…") + 10);
		cx = addToolBtn(cx, y, hoverW, h, Component.literal("Hover…"),
			st.hasHover() || activePopover == PopoverKind.HOVER,
			st.hasHover() ? COL_LEGEND_HOVER : 0,
			"Add or edit Hover tooltip (MiniMessage) for selection or typing",
			() -> togglePopover(PopoverKind.HOVER, -1));

		// Top-right Undo / Redo + wide Close button in Row 1
		Component closeLbl = Component.translatable("ici.button.close");
		int closeW = Math.max(58, this.font.width(closeLbl) + 12);
		int closeX = maxRight - closeW;
		int undoBtnW = 19;
		int redoX = closeX - undoBtnW - 4;
		int undoX = redoX - undoBtnW - 3;

		int clickW = Math.max(44, this.font.width("Click…") + 10);
		if (cx + clickW <= undoX - 4) {
			cx = addToolBtn(cx, y, clickW, h, Component.literal("Click…"),
				st.hasClick() || activePopover == PopoverKind.CLICK,
				st.hasClick() ? COL_LEGEND_CLICK : 0,
				"Add or edit Click action (Run, Suggest, URL, Copy, Page)",
				() -> togglePopover(PopoverKind.CLICK, -1));
		}

		// Wide layout: center-right Insert group + Import with comfortable spacing
		if (wideRow1) {
			Component spriteLbl = Component.empty()
				.append(Component.object(new AtlasSprite(Identifier.withDefaultNamespace("items"), Identifier.withDefaultNamespace("item/diamond"))))
				.append(Component.literal(" Sprite"));
			int spriteW = Math.max(50, this.font.width(spriteLbl) + 10);
			int keyW = Math.max(38, this.font.width("Key…") + 9);
			int scoreW = Math.max(44, this.font.width("Score…") + 9);
			int selW = Math.max(54, this.font.width("Selector…") + 9);
			int transW = Math.max(44, this.font.width("Trans…") + 9);
			int importW = Math.max(46, this.font.width("Import") + 10);
			int insertGroupW = spriteW + 2 + keyW + 2 + scoreW + 2 + selW + 2 + transW + 10 + importW;

			// Center the insert group nicely in the remaining space between Click… and Undo
			int availLeft = cx + 10;
			int availRight = undoX - 10;
			int ix = availLeft + Math.max(0, (availRight - availLeft - insertGroupW) / 2);
			if (ix > cx + 4) {
				row1Dividers.add(ix - 5);
			}

			ix = addToolBtn(ix, y, spriteW, h, spriteLbl, false, COL_ACCENT_BLUE,
				"Insert an inline Atlas Sprite at the cursor", () -> {
					activePopover = PopoverKind.NONE;
					this.minecraft.gui.setScreen(new SpritePickerScreen(this, tag -> {
						doc.insertSprite(tag);
						showToast("Inserted " + tag);
					}));
				});
			ix = addToolBtn(ix, y, keyW, h, Component.literal("Key…"), activePopover == PopoverKind.KEYBIND, 0,
				"Insert an inline Keybind (e.g. key.jump)", () -> togglePopover(PopoverKind.KEYBIND, -1));
			ix = addToolBtn(ix, y, scoreW, h, Component.literal("Score…"), activePopover == PopoverKind.SCORE, 0,
				"Insert a live Scoreboard value (e.g. @s : kills)", () -> togglePopover(PopoverKind.SCORE, -1));
			ix = addToolBtn(ix, y, selW, h, Component.literal("Selector…"), activePopover == PopoverKind.SELECTOR, 0,
				"Insert an Entity Selector (e.g. @p, @s, @e[limit=1])", () -> togglePopover(PopoverKind.SELECTOR, -1));
			ix = addToolBtn(ix, y, transW, h, Component.literal("Trans…"), activePopover == PopoverKind.TRANSLATABLE, 0,
				"Insert a Translatable language key (e.g. item.minecraft.diamond)", () -> togglePopover(PopoverKind.TRANSLATABLE, -1));

			ix += 8;
			this.addRenderableWidget(
				new StyledButton(ix, y, importW, h, Component.literal("Import"), this::importFromClipboard, 0xFFA855F7)
					.withTooltipText("Import MiniMessage, /tellraw, /title, or plain text from clipboard")
			);
		}

		StyledButton undoBtn = new StyledButton(undoX, y, undoBtnW, h, Component.literal("←"), () -> {
			if (doc.undo()) {
				showToast("Undo");
				this.init();
			}
		}).withTooltipText("Undo (Ctrl+Z)");
		undoBtn.active = doc.canUndo();
		this.addRenderableWidget(undoBtn);

		StyledButton redoBtn = new StyledButton(redoX, y, undoBtnW, h, Component.literal("→"), () -> {
			if (doc.redo()) {
				showToast("Redo");
				this.init();
			}
		}).withTooltipText("Redo (Ctrl+Y)");
		redoBtn.active = doc.canRedo();
		this.addRenderableWidget(redoBtn);

		this.addRenderableWidget(
			new StyledButton(closeX, y, closeW, h, closeLbl, this::onClose)
				.withTooltipText("Close Text Studio (Esc)")
		);
	}

	private void buildToolbarRow4Insert(int x, int y, int width) {
		int h = 17;
		int maxRight = x + width;
		int cx = x + 38; // Leave space for "Ins:" label

		// Sprite
		Component spriteLbl = Component.empty()
			.append(Component.object(new AtlasSprite(Identifier.withDefaultNamespace("items"), Identifier.withDefaultNamespace("item/diamond"))))
			.append(Component.literal(" Sprite"));
		int spriteW = Math.max(50, this.font.width(spriteLbl) + 10);
		cx = addToolBtn(cx, y, spriteW, h, spriteLbl, false, COL_ACCENT_BLUE,
			"Insert an inline Atlas Sprite at the cursor", () -> {
				activePopover = PopoverKind.NONE;
				this.minecraft.gui.setScreen(new SpritePickerScreen(this, tag -> {
					doc.insertSprite(tag);
					showToast("Inserted " + tag);
				}));
			});

		// Keybind
		int keyW = Math.max(38, this.font.width("Key…") + 9);
		cx = addToolBtn(cx, y, keyW, h, Component.literal("Key…"), activePopover == PopoverKind.KEYBIND, 0,
			"Insert an inline Keybind (e.g. key.jump)", () -> togglePopover(PopoverKind.KEYBIND, -1));

		// Score
		int scoreW = Math.max(44, this.font.width("Score…") + 9);
		cx = addToolBtn(cx, y, scoreW, h, Component.literal("Score…"), activePopover == PopoverKind.SCORE, 0,
			"Insert a live Scoreboard value (e.g. @s : kills)", () -> togglePopover(PopoverKind.SCORE, -1));

		// Selector
		int selW = Math.max(54, this.font.width("Selector…") + 9);
		cx = addToolBtn(cx, y, selW, h, Component.literal("Selector…"), activePopover == PopoverKind.SELECTOR, 0,
			"Insert an Entity Selector (e.g. @p, @s, @e[type=pig])", () -> togglePopover(PopoverKind.SELECTOR, -1));

		// Translatable
		int transW = Math.max(44, this.font.width("Trans…") + 9);
		int importW = Math.max(46, this.font.width("Import") + 10);
		int importX = maxRight - importW;
		if (cx + transW <= importX - 6) {
			addToolBtn(cx, y, transW, h, Component.literal("Trans…"), activePopover == PopoverKind.TRANSLATABLE, 0,
				"Insert a Translatable language key (e.g. item.minecraft.diamond)", () -> togglePopover(PopoverKind.TRANSLATABLE, -1));
		}

		// Right-aligned separated Import button
		this.addRenderableWidget(
			new StyledButton(importX, y, importW, h, Component.literal("Import"), this::importFromClipboard, 0xFFA855F7)
				.withTooltipText("Import MiniMessage, /tellraw, /title, or plain text from clipboard")
		);
	}

	private void buildToolbarRow2(TokenStyle st, int x, int y, int width) {
		int h = 17;
		int maxRight = x + width;

		// 16 clickable Vanilla color swatches (with "Text" label space on left)
		boolean compact = width < 500;
		int lblW = 38;
		swatchSize = compact ? 10 : 11;
		swatchStep = compact ? 11 : 12;
		swatchStartX = x + lblW;
		swatchStartY = y + (h - swatchSize) / 2;

		int cx = swatchStartX + RichTextDocument.VANILLA_COLORS.length * swatchStep + 4;

		String defLabel = compact ? "Def" : "Default";
		int defW = Math.max(26, this.font.width(defLabel) + 8);
		cx = addToolBtn(cx, y, defW, h, Component.literal(defLabel), st.colorRgb() == null, 0,
			"Reset text color to default (white/uncolored)", () -> {
				doc.applyStyle(s -> s.withColorRgb(null));
				this.init();
			});

		int hexRgb = st.colorRgb() != null ? st.colorRgb() : 0x5BCEFA;
		int hexW = Math.max(32, this.font.width("Hex…") + 8);
		cx = addToolBtn(cx, y, hexW, h, Component.literal("Hex…").withColor(hexRgb), activePopover == PopoverKind.HEX && !popoverForShadow, 0,
			"Pick a custom #RRGGBB hex text color", () -> { popoverForShadow = false; togglePopover(PopoverKind.HEX, -1); });

		Component gradLbl = MiniMessageParser.parse("<gradient:#FF5555:#5555FF>Grad…</gradient>");
		int gradW = Math.max(34, this.font.width(gradLbl) + 8);
		cx = addToolBtn(cx, y, gradW, h, gradLbl, activePopover == PopoverKind.GRADIENT && !popoverForShadow, 0,
			"Apply a 2-color smooth gradient to selected text", () -> { popoverForShadow = false; togglePopover(PopoverKind.GRADIENT, -1); });

		Component prideLbl = MiniMessageParser.parse("<pride:trans>Pride…</pride>");
		int prideW = Math.max(36, this.font.width(prideLbl) + 8);
		cx = addToolBtn(cx, y, prideW, h, prideLbl, activePopover == PopoverKind.PRIDE && !popoverForShadow, 0,
			"Apply a Pride flag gradient to selected text", () -> { popoverForShadow = false; togglePopover(PopoverKind.PRIDE, -1); });

		Component rainbowLbl = MiniMessageParser.parse("<rainbow>Rainbow</rainbow>");
		int rainbowW = Math.max(44, this.font.width(rainbowLbl) + 8);
		if (cx + rainbowW <= maxRight) {
			addToolBtn(cx, y, rainbowW, h, rainbowLbl, false, 0,
				"Apply a Rainbow spectrum to selected text", () -> {
					if (doc.applyGradientToSelection(null, true)) {
						showToast("Applied Rainbow gradient to selection!");
					} else {
						showToast("Select text first to apply Rainbow gradient!");
					}
					this.init();
				});
		}
	}

	private void buildToolbarRow3Shadow(TokenStyle st, int x, int y, int width) {
		int h = 17;
		int maxRight = x + width;
		int lblW = 38;
		shadowSwatchStartX = x + lblW;
		shadowSwatchStartY = y + (h - swatchSize) / 2;

		int cx = shadowSwatchStartX + RichTextDocument.VANILLA_COLORS.length * swatchStep + 4;

		int autoW = Math.max(28, this.font.width("Auto") + 8);
		cx = addToolBtn(cx, y, autoW, h, Component.literal("Auto"), "default".equals(st.shadowMode()), 0,
			"Use Vanilla automatic drop shadow", () -> {
				doc.applyStyle(s -> s.withShadow("default", s.shadowHex()));
				this.init();
			});

		int noneW = Math.max(30, this.font.width("None") + 8);
		cx = addToolBtn(cx, y, noneW, h, Component.literal("None"), "none".equals(st.shadowMode()), 0,
			"Disable drop shadow completely (transparent)", () -> {
				doc.applyStyle(s -> s.withShadow("none", s.shadowHex()));
				this.init();
			});

		int hexW = Math.max(32, this.font.width("Hex…") + 8);
		cx = addToolBtn(cx, y, hexW, h, Component.literal("Hex…"), activePopover == PopoverKind.SHADOW, 0,
			"Pick a custom #AARRGGBB shadow color (including alpha)", () -> { popoverForShadow = true; togglePopover(PopoverKind.SHADOW, -1); });

		Component gradLbl = MiniMessageParser.parse("<gradient:#FF5555:#5555FF>Grad…</gradient>");
		int gradW = Math.max(34, this.font.width(gradLbl) + 8);
		if (cx + gradW <= maxRight) {
			cx = addToolBtn(cx, y, gradW, h, gradLbl, activePopover == PopoverKind.GRADIENT && popoverForShadow, 0,
				"Apply a 2-color shadow gradient across selected text", () -> { popoverForShadow = true; togglePopover(PopoverKind.GRADIENT, -1); });
		}

		Component prideLbl = MiniMessageParser.parse("<pride:trans>Pride…</pride>");
		int prideW = Math.max(36, this.font.width(prideLbl) + 8);
		if (cx + prideW <= maxRight) {
			cx = addToolBtn(cx, y, prideW, h, prideLbl, activePopover == PopoverKind.PRIDE && popoverForShadow, 0,
				"Apply a Pride flag shadow gradient across selected text", () -> { popoverForShadow = true; togglePopover(PopoverKind.PRIDE, -1); });
		}

		Component rainbowLbl = MiniMessageParser.parse("<rainbow>Rainbow</rainbow>");
		int rainbowW = Math.max(44, this.font.width(rainbowLbl) + 8);
		if (cx + rainbowW <= maxRight) {
			addToolBtn(cx, y, rainbowW, h, rainbowLbl, false, 0,
				"Apply a Rainbow shadow spectrum across selected text", () -> {
					if (doc.applyShadowGradientToSelection(null, true)) {
						showToast("Applied Rainbow shadow to selection!");
					} else {
						showToast("Select text first to apply Rainbow shadow!");
					}
					this.init();
				});
		}
	}

	private void buildExportFooter(int x, int y, int width) {
		int h = 17;
		String scope = TARGET_SCOPES[targetScopeIdx];
		int cx = x;

		int scopeW = 28;
		this.addRenderableWidget(
			new StyledButton(cx, y, scopeW, h, Component.literal(scope).withColor(0xFBBF24), () -> {
				targetScopeIdx = (targetScopeIdx + 1) % TARGET_SCOPES.length;
				this.init();
			}, 0xFFFBBF24).withTooltipText("Cycle target selector (@a, @s, @p, @r)")
		);
		cx += scopeW + 4;

		String[] formats = exportFormats();
		for (int i = 0; i < formats.length; i++) {
			final int idx = i;
			String fmt = formats[i];
			int bw = Math.max(36, this.font.width(fmt) + 10);
			this.addRenderableWidget(
				new StyledButton(cx, y, bw, h, Component.literal(fmt), () -> {
					exportFormatIdx = idx;
					this.init();
				}, i == exportFormatIdx ? COL_ACCENT_BLUE : 0)
					.setHighlighted(i == exportFormatIdx)
					.withTooltipText("Preview & export as " + fmt)
			);
			cx += bw + 3;
		}

		int rightX = x + width;
		if (onApplyToItem != null) {
			int applyW = 78;
			rightX -= applyW;
			this.addRenderableWidget(
				new StyledButton(rightX, y, applyW, h, Component.literal("Apply to Item"), () -> {
					onApplyToItem.accept(doc.toComponent());
					this.onClose();
				}, COL_ACCENT_GREEN).withTooltipText("Write this formatted text back to the item component")
			);
			rightX -= 4;
		}

		int copyW = 54;
		rightX -= copyW;
		this.addRenderableWidget(
			new StyledButton(rightX, y, copyW, h, Component.literal("Copy"), () -> {
				String out = computeCurrentExportString();
				if (this.minecraft != null) {
					this.minecraft.keyboardHandler.setClipboard(out);
					showToast("Copied " + formats[exportFormatIdx] + " (" + out.length() + " chars)!");
				}
			}, COL_ACCENT_GREEN).withTooltipText("Copy the generated " + formats[exportFormatIdx] + " output below to clipboard")
		);
	}

	private String computeCurrentExportString() {
		String scope = TARGET_SCOPES[targetScopeIdx];
		if (exportFormatIdx == 4) {
			return doc.toMiniMessage();
		}
		if (this.minecraft == null || this.minecraft.level == null) {
			return doc.toMiniMessage();
		}
		HolderLookup.Provider registries = this.minecraft.level.registryAccess();
		Component comp = doc.toComponent();
		return switch (exportFormatIdx) {
			case 0 -> "/tellraw " + scope + " " + ComponentCodecHelper.encodeToCompactJson(DataComponents.CUSTOM_NAME, comp, registries);
			case 1 -> "/title " + scope + " title " + ComponentCodecHelper.encodeToCompactJson(DataComponents.CUSTOM_NAME, comp, registries);
			case 2 -> ComponentCodecHelper.encodeToCompactJson(DataComponents.CUSTOM_NAME, comp, registries);
			case 3 -> ComponentCodecHelper.encodeToSnbt(DataComponents.CUSTOM_NAME, comp, registries);
			default -> doc.toMiniMessage();
		};
	}

	private void buildActivePopover() {
		int centerX = panelX + panelW / 2;
		int topY = canvasY + 6;

		switch (activePopover) {
			case HEX -> {
				popW = 196;
				popH = 58;
				popX = clampPopoverX(centerX - popW / 2, popW);
				popY = topY;

				EditBox hexBox = new EditBox(this.font, popX + 30, popY + 22, 86, 16, Component.literal("Hex"));
				hexBox.setMaxLength(10);
				hexBox.setHint(Component.literal("#RRGGBB"));
				hexBox.setValue(draftHex);
				hexBox.setResponder(v -> draftHex = v.trim());
				this.addRenderableWidget(hexBox);
				this.setFocused(hexBox);

				this.addRenderableWidget(
					new StyledButton(popX + 122, popY + 22, 64, 16, Component.literal("Apply"), () -> {
						Integer rgb = RichTextDocument.parseHexRgb(draftHex);
						if (rgb == null) {
							showToast("Invalid hex! Use #RRGGBB.");
							return;
						}
						applyTargetStyle(s -> s.withColorRgb(rgb));
						closePopover();
					}, COL_ACCENT_GREEN).withTooltipText("Apply custom hex color to selection or typing")
				);
				addPopoverCloseBtn();
			}
			case GRADIENT -> {
				popW = 246;
				popH = 74;
				popX = clampPopoverX(centerX - popW / 2, popW);
				popY = topY;

				EditBox startBox = new EditBox(this.font, popX + 10, popY + 22, 72, 16, Component.literal("Start"));
				startBox.setMaxLength(10);
				startBox.setValue(draftGradStart);
				startBox.setResponder(v -> draftGradStart = v.trim());
				this.addRenderableWidget(startBox);
				this.setFocused(startBox);

				EditBox endBox = new EditBox(this.font, popX + 98, popY + 22, 72, 16, Component.literal("End"));
				endBox.setMaxLength(10);
				endBox.setValue(draftGradEnd);
				endBox.setResponder(v -> draftGradEnd = v.trim());
				this.addRenderableWidget(endBox);

				this.addRenderableWidget(
					new StyledButton(popX + 176, popY + 22, 60, 16, Component.literal("Apply"), () -> {
						Integer c1 = RichTextDocument.parseHexRgb(draftGradStart);
						Integer c2 = RichTextDocument.parseHexRgb(draftGradEnd);
						if (c1 == null || c2 == null) {
							showToast("Use valid #RRGGBB colors for Start & End.");
							return;
						}
						boolean ok = popoverForShadow
							? doc.applyShadowGradientToSelection(new int[]{c1, c2}, false)
							: doc.applyGradientToSelection(new int[]{c1, c2}, false);
						if (ok) {
							showToast(popoverForShadow ? "Applied shadow gradient!" : "Applied text gradient!");
						} else {
							showToast("Select text first to apply a gradient!");
						}
						closePopover();
					}, COL_ACCENT_GREEN).withTooltipText("Interpolate gradient across selected characters")
				);
				addPopoverCloseBtn();
			}
			case PRIDE -> {
				popW = 256;
				popH = 68;
				popX = clampPopoverX(centerX - popW / 2, popW);
				popY = topY;

				int bw = 56;
				int bh = 18;
				for (int i = 0; i < RichTextDocument.PRIDE_FLAG_IDS.length; i++) {
					final int flagIdx = i;
					int col = i % 4;
					int row = i / 4;
					int bx = popX + 10 + col * (bw + 4);
					int by = popY + 22 + row * (bh + 4);
					String id = RichTextDocument.PRIDE_FLAG_IDS[i];
					String label = RichTextDocument.PRIDE_FLAG_LABELS[i];
					Component colored = MiniMessageParser.parse("<pride:" + id + ">" + label + "</pride>");
					this.addRenderableWidget(
						new StyledButton(bx, by, bw, bh, colored, () -> {
							boolean ok = popoverForShadow
								? doc.applyShadowGradientToSelection(RichTextDocument.PRIDE_FLAG_PALETTES[flagIdx], false)
								: doc.applyGradientToSelection(RichTextDocument.PRIDE_FLAG_PALETTES[flagIdx], false);
							if (ok) {
								showToast((popoverForShadow ? "Applied shadow " : "Applied ") + label + " flag gradient!");
							} else {
								showToast("Select text first to apply " + label + " gradient!");
							}
							closePopover();
						}).withTooltipText("Apply " + label + " Pride flag gradient to selected text")
					);
				}
				addPopoverCloseBtn();
			}
			case SHADOW -> {
				popW = 224;
				popH = 74;
				popX = clampPopoverX(panelX + panelW - popW - 12, popW);
				popY = topY;

				int bx = popX + 10;
				int by = popY + 22;
				this.addRenderableWidget(
					new StyledButton(bx, by, 62, 16, Component.literal("Auto"), () -> {
						draftShadowMode = "default";
						applyTargetStyle(s -> s.withShadow("default", draftShadowHex));
						closePopover();
					}).setHighlighted("default".equals(draftShadowMode))
						.withTooltipText("Use Vanilla automatic drop shadow")
				);
				this.addRenderableWidget(
					new StyledButton(bx + 66, by, 62, 16, Component.literal("None"), () -> {
						draftShadowMode = "none";
						applyTargetStyle(s -> s.withShadow("none", draftShadowHex));
						closePopover();
					}).setHighlighted("none".equals(draftShadowMode))
						.withTooltipText("Disable text drop shadow completely")
				);
				this.addRenderableWidget(
					new StyledButton(bx + 132, by, 72, 16, Component.literal("Custom"), () -> {
						draftShadowMode = "custom";
						this.init();
					}).setHighlighted("custom".equals(draftShadowMode))
						.withTooltipText("Use a custom #AARRGGBB shadow color")
				);

				EditBox shBox = new EditBox(this.font, popX + 10, popY + 46, 126, 16, Component.literal("Shadow"));
				shBox.setMaxLength(10);
				shBox.setHint(Component.literal("#AARRGGBB"));
				shBox.setValue(draftShadowHex);
				shBox.setResponder(v -> {
					draftShadowHex = v.trim();
					draftShadowMode = "custom";
				});
				this.addRenderableWidget(shBox);
				if ("custom".equals(draftShadowMode)) {
					this.setFocused(shBox);
				}

				this.addRenderableWidget(
					new StyledButton(popX + 142, popY + 46, 72, 16, Component.literal("Apply"), () -> {
						if ("custom".equals(draftShadowMode) && RichTextDocument.parseHexArgb(draftShadowHex) == null) {
							showToast("Invalid shadow hex! Use #AARRGGBB or #RRGGBB.");
							return;
						}
						applyTargetStyle(s -> s.withShadow(draftShadowMode, draftShadowHex));
						closePopover();
					}, COL_ACCENT_GREEN).withTooltipText("Apply shadow setting to selection or typing")
				);
				addPopoverCloseBtn();
			}
			case KEYBIND -> {
				popW = 266;
				popH = 84;
				popX = clampPopoverX(centerX - popW / 2, popW);
				popY = topY;

				EditBox keyBox = new EditBox(this.font, popX + 10, popY + 22, 176, 16, Component.literal("Keybind"));
				keyBox.setMaxLength(128);
				keyBox.setHint(Component.literal("key.jump"));
				keyBox.setValue(draftKeybind);
				keyBox.setResponder(v -> draftKeybind = v.trim());
				this.addRenderableWidget(keyBox);
				this.setFocused(keyBox);

				this.addRenderableWidget(
					new StyledButton(popX + 192, popY + 22, 64, 16, Component.literal("Insert"), () -> {
						if (draftKeybind.isBlank()) {
							showToast("Enter a keybind ID (e.g. key.jump).");
							return;
						}
						doc.insertKeybind(draftKeybind);
						showToast("Inserted <key:" + draftKeybind + ">");
						closePopover();
					}, COL_ACCENT_GREEN).withTooltipText("Insert keybind token at the cursor")
				);

				int px = popX + 10;
				int py = popY + 44;
				for (String preset : KEYBIND_PRESETS) {
					int pw = this.font.width(preset) + 8;
					if (px + pw > popX + popW - 10) {
						px = popX + 10;
						py += 18;
					}
					this.addRenderableWidget(
						new StyledButton(px, py, pw, 15, Component.literal(preset), () -> {
							draftKeybind = preset;
							doc.insertKeybind(preset);
							showToast("Inserted <key:" + preset + ">");
							closePopover();
						}).withTooltipText("Insert " + preset)
					);
					px += pw + 3;
				}
				addPopoverCloseBtn();
			}
			case HOVER -> {
				popW = Math.min(340, panelW - 24);
				popH = 84;
				popX = clampPopoverX(panelX + panelW - popW - 12, popW);
				popY = topY;

				EditBox hoverBox = new EditBox(this.font, popX + 10, popY + 22, popW - 20, 16, Component.literal("Hover"));
				hoverBox.setMaxLength(512);
				hoverBox.setHint(Component.literal("Hover text (MiniMessage supported, e.g. <gold>Click me!)"));
				hoverBox.setValue(draftHoverText);
				hoverBox.setResponder(v -> draftHoverText = v);
				this.addRenderableWidget(hoverBox);
				this.setFocused(hoverBox);

				this.addRenderableWidget(
					new StyledButton(popX + popW - 134, popY + 60, 58, 16, Component.literal("Clear"), () -> {
						draftHoverText = "";
						applyTargetStyle(s -> s.withHoverText(""));
						closePopover();
					}, COL_ACCENT_RED).withTooltipText("Remove hover tooltip from selection")
				);
				this.addRenderableWidget(
					new StyledButton(popX + popW - 72, popY + 60, 62, 16, Component.literal("Apply"), () -> {
						applyTargetStyle(s -> s.withHoverText(draftHoverText));
						closePopover();
					}, COL_LEGEND_HOVER).withTooltipText("Apply hover tooltip to selection or typing")
				);
				addPopoverCloseBtn();
			}
			case CLICK -> {
				popW = Math.min(350, panelW - 24);
				popH = 86;
				popX = clampPopoverX(panelX + panelW - popW - 12, popW);
				popY = topY;

				int ax = popX + 10;
				for (String[] act : CLICK_ACTIONS) {
					int aw = Math.max(30, this.font.width(act[0]) + 9);
					this.addRenderableWidget(
						new StyledButton(ax, popY + 22, aw, 16, Component.literal(act[0]), () -> {
							draftClickAction = act[1];
							if ("none".equals(act[1])) {
								applyTargetStyle(s -> s.withClick("none", ""));
								closePopover();
							} else {
								this.init();
							}
						}).setHighlighted(act[1].equals(draftClickAction))
							.withTooltipText("Click action: " + act[1])
					);
					ax += aw + 3;
				}

				EditBox valBox = new EditBox(this.font, popX + 10, popY + 42, popW - 20, 16, Component.literal("ClickValue"));
				valBox.setMaxLength(512);
				valBox.setHint(Component.literal("open_url".equals(draftClickAction) ? "https://example.com" : "/say Hello!"));
				valBox.setValue(draftClickValue);
				valBox.setResponder(v -> draftClickValue = v);
				this.addRenderableWidget(valBox);
				this.setFocused(valBox);

				this.addRenderableWidget(
					new StyledButton(popX + 10, popY + 63, 44, 16, Component.literal("Test"), () -> {
						if ("none".equals(draftClickAction) || draftClickValue.isBlank()) {
							showToast("Enter a click value first.");
						} else if ("copy_to_clipboard".equals(draftClickAction) && this.minecraft != null) {
							this.minecraft.keyboardHandler.setClipboard(draftClickValue);
							showToast("Click Test: Copied '" + draftClickValue + "'!");
						} else {
							showToast("Click Test [" + draftClickAction + "]: " + draftClickValue);
						}
					}).withTooltipText("Test this click event")
				);

				this.addRenderableWidget(
					new StyledButton(popX + popW - 134, popY + 63, 58, 16, Component.literal("Clear"), () -> {
						draftClickAction = "none";
						draftClickValue = "";
						applyTargetStyle(s -> s.withClick("none", ""));
						closePopover();
					}, COL_ACCENT_RED).withTooltipText("Remove click event from selection")
				);
				this.addRenderableWidget(
					new StyledButton(popX + popW - 72, popY + 63, 62, 16, Component.literal("Apply"), () -> {
						applyTargetStyle(s -> s.withClick(draftClickAction, draftClickValue));
						closePopover();
					}, COL_LEGEND_CLICK).withTooltipText("Apply click action to selection or typing")
				);
				addPopoverCloseBtn();
			}
			case SCORE -> {
				popW = 264;
				popH = 66;
				popX = clampPopoverX(centerX - popW / 2, popW);
				popY = topY;

				EditBox targetBox = new EditBox(this.font, popX + 10, popY + 22, 82, 16, Component.literal("Target"));
				targetBox.setMaxLength(64);
				targetBox.setHint(Component.literal("@s / Player"));
				targetBox.setValue(draftScoreTarget);
				targetBox.setResponder(v -> draftScoreTarget = v.trim());
				this.addRenderableWidget(targetBox);
				this.setFocused(targetBox);

				EditBox objBox = new EditBox(this.font, popX + 98, popY + 22, 94, 16, Component.literal("Objective"));
				objBox.setMaxLength(64);
				objBox.setHint(Component.literal("kills"));
				objBox.setValue(draftScoreObj);
				objBox.setResponder(v -> draftScoreObj = v.trim());
				this.addRenderableWidget(objBox);

				this.addRenderableWidget(
					new StyledButton(popX + 198, popY + 22, 56, 16, Component.literal("Insert"), () -> {
						doc.insertScore(draftScoreTarget, draftScoreObj);
						showToast("Inserted score " + draftScoreTarget + ":" + draftScoreObj);
						closePopover();
					}, COL_ACCENT_GREEN).withTooltipText("Insert scoreboard token at cursor")
				);
				addPopoverCloseBtn();
			}
			case SELECTOR -> {
				popW = 264;
				popH = 62;
				popX = clampPopoverX(centerX - popW / 2, popW);
				popY = topY;

				EditBox selBox = new EditBox(this.font, popX + 10, popY + 22, 182, 16, Component.literal("Selector"));
				selBox.setMaxLength(128);
				selBox.setHint(Component.literal("@p / @s / @e[limit=1]"));
				selBox.setValue(draftSelector);
				selBox.setResponder(v -> draftSelector = v.trim());
				this.addRenderableWidget(selBox);
				this.setFocused(selBox);

				this.addRenderableWidget(
					new StyledButton(popX + 198, popY + 22, 56, 16, Component.literal("Insert"), () -> {
						doc.insertSelector(draftSelector);
						showToast("Inserted selector " + draftSelector);
						closePopover();
					}, COL_ACCENT_GREEN).withTooltipText("Insert entity selector token at cursor")
				);
				addPopoverCloseBtn();
			}
			case TRANSLATABLE -> {
				popW = 280;
				popH = 62;
				popX = clampPopoverX(centerX - popW / 2, popW);
				popY = topY;

				EditBox transBox = new EditBox(this.font, popX + 10, popY + 22, 198, 16, Component.literal("Key"));
				transBox.setMaxLength(128);
				transBox.setHint(Component.literal("item.minecraft.diamond"));
				transBox.setValue(draftTransKey);
				transBox.setResponder(v -> draftTransKey = v.trim());
				this.addRenderableWidget(transBox);
				this.setFocused(transBox);

				this.addRenderableWidget(
					new StyledButton(popX + 214, popY + 22, 56, 16, Component.literal("Insert"), () -> {
						doc.insertTranslatable(draftTransKey);
						showToast("Inserted translatable " + draftTransKey);
						closePopover();
					}, COL_ACCENT_GREEN).withTooltipText("Insert translatable key token at cursor")
				);
				addPopoverCloseBtn();
			}
			default -> {}
		}
	}

	private void addPopoverCloseBtn() {
		this.addRenderableWidget(
			new StyledButton(popX + popW - 19, popY + 3, 15, 14, Component.literal("×"), this::closePopover)
				.withTooltipText("Close popover (Esc)")
		);
	}

	private int clampPopoverX(int desiredX, int w) {
		return Math.max(panelX + 8, Math.min(desiredX, panelX + panelW - w - 8));
	}

	private int addToolBtn(int x, int y, int w, int h, Component label, boolean active, int accent, String tooltip, Runnable action) {
		this.addRenderableWidget(
			new StyledButton(x, y, w, h, label, action, accent)
				.setHighlighted(active)
				.withTooltipText(tooltip)
		);
		return x + w + 2;
	}

	private int addFooterBtn(int x, int y, int h, String label, int accent, String tooltip, Runnable action) {
		int w = Math.max(38, this.font.width(label) + 10);
		if (x + w > panelX + panelW - 58) return x;
		this.addRenderableWidget(
			new StyledButton(x, y, w, h, Component.literal(label), action, accent)
				.withTooltipText(tooltip)
		);
		return x + w + 3;
	}

	private int addDivider(int x) {
		row1Dividers.add(x + 2);
		return x + 6;
	}

	private static int getFontIdx(String fontId) {
		for (int i = 0; i < RichTextDocument.FONT_IDS.length; i++) {
			if (RichTextDocument.FONT_IDS[i].equals(fontId)) return i;
		}
		return 0;
	}

	private void importFromClipboard() {
		if (this.minecraft == null) return;
		String clip = this.minecraft.keyboardHandler.getClipboard();
		if (clip == null || clip.isBlank()) {
			showToast("Clipboard is empty.");
			return;
		}
		doc.importFromClipboard(clip);
		canvasScrollY = 0;
		showToast("Imported from clipboard!");
		this.init();
	}

	private void copyExport(String prefix, boolean asJson) {
		if (this.minecraft == null || this.minecraft.level == null) return;
		HolderLookup.Provider registries = this.minecraft.level.registryAccess();
		Component comp = doc.toComponent();
		String encoded = asJson
			? ComponentCodecHelper.encodeToCompactJson(DataComponents.CUSTOM_NAME, comp, registries)
			: ComponentCodecHelper.encodeToSnbt(DataComponents.CUSTOM_NAME, comp, registries);
		this.minecraft.keyboardHandler.setClipboard(prefix + encoded);
		showToast(prefix.isEmpty() ? "Copied to clipboard!" : "Copied " + prefix.trim() + " to clipboard!");
	}

	private void openTokenContextMenu(int tokenIdx, int mx, int my) {
		ensureInitialized();
		if (tokenIdx < 0 || tokenIdx >= doc.size()) return;
		DocToken tok = doc.tokens().get(tokenIdx);
		List<ContextAction> actions = new ArrayList<>();

		if (tok.kind == DocToken.Kind.SPRITE) {
			actions.add(new ContextAction("Change Sprite…", COL_ACCENT_BLUE, () -> {
				this.minecraft.gui.setScreen(new SpritePickerScreen(this, tag -> {
					tok.spriteTag = tag;
					showToast("Updated sprite to " + tag);
				}));
			}));
			actions.add(new ContextAction("Edit Hover…", COL_LEGEND_HOVER, () -> togglePopover(PopoverKind.HOVER, tokenIdx)));
			actions.add(new ContextAction("Edit Click…", COL_LEGEND_CLICK, () -> togglePopover(PopoverKind.CLICK, tokenIdx)));
			actions.add(new ContextAction("Delete", COL_ACCENT_RED, () -> {
				doc.deleteTokenAt(tokenIdx);
				this.init();
			}));
		} else if (tok.kind == DocToken.Kind.KEYBIND) {
			actions.add(new ContextAction("Edit Hover…", COL_LEGEND_HOVER, () -> togglePopover(PopoverKind.HOVER, tokenIdx)));
			actions.add(new ContextAction("Edit Click…", COL_LEGEND_CLICK, () -> togglePopover(PopoverKind.CLICK, tokenIdx)));
			actions.add(new ContextAction("Delete", COL_ACCENT_RED, () -> {
				doc.deleteTokenAt(tokenIdx);
				this.init();
			}));
		} else {
			if (!doc.hasSelection() || tokenIdx < doc.getSelectionStart() || tokenIdx >= doc.getSelectionEnd()) {
				doc.selectWordAt(tokenIdx);
			}
			actions.add(new ContextAction("Edit Hover…", COL_LEGEND_HOVER, () -> togglePopover(PopoverKind.HOVER, -1)));
			actions.add(new ContextAction("Edit Click…", COL_LEGEND_CLICK, () -> togglePopover(PopoverKind.CLICK, -1)));
			actions.add(new ContextAction("Copy", COL_TEXT_PRIMARY, this::copySelectionToClipboard));
			actions.add(new ContextAction("Paste", COL_TEXT_PRIMARY, this::pasteFromClipboard));
			actions.add(new ContextAction("Select All", COL_TEXT_PRIMARY, () -> {
				doc.selectAll();
				this.init();
			}));
		}

		ctxMenuActions = actions;
		ctxMenuW = 112;
		int menuH = actions.size() * 17 + 6;
		ctxMenuX = Math.min(mx, this.width - ctxMenuW - 6);
		ctxMenuY = Math.min(my, this.height - menuH - 6);
		contextMenuOpen = true;
	}

	private void copySelectionToClipboard() {
		if (this.minecraft == null) return;
		if (!doc.hasSelection()) {
			showToast("Nothing selected to copy.");
			return;
		}
		this.minecraft.keyboardHandler.setClipboard(doc.getSelectedMiniMessage());
		showToast("Copied selection!");
	}

	private void pasteFromClipboard() {
		if (this.minecraft == null) return;
		String clip = this.minecraft.keyboardHandler.getClipboard();
		if (clip != null && !clip.isEmpty()) {
			doc.pasteFromClipboard(clip);
			this.init();
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		ensureInitialized();
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);

		// --- 2-Row Toolbar background ---
		drawPanel(graphics, panelX + 2, toolbarY, panelW - 4, toolbarH, COL_BG_TOOLBAR, COL_BORDER);
		for (int dx : row1Dividers) {
			graphics.fill(dx, toolbarY + 5, dx + 1, toolbarY + 20, COL_DIVIDER);
		}

		// Draw Row 4 ("Ins:") label only when Row 4 is separate
		if (insertRowY >= 0) {
			graphics.text(this.font, "Ins:", panelX + 10, insertRowY + 4, COL_TEXT_MUTED);
		}

		// Draw Row 2 ("Text:") & Shadow ("Shdw:") 16 Vanilla Color Swatches
		hoveredSwatchIdx = -1;
		hoveredShadowSwatchIdx = -1;
		TokenStyle tbStyle = doc.getToolbarStyle();
		if (swatchStartX >= 0) {
			graphics.text(this.font, "Text:", swatchStartX - 36, swatchStartY + 2, COL_TEXT_MUTED);
			for (int i = 0; i < RichTextDocument.VANILLA_COLORS.length; i++) {
				int sx = swatchStartX + i * swatchStep;
				int sy = swatchStartY;
				int rgb = RichTextDocument.VANILLA_COLORS[i];
				graphics.fill(sx, sy, sx + swatchSize, sy + swatchSize, 0xFF000000 | rgb);
				boolean selected = tbStyle.colorRgb() != null && tbStyle.colorRgb() == rgb;
				boolean hovered = activePopover == PopoverKind.NONE && !contextMenuOpen
					&& mouseX >= sx && mouseX < sx + swatchSize && mouseY >= sy && mouseY < sy + swatchSize;
				if (hovered) hoveredSwatchIdx = i;
				int border = selected ? 0xFFFFFFFF : (hovered ? COL_ACCENT_BLUE : 0xFF334155);
				drawBorder(graphics, sx, sy, swatchSize, swatchSize, border);
			}
		}
		if (shadowSwatchStartX >= 0) {
			graphics.text(this.font, "Shdw:", shadowSwatchStartX - 36, shadowSwatchStartY + 2, COL_TEXT_MUTED);
			for (int i = 0; i < RichTextDocument.VANILLA_COLORS.length; i++) {
				int sx = shadowSwatchStartX + i * swatchStep;
				int sy = shadowSwatchStartY;
				int rgb = RichTextDocument.VANILLA_COLORS[i];
				graphics.fill(sx, sy, sx + swatchSize, sy + swatchSize, 0xFF000000 | rgb);
				String hexMatch = String.format("#FF%06X", rgb);
				boolean selected = "custom".equals(tbStyle.shadowMode()) && hexMatch.equalsIgnoreCase(tbStyle.shadowHex());
				boolean hovered = activePopover == PopoverKind.NONE && !contextMenuOpen
					&& mouseX >= sx && mouseX < sx + swatchSize && mouseY >= sy && mouseY < sy + swatchSize;
				if (hovered) hoveredShadowSwatchIdx = i;
				int border = selected ? 0xFFFFFFFF : (hovered ? COL_ACCENT_BLUE : 0xFF334155);
				drawBorder(graphics, sx, sy, swatchSize, swatchSize, border);
			}
		}

		// --- WYSIWYG Document Canvas ---
		drawPanel(graphics, canvasX, canvasY, canvasW, canvasH, COL_BG_CANVAS, COL_BORDER);
		String docHeader = doc.hasSelection()
			? "Document · " + doc.getSelectionLength() + " selected"
			: "Document · Click & type directly";
		graphics.text(this.font, docHeader, canvasX + 10, canvasY + 6, COL_ACCENT_BLUE);

		// Top-right Colorblind-Safe Legend: Top Blue Bar = Hover, Bottom Gold Bar = Click
		int legY = canvasY + 6;
		int clickLblW = this.font.width("Click");
		int hoverLblW = this.font.width("Hover");
		int clickX = canvasX + canvasW - 10 - clickLblW;
		int hoverX = clickX - 20 - hoverLblW;
		if (hoverX > canvasX + 150) {
			graphics.fill(hoverX - 11, legY, hoverX - 2, legY + 2, COL_LEGEND_HOVER);
			graphics.fill(hoverX - 11, legY + 2, hoverX - 2, legY + 8, COL_HIGHLIGHT_HOVER);
			graphics.text(this.font, "Hover", hoverX, legY, COL_TEXT_MUTED);

			graphics.fill(clickX - 11, legY, clickX - 2, legY + 6, COL_HIGHLIGHT_CLICK);
			graphics.fill(clickX - 11, legY + 6, clickX - 2, legY + 8, COL_LEGEND_CLICK);
			graphics.text(this.font, "Click", clickX, legY, COL_TEXT_MUTED);
		}
		graphics.fill(canvasX + 1, canvasY + 18, canvasX + canvasW - 1, canvasY + 19, 0xFF1E293B);

		renderDocumentCanvas(graphics, mouseX, mouseY);

		// --- Resizable Splitter Handle + Export Footer + Multi-line Scrollable Plaintext Output ---
		boolean splitterHover = mouseX >= panelX + 8 && mouseX <= panelX + panelW - 8 && mouseY >= footerY - 3 && mouseY <= footerY + 3;
		graphics.fill(panelX + 1, footerY, panelX + panelW - 1, panelY + panelH - 1, COL_BG_FOOTER);
		graphics.fill(panelX + 1, footerY, panelX + panelW - 1, footerY + 1, (draggingSplitter || splitterHover) ? COL_ACCENT_BLUE : COL_BORDER);
		// Center grip pill on splitter
		int gripX = panelX + panelW / 2 - 18;
		graphics.fill(gripX, footerY - 1, gripX + 36, footerY + 2, (draggingSplitter || splitterHover) ? COL_ACCENT_BLUE : 0xFF475569);

		int outX = panelX + 8;
		int outY = footerY + 24;
		int outW = panelW - 16;
		int outH = Math.max(20, exportPreviewHeight);
		drawPanel(graphics, outX, outY, outW, outH, 0xFF090E1A, COL_BORDER);

		String exportText = computeCurrentExportString();
		String lenBadge = exportText.length() + " chars";
		boolean overChatLimit = (exportFormatIdx == 0 || exportFormatIdx == 1) && exportText.length() > 256;
		int badgeW = this.font.width(lenBadge) + 8;

		List<net.minecraft.util.FormattedCharSequence> wrappedOut = this.font.split(Component.literal(exportText), Math.max(40, outW - 14));
		int lineStep = 10;
		int totalOutH = wrappedOut.size() * lineStep + 6;
		int maxOutScroll = Math.max(0, totalOutH - outH);
		exportScrollY = Math.max(0, Math.min(exportScrollY, maxOutScroll));

		graphics.enableScissor(outX + 2, outY + 2, outX + outW - 5, outY + outH - 2);
		for (int i = 0; i < wrappedOut.size(); i++) {
			int ly = outY + 4 + i * lineStep - (int) exportScrollY;
			if (ly + lineStep >= outY && ly <= outY + outH) {
				graphics.text(this.font, wrappedOut.get(i), outX + 5, ly, COL_TEXT_PRIMARY);
			}
		}
		graphics.disableScissor();

		// Scrollbar for export box
		if (maxOutScroll > 0 && outH > 12) {
			int sx = outX + outW - 4;
			graphics.fill(sx, outY + 2, sx + 2, outY + outH - 2, 0x33000000);
			int thumbH = Math.max(10, (int) ((double) (outH - 4) * outH / totalOutH));
			int thumbY = outY + 2 + (int) ((exportScrollY / maxOutScroll) * (outH - 4 - thumbH));
			graphics.fill(sx, thumbY, sx + 2, thumbY + thumbH, 0xAA60A5FA);
		}

		// Char count badge in top-right of export box
		int bx = outX + outW - badgeW - 4;
		int by = outY + 2;
		graphics.fill(bx - 2, by, bx + badgeW, by + 11, 0xDD090E1A);
		graphics.text(this.font, lenBadge, bx + 2, by + 2, overChatLimit ? 0xFFFBBF24 : COL_TEXT_MUTED);

		// Render Popover panel background BEFORE super.extractRenderState so popover widgets draw on top
		if (activePopover != PopoverKind.NONE) {
			renderPopoverChrome(graphics);
		}

		super.extractRenderState(graphics, mouseX, mouseY, partialTick);

		// Live Swatch Tooltips (Text & Shadow)
		if (hoveredSwatchIdx >= 0 && hoveredSwatchIdx < RichTextDocument.VANILLA_COLORS.length) {
			String tip = "Text: " + RichTextDocument.VANILLA_COLOR_NAMES[hoveredSwatchIdx]
				+ String.format(" (#%06X)", RichTextDocument.VANILLA_COLORS[hoveredSwatchIdx]);
			drawSimpleTooltip(graphics, Component.literal(tip), mouseX, mouseY);
		} else if (hoveredShadowSwatchIdx >= 0 && hoveredShadowSwatchIdx < RichTextDocument.VANILLA_COLORS.length) {
			String tip = "Shadow: " + RichTextDocument.VANILLA_COLOR_NAMES[hoveredShadowSwatchIdx]
				+ String.format(" (#FF%06X)", RichTextDocument.VANILLA_COLORS[hoveredShadowSwatchIdx]);
			drawSimpleTooltip(graphics, Component.literal(tip), mouseX, mouseY);
		}

		// Live Hover / Click Token Tooltip
		if (activePopover == PopoverKind.NONE && !contextMenuOpen
			&& hoveredTokenIdx >= 0 && hoveredTokenIdx < doc.size()) {
			TokenStyle hs = doc.tokens().get(hoveredTokenIdx).style;
			if (hs.hasHover() || hs.hasClick()) {
				renderInteractiveTokenTooltip(graphics, hs, mouseX, mouseY);
			}
		}

		// Floating Right-Click Context Menu
		if (contextMenuOpen && !ctxMenuActions.isEmpty()) {
			int menuH = ctxMenuActions.size() * 17 + 6;
			drawPanel(graphics, ctxMenuX, ctxMenuY, ctxMenuW, menuH, 0xF50F172A, COL_ACCENT_BLUE);
			for (int i = 0; i < ctxMenuActions.size(); i++) {
				int ry = ctxMenuY + 3 + i * 17;
				boolean rowHover = mouseX >= ctxMenuX + 2 && mouseX <= ctxMenuX + ctxMenuW - 2
					&& mouseY >= ry && mouseY < ry + 17;
				if (rowHover) {
					graphics.fill(ctxMenuX + 2, ry, ctxMenuX + ctxMenuW - 2, ry + 17, 0x553B82F6);
				}
				ContextAction act = ctxMenuActions.get(i);
				graphics.text(this.font, act.label(), ctxMenuX + 8, ry + 4, act.color());
			}
		}

		// Toast banner
		if (toastMessage != null && System.currentTimeMillis() < toastUntilMs) {
			int tw = Math.min(panelW - 32, this.font.width(toastMessage) + 20);
			int tx = panelX + (panelW - tw) / 2;
			int ty = footerY - 24;
			drawPanel(graphics, tx, ty, tw, 18, 0xEE14532D, COL_ACCENT_GREEN);
			graphics.centeredText(this.font, toastMessage, tx + tw / 2, ty + 5, COL_TEXT_PRIMARY);
		}
	}

	private void renderDocumentCanvas(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int viewX = canvasX + 10;
		int viewY = canvasY + 24;
		int viewW = Math.max(40, canvasW - 20);
		int viewH = Math.max(24, canvasH - 30);

		tokenLayouts.clear();
		lineLayouts.clear();
		hoveredTokenIdx = -1;

		int maxScroll = Math.max(0, canvasContentH - viewH);
		canvasScrollY = Math.max(0, Math.min(canvasScrollY, maxScroll));

		int startX = viewX;
		int maxLineX = viewX + viewW - 6;
		int cx = startX;
		int cy = viewY - (int) canvasScrollY;
		int lineIdx = 0;
		int lineStartTok = 0;

		int selStart = doc.getSelectionStart();
		int selEnd = doc.getSelectionEnd();
		boolean hasSel = doc.hasSelection();

		List<DocToken> tokens = doc.tokens();
		List<Component> renderedComponents = new ArrayList<>(tokens.size());

		for (int i = 0; i < tokens.size(); i++) {
			DocToken tok = tokens.get(i);
			if (tok.kind == DocToken.Kind.CHAR && tok.ch == '\n') {
				renderedComponents.add(Component.empty());
				tokenLayouts.add(new TokenLayout(i, cx, cy, 4, LINE_HEIGHT - 2, lineIdx));
				lineLayouts.add(new LineLayout(lineIdx, cy, lineStartTok, i + 1, cx));
				lineIdx++;
				cx = startX;
				cy += LINE_HEIGHT;
				lineStartTok = i + 1;
				continue;
			}
			Component comp = tok.toPreviewComponent();
			renderedComponents.add(comp);
			int w = this.font.width(comp);
			if (tok.kind != DocToken.Kind.CHAR) {
				w = Math.max(10, w);
			} else if (w <= 0) {
				w = 4;
			}
			if (cx + w > maxLineX && cx > startX) {
				lineLayouts.add(new LineLayout(lineIdx, cy, lineStartTok, i, cx));
				lineIdx++;
				cx = startX;
				cy += LINE_HEIGHT;
				lineStartTok = i;
			}
			tokenLayouts.add(new TokenLayout(i, cx, cy, w, LINE_HEIGHT - 2, lineIdx));
			cx += w;
		}
		lineLayouts.add(new LineLayout(lineIdx, cy, lineStartTok, tokens.size(), cx));
		canvasContentH = (lineIdx + 1) * LINE_HEIGHT + 8;

		graphics.enableScissor(canvasX + 2, canvasY + 20, canvasX + canvasW - 2, canvasY + canvasH - 2);

		boolean mouseInCanvas = activePopover == PopoverKind.NONE && !contextMenuOpen
			&& mouseX >= canvasX + 2 && mouseX <= canvasX + canvasW - 2
			&& mouseY >= canvasY + 20 && mouseY <= canvasY + canvasH - 2;

		if (tokens.isEmpty()) {
			graphics.text(this.font, "Start typing your rich text here...", startX, viewY + 2, 0xFF475569);
		}

		for (int i = 0; i < tokenLayouts.size(); i++) {
			TokenLayout tl = tokenLayouts.get(i);
			if (tl.y() + LINE_HEIGHT < canvasY + 18 || tl.y() > canvasY + canvasH) {
				continue;
			}
			DocToken tok = tokens.get(i);
			if (mouseInCanvas && tl.contains(mouseX, mouseY)) {
				hoveredTokenIdx = i;
			}

			// 1. Colorblind-safe Hover (top Cyan bar) & Click (bottom Gold bar) indicators with generous vertical padding
			boolean hasHov = tok.style.hasHover();
			boolean hasClk = tok.style.hasClick();
			int hlTop = tl.y() - 3;
			int hlBot = tl.y() + 11;
			if (hasHov && hasClk) {
				graphics.fill(tl.x(), hlTop, tl.x() + tl.w(), tl.y() + 4, COL_HIGHLIGHT_HOVER);
				graphics.fill(tl.x(), tl.y() + 4, tl.x() + tl.w(), hlBot, COL_HIGHLIGHT_CLICK);
				graphics.fill(tl.x(), hlTop, tl.x() + tl.w(), hlTop + 2, COL_LEGEND_HOVER);
				graphics.fill(tl.x(), hlBot - 2, tl.x() + tl.w(), hlBot, COL_LEGEND_CLICK);
			} else if (hasHov) {
				graphics.fill(tl.x(), hlTop, tl.x() + tl.w(), hlBot, COL_HIGHLIGHT_HOVER);
				graphics.fill(tl.x(), hlTop, tl.x() + tl.w(), hlTop + 2, COL_LEGEND_HOVER);
			} else if (hasClk) {
				graphics.fill(tl.x(), hlTop, tl.x() + tl.w(), hlBot, COL_HIGHLIGHT_CLICK);
				graphics.fill(tl.x(), hlBot - 2, tl.x() + tl.w(), hlBot, COL_LEGEND_CLICK);
			}

			// 2. Selection highlight
			if (hasSel && i >= selStart && i < selEnd) {
				graphics.fill(tl.x(), tl.y() - 2, tl.x() + tl.w(), tl.y() + 11, COL_SELECTION_BG);
			} else if (tok.kind != DocToken.Kind.CHAR && hoveredTokenIdx == i) {
				drawBorder(graphics, tl.x() - 1, tl.y() - 2, tl.w() + 2, 13, 0x8838BDF8);
			}

			// 3. Rendered token (char, sprite, or keybind)
			if (!(tok.kind == DocToken.Kind.CHAR && tok.ch == '\n')) {
				graphics.text(this.font, renderedComponents.get(i), tl.x(), tl.y(), COL_TEXT_PRIMARY);
			}
		}

		// 4. Blinking Word-style Cursor (|)
		if (activePopover == PopoverKind.NONE && ((System.currentTimeMillis() / 500L) % 2 == 0)) {
			int[] caretPos = computeCaretPixelPos(doc.getCursor(), startX, viewY - (int) canvasScrollY);
			graphics.fill(caretPos[0], caretPos[1] - 2, caretPos[0] + 1, caretPos[1] + 11, COL_TEXT_PRIMARY);
		}

		graphics.disableScissor();

		// Scrollbar if needed
		if (maxScroll > 0 && viewH > 12) {
			int sbX = canvasX + canvasW - 5;
			int sbY = canvasY + 22;
			int sbH = canvasH - 26;
			graphics.fill(sbX, sbY, sbX + 3, sbY + sbH, 0x33000000);
			int thumbH = Math.max(16, (int) ((double) sbH * viewH / (viewH + maxScroll)));
			int thumbY = sbY + (int) ((canvasScrollY / maxScroll) * (sbH - thumbH));
			graphics.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, 0xAA60A5FA);
		}
	}

	private int[] computeCaretPixelPos(int cursorIdx, int defaultX, int defaultY) {
		if (tokenLayouts.isEmpty()) {
			return new int[]{defaultX, defaultY};
		}
		if (cursorIdx <= 0) {
			TokenLayout first = tokenLayouts.get(0);
			return new int[]{first.x(), first.y()};
		}
		if (cursorIdx >= tokenLayouts.size()) {
			TokenLayout last = tokenLayouts.get(tokenLayouts.size() - 1);
			DocToken lastTok = doc.tokens().get(tokenLayouts.size() - 1);
			if (lastTok.kind == DocToken.Kind.CHAR && lastTok.ch == '\n') {
				return new int[]{defaultX, last.y() + LINE_HEIGHT};
			}
			return new int[]{last.x() + last.w(), last.y()};
		}
		TokenLayout at = tokenLayouts.get(cursorIdx);
		return new int[]{at.x(), at.y()};
	}

	private int hitTestCursorPos(double mx, double my) {
		return hitTestCursorPos(mx, my, 0);
	}

	/**
	 * @param dragDirection 0 for click (50% midpoint), +1 dragging right (65% buffer), -1 dragging left (35% buffer)
	 */
	private int hitTestCursorPos(double mx, double my, int dragDirection) {
		if (tokenLayouts.isEmpty() || lineLayouts.isEmpty()) {
			return 0;
		}
		// Find closest line vertically
		LineLayout bestLine = lineLayouts.get(0);
		double bestDy = Double.MAX_VALUE;
		for (LineLayout ll : lineLayouts) {
			double centerY = ll.y() + 5.0;
			double dy = Math.abs(my - centerY);
			if (dy < bestDy) {
				bestDy = dy;
				bestLine = ll;
			}
		}

		// Directional buffer ratio: 50% on click, 65% dragging right, 35% dragging left
		double ratio = dragDirection > 0 ? 0.65 : (dragDirection < 0 ? 0.35 : 0.50);

		// Find nearest character boundary on that line
		for (int i = bestLine.startTokenIdx(); i < bestLine.endTokenIdx(); i++) {
			TokenLayout tl = tokenLayouts.get(i);
			DocToken tok = doc.tokens().get(i);
			if (tok.kind == DocToken.Kind.CHAR && tok.ch == '\n') {
				return i;
			}
			if (mx < tl.x() + tl.w() * ratio) {
				return i;
			}
		}
		// End of line
		int endIdx = bestLine.endTokenIdx();
		if (endIdx > bestLine.startTokenIdx() && endIdx <= doc.size()) {
			DocToken last = doc.tokens().get(endIdx - 1);
			if (last.kind == DocToken.Kind.CHAR && last.ch == '\n') {
				return endIdx - 1;
			}
		}
		return Math.min(endIdx, doc.size());
	}

	private void renderPopoverChrome(GuiGraphicsExtractor graphics) {
		// Slight dimming over canvas so popover pops cleanly
		graphics.fill(canvasX + 1, canvasY + 1, canvasX + canvasW - 1, canvasY + canvasH - 1, 0x55000000);
		drawPanel(graphics, popX, popY, popW, popH, COL_BG_POPOVER, COL_ACCENT_BLUE);

		String title = switch (activePopover) {
			case HEX -> "Custom Hex Color";
			case GRADIENT -> "2-Color Gradient (Selection)";
			case PRIDE -> "Pride Flag Gradient (Selection)";
			case SHADOW -> "Text Shadow Color";
			case KEYBIND -> "Insert Keybind";
			case SCORE -> "Insert Scoreboard Value (Target / Objective)";
			case SELECTOR -> "Insert Entity Selector";
			case TRANSLATABLE -> "Insert Translatable Key";
			case HOVER -> "Hover Tooltip (MiniMessage)";
			case CLICK -> "Click Event";
			default -> "";
		};
		graphics.text(this.font, title, popX + 10, popY + 6, COL_ACCENT_BLUE);

		if (activePopover == PopoverKind.HEX) {
			Integer rgb = RichTextDocument.parseHexRgb(draftHex);
			int col = rgb != null ? (0xFF000000 | rgb) : 0xFF334155;
			graphics.fill(popX + 10, popY + 22, popX + 26, popY + 38, col);
			drawBorder(graphics, popX + 10, popY + 22, 16, 16, 0xFFFFFFFF);
			graphics.text(this.font, "Format: #RRGGBB", popX + 10, popY + 43, COL_TEXT_MUTED);
		} else if (activePopover == PopoverKind.GRADIENT) {
			graphics.text(this.font, "→", popX + 86, popY + 26, COL_TEXT_MUTED);
			Integer c1 = RichTextDocument.parseHexRgb(draftGradStart);
			Integer c2 = RichTextDocument.parseHexRgb(draftGradEnd);
			int startRgb = c1 != null ? c1 : 0xFF5555;
			int endRgb = c2 != null ? c2 : 0x5555FF;
			int barX = popX + 10;
			int barY = popY + 46;
			int barW = popW - 20;
			int steps = Math.max(1, barW / 2);
			for (int s = 0; s < steps; s++) {
				float t = steps <= 1 ? 0f : (float) s / (float) (steps - 1);
				int rgb = RichTextDocument.sampleGradient(new int[]{startRgb, endRgb}, t);
				graphics.fill(barX + s * 2, barY, barX + s * 2 + 2, barY + 10, 0xFF000000 | rgb);
			}
			drawBorder(graphics, barX, barY, barW, 10, COL_BORDER);
		} else if (activePopover == PopoverKind.HOVER) {
			Component preview = draftHoverText.isBlank()
				? Component.literal("Preview: (empty)").withColor(0x64748B)
				: MiniMessageParser.parse(draftHoverText);
			graphics.text(this.font, preview, popX + 10, popY + 44, COL_TEXT_PRIMARY);
		}
	}

	private void renderInteractiveTokenTooltip(GuiGraphicsExtractor graphics, TokenStyle hs, int mouseX, int mouseY) {
		List<Component> lines = new ArrayList<>();
		if (hs.hasHover()) {
			lines.add(MiniMessageParser.parse(hs.hoverText()));
		}
		if (hs.hasClick()) {
			lines.add(Component.literal("⚡ " + hs.clickAction() + ": " + hs.clickValue()).withColor(0x4ADE80));
		}
		if (lines.isEmpty()) return;

		int maxW = 0;
		for (Component line : lines) {
			maxW = Math.max(maxW, this.font.width(line));
		}
		int tw = Math.min(300, maxW + 14);
		int th = lines.size() * 12 + 8;
		int tx = Math.max(6, Math.min(this.width - tw - 6, mouseX + 10));
		int ty = Math.max(6, mouseY - th - 6);
		int borderCol = hs.hasHover() && !hs.hasClick() ? COL_LEGEND_HOVER
			: (!hs.hasHover() && hs.hasClick() ? COL_LEGEND_CLICK : COL_ACCENT_BLUE);
		drawPanel(graphics, tx, ty, tw, th, 0xF5100818, borderCol);
		for (int i = 0; i < lines.size(); i++) {
			graphics.text(this.font, lines.get(i), tx + 7, ty + 5 + i * 12, COL_TEXT_PRIMARY);
		}
	}

	private void drawSimpleTooltip(GuiGraphicsExtractor graphics, Component tip, int mouseX, int mouseY) {
		int tw = this.font.width(tip) + 12;
		int th = 16;
		int tx = Math.max(6, Math.min(this.width - tw - 6, mouseX + 8));
		int ty = Math.max(6, mouseY + 14);
		drawPanel(graphics, tx, ty, tw, th, 0xF50F172A, COL_BORDER);
		graphics.text(this.font, tip, tx + 6, ty + 4, COL_TEXT_PRIMARY);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		ensureInitialized();
		double mx = event.x();
		double my = event.y();

		// 1. Floating context menu
		if (contextMenuOpen) {
			int menuH = ctxMenuActions.size() * 17 + 6;
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && mx >= ctxMenuX && mx <= ctxMenuX + ctxMenuW
				&& my >= ctxMenuY && my <= ctxMenuY + menuH) {
				int idx = (int) ((my - (ctxMenuY + 3)) / 17.0);
				contextMenuOpen = false;
				if (idx >= 0 && idx < ctxMenuActions.size()) {
					ctxMenuActions.get(idx).action().run();
				}
				return true;
			}
			contextMenuOpen = false;
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) return true;
		}

		// 2. Active popover: let super handle clicks inside popover; clicking outside closes it
		if (activePopover != PopoverKind.NONE) {
			if (mx >= popX && mx <= popX + popW && my >= popY && my <= popY + popH) {
				return super.mouseClicked(event, doubleClick);
			}
			// Allow toolbar clicks to switch popovers cleanly, otherwise close popover
			if (my >= toolbarY && my <= toolbarY + toolbarH) {
				boolean handled = super.mouseClicked(event, doubleClick);
				if (handled) return true;
			}
			closePopover();
			return true;
		}

		// 2b. Splitter drag handle between canvas and export footer
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && mx >= panelX + 8 && mx <= panelX + panelW - 8
			&& my >= footerY - 3 && my <= footerY + 3) {
			draggingSplitter = true;
			return true;
		}

		// 3. Vanilla color swatches in Row 2 (Text) & Row 3 (Shadow)
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && swatchStartX >= 0 && my >= swatchStartY && my <= swatchStartY + swatchSize) {
			for (int i = 0; i < RichTextDocument.VANILLA_COLORS.length; i++) {
				int sx = swatchStartX + i * swatchStep;
				if (mx >= sx && mx < sx + swatchSize) {
					int rgb = RichTextDocument.VANILLA_COLORS[i];
					doc.applyStyle(s -> s.withColorRgb(rgb));
					this.init();
					return true;
				}
			}
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && shadowSwatchStartX >= 0 && my >= shadowSwatchStartY && my <= shadowSwatchStartY + swatchSize) {
			for (int i = 0; i < RichTextDocument.VANILLA_COLORS.length; i++) {
				int sx = shadowSwatchStartX + i * swatchStep;
				if (mx >= sx && mx < sx + swatchSize) {
					String argbHex = String.format("#FF%06X", RichTextDocument.VANILLA_COLORS[i]);
					doc.applyStyle(s -> s.withShadow("custom", argbHex));
					this.init();
					return true;
				}
			}
		}

		// 4. Direct click / right-click / drag-start inside the WYSIWYG Document Canvas
		if (mx >= canvasX + 2 && mx <= canvasX + canvasW - 2
			&& my >= canvasY + 20 && my <= canvasY + canvasH - 2) {
			this.clearFocus();

			if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
				for (TokenLayout tl : tokenLayouts) {
					if (tl.contains(mx, my)) {
						openTokenContextMenu(tl.idx(), (int) mx, (int) my);
						return true;
					}
				}
				return true;
			}

			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
				if (doubleClick) {
					for (TokenLayout tl : tokenLayouts) {
						if (tl.contains(mx, my)) {
							DocToken tok = doc.tokens().get(tl.idx());
							if (tok.kind == DocToken.Kind.SPRITE) {
								this.minecraft.gui.setScreen(new SpritePickerScreen(this, tag -> {
									tok.spriteTag = tag;
									showToast("Updated sprite to " + tag);
								}));
							} else {
								doc.selectWordAt(tl.idx());
								this.init();
							}
							draggingSelection = false;
							return true;
						}
					}
				}
				int pos = hitTestCursorPos(mx, my, 0);
				doc.setCursor(pos, event.hasShiftDown());
				draggingSelection = true;
				dragStartX = mx;
				dragStartY = my;
				dragThresholdPassed = false;
				this.init();
				return true;
			}
		}

		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		ensureInitialized();
		if (draggingSplitter && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int newFooterH = (int) ((panelY + panelH) - event.y());
			int maxExportH = Math.max(36, panelH - toolbarH - 120);
			exportPreviewHeight = Math.max(24, Math.min(newFooterH - 28, maxExportH));
			this.init();
			return true;
		}
		if (draggingSelection && event.button() == InputConstants.MOUSE_BUTTON_LEFT && activePopover == PopoverKind.NONE) {
			if (!dragThresholdPassed) {
				double distSq = (event.x() - dragStartX) * (event.x() - dragStartX)
					+ (event.y() - dragStartY) * (event.y() - dragStartY);
				if (distSq < 9.0) { // 3px deadzone
					return true;
				}
				dragThresholdPassed = true;
			}
			int dir = event.x() > dragStartX ? 1 : (event.x() < dragStartX ? -1 : 0);
			int pos = hitTestCursorPos(event.x(), event.y(), dir);
			doc.setCursor(pos, true);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		ensureInitialized();
		if (draggingSplitter && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			draggingSplitter = false;
			return true;
		}
		if (draggingSelection && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			draggingSelection = false;
			this.init();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollYDelta) {
		ensureInitialized();
		if (activePopover == PopoverKind.NONE
			&& mouseX >= panelX + 8 && mouseX <= panelX + panelW - 8
			&& mouseY >= footerY + 24 && mouseY <= footerY + 24 + exportPreviewHeight) {
			exportScrollY -= scrollYDelta * 24.0;
			return true;
		}
		if (activePopover == PopoverKind.NONE
			&& mouseX >= canvasX && mouseX <= canvasX + canvasW
			&& mouseY >= canvasY && mouseY <= canvasY + canvasH) {
			canvasScrollY -= scrollYDelta * 24.0;
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollYDelta);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		ensureInitialized();

		if (event.isEscape()) {
			if (contextMenuOpen) {
				contextMenuOpen = false;
				return true;
			}
			if (activePopover != PopoverKind.NONE) {
				closePopover();
				return true;
			}
			return super.keyPressed(event);
		}

		// When a popover is open, delegate keyboard input to popover EditBoxes
		if (activePopover != PopoverKind.NONE) {
			return super.keyPressed(event);
		}

		if (event.hasControlDownWithQuirk()) {
			int key = event.shortcutKey();
			if (key == InputConstants.KEY_Z) {
				if (event.hasShiftDown()) {
					if (doc.redo()) {
						showToast("Redo");
						this.init();
					}
				} else if (doc.undo()) {
					showToast("Undo");
					this.init();
				}
				return true;
			}
			if (key == InputConstants.KEY_Y) {
				if (doc.redo()) {
					showToast("Redo");
					this.init();
				}
				return true;
			}
		}
		if (event.isSelectAll()) {
			doc.selectAll();
			this.init();
			return true;
		}
		if (event.isCopy()) {
			copySelectionToClipboard();
			return true;
		}
		if (event.isCut()) {
			copySelectionToClipboard();
			doc.deleteSelection();
			this.init();
			return true;
		}
		if (event.isPaste()) {
			pasteFromClipboard();
			return true;
		}

		switch (event.shortcutKey()) {
			case InputConstants.KEYCODE_BACKSPACE -> {
				doc.backspace();
				this.init();
				return true;
			}
			case InputConstants.KEYCODE_DELETE -> {
				doc.deleteForward();
				this.init();
				return true;
			}
			case InputConstants.KEYCODE_LEFT -> {
				doc.moveCursorLeft(event.hasShiftDown(), event.hasControlDownWithQuirk());
				this.init();
				return true;
			}
			case InputConstants.KEYCODE_RIGHT -> {
				doc.moveCursorRight(event.hasShiftDown(), event.hasControlDownWithQuirk());
				this.init();
				return true;
			}
			case InputConstants.KEYCODE_HOME -> {
				doc.moveCursorHome(event.hasShiftDown());
				this.init();
				return true;
			}
			case InputConstants.KEYCODE_END -> {
				doc.moveCursorEnd(event.hasShiftDown());
				this.init();
				return true;
			}
			case InputConstants.KEYCODE_RETURN, InputConstants.KEYCODE_NUMPADENTER -> {
				doc.insertChar('\n');
				return true;
			}
			default -> {}
		}

		return super.keyPressed(event);
	}

	@Override
	public boolean isInputCaptured() {
		ensureInitialized();
		return activePopover == PopoverKind.NONE || super.isInputCaptured();
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		ensureInitialized();
		if (activePopover != PopoverKind.NONE) {
			return super.charTyped(event);
		}
		int cp = event.codepoint();
		if (cp >= 32 && cp != 127) {
			String s = Character.toString(cp);
			for (int i = 0; i < s.length(); i++) {
				doc.insertChar(s.charAt(i));
			}
			return true;
		}
		return super.charTyped(event);
	}

	private static void drawPanel(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int bgColor, int borderColor) {
		graphics.fill(x, y, x + w, y + h, bgColor);
		drawBorder(graphics, x, y, w, h, borderColor);
	}

	private static void drawBorder(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int borderColor) {
		graphics.fill(x, y, x + w, y + 1, borderColor);
		graphics.fill(x, y + h - 1, x + w, y + h, borderColor);
		graphics.fill(x, y, x + 1, y + h, borderColor);
		graphics.fill(x + w - 1, y, x + w, y + h, borderColor);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
