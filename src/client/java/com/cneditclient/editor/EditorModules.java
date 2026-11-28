package com.cneditclient.editor;

import com.cneditclient.ComponentCodecHelper;
import com.cneditclient.MiniMessageParser;
import com.cneditclient.ui.SpritePickerScreen;
import com.cneditclient.ui.StyledButton;
import com.cneditclient.ui.TextStudioScreen;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Unit;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.component.UseCooldown;
import net.minecraft.world.item.enchantment.Enchantable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.equipment.Equippable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.SequencedSet;

/**
 * Built-in modular editors for common Data Components plus MiniMessage Rich-Text & SNBT fallback.
 */
public final class EditorModules {
	private static final List<ComponentEditorModule> SPECIALIZED = buildSpecialized();

	private static List<ComponentEditorModule> buildSpecialized() {
		List<ComponentEditorModule> list = new ArrayList<>(List.of(
			new UnitModule(),
			new BooleanModule(),
			new IntegerModule(),
			new RarityModule(),
			new TextComponentModule(),
			new LoreModule(),
			new AttributeModifiersModule(),
			new EnchantmentsModule(),
			new TooltipDisplayModule(),
			new DyedColorModule(),
			new FoodModule(),
			new ConsumableModule(),
			new EquippableModule(),
			new UseCooldownModule(),
			new IdentifierModule(),
			new EnchantableModule(),
			new DyeColorModule(),
			new PotionContentsModule()
		));
		list.addAll(ExtraEditorModules.all());
		return List.copyOf(list);
	}

	private static final SnbtFallbackModule SNBT_FALLBACK = new SnbtFallbackModule();

	private EditorModules() {
	}

	public static boolean hasSpecialized(DataComponentType<?> type, Object value) {
		for (ComponentEditorModule module : SPECIALIZED) {
			if (module.supports(type, value)) {
				return true;
			}
		}
		return false;
	}

	public static ComponentEditorModule resolve(DataComponentType<?> type, Object value, boolean forceSnbt) {
		if (!forceSnbt) {
			for (ComponentEditorModule module : SPECIALIZED) {
				if (module.supports(type, value)) {
					return module;
				}
			}
		}
		return SNBT_FALLBACK;
	}

	private static String holderShortName(Holder<?> holder) {
		return holder.unwrapKey().map(k -> k.identifier().getPath()).orElse("unknown");
	}

	private static String formatNumber(double value) {
		if (Math.abs(value - Math.rint(value)) < 1e-6) {
			return Long.toString(Math.round(value));
		}
		return String.format(Locale.ROOT, "%.2f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	private static String trimToWidth(ComponentEditorModule.EditorContext ctx, String text, int maxWidth) {
		if (ctx.font().width(text) <= maxWidth) {
			return text;
		}
		return ctx.font().plainSubstrByWidth(text, Math.max(8, maxWidth - ctx.font().width("…"))) + "…";
	}

	private static Integer parseHexRgb(String raw) {
		if (raw == null) {
			return null;
		}
		String s = raw.trim();
		if (s.startsWith("#")) {
			s = s.substring(1);
		} else if (s.startsWith("0x") || s.startsWith("0X")) {
			s = s.substring(2);
		}
		if (s.length() != 6) {
			return null;
		}
		try {
			return Integer.parseInt(s, 16) & 0xFFFFFF;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	// --- Unit (e.g. unbreakable, glider) ---
	private static final class UnitModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return currentValue instanceof Unit || type == DataComponents.UNBREAKABLE || type == DataComponents.GLIDER;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.fill(x, y, x + width, y + 36, 0x3322C55E);
			graphics.text(ctx.font(), Component.translatable("ici.module.unit.active"), x + 10, y + 8, 0xFF86EFAC);
			graphics.text(ctx.font(), Component.translatable("ici.module.unit.hint"), x + 10, y + 21, 0xFFCBD5E1);
		}
	}

	// --- Boolean (e.g. enchantment_glint_override) ---
	private static final class BooleanModule implements ComponentEditorModule {
		private boolean value;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return currentValue instanceof Boolean || type == DataComponents.ENCHANTMENT_GLINT_OVERRIDE;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			value = ctx.currentValue() instanceof Boolean b && b;
			int bw = Math.min(200, width);
			StyledButton[] holder = new StyledButton[1];
			holder[0] = new StyledButton(x, y, bw, 20, boolLabel(value), () -> {
				value = !value;
				holder[0].setMessage(boolLabel(value));
				holder[0].setHighlighted(value);
				ctx.onValueChanged().accept(value);
			}, 0xFF4ADE80)
				.setHighlighted(value)
				.withTooltipText("Toggle boolean value ON or OFF");
			ctx.addWidget().accept(holder[0]);
		}

		private static Component boolLabel(boolean val) {
			return Component.translatable("ici.module.bool.label")
				.append(": ")
				.append(Component.literal(val ? "ON" : "OFF").withStyle(val ? ChatFormatting.GREEN : ChatFormatting.RED));
		}
	}

	// --- Integer (damage, max_damage, max_stack_size, repair_cost) ---
	private static final class IntegerModule implements ComponentEditorModule {
		private String errorText = null;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return currentValue instanceof Integer
				|| type == DataComponents.DAMAGE
				|| type == DataComponents.MAX_DAMAGE
				|| type == DataComponents.MAX_STACK_SIZE
				|| type == DataComponents.REPAIR_COST;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			errorText = null;
			int current = ctx.currentValue() instanceof Integer i ? i : 0;

			EditBox box = new EditBox(ctx.font(), x, y, Math.min(160, width), 20, Component.literal("Value"));
			box.setValue(Integer.toString(current));
			box.setResponder(text -> {
				try {
					int parsed = Integer.parseInt(text.trim());
					if (ctx.type() == DataComponents.MAX_STACK_SIZE && (parsed < 1 || parsed > 99)) {
						errorText = "1 .. 99";
						return;
					}
					if (parsed < 0) {
						errorText = ">= 0";
						return;
					}
					errorText = null;
					ctx.onValueChanged().accept(parsed);
				} catch (NumberFormatException e) {
					errorText = "Invalid integer";
				}
			});
			ctx.addWidget().accept(box);

			int btnY = y + 26;
			int[] deltas = {-10, -1, 1, 10};
			int bx = x;
			for (int d : deltas) {
				String label = d > 0 ? "+" + d : Integer.toString(d);
				int accent = d > 0 ? 0xFF4ADE80 : 0xFFF87171;
				ctx.addWidget().accept(
					new StyledButton(bx, btnY, 38, 20, Component.literal(label), () -> {
						int base = 0;
						try {
							base = Integer.parseInt(box.getValue().trim());
						} catch (NumberFormatException ignored) {
						}
						int next = Math.max(ctx.type() == DataComponents.MAX_STACK_SIZE ? 1 : 0, base + d);
						if (ctx.type() == DataComponents.MAX_STACK_SIZE) {
							next = Math.min(99, next);
						}
						box.setValue(Integer.toString(next));
					}, accent).withTooltipText("Adjust value by " + label)
				);
				bx += 42;
			}
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			if (errorText != null) {
				graphics.text(ctx.font(), errorText, x, y + 52, 0xFFF87171);
			}
		}
	}

	// --- Rarity ---
	private static final class RarityModule implements ComponentEditorModule {
		private Rarity current = Rarity.COMMON;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return currentValue instanceof Rarity || type == DataComponents.RARITY;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			current = ctx.currentValue() instanceof Rarity r ? r : Rarity.COMMON;
			int bx = x;
			int by = y;
			int bw = Math.min(120, (width - 12) / 2);
			Rarity[] rarities = Rarity.values();
			StyledButton[] buttons = new StyledButton[rarities.length];
			for (int i = 0; i < rarities.length; i++) {
				Rarity rarity = rarities[i];
				int idx = i;
				int accent = switch (rarity) {
					case UNCOMMON -> 0xFFFFFF55;
					case RARE -> 0xFF55FFFF;
					case EPIC -> 0xFFFF55FF;
					default -> 0xFF60A5FA;
				};
				StyledButton btn = new StyledButton(bx, by, bw, 20, rarityLabel(rarity, rarity == current), () -> {
					current = rarity;
					for (int j = 0; j < rarities.length; j++) {
						boolean sel = rarities[j] == current;
						buttons[j].setMessage(rarityLabel(rarities[j], sel));
						buttons[j].setHighlighted(sel);
					}
					ctx.onValueChanged().accept(rarity);
				}, accent)
					.setHighlighted(rarity == current)
					.withTooltipText("Set rarity to " + rarity.getSerializedName());
				buttons[idx] = btn;
				ctx.addWidget().accept(btn);
				if ((i + 1) % 2 == 0) {
					bx = x;
					by += 24;
				} else {
					bx += bw + 6;
				}
			}
		}

		private static Component rarityLabel(Rarity rarity, boolean selected) {
			return Component.literal((selected ? "● " : "") + rarity.getSerializedName().toUpperCase(Locale.ROOT))
				.withStyle(rarity.color());
		}
	}

	// --- Rich Text Component (custom_name, item_name) with MiniMessage & Tellraw ---
	private static final class TextComponentModule implements ComponentEditorModule {
		private Component preview = Component.empty();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.CUSTOM_NAME || type == DataComponents.ITEM_NAME;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			Component current = ctx.currentValue() instanceof Component c ? c : Component.empty();
			preview = current;

			EditBox box = new EditBox(ctx.font(), x, y + 14, width, 20, Component.literal("Text"));
			box.setMaxLength(1024);
			String initialText = legacySectionToMiniMessage(current.getString());
			box.setValue(initialText);
			box.setResponder(text -> {
				Component updated = MiniMessageParser.parse(text);
				preview = updated;
				ctx.onValueChanged().accept(updated);
			});
			ctx.addWidget().accept(box);

			int ty = y + 38;
			int bx = x;
			bx = addStyledTagBtn(ctx, box, bx, ty, x + width, Component.literal("B").withStyle(ChatFormatting.BOLD), "<b>", "</b>", "Bold");
			bx = addStyledTagBtn(ctx, box, bx, ty, x + width, Component.literal("I").withStyle(ChatFormatting.ITALIC), "<i>", "</i>", "Italic");
			bx = addStyledTagBtn(ctx, box, bx, ty, x + width, Component.literal("¬I"), "<!i>", "", "Disable Italic");
			bx = addStyledTagBtn(ctx, box, bx, ty, x + width, Component.literal("U").withStyle(ChatFormatting.UNDERLINE), "<u>", "</u>", "Underlined");
			bx = addStyledTagBtn(ctx, box, bx, ty, x + width, Component.literal("S").withStyle(ChatFormatting.STRIKETHROUGH), "<st>", "</st>", "Strikethrough");
			bx += 4;
			bx = addStyledTagBtn(ctx, box, bx, ty, x + width, Component.literal("#Hex").withColor(0x5BCEFA), "<#5BCEFA>", "", "Hex Color");
			addStyledTagBtn(ctx, box, bx, ty, x + width, MiniMessageParser.parse("<pride:trans>Trans</pride>"), "<pride:trans>", "</pride>", "Pride: Trans");

			int ty2 = ty + 20;
			bx = x;
			bx = addStyledTagBtn(ctx, box, bx, ty2, x + width, MiniMessageParser.parse("<rainbow>Rainbow</rainbow>"), "<rainbow>", "</rainbow>", "Rainbow");
			bx = addStyledTagBtn(ctx, box, bx, ty2, x + width, MiniMessageParser.parse("<gradient:#FF5555:#5555FF>Grad</gradient>"), "<gradient:#FF5555:#5555FF>", "</gradient>", "Gradient");
			bx = addStyledTagBtn(ctx, box, bx, ty2, x + width, Component.literal("Shadow"), "<shadow:#FF000000>", "", "Shadow Color");
			bx = addStyledTagBtn(ctx, box, bx, ty2, x + width, Component.literal("Font"), "<font:minecraft:uniform>", "", "Custom Font");
			if (bx + 54 <= x + width) {
				ctx.addWidget().accept(
					new StyledButton(bx, ty2, 54, 17, Component.literal("Sprites…"), () -> {
						Minecraft mc = Minecraft.getInstance();
						mc.gui.setScreen(new SpritePickerScreen(mc.gui.screen(), tag -> box.setValue(box.getValue() + " " + tag)));
					}, 0xFF38BDF8).withTooltipText("Open visual Sprite Picker")
				);
			}

			int tellrawY = y + 122;
			if (tellrawY + 18 <= y + height) {
				ctx.addWidget().accept(
					new StyledButton(x, tellrawY, 108, 18, Component.translatable("ici.button.copy_tellraw"), () -> {
						String json = ComponentCodecHelper.encodeToCompactJson(DataComponents.CUSTOM_NAME, preview, ctx.registries());
						Minecraft.getInstance().keyboardHandler.setClipboard("/tellraw @a " + json);
						ctx.setStatusMessage().accept(Component.translatable("ici.toast.copied_tellraw").getString());
					}, 0xFF4ADE80).withTooltipText("Copy /tellraw @a JSON command to clipboard")
				);
				if (x + 114 + 112 <= x + width) {
					ctx.addWidget().accept(
						new StyledButton(x + 114, tellrawY, 112, 18, Component.literal("Open in Text Studio…"), () -> {
							Minecraft mc = Minecraft.getInstance();
							mc.gui.setScreen(new TextStudioScreen(mc.gui.screen(), box.getValue(), updated -> {
								preview = updated;
								ctx.onValueChanged().accept(updated);
							}));
						}, 0xFF38BDF8).withTooltipText("Edit this name in the full WYSIWYG Word Text Studio")
					);
				}
			}
		}

		private static String legacySectionToMiniMessage(String raw) {
			if (raw == null || raw.indexOf('§') < 0) {
				return raw == null ? "" : raw;
			}
			StringBuilder out = new StringBuilder();
			for (int i = 0; i < raw.length(); i++) {
				char c = raw.charAt(i);
				if (c == '§' && i + 1 < raw.length()) {
					char code = Character.toLowerCase(raw.charAt(i + 1));
					String tag = switch (code) {
						case '0' -> "<black>";
						case '1' -> "<dark_blue>";
						case '2' -> "<dark_green>";
						case '3' -> "<dark_aqua>";
						case '4' -> "<dark_red>";
						case '5' -> "<dark_purple>";
						case '6' -> "<gold>";
						case '7' -> "<gray>";
						case '8' -> "<dark_gray>";
						case '9' -> "<blue>";
						case 'a' -> "<green>";
						case 'b' -> "<aqua>";
						case 'c' -> "<red>";
						case 'd' -> "<light_purple>";
						case 'e' -> "<yellow>";
						case 'f' -> "<white>";
						case 'k' -> "<obf>";
						case 'l' -> "<b>";
						case 'm' -> "<st>";
						case 'n' -> "<u>";
						case 'o' -> "<i>";
						case 'r' -> "<reset>";
						default -> null;
					};
					if (tag != null) {
						out.append(tag);
						i++;
						continue;
					}
				}
				out.append(c);
			}
			return out.toString();
		}

		private static int addStyledTagBtn(EditorContext ctx, EditBox box, int x, int y, int maxX, Component label, String openTag, String closeTag, String tip) {
			int bw = Math.max(20, ctx.font().width(label) + 9);
			if (x + bw > maxX) {
				return x;
			}
			ctx.addWidget().accept(
				new StyledButton(x, y, bw, 17, label, () -> box.setValue(openTag + box.getValue() + closeTag))
					.withTooltipText(tip + " (" + openTag + closeTag + ")")
			);
			return x + bw + 3;
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), Component.translatable("ici.module.text.label"), x, y, 0xFF94A3B8);
			int py = y + 82;
			graphics.text(ctx.font(), Component.translatable("ici.module.text.preview"), x, py, 0xFF94A3B8);
			graphics.fill(x, py + 12, x + width, py + 34, 0x88100818);
			graphics.text(ctx.font(), preview, x + 8, py + 19, 0xFFFFFFFF);
		}
	}

	// --- Lore (multi-line MiniMessage text with FastMultiLineEditBox) ---
	// --- Lore (Preview + Lore Studio) ---
	private static final class LoreModule implements ComponentEditorModule {
		private List<Component> previewLines = List.of();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.LORE;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			ItemLore lore = ctx.currentValue() instanceof ItemLore l ? l : ItemLore.EMPTY;
			previewLines = lore.lines();
			ctx.addWidget().accept(
				new StyledButton(x, y, width, 20, Component.literal("✦ Open Lore Studio…"), () -> {
					net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
					mc.gui.setScreen(new com.cneditclient.ui.LoreStudioScreen(
						mc.gui.screen(),
						lore,
						updated -> {
							previewLines = updated.lines();
							ctx.onValueChanged().accept(updated);
						}
					));
				}, 0xFF38BDF8).withTooltipText("Open Lore Studio to add, reorder, and edit lines in Text Studio")
			);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			int py = y + 26;
			graphics.text(ctx.font(), "Lore Preview (" + previewLines.size() + " lines):", x, py, 0xFF94A3B8);
			py += 14;
			if (previewLines.isEmpty()) {
				graphics.text(ctx.font(), "No lore lines yet.", x + 4, py, 0xFF64748B);
				return;
			}
			for (int i = 0; i < previewLines.size() && py + 12 < y + height; i++) {
				graphics.text(ctx.font(), previewLines.get(i), x + 4, py, 0xFFE2E8F0);
				py += 12;
			}
		}
	}

	// --- Attribute Modifiers (Preview + Attribute Studio) ---
	private static final class AttributeModifiersModule implements ComponentEditorModule {
		private List<ItemAttributeModifiers.Entry> entries = List.of();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.ATTRIBUTE_MODIFIERS || currentValue instanceof ItemAttributeModifiers;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			ItemAttributeModifiers current = ctx.currentValue() instanceof ItemAttributeModifiers m ? m : ItemAttributeModifiers.EMPTY;
			entries = current.modifiers();
			ctx.addWidget().accept(
				new StyledButton(x, y, width, 20, Component.literal("✦ Open Attribute Studio…"), () -> {
					net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
					mc.gui.setScreen(new com.cneditclient.ui.AttributeStudioScreen(
						mc.gui.screen(),
						current,
						updated -> {
							entries = updated.modifiers();
							ctx.onValueChanged().accept(updated);
						}
					));
				}, 0xFF38BDF8).withTooltipText("Open Attribute Studio to edit modifiers, fuzzy-search attributes & toggle slots")
			);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			int py = y + 26;
			graphics.text(ctx.font(), "Active Modifiers (" + entries.size() + "):", x, py, 0xFF94A3B8);
			py += 14;
			if (entries.isEmpty()) {
				graphics.text(ctx.font(), "No attribute modifiers yet.", x + 4, py, 0xFF64748B);
				return;
			}
			for (ItemAttributeModifiers.Entry e : entries) {
				if (py + 14 > y + height) break;
				String name = holderShortName(e.attribute());
				String amt = formatAmount(e.modifier().amount(), e.modifier().operation());
				String line = name + "  " + amt + "  [" + e.slot().getSerializedName() + "]";
				graphics.fill(x, py - 1, x + width, py + 12, 0x331E293B);
				graphics.text(ctx.font(), ctx.font().plainSubstrByWidth(line, width - 8), x + 4, py + 2, 0xFFE2E8F0);
				py += 15;
			}
		}

		private static String formatAmount(double amt, AttributeModifier.Operation op) {
			String sign = amt >= 0 ? "+" : "";
			String num = (amt == (long) amt) ? String.valueOf((long) amt) : String.format(Locale.ROOT, "%.2f", amt);
			return switch (op) {
				case ADD_VALUE -> sign + num;
				case ADD_MULTIPLIED_BASE -> sign + Math.round(amt * 100) + "% base";
				case ADD_MULTIPLIED_TOTAL -> sign + Math.round(amt * 100) + "% tot";
			};
		}
	}

	// --- Enchantments & Stored Enchantments (Preview + Enchantment Studio) ---
	private static final class EnchantmentsModule implements ComponentEditorModule {
		private List<String> previewRows = List.of();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.ENCHANTMENTS
				|| type == DataComponents.STORED_ENCHANTMENTS
				|| currentValue instanceof ItemEnchantments;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			ItemEnchantments current = ctx.currentValue() instanceof ItemEnchantments e ? e : ItemEnchantments.EMPTY;
			List<String> rows = new ArrayList<>();
			for (var e : current.entrySet()) {
				rows.add(e.getKey().value().description().getString() + "  Lv " + e.getIntValue());
			}
			previewRows = rows;
			ctx.addWidget().accept(
				new StyledButton(x, y, width, 20, Component.literal("✦ Open Enchantment Studio…"), () -> {
					net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
					mc.gui.setScreen(new com.cneditclient.ui.EnchantmentStudioScreen(
						mc.gui.screen(),
						ctx.registries(),
						current,
						updated -> ctx.onValueChanged().accept(updated)
					));
				}, 0xFFA855F7).withTooltipText("Open Enchantment Studio with fuzzy search & level presets")
			);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			int py = y + 26;
			graphics.text(ctx.font(), "Active Enchantments (" + previewRows.size() + "):", x, py, 0xFF94A3B8);
			py += 14;
			if (previewRows.isEmpty()) {
				graphics.text(ctx.font(), "No enchantments yet.", x + 4, py, 0xFF64748B);
				return;
			}
			for (String row : previewRows) {
				if (py + 14 > y + height) break;
				graphics.fill(x, py - 1, x + width, py + 12, 0x331E293B);
				graphics.text(ctx.font(), ctx.font().plainSubstrByWidth(row, width - 8), x + 4, py + 2, 0xFFE2E8F0);
				py += 15;
			}
		}
	}

	// --- Tooltip Display ---
	private static final class TooltipDisplayModule implements ComponentEditorModule {
		private record HiddenOption(DataComponentType<?> type, String label) {
		}

		private static final List<HiddenOption> COMMON_HIDDEN = List.of(
			new HiddenOption(DataComponents.ATTRIBUTE_MODIFIERS, "attribute_modifiers"),
			new HiddenOption(DataComponents.ENCHANTMENTS, "enchantments"),
			new HiddenOption(DataComponents.UNBREAKABLE, "unbreakable"),
			new HiddenOption(DataComponents.DYED_COLOR, "dyed_color"),
			new HiddenOption(DataComponents.STORED_ENCHANTMENTS, "stored_enchantments"),
			new HiddenOption(DataComponents.TRIM, "trim"),
			new HiddenOption(DataComponents.CAN_BREAK, "can_break"),
			new HiddenOption(DataComponents.CAN_PLACE_ON, "can_place_on")
		);

		private TooltipDisplay current = TooltipDisplay.DEFAULT;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.TOOLTIP_DISPLAY || currentValue instanceof TooltipDisplay;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			current = ctx.currentValue() instanceof TooltipDisplay td ? td : TooltipDisplay.DEFAULT;

			StyledButton[] hideAllHolder = new StyledButton[1];
			hideAllHolder[0] = new StyledButton(x, y, Math.min(220, width), 20, hideAllLabel(current.hideTooltip()), () -> {
				SequencedSet<DataComponentType<?>> hiddenCopy = new LinkedHashSet<>(current.hiddenComponents());
				current = new TooltipDisplay(!current.hideTooltip(), hiddenCopy);
				hideAllHolder[0].setMessage(hideAllLabel(current.hideTooltip()));
				hideAllHolder[0].setHighlighted(current.hideTooltip());
				ctx.onValueChanged().accept(current);
			}, 0xFFF87171)
				.setHighlighted(current.hideTooltip())
				.withTooltipText("Completely hides the item tooltip when enabled");
			ctx.addWidget().accept(hideAllHolder[0]);

			int cols = 2;
			int bw = Math.max(80, (width - 6) / cols);
			int startY = y + 36;
			for (int i = 0; i < COMMON_HIDDEN.size(); i++) {
				HiddenOption opt = COMMON_HIDDEN.get(i);
				int col = i % cols;
				int row = i / cols;
				int bx = x + col * (bw + 6);
				int by = startY + row * 22;

				boolean hidden = current.hiddenComponents().contains(opt.type());
				StyledButton[] pillHolder = new StyledButton[1];
				pillHolder[0] = new StyledButton(bx, by, bw, 18, pillLabel(opt.label(), hidden), () -> {
					boolean nowHidden = !current.hiddenComponents().contains(opt.type());
					current = current.withHidden(opt.type(), nowHidden);
					pillHolder[0].setMessage(pillLabel(opt.label(), nowHidden));
					pillHolder[0].setHighlighted(nowHidden);
					ctx.onValueChanged().accept(current);
				}, 0xFF38BDF8)
					.setHighlighted(hidden)
					.withTooltipText("Toggle hiding '" + opt.label() + "' in tooltip");
				ctx.addWidget().accept(pillHolder[0]);
			}
		}

		private static Component hideAllLabel(boolean hide) {
			return Component.literal("Hide Entire Tooltip: ")
				.append(Component.literal(hide ? "ON" : "OFF").withStyle(hide ? ChatFormatting.RED : ChatFormatting.GREEN));
		}

		private static Component pillLabel(String name, boolean hidden) {
			return Component.literal((hidden ? "✓ " : "") + name)
				.withStyle(hidden ? ChatFormatting.AQUA : ChatFormatting.GRAY);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Hidden Tooltip Sections (highlighted = hidden):", x, y + 25, 0xFF94A3B8);
		}
	}

	// --- Dyed Color (16 presets + #RRGGBB Hex + live preview swatch) ---
	private static final class DyedColorModule implements ComponentEditorModule {
		private int currentRgb = DyedItemColor.LEATHER_COLOR & 0xFFFFFF;
		private String hexError = null;
		private boolean updatingFromPreset = false;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.DYED_COLOR || currentValue instanceof DyedItemColor;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			currentRgb = (ctx.currentValue() instanceof DyedItemColor d ? d.rgb() : DyedItemColor.LEATHER_COLOR) & 0xFFFFFF;
			hexError = null;

			EditBox hexBox = new EditBox(ctx.font(), x + 30, y + 12, Math.min(130, width - 30), 20, Component.literal("Hex RGB"));
			hexBox.setMaxLength(9);
			hexBox.setValue(String.format(Locale.ROOT, "#%06X", currentRgb));

			DyeColor[] colors = DyeColor.values();
			StyledButton[] presetButtons = new StyledButton[colors.length];

			hexBox.setResponder(text -> {
				if (updatingFromPreset) {
					return;
				}
				Integer parsed = parseHexRgb(text);
				if (parsed == null) {
					hexError = "Use #RRGGBB";
					return;
				}
				hexError = null;
				currentRgb = parsed;
				syncPresetHighlights(colors, presetButtons);
				ctx.onValueChanged().accept(new DyedItemColor(currentRgb));
			});
			ctx.addWidget().accept(hexBox);

			int cols = 4;
			int gap = 4;
			int bw = Math.max(48, (width - gap * (cols - 1)) / cols);
			int startY = y + 48;
			for (int i = 0; i < colors.length; i++) {
				DyeColor dc = colors[i];
				int rgb = dc.getTextureDiffuseColor() & 0xFFFFFF;
				int col = i % cols;
				int row = i / cols;
				int bx = x + col * (bw + gap);
				int by = startY + row * 21;

				StyledButton btn = new StyledButton(bx, by, bw, 18, Component.literal(shortDyeName(dc)), () -> {
					currentRgb = rgb;
					hexError = null;
					updatingFromPreset = true;
					hexBox.setValue(String.format(Locale.ROOT, "#%06X", rgb));
					updatingFromPreset = false;
					syncPresetHighlights(colors, presetButtons);
					ctx.onValueChanged().accept(new DyedItemColor(currentRgb));
				}, 0xFF000000 | rgb)
					.setHighlighted(currentRgb == rgb)
					.withTooltipText(dc.getSerializedName() + String.format(Locale.ROOT, " (#%06X)", rgb));
				presetButtons[i] = btn;
				ctx.addWidget().accept(btn);
			}
		}

		private void syncPresetHighlights(DyeColor[] colors, StyledButton[] buttons) {
			for (int i = 0; i < colors.length; i++) {
				int rgb = colors[i].getTextureDiffuseColor() & 0xFFFFFF;
				buttons[i].setHighlighted(currentRgb == rgb);
			}
		}

		private static String shortDyeName(DyeColor dc) {
			return switch (dc) {
				case LIGHT_BLUE -> "lt_blue";
				case LIGHT_GRAY -> "lt_gray";
				default -> dc.getSerializedName();
			};
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Hex Color (#RRGGBB):", x, y, 0xFF94A3B8);
			// Live color swatch
			int sy = y + 12;
			graphics.fill(x, sy, x + 24, sy + 20, 0xFF475569);
			graphics.fill(x + 1, sy + 1, x + 23, sy + 19, 0xFF000000 | currentRgb);

			if (hexError != null) {
				graphics.text(ctx.font(), "✗ " + hexError, x + 168, sy + 6, 0xFFF87171);
			}
			graphics.text(ctx.font(), "Vanilla Dye Presets:", x, y + 37, 0xFF94A3B8);
		}
	}

	// --- Food Properties ---
	private static final class FoodModule implements ComponentEditorModule {
		private int nutrition = 4;
		private float saturation = 2.4f;
		private boolean canAlwaysEat = false;
		private String errorText = null;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.FOOD || currentValue instanceof FoodProperties;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			FoodProperties current = ctx.currentValue() instanceof FoodProperties f ? f : new FoodProperties(4, 2.4f, false);
			nutrition = current.nutrition();
			saturation = current.saturation();
			canAlwaysEat = current.canAlwaysEat();
			errorText = null;

			EditBox nutBox = new EditBox(ctx.font(), x, y + 12, 80, 18, Component.literal("Nutrition"));
			nutBox.setValue(Integer.toString(nutrition));
			nutBox.setResponder(t -> {
				try {
					int val = Integer.parseInt(t.trim());
					if (val < 0) {
						errorText = "Nutrition >= 0";
						return;
					}
					nutrition = val;
					errorText = null;
					emit(ctx);
				} catch (NumberFormatException e) {
					errorText = "Invalid nutrition";
				}
			});
			ctx.addWidget().accept(nutBox);

			ctx.addWidget().accept(
				new StyledButton(x + 84, y + 12, 24, 18, Component.literal("-1"), () -> {
					nutrition = Math.max(0, nutrition - 1);
					nutBox.setValue(Integer.toString(nutrition));
				}, 0xFFF87171).withTooltipText("Decrease nutrition by 1")
			);
			ctx.addWidget().accept(
				new StyledButton(x + 111, y + 12, 24, 18, Component.literal("+1"), () -> {
					nutrition = Math.min(200, nutrition + 1);
					nutBox.setValue(Integer.toString(nutrition));
				}, 0xFF4ADE80).withTooltipText("Increase nutrition by 1")
			);

			EditBox satBox = new EditBox(ctx.font(), x, y + 46, 80, 18, Component.literal("Saturation"));
			satBox.setValue(formatNumber(saturation));
			satBox.setResponder(t -> {
				try {
					float val = Float.parseFloat(t.trim());
					if (val < 0f || Float.isNaN(val) || Float.isInfinite(val)) {
						errorText = "Saturation >= 0";
						return;
					}
					saturation = val;
					errorText = null;
					emit(ctx);
				} catch (NumberFormatException e) {
					errorText = "Invalid saturation";
				}
			});
			ctx.addWidget().accept(satBox);

			ctx.addWidget().accept(
				new StyledButton(x + 84, y + 46, 30, 18, Component.literal("-0.5"), () -> {
					saturation = Math.max(0f, Math.round((saturation - 0.5f) * 10f) / 10f);
					satBox.setValue(formatNumber(saturation));
				}, 0xFFF87171).withTooltipText("Decrease saturation by 0.5")
			);
			ctx.addWidget().accept(
				new StyledButton(x + 117, y + 46, 30, 18, Component.literal("+0.5"), () -> {
					saturation = Math.round((saturation + 0.5f) * 10f) / 10f;
					satBox.setValue(formatNumber(saturation));
				}, 0xFF4ADE80).withTooltipText("Increase saturation by 0.5")
			);

			StyledButton[] toggleHolder = new StyledButton[1];
			toggleHolder[0] = new StyledButton(x, y + 74, Math.min(200, width), 20, alwaysEatLabel(canAlwaysEat), () -> {
				canAlwaysEat = !canAlwaysEat;
				toggleHolder[0].setMessage(alwaysEatLabel(canAlwaysEat));
				toggleHolder[0].setHighlighted(canAlwaysEat);
				emit(ctx);
			}, 0xFF4ADE80)
				.setHighlighted(canAlwaysEat)
				.withTooltipText("Allow eating even when hunger bar is full");
			ctx.addWidget().accept(toggleHolder[0]);
		}

		private void emit(EditorContext ctx) {
			ctx.onValueChanged().accept(new FoodProperties(nutrition, saturation, canAlwaysEat));
		}

		private static Component alwaysEatLabel(boolean val) {
			return Component.literal("Can Always Eat: ")
				.append(Component.literal(val ? "ON" : "OFF").withStyle(val ? ChatFormatting.GREEN : ChatFormatting.RED));
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Nutrition (hunger points):", x, y, 0xFF94A3B8);
			graphics.text(ctx.font(), "Saturation (float):", x, y + 34, 0xFF94A3B8);
			if (errorText != null) {
				graphics.text(ctx.font(), "✗ " + errorText, x, y + 100, 0xFFF87171);
			}
		}
	}

	// --- Consumable ---
	private static final class ConsumableModule implements ComponentEditorModule {
		private Consumable current;
		private float seconds = Consumable.DEFAULT_CONSUME_SECONDS;
		private int animIndex = 1;
		private boolean particles = true;
		private String errorText = null;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.CONSUMABLE || currentValue instanceof Consumable;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			current = ctx.currentValue() instanceof Consumable c
				? c
				: new Consumable(Consumable.DEFAULT_CONSUME_SECONDS, ItemUseAnimation.EAT, SoundEvents.GENERIC_EAT, true, List.of());
			seconds = current.consumeSeconds();
			particles = current.hasConsumeParticles();
			ItemUseAnimation[] anims = ItemUseAnimation.values();
			animIndex = 0;
			for (int i = 0; i < anims.length; i++) {
				if (anims[i] == current.animation()) {
					animIndex = i;
					break;
				}
			}
			errorText = null;

			EditBox secBox = new EditBox(ctx.font(), x, y + 12, 80, 18, Component.literal("Seconds"));
			secBox.setValue(formatNumber(seconds));
			secBox.setResponder(t -> {
				try {
					float val = Float.parseFloat(t.trim());
					if (val < 0f || Float.isNaN(val) || Float.isInfinite(val)) {
						errorText = "Seconds >= 0";
						return;
					}
					seconds = val;
					errorText = null;
					emit(ctx);
				} catch (NumberFormatException e) {
					errorText = "Invalid float";
				}
			});
			ctx.addWidget().accept(secBox);

			ctx.addWidget().accept(
				new StyledButton(x + 84, y + 12, 30, 18, Component.literal("-0.2"), () -> {
					seconds = Math.max(0f, Math.round((seconds - 0.2f) * 10f) / 10f);
					secBox.setValue(formatNumber(seconds));
				}, 0xFFF87171).withTooltipText("Decrease consume time by 0.2s")
			);
			ctx.addWidget().accept(
				new StyledButton(x + 117, y + 12, 30, 18, Component.literal("+0.2"), () -> {
					seconds = Math.round((seconds + 0.2f) * 10f) / 10f;
					secBox.setValue(formatNumber(seconds));
				}, 0xFF4ADE80).withTooltipText("Increase consume time by 0.2s")
			);

			StyledButton[] animHolder = new StyledButton[1];
			animHolder[0] = new StyledButton(x, y + 46, Math.min(200, width), 20, animLabel(anims[animIndex]), () -> {
				animIndex = (animIndex + 1) % anims.length;
				animHolder[0].setMessage(animLabel(anims[animIndex]));
				emit(ctx);
			}, 0xFF38BDF8).withTooltipText("Cycle item use animation");
			ctx.addWidget().accept(animHolder[0]);

			StyledButton[] partHolder = new StyledButton[1];
			partHolder[0] = new StyledButton(x, y + 72, Math.min(200, width), 20, particlesLabel(particles), () -> {
				particles = !particles;
				partHolder[0].setMessage(particlesLabel(particles));
				partHolder[0].setHighlighted(particles);
				emit(ctx);
			}, 0xFF4ADE80)
				.setHighlighted(particles)
				.withTooltipText("Toggle eating/drinking particle effects");
			ctx.addWidget().accept(partHolder[0]);
		}

		private void emit(EditorContext ctx) {
			ItemUseAnimation anim = ItemUseAnimation.values()[animIndex];
			current = new Consumable(seconds, anim, current.sound(), particles, current.onConsumeEffects());
			ctx.onValueChanged().accept(current);
		}

		private static Component animLabel(ItemUseAnimation anim) {
			return Component.literal("Animation: ")
				.append(Component.literal(anim.getSerializedName()).withStyle(ChatFormatting.AQUA));
		}

		private static Component particlesLabel(boolean val) {
			return Component.literal("Particles: ")
				.append(Component.literal(val ? "ON" : "OFF").withStyle(val ? ChatFormatting.GREEN : ChatFormatting.RED));
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Consume Seconds:", x, y, 0xFF94A3B8);
			graphics.text(ctx.font(), "Use Animation & Particles:", x, y + 34, 0xFF94A3B8);
			if (errorText != null) {
				graphics.text(ctx.font(), "✗ " + errorText, x, y + 98, 0xFFF87171);
			}
		}
	}

	// --- Equippable ---
	private static final class EquippableModule implements ComponentEditorModule {
		private Equippable current;
		private int slotIndex = 0;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.EQUIPPABLE || currentValue instanceof Equippable;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			current = ctx.currentValue() instanceof Equippable eq ? eq : Equippable.builder(EquipmentSlot.HEAD).build();
			EquipmentSlot[] slots = EquipmentSlot.values();
			slotIndex = 0;
			for (int i = 0; i < slots.length; i++) {
				if (slots[i] == current.slot()) {
					slotIndex = i;
					break;
				}
			}

			int bw = Math.min(210, width);
			StyledButton[] slotHolder = new StyledButton[1];
			slotHolder[0] = new StyledButton(x, y + 12, bw, 20, slotLabel(slots[slotIndex]), () -> {
				slotIndex = (slotIndex + 1) % slots.length;
				slotHolder[0].setMessage(slotLabel(slots[slotIndex]));
				emit(ctx, slots[slotIndex], current.dispensable(), current.swappable(), current.damageOnHurt());
			}, 0xFF38BDF8).withTooltipText("Cycle target equipment slot");
			ctx.addWidget().accept(slotHolder[0]);

			StyledButton[] swapHolder = new StyledButton[1];
			swapHolder[0] = new StyledButton(x, y + 38, bw, 20, toggleLabel("Swappable", current.swappable()), () -> {
				boolean next = !current.swappable();
				swapHolder[0].setMessage(toggleLabel("Swappable", next));
				swapHolder[0].setHighlighted(next);
				emit(ctx, current.slot(), current.dispensable(), next, current.damageOnHurt());
			}, 0xFF4ADE80)
				.setHighlighted(current.swappable())
				.withTooltipText("Allow swapping by right-clicking");
			ctx.addWidget().accept(swapHolder[0]);

			StyledButton[] dispHolder = new StyledButton[1];
			dispHolder[0] = new StyledButton(x, y + 62, bw, 20, toggleLabel("Dispensable", current.dispensable()), () -> {
				boolean next = !current.dispensable();
				dispHolder[0].setMessage(toggleLabel("Dispensable", next));
				dispHolder[0].setHighlighted(next);
				emit(ctx, current.slot(), next, current.swappable(), current.damageOnHurt());
			}, 0xFF4ADE80)
				.setHighlighted(current.dispensable())
				.withTooltipText("Allow dispensers to equip this item");
			ctx.addWidget().accept(dispHolder[0]);

			StyledButton[] dmgHolder = new StyledButton[1];
			dmgHolder[0] = new StyledButton(x, y + 86, bw, 20, toggleLabel("Damage on Hurt", current.damageOnHurt()), () -> {
				boolean next = !current.damageOnHurt();
				dmgHolder[0].setMessage(toggleLabel("Damage on Hurt", next));
				dmgHolder[0].setHighlighted(next);
				emit(ctx, current.slot(), current.dispensable(), current.swappable(), next);
			}, 0xFFF59E0B)
				.setHighlighted(current.damageOnHurt())
				.withTooltipText("Lose durability when the wearer takes damage");
			ctx.addWidget().accept(dmgHolder[0]);
		}

		private void emit(EditorContext ctx, EquipmentSlot slot, boolean dispensable, boolean swappable, boolean damageOnHurt) {
			current = new Equippable(
				slot,
				current.equipSound(),
				current.assetId(),
				current.cameraOverlay(),
				current.allowedEntities(),
				dispensable,
				swappable,
				damageOnHurt,
				current.equipOnInteract(),
				current.canBeSheared(),
				current.shearingSound()
			);
			ctx.onValueChanged().accept(current);
		}

		private static Component slotLabel(EquipmentSlot slot) {
			return Component.literal("Slot: ")
				.append(Component.literal(slot.getSerializedName()).withStyle(ChatFormatting.AQUA));
		}

		private static Component toggleLabel(String name, boolean val) {
			return Component.literal(name + ": ")
				.append(Component.literal(val ? "ON" : "OFF").withStyle(val ? ChatFormatting.GREEN : ChatFormatting.RED));
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Equipment Slot & Behavior:", x, y, 0xFF94A3B8);
		}
	}

	// --- Use Cooldown ---
	private static final class UseCooldownModule implements ComponentEditorModule {
		private float seconds = 1.0f;
		private Identifier groupId = null;
		private String errorText = null;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.USE_COOLDOWN || currentValue instanceof UseCooldown;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			UseCooldown current = ctx.currentValue() instanceof UseCooldown uc ? uc : new UseCooldown(1.0f);
			seconds = current.seconds();
			groupId = current.cooldownGroup().orElse(null);
			errorText = null;

			EditBox secBox = new EditBox(ctx.font(), x, y + 12, 80, 18, Component.literal("Seconds"));
			secBox.setValue(formatNumber(seconds));
			secBox.setResponder(t -> {
				try {
					float val = Float.parseFloat(t.trim());
					if (val <= 0f || Float.isNaN(val) || Float.isInfinite(val)) {
						errorText = "Seconds must be > 0";
						return;
					}
					seconds = val;
					errorText = null;
					emit(ctx);
				} catch (NumberFormatException e) {
					errorText = "Invalid seconds";
				}
			});
			ctx.addWidget().accept(secBox);

			ctx.addWidget().accept(
				new StyledButton(x + 84, y + 12, 30, 18, Component.literal("-0.5"), () -> {
					seconds = Math.max(0.1f, Math.round((seconds - 0.5f) * 10f) / 10f);
					secBox.setValue(formatNumber(seconds));
				}, 0xFFF87171).withTooltipText("Decrease cooldown by 0.5s")
			);
			ctx.addWidget().accept(
				new StyledButton(x + 117, y + 12, 30, 18, Component.literal("+0.5"), () -> {
					seconds = Math.round((seconds + 0.5f) * 10f) / 10f;
					secBox.setValue(formatNumber(seconds));
				}, 0xFF4ADE80).withTooltipText("Increase cooldown by 0.5s")
			);

			EditBox groupBox = new EditBox(ctx.font(), x, y + 48, Math.min(240, width), 18, Component.literal("Cooldown Group"));
			groupBox.setMaxLength(128);
			groupBox.setHint(Component.literal("optional, e.g. minecraft:ender_pearl"));
			groupBox.setValue(groupId != null ? groupId.toString() : "");
			groupBox.setResponder(t -> {
				String trimmed = t.trim();
				if (trimmed.isEmpty()) {
					groupId = null;
					errorText = null;
					emit(ctx);
					return;
				}
				Identifier parsed = Identifier.tryParse(trimmed);
				if (parsed == null) {
					errorText = "Invalid Identifier (namespace:path)";
					return;
				}
				groupId = parsed;
				errorText = null;
				emit(ctx);
			});
			ctx.addWidget().accept(groupBox);
		}

		private void emit(EditorContext ctx) {
			ctx.onValueChanged().accept(new UseCooldown(seconds, Optional.ofNullable(groupId)));
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Cooldown Seconds (> 0):", x, y, 0xFF94A3B8);
			graphics.text(ctx.font(), "Cooldown Group (optional Identifier):", x, y + 36, 0xFF94A3B8);
			if (errorText != null) {
				graphics.text(ctx.font(), "✗ " + errorText, x, y + 72, 0xFFF87171);
			}
		}
	}

	// --- Identifier (item_model, tooltip_style) ---
	private static final class IdentifierModule implements ComponentEditorModule {
		private boolean valid = true;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.ITEM_MODEL
				|| type == DataComponents.TOOLTIP_STYLE
				|| currentValue instanceof Identifier;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			Identifier current = ctx.currentValue() instanceof Identifier id ? id : Identifier.withDefaultNamespace("diamond");
			valid = true;

			RegistrySearchList.SearchEditBox box = new RegistrySearchList.SearchEditBox(ctx.font(), x, y + 14, width, 18, Component.literal("Identifier"));
			box.setMaxLength(256);
			box.setHint(Component.literal("Search or type namespace:path (Tab = autocomplete)…"));
			box.setValue(current.toString());

			List<RegistrySearchList.Entry> entries = new ArrayList<>();
			if (ctx.type() == DataComponents.ITEM_MODEL) {
				for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
					var item = BuiltInRegistries.ITEM.getValue(id);
					net.minecraft.world.item.ItemStack icon = new net.minecraft.world.item.ItemStack(item);
					entries.add(RegistrySearchList.Entry.ofItem(id.toString(), icon.getHoverName().getString(), icon));
				}
			} else if (ctx.type() == DataComponents.NOTE_BLOCK_SOUND) {
				for (Identifier id : BuiltInRegistries.SOUND_EVENT.keySet()) {
					entries.add(RegistrySearchList.Entry.of(id.toString(), id.getPath()));
				}
			}

			int listY = y + 48;
			int listH = Math.max(60, height - 52);
			RegistrySearchList list = null;
			if (!entries.isEmpty()) {
				list = new RegistrySearchList(ctx.font(), x, listY, width, listH, entries, entry -> {
					box.setValue(entry.id());
					Identifier parsed = Identifier.tryParse(entry.id());
					if (parsed != null) {
						valid = true;
						ctx.onValueChanged().accept(parsed);
					}
				}).withSelectedId(current.toString());
				box.linkList(list);
			}

			final RegistrySearchList finalList = list;
			box.setResponder(text -> {
				String trimmed = text.trim();
				if (finalList != null) {
					finalList.setFilter(trimmed);
				}
				Identifier parsed = Identifier.tryParse(trimmed);
				if (parsed != null) {
					valid = true;
					ctx.onValueChanged().accept(parsed);
				} else {
					valid = false;
				}
			});
			ctx.addWidget().accept(box);
			if (list != null) {
				ctx.addWidget().accept(list);
			}
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Resource Identifier (namespace:path):", x, y, 0xFF94A3B8);
			if (valid) {
				graphics.text(ctx.font(), "✓ Valid Identifier  (Tab = autocomplete, ↑/↓ + Enter)", x, y + 36, 0xFF4ADE80);
			} else {
				graphics.text(ctx.font(), "✗ Invalid Identifier (use lowercase a-z, 0-9, _, -, /, .)", x, y + 36, 0xFFF87171);
			}
		}
	}

	// --- Enchantable ---
	private static final class EnchantableModule implements ComponentEditorModule {
		private String errorText = null;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.ENCHANTABLE || currentValue instanceof Enchantable;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			errorText = null;
			int current = ctx.currentValue() instanceof Enchantable e ? e.value() : 15;

			EditBox box = new EditBox(ctx.font(), x, y + 12, Math.min(160, width), 20, Component.literal("Enchantability"));
			box.setValue(Integer.toString(current));
			box.setResponder(text -> {
				try {
					int parsed = Integer.parseInt(text.trim());
					if (parsed < 1) {
						errorText = "Must be >= 1";
						return;
					}
					errorText = null;
					ctx.onValueChanged().accept(new Enchantable(parsed));
				} catch (NumberFormatException e) {
					errorText = "Invalid integer";
				}
			});
			ctx.addWidget().accept(box);

			int btnY = y + 38;
			int[] deltas = {-5, -1, 1, 5};
			int bx = x;
			for (int d : deltas) {
				String label = d > 0 ? "+" + d : Integer.toString(d);
				int accent = d > 0 ? 0xFF4ADE80 : 0xFFF87171;
				ctx.addWidget().accept(
					new StyledButton(bx, btnY, 38, 20, Component.literal(label), () -> {
						int base = 1;
						try {
							base = Integer.parseInt(box.getValue().trim());
						} catch (NumberFormatException ignored) {
						}
						int next = Math.max(1, base + d);
						box.setValue(Integer.toString(next));
					}, accent).withTooltipText("Adjust enchantability by " + label)
				);
				bx += 42;
			}
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Enchantability Value (>= 1):", x, y, 0xFF94A3B8);
			if (errorText != null) {
				graphics.text(ctx.font(), "✗ " + errorText, x, y + 64, 0xFFF87171);
			}
		}
	}

	// --- DyeColor (sheep_color, shulker_color, cat_collar, cushion_color) ---
	private static final class DyeColorModule implements ComponentEditorModule {
		private DyeColor current = DyeColor.WHITE;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.SHEEP_COLOR
				|| type == DataComponents.SHULKER_COLOR
				|| type == DataComponents.CAT_COLLAR
				|| type == DataComponents.CUSHION_COLOR
				|| currentValue instanceof DyeColor;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			current = ctx.currentValue() instanceof DyeColor dc ? dc : DyeColor.WHITE;
			DyeColor[] colors = DyeColor.values();
			StyledButton[] buttons = new StyledButton[colors.length];

			int cols = 4;
			int gap = 4;
			int bw = Math.max(48, (width - gap * (cols - 1)) / cols);
			int startY = y + 14;

			for (int i = 0; i < colors.length; i++) {
				DyeColor dc = colors[i];
				int rgb = dc.getTextureDiffuseColor() & 0xFFFFFF;
				int col = i % cols;
				int row = i / cols;
				int bx = x + col * (bw + gap);
				int by = startY + row * 22;

				StyledButton btn = new StyledButton(bx, by, bw, 18, dyeLabel(dc, dc == current), () -> {
					current = dc;
					for (int j = 0; j < colors.length; j++) {
						boolean sel = colors[j] == current;
						buttons[j].setMessage(dyeLabel(colors[j], sel));
						buttons[j].setHighlighted(sel);
					}
					ctx.onValueChanged().accept(dc);
				}, 0xFF000000 | rgb)
					.setHighlighted(dc == current)
					.withTooltipText("Set color to " + dc.getSerializedName());
				buttons[i] = btn;
				ctx.addWidget().accept(btn);
			}
		}

		private static Component dyeLabel(DyeColor dc, boolean selected) {
			String name = switch (dc) {
				case LIGHT_BLUE -> "lt_blue";
				case LIGHT_GRAY -> "lt_gray";
				default -> dc.getSerializedName();
			};
			return Component.literal((selected ? "● " : "") + name);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Select Dye Color:", x, y, 0xFF94A3B8);
		}
	}

	// --- Potion Contents (base potion, optional custom RGB color, custom MobEffectInstance list) ---
	// --- Potion Contents (Preview + Potion Studio) ---
	private static final class PotionContentsModule implements ComponentEditorModule {
		private PotionContents currentVal = PotionContents.EMPTY;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.POTION_CONTENTS || currentValue instanceof PotionContents;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			currentVal = ctx.currentValue() instanceof PotionContents pc ? pc : PotionContents.EMPTY;
			ctx.addWidget().accept(
				new StyledButton(x, y, width, 20, Component.literal("✦ Open Potion Studio…"), () -> {
					net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
					mc.gui.setScreen(new com.cneditclient.ui.PotionStudioScreen(
						mc.gui.screen(),
						currentVal,
						updated -> {
							currentVal = updated;
							ctx.onValueChanged().accept(updated);
						}
					));
				}, 0xFF38BDF8).withTooltipText("Open Potion & Effects Studio with fuzzy search & effect editing")
			);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			int py = y + 26;
			String colorStr = currentVal.customColor().map(c -> String.format("#%06X", c & 0xFFFFFF)).orElse("Default");
			graphics.text(ctx.font(), "Custom Color: " + colorStr, x, py, 0xFF94A3B8);
			if (currentVal.customColor().isPresent()) {
				graphics.fill(x + width - 16, py, x + width - 4, py + 9, 0xFF000000 | currentVal.customColor().get());
			}
			py += 14;
			List<MobEffectInstance> effs = currentVal.customEffects();
			graphics.text(ctx.font(), "Custom Effects (" + effs.size() + "):", x, py, 0xFF94A3B8);
			py += 14;
			if (effs.isEmpty()) {
				graphics.text(ctx.font(), "No custom effects yet.", x + 4, py, 0xFF64748B);
				return;
			}
			for (MobEffectInstance e : effs) {
				if (py + 14 > y + height) break;
				String dur = e.isInfiniteDuration() ? "∞" : (e.getDuration() / 20) + "s";
				String line = e.getEffect().value().getDisplayName().getString() + " " + (e.getAmplifier() + 1) + "  (" + dur + ")";
				graphics.fill(x, py - 1, x + width, py + 12, 0x331E293B);
				graphics.fill(x + 2, py + 1, x + 5, py + 10, 0xFF000000 | e.getEffect().value().getColor());
				graphics.text(ctx.font(), ctx.font().plainSubstrByWidth(line, width - 14), x + 9, py + 2, 0xFFE2E8F0);
				py += 15;
			}
		}
	}

	// --- Universal SNBT Fallback Editor (with FastMultiLineEditBox & StyledButton) ---
	private static final class SnbtFallbackModule implements ComponentEditorModule {
		private String validationError = null;
		private boolean valid = true;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return true;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			validationError = null;
			valid = true;

			String initial = ctx.currentValue() != null
				? ComponentCodecHelper.prettyFormatSnbt(ComponentCodecHelper.encodeToSnbt(ctx.type(), ctx.currentValue(), ctx.registries()))
				: "{}";

			int boxHeight = Math.max(80, height - 24);
			FastMultiLineEditBox box = FastMultiLineEditBox.create(
				ctx.font(),
				x,
				y,
				width,
				boxHeight,
				Component.literal("SNBT..."),
				Component.literal("SNBT")
			);
			box.setValue(initial);
			box.setValueListener(text -> {
				var result = ComponentCodecHelper.decodeFromSnbt(ctx.type(), text.trim(), ctx.registries());
				if (result.result().isPresent()) {
					valid = true;
					validationError = null;
					ctx.onValueChanged().accept(result.result().get());
				} else {
					valid = false;
					validationError = result.error().map(e -> e.message()).orElse("Invalid SNBT");
				}
			});
			ctx.addWidget().accept(box);

			int btnY = y + boxHeight + 4;
			ctx.addWidget().accept(
				new StyledButton(x, btnY, 90, 17, Component.translatable("ici.button.format"), () -> {
					String formatted = ComponentCodecHelper.prettyFormatSnbt(box.getValue());
					box.setValue(formatted);
				}, 0xFF38BDF8).withTooltipText("Pretty-format SNBT with indentation")
			);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			int statusY = y + Math.max(80, height - 24) + 8;
			if (valid) {
				graphics.text(ctx.font(), Component.translatable("ici.module.snbt.valid"), x + 98, statusY, 0xFF4ADE80);
			} else if (validationError != null) {
				String trimmed = validationError.length() > 65 ? validationError.substring(0, 62) + "..." : validationError;
				graphics.text(ctx.font(), "✗ " + trimmed, x + 98, statusY, 0xFFF87171);
			}
		}
	}
}
