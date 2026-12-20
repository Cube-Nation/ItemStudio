package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.function.Consumer;

/**
 * Modal "dropdown" dialog: a searchable list drawn over the parent screen. Picking an entry calls the
 * callback first (so the parent can store the new value) and then returns to the parent, which re-inits.
 */
public class PickerScreen extends Screen {
	private static final int COL_DIM = 0x99000000;
	private static final int COL_PANEL = 0xF00F172A;
	private static final int COL_BORDER = 0xFF3B82F6;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;

	private final Screen parent;
	private final List<RegistrySearchList.Entry> entries;
	private final String selectedId;
	private final Consumer<RegistrySearchList.Entry> onPick;
	private final boolean allowCustomId;
	private final String hint;

	private int px, py, pw, ph;
	private String query = "";

	public PickerScreen(Screen parent, String title, String hint, List<RegistrySearchList.Entry> entries, String selectedId,
						boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
		super(Component.literal(title));
		this.parent = parent;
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
		mc.gui.setScreen(new PickerScreen(mc.gui.screen(), title, hint, entries, selectedId, allowCustomId, onPick));
	}

	private boolean needsSearch() {
		return allowCustomId || entries.size() > 8;
	}

	@Override
	protected void init() {
		this.clearWidgets();
		int rows = Math.min(entries.size(), 14);
		pw = Math.min(380, this.width - 32);
		int listH = Math.max(40, rows * 19 + 6);
		int searchH = needsSearch() ? 24 : 0;
		ph = Math.min(this.height - 24, 26 + searchH + listH + 28);
		listH = ph - 26 - searchH - 28;
		px = (this.width - pw) / 2;
		py = (this.height - ph) / 2;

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
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (parent != null) {
			try {
				parent.extractRenderState(graphics, -1, -1, partialTick);
			} catch (RuntimeException ignored) {
				// Parent rendering is purely cosmetic here.
			}
		}
		graphics.fill(0, 0, this.width, this.height, COL_DIM);
		graphics.fill(px, py, px + pw, py + ph, COL_PANEL);
		graphics.outline(px, py, pw, ph, COL_BORDER);
		graphics.text(this.font, this.title, px + 8, py + 8, COL_TEXT);
		String count = entries.size() + " options";
		graphics.text(this.font, count, px + pw - 8 - this.font.width(count), py + 8, COL_MUTED);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
