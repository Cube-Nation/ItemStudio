package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.damagesource.DamageType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/** Picker for damage types: a table of what each one does; the headings of the columns filter it. */
public class DamagePickerScreen extends PopupScreen implements Several.Picker {
	/** Options of the damage type registry. */
	public static final class DamageList extends ArrayList<RegistrySearchList.Entry> implements PicturePickerScreen.Pictures {
		private final Map<String, Holder<DamageType>> types = new HashMap<>();
		private List<Trait> traits = HIT;

		void add(RegistrySearchList.Entry entry, Holder<DamageType> type) {
			add(entry);
			types.put(entry.id(), type);
		}

		/** The same list with only some of the types and other columns. */
		DamageList only(Predicate<Holder<DamageType>> wanted, List<Trait> traits) {
			DamageList out = new DamageList();
			out.traits = traits;
			for (RegistrySearchList.Entry entry : this) {
				if (wanted.test(types.get(entry.id()))) out.add(entry, types.get(entry.id()));
			}
			return out;
		}

		@Override
		public Screen picker(Screen parent, String title, String selectedId, boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
			return new DamagePickerScreen(parent, title, this, selectedId, allowCustomId, onPick);
		}
	}

	/** A column of the table. */
	record Trait(String name, String tooltip, Predicate<Holder<DamageType>> has) {
	}

	private static final List<Trait> HIT = List.of(
		new Trait("Ignores armor", "Only types that armor does not weaken", type -> type.is(DamageTypeTags.BYPASSES_ARMOR)),
		new Trait("Ignores shields", "Only types that shields don't block", type -> type.is(DamageTypeTags.BYPASSES_SHIELD)),
		new Trait("No knockback", "Only types that don't push the target back", type -> type.is(DamageTypeTags.NO_KNOCKBACK)));
	private static final int ROW = 16, COLUMN = 68, HEAD_H = 26;

	private final DamageList entries;
	private final String selectedId;
	private final boolean allowCustomId;
	private final Consumer<RegistrySearchList.Entry> onPick;

	private final List<Trait> traits;
	private final boolean[] only;
	/** Only types with this {@link DamageInfo.Special}, or null. */
	private DamageInfo.Special special;
	private String query = "";
	private EditBox search;
	private List<RegistrySearchList.Entry> found = List.of();
	private final List<AbstractWidget> rows = new ArrayList<>();
	private ScrollPane pane;
	private int scroll;
	/** Scrolls to the chosen type when the screen opens. */
	private boolean showSelected = true;

	public DamagePickerScreen(Screen parent, String title, DamageList entries, String selectedId, boolean allowCustomId,
							  Consumer<RegistrySearchList.Entry> onPick) {
		super(parent, Component.literal(title));
		this.entries = entries;
		this.traits = entries.traits;
		this.only = new boolean[traits.size()];
		this.selectedId = selectedId == null ? "" : selectedId;
		this.allowCustomId = allowCustomId;
		this.onPick = onPick;
	}

	/** Null if only one type can be chosen. */
	private Several several;

	@Override
	public DamagePickerScreen several(Several several) {
		this.several = several;
		return this;
	}

	/** Width of the last column: what the names and the other columns leave. */
	private int specialW() {
		return Math.max(84, pw - 16 - 8 - traits.size() * COLUMN - 118);
	}

	private List<net.minecraft.util.FormattedCharSequence> specialLines(RegistrySearchList.Entry entry) {
		return font.split(Component.literal(specialText(entries.types.get(entry.id()))), specialW() - 6);
	}

	/** Higher if the last column needs more than one line. */
	private int rowH(RegistrySearchList.Entry entry) {
		return Math.max(ROW, specialLines(entry).size() * 10 + 6);
	}

	private int columnX(int i) {
		return px + pw - 8 - 8 - specialW() - (traits.size() - i) * COLUMN;
	}

	private int listY() {
		return py + 51 + HEAD_H;
	}

	private int listH() {
		return py + ph - 8 - listY();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		rows.clear();
		layoutPanel(Math.min(620, this.width - 20), Math.min(340, this.height - 20));
		titleOffset = 11;
		this.addRenderableWidget(new StyledButton(px + pw - 66, py + 6, 58, 18, Component.literal("Cancel"), this::onClose));

		if (several != null) {
			this.addRenderableWidget(new StyledButton(px + pw - 66 - 62, py + 6, 58, 18, Component.literal("Apply"), () -> {
				several.apply();
				onClose();
			}, COL_GREEN));
			this.addRenderableWidget(new StyledButton(px + pw - 66, py + 28, 58, 18, Component.literal("Clear"), several::clear, COL_ERROR)
				.withTooltipText("Choose none of the types"));
		}
		int clearW = several != null ? 62 : 0;
		int idW = allowCustomId ? 82 : 0;
		search = new EditBox(this.font, px + 8, py + 28, pw - 16 - clearW - (idW > 0 ? idW + 4 : 0), 18, Component.literal("Search"));
		search.setMaxLength(256);
		FormBuilder.hint(search, "Search…");
		search.setValue(query);
		search.setResponder(q -> {
			query = q;
			scrollTo(0);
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
		for (int i = 0; i < traits.size(); i++) {
			int trait = i;
			this.addRenderableWidget(new Heading(columnX(i), COLUMN, traits.get(i).name(), only[i], only[i] ? "Show all types again" : traits.get(i).tooltip(), () -> {
				filter(trait);
				init();
			}));
		}
		this.addRenderableWidget(new Heading(columnX(traits.size()), specialW(), special == null ? "Special" : special.name(), special != null, special == null ? "Choose what the types must do" : special.name() + ": " + special.effect(), this::chooseSpecial));
		buildRows();
	}

	/** Turns the filter of a column on or off. */
	public void filter(int trait) {
		only[trait] = !only[trait];
		scroll = 0;
	}

	private void chooseSpecial() {
		List<RegistrySearchList.Entry> options = new ArrayList<>();
		options.add(RegistrySearchList.Entry.of("", "All"));
		for (DamageInfo.Special s : DamageInfo.SPECIALS) {
			long count = entries.types.values().stream().filter(s.has()).count();
			if (count > 0) options.add(new RegistrySearchList.Entry(s.name(), s.name() + " (" + count + ")", ItemStack.EMPTY, 0, (s.name() + " " + s.effect()).toLowerCase(Locale.ROOT), s.effect()));
		}
		PickerScreen.open("Special", null, options, special == null ? "" : special.name(), false, e -> {
			special = DamageInfo.SPECIALS.stream().filter(s -> s.name().equals(e.id())).findFirst().orElse(null);
			scroll = 0;
		});
	}

	private static String specialText(Holder<DamageType> type) {
		// "Ignores Totems, Resistance" instead of the word twice
		return String.join(", ", DamageInfo.specials(type).stream().map(DamageInfo.Special::name).toList()).replace(", Ignores ", ", ");
	}

	private boolean matches(RegistrySearchList.Entry entry) {
		Holder<DamageType> type = entries.types.get(entry.id());
		for (int i = 0; i < only.length; i++) if (only[i] && !traits.get(i).has().test(type)) return false;
		if (special != null && !special.has().test(type)) return false;
		String text = entry.searchBlob() + " " + specialText(type).toLowerCase(Locale.ROOT);
		for (String word : query.trim().toLowerCase(Locale.ROOT).split("\\s+")) if (!text.contains(word)) return false;
		return true;
	}

	/** The rows only, so the search box keeps its focus while typing. */
	private void buildRows() {
		rows.forEach(this::removeWidget);
		rows.clear();
		found = RegistrySearchList.bestFirst(entries.stream().filter(this::matches).toList(), query);
		int x = px + 8, y = listY(), w = pw - 16, h = listH();
		if (showSelected) {
			showSelected = false;
			int above = 0;
			for (RegistrySearchList.Entry entry : found) {
				if (entry.id().equals(selectedId)) scroll = Math.max(0, above - (h - ROW) / 2);
				above += rowH(entry);
			}
		}
		pane = new ScrollPane(x, y, w, h);
		Consumer<AbstractWidget> add = pane.adder(widget -> {
			rows.add(widget);
			this.addRenderableWidget(widget);
		});
		int rowY = y + 2 - scroll;
		for (RegistrySearchList.Entry entry : found) {
			add.accept(new Row(entry, x + 2, rowY, w - 8));
			rowY += rowH(entry);
		}
		int clamped = pane.finish(rowY, scroll, this::scrollTo);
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
		String count = (found.size() < entries.size() ? found.size() + " of " : "") + entries.size() + " types · click a heading to filter";
		if (several != null) count = several.status();
		graphics.text(this.font, count, px + 8 + this.font.width(this.title) + 8, py + titleOffset, COL_MUTED);
		// heading and rows in one frame
		StudioScreen.drawPanel(graphics, px + 8, py + 51, pw - 16, HEAD_H + 1, 0xFF1E293B);
		graphics.text(this.font, "Name", px + 14, py + 51 + (HEAD_H - 8) / 2, COL_LABEL);
		StudioScreen.drawPanel(graphics, px + 8, listY(), pw - 16, listH(), COL_BG_PANE);
		if (found.isEmpty()) graphics.centeredText(this.font, "No types found", px + pw / 2, listY() + listH() / 2 - 4, COL_MUTED);
		pane.renderScrollbar(graphics, scroll);
	}

	/** Heading of a column without a frame; blue and underlined while it filters. */
	private final class Heading extends AbstractWidget {
		private final boolean filters;
		private final Runnable action;

		Heading(int x, int w, String text, boolean filters, String tooltip, Runnable action) {
			super(x, py + 52, w, HEAD_H - 1, Component.literal(text));
			this.filters = filters;
			this.action = action;
			setTooltip(Tooltip.create(Component.literal(tooltip)));
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			action.run();
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			if (!event.isSelection()) return false;
			action.run();
			return true;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			boolean lit = StyledButton.lit(this);
			if (filters || lit) graphics.fill(getX(), getY(), getX() + width, getY() + height, filters ? 0x553B82F6 : 0x33FFFFFF);
			if (filters) graphics.fill(getX(), getY() + height - 2, getX() + width, getY() + height, COL_ACCENT);
			var lines = font.split(getMessage(), width - 6);
			int y = getY() + (height - lines.size() * 10 + 2) / 2;
			for (var line : lines) {
				graphics.text(font, line, getX() + (width - font.width(line)) / 2, y, filters || lit ? COL_TEXT : COL_LABEL);
				y += 10;
			}
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			defaultButtonNarrationText(output);
		}
	}

	private final class Row extends AbstractWidget {
		private final RegistrySearchList.Entry entry;
		private final Holder<DamageType> type;

		Row(RegistrySearchList.Entry entry, int x, int y, int w) {
			super(x, y, w, rowH(entry), Component.literal(entry.displayName()));
			this.entry = entry;
			this.type = entries.types.get(entry.id());
			setTooltip(Tooltip.create(Component.literal(entry.displayName() + "\n")
				.append(Component.literal(DamageInfo.sentence(type) + "\n“" + DamageInfo.deathMessage(type.value()) + "”\n").withColor(0xCBD5E1))
				.append(Component.literal(entry.id()).withColor(0x94A3B8))));
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			pick(entry);
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			if (!event.isSelection()) return false;
			pick(entry);
			return true;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			boolean selected = several != null ? several.has(entry.id()) : entry.id().equals(selectedId);
			if (selected || isHoveredOrFocused()) graphics.fill(getX(), getY(), getX() + width, getY() + height, selected ? 0x772563EB : 0x553B82F6);
			int ty = getY() + (height - 8) / 2;
			int box = several != null ? 14 : 0;
			if (several != null) ItemComponentInspectorScreen.drawCheckbox(graphics, getX() + 4, getY() + (height - 9) / 2, selected, isHoveredOrFocused());
			graphics.text(font, FormBuilder.cut(font, entry.displayName(), columnX(0) - getX() - 8 - box), getX() + 4 + box, ty, COL_TEXT);
			for (int i = 0; i < traits.size(); i++) {
				boolean yes = traits.get(i).has().test(type);
				graphics.centeredText(font, yes ? "✔" : "–", columnX(i) + COLUMN / 2, ty, yes ? COL_GREEN : 0xFF475569);
			}
			var lines = specialLines(entry);
			int ly = getY() + (height - lines.size() * 10 + 2) / 2;
			for (var line : lines) {
				graphics.text(font, line, columnX(traits.size()) + (specialW() - font.width(line)) / 2, ly, COL_LABEL);
				ly += 10;
			}
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			defaultButtonNarrationText(output);
		}
	}
}
