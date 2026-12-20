package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.ModConfig;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the Text Studio export formats on or off (ModConfig.textStudioOutputs). At least one stays on.
 * Opened from the mod settings and from the ⚙ next to "Copy" in Text Studio.
 */
public class TextStudioOutputsScreen extends Screen {
	private final Screen parent;

	public TextStudioOutputsScreen(Screen parent) {
		super(Component.translatable("ici.settings.text_studio_outputs.title"));
		this.parent = parent;
	}

	private static List<String> outputs() {
		ModConfig cfg = ModConfig.get();
		if (cfg.textStudioOutputs == null) {
			cfg.textStudioOutputs = new ArrayList<>(List.of("tellraw", "title", "json", "snbt", "minimessage", "ampersand"));
		}
		return cfg.textStudioOutputs;
	}

	@Override
	protected void init() {
		int w = 280;
		int x = (this.width - w) / 2;
		int y = 38;
		this.addRenderableWidget(new StringWidget(this.width / 2 - 140, 14, 280, 16, this.title, this.font));

		for (int i = 0; i < TextStudioScreen.FORMAT_IDS.length; i++) {
			String id = TextStudioScreen.FORMAT_IDS[i];
			boolean on = outputs().contains(id);
			String help = TextStudioScreen.formatHelp(i).replace("§", "section sign");
			this.addRenderableWidget(
				CycleButton.onOffBuilder(on)
					.withTooltip(v -> Tooltip.create(Component.literal(help)))
					.create(x, y, w, 20, Component.literal(TextStudioScreen.FORMAT_SETTING_NAMES[i]), (button, value) -> {
						List<String> list = outputs();
						if (value) {
							if (!list.contains(id)) list.add(id);
						} else if (list.size() > 1) {
							list.remove(id);
						} else {
							// keep at least one format; flip the button back
							this.init(this.width, this.height);
							return;
						}
						ModConfig.save();
					})
			);
			y += 24;
		}

		this.addRenderableWidget(
			Button.builder(CommonComponents.GUI_DONE, b -> this.onClose())
				.bounds(this.width / 2 - 100, Math.min(this.height - 28, y + 12), 200, 20)
				.build()
		);
	}

	@Override
	public void onClose() {
		ModConfig.save();
		this.minecraft.gui.setScreen(parent);
	}
}
