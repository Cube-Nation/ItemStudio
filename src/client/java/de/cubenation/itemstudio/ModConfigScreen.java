package de.cubenation.itemstudio;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Native settings screen opened from Mod Menu, fully localized.
 */
public class ModConfigScreen extends Screen {
	private final Screen parent;

	public ModConfigScreen(Screen parent) {
		super(Component.translatable("ici.settings.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		ModConfig cfg = ModConfig.get();
		int buttonWidth = 280;
		int buttonHeight = 20;
		int x = (this.width - buttonWidth) / 2;
		int y = 38;
		int step = 24;

		this.addRenderableWidget(new StringWidget(this.width / 2 - 140, 14, 280, 16, this.title, this.font));

		y = addToggle(x, y, buttonWidth, buttonHeight, step,
			"ici.settings.enabled", cfg.enabled,
			"ici.settings.enabled.tooltip",
			val -> cfg.enabled = val);

		y = addToggle(x, y, buttonWidth, buttonHeight, step,
			"ici.settings.show_defaults", cfg.showDefaultComponentsByDefault,
			"ici.settings.show_defaults.tooltip",
			val -> cfg.showDefaultComponentsByDefault = val);

		y = addToggle(x, y, buttonWidth, buttonHeight, step,
			"ici.settings.prefer_creative", cfg.preferCreativeSync,
			"ici.settings.prefer_creative.tooltip",
			val -> cfg.preferCreativeSync = val);

		y = addToggle(x, y, buttonWidth, buttonHeight, step,
			"ici.settings.command_fallback", cfg.allowCommandFallback,
			"ici.settings.command_fallback.tooltip",
			val -> cfg.allowCommandFallback = val);

		y = addToggle(x, y, buttonWidth, buttonHeight, step,
			"ici.settings.close_after_apply", cfg.closeAfterApply,
			"ici.settings.close_after_apply.tooltip",
			val -> cfg.closeAfterApply = val);

		// Chat button: 0 = prominent, 1 = grey frame, 2 = icon only, 3 = off
		int chatMode = !cfg.chatTextStudioButton ? 3 : Math.max(0, Math.min(2, cfg.chatTextStudioButtonStyle));
		this.addRenderableWidget(
			CycleButton.<Integer>builder(v -> Component.literal(switch (v) {
					case 0 -> "Prominent";
					case 1 -> "Grey frame";
					case 2 -> "Icon only";
					default -> "Off";
				}), chatMode)
				.withValues(0, 1, 2, 3)
				.withTooltip(v -> Tooltip.create(Component.translatable("ici.settings.chat_text_studio.tooltip")))
				.create(x, y, buttonWidth, buttonHeight, Component.translatable("ici.settings.chat_text_studio"), (button, v) -> {
					cfg.chatTextStudioButton = v != 3;
					if (v != 3) cfg.chatTextStudioButtonStyle = v;
				})
		);
		y += step;

		this.addRenderableWidget(
			Button.builder(Component.translatable("ici.settings.text_studio_outputs"),
					button -> this.minecraft.gui.setScreen(new de.cubenation.itemstudio.ui.TextStudioOutputsScreen(this)))
				.bounds(x, y, buttonWidth, buttonHeight)
				.tooltip(Tooltip.create(Component.translatable("ici.settings.text_studio_outputs.tooltip")))
				.build()
		);
		y += step;

		this.addRenderableWidget(
			Button.builder(CommonComponents.GUI_DONE, button -> this.onClose())
				.bounds(this.width / 2 - 100, Math.min(this.height - 28, y + 12), 200, 20)
				.build()
		);
	}

	private int addToggle(
		int x,
		int y,
		int width,
		int height,
		int step,
		String labelKey,
		boolean initialValue,
		String tooltipKey,
		Consumer<Boolean> setter
	) {
		this.addRenderableWidget(
			CycleButton.onOffBuilder(initialValue)
				.withTooltip(value -> Tooltip.create(Component.translatable(tooltipKey)))
				.create(x, y, width, height, Component.translatable(labelKey), (button, value) -> setter.accept(value))
		);
		return y + step;
	}

	@Override
	public void onClose() {
		ModConfig.save();
		this.minecraft.gui.setScreen(this.parent);
	}
}
