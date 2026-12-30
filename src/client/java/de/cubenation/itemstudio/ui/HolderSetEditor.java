package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Reusable editor for a {@link HolderSet} of one registry, rendered into any screen or editor pane.
 * <p>
 * Two modes: <b>Tag</b> (the set is a single tag such as {@code #mineable/pickaxe}) or <b>List</b> (explicit entries,
 * each with a × remove button and a picker for several entries).
 *
 * @param <T> registry element type
 */
public final class HolderSetEditor<T> {
	private static final int COL_TEXT = 0xFFE2E8F0;

	private final ResourceKey<? extends Registry<T>> registryKey;
	private final String noun;
	private UnaryOperator<List<RegistrySearchList.Entry>> entryFilter = UnaryOperator.identity(), tagFilter = UnaryOperator.identity();

	/**
	 * @param registryKey registry the set refers to (e.g. {@code Registries.BLOCK})
	 * @param noun        singular, lower-case name shown in labels ("block", "damage type", ...)
	 */
	public HolderSetEditor(ResourceKey<? extends Registry<T>> registryKey, String noun) {
		this.registryKey = registryKey;
		this.noun = noun;
	}

	/** Changes the offered entries and tags, e.g. to those that make sense for a component; others can still be typed. */
	public HolderSetEditor<T> offering(UnaryOperator<List<RegistrySearchList.Entry>> entries, UnaryOperator<List<RegistrySearchList.Entry>> tags) {
		this.entryFilter = entries;
		this.tagFilter = tags;
		return this;
	}

	/**
	 * Adds the editor widgets. The surrounding area has to scroll.
	 *
	 * @param add      widget sink (e.g. {@code this::addRenderableWidget} or {@code ctx.addWidget()})
	 * @param onChange receives every new set
	 * @param rebuild  re-creates the surrounding widgets (called after every change)
	 * @return the y below the editor
	 */
	public int build(Font font, Consumer<AbstractWidget> add, HolderLookup.Provider registries, int x, int y, int w,
					 HolderSet<T> current, Consumer<HolderSet<T>> onChange, Runnable rebuild) {
		boolean tagMode = current.unwrapKey().isPresent();
		String plural = noun + "s";

		// --- a ready-made group or an own list
		int bw = (w - 4) / 2;
		String tag = current.unwrapKey().map(t -> "#" + Choices.shortId(t.location().toString())).orElse("");
		StyledButton tagBtn = FormBuilder.dropdownButton(font, x, y, bw, noun + " tag", tagFilter.apply(tagEntries(registries)),
			current.unwrapKey().map(t -> "#" + t.location()).orElse(""), tagMode ? tag : "Use a Tag…", true, e -> {
				Optional<HolderSet<T>> set = resolveTag(registries, e.id());
				if (set.isPresent()) {
					onChange.accept(set.get());
					rebuild.run();
				}
			});
		tagBtn.setHighlighted(tagMode);
		tagBtn.withTooltipText((tagMode ? tag + "\n" : "") + "A tag is a ready-made group of " + plural + " from the game or a datapack. "
			+ (tagMode ? "Click to use another one." : "Picking one replaces your list."));
		add.accept(tagBtn);
		StyledButton listBtn = new StyledButton(x + bw + 4, y, w - bw - 4, 18, Component.literal(tagMode ? "Edit as List" : "Own List"), () -> {
			if (current.unwrapKey().isEmpty()) return;
			onChange.accept(HolderSet.direct(current.stream().toList()));
			rebuild.run();
		}, COL_ACCENT).setHighlighted(!tagMode);
		listBtn.withTooltipText(tagMode
			? "Copies the " + plural + " of the tag into a list of your own that you can change"
			: "You choose every " + noun + " yourself");
		add.accept(listBtn);
		y += 22;

		if (tagMode) {
			List<String> names = current.stream().map(HolderSetEditor::displayName).toList();
			String members = names.isEmpty() ? "(tag is empty or unknown to the client)" : names.size() + " " + (names.size() == 1 ? noun : plural) + ": " + Choices.members(names, 100);
			return new FormBuilder(font, add, x, y, w).note(members).y();
		}

		// --- list mode
		List<Holder<T>> list = new ArrayList<>(current.stream().toList());
		int half = (w - 4) / 2;
		add.accept(FormBuilder.severalDropdown(font, x, y, half, "Choose " + plural, entryFilter.apply(entries(registries)), "Choose " + plural + "…",
			list.stream().filter(e -> e.unwrapKey().isPresent()).map(Choices::id).toList(), id -> resolve(registries, id).isPresent(), ids -> {
				onChange.accept(HolderSet.direct(Several.merge(list, e -> e.unwrapKey().isPresent() ? Choices.id(e) : "", ids, id -> resolve(registries, id).orElse(null))));
				rebuild.run();
			}).withTooltipText("Choose any number of " + plural + " for the list"));
		StyledButton clear = new StyledButton(x + half + 4, y, w - half - 4, 18, Component.literal("Clear list"), () -> {
			onChange.accept(HolderSet.direct(List.of()));
			rebuild.run();
		}, COL_ERROR).withTooltipText("Remove every " + noun + " from the list");
		clear.active = !list.isEmpty();
		add.accept(clear);
		y += 22;

		if (list.isEmpty()) {
			add.accept(new TextLabel(x, y, w, 12, Component.literal("(empty — matches no " + noun + ")"), COL_MUTED));
			return y + 14;
		}

		int cols = w >= 260 && list.size() > 1 ? 2 : 1;
		int colW = (w - (cols - 1) * 8) / cols;
		int screenH = Minecraft.getInstance().getWindow().getGuiScaledHeight();
		for (int i = 0; i < list.size(); i++) {
			int idx = i;
			int cx = x + i % cols * (colW + 8);
			int cy = y + i / cols * 20;
			// the list can have hundreds of rows, most of them scrolled out of view
			if (cy < -20 || cy > screenH) continue;
			Holder<T> h = list.get(i);
			TextLabel label = new TextLabel(cx + 4, cy, colW - 30, 18, Component.literal("• " + displayName(h)), COL_TEXT);
			label.setTooltip(Tooltip.create(Component.literal(Choices.id(h))));
			add.accept(label);
			add.accept(new StyledButton(cx + colW - 22, cy, 22, 18, Component.literal("×"), () -> {
				List<Holder<T>> next = new ArrayList<>(list);
				next.remove(idx);
				onChange.accept(HolderSet.direct(next));
				rebuild.run();
			}, COL_ERROR).withTooltipText("Remove " + displayName(h) + " from the list"));
		}
		y += (list.size() + cols - 1) / cols * 20;
		// tells the area how far the list goes, also if its last rows were left out
		add.accept(new TextLabel(x, y - 1, 1, 1, Component.empty(), 0));
		return y;
	}

	// ---------------------------------------------------------------- options & resolution

	/** Dropdown options for single entries (items and blocks with icons). */
	public List<RegistrySearchList.Entry> entries(HolderLookup.Provider registries) {
		if (Registries.ITEM.equals(registryKey)) return Choices.items();
		if (Registries.BLOCK.equals(registryKey)) return Choices.blocks();
		if (Registries.ENTITY_TYPE.equals(registryKey)) {
			return EntityDataStudioScreen.entityTypeEntries();
		}
		return Choices.registry(registries, registryKey);
	}

	public List<RegistrySearchList.Entry> tagEntries(HolderLookup.Provider registries) {
		return Choices.tags(registries, registryKey);
	}

	public Optional<Holder<T>> resolve(HolderLookup.Provider registries, String rawId) {
		Identifier id = Identifier.tryParse(rawId.startsWith("#") ? rawId.substring(1) : rawId);
		if (id == null || registries == null) return Optional.empty();
		return registries.lookup(registryKey).flatMap(l -> l.get(ResourceKey.create(registryKey, id))).map(r -> (Holder<T>) r);
	}

	public Optional<HolderSet<T>> resolveTag(HolderLookup.Provider registries, String rawId) {
		Identifier id = Identifier.tryParse(rawId.startsWith("#") ? rawId.substring(1) : rawId);
		if (id == null || registries == null) return Optional.empty();
		TagKey<T> tag = TagKey.create(registryKey, id);
		return registries.lookup(registryKey).flatMap(l -> l.get(tag)).map(n -> (HolderSet<T>) n);
	}

	// ---------------------------------------------------------------- display helpers

	public static String displayName(Holder<?> h) {
		return Choices.name(h);
	}

	/** One-line description: "#tag" or "a, b, c" (truncated after {@code max} names). */
	public static String describe(HolderSet<?> set, int max) {
		if (set.unwrapKey().isPresent()) {
			return "#" + Choices.shortId(set.unwrapKey().get().location().toString());
		}
		List<String> names = set.stream().map(HolderSetEditor::displayName).toList();
		if (names.isEmpty()) return "(none)";
		if (names.size() <= max) return String.join(", ", names);
		return String.join(", ", names.subList(0, max)) + " +" + (names.size() - max) + " more";
	}
}
