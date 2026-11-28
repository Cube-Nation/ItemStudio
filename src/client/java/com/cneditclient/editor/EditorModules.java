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

			StringBuilder joined = new StringBuilder();
			for (int i = 0; i < lore.lines().size(); i++) {
				if (i > 0) {
					joined.append('\n');
				}
				joined.append(lore.lines().get(i).getString());
			}

			ctx.addWidget().accept(
				new StyledButton(x, y, width, 18, Component.literal("✦ Open Lore Studio…"), () -> {
					net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
					mc.gui.setScreen(new com.cneditclient.ui.LoreStudioScreen(
						mc.gui.screen(),
						lore,
						updated -> {
							previewLines = updated.lines();
							ctx.onValueChanged().accept(updated);
						}
					));
				}, 0xFF38BDF8).withTooltipText("Open Lore Studio to reorder lines and edit each line in Text Studio")
			);

			int boxHeight = Math.max(54, Math.min(130, height - 48));
			FastMultiLineEditBox box = FastMultiLineEditBox.create(
				ctx.font(),
				x,
				y + 24,
				width,
				boxHeight,
				Component.literal("<!i><pride:trans>Line 1</pride>"),
				Component.literal("Lore")
			);
			box.setValue(joined.toString());
			box.setValueListener(text -> {
				List<Component> lines = new ArrayList<>();
				if (!text.isEmpty()) {
					for (String line : text.split("\n", -1)) {
						lines.add(MiniMessageParser.parse(line));
					}
				}
				previewLines = lines;
				ctx.onValueChanged().accept(new ItemLore(lines));
			});
			ctx.addWidget().accept(box);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), Component.translatable("ici.module.lore.label", previewLines.size()), x, y, 0xFF94A3B8);
		}
	}

	// --- Attribute Modifiers (with duplicate prevention) ---
	private static final class AttributeModifiersModule implements ComponentEditorModule {
		private static final List<Holder<Attribute>> POPULAR_ATTRIBUTES = List.of(
			Attributes.ATTACK_DAMAGE,
			Attributes.ATTACK_SPEED,
			Attributes.MAX_HEALTH,
			Attributes.MOVEMENT_SPEED,
			Attributes.ARMOR,
			Attributes.ARMOR_TOUGHNESS,
			Attributes.KNOCKBACK_RESISTANCE,
			Attributes.SCALE,
			Attributes.BLOCK_INTERACTION_RANGE,
			Attributes.ENTITY_INTERACTION_RANGE,
			Attributes.GRAVITY,
			Attributes.JUMP_STRENGTH
		);

		private static List<Holder<Attribute>> allAttributes() {
			List<Holder<Attribute>> list = new ArrayList<>(POPULAR_ATTRIBUTES);
			for (Identifier id : BuiltInRegistries.ATTRIBUTE.keySet()) {
				BuiltInRegistries.ATTRIBUTE.get(id).ifPresent(h -> {
					if (!list.contains(h)) {
						list.add(h);
					}
				});
			}
			return list;
		}

		private static final AttributeModifier.Operation[] OPERATIONS = AttributeModifier.Operation.values();

		private static EquipmentSlotGroup[] slotGroups() {
			return EquipmentSlotGroup.values();
		}

		private List<ItemAttributeModifiers.Entry> entries = new ArrayList<>();
		private int attrIndex = 0;
		private int opIndex = 0;
		private int slotIndex = 1; // default: mainhand
		private int scrollOffset = 0;
		private int visibleRows = 4;
		private int listStartY = 0;
		private String amountError = null;
		private boolean duplicateSelected = false;

		private StyledButton attrBtn;
		private StyledButton opBtn;
		private StyledButton slotBtn;
		private StyledButton addBtn;
		private StyledButton scrollUpBtn;
		private StyledButton scrollDownBtn;
		private List<StyledButton> removeButtons = new ArrayList<>();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.ATTRIBUTE_MODIFIERS || currentValue instanceof ItemAttributeModifiers;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			ItemAttributeModifiers current = ctx.currentValue() instanceof ItemAttributeModifiers m ? m : ItemAttributeModifiers.EMPTY;
			entries = new ArrayList<>(current.modifiers());
			scrollOffset = 0;
			amountError = null;
			removeButtons = new ArrayList<>();

			// Top button: Open full Attribute Studio (edit existing modifiers, fuzzy search, modular slot grid)
			ctx.addWidget().accept(
				new StyledButton(x, y, width, 18, Component.literal("✦ Open Attribute Studio…"), () -> {
					net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
					mc.gui.setScreen(new com.cneditclient.ui.AttributeStudioScreen(
						mc.gui.screen(),
						new ItemAttributeModifiers(List.copyOf(entries)),
						updated -> {
							entries = new ArrayList<>(updated.modifiers());
							emit(ctx);
						}
					));
				}, 0xFF38BDF8).withTooltipText("Open full-screen Attribute Studio to edit existing modifiers, fuzzy-search all attributes, and toggle slots")
			);

			// Row 1: Attribute selector (‹ Attr ›) + Amount box
			List<Holder<Attribute>> attrs = allAttributes();
			if (attrIndex >= attrs.size()) attrIndex = 0;
			int row1Y = y + 24;
			int amountW = 58;
			int navW = 16;
			int attrW = Math.max(70, width - amountW - navW * 2 - 10);

			ctx.addWidget().accept(
				new StyledButton(x, row1Y, navW, 18, Component.literal("‹"), () -> {
					List<Holder<Attribute>> a = allAttributes();
					attrIndex = (attrIndex - 1 + a.size()) % a.size();
					syncUi();
				}).withTooltipText("Previous attribute")
			);

			attrBtn = new StyledButton(x + navW + 2, row1Y, attrW, 18, Component.empty(), () -> {
				List<Holder<Attribute>> a = allAttributes();
				attrIndex = (attrIndex + 1) % a.size();
				syncUi();
			}, 0xFF38BDF8).withTooltipText("Click or use ‹ / › to pick from all " + attrs.size() + " attributes");
			ctx.addWidget().accept(attrBtn);

			ctx.addWidget().accept(
				new StyledButton(x + navW + 2 + attrW + 2, row1Y, navW, 18, Component.literal("›"), () -> {
					List<Holder<Attribute>> a = allAttributes();
					attrIndex = (attrIndex + 1) % a.size();
					syncUi();
				}).withTooltipText("Next attribute")
			);

			EditBox amountBox = new EditBox(ctx.font(), x + navW * 2 + attrW + 8, row1Y, amountW, 18, Component.literal("Amount"));
			amountBox.setValue("2.0");
			amountBox.setResponder(t -> {
				try {
					Double.parseDouble(t.trim());
					amountError = null;
				} catch (NumberFormatException e) {
					amountError = "Invalid number";
				}
			});
			ctx.addWidget().accept(amountBox);

			// Row 2: Operation + Slot Group + Add button
			int row2Y = row1Y + 22;
			int addW = 66;
			int slotW = Math.min(82, Math.max(58, (width - addW - 8) / 2));
			int opW = Math.max(70, width - slotW - addW - 8);

			opBtn = new StyledButton(x, row2Y, opW, 18, Component.empty(), () -> {
				opIndex = (opIndex + 1) % OPERATIONS.length;
				syncUi();
			}, 0xFFA78BFA).withTooltipText("Cycle modifier operation (add_value, add_multiplied_base, add_multiplied_total)");
			ctx.addWidget().accept(opBtn);

			slotBtn = new StyledButton(x + opW + 4, row2Y, slotW, 18, Component.empty(), () -> {
				EquipmentSlotGroup[] sg = slotGroups();
				slotIndex = (slotIndex + 1) % sg.length;
				syncUi();
			}, 0xFF60A5FA).withTooltipText("Cycle equipment slot group (all " + slotGroups().length + " slots)");
			ctx.addWidget().accept(slotBtn);

			addBtn = new StyledButton(x + opW + slotW + 8, row2Y, addW, 18, Component.literal("+ Add"), () -> {
				if (isDuplicateSelected()) {
					ctx.setStatusMessage().accept("Attribute already exists on this slot!");
					return;
				}
				double amount;
				try {
					amount = Double.parseDouble(amountBox.getValue().trim());
					amountError = null;
				} catch (NumberFormatException e) {
					amountError = "Invalid number";
					return;
				}
				List<Holder<Attribute>> a = allAttributes();
				EquipmentSlotGroup[] sg = slotGroups();
				Holder<Attribute> attr = a.get(attrIndex % a.size());
				AttributeModifier.Operation op = OPERATIONS[opIndex];
				EquipmentSlotGroup slot = sg[slotIndex % sg.length];
				String base = holderShortName(attr) + "_" + slot.getSerializedName();
				Identifier id = uniqueModifierId(base);
				AttributeModifier modifier = new AttributeModifier(id, amount, op);
				entries.add(new ItemAttributeModifiers.Entry(attr, modifier, slot));
				emit(ctx);
				syncUi();
			}, 0xFF4ADE80);
			ctx.addWidget().accept(addBtn);

			// List section
			listStartY = row2Y + 34;
			int availH = Math.max(20, (y + height) - listStartY);
			visibleRows = Math.max(1, Math.min(7, availH / 20));

			scrollUpBtn = new StyledButton(x + width - 38, listStartY - 14, 17, 12, Component.literal("▲"), () -> {
				if (scrollOffset > 0) {
					scrollOffset--;
					syncUi();
				}
			}).withTooltipText("Scroll modifiers up");
			scrollDownBtn = new StyledButton(x + width - 19, listStartY - 14, 17, 12, Component.literal("▼"), () -> {
				if (scrollOffset + visibleRows < entries.size()) {
					scrollOffset++;
					syncUi();
				}
			}).withTooltipText("Scroll modifiers down");
			ctx.addWidget().accept(scrollUpBtn);
			ctx.addWidget().accept(scrollDownBtn);

			for (int i = 0; i < visibleRows; i++) {
				int rowIdx = i;
				int ry = listStartY + i * 20;
				StyledButton rem = new StyledButton(x + width - 20, ry + 1, 18, 16, Component.literal("×"), () -> {
					int actualIdx = scrollOffset + rowIdx;
					if (actualIdx >= 0 && actualIdx < entries.size()) {
						entries.remove(actualIdx);
						if (scrollOffset > 0 && scrollOffset + visibleRows > entries.size()) {
							scrollOffset = Math.max(0, entries.size() - visibleRows);
						}
						emit(ctx);
						syncUi();
					}
				}, 0xFFF87171).withTooltipText("Remove this attribute modifier");
				removeButtons.add(rem);
				ctx.addWidget().accept(rem);
			}

			syncUi();
		}

		private boolean isDuplicateSelected() {
			List<Holder<Attribute>> a = allAttributes();
			EquipmentSlotGroup[] sg = slotGroups();
			Holder<Attribute> selectedAttr = a.get(attrIndex % a.size());
			EquipmentSlotGroup selectedSlot = sg[slotIndex % sg.length];
			for (ItemAttributeModifiers.Entry entry : entries) {
				if (entry.attribute().equals(selectedAttr) && entry.slot() == selectedSlot) {
					return true;
				}
			}
			return false;
		}

		private Identifier uniqueModifierId(String base) {
			String clean = base.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
			int suffix = 1;
			while (true) {
				Identifier candidate = Identifier.fromNamespaceAndPath("cnedit", suffix == 1 ? clean : clean + "_" + suffix);
				boolean taken = false;
				for (ItemAttributeModifiers.Entry entry : entries) {
					if (entry.modifier().id().equals(candidate)) {
						taken = true;
						break;
					}
				}
				if (!taken) {
					return candidate;
				}
				suffix++;
			}
		}

		private void emit(EditorContext ctx) {
			ctx.onValueChanged().accept(new ItemAttributeModifiers(List.copyOf(entries)));
		}

		private void syncUi() {
			List<Holder<Attribute>> a = allAttributes();
			EquipmentSlotGroup[] sg = slotGroups();
			duplicateSelected = isDuplicateSelected();
			String attrName = holderShortName(a.get(attrIndex % a.size()));
			attrBtn.setMessage(Component.literal((duplicateSelected ? "✓ " : "") + attrName));
			attrBtn.setHighlighted(duplicateSelected);

			AttributeModifier.Operation op = OPERATIONS[opIndex];
			String opLabel = switch (op) {
				case ADD_VALUE -> "+ Wert";
				case ADD_MULTIPLIED_BASE -> "+ % Basis";
				case ADD_MULTIPLIED_TOTAL -> "× % Gesamt";
			};
			String opTip = switch (op) {
				case ADD_VALUE -> "add_value: Addiert den Wert direkt (+2.0 = +2)";
				case ADD_MULTIPLIED_BASE -> "add_multiplied_base: Addiert Wert × Basis (0.5 = +50% Basis)";
				case ADD_MULTIPLIED_TOTAL -> "add_multiplied_total: Multipliziert Gesamtwert mit (1 + Wert)";
			};
			opBtn.setMessage(Component.literal(opLabel));
			opBtn.withTooltipText(opTip);
			String slotName = sg[slotIndex % sg.length].getSerializedName();
			slotBtn.setMessage(Component.literal(slotName));

			if (duplicateSelected) {
				addBtn.setMessage(Component.literal("✓ Added"));
				addBtn.active = false;
				addBtn.withTooltipText("Already present for " + attrName + " on slot '" + slotName + "'");
			} else {
				addBtn.setMessage(Component.literal("+ Add"));
				addBtn.active = true;
				addBtn.withTooltipText("Add attribute modifier to list");
			}

			boolean needsScroll = entries.size() > visibleRows;
			scrollUpBtn.visible = needsScroll;
			scrollUpBtn.active = scrollOffset > 0;
			scrollDownBtn.visible = needsScroll;
			scrollDownBtn.active = scrollOffset + visibleRows < entries.size();

			for (int i = 0; i < removeButtons.size(); i++) {
				int idx = scrollOffset + i;
				StyledButton rem = removeButtons.get(i);
				rem.visible = idx < entries.size();
				rem.active = rem.visible;
			}
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			if (amountError != null) {
				graphics.text(ctx.font(), "✗ " + amountError, x, listStartY - 12, 0xFFF87171);
			} else if (duplicateSelected) {
				graphics.text(ctx.font(), "✓ Already active on this slot", x, listStartY - 12, 0xFFFBBF24);
			} else {
				graphics.text(ctx.font(), "Active Modifiers (" + entries.size() + "):", x, listStartY - 12, 0xFF94A3B8);
			}

			if (entries.isEmpty()) {
				graphics.fill(x, listStartY, x + width, listStartY + 22, 0x441E293B);
				graphics.text(ctx.font(), "No modifiers yet. Pick an attribute above and click '+ Add'.", x + 6, listStartY + 7, 0xFF64748B);
				return;
			}

			for (int i = 0; i < visibleRows; i++) {
				int idx = scrollOffset + i;
				if (idx >= entries.size()) {
					break;
				}
				ItemAttributeModifiers.Entry entry = entries.get(idx);
				int ry = listStartY + i * 20;
				graphics.fill(x, ry, x + width - 24, ry + 18, (i % 2 == 0) ? 0x551E293B : 0x331E293B);

				String name = holderShortName(entry.attribute());
				double amt = entry.modifier().amount();
				String amtStr = switch (entry.modifier().operation()) {
					case ADD_VALUE -> (amt >= 0 ? "+" : "") + formatNumber(amt);
					case ADD_MULTIPLIED_BASE -> (amt >= 0 ? "+" : "") + formatNumber(amt * 100.0) + "% base";
					case ADD_MULTIPLIED_TOTAL -> (amt >= 0 ? "+" : "") + formatNumber(amt * 100.0) + "% tot";
				};
				String slot = entry.slot().getSerializedName();
				String line = name + "  " + amtStr + "  [" + slot + "]";
				graphics.text(ctx.font(), trimToWidth(ctx, line, width - 34), x + 5, ry + 5, 0xFFE2E8F0);
			}
		}
	}

	// --- Enchantments & Stored Enchantments ---
	private static final class EnchantmentsModule implements ComponentEditorModule {
		private static final List<String> POPULAR_IDS = List.of(
			"sharpness", "unbreaking", "mending", "protection", "efficiency", "fortune", "looting"
		);

		private record ActiveEnchant(Holder<Enchantment> holder, String shortName, int level) {
		}

		private List<Holder<Enchantment>> allEnchants = new ArrayList<>();
		private List<ActiveEnchant> activeList = new ArrayList<>();
		private int pickerIndex = 0;
		private int scrollOffset = 0;
		private int visibleRows = 4;
		private int listStartY = 0;

		private StyledButton pickerBtn;
		private StyledButton addBtn;
		private StyledButton scrollUpBtn;
		private StyledButton scrollDownBtn;
		private List<Holder<Enchantment>> quickHolders = new ArrayList<>();
		private List<StyledButton> quickButtons = new ArrayList<>();
		private List<StyledButton> minusButtons = new ArrayList<>();
		private List<StyledButton> plusButtons = new ArrayList<>();
		private List<StyledButton> removeButtons = new ArrayList<>();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.ENCHANTMENTS
				|| type == DataComponents.STORED_ENCHANTMENTS
				|| currentValue instanceof ItemEnchantments;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			ItemEnchantments current = ctx.currentValue() instanceof ItemEnchantments e ? e : ItemEnchantments.EMPTY;
			ctx.addWidget().accept(
				new StyledButton(x, y + height - 20, width, 18, Component.literal("✦ Open Enchantment Studio…"), () -> {
					net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
					mc.gui.setScreen(new com.cneditclient.ui.EnchantmentStudioScreen(
						mc.gui.screen(),
						ctx.registries(),
						current,
						updated -> ctx.onValueChanged().accept(updated)
					));
				}, 0xFFA855F7).withTooltipText("Open full-screen Enchantment Studio with fuzzy search & level presets")
			);
			height = Math.max(80, height - 24);
			activeList = new ArrayList<>();
			for (Object2IntMap.Entry<Holder<Enchantment>> entry : current.entrySet()) {
				if (entry.getIntValue() > 0) {
					activeList.add(new ActiveEnchant(entry.getKey(), holderShortName(entry.getKey()), entry.getIntValue()));
				}
			}
			activeList.sort(Comparator.comparing(ActiveEnchant::shortName));

			allEnchants = new ArrayList<>();
			ctx.registries().lookup(Registries.ENCHANTMENT).ifPresent(lookup ->
				lookup.listElements()
					.sorted(Comparator.comparing(ref -> ref.key().identifier().getPath()))
					.forEach(allEnchants::add)
			);

			pickerIndex = 0;
			scrollOffset = 0;
			quickHolders = new ArrayList<>();
			quickButtons = new ArrayList<>();
			minusButtons = new ArrayList<>();
			plusButtons = new ArrayList<>();
			removeButtons = new ArrayList<>();

			// Row 1: Cycle registered enchantments + Add
			int row1Y = y + 12;
			int navW = 16;
			int addW = 64;
			int pickW = Math.max(80, width - navW - addW - 8);

			ctx.addWidget().accept(
				new StyledButton(x, row1Y, navW, 18, Component.literal("‹"), () -> {
					if (!allEnchants.isEmpty()) {
						pickerIndex = (pickerIndex - 1 + allEnchants.size()) % allEnchants.size();
						syncUi();
					}
				}).withTooltipText("Previous enchantment")
			);

			pickerBtn = new StyledButton(x + navW + 2, row1Y, pickW, 18, Component.empty(), () -> {
				if (!allEnchants.isEmpty()) {
					pickerIndex = (pickerIndex + 1) % allEnchants.size();
					syncUi();
				}
			}, 0xFFA78BFA).withTooltipText("Click to cycle all registered enchantments");
			ctx.addWidget().accept(pickerBtn);

			addBtn = new StyledButton(x + navW + pickW + 6, row1Y, addW, 18, Component.literal("+ Add"), () -> {
				if (!allEnchants.isEmpty()) {
					addEnchant(ctx, allEnchants.get(pickerIndex));
				}
			}, 0xFF4ADE80);
			ctx.addWidget().accept(addBtn);

			// Row 2: Popular quick-add pills
			int row2Y = row1Y + 22;
			int bx = x;
			for (String popId : POPULAR_IDS) {
				Holder<Enchantment> found = findByShortName(popId);
				if (found == null) {
					continue;
				}
				int bw = Math.max(40, ctx.font().width(popId) + 14);
				if (bx + bw > x + width) {
					break;
				}
				StyledButton pill = new StyledButton(bx, row2Y, bw, 16, Component.literal(popId), () -> addEnchant(ctx, found), 0xFF818CF8);
				quickHolders.add(found);
				quickButtons.add(pill);
				ctx.addWidget().accept(pill);
				bx += bw + 3;
			}

			// Active enchantments list
			listStartY = row2Y + 32;
			int availH = Math.max(20, (y + height) - listStartY);
			visibleRows = Math.max(1, Math.min(7, availH / 20));

			scrollUpBtn = new StyledButton(x + width - 38, listStartY - 14, 17, 12, Component.literal("▲"), () -> {
				if (scrollOffset > 0) {
					scrollOffset--;
					syncUi();
				}
			}).withTooltipText("Scroll enchantments up");
			scrollDownBtn = new StyledButton(x + width - 19, listStartY - 14, 17, 12, Component.literal("▼"), () -> {
				if (scrollOffset + visibleRows < activeList.size()) {
					scrollOffset++;
					syncUi();
				}
			}).withTooltipText("Scroll enchantments down");
			ctx.addWidget().accept(scrollUpBtn);
			ctx.addWidget().accept(scrollDownBtn);

			for (int i = 0; i < visibleRows; i++) {
				int rowIdx = i;
				int ry = listStartY + i * 20;
				int remX = x + width - 20;
				int plusX = remX - 20;
				int minusX = plusX - 20;

				StyledButton minus = new StyledButton(minusX, ry + 1, 18, 16, Component.literal("-"), () -> adjustLevel(ctx, scrollOffset + rowIdx, -1), 0xFFF59E0B)
					.withTooltipText("Decrease enchantment level");
				StyledButton plus = new StyledButton(plusX, ry + 1, 18, 16, Component.literal("+"), () -> adjustLevel(ctx, scrollOffset + rowIdx, 1), 0xFF4ADE80)
					.withTooltipText("Increase enchantment level");
				StyledButton rem = new StyledButton(remX, ry + 1, 18, 16, Component.literal("×"), () -> removeAt(ctx, scrollOffset + rowIdx), 0xFFF87171)
					.withTooltipText("Remove enchantment");

				minusButtons.add(minus);
				plusButtons.add(plus);
				removeButtons.add(rem);
				ctx.addWidget().accept(minus);
				ctx.addWidget().accept(plus);
				ctx.addWidget().accept(rem);
			}

			syncUi();
		}

		private Holder<Enchantment> findByShortName(String shortName) {
			for (Holder<Enchantment> h : allEnchants) {
				if (holderShortName(h).equals(shortName)) {
					return h;
				}
			}
			return null;
		}

		private boolean hasEnchant(Holder<Enchantment> holder) {
			for (ActiveEnchant ae : activeList) {
				if (ae.holder().equals(holder)) {
					return true;
				}
			}
			return false;
		}

		private void addEnchant(EditorContext ctx, Holder<Enchantment> holder) {
			if (hasEnchant(holder)) {
				return;
			}
			activeList.add(new ActiveEnchant(holder, holderShortName(holder), 1));
			activeList.sort(Comparator.comparing(ActiveEnchant::shortName));
			emit(ctx);
			syncUi();
		}

		private void adjustLevel(EditorContext ctx, int idx, int delta) {
			if (idx < 0 || idx >= activeList.size()) {
				return;
			}
			ActiveEnchant ae = activeList.get(idx);
			int nextLvl = Math.max(1, Math.min(255, ae.level() + delta));
			activeList.set(idx, new ActiveEnchant(ae.holder(), ae.shortName(), nextLvl));
			emit(ctx);
			syncUi();
		}

		private void removeAt(EditorContext ctx, int idx) {
			if (idx < 0 || idx >= activeList.size()) {
				return;
			}
			activeList.remove(idx);
			if (scrollOffset > 0 && scrollOffset + visibleRows > activeList.size()) {
				scrollOffset = Math.max(0, activeList.size() - visibleRows);
			}
			emit(ctx);
			syncUi();
		}

		private void emit(EditorContext ctx) {
			ItemEnchantments.Mutable mutable = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
			for (ActiveEnchant ae : activeList) {
				mutable.set(ae.holder(), ae.level());
			}
			ctx.onValueChanged().accept(mutable.toImmutable());
		}

		private void syncUi() {
			if (allEnchants.isEmpty()) {
				pickerBtn.setMessage(Component.literal("(no registry)"));
				pickerBtn.active = false;
				addBtn.active = false;
			} else {
				Holder<Enchantment> sel = allEnchants.get(pickerIndex);
				boolean exists = hasEnchant(sel);
				String name = holderShortName(sel);
				pickerBtn.setMessage(Component.literal((exists ? "✓ " : "") + name));
				pickerBtn.setHighlighted(exists);
				addBtn.setMessage(Component.literal(exists ? "✓ Added" : "+ Add"));
				addBtn.active = !exists;
				addBtn.withTooltipText(exists ? name + " is already on this item" : "Add " + name + " (Level 1)");
			}

			for (int i = 0; i < quickButtons.size(); i++) {
				Holder<Enchantment> h = quickHolders.get(i);
				boolean exists = hasEnchant(h);
				String name = holderShortName(h);
				StyledButton pill = quickButtons.get(i);
				pill.setMessage(Component.literal((exists ? "✓ " : "+") + name));
				pill.setHighlighted(exists);
				pill.active = !exists;
				pill.withTooltipText(exists ? name + " already added" : "Quick-add " + name + " I");
			}

			boolean needsScroll = activeList.size() > visibleRows;
			scrollUpBtn.visible = needsScroll;
			scrollUpBtn.active = scrollOffset > 0;
			scrollDownBtn.visible = needsScroll;
			scrollDownBtn.active = scrollOffset + visibleRows < activeList.size();

			for (int i = 0; i < visibleRows; i++) {
				int idx = scrollOffset + i;
				boolean vis = idx < activeList.size();
				minusButtons.get(i).visible = vis;
				minusButtons.get(i).active = vis && activeList.get(idx).level() > 1;
				plusButtons.get(i).visible = vis;
				plusButtons.get(i).active = vis && activeList.get(idx).level() < 255;
				removeButtons.get(i).visible = vis;
				removeButtons.get(i).active = vis;
			}
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Add Enchantment (Quick-Add or Cycle Registry):", x, y, 0xFF94A3B8);
			graphics.text(ctx.font(), "Active Enchantments (" + activeList.size() + "):", x, listStartY - 12, 0xFF94A3B8);

			if (activeList.isEmpty()) {
				graphics.fill(x, listStartY, x + width, listStartY + 22, 0x441E293B);
				graphics.text(ctx.font(), "No enchantments. Click a pill or '+ Add' above.", x + 6, listStartY + 7, 0xFF64748B);
				return;
			}

			for (int i = 0; i < visibleRows; i++) {
				int idx = scrollOffset + i;
				if (idx >= activeList.size()) {
					break;
				}
				ActiveEnchant ae = activeList.get(idx);
				int ry = listStartY + i * 20;
				graphics.fill(x, ry, x + width - 64, ry + 18, (i % 2 == 0) ? 0x551E293B : 0x331E293B);
				String label = ae.shortName() + "  Lvl " + ae.level();
				graphics.text(ctx.font(), trimToWidth(ctx, label, width - 74), x + 6, ry + 5, 0xFFC4B5FD);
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
	private static final class PotionContentsModule implements ComponentEditorModule {
		private List<Holder<Potion>> allPotions = new ArrayList<>();
		private List<Holder<MobEffect>> allEffects = new ArrayList<>();

		private Holder<Potion> selectedPotion = null;
		private Integer customColor = null;
		private Optional<String> customName = Optional.empty();
		private List<MobEffectInstance> customEffects = new ArrayList<>();

		private int potionIndex = -1; // -1 = none
		private int effectIndex = 0;
		private boolean addParticles = true;
		private int scrollOffset = 0;
		private int visibleRows = 3;
		private int listStartY = 0;
		private String errorText = null;

		private StyledButton potionBtn;
		private StyledButton clearPotionBtn;
		private StyledButton clearColorBtn;
		private StyledButton effectBtn;
		private StyledButton particlesBtn;
		private StyledButton scrollUpBtn;
		private StyledButton scrollDownBtn;
		private List<StyledButton> removeButtons = new ArrayList<>();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.POTION_CONTENTS || currentValue instanceof PotionContents;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			PotionContents current = ctx.currentValue() instanceof PotionContents pc ? pc : PotionContents.EMPTY;
			ctx.addWidget().accept(
				new StyledButton(x, y + height - 20, width, 18, Component.literal("✦ Open Potion Studio…"), () -> {
					net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
					mc.gui.setScreen(new com.cneditclient.ui.PotionStudioScreen(
						mc.gui.screen(),
						current,
						updated -> ctx.onValueChanged().accept(updated)
					));
				}, 0xFF38BDF8).withTooltipText("Open full-screen Potion & Effects Studio with fuzzy search & effect editing")
			);
			height = Math.max(80, height - 24);
			selectedPotion = current.potion().orElse(null);
			customColor = current.customColor().orElse(null);
			customName = current.customName();
			customEffects = new ArrayList<>(current.customEffects());
			errorText = null;
			scrollOffset = 0;
			addParticles = true;
			removeButtons = new ArrayList<>();

			allPotions = new ArrayList<>();
			ctx.registries().lookup(Registries.POTION).ifPresentOrElse(
				lookup -> lookup.listElements()
					.sorted(Comparator.comparing(ref -> ref.key().identifier().getPath()))
					.forEach(allPotions::add),
				() -> BuiltInRegistries.POTION.listElements()
					.sorted(Comparator.comparing(ref -> ref.key().identifier().getPath()))
					.forEach(allPotions::add)
			);

			allEffects = new ArrayList<>();
			ctx.registries().lookup(Registries.MOB_EFFECT).ifPresentOrElse(
				lookup -> lookup.listElements()
					.sorted(Comparator.comparing(ref -> ref.key().identifier().getPath()))
					.forEach(allEffects::add),
				() -> BuiltInRegistries.MOB_EFFECT.listElements()
					.sorted(Comparator.comparing(ref -> ref.key().identifier().getPath()))
					.forEach(allEffects::add)
			);

			potionIndex = -1;
			if (selectedPotion != null) {
				for (int i = 0; i < allPotions.size(); i++) {
					if (allPotions.get(i).equals(selectedPotion)) {
						potionIndex = i;
						break;
					}
				}
			}
			effectIndex = 0;

			// Row 1: Base Potion cycle + Clear + Optional Custom Color (#RRGGBB) + Clear
			int row1Y = y + 11;
			int clearW = 18;
			int colorBoxW = 62;
			int swatchGap = 20;
			int potionW = Math.max(76, width - clearW - colorBoxW - clearW - swatchGap - 14);

			potionBtn = new StyledButton(x, row1Y, potionW, 18, Component.empty(), () -> {
				if (!allPotions.isEmpty()) {
					potionIndex = (potionIndex + 1) % allPotions.size();
					selectedPotion = allPotions.get(potionIndex);
					emit(ctx);
					syncUi();
				}
			}, 0xFF38BDF8).withTooltipText("Click to cycle base potion");
			ctx.addWidget().accept(potionBtn);

			clearPotionBtn = new StyledButton(x + potionW + 2, row1Y, clearW, 18, Component.literal("×"), () -> {
				potionIndex = -1;
				selectedPotion = null;
				emit(ctx);
				syncUi();
			}, 0xFFF87171).withTooltipText("Clear base potion");
			ctx.addWidget().accept(clearPotionBtn);

			int colorX = x + potionW + clearW + 8 + swatchGap;
			EditBox colorBox = new EditBox(ctx.font(), colorX, row1Y, colorBoxW, 18, Component.literal("Color"));
			colorBox.setMaxLength(7);
			colorBox.setHint(Component.literal("#RRGGBB"));
			colorBox.setValue(customColor != null ? String.format(Locale.ROOT, "#%06X", customColor & 0xFFFFFF) : "");
			colorBox.setResponder(t -> {
				String s = t.trim();
				if (s.isEmpty()) {
					customColor = null;
					errorText = null;
					emit(ctx);
					syncUi();
					return;
				}
				Integer rgb = parseHexRgb(s);
				if (rgb == null) {
					errorText = "Color: use #RRGGBB";
					return;
				}
				customColor = rgb;
				errorText = null;
				emit(ctx);
				syncUi();
			});
			ctx.addWidget().accept(colorBox);

			clearColorBtn = new StyledButton(colorX + colorBoxW + 2, row1Y, clearW, 18, Component.literal("×"), () -> {
				customColor = null;
				colorBox.setValue("");
				emit(ctx);
				syncUi();
			}, 0xFFF87171).withTooltipText("Clear custom potion color");
			ctx.addWidget().accept(clearColorBtn);

			// Row 2: Add Custom Effect form (Effect picker, Duration sec, Amp/Lvl, Particles, + Add)
			int row2Y = row1Y + 28;
			int navW = 16;
			int durW = 42;
			int ampW = 30;
			int partW = 46;
			int addW = 42;
			int effW = Math.max(58, width - navW - durW - ampW - partW - addW - 14);

			ctx.addWidget().accept(
				new StyledButton(x, row2Y, navW, 18, Component.literal("‹"), () -> {
					if (!allEffects.isEmpty()) {
						effectIndex = (effectIndex - 1 + allEffects.size()) % allEffects.size();
						syncUi();
					}
				}).withTooltipText("Previous mob effect")
			);

			effectBtn = new StyledButton(x + navW + 2, row2Y, effW, 18, Component.empty(), () -> {
				if (!allEffects.isEmpty()) {
					effectIndex = (effectIndex + 1) % allEffects.size();
					syncUi();
				}
			}, 0xFFA78BFA).withTooltipText("Click to cycle mob effects");
			ctx.addWidget().accept(effectBtn);

			int durX = x + navW + effW + 5;
			EditBox durBox = new EditBox(ctx.font(), durX, row2Y, durW, 18, Component.literal("Sec"));
			durBox.setValue("30");
			ctx.addWidget().accept(durBox);

			int ampX = durX + durW + 3;
			EditBox ampBox = new EditBox(ctx.font(), ampX, row2Y, ampW, 18, Component.literal("Lvl"));
			ampBox.setValue("1");
			ctx.addWidget().accept(ampBox);

			int partX = ampX + ampW + 3;
			particlesBtn = new StyledButton(partX, row2Y, partW, 18, Component.empty(), () -> {
				addParticles = !addParticles;
				syncUi();
			}, 0xFF38BDF8).withTooltipText("Toggle effect particles visibility");
			ctx.addWidget().accept(particlesBtn);

			int addX = partX + partW + 3;
			ctx.addWidget().accept(
				new StyledButton(addX, row2Y, addW, 18, Component.literal("+ Add"), () -> {
					if (allEffects.isEmpty()) {
						return;
					}
					int ticks;
					try {
						int sec = Integer.parseInt(durBox.getValue().trim());
						ticks = sec < 0 ? MobEffectInstance.INFINITE_DURATION : sec * 20;
					} catch (NumberFormatException e) {
						errorText = "Invalid duration (sec, -1=inf)";
						return;
					}
					int amp;
					try {
						int lvl = Integer.parseInt(ampBox.getValue().trim());
						amp = Math.max(0, Math.min(255, lvl - 1));
					} catch (NumberFormatException e) {
						errorText = "Invalid level (1..256)";
						return;
					}
					errorText = null;
					Holder<MobEffect> eff = allEffects.get(effectIndex);
					customEffects.add(new MobEffectInstance(eff, ticks, amp, false, addParticles, true));
					emit(ctx);
					syncUi();
				}, 0xFF4ADE80).withTooltipText("Add custom mob effect (duration in seconds, -1 = infinite)")
			);

			// Custom Effects List
			listStartY = row2Y + 32;
			int availH = Math.max(20, (y + height) - listStartY);
			visibleRows = Math.max(1, Math.min(6, availH / 20));

			scrollUpBtn = new StyledButton(x + width - 38, listStartY - 14, 17, 12, Component.literal("▲"), () -> {
				if (scrollOffset > 0) {
					scrollOffset--;
					syncUi();
				}
			}).withTooltipText("Scroll effects up");
			scrollDownBtn = new StyledButton(x + width - 19, listStartY - 14, 17, 12, Component.literal("▼"), () -> {
				if (scrollOffset + visibleRows < customEffects.size()) {
					scrollOffset++;
					syncUi();
				}
			}).withTooltipText("Scroll effects down");
			ctx.addWidget().accept(scrollUpBtn);
			ctx.addWidget().accept(scrollDownBtn);

			for (int i = 0; i < visibleRows; i++) {
				int rowIdx = i;
				int ry = listStartY + i * 20;
				StyledButton rem = new StyledButton(x + width - 20, ry + 1, 18, 16, Component.literal("×"), () -> {
					int actualIdx = scrollOffset + rowIdx;
					if (actualIdx >= 0 && actualIdx < customEffects.size()) {
						customEffects.remove(actualIdx);
						if (scrollOffset > 0 && scrollOffset + visibleRows > customEffects.size()) {
							scrollOffset = Math.max(0, customEffects.size() - visibleRows);
						}
						emit(ctx);
						syncUi();
					}
				}, 0xFFF87171).withTooltipText("Remove custom effect");
				removeButtons.add(rem);
				ctx.addWidget().accept(rem);
			}

			syncUi();
		}

		private void emit(EditorContext ctx) {
			ctx.onValueChanged().accept(new PotionContents(
				Optional.ofNullable(selectedPotion),
				Optional.ofNullable(customColor),
				List.copyOf(customEffects),
				customName
			));
		}

		private void syncUi() {
			String pName = selectedPotion != null ? holderShortName(selectedPotion) : "(none)";
			potionBtn.setMessage(Component.literal("Base: " + pName));
			potionBtn.setHighlighted(selectedPotion != null);
			clearPotionBtn.active = selectedPotion != null;
			clearColorBtn.active = customColor != null;

			if (allEffects.isEmpty()) {
				effectBtn.setMessage(Component.literal("(none)"));
				effectBtn.active = false;
			} else {
				effectBtn.setMessage(Component.literal(holderShortName(allEffects.get(effectIndex))));
			}

			particlesBtn.setMessage(Component.literal(addParticles ? "Ptcl:ON" : "Ptcl:OFF"));
			particlesBtn.setHighlighted(addParticles);

			boolean needsScroll = customEffects.size() > visibleRows;
			scrollUpBtn.visible = needsScroll;
			scrollUpBtn.active = scrollOffset > 0;
			scrollDownBtn.visible = needsScroll;
			scrollDownBtn.active = scrollOffset + visibleRows < customEffects.size();

			for (int i = 0; i < removeButtons.size(); i++) {
				int idx = scrollOffset + i;
				StyledButton rem = removeButtons.get(i);
				rem.visible = idx < customEffects.size();
				rem.active = rem.visible;
			}
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), "Base Potion & Custom Color (#RRGGBB):", x, y, 0xFF94A3B8);

			// Live potion color swatch next to color input
			int clearW = 18;
			int colorBoxW = 62;
			int swatchGap = 20;
			int potionW = Math.max(76, width - clearW - colorBoxW - clearW - swatchGap - 14);
			int swatchX = x + potionW + clearW + 8;
			int swatchY = y + 11;
			int previewRgb = customColor != null
				? (customColor & 0xFFFFFF)
				: (new PotionContents(Optional.ofNullable(selectedPotion), Optional.empty(), List.copyOf(customEffects), customName).getColor() & 0xFFFFFF);
			graphics.fill(swatchX, swatchY, swatchX + 16, swatchY + 18, 0xFF475569);
			graphics.fill(swatchX + 1, swatchY + 1, swatchX + 15, swatchY + 17, 0xFF000000 | previewRgb);

			graphics.text(ctx.font(), "Add Effect (Effect / Sec / Lvl / Particles):", x, y + 30, 0xFF94A3B8);

			if (errorText != null) {
				graphics.text(ctx.font(), "✗ " + errorText, x, listStartY - 12, 0xFFF87171);
			} else {
				graphics.text(ctx.font(), "Custom Effects (" + customEffects.size() + "):", x, listStartY - 12, 0xFF94A3B8);
			}

			if (customEffects.isEmpty()) {
				graphics.fill(x, listStartY, x + width, listStartY + 22, 0x441E293B);
				graphics.text(ctx.font(), "No custom effects. Pick one above and click '+ Add'.", x + 6, listStartY + 7, 0xFF64748B);
				return;
			}

			for (int i = 0; i < visibleRows; i++) {
				int idx = scrollOffset + i;
				if (idx >= customEffects.size()) {
					break;
				}
				MobEffectInstance inst = customEffects.get(idx);
				int ry = listStartY + i * 20;
				graphics.fill(x, ry, x + width - 24, ry + 18, (i % 2 == 0) ? 0x551E293B : 0x331E293B);
				String name = holderShortName(inst.getEffect());
				String dur = inst.isInfiniteDuration() ? "∞" : (inst.getDuration() / 20) + "s";
				int lvl = inst.getAmplifier() + 1;
				String ptcl = inst.isVisible() ? "" : " [no-ptcl]";
				String line = name + "  Lvl " + lvl + "  (" + dur + ")" + ptcl;
				graphics.text(ctx.font(), trimToWidth(ctx, line, width - 34), x + 5, ry + 5, 0xFFE2E8F0);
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
