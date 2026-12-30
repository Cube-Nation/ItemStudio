package de.cubenation.itemstudio.ui;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Sounds in components as one text for pickers and forms: the id, and behind an "@" the range in blocks if one is set
 * ("minecraft:entity.cat.ambient@8"). Sounds of resource packs and sounds with a range are written into the item as
 * {@code {sound_id, range}} instead of the plain id.
 */
public final class Sounds {
	private Sounds() {
	}

	/** Sound options for components where the server sends the sound, so that a range works; {@code noneId} null = no "None" option. */
	public static Choices.SoundList ranged(String noneId, String noneName) {
		Choices.SoundList out = new Choices.SoundList();
		if (noneId != null) out.add(de.cubenation.itemstudio.editor.RegistrySearchList.Entry.of(noneId, noneName));
		out.addAll(Choices.sounds());
		out.ranged = true;
		return out;
	}

	public static String id(SoundEvent sound) {
		return withRange(sound.location().toString(), sound.fixedRange().orElse(null));
	}

	/** The value of a sound field in NBT. */
	public static String id(Tag tag, String fallback) {
		if (tag instanceof StringTag s) return s.value();
		if (tag instanceof CompoundTag c && c.contains("sound_id")) return withRange(c.getStringOr("sound_id", ""), c.contains("range") ? c.getFloatOr("range", 16) : null);
		return fallback;
	}

	public static String withRange(String id, Float range) {
		return range == null ? plain(id) : plain(id) + "@" + FormBuilder.fmt(range, false);
	}

	/** Without the range. */
	public static String plain(String id) {
		int at = id.indexOf('@');
		return at < 0 ? id : id.substring(0, at);
	}

	/** Null if none is set. */
	public static Float range(String id) {
		int at = id.indexOf('@');
		return at < 0 ? null : parseRange(id.substring(at + 1));
	}

	/** Null if this isn't a range. */
	public static Float parseRange(String text) {
		try {
			float range = Float.parseFloat(text.trim().replace(',', '.'));
			return range >= 0 && range <= 100_000 ? range : null;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** Null if the id is no valid one. */
	public static Holder<SoundEvent> holder(String id) {
		Identifier sound = Identifier.tryParse(plain(id));
		if (sound == null) return null;
		Float range = range(id);
		if (range != null) return Holder.direct(SoundEvent.createFixedRangeEvent(sound, range));
		return BuiltInRegistries.SOUND_EVENT.get(sound).map(r -> (Holder<SoundEvent>) r)
			.orElseGet(() -> Holder.direct(SoundEvent.createVariableRangeEvent(sound)));
	}

	public static Tag tag(String id) {
		Holder<SoundEvent> sound = holder(id);
		if (sound == null || sound.unwrapKey().isPresent()) return StringTag.valueOf(id);
		CompoundTag out = new CompoundTag();
		out.putString("sound_id", plain(id));
		Float range = range(id);
		if (range != null) out.putFloat("range", range);
		return out;
	}

	public static String label(String id) {
		Float range = range(id);
		return Choices.shortId(plain(id)) + (range == null ? "" : " (" + FormBuilder.fmt(range, false) + " blocks)");
	}
}
