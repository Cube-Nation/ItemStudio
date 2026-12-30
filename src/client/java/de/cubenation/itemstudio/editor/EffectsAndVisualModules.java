package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ui.BannerStudioScreen;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.ColorListEditor;
import de.cubenation.itemstudio.ui.FireworksStudioScreen;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.StyledButton;
import de.cubenation.itemstudio.ui.TextLabel;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.component.OminousBottleAmplifier;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import net.minecraft.world.level.block.entity.BannerPatternLayers;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Editor modules for visual / effect components: fireworks, firework stars, banner patterns (studios),
 * suspicious stew effects and the ominous bottle amplifier (inline).
 */
public final class EffectsAndVisualModules {
	private EffectsAndVisualModules() {
	}

	public static List<ComponentEditorModule> all() {
		return List.of(
			new FireworksModule(),
			new FireworkExplosionModule(),
			new BannerPatternsModule(),
			new SuspiciousStewModule(),
			new OminousBottleModule()
		);
	}

	// ------------------------------------------------------------------ fireworks

	private static final class FireworksModule extends SummaryModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.FIREWORKS;
		}

		private static Fireworks value(EditorContext ctx) {
			return ctx.currentValue() instanceof Fireworks f ? f : new Fireworks(1, List.of());
		}

		@Override
		protected List<Component> summarize(EditorContext ctx) {
			Fireworks f = value(ctx);
			List<Component> out = new ArrayList<>();
			out.add(kv("Flight duration", f.flightDuration() + (f.flightDuration() > 3 ? " (above vanilla 1 – 3)" : "")));
			out.add(kv("Explosions", f.explosions().isEmpty() ? "none" : String.valueOf(f.explosions().size())));
			int n = 1;
			for (FireworkExplosion e : f.explosions()) {
				out.add(Component.literal("  " + n++ + ". " + FireworksStudioScreen.summary(e)).withStyle(ChatFormatting.AQUA));
			}
			return out;
		}

		@Override
		protected String studioLabel() {
			return "Open Firework Rocket Studio…";
		}

		@Override
		protected String studioTooltip() {
			return "Edit flight duration and every explosion (shape, colours, fade colours, trail, twinkle)";
		}

		@Override
		protected void openStudio(EditorContext ctx) {
			Minecraft.getInstance().gui.setScreen(new FireworksStudioScreen(currentScreen(), value(ctx), ctx.onValueChanged()::accept));
		}
	}

	private static final class FireworkExplosionModule extends SummaryModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.FIREWORK_EXPLOSION;
		}

		private static FireworkExplosion value(EditorContext ctx) {
			return ctx.currentValue() instanceof FireworkExplosion f ? f : FireworkExplosion.DEFAULT;
		}

		@Override
		protected List<Component> summarize(EditorContext ctx) {
			FireworkExplosion e = value(ctx);
			List<Component> out = new ArrayList<>();
			out.add(kv("Shape", e.shape().getName().getString()));
			out.add(kv("Colours", ColorListEditor.join(e.colors())));
			out.add(kv("Fade colours", ColorListEditor.join(e.fadeColors())));
			out.add(kv("Trail", e.hasTrail() ? "yes" : "no"));
			out.add(kv("Twinkle", e.hasTwinkle() ? "yes" : "no"));
			return out;
		}

		@Override
		protected String studioLabel() {
			return "Open Firework Star Studio…";
		}

		@Override
		protected String studioTooltip() {
			return "Edit shape, colours, fade colours, trail and twinkle of this firework star";
		}

		@Override
		protected void openStudio(EditorContext ctx) {
			Minecraft.getInstance().gui.setScreen(FireworksStudioScreen.forExplosion(currentScreen(), value(ctx), ctx.onValueChanged()::accept));
		}
	}

	// ------------------------------------------------------------------ banner patterns

	private static final class BannerPatternsModule extends SummaryModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.BANNER_PATTERNS;
		}

		private static BannerPatternLayers value(EditorContext ctx) {
			return ctx.currentValue() instanceof BannerPatternLayers b ? b : BannerPatternLayers.EMPTY;
		}

		@Override
		protected List<Component> summarize(EditorContext ctx) {
			BannerPatternLayers b = value(ctx);
			List<Component> out = new ArrayList<>();
			out.add(kv("Layers", b.layers().isEmpty() ? "none" : b.layers().size()
				+ (b.layers().size() > BannerStudioScreen.LOOM_LIMIT ? " (more than a loom allows)" : "")));
			int n = 1;
			for (BannerPatternLayers.Layer l : b.layers()) {
				out.add(Component.literal("  " + n++ + ". " + BannerStudioScreen.summary(l)).withStyle(ChatFormatting.AQUA));
			}
			return out;
		}

		@Override
		protected String studioLabel() {
			return "Open Banner Pattern Studio…";
		}

		@Override
		protected String studioTooltip() {
			return "Add, reorder and recolour banner pattern layers";
		}

		@Override
		protected void openStudio(EditorContext ctx) {
			Minecraft.getInstance().gui.setScreen(new BannerStudioScreen(currentScreen(), ctx.registries(), value(ctx), ctx.onValueChanged()::accept)
				.withBaseColor(BannerStudioScreen.baseColorOf(ctx.stack().get())));
		}
	}

	// ------------------------------------------------------------------ suspicious stew (inline)

	private static final class SuspiciousStewModule implements ComponentEditorModule {
		private final List<SuspiciousStewEffects.Entry> entries = new ArrayList<>();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.SUSPICIOUS_STEW_EFFECTS;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			entries.clear();
			if (ctx.currentValue() instanceof SuspiciousStewEffects s) {
				entries.addAll(s.effects());
			}
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading("Effects when eaten (" + entries.size() + ")");
			form.note("Works on anything that is eaten or drunk, always at level I. For other levels, chances or removing effects use consumable. The tooltip lists them only in Creative.");

			ctx.addWidget().accept(FormBuilder.severalDropdown(ctx.font(), x, form.y(), Math.min(200, width), "Choose effects", Choices.mobEffects(), "Choose effects…",
				entries.stream().map(e -> Choices.id(e.effect())).toList(), null, ids -> {
					List<SuspiciousStewEffects.Entry> next = de.cubenation.itemstudio.ui.Several.merge(entries, e -> Choices.id(e.effect()), ids, id -> {
						Holder<MobEffect> h = effect(id);
						return h == null ? null : new SuspiciousStewEffects.Entry(h, SuspiciousStewEffects.DEFAULT_DURATION);
					});
					entries.clear();
					entries.addAll(next);
					emit(ctx);
				}).withTooltipText("Choose the status effects it gives (new ones last " + seconds(SuspiciousStewEffects.DEFAULT_DURATION) + " s)"));
			form.gap(24);

			if (entries.isEmpty()) {
				form.note("No effects yet.");
			}
			for (int i = 0; i < entries.size(); i++) {
				int idx = i;
				SuspiciousStewEffects.Entry entry = entries.get(i);
				String name = entry.effect().value().getDisplayName().getString();
				int rowY = form.y();
				ctx.addWidget().accept(new TextLabel(x, rowY, width - 30, 18,
					Component.literal("Effect " + (i + 1) + ": " + name), COL_HEADING));
				ctx.addWidget().accept(new StyledButton(x + width - 22, rowY, 22, 18, Component.literal("×"), () -> {
					if (idx < entries.size()) {
						entries.remove(idx);
						ctx.commitAndRebuild(new SuspiciousStewEffects(List.copyOf(entries)));
					}
				}, 0xFFF87171).withTooltipText("Remove " + name));
				form.gap(20);
				form.dropdown("Effect", "Which status effect is applied.", Choices.mobEffects(), Choices.id(entry.effect()), name, false, e -> {
					Holder<MobEffect> h = effect(e.id());
					if (h == null || idx >= entries.size()) return;
					entries.set(idx, new SuspiciousStewEffects.Entry(h, entries.get(idx).duration()));
					emit(ctx);
				});
				form.number("Duration (s)", "How long the effect lasts, in seconds (20 ticks = 1 s). Vanilla flower stews last a few seconds.",
					entry.duration() / 20.0, 0.05, 1_000_000, 1, false, v -> {
						if (idx >= entries.size()) return;
						entries.set(idx, new SuspiciousStewEffects.Entry(entries.get(idx).effect(), Math.max(1, (int) Math.round(v * 20))));
						emit(ctx);
					});
				form.gap(4);
			}
		}

		private void emit(EditorContext ctx) {
			ctx.onValueChanged().accept(new SuspiciousStewEffects(List.copyOf(entries)));
		}

		private static String seconds(int ticks) {
			return FormBuilder.fmt(ticks / 20.0, false);
		}

		private static Holder<MobEffect> effect(String id) {
			Identifier rl = Identifier.tryParse(id);
			return rl == null ? null : BuiltInRegistries.MOB_EFFECT.get(rl).map(r -> (Holder<MobEffect>) r).orElse(null);
		}
	}

	// ------------------------------------------------------------------ ominous bottle (inline)

	private static final class OminousBottleModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.OMINOUS_BOTTLE_AMPLIFIER;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			int amp = ctx.currentValue() instanceof OminousBottleAmplifier o ? o.value() : 0;
			amp = Math.max(OminousBottleAmplifier.MIN_AMPLIFIER, Math.min(OminousBottleAmplifier.MAX_AMPLIFIER, amp));
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading("Ominous Bottle");
			form.note("Eating or drinking the item gives Bad Omen for " + (OminousBottleAmplifier.EFFECT_DURATION / 20 / 60) + " minutes.");

			List<RegistrySearchList.Entry> levels = new ArrayList<>();
			for (int a = OminousBottleAmplifier.MIN_AMPLIFIER; a <= OminousBottleAmplifier.MAX_AMPLIFIER; a++) {
				String name = "Bad Omen " + roman(a + 1);
				levels.add(new RegistrySearchList.Entry(Integer.toString(a), name, ItemStack.EMPTY, 0, name.toLowerCase(Locale.ROOT), "amplifier " + a));
			}
			form.dropdown("Bad Omen level", "Higher levels make the resulting raid or trial harder.", levels, Integer.toString(amp), "Bad Omen " + roman(amp + 1), false,
				e -> ctx.commitAndRebuild(new OminousBottleAmplifier(Integer.parseInt(e.id()))));
			form.note("Vanilla trial vaults and raid captains drop levels 1 – 5.");
		}

		private static String roman(int n) {
			return switch (n) {
				case 1 -> "I";
				case 2 -> "II";
				case 3 -> "III";
				case 4 -> "IV";
				case 5 -> "V";
				default -> String.valueOf(n);
			};
		}
	}
}
