package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.ConsumableStudioScreen;
import de.cubenation.itemstudio.ui.EquippableStudioScreen;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.HelpText;
import de.cubenation.itemstudio.ui.StyledButton;
import de.cubenation.itemstudio.ui.TextLabel;
import de.cubenation.itemstudio.ui.EntityPreview;
import de.cubenation.itemstudio.ui.TrimPickerScreen;
import de.cubenation.itemstudio.ui.WornArmor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.AdventureModePredicate;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.DeathProtection;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.component.UseCooldown;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.SequencedSet;

/**
 * Second-generation editor modules built on {@link FormBuilder}: every value has a visible label and a tooltip,
 * choices are dropdowns instead of cycle buttons, and complex components are read-only here with their
 * editing moved into a dedicated studio.
 */
public final class StudioModules {
	private StudioModules() {
	}

	/** Specific modules; checked before the legacy modules. */
	public static List<ComponentEditorModule> primary() {
		return List.of(
			new FoodModule(),
			new ConsumableModule(),
			new DeathProtectionModule(),
			new EquippableModule(),
			new TrimModule(),
			new WeaponModule(),
			new AttackRangeModule(),
			new UseCooldownModule(),
			new UseEffectsModule(),
			new SwingAnimationModule(),
			new TooltipDisplayModule(),
			new AdventurePredicateModule()
		);
	}

	/** Value-type based fallbacks; checked after every specific module. */
	public static List<ComponentEditorModule> generic() {
		return List.of(
			new FloatModule(),
			new HolderModule(),
			new EnumModule()
		);
	}

	// ------------------------------------------------------------------ food

	private static final class FoodModule implements ComponentEditorModule {
		private int nutrition;
		private float saturation;
		private boolean canAlwaysEat;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.FOOD;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			FoodProperties cur = ctx.currentValue() instanceof FoodProperties f ? f : new FoodProperties(4, 2.4f, false);
			nutrition = cur.nutrition();
			saturation = cur.saturation();
			canAlwaysEat = cur.canAlwaysEat();
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading("Food values");
			Runnable[] showLevel = new Runnable[1];
			form.number("Nutrition", "Hunger points restored (1 drumstick = 2). Bread: 5, steak: 8, golden carrot: 6.",
				nutrition, 0, Integer.MAX_VALUE, 1, true, v -> {
					nutrition = (int) v;
					emit(ctx);
					showLevel[0].run();
				});
			form.number("Saturation", "Hidden saturation points restored. Vanilla: nutrition × modifier × 2 (bread 6.0, steak 12.8).",
				saturation, 0, 1000, 0.5, false, v -> {
					saturation = (float) v;
					emit(ctx);
					showLevel[0].run();
				});
			showLevel[0] = form.presets("Saturation level", "How filling it is for its nutrition, as vanilla foods have it. Sets the saturation above.", levels(),
				() -> currentLevel() instanceof RegistrySearchList.Entry now ? now.id() : "",
				e -> ctx.commitAndRebuild(new FoodProperties(nutrition, saturationAt(e), canAlwaysEat)));
			form.toggle("Can always eat", "Can be eaten even when the hunger bar is full (like golden apples).", canAlwaysEat, v -> {
				canAlwaysEat = v;
				emit(ctx);
			});
			form.gap(6);
			form.note("Eating time, animation, sound and effects (e.g. regeneration on eat) are set in the 'consumable' component.");
		}

		/** How filling a food is, as the game names it; saturation = nutrition × modifier × 2. */
		private static List<RegistrySearchList.Entry> levels() {
			return List.of(level("Poor", 0.1f, "rotten flesh, cookie"), level("Low", 0.3f, "apple, melon"), level("Normal", 0.6f, "bread, baked potato"),
				level("Good", 0.8f, "steak, porkchop"), level("Max", 1f, "above every meat"), level("Supernatural", 1.2f, "golden carrot, golden apple"));
		}

		private static RegistrySearchList.Entry level(String name, float modifier, String examples) {
			return new RegistrySearchList.Entry(Float.toString(modifier), name + " (×" + modifier + ")", net.minecraft.world.item.ItemStack.EMPTY, 0,
				(name + " " + modifier + " " + examples).toLowerCase(java.util.Locale.ROOT), examples);
		}

		private float saturationAt(RegistrySearchList.Entry level) {
			return Math.round(nutrition * Float.parseFloat(level.id()) * 2f * 10f) / 10f;
		}

		/** The level the numbers have now, or null. */
		private RegistrySearchList.Entry currentLevel() {
			if (nutrition == 0) return null;
			for (RegistrySearchList.Entry level : levels()) if (Math.abs(saturationAt(level) - saturation) < 0.051f) return level;
			return null;
		}

		private void emit(EditorContext ctx) {
			ctx.onValueChanged().accept(new FoodProperties(nutrition, saturation, canAlwaysEat));
		}
	}

	// ------------------------------------------------------------------ consumable / death protection

	private static final class ConsumableModule extends SummaryModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.CONSUMABLE;
		}

		private static Consumable value(EditorContext ctx) {
			return ctx.currentValue() instanceof Consumable c ? c
				: new Consumable(Consumable.DEFAULT_CONSUME_SECONDS, ItemUseAnimation.EAT, SoundEvents.GENERIC_EAT, true, List.of());
		}

		@Override
		protected List<Component> summarize(EditorContext ctx) {
			Consumable c = value(ctx);
			List<Component> out = new ArrayList<>();
			out.add(kv("Consume seconds", FormBuilder.fmt(c.consumeSeconds(), false) + " s"));
			out.add(kv("Animation", Choices.pretty(c.animation().getSerializedName())));
			out.add(kv("Sound", Choices.shortId(c.sound())));
			out.add(kv("Consume particles", c.hasConsumeParticles() ? "on" : "off"));
			out.add(kv("Effects", c.onConsumeEffects().isEmpty() ? "none" : String.valueOf(c.onConsumeEffects().size())));
			addEffectLines(out, c.onConsumeEffects());
			return out;
		}

		@Override
		protected String studioLabel() {
			return "Open Consumable Studio…";
		}

		@Override
		protected String studioTooltip() {
			return "Edit consume time, animation, sound, particles and all effects (status effects, clear, teleport, sound)";
		}

		@Override
		protected void openStudio(EditorContext ctx) {
			Minecraft.getInstance().gui.setScreen(new ConsumableStudioScreen(currentScreen(), value(ctx), ctx.onValueChanged()::accept));
		}
	}

	private static void addEffectLines(List<Component> out, List<ConsumeEffect> effects) {
		int n = 1;
		for (ConsumeEffect e : effects) {
			out.add(Component.literal("  " + n++ + ". " + ConsumableStudioScreen.summary(e)).withStyle(ChatFormatting.AQUA));
		}
	}

	private static final class DeathProtectionModule extends SummaryModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.DEATH_PROTECTION;
		}

		private static DeathProtection value(EditorContext ctx) {
			return ctx.currentValue() instanceof DeathProtection d ? d : new DeathProtection(List.of());
		}

		@Override
		protected List<Component> summarize(EditorContext ctx) {
			List<Component> out = new ArrayList<>();
			out.add(Component.literal("Prevents death once (like a Totem of Undying) and then runs:").withStyle(ChatFormatting.GRAY));
			List<ConsumeEffect> effects = value(ctx).deathEffects();
			if (effects.isEmpty()) {
				out.add(Component.literal("  (no effects)").withStyle(ChatFormatting.DARK_GRAY));
			}
			addEffectLines(out, effects);
			return out;
		}

		@Override
		protected String studioLabel() {
			return "Open Death Protection Studio…";
		}

		@Override
		protected String studioTooltip() {
			return "Edit the effects applied when this item saves its holder from death";
		}

		@Override
		protected void openStudio(EditorContext ctx) {
			Minecraft.getInstance().gui.setScreen(ConsumableStudioScreen.forEffects(currentScreen(), "Death Protection Studio",
				value(ctx).deathEffects(), list -> ctx.onValueChanged().accept(new DeathProtection(list))));
		}
	}

	// ------------------------------------------------------------------ equippable

	private static final class EquippableModule extends SummaryModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.EQUIPPABLE;
		}

		private static Equippable value(EditorContext ctx) {
			return ctx.currentValue() instanceof Equippable e ? e : Equippable.builder(EquipmentSlot.HEAD).build();
		}

		@Override
		protected List<Component> summarize(EditorContext ctx) {
			Equippable e = value(ctx);
			List<Component> out = new ArrayList<>();
			out.add(kv("Slot", Choices.pretty(e.slot().getSerializedName())));
			out.add(kv("Equip sound", Choices.shortId(e.equipSound())));
			out.add(kv("Model (asset)", e.assetId().map(k -> Choices.shortId(k.identifier().toString())).orElse("none")));
			out.add(kv("Camera overlay", e.cameraOverlay().map(id -> Choices.shortId(id.toString())).orElse("none")));
			out.add(kv("Allowed entities", e.allowedEntities().map(StudioModules::describeHolderSet).orElse("any")));
			out.add(kv("Dispensable", yesNo(e.dispensable())));
			out.add(kv("Swappable", yesNo(e.swappable())));
			out.add(kv("Damage on hurt", yesNo(e.damageOnHurt())));
			out.add(kv("Equip on interact", yesNo(e.equipOnInteract())));
			out.add(kv("Can be sheared", yesNo(e.canBeSheared())));
			out.add(kv("Shearing sound", Choices.shortId(e.shearingSound())));
			return out;
		}

		@Override
		protected String studioLabel() {
			return "Open Equippable Studio…";
		}

		@Override
		protected String studioTooltip() {
			return "Edit slot, sounds, armor model, camera overlay, allowed entities and behaviour flags";
		}

		@Override
		protected void openStudio(EditorContext ctx) {
			Minecraft.getInstance().gui.setScreen(new EquippableStudioScreen(currentScreen(), ctx.registries(), value(ctx), ctx.onValueChanged()::accept));
		}
	}

	static String yesNo(boolean b) {
		return b ? "yes" : "no";
	}

	static String describeHolderSet(net.minecraft.core.HolderSet<?> set) {
		if (set.unwrapKey().isPresent()) {
			return "#" + Choices.shortId(set.unwrapKey().get().location().toString());
		}
		List<String> names = set.stream().map(Choices::shortId).toList();
		return names.isEmpty() ? "none" : String.join(", ", names);
	}

	// ------------------------------------------------------------------ trim

	private static final class TrimModule implements ComponentEditorModule {
		/** Keeps how the preview is turned. */
		private static final EntityPreview view = new EntityPreview();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.TRIM;
		}

		/** Chosen while the other half is still missing. */
		private Holder<TrimMaterial> pendingMaterial;
		private Holder<TrimPattern> pendingPattern;
		private net.minecraft.world.item.Item pendingFor;

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			if (ctx.currentValue() != null || pendingFor != ctx.stack().get().getItem()) {
				pendingMaterial = null;
				pendingPattern = null;
				pendingFor = ctx.stack().get().getItem();
			}
			var matLookup = ctx.registries().lookup(Registries.TRIM_MATERIAL).orElse(null);
			var patLookup = ctx.registries().lookup(Registries.TRIM_PATTERN).orElse(null);
			if (matLookup == null || patLookup == null) return;
			Holder<TrimMaterial> mat;
			Holder<TrimPattern> pat;
			if (ctx.currentValue() instanceof ArmorTrim t) {
				mat = t.material();
				pat = t.pattern();
			} else {
				mat = pendingMaterial;
				pat = pendingPattern;
			}
			Holder<TrimMaterial> fMat = mat;
			Holder<TrimPattern> fPat = pat;
			ItemStack item = ctx.stack().get();
			boolean worn = WornArmor.slotOf(item) != null;
			// an item without a look on the body gets a sample, so the pickers still show the options
			ItemStack base = worn ? item : new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE);
			var patterns = new TrimPickerScreen.TrimList(Choices.registry(ctx.registries(), Registries.TRIM_PATTERN), Registries.TRIM_PATTERN,
				id -> trimmed(base, fMat, patLookup.get(ResourceKey.create(Registries.TRIM_PATTERN, Identifier.parse(id))).orElse(null)));
			var materials = new TrimPickerScreen.TrimList(Choices.registry(ctx.registries(), Registries.TRIM_MATERIAL), Registries.TRIM_MATERIAL,
				id -> trimmed(base, matLookup.get(ResourceKey.create(Registries.TRIM_MATERIAL, Identifier.parse(id))).orElse(null), fPat));

			WornArmor armor = worn && mat != null && pat != null ? WornArmor.of(trimmed(item, mat, pat)) : null;
			// the item beside the fields, as high as the editor
			int previewW = armor == null ? 0 : width * 2 / 5;
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, armor == null ? width : width - previewW - 6);
			form.dropdown("Pattern", "Shape of the trim, from the smithing template.",
				patterns, pat == null ? "" : Choices.id(pat), pat == null ? NOTHING : Choices.name(pat), false, e -> {
					patLookup.get(ResourceKey.create(Registries.TRIM_PATTERN, Identifier.parse(e.id())))
						.ifPresent(p -> pick(ctx, fMat, p));
				});
			form.dropdown("Material", "Color of the trim.",
				materials, mat == null ? "" : Choices.id(mat), mat == null ? NOTHING : Choices.name(mat), false, e -> {
					matLookup.get(ResourceKey.create(Registries.TRIM_MATERIAL, Identifier.parse(e.id())))
						.ifPresent(m -> pick(ctx, m, fPat));
				});
			if (mat == null || pat == null) form.note("The item gets the trim once both are chosen.");
			if (armor != null) {
				ctx.addWidget().accept(new de.cubenation.itemstudio.ui.ModelWidget(x + width - previewW, y, previewW, Math.max(70, height), armor, view));
			} else if (!worn) {
				form.note("Not visible on this item: only armor that is worn shows its trim. The pictures in the lists use an iron chestplate.");
			}
		}

		private void pick(EditorContext ctx, Holder<TrimMaterial> material, Holder<TrimPattern> pattern) {
			if (material != null && pattern != null) {
				ctx.commitAndRebuild(new ArmorTrim(material, pattern));
				return;
			}
			pendingMaterial = material;
			pendingPattern = pattern;
			ctx.requestRebuild().run();
		}

		private static ItemStack trimmed(ItemStack base, Holder<TrimMaterial> material, Holder<TrimPattern> pattern) {
			ItemStack stack = base.copy();
			if (material != null && pattern != null) stack.set(DataComponents.TRIM, new ArmorTrim(material, pattern));
			return stack;
		}
	}

	// ------------------------------------------------------------------ weapon / attack range / cooldown / use effects

	private static final class WeaponModule implements ComponentEditorModule {
		private int damagePerAttack;
		private float disableSeconds;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.WEAPON;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			Weapon cur = ctx.currentValue() instanceof Weapon w ? w : new Weapon(1, 0f);
			damagePerAttack = cur.itemDamagePerAttack();
			disableSeconds = cur.disableBlockingForSeconds();
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading("Weapon");
			form.number("Item damage per attack", "Durability lost each time the item hits an entity. Swords: 1, tools: 2.",
				damagePerAttack, 0, Integer.MAX_VALUE, 1, true, v -> {
					damagePerAttack = (int) v;
					ctx.onValueChanged().accept(new Weapon(damagePerAttack, disableSeconds));
				});
			form.number("Disable blocking (s)", "Seconds a blocking shield is disabled after a hit. Axes: 5.",
				disableSeconds, 0, 3600, 0.5, false, v -> {
					disableSeconds = (float) v;
					ctx.onValueChanged().accept(new Weapon(damagePerAttack, disableSeconds));
				});
			form.note("Attack damage and speed are attribute modifiers (see attribute_modifiers).");
		}
	}

	private static final class AttackRangeModule implements ComponentEditorModule {
		private final float[] v = new float[6];

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.ATTACK_RANGE;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			AttackRange r = ctx.currentValue() instanceof AttackRange a ? a : new AttackRange(0f, 3f, 0f, 5f, 0.3f, 1f);
			v[0] = r.minReach();
			v[1] = r.maxReach();
			v[2] = r.minCreativeReach();
			v[3] = r.maxCreativeReach();
			v[4] = r.hitboxMargin();
			v[5] = r.mobFactor();
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading("Survival");
			field(ctx, form, 0, "Min reach", "Closest distance (blocks) at which an attack hits.", 0, 64);
			field(ctx, form, 1, "Max reach", "Farthest distance (blocks) at which an attack hits. Default 3.", 0, 64);
			form.heading("Creative");
			field(ctx, form, 2, "Min reach", "Closest attack distance in Creative mode.", 0, 64);
			field(ctx, form, 3, "Max reach", "Farthest attack distance in Creative mode. Default 5.", 0, 64);
			form.heading("Advanced");
			field(ctx, form, 4, "Hitbox margin", "Extra margin added to target hitboxes. Default 0.3.", 0, 1);
			field(ctx, form, 5, "Mob factor", "Reach multiplier when a mob uses this item. Default 1.", 0, 2);
		}

		private void field(EditorContext ctx, FormBuilder form, int idx, String label, String tip, double min, double max) {
			form.number(label, tip, v[idx], min, max, idx >= 4 ? 0.05 : 0.5, false, val -> {
				v[idx] = (float) val;
				if (v[0] <= v[1] && v[2] <= v[3]) {
					ctx.onValueChanged().accept(new AttackRange(v[0], v[1], v[2], v[3], v[4], v[5]));
				} else {
					ctx.setStatusMessage().accept("Min reach must not be larger than max reach");
				}
			});
		}
	}

	private static final class UseCooldownModule implements ComponentEditorModule {
		private float seconds;
		private Identifier group;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.USE_COOLDOWN;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			UseCooldown cur = ctx.currentValue() instanceof UseCooldown u ? u : new UseCooldown(1f);
			seconds = cur.seconds();
			group = cur.cooldownGroup().orElse(null);
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading("Use cooldown");
			form.number("Cooldown (s)", "Seconds before the item can be used again. Ender pearl: 1.", seconds, 0.05, 3600, 0.5, false, val -> {
				seconds = (float) val;
				emit(ctx);
			});
			form.text("Cooldown group", "Items with the same group share one cooldown. Leave empty to use the item's own id.",
				group == null ? "" : group.toString(), "empty = item id (e.g. minecraft:ender_pearl)", 128, t -> {
					String s = t.trim();
					if (s.isEmpty()) {
						group = null;
						emit(ctx);
						return;
					}
					Identifier id = Identifier.tryParse(s);
					if (id != null) {
						group = id;
						emit(ctx);
					}
				});
		}

		private void emit(EditorContext ctx) {
			ctx.onValueChanged().accept(new UseCooldown(seconds, Optional.ofNullable(group)));
		}
	}

	private static final class UseEffectsModule implements ComponentEditorModule {
		private boolean canSprint;
		private boolean vibrations;
		private float speed;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.USE_EFFECTS;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			UseEffects cur = ctx.currentValue() instanceof UseEffects u ? u : new UseEffects(false, true, 0.2f);
			canSprint = cur.canSprint();
			vibrations = cur.interactVibrations();
			speed = cur.speedMultiplier();
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading("While using the item");
			form.number("Speed multiplier", "Movement speed multiplier while the item is in use. Vanilla: 0.2 (slowed down).",
				speed, 0, 1, 0.05, false, v -> {
					speed = (float) v;
					emit(ctx);
				});
			form.toggle("Can sprint", "Allow sprinting while using the item.", canSprint, v -> {
				canSprint = v;
				emit(ctx);
			});
			form.toggle("Interact vibrations", "Using the item emits a sculk vibration.", vibrations, v -> {
				vibrations = v;
				emit(ctx);
			});
		}

		private void emit(EditorContext ctx) {
			ctx.onValueChanged().accept(new UseEffects(canSprint, vibrations, speed));
		}
	}

	private static final class SwingAnimationModule implements ComponentEditorModule {
		private SwingAnimationType type;
		private int duration;

		@Override
		public boolean supports(DataComponentType<?> t, Object currentValue) {
			return t == DataComponents.ATTACK_ANIMATION || t == DataComponents.INTERACT_ANIMATION;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			SwingAnimation cur = ctx.currentValue() instanceof SwingAnimation s ? s : new SwingAnimation(SwingAnimationType.values()[0], 6);
			type = cur.type();
			duration = cur.duration();
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading(ctx.type() == DataComponents.ATTACK_ANIMATION ? "Attack animation" : "Interact animation");
			form.dropdown("Animation", HelpText.withKeys(ctx.type() == DataComponents.ATTACK_ANIMATION
				? "Movement of the arm when you hit or mine with the item ({attack})." : "Movement of the arm when you use or place the item ({use})."), Choices.ofEnum(SwingAnimationType.values()),
				type.getSerializedName(), Choices.pretty(type.getSerializedName()), false,
				e -> ctx.onValueChanged().accept(new SwingAnimation(Choices.findEnum(SwingAnimationType.values(), e.id(), type), duration)));
			form.number("Duration (ticks)", "Length of the swing animation in ticks (20 ticks = 1 s). Vanilla: 6.",
				duration, 1, 1000, 1, true, v -> {
					duration = (int) v;
					ctx.onValueChanged().accept(new SwingAnimation(type, duration));
				});
		}
	}

	// ------------------------------------------------------------------ tooltip display

	private static final class TooltipDisplayModule implements ComponentEditorModule {

		/**
		 * The components the game asks tooltip_display about: ItemStack.addDetailsToTooltip and addAttributeTooltips, BundleItem and
		 * HangingEntityItem (26.3). Hiding any other one does nothing.
		 */
		private static final List<DataComponentType<?>> TOOLTIP_LINES = List.of(
			DataComponents.TROPICAL_FISH_PATTERN, DataComponents.INSTRUMENT, DataComponents.MAP_ID, DataComponents.BEES, DataComponents.CONTAINER_LOOT,
			DataComponents.CONTAINER, DataComponents.BANNER_PATTERNS, DataComponents.POT_DECORATIONS, DataComponents.WRITTEN_BOOK_CONTENT,
			DataComponents.CHARGED_PROJECTILES, DataComponents.FIREWORKS, DataComponents.FIREWORK_EXPLOSION, DataComponents.POTION_CONTENTS,
			DataComponents.JUKEBOX_PLAYABLE, DataComponents.TRIM, DataComponents.STORED_ENCHANTMENTS, DataComponents.ENCHANTMENTS, DataComponents.DYED_COLOR,
			DataComponents.PROFILE, DataComponents.LORE, DataComponents.SULFUR_CUBE_CONTENT, DataComponents.INTANGIBLE_PROJECTILE, DataComponents.UNBREAKABLE,
			DataComponents.SIGN_TEXT_FRONT, DataComponents.SIGN_TEXT_BACK, DataComponents.OMINOUS_BOTTLE_AMPLIFIER, DataComponents.SUSPICIOUS_STEW_EFFECTS,
			DataComponents.BLOCK_STATE, DataComponents.ENTITY_DATA, DataComponents.BLOCK_ENTITY_DATA, DataComponents.CAN_BREAK, DataComponents.CAN_PLACE_ON,
			DataComponents.DAMAGE, DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.BUNDLE_CONTENTS, DataComponents.PAINTING_VARIANT);

		/** True if the item has the component with something in it: every item has empty enchantments, lore and attributes. */
		private static boolean hasLine(EditorContext ctx, DataComponentType<?> type) {
			Object value = ctx.stack().get().get(type);
			if (value == null) return false;
			if (value instanceof net.minecraft.util.Unit) return true;
			String snbt = ComponentCodecHelper.encodeToSnbt(type, value, ctx.registries());
			return !snbt.equals("{}") && !snbt.equals("[]");
		}

		private double scroll = 0;
		private String filter = "";

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.TOOLTIP_DISPLAY;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			TooltipDisplay cur = ctx.currentValue() instanceof TooltipDisplay td ? td : TooltipDisplay.DEFAULT;
			// one row above the list, so the list gets the room
			var all = new de.cubenation.itemstudio.ui.CheckLine(ctx.font(), x, y, 18, "Hide whole tooltip", cur.hideTooltip(), "Hides the entire tooltip, including the item name",
				() -> ctx.commitAndRebuild(new TooltipDisplay(!cur.hideTooltip(), new LinkedHashSet<>(cur.hiddenComponents()))));
			ctx.addWidget().accept(all);
			// at the right end and not wider than its hint needs, so it stays apart from the option
			String hint = "Click a line to hide it, or search…";
			int searchW = Math.min(width - all.getWidth() - 16, ctx.font().width(hint) + 12);
			int searchX = x + width - searchW;

			List<RegistrySearchList.Entry> entries = new ArrayList<>();
			// the ones this item has first; whether a line is hidden does not move it
			java.util.Set<String> onItem = new java.util.HashSet<>(), hidden = new java.util.HashSet<>();
			SequencedSet<DataComponentType<?>> types = new LinkedHashSet<>(TOOLTIP_LINES);
			types.addAll(cur.hiddenComponents());
			for (DataComponentType<?> t : types) {
				String id = ComponentCodecHelper.getComponentId(t);
				if (hasLine(ctx, t)) onItem.add(id);
				if (cur.hiddenComponents().contains(t)) hidden.add(id);
				entries.add(RegistrySearchList.Entry.ofColor(id, ComponentCodecHelper.getShortComponentId(t), hidden.contains(id) ? 0xF87171 : 0x334155));
			}
			entries.sort(java.util.Comparator.comparing((RegistrySearchList.Entry entry) -> !onItem.contains(entry.id())).thenComparing(RegistrySearchList.Entry::id));

			RegistrySearchList.SearchEditBox search = new RegistrySearchList.SearchEditBox(ctx.font(), searchX, y, searchW, 18, Component.literal("Search"));
			de.cubenation.itemstudio.ui.FormBuilder.hint(search, ctx.font().width(hint) <= searchW - 8 ? hint : "Search…");
			search.setValue(filter);
			int listY = y + 22;
			int listH = Math.max(60, y + height - listY);
			int count = cur.hiddenComponents().size();
			RegistrySearchList[] holder = new RegistrySearchList[1];
			RegistrySearchList list = new RegistrySearchList(ctx.font(), x, listY, width, listH, entries, e -> {
				DataComponentType<?> t = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.parse(e.id()));
				if (t == null) return;
				scroll = holder[0].getScrollY();
				SequencedSet<DataComponentType<?>> set = new LinkedHashSet<>(cur.hiddenComponents());
				if (!set.remove(t)) set.add(t);
				ctx.commitAndRebuild(new TooltipDisplay(cur.hideTooltip(), set));
			}).withMarks(entry -> hidden.contains(entry.id()) ? Component.literal("hidden").withColor(0xF87171)
				: Component.literal(onItem.contains(entry.id()) ? "on this item" : ""))
				.withFrameLabel(Component.literal(count + (count == 1 ? " line hidden" : " lines hidden")).withColor(count == 0 ? 0x94A3B8 : 0xF87171));
			holder[0] = list;
			list.setFilter(filter);
			list.withScrollY(scroll);
			search.linkList(list);
			search.setResponder(q -> {
				filter = q;
				list.setFilter(q);
			});
			ctx.addWidget().accept(search);
			ctx.addWidget().accept(list);
		}
	}

	// ------------------------------------------------------------------ can_break / can_place_on

	private static final class AdventurePredicateModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.CAN_BREAK || type == DataComponents.CAN_PLACE_ON;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			ListTag list = currentList(ctx);
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.note(ctx.type() == DataComponents.CAN_BREAK
				? "In Adventure mode this item may only break the blocks below."
				: "In Adventure mode this item may only be placed on the blocks below.");
			int half = (width - 4) / 2;
			ctx.addWidget().accept(FormBuilder.severalDropdown(ctx.font(), x, form.y(), half, "Choose blocks", Choices.blocks(), "Choose blocks…",
				plainIds(list, false), null, ids -> choose(ctx, list, false, ids)).withTooltipText("Allow specific blocks"));
			ctx.addWidget().accept(FormBuilder.severalDropdown(ctx.font(), x + half + 4, form.y(), width - half - 4, "Choose block tags",
				Choices.tags(ctx.registries(), Registries.BLOCK), "Choose block tags…",
				plainIds(list, true), null, ids -> choose(ctx, list, true, ids)).withTooltipText("Allow a whole group of blocks, e.g. #logs or #mineable/pickaxe"));
			form.gap(26);
			for (int i = 0; i < list.size(); i++) {
				int idx = i;
				String label = describe(list.get(i));
				ctx.addWidget().accept(new TextLabel(x + 4, form.y(), width - 30, 18, Component.literal("• " + label), 0xFFE2E8F0));
				ctx.addWidget().accept(new StyledButton(x + width - 22, form.y(), 22, 18, Component.literal("×"), () -> {
					ListTag next = list.copy();
					next.remove(idx);
					commit(ctx, next);
				}, 0xFFF87171).withTooltipText(list.size() > 1 ? "Remove this entry" : "Remove this entry and with it the component"));
				form.gap(20);
			}
			if (list.isEmpty()) {
				form.note("No blocks yet. The first one adds the component.");
			}
		}

		private static ListTag currentList(EditorContext ctx) {
			if (ctx.currentValue() == null) return new ListTag();
			Tag tag = encode(ctx);
			if (tag instanceof ListTag l) return l.copy();
			// a single entry is saved without the list around it
			ListTag single = new ListTag();
			if (tag instanceof CompoundTag c) single.add(c.copy());
			return single;
		}

		@SuppressWarnings("unchecked")
		private static Tag encode(EditorContext ctx) {
			return ComponentCodecHelper.encodeToNbt((DataComponentType<Object>) ctx.type(), ctx.currentValue(), ctx.registries()).result().orElse(new ListTag());
		}

		/** The block or tag of an entry with nothing else in it, or "". */
		private static String plainId(Tag entry, boolean tag) {
			return entry instanceof CompoundTag c && c.size() == 1 && c.get("blocks") instanceof net.minecraft.nbt.StringTag s && s.value().startsWith("#") == tag ? s.value() : "";
		}

		private static List<String> plainIds(ListTag list, boolean tag) {
			return list.stream().map(e -> plainId(e, tag)).filter(id -> !id.isEmpty()).toList();
		}

		private static void choose(EditorContext ctx, ListTag list, boolean tag, java.util.Set<String> ids) {
			ListTag next = new ListTag();
			next.addAll(de.cubenation.itemstudio.ui.Several.merge(List.<Tag>copyOf(list), e -> plainId(e, tag), ids, id -> {
				CompoundTag entry = new CompoundTag();
				entry.putString("blocks", id);
				return entry;
			}));
			commit(ctx, next);
		}

		private static void commit(EditorContext ctx, ListTag next) {
			if (next.isEmpty()) {
				// the game refuses an empty list; without the component nothing is allowed either
				ctx.commitAndRebuild(null);
				return;
			}
			var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(), next.toString(), ctx.registries());
			if (parsed.result().isPresent()) {
				ctx.commitAndRebuild(parsed.result().get());
			} else {
				ctx.setStatusMessage().accept("Could not apply: " + ComponentCodecHelper.shortError(parsed.error().map(er -> er.message()).orElse(null)));
			}
		}

		private static String describe(Tag entry) {
			if (entry instanceof CompoundTag c) {
				Tag blocks = c.get("blocks");
				String b = blocks == null ? "any block" : blocks.toString().replace("\"", "").replace("minecraft:", "");
				List<String> extra = new ArrayList<>();
				if (c.contains("state")) extra.add("state");
				if (c.contains("nbt")) extra.add("nbt");
				if (c.contains("components") || c.contains("predicates")) extra.add("components");
				return b + (extra.isEmpty() ? "" : "  (+" + String.join(", ", extra) + ")");
			}
			return entry.toString();
		}
	}

	// ------------------------------------------------------------------ generic: float, registry holder, enum

	private static final class FloatModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return currentValue instanceof Float || type == DataComponents.MINIMUM_ATTACK_CHARGE || type == DataComponents.POTION_DURATION_SCALE;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			float cur = ctx.currentValue() instanceof Float f ? f : 1f;
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			if (ctx.type() == DataComponents.MINIMUM_ATTACK_CHARGE) {
				form.number("Minimum attack charge", "Fraction of the attack cooldown that must be recharged before attacking (0 – 1).",
					cur, 0, 1, 0.05, false, v -> ctx.onValueChanged().accept((float) v));
			} else if (ctx.type() == DataComponents.POTION_DURATION_SCALE) {
				form.number("Duration scale", "Multiplier for the durations in potion_contents.",
					cur, 0, 1000, 0.05, false, v -> ctx.onValueChanged().accept((float) v));
				form.note("The game uses this so that one potion works for several items: a lingering potion gives its effects for 1/4 of the time (0.25), a tipped arrow for 1/8 (0.125). For your own effects simply set their duration.");
			} else {
				form.number("Value", null, cur, -1_000_000, 1_000_000, 0.5, false, v -> ctx.onValueChanged().accept((float) v));
			}
		}
	}

	private static final String NOTHING = "Choose…";

	/** The value, or while there is none the sample of the catalog, which tells what can be chosen. */
	private static Object valueOrSample(DataComponentType<?> type, Object value) {
		var level = net.minecraft.client.Minecraft.getInstance().level;
		if (value != null || level == null) return value;
		return ComponentCodecHelper.decodeFromSnbt(type, de.cubenation.itemstudio.ComponentCatalog.getInfo(type).defaultSnbt(), level.registryAccess()).result().orElse(null);
	}

	/** True for components that are one choice from a list: no value is more right than another, so they start with nothing chosen. */
	public static boolean isChoice(DataComponentType<?> type) {
		Object sample = valueOrSample(type, null);
		return EnumModule.isEnum(sample) || HolderModule.registryOf(sample) != null;
	}

	/**
	 * Any component whose value is a single registry entry (damage_type, break_sound, provides_trim_material,
	 * instrument, jukebox_playable, entity variants, ...): one searchable dropdown over that registry.
	 */
	private static final class HolderModule implements ComponentEditorModule {
		/** Keeps how the preview is turned. */
		private static final EntityPreview view = new EntityPreview();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return registryOf(valueOrSample(type, currentValue)) != null;
		}

		private static final java.util.Map<String, String> TRANSFORMERS = java.util.Map.of(
			"minecraft:axe", "Strips logs, scrapes rust and wax off copper",
			"minecraft:shovel", "Turns dirt, grass and the like into dirt paths",
			"minecraft:hoe", "Tills dirt and grass, loosens coarse and rooted dirt");

		private static RegistrySearchList.Entry transformer(RegistrySearchList.Entry e) {
			String does = TRANSFORMERS.get(e.id());
			if (does == null) return e;
			var tool = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(Identifier.parse(e.id().replace(":", ":iron_"))));
			return new RegistrySearchList.Entry(e.id(), e.displayName(), tool, 0, (e.searchBlob() + " " + does).toLowerCase(java.util.Locale.ROOT), does, does);
		}

		private static Holder<?> holderOf(Object value) {
			if (value instanceof Holder<?> h) return h;
			if (value instanceof net.minecraft.world.item.component.InstrumentComponent ic) return ic.instrument();
			if (value instanceof net.minecraft.world.item.JukeboxPlayable jp) return jp.song();
			return null;
		}

		private static ResourceKey<? extends Registry<?>> registryOf(Object value) {
			Holder<?> h = holderOf(value);
			if (h == null) return null;
			// also one that isn't in the registry
			if (h.value() instanceof net.minecraft.sounds.SoundEvent) return Registries.SOUND_EVENT;
			return h.unwrapKey().map(k -> (ResourceKey<? extends Registry<?>>) k.registryKey()).orElse(null);
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			Holder<?> h = holderOf(ctx.currentValue()); // null = nothing chosen yet
			ResourceKey<? extends Registry<?>> reg = registryOf(valueOrSample(ctx.type(), ctx.currentValue()));
			if (reg == null) return;
			String id = h == null ? "" : Choices.id(h);
			List<RegistrySearchList.Entry> options = reg.equals(Registries.SOUND_EVENT) ? Choices.sounds() : Choices.registry(ctx.registries(), reg);
			if (reg.equals(Registries.BLOCK_TRANSFORMER)) options = options.stream().map(HolderModule::transformer).toList();
			// options with pictures show the chosen one beside the field
			var mobs = de.cubenation.itemstudio.ui.MobPickerScreen.forComponent(options, ctx.type(), ctx.stack().get(), ctx.registries());
			if (mobs != null) options = mobs;
			int previewW = width * 2 / 5;
			net.minecraft.client.gui.components.AbstractWidget preview = null;
			if (h != null && options instanceof de.cubenation.itemstudio.ui.PictureList pictures) {
				int size = Math.max(48, Math.min(previewW, height));
				preview = pictures.preview(id, x + width - (previewW + size) / 2, y, size);
			} else if (h != null && options instanceof TrimPickerScreen.TrimList trims) {
				WornArmor armor = WornArmor.of(trims.stack(id));
				if (armor != null) preview = new de.cubenation.itemstudio.ui.ModelWidget(x + width - previewW, y, previewW, Math.max(70, height), armor, view);
			}
			if (mobs != null) preview = new de.cubenation.itemstudio.ui.ModelWidget(x + width - previewW, y, previewW, Math.max(70, height), mobs.model(id), view);
			if (preview != null) ctx.addWidget().accept(preview);
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, preview == null ? width : width - previewW - 6);
			String label = Choices.pretty(reg.identifier().getPath());
			form.dropdown(label, "Pick an entry of the " + reg.identifier().getPath() + " registry.", options, id,
				h == null ? NOTHING : Choices.name(h), true, e -> {
					var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(),
						reg.equals(Registries.SOUND_EVENT) ? de.cubenation.itemstudio.ui.Sounds.tag(e.id()).toString() : "\"" + e.id() + "\"", ctx.registries());
					if (parsed.result().isPresent()) {
						ctx.commitAndRebuild(parsed.result().get());
					} else {
						ctx.setStatusMessage().accept("Unknown " + reg.identifier().getPath() + ": " + e.id());
					}
				});
			if (h == null) {
				form.note("Nothing is added to the item until you choose.");
				return;
			}
			if (reg.equals(Registries.BLOCK_TRANSFORMER)) {
				if (TRANSFORMERS.containsKey(id)) form.note(TRANSFORMERS.get(id) + ".");
				form.note("An item can only use one entry the server knows. The game has these three; others have to come from a data pack.");
				return;
			}
			if (h.value() instanceof PaintingVariant p) {
				form.note(p.author().map(a -> "By " + a.getString() + ", ").orElse("") + p.width() + "×" + p.height());
			}
			Identifier sound = Choices.soundOf(h.value());
			if (sound != null) {
				de.cubenation.itemstudio.ui.sound.InlineSound.add(ctx.addWidget(), sound, x, form.y(), width);
				return;
			}
			if (h.value() instanceof net.minecraft.world.damagesource.DamageType type) {
				@SuppressWarnings("unchecked")
				String effects = de.cubenation.itemstudio.ui.DamageInfo.sentence((Holder<net.minecraft.world.damagesource.DamageType>) h);
				form.note(effects);
				String missing = de.cubenation.itemstudio.ui.DamageInfo.missingMessage(type, ctx.stack().get());
				if (missing == null) form.note("Death message: “" + de.cubenation.itemstudio.ui.DamageInfo.deathMessage(type) + "”");
				else form.warning("The death message will only be “" + missing + "”, as the game has no text for this damage with a custom_name. Name the item with item_name instead.");
				return;
			}
			form.note(options.size() + " options, other ids can be typed.");
		}
	}

	/** Components whose value is a plain enum (fox/parrot/axolotl variants, dye colors of sheep, collars, shields ...). */
	private static final class EnumModule implements ComponentEditorModule {
		private static final EntityPreview view = new EntityPreview();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return isEnum(valueOrSample(type, currentValue));
		}

		private static boolean isEnum(Object value) {
			return value instanceof Enum<?> && value instanceof StringRepresentable;
		}

		private static String name(Object value) {
			return value instanceof DyeColor dye ? Choices.name(dye) : Choices.pretty(((StringRepresentable) value).getSerializedName());
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			Enum<?> cur = (Enum<?>) ctx.currentValue(); // null = nothing chosen yet
			Class<?> values = ((Enum<?>) valueOrSample(ctx.type(), cur)).getDeclaringClass();
			List<RegistrySearchList.Entry> options = new ArrayList<>();
			for (Object c : values.getEnumConstants()) {
				String id = ((StringRepresentable) c).getSerializedName();
				options.add(c instanceof DyeColor dye ? RegistrySearchList.Entry.ofColor(id, name(c), dye.getTextureDiffuseColor() & 0xFFFFFF)
					: RegistrySearchList.Entry.of(id, name(c)));
			}
			String curId = cur == null ? "" : ((StringRepresentable) cur).getSerializedName();
			int formW = width;
			var mobs = de.cubenation.itemstudio.ui.MobPickerScreen.forComponent(options, ctx.type(), ctx.stack().get(), ctx.registries());
			if (mobs != null) {
				options = mobs;
				int previewW = width * 2 / 5;
				formW -= previewW + 6;
				ctx.addWidget().accept(new de.cubenation.itemstudio.ui.ModelWidget(x + width - previewW, y, previewW, Math.max(70, height), mobs.model(curId), view));
			}
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, formW);
			form.dropdown(values == DyeColor.class ? "Color" : "Variant", "Choose one of " + options.size() + " values.", options, curId, cur == null ? NOTHING : name(cur), false, e -> {
				for (Object c : values.getEnumConstants()) {
					if (((StringRepresentable) c).getSerializedName().equals(e.id())) {
						ctx.commitAndRebuild(c);
					}
				}
			});
			if (cur == null) form.note("Nothing is added to the item until you choose.");
			if (cur != null && ctx.type() == DataComponents.SHULKER_COLOR) form.note("For an undyed shulker, remove this component.");
			if (cur != null && ctx.type() == DataComponents.BASE_COLOR) form.note("For a plain shield, remove this component.");
		}
	}
}
