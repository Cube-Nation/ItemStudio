package de.cubenation.itemstudio.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * The pages of a book while Text Studio edits them: every page that was opened keeps its own document (with its undo
 * history), and nothing reaches the book before {@link #store}.
 */
final class BookPages {
	private static final class Page {
		RichTextDocument doc;
		/** The text as it was opened, to leave unchanged pages alone. */
		String before = "";

		boolean changed() {
			return doc != null && !doc.toMiniMessage().equals(before);
		}
	}

	private final List<Page> pages = new ArrayList<>();
	private final int inBook;
	private final int max;
	private final IntFunction<RichTextDocument> load;
	private final BiConsumer<Integer, RichTextDocument> store;
	private final IntConsumer onTurn;
	private int index;

	/**
	 * @param max    most pages the book can hold
	 * @param load   the document of a page of the book
	 * @param store  receives the changed pages in order; an index equal to the page count adds a page
	 * @param onTurn told the page that is open, also after storing
	 */
	BookPages(int index, int count, int max, IntFunction<RichTextDocument> load, BiConsumer<Integer, RichTextDocument> store, IntConsumer onTurn) {
		for (int i = 0; i < count; i++) pages.add(new Page());
		this.index = index;
		this.inBook = count;
		this.max = max;
		this.load = load;
		this.store = store;
		this.onTurn = onTurn;
	}

	int index() {
		return index;
	}

	int count() {
		return pages.size();
	}

	boolean canAdd() {
		return pages.size() < max;
	}

	/** Opens a page; the index after the last page adds one. Null if there is no such page. */
	RichTextDocument open(int target) {
		if (target < 0 || target > pages.size() || target == pages.size() && !canAdd()) return null;
		if (target == pages.size()) pages.add(new Page());
		Page page = pages.get(target);
		if (page.doc == null) {
			page.doc = target < inBook ? load.apply(target) : RichTextDocument.ofLegacy("");
			page.before = page.doc.toMiniMessage();
		}
		index = target;
		onTurn.accept(target);
		return page.doc;
	}

	/** Changed pages other than the open one. */
	int changedElsewhere() {
		int n = 0;
		for (int i = 0; i < pages.size(); i++) if (i != index && pages.get(i).changed()) n++;
		return n;
	}

	/** Hands over the changed pages. Added pages that stayed empty at the end are left out. */
	void store() {
		int end = pages.size();
		while (end > inBook && !pages.get(end - 1).changed()) end--;
		for (int i = 0; i < end; i++) {
			if (i >= inBook || pages.get(i).changed()) store.accept(i, pages.get(i).doc);
		}
		onTurn.accept(index);
	}
}
