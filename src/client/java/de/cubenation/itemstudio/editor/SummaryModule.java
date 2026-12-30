package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ui.StyledButton;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Read-only summary + "open studio" button, for components that are edited in a studio. */
abstract class SummaryModule implements ComponentEditorModule {
	private List<Component> lines = List.of();

	protected abstract List<Component> summarize(EditorContext ctx);

	protected abstract String studioLabel();

	protected abstract String studioTooltip();

	protected abstract void openStudio(EditorContext ctx);

	@Override
	public void build(EditorContext ctx, int x, int y, int width, int height) {
		lines = summarize(ctx);
		ctx.addWidget().accept(new StyledButton(x, y, width, 20, Component.literal("✦ " + studioLabel()), () -> openStudio(ctx), 0xFF38BDF8)
			.withTooltipText(studioTooltip()));
	}

	@Override
	public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
		int py = y + 28;
		String title = "Read-only overview — edit in the studio:";
		graphics.text(ctx.font(), ctx.font().width(title) <= width ? title : "Overview, edit in the studio:", x, py, 0xFF64748B);
		py += 14;
		for (Component line : lines) {
			if (py + 10 > y + height) {
				graphics.text(ctx.font(), "…", x + 4, py, 0xFF94A3B8);
				break;
			}
			graphics.text(ctx.font(), ctx.font().plainSubstrByWidth(line.getString(), width - 8).equals(line.getString()) ? line
				: Component.literal(ctx.font().plainSubstrByWidth(line.getString(), width - 16) + "…"), x + 4, py, 0xFFE2E8F0);
			py += 12;
		}
	}

	static Screen currentScreen() {
		return Minecraft.getInstance().gui.screen();
	}

	/** Line of the summary: "key: value". */
	static Component kv(String key, String value) {
		return Component.literal(key + ": ").withStyle(ChatFormatting.GRAY).append(Component.literal(value).withStyle(ChatFormatting.WHITE));
	}
}
