package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** An on/off switch: a small track with a knob, green when on. */
public class ToggleSwitch extends AbstractWidget {
	public static final int WIDTH = 28;
	public static final int HEIGHT = 14;

	private boolean value;
	private final Consumer<Boolean> onChange;

	public ToggleSwitch(int x, int y, Component name, boolean value, Consumer<Boolean> onChange) {
		super(x, y, WIDTH, HEIGHT, name);
		this.value = value;
		this.onChange = onChange;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		toggle();
	}

	public void toggle() {
		value = !value;
		onChange.accept(value);
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		int x = getX(), y = getY(), w = getWidth(), h = getHeight();
		int track = value ? 0xFF16A34A : 0xFF475569;
		int border = StyledButton.lit(this) ? 0xFFE2E8F0 : value ? 0xFF22C55E : 0xFF64748B;
		g.fill(x, y, x + w, y + h, track);
		g.outline(x, y, w, h, border);
		int knob = h - 4;
		int kx = value ? x + w - 2 - knob : x + 2;
		g.fill(kx, y + 2, kx + knob, y + 2 + knob, 0xFFF8FAFC);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
