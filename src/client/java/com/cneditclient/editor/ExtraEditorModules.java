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
			new ProfileModule()
		);
	}

	// --- Generic NBT / CustomData (custom_data, entity_data, block_entity_data, bucket_entity_data, etc.) ---
	private static final class CustomDataModule implements ComponentEditorModule {
		/** Latest valid value (updated by the SNBT box and the studio), so the studio never opens stale data. */
		private net.minecraft.nbt.CompoundTag latest = new net.minecraft.nbt.CompoundTag();
		private String snbtError = null;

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
			latest = cd.copyTag();
			snbtError = null;

			int boxH = Math.max(50, height - 58);
			FastMultiLineEditBox snbtBox = FastMultiLineEditBox.create(
				ctx.font(), x, y + 54, width, boxH,
				Component.literal("{}"), Component.literal("SNBT")
			);

			ctx.addWidget().accept(
				new StyledButton(x, y + 14, width, 20, Component.literal("✦ Open NBT Studio…"), () -> {
					net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
					mc.gui.setScreen(new com.cneditclient.ui.NbtStudioScreen(
						mc.gui.screen(),
						ComponentCodecHelper.getShortComponentId(ctx.type()),
						latest.copy(),
						updated -> {
							latest = updated.copy();
							snbtError = null;
							snbtBox.setValue(updated.toString());
							ctx.onValueChanged().accept(net.minecraft.world.item.component.CustomData.of(updated));
						}
					));
				}, 0xFF38BDF8).withTooltipText("Visual tree editor: see each entry's type, rename keys, add children of any type, "
					+ "edit values with validation and remove entries")
			);

			snbtBox.setValue(latest.toString());
			snbtBox.setValueListener(text -> {
				var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(), text.trim(), ctx.registries());
				if (parsed.result().isPresent()) {
					Object v = parsed.result().get();
					if (v instanceof net.minecraft.world.item.component.CustomData data) {
						latest = data.copyTag();
					}
					snbtError = null;
					ctx.onValueChanged().accept(v);
				} else {
					snbtError = parsed.error().map(e -> e.message()).orElse("Invalid SNBT");
				}
			});
			ctx.addWidget().accept(snbtBox);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "NBT / Custom Data:", x, y, 0xFF94A3B8);
			if (snbtError == null) {
				graphics.text(ctx.font(), "SNBT (applied while you type):  ✓ valid", x, y + 42, 0xFF4ADE80);
			} else {
				graphics.text(ctx.font(), ctx.font().plainSubstrByWidth("✗ Not applied: " + snbtError, width), x, y + 42, 0xFFF87171);
			}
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

}
