package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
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

/**
 * Reusable editor for a {@link HolderSet} of one registry, rendered into any screen or editor pane.
 * <p>
 * Two modes: <b>Tag</b> (the set is a single tag such as {@code #mineable/pickaxe}) or <b>List</b> (explicit entries,
 * each with a × remove button and a "+ Add" dropdown). Long lists are paged. One instance per edited field keeps the
 * current page across rebuilds.
 *
 * @param <T> registry element type
 */
public final class HolderSetEditor<T> {
	private static final int COL_TEXT = 0xFFE2E8F0;
	private static final int COL_RED = 0xFFF87171;
	private static final int COL_ACCENT = 0xFF38BDF8;

	private final ResourceKey<? extends Registry<T>> registryKey;
	private final String noun;
	private int page;

	/**
	 * @param registryKey registry the set refers to (e.g. {@code Registries.BLOCK})
	 * @param noun        singular, lower-case name shown in labels ("block", "damage type", ...)
	 */
	public HolderSetEditor(ResourceKey<? extends Registry<T>> registryKey, String noun) {
		this.registryKey = registryKey;
		this.noun = noun;
	}

	public void resetPage() {
		page = 0;
	}

	/**
	 * Adds the editor widgets.
	 *
	 * @param add      widget sink (e.g. {@code this::addRenderableWidget} or {@code ctx.addWidget()})
	 * @param maxY     lowest y the editor may use; list rows beyond it are paged
	 * @param onChange receives every new set
	 * @param rebuild  re-creates the surrounding widgets (called after every change)
	 * @return the y below the editor
	 */
	public int build(Font font, Consumer<AbstractWidget> add, HolderLookup.Provider registries, int x, int y, int w, int maxY,
					 HolderSet<T> current, Consumer<HolderSet<T>> onChange, Runnable rebuild) {
		boolean tagMode = current.unwrapKey().isPresent();
		String plural = noun + "s";

		// --- mode row
		int labelW = Math.min(44, w / 5);
		add.accept(new TextLabel(x, y, labelW, 18, Component.literal("Mode"), FormBuilder.COL_LABEL));
		int bw = (w - labelW - 4 - 4) / 2;
		int bx = x + labelW + 4;
		StyledButton tagBtn = FormBuilder.dropdownButton(font, bx, y, bw, noun + " tag", tagEntries(registries),
			current.unwrapKey().map(t -> "#" + t.location()).orElse(""), "Tag", true, e -> {
				Optional<HolderSet<T>> set = resolveTag(registries, e.id());
				if (set.isPresent()) {
					page = 0;
					onChange.accept(set.get());
					rebuild.run();
				}
			});
		tagBtn.setHighlighted(tagMode);
		tagBtn.withTooltipText("Use one tag: a named group of " + plural + " defined by the game or a datapack (e.g. #logs). "
			+ "Picking a tag replaces the current list.");
		add.accept(tagBtn);
		StyledButton listBtn = new StyledButton(bx + bw + 4, y, w - labelW - 4 - bw - 4, 18, Component.literal("List"), () -> {
			if (current.unwrapKey().isEmpty()) return;
			page = 0;
			onChange.accept(HolderSet.direct(current.stream().toList()));
			rebuild.run();
		}, COL_ACCENT).setHighlighted(!tagMode);
		listBtn.withTooltipText(tagMode
			? "Switch to an explicit list. The " + plural + " currently in the tag are copied into the list so you can edit them."
			: "Explicit list of individual " + plural + " (current mode)");
		add.accept(listBtn);
		y += 22;

		if (tagMode) {
			add.accept(new TextLabel(x, y, w, 12, Component.literal("Tag: #" + Choices.shortId(current.unwrapKey().get().location().toString())), COL_TEXT));
			y += 12;
			List<String> names = current.stream().map(HolderSetEditor::displayName).toList();
			String members = names.isEmpty() ? "(tag is empty or unknown to the client)" : names.size() + " " + plural + ": " + String.join(", ", names);
			for (var line : font.split(Component.literal(members), w)) {
				if (y + 10 > maxY) break;
				StringBuilder sb = new StringBuilder();
				line.accept((idx, style, cp) -> {
					sb.appendCodePoint(cp);
					return true;
				});
				add.accept(new TextLabel(x, y, w, 10, Component.literal(sb.toString()), FormBuilder.COL_MUTED));
				y += 10;
			}
			return y + 4;
		}

		// --- list mode
		List<Holder<T>> list = new ArrayList<>(current.stream().toList());
		int half = (w - 4) / 2;
		add.accept(FormBuilder.actionDropdown(font, x, y, half, noun, entries(registries), "+ Add " + noun, true, e -> {
			Optional<Holder<T>> h = resolve(registries, e.id());
			if (h.isEmpty()) return;
			List<Holder<T>> next = new ArrayList<>(list);
			if (!next.contains(h.get())) next.add(h.get());
			onChange.accept(HolderSet.direct(next));
			rebuild.run();
		}).withTooltipText("Add one " + noun + " to the list"));
		StyledButton clear = new StyledButton(x + half + 4, y, w - half - 4, 18, Component.literal("Clear list"), () -> {
			page = 0;
			onChange.accept(HolderSet.direct(List.of()));
			rebuild.run();
		}, COL_RED).withTooltipText("Remove every " + noun + " from the list");
		clear.active = !list.isEmpty();
		add.accept(clear);
		y += 22;

		if (list.isEmpty()) {
			add.accept(new TextLabel(x, y, w, 12, Component.literal("(empty — matches no " + noun + ")"), FormBuilder.COL_MUTED));
			return y + 14;
		}

		int rowH = 20;
		int perPage = Math.max(1, (maxY - y - 22) / rowH);
		boolean paged = list.size() > perPage;
		if (!paged) perPage = list.size();
		int pages = (list.size() + perPage - 1) / perPage;
		page = Math.max(0, Math.min(page, pages - 1));
		int start = page * perPage;
		int end = Math.min(list.size(), start + perPage);
		for (int i = start; i < end; i++) {
			int idx = i;
			Holder<T> h = list.get(i);
			TextLabel label = new TextLabel(x + 4, y, w - 30, 18, Component.literal("• " + displayName(h)), COL_TEXT);
			label.setTooltip(Tooltip.create(Component.literal(Choices.id(h))));
			add.accept(label);
			add.accept(new StyledButton(x + w - 22, y, 22, 18, Component.literal("×"), () -> {
				List<Holder<T>> next = new ArrayList<>(list);
				next.remove(idx);
				onChange.accept(HolderSet.direct(next));
				rebuild.run();
			}, COL_RED).withTooltipText("Remove " + displayName(h) + " from the list"));
			y += rowH;
		}
		if (paged) {
			StyledButton prev = new StyledButton(x, y, 22, 18, Component.literal("◀"), () -> {
				page--;
				rebuild.run();
			}).withTooltipText("Previous page");
			prev.active = page > 0;
			StyledButton nextBtn = new StyledButton(x + w - 22, y, 22, 18, Component.literal("▶"), () -> {
				page++;
				rebuild.run();
			}).withTooltipText("Next page");
			nextBtn.active = page < pages - 1;
			add.accept(prev);
			add.accept(nextBtn);
			add.accept(new TextLabel(x + 28, y, w - 56, 18,
				Component.literal("Page " + (page + 1) + "/" + pages + " · " + list.size() + " " + plural), FormBuilder.COL_MUTED));
			y += 22;
		}
		return y;
	}

	// ---------------------------------------------------------------- options & resolution

	/** Dropdown options for single entries (items and blocks with icons). */
	public List<RegistrySearchList.Entry> entries(HolderLookup.Provider registries) {
		if (Registries.ITEM.equals(registryKey)) return Choices.items();
		if (Registries.BLOCK.equals(registryKey)) return Choices.blocks();
		if (Registries.ENTITY_TYPE.equals(registryKey)) {
			List<RegistrySearchList.Entry> out = new ArrayList<>();
			for (Identifier id : BuiltInRegistries.ENTITY_TYPE.keySet()) {
				out.add(RegistrySearchList.Entry.of(id.toString(), BuiltInRegistries.ENTITY_TYPE.getValue(id).getDescription().getString()));
			}
			out.sort((a, b) -> a.displayName().compareToIgnoreCase(b.displayName()));
			return out;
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
		Object v;
		try {
			v = h.value();
		} catch (RuntimeException e) {
			return Choices.shortId(h);
		}
		if (v instanceof Block b) return b.getName().getString();
		if (v instanceof Item i) return new ItemStack(i).getHoverName().getString();
		if (v instanceof EntityType<?> t) return t.getDescription().getString();
		String id = Choices.id(h);
		return id.isEmpty() ? "custom" : Choices.pretty(id);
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
