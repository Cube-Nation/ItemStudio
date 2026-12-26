package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.StyledButton;
import de.cubenation.itemstudio.ui.TextLabel;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.VillagerFood;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Editors for the components added in 26.x: compostable, cooking_fuel, brewing_fuel, villager_food.
 * <p>
 * The fuel/compost values are "resolvable numbers": either a fixed number or a reference to a
 * data-driven {@code context_int_provider} / {@code context_float_provider} (vanilla uses these for
 * the composter chance and furnace speed rules). Each field offers both.
 */
public final class NewComponentModules {
	private NewComponentModules() {
	}

	public static List<ComponentEditorModule> all() {
		return List.of(new ResolvableModule(), new VillagerFoodModule());
	}

	/** Vanilla provider ids (context providers are server data and may be missing from the client registry). */
	private static final List<String> VANILLA_INT_PROVIDERS = List.of(
		"compostable/low", "compostable/low_medium", "compostable/medium", "compostable/medium_high", "compostable/always_add_one",
		"cooking/time_coal", "cooking/time_coal_block", "cooking/time_blaze_rod", "cooking/time_lava_bucket", "cooking/time_dried_kelp_block",
		"cooking/time_bamboo", "cooking/time_boats", "cooking/time_dry_plants", "cooking/time_hanging_signs", "cooking/time_roots",
		"cooking/time_wood_blocks", "cooking/time_wood_items_large", "cooking/time_wood_items_small", "cooking/time_wood_items_extra_small",
		"cooking/time_wood_slabs", "cooking/time_wool", "cooking/time_wool_carpets", "cooking/time_wool_slabs",
		"brewing/uses_default");
	private static final List<String> VANILLA_FLOAT_PROVIDERS = List.of(
		"cooking/speed_default", "cooking/normal_speed_multiplier", "cooking/fast_speed_multiplier", "brewing/speed_default");

	private record Field(String key, boolean integer, String label, String tooltip, double min, double max, double step, String presetFolder) {
	}

	private static Map<DataComponentType<?>, List<Field>> specs() {
		Map<DataComponentType<?>, List<Field>> m = new LinkedHashMap<>();
		m.put(DataComponents.COMPOSTABLE, List.of(
			new Field("layers", true, "Compost layers",
				"How many composter layers the item adds (0 = none). Vanilla uses chance presets, e.g. medium = 65 % for 1 layer.",
				0, 7, 1, "compostable/")));
		m.put(DataComponents.COOKING_FUEL, List.of(
			new Field("burn_time", true, "Burn time (ticks)",
				"How long the fuel burns in a furnace (20 ticks = 1 s; coal: 1600 = 8 items).", 0, 1_000_000, 100, "cooking/time_"),
			new Field("speed_multiplier", false, "Speed multiplier",
				"Smelting speed while this fuel burns (1 = normal).", 0, 100, 0.25, "cooking/")));
		m.put(DataComponents.BREWING_FUEL, List.of(
			new Field("uses", true, "Brewing uses",
				"How many brewing operations one item fuels (blaze powder: 20).", 0, 1_000_000, 1, "brewing/uses"),
			new Field("speed_multiplier", false, "Speed multiplier",
				"Brewing speed with this fuel (1 = normal).", 0, 100, 0.25, "brewing/speed")));
		return m;
	}

	private static final class ResolvableModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return specs().containsKey(type);
		}

		@Override
		@SuppressWarnings("unchecked")
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			CompoundTag current = ctx.currentValue() == null ? new CompoundTag()
				: ComponentCodecHelper.encodeToNbt((DataComponentType<Object>) ctx.type(), ctx.currentValue(), ctx.registries())
				.result().filter(t -> t instanceof CompoundTag).map(t -> ((CompoundTag) t).copy()).orElse(new CompoundTag());

			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.note("Each value is either a fixed number or a vanilla preset (data-driven provider, e.g. random chance or faster burning in a blast furnace).");
			for (Field f : specs().get(ctx.type())) {
				Tag tag = current.get(f.key());
				boolean preset = tag instanceof StringTag;
				form.heading(f.label());
				int half = (width - 4) / 2;
				StyledButton fixedBtn = new StyledButton(x, form.y(), half, 18, Component.literal((preset ? "" : "● ") + "Fixed value"), () -> {
					if (tag instanceof StringTag) {
						current.put(f.key(), f.integer() ? IntTag.valueOf((int) Math.max(f.min(), 1)) : FloatTag.valueOf(1f));
						commit(ctx, current);
					}
				}).setHighlighted(!preset).withTooltipText("Use a constant number");
				ctx.addWidget().accept(fixedBtn);
				String presetId = tag instanceof StringTag s ? s.value() : "";
				ctx.addWidget().accept(FormBuilder.dropdownButton(ctx.font(), x + half + 4, form.y(), width - half - 4, f.label() + " preset",
					presetOptions(ctx, f), presetId, preset ? "● " + Choices.shortId(presetId) : "Preset…", true, e -> {
						current.put(f.key(), StringTag.valueOf(e.id()));
						commit(ctx, current);
					}).withTooltipText("Use a vanilla/datapack provider instead of a fixed number"));
				form.gap(22);
				if (preset) {
					form.note("Uses preset " + presetId + ".");
				} else {
					double val = tag instanceof NumericTag n ? n.doubleValue() : 0;
					form.number(f.integer() ? "Value" : "Value ×", f.tooltip(), val, f.min(), f.max(), f.step(), f.integer(), v -> {
						current.put(f.key(), f.integer() ? IntTag.valueOf((int) v) : FloatTag.valueOf((float) v));
						var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(), current.toString(), ctx.registries());
						parsed.result().ifPresent(ctx.onValueChanged());
					});
				}
			}
			if (ctx.type() == DataComponents.COOKING_FUEL) {
				ctx.addWidget().accept(new TextLabel(x, form.y(), width, 10,
					Component.literal("Reference: coal 1600, blaze rod 2400, lava bucket 20000 ticks."), COL_MUTED));
			}
		}

		private static List<de.cubenation.itemstudio.editor.RegistrySearchList.Entry> presetOptions(EditorContext ctx, Field f) {
			List<de.cubenation.itemstudio.editor.RegistrySearchList.Entry> out = new ArrayList<>(
				f.integer() ? Choices.registry(ctx.registries(), Registries.CONTEXT_INT_PROVIDER)
					: Choices.registry(ctx.registries(), Registries.CONTEXT_FLOAT_PROVIDER));
			for (String id : f.integer() ? VANILLA_INT_PROVIDERS : VANILLA_FLOAT_PROVIDERS) {
				String full = "minecraft:" + id;
				if (out.stream().noneMatch(e -> e.id().equals(full))) {
					out.add(de.cubenation.itemstudio.editor.RegistrySearchList.Entry.of(full, id));
				}
			}
			out.sort((a, b) -> {
				boolean ma = a.id().contains(f.presetFolder());
				boolean mb = b.id().contains(f.presetFolder());
				return ma != mb ? (ma ? -1 : 1) : a.id().compareTo(b.id());
			});
			return out;
		}

		private static void commit(EditorContext ctx, CompoundTag tag) {
			var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(), tag.toString(), ctx.registries());
			if (parsed.result().isPresent()) {
				ctx.commitAndRebuild(parsed.result().get());
			} else {
				ctx.setStatusMessage().accept("Not accepted by the game: " + parsed.error().map(e -> e.message()).orElse("?"));
			}
		}
	}

	private static final class VillagerFoodModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.VILLAGER_FOOD;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			int cur = ctx.currentValue() instanceof VillagerFood v ? v.nutrition() : 1;
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.number("Food value", "How much a villager's food level rises when it eats this (bread: 4, potato/carrot/beetroot: 1). Villagers need 12 to breed.",
				cur, 0, 1000, 1, true, v -> ctx.onValueChanged().accept(new VillagerFood((int) v)));
			form.note("Villagers only pick up items that have this component.");
		}
	}
}
