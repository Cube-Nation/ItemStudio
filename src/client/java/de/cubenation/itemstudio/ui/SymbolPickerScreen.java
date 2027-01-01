package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.platform.InputConstants;
import de.cubenation.itemstudio.ModConfig;
import de.cubenation.itemstudio.SearchRank;
import de.cubenation.itemstudio.mixin.ChatScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/** Emojis, symbols and emoticons to insert into a text, each as it looks in the game. */
public class SymbolPickerScreen extends PopupScreen {
	private static final int ROW_H = 12, CELL = 18, LIST_W = 104, RECENT = 48;
	private static final String GAME_FONT = "Minecraft font", THIN_FONT = "Unifont (thin lines)";

	/** @param line a name below which the next ones come, or null for something to insert */
	private record Cell(String text, String name, String line, int x, int y, int w) {
	}

	private record Entry(String text, String name, String section) {
	}

	/** Kept until the game is closed. */
	private static boolean emoticons;
	private static final int[] chosen = {-1, -1};

	/** Inserts the text. @return why it can't be inserted, or null */
	private final java.util.function.Function<String, String> insert;
	private final Runnable close;
	private final boolean chat;

	private String query = "";
	private final List<Cell> cells = new ArrayList<>();
	private int contentH;
	private double scroll, listScroll;
	private boolean draggingBar;
	private Cell hovered;
	private String message = "";
	private boolean failed;
	private int listX, listY, gridX, gridW, areaH;

	private SymbolPickerScreen(Screen parent, boolean chat, java.util.function.Function<String, String> insert, Runnable close) {
		super(parent, Component.literal("Insert"));
		this.chat = chat;
		this.insert = insert;
		this.close = close;
	}

	/** Above the input line of the chat, which stays visible and gets the symbols right away. */
	public static void openForChat(ChatScreen chat) {
		Minecraft mc = Minecraft.getInstance();
		EditBox input = ((ChatScreenAccessor) chat).itemstudio$getInput();
		mc.gui.setScreen(new SymbolPickerScreen(chat, true, text -> {
			if (input.getValue().length() - input.getHighlighted().length() + text.length() > 256) return "The chat line is full";
			input.insertText(text);
			return null;
		}, () -> {
			// a chat that is shown again starts with its first text, so it is a new one
			int cursor = input.getCursorPosition();
			ChatScreen next = new ChatScreen(input.getValue(), false);
			mc.gui.setScreen(next);
			EditBox box = ((ChatScreenAccessor) next).itemstudio$getInput();
			box.moveCursorTo(cursor, false);
		}));
	}

	public static void open(Screen parent, java.util.function.Consumer<String> insert) {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(new SymbolPickerScreen(parent, false, text -> {
			insert.accept(text);
			return null;
		}, () -> mc.gui.setScreen(parent)));
	}

	// ---------------------------------------------------------------- content

	private static List<String> recent() {
		ModConfig config = ModConfig.get();
		if (config.recentSymbols == null) config.recentSymbols = new ArrayList<>();
		return config.recentSymbols;
	}

	private static boolean single(String text) {
		return text.codePointCount(0, text.length()) == 1;
	}

	/** Index 0 and 1 are the recent ones and, for symbols, all pictures of the pixel font. */
	private List<String> groupNames() {
		List<String> out = new ArrayList<>(List.of("Recent"));
		if (emoticons) {
			for (var g : Emoticons.ALL) out.add(g.label());
		} else {
			out.add("Best looking");
			for (var g : Symbols.Group.values()) out.add(g.label);
		}
		return out;
	}

	private String groupIcon(int i) {
		if (emoticons) return null;
		return i == 0 ? "⌚" : i == 1 ? "⭐" : Symbols.Group.values()[i - 2].icon;
	}

	private int group() {
		int c = chosen[emoticons ? 1 : 0];
		return c < 0 ? 1 : c;
	}

	private List<Entry> entries() {
		List<Entry> out = new ArrayList<>();
		String q = query.trim().toLowerCase(Locale.ROOT);
		int group = group();
		if (q.isEmpty() && group == 0) {
			for (String text : recent()) {
				if (single(text) == emoticons || !Symbols.drawable(text)) continue;
				String name = single(text) ? Character.getName(text.codePointAt(0)) : null;
				out.add(new Entry(text, name == null ? "" : name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT), null));
			}
			return out;
		}
		if (emoticons) {
			for (int i = 0; i < Emoticons.ALL.size(); i++) {
				var g = Emoticons.ALL.get(i);
				if (q.isEmpty() ? i != group - 1 : !(g.label() + " " + g.search()).toLowerCase(Locale.ROOT).contains(q) && g.texts().stream().noneMatch(t -> t.toLowerCase(Locale.ROOT).contains(q))) continue;
				boolean whole = q.isEmpty() || (g.label() + " " + g.search()).toLowerCase(Locale.ROOT).contains(q);
				for (String text : g.texts()) {
					if ((whole || text.toLowerCase(Locale.ROOT).contains(q)) && Symbols.drawable(text)) out.add(new Entry(text, g.label(), q.isEmpty() ? null : g.label()));
				}
			}
			return out;
		}
		Predicate<Symbols.Symbol> shown;
		if (!q.isEmpty()) {
			String[] words = q.split("\\s+");
			shown = s -> s.text().equals(query.trim()) || java.util.Arrays.stream(words).allMatch(s.search()::contains);
		} else if (group == 1) {
			shown = s -> s.pixel() && s.group() != Symbols.Group.LETTERS && s.group() != Symbols.Group.MATH && s.group() != Symbols.Group.SHAPES;
		} else {
			shown = s -> s.group() == Symbols.Group.values()[group - 2];
		}
		List<Symbols.Symbol> found = new ArrayList<>(Symbols.all().stream().filter(shown).toList());
		if (!q.isEmpty()) {
			found = new ArrayList<>(SearchRank.bestFirst(found, q, s -> new String[] {s.name(), s.search()}));
			// the pixel font stays in front
			found.sort(java.util.Comparator.comparing(s -> !s.pixel()));
		} else if (group == 1) {
			found.sort(java.util.Comparator.comparing(Symbols.Symbol::group));
		}
		for (var s : found) out.add(new Entry(s.text(), s.name(), q.isEmpty() && group == 1 ? null : s.pixel() ? GAME_FONT : THIN_FONT));
		return out;
	}

	private void layoutCells() {
		cells.clear();
		int inner = gridW - 8, x = 0, y = 0, h = emoticons ? 16 : CELL;
		String section = null;
		int unit = emoticons ? inner / 4 : CELL;
		List<Entry> entries = new ArrayList<>(entries());
		// short ones first, so that the wide ones leave no gaps; within a mood when several are shown
		if (emoticons && (group() > 0 || !query.isBlank())) {
			List<String> sections = entries.stream().map(Entry::section).distinct().toList();
			entries.sort(java.util.Comparator.<Entry>comparingInt(e -> sections.indexOf(e.section())).thenComparingInt(e -> Math.min(4, (this.font.width(e.text()) + 5) / unit)));
		}
		for (Entry e : entries) {
			if (e.section() != null && !e.section().equals(section)) {
				if (x > 0) y += h;
				x = 0;
				section = e.section();
				cells.add(new Cell(null, null, section, 0, y, inner));
				y += 12;
			}
			int w = unit * Math.max(1, (this.font.width(e.text()) + 6 + unit - 1) / unit);
			if (x > 0 && x + w > inner) {
				x = 0;
				y += h;
			}
			cells.add(new Cell(e.text(), e.name(), null, x, y, Math.min(w, inner)));
			x += w;
		}
		contentH = cells.isEmpty() ? 0 : y + h;
		scroll = Math.max(0, Math.min(scroll, maxScroll()));
	}

	private int maxScroll() {
		return Math.max(0, contentH - areaH + 4);
	}

	private int maxListScroll() {
		return Math.max(0, groupNames().size() * ROW_H - areaH + 4);
	}

	// ---------------------------------------------------------------- layout

	@Override
	protected void init() {
		this.clearWidgets();
		int below = chat ? 18 : 12;
		layoutPanel(Math.min(364, this.width - 24), Math.min(250, this.height - below - (chat ? 4 : 12)));
		if (chat) {
			px = this.width - pw - 2;
			py = this.height - below - ph;
		}
		int closeW = 44;
		this.addRenderableWidget(new StyledButton(px + pw - closeW - 8, py + 5, closeW, 16, Component.literal("Close"), this::onClose).withTooltipText("Close (Esc)"));
		int tabX = px + 8 + LIST_W + 4;
		this.addRenderableWidget(new TabSwitch(tabX, py + 5, px + pw - closeW - 14 - tabX, 16, List.of(new TabSwitch.Tab("Symbols", "Symbols", COL_BLUE, "Emojis and symbols"),
			new TabSwitch.Tab("Emoticons", "Emoticons", COL_BLUE, "Faces made of several characters")), emoticons ? 1 : 0, i -> {
				emoticons = i == 1;
				scroll = listScroll = 0;
				this.init();
			}));

		EditBox search = new EditBox(this.font, px + 8, py + 26, pw - 16, 16, Component.literal("Search"));
		FormBuilder.hint(search, emoticons ? "Search a mood, e.g. happy, shrug, cat…" : "Search, e.g. sword, heart, arrow…");
		search.setValue(query);
		search.setResponder(v -> {
			query = v;
			scroll = 0;
			layoutCells();
		});
		this.addRenderableWidget(search);
		this.setInitialFocus(search);

		listX = px + 8;
		listY = py + 46;
		gridX = listX + LIST_W + 4;
		gridW = px + pw - 8 - gridX;
		areaH = py + ph - 18 - listY;
		// the chosen group is in view
		int chosenY = group() * ROW_H;
		listScroll = Math.max(Math.min(listScroll, chosenY), chosenY + ROW_H - areaH + 4);
		listScroll = Math.max(0, Math.min(listScroll, maxListScroll()));
		layoutCells();
	}

	@Override
	protected boolean dimsParent() {
		return !chat;
	}

	@Override
	protected void renderPanel(GuiGraphicsExtractor g) {
		StudioScreen.drawPanel(g, listX, listY, LIST_W, areaH, COL_BG_PANE);
		StudioScreen.drawPanel(g, gridX, listY, gridW, areaH, COL_BG_PANE);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(g, mouseX, mouseY, partialTick);
		renderGroups(g, mouseX, mouseY);
		hovered = cellAt(mouseX, mouseY);
		renderCells(g);

		int fy = py + ph - 13, fw = pw - 16;
		String hint = "Shift + click: keep open";
		int hintW = this.font.width(hint);
		g.text(this.font, hint, px + pw - 8 - hintW, fy, COL_MUTED);
		fw -= hintW + 10;
		if (hovered != null) {
			// an emoticon that was cut is shown whole
			boolean cut = !single(hovered.text()) && this.font.width(hovered.text()) > hovered.w() - 2;
			g.text(this.font, FormBuilder.cut(this.font, hovered.name(), fw), px + 8, fy, COL_TEXT);
			if (cut) g.setComponentTooltipForNextFrame(this.font, List.of(Component.literal(hovered.text())), mouseX, mouseY);
		} else if (!message.isEmpty()) {
			g.text(this.font, FormBuilder.cut(this.font, message, fw), px + 8, fy, failed ? COL_WARN : COL_OK);
		}
	}

	private void renderGroups(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		List<String> names = groupNames();
		int hover = groupAt(mouseX, mouseY);
		g.enableScissor(listX + 1, listY + 1, listX + LIST_W - 1, listY + areaH - 1);
		for (int i = 0; i < names.size(); i++) {
			int y = listY + 2 + i * ROW_H - (int) listScroll;
			boolean on = query.isBlank() && i == group();
			if (on || hover == i) g.fill(listX + 2, y, listX + LIST_W - 2, y + ROW_H, on ? 0xFF1D4ED8 : 0xFF1E293B);
			String icon = groupIcon(i);
			if (icon != null) g.centeredText(this.font, icon, listX + 10, y + 2, on ? 0xFFFFFFFF : COL_WARN);
			g.text(this.font, FormBuilder.cut(this.font, names.get(i), LIST_W - (icon == null ? 12 : 24)), listX + (icon == null ? 6 : 18), y + 2, on ? 0xFFFFFFFF : COL_LABEL);
		}
		g.disableScissor();
		ScrollPane.drawBar(g, listX + LIST_W - 5, listY + 2, listY + areaH - 2, listScroll, maxListScroll());
	}

	private void renderCells(GuiGraphicsExtractor g) {
		if (cells.isEmpty()) {
			String text = query.isBlank() ? "What you insert is kept here" : "Nothing found that the game can draw";
			g.centeredText(this.font, FormBuilder.cut(this.font, text, gridW - 10), gridX + gridW / 2, listY + areaH / 2 - 4, COL_MUTED);
			return;
		}
		g.enableScissor(gridX + 1, listY + 1, gridX + gridW - 1, listY + areaH - 1);
		for (Cell c : cells) {
			int x = gridX + 2 + c.x(), y = listY + 2 + c.y() - (int) scroll, h = c.line() != null ? 12 : emoticons ? 16 : CELL;
			if (y + h < listY || y > listY + areaH) continue;
			if (c.line() != null) {
				g.text(this.font, c.line(), x + 2, y + 2, COL_HEADING);
				continue;
			}
			g.fill(x, y, x + c.w() - 1, y + h - 1, c == hovered ? 0xFF2563EB : 0x331E293B);
			g.centeredText(this.font, FormBuilder.cut(this.font, c.text(), c.w() - 2), x + c.w() / 2, y + (h - 8) / 2, 0xFFFFFFFF);
		}
		g.disableScissor();
		ScrollPane.drawBar(g, gridX + gridW - 5, listY + 2, listY + areaH - 2, scroll, maxScroll());
	}

	// ---------------------------------------------------------------- input

	private boolean inGrid(double mx, double my) {
		return mx >= gridX && mx < gridX + gridW && my >= listY + 1 && my < listY + areaH - 1;
	}

	private int groupAt(double mx, double my) {
		if (mx < listX || mx >= listX + LIST_W || my < listY + 2 || my >= listY + areaH - 1) return -1;
		int i = (int) ((my - listY - 2 + (int) listScroll) / ROW_H);
		return i < groupNames().size() ? i : -1;
	}

	private Cell cellAt(double mx, double my) {
		if (!inGrid(mx, my)) return null;
		double x = mx - gridX - 2, y = my - listY - 2 + (int) scroll;
		int h = emoticons ? 16 : CELL;
		for (Cell c : cells) if (c.line() == null && x >= c.x() && x < c.x() + c.w() && y >= c.y() && y < c.y() + h) return c;
		return null;
	}

	private void insert(Cell cell, boolean stay) {
		String problem = insert.apply(cell.text());
		failed = problem != null;
		message = failed ? "⚠ " + problem : "Inserted " + cell.text();
		if (failed) return;
		List<String> recent = recent();
		recent.remove(cell.text());
		recent.addFirst(cell.text());
		while (recent.size() > RECENT) recent.removeLast();
		ModConfig.save();
		if (!stay) onClose();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			double mx = event.x(), my = event.y();
			int group = groupAt(mx, my);
			if (group >= 0) {
				chosen[emoticons ? 1 : 0] = group;
				query = "";
				scroll = 0;
				this.init();
				return true;
			}
			if (inGrid(mx, my) && mx >= gridX + gridW - 7 && maxScroll() > 0) {
				draggingBar = true;
				scrollTo(my);
				return true;
			}
			Cell cell = cellAt(mx, my);
			if (cell != null) {
				insert(cell, event.hasShiftDown());
				return true;
			}
			if (mx < px || mx >= px + pw || my < py || my >= py + ph) {
				onClose();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void scrollTo(double my) {
		scroll = Math.max(0, Math.min(maxScroll(), (my - listY - 10) / Math.max(1, areaH - 20) * maxScroll()));
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (!draggingBar) return super.mouseDragged(event, dx, dy);
		scrollTo(event.y());
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		draggingBar = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		if (inGrid(mx, my)) {
			scroll = Math.max(0, Math.min(maxScroll(), scroll - scrollY * 2 * CELL));
			return true;
		}
		if (groupAt(mx, my) >= 0) {
			listScroll = Math.max(0, Math.min(maxListScroll(), listScroll - scrollY * 2 * ROW_H));
			return true;
		}
		return super.mouseScrolled(mx, my, scrollX, scrollY);
	}

	/** Enter inserts the first one that was found. */
	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_RETURN && !query.isBlank()) {
			for (Cell c : cells) {
				if (c.line() != null) continue;
				insert(c, event.hasShiftDown());
				break;
			}
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		close.run();
	}
}
