package com.cneditclient.ui;

import com.cneditclient.ModConfig;
import com.cneditclient.mixin.ChatScreenAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

/**
 * Small, unobtrusive ✎ button at the right end of the open chat (just above the input line) that opens
 * Text Studio with the current chat input. "Insert into Chat" writes the result back into the input line.
 * Right-click hides it; it can be turned back on in the mod settings ({@link ModConfig#chatTextStudioButton}).
 */
public class ChatStudioButton extends AbstractWidget {
	private static final Component LABEL = Component.literal("✎ Text Studio");
	private static final int HEIGHT = 13;
	private final ChatScreen chat;

	private static int width(net.minecraft.client.gui.Font font) {
		return font.width(LABEL) + 10;
	}

	private ChatStudioButton(ChatScreen chat, int x, int y, int w) {
		super(x, y, w, HEIGHT, LABEL);
		this.chat = chat;
		this.setTooltip(Tooltip.create(Component.literal("Text Studio\nFormat the chat line (colors, & codes, /tellraw …)")
			.append(Component.literal("\nRight-click to hide this button").withColor(0x94A3B8))));
	}

	/** Registers the screen hook once from the client entrypoint. */
	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (screen instanceof ChatScreen chat && ModConfig.get().enabled && ModConfig.get().chatTextStudioButton) {
				// Right end, directly above the input line: the left side is used by chat messages and command suggestions
				int bw = width(Screens.getFont(chat));
				Screens.getWidgets(chat).add(new ChatStudioButton(chat, w - bw - 2, h - 14 - HEIGHT - 2, bw));
			}
		});
	}

	@Override
	protected boolean isValidClickButton(MouseButtonInfo info) {
		return info.button() == InputConstants.MOUSE_BUTTON_LEFT || info.button() == InputConstants.MOUSE_BUTTON_RIGHT;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		Minecraft mc = Minecraft.getInstance();
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			ModConfig.get().chatTextStudioButton = false;
			ModConfig.save();
			this.visible = false;
			this.active = false;
			if (mc.player != null) mc.player.sendSystemMessage(Component.literal("[CNEditClient] Text Studio chat button hidden. Turn it back on in the mod settings.")
				.withColor(0x94A3B8));
			return;
		}
		EditBox input = ((ChatScreenAccessor) chat).cnedit$getInput();
		String current = input != null ? input.getValue() : "";
		mc.gui.setScreen(TextStudioScreen.forChat(new ChatScreen(current, false), current, text -> {
			// Reopen the chat with the result; the chat field holds at most 256 characters
			mc.gui.setScreen(new ChatScreen(text.length() > 256 ? text.substring(0, 256) : text, false));
		}));
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		boolean hover = this.isHoveredOrFocused();
		int x = getX();
		int y = getY();
		int w = getWidth();
		int border = hover ? 0xFFC084FC : 0xCCA855F7;
		graphics.fill(x, y, x + w, y + HEIGHT, hover ? 0xEE3B1D5C : 0xCC1E1B2E);
		graphics.fill(x, y, x + w, y + 1, border);
		graphics.fill(x, y + HEIGHT - 1, x + w, y + HEIGHT, border);
		graphics.fill(x, y, x + 1, y + HEIGHT, border);
		graphics.fill(x + w - 1, y, x + w, y + HEIGHT, border);
		graphics.centeredText(Minecraft.getInstance().font, LABEL, x + w / 2, y + 3, hover ? 0xFFFFFFFF : 0xFFE9D5FF);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
