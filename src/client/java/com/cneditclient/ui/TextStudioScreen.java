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
		return new String[]{"/tellraw", "/title", "JSON", "SNBT", "MiniMsg", "& codes", "\u00a7 codes"};
	}

	/** Stable ids of the export formats (same order as exportFormats), used by the output settings. */
	public static final String[] FORMAT_IDS = {"tellraw", "title", "json", "snbt", "minimessage", "ampersand", "section"};

	/** Names for the settings screen (no section sign: plain UI text would treat it as a formatting code). */
	public static final String[] FORMAT_SETTING_NAMES = {"/tellraw command", "/title command", "JSON text", "SNBT text",
		"MiniMessage", "& color codes (chat plugins)", "Section-sign codes (MOTD, plain strings)"};

	public static String formatHelp(int idx) {
		return exportFormatHelp(idx);
	}

	static boolean formatEnabled(int idx) {
		List<String> on = com.cneditclient.ModConfig.get().textStudioOutputs;
		return on == null || on.contains(FORMAT_IDS[idx]);
	}

	private static int firstEnabledFormat() {
		for (int i = 0; i < FORMAT_IDS.length; i++) {
			if (formatEnabled(i)) return i;
		}
		return 0;
	}

	private static String[] exportFormatsShort() {
		return new String[]{"tellraw", "title", "JSON", "SNBT", "Mini", "&", "\u00a7"};
	}

	private static String exportFormatHelp(int idx) {
		return switch (idx) {
			case 0 -> "/tellraw command (JSON text component)";
			case 1 -> "/title command (JSON text component)";
			case 2 -> "JSON text component";
			case 3 -> "SNBT text component (for /give, data packs, NBT)";
			case 4 -> "MiniMessage (Paper/Adventure plugins)";
			case 5 -> "& color codes to type into chat on servers with chat-color plugins (EssentialsX, CMI, ...).\n"
				+ "Non-chat colors are written as &#RRGGBB (supported by most modern plugins).\n"
				+ "Hover, click, fonts, shadows and sprites cannot be expressed.";
			case 6 -> "Vanilla formatting codes with the section sign (server.properties MOTD, plain string fields, plugins).\n"
				+ "Only the 16 chat colors: other colors are rounded.";
			default -> "";
		};
	}

	private static final String[][] CLICK_ACTIONS = {
		{"Off", "none"},
		{"Run", "run_command"},
		{"Suggest", "suggest_command"},
		{"URL", "open_url"},
		{"Copy", "copy_to_clipboard"},
		{"Page", "change_page"},
		{"Dialog", "show_dialog"},
		{"Custom", "custom"}
	};

	/**
	 * Example snippets copied once into the user's template list (ModConfig.templateSeedVersion), so they behave like
	 * any other template and can be deleted. Each one shows a feature that is tedious to build by hand:
	 * chat interaction (link, command button, item hover), item text (key hint, lore divider, localized name)
	 * and inline objects (player head).
	 */
	private static final String[][] STARTER_TEMPLATES = {
		{"Link", "<click:open_url:'https://example.com'><hover:show_text:'<gray>Open link'><aqua><u>Click here</u></aqua></hover></click>"},
		{"Command button", "<click:run_command:'/spawn'><hover:show_text:'<gray>Teleport to spawn'><green>[Spawn]</green></hover></click>"},
		{"Item in chat", "<hover:show_item:'minecraft:diamond_sword'><aqua>[Diamond Sword]</aqua></hover>"},
		{"Key hint", "<gray>Press <yellow><key:key.use></yellow> to use</gray>"},
		{"Lore divider", "<dark_gray><st>                              </st></dark_gray>"},
		{"Localized name", "<lang:item.minecraft.diamond_sword>"},
		{"Player head", "<head:Notch> <yellow>Notch</yellow>"}
	};
	private static final int TEMPLATE_SEED_VERSION = 2;
	private static final String[] KEYBIND_PRESETS = {
		"key.jump", "key.use", "key.attack", "key.inventory", "key.sneak", "key.sprint"
	};

	private static final int LINE_HEIGHT = 14;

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
		CLICK,
		HEAD,
		TEMPLATES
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
	// Last used selector / export format are remembered across sessions (ModConfig)
	private int targetScopeIdx = Math.max(0, java.util.Arrays.asList(TARGET_SCOPES).indexOf(com.cneditclient.ModConfig.get().textStudioScope));
	private int exportFormatIdx = Math.max(0, Math.min(exportFormats().length - 1, com.cneditclient.ModConfig.get().textStudioExportFormat)); // 0=/tellraw, 1=/title, 2=JSON, 3=SNBT, 4=MiniMsg, 5=&, 6=§

	private static String scopeDescription(String scope) {
		return switch (scope) {
			case "@a" -> "all players";
			case "@s" -> "yourself";
			case "@p" -> "nearest player";
			case "@r" -> "random player";
			default -> scope;
		};
	}
	private int exportPreviewHeight = 36;
	private double exportScrollY = 0;
	/** Mouse selection in the export box (character indices into the export text; -1 = none). */
	private int exportSelAnchor = -1;
	private int exportSelCursor = -1;
	private boolean draggingExportSel = false;
	/** Export text the selection belongs to; a different text (edit, other format) drops the selection. */
	private String exportSelText = "";
	private List<int[]> exportLines = new ArrayList<>();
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

	// Hover popover (text / item / entity) and click insertion
	private String draftHoverMode = "text";
	private String draftHoverItem = "minecraft:diamond";
	private String draftEntType = "minecraft:zombie";
	private String draftEntUuid = "";
	private String draftEntName = "";
	private String draftInsertion = "";
	// Translation arguments / fallback, player head
	private String draftTransFallback = "";
	private String draftTransArgs = "";
	private String draftHeadPlayer = "";
	private boolean draftHeadHat = true;
	/** Token being edited by the Head/Translation popover ("Update" instead of "Insert"), or -1. */
	private int editTokenIdx = -1;

	// Color picker (HEX popover)
	private int pickRgb = 0x5BCEFA;
	private float pickH, pickS, pickV;
	private float pickL, pickC, pickHue;
	private int pickerDrag = 0; // 1 = SV field, 2 = hue bar, 3..5 = slider 0..2
	private EditBox pickerHexBox;
	private boolean suppressPickerHex = false;
	/** When >= 0 the picker edits gradient stop i and returns to the gradient popover. */
	private int pickerTargetStop = -1;

	// Multi-stop gradient
	private final List<String> gradStops = new ArrayList<>(List.of("#FF5555", "#5555FF"));
	private static final int MAX_GRAD_STOPS = 8;

	// Templates popover
	private String draftTemplateName = "";

	// Preview tab ("at its destination") in the export footer
	private TextPreview preview = TextPreview.chat();
	private boolean previewTab = false;
	/**
	 * Tall previews (item tooltip, book page) sit in a fixed column right of canvas and footer instead of the Preview
	 * tab; chat stays in the footer. The column size depends on the window only, so nothing moves while typing.
	 * sideColW 0 = no column (chat, or the window is too small: then the Preview tab is used).
	 */
	private int sideX, sideY, sideColW, sideH;
	private float bookScale;
	private double sideScroll;
	/** A preview was passed in: open the Preview tab once if the side column does not fit. */
	private boolean previewRequested, sideFallbackDone;
	private int effectiveExportH = 36;
	/** Chat mode: Apply hands the export string back (e.g. into the chat input line). */
	private Consumer<String> onApplyExport;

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

	/** What the target can display. Unsupported tools stay usable but are marked with a warning. */
	private TextCapabilities caps = TextCapabilities.FULL;
	/** Set for plain string targets: Apply hands back a legacy § string instead of a component. */
	private Consumer<String> onApplyPlain;

	public TextStudioScreen(Screen parent, String initialMiniMessage, TextCapabilities capabilities, Consumer<Component> onApplyToItem) {
		this(parent, initialMiniMessage, onApplyToItem);
		this.caps = capabilities == null ? TextCapabilities.FULL : capabilities;
	}

	public TextStudioScreen withCapabilities(TextCapabilities capabilities) {
		this.caps = capabilities == null ? TextCapabilities.FULL : capabilities;
		return this;
	}

	/** Shows a preview of the destination (item tooltip, lore, book page) and opens the Preview tab by default. */
	public TextStudioScreen withPreview(TextPreview preview) {
		this.preview = preview == null ? TextPreview.chat() : preview;
		// tooltips and book pages get their own column beside the editor (see init); chat uses the Preview tab
		this.previewTab = preview != null && preview.frame() == TextPreview.Frame.CHAT;
		this.previewRequested = preview != null;
		return this;
	}

	/**
	 * Opens Text Studio from the chat: imports the current chat line (MiniMessage, & / § codes, JSON, /tellraw ...)
	 * and "Insert into Chat" hands the chosen export format back.
	 */
	public static TextStudioScreen forChat(Screen parent, String initial, Consumer<String> onInsert) {
		TextStudioScreen screen = new TextStudioScreen(parent, null, c -> {
		});
		if (initial == null || initial.isBlank()) {
			screen.doc.importLegacyString("");
		} else {
			screen.doc.importFromClipboard(initial);
		}
		screen.onApplyExport = onInsert;
		return screen;
	}

	/** Opens Text Studio for a plain string field (e.g. book title); formatting is written as legacy § codes. */
	public static TextStudioScreen forPlainString(Screen parent, String initialLegacy, TextCapabilities capabilities, Consumer<String> onApply) {
		TextStudioScreen screen = new TextStudioScreen(parent, null, c -> {
		});
		screen.doc.importLegacyString(initialLegacy == null ? "" : initialLegacy);
		screen.caps = capabilities;
		screen.onApplyPlain = onApply;
		return screen;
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
		editTokenIdx = -1;
		pickerTargetStop = -1;
		pickerDrag = 0;
		pendingTemplateDelete = -1;
		draggingTemplateBar = false;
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
				Integer start = null;
				if (pickerTargetStop >= 0 && pickerTargetStop < gradStops.size()) {
					start = RichTextDocument.parseHexRgb(gradStops.get(pickerTargetStop));
				}
				if (start == null) start = st.colorRgb();
				if (start == null) start = RichTextDocument.parseHexRgb(draftHex);
				setPickRgb(start == null ? 0x5BCEFA : start, 0, false);
			}
			case SHADOW -> {
				draftShadowMode = st.shadowMode();
				draftShadowHex = st.shadowHex();
			}
			case HOVER -> {
				draftHoverMode = st.hasHover() ? st.hoverMode() : "text";
				switch (draftHoverMode) {
					case "item" -> draftHoverItem = st.hoverText();
					case "entity" -> {
						String[] e = st.hoverText().split("\\|", 3);
						draftEntType = e[0];
						draftEntUuid = e.length > 1 ? e[1] : "";
						draftEntName = e.length > 2 ? e[2] : "";
					}
					default -> draftHoverText = st.hoverText();
				}
			}
			case CLICK -> {
				draftClickAction = st.hasClick() ? st.clickAction() : "run_command";
				draftClickValue = st.clickValue();
				draftInsertion = st.insertion();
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
		// - wideRow1 (>= 900px): Insert tools + Import fit cleanly in Row 1 with balanced spacing
		// - ultraWideColors (>= 920px): Text & Shadow color bars sit side-by-side on Row 2 (2 rows total!)
		boolean wideRow1 = innerW >= 900; // formatting + font + hover/click + insert group + undo/apply/close need ~890 px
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
		effectiveExportH = exportPreviewHeight;
		if (!formatEnabled(exportFormatIdx)) {
			exportFormatIdx = firstEnabledFormat();
		}
		if (previewTab) {
			// The preview grows with its content (up to a third of the window) so a tooltip is fully visible
			int wanted = previewContentHeight(lowerW());
			effectiveExportH = Math.max(exportPreviewHeight, Math.min(wanted, Math.min(maxExportH, panelH / 3)));
		}
		footerH = 28 + effectiveExportH;
		footerY = panelY + panelH - footerH;

		canvasX = panelX + 8;
		canvasY = toolbarY + toolbarH + 4;
		canvasW = panelW - 16;
		sideColW = 0;
		int sideAvailH = panelY + panelH - 6 - canvasY;
		if (preview.frame() == TextPreview.Frame.BOOK) {
			float scale = Math.min(1f, Math.min((sideAvailH - 13) / (float) BookPageView.H, (canvasW - 8 - 240) / (float) BookPageView.W));
			if (scale >= 0.5f) {
				bookScale = scale;
				sideColW = Math.round(BookPageView.W * scale);
			}
		} else if (preview.frame() == TextPreview.Frame.TOOLTIP) {
			int w = Math.max(150, Math.min(280, Math.round(panelW * 0.34f)));
			if (canvasW - 8 - w >= 240 && sideAvailH >= 60) sideColW = w;
		} else if (preview.frame() == TextPreview.Frame.SIGN) {
			int w = Math.max(130, Math.min(220, Math.round(panelW * 0.3f)));
			if (canvasW - 8 - w >= 240 && sideAvailH >= 60) sideColW = w;
		}
		if (sideColW > 0) {
			sideX = panelX + panelW - 8 - sideColW;
			sideY = canvasY;
			sideH = sideAvailH;
			canvasW -= sideColW + 8;
			previewTab = false;
		} else if (previewRequested && !sideFallbackDone && preview.frame() != TextPreview.Frame.CHAT) {
			previewTab = true;
		}
		if (previewRequested) sideFallbackDone = true;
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
		buildExportFooter(innerX, footerY + 4, lowerW());

		if (activePopover != PopoverKind.NONE) {
			buildActivePopover();
		}
	}

	private void buildToolbarRow1(TokenStyle st, int x, int y, int width, boolean wideRow1) {
		int cx = x;
		int maxRight = x + width;
		int h = 17;

		// Formatting group: B, I, ¬I, U, S, Obf
		cx = addToolBtn(TextCapabilities.Feature.FORMATTING, cx, y, 17, h, Component.literal("B").withStyle(ChatFormatting.BOLD), st.bold(), 0,
			"Bold (Ctrl+B)\nApplies to the selection or to what you type next.", () -> {
				doc.applyStyle(s -> s.withBold(!st.bold()));
				this.init();
			});
		cx = addToolBtn(TextCapabilities.Feature.FORMATTING, cx, y, 16, h, Component.literal("I").withStyle(ChatFormatting.ITALIC), st.italic(), 0,
			"Italic (Ctrl+I)\nApplies to the selection or to what you type next.", () -> {
				doc.applyStyle(s -> s.withItalic(!st.italic()));
				this.init();
			});
		cx = addToolBtn(TextCapabilities.Feature.FORMATTING, cx, y, 22, h, Component.literal("¬I"), st.noItalic() && !st.italic(), 0,
			"Disable Italic (<!i> — prevents default item-name italics)", () -> {
				doc.applyStyle(s -> s.withNoItalic(!(st.noItalic() && !st.italic())));
				this.init();
			});
		cx = addToolBtn(TextCapabilities.Feature.FORMATTING, cx, y, 17, h, Component.literal("U").withStyle(ChatFormatting.UNDERLINE), st.underlined(), 0,
			"Underlined (Ctrl+U)\nApplies to the selection or to what you type next.", () -> {
				doc.applyStyle(s -> s.withUnderlined(!st.underlined()));
				this.init();
			});
		cx = addToolBtn(TextCapabilities.Feature.FORMATTING, cx, y, 17, h, Component.literal("S").withStyle(ChatFormatting.STRIKETHROUGH), st.strikethrough(), 0,
			"Strikethrough\nApplies to the selection or to what you type next.", () -> {
				doc.applyStyle(s -> s.withStrikethrough(!st.strikethrough()));
				this.init();
			});
		cx = addToolBtn(TextCapabilities.Feature.FORMATTING, cx, y, 25, h, Component.literal("Obf"), st.obfuscated(), 0,
			"Obfuscated / magic scrambling text", () -> {
				doc.applyStyle(s -> s.withObfuscated(!st.obfuscated()));
				this.init();
			});
		cx = addToolBtn(cx, y, 18, h, Component.literal("T\u0338"), false, 0,
			"Clear formatting (Ctrl+Space)\nRemoves colors, styles, font and shadow from the selection.\nHover, click and insertion stay.",
			this::clearFormatting);

		cx = addDivider(cx);

		// Font dropdown: the 4 vanilla fonts or any typed font id (resource packs)
		int fontIdx = getFontIdx(st.fontId());
		String fontName = fontIdx >= 0 ? RichTextDocument.FONT_LABELS[fontIdx] : st.fontId();
		String fontText = width >= 470 ? ("Font: " + fontName) : fontName;
		int fontW = Math.max(54, Math.min(110, this.font.width(fontText) + 22));
		List<com.cneditclient.editor.RegistrySearchList.Entry> fontOptions = new ArrayList<>();
		for (int i = 0; i < RichTextDocument.FONT_IDS.length; i++) {
			fontOptions.add(com.cneditclient.editor.RegistrySearchList.Entry.of(RichTextDocument.FONT_IDS[i],
				RichTextDocument.FONT_LABELS[i] + "  \u2014  " + RichTextDocument.FONT_IDS[i]));
		}
		StyledButton fontBtn = FormBuilder.dropdownButton(this.font, cx, y, fontW, "font (or type a resource pack font id)", fontOptions,
			st.fontId(), fontText, true, e -> {
				String id = e.id().contains(":") ? e.id() : "minecraft:" + e.id();
				doc.applyStyle(s -> s.withFontId(id));
			});
		fontBtn.setHeight(h);
		if (!caps.supports(TextCapabilities.Feature.FONT)) {
			fontBtn.withAccent(COL_WARN_AMBER);
		}
		fontBtn.withTooltipText((caps.supports(TextCapabilities.Feature.FONT) ? "" : "\u26a0 " + caps.targetName() + ": "
			+ caps.reason(TextCapabilities.Feature.FONT) + "\n\n")
			+ "Font of the selection or typing. Pick a vanilla font or type any font id from a resource pack.\nMouse wheel switches between the vanilla fonts.");
		this.addRenderableWidget(fontBtn);
		cx += fontW + 2;

		cx = addDivider(cx);

		// Interactive group: Hover…, Click… (now has plenty of room on Row 1!)
		int hoverW = Math.max(46, this.font.width("Hover…") + 10);
		cx = addToolBtn(TextCapabilities.Feature.HOVER_CLICK, cx, y, hoverW, h, Component.literal("Hover…"),
			st.hasHover() || activePopover == PopoverKind.HOVER,
			st.hasHover() ? COL_LEGEND_HOVER : 0,
			"Add or edit Hover tooltip (MiniMessage) for selection or typing",
			() -> togglePopover(PopoverKind.HOVER, -1));

		// Top-right Undo / Redo + wide Close button in Row 1
		// Same convention as every studio: primary action, then Cancel/Close at the far right
		boolean applyMode = onApplyToItem != null || onApplyExport != null;
		Component closeLbl = applyMode ? Component.literal("Cancel") : Component.translatable("ici.button.close");
		int closeW = Math.max(52, this.font.width(closeLbl) + 12);
		int closeX = maxRight - closeW;
		int applyW = applyMode ? Math.max(78, this.font.width(applyLabel()) + 12) : 0;
		int applyX = closeX - (applyW > 0 ? applyW + 4 : 0);
		int undoBtnW = 19;
		int redoX = applyX - undoBtnW - 4;
		int undoX = redoX - undoBtnW - 3;

		int clickW = Math.max(44, this.font.width("Click\u2026") + 10);
		if (cx + clickW <= undoX - 4) {
			cx = addToolBtn(TextCapabilities.Feature.HOVER_CLICK, cx, y, clickW, h, Component.literal("Click…"),
				st.hasClick() || activePopover == PopoverKind.CLICK,
				st.hasClick() ? COL_LEGEND_CLICK : 0,
				"Add or edit Click action (Run, Suggest, URL, Copy, Page, Dialog, Custom) and shift-click insertion",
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
			int transW = Math.max(44, this.font.width("Trans\u2026") + 9);
			int headW = Math.max(42, this.font.width("Head\u2026") + 9);
			int importW = Math.max(46, this.font.width("Import") + 10);
			int tmplW = 18;
			int insertGroupW = spriteW + 2 + keyW + 2 + scoreW + 2 + selW + 2 + transW + 2 + headW + 10 + importW + 2 + tmplW;

			// Center the insert group nicely in the remaining space between Click… and Undo
			int availLeft = cx + 10;
			int availRight = undoX - 10;
			int ix = availLeft + Math.max(0, (availRight - availLeft - insertGroupW) / 2);
			if (ix > cx + 4) {
				row1Dividers.add(ix - 5);
			}

			ix = addToolBtn(TextCapabilities.Feature.SPRITE, ix, y, spriteW, h, spriteLbl, false, COL_ACCENT_BLUE,
				"Insert an inline Atlas Sprite at the cursor", () -> {
					activePopover = PopoverKind.NONE;
					this.minecraft.gui.setScreen(new SpritePickerScreen(this, tag -> {
						doc.insertSprite(tag);
						showToast("Inserted " + tag);
					}));
				});
			ix = addToolBtn(TextCapabilities.Feature.KEYBIND, ix, y, keyW, h, Component.literal("Key…"), activePopover == PopoverKind.KEYBIND, 0,
				"Insert an inline Keybind (e.g. key.jump)", () -> togglePopover(PopoverKind.KEYBIND, -1));
			ix = addToolBtn(TextCapabilities.Feature.RESOLVED, ix, y, scoreW, h, Component.literal("Score…"), activePopover == PopoverKind.SCORE, 0,
				"Insert a live Scoreboard value (e.g. @s : kills)", () -> togglePopover(PopoverKind.SCORE, -1));
			ix = addToolBtn(TextCapabilities.Feature.RESOLVED, ix, y, selW, h, Component.literal("Selector…"), activePopover == PopoverKind.SELECTOR, 0,
				"Insert an Entity Selector (e.g. @p, @s, @e[limit=1])", () -> togglePopover(PopoverKind.SELECTOR, -1));
			ix = addToolBtn(TextCapabilities.Feature.TRANSLATE, ix, y, transW, h, Component.literal("Trans…"), activePopover == PopoverKind.TRANSLATABLE, 0,
				"Insert a Translatable language key (e.g. item.minecraft.diamond)", () -> openTranslationPopover(-1));
			ix = addToolBtn(TextCapabilities.Feature.SPRITE, ix, y, headW, h, Component.literal("Head\u2026"), activePopover == PopoverKind.HEAD, 0,
				"Insert a player head (shows the skin's face inline)", () -> openHeadPopover(-1));

			ix += 8;
			this.addRenderableWidget(
				new StyledButton(ix, y, importW, h, Component.literal("Import"), this::importFromClipboard, 0xFFA855F7)
					.withTooltipText(IMPORT_TOOLTIP)
			);
			ix += importW + 2;
			addToolBtn(ix, y, tmplW, h, Component.literal("\u2605"), activePopover == PopoverKind.TEMPLATES, 0xFFFBBF24,
				"Templates & favorites: insert ready-made snippets or save your own", () -> togglePopover(PopoverKind.TEMPLATES, -1));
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
				.withTooltipText(onApplyToItem != null ? "Discard and go back (Esc)" : "Close Text Studio (Esc)")
		);
		if (onApplyExport != null) {
			this.addRenderableWidget(
				new StyledButton(applyX, y, applyW, h, Component.literal(applyLabel()), () -> onApplyExport.accept(computeCurrentExportString()),
					COL_ACCENT_GREEN).withTooltipText("Put the " + formatName(exportFormatIdx) + " output into the chat input line"
					+ "\n(choose the format in the footer; & codes need a chat-color plugin on the server)")
			);
		} else if (onApplyToItem != null) {
			this.addRenderableWidget(
				new StyledButton(applyX, y, applyW, h, Component.literal(applyLabel()), () -> {
					if (onApplyPlain != null) {
						onApplyPlain.accept(doc.toLegacyString());
					} else {
						onApplyToItem.accept(resultComponent());
					}
					this.onClose();
				}, COL_ACCENT_GREEN).withTooltipText("Write this text back to: " + caps.targetName()
					+ (caps.plainString() ? "\nSaved as plain text with section-sign formatting codes." : ""))
			);
		}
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
		cx = addToolBtn(TextCapabilities.Feature.SPRITE, cx, y, spriteW, h, spriteLbl, false, COL_ACCENT_BLUE,
			"Insert an inline Atlas Sprite at the cursor", () -> {
				activePopover = PopoverKind.NONE;
				this.minecraft.gui.setScreen(new SpritePickerScreen(this, tag -> {
					doc.insertSprite(tag);
					showToast("Inserted " + tag);
				}));
			});

		// Keybind
		int keyW = Math.max(38, this.font.width("Key…") + 9);
		cx = addToolBtn(TextCapabilities.Feature.KEYBIND, cx, y, keyW, h, Component.literal("Key…"), activePopover == PopoverKind.KEYBIND, 0,
			"Insert an inline Keybind (e.g. key.jump)", () -> togglePopover(PopoverKind.KEYBIND, -1));

		// Score
		int scoreW = Math.max(44, this.font.width("Score…") + 9);
		cx = addToolBtn(TextCapabilities.Feature.RESOLVED, cx, y, scoreW, h, Component.literal("Score…"), activePopover == PopoverKind.SCORE, 0,
			"Insert a live Scoreboard value (e.g. @s : kills)", () -> togglePopover(PopoverKind.SCORE, -1));

		// Selector
		int selW = Math.max(54, this.font.width("Selector…") + 9);
		cx = addToolBtn(TextCapabilities.Feature.RESOLVED, cx, y, selW, h, Component.literal("Selector…"), activePopover == PopoverKind.SELECTOR, 0,
			"Insert an Entity Selector (e.g. @p, @s, @e[type=pig])", () -> togglePopover(PopoverKind.SELECTOR, -1));

		// Translatable, head
		int transW = Math.max(44, this.font.width("Trans\u2026") + 9);
		int headW = Math.max(42, this.font.width("Head\u2026") + 9);
		int importW = Math.max(46, this.font.width("Import") + 10);
		int tmplW = 18;
		int tmplX = maxRight - tmplW;
		int importX = tmplX - 2 - importW;
		if (cx + transW <= importX - 6) {
			cx = addToolBtn(TextCapabilities.Feature.TRANSLATE, cx, y, transW, h, Component.literal("Trans\u2026"), activePopover == PopoverKind.TRANSLATABLE, 0,
				"Insert a Translatable language key (e.g. item.minecraft.diamond)", () -> openTranslationPopover(-1));
		}
		if (cx + headW <= importX - 6) {
			addToolBtn(TextCapabilities.Feature.SPRITE, cx, y, headW, h, Component.literal("Head\u2026"), activePopover == PopoverKind.HEAD, 0,
				"Insert a player head (shows the skin's face inline)", () -> openHeadPopover(-1));
		}

		// Right-aligned separated Import + templates
		this.addRenderableWidget(
			new StyledButton(importX, y, importW, h, Component.literal("Import"), this::importFromClipboard, 0xFFA855F7)
				.withTooltipText(IMPORT_TOOLTIP)
		);
		addToolBtn(tmplX, y, tmplW, h, Component.literal("\u2605"), activePopover == PopoverKind.TEMPLATES, 0xFFFBBF24,
			"Templates & favorites: insert ready-made snippets or save your own", () -> togglePopover(PopoverKind.TEMPLATES, -1));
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
		int hexW = Math.max(32, this.font.width("Pick\u2026") + 8);
		cx = addToolBtn(TextCapabilities.Feature.HEX_COLOR, cx, y, hexW, h, Component.literal("Pick\u2026").withColor(hexRgb), activePopover == PopoverKind.HEX && !popoverForShadow, 0,
			"Color picker: HSV, RGB or OKLCH, hex input and recently used colors", () -> { popoverForShadow = false; togglePopover(PopoverKind.HEX, -1); });

		Component gradLbl = MiniMessageParser.parse("<gradient:#FF5555:#5555FF>Grad…</gradient>");
		int gradW = Math.max(34, this.font.width(gradLbl) + 8);
		cx = addToolBtn(TextCapabilities.Feature.HEX_COLOR, cx, y, gradW, h, gradLbl, activePopover == PopoverKind.GRADIENT && !popoverForShadow, 0,
			"Apply a multi-color gradient to selected text (2-8 stops, RGB or OKLab blending)", () -> { popoverForShadow = false; togglePopover(PopoverKind.GRADIENT, -1); });

		Component prideLbl = MiniMessageParser.parse("<pride:trans>Pride…</pride>");
		int prideW = Math.max(36, this.font.width(prideLbl) + 8);
		cx = addToolBtn(TextCapabilities.Feature.HEX_COLOR, cx, y, prideW, h, prideLbl, activePopover == PopoverKind.PRIDE && !popoverForShadow, 0,
			"Apply a Pride flag gradient to selected text", () -> { popoverForShadow = false; togglePopover(PopoverKind.PRIDE, -1); });

		Component rainbowLbl = MiniMessageParser.parse("<rainbow>Rainbow</rainbow>");
		int rainbowW = Math.max(44, this.font.width(rainbowLbl) + 8);
		if (cx + rainbowW <= maxRight) {
			addToolBtn(TextCapabilities.Feature.HEX_COLOR, cx, y, rainbowW, h, rainbowLbl, false, 0,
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
		cx = addToolBtn(TextCapabilities.Feature.SHADOW, cx, y, autoW, h, Component.literal("Auto"), "default".equals(st.shadowMode()), 0,
			"Use Vanilla automatic drop shadow", () -> {
				doc.applyStyle(s -> s.withShadow("default", s.shadowHex()));
				this.init();
			});

		int noneW = Math.max(30, this.font.width("None") + 8);
		cx = addToolBtn(TextCapabilities.Feature.SHADOW, cx, y, noneW, h, Component.literal("None"), "none".equals(st.shadowMode()), 0,
			"Disable drop shadow completely (transparent)", () -> {
				doc.applyStyle(s -> s.withShadow("none", s.shadowHex()));
				this.init();
			});

		int hexW = Math.max(32, this.font.width("Hex…") + 8);
		cx = addToolBtn(TextCapabilities.Feature.SHADOW, cx, y, hexW, h, Component.literal("Hex…"), activePopover == PopoverKind.SHADOW, 0,
			"Pick a custom #AARRGGBB shadow color (including alpha)", () -> { popoverForShadow = true; togglePopover(PopoverKind.SHADOW, -1); });

		Component gradLbl = MiniMessageParser.parse("<gradient:#FF5555:#5555FF>Grad…</gradient>");
		int gradW = Math.max(34, this.font.width(gradLbl) + 8);
		if (cx + gradW <= maxRight) {
			cx = addToolBtn(TextCapabilities.Feature.SHADOW, cx, y, gradW, h, gradLbl, activePopover == PopoverKind.GRADIENT && popoverForShadow, 0,
				"Apply a 2-color shadow gradient across selected text", () -> { popoverForShadow = true; togglePopover(PopoverKind.GRADIENT, -1); });
		}

		Component prideLbl = MiniMessageParser.parse("<pride:trans>Pride…</pride>");
		int prideW = Math.max(36, this.font.width(prideLbl) + 8);
		if (cx + prideW <= maxRight) {
			cx = addToolBtn(TextCapabilities.Feature.SHADOW, cx, y, prideW, h, prideLbl, activePopover == PopoverKind.PRIDE && popoverForShadow, 0,
				"Apply a Pride flag shadow gradient across selected text", () -> { popoverForShadow = true; togglePopover(PopoverKind.PRIDE, -1); });
		}

		Component rainbowLbl = MiniMessageParser.parse("<rainbow>Rainbow</rainbow>");
		int rainbowW = Math.max(44, this.font.width(rainbowLbl) + 8);
		if (cx + rainbowW <= maxRight) {
			addToolBtn(TextCapabilities.Feature.SHADOW, cx, y, rainbowW, h, rainbowLbl, false, 0,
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

		int scopeW = 46;
		List<com.cneditclient.editor.RegistrySearchList.Entry> scopeOptions = new ArrayList<>();
		for (String sc : TARGET_SCOPES) {
			scopeOptions.add(com.cneditclient.editor.RegistrySearchList.Entry.of(sc, sc + "  \u2014  " + scopeDescription(sc)));
		}
		StyledButton scopeBtn = FormBuilder.dropdownButton(this.font, cx, y, scopeW, "target selector", scopeOptions, scope, scope, false, e -> {
			for (int i = 0; i < TARGET_SCOPES.length; i++) {
				if (TARGET_SCOPES[i].equals(e.id())) {
					targetScopeIdx = i;
					com.cneditclient.ModConfig.get().textStudioScope = e.id();
					com.cneditclient.ModConfig.save();
				}
			}
		});
		scopeBtn.active = !previewTab && (exportFormatIdx == 0 || exportFormatIdx == 1);
		scopeBtn.withTooltipText(scopeBtn.active ? "Target selector for /tellraw and /title (" + scopeDescription(scope) + ")"
			: "Target selector \u2014 only used by /tellraw and /title");
		this.addRenderableWidget(scopeBtn);
		cx += scopeW + 4;

		int copyW = 54;
		int copyX = x + width - copyW;
		// Small gear left of Copy: choose which output formats are shown
		int gearW = h;
		this.addRenderableWidget(new StyledButton(copyX - gearW - 3, y, gearW, h, Component.literal("Output settings"), () ->
			this.minecraft.gui.setScreen(new TextStudioOutputsScreen(this)))
			.withPixelIcon(StyledButton.ICON_GEAR)
			.withTooltipText("Choose which output formats are shown"));
		int rightX = copyX - gearW - 3;

		// Long labels if they fit, otherwise short ones
		String[] formats = exportFormats();
		String[] labels = formats;
		String previewLbl = "Preview";
		if (footerTabsWidth(formats, previewLbl) > rightX - cx - 6) {
			labels = exportFormatsShort();
			previewLbl = "\u25c9";
		}

		int pw = Math.max(18, this.font.width(previewLbl) + 10);
		// book mode with the page column: the page is always visible, no Preview tab
		if (sideColW == 0) this.addRenderableWidget(
			new StyledButton(cx, y, pw, h, Component.literal(previewLbl), () -> {
				previewTab = true;
				exportScrollY = 0;
				this.init();
			}, previewTab ? 0xFFA855F7 : 0).setHighlighted(previewTab)
				.withTooltipText("Preview at the destination: " + previewDescription() + "\nGrows with its content (drag the bar above to resize).")
		);
		if (sideColW == 0) cx += pw + 6;

		for (int i = 0; i < formats.length; i++) {
			if (!formatEnabled(i)) continue;
			final int idx = i;
			int bw = Math.max(i >= 5 ? 18 : 30, this.font.width(labels[i]) + 10);
			boolean sel = !previewTab && i == exportFormatIdx;
			this.addRenderableWidget(
				new StyledButton(cx, y, bw, h, Component.literal(labels[i]), () -> {
					exportFormatIdx = idx;
					previewTab = false;
					exportScrollY = 0;
					com.cneditclient.ModConfig.get().textStudioExportFormat = idx;
					com.cneditclient.ModConfig.save();
					this.init();
				}, sel ? COL_ACCENT_BLUE : 0)
					.setHighlighted(sel)
					.withRawLabel(labels[i])
					.withTooltipText(formatName(i) + ": " + exportFormatHelp(i))
			);
			cx += bw + 3;
		}

		this.addRenderableWidget(
			new StyledButton(copyX, y, copyW, h, Component.literal("Copy"), () -> {
				String out = computeCurrentExportString();
				if (this.minecraft != null) {
					this.minecraft.keyboardHandler.setClipboard(out);
					showToast("Copied " + formatName(exportFormatIdx) + " (" + out.length() + " chars)!");
				}
			}, COL_ACCENT_GREEN).withTooltipText("Copy the " + formatName(exportFormatIdx) + " output to the clipboard")
		);
	}

	private int footerTabsWidth(String[] labels, String previewLbl) {
		int w = Math.max(18, this.font.width(previewLbl) + 10) + 6;
		for (int i = 0; i < labels.length; i++) {
			if (!formatEnabled(i)) continue;
			w += Math.max(i >= 5 ? 18 : 30, this.font.width(labels[i]) + 10) + 3;
		}
		return w;
	}

	private String applyLabel() {
		if (onApplyExport != null) return "Insert into Chat";
		return caps.itemText() ? "Apply to Item" : "Apply";
	}

	/** The text exactly as Apply would hand it to the item (item text gets one root italic:false). */
	private Component resultComponent() {
		// Item custom_name/lore render italic by default; one root-level italic:false keeps them upright
		// without tagging every segment. Explicitly italic segments still override it.
		if (caps.itemText()) {
			return Component.empty().withStyle(st -> st.withItalic(false)).append(doc.toComponent());
		}
		return doc.toComponent();
	}

	private String computeCurrentExportString() {
		String scope = TARGET_SCOPES[targetScopeIdx];
		switch (exportFormatIdx) {
			case 4 -> {
				return doc.toMiniMessage();
			}
			case 5 -> {
				return doc.toLegacyString('&', true);
			}
			case 6 -> {
				return doc.toLegacyString('\u00a7', false);
			}
			default -> {
			}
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

	// ------------------------------------------------------------------ preview tab

	private String previewDescription() {
		return switch (preview.frame()) {
			case TOOLTIP -> "item tooltip (" + caps.targetName().toLowerCase(java.util.Locale.ROOT) + ")";
			case BOOK -> "book page (" + TextPreview.BOOK_PAGE_WIDTH + " px wide)";
			case SIGN -> "sign (4 lines)";
			case CHAT -> "chat message";
		};
	}

	private List<Component> previewLines() {
		Component result = resultComponent();
		if (preview.frame() != TextPreview.Frame.TOOLTIP) {
			return List.of(result);
		}
		try {
			return preview.lines().apply(result);
		} catch (Exception e) {
			return List.of(result);
		}
	}

	/** Wrapped preview rows (tooltips do not wrap, chat wraps at the box width, books at 114 px). */
	private List<net.minecraft.util.FormattedCharSequence> previewRows(int boxW) {
		List<net.minecraft.util.FormattedCharSequence> rows = new ArrayList<>();
		int wrap = switch (preview.frame()) {
			case BOOK -> TextPreview.BOOK_PAGE_WIDTH;
			case SIGN -> 90;
			case CHAT -> Math.max(40, Math.min(320, boxW - 20));
			case TOOLTIP -> Integer.MAX_VALUE / 4;
		};
		for (Component line : previewLines()) {
			List<net.minecraft.util.FormattedCharSequence> split = this.font.split(line, wrap);
			if (split.isEmpty()) {
				rows.add(net.minecraft.util.FormattedCharSequence.EMPTY);
			} else {
				rows.addAll(split);
			}
		}
		return rows;
	}

	private int previewContentHeight(int boxW) {
		int rows = previewRows(boxW).size();
		return switch (preview.frame()) {
			case TOOLTIP -> rows * 10 + 2 + 18;
			case BOOK -> BookPageView.height(this.font, resultComponent(), 0.75f) + 12;
			case SIGN -> SignPreview.totalHeight(preview.sign(), 1f) + 12;
			case CHAT -> rows * 9 + 16;
		};
	}

	private void renderPreview(GuiGraphicsExtractor graphics, int outX, int outY, int outW, int outH, int mouseX, int mouseY) {
		List<net.minecraft.util.FormattedCharSequence> rows = previewRows(outW);
		int contentH = previewContentHeight(outW);
		int maxScroll = Math.max(0, contentH - outH);
		exportScrollY = Math.max(0, Math.min(exportScrollY, maxScroll));
		int sy = (int) exportScrollY;
		graphics.enableScissor(outX + 2, outY + 2, outX + outW - 2, outY + outH - 2);
		switch (preview.frame()) {
			case TOOLTIP -> drawTooltip(graphics, rows, outX + 10, outY + 8 - sy);
			case BOOK -> {
				int px = outX + Math.max(6, (outW - Math.round(BookPageView.W * 0.75f)) / 2);
				BookPageView.render(graphics, this.font, px, outY + 6 - sy, 0.75f, resultComponent(), preview.page(), preview.pages(),
					mouseX, mouseY, false);
			}
			case SIGN -> SignPreview.render(graphics, this.font, outX + 10, outY + 6 - sy, 1f, preview.sign(),
				LoreText.split(resultComponent()), mouseX, mouseY);
			case CHAT -> {
				int ly = outY + 6 - sy;
				int w = 0;
				for (var r : rows) w = Math.max(w, this.font.width(r));
				graphics.fill(outX + 6, ly - 2, outX + 6 + Math.max(w + 8, 120), ly + rows.size() * 9 + 1, 0x80000000);
				for (var r : rows) {
					graphics.text(this.font, r, outX + 9, ly, 0xFFFFFFFF);
					ly += 9;
				}
			}
		}
		graphics.disableScissor();
		String tag = switch (preview.frame()) {
			case TOOLTIP -> "Tooltip preview";
			case BOOK -> "Book page preview";
			case SIGN -> "Sign preview";
			case CHAT -> "Chat preview";
		};
		int tw = this.font.width(tag) + 8;
		graphics.fill(outX + outW - tw - 4, outY + 2, outX + outW - 2, outY + 13, 0xDD090E1A);
		graphics.text(this.font, tag, outX + outW - tw, outY + 4, 0xFFA855F7);
	}

	/** Blend button tooltip: the two modes side by side, the active one highlighted. */
	private static Component blendTooltip(boolean oklab) {
		return Component.empty()
			.append(blendRow("OKLab", "even brightness, no muddy middle", oklab)).append("\n")
			.append(blendRow("RGB", "classic MiniMessage blend", !oklab)).append("\n")
			.append(Component.literal("Click to switch · click a color square to edit a stop").withColor(0x64748B));
	}

	private static Component blendRow(String name, String what, boolean active) {
		return Component.literal(active ? "▶ " : "    ").withColor(0x60A5FA)
			.append(Component.literal(name).withStyle(st -> st.withColor(active ? 0x60A5FA : 0x94A3B8).withBold(active)))
			.append(Component.literal("  " + what).withColor(active ? 0xF1F5F9 : 0x94A3B8));
	}

	/** Vanilla-like tooltip box: dark violet background with a purple gradient border. */
	private void drawTooltip(GuiGraphicsExtractor graphics, List<net.minecraft.util.FormattedCharSequence> rows, int tx, int ty) {
		int w = 0;
		for (var r : rows) w = Math.max(w, this.font.width(r));
		int th = rows.size() * 10 + (rows.size() > 1 ? 2 : 0) - 2;
		graphics.fill(tx - 3, ty - 4, tx + w + 3, ty - 3, 0xF0100010);
		graphics.fill(tx - 3, ty + th + 3, tx + w + 3, ty + th + 4, 0xF0100010);
		graphics.fill(tx - 4, ty - 3, tx + w + 4, ty + th + 3, 0xF0100010);
		graphics.fillGradient(tx - 3, ty - 3 + 1, tx - 2, ty + th + 2, 0x505000FF, 0x5028007F);
		graphics.fillGradient(tx + w + 2, ty - 3 + 1, tx + w + 3, ty + th + 2, 0x505000FF, 0x5028007F);
		graphics.fill(tx - 3, ty - 3, tx + w + 3, ty - 2, 0x505000FF);
		graphics.fill(tx - 3, ty + th + 2, tx + w + 3, ty + th + 3, 0x5028007F);
		int ly = ty;
		for (int i = 0; i < rows.size(); i++) {
			if (i == preview.markLine()) {
				graphics.fill(tx - 2, ly - 1, tx - 1, ly + 8, 0xAAA855F7);
			}
			graphics.text(this.font, rows.get(i), tx, ly, 0xFFFFFFFF);
			ly += i == 0 ? 12 : 10;
		}
	}

	/** The side column: real book page or item tooltip of the edited text, updated live. */
	private void renderSidePreview(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (preview.frame() == TextPreview.Frame.BOOK) {
			BookPageView.render(graphics, this.font, sideX, sideY, bookScale, resultComponent(), preview.page(), preview.pages(),
				mouseX, mouseY, false);
			return;
		}
		drawPanel(graphics, sideX, sideY, sideColW, sideH, 0xFF090E1A, COL_BORDER);
		if (preview.frame() == TextPreview.Frame.SIGN) {
			graphics.text(this.font, "Sign preview", sideX + 6, sideY + 5, 0xFFA855F7);
			SignPreview.Look look = preview.sign();
			float scale = Math.max(0.5f, Math.min(2f, (sideColW - 12) / (float) SignPreview.width(look)));
			scale = Math.min(scale, Math.max(0.5f, (sideH - 40) / (float) SignPreview.height(look)));
			int sx = sideX + (sideColW - Math.round(SignPreview.width(look) * scale)) / 2;
			List<Component> lines = LoreText.split(resultComponent());
			SignPreview.render(graphics, this.font, sx, sideY + 20, scale, look, lines, mouseX, mouseY);
			if (lines.size() > 4) {
				graphics.text(this.font, "\u26a0 Only 4 lines fit: " + (lines.size() - 4) + " dropped",
					sideX + 6, sideY + 20 + SignPreview.totalHeight(look, scale) + 2, 0xFFFBBF24);
			}
			return;
		}
		graphics.text(this.font, "Tooltip preview", sideX + 6, sideY + 5, 0xFFA855F7);
		List<net.minecraft.util.FormattedCharSequence> rows = previewRows(Integer.MAX_VALUE / 4);
		int w = 0;
		for (var r : rows) w = Math.max(w, this.font.width(r));
		int th = rows.size() * 10 + 8;
		// wide tooltips shrink to the column (down to half size) instead of being cut off
		float scale = Math.max(0.5f, Math.min(1f, (sideColW - 20) / (float) Math.max(1, w + 8)));
		int boxTop = sideY + 18;
		int viewH = sideH - 20;
		double maxScroll = Math.max(0, th * scale + 8 - viewH);
		sideScroll = Math.max(0, Math.min(sideScroll, maxScroll));
		graphics.enableScissor(sideX + 1, boxTop, sideX + sideColW - 1, sideY + sideH - 1);
		graphics.pose().pushMatrix();
		graphics.pose().translate(sideX + 10, (float) (boxTop + 6 - sideScroll));
		graphics.pose().scale(scale, scale);
		drawTooltip(graphics, rows, 0, 0);
		graphics.pose().popMatrix();
		graphics.disableScissor();
		if (maxScroll > 0) {
			graphics.text(this.font, sideScroll < maxScroll ? "\u25bc scroll" : "\u25b2 scroll", sideX + sideColW - 50, sideY + 5, COL_TEXT_MUTED);
		}
	}

	private void buildActivePopover() {
		int centerX = panelX + panelW / 2;
		int topY = canvasY + 6;

		switch (activePopover) {
			case HEX -> {
				popW = 236;
				popH = 152;
				popX = clampPopoverX(centerX - popW / 2, popW);
				popY = topY;

				String[] modes = {"HSV", "RGB", "OKLCH"};
				for (int i = 0; i < modes.length; i++) {
					final int m = i;
					this.addRenderableWidget(
						new StyledButton(popX + 10 + i * 45, popY + 20, 42, 14, Component.literal(modes[i]), () -> {
							com.cneditclient.ModConfig.get().colorPickerMode = m;
							com.cneditclient.ModConfig.save();
							this.init();
						}).setHighlighted(pickerMode() == m).withTooltipText(pickerModeHelp(m))
					);
				}

				pickerHexBox = new EditBox(this.font, popX + 10, popY + 112, 74, 16, Component.literal("Hex"));
				pickerHexBox.setMaxLength(7);
				pickerHexBox.setHint(Component.literal("#RRGGBB"));
				pickerHexBox.setValue(String.format("#%06X", pickRgb));
				pickerHexBox.setResponder(v -> {
					if (suppressPickerHex) return;
					Integer rgb = RichTextDocument.parseHexRgb(v);
					if (rgb != null) setPickRgb(rgb, 0, false);
				});
				this.addRenderableWidget(pickerHexBox);
				this.setFocused(pickerHexBox);

				boolean forStop = pickerTargetStop >= 0;
				this.addRenderableWidget(
					new StyledButton(popX + popW - 70, popY + 112, 60, 16, Component.literal(forStop ? "Set stop" : "Apply"), this::applyPickedColor,
						COL_ACCENT_GREEN).withTooltipText(forStop ? "Use this color for gradient stop " + (pickerTargetStop + 1)
						: "Apply this color to the selection or typing (Enter)")
				);
				addPopoverCloseBtn();
			}
			case GRADIENT -> {
				popW = 292;
				popX = clampPopoverX(centerX - popW / 2, popW);
				popY = topY;
				int n = gradStops.size();
				int rows = (n + 3) / 4;
				int stopsY = popY + 22;
				int ctrlY = stopsY + rows * 20 + 2;
				popH = ctrlY + 22 + 18 - popY;

				for (int i = 0; i < n; i++) {
					final int idx = i;
					int bx = popX + 10 + (i % 4) * 68;
					int by = stopsY + (i / 4) * 20;
					EditBox box = new EditBox(this.font, bx + 14, by, 50, 16, Component.literal("Stop " + (i + 1)));
					box.setMaxLength(7);
					box.setValue(gradStops.get(i));
					box.setResponder(v -> {
						if (idx < gradStops.size()) gradStops.set(idx, v.trim());
					});
					this.addRenderableWidget(box);
				}

				int cx = popX + 10;
				StyledButton add = new StyledButton(cx, ctrlY, 18, 16, Component.literal("+"), () -> {
					if (gradStops.size() < MAX_GRAD_STOPS) {
						gradStops.add(gradStops.get(gradStops.size() - 1));
						this.init();
					}
				}).withTooltipText("Add a color stop (max " + MAX_GRAD_STOPS + ")");
				add.active = gradStops.size() < MAX_GRAD_STOPS;
				this.addRenderableWidget(add);
				cx += 20;
				StyledButton remove = new StyledButton(cx, ctrlY, 18, 16, Component.literal("\u2212"), () -> {
					if (gradStops.size() > 2) {
						gradStops.remove(gradStops.size() - 1);
						this.init();
					}
				}).withTooltipText("Remove the last color stop");
				remove.active = gradStops.size() > 2;
				this.addRenderableWidget(remove);
				cx += 20;
				this.addRenderableWidget(new StyledButton(cx, ctrlY, 18, 16, Component.literal("\u21c4"), () -> {
					java.util.Collections.reverse(gradStops);
					this.init();
				}).withTooltipText("Reverse the stop order"));
				cx += 22;
				boolean oklab = com.cneditclient.ModConfig.get().gradientOklab;
				this.addRenderableWidget(new StyledButton(cx, ctrlY, 70, 16, Component.literal(oklab ? "Blend: OKLab" : "Blend: RGB"), () -> {
					com.cneditclient.ModConfig.get().gradientOklab = !com.cneditclient.ModConfig.get().gradientOklab;
					com.cneditclient.ModConfig.save();
					this.init();
				}).setHighlighted(oklab).withTooltipAbove(blendTooltip(oklab)));

				this.addRenderableWidget(
					new StyledButton(popX + popW - 70, ctrlY, 60, 16, Component.literal("Apply"), () -> {
						int[] palette = gradientPalette();
						if (palette == null) {
							showToast("Use valid #RRGGBB colors for all stops.");
							return;
						}
						boolean ok = popoverForShadow
							? doc.applyShadowGradientToSelection(palette, false, com.cneditclient.ModConfig.get().gradientOklab)
							: doc.applyGradientToSelection(palette, false, com.cneditclient.ModConfig.get().gradientOklab);
						if (ok) {
							showToast(popoverForShadow ? "Applied shadow gradient!" : "Applied text gradient!");
						} else {
							showToast("Select text first to apply a gradient!");
						}
						closePopover();
					}, COL_ACCENT_GREEN).withTooltipText("Interpolate the gradient across the selected characters")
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
				popH = 100;
				popX = clampPopoverX(panelX + panelW - popW - 12, popW);
				popY = topY;

				String[][] modes = {{"Text", "text", "Tooltip text (MiniMessage)"}, {"Item", "item", "Shows an item's tooltip (like hovering it in the inventory)"},
					{"Entity", "entity", "Shows an entity's name, type and UUID"}};
				for (int i = 0; i < modes.length; i++) {
					String[] m = modes[i];
					this.addRenderableWidget(new StyledButton(popX + 10 + i * 47, popY + 20, 44, 14, Component.literal(m[0]), () -> {
						draftHoverMode = m[1];
						this.init();
					}).setHighlighted(m[1].equals(draftHoverMode)).withTooltipText(m[2]));
				}

				switch (draftHoverMode) {
					case "item" -> {
						EditBox itemBox = new EditBox(this.font, popX + 10, popY + 40, popW - 20, 16, Component.literal("Item"));
						itemBox.setMaxLength(2048);
						itemBox.setHint(Component.literal("minecraft:diamond_sword[enchantments={sharpness:5}] 1"));
						itemBox.setValue(draftHoverItem);
						itemBox.setResponder(v -> draftHoverItem = v);
						this.addRenderableWidget(itemBox);
						this.setFocused(itemBox);
						this.addRenderableWidget(new StyledButton(popX + 10, popY + 60, 58, 15, Component.literal("From hand"), () -> {
							if (this.minecraft != null && this.minecraft.player != null && !this.minecraft.player.getMainHandItem().isEmpty()) {
								draftHoverItem = RichTextDocument.itemTemplateToString(
									net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(this.minecraft.player.getMainHandItem()));
								this.init();
							} else {
								showToast("Hold an item in your main hand.");
							}
						}).withTooltipText("Use the item in your main hand (with all its components)"));
						if (InventoryPicker.available()) {
							this.addRenderableWidget(new StyledButton(popX + 72, popY + 60, 76, 15, Component.literal("\u2b07 Inventory\u2026"), () ->
								InventoryPicker.open(stack -> {
									if (!stack.isEmpty()) {
										draftHoverItem = RichTextDocument.itemTemplateToString(net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(stack));
									}
								})).withTooltipText("Pick an item from your inventory"));
						}
					}
					case "entity" -> {
						int typeW = 96;
						int nameW = 84;
						int uuidW = popW - 20 - typeW - nameW - 8;
						EditBox typeBox = new EditBox(this.font, popX + 10, popY + 40, typeW, 16, Component.literal("Type"));
						typeBox.setMaxLength(128);
						typeBox.setHint(Component.literal("minecraft:zombie"));
						typeBox.setValue(draftEntType);
						typeBox.setResponder(v -> draftEntType = v.trim());
						this.addRenderableWidget(typeBox);
						this.setFocused(typeBox);
						EditBox uuidBox = new EditBox(this.font, popX + 14 + typeW, popY + 40, uuidW, 16, Component.literal("UUID"));
						uuidBox.setMaxLength(36);
						uuidBox.setHint(Component.literal("UUID (optional)"));
						uuidBox.setValue(draftEntUuid);
						uuidBox.setResponder(v -> draftEntUuid = v.trim());
						this.addRenderableWidget(uuidBox);
						EditBox nameBox = new EditBox(this.font, popX + popW - 10 - nameW, popY + 40, nameW, 16, Component.literal("Name"));
						nameBox.setMaxLength(256);
						nameBox.setHint(Component.literal("Name (optional)"));
						nameBox.setValue(draftEntName);
						nameBox.setResponder(v -> draftEntName = v);
						this.addRenderableWidget(nameBox);

						List<com.cneditclient.editor.RegistrySearchList.Entry> types = new ArrayList<>();
						for (var key : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.keySet()) {
							types.add(com.cneditclient.editor.RegistrySearchList.Entry.of(key.toString(), key.toString()));
						}
						types.sort(java.util.Comparator.comparing(com.cneditclient.editor.RegistrySearchList.Entry::id));
						this.addRenderableWidget(new StyledButton(popX + 10, popY + 60, 44, 15, Component.literal("Type\u2026"), () ->
							PickerScreen.open("Select entity type", "Search\u2026", types, draftEntType, true, e -> draftEntType = e.id()))
							.withTooltipText("Choose the entity type"));
						this.addRenderableWidget(new StyledButton(popX + 58, popY + 60, 28, 15, Component.literal("\u263a\u25be"), () ->
							PickerScreen.open("Select player", "Name\u2026", onlinePlayerEntries(), null, false, e -> {
								String[] np = e.id().split("\\|", 2);
								draftEntType = "minecraft:player";
								draftEntName = np[0];
								draftEntUuid = np.length > 1 ? np[1] : "";
							})).withTooltipText("Use a player: you or anyone online (fills type, UUID and name)"));
						this.addRenderableWidget(new StyledButton(popX + 90, popY + 60, 76, 15, Component.literal("Random UUID"), () -> {
							draftEntUuid = java.util.UUID.randomUUID().toString();
							this.init();
						}).withTooltipText("Generate a random UUID"));
					}
					default -> {
						EditBox hoverBox = new EditBox(this.font, popX + 10, popY + 40, popW - 20, 16, Component.literal("Hover"));
						hoverBox.setMaxLength(1024);
						hoverBox.setHint(Component.literal("Hover text (MiniMessage supported, e.g. <gold>Click me!)"));
						hoverBox.setValue(draftHoverText);
						hoverBox.setResponder(v -> draftHoverText = v);
						this.addRenderableWidget(hoverBox);
						this.setFocused(hoverBox);
					}
				}

				this.addRenderableWidget(
					new StyledButton(popX + popW - 134, popY + 80, 58, 16, Component.literal("Clear"), () -> {
						draftHoverText = "";
						applyTargetStyle(st -> st.withHover("text", ""));
						closePopover();
					}, COL_ACCENT_RED).withTooltipText("Remove the hover event from the selection")
				);
				this.addRenderableWidget(
					new StyledButton(popX + popW - 72, popY + 80, 62, 16, Component.literal("Apply"), () -> {
						String value = draftHoverValue();
						if (!value.isBlank() && RichTextDocument.buildHoverEvent(draftHoverMode, value) == null) {
							showToast("entity".equals(draftHoverMode) ? "Unknown entity type or invalid UUID." : "Unknown item or invalid components.");
							return;
						}
						applyTargetStyle(st -> st.withHover(draftHoverMode, value));
						closePopover();
					}, COL_LEGEND_HOVER).withTooltipText("Apply the hover event to the selection or typing")
				);
				addPopoverCloseBtn();
			}
			case CLICK -> {
				popW = Math.min(390, panelW - 24);
				popH = 106;
				popX = clampPopoverX(panelX + panelW - popW - 12, popW);
				popY = topY;

				int ax = popX + 10;
				for (String[] act : CLICK_ACTIONS) {
					int aw = Math.max(26, this.font.width(act[0]) + 8);
					this.addRenderableWidget(
						new StyledButton(ax, popY + 20, aw, 16, Component.literal(act[0]), () -> {
							draftClickAction = act[1];
							if ("none".equals(act[1])) {
								applyTargetStyle(st -> st.withClick("none", ""));
								closePopover();
							} else {
								this.init();
							}
						}).setHighlighted(act[1].equals(draftClickAction))
							.withTooltipText(clickActionHelp(act[1]))
					);
					ax += aw + 3;
				}

				boolean dialog = "show_dialog".equals(draftClickAction);
				EditBox valBox = new EditBox(this.font, popX + 10, popY + 40, popW - 20 - (dialog ? 20 : 0), 16, Component.literal("ClickValue"));
				valBox.setMaxLength(1024);
				valBox.setHint(Component.literal(clickValueHint(draftClickAction)));
				valBox.setValue(draftClickValue);
				valBox.setResponder(v -> draftClickValue = v);
				this.addRenderableWidget(valBox);
				this.setFocused(valBox);
				if (dialog) {
					List<com.cneditclient.editor.RegistrySearchList.Entry> dialogs = new ArrayList<>();
					var reg = RichTextDocument.registries();
					if (reg != null) {
						reg.lookup(net.minecraft.core.registries.Registries.DIALOG).ifPresent(l -> l.listElementIds().forEach(k ->
							dialogs.add(com.cneditclient.editor.RegistrySearchList.Entry.of(k.identifier().toString(), k.identifier().toString()))));
					}
					this.addRenderableWidget(new StyledButton(popX + popW - 28, popY + 40, 18, 16, Component.literal("\u25be"), () ->
						PickerScreen.open("Select dialog", "Search\u2026", dialogs, draftClickValue, true, e -> draftClickValue = e.id()))
						.withTooltipText(dialogs.isEmpty() ? "No dialogs known (join a world first)" : "Choose one of the " + dialogs.size() + " dialogs of this world"));
				}

				EditBox insBox = new EditBox(this.font, popX + 104, popY + 60, popW - 114, 16, Component.literal("Insertion"));
				insBox.setMaxLength(256);
				insBox.setHint(Component.literal("Text put into the chat input (optional)"));
				insBox.setValue(draftInsertion);
				insBox.setResponder(v -> draftInsertion = v);
				this.addRenderableWidget(insBox);

				this.addRenderableWidget(
					new StyledButton(popX + 10, popY + 84, 44, 16, Component.literal("Test"), () -> {
						if ("none".equals(draftClickAction) || draftClickValue.isBlank()) {
							showToast("Enter a click value first.");
						} else if ("copy_to_clipboard".equals(draftClickAction) && this.minecraft != null) {
							this.minecraft.keyboardHandler.setClipboard(draftClickValue);
							showToast("Click Test: Copied '" + draftClickValue + "'!");
						} else if (RichTextDocument.buildClickEvent(draftClickAction, draftClickValue) == null) {
							showToast("\u26a0 Invalid value for " + draftClickAction);
						} else {
							showToast("Click Test [" + draftClickAction + "]: " + draftClickValue);
						}
					}).withTooltipText("Check this click event")
				);

				this.addRenderableWidget(
					new StyledButton(popX + popW - 134, popY + 84, 58, 16, Component.literal("Clear"), () -> {
						draftClickAction = "none";
						draftClickValue = "";
						draftInsertion = "";
						applyTargetStyle(st -> st.withClick("none", "").withInsertion(""));
						closePopover();
					}, COL_ACCENT_RED).withTooltipText("Remove click event and insertion from the selection")
				);
				this.addRenderableWidget(
					new StyledButton(popX + popW - 72, popY + 84, 62, 16, Component.literal("Apply"), () -> {
						if (!"none".equals(draftClickAction) && !draftClickValue.isBlank()
							&& RichTextDocument.buildClickEvent(draftClickAction, draftClickValue) == null) {
							showToast("show_dialog".equals(draftClickAction)
								? "\u26a0 Dialog not found in this world: it is kept in MiniMessage but dropped from JSON/SNBT."
								: "\u26a0 Invalid value: the click event is ignored until it is fixed.");
						}
						applyTargetStyle(st -> st.withClick(draftClickAction, draftClickValue).withInsertion(draftInsertion));
						closePopover();
					}, COL_LEGEND_CLICK).withTooltipText("Apply click action and insertion to the selection or typing")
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
				popW = Math.min(320, panelW - 24);
				popH = 112;
				popX = clampPopoverX(centerX - popW / 2, popW);
				popY = topY;

				EditBox transBox = new EditBox(this.font, popX + 10, popY + 22, popW - 86, 16, Component.literal("Key"));
				transBox.setMaxLength(256);
				transBox.setHint(Component.literal("item.minecraft.diamond"));
				transBox.setValue(draftTransKey);
				transBox.setResponder(v -> draftTransKey = v.trim());
				this.addRenderableWidget(transBox);
				this.setFocused(transBox);

				EditBox fbBox = new EditBox(this.font, popX + 10, popY + 42, popW - 20, 16, Component.literal("Fallback"));
				fbBox.setMaxLength(512);
				fbBox.setHint(Component.literal("Fallback if the key is unknown (optional)"));
				fbBox.setValue(draftTransFallback);
				fbBox.setResponder(v -> draftTransFallback = v);
				this.addRenderableWidget(fbBox);

				EditBox argBox = new EditBox(this.font, popX + 10, popY + 62, popW - 20, 16, Component.literal("Args"));
				argBox.setMaxLength(1024);
				argBox.setHint(Component.literal("Arguments %s, separated by |  (MiniMessage, e.g. <gold>Steve|3)"));
				argBox.setValue(draftTransArgs);
				argBox.setResponder(v -> draftTransArgs = v);
				this.addRenderableWidget(argBox);

				boolean update = editTokenIdx >= 0;
				this.addRenderableWidget(
					new StyledButton(popX + popW - 70, popY + 22, 60, 16, Component.literal(update ? "Update" : "Insert"), () -> {
						if (draftTransKey.isBlank()) {
							showToast("Enter a translation key.");
							return;
						}
						if (editTokenIdx >= 0) {
							doc.replaceToken(editTokenIdx, DocToken.ofTranslatable(draftTransKey, draftTransFallback, translationArgs(), null));
						} else {
							doc.insertTranslatable(draftTransKey, draftTransFallback, translationArgs());
						}
						showToast((update ? "Updated " : "Inserted ") + draftTransKey);
						closePopover();
					}, COL_ACCENT_GREEN).withTooltipText(update ? "Update the translation at this position" : "Insert the translation at the cursor")
				);
				addPopoverCloseBtn();
			}
			case HEAD -> {
				popW = 280;
				popH = 66;
				popX = clampPopoverX(centerX - popW / 2, popW);
				popY = topY;

				EditBox nameBox = new EditBox(this.font, popX + 10, popY + 22, 118, 16, Component.literal("Player"));
				nameBox.setMaxLength(36);
				nameBox.setHint(Component.literal("Name or UUID"));
				nameBox.setValue(draftHeadPlayer);
				nameBox.setResponder(v -> draftHeadPlayer = v.trim());
				this.addRenderableWidget(nameBox);
				this.setFocused(nameBox);
				this.addRenderableWidget(new StyledButton(popX + 132, popY + 22, 26, 16, Component.literal("\u25be"), () ->
					PickerScreen.open("Select player", "Name or UUID\u2026", onlinePlayerEntries(), null, true, e -> {
						String id = e.id();
						draftHeadPlayer = id.contains("|") ? id.substring(0, id.indexOf('|')) : id;
					})).withTooltipText("You or anyone online \u2014 or just type any name or UUID into the field"));
				this.addRenderableWidget(new StyledButton(popX + 162, popY + 22, 50, 16, Component.literal(draftHeadHat ? "Hat: on" : "Hat: off"), () -> {
					draftHeadHat = !draftHeadHat;
					this.init();
				}).setHighlighted(draftHeadHat).withTooltipText("Show the outer skin layer (hat)"));
				boolean update = editTokenIdx >= 0;
				this.addRenderableWidget(
					new StyledButton(popX + popW - 62, popY + 22, 52, 16, Component.literal(update ? "Update" : "Insert"), () -> {
						if (draftHeadPlayer.isBlank()) {
							showToast("Enter a player name or UUID.");
							return;
						}
						if (editTokenIdx >= 0) {
							doc.replaceToken(editTokenIdx, DocToken.ofHead(draftHeadPlayer, draftHeadHat, null));
						} else {
							doc.insertHead(draftHeadPlayer, draftHeadHat);
						}
						showToast((update ? "Updated head of " : "Inserted head of ") + draftHeadPlayer);
						closePopover();
					}, COL_ACCENT_GREEN).withTooltipText(update ? "Update this head" : "Insert the head at the cursor")
				);
				addPopoverCloseBtn();
			}
			case TEMPLATES -> {
				popW = Math.min(340, panelW - 24);
				popX = clampPopoverX(centerX - popW / 2, popW);
				popY = topY;
				List<com.cneditclient.ModConfig.TextTemplate> list = userTemplates();
				int total = list.size();
				// The list uses the height down to the bottom of the window; more templates scroll (wheel or scrollbar)
				int maxRows = Math.max(3, (panelY + panelH - 8 - popY - 50) / 18);
				int rows = Math.max(1, Math.min(total, maxRows));
				templateRows = rows;
				templateScroll = Math.max(0, Math.min(templateScroll, total - rows));
				popH = 22 + rows * 18 + 26;

				boolean scrollbar = total > rows;
				int rowW = popW - 20 - (scrollbar ? 8 : 0);
				for (int r = 0; r < rows && r + templateScroll < total; r++) {
					final int i = r + templateScroll;
					com.cneditclient.ModConfig.TextTemplate t = list.get(i);
					String name = t.name;
					String mini = t.miniMessage;
					int ry = popY + 22 + r * 18;
					int mainW = rowW - 38 - 18;
					Component shown = MiniMessageParser.parse(mini);
					if (this.font.width(shown) > mainW - 10) {
						shown = Component.literal(this.font.plainSubstrByWidth(name, mainW - 10));
					}
					this.addRenderableWidget(new StyledButton(popX + 10, ry, mainW, 16, shown, () -> {
						doc.insertMiniMessage(mini);
						showToast("Inserted template " + name);
						closePopover();
					}).withTooltipText("\u2605 " + name + "\nClick: insert at the cursor\n\n" + mini));
					this.addRenderableWidget(new StyledButton(popX + 10 + mainW + 2, ry, 36, 16, Component.literal("Load"), () -> {
						doc.loadMiniMessage(mini);
						showToast("Loaded template " + name + " (Ctrl+Z to undo)");
						closePopover();
					}).withTooltipText("Replace the whole text with this template"));
					boolean confirm = pendingTemplateDelete == i;
					this.addRenderableWidget(new StyledButton(popX + 10 + rowW - 16, ry, 16, 16, Component.literal(confirm ? "?" : "\u00d7"), () -> {
						if (pendingTemplateDelete != i) {
							pendingTemplateDelete = i;
							this.init();
							return;
						}
						pendingTemplateDelete = -1;
						if (i < list.size()) {
							String removed = list.remove(i).name;
							com.cneditclient.ModConfig.save();
							showToast("Deleted template " + removed);
						}
						this.init();
					}, COL_ACCENT_RED).setHighlighted(confirm).withTooltipText(confirm ? "Click again to delete \"" + name + "\"" : "Delete this template"));
				}

				int by = popY + popH - 22;
				EditBox nameBox = new EditBox(this.font, popX + 10, by, popW - 20 - 96, 16, Component.literal("Name"));
				nameBox.setMaxLength(48);
				nameBox.setHint(Component.literal("Name for a new template"));
				nameBox.setValue(draftTemplateName);
				nameBox.setResponder(v -> draftTemplateName = v);
				this.addRenderableWidget(nameBox);
				this.setFocused(nameBox);
				boolean sel = doc.hasSelection();
				this.addRenderableWidget(new StyledButton(popX + popW - 102, by, 92, 16, Component.literal(sel ? "\u2605 Save selection" : "\u2605 Save text"), () -> {
					String mini = sel ? doc.getSelectedMiniMessage() : doc.toMiniMessage();
					if (mini.isBlank()) {
						showToast("Nothing to save.");
						return;
					}
					String name = draftTemplateName.isBlank()
						? this.font.plainSubstrByWidth(MiniMessageParser.parse(mini).getString().trim(), 100)
						: draftTemplateName.trim();
					userTemplates().add(new com.cneditclient.ModConfig.TextTemplate(name.isEmpty() ? "Template" : name, mini));
					com.cneditclient.ModConfig.save();
					draftTemplateName = "";
					templateScroll = Integer.MAX_VALUE;
					showToast("Saved template " + name);
					this.init();
				}, 0xFFFBBF24).withTooltipText(sel ? "Save the selected text as a template" : "Save the whole text as a template"));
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

	private int templateScroll = 0;
	private int templateRows = 1;
	private int pendingTemplateDelete = -1;
	private boolean draggingTemplateBar = false;

	private static List<com.cneditclient.ModConfig.TextTemplate> userTemplates() {
		com.cneditclient.ModConfig cfg = com.cneditclient.ModConfig.get();
		if (cfg.textTemplates == null) cfg.textTemplates = new ArrayList<>();
		if (cfg.templateSeedVersion < TEMPLATE_SEED_VERSION) {
			// Add examples that are new since the last seeding (never re-adds ones the user deleted earlier)
			java.util.Set<String> before = new java.util.HashSet<>();
			if (cfg.templateSeedVersion >= 1) {
				before.add("Link");
				before.add("Command button");
			}
			java.util.Set<String> present = new java.util.HashSet<>();
			for (var t : cfg.textTemplates) present.add(t.name);
			for (String[] t : STARTER_TEMPLATES) {
				if (!before.contains(t[0]) && !present.contains(t[0])) {
					cfg.textTemplates.add(new com.cneditclient.ModConfig.TextTemplate(t[0], t[1]));
				}
			}
			cfg.templateSeedVersion = TEMPLATE_SEED_VERSION;
			com.cneditclient.ModConfig.save();
		}
		return cfg.textTemplates;
	}

	/** Scrollbar track of the template list (x, y, h), or null when everything fits. */
	private int[] templateBar() {
		int total = userTemplates().size();
		if (activePopover != PopoverKind.TEMPLATES || total <= templateRows) return null;
		return new int[]{popX + popW - 16, popY + 22, templateRows * 18 - 2};
	}

	private void scrollTemplatesTo(double my) {
		int[] bar = templateBar();
		if (bar == null) return;
		int total = userTemplates().size();
		float t = ColorMath.clamp01((float) ((my - bar[1]) / Math.max(1, bar[2])));
		int target = Math.round(t * (total - templateRows));
		if (target != templateScroll) {
			templateScroll = target;
			pendingTemplateDelete = -1;
			this.init();
		}
	}

	private List<String> translationArgs() {
		List<String> out = new ArrayList<>();
		if (draftTransArgs != null && !draftTransArgs.isBlank()) {
			for (String a : draftTransArgs.split("\\|")) {
				out.add(a.trim());
			}
		}
		return out;
	}

	private void openTranslationPopover(int tokIdx) {
		if (tokIdx >= 0 && tokIdx < doc.size() && doc.tokens().get(tokIdx).kind == DocToken.Kind.TRANSLATABLE) {
			DocToken t = doc.tokens().get(tokIdx);
			draftTransKey = t.keybind == null ? "" : t.keybind;
			draftTransFallback = t.extraParam == null ? "" : t.extraParam;
			draftTransArgs = String.join("|", t.args);
			activePopover = PopoverKind.NONE;
			togglePopover(PopoverKind.TRANSLATABLE, -1);
			editTokenIdx = tokIdx;
			this.init();
		} else {
			editTokenIdx = -1;
			togglePopover(PopoverKind.TRANSLATABLE, -1);
		}
	}

	private void openHeadPopover(int tokIdx) {
		if (tokIdx >= 0 && tokIdx < doc.size() && doc.tokens().get(tokIdx).kind == DocToken.Kind.HEAD) {
			DocToken t = doc.tokens().get(tokIdx);
			draftHeadPlayer = t.keybind == null ? "" : t.keybind;
			draftHeadHat = t.headHat();
			activePopover = PopoverKind.NONE;
			togglePopover(PopoverKind.HEAD, -1);
			editTokenIdx = tokIdx;
			this.init();
		} else {
			editTokenIdx = -1;
			if (draftHeadPlayer.isBlank() && this.minecraft != null && this.minecraft.player != null) {
				draftHeadPlayer = this.minecraft.player.getName().getString();
			}
			togglePopover(PopoverKind.HEAD, -1);
		}
	}

	/** You first, then everyone in the tab list. Entry id = "name|uuid". */
	private List<com.cneditclient.editor.RegistrySearchList.Entry> onlinePlayerEntries() {
		return Choices.onlinePlayers();
	}

	private String draftHoverValue() {
		return switch (draftHoverMode) {
			case "item" -> draftHoverItem.trim();
			case "entity" -> draftEntType.isBlank() ? "" : draftEntType.trim() + "|" + draftEntUuid.trim() + "|" + draftEntName;
			default -> draftHoverText;
		};
	}

	private static String clickActionHelp(String action) {
		return switch (action) {
			case "none" -> "Remove the click event";
			case "run_command" -> "Run a command (or send a chat message) when clicked";
			case "suggest_command" -> "Put text into the chat input when clicked";
			case "open_url" -> "Open a web link (http/https) after a confirmation";
			case "copy_to_clipboard" -> "Copy text to the clipboard";
			case "change_page" -> "Go to a page (written books only)";
			case "show_dialog" -> "Open a dialog (dialog id of a data pack or vanilla, e.g. minecraft:server_links)";
			case "custom" -> "Send a custom payload to the server (for plugins/mods): id|SNBT payload";
			default -> action;
		};
	}

	private static String clickValueHint(String action) {
		return switch (action) {
			case "open_url" -> "https://example.com";
			case "copy_to_clipboard" -> "Text to copy";
			case "change_page" -> "2";
			case "suggest_command" -> "/msg Steve ";
			case "show_dialog" -> "minecraft:server_links";
			case "custom" -> "namespace:id|{optional:'SNBT payload'}";
			default -> "/say Hello!";
		};
	}

	// ------------------------------------------------------------------ color picker

	private static int pickerMode() {
		return Math.max(0, Math.min(2, com.cneditclient.ModConfig.get().colorPickerMode));
	}

	private static String pickerModeHelp(int m) {
		return switch (m) {
			case 0 -> "HSV: pick saturation/brightness in the field and the hue on the bar";
			case 1 -> "RGB: set red, green and blue exactly (0-255)";
			default -> "OKLCH: perceptual lightness, chroma and hue.\nColors with the same L look equally bright; great for matching palettes.";
		};
	}

	/** @param source 1 = changed via HSV, 3 = changed via OKLCH, anything else = from outside (hex, RGB, recent) */
	private void setPickRgb(int rgb, int source, boolean updateBox) {
		pickRgb = rgb & 0xFFFFFF;
		if (source != 1) {
			float[] hsv = ColorMath.rgbToHsv(pickRgb);
			if (hsv[1] > 0.001f && hsv[2] > 0.001f) pickH = hsv[0];
			pickS = hsv[1];
			pickV = hsv[2];
		}
		if (source != 3) {
			float[] lch = ColorMath.rgbToOklch(pickRgb);
			pickL = lch[0];
			pickC = lch[1];
			if (lch[1] > 0.002f) pickHue = lch[2];
		}
		draftHex = String.format("#%06X", pickRgb);
		if (updateBox && pickerHexBox != null) {
			suppressPickerHex = true;
			pickerHexBox.setValue(draftHex);
			suppressPickerHex = false;
		}
	}

	private void applyPickedColor() {
		int rgb = pickRgb;
		com.cneditclient.ModConfig.pushRecentColor(rgb);
		if (pickerTargetStop >= 0 && pickerTargetStop < gradStops.size()) {
			gradStops.set(pickerTargetStop, String.format("#%06X", rgb));
			pickerTargetStop = -1;
			activePopover = PopoverKind.NONE;
			togglePopover(PopoverKind.GRADIENT, -1);
			return;
		}
		applyTargetStyle(st -> st.withColorRgb(rgb));
		closePopover();
	}

	private int pickAreaY() {
		return popY + 40;
	}

	/** Which picker control is under the mouse: 1 SV field, 2 hue bar, 3..5 slider, 0 none. */
	private int pickerHit(double mx, double my) {
		int ay = pickAreaY();
		if (pickerMode() == 0) {
			if (mx >= popX + 10 && mx < popX + 138 && my >= ay && my < ay + 60) return 1;
			if (mx >= popX + 144 && mx < popX + 154 && my >= ay && my < ay + 60) return 2;
			return 0;
		}
		for (int i = 0; i < 3; i++) {
			int sy = ay + i * 20 + 3;
			if (mx >= popX + 22 && mx < popX + 150 && my >= sy - 2 && my < sy + 14) return 3 + i;
		}
		return 0;
	}

	private void updatePickerFromMouse(int control, double mx, double my) {
		int ay = pickAreaY();
		switch (control) {
			case 1 -> {
				pickS = ColorMath.clamp01((float) ((mx - (popX + 10)) / 127.0));
				pickV = 1f - ColorMath.clamp01((float) ((my - ay) / 59.0));
				setPickRgb(ColorMath.hsvToRgb(pickH, pickS, pickV), 1, true);
			}
			case 2 -> {
				pickH = ColorMath.clamp01((float) ((my - ay) / 59.0));
				setPickRgb(ColorMath.hsvToRgb(pickH, pickS, pickV), 1, true);
			}
			case 3, 4, 5 -> {
				float t = ColorMath.clamp01((float) ((mx - (popX + 24)) / 123.0));
				int ch = control - 3;
				if (pickerMode() == 1) {
					int v = Math.round(t * 255f);
					int r = (pickRgb >> 16) & 0xFF;
					int g = (pickRgb >> 8) & 0xFF;
					int b = pickRgb & 0xFF;
					if (ch == 0) r = v;
					if (ch == 1) g = v;
					if (ch == 2) b = v;
					setPickRgb(ColorMath.rgb(r, g, b), 0, true);
				} else {
					if (ch == 0) pickL = t;
					if (ch == 1) pickC = t * ColorMath.OKLCH_MAX_CHROMA;
					if (ch == 2) pickHue = t * 360f;
					setPickRgb(ColorMath.oklchToRgb(pickL, pickC, pickHue), 3, true);
				}
			}
			default -> {
			}
		}
	}

	/** Color of slider {@code ch} at position t (0..1) with the other channels fixed. */
	private int sliderColor(int ch, float t) {
		if (pickerMode() == 1) {
			int v = Math.round(t * 255f);
			int r = (pickRgb >> 16) & 0xFF;
			int g = (pickRgb >> 8) & 0xFF;
			int b = pickRgb & 0xFF;
			return ColorMath.rgb(ch == 0 ? v : r, ch == 1 ? v : g, ch == 2 ? v : b);
		}
		float l = ch == 0 ? t : pickL;
		float c = ch == 1 ? t * ColorMath.OKLCH_MAX_CHROMA : pickC;
		float h = ch == 2 ? t * 360f : pickHue;
		return ColorMath.oklchToRgb(l, c, h);
	}

	private float sliderValue(int ch) {
		if (pickerMode() == 1) {
			return ((pickRgb >> (16 - ch * 8)) & 0xFF) / 255f;
		}
		return switch (ch) {
			case 0 -> pickL;
			case 1 -> pickC / ColorMath.OKLCH_MAX_CHROMA;
			default -> pickHue / 360f;
		};
	}

	private void renderColorPicker(GuiGraphicsExtractor graphics) {
		int ay = pickAreaY();
		if (pickerMode() == 0) {
			int fx = popX + 10;
			for (int gx = 0; gx < 128; gx += 4) {
				for (int gy = 0; gy < 60; gy += 4) {
					int c = ColorMath.hsvToRgb(pickH, gx / 127f, 1f - gy / 59f);
					graphics.fill(fx + gx, ay + gy, fx + gx + 4, ay + gy + 4, 0xFF000000 | c);
				}
			}
			drawBorder(graphics, fx - 1, ay - 1, 130, 62, COL_BORDER);
			int mx = fx + Math.round(pickS * 127f);
			int my = ay + Math.round((1f - pickV) * 59f);
			drawBorder(graphics, mx - 2, my - 2, 5, 5, ColorMath.contrastText(pickRgb));
			int hx = popX + 144;
			for (int gy = 0; gy < 60; gy++) {
				graphics.fill(hx, ay + gy, hx + 10, ay + gy + 1, 0xFF000000 | ColorMath.hsvToRgb(gy / 59f, 1f, 1f));
			}
			drawBorder(graphics, hx - 1, ay - 1, 12, 62, COL_BORDER);
			int hy = ay + Math.round(pickH * 59f);
			graphics.fill(hx - 2, hy, hx + 12, hy + 1, 0xFFFFFFFF);
		} else {
			String[] names = pickerMode() == 1 ? new String[]{"R", "G", "B"} : new String[]{"L", "C", "H"};
			for (int ch = 0; ch < 3; ch++) {
				int sy = ay + ch * 20 + 3;
				graphics.text(this.font, names[ch], popX + 10, sy + 2, COL_TEXT_MUTED);
				int sx = popX + 24;
				for (int seg = 0; seg < 124; seg += 4) {
					graphics.fill(sx + seg, sy, sx + seg + 4, sy + 12, 0xFF000000 | sliderColor(ch, seg / 123f));
				}
				drawBorder(graphics, sx - 1, sy - 1, 126, 14, COL_BORDER);
				int kx = sx + Math.round(ColorMath.clamp01(sliderValue(ch)) * 123f);
				graphics.fill(kx - 1, sy - 2, kx + 2, sy + 14, 0xFFFFFFFF);
				graphics.fill(kx, sy - 1, kx + 1, sy + 13, 0xFF000000);
			}
		}

		// new / old color swatches
		int px = popX + 162;
		graphics.fill(px, ay, px + 64, ay + 30, 0xFF000000 | pickRgb);
		graphics.text(this.font, "new", px + 3, ay + 3, ColorMath.contrastText(pickRgb));
		TokenStyle cur = doc.getToolbarStyle();
		int old = cur.colorRgb() != null ? cur.colorRgb() : 0xFFFFFF;
		if (pickerTargetStop >= 0 && pickerTargetStop < gradStops.size()) {
			Integer stop = RichTextDocument.parseHexRgb(gradStops.get(pickerTargetStop));
			if (stop != null) old = stop;
		}
		graphics.fill(px, ay + 30, px + 64, ay + 46, 0xFF000000 | old);
		graphics.text(this.font, "old", px + 3, ay + 34, ColorMath.contrastText(old));
		drawBorder(graphics, px - 1, ay - 1, 66, 48, COL_BORDER);
		graphics.text(this.font, MiniMessageParser.parse("<#" + String.format("%06X", pickRgb) + ">Aa</#" + String.format("%06X", pickRgb) + ">"), px + 2, ay + 50, 0xFFFFFFFF);

		// numeric values
		String values = switch (pickerMode()) {
			case 0 -> String.format("H %d\u00b0  S %d%%  V %d%%", Math.round(pickH * 360f), Math.round(pickS * 100f), Math.round(pickV * 100f));
			case 1 -> String.format("R %d  G %d  B %d", (pickRgb >> 16) & 0xFF, (pickRgb >> 8) & 0xFF, pickRgb & 0xFF);
			default -> String.format(java.util.Locale.ROOT, "L %.2f  C %.3f  H %d\u00b0", pickL, pickC, Math.round(pickHue))
				+ (ColorMath.oklchInGamut(pickL, pickC, pickHue) ? "" : "  (clipped)");
		};
		graphics.text(this.font, values, popX + 10, popY + 102, COL_TEXT_MUTED);

		// recent colors
		List<String> recent = com.cneditclient.ModConfig.get().recentColors;
		graphics.text(this.font, "Recent", popX + 10, popY + 136, COL_TEXT_MUTED);
		if (recent != null) {
			for (int i = 0; i < Math.min(12, recent.size()); i++) {
				Integer c = RichTextDocument.parseHexRgb(recent.get(i));
				if (c == null) continue;
				int sx = popX + 48 + i * 15;
				graphics.fill(sx, popY + 134, sx + 12, popY + 146, 0xFF000000 | c);
				drawBorder(graphics, sx, popY + 134, 12, 12, c == pickRgb ? 0xFFFFFFFF : COL_BORDER);
			}
		}
	}

	/** Handles clicks on custom-drawn popover parts (picker field/sliders, recent swatches, gradient stop squares). */
	private boolean handlePopoverCustomClick(double mx, double my) {
		if (activePopover == PopoverKind.HEX) {
			int hit = pickerHit(mx, my);
			if (hit != 0) {
				pickerDrag = hit;
				updatePickerFromMouse(hit, mx, my);
				return true;
			}
			List<String> recent = com.cneditclient.ModConfig.get().recentColors;
			if (recent != null && my >= popY + 134 && my < popY + 146) {
				for (int i = 0; i < Math.min(12, recent.size()); i++) {
					int sx = popX + 48 + i * 15;
					if (mx >= sx && mx < sx + 12) {
						Integer c = RichTextDocument.parseHexRgb(recent.get(i));
						if (c != null) setPickRgb(c, 0, true);
						return true;
					}
				}
			}
		} else if (activePopover == PopoverKind.GRADIENT) {
			for (int i = 0; i < gradStops.size(); i++) {
				int bx = popX + 10 + (i % 4) * 68;
				int by = popY + 22 + (i / 4) * 20;
				if (mx >= bx && mx < bx + 12 && my >= by + 2 && my < by + 14) {
					pickerTargetStop = i;
					activePopover = PopoverKind.NONE;
					togglePopover(PopoverKind.HEX, -1);
					return true;
				}
			}
		}
		return false;
	}

	/** Gradient stops as RGB, or null if one is invalid. */
	private int[] gradientPalette() {
		int[] palette = new int[gradStops.size()];
		for (int i = 0; i < palette.length; i++) {
			Integer c = RichTextDocument.parseHexRgb(gradStops.get(i));
			if (c == null) return null;
			palette[i] = c;
		}
		return palette;
	}

	private int clampPopoverX(int desiredX, int w) {
		return Math.max(panelX + 8, Math.min(desiredX, panelX + panelW - w - 8));
	}

	/**
	 * Tool button for a text feature. If the current target does not support it, the button stays usable but is
	 * drawn amber and its tooltip explains why (our capability table might be wrong for some setups).
	 */
	private int addToolBtn(TextCapabilities.Feature feature, int x, int y, int w, int h, Component label, boolean active, int accent, String tooltip, Runnable action) {
		if (caps.supports(feature)) {
			return addToolBtn(x, y, w, h, label, active, accent, tooltip, action);
		}
		String warn = "\u26a0 " + caps.targetName() + ": " + caps.reason(feature) + "\n(Still usable if you know it works.)\n\n" + tooltip;
		return addToolBtn(x, y, w, h, label, active, COL_WARN_AMBER, warn, action);
	}

	private static final int COL_WARN_AMBER = 0xFFFBBF24;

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

	/** InputConstants has no constant for I (key codes are the lowercase ASCII letters). */
	private static final int KEYCODE_I = 'i';

	private static final String IMPORT_TOOLTIP = "Import from clipboard: MiniMessage, JSON text, /tellraw, /title,\n& or section-sign color codes (incl. &#RRGGBB) or plain text";

	/** Format name for tooltips and toasts (those render the section sign as a formatting code). */
	private static String formatName(int idx) {
		return idx == 6 ? "Section-sign codes" : exportFormats()[idx];
	}

	/** Line ranges [start, end) of the export text wrapped by width (section signs measured literally). */
	private List<int[]> wrapRanges(String text, int maxW) {
		List<int[]> out = new ArrayList<>();
		int start = 0;
		int lineW = 0;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '\n') {
				out.add(new int[]{start, i});
				start = i + 1;
				lineW = 0;
				continue;
			}
			int cw = rawWidth(String.valueOf(c));
			if (lineW + cw > maxW && i > start) {
				out.add(new int[]{start, i});
				start = i;
				lineW = 0;
			}
			lineW += cw;
		}
		out.add(new int[]{start, text.length()});
		return out;
	}

	private int rawWidth(String s) {
		return this.font.width(net.minecraft.util.FormattedCharSequence.forward(s, net.minecraft.network.chat.Style.EMPTY));
	}

	/** Width of canvas and footer (narrower when the book page column is shown). */
	private int lowerW() {
		return panelW - 16 - (sideColW > 0 ? sideColW + 8 : 0);
	}

	/** Export box (x, y, w, h). */
	private int[] exportBox() {
		return new int[]{panelX + 8, footerY + 24, lowerW(), Math.max(20, effectiveExportH)};
	}

	private boolean inExportBox(double mx, double my) {
		int[] b = exportBox();
		return !previewTab && mx >= b[0] && mx < b[0] + b[2] - 5 && my >= b[1] && my < b[1] + b[3];
	}

	/** Character index in the export text under the mouse (uses the lines of the last frame). */
	private int exportIndexAt(double mx, double my) {
		if (exportLines.isEmpty()) return 0;
		int[] b = exportBox();
		int line = (int) Math.floor((my - (b[1] + 4) + exportScrollY) / 10.0);
		if (line < 0) return exportLines.get(0)[0];
		if (line >= exportLines.size()) return exportLines.get(exportLines.size() - 1)[1];
		int[] r = exportLines.get(line);
		double x = mx - (b[0] + 5);
		int acc = 0;
		for (int i = r[0]; i < r[1]; i++) {
			int cw = rawWidth(String.valueOf(exportSelText.charAt(i)));
			if (x < acc + cw / 2.0) return i;
			acc += cw;
		}
		return r[1];
	}

	private boolean hasExportSelection() {
		return exportSelAnchor >= 0 && exportSelCursor >= 0 && exportSelAnchor != exportSelCursor;
	}

	private void clearExportSelection() {
		exportSelAnchor = -1;
		exportSelCursor = -1;
		draggingExportSel = false;
	}

	/** Wraps plain text by width without interpreting section-sign codes, so exports show them literally. */
	private List<net.minecraft.util.FormattedCharSequence> wrapRaw(String text, int maxW) {
		List<net.minecraft.util.FormattedCharSequence> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		int lineW = 0;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '\n') {
				out.add(net.minecraft.util.FormattedCharSequence.forward(line.toString(), net.minecraft.network.chat.Style.EMPTY));
				line.setLength(0);
				lineW = 0;
				continue;
			}
			int cw = this.font.width(net.minecraft.util.FormattedCharSequence.forward(String.valueOf(c), net.minecraft.network.chat.Style.EMPTY));
			if (lineW + cw > maxW && !line.isEmpty()) {
				out.add(net.minecraft.util.FormattedCharSequence.forward(line.toString(), net.minecraft.network.chat.Style.EMPTY));
				line.setLength(0);
				lineW = 0;
			}
			line.append(c);
			lineW += cw;
		}
		out.add(net.minecraft.util.FormattedCharSequence.forward(line.toString(), net.minecraft.network.chat.Style.EMPTY));
		return out;
	}

	private void clearFormatting() {
		doc.applyStyle(TokenStyle::clearedFormatting);
		showToast(doc.hasSelection() ? "Cleared formatting of the selection" : "Typing without formatting");
		this.init();
	}

	/** Index in FONT_IDS, or -1 for a custom (resource pack) font. */
	private static int getFontIdx(String fontId) {
		for (int i = 0; i < RichTextDocument.FONT_IDS.length; i++) {
			if (RichTextDocument.FONT_IDS[i].equals(fontId)) return i;
		}
		return -1;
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
		} else if (tok.kind == DocToken.Kind.HEAD || tok.kind == DocToken.Kind.TRANSLATABLE) {
			boolean head = tok.kind == DocToken.Kind.HEAD;
			actions.add(new ContextAction(head ? "Edit Head\u2026" : "Edit Translation\u2026", COL_ACCENT_BLUE, () -> {
				if (head) {
					openHeadPopover(tokenIdx);
				} else {
					openTranslationPopover(tokenIdx);
				}
			}));
			actions.add(new ContextAction("Edit Hover\u2026", COL_LEGEND_HOVER, () -> togglePopover(PopoverKind.HOVER, tokenIdx)));
			actions.add(new ContextAction("Edit Click\u2026", COL_LEGEND_CLICK, () -> togglePopover(PopoverKind.CLICK, tokenIdx)));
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
		int lowerRight = panelX + 8 + lowerW();
		boolean splitterHover = mouseX >= panelX + 8 && mouseX <= lowerRight && mouseY >= footerY - 3 && mouseY <= footerY + 3;
		int footerRight = sideColW > 0 ? lowerRight + 4 : panelX + panelW - 1;
		graphics.fill(panelX + 1, footerY, footerRight, panelY + panelH - 1, COL_BG_FOOTER);
		graphics.fill(panelX + 1, footerY, footerRight, footerY + 1, (draggingSplitter || splitterHover) ? COL_ACCENT_BLUE : COL_BORDER);
		if (sideColW > 0) {
			renderSidePreview(graphics, mouseX, mouseY);
		}
		// Center grip pill on splitter
		int gripX = panelX + 8 + lowerW() / 2 - 18;
		graphics.fill(gripX, footerY - 1, gripX + 36, footerY + 2, (draggingSplitter || splitterHover) ? COL_ACCENT_BLUE : 0xFF475569);

		int outX = panelX + 8;
		int outY = footerY + 24;
		int outW = lowerW();
		int outH = Math.max(20, effectiveExportH);
		drawPanel(graphics, outX, outY, outW, outH, 0xFF090E1A, COL_BORDER);

		if (previewTab) {
			renderPreview(graphics, outX, outY, outW, outH, mouseX, mouseY);
		} else {
		String exportText = computeCurrentExportString();
		String lenBadge = exportText.length() + " chars";
		boolean overChatLimit = (exportFormatIdx == 0 || exportFormatIdx == 1) && exportText.length() > 256;
		int badgeW = this.font.width(lenBadge) + 8;

		if (!exportText.equals(exportSelText)) {
			clearExportSelection();
			exportSelText = exportText;
		}
		exportLines = wrapRanges(exportText, Math.max(40, outW - 14));
		int lineStep = 10;
		// One extra line of space at the bottom so the last line can scroll clear of the char count
		int totalOutH = exportLines.size() * lineStep + 6 + 11;
		int maxOutScroll = Math.max(0, totalOutH - outH);
		exportScrollY = Math.max(0, Math.min(exportScrollY, maxOutScroll));

		graphics.enableScissor(outX + 2, outY + 2, outX + outW - 5, outY + outH - 2);
		int selA = Math.min(exportSelAnchor, exportSelCursor);
		int selB = Math.max(exportSelAnchor, exportSelCursor);
		boolean sel = hasExportSelection();
		for (int i = 0; i < exportLines.size(); i++) {
			int ly = outY + 4 + i * lineStep - (int) exportScrollY;
			if (ly + lineStep >= outY && ly <= outY + outH) {
				int[] r = exportLines.get(i);
				String line = exportText.substring(r[0], r[1]);
				if (sel && selA < Math.max(r[1], r[0] + 1) && selB > r[0]) {
					int from = Math.max(selA, r[0]);
					int to = Math.min(selB, r[1]);
					int x1 = outX + 5 + rawWidth(exportText.substring(r[0], from));
					int x2 = outX + 5 + rawWidth(exportText.substring(r[0], to));
					if (selB > r[1] && i < exportLines.size() - 1) x2 += 3; // marks the line break
					graphics.fill(x1, ly - 1, Math.max(x1 + 1, x2), ly + 9, 0x993B82F6);
				}
				graphics.text(this.font, net.minecraft.util.FormattedCharSequence.forward(line, net.minecraft.network.chat.Style.EMPTY),
					outX + 5, ly, COL_TEXT_PRIMARY);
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

		// Char count badge in the bottom-right corner of the export box
		int bx = outX + outW - badgeW - 6;
		int by = outY + outH - 13;
		graphics.fill(bx - 2, by, bx + badgeW, by + 11, 0xDD090E1A);
		graphics.text(this.font, lenBadge, bx + 2, by + 2, overChatLimit ? 0xFFFBBF24 : COL_TEXT_MUTED);
		}

		// Render Popover panel background BEFORE super.extractRenderState so popover widgets draw on top
		if (activePopover != PopoverKind.NONE) {
			renderPopoverChrome(graphics);
		}

		super.extractRenderState(graphics, mouseX, mouseY, partialTick);

		// Live capability warning: unsupported features that the text actually uses
		var usedUnsupported = caps.usedUnsupported(doc);
		if (!usedUnsupported.isEmpty()) {
			String warn = "\u26a0 " + caps.targetName() + " ignores: " + TextCapabilities.labels(usedUnsupported);
			String shown = this.font.plainSubstrByWidth(warn, canvasW - 12);
			int wy = canvasY + canvasH - 13;
			graphics.fill(canvasX + 2, wy - 2, canvasX + 8 + this.font.width(shown), wy + 10, 0xEE1C1405);
			graphics.text(this.font, shown, canvasX + 5, wy, COL_WARN_AMBER);
			if (mouseX >= canvasX && mouseX < canvasX + canvasW && mouseY >= wy - 2 && mouseY < wy + 10) {
				List<Component> lines = new ArrayList<>();
				lines.add(Component.literal("Not supported by " + caps.targetName() + ":").withColor(COL_WARN_AMBER));
				for (TextCapabilities.Feature f : usedUnsupported) {
					lines.add(Component.literal("\u2022 " + f.label + ": " + caps.reason(f)));
				}
				graphics.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
			}
		}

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
			if (hs.hasHover() || hs.hasClick() || hs.hasInsertion()) {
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
			boolean hasClk = tok.style.hasClick() || tok.style.hasInsertion();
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
			case HEX -> pickerTargetStop >= 0 ? "Color for Gradient Stop " + (pickerTargetStop + 1) : "Color Picker";
			case GRADIENT -> (popoverForShadow ? "Shadow Gradient" : "Gradient") + " \u00b7 " + gradStops.size() + " stops (selection)";
			case HEAD -> "Player Head";
			case TEMPLATES -> "Templates & Favorites";
			case PRIDE -> "Pride Flag Gradient (Selection)";
			case SHADOW -> "Text Shadow Color";
			case KEYBIND -> "Insert Keybind";
			case SCORE -> "Insert Scoreboard Value (Target / Objective)";
			case SELECTOR -> "Insert Entity Selector";
			case TRANSLATABLE -> editTokenIdx >= 0 ? "Edit Translatable Text" : "Insert Translatable Text";
			case HOVER -> "Hover Event";
			case CLICK -> "Click Event & Shift-Click Insertion";
			default -> "";
		};
		graphics.text(this.font, title, popX + 10, popY + 6, COL_ACCENT_BLUE);

		switch (activePopover) {
			case HEX -> renderColorPicker(graphics);
			case GRADIENT -> {
				boolean oklab = com.cneditclient.ModConfig.get().gradientOklab;
				int n = gradStops.size();
				int[] palette = new int[n];
				for (int i = 0; i < n; i++) {
					Integer c = RichTextDocument.parseHexRgb(gradStops.get(i));
					palette[i] = c == null ? 0x334155 : c;
					int bx = popX + 10 + (i % 4) * 68;
					int by = popY + 22 + (i / 4) * 20;
					graphics.fill(bx, by + 2, bx + 12, by + 14, 0xFF000000 | palette[i]);
					drawBorder(graphics, bx, by + 2, 12, 12, c == null ? COL_ACCENT_RED : 0xFFFFFFFF);
				}
				int barX = popX + 10;
				int barY = popY + popH - 16;
				int barW = popW - 20;
				for (int x = 0; x < barW; x += 2) {
					int c = ColorMath.sampleGradient(palette, x / (float) Math.max(1, barW - 1), oklab);
					graphics.fill(barX + x, barY, barX + x + 2, barY + 10, 0xFF000000 | c);
				}
				drawBorder(graphics, barX, barY, barW, 10, COL_BORDER);
			}
			case HOVER -> {
				switch (draftHoverMode) {
					case "item" -> {
						var t = RichTextDocument.parseItemString(draftHoverItem);
						int x = popX + 154;
						if (t != null) {
							var stack = t.create();
							graphics.item(stack, x, popY + 59);
							graphics.text(this.font, this.font.plainSubstrByWidth(stack.getHoverName().getString(), popW - 186), x + 20, popY + 63, COL_TEXT_PRIMARY);
						} else if (!draftHoverItem.isBlank()) {
							graphics.text(this.font, "\u26a0 Unknown item / invalid components", x, popY + 63, COL_ACCENT_RED);
						}
					}
					case "entity" -> {
						boolean ok = RichTextDocument.buildHoverEvent("entity", draftHoverValue()) != null;
						if (!ok && !draftEntType.isBlank()) {
							graphics.text(this.font, "\u26a0 Unknown type / invalid UUID", popX + 172, popY + 63, COL_ACCENT_RED);
						}
					}
					default -> {
						Component prev = draftHoverText.isBlank()
							? Component.literal("Preview: (empty)").withColor(0x64748B)
							: MiniMessageParser.parse(draftHoverText);
						graphics.text(this.font, prev, popX + 10, popY + 62, COL_TEXT_PRIMARY);
					}
				}
			}
			case CLICK -> graphics.text(this.font, "Shift-click inserts:", popX + 10, popY + 64, COL_TEXT_MUTED);
			case TEMPLATES -> {
				int total = userTemplates().size();
				if (total == 0) {
					graphics.text(this.font, "No templates yet \u2014 save text below.", popX + 12, popY + 26, COL_TEXT_MUTED);
				}
				int[] bar = templateBar();
				if (bar != null) {
					graphics.fill(bar[0], bar[1], bar[0] + 4, bar[1] + bar[2], 0x33000000);
					int thumbH = Math.max(12, bar[2] * templateRows / total);
					int maxScroll = total - templateRows;
					int thumbY = bar[1] + (int) ((bar[2] - thumbH) * (templateScroll / (double) maxScroll));
					graphics.fill(bar[0], thumbY, bar[0] + 4, thumbY + thumbH, draggingTemplateBar ? 0xFFA855F7 : 0xAA60A5FA);
				}
			}
			case TRANSLATABLE -> {
				Component prev = DocToken.ofTranslatable(draftTransKey.isBlank() ? "?" : draftTransKey, draftTransFallback, translationArgs(), null).toSingleComponent();
				graphics.text(this.font, Component.literal("Preview: ").withColor(0x64748B).append(prev), popX + 10, popY + 92, COL_TEXT_PRIMARY);
			}
			case HEAD -> {
				if (!draftHeadPlayer.isBlank()) {
					Component head = DocToken.ofHead(draftHeadPlayer, draftHeadHat, null).toSingleComponent();
					graphics.text(this.font, Component.literal("Preview: ").withColor(0x64748B).append(head)
						.append(Component.literal("  " + draftHeadPlayer).withColor(0x94A3B8)), popX + 10, popY + 46, COL_TEXT_PRIMARY);
				}
			}
			default -> {
			}
		}
	}

	private void renderInteractiveTokenTooltip(GuiGraphicsExtractor graphics, TokenStyle hs, int mouseX, int mouseY) {
		List<Component> lines = new ArrayList<>();
		if (hs.hasHover()) {
			switch (hs.hoverMode()) {
				case "item" -> lines.add(Component.literal("\u25a3 Item: " + hs.hoverText()).withColor(0x38BDF8));
				case "entity" -> lines.add(Component.literal("\u263a Entity: " + hs.hoverText().replace("|", "  ")).withColor(0x38BDF8));
				default -> lines.add(MiniMessageParser.parse(hs.hoverText()));
			}
		}
		if (hs.hasClick()) {
			lines.add(Component.literal("\u26a1 " + hs.clickAction() + ": " + hs.clickValue()).withColor(0x4ADE80));
		}
		if (hs.hasInsertion()) {
			lines.add(Component.literal("\u21e7 Shift-click inserts: " + hs.insertion()).withColor(0xFBBF24));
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
				if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && handlePopoverCustomClick(mx, my)) {
					return true;
				}
				int[] tBar = templateBar();
				if (tBar != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT
					&& mx >= tBar[0] - 2 && mx < tBar[0] + 6 && my >= tBar[1] && my < tBar[1] + tBar[2]) {
					draggingTemplateBar = true;
					scrollTemplatesTo(my);
					return true;
				}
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

		// 2a. Text selection in the export box (Ctrl+C copies it)
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && inExportBox(mx, my)) {
			this.clearFocus();
			if (doubleClick) {
				exportSelAnchor = 0;
				exportSelCursor = exportSelText.length();
				draggingExportSel = false;
				return true;
			}
			int idx = exportIndexAt(mx, my);
			if (event.hasShiftDown() && exportSelAnchor >= 0) {
				exportSelCursor = idx;
			} else {
				exportSelAnchor = idx;
				exportSelCursor = idx;
			}
			draggingExportSel = true;
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			clearExportSelection();
		}

		// 2b. Splitter drag handle between canvas and export footer
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && mx >= panelX + 8 && mx <= panelX + 8 + lowerW()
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
		if (pickerDrag != 0 && activePopover == PopoverKind.HEX) {
			updatePickerFromMouse(pickerDrag, event.x(), event.y());
			return true;
		}
		if (draggingTemplateBar) {
			scrollTemplatesTo(event.y());
			return true;
		}
		if (draggingExportSel && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int[] b = exportBox();
			// Scroll while dragging past the top or bottom edge
			if (event.y() < b[1]) exportScrollY = Math.max(0, exportScrollY - 6);
			else if (event.y() > b[1] + b[3]) exportScrollY += 6;
			exportSelCursor = exportIndexAt(event.x(), event.y());
			return true;
		}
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
		if (pickerDrag != 0) {
			pickerDrag = 0;
			return true;
		}
		if (draggingTemplateBar) {
			draggingTemplateBar = false;
			return true;
		}
		if (draggingSplitter && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			draggingSplitter = false;
			return true;
		}
		if (draggingExportSel && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			draggingExportSel = false;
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
		if (sideColW > 0 && preview.frame() == TextPreview.Frame.TOOLTIP && mouseX >= sideX && mouseX < sideX + sideColW
			&& mouseY >= sideY && mouseY < sideY + sideH) {
			sideScroll -= scrollYDelta * 20;
			return true;
		}
		if (activePopover == PopoverKind.TEMPLATES && mouseX >= popX && mouseX <= popX + popW && mouseY >= popY && mouseY <= popY + popH) {
			templateScroll += scrollYDelta > 0 ? -1 : 1;
			pendingTemplateDelete = -1;
			this.init();
			return true;
		}
		if (activePopover == PopoverKind.NONE
			&& mouseX >= panelX + 8 && mouseX <= panelX + panelW - 8
			&& mouseY >= footerY + 24 && mouseY <= footerY + 24 + effectiveExportH) {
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
			if (activePopover == PopoverKind.HEX && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
				applyPickedColor();
				return true;
			}
			return super.keyPressed(event);
		}

		if (hasExportSelection()) {
			if (event.isCopy()) {
				int a = Math.min(exportSelAnchor, exportSelCursor);
				int b = Math.max(exportSelAnchor, exportSelCursor);
				String part = exportSelText.substring(Math.max(0, a), Math.min(exportSelText.length(), b));
				this.minecraft.keyboardHandler.setClipboard(part);
				showToast("Copied " + part.length() + " selected chars of the output");
				return true;
			}
			if (event.isSelectAll()) {
				exportSelAnchor = 0;
				exportSelCursor = exportSelText.length();
				return true;
			}
			// Modifier keys alone (Shift/Ctrl/Alt/Super) keep the selection; anything else goes back to the editor
			if (event.key() < InputConstants.KEY_LSHIFT || event.key() > 347 /* GLFW_KEY_RIGHT_SUPER */) {
				clearExportSelection();
			}
		}

		if (event.hasControlDownWithQuirk()) {
			int key = event.shortcutKey();
			if (key == InputConstants.KEYCODE_Z) {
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
			if (key == InputConstants.KEYCODE_Y) {
				if (doc.redo()) {
					showToast("Redo");
					this.init();
				}
				return true;
			}
			// Word-style formatting shortcuts
			TokenStyle cur = doc.getToolbarStyle();
			if (key == InputConstants.KEYCODE_B) {
				doc.applyStyle(st -> st.withBold(!cur.bold()));
				this.init();
				return true;
			}
			if (key == KEYCODE_I) {
				doc.applyStyle(st -> st.withItalic(!cur.italic()));
				this.init();
				return true;
			}
			if (key == InputConstants.KEYCODE_U) {
				doc.applyStyle(st -> st.withUnderlined(!cur.underlined()));
				this.init();
				return true;
			}
			if (key == InputConstants.KEYCODE_SPACE) {
				clearFormatting();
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
				this.init();
				return true;
			}
			default -> {}
		}

		return super.keyPressed(event);
	}

	/**
	 * Minecraft 26.3 uses SDL3: text (charTyped) events are only delivered while SDL text input is started.
	 * Vanilla only starts it from {@code EditBox.setFocused(true)}, and {@code Gui.setScreen} stops it,
	 * so our custom canvas must claim text input itself whenever no popover EditBox owns it.
	 */
	@Override
	public void tick() {
		super.tick();
		ensureInitialized();
		if (activePopover == PopoverKind.NONE) {
			this.minecraft.textInputManager().startTextInput(this);
		}
	}

	@Override
	public void removed() {
		this.minecraft.textInputManager().stopTextInput(this);
		super.removed();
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
			this.init();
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
