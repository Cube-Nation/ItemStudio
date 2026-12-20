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
		// one column of 280 px; on low screens (the 427×240 minimum) two columns, so Done stays visible
		int rows = 9;
		boolean twoCols = 38 + rows * 24 + 34 > this.height;
		int buttonWidth = twoCols ? Math.min(200, (this.width - 30) / 2) : 280;
		int buttonHeight = 20;
		int step = 24;
		int perCol = twoCols ? (rows + 1) / 2 : rows;
		int left = twoCols ? (this.width - 2 * buttonWidth - 10) / 2 : (this.width - buttonWidth) / 2;
		int[] i = {0};
		java.util.function.IntSupplier nx = () -> left + (i[0] / perCol) * (buttonWidth + 10);
		java.util.function.IntSupplier ny = () -> 38 + (i[0]++ % perCol) * step;

		this.addRenderableWidget(new StringWidget(this.width / 2 - 140, 14, 280, 16, this.title, this.font));

		addToggle(nx.getAsInt(), ny.getAsInt(), buttonWidth, buttonHeight,
			"ici.settings.enabled", cfg.enabled,
			"ici.settings.enabled.tooltip",
			val -> cfg.enabled = val);

		addToggle(nx.getAsInt(), ny.getAsInt(), buttonWidth, buttonHeight,
			"ici.settings.show_defaults", cfg.showDefaultComponentsByDefault,
			"ici.settings.show_defaults.tooltip",
			val -> cfg.showDefaultComponentsByDefault = val);

		addToggle(nx.getAsInt(), ny.getAsInt(), buttonWidth, buttonHeight,
			"ici.settings.prefer_creative", cfg.preferCreativeSync,
			"ici.settings.prefer_creative.tooltip",
			val -> cfg.preferCreativeSync = val);

		addToggle(nx.getAsInt(), ny.getAsInt(), buttonWidth, buttonHeight,
			"ici.settings.command_fallback", cfg.allowCommandFallback,
			"ici.settings.command_fallback.tooltip",
			val -> cfg.allowCommandFallback = val);

		addToggle(nx.getAsInt(), ny.getAsInt(), buttonWidth, buttonHeight,
			"ici.settings.close_after_apply", cfg.closeAfterApply,
			"ici.settings.close_after_apply.tooltip",
			val -> cfg.closeAfterApply = val);

		// Chat button: 0 = prominent, 1 = grey frame, 2 = icon only, 3 = off
		int chatMode = !cfg.chatTextStudioButton ? 3 : Math.max(0, Math.min(2, cfg.chatTextStudioButtonStyle));
		int cx = nx.getAsInt();
		int cy = ny.getAsInt();
		this.addRenderableWidget(
			CycleButton.<Integer>builder(v -> Component.literal(switch (v) {
					case 0 -> "Prominent";
					case 1 -> "Grey frame";
					case 2 -> "Icon only";
					default -> "Off";
				}), chatMode)
				.withValues(0, 1, 2, 3)
				.withTooltip(v -> Tooltip.create(Component.translatable("ici.settings.chat_text_studio.tooltip")))
				.create(cx, cy, buttonWidth, buttonHeight, Component.translatable("ici.settings.chat_text_studio"), (button, v) -> {
					cfg.chatTextStudioButton = v != 3;
					if (v != 3) cfg.chatTextStudioButtonStyle = v;
				})
		);

		// Trash can next to inventories: 0 = slot, 1 = icon only, 2 = off
		int tx = nx.getAsInt();
		int ty = ny.getAsInt();
		this.addRenderableWidget(
			CycleButton.<Integer>builder(v -> Component.literal(switch (v) {
					case 0 -> "Slot";
					case 1 -> "Icon only";
					default -> "Off";
				}), Math.max(0, Math.min(2, cfg.containerTrash)))
				.withValues(0, 1, 2)
				.withTooltip(v -> Tooltip.create(Component.literal("Trash can next to inventories and containers (Creative or OP): "
					+ "put an item on it to delete it, click it with an empty cursor for the recently deleted items.")))
				.create(tx, ty, buttonWidth, buttonHeight, Component.literal("Inventory trash can"), (button, v) -> cfg.containerTrash = v)
		);

		int ox = nx.getAsInt();
		int oy = ny.getAsInt();
		this.addRenderableWidget(
			Button.builder(Component.translatable("ici.settings.text_studio_outputs"),
					button -> this.minecraft.gui.setScreen(new de.cubenation.itemstudio.ui.TextStudioOutputsScreen(this)))
				.bounds(ox, oy, buttonWidth, buttonHeight)
				.tooltip(Tooltip.create(Component.translatable("ici.settings.text_studio_outputs.tooltip")))
				.build()
		);

		int bottom = 38 + perCol * step;
		this.addRenderableWidget(
			Button.builder(CommonComponents.GUI_DONE, button -> this.onClose())
				.bounds(this.width / 2 - 100, Math.min(this.height - 28, bottom + 6), 200, 20)
				.build()
		);
	}

	private void addToggle(
		int x,
		int y,
		int width,
		int height,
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
	}

	@Override
	public void onClose() {
		ModConfig.save();
		this.minecraft.gui.setScreen(this.parent);
	}
}
