package com.cneditclient.ui;

import com.cneditclient.ComponentCodecHelper;
import com.cneditclient.MiniMessageParser;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.resources.Identifier;

/**
 * Clean standalone Rich-Text / MiniMessage Studio for /tellraw, /title, JSON, and SNBT export.
 */
public class TextStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xE60F172A;
	private static final int COL_BG_PANEL = 0xCC1E293B;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT_PRIMARY = 0xFFF8FAFC;
	private static final int COL_TEXT_MUTED = 0xFF94A3B8;
	private static final int COL_ACCENT_GREEN = 0xFF4ADE80;

	private final Screen parent;
	private String rawInput = "<!i><pride:trans>Hello from CNEditClient!</pride> <sprite:item/diamond>";
	private Component preview = Component.empty();
	private MultiLineEditBox inputBox;

	private int panelX, panelY, panelW, panelH;
	private int previewY;
	private String toastMessage = null;
	private long toastUntilMs = 0;

	public TextStudioScreen(Screen parent) {
		super(Component.literal("Text & /tellraw Studio"));
		this.parent = parent;
		this.preview = MiniMessageParser.parse(rawInput);
	}

	@Override
	protected void init() {
		this.clearWidgets();

		int marginX = Math.max(16, Math.min(40, this.width / 12));
		int marginY = Math.max(14, Math.min(28, this.height / 14));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int innerX = panelX + 12;
		int innerW = panelW - 24;
		int y = panelY + 42;

		inputBox = MultiLineEditBox.builder()
			.setX(innerX)
			.setY(y)
			.setPlaceholder(Component.literal("<!i><pride:trans>Your text...</pride>"))
			.build(this.font, innerW, 64, Component.literal("MiniMessage"));
		inputBox.setValue(rawInput);
		inputBox.setValueListener(text -> {
			rawInput = text;
			preview = MiniMessageParser.parse(text);
		});
		this.addRenderableWidget(inputBox);

		// Row 1: Formatting & Colors (grouped cleanly)
		int r1 = y + 72;
		int bx = innerX;
		bx = addStyleBtn(bx, r1, Component.literal("B").withStyle(ChatFormatting.BOLD), "<b>", "</b>", "Bold");
		bx = addStyleBtn(bx, r1, Component.literal("I").withStyle(ChatFormatting.ITALIC), "<i>", "</i>", "Italic");
		bx = addStyleBtn(bx, r1, Component.literal("¬I"), "<!i>", "", "Disable Italic (for Item Names)");
		bx = addStyleBtn(bx, r1, Component.literal("U").withStyle(ChatFormatting.UNDERLINE), "<u>", "</u>", "Underlined");
		bx = addStyleBtn(bx, r1, Component.literal("S").withStyle(ChatFormatting.STRIKETHROUGH), "<st>", "</st>", "Strikethrough");
		bx += 8; // visual group gap
		bx = addStyleBtn(bx, r1, Component.literal("#Hex").withColor(0x5BCEFA), "<#5BCEFA>", "", "Hex Color");
		bx = addStyleBtn(bx, r1, MiniMessageParser.parse("<gradient:#FF5555:#5555FF>Grad</gradient>"), "<gradient:#FF5555:#5555FF>", "</gradient>", "2-Color Gradient");
		bx = addStyleBtn(bx, r1, MiniMessageParser.parse("<pride:trans>Trans</pride>"), "<pride:trans>", "</pride>", "Pride: Trans Gradient");
		addStyleBtn(bx, r1, MiniMessageParser.parse("<rainbow>Rainbow</rainbow>"), "<rainbow>", "</rainbow>", "Rainbow Gradient");

		// Row 2: Modern Styling, Visual Sprite Picker & Interactivity
		int r2 = r1 + 22;
		bx = innerX;
		bx = addStyleBtn(bx, r2, Component.literal("Shadow"), "<shadow:#FF000000>", "", "Shadow Color (ARGB)");
		bx = addStyleBtn(bx, r2, Component.literal("Font"), "<font:minecraft:uniform>", "", "Custom Font");
		bx += 8;

		// Visual Sprite Picker button with real diamond sprite icon!
		Component spriteLabel = Component.empty()
			.append(Component.object(new AtlasSprite(Identifier.withDefaultNamespace("items"), Identifier.withDefaultNamespace("item/diamond"))))
			.append(Component.literal(" Sprites…"));
		int spriteW = this.font.width(spriteLabel) + 12;
		this.addRenderableWidget(
			new StyledButton(bx, r2, spriteW, 18, spriteLabel, () -> {
				this.minecraft.gui.setScreen(new SpritePickerScreen(this, tag -> {
					rawInput = rawInput + (rawInput.isEmpty() || rawInput.endsWith(" ") ? "" : " ") + tag;
					preview = MiniMessageParser.parse(rawInput);
				}));
			}, 0xFF38BDF8).withTooltipText("Open visual Atlas Sprite Picker (Items, Blocks, GUI)")
		);
		bx += spriteW + 4;

		bx = addStyleBtn(bx, r2, Component.literal("Key"), "<key:key.jump>", "", "Keybind");
		bx += 8;
		bx = addStyleBtn(bx, r2, Component.literal("Hover"), "<hover:show_text:'Tooltip'>", "</hover>", "Hover Tooltip");
		addStyleBtn(bx, r2, Component.literal("Click"), "<click:run_command:'/say hi'>", "</click>", "Click Command");

		previewY = r2 + 28;

		// Footer buttons
		int fy = panelY + panelH - 28;
		int fx = innerX;
		this.addRenderableWidget(new StyledButton(fx, fy, 102, 20, Component.translatable("ici.button.copy_tellraw"), () -> copyExport("/tellraw @a ", true), COL_ACCENT_GREEN));
		fx += 108;
		this.addRenderableWidget(new StyledButton(fx, fy, 84, 20, Component.literal("Copy /title"), () -> copyExport("/title @a title ", true)));
		fx += 90;
		this.addRenderableWidget(new StyledButton(fx, fy, 78, 20, Component.literal("Copy JSON"), () -> copyExport("", true)));
		fx += 84;
		this.addRenderableWidget(new StyledButton(fx, fy, 84, 20, Component.translatable("ici.button.copy_snbt"), () -> copyExport("", false)));

		this.addRenderableWidget(new StyledButton(panelX + panelW - 82, fy, 70, 20, Component.translatable("ici.button.close"), this::onClose));
	}

	private int addStyleBtn(int x, int y, Component label, String openTag, String closeTag, String tooltip) {
		int w = Math.max(22, this.font.width(label) + 10);
		if (x + w > panelX + panelW - 12) {
			return x;
		}
		this.addRenderableWidget(
			new StyledButton(x, y, w, 18, label, () -> inputBox.setValue(openTag + inputBox.getValue() + closeTag))
				.withTooltipText(tooltip + " (" + openTag + closeTag + ")")
		);
		return x + w + 4;
	}

	private void copyExport(String prefix, boolean asJson) {
		if (this.minecraft == null || this.minecraft.level == null) {
			return;
		}
		HolderLookup.Provider registries = this.minecraft.level.registryAccess();
		String encoded = asJson
			? ComponentCodecHelper.encodeToCompactJson(DataComponents.CUSTOM_NAME, preview, registries)
			: ComponentCodecHelper.encodeToSnbt(DataComponents.CUSTOM_NAME, preview, registries);
		this.minecraft.keyboardHandler.setClipboard(prefix + encoded);
		toastMessage = prefix.isEmpty() ? "Copied to clipboard!" : "Copied " + prefix.trim() + " to clipboard!";
		toastUntilMs = System.currentTimeMillis() + 3500L;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);

		graphics.text(this.font, "Text & /tellraw Studio (MiniMessage → Vanilla)", panelX + 12, panelY + 12, COL_TEXT_PRIMARY);
		graphics.text(this.font, "Hex, Gradients, <pride:trans>, <shadow:...>, <font:...>, <sprite:...>, <key:...>, <hover:...>, <click:...>", panelX + 12, panelY + 25, COL_TEXT_MUTED);
		graphics.fill(panelX + 1, panelY + 37, panelX + panelW - 1, panelY + 38, COL_BORDER);

		int innerX = panelX + 12;
		int innerW = panelW - 24;
		graphics.text(this.font, Component.translatable("ici.module.text.preview"), innerX, previewY, COL_TEXT_MUTED);
		drawPanel(graphics, innerX, previewY + 12, innerW, 34, COL_BG_PANEL, COL_BORDER);
		graphics.text(this.font, preview, innerX + 10, previewY + 25, COL_TEXT_PRIMARY);

		super.extractRenderState(graphics, mouseX, mouseY, partialTick);

		if (toastMessage != null && System.currentTimeMillis() < toastUntilMs) {
			int tw = Math.min(panelW - 40, this.font.width(toastMessage) + 20);
			int tx = panelX + (panelW - tw) / 2;
			int ty = panelY + panelH - 54;
			drawPanel(graphics, tx, ty, tw, 18, 0xEE14532D, COL_ACCENT_GREEN);
			graphics.centeredText(this.font, toastMessage, tx + tw / 2, ty + 5, COL_TEXT_PRIMARY);
		}
	}

	private static void drawPanel(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int bgColor, int borderColor) {
		graphics.fill(x, y, x + w, y + h, bgColor);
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
