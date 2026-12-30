package de.cubenation.itemstudio.entity;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * The entity data being edited plus the defaults of its type. Keys may be paths ("VillagerData.level"). Only values
 * that differ from the defaults are stored, so the item's data stays small and spawn-time randomness (variants, gear)
 * is kept for everything left unset.
 */
public final class EntityEdit {
	private final CompoundTag data;
	private final EntityProbe probe;
	private final HolderLookup.Provider registries;
	private final ItemStack item;

	public EntityEdit(CompoundTag data, EntityProbe probe, HolderLookup.Provider registries) {
		this(data, probe, registries, ItemStack.EMPTY);
	}

	/** @param item the item with the data; its other components change the entity as well */
	public EntityEdit(CompoundTag data, EntityProbe probe, HolderLookup.Provider registries, ItemStack item) {
		this.data = data;
		this.probe = probe;
		this.registries = registries;
		this.item = item;
	}

	/** The same entity with other data. */
	public EntityEdit with(CompoundTag other) {
		return new EntityEdit(other, probe, registries, item);
	}

	/** The entity with the data and the components of the item, or null. */
	public Entity preview() {
		return probe.preview(data, item);
	}

	public CompoundTag data() {
		return data;
	}

	public EntityProbe probe() {
		return probe;
	}

	public HolderLookup.Provider registries() {
		return registries;
	}

	/** The value the item sets, or null. */
	public Tag stored(String path) {
		return get(data, path);
	}

	private CompoundTag itemData;

	/** The value the entity gets from the other components of the item (villager/variant …) as long as the data sets none, or null. */
	public Tag fromItem(String path) {
		if (item.isEmpty()) return null;
		if (itemData == null) itemData = probe.savedWith(item);
		Tag value = get(itemData, path);
		return value == null || value.equals(get(probe.defaults(), path)) ? null : value;
	}

	/** Short id of the component that {@link #fromItem} comes from, or "components" if several belong together. */
	public String itemSource(String path) {
		Tag value = fromItem(path);
		String source = null;
		for (var component : item.getComponents()) {
			if (!de.cubenation.itemstudio.editor.ItemLimits.changesEntity(component.type(), item)) continue;
			net.minecraft.world.item.ItemStack without = item.copy();
			without.remove(component.type());
			if (java.util.Objects.equals(get(probe.savedWith(without), path), value)) continue;
			if (source != null) return "components";
			source = de.cubenation.itemstudio.ComponentCodecHelper.getShortComponentId(component.type());
		}
		return source == null ? "components" : source;
	}

	/** The option of a list that stores nothing, so the value of the item stays; its note names the component. */
	public de.cubenation.itemstudio.editor.RegistrySearchList.Entry keepOption(String path, String valueName) {
		String name = "Keep from item: " + valueName;
		return new de.cubenation.itemstudio.editor.RegistrySearchList.Entry("", name, net.minecraft.world.item.ItemStack.EMPTY, 0,
			name.toLowerCase(java.util.Locale.ROOT), itemSource(path));
	}

	/** The value the entity will have: the item's value, else the default. */
	public Tag effective(String path) {
		Tag t = get(data, path);
		return t != null ? t : get(probe.defaults(), path);
	}

	public boolean has(String path) {
		return get(data, path) != null;
	}

	/** Stores the value; a value equal to the default is removed instead. */
	public void set(String path, Tag value) {
		if (value == null || value.equals(get(probe.defaults(), path))) {
			remove(path);
		} else {
			put(path, value);
		}
	}

	/** Stores the value even if it equals the default (for values the game randomizes on spawn). */
	public void put(String path, Tag value) {
		String[] parts = path.split("\\.");
		CompoundTag c = data;
		for (int i = 0; i < parts.length - 1; i++) {
			CompoundTag next;
			if (c.get(parts[i]) instanceof CompoundTag existing) {
				next = existing;
			} else {
				next = new CompoundTag();
				c.put(parts[i], next);
			}
			c = next;
		}
		c.put(parts[parts.length - 1], value);
	}

	public void remove(String path) {
		String[] parts = path.split("\\.");
		CompoundTag c = data;
		CompoundTag[] chain = new CompoundTag[parts.length];
		for (int i = 0; i < parts.length - 1; i++) {
			chain[i] = c;
			if (!(c.get(parts[i]) instanceof CompoundTag next)) return;
			c = next;
		}
		c.remove(parts[parts.length - 1]);
		// drop compounds that became empty on the way
		for (int i = parts.length - 2; i >= 0; i--) {
			if (chain[i].get(parts[i]) instanceof CompoundTag sub && sub.isEmpty()) chain[i].remove(parts[i]);
			else break;
		}
	}

	private static Tag get(CompoundTag root, String path) {
		Tag t = root;
		for (String part : path.split("\\.")) {
			if (!(t instanceof CompoundTag c)) return null;
			t = c.get(part);
		}
		return t;
	}
}
