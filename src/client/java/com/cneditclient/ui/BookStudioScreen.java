package com.cneditclient.ui;

import com.cneditclient.editor.FastMultiLineEditBox;
import com.cneditclient.editor.RegistrySearchList;
import com.google.gson.JsonElement;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.network.Filterable;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Studio for {@code written_book_content} (rich text pages, title, author, generation) and
 * {@code writable_book_content} (plain text pages of a book & quill).
 * <p>
 * Left: the page list (add, insert, duplicate, reorder, remove). Right: book properties (written books only)
 * and the editor of the selected page.
 * <p>
 * Limits enforced because the codec would reject the value otherwise: title ≤ 32 characters, generation 0 – 3,
 * written pages ≤ 32767 characters of JSON, writable pages ≤ 1024 characters and ≤ 100 pages.
 * The vanilla page count of 100 is only a hint for written books (their codec does not limit it).
 */
public class BookStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_WARN = 0xFFFBBF24;
	private static final int COL_ERROR = 0xFFF87171;
	private static final int COL_GREEN = 0xFF22C55E;
	private static final int COL_RED = 0xFFEF4444;
	private static final int COL_PAPER = 0xFFF3E9D2;
	private static final int ROW_H = 18;
	/** Width of the text area of a vanilla book page, used to wrap the preview like in-game. */
	private static final int BOOK_TEXT_W = 114;
	private static final int VANILLA_MAX_PAGES = 100;

	private static final String[] GENERATIONS = {"Original", "Copy of original", "Copy of a copy", "Tattered"};

	private final Screen parent;
	private final HolderLookup.Provider registries;
	private final boolean written;
	private final Consumer<WrittenBookContent> onSaveWritten;
	private final Consumer<WritableBookContent> onSaveWritable;

	private String bookTitle;
	private String author;
	private int generation;
	private boolean resolved;
	private final List<Filterable<Component>> writtenPages;
	private final List<Filterable<String>> writablePages;

	private int selected;
	private double listScroll = 0;

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listX, listY, listW, listH;
	private int previewX, previewY, previewW, previewH;
	private String validationError;

	private BookStudioScreen(Screen parent, HolderLookup.Provider registries, WrittenBookContent writtenInit, WritableBookContent writableInit,
							 Consumer<WrittenBookContent> onSaveWritten, Consumer<WritableBookContent> onSaveWritable) {
		super(Component.literal(writtenInit != null ? "Written Book Studio" : "Book & Quill Studio"));
		this.parent = parent;
		this.registries = registries;
		this.written = writtenInit != null;
		this.onSaveWritten = onSaveWritten;
		this.onSaveWritable = onSaveWritable;
		if (written) {
			this.bookTitle = writtenInit.title().raw();
			this.author = writtenInit.author();
			this.generation = Math.max(0, Math.min(WrittenBookContent.MAX_GENERATION, writtenInit.generation()));
			this.resolved = writtenInit.resolved();
			this.writtenPages = new ArrayList<>(writtenInit.pages());
			this.writablePages = new ArrayList<>();
		} else {
			this.bookTitle = "";
			this.author = "";
			this.generation = 0;
			this.resolved = false;
			this.writtenPages = new ArrayList<>();
			this.writablePages = new ArrayList<>(writableInit.pages());
		}
		this.selected = pageCount() == 0 ? -1 : 0;
	}

	/** Studio for {@code written_book_content}. {@code registries} may be null (used only for the page size check). */
	public static BookStudioScreen written(Screen parent, HolderLookup.Provider registries, WrittenBookContent initial, Consumer<WrittenBookContent> onSave) {
		return new BookStudioScreen(parent, registries, initial == null ? WrittenBookContent.EMPTY : initial, null, onSave, null);
	}

	/** Studio for {@code writable_book_content}. */
	public static BookStudioScreen writable(Screen parent, WritableBookContent initial, Consumer<WritableBookContent> onSave) {
		return new BookStudioScreen(parent, null, null, initial == null ? WritableBookContent.EMPTY : initial, null, onSave);
	}

	private int pageCount() {
		return written ? writtenPages.size() : writablePages.size();
	}

	private boolean hasSelection() {
		return selected >= 0 && selected < pageCount();
	}

	// ---------------------------------------------------------------- layout

	@Override
	protected void init() {
		this.clearWidgets();
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int contentY = panelY + 34;
		int contentH = panelH - 42;
		leftW = Math.max(150, Math.min(240, (int) (panelW * 0.36)));
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;
		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;
		previewW = 0;
		previewH = 0;

		validationError = validate();
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		StyledButton save = new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), this::save, COL_GREEN)
			.withTooltipText(validationError == null ? "Write the changes back to the item" : "Cannot save: " + validationError);
		save.active = validationError == null;
		this.addRenderableWidget(save);

		buildLeftPane();
		buildRightPane();
	}

	private String validate() {
		if (written) {
			if (bookTitle.length() > WrittenBookContent.TITLE_MAX_LENGTH) {
				return "the title is longer than " + WrittenBookContent.TITLE_MAX_LENGTH + " characters";
			}
			for (int i = 0; i < writtenPages.size(); i++) {
				if (jsonLength(writtenPages.get(i).raw()) > WrittenBookContent.PAGE_LENGTH) {
					return "page " + (i + 1) + " is larger than " + WrittenBookContent.PAGE_LENGTH + " characters of JSON";
				}
			}
		} else {
			if (writablePages.size() > WritableBookContent.MAX_PAGES) {
				return "a book & quill can hold at most " + WritableBookContent.MAX_PAGES + " pages";
			}
			for (int i = 0; i < writablePages.size(); i++) {
				if (writablePages.get(i).raw().length() > WritableBookContent.PAGE_EDIT_LENGTH) {
					return "page " + (i + 1) + " is longer than " + WritableBookContent.PAGE_EDIT_LENGTH + " characters";
				}
			}
		}
		return null;
	}

	private void save() {
		if (validate() != null) {
			this.init();
			return;
		}
		if (written && onSaveWritten != null) {
			onSaveWritten.accept(new WrittenBookContent(Filterable.passThrough(bookTitle), author, generation, List.copyOf(writtenPages), resolved));
		} else if (!written && onSaveWritable != null) {
			onSaveWritable.accept(new WritableBookContent(List.copyOf(writablePages)));
		}
		onClose();
	}

	// ---------------------------------------------------------------- left pane: page list

	private void buildLeftPane() {
		int x = leftX + 8;
		int w = leftW - 16;
		listX = x;
		listY = leftY + 22;
		listW = w;
		listH = Math.max(ROW_H * 2, leftY + leftH - listY - 52);

		boolean has = hasSelection();
		boolean full = !written && pageCount() >= WritableBookContent.MAX_PAGES;
		int by = listY + listH + 6;
		int third = (w - 8) / 3;
		int lastW = w - (third + 4) * 2;

		StyledButton add = new StyledButton(x, by, third, 18, Component.literal("+ Add"), () -> insertPage(pageCount(), false))
			.withTooltipText(full ? "A book & quill can hold at most " + WritableBookContent.MAX_PAGES + " pages" : "Append an empty page at the end");
		StyledButton insert = new StyledButton(x + third + 4, by, third, 18, Component.literal("Insert"), () -> insertPage(has ? selected : 0, false))
			.withTooltipText("Insert an empty page before the selected page");
		StyledButton dup = new StyledButton(x + (third + 4) * 2, by, lastW, 18, Component.literal("Duplicate"), () -> insertPage(selected + 1, true))
			.withTooltipText("Copy the selected page and insert the copy after it");
		add.active = !full;
		insert.active = !full;
		dup.active = !full && has;
		this.addRenderableWidget(add);
		this.addRenderableWidget(insert);
		this.addRenderableWidget(dup);

		int by2 = by + 22;
		StyledButton up = new StyledButton(x, by2, third, 18, Component.literal("▲ Up"), () -> move(-1)).withTooltipText("Move the selected page one position forward");
		StyledButton down = new StyledButton(x + third + 4, by2, third, 18, Component.literal("▼ Down"), () -> move(1)).withTooltipText("Move the selected page one position back");
		StyledButton remove = new StyledButton(x + (third + 4) * 2, by2, lastW, 18, Component.literal("Remove"), () -> {
			if (!hasSelection()) return;
			if (written) writtenPages.remove(selected);
			else writablePages.remove(selected);
			selected = Math.min(selected, pageCount() - 1);
			this.init();
		}, COL_RED).withTooltipText("Delete the selected page");
		up.active = has && selected > 0;
		down.active = has && selected < pageCount() - 1;
		remove.active = has;
		this.addRenderableWidget(up);
		this.addRenderableWidget(down);
		this.addRenderableWidget(remove);
	}

	private void insertPage(int index, boolean copySelected) {
		int at = Math.max(0, Math.min(index, pageCount()));
		if (!written && pageCount() >= WritableBookContent.MAX_PAGES) return;
		if (written) {
			writtenPages.add(at, copySelected && hasSelection() ? writtenPages.get(selected) : Filterable.passThrough(Component.empty()));
		} else {
			writablePages.add(at, copySelected && hasSelection() ? writablePages.get(selected) : Filterable.passThrough(""));
		}
		selected = at;
		ensureVisible();
		this.init();
	}

	private void move(int delta) {
		int target = selected + delta;
		if (!hasSelection() || target < 0 || target >= pageCount()) return;
		if (written) writtenPages.add(target, writtenPages.remove(selected));
		else writablePages.add(target, writablePages.remove(selected));
		selected = target;
		ensureVisible();
		this.init();
	}

	private void ensureVisible() {
		int top = selected * ROW_H;
		if (top < listScroll) listScroll = top;
		if (listH > 0 && top + ROW_H > listScroll + listH - 2) listScroll = top + ROW_H - (listH - 2);
	}

	// ---------------------------------------------------------------- right pane: properties + page editor

	private int rightScroll = 0;
	private int rightScrollFor = -1;
	private ScrollPane rightPane;
	private Consumer<net.minecraft.client.gui.components.AbstractWidget> rightAdd = this::addRenderableWidget;
	private FastMultiLineEditBox pageBox;

	private void buildRightPane() {
		if (rightScrollFor != selected) {
			rightScroll = 0;
			rightScrollFor = selected;
		}
		pageBox = null;
		rightPane = new ScrollPane(rightX, rightY, rightW, rightH);
		rightAdd = rightPane.adder(this::addRenderableWidget);
		int end = buildRightPaneContent();
		int clamped = rightPane.finish(end, rightScroll, v -> { rightScroll = v; this.init(); });
		if (clamped != rightScroll) {
			rightScroll = clamped;
			this.init();
		}
	}

	/** Builds the right pane (shifted by {@link #rightScroll}) and returns the y where its content ends. */
	private int buildRightPaneContent() {
		int x = rightX + 8;
		int w = rightW - 16;
		int y = rightY + 8 - rightScroll;
		// Fill-to-bottom elements are sized against the unscrolled pane so scrolling does not change their height.
		int paneBottom = rightY + rightH - rightScroll;

		if (written) {
			rightAdd.accept(new TextLabel(x, y, w, 12, Component.literal("Book"), FormBuilder.COL_HEADING));
			y += 14;
			int half = (w - 8) / 2;
			FormBuilder a = new FormBuilder(this.font, rightAdd, x, y, half);
			FormBuilder b = new FormBuilder(this.font, rightAdd, x + half + 8, y, w - half - 8);
			a.text("Title", "Shown on the item and the book cover. Max " + WrittenBookContent.TITLE_MAX_LENGTH
					+ " characters (vanilla signing allows " + WrittenBookContent.TITLE_LENGTH + ").",
				bookTitle, "Book title", WrittenBookContent.TITLE_MAX_LENGTH, t -> bookTitle = t);
			a.text("Author", "Shown as \"by <author>\" in the tooltip.", author, "Author name", 256, t -> author = t);
			// Title and author are plain strings: Text Studio writes colors/bold as legacy § codes
			int sbw = (half - 4) / 2;
			rightAdd.accept(new StyledButton(x, a.y(), sbw, 18, Component.literal("✎ Title…"), () -> Minecraft.getInstance().gui.setScreen(
				TextStudioScreen.forPlainString(this, bookTitle, TextCapabilities.plainString("Book title", false), t -> bookTitle = t)), 0xFF38BDF8)
				.withTooltipText("Format the title in Text Studio (colors, bold … saved as section-sign codes; they count towards the "
					+ WrittenBookContent.TITLE_MAX_LENGTH + " characters)"));
			rightAdd.accept(new StyledButton(x + sbw + 4, a.y(), half - sbw - 4, 18, Component.literal("✎ Author…"), () -> Minecraft.getInstance().gui.setScreen(
				TextStudioScreen.forPlainString(this, author, TextCapabilities.plainString("Book author", false), t -> author = t)), 0xFF38BDF8)
				.withTooltipText("Format the author in Text Studio (colors, bold … saved as section-sign codes)"));
			a.gap(22);
			b.dropdown("Generation", "Copy tier shown in the tooltip. Tattered and copies of copies cannot be copied further.",
				generationEntries(), String.valueOf(generation), GENERATIONS[generation], false, e -> {
					try {
						generation = Math.max(0, Math.min(WrittenBookContent.MAX_GENERATION, Integer.parseInt(e.id())));
					} catch (NumberFormatException ignored) {
					}
				});
			b.toggle("Resolved", "ON = page text is shown as stored. OFF = selectors, scores and NBT text components are "
				+ "resolved for the first player who opens the book.", resolved, v -> resolved = v);
			y = Math.max(a.y(), b.y()) + 2;
		}

		FormBuilder form = new FormBuilder(this.font, rightAdd, x, y, w);
		if (!hasSelection()) {
			form.heading("Pages");
			form.note(pageCount() == 0 ? "This book has no pages yet. Use \"+ Add\" on the left to create one." : "Select a page on the left.");
			return form.y();
		}
		form.heading("Page " + (selected + 1) + " of " + pageCount());

		if (written) {
			Component page = writtenPages.get(selected).raw();
			int idx = selected;
			int clearW = 60;
			StyledButton edit = new StyledButton(x, form.y(), w - clearW - 4, 20, Component.literal("✎ Edit page in Text Studio…"), () -> {
				String mm = RichTextDocument.itemComponentToMiniMessage(page);
				Minecraft.getInstance().gui.setScreen(new TextStudioScreen(this, mm, TextCapabilities.BOOK_PAGE, c -> {
					if (idx >= 0 && idx < writtenPages.size()) {
						writtenPages.set(idx, Filterable.passThrough(c));
					}
				}).withPreview(TextPreview.bookPage()));
			}, 0xFF38BDF8).withTooltipText("Open the rich text editor (colours, styles, click and hover events) for this page");
			rightAdd.accept(edit);
			rightAdd.accept(new StyledButton(x + w - clearW, form.y(), clearW, 20, Component.literal("Clear"), () -> {
				writtenPages.set(idx, Filterable.passThrough(Component.empty()));
				this.init();
			}, COL_RED).withTooltipText("Remove all text from this page"));
			form.gap(24);
			int len = jsonLength(page);
			String plain = page.getString();
			String info = plain.length() + " characters · " + (len < 0 ? "?" : len) + " / " + WrittenBookContent.PAGE_LENGTH + " JSON";
			form.dynamicNote(() -> Component.literal(info));
			form.note("Preview (wrapped at book width):");
			previewX = x;
			previewY = form.y();
			previewW = Math.min(w, BOOK_TEXT_W + 16);
			previewH = Math.max(30, paneBottom - previewY - 8);
			return previewY + previewH;
		} else {
			int idx = selected;
			String text = writablePages.get(selected).raw();
			int[] count = {text.length()};
			form.dynamicNote(() -> Component.literal(count[0] + " / " + WritableBookContent.PAGE_EDIT_LENGTH + " characters (hard limit of the component)"));
			int boxY = form.y();
			int boxH = Math.max(40, paneBottom - boxY - 8);
			FastMultiLineEditBox box = FastMultiLineEditBox.create(this.font, x, boxY, w, boxH,
				Component.literal("Type the page text…"), Component.literal("Page " + (idx + 1)));
			box.setCharacterLimit(WritableBookContent.PAGE_EDIT_LENGTH);
			box.setValue(text);
			box.setValueListener(s -> {
				count[0] = s.length();
				if (idx >= 0 && idx < writablePages.size()) {
					writablePages.set(idx, Filterable.passThrough(s));
				}
			});
			box.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
				"Plain page text. Vanilla's book editor only shows what fits on the page, but up to "
					+ WritableBookContent.PAGE_EDIT_LENGTH + " characters are stored.")));
			rightAdd.accept(box);
			pageBox = box;
			return boxY + boxH;
		}
	}

	private static List<RegistrySearchList.Entry> generationEntries() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (int i = 0; i < GENERATIONS.length; i++) {
			out.add(RegistrySearchList.Entry.of(String.valueOf(i), GENERATIONS[i] + "  (generation " + i + ")"));
		}
		return out;
	}

	/** Length of the page encoded as JSON (the codec rejects pages above {@link WrittenBookContent#PAGE_LENGTH}); -1 if unknown. */
	private int jsonLength(Component c) {
		try {
			DataResult<JsonElement> res = registries != null
				? ComponentSerialization.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), c)
				: ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, c);
			if (res.result().isEmpty()) return -1;
			JsonElement json = res.result().get();
			if (!GsonHelper.encodesLongerThan(json, WrittenBookContent.PAGE_LENGTH)) {
				return json.toString().length();
			}
			return Math.max(WrittenBookContent.PAGE_LENGTH + 1, json.toString().length());
		} catch (Exception e) {
			return -1;
		}
	}

	private static String firstLine(String s) {
		String t = s.replace('\n', ' ').strip();
		return t.isEmpty() ? "(empty)" : t;
	}

	// ---------------------------------------------------------------- rendering & input

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER);
		graphics.text(this.font, this.getTitle().getString(), panelX + 10, panelY + 13, COL_TEXT);
		if (validationError != null) {
			int tx = panelX + 10 + this.font.width(this.getTitle().getString()) + 12;
			int maxW = panelX + panelW - 70 - 98 - 8 - tx;
			if (maxW > 30) {
				graphics.text(this.font, this.font.plainSubstrByWidth("✗ " + validationError, maxW), tx, panelY + 13, COL_ERROR);
			}
		}
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE);
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE);

		String header = "Pages (" + pageCount() + ")";
		graphics.text(this.font, header, leftX + 8, leftY + 9, FormBuilder.COL_HEADING);
		if (written && pageCount() > VANILLA_MAX_PAGES) {
			graphics.text(this.font, "> " + VANILLA_MAX_PAGES + " (vanilla max)", leftX + 12 + this.font.width(header), leftY + 9, COL_WARN);
		} else if (!written) {
			graphics.text(this.font, "max " + WritableBookContent.MAX_PAGES, leftX + 12 + this.font.width(header), leftY + 9, COL_MUTED);
		}
		renderPageList(graphics, mouseX, mouseY);
		if (written && hasSelection() && previewW > 0 && rightPane != null) {
			rightPane.enableScissor(graphics);
			renderPreview(graphics);
			graphics.disableScissor();
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}
	}

	private void renderPageList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.fill(listX, listY, listX + listW, listY + listH, 0x66000000);
		graphics.outline(listX, listY, listW, listH, COL_BORDER);
		int n = pageCount();
		if (n == 0) {
			graphics.text(this.font, "No pages.", listX + 6, listY + 6, COL_MUTED);
			return;
		}
		int maxScroll = Math.max(0, n * ROW_H - (listH - 2));
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		graphics.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
		int numW = this.font.width(n + ".") + 6;
		for (int i = 0; i < n; i++) {
			int ry = listY + 1 + i * ROW_H - (int) listScroll;
			if (ry + ROW_H < listY || ry > listY + listH) continue;
			boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_H && mouseY >= listY && mouseY < listY + listH;
			int bg = i == selected ? 0x772563EB : hov ? 0x44334155 : 0;
			if (bg != 0) graphics.fill(listX + 1, ry, listX + listW - 1, ry + ROW_H, bg);
			boolean over = written && i >= VANILLA_MAX_PAGES;
			graphics.text(this.font, (i + 1) + ".", listX + 5, ry + 5, over ? COL_WARN : COL_MUTED);
			String text = firstLine(written ? writtenPages.get(i).raw().getString() : writablePages.get(i).raw());
			graphics.text(this.font, this.font.plainSubstrByWidth(text, listW - numW - 10), listX + 5 + numW, ry + 5,
				"(empty)".equals(text) ? 0xFF64748B : COL_TEXT);
		}
		graphics.disableScissor();
	}

	private void renderPreview(GuiGraphicsExtractor graphics) {
		graphics.fill(previewX, previewY, previewX + previewW, previewY + previewH, COL_PAPER);
		graphics.outline(previewX, previewY, previewW, previewH, 0xFF8B6B3E);
		Component page = writtenPages.get(selected).raw();
		graphics.enableScissor(previewX + 1, previewY + 1, previewX + previewW - 1, previewY + previewH - 1);
		graphics.textWithWordWrap(this.font, page, previewX + 8, previewY + 6, Math.min(BOOK_TEXT_W, previewW - 12), 0xFF000000, false);
		graphics.disableScissor();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			double mx = event.x();
			double my = event.y();
			if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
				int idx = (int) ((my - listY - 1 + listScroll) / ROW_H);
				if (idx >= 0 && idx < pageCount()) {
					selected = idx;
					this.init();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			int maxScroll = Math.max(0, pageCount() * ROW_H - (listH - 2));
			listScroll = Math.max(0, Math.min(maxScroll, listScroll - scrollY * ROW_H));
			return true;
		}
		if (pageBox != null && pageBox.visible && pageBox.isMouseOver(mouseX, mouseY)
			&& super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
			return true;
		}
		if (rightPane != null && rightPane.contains(mouseX, mouseY) && rightPane.maxScroll() > 0) {
			int next = rightPane.scrollBy(rightScroll, scrollY);
			if (next != rightScroll) {
				rightScroll = next;
				this.init();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	private static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg) {
		g.fill(x, y, x + w, y + h, bg);
		g.outline(x, y, w, h, COL_BORDER);
	}
}
