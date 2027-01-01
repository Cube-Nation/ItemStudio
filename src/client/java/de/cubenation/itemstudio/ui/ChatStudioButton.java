package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.ModConfig;
import de.cubenation.itemstudio.mixin.ChatScreenAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

/**
 * Small, unobtrusive ✎ button at the right end of the open chat (just above the input line) that opens
 * Text Studio with the current chat input. "Insert into Chat" writes the result back into the input line.
 * Right of it is a smiley of the same look for emojis, symbols and emoticons ({@link SymbolPickerScreen}).
 * Starts prominent so people notice it. Right-click opens a small menu to pick the look or hide the button.
 * The look (prominent / grey frame / icon only / off) can also be chosen in the mod settings
 * ({@link ModConfig#chatTextStudioButton}, {@link ModConfig#chatTextStudioButtonStyle}).
 */
public class ChatStudioButton extends AbstractWidget {
	private static final Component LABEL = Component.literal("✎ Text Studio");
	private static final Component LABEL_SUBTLE = Component.literal("✎");
	private static final int HEIGHT = 13;
	private static final int SMILEY = 0xFFFACC15;
	private static final String[] STYLE_NAMES = {"Prominent", "Grey frame", "Icon only"};
	private static final int ITEM_H = 12;
	private static final Component LABEL_SYMBOLS = Component.literal("☺");
	private final ChatScreen chat;
	/** Whether this is the button for symbols and not the one for Text Studio. */
	private final boolean symbols;
	/** Right-click options menu (drawn above the button; clicks are taken before the chat sees them). */
	private boolean menuOpen = false;

	private static int style() {
		return Math.max(0, Math.min(2, ModConfig.get().chatTextStudioButtonStyle));
	}

	private static boolean subtle() {
		return style() == 2;
	}

	private static int width(net.minecraft.client.gui.Font font, boolean symbols) {
		return symbols ? HEIGHT + 2 : subtle() ? font.width(LABEL_SUBTLE) + 8 : font.width(LABEL) + 10;
	}

	private ChatStudioButton(ChatScreen chat, int x, int y, int w, boolean symbols) {
		super(x, y, w, HEIGHT, symbols ? LABEL_SYMBOLS : subtle() ? LABEL_SUBTLE : LABEL);
		this.symbols = symbols;
		this.chat = chat;
	}

	/**
	 * Moves the button left of buttons that other mods put at the right end of the chat (e.g. No Chat Reports). Checked
	 * on every frame, because they may be added or shown later.
	 */
	private void avoidOthers() {
		int right = chat.width - 2;
		// each step moves past one more widget, so this ends; back to the corner if there is no room at all
		for (boolean moved = true; moved; ) {
			moved = false;
			for (AbstractWidget o : Screens.getWidgets(chat)) {
				// the smiley is the one in the corner; the other moves beside it
				if (o == this || symbols && o instanceof ChatStudioButton || !o.visible || o instanceof EditBox || o.getWidth() > chat.width / 2) continue;
				if (o.getY() >= getY() + HEIGHT || o.getY() + o.getHeight() <= getY()) continue;
				if (o.getX() < right && o.getX() + o.getWidth() > right - getWidth()) {
					right = o.getX() - 2;
					moved = true;
				}
			}
		}
		setX(right - getWidth() < 2 ? chat.width - 2 - getWidth() : right - getWidth());
	}

	// ---------------------------------------------------------------- options menu

	private static final String HIDE_LABEL = "Hide button";
	private static final String HIDE_NOTE = "Re-enable in mod settings";

	private int menuW() {
		net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
		int w = font.width(HIDE_NOTE) + 12;
		for (String n : STYLE_NAMES) w = Math.max(w, font.width(n) + 24);
		return Math.max(w, font.width(HIDE_LABEL) + 24);
	}

	/** Menu box (x, y, w, h): right-aligned to the button, opening upwards. */
	private int[] menuBox() {
		int w = menuW();
		int h = 4 + STYLE_NAMES.length * ITEM_H + 5 + ITEM_H + 11 + 3;
		int x = Math.max(2, getX() + getWidth() - w);
		int y = Math.max(2, getY() - h - 2);
		return new int[]{x, y, w, h};
	}

	/** Index of the menu entry under the mouse: 0..2 = styles, 3 = hide, -1 = none. */
	private int menuItemAt(double mx, double my) {
		int[] b = menuBox();
		if (mx < b[0] || mx >= b[0] + b[2]) return -1;
		int y = b[1] + 4;
		for (int i = 0; i < STYLE_NAMES.length; i++) {
			if (my >= y && my < y + ITEM_H) return i;
			y += ITEM_H;
		}
		y += 5;
		if (my >= y && my < y + ITEM_H) return 3;
		return -1;
	}

	private boolean insideMenu(double mx, double my) {
		int[] b = menuBox();
		return mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
	}

	private void setMenuOpen(boolean open) {
		this.menuOpen = open;
	}

	private void pick(int item) {
		Minecraft mc = Minecraft.getInstance();
		setMenuOpen(false);
		if (item == 3) {
			if (symbols) ModConfig.get().chatSymbolButton = false;
			else ModConfig.get().chatTextStudioButton = false;
			ModConfig.save();
			this.visible = false;
			this.active = false;
			if (mc.player != null) mc.player.sendSystemMessage(Component.literal("[Item Studio] " + (symbols ? "Symbol" : "Text Studio") + " chat button hidden. Turn it back on in the mod settings.")
				.withColor(0x94A3B8));
			return;
		}
		if (item >= 0 && item < STYLE_NAMES.length && item != style()) {
			ModConfig.get().chatTextStudioButtonStyle = item;
			ModConfig.save();
			// Rebuild the chat widgets: the button changes its width (the typed text stays)
			chat.resize(chat.width, chat.height);
		}
	}

	/** Clicks while the menu is open: pick an entry or close; never passed on to the chat. */
	private boolean allowClick(MouseButtonEvent event) {
		if (!this.visible) return true;
		if (!menuOpen) {
			// Open the menu here instead of in onClick: the screen would otherwise move the focus from the
			// chat input to this button, and typing would go nowhere
			if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && isMouseOver(event.x(), event.y())) {
				setMenuOpen(true);
				return false;
			}
			return true;
		}
		int item = menuItemAt(event.x(), event.y());
		if (item >= 0 && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			pick(item);
		} else if (!insideMenu(event.x(), event.y())) {
			setMenuOpen(false);
		}
		return false;
	}

	private void renderMenu(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
		int[] b = menuBox();
		int x = b[0], y = b[1], w = b[2], h = b[3];
		graphics.fill(x, y, x + w, y + h, 0xFFA855F7);
		graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xF20F172A);
		int hover = menuItemAt(mouseX, mouseY);
		int iy = y + 4;
		for (int i = 0; i < STYLE_NAMES.length; i++) {
			if (hover == i) graphics.fill(x + 2, iy, x + w - 2, iy + ITEM_H, 0xFF3B1D5C);
			boolean current = i == style();
			if (current) graphics.text(font, "✔", x + 5, iy + 2, 0xFF4ADE80);
			graphics.text(font, STYLE_NAMES[i], x + 16, iy + 2, current ? 0xFFFFFFFF : 0xFFCBD5E1);
			iy += ITEM_H;
		}
		graphics.fill(x + 4, iy + 2, x + w - 4, iy + 3, 0x55FFFFFF);
		iy += 5;
		if (hover == 3) graphics.fill(x + 2, iy, x + w - 2, iy + ITEM_H, 0xFF4C1D1D);
		graphics.text(font, HIDE_LABEL, x + 16, iy + 2, 0xFFF87171);
		iy += ITEM_H;
		graphics.text(font, HIDE_NOTE, x + 6, iy + 2, 0xFF64748B);
	}

	/** Registers the screen hook once from the client entrypoint. */
	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof ChatScreen chat) || !ModConfig.get().enabled) return;
			if (ModConfig.get().chatSymbolButton) add(chat, w, h, true);
			if (ModConfig.get().chatTextStudioButton) add(chat, w, h, false);
		});
	}

	private static void add(ChatScreen chat, int w, int h, boolean symbols) {
		// Right end, directly above the input line: the left side is used by chat messages and command suggestions
		int bw = width(Screens.getFont(chat), symbols);
		ChatStudioButton button = new ChatStudioButton(chat, w - bw - 2, h - 14 - HEIGHT - 2, bw, symbols);
		Screens.getWidgets(chat).add(button);
		button.avoidOthers();
		// Screen events are per init: take menu clicks and Esc before the chat handles them
		net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseClick(chat).register((s, event) -> button.allowClick(event));
		net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents.allowKeyPress(chat).register((s, event) -> {
			if (button.menuOpen && event.key() == InputConstants.KEY_ESCAPE) {
				button.setMenuOpen(false);
				return false;
			}
			return true;
		});
	}

	/**
	 * Mouse-only: ChatScreen passes arrow keys to focus navigation before the chat history, so a focusable button
	 * would steal the focus (and show its tooltip) when pressing ↑ for the last message.
	 */
	@Override
	public net.minecraft.client.gui.ComponentPath nextFocusPath(net.minecraft.client.gui.navigation.FocusNavigationEvent event) {
		return null;
	}

	@Override
	protected boolean isValidClickButton(MouseButtonInfo info) {
		return info.button() == InputConstants.MOUSE_BUTTON_LEFT || info.button() == InputConstants.MOUSE_BUTTON_RIGHT;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		Minecraft mc = Minecraft.getInstance();
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			setMenuOpen(!menuOpen);
			return;
		}
		if (symbols) {
			SymbolPickerScreen.openForChat(chat);
			return;
		}
		EditBox input = ((ChatScreenAccessor) chat).itemstudio$getInput();
		String current = input != null ? input.getValue() : "";
		mc.gui.setScreen(TextStudioScreen.forChat(new ChatScreen(current, false), current, text -> {
			// Reopen the chat with the result; the chat field holds at most 256 characters
			mc.gui.setScreen(new ChatScreen(text.length() > 256 ? text.substring(0, 256) : text, false));
		}));
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		avoidOthers();
		renderButton(graphics, mouseX, mouseY);
		if (menuOpen) {
			renderMenu(graphics, mouseX, mouseY);
		} else if (this.isHovered()) {
			HelpText.show(graphics, Minecraft.getInstance().font, java.util.List.of(),
				symbols ? "## Symbols\nClick: Insert emojis, symbols and emoticons\nRight-click: Options" : "## Text Studio\nClick: Format the chat line (colors, & codes, /tellraw …)\nRight-click: Options", mouseX, mouseY);
		}
	}

	private void renderButton(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		boolean hover = StyledButton.lit(this) || menuOpen;
		int x = getX();
		int y = getY();
		int w = getWidth();
		Component label = symbols ? LABEL_SYMBOLS : subtle() ? LABEL_SUBTLE : LABEL;
		if (subtle()) {
			// Quiet variant: faint frame, grey pencil; lights up on hover
			int frame = hover ? 0xFFA855F7 : 0x55FFFFFF;
			graphics.fill(x, y, x + w, y + HEIGHT, hover ? 0xCC1E1B2E : 0x66000000);
			graphics.fill(x, y, x + w, y + 1, frame);
			graphics.fill(x, y + HEIGHT - 1, x + w, y + HEIGHT, frame);
			graphics.fill(x, y, x + 1, y + HEIGHT, frame);
			graphics.fill(x + w - 1, y, x + w, y + HEIGHT, frame);
			graphics.centeredText(Minecraft.getInstance().font, label, x + w / 2, y + 3, hover ? symbols ? SMILEY : 0xFFFFFFFF : 0xFF9CA3AF);
			return;
		}
		boolean grey = style() == 1;
		int border = grey ? (hover ? 0xFFA855F7 : 0xAA9CA3AF) : (hover ? 0xFFC084FC : 0xCCA855F7);
		graphics.fill(x, y, x + w, y + HEIGHT, grey ? (hover ? 0xCC1E1B2E : 0x99000000) : (hover ? 0xEE3B1D5C : 0xCC1E1B2E));
		graphics.fill(x, y, x + w, y + 1, border);
		graphics.fill(x, y + HEIGHT - 1, x + w, y + HEIGHT, border);
		graphics.fill(x, y, x + 1, y + HEIGHT, border);
		graphics.fill(x + w - 1, y, x + w, y + HEIGHT, border);
		graphics.centeredText(Minecraft.getInstance().font, label, x + w / 2, y + 3, symbols && (hover || !grey) ? hover ? 0xFFFEF08A : SMILEY : hover ? 0xFFFFFFFF : grey ? 0xFFD1D5DB : 0xFFE9D5FF);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
