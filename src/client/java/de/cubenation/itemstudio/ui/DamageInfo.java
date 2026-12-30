package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.locale.Language;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageScaling;
import net.minecraft.world.damagesource.DamageType;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** What a damage type changes about a hit, read from its tags, so it is also right for types of datapacks. */
public final class DamageInfo {
	private DamageInfo() {
	}

	/** Short, the most important first, e.g. "ignores armor and shields, no knockback". */
	public static String effects(Holder<DamageType> type) {
		List<String> ignored = new ArrayList<>();
		if (type.is(DamageTypeTags.BYPASSES_ARMOR)) ignored.add("armor");
		if (type.is(DamageTypeTags.BYPASSES_SHIELD)) ignored.add("shields");
		boolean all = type.is(DamageTypeTags.BYPASSES_EFFECTS);
		if (all || type.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)) ignored.add("Protection");
		if (all || type.is(DamageTypeTags.BYPASSES_RESISTANCE)) ignored.add("Resistance");
		if (type.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) ignored.add("Totems");
		List<String> out = new ArrayList<>();
		if (type.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) out.add("hurts even in Creative");
		if (!ignored.isEmpty()) {
			String last = ignored.removeLast();
			out.add("ignores " + (ignored.isEmpty() ? "" : String.join(", ", ignored) + " and ") + last);
		}
		if (type.is(DamageTypeTags.BYPASSES_COOLDOWN)) out.add("no pause between hits");
		if (type.is(DamageTypeTags.IS_FIRE)) out.add("no damage with Fire Resistance");
		if (type.is(DamageTypeTags.IS_FREEZING)) out.add("5× against Blazes, Magma Cubes and Striders");
		if (type.is(DamageTypeTags.IS_EXPLOSION)) out.add("Blast Protection helps");
		if (type.is(DamageTypeTags.IS_PROJECTILE)) out.add("Projectile Protection helps");
		if (type.is(DamageTypeTags.IS_FALL)) out.add("Feather Falling helps");
		if (type.is(DamageTypeTags.DAMAGES_HELMET)) out.add("25% less with a helmet");
		if (type.is(DamageTypeTags.WITCH_RESISTANT_TO)) out.add("85% less on Witches");
		if (type.is(DamageTypeTags.IS_DROWNING)) out.add("Withers are immune");
		if (type.is(DamageTypeTags.NO_ANGER)) out.add("mobs don't get angry");
		if (type.value().scaling() == DamageScaling.ALWAYS) out.add("depends on difficulty");
		if (type.is(DamageTypeTags.NO_KNOCKBACK)) out.add("no knockback");
		return out.isEmpty() ? "normal damage" : String.join(", ", out);
	}

	/** The effects as a sentence. */
	public static String sentence(Holder<DamageType> type) {
		String effects = effects(type);
		return Character.toUpperCase(effects.charAt(0)) + effects.substring(1) + ".";
	}

	/** What sets a damage type apart beside armor, shields and knockback. @param effect what it means for a hit */
	public record Special(String name, String effect, Predicate<Holder<DamageType>> has) {
		private Special(String name, String effect, TagKey<DamageType> tag) {
			this(name, effect, t -> t.is(tag));
		}
	}

	/** The rarest and strongest first: a table cell may only have room for one. */
	public static final List<Special> SPECIALS = List.of(
		new Special("Ignores Totems", "also hurts in Creative", DamageTypeTags.BYPASSES_INVULNERABILITY),
		new Special("Ignores Protection", "the enchantments don't help",
			t -> t.is(DamageTypeTags.BYPASSES_ENCHANTMENTS) || t.is(DamageTypeTags.BYPASSES_EFFECTS)),
		new Special("Ignores Resistance", "the effect doesn't help",
			t -> t.is(DamageTypeTags.BYPASSES_RESISTANCE) || t.is(DamageTypeTags.BYPASSES_EFFECTS)),
		new Special("No hit delay", "every hit counts, however fast", DamageTypeTags.BYPASSES_COOLDOWN),
		new Special("No revenge", "mobs don't get angry", DamageTypeTags.NO_ANGER),
		new Special("Fire", "none with Fire Resistance", DamageTypeTags.IS_FIRE),
		new Special("Cold", "5× on Blazes, Magma Cubes, Striders", DamageTypeTags.IS_FREEZING),
		new Special("Explosion", "Blast Protection helps", DamageTypeTags.IS_EXPLOSION),
		new Special("Projectile", "Projectile Protection helps", DamageTypeTags.IS_PROJECTILE),
		new Special("Fall", "Feather Falling helps", DamageTypeTags.IS_FALL),
		new Special("Drowning", "Withers are immune", DamageTypeTags.IS_DROWNING),
		new Special("Weak on helmets", "25% less, wears the helmet", DamageTypeTags.DAMAGES_HELMET),
		new Special("Weak on Witches", "85% less", DamageTypeTags.WITCH_RESISTANT_TO),
		new Special("By difficulty", "more on Hard, less on Easy", t -> t.value().scaling() == DamageScaling.ALWAYS));

	public static List<Special> specials(Holder<DamageType> type) {
		return SPECIALS.stream().filter(s -> s.has().test(type)).toList();
	}

	/** The message in chat when the player kills someone with it. */
	public static String deathMessage(DamageType type) {
		return Component.translatable("death.attack." + type.msgId(), "Steve", Minecraft.getInstance().getUser().getName()).getString();
	}

	/**
	 * With a custom name on the weapon the game looks for a message that names it, but has none for damage that usually
	 * comes without a weapon, and shows the bare key. @return that key, or null if there is a message
	 */
	public static String missingMessage(DamageType type, ItemStack weapon) {
		String key = "death.attack." + type.msgId() + ".item";
		return weapon.has(DataComponents.CUSTOM_NAME) && !Language.getInstance().has(key) ? key : null;
	}
}
