package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.SearchRank;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Reusable dark-UI searchable/scrollable registry suggestion list with Fuzzy Search,
 * optional ItemStack icon preview, optional color dot, and Tab/Arrow/Enter keyboard support.
 */
public class RegistrySearchList extends AbstractWidget {
	/**
	 * @param note   text at the right end in place of the id, e.g. what a tag contains, or null
	 * @param detail tooltip of the row, or null
	 */
	public record Entry(String id, String displayName, ItemStack icon, int colorDot, String searchBlob, String note, String detail) {
		public Entry(String id, String displayName, ItemStack icon, int colorDot, String searchBlob, String note) {
			this(id, displayName, icon, colorDot, searchBlob, note, null);
		}

		public Entry(String id, String displayName, ItemStack icon, int colorDot, String searchBlob) {
			this(id, displayName, icon, colorDot, searchBlob, null);
		}

		public static Entry of(String id, String displayName) {
			return new Entry(id, displayName, ItemStack.EMPTY, 0, (displayName + " " + id).toLowerCase(Locale.ROOT));
		}

		public static Entry ofItem(String id, String displayName, ItemStack icon) {
			return new Entry(id, displayName, icon == null ? ItemStack.EMPTY : icon, 0, (displayName + " " + id).toLowerCase(Locale.ROOT));
		}

		public static Entry ofColor(String id, String displayName, int colorDot) {
			return new Entry(id, displayName, ItemStack.EMPTY, colorDot, (displayName + " " + id).toLowerCase(Locale.ROOT));
		}
	}

	private static final int ROW_H = 19;
	private static final int BG_COLOR = 0xCC0B1120;
	private static final int BORDER_COLOR = 0xFF334155;
	private static final int ROW_HOVER = 0x553B82F6;
	private static final int ROW_SELECTED = 0x772563EB;
	private static final int TEXT_PRIMARY = 0xFFF1F5F9;
	private static final int TEXT_MUTED = 0xFF94A3B8;

	private final Font font;
	private final List<Entry> allEntries;
	private final Consumer<Entry> onSelect;
	private final List<Entry> filtered = new ArrayList<>();
	private String currentFilter = "";
	private String selectedId = "";
	private int highlightIdx = 0;
	private double scrollY = 0;
	/** All rows show their id, or none if every name says the same ("eat" beside "Eat"). */
	private final boolean showIds;
	private boolean draggingScrollbar = false;
	private Component frameLabel;
	private java.util.function.Function<Entry, Component> marks = e -> null;

	public RegistrySearchList(Font font, int x, int y, int width, int height, List<Entry> entries, Consumer<Entry> onSelect) {
		super(x, y, width, height, Component.empty());
		this.font = font;
		this.allEntries = entries == null ? List.of() : entries;
		this.showIds = allEntries.stream().anyMatch(e -> !e.id().isEmpty() && !e.id().startsWith("<") && !SearchRank.plain(e.id().substring(e.id().indexOf(':') + 1)).equals(SearchRank.plain(e.displayName())));
		this.onSelect = onSelect;
		setFilter("");
	}

	/** A text at the right end of a row in place of its id, or null for the id; it does not change the order of the rows. */
	public RegistrySearchList withMarks(java.util.function.Function<Entry, Component> marks) {
		this.marks = marks;
		return this;
	}

	private java.util.function.Predicate<Entry> checked;

	/** Checkboxes in front of the rows, for lists where a click chooses one of several. */
	public RegistrySearchList withCheckboxes(java.util.function.Predicate<Entry> checked) {
		this.checked = checked;
		return this;
	}

	/** A short text such as a count, in a small box centered on the lower frame line like the character counter of a book page. */
	public RegistrySearchList withFrameLabel(Component label) {
		this.frameLabel = label;
		return this;
	}

	public double getScrollY() {
		return this.scrollY;
	}

	public RegistrySearchList withScrollY(double scrollY) {
		this.scrollY = Math.max(0, scrollY);
		return this;
	}

	public RegistrySearchList withSelectedId(String id) {
		this.selectedId = id == null ? "" : id;
		for (int i = 0; i < filtered.size(); i++) {
			if (filtered.get(i).id().equals(this.selectedId)) {
				highlightIdx = i;
				ensureHighlightVisible();
				break;
			}
		}
		return this;
	}

	public void setFilter(String query) {
		this.currentFilter = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
		filtered.clear();
		if (currentFilter.isEmpty()) {
			filtered.addAll(allEntries);
		} else {
			record Scored(Entry entry, int score) {}
			List<Scored> scored = new ArrayList<>();
			for (Entry e : allEntries) {
				int s = fuzzyScore(e, currentFilter);
				if (s >= 0) {
					scored.add(new Scored(e, s));
				}
			}
			scored.sort(Comparator.comparingInt(Scored::score).thenComparing(sc -> sc.entry().displayName()));
			for (Scored sc : scored) {
				filtered.add(sc.entry());
			}
		}
		highlightIdx = filtered.isEmpty() ? -1 : 0;
		scrollY = 0;
	}

	public Entry getBestMatch() {
		if (filtered.isEmpty()) return null;
		int idx = Math.max(0, Math.min(highlightIdx, filtered.size() - 1));
		return filtered.get(idx);
	}

	public void moveHighlight(int delta) {
		if (filtered.isEmpty()) return;
		highlightIdx = Math.max(0, Math.min(filtered.size() - 1, highlightIdx + delta));
		ensureHighlightVisible();
	}

	public boolean confirmHighlight() {
		Entry best = getBestMatch();
		if (best != null && onSelect != null) {
			selectedId = best.id();
			onSelect.accept(best);
			return true;
		}
		return false;
	}

	private void ensureHighlightVisible() {
		if (highlightIdx < 0) return;
		int rowTop = highlightIdx * ROW_H;
		int rowBottom = rowTop + ROW_H;
		int viewH = Math.max(1, this.getHeight() - 4);
		if (rowTop < scrollY) {
			scrollY = rowTop;
		} else if (rowBottom > scrollY + viewH) {
			scrollY = rowBottom - viewH;
		}
	}

	/** For searches with their own list, e.g. of pictures. An entry without an id ("keep the item's own value") stays first. */
	public static List<Entry> bestFirst(List<Entry> found, String query) {
		return SearchRank.bestFirst(found, query, e -> e.id().isEmpty() ? new String[]{query} : new String[]{e.id().substring(e.id().indexOf(':') + 1), e.id(), e.displayName()});
	}

	private static int fuzzyScore(Entry entry, String query) {
		String id = entry.id().toLowerCase(Locale.ROOT);
		String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
		String name = entry.displayName().toLowerCase(Locale.ROOT);

		int rank = SearchRank.of(query, path, id, name);
		if (rank < SearchRank.NONE) return rank * 10;
		if (entry.searchBlob().contains(query)) return 60;

		// Subsequence fuzzy match on path + name
		int qi = 0;
		String target = path + " " + name;
		for (int i = 0; i < target.length() && qi < query.length(); i++) {
			if (target.charAt(i) == query.charAt(qi)) {
				qi++;
			}
		}
		return qi == query.length() ? 100 + target.length() : -1;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		int x = this.getX();
		int y = this.getY();
		int w = this.getWidth();
		int h = this.getHeight();

		// Panel background + border
		graphics.fill(x, y, x + w, y + h, BG_COLOR);
		graphics.fill(x, y, x + w, y + 1, BORDER_COLOR);
		graphics.fill(x, y + h - 1, x + w, y + h, BORDER_COLOR);
		graphics.fill(x, y, x + 1, y + h, BORDER_COLOR);
		graphics.fill(x + w - 1, y, x + w, y + h, BORDER_COLOR);

		if (filtered.isEmpty()) {
			graphics.text(font, "No matches (you can still type any custom ID)", x + 6, y + 6, TEXT_MUTED);
			return;
		}

		int viewH = Math.max(1, h - 4);
		int totalH = filtered.size() * ROW_H;
		int maxScroll = Math.max(0, totalH - viewH);
		scrollY = Math.max(0, Math.min(scrollY, maxScroll));

		graphics.enableScissor(x + 2, y + 2, x + w - 5, y + h - 2);
		int firstIdx = Math.max(0, (int) (scrollY / ROW_H));
		int lastIdx = Math.min(filtered.size() - 1, (int) ((scrollY + viewH) / ROW_H) + 1);

		for (int i = firstIdx; i <= lastIdx; i++) {
			Entry e = filtered.get(i);
			int ry = y + 2 + i * ROW_H - (int) scrollY;
			boolean isHover = mouseX >= x + 2 && mouseX < x + w - 5 && mouseY >= Math.max(y + 2, ry) && mouseY < Math.min(y + h - 2, ry + ROW_H);
			if (isHover && e.detail() != null) graphics.setTooltipForNextFrame(font, font.split(Component.literal(e.detail()), 280), mouseX, mouseY);
			boolean isSel = checked != null ? checked.test(e) : e.id().equals(selectedId);
			boolean isKeyFocus = !currentFilter.isEmpty() && i == highlightIdx;

			if (isSel) {
				graphics.fill(x + 2, ry, x + w - 5, ry + ROW_H, ROW_SELECTED);
			} else if (isHover || isKeyFocus) {
				graphics.fill(x + 2, ry, x + w - 5, ry + ROW_H, ROW_HOVER);
			}

			int left = x;
			if (checked != null) {
				de.cubenation.itemstudio.ui.ItemComponentInspectorScreen.drawCheckbox(graphics, x + 6, ry + 5, isSel, isHover || isKeyFocus);
				left += 14;
			}
			int tx = left + 6;
			if (!e.icon().isEmpty()) {
				graphics.item(e.icon(), left + 4, ry + 1);
				tx = left + 24;
			} else if (e.colorDot() != 0) {
				graphics.fill(left + 6, ry + 5, left + 14, ry + 13, 0xFF000000 | e.colorDot());
				tx = left + 19;
			}

			String shortId = e.id().startsWith("minecraft:") ? e.id().substring("minecraft:".length()) : e.id();
			if (shortId.startsWith("#minecraft:")) shortId = "#" + shortId.substring("#minecraft:".length());
			// compound ids "name|value" (e.g. player name|uuid): the name is already the label, show only the value
			int bar = shortId.lastIndexOf('|');
			if (bar >= 0 && e.displayName().startsWith(shortId.substring(0, bar))) shortId = shortId.substring(bar + 1);
			// sounds have their id as name
			boolean showId = showIds && !shortId.equals(e.displayName());
			if (e.note() != null) {
				shortId = e.note();
				showId = true;
			}
			Component mark = marks.apply(e);
			if (mark != null) showId = false;
			// the name has priority (up to 60 % of the row); the id gets the rest and is cut with "…" if needed
			int avail = (x + w - 10) - tx;
			int nameNeed = Math.min(font.width(e.displayName()), avail * 3 / 5);
			String idStr = "";
			if (showId) {
				int idMax = avail - nameNeed - 8;
				idStr = font.width(shortId) <= idMax ? shortId
					: idMax >= 30 ? font.plainSubstrByWidth(shortId, idMax - font.width("…")) + "…" : "";
			}
			int idW = mark != null ? font.width(mark) : idStr.isEmpty() ? 0 : font.width(idStr);
			String name = e.displayName();
			int nameMax = avail - (idW > 0 ? idW + 8 : 0);
			String nameStr = font.width(name) <= nameMax ? name : font.plainSubstrByWidth(name, nameMax - font.width("…")) + "…";
			graphics.text(font, nameStr, tx, ry + 5, TEXT_PRIMARY);
			if (mark != null) graphics.text(font, mark, x + w - 8 - idW, ry + 5, TEXT_MUTED);
			else if (idW > 0) graphics.text(font, idStr, x + w - 8 - idW, ry + 5, TEXT_MUTED);
		}
		graphics.disableScissor();

		// Scrollbar
		if (maxScroll > 0 && h > 16) {
			int thumbH = Math.max(12, (int) ((double) viewH * viewH / totalH));
			int thumbY = y + 2 + (int) ((scrollY / maxScroll) * (viewH - thumbH));
			de.cubenation.itemstudio.ui.ScrollPane.drawBar(graphics, x + w - 5, y + 2, y + h - 2, thumbY, thumbH);
		}
		if (frameLabel != null) {
			// left of the scrollbar
			int right = x + w - 10, left = right - font.width(frameLabel) - 8, top = y + h - 6;
			graphics.fill(left, top, right, top + 11, BORDER_COLOR);
			graphics.fill(left + 1, top + 1, right - 1, top + 10, 0xFF0B1220);
			graphics.text(font, frameLabel, left + 4, top + 2, TEXT_MUTED);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (!this.active || !this.visible) return false;
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		double mx = event.x();
		double my = event.y();
		if (mx < this.getX() + 2 || mx > this.getX() + this.getWidth()
			|| my < this.getY() + 2 || my >= this.getY() + this.getHeight() - 2) {
			return false;
		}
		int viewH = Math.max(1, this.getHeight() - 4);
		int maxScroll = Math.max(0, filtered.size() * ROW_H - viewH);
		if (maxScroll > 0 && mx >= this.getX() + this.getWidth() - 8) {
			draggingScrollbar = true;
			double frac = Math.max(0.0, Math.min(1.0, (my - (this.getY() + 2)) / (double) viewH));
			scrollY = frac * maxScroll;
			return true;
		}
		int idx = (int) ((my - (this.getY() + 2) + scrollY) / ROW_H);
		if (idx >= 0 && idx < filtered.size()) {
			highlightIdx = idx;
			Entry e = filtered.get(idx);
			selectedId = e.id();
			if (onSelect != null) {
				onSelect.accept(e);
			}
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (draggingScrollbar) {
			int viewH = Math.max(1, this.getHeight() - 4);
			int maxScroll = Math.max(0, filtered.size() * ROW_H - viewH);
			double frac = Math.max(0.0, Math.min(1.0, (event.y() - (this.getY() + 2)) / (double) viewH));
			scrollY = frac * maxScroll;
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		draggingScrollbar = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollYDelta) {
		if (!this.active || !this.visible) return false;
		if (mouseX < this.getX() || mouseX > this.getX() + this.getWidth()
			|| mouseY < this.getY() || mouseY > this.getY() + this.getHeight()) {
			return false;
		}
		int viewH = Math.max(1, this.getHeight() - 4);
		int maxScroll = Math.max(0, filtered.size() * ROW_H - viewH);
		if (maxScroll <= 0) return false;
		scrollY = Math.max(0, Math.min(maxScroll, scrollY - scrollYDelta * ROW_H * 2));
		return true;
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput narration) {
	}

	/**
	 * EditBox that forwards Tab (autocomplete), Up/Down (navigate), and Enter (select) to a linked RegistrySearchList.
	 */
	public static class SearchEditBox extends EditBox {
		private RegistrySearchList linkedList;

		public SearchEditBox(Font font, int x, int y, int width, int height, Component message) {
			super(font, x, y, width, height, message);
		}

		public void linkList(RegistrySearchList list) {
			this.linkedList = list;
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			if (linkedList != null) {
				int key = event.key();
				if (key == InputConstants.KEY_TAB) {
					Entry best = linkedList.getBestMatch();
					if (best != null) {
						if (linkedList.checked == null) this.setValue(best.id());
						linkedList.confirmHighlight();
						return true;
					}
				} else if (key == InputConstants.KEY_DOWN) {
					linkedList.moveHighlight(1);
					return true;
				} else if (key == InputConstants.KEY_UP) {
					linkedList.moveHighlight(-1);
					return true;
				} else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
					if (linkedList.confirmHighlight()) {
						return true;
					}
				}
			}
			return super.keyPressed(event);
		}
	}
}
