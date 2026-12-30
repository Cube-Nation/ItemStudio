package de.cubenation.itemstudio;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** How well a name fits what was typed: the same order in every search, so that "lock" finds {@code lock} before {@code block_state}. */
public final class SearchRank {
	/** Nothing fits. */
	public static final int NONE = 100;

	private SearchRank() {
	}

	/** @return 0 = the name itself, 1 = it starts like this, 2 = one of its words does, 3 = somewhere inside, {@link #NONE} = not at all; the best of all names */
	public static int of(String query, String... names) {
		String q = plain(query);
		int best = NONE;
		for (String name : names) best = Math.min(best, one(q, plain(name)));
		return best;
	}

	/** What a search found, best first. Equally good ones keep their order, and so does everything without a query. */
	public static <T> List<T> bestFirst(List<T> found, String query, Function<T, String[]> names) {
		if (query.isBlank()) return found;
		record Ranked<T>(T element, int rank) {
		}
		return found.stream().map(e -> new Ranked<>(e, of(query, names.apply(e)))).sorted(Comparator.comparingInt(Ranked::rank)).map(Ranked::element).toList();
	}

	private static int one(String q, String name) {
		int at = name.indexOf(q);
		if (at < 0) return NONE;
		if (at == 0) return name.length() == q.length() ? 0 : 1;
		for (; at >= 0; at = name.indexOf(q, at + 1)) if (!Character.isLetterOrDigit(name.charAt(at - 1))) return 2;
		return 3;
	}

	/** Ids can be typed with spaces, too. */
	public static String plain(String s) {
		return s.trim().toLowerCase(Locale.ROOT).replace('_', ' ');
	}
}
