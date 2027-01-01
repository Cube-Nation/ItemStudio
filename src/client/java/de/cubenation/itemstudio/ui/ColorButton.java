package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.ToIntFunction;

/** Square in the current color that can be clicked, usually to open the {@link ColorPickerScreen}. */
public final class ColorButton extends AbstractWidget {
	private final IntSupplier color;
	private final Runnable onClick;
	private Runnable onRightClick;
	private String help;

	public ColorButton(int x, int y, int w, int h, IntSupplier color, Runnable onClick) {
		super(x, y, w, h, Component.literal("Color"));
		this.color = color;
		this.onClick = onClick;
	}

	/** Opens the picker with the current color. */
	public static ColorButton picker(int x, int y, int w, int h, String title, IntSupplier color, IntConsumer onPick) {
		return picker(x, y, w, h, title, color, DyeColor::getFireworkColor, onPick);
	}

	/** @param dyes color of a dye for this use */
	public static ColorButton picker(int x, int y, int w, int h, String title, IntSupplier color, ToIntFunction<DyeColor> dyes, IntConsumer onPick) {
		ColorButton button = new ColorButton(x, y, w, h, color, () -> {
			Minecraft mc = Minecraft.getInstance();
			mc.gui.setScreen(new ColorPickerScreen(mc.gui.screen(), title, color.getAsInt(), dyes, onPick));
		});
		button.setTooltip(Tooltip.create(Component.literal("Choose a color")));
		return button;
	}

	public ColorButton onRightClick(Runnable action) {
		onRightClick = action;
		return this;
	}

	/** Tooltip in the format of {@link HelpText}, instead of the normal one. */
	public ColorButton withHelp(String help) {
		this.help = help;
		setTooltip(null);
		return this;
	}

	@Override
	protected boolean isValidClickButton(MouseButtonInfo button) {
		return super.isValidClickButton(button) || onRightClick != null && button.button() == InputConstants.MOUSE_BUTTON_RIGHT;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) onRightClick.run();
		else onClick.run();
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF000000 | color.getAsInt());
		g.outline(getX(), getY(), getWidth(), getHeight(), isHovered() ? 0xFFFFFFFF : 0xFF94A3B8);
		if (help != null && isHovered()) HelpText.show(g, Minecraft.getInstance().font, java.util.List.of(), help, mouseX, mouseY);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
