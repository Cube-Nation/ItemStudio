package com.cneditclient.ui;

import com.cneditclient.ComponentCodecHelper;
import com.cneditclient.MiniMessageParser;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Microsoft Word-inspired Rich-Text & MiniMessage Studio:
 * - Top Ribbon Tabs: Home (Styles + Colors + Shadow + Font) | Insert (+ Text, + Sprite, + Key, Import) | Interactive (Hover & Click) | Export
 * - Center Document Canvas: Large interactive rich-text workspace with direct click, right-click context menu, live hover tooltips,
 *   and permanent Word-style range-selection text input (highlight any word & click Bold/Color to auto-split & style just that range!)
 * - Bottom Status Bar: Live MiniMessage preview + quick @a /tellraw copy & Close
 */
public class TextStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEA0F172A;
	private static final int COL_BG_RIBBON = 0xDD1E293B;
	private static final int COL_BG_CANVAS = 0xF00B1120;
	private static final int COL_BG_STATUS = 0xEE111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_DIVIDER = 0xFF475569;
	private static final int COL_TEXT_PRIMARY = 0xFFF8FAFC;
	private static final int COL_TEXT_MUTED = 0xFF94A3B8;
	private static final int COL_ACCENT_BLUE = 0xFF38BDF8;
	private static final int COL_ACCENT_GREEN = 0xFF4ADE80;
	private static final int COL_ACCENT_RED = 0xFFF87171;

	private static final int[] VANILLA_COLORS = {
		0x000000, 0x0000AA, 0x00AA00, 0x00AAAA,
		0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
		0x555555, 0x5555FF, 0x55FF55, 0x55FFFF,
		0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
	};

	private static final String[] PRIDE_FLAG_IDS = {
		"pride", "trans", "bi", "pan", "lesbian", "nonbinary", "ace", "gay"
	};

	private static final String[] PRIDE_FLAG_LABELS = {
		"Pride", "Trans", "Bi", "Pan", "Lesbian", "NB", "Ace", "Gay"
	};

	private static final String[] FONT_IDS = {
		"minecraft:default", "minecraft:uniform", "minecraft:alt", "minecraft:illageralt"
	};

	private static final String[] FONT_LABELS = {
		"Default", "Uniform", "Alt", "Illager"
	};

	private static final String[] TARGET_SCOPES = {"@a", "@s", "@p", "@r"};

	private enum RibbonTab {
		HOME,
		INSERT,
		INTERACTIVE,
		EXPORT
	}

	private enum SegmentKind {
		TEXT,
		SPRITE,
		KEYBIND
	}

	private record ContextAction(String label, int color, Runnable action) {
	}

	private record SegmentHitbox(int idx, int x1, int y1, int x2, int y2) {
		boolean contains(double mx, double my) {
			return mx >= x1 && mx <= x2 && my >= y1 && my <= y2;
		}
	}

	private static final class TextSegment {
		SegmentKind kind;
		String text = "Text";
		String spriteTag = "<sprite:item/diamond>";
		String keybind = "key.jump";

		boolean bold = false;
		boolean italic = false;
		boolean noItalic = true;
		boolean underlined = false;
		boolean strikethrough = false;
		boolean obfuscated = false;
		String fontId = "minecraft:default";

		String colorMode = "none"; // none, solid, gradient, pride, rainbow
		String hexColor = "#5BCEFA";
		String gradStart = "#FF5555";
		String gradEnd = "#5555FF";
		String prideFlag = "trans";
		String shadowMode = "default"; // default, none, custom
		String shadowHex = "#FF000000";

		boolean hoverEnabled = false;
		String hoverText = "";
		String clickAction = "none";
		String clickValue = "";
		String insertion = "";

		static TextSegment text(String t, String colorMode) {
			TextSegment s = new TextSegment();
			s.kind = SegmentKind.TEXT;
			s.text = t;
			s.colorMode = colorMode;
			return s;
		}

		static TextSegment sprite(String tag) {
			TextSegment s = new TextSegment();
			s.kind = SegmentKind.SPRITE;
			s.spriteTag = tag;
			return s;
		}

		static TextSegment keybind(String key) {
			TextSegment s = new TextSegment();
			s.kind = SegmentKind.KEYBIND;
			s.keybind = key;
			return s;
		}

		TextSegment copy() {
			TextSegment c = new TextSegment();
			c.kind = this.kind;
			c.text = this.text;
			c.spriteTag = this.spriteTag;
			c.keybind = this.keybind;
			c.bold = this.bold;
			c.italic = this.italic;
			c.noItalic = this.noItalic;
			c.underlined = this.underlined;
			c.strikethrough = this.strikethrough;
			c.obfuscated = this.obfuscated;
			c.fontId = this.fontId;
			c.colorMode = this.colorMode;
			c.hexColor = this.hexColor;
			c.gradStart = this.gradStart;
			c.gradEnd = this.gradEnd;
			c.prideFlag = this.prideFlag;
			c.shadowMode = this.shadowMode;
			c.shadowHex = this.shadowHex;
			c.hoverEnabled = this.hoverEnabled;
			c.hoverText = this.hoverText;
			c.clickAction = this.clickAction;
			c.clickValue = this.clickValue;
			c.insertion = this.insertion;
			return c;
		}

		boolean hasInteractive() {
			return (hoverEnabled && !hoverText.isBlank()) || (!"none".equals(clickAction) && !clickValue.isBlank()) || !insertion.isBlank();
		}

		String toMiniMessage() {
			if (kind == SegmentKind.SPRITE) {
				return wrapInteractive(spriteTag);
			}
			if (kind == SegmentKind.KEYBIND) {
				return wrapInteractive("<key:" + keybind + ">");
			}
			StringBuilder open = new StringBuilder();
			StringBuilder close = new StringBuilder();
			if (noItalic && !italic) {
				open.append("<!i>");
			}
			if (bold) { open.append("<b>"); close.insert(0, "</b>"); }
			if (italic) { open.append("<i>"); close.insert(0, "</i>"); }
			if (underlined) { open.append("<u>"); close.insert(0, "</u>"); }
			if (strikethrough) { open.append("<st>"); close.insert(0, "</st>"); }
			if (obfuscated) { open.append("<obf>"); close.insert(0, "</obf>"); }
			if (fontId != null && !fontId.isBlank() && !"minecraft:default".equals(fontId)) {
				open.append("<font:").append(fontId).append(">");
			}
			if ("none".equals(shadowMode)) {
				open.append("<shadow:#00000000>");
			} else if ("custom".equals(shadowMode) && !shadowHex.isBlank()) {
				open.append("<shadow:").append(shadowHex.startsWith("#") ? shadowHex : "#" + shadowHex).append(">");
			}
			switch (colorMode) {
				case "solid" -> open.append("<").append(hexColor.startsWith("#") ? hexColor : "#" + hexColor).append(">");
				case "gradient" -> {
					String s1 = gradStart.startsWith("#") ? gradStart : "#" + gradStart;
					String s2 = gradEnd.startsWith("#") ? gradEnd : "#" + gradEnd;
					open.append("<gradient:").append(s1).append(":").append(s2).append(">");
					close.insert(0, "</gradient>");
				}
				case "pride" -> {
					open.append("<pride:").append(prideFlag).append(">");
					close.insert(0, "</pride>");
				}
				case "rainbow" -> {
					open.append("<rainbow>");
					close.insert(0, "</rainbow>");
				}
				default -> {}
			}
			return wrapInteractive(open + text + close);
		}

		private String wrapInteractive(String inner) {
			StringBuilder open = new StringBuilder();
			StringBuilder close = new StringBuilder();
			if (!insertion.isBlank()) {
				open.append("<insert:'").append(insertion.replace("'", "")).append("'>");
			}
			if (hoverEnabled && !hoverText.isBlank()) {
				open.append("<hover:show_text:'").append(hoverText.replace("'", "")).append("'>");
				close.insert(0, "</hover>");
			}
			if (!"none".equals(clickAction) && !clickValue.isBlank()) {
				open.append("<click:").append(clickAction).append(":'").append(clickValue.replace("'", "")).append("'>");
				close.insert(0, "</click>");
			}
			return open + inner + close;
		}

		Component renderComponent() {
			Component c = MiniMessageParser.parse(toMiniMessage());
			if (kind == SegmentKind.TEXT && text.isEmpty()) {
				return Component.literal("␣").withColor(0x64748B);
			}
			return c;
		}
	}

	private final Screen parent;
	private List<TextSegment> segments = new ArrayList<>();
	private int selectedIdx = 0;
	private RibbonTab activeRibbon = RibbonTab.HOME;
	private int targetScopeIdx = 0;

	private EditBox activeTextBox;
	private List<SegmentHitbox> previewHitboxes = new ArrayList<>();
	private int hoveredSegmentIdx = -1;

	private boolean contextMenuOpen = false;
	private int ctxMenuX, ctxMenuY, ctxMenuW;
	private List<ContextAction> ctxMenuActions = List.of();

	// Layout metrics
	private int panelX, panelY, panelW, panelH;
	private int ribbonY, ribbonH;
	private int canvasX, canvasY, canvasW, canvasH;
	private int statusY, statusH;
	private int swatchStartX = -1, swatchStartY = -1;
	private int divider1X = -1, divider2X = -1;

	private String toastMessage = null;
	private long toastUntilMs = 0;

	public TextStudioScreen(Screen parent) {
		super(Component.literal("Text Studio"));
		this.parent = parent;
		ensureInitialized();
	}

	/**
	 * Hotswap-safe lazy init so redefining fields while the screen is open never causes NPEs.
	 */
	private void ensureInitialized() {
		if (segments == null) {
			segments = new ArrayList<>();
		}
		if (segments.isEmpty()) {
			segments.add(TextSegment.text("Hello from CNEditClient! ", "pride"));
			segments.add(TextSegment.sprite("<sprite:item/diamond>"));
		}
		if (previewHitboxes == null) {
			previewHitboxes = new ArrayList<>();
		}
		if (activeRibbon == null) {
			activeRibbon = RibbonTab.HOME;
		}
		if (ctxMenuActions == null) {
			ctxMenuActions = List.of();
		}
		selectedIdx = Math.max(0, Math.min(selectedIdx, segments.size() - 1));
	}

	private TextSegment currentSegment() {
		ensureInitialized();
		return segments.get(selectedIdx);
	}

	private String buildCombinedMiniMessage() {
		ensureInitialized();
		StringBuilder sb = new StringBuilder();
		for (TextSegment seg : segments) {
			sb.append(seg.toMiniMessage());
		}
		return sb.toString();
	}

	private Component buildCombinedComponent() {
		ensureInitialized();
		MutableComponent combined = Component.empty();
		for (TextSegment seg : segments) {
			combined.append(MiniMessageParser.parse(seg.toMiniMessage()));
		}
		return combined;
	}

	private void showToast(String msg) {
		this.toastMessage = msg;
		this.toastUntilMs = System.currentTimeMillis() + 3200L;
	}

	/**
	 * Word-style range formatting: if a substring is highlighted in activeTextBox,
	 * automatically splits that exact range into its own segment and styles ONLY that selection!
	 */
	private void mutateActiveSegment(Consumer<TextSegment> mutator) {
		ensureInitialized();
		TextSegment seg = segments.get(selectedIdx);
		if (seg.kind == SegmentKind.TEXT && activeTextBox != null) {
			String highlighted = activeTextBox.getHighlighted();
			String full = seg.text;
			if (!highlighted.isEmpty() && !highlighted.equals(full)) {
				int cursor = activeTextBox.getCursorPosition();
				int len = highlighted.length();
				int start = -1;
				if (cursor >= len && full.regionMatches(cursor - len, highlighted, 0, len)) {
					start = cursor - len;
				} else if (cursor + len <= full.length() && full.regionMatches(cursor, highlighted, 0, len)) {
					start = cursor;
				}
				if (start >= 0) {
					int end = start + len;
					String before = full.substring(0, start);
					String middle = full.substring(start, end);
					String after = full.substring(end);

					int insertAt = selectedIdx;
					segments.remove(selectedIdx);
					if (!before.isEmpty()) {
						TextSegment bSeg = seg.copy();
						bSeg.text = before;
						segments.add(insertAt++, bSeg);
					}
					TextSegment midSeg = seg.copy();
					midSeg.text = middle;
					segments.add(insertAt, midSeg);
					selectedIdx = insertAt;
					if (!after.isEmpty()) {
						TextSegment aSeg = seg.copy();
						aSeg.text = after;
						segments.add(insertAt + 1, aSeg);
					}
					seg = midSeg;
				}
			}
		}
		mutator.accept(seg);
		this.init();
	}

	@Override
	protected void init() {
		ensureInitialized();
		this.clearWidgets();
		activeTextBox = null;
		swatchStartX = -1;
		swatchStartY = -1;
		divider1X = -1;
		divider2X = -1;
		contextMenuOpen = false;

		int marginX = Math.max(12, Math.min(32, this.width / 16));
		int marginY = Math.max(10, Math.min(18, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		// --- Word Top Ribbon Tab Strip ---
		int tabY = panelY + 6;
		int tx = panelX + 10;
		TextSegment seg = currentSegment();
		tx = addRibbonTab(tx, tabY, "Home", activeRibbon == RibbonTab.HOME, () -> { activeRibbon = RibbonTab.HOME; this.init(); });
		tx = addRibbonTab(tx, tabY, "Insert", activeRibbon == RibbonTab.INSERT, () -> { activeRibbon = RibbonTab.INSERT; this.init(); });
		tx = addRibbonTab(tx, tabY, seg.hasInteractive() ? "Interactive ●" : "Interactive", activeRibbon == RibbonTab.INTERACTIVE, () -> { activeRibbon = RibbonTab.INTERACTIVE; this.init(); });
		addRibbonTab(tx, tabY, "Export", activeRibbon == RibbonTab.EXPORT, () -> { activeRibbon = RibbonTab.EXPORT; this.init(); });

		// Close button top-right like a clean app window
		this.addRenderableWidget(
			new StyledButton(panelX + panelW - 64, tabY, 54, 17, Component.translatable("ici.button.close"), this::onClose)
		);

		// --- Word Ribbon Toolbar Area ---
		ribbonY = panelY + 26;
		ribbonH = 56;
		buildRibbonContent(seg, panelX + 10, ribbonY + 6, panelW - 20);

		// --- Center Document Canvas ("The Page") ---
		statusH = 26;
		statusY = panelY + panelH - statusH;
		canvasX = panelX + 12;
		canvasY = ribbonY + ribbonH + 8;
		canvasW = panelW - 24;
		canvasH = Math.max(76, statusY - canvasY - 8);

		buildCanvasEditorRow(seg, canvasX + 10, canvasY + canvasH - 26, canvasW - 20);

		// --- Bottom Status Bar Quick Actions ---
		String scope = TARGET_SCOPES[targetScopeIdx];
		int sy = statusY + 4;
		int sx = panelX + panelW - 10;
		int tellrawW = 94;
		sx -= tellrawW;
		this.addRenderableWidget(new StyledButton(sx, sy, tellrawW, 18, Component.translatable("ici.button.copy_tellraw"), () -> copyExport("/tellraw " + scope + " ", true), COL_ACCENT_GREEN));
		sx -= 42;
		this.addRenderableWidget(
			new StyledButton(sx, sy, 38, 18, Component.literal(scope).withColor(0xFBBF24), () -> {
				targetScopeIdx = (targetScopeIdx + 1) % TARGET_SCOPES.length;
				this.init();
			}, 0xFFFBBF24).withTooltipText("Target selector (@a, @s, @p, @r)")
		);
	}

	private void buildRibbonContent(TextSegment seg, int x, int y, int width) {
		switch (activeRibbon) {
			case HOME -> buildHomeRibbon(seg, x, y, width);
			case INSERT -> buildInsertRibbon(x, y, width);
			case INTERACTIVE -> buildInteractiveRibbon(seg, x, y, width);
			case EXPORT -> buildExportRibbon(x, y, width);
		}
	}

	private void buildHomeRibbon(TextSegment seg, int x, int y, int width) {
		// Group 1: Font & Basic Formatting (2 compact rows)
		int gx = x;
		gx = addToggleBtn(gx, y, Component.literal("B").withStyle(ChatFormatting.BOLD), seg.bold, () -> mutateActiveSegment(s -> s.bold = !s.bold));
		gx = addToggleBtn(gx, y, Component.literal("I").withStyle(ChatFormatting.ITALIC), seg.italic, () -> mutateActiveSegment(s -> { s.italic = !s.italic; if (s.italic) s.noItalic = false; }));
		gx = addToggleBtn(gx, y, Component.literal("¬I"), seg.noItalic && !seg.italic, () -> mutateActiveSegment(s -> { s.noItalic = !s.noItalic; if (s.noItalic) s.italic = false; }));
		gx = addToggleBtn(gx, y, Component.literal("U").withStyle(ChatFormatting.UNDERLINE), seg.underlined, () -> mutateActiveSegment(s -> s.underlined = !s.underlined));
		gx = addToggleBtn(gx, y, Component.literal("S").withStyle(ChatFormatting.STRIKETHROUGH), seg.strikethrough, () -> mutateActiveSegment(s -> s.strikethrough = !s.strikethrough));
		gx = addToggleBtn(gx, y, Component.literal("Obf"), seg.obfuscated, () -> mutateActiveSegment(s -> s.obfuscated = !s.obfuscated));

		// Row 2 of Group 1: Font cycle + Shadow cycle
		int r2 = y + 21;
		int fontIdx = getFontIdx(seg.fontId);
		this.addRenderableWidget(
			new StyledButton(x, r2, 74, 16, Component.literal("Font: " + FONT_LABELS[fontIdx]), () -> {
				int next = (fontIdx + 1) % FONT_IDS.length;
				mutateActiveSegment(s -> s.fontId = FONT_IDS[next]);
			}).withTooltipText("Click to cycle font (Default, Uniform, Alt, Illager)")
		);
		String shLabel = switch (seg.shadowMode) {
			case "none" -> "Shadow: Off";
			case "custom" -> "Shadow: Custom";
			default -> "Shadow: Auto";
		};
		this.addRenderableWidget(
			new StyledButton(x + 78, r2, 76, 16, Component.literal(shLabel), () -> {
				String next = switch (seg.shadowMode) {
					case "default" -> "none";
					case "none" -> "custom";
					default -> "default";
				};
				mutateActiveSegment(s -> s.shadowMode = next);
			}).withTooltipText("Cycle shadow color: Auto / None / Custom ARGB")
		);

		divider1X = x + 160;

		// Group 2: Colors (Mode pills on row 1, Swatches / Pride / Gradient / Hex on row 2)
		int cx = divider1X + 8;
		int cxCursor = cx;
		cxCursor = addToggleBtn(cxCursor, y, Component.literal("Default"), "none".equals(seg.colorMode), () -> mutateActiveSegment(s -> s.colorMode = "none"));
		cxCursor = addToggleBtn(cxCursor, y, Component.literal("Solid").withColor(parseRgbOrDefault(seg.hexColor, 0x5BCEFA)), "solid".equals(seg.colorMode), () -> mutateActiveSegment(s -> s.colorMode = "solid"));
		cxCursor = addToggleBtn(cxCursor, y, MiniMessageParser.parse("<gradient:#FF5555:#5555FF>Grad</gradient>"), "gradient".equals(seg.colorMode), () -> mutateActiveSegment(s -> s.colorMode = "gradient"));
		cxCursor = addToggleBtn(cxCursor, y, MiniMessageParser.parse("<pride:trans>Pride</pride>"), "pride".equals(seg.colorMode), () -> mutateActiveSegment(s -> s.colorMode = "pride"));
		addToggleBtn(cxCursor, y, MiniMessageParser.parse("<rainbow>Rainbow</rainbow>"), "rainbow".equals(seg.colorMode), () -> mutateActiveSegment(s -> s.colorMode = "rainbow"));

		if ("none".equals(seg.colorMode) || "solid".equals(seg.colorMode)) {
			// Always show 16 clickable Vanilla color swatches right in Home ribbon (like Word's color bar!)
			swatchStartX = cx;
			swatchStartY = r2 + 1;
			int hexX = cx + 16 * 14 + 6;
			if (hexX + 60 <= x + width) {
				EditBox hexBox = new EditBox(this.font, hexX, r2, Math.min(72, x + width - hexX), 16, Component.literal("Hex"));
				hexBox.setValue(seg.hexColor);
				hexBox.setResponder(v -> {
					seg.hexColor = v.trim();
					seg.colorMode = "solid";
				});
				this.addRenderableWidget(hexBox);
			}
		} else if ("gradient".equals(seg.colorMode)) {
			EditBox s1 = new EditBox(this.font, cx, r2, 68, 16, Component.literal("Start"));
			s1.setValue(seg.gradStart);
			s1.setResponder(v -> seg.gradStart = v.trim());
			this.addRenderableWidget(s1);

			EditBox s2 = new EditBox(this.font, cx + 82, r2, 68, 16, Component.literal("End"));
			s2.setValue(seg.gradEnd);
			s2.setResponder(v -> seg.gradEnd = v.trim());
			this.addRenderableWidget(s2);
		} else if ("pride".equals(seg.colorMode)) {
			int px = cx;
			for (int i = 0; i < PRIDE_FLAG_IDS.length; i++) {
				String id = PRIDE_FLAG_IDS[i];
				Component lbl = MiniMessageParser.parse("<pride:" + id + ">" + PRIDE_FLAG_LABELS[i] + "</pride>");
				px = addToggleBtn(px, r2, lbl, id.equals(seg.prideFlag), () -> mutateActiveSegment(s -> { s.colorMode = "pride"; s.prideFlag = id; }));
			}
		}

		// Optional Custom Shadow Hex input on far right if custom shadow active
		if ("custom".equals(seg.shadowMode) && x + width - 78 > cxCursor + 8) {
			divider2X = x + width - 84;
			EditBox shBox = new EditBox(this.font, divider2X + 6, y + 10, 76, 16, Component.literal("Shadow"));
			shBox.setHint(Component.literal("#AARRGGBB"));
			shBox.setValue(seg.shadowHex);
			shBox.setResponder(v -> seg.shadowHex = v.trim());
			this.addRenderableWidget(shBox);
		}
	}

	private void buildInsertRibbon(int x, int y, int width) {
		int bx = x;
		this.addRenderableWidget(new StyledButton(bx, y + 8, 72, 22, Component.literal("+ Text"), () -> {
			segments.add(TextSegment.text("Text", "none"));
			selectedIdx = segments.size() - 1;
			activeRibbon = RibbonTab.HOME;
			this.init();
		}, COL_ACCENT_GREEN));
		bx += 78;

		Component spriteLabel = Component.empty()
			.append(Component.object(new AtlasSprite(Identifier.withDefaultNamespace("items"), Identifier.withDefaultNamespace("item/diamond"))))
			.append(Component.literal(" + Atlas Sprite…"));
		int spW = this.font.width(spriteLabel) + 14;
		this.addRenderableWidget(new StyledButton(bx, y + 8, spW, 22, spriteLabel, () -> {
			this.minecraft.gui.setScreen(new SpritePickerScreen(this, tag -> {
				segments.add(TextSegment.sprite(tag));
				selectedIdx = segments.size() - 1;
			}));
		}, COL_ACCENT_BLUE));
		bx += spW + 6;

		this.addRenderableWidget(new StyledButton(bx, y + 8, 76, 22, Component.literal("⌨ + Keybind"), () -> {
			segments.add(TextSegment.keybind("key.jump"));
			selectedIdx = segments.size() - 1;
			this.init();
		}));
		bx += 82;

		this.addRenderableWidget(
			new StyledButton(bx, y + 8, 112, 22, Component.literal("Import Clipboard"), this::importFromClipboard)
				.withTooltipText("Import MiniMessage or /tellraw from clipboard")
		);
	}

	private void buildInteractiveRibbon(TextSegment seg, int x, int y, int width) {
		// Row 1: Hover Tooltip
		int hx = x + 42;
		hx = addToggleBtn(hx, y, Component.literal("Off"), !seg.hoverEnabled, () -> mutateActiveSegment(s -> s.hoverEnabled = false));
		hx = addToggleBtn(hx, y, Component.literal("Show Text"), seg.hoverEnabled, () -> mutateActiveSegment(s -> s.hoverEnabled = true));
		if (seg.hoverEnabled && hx + 80 <= x + width) {
			EditBox hoverBox = new EditBox(this.font, hx + 4, y, Math.max(80, x + width - hx - 4), 16, Component.literal("Hover"));
			hoverBox.setMaxLength(512);
			hoverBox.setHint(Component.literal("Hover tooltip (MiniMessage supported)..."));
			hoverBox.setValue(seg.hoverText);
			hoverBox.setResponder(v -> seg.hoverText = v);
			this.addRenderableWidget(hoverBox);
		}

		// Row 2: Click Event
		int cy = y + 21;
		int cx = x + 42;
		String[][] actions = {
			{"Off", "none"},
			{"Run", "run_command"},
			{"Suggest", "suggest_command"},
			{"URL", "open_url"},
			{"Copy", "copy_to_clipboard"},
			{"Page", "change_page"}
		};
		for (String[] act : actions) {
			cx = addToggleBtn(cx, cy, Component.literal(act[0]), act[1].equals(seg.clickAction), () -> mutateActiveSegment(s -> s.clickAction = act[1]));
		}
		if (!"none".equals(seg.clickAction) && cx + 70 <= x + width) {
			int valW = Math.max(60, x + width - cx - 44);
			EditBox clickBox = new EditBox(this.font, cx + 4, cy, valW, 16, Component.literal("Click"));
			clickBox.setMaxLength(512);
			clickBox.setHint(Component.literal("open_url".equals(seg.clickAction) ? "https://..." : "/cmd..."));
			clickBox.setValue(seg.clickValue);
			clickBox.setResponder(v -> seg.clickValue = v);
			this.addRenderableWidget(clickBox);

			this.addRenderableWidget(new StyledButton(cx + 8 + valW, cy, 34, 16, Component.literal("Test"), () -> testClickEvent(seg)));
		}
	}

	private void buildExportRibbon(int x, int y, int width) {
		String scope = TARGET_SCOPES[targetScopeIdx];
		int bx = x;
		this.addRenderableWidget(
			new StyledButton(bx, y + 8, 66, 22, Component.literal("Scope: " + scope).withColor(0xFBBF24), () -> {
				targetScopeIdx = (targetScopeIdx + 1) % TARGET_SCOPES.length;
				this.init();
			}, 0xFFFBBF24)
		);
		bx += 72;
		this.addRenderableWidget(new StyledButton(bx, y + 8, 96, 22, Component.translatable("ici.button.copy_tellraw"), () -> copyExport("/tellraw " + scope + " ", true), COL_ACCENT_GREEN));
		bx += 102;
		this.addRenderableWidget(new StyledButton(bx, y + 8, 84, 22, Component.literal("Copy /title"), () -> copyExport("/title " + scope + " title ", true)));
		bx += 90;
		this.addRenderableWidget(new StyledButton(bx, y + 8, 76, 22, Component.literal("Copy JSON"), () -> copyExport("", true)));
		bx += 82;
		this.addRenderableWidget(new StyledButton(bx, y + 8, 82, 22, Component.translatable("ici.button.copy_snbt"), () -> copyExport("", false)));
		bx += 88;
		if (bx + 96 <= x + width) {
			this.addRenderableWidget(new StyledButton(bx, y + 8, 96, 22, Component.literal("Copy MiniMsg"), () -> {
				if (this.minecraft != null) {
					this.minecraft.keyboardHandler.setClipboard(buildCombinedMiniMessage());
					showToast("Copied MiniMessage to clipboard!");
				}
			}));
		}
	}

	private void buildCanvasEditorRow(TextSegment seg, int x, int y, int width) {
		if (seg.kind == SegmentKind.SPRITE) {
			this.addRenderableWidget(
				new StyledButton(x, y, 126, 18, Component.literal("Change Sprite…"), () -> {
					this.minecraft.gui.setScreen(new SpritePickerScreen(this, tag -> seg.spriteTag = tag));
				}, COL_ACCENT_BLUE)
			);
			return;
		}
		if (seg.kind == SegmentKind.KEYBIND) {
			EditBox keyBox = new EditBox(this.font, x, y, Math.min(180, width - 160), 18, Component.literal("Keybind"));
			keyBox.setValue(seg.keybind);
			keyBox.setResponder(v -> seg.keybind = v.trim());
			this.addRenderableWidget(keyBox);

			int kx = x + Math.min(180, width - 160) + 6;
			for (String preset : new String[]{"key.jump", "key.use", "key.attack", "key.inventory"}) {
				int bw = this.font.width(preset) + 10;
				if (kx + bw > x + width) break;
				this.addRenderableWidget(new StyledButton(kx, y + 1, bw, 16, Component.literal(preset), () -> {
					seg.keybind = preset;
					keyBox.setValue(preset);
				}).setHighlighted(preset.equals(seg.keybind)));
				kx += bw + 4;
			}
			return;
		}

		// Permanent Word-style Text Input inside the bottom of the document canvas
		int splitW = 42;
		int boxW = Math.max(100, width - splitW - 6);
		EditBox textBox = new EditBox(this.font, x, y, boxW, 18, Component.literal("Text"));
		textBox.setMaxLength(512);
		textBox.setHint(Component.literal("Type text — highlight any word & click Home styles/colors above!"));
		textBox.setValue(seg.text);
		textBox.setResponder(v -> seg.text = v);
		activeTextBox = textBox;
		this.addRenderableWidget(textBox);

		this.addRenderableWidget(
			new StyledButton(x + boxW + 6, y, splitW, 18, Component.literal("Split"), () -> splitSegment(selectedIdx))
				.withTooltipText("Split at highlighted selection (or middle)")
		);
	}

	private void importFromClipboard() {
		if (this.minecraft == null) return;
		String clip = this.minecraft.keyboardHandler.getClipboard();
		if (clip == null || clip.isBlank()) {
			showToast("Clipboard is empty.");
			return;
		}
		String trimmed = clip.trim();
		if (trimmed.startsWith("/tellraw ")) {
			String[] p = trimmed.split("\\s+", 3);
			if (p.length == 3) trimmed = p[2];
		} else if (trimmed.startsWith("/title ")) {
			String[] p = trimmed.split("\\s+", 4);
			if (p.length == 4) trimmed = p[3];
		}
		segments.clear();
		segments.add(TextSegment.text(trimmed, "none"));
		selectedIdx = 0;
		showToast("Imported from clipboard!");
		this.init();
	}

	private void splitSegment(int idx) {
		ensureInitialized();
		if (idx == selectedIdx && activeTextBox != null) {
			String hl = activeTextBox.getHighlighted();
			if (!hl.isEmpty() && !hl.equals(segments.get(idx).text)) {
				mutateActiveSegment(s -> {});
				showToast("Split at highlighted selection!");
				return;
			}
		}
		TextSegment seg = segments.get(idx);
		if (seg.kind != SegmentKind.TEXT || seg.text.length() < 2) {
			showToast("Text is too short to split.");
			return;
		}
		int mid = seg.text.length() / 2;
		int splitPos = seg.text.lastIndexOf(' ', mid);
		if (splitPos <= 0) splitPos = seg.text.indexOf(' ', mid);
		if (splitPos <= 0 || splitPos >= seg.text.length() - 1) splitPos = mid;
		else splitPos += 1;

		String left = seg.text.substring(0, splitPos);
		String right = seg.text.substring(splitPos);
		seg.text = left;
		TextSegment second = seg.copy();
		second.text = right;
		segments.add(idx + 1, second);
		selectedIdx = idx + 1;
		showToast("Split block into 2 editable parts!");
		this.init();
	}

	private void testClickEvent(TextSegment seg) {
		if ("none".equals(seg.clickAction) || seg.clickValue.isBlank()) {
			showToast("No click event configured.");
			return;
		}
		if ("copy_to_clipboard".equals(seg.clickAction) && this.minecraft != null) {
			this.minecraft.keyboardHandler.setClipboard(seg.clickValue);
			showToast("Click Test: Copied '" + seg.clickValue + "'!");
		} else {
			showToast("Click Test [" + seg.clickAction + "]: " + seg.clickValue);
		}
	}

	private void openContextMenu(int segIdx, int mx, int my) {
		ensureInitialized();
		selectedIdx = segIdx;
		TextSegment seg = segments.get(segIdx);
		List<ContextAction> actions = new ArrayList<>();

		if (seg.kind == SegmentKind.TEXT && seg.text.length() >= 2) {
			actions.add(new ContextAction("Split Text", COL_ACCENT_BLUE, () -> splitSegment(segIdx)));
		}
		if (seg.kind == SegmentKind.SPRITE) {
			actions.add(new ContextAction("Change Sprite…", COL_ACCENT_BLUE, () -> {
				this.minecraft.gui.setScreen(new SpritePickerScreen(this, tag -> seg.spriteTag = tag));
			}));
		}
		actions.add(new ContextAction("Duplicate", COL_TEXT_PRIMARY, () -> {
			segments.add(segIdx + 1, seg.copy());
			selectedIdx = segIdx + 1;
			this.init();
		}));
		if (segIdx > 0) {
			actions.add(new ContextAction("← Move Left", COL_TEXT_PRIMARY, () -> {
				TextSegment s = segments.remove(segIdx);
				segments.add(segIdx - 1, s);
				selectedIdx = segIdx - 1;
				this.init();
			}));
		}
		if (segIdx < segments.size() - 1) {
			actions.add(new ContextAction("→ Move Right", COL_TEXT_PRIMARY, () -> {
				TextSegment s = segments.remove(segIdx);
				segments.add(segIdx + 1, s);
				selectedIdx = segIdx + 1;
				this.init();
			}));
		}
		if (!"none".equals(seg.clickAction) && !seg.clickValue.isBlank()) {
			actions.add(new ContextAction("Test Click Event", COL_ACCENT_GREEN, () -> testClickEvent(seg)));
		}
		if (segments.size() > 1) {
			actions.add(new ContextAction("Delete", COL_ACCENT_RED, () -> {
				segments.remove(segIdx);
				selectedIdx = Math.max(0, Math.min(selectedIdx, segments.size() - 1));
				this.init();
			}));
		}

		ctxMenuActions = actions;
		ctxMenuW = 114;
		int menuH = actions.size() * 17 + 6;
		ctxMenuX = Math.min(mx, this.width - ctxMenuW - 6);
		ctxMenuY = Math.min(my, this.height - menuH - 6);
		contextMenuOpen = true;
	}

	private int addRibbonTab(int x, int y, String label, boolean active, Runnable action) {
		int w = Math.max(46, this.font.width(label) + 14);
		this.addRenderableWidget(new StyledButton(x, y, w, 17, Component.literal(label), action, active ? COL_ACCENT_BLUE : 0).setHighlighted(active));
		return x + w + 4;
	}

	private int addToggleBtn(int x, int y, Component label, boolean active, Runnable action) {
		int w = Math.max(20, this.font.width(label) + 9);
		if (x + w > panelX + panelW - 12) return x;
		this.addRenderableWidget(new StyledButton(x, y, w, 16, label, action).setHighlighted(active));
		return x + w + 3;
	}

	private static int getFontIdx(String fontId) {
		for (int i = 0; i < FONT_IDS.length; i++) {
			if (FONT_IDS[i].equals(fontId)) return i;
		}
		return 0;
	}

	private static int parseRgbOrDefault(String hex, int fallback) {
		if (hex == null) return fallback;
		String clean = hex.startsWith("#") ? hex.substring(1) : hex;
		if (clean.length() == 6) {
			try {
				return Integer.parseInt(clean, 16) & 0xFFFFFF;
			} catch (NumberFormatException ignored) {
			}
		}
		return fallback;
	}

	private void copyExport(String prefix, boolean asJson) {
		if (this.minecraft == null || this.minecraft.level == null) return;
		HolderLookup.Provider registries = this.minecraft.level.registryAccess();
		Component comp = buildCombinedComponent();
		String encoded = asJson
			? ComponentCodecHelper.encodeToCompactJson(DataComponents.CUSTOM_NAME, comp, registries)
			: ComponentCodecHelper.encodeToSnbt(DataComponents.CUSTOM_NAME, comp, registries);
		this.minecraft.keyboardHandler.setClipboard(prefix + encoded);
		showToast(prefix.isEmpty() ? "Copied to clipboard!" : "Copied " + prefix.trim() + " to clipboard!");
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		ensureInitialized();
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);

		// --- Word Ribbon Toolbar background ---
		drawPanel(graphics, panelX + 1, ribbonY, panelW - 2, ribbonH, COL_BG_RIBBON, COL_BORDER);
		if (divider1X > 0) {
			graphics.fill(divider1X, ribbonY + 6, divider1X + 1, ribbonY + ribbonH - 6, COL_DIVIDER);
		}
		if (divider2X > 0) {
			graphics.fill(divider2X, ribbonY + 6, divider2X + 1, ribbonY + ribbonH - 6, COL_DIVIDER);
		}

		TextSegment activeSeg = currentSegment();
		if (activeRibbon == RibbonTab.HOME && swatchStartX >= 0) {
			for (int i = 0; i < VANILLA_COLORS.length; i++) {
				int sx = swatchStartX + i * 14;
				int sy = swatchStartY;
				graphics.fill(sx, sy, sx + 12, sy + 12, 0xFF000000 | VANILLA_COLORS[i]);
				String hex = String.format("#%06X", VANILLA_COLORS[i]);
				int border = ("solid".equals(activeSeg.colorMode) && hex.equalsIgnoreCase(activeSeg.hexColor)) ? 0xFFFFFFFF : 0xFF334155;
				drawBorder(graphics, sx, sy, 12, 12, border);
			}
		} else if (activeRibbon == RibbonTab.HOME && "gradient".equals(activeSeg.colorMode) && divider1X > 0) {
			int gx = divider1X + 8;
			graphics.text(this.font, "→", gx + 72, ribbonY + 30, COL_TEXT_MUTED);
		} else if (activeRibbon == RibbonTab.INTERACTIVE) {
			graphics.text(this.font, "Hover:", panelX + 10, ribbonY + 10, COL_TEXT_MUTED);
			graphics.text(this.font, "Click:", panelX + 10, ribbonY + 31, COL_TEXT_MUTED);
		}

		// --- Center Document Canvas ("The Page") ---
		drawPanel(graphics, canvasX, canvasY, canvasW, canvasH, COL_BG_CANVAS, COL_BORDER);
		graphics.text(this.font, "Document", canvasX + 10, canvasY + 7, COL_ACCENT_BLUE);
		String hint = "Click block: Select · Right-Click: Menu · Highlight word below + Home tab to style";
		int hintW = this.font.width(hint);
		if (canvasW > hintW + 90) {
			graphics.text(this.font, hint, canvasX + canvasW - hintW - 10, canvasY + 7, COL_TEXT_MUTED);
		}
		graphics.fill(canvasX + 1, canvasY + 19, canvasX + canvasW - 1, canvasY + 20, 0xFF1E293B);

		// Render interactive document segments cleanly inside the page
		previewHitboxes.clear();
		hoveredSegmentIdx = -1;
		int cx = canvasX + 14;
		int cy = canvasY + 32;
		int maxLineX = canvasX + canvasW - 14;

		for (int i = 0; i < segments.size(); i++) {
			TextSegment seg = segments.get(i);
			Component rendered = seg.renderComponent();
			int w = Math.max(12, this.font.width(rendered));
			if (cx + w > maxLineX && cx > canvasX + 14) {
				cx = canvasX + 14;
				cy += 18;
			}
			int x1 = cx - 2;
			int y1 = cy - 3;
			int x2 = cx + w + 2;
			int y2 = cy + 12;

			SegmentHitbox hb = new SegmentHitbox(i, x1, y1, x2, y2);
			previewHitboxes.add(hb);
			boolean hovered = !contextMenuOpen && hb.contains(mouseX, mouseY);
			if (hovered) {
				hoveredSegmentIdx = i;
			}

			if (i == selectedIdx) {
				graphics.fill(x1, y1, x2, y2, 0x333B82F6);
				drawBorder(graphics, x1, y1, x2 - x1, y2 - y1, 0x9938BDF8);
				graphics.fill(x1, y2 - 1, x2, y2 + 1, COL_ACCENT_BLUE);
			} else if (hovered) {
				graphics.fill(x1, y1, x2, y2, 0x22FFFFFF);
				drawBorder(graphics, x1, y1, x2 - x1, y2 - y1, 0x7794A3B8);
			}

			graphics.text(this.font, rendered, cx, cy, COL_TEXT_PRIMARY);
			cx += w + 4;
		}

		// Separator above permanent text input bar inside canvas
		graphics.fill(canvasX + 1, canvasY + canvasH - 32, canvasX + canvasW - 1, canvasY + canvasH - 31, 0xFF1E293B);

		// --- Bottom Word-style Status Bar ---
		graphics.fill(panelX + 1, statusY, panelX + panelW - 1, panelY + panelH - 1, COL_BG_STATUS);
		graphics.fill(panelX + 1, statusY, panelX + panelW - 1, statusY + 1, COL_BORDER);
		String mmPreview = buildCombinedMiniMessage();
		int maxMmW = Math.max(60, panelW - 170);
		String trimmedMm = this.font.width(mmPreview) <= maxMmW
			? mmPreview
			: this.font.plainSubstrByWidth(mmPreview, Math.max(0, maxMmW - 16)) + "...";
		graphics.text(this.font, trimmedMm, panelX + 10, statusY + 9, COL_TEXT_MUTED);

		super.extractRenderState(graphics, mouseX, mouseY, partialTick);

		// Live Hover Tooltip
		if (!contextMenuOpen && hoveredSegmentIdx >= 0 && hoveredSegmentIdx < segments.size()) {
			TextSegment seg = segments.get(hoveredSegmentIdx);
			if (seg.hoverEnabled && !seg.hoverText.isBlank()) {
				Component tip = MiniMessageParser.parse(seg.hoverText);
				int tw = Math.min(260, this.font.width(tip) + 14);
				int tx = Math.min(this.width - tw - 8, mouseX + 10);
				int ty = Math.max(8, mouseY - 24);
				drawPanel(graphics, tx, ty, tw, 18, 0xF0100818, 0xFF7C3AED);
				graphics.text(this.font, tip, tx + 7, ty + 5, COL_TEXT_PRIMARY);
			}
		}

		// Floating Right-Click Context Menu
		if (contextMenuOpen && !ctxMenuActions.isEmpty()) {
			int menuH = ctxMenuActions.size() * 17 + 6;
			drawPanel(graphics, ctxMenuX, ctxMenuY, ctxMenuW, menuH, 0xF50F172A, COL_ACCENT_BLUE);
			for (int i = 0; i < ctxMenuActions.size(); i++) {
				int ry = ctxMenuY + 3 + i * 17;
				boolean rowHover = mouseX >= ctxMenuX + 2 && mouseX <= ctxMenuX + ctxMenuW - 2 && mouseY >= ry && mouseY < ry + 17;
				if (rowHover) {
					graphics.fill(ctxMenuX + 2, ry, ctxMenuX + ctxMenuW - 2, ry + 17, 0x553B82F6);
				}
				ContextAction act = ctxMenuActions.get(i);
				graphics.text(this.font, act.label(), ctxMenuX + 8, ry + 4, act.color());
			}
		}

		if (toastMessage != null && System.currentTimeMillis() < toastUntilMs) {
			int tw = Math.min(panelW - 40, this.font.width(toastMessage) + 20);
			int tx = panelX + (panelW - tw) / 2;
			int ty = statusY - 24;
			drawPanel(graphics, tx, ty, tw, 18, 0xEE14532D, COL_ACCENT_GREEN);
			graphics.centeredText(this.font, toastMessage, tx + tw / 2, ty + 5, COL_TEXT_PRIMARY);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		ensureInitialized();
		double mx = event.x();
		double my = event.y();

		if (contextMenuOpen) {
			int menuH = ctxMenuActions.size() * 17 + 6;
			if (event.button() == 0 && mx >= ctxMenuX && mx <= ctxMenuX + ctxMenuW && my >= ctxMenuY && my <= ctxMenuY + menuH) {
				int idx = (int) ((my - (ctxMenuY + 3)) / 17.0);
				contextMenuOpen = false;
				if (idx >= 0 && idx < ctxMenuActions.size()) {
					ctxMenuActions.get(idx).action().run();
				}
				return true;
			}
			contextMenuOpen = false;
			if (event.button() == 0) return true;
		}

		// Click / Right-Click directly in the Document Canvas
		for (SegmentHitbox hb : previewHitboxes) {
			if (hb.contains(mx, my)) {
				if (event.button() == 1) {
					openContextMenu(hb.idx(), (int) mx, (int) my);
					return true;
				}
				if (event.button() == 0) {
					selectedIdx = hb.idx();
					if (doubleClick && segments.get(hb.idx()).kind == SegmentKind.SPRITE) {
						TextSegment seg = segments.get(hb.idx());
						this.minecraft.gui.setScreen(new SpritePickerScreen(this, tag -> seg.spriteTag = tag));
					} else {
						this.init();
					}
					return true;
				}
			}
		}

		// Click on Vanilla color swatches in Home ribbon
		if (event.button() == 0 && activeRibbon == RibbonTab.HOME && swatchStartX >= 0
			&& my >= swatchStartY && my <= swatchStartY + 13) {
			for (int i = 0; i < VANILLA_COLORS.length; i++) {
				int sx = swatchStartX + i * 14;
				if (mx >= sx && mx <= sx + 12) {
					String hex = String.format("#%06X", VANILLA_COLORS[i]);
					mutateActiveSegment(s -> { s.colorMode = "solid"; s.hexColor = hex; });
					return true;
				}
			}
		}

		return super.mouseClicked(event, doubleClick);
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
