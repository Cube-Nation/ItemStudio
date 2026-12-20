package de.cubenation.itemstudio.entity;

import de.cubenation.itemstudio.ui.FormBuilder;
import net.minecraft.core.Registry;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * One editable entry of entity data: where it is shown ({@code section}), the NBT key (may be a path), which entity
 * types it applies to and how it is edited. The studio renders every applicable field, so supporting another value
 * is one line in {@link EntityFields}.
 */
public record EntityField(String section, String key, String label, String tooltip, Predicate<EntityProbe> applies,
						  Kind kind, Object arg, double min, double max) {

	public enum Kind {
		/** byte 0/1 */
		TOGGLE,
		INT, SHORT, BYTE, FLOAT,
		/** fixed values, {@code arg} = Supplier of {@link Choice}s; "Default" removes the key */
		CHOICE,
		/** id of a registry entry, {@code arg} = registry key; "Default" removes the key */
		REGISTRY,
		/** text component, edited in Text Studio */
		TEXT,
		/** {@code arg} = {@link Custom} */
		CUSTOM
	}

	/** One value of a CHOICE field: what is shown and the exact tag that is stored. */
	public record Choice(String label, Tag tag) {
	}

	/** Builds its own rows for values that don't map to one simple widget. */
	public interface Custom {
		void build(FormBuilder form, EntityEdit edit, Runnable changed, Runnable rebuild);
	}

	@SuppressWarnings("unchecked")
	public List<Choice> choices() {
		return ((Supplier<List<Choice>>) arg).get();
	}

	@SuppressWarnings("unchecked")
	public ResourceKey<? extends Registry<?>> registry() {
		return (ResourceKey<? extends Registry<?>>) arg;
	}

	public Custom custom() {
		return (Custom) arg;
	}
}
