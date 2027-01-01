package de.cubenation.itemstudio;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Internal clipboard for "Copy / Paste components". It keeps the components as plain data (NBT by component id)
 * and builds the real values again on paste.
 * <p>
 * Keeping the live values would be wrong: many of them hold registry entries (enchantments, effects, trim patterns, …)
 * that belong to the registries of the server the player was on. After a switch to another server, for example on a
 * Velocity network, such an entry is not part of the new registries, and sending the item makes the client fail while
 * it encodes the packet and disconnect.
 */
public final class ComponentClipboard {
	private static final Map<Identifier, Tag> VALUES = new LinkedHashMap<>();
	private static final Set<Identifier> REMOVED = new LinkedHashSet<>();

	private ComponentClipboard() {
	}

	public static boolean isEmpty() {
		return VALUES.isEmpty() && REMOVED.isEmpty();
	}

	public static int size() {
		return VALUES.size() + REMOVED.size();
	}

	/** Stores the patch; components that cannot be written as data are skipped (and named in the result). */
	public static List<String> copy(DataComponentPatch patch, HolderLookup.Provider registries) {
		VALUES.clear();
		REMOVED.clear();
		java.util.ArrayList<String> skipped = new java.util.ArrayList<>();
		DataComponentPatch.SplitResult split = patch.split();
		for (TypedDataComponent<?> typed : split.added()) {
			if (ComponentCodecHelper.isInternal(typed.type())) continue;
			Identifier id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(typed.type());
			var encoded = ComponentCodecHelper.encodeToNbt(typed.type(), typed.value(), registries);
			if (id != null && encoded.result().isPresent()) {
				VALUES.put(id, encoded.result().get());
			} else {
				skipped.add(ComponentCodecHelper.getShortComponentId(typed.type()));
			}
		}
		for (DataComponentType<?> type : split.removed()) {
			Identifier id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
			if (id != null && !ComponentCodecHelper.isInternal(type)) REMOVED.add(id);
		}
		return skipped;
	}

	/**
	 * Builds the patch for the registries of the current server. A component whose data this server does not accept
	 * (an enchantment it doesn't have, …) is left out and added to {@code failed} with the reason.
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static DataComponentPatch toPatch(HolderLookup.Provider registries, List<String> failed) {
		DataComponentPatch.Builder builder = DataComponentPatch.builder();
		for (Map.Entry<Identifier, Tag> e : VALUES.entrySet()) {
			DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(e.getKey()).orElse(null);
			if (type == null) {
				failed.add(e.getKey().getPath() + ": unknown component");
				continue;
			}
			var decoded = ComponentCodecHelper.decodeFromSnbt(type, e.getValue().toString(), registries);
			if (decoded.result().isPresent()) {
				builder.set((DataComponentType) type, decoded.result().get());
			} else {
				failed.add(ComponentCodecHelper.getShortComponentId(type) + ": "
					+ ComponentCodecHelper.shortError(decoded.error().map(err -> err.message()).orElse(null)));
			}
		}
		for (Identifier id : REMOVED) {
			BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(id).ifPresent(builder::remove);
		}
		return builder.build();
	}
}
