package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Modal "dropdown" dialog: a searchable list drawn over the parent screen. Picking an entry calls the
 * callback first (so the parent can store the new value) and then returns to the parent, which re-inits.
 */
public class PickerScreen extends PopupScreen implements Several.Picker {
	private final List<RegistrySearchList.Entry> entries;
	private final String selectedId;
	private final Consumer<RegistrySearchList.Entry> onPick;
	private final boolean allowCustomId;
	private final String hint;

	private String query = "";
	/** Shown part of a list that mixes entries and tags: 0 all, 1 no tags, 2 only tags. */
	private int kind;
	private int shownCount;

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
		if (entries instanceof PicturePickerScreen.Pictures pictures) {
			mc.gui.setScreen(pictures.picker(mc.gui.screen(), title, selectedId, allowCustomId, onPick));
			return;
		}
		mc.gui.setScreen(new PickerScreen(mc.gui.screen(), title, hint, entries, selectedId, allowCustomId, onPick));
	}

	/**
	 * Opens a picker for any number of options on top of the currently open screen.
	 *
	 * @param chosen  ids that are chosen now
	 * @param typed   which typed ids are fine, or null if nothing can be typed
	 * @param onApply receives all chosen ids; {@link Several#merge} turns them into the new list
	 */
	public static void openSeveral(String title, List<RegistrySearchList.Entry> entries, Collection<String> chosen, Predicate<String> typed,
								   Consumer<Set<String>> onApply) {
		Minecraft mc = Minecraft.getInstance();
		Screen parent = mc.gui.screen();
		Screen picker = entries instanceof PicturePickerScreen.Pictures pictures ? pictures.picker(parent, title, "", typed != null, e -> { })
			: new PickerScreen(parent, title, null, entries, "", typed != null, e -> { });
		mc.gui.setScreen(((Several.Picker) picker).several(new Several(entries, chosen, typed, onApply)));
	}

	/** Null if only one option can be chosen. */
	private Several several;

	@Override
	public PickerScreen several(Several several) {
		this.several = several;
		return this;
	}

	private static boolean isTag(RegistrySearchList.Entry entry) {
		return entry.id().startsWith("#");
	}

	/** A list of tags with one extra option ("None") needs no filter. */
	private boolean mixesTags() {
		long tags = entries.stream().filter(PickerScreen::isTag).count();
		return tags > 0 && entries.size() - tags > 1;
	}

	private List<RegistrySearchList.Entry> shown() {
		return kind == 0 ? entries : entries.stream().filter(e -> isTag(e) == (kind == 2)).toList();
	}

	/** All | Items | Item Tags. */
	private void addKindFilter(int y) {
		boolean items = entries.stream().anyMatch(e -> !e.icon().isEmpty());
		String[] names = {"All", items ? "Items" : "Entries", items ? "Item Tags" : "Tags"};
		String[] tips = {"Everything in this list", "Only single " + (items ? "items" : "entries"), "Only tags: a tag stands for a whole group"};
		int w = (pw - 16 - 8) / 3;
		for (int i = 0; i < 3; i++) {
			int k = i;
			this.addRenderableWidget(new StyledButton(px + 8 + i * (w + 4), y, w, 18, Component.literal(names[i]), () -> {
				kind = k;
				init();
			}).setHighlighted(kind == i).withTooltipText(tips[i]));
		}
	}

	private boolean needsSearch() {
		return allowCustomId || entries.size() > 8;
	}

	@Override
	protected void init() {
		this.clearWidgets();
		int rows = Math.min(entries.size(), 14);
		int listH = Math.max(40, rows * 19 + 6);
		boolean filter = mixesTags();
		int searchH = (needsSearch() ? 24 : 0) + (filter ? 22 : 0);
		layoutPanel(Math.min(380, this.width - 32), Math.min(this.height - 24, 26 + searchH + listH + 28));
		listH = ph - 26 - searchH - 28;

		int cy = py + 24;
		RegistrySearchList.SearchEditBox search = null;
		if (needsSearch()) {
			search = new RegistrySearchList.SearchEditBox(this.font, px + 8, cy, pw - 16, 18, Component.literal("Search"));
			FormBuilder.hint(search, hint != null ? hint : "Type to search…");
			search.setMaxLength(256);
			search.setValue(query);
			cy += 24;
		}

		if (filter) {
			addKindFilter(cy);
			cy += 22;
		}

		List<RegistrySearchList.Entry> shown = shown();
		shownCount = shown.size();
		RegistrySearchList list = new RegistrySearchList(this.font, px + 8, cy, pw - 16, listH, shown, this::pick)
			.withSelectedId(selectedId);
		if (several != null) list.withCheckboxes(e -> several.has(e.id()));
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
		if (several != null) {
			this.addRenderableWidget(new StyledButton(px + pw - 78 - 74, by, 70, 18, Component.literal("Apply"), () -> {
				several.apply();
				onClose();
			}, COL_GREEN));
			this.addRenderableWidget(new StyledButton(px + 8, by, 50, 18, Component.literal("Clear"), several::clear, COL_ERROR).withTooltipText("Choose nothing"));
		}
		if (allowCustomId) {
			this.addRenderableWidget(new StyledButton(several != null ? px + 62 : px + 8, by, several != null ? 90 : 150, 18, Component.literal("Use typed ID"), () -> {
				String tag = query.trim().startsWith("#") ? "#" : "";
				String typed = query.trim().substring(tag.length());
				Identifier id = Identifier.tryParse(typed.contains(":") ? typed : "minecraft:" + typed);
				if (id != null && !typed.isBlank()) {
					if (several != null) several.type(tag + id);
					else pick(RegistrySearchList.Entry.of(tag + id, tag + id));
				}
			}, 0xFF22C55E).withTooltipText("Use exactly what you typed as namespace:path (e.g. for datapack content)"));
		}
	}

	private void pick(RegistrySearchList.Entry entry) {
		if (several != null) {
			several.toggle(entry.id());
			return;
		}
		if (onPick != null) {
			onPick.accept(entry);
		}
		onClose();
	}

	@Override
	protected void renderPanel(GuiGraphicsExtractor graphics) {
		String count = several != null ? several.status() : shownCount + " options";
		graphics.text(this.font, count, px + pw - 8 - this.font.width(count), py + 8, COL_MUTED);
	}
}
