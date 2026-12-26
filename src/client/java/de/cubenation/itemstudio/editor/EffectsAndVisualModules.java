package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ui.BannerStudioScreen;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.ColorListEditor;
import de.cubenation.itemstudio.ui.FireworksStudioScreen;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.StudioColors;
import de.cubenation.itemstudio.ui.StyledButton;
import de.cubenation.itemstudio.ui.TextLabel;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.component.OminousBottleAmplifier;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import net.minecraft.world.level.block.entity.BannerPatternLayers;

import java.util.ArrayList;
import java.util.List;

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

	private static Screen currentScreen() {
		return Minecraft.getInstance().gui.screen();
	}

	private static Component kv(String key, String value) {
		return Component.literal(key + ": ").withStyle(ChatFormatting.GRAY).append(Component.literal(value).withStyle(ChatFormatting.WHITE));
	}

	/** Read-only summary + "open studio" button (same pattern as in StudioModules). */
	private abstract static class SummaryModule implements ComponentEditorModule {
		private List<Component> lines = List.of();

		protected abstract List<Component> summarize(EditorContext ctx);

		protected abstract String studioLabel();

		protected abstract String studioTooltip();

		protected abstract void openStudio(EditorContext ctx);

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			lines = summarize(ctx);
			ctx.addWidget().accept(new StyledButton(x, y, width, 20, Component.literal("✦ " + studioLabel()), () -> openStudio(ctx), 0xFF38BDF8)
				.withTooltipText(studioTooltip()));
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			int py = y + 28;
			graphics.text(ctx.font(), "Read-only overview — edit in the studio:", x, py, 0xFF64748B);
			py += 14;
			for (Component line : lines) {
				if (py + 10 > y + height) {
					graphics.text(ctx.font(), "…", x + 4, py, 0xFF94A3B8);
					break;
				}
				graphics.text(ctx.font(), ctx.font().plainSubstrByWidth(line.getString(), width - 8).equals(line.getString()) ? line
					: Component.literal(ctx.font().plainSubstrByWidth(line.getString(), width - 16) + "…"), x + 4, py, 0xFFE2E8F0);
				py += 12;
			}
		}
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

			ctx.addWidget().accept(FormBuilder.actionDropdown(ctx.font(), x, form.y(), Math.min(200, width), "effect to add",
				Choices.mobEffects(), "+ Add effect", false, e -> {
					Holder<MobEffect> h = effect(e.id());
					if (h == null) return;
					entries.add(new SuspiciousStewEffects.Entry(h, SuspiciousStewEffects.DEFAULT_DURATION));
					emit(ctx);
				}).withTooltipText("Add a status effect the stew gives when eaten (default " + seconds(SuspiciousStewEffects.DEFAULT_DURATION) + " s)"));
			form.gap(24);

			if (entries.isEmpty()) {
				form.note("No effects: the stew behaves like normal mushroom stew.");
			}
			for (int i = 0; i < entries.size(); i++) {
				if (form.y() + 66 > y + height) {
					form.note("… " + (entries.size() - i) + " more (use SNBT mode to see all)");
					break;
				}
				int idx = i;
				SuspiciousStewEffects.Entry entry = entries.get(i);
				String name = entry.effect().value().getDisplayName().getString();
				int rowY = form.y();
				ctx.addWidget().accept(new TextLabel(x, rowY, width - 30, 18,
					Component.literal("Effect " + (i + 1) + ": " + name), StudioColors.COL_HEADING));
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
			form.note("Drinking gives Bad Omen for " + (OminousBottleAmplifier.EFFECT_DURATION / 20 / 60) + " minutes.");

			int levels = OminousBottleAmplifier.MAX_AMPLIFIER - OminousBottleAmplifier.MIN_AMPLIFIER + 1;
			int gap = 4;
			int bw = Math.max(24, (width - gap * (levels - 1)) / levels);
			int by = form.y();
			ctx.addWidget().accept(new TextLabel(x, by, width, 10, Component.literal("Bad Omen level (click to choose):"), StudioColors.COL_LABEL));
			by += 12;
			for (int i = 0; i < levels; i++) {
				int value = OminousBottleAmplifier.MIN_AMPLIFIER + i;
				ctx.addWidget().accept(new StyledButton(x + i * (bw + gap), by, bw, 18, Component.literal(roman(value + 1)),
					() -> ctx.commitAndRebuild(new OminousBottleAmplifier(value)), 0xFF8B5CF6)
					.setHighlighted(value == amp)
					.withTooltipText("Bad Omen " + (value + 1) + " (amplifier " + value + ")"));
			}
			form.gap(by + 24 - form.y());
			form.number("Bad Omen level", "Level of the Bad Omen effect (1 – 5). Stored as amplifier = level − 1. "
					+ "Higher levels make the resulting raid or trial harder.",
				amp + 1, 1, levels, 1, true, v -> ctx.onValueChanged().accept(new OminousBottleAmplifier((int) v - 1)));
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
