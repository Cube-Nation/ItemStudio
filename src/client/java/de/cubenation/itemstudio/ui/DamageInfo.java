package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.locale.Language;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageScaling;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** What a damage type changes about a hit, read from its tags, so it is also right for types of datapacks. */
public final class DamageInfo {
	private DamageInfo() {
	}

	// ---------------------------------------------------------------- damage_resistant

	/** All damage that reaches dropped items (checked in the game code); everything else only hits living entities. */
	private static final Set<ResourceKey<DamageType>> HURTS_DROPPED_ITEMS = Set.of(DamageTypes.IN_FIRE, DamageTypes.ON_FIRE, DamageTypes.LAVA, DamageTypes.CACTUS,
		DamageTypes.LIGHTNING_BOLT, DamageTypes.EXPLOSION, DamageTypes.PLAYER_EXPLOSION, DamageTypes.BAD_RESPAWN_POINT);
	/** The vanilla tags that make sense for damage_resistant, the most useful first. */
	private static final List<TagKey<DamageType>> DROPPED_TAGS = List.of(DamageTypeTags.IS_FIRE, DamageTypeTags.IS_EXPLOSION, DamageTypeTags.IS_LIGHTNING);
	private static final List<TagKey<DamageType>> WORN_TAGS = List.of(DamageTypeTags.IS_PROJECTILE, DamageTypeTags.IS_PLAYER_ATTACK, DamageTypeTags.DAMAGES_HELMET);

	private static boolean hurtsDropped(Holder<DamageType> type) {
		return type.unwrapKey().map(HURTS_DROPPED_ITEMS::contains).orElse(false);
	}

	private static boolean wearsDownArmor(Holder<DamageType> type) {
		return !type.is(DamageTypeTags.BYPASSES_ARMOR) || type.is(DamageTypeTags.DAMAGES_HELMET);
	}

	/** True for items that lose durability when their wearer is hit: only for those the damage to armor matters. */
	public static boolean isArmor(ItemStack stack) {
		var equippable = stack.get(DataComponents.EQUIPPABLE);
		return equippable != null && equippable.damageOnHurt() && stack.isDamageableItem();
	}

	/**
	 * Only the tags that do something in damage_resistant. The other vanilla tags are about something else (e.g. #panic_causes) or never
	 * touch items (e.g. #is_drowning). Tags of datapacks stay.
	 */
	public static List<RegistrySearchList.Entry> resistanceTags(List<RegistrySearchList.Entry> tags, boolean armor) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (TagKey<DamageType> tag : armor ? Stream.concat(DROPPED_TAGS.stream(), WORN_TAGS.stream()).toList() : DROPPED_TAGS) {
			tags.stream().filter(e -> e.id().equals("#" + tag.location())).findFirst().ifPresent(out::add);
		}
		tags.stream().filter(e -> !e.id().startsWith("#minecraft:")).forEach(out::add);
		return out;
	}

	/** Only the damage types that do something in damage_resistant. Types of datapacks stay, as they can be used for anything. */
	public static List<RegistrySearchList.Entry> resistanceTypes(List<RegistrySearchList.Entry> types, boolean armor) {
		if (!(types instanceof DamagePickerScreen.DamageList list)) return types;
		return list.only(type -> hurtsDropped(type) || armor && wearsDownArmor(type) || type.unwrapKey().map(k -> !k.identifier().getNamespace().equals("minecraft")).orElse(true),
			!armor ? List.of() : List.of(
				new DamagePickerScreen.Trait("Destroys dropped", "Only types that destroy the item when it lies on the ground", DamageInfo::hurtsDropped),
				new DamagePickerScreen.Trait("Wears down armor", "Only types that cost worn armor durability", DamageInfo::wearsDownArmor)));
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
