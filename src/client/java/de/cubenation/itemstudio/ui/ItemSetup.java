package de.cubenation.itemstudio.ui;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * One tile of the "Make item" menu: a goal (e.g. "Edible") that writes every component the behaviour needs in one go.
 * <p>
 * Lifecycle: {@link #load} reads the current item (or picks defaults), {@link #build} adds the form rows (state lives in
 * fields of the setup), {@link #apply} writes the result onto a copy of the item. {@code apply} is also used for the
 * live preview, so it must not have side effects besides changing the given stack.
 */
public abstract class ItemSetup {
	public final String name;
	public final String group;
	public final String description;
	public final String iconItem;

	protected ItemSetup(String name, String group, String description, String iconItem) {
		this.name = name;
		this.group = group;
		this.description = description;
		this.iconItem = iconItem;
	}

	/** True if the item already has this behaviour; the tile then reads "Edit" and the form loads its values. */
	public abstract boolean isPresent(ItemStack stack);

	/** True if this is what the item is about (food, armor, a sword, ...): the tile then moves up to "For this item". */
	public boolean isKindOf(ItemStack stack) {
		return false;
	}

	/** Initializes the form state from the item (edit) or from sensible defaults (new). */
	public abstract void load(ItemStack stack, HolderLookup.Provider registries);

	/** Adds the form rows. */
	public abstract void build(FormBuilder form, SetupContext ctx);

	/**
	 * Writes the components onto {@code stack}.
	 *
	 * @throws IllegalArgumentException with a readable message if the input cannot be written
	 */
	public abstract void apply(ItemStack stack, HolderLookup.Provider registries);

	/** The component this setup is named after, which does nothing without others; null if there is none. */
	public DataComponentType<?> mainComponent() {
		return null;
	}

	/** What {@link #mainComponent} still needs on this item to work, e.g. "needs equippable"; null if it works. */
	public String missing(ItemStack stack) {
		return null;
	}

	/** Components that work together in this setup: on an item that is one, their editors link to it. */
	public List<DataComponentType<?>> linkedComponents() {
		return List.of();
	}

	/** True if the editor of this component links here although the item is none of the linked setups yet. */
	public boolean suggestedBy(DataComponentType<?> type) {
		return false;
	}

	/** Item-specific tiles ("For this item") show only for items this returns true for. */
	public boolean appliesTo(ItemStack stack) {
		return true;
	}

	/** Non-null: the tile opens this component's editor in the inspector instead of a setup form. */
	public DataComponentType<?> opensComponent() {
		return null;
	}

	/** Optional caveat shown at the top of the form (null = none). */
	public String note() {
		return null;
	}
}
