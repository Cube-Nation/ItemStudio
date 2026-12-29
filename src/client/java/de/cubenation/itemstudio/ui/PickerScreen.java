package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Modal "dropdown" dialog: a searchable list drawn over the parent screen. Picking an entry calls the
 * callback first (so the parent can store the new value) and then returns to the parent, which re-inits.
 */
public class PickerScreen extends PopupScreen {
	private final List<RegistrySearchList.Entry> entries;
	private final String selectedId;
	private final Consumer<RegistrySearchList.Entry> onPick;
	private final boolean allowCustomId;
	private final String hint;

	private String query = "";

	public PickerScreen(Screen parent, String title, String hint, List<RegistrySearchList.Entry> entries, String selectedId,
						boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
		super(parent, Component.literal(title));
		this.hint = hint;
		this.entries = entries;
		this.selectedId = selectedId == null ? "" : selectedId;
		this.allowCustomId = allowCustomId;
		this.onPick = onPick;
	}

	/** Opens a picker on top of the currently open screen. */
	public static void open(String title, String hint, List<RegistrySearchList.Entry> entries, String selectedId,
							boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
		if (entries instanceof Choices.SoundList) {
			de.cubenation.itemstudio.ui.sound.SoundStudioScreen.open(title, entries, selectedId, allowCustomId, onPick);
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (entries instanceof PaintingPickerScreen.PaintingList paintings) {
			mc.gui.setScreen(new PaintingPickerScreen(mc.gui.screen(), title, paintings, selectedId, allowCustomId, onPick));
			return;
		}
		mc.gui.setScreen(new PickerScreen(mc.gui.screen(), title, hint, entries, selectedId, allowCustomId, onPick));
	}

	private boolean needsSearch() {
		return allowCustomId || entries.size() > 8;
	}

	@Override
	protected void init() {
		this.clearWidgets();
		int rows = Math.min(entries.size(), 14);
		int listH = Math.max(40, rows * 19 + 6);
		int searchH = needsSearch() ? 24 : 0;
		layoutPanel(Math.min(380, this.width - 32), Math.min(this.height - 24, 26 + searchH + listH + 28));
		listH = ph - 26 - searchH - 28;

		int cy = py + 24;
		RegistrySearchList.SearchEditBox search = null;
		if (needsSearch()) {
			search = new RegistrySearchList.SearchEditBox(this.font, px + 8, cy, pw - 16, 18, Component.literal("Search"));
			search.setHint(Component.literal(hint != null ? hint : "Type to search…"));
			search.setMaxLength(256);
			search.setValue(query);
			cy += 24;
		}

		RegistrySearchList list = new RegistrySearchList(this.font, px + 8, cy, pw - 16, listH, entries, this::pick)
			.withSelectedId(selectedId);
		if (search != null) {
			list.setFilter(query);
			list.withSelectedId(selectedId);
			search.linkList(list);
			search.setResponder(q -> {
				query = q;
				list.setFilter(q);
			});
			this.addRenderableWidget(search);
			this.setInitialFocus(search);
		}
		this.addRenderableWidget(list);

		int by = py + ph - 24;
		this.addRenderableWidget(new StyledButton(px + pw - 78, by, 70, 18, Component.literal("Cancel"), this::onClose));
		if (allowCustomId) {
			this.addRenderableWidget(new StyledButton(px + 8, by, 150, 18, Component.literal("Use typed ID"), () -> {
				Identifier id = Identifier.tryParse(query.trim().contains(":") ? query.trim() : "minecraft:" + query.trim());
				if (id != null && !query.isBlank()) {
					pick(RegistrySearchList.Entry.of(id.toString(), id.toString()));
				}
			}, 0xFF22C55E).withTooltipText("Use exactly what you typed as namespace:path (e.g. for datapack content)"));
		}
	}

	private void pick(RegistrySearchList.Entry entry) {
		if (onPick != null) {
			onPick.accept(entry);
		}
		onClose();
	}

	@Override
	protected void renderPanel(GuiGraphicsExtractor graphics) {
		String count = entries.size() + " options";
		graphics.text(this.font, count, px + pw - 8 - this.font.width(count), py + 8, COL_MUTED);
	}
}
