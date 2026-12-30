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
			form.number("Nutrition", "Hunger points restored (1 drumstick = 2). Bread: 5, steak: 8, golden carrot: 6.",
				nutrition, 0, Integer.MAX_VALUE, 1, true, v -> {
					nutrition = (int) v;
					emit(ctx);
				});
			form.number("Saturation", "Hidden saturation points restored. Vanilla: nutrition × modifier × 2 (bread 6.0, steak 12.8).",
				saturation, 0, 1000, 0.5, false, v -> {
					saturation = (float) v;
					emit(ctx);
				});
			form.toggle("Always edible", "Can be eaten even when the hunger bar is full (like golden apples).", canAlwaysEat, v -> {
				canAlwaysEat = v;
				emit(ctx);
			});
			form.gap(6);
			form.note("Eating time, animation, sound and effects (e.g. regeneration on eat) are set in the 'consumable' component.");
			if (!(ctx.currentValue() instanceof FoodProperties)) {
				return;
			}
			form.button("Saturation presets: low / normal / good / great", "Cycle through vanilla saturation modifiers (0.1 / 0.3 / 0.6 / 0.8)", 0, () -> {
				float[] mods = {0.1f, 0.3f, 0.6f, 0.8f, 1.2f};
				float curMod = nutrition == 0 ? 0 : saturation / (nutrition * 2f);
				float next = mods[0];
				for (float m : mods) {
					if (m > curMod + 0.01f) {
						next = m;
						break;
					}
				}
				ctx.commitAndRebuild(new FoodProperties(nutrition, Math.round(nutrition * next * 2f * 10f) / 10f, canAlwaysEat));
			});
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
			out.add(kv("Consume time", FormBuilder.fmt(c.consumeSeconds(), false) + " s"));
			out.add(kv("Animation", Choices.pretty(c.animation().getSerializedName())));
			out.add(kv("Sound", Choices.shortId(c.sound())));
			out.add(kv("Particles", c.hasConsumeParticles() ? "on" : "off"));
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

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			var matLookup = ctx.registries().lookup(Registries.TRIM_MATERIAL).orElse(null);
			var patLookup = ctx.registries().lookup(Registries.TRIM_PATTERN).orElse(null);
			if (matLookup == null || patLookup == null) return;
			Holder<TrimMaterial> mat;
			Holder<TrimPattern> pat;
			if (ctx.currentValue() instanceof ArmorTrim t) {
				mat = t.material();
				pat = t.pattern();
			} else {
				mat = matLookup.listElements().findFirst().orElse(null);
				pat = patLookup.listElements().findFirst().orElse(null);
				if (mat == null || pat == null) return;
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

			WornArmor armor = worn ? WornArmor.of(trimmed(item, mat, pat)) : null;
			// the item beside the fields, as high as the editor
			int previewW = armor == null ? 0 : width * 2 / 5;
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, armor == null ? width : width - previewW - 6);
			form.dropdown("Pattern", "Shape of the trim, from the smithing template.",
				patterns, Choices.id(pat), Choices.name(pat), false, e -> {
					patLookup.get(ResourceKey.create(Registries.TRIM_PATTERN, Identifier.parse(e.id())))
						.ifPresent(p -> ctx.onValueChanged().accept(new ArmorTrim(fMat, p)));
				});
			form.dropdown("Material", "Color of the trim.",
				materials, Choices.id(mat), Choices.name(mat), false, e -> {
					matLookup.get(ResourceKey.create(Registries.TRIM_MATERIAL, Identifier.parse(e.id())))
						.ifPresent(m -> ctx.onValueChanged().accept(new ArmorTrim(m, fPat)));
				});
			if (armor != null) {
				ctx.addWidget().accept(new de.cubenation.itemstudio.ui.ModelWidget(x + width - previewW, y, previewW, Math.max(70, height), armor, view));
			} else if (!worn) {
				form.note("Not visible on this item: only armor that is worn shows its trim. The pictures in the lists use an iron chestplate.");
			}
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
			form.number("Durability per hit", "Durability lost each time the item hits an entity. Swords: 1, tools: 2.",
				damagePerAttack, 0, Integer.MAX_VALUE, 1, true, v -> {
					damagePerAttack = (int) v;
					ctx.onValueChanged().accept(new Weapon(damagePerAttack, disableSeconds));
				});
			form.number("Disable shield (s)", "Seconds a blocking shield is disabled after a hit. Axes: 5.",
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
			form.number("Move speed ×", "Movement speed multiplier while the item is in use. Vanilla: 0.2 (slowed down).",
				speed, 0, 1, 0.05, false, v -> {
					speed = (float) v;
					emit(ctx);
				});
			form.toggle("Can sprint", "Allow sprinting while using the item.", canSprint, v -> {
				canSprint = v;
				emit(ctx);
			});
			form.toggle("Vibrations", "Using the item emits a sculk vibration.", vibrations, v -> {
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
			search.setHint(Component.literal(ctx.font().width(hint) <= searchW - 8 ? hint : "Search…"));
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
		private List<String> rows = List.of();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.CAN_BREAK || type == DataComponents.CAN_PLACE_ON;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			ListTag list = currentList(ctx);
			List<String> labels = new ArrayList<>();
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.note(ctx.type() == DataComponents.CAN_BREAK
				? "In Adventure mode this item may only break the blocks below."
				: "In Adventure mode this item may only be placed on the blocks below.");
			int half = (width - 4) / 2;
			ctx.addWidget().accept(FormBuilder.actionDropdown(ctx.font(), x, form.y(), half, "block", Choices.blocks(), "+ Add block", true,
				e -> add(ctx, list, "\"" + e.id() + "\"")).withTooltipText("Allow one specific block"));
			ctx.addWidget().accept(FormBuilder.actionDropdown(ctx.font(), x + half + 4, form.y(), width - half - 4, "block tag",
				Choices.tags(ctx.registries(), Registries.BLOCK), "+ Add block tag", true,
				e -> add(ctx, list, "\"" + e.id() + "\"")).withTooltipText("Allow a whole group of blocks, e.g. #logs or #mineable/pickaxe"));
			form.gap(26);
			for (int i = 0; i < list.size(); i++) {
				int idx = i;
				String label = describe(list.get(i));
				labels.add(label);
				ctx.addWidget().accept(new TextLabel(x + 4, form.y(), width - 30, 18, Component.literal("• " + label), 0xFFE2E8F0));
				ctx.addWidget().accept(new StyledButton(x + width - 22, form.y(), 22, 18, Component.literal("×"), () -> {
					ListTag next = list.copy();
					next.remove(idx);
					commit(ctx, next);
				}, 0xFFF87171).withTooltipText("Remove this entry"));
				form.gap(20);
				if (form.y() + 20 > y + height) break;
			}
			if (list.isEmpty()) {
				form.note("No blocks yet — nothing is allowed.");
			}
			rows = labels;
		}

		private static ListTag currentList(EditorContext ctx) {
			if (ctx.currentValue() == null) return new ListTag();
			Tag tag = encode(ctx);
			return tag instanceof ListTag l ? l.copy() : new ListTag();
		}

		@SuppressWarnings("unchecked")
		private static Tag encode(EditorContext ctx) {
			return ComponentCodecHelper.encodeToNbt((DataComponentType<Object>) ctx.type(), ctx.currentValue(), ctx.registries()).result().orElse(new ListTag());
		}

		private static void add(EditorContext ctx, ListTag list, String blocksSnbt) {
			ListTag next = list.copy();
			try {
				next.add(net.minecraft.nbt.TagParser.parseCompoundFully("{blocks:" + blocksSnbt + "}"));
			} catch (Exception e) {
				ctx.setStatusMessage().accept("Invalid block id");
				return;
			}
			commit(ctx, next);
		}

		private static void commit(EditorContext ctx, ListTag next) {
			var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(), next.toString(), ctx.registries());
			if (parsed.result().isPresent()) {
				ctx.commitAndRebuild(parsed.result().get());
			} else {
				ctx.setStatusMessage().accept("Could not apply: " + parsed.error().map(er -> er.message()).orElse("?"));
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
				form.number("Minimum charge", "Fraction of the attack cooldown that must be recharged before attacking (0 – 1).",
					cur, 0, 1, 0.05, false, v -> ctx.onValueChanged().accept((float) v));
			} else if (ctx.type() == DataComponents.POTION_DURATION_SCALE) {
				form.number("Duration scale", "Multiplier for the potion effect durations. Lingering potions: 0.25, tipped arrows: 0.125.",
					cur, 0, 1000, 0.05, false, v -> ctx.onValueChanged().accept((float) v));
			} else {
				form.number("Value", null, cur, -1_000_000, 1_000_000, 0.5, false, v -> ctx.onValueChanged().accept((float) v));
			}
		}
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
			return registryOf(currentValue) != null;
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
			return h.unwrapKey().map(k -> (ResourceKey<? extends Registry<?>>) k.registryKey()).orElse(null);
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			Holder<?> h = holderOf(ctx.currentValue());
			ResourceKey<? extends Registry<?>> reg = registryOf(ctx.currentValue());
			if (h == null || reg == null) return;
			List<RegistrySearchList.Entry> options = reg.equals(Registries.SOUND_EVENT) ? Choices.sounds() : Choices.registry(ctx.registries(), reg);
			// options with pictures show the chosen one beside the field
			var mobs = de.cubenation.itemstudio.ui.MobPickerScreen.forComponent(options, ctx.type(), ctx.stack().get(), ctx.registries());
			if (mobs != null) options = mobs;
			int previewW = width * 2 / 5;
			net.minecraft.client.gui.components.AbstractWidget preview = null;
			if (options instanceof de.cubenation.itemstudio.ui.PictureList pictures) {
				int size = Math.max(48, Math.min(previewW, height));
				preview = pictures.preview(Choices.id(h), x + width - (previewW + size) / 2, y, size);
			} else if (options instanceof TrimPickerScreen.TrimList trims) {
				WornArmor armor = WornArmor.of(trims.stack(Choices.id(h)));
				if (armor != null) preview = new de.cubenation.itemstudio.ui.ModelWidget(x + width - previewW, y, previewW, Math.max(70, height), armor, view);
			}
			if (mobs != null) preview = new de.cubenation.itemstudio.ui.ModelWidget(x + width - previewW, y, previewW, Math.max(70, height), mobs.model(Choices.id(h)), view);
			if (preview != null) ctx.addWidget().accept(preview);
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, preview == null ? width : width - previewW - 6);
			String label = Choices.pretty(reg.identifier().getPath());
			form.dropdown(label, "Pick an entry of the " + reg.identifier().getPath() + " registry.", options, Choices.id(h),
				Choices.name(h), true, e -> {
					var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(), "\"" + e.id() + "\"", ctx.registries());
					if (parsed.result().isPresent()) {
						ctx.commitAndRebuild(parsed.result().get());
					} else {
						ctx.setStatusMessage().accept("Unknown " + reg.identifier().getPath() + ": " + e.id());
					}
				});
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

	/** Components whose value is a plain enum (fox/parrot/axolotl variants, ...). */
	private static final class EnumModule implements ComponentEditorModule {
		private static final EntityPreview view = new EntityPreview();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return currentValue instanceof Enum<?> && currentValue instanceof StringRepresentable;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			Enum<?> cur = (Enum<?>) ctx.currentValue();
			List<RegistrySearchList.Entry> options = new ArrayList<>();
			for (Object c : cur.getDeclaringClass().getEnumConstants()) {
				String id = ((StringRepresentable) c).getSerializedName();
				options.add(RegistrySearchList.Entry.of(id, Choices.pretty(id)));
			}
			String curId = ((StringRepresentable) cur).getSerializedName();
			int formW = width;
			var mobs = de.cubenation.itemstudio.ui.MobPickerScreen.forComponent(options, ctx.type(), ctx.stack().get(), ctx.registries());
			if (mobs != null) {
				options = mobs;
				int previewW = width * 2 / 5;
				formW -= previewW + 6;
				ctx.addWidget().accept(new de.cubenation.itemstudio.ui.ModelWidget(x + width - previewW, y, previewW, Math.max(70, height), mobs.model(curId), view));
			}
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, formW);
			form.dropdown("Variant", "Choose one of " + options.size() + " values.", options, curId, Choices.pretty(curId), false, e -> {
				for (Object c : cur.getDeclaringClass().getEnumConstants()) {
					if (((StringRepresentable) c).getSerializedName().equals(e.id())) {
						ctx.commitAndRebuild(c);
					}
				}
			});
		}
	}
}
