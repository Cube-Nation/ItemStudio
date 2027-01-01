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
import net.minecraft.world.item.ItemStack;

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

	/** What a vanilla provider does. They are server data, so the client may know neither the ids nor the values. */
	private record Preset(String id, String name, String value, String detail) {
	}

	private static Preset compost(String id, String name, int chance) {
		return new Preset("compostable/" + id, name, chance + " %", chance == 100 ? "Always adds one layer." : chance + " % chance to add one layer. An empty composter always gets its first layer.");
	}

	private static Preset burn(String id, String name, int ticks) {
		return new Preset("cooking/time_" + id, name, ticks + " ticks · " + smelts(ticks), ticks + " ticks: " + burnTime(ticks) + "\nHalf as long in a blast furnace or smoker, which are twice as fast.");
	}

	private static String smelts(double ticks) {
		String items = FormBuilder.fmt(Math.round(ticks / 20) / 10.0, false);
		return items + (items.equals("1") ? " item" : " items");
	}

	private static String burnTime(double ticks) {
		return FormBuilder.fmt(Math.round(ticks / 2) / 10.0, false) + " s in a furnace, enough to smelt " + smelts(ticks) + ".";
	}

	private static final List<Preset> PRESETS = List.of(
		compost("low", "Low", 30), compost("low_medium", "Low to medium", 50), compost("medium", "Medium", 65), compost("medium_high", "Medium to high", 85),
		compost("always_add_one", "Always", 100),
		burn("bamboo", "Bamboo", 50), burn("wool_slabs", "Wool slabs", 50), burn("wool_carpets", "Wool carpets", 67), burn("dry_plants", "Dry plants", 100),
		burn("wood_items_extra_small", "Wooden items, extra small", 100), burn("wool", "Wool", 100), burn("wood_slabs", "Wooden slabs", 150),
		burn("wood_items_large", "Wooden items, large", 200), burn("roots", "Roots", 300), burn("wood_blocks", "Wooden blocks", 300),
		burn("wood_items_small", "Wooden items, small", 300), burn("hanging_signs", "Hanging signs", 800), burn("boats", "Boats", 1200), burn("coal", "Coal", 1600),
		burn("blaze_rod", "Blaze rod", 2400), burn("dried_kelp_block", "Dried kelp block", 4001), burn("coal_block", "Block of coal", 16000), burn("lava_bucket", "Lava bucket", 20000),
		new Preset("cooking/speed_default", "Default", "×1 or ×2", "Normal speed in a furnace, twice as fast in a blast furnace or smoker."),
		new Preset("cooking/normal_speed_multiplier", "Normal", "×1", "Normal speed everywhere, so blast furnaces and smokers lose their advantage."),
		new Preset("cooking/fast_speed_multiplier", "Fast", "×2", "Twice as fast everywhere, also in a normal furnace."),
		new Preset("brewing/uses_default", "Default", "20 potions", "Like blaze powder: enough for 20 brewing operations."),
		new Preset("brewing/speed_default", "Default", "×1", "Like blaze powder: normal brewing speed."));

	private record Field(String key, boolean integer, String label, String tooltip, double min, double max, double step, String presetFolder) {
	}

	private static Map<DataComponentType<?>, Spec> specs() {
		Map<DataComponentType<?>, Spec> m = new LinkedHashMap<>();
		m.put(DataComponents.COMPOSTABLE, new Spec(List.of(
			new Field("layers", true, "Compost layers",
				"How many composter layers the item adds (0 = none). For a chance, use a preset.",
				0, 7, 1, "compostable/")), "Preset: a chance to add one layer. Fixed value: every item adds this many layers, without chance. 7 layers fill an empty composter."));
		m.put(DataComponents.COOKING_FUEL, new Spec(List.of(
			new Field("burn_time", true, "Burn time (ticks)",
				"How long the fuel burns in a furnace (20 ticks = 1 s; coal: 1600 = 8 items).", 0, 1_000_000, 100, "cooking/time_"),
			new Field("speed_multiplier", false, "Speed multiplier",
				"Smelting speed while this fuel burns (1 = normal).", 0, 100, 0.25, "cooking/")), "Presets take the furnace into account: blast furnaces and smokers burn the fuel twice as fast and cook twice as fast. Fixed values are the same everywhere."));
		m.put(DataComponents.BREWING_FUEL, new Spec(List.of(
			new Field("uses", true, "Brewing uses",
				"How many brewing operations one item fuels (blaze powder: 20).", 0, 1_000_000, 1, "brewing/uses"),
			new Field("speed_multiplier", false, "Speed multiplier",
				"Brewing speed with this fuel (1 = normal).", 0, 100, 0.25, "brewing/speed")), "The presets are the values of blaze powder."));
		return m;
	}

	private record Spec(List<Field> fields, String note) {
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
			Spec spec = specs().get(ctx.type());
			form.note(spec.note());
			for (Field f : spec.fields()) {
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
					presetOptions(ctx, f), presetId, preset ? "● " + presetName(ctx, presetId, width - half - 40) : "Preset…", true, e -> {
						current.put(f.key(), StringTag.valueOf(e.id()));
						commit(ctx, current);
					}).withTooltipText("Use a value of the game or a data pack instead of a fixed number"));
				form.gap(22);
				if (preset) {
					Preset known = preset(presetId);
					form.note(known == null ? "Uses " + presetId + "." : known.detail());
				} else {
					double val = tag instanceof NumericTag n ? n.doubleValue() : 0;
					form.number(f.integer() ? switch (f.key()) {
						case "layers" -> "Layers";
						case "burn_time" -> "Ticks";
						default -> "Uses";
					} : "Value ×", f.tooltip(), val, f.min(), f.max(), f.step(), f.integer(), v -> {
						current.put(f.key(), f.integer() ? IntTag.valueOf((int) v) : FloatTag.valueOf((float) v));
						var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(), current.toString(), ctx.registries());
						parsed.result().ifPresent(ctx.onValueChanged());
					});
				}
			}
			if (ctx.type() == DataComponents.COOKING_FUEL) {
				ctx.addWidget().accept(new TextLabel(x, form.y(), width, 10,
					Component.literal("Coal burns 1600 ticks, a lava bucket 20000."), COL_MUTED));
			}
		}

		private static Preset preset(String id) {
			return PRESETS.stream().filter(p -> id.equals("minecraft:" + p.id())).findFirst().orElse(null);
		}

		/** With the value if there is room for it. */
		private static String presetName(EditorContext ctx, String id, int room) {
			Preset known = preset(id);
			if (known == null) return Choices.shortId(id);
			String full = known.name() + " (" + known.value() + ")";
			return ctx.font().width(full) <= room ? full : known.name();
		}

		/** The presets made for this field, weakest first, with the vanilla items that use them; then everything from data packs. */
		private static List<RegistrySearchList.Entry> presetOptions(EditorContext ctx, Field f) {
			List<RegistrySearchList.Entry> out = new ArrayList<>();
			Map<String, List<ItemStack>> users = users(ctx, f);
			for (Preset p : PRESETS) {
				// whole numbers and factors have different registries, "cooking/" has both
				if (!p.id().startsWith(f.presetFolder()) || f.integer() == p.id().contains("speed")) continue;
				String id = "minecraft:" + p.id();
				List<ItemStack> items = users.getOrDefault(id, List.of());
				String names = Choices.members(items.stream().map(i -> i.getHoverName().getString()).toList(), 30);
				out.add(new RegistrySearchList.Entry(id, p.name(), items.isEmpty() ? ItemStack.EMPTY : items.getFirst(), 0,
					(p.name() + " " + p.value() + " " + id + " " + String.join(" ", items.stream().map(i -> i.getHoverName().getString()).toList())).toLowerCase(java.util.Locale.ROOT),
					p.value(), p.detail() + (items.isEmpty() ? "" : "\n\nUsed by: " + names)));
			}
			for (var e : f.integer() ? Choices.registry(ctx.registries(), Registries.CONTEXT_INT_PROVIDER) : Choices.registry(ctx.registries(), Registries.CONTEXT_FLOAT_PROVIDER)) {
				if (!e.id().startsWith("minecraft:")) out.add(e);
			}
			return out;
		}

		/** The items that have each preset by themselves. */
		private static final Map<String, Map<String, List<ItemStack>>> USERS = new java.util.HashMap<>();

		@SuppressWarnings("unchecked")
		private static Map<String, List<ItemStack>> users(EditorContext ctx, Field f) {
			return USERS.computeIfAbsent(ctx.type() + "/" + f.key(), k -> {
				Map<String, List<ItemStack>> out = new java.util.HashMap<>();
				for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
					Object value = item.components().get(ctx.type());
					if (value == null) continue;
					ComponentCodecHelper.encodeToNbt((DataComponentType<Object>) ctx.type(), value, ctx.registries()).result().ifPresent(tag -> {
						if (tag instanceof CompoundTag c && c.get(f.key()) instanceof StringTag id) out.computeIfAbsent(id.value(), i -> new ArrayList<>()).add(new ItemStack(item));
					});
				}
				return out;
			});
		}

		private static void commit(EditorContext ctx, CompoundTag tag) {
			var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(), tag.toString(), ctx.registries());
			if (parsed.result().isPresent()) {
				ctx.commitAndRebuild(parsed.result().get());
			} else {
				ctx.setStatusMessage().accept("Not accepted by the game: " + ComponentCodecHelper.shortError(parsed.error().map(e -> e.message()).orElse(null)));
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
			form.number("Nutrition", "How much a villager's food level rises when it eats this (bread: 4, potato/carrot/beetroot: 1). Villagers need 12 to breed.",
				cur, 0, 1000, 1, true, v -> ctx.onValueChanged().accept(new VillagerFood((int) v)));
			form.note("Villagers only pick up items that have this component.");
		}
	}
}
