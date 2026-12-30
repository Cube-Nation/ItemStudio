package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.platform.InputConstants;
import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/** Picker that shows a picture of every option; what the pictures are is up to the subclass. */
public abstract class PicturePickerScreen extends PopupScreen implements Several.Picker {
	/** Options with pictures; {@link PickerScreen#open} shows them in the screen made here. */
	public interface Pictures {
		Screen picker(Screen parent, String title, String selectedId, boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick);
	}

	private static final int GAP = 4;

	private final List<RegistrySearchList.Entry> entries;
	private final String selectedId;
	private final boolean allowCustomId;
	private final Consumer<RegistrySearchList.Entry> onPick;

	/** Name of the options ("paintings") and hint of the search field. */
	private final String noun, searchHint;
	/** Room for the name below each picture, or 0. */
	private final int nameH;

	private String query = "";
	private EditBox search;
	private List<RegistrySearchList.Entry> found = List.of();
	private final List<AbstractWidget> gridWidgets = new ArrayList<>();
	private ScrollPane pane;
	private int scroll;
	/** Scrolls to the chosen painting when the screen opens. */
	private boolean showSelected = true;

	/** @param entries in the order they are shown */
	protected PicturePickerScreen(Screen parent, String title, List<RegistrySearchList.Entry> entries, String noun, String searchHint, boolean names,
								  String selectedId, boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
		super(parent, Component.literal(title));
		this.entries = entries;
		this.noun = noun;
		this.searchHint = searchHint;
		this.nameH = names ? 10 : 0;
		this.selectedId = selectedId == null ? "" : selectedId;
		this.allowCustomId = allowCustomId;
		this.onPick = onPick;
	}

	/** Null if only one option can be chosen. */
	private Several several;

	/** Lets the player choose any number of options; the ids are handed over in the order they were chosen. */
	public PicturePickerScreen several(Collection<String> chosen, Consumer<Set<String>> onApply) {
		return several(new Several(entries, chosen, null, onApply));
	}

	@Override
	public PicturePickerScreen several(Several several) {
		this.several = several;
		return this;
	}

	private boolean isChosen(RegistrySearchList.Entry entry) {
		return several != null ? several.has(entry.id()) : entry.id().equals(selectedId);
	}

	/** Draws the option into a square of this size. */
	protected abstract void drawPicture(GuiGraphicsExtractor graphics, RegistrySearchList.Entry entry, int x, int y, int size);

	/** The view all pictures are drawn with if they can be turned by dragging, or null. A click then picks on release. */
	protected EntityPreview turned() {
		return null;
	}

	/** Height of the pictures; the hint about turning them is below. */
	private int paneH() {
		return ph - 51 - (turned() != null ? 18 : 8);
	}

	/** Mouse button held on the pictures while they can be turned: the option under it (null = beside them), and where the mouse was. */
	private boolean held;
	private RegistrySearchList.Entry pressed;
	private int lastX, lastY, moved;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (held && (mouseX != lastX || mouseY != lastY)) {
			moved += Math.abs(mouseX - lastX) + Math.abs(mouseY - lastY);
			// a click with a slightly moving hand is still a click
			if (moved > 3) turned().turn(mouseX - lastX, mouseY - lastY);
		}
		lastX = mouseX;
		lastY = mouseY;
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	private void hold(RegistrySearchList.Entry entry, MouseButtonEvent event) {
		held = true;
		pressed = entry;
		moved = 0;
		lastX = (int) event.x();
		lastY = (int) event.y();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		if (turned() == null || event.button() != InputConstants.MOUSE_BUTTON_LEFT || !pane.contains(event.x(), event.y())) return false;
		hold(null, event);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		RegistrySearchList.Entry entry = pressed;
		held = false;
		pressed = null;
		if (entry != null && moved <= 3) {
			pick(entry);
			return true;
		}
		return super.mouseReleased(event);
	}

	protected abstract Component tooltip(RegistrySearchList.Entry entry);

	@Override
	protected void init() {
		this.clearWidgets();
		gridWidgets.clear();
		layoutPanel(Math.min(480, this.width - 24), Math.min(340, this.height - 20));
		titleOffset = 11;
		this.addRenderableWidget(new StyledButton(px + pw - 66, py + 6, 58, 18, Component.literal("Cancel"), this::onClose));

		if (several != null) {
			this.addRenderableWidget(new StyledButton(px + pw - 66 - 62, py + 6, 58, 18, Component.literal("Apply"), () -> {
				several.apply();
				onClose();
			}, COL_GREEN));
			this.addRenderableWidget(new StyledButton(px + pw - 66, py + 28, 58, 18, Component.literal("Clear"), several::clear, COL_ERROR)
				.withTooltipText("Choose none of the " + noun));
		}
		int clearW = several != null ? 62 : 0;
		int idW = allowCustomId ? 82 : 0;
		search = new EditBox(this.font, px + 8, py + 28, pw - 16 - clearW - (idW > 0 ? idW + 4 : 0), 18, Component.literal("Search"));
		search.setMaxLength(256);
		FormBuilder.hint(search, searchHint);
		search.setValue(query);
		search.setResponder(q -> {
			query = q;
			scroll = 0;
			buildGrid();
		});
		this.addRenderableWidget(search);
		this.setInitialFocus(search);
		if (allowCustomId) {
			this.addRenderableWidget(new StyledButton(px + pw - 8 - clearW - idW, py + 28, idW, 18, Component.literal("Use typed ID"), () -> {
				String typed = query.trim();
				Identifier id = typed.isEmpty() ? null : Identifier.tryParse(typed.contains(":") ? typed : "minecraft:" + typed);
				if (id != null && several != null) several.type(id.toString());
				else if (id != null) pick(RegistrySearchList.Entry.of(id.toString(), id.toString()));
			}, COL_GREEN).withTooltipText("Use exactly what you typed as namespace:path (e.g. for datapack content)"));
		}
		buildGrid();
	}

	/** The pictures only, so the search box keeps its focus while typing. */
	private void buildGrid() {
		gridWidgets.forEach(this::removeWidget);
		gridWidgets.clear();
		String[] words = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
		found = RegistrySearchList.bestFirst(entries.stream().filter(e -> {
			for (String word : words) if (!e.searchBlob().contains(word)) return false;
			return true;
		}).toList(), query);

		int x = px + 8, y = py + 51, w = pw - 16, h = paneH();
		int tile = this.width >= 600 ? 72 : 54;
		int tileH = tile + nameH;
		int cols = Math.max(1, (w - 12 + GAP) / (tile + GAP));
		int left = x + 4 + (w - 12 - (cols * (tile + GAP) - GAP)) / 2;
		// the option that stores nothing is a row of its own above the pictures, as the same value is also among them
		RegistrySearchList.Entry keep = several == null && !found.isEmpty() && found.getFirst().id().isEmpty() && found.getFirst().note() != null ? found.getFirst() : null;
		List<RegistrySearchList.Entry> tiles = keep == null ? found : found.subList(1, found.size());
		int keepH = keep == null ? 0 : 18 + GAP;
		if (showSelected) {
			showSelected = false;
			for (int i = 0; i < tiles.size(); i++) {
				if (tiles.get(i).id().equals(selectedId)) scroll = Math.max(0, keepH + i / cols * (tileH + GAP) - (h - tileH) / 2);
			}
		}
		pane = new ScrollPane(x, y, w, h);
		Consumer<AbstractWidget> add = pane.adder(widget -> {
			gridWidgets.add(widget);
			this.addRenderableWidget(widget);
		});
		if (keep != null) {
			int rowW = cols * (tile + GAP) - GAP;
			String full = keep.displayName() + "  (" + keep.note() + ")";
			add.accept(new StyledButton(left, y + 4 - scroll, rowW, 18, Component.literal(this.font.width(full) <= rowW - 10 ? full : keep.displayName()), () -> pick(keep), COL_ACCENT)
				.setHighlighted(isChosen(keep))
				.withTooltipText("Stores nothing in entity_data, so the value of the item's " + keep.note() + " stays.\nAn option below is stored in entity_data and wins over it."));
		}
		for (int i = 0; i < tiles.size(); i++) {
			add.accept(new Tile(tiles.get(i), left + i % cols * (tile + GAP), y + 4 + keepH + i / cols * (tileH + GAP) - scroll, tile));
		}
		int rows = (tiles.size() + cols - 1) / cols;
		int clamped = pane.finish(y + 4 + keepH + rows * (tileH + GAP) - GAP - 4 - scroll, scroll, this::scrollTo);
		if (clamped != scroll) scrollTo(clamped);
	}

	private void scrollTo(int next) {
		pane.move(scroll, next);
		scroll = next;
	}

	private void pick(RegistrySearchList.Entry entry) {
		if (several != null) {
			several.toggle(entry.id());
			return;
		}
		onPick.accept(entry);
		onClose();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (pane != null && pane.contains(mouseX, mouseY)) {
			int next = pane.scrollBy(scroll, scrollY);
			if (next != scroll) scrollTo(next);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isConfirmation() && this.getFocused() == search && found.size() == 1) {
			pick(found.getFirst());
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	protected void renderPanel(GuiGraphicsExtractor graphics) {
		graphics.text(this.font, several != null ? several.status() : found.size() + " " + noun, px + 8 + this.font.width(this.title) + 8, py + titleOffset, COL_MUTED);
		StudioScreen.drawPanel(graphics, px + 8, py + 51, pw - 16, paneH(), COL_BG_PANE);
		if (turned() != null) {
			graphics.centeredText(this.font, "◀ Drag to turn all " + noun + " ▶", px + pw / 2, py + ph - 14, held && moved > 3 ? COL_TEXT : COL_LABEL);
		}
		if (found.isEmpty()) {
			graphics.centeredText(this.font, "No " + noun + " found", px + pw / 2, py + 51 + paneH() / 2 - 4, COL_MUTED);
		}
		pane.renderScrollbar(graphics, scroll);
	}

	/** One option: its picture and, if wanted, its name. */
	private final class Tile extends AbstractWidget {
		private final RegistrySearchList.Entry entry;

		Tile(RegistrySearchList.Entry entry, int x, int y, int size) {
			super(x, y, size, size + nameH, Component.literal(entry.displayName()));
			this.entry = entry;
			setTooltip(Tooltip.create(PicturePickerScreen.this.tooltip(entry)));
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			if (turned() == null) {
				pick(entry);
			} else {
				hold(entry, event);
			}
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			if (!event.isSelection()) return false;
			pick(entry);
			return true;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			boolean selected = isChosen(entry);
			boolean hovered = isHoveredOrFocused();
			graphics.fill(getX(), getY(), getX() + width, getY() + height, hovered ? 0x883B82F6 : selected ? 0x552563EB : 0x440F172A);
			if (hovered || selected) graphics.outline(getX(), getY(), width, height, selected ? COL_ACCENT : COL_HEADING);
			drawPicture(graphics, entry, getX() + 4, getY() + 4, width - 8);
			if (several != null) ItemComponentInspectorScreen.drawCheckbox(graphics, getX() + 3, getY() + 3, selected, hovered);
			if (nameH > 0) {
				graphics.centeredText(font, FormBuilder.cut(font, entry.displayName(), width - 4), getX() + width / 2, getY() + height - 11, hovered || selected ? COL_TEXT : COL_LABEL);
			}
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			defaultButtonNarrationText(output);
		}
	}
}
