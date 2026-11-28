package com.cneditclient.editor;

import com.cneditclient.ComponentCodecHelper;
import com.cneditclient.ui.StyledButton;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.AdventureModePredicate;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.DeathProtection;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ClearAllStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.item.consume_effects.TeleportRandomlyConsumeEffect;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Additional modular Data Component editors:
 * - Armor Trim (pattern + material)
 * - Player Head Profile (username)
 * - Weapon (damage per attack, disable blocking seconds)
 * - Attack Range (min/max reach, creative reach, margin)
 * - Death Protection (Totem effects list: status effect, teleport, clear effects)
 * - Adventure Mode Predicates (can_break / can_place_on block list)
 */
public final class ExtraEditorModules {
	private ExtraEditorModules() {
	}

	public static List<ComponentEditorModule> all() {
		return List.of(
			new CustomDataModule(),
			new ArmorTrimModule(),
			new ProfileModule(),
			new WeaponModule(),
			new AttackRangeModule(),
			new DeathProtectionModule(),
			new AdventureBlocksModule()
		);
	}

	// --- Generic NBT / CustomData (custom_data, entity_data, block_entity_data, bucket_entity_data, etc.) ---
	private static final class CustomDataModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.CUSTOM_DATA
				|| type == DataComponents.BUCKET_ENTITY_DATA
				|| currentValue instanceof net.minecraft.world.item.component.CustomData;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			net.minecraft.world.item.component.CustomData cd = ctx.currentValue() instanceof net.minecraft.world.item.component.CustomData c
				? c : net.minecraft.world.item.component.CustomData.EMPTY;
			net.minecraft.nbt.CompoundTag tagCopy = cd.copyTag();

			ctx.addWidget().accept(
				new StyledButton(x, y + 14, width, 20, Component.literal("✦ Open NBT Tree Studio…"), () -> {
					net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
					mc.gui.setScreen(new com.cneditclient.ui.NbtStudioScreen(
						mc.gui.screen(),
						ComponentCodecHelper.getShortComponentId(ctx.type()),
						tagCopy,
						updated -> ctx.onValueChanged().accept(net.minecraft.world.item.component.CustomData.of(updated))
					));
				}, 0xFF38BDF8).withTooltipText("Open visual NBT Tree Studio (nested Compounds, Lists, Strings, Numbers)")
			);

			// Quick SNBT preview box below
			int boxH = Math.max(50, height - 46);
			FastMultiLineEditBox snbtBox = FastMultiLineEditBox.create(
				ctx.font(), x, y + 42, width, boxH,
				Component.literal("{}"), Component.literal("SNBT")
			);
			snbtBox.setValue(tagCopy.toString());
			snbtBox.setValueListener(text -> {
				var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(), text.trim(), ctx.registries());
				parsed.result().ifPresent(ctx.onValueChanged());
			});
			ctx.addWidget().accept(snbtBox);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "NBT / Custom Data:", x, y, 0xFF94A3B8);
		}
	}

	// --- Armor Trim (DataComponents.TRIM) ---
	private static final class ArmorTrimModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.TRIM || currentValue instanceof ArmorTrim;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			var matLookup = ctx.registries().lookup(Registries.TRIM_MATERIAL).orElse(null);
			var patLookup = ctx.registries().lookup(Registries.TRIM_PATTERN).orElse(null);
			if (matLookup == null || patLookup == null) {
				return;
			}
			List<Holder.Reference<TrimMaterial>> materials = matLookup.listElements().toList();
			List<Holder.Reference<TrimPattern>> patterns = patLookup.listElements().toList();
			if (materials.isEmpty() || patterns.isEmpty()) {
				return;
			}

			ArmorTrim current = ctx.currentValue() instanceof ArmorTrim t
				? t
				: new ArmorTrim(materials.getFirst(), patterns.getFirst());

			int matIdx = 0;
			for (int i = 0; i < materials.size(); i++) {
				if (materials.get(i).equals(current.material())) {
					matIdx = i;
					break;
				}
			}
			int patIdx = 0;
			for (int i = 0; i < patterns.size(); i++) {
				if (patterns.get(i).equals(current.pattern())) {
					patIdx = i;
					break;
				}
			}

			final int curMat = matIdx;
			final int curPat = patIdx;
			String matName = materials.get(curMat).key().identifier().getPath();
			String patName = patterns.get(curPat).key().identifier().getPath();

			int bw = Math.min(220, width);
			ctx.addWidget().accept(
				new StyledButton(x, y + 14, bw, 19, Component.literal("Pattern: " + patName), () -> {
					int next = (curPat + 1) % patterns.size();
					ctx.onValueChanged().accept(new ArmorTrim(materials.get(curMat), patterns.get(next)));
				}, 0xFF38BDF8).withTooltipText("Click to cycle Armor Trim Pattern")
			);

			ctx.addWidget().accept(
				new StyledButton(x, y + 40, bw, 19, Component.literal("Material: " + matName), () -> {
					int next = (curMat + 1) % materials.size();
					ctx.onValueChanged().accept(new ArmorTrim(materials.get(next), patterns.get(curPat)));
				}, 0xFF4ADE80).withTooltipText("Click to cycle Armor Trim Material")
			);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Armor Trim (Pattern & Material):", x, y, 0xFF94A3B8);
		}
	}

	// --- Player Head Profile (DataComponents.PROFILE) ---
	private static final class ProfileModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.PROFILE || currentValue instanceof ResolvableProfile;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			String currentName = "";
			if (ctx.currentValue() instanceof ResolvableProfile p) {
				currentName = p.name().orElse("");
			}
			int boxW = Math.min(200, width - 68);
			EditBox nameBox = new EditBox(ctx.font(), x, y + 14, boxW, 18, Component.literal("Player Name"));
			nameBox.setMaxLength(16);
			nameBox.setHint(Component.literal("Username (e.g. Notch)"));
			nameBox.setValue(currentName);
			ctx.addWidget().accept(nameBox);

			ctx.addWidget().accept(
				new StyledButton(x + boxW + 6, y + 14, 60, 18, Component.literal("Apply"), () -> {
					String name = nameBox.getValue().trim();
					if (!name.isEmpty()) {
						ctx.onValueChanged().accept(ResolvableProfile.createUnresolved(name));
						ctx.setStatusMessage().accept("Profile set to: " + name);
					}
				}, 0xFF4ADE80).withTooltipText("Set player head username")
			);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Player Head Profile (Username):", x, y, 0xFF94A3B8);
		}
	}

	// --- Weapon (DataComponents.WEAPON) ---
	private static final class WeaponModule implements ComponentEditorModule {
		private String error = null;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.WEAPON || currentValue instanceof Weapon;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			error = null;
			Weapon current = ctx.currentValue() instanceof Weapon w ? w : new Weapon(1, 0.0f);

			EditBox dmgBox = new EditBox(ctx.font(), x, y + 14, 90, 18, Component.literal("Durability Damage"));
			dmgBox.setValue(Integer.toString(current.itemDamagePerAttack()));
			EditBox shieldBox = new EditBox(ctx.font(), x + 110, y + 14, 90, 18, Component.literal("Disable Shield (s)"));
			shieldBox.setValue(String.format(Locale.ROOT, "%.1f", current.disableBlockingForSeconds()));

			Runnable apply = () -> {
				try {
					int dmg = Math.max(0, Integer.parseInt(dmgBox.getValue().trim()));
					float sec = Math.max(0.0f, Float.parseFloat(shieldBox.getValue().trim()));
					error = null;
					ctx.onValueChanged().accept(new Weapon(dmg, sec));
				} catch (NumberFormatException e) {
					error = "Invalid number";
				}
			};
			dmgBox.setResponder(t -> apply.run());
			shieldBox.setResponder(t -> apply.run());
			ctx.addWidget().accept(dmgBox);
			ctx.addWidget().accept(shieldBox);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Durability/Hit:", x, y, 0xFF94A3B8);
			graphics.text(ctx.font(), "Shield Disable (s):", x + 110, y, 0xFF94A3B8);
			if (error != null) {
				graphics.text(ctx.font(), error, x, y + 38, 0xFFF87171);
			}
		}
	}

	// --- Attack Range (DataComponents.ATTACK_RANGE) ---
	private static final class AttackRangeModule implements ComponentEditorModule {
		private String error = null;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.ATTACK_RANGE || currentValue instanceof AttackRange;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			error = null;
			AttackRange cur = ctx.currentValue() instanceof AttackRange r
				? r
				: new AttackRange(0.0f, 3.0f, 0.0f, 5.0f, 0.3f, 1.0f);

			EditBox minBox = new EditBox(ctx.font(), x, y + 14, 68, 17, Component.literal("Min"));
			minBox.setValue(String.format(Locale.ROOT, "%.2f", cur.minReach()));
			EditBox maxBox = new EditBox(ctx.font(), x + 76, y + 14, 68, 17, Component.literal("Max"));
			maxBox.setValue(String.format(Locale.ROOT, "%.2f", cur.maxReach()));
			EditBox cMaxBox = new EditBox(ctx.font(), x + 152, y + 14, 68, 17, Component.literal("Creative Max"));
			cMaxBox.setValue(String.format(Locale.ROOT, "%.2f", cur.maxCreativeReach()));

			Runnable apply = () -> {
				try {
					float min = Math.max(0f, Float.parseFloat(minBox.getValue().trim()));
					float max = Math.max(min, Float.parseFloat(maxBox.getValue().trim()));
					float cMax = Math.max(cur.minCreativeReach(), Float.parseFloat(cMaxBox.getValue().trim()));
					error = null;
					ctx.onValueChanged().accept(new AttackRange(min, max, cur.minCreativeReach(), cMax, cur.hitboxMargin(), cur.mobFactor()));
				} catch (NumberFormatException e) {
					error = "Invalid float";
				}
			};
			minBox.setResponder(t -> apply.run());
			maxBox.setResponder(t -> apply.run());
			cMaxBox.setResponder(t -> apply.run());
			ctx.addWidget().accept(minBox);
			ctx.addWidget().accept(maxBox);
			ctx.addWidget().accept(cMaxBox);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Min Reach:", x, y, 0xFF94A3B8);
			graphics.text(ctx.font(), "Max Reach:", x + 76, y, 0xFF94A3B8);
			graphics.text(ctx.font(), "Creative Max:", x + 152, y, 0xFF94A3B8);
			if (error != null) {
				graphics.text(ctx.font(), error, x, y + 38, 0xFFF87171);
			}
		}
	}

	// --- Death Protection (DataComponents.DEATH_PROTECTION) ---
	private static final class DeathProtectionModule implements ComponentEditorModule {
		private int effectIdx = 0;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.DEATH_PROTECTION || currentValue instanceof DeathProtection;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			DeathProtection cur = ctx.currentValue() instanceof DeathProtection dp
				? dp
				: new DeathProtection(List.of());
			List<ConsumeEffect> effects = new ArrayList<>(cur.deathEffects());

			// Active effects list (up to 4 rows)
			int ry = y + 14;
			for (int i = 0; i < Math.min(4, effects.size()); i++) {
				final int idx = i;
				ConsumeEffect ef = effects.get(i);
				String label = describeConsumeEffect(ef);
				int rowW = Math.max(80, width - 26);
				ctx.addWidget().accept(
					new StyledButton(x, ry, rowW, 17, Component.literal(label), () -> {})
						.withTooltipText(label)
				);
				ctx.addWidget().accept(
					new StyledButton(x + rowW + 4, ry, 20, 17, Component.literal("×").withColor(0xF87171), () -> {
						effects.remove(idx);
						ctx.onValueChanged().accept(new DeathProtection(List.copyOf(effects)));
					}).withTooltipText("Remove effect")
				);
				ry += 20;
			}

			// Quick-Add buttons
			int ay = Math.max(ry + 6, y + 100);
			List<Holder.Reference<MobEffect>> allMobEffects = BuiltInRegistries.MOB_EFFECT.listElements().toList();
			if (!allMobEffects.isEmpty()) {
				effectIdx = Math.max(0, Math.min(effectIdx, allMobEffects.size() - 1));
				Holder.Reference<MobEffect> picked = allMobEffects.get(effectIdx);
				String effName = picked.key().identifier().getPath();
				ctx.addWidget().accept(
					new StyledButton(x, ay, 118, 17, Component.literal("Effect: " + effName), () -> {
						effectIdx = (effectIdx + 1) % allMobEffects.size();
						ctx.onValueChanged().accept(cur);
					}).withTooltipText("Cycle status effect to add")
				);
				ctx.addWidget().accept(
					new StyledButton(x + 122, ay, 68, 17, Component.literal("+ Effect"), () -> {
						effects.add(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(picked, 20 * 30, 0), 1.0f));
						ctx.onValueChanged().accept(new DeathProtection(List.copyOf(effects)));
					}, 0xFF4ADE80).withTooltipText("Add 30s status effect on death")
				);
			}
			int ay2 = ay + 21;
			ctx.addWidget().accept(
				new StyledButton(x, ay2, 92, 17, Component.literal("+ Clear Effects"), () -> {
					effects.add(ClearAllStatusEffectsConsumeEffect.INSTANCE);
					ctx.onValueChanged().accept(new DeathProtection(List.copyOf(effects)));
				}, 0xFF38BDF8).withTooltipText("Clear all status effects on death")
			);
			ctx.addWidget().accept(
				new StyledButton(x + 96, ay2, 94, 17, Component.literal("+ Teleport (16m)"), () -> {
					effects.add(new TeleportRandomlyConsumeEffect());
					ctx.onValueChanged().accept(new DeathProtection(List.copyOf(effects)));
				}, 0xFF38BDF8).withTooltipText("Randomly teleport on death")
			);
		}

		private static String describeConsumeEffect(ConsumeEffect ef) {
			if (ef instanceof ClearAllStatusEffectsConsumeEffect) {
				return "Clear All Effects";
			}
			if (ef instanceof TeleportRandomlyConsumeEffect tp) {
				return "Teleport (" + tp.diameter() + "m)";
			}
			if (ef instanceof ApplyStatusEffectsConsumeEffect app) {
				if (app.effects().isEmpty()) return "Apply Effects (0)";
				MobEffectInstance first = app.effects().getFirst();
				String id = first.getEffect().unwrapKey().map(k -> k.identifier().getPath()).orElse("effect");
				return "Apply " + id + " " + (first.getAmplifier() + 1) + " (" + (first.getDuration() / 20) + "s)";
			}
			return ef.getClass().getSimpleName();
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Death Protection Effects (Totem):", x, y, 0xFF94A3B8);
		}
	}

	// --- Adventure Mode Predicates (can_break / can_place_on) ---
	private static final class AdventureBlocksModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.CAN_BREAK || type == DataComponents.CAN_PLACE_ON || currentValue instanceof AdventureModePredicate;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			int boxW = Math.max(110, width - 66);
			RegistrySearchList.SearchEditBox blockBox = new RegistrySearchList.SearchEditBox(ctx.font(), x, y + 14, boxW, 18, Component.literal("Block ID"));
			blockBox.setHint(Component.literal("Search block (Tab = autocomplete)…"));

			Runnable addBlockAction = () -> {
				String raw = blockBox.getValue().trim();
				if (raw.isEmpty()) return;
				Identifier id = Identifier.tryParse(raw.contains(":") ? raw : "minecraft:" + raw);
				if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
					ctx.setStatusMessage().accept("Unknown block: " + raw);
					return;
				}
				String curSnbt = ctx.currentValue() != null
					? ComponentCodecHelper.encodeToSnbt(ctx.type(), ctx.currentValue(), ctx.registries())
					: "[]";
				String entry = "{blocks:\"" + id + "\"}";
				String nextSnbt = curSnbt.endsWith("]")
					? (curSnbt.equals("[]") ? "[" + entry + "]" : curSnbt.substring(0, curSnbt.length() - 1) + "," + entry + "]")
					: "[" + entry + "]";
				var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(), nextSnbt, ctx.registries());
				if (parsed.result().isPresent()) {
					ctx.onValueChanged().accept(parsed.result().get());
					blockBox.setValue("");
					ctx.setStatusMessage().accept("Added block: " + id.getPath());
				}
			};

			List<RegistrySearchList.Entry> blockEntries = new ArrayList<>();
			for (Identifier id : BuiltInRegistries.BLOCK.keySet()) {
				var block = BuiltInRegistries.BLOCK.getValue(id);
				net.minecraft.world.item.ItemStack icon = new net.minecraft.world.item.ItemStack(block.asItem());
				blockEntries.add(RegistrySearchList.Entry.ofItem(id.toString(), block.getName().getString(), icon));
			}

			int listY = y + 54;
			int listH = Math.max(60, height - 58);
			RegistrySearchList list = new RegistrySearchList(ctx.font(), x, listY, width, listH, blockEntries, entry -> {
				blockBox.setValue(entry.id());
				addBlockAction.run();
			});
			blockBox.linkList(list);
			blockBox.setResponder(list::setFilter);

			ctx.addWidget().accept(blockBox);
			ctx.addWidget().accept(
				new StyledButton(x + boxW + 6, y + 14, 58, 18, Component.literal("+ Add"), addBlockAction, 0xFF4ADE80)
					.withTooltipText("Add block to Adventure Mode predicate")
			);
			ctx.addWidget().accept(list);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Allowed Blocks (Adventure Mode):", x, y, 0xFF94A3B8);
			if (ctx.currentValue() != null) {
				String snbt = ComponentCodecHelper.encodeToSnbt(ctx.type(), ctx.currentValue(), ctx.registries());
				String trimmed = snbt.length() > 60 ? snbt.substring(0, 57) + "..." : snbt;
				graphics.text(ctx.font(), "Current: " + trimmed, x, y + 38, 0xFF94A3B8);
			}
		}
	}
}
