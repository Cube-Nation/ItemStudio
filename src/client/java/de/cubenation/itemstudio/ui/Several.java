package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** Any number of options chosen in a picker: a click only marks an option, "Apply" hands over all of them. */
public final class Several {
	/** A picker that can also choose several options. */
	public interface Picker {
		Screen several(Several several);
	}

	private final Set<String> chosen;
	private final Consumer<Set<String>> onApply;
	/** Which typed ids are fine; null = nothing can be typed. */
	private final Predicate<String> typed;
	/** The list has single entries and tags: only one of the kinds can be used, and only one tag. */
	private final boolean oneTag;
	private String problem;

	/** @param chosen ids that are marked at first; the ids are handed over in this order, new ones at the end */
	public Several(List<RegistrySearchList.Entry> options, Collection<String> chosen, Predicate<String> typed, Consumer<Set<String>> onApply) {
		this.chosen = new LinkedHashSet<>(chosen);
		this.typed = typed;
		this.onApply = onApply;
		long tags = options.stream().filter(e -> e.id().startsWith("#")).count();
		this.oneTag = tags > 0 && tags < options.size();
	}

	public boolean has(String id) {
		return chosen.contains(id);
	}

	public void toggle(String id) {
		problem = null;
		if (!chosen.remove(id)) add(id);
	}

	/** Adds an id that was typed; an unknown one is only reported in {@link #status}. */
	public void type(String id) {
		problem = typed != null && typed.test(id) ? null : "unknown: " + id;
		if (problem == null) add(id);
	}

	private void add(String id) {
		if (oneTag) chosen.removeIf(other -> id.startsWith("#") || other.startsWith("#"));
		chosen.add(id);
	}

	public void clear() {
		problem = null;
		chosen.clear();
	}

	public void apply() {
		onApply.accept(chosen);
	}

	/** For beside the title. */
	public String status() {
		return problem != null ? problem : "choose any number · " + chosen.size() + " chosen";
	}

	/**
	 * The list after choosing: what is still chosen stays as it is, with all its settings, and new ids are added at the end.
	 *
	 * @param id   id of an element as in the picker; empty for one that isn't among the options, it always stays
	 * @param make a new element, or null if the id doesn't exist
	 */
	public static <T> List<T> merge(List<T> old, Function<T, String> id, Set<String> chosen, Function<String, T> make) {
		List<T> out = new ArrayList<>();
		Set<String> present = new LinkedHashSet<>();
		for (T element : old) {
			String key = id.apply(element);
			if (key.isEmpty() || chosen.contains(key)) out.add(element);
			present.add(key);
		}
		for (String key : chosen) {
			T made = present.contains(key) ? null : make.apply(key);
			if (made != null) out.add(made);
		}
		return out;
	}
}
