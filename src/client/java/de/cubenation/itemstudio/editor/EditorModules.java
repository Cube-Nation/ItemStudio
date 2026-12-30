package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.MiniMessageParser;
import de.cubenation.itemstudio.ui.ColorListEditor;
import de.cubenation.itemstudio.ui.SpritePickerScreen;
import de.cubenation.itemstudio.ui.StyledButton;
import de.cubenation.itemstudio.ui.TextStudioScreen;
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
		List<ComponentEditorModule> list = new ArrayList<>(StudioModules.primary());
		list.addAll(EffectsAndVisualModules.all());
		list.addAll(ToolModules.all());
		list.addAll(MiscStudioModules.all());
		list.addAll(NewComponentModules.all());
		list.addAll(ItemStackModules.all());
		list.addAll(List.of(
			new UnitModule(),
			new GlintModule(),
			new DurabilityModule(),
			new IntegerModule(),
			new RarityModule(),
			new TextComponentModule(),
			new LoreModule(),
			new AttributeModifiersModule(),
			new EnchantmentsModule(),
			new DyedColorModule(),
			new IdentifierModule(),
			new EnchantableModule(),
			new DyeColorModule(),
			new PotionContentsModule()
		));
		list.addAll(SimpleValueModules.all());
		list.addAll(DataComponentModules.all());
		list.addAll(ExtraEditorModules.all());
		list.addAll(StudioModules.generic());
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
			graphics.text(ctx.font(), trimToWidth(ctx, Component.translatable("ici.module.unit.active").getString(), width - 16), x + 10, y + 8, 0xFF86EFAC);
			graphics.text(ctx.font(), trimToWidth(ctx, Component.translatable("ici.module.unit.hint").getString(), width - 16), x + 10, y + 21, 0xFFCBD5E1);
		}
	}

	// --- enchantment_glint_override, the only on/off component ---
	private static final class GlintModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.ENCHANTMENT_GLINT_OVERRIDE;
		}

		/** The three states of the glint; the first one is no value, which is "removed" on items that have one of their own. */
		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			Object plain = ctx.stack().get().getPrototype().get(ctx.type());
			String own = " (this item's default)";
			int total = Math.min(260, width);
			int autoW = Math.min(total / 2, ctx.font().width("When enchanted") + 14);
			int bw = (total - autoW - 8) / 2;
			addChoice(ctx, x, y, autoW, "When enchanted", "Glints only while the item is enchanted" + (plain == null ? own : ""), 0xFF38BDF8, ctx.currentValue() == null, null);
			addChoice(ctx, x + autoW + 4, y, bw, "On", "Always glints" + (Boolean.TRUE.equals(plain) ? own : ""), 0xFF4ADE80, Boolean.TRUE.equals(ctx.currentValue()), true);
			addChoice(ctx, x + autoW + 4 + bw + 4, y, bw, "Off", "Never glints, even when enchanted" + (Boolean.FALSE.equals(plain) ? own : ""), 0xFFF87171, Boolean.FALSE.equals(ctx.currentValue()), false);
		}

		private static void addChoice(EditorContext ctx, int x, int y, int w, String label, String tip, int color, boolean chosen, Object value) {
			ctx.addWidget().accept(new StyledButton(x, y, w, 20, Component.literal(label), () -> ctx.commitAndRebuild(value), color)
				.setHighlighted(chosen).withTooltipText(tip));
		}
	}

	// --- damage and max_damage: always edited together ---
	private static final class DurabilityModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.DAMAGE || type == DataComponents.MAX_DAMAGE;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			var form = new de.cubenation.itemstudio.ui.FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			var durability = new de.cubenation.itemstudio.ui.DurabilityForm();
			durability.load(ctx.stack().get(), 250);
			Runnable store = () -> {
				durability.apply(ctx.stack().get());
				ctx.onValueChanged().accept(ctx.stack().get().get(ctx.type()));
			};
			if (!ctx.stack().get().has(DataComponents.MAX_DAMAGE)) {
				form.note("Has no effect: this item has no max durability.");
				form.button("+ Set a max durability", "Lets the item wear out (max_damage). It then doesn't stack.", 0xFF4ADE80, () -> {
					store.run();
					ctx.requestRebuild().run();
				});
				return;
			}
			durability.build(form, store);
		}
	}

	// --- Integer components (max_stack_size, repair_cost, map_id, ...) ---
	private static final class IntegerModule implements ComponentEditorModule {
		private record Spec(String label, String tooltip, int min, int max, int step) {
		}

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return currentValue instanceof Integer
				|| type == DataComponents.MAX_STACK_SIZE
				|| type == DataComponents.REPAIR_COST;
		}

		private static Spec spec(DataComponentType<?> type) {
			if (type == DataComponents.MAX_STACK_SIZE) return new Spec("Max stack size", "How many items fit in one slot (1 – 99). Not combinable with durability.", 1, 99, 1);
			if (type == DataComponents.REPAIR_COST) return new Spec("Repair cost (levels)", "Extra XP levels added to anvil operations. Grows with every anvil use.", 0, Integer.MAX_VALUE, 1);
			if (type == DataComponents.ADDITIONAL_TRADE_COST) return new Spec("Extra trade cost", "Additional emeralds villagers charge for this item.", -1000, 1000, 1);
			return new Spec("Value", null, Integer.MIN_VALUE, Integer.MAX_VALUE, 1);
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			Spec spec = spec(ctx.type());
			int current = ctx.currentValue() instanceof Integer i ? i : Math.max(0, spec.min());
			de.cubenation.itemstudio.ui.FormBuilder form = new de.cubenation.itemstudio.ui.FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.number(spec.label(), spec.tooltip(), current, spec.min(), spec.max(), spec.step(), true,
				v -> ctx.onValueChanged().accept((int) v));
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
		private static final int LOW = 98;

		private static final int ITALIC_W = 20;

		private Component preview = Component.empty();
		/** The preview as the game draws it: rarity color, and a custom name is italic unless it says otherwise. */
		private Component shown = Component.empty();
		/** Only for custom_name, which the game makes italic. */
		private StyledButton italicButton;

		private void setPreview(EditorContext ctx, Component name) {
			preview = name;
			var stack = ctx.stack().get();
			var look = Component.empty().append(name).withStyle(stack.getRarity().color());
			shown = ctx.type() == DataComponents.CUSTOM_NAME ? look.withStyle(ChatFormatting.ITALIC) : look;
			if (italicButton == null) return;
			boolean italic = isItalic(shown);
			italicButton.setHighlighted(italic);
			italicButton.withHelp(italic ? "## Italic name\n> The game makes custom names italic, like a rename in an anvil.\nMake it upright (<!i>), as names from Text Studio are"
				: "## Upright name\n> The name turns off the italics the game gives custom names.\nMake it italic, like a rename in an anvil");
		}

		/** True if every character is drawn italic (also for an empty text). */
		private static boolean isItalic(Component text) {
			return text.visit((style, part) -> part.isEmpty() || style.isItalic() ? java.util.Optional.empty() : java.util.Optional.of(true),
				net.minecraft.network.chat.Style.EMPTY).isEmpty();
		}

		/** Turns the italics of a whole name on or off in its MiniMessage text. */
		private static String toggleItalic(String text, boolean italic) {
			return italic ? "<!i>" + text.replaceAll("(?i)</?!?(i|italic|em)>", "") : text.replaceAll("(?i)</?!(i|italic|em)>", "");
		}

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.CUSTOM_NAME || type == DataComponents.ITEM_NAME;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			Component current = ctx.currentValue() instanceof Component c ? c : Component.empty();
			// low window: field and studio button share one row, without the label and the preview
			boolean low = height < LOW;
			int studioW = low ? Math.min(70, width / 2) : Math.min(148, width);
			boolean canBeItalic = ctx.type() == DataComponents.CUSTOM_NAME;
			int italicW = canBeItalic ? ITALIC_W + 4 : 0;
			EditBox box = new EditBox(ctx.font(), x + italicW, low ? y + 2 : y + 14, (low ? width - studioW - 4 : width) - italicW, 20, Component.literal("Text"));
			box.setMaxLength(8192);
			String initialText = toText(current, true);
			box.setValue(initialText);
			box.setResponder(text -> {
				Component updated = MiniMessageParser.parse(text);
				ctx.onValueChanged().accept(updated);
				setPreview(ctx, updated);
			});
			ctx.addWidget().accept(box);
			italicButton = !canBeItalic ? null : new StyledButton(x, box.getY(), ITALIC_W, 20,
				Component.literal("I").withStyle(ChatFormatting.ITALIC), () -> box.setValue(toggleItalic(box.getValue(), isItalic(shown))));
			if (canBeItalic) ctx.addWidget().accept(italicButton);
			setPreview(ctx, current);

			int btnY = low ? y + 2 : y + 78;
			ctx.addWidget().accept(
				new StyledButton(low ? x + width - studioW : x, btnY, studioW, 20, Component.literal(low ? "✦ Studio…" : "✦ Open in Text Studio…"), () -> {
					Minecraft mc = Minecraft.getInstance();
					@SuppressWarnings("unchecked")
					DataComponentType<Component> textType = (DataComponentType<Component>) ctx.type();
					mc.gui.setScreen(new TextStudioScreen(mc.gui.screen(), toText(preview, false), de.cubenation.itemstudio.ui.TextCapabilities.ITEM_NAME, updated -> {
						ctx.onValueChanged().accept(updated);
						setPreview(ctx, updated);
					}).withPreview(de.cubenation.itemstudio.ui.TextPreview.itemComponent(ctx.stack().get(), textType)));
				}, 0xFF38BDF8).withTooltipText("Edit colors, gradients, shadows, sprites, hover & click in Text Studio")
			);
			if (!low && studioW + 6 + 108 <= width) {
				ctx.addWidget().accept(
					new StyledButton(x + studioW + 6, btnY, 108, 20, Component.translatable("ici.button.copy_tellraw"), () -> {
						String json = ComponentCodecHelper.encodeToCompactJson(DataComponents.CUSTOM_NAME, preview, ctx.registries());
						Minecraft.getInstance().keyboardHandler.setClipboard(ComponentCodecHelper.commandSafe("/tellraw @a " + json));
						ctx.setStatusMessage().accept(Component.translatable("ici.toast.copied_tellraw").getString());
					}, 0xFF4ADE80).withTooltipText("Copy /tellraw @a JSON command to clipboard")
				);
			}
		}

		/** The name as MiniMessage. A plain translated name (the default of an item) is shown as the text it stands for. */
		private static String toText(Component name, boolean keepNoItalic) {
			String plain = name.getString();
			boolean translated = name.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents
				&& name.getSiblings().isEmpty() && name.getStyle().isEmpty();
			return translated || plain.indexOf('§') >= 0 ? legacySectionToMiniMessage(plain)
				: de.cubenation.itemstudio.ui.RichTextDocument.componentToMiniMessage(name, keepNoItalic);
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
			if (height < LOW) return;
			graphics.text(ctx.font(), "Quick Name (use Text Studio for colors, gradients & sprites):", x, y, 0xFF94A3B8);
			int py = y + 40;
			graphics.text(ctx.font(), Component.translatable("ici.module.text.preview"), x, py, 0xFF94A3B8);
			graphics.fill(x, py + 12, x + width, py + 32, 0x88100818);
			graphics.text(ctx.font(), shown, x + 8, py + 18, 0xFFFFFFFF);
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
					mc.gui.setScreen(new de.cubenation.itemstudio.ui.LoreStudioScreen(
						mc.gui.screen(),
						lore,
						updated -> {
							previewLines = updated.lines();
							ctx.onValueChanged().accept(updated);
						}
					).withPreviewBase(ctx.stack().get()
					));
				}, 0xFF38BDF8).withTooltipText("Open Lore Studio to add, insert, reorder, duplicate, remove and edit lines (max " + ItemLore.MAX_LINES + ")")
			);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			int py = y + 26;
			graphics.text(ctx.font(), "Lore preview (" + previewLines.size() + " / " + ItemLore.MAX_LINES + " lines):", x, py, 0xFF94A3B8);
			py += 14;
			if (previewLines.isEmpty()) {
				graphics.text(ctx.font(), "No lore lines yet.", x + 4, py, 0xFF64748B);
				return;
			}
			net.minecraft.network.chat.Style loreStyle = net.minecraft.network.chat.Style.EMPTY.withColor(ChatFormatting.DARK_PURPLE).withItalic(true);
			int shown = 0;
			for (int i = 0; i < previewLines.size() && py + 24 < y + height; i++) {
				Component styled = Component.empty().withStyle(loreStyle).append(previewLines.get(i));
				var parts = ctx.font().split(styled, Math.max(20, width - 8));
				if (!parts.isEmpty()) {
					graphics.text(ctx.font(), parts.getFirst(), x + 4, py, 0xFFFFFFFF);
				}
				py += 12;
				shown++;
			}
			if (shown < previewLines.size()) {
				graphics.text(ctx.font(), "… " + (previewLines.size() - shown) + " more line(s)", x + 4, py, 0xFF64748B);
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
					mc.gui.setScreen(new de.cubenation.itemstudio.ui.AttributeStudioScreen(
						mc.gui.screen(),
						current,
						updated -> {
							entries = updated.modifiers();
							ctx.onValueChanged().accept(updated);
						}
					).withPreviewBase(ctx.stack().get()));
				}, 0xFF38BDF8).withTooltipText("Edit attribute, id, amount, operation, slot and tooltip display of every modifier")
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
			for (int i = 0; i < entries.size(); i++) {
				ItemAttributeModifiers.Entry e = entries.get(i);
				if (py + 14 > y + height) {
					graphics.text(ctx.font(), "… +" + (entries.size() - i) + " more", x + 4, py, 0xFF64748B);
					break;
				}
				String line = de.cubenation.itemstudio.ui.AttributeStudioScreen.effectText(e) + "  [" + e.slot().getSerializedName() + "]"
					+ switch (e.display().type()) {
						case DEFAULT -> "";
						case HIDDEN -> "  (hidden)";
						case OVERRIDE -> "  (custom text)";
					};
				graphics.fill(x, py - 1, x + width, py + 12, 0x331E293B);
				graphics.text(ctx.font(), ctx.font().plainSubstrByWidth(line, width - 8), x + 4, py + 2, 0xFFE2E8F0);
				py += 15;
			}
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
				int max = e.getKey().value().getMaxLevel();
				rows.add(e.getKey().value().description().getString() + " " + de.cubenation.itemstudio.ui.EnchantmentStudioScreen.roman(e.getIntValue())
					+ (e.getIntValue() > max ? "  (above vanilla max " + max + ")" : ""));
			}
			previewRows = rows;
			ctx.addWidget().accept(
				new StyledButton(x, y, width, 20, Component.literal("✦ Open Enchantment Studio…"), () -> {
					net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
					mc.gui.setScreen(new de.cubenation.itemstudio.ui.EnchantmentStudioScreen(
						mc.gui.screen(),
						ctx.registries(),
						current,
						updated -> ctx.onValueChanged().accept(updated)
					));
				}, 0xFFA855F7).withTooltipText("Add, remove and level enchantments (searchable list, level presets, max-level and conflict hints)")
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
				Integer parsed = ColorListEditor.parseHex(text);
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
			ctx.addWidget().accept(de.cubenation.itemstudio.ui.ColorButton.picker(x, y + 12, 24, 20, "Dyed color", () -> currentRgb,
				DyeColor::getTextureDiffuseColor, rgb -> {
					currentRgb = rgb;
					ctx.onValueChanged().accept(new DyedItemColor(rgb));
				}));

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
			int sy = y + 12;

			if (hexError != null) {
				graphics.text(ctx.font(), "✗ " + hexError, x + 168, sy + 6, 0xFFF87171);
			}
			graphics.text(ctx.font(), "Vanilla Dye Presets:", x, y + 37, 0xFF94A3B8);
		}
	}

	// --- Identifier (item_model, tooltip_style) ---
	private static final class IdentifierModule implements ComponentEditorModule {
		private boolean valid = true;
		/** Only for tooltip_style, where an empty field means the normal tooltip. */
		private java.util.Map<String, de.cubenation.itemstudio.ui.TooltipStyles.Style> styles = java.util.Map.of();
		private String typed = "";

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.ITEM_MODEL
				|| type == DataComponents.TOOLTIP_STYLE
				|| currentValue instanceof Identifier;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			boolean style = ctx.type() == DataComponents.TOOLTIP_STYLE;
			String current = ctx.currentValue() instanceof Identifier id ? id.toString() : style ? "" : "minecraft:diamond";
			valid = true;
			typed = current;

			boolean sound = ctx.type() == DataComponents.NOTE_BLOCK_SOUND;
			int studioW = sound ? 104 : 0;
			RegistrySearchList.SearchEditBox box = new RegistrySearchList.SearchEditBox(ctx.font(), x, y + 14, width - (sound ? studioW + 4 : 0), 18, Component.literal("Identifier"));
			box.setMaxLength(256);
			box.setHint(Component.literal(style ? "Search or type namespace:name…" : "Search or type namespace:path (Tab = autocomplete)…"));
			box.setValue(current);

			List<RegistrySearchList.Entry> entries = new ArrayList<>();
			if (ctx.type() == DataComponents.ITEM_MODEL) {
				for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
					var item = BuiltInRegistries.ITEM.getValue(id);
					net.minecraft.world.item.ItemStack icon = new net.minecraft.world.item.ItemStack(item);
					entries.add(RegistrySearchList.Entry.ofItem(id.toString(), icon.getHoverName().getString(), icon));
				}
			} else if (style) {
				styles = de.cubenation.itemstudio.ui.TooltipStyles.load();
				entries.addAll(de.cubenation.itemstudio.ui.TooltipStyles.entries(styles));
				if (entries.isEmpty()) {
					new de.cubenation.itemstudio.ui.FormBuilder(ctx.font(), ctx.addWidget(), x, y + 52, width).note(de.cubenation.itemstudio.ui.TooltipStyles.NONE_FOUND);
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
				}).withSelectedId(current);
				box.linkList(list);
			}

			final RegistrySearchList finalList = list;
			box.setResponder(text -> {
				String trimmed = text.trim();
				if (finalList != null) {
					finalList.setFilter(trimmed);
				}
				typed = trimmed;
				if (style && trimmed.isEmpty()) {
					valid = true;
					ctx.onValueChanged().accept(null);
					return;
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
			if (sound) {
				ctx.addWidget().accept(new StyledButton(x + width - studioW, y + 14, studioW, 18, Component.literal("♪ Sound Studio…"), () ->
					de.cubenation.itemstudio.ui.sound.SoundStudioScreen.open("Note block sound", de.cubenation.itemstudio.ui.Choices.sounds(), box.getValue().trim(), true, e -> {
						Identifier parsed = Identifier.tryParse(e.id());
						if (parsed != null) ctx.commitAndRebuild(parsed);
					}), 0xFF38BDF8).withTooltipText("Browse sounds with waveform, length and preview"));
			}
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			boolean style = ctx.type() == DataComponents.TOOLTIP_STYLE;
			graphics.text(ctx.font(), style ? "Style from a resource pack:" : "Resource Identifier (namespace:path):", x, y, 0xFF94A3B8);
			if (style && valid) {
				var found = typed.isEmpty() ? null : styles.get(typed.indexOf(':') < 0 ? "minecraft:" + typed : typed);
				String state = typed.isEmpty() ? "Normal tooltip" : found == null ? "⚠ Not in your packs: missing texture"
					: found.complete() ? "✓ Found in your packs" : "⚠ Background or frame is missing";
				graphics.text(ctx.font(), trimToWidth(ctx, state, width), x, y + 36, typed.isEmpty() ? 0xFF94A3B8 : found != null && found.complete() ? 0xFF4ADE80 : 0xFFFBBF24);
			} else if (valid) {
				graphics.text(ctx.font(), "✓ Valid Identifier  (Tab = autocomplete, ↑/↓ + Enter)", x, y + 36, 0xFF4ADE80);
			} else {
				graphics.text(ctx.font(), "✗ Invalid Identifier (use lowercase a-z, 0-9, _, -, /, .)", x, y + 36, 0xFFF87171);
			}
		}
	}

	// --- Enchantable ---
	private static final class EnchantableModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.ENCHANTABLE || currentValue instanceof Enchantable;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			int current = ctx.currentValue() instanceof Enchantable e ? e.value() : 15;
			de.cubenation.itemstudio.ui.FormBuilder form = new de.cubenation.itemstudio.ui.FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.number("Enchantability", "Higher values give better enchanting table results. Gold: 22 / 25, iron: 9 / 14, diamond: 10, netherite: 15, books: 1.",
				current, 1, Integer.MAX_VALUE, 1, true, v -> ctx.onValueChanged().accept(new Enchantable((int) v)));
			form.note("Which enchantments are offered depends on the item's tags; this value only affects their quality.");
		}
	}

	// --- DyeColor (sheep_color, shulker_color, cat_collar, wolf_collar, cushion_color) ---
	private static final class DyeColorModule implements ComponentEditorModule {
		private static final de.cubenation.itemstudio.ui.EntityPreview view = new de.cubenation.itemstudio.ui.EntityPreview();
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

			// the mob with the chosen color, for components that color one
			List<RegistrySearchList.Entry> options = java.util.Arrays.stream(colors).map(c -> RegistrySearchList.Entry.of(c.getSerializedName(), c.getSerializedName())).toList();
			var mobs = de.cubenation.itemstudio.ui.MobPickerScreen.forComponent(options, ctx.type(), ctx.stack().get(), ctx.registries());
			if (mobs != null) {
				int previewW = width * 2 / 5;
				ctx.addWidget().accept(new de.cubenation.itemstudio.ui.ModelWidget(x + width - previewW, y, previewW, Math.max(70, height),
					(graphics, v, x0, y0, x1, y1) -> mobs.model(current.getSerializedName()).draw(graphics, v, x0, y0, x1, y1), view));
				width -= previewW + 6;
			}

			int gap = 4;
			int cols = Math.max(2, Math.min(4, (width + gap) / (48 + gap)));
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
					mc.gui.setScreen(new de.cubenation.itemstudio.ui.PotionStudioScreen(
						mc.gui.screen(),
						currentVal,
						updated -> {
							currentVal = updated;
							ctx.onValueChanged().accept(updated);
						}
					));
				}, 0xFF38BDF8).withTooltipText("Edit the base potion, colour, custom name and custom effects")
			);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			int py = y + 26;
			String base = currentVal.potion().map(h -> h.unwrapKey().map(k -> k.identifier().getPath()).orElse("custom")).orElse("none");
			graphics.text(ctx.font(), "Base potion: " + base, x, py, 0xFF94A3B8);
			py += 12;
			String colorStr = currentVal.customColor().map(c -> String.format("#%06X", c & 0xFFFFFF)).orElse("default (from effects)");
			graphics.text(ctx.font(), "Colour: " + colorStr, x, py, 0xFF94A3B8);
			graphics.fill(x + width - 16, py, x + width - 4, py + 9, 0xFF000000 | currentVal.getColor());
			py += 12;
			if (currentVal.customName().isPresent()) {
				graphics.text(ctx.font(), ctx.font().plainSubstrByWidth("Name key: …potion.effect." + currentVal.customName().get(), width), x, py, 0xFF94A3B8);
				py += 12;
			}
			py += 2;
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
		private SnbtProblem problem;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return true;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			problem = null;

			String initial = ctx.currentValue() != null
				? ComponentCodecHelper.prettyFormatSnbt(ComponentCodecHelper.encodeToSnbt(ctx.type(), ctx.currentValue(), ctx.registries()))
				: "{}";

			int boxHeight = Math.max(30, height - 24);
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
					problem = null;
					ctx.onValueChanged().accept(result.result().get());
				} else {
					problem = SnbtProblem.of(text, result.error().map(e -> e.message()).orElse("Invalid SNBT"));
				}
				box.setProblem(problem);
			});
			ctx.addWidget().accept(box);

			int btnY = y + boxHeight + 4;
			ctx.addWidget().accept(
				new StyledButton(x, btnY, 56, 17, Component.translatable("ici.button.format"), () -> {
					String formatted = ComponentCodecHelper.prettyFormatSnbt(box.getValue());
					box.setValue(formatted);
				}, 0xFF38BDF8).withTooltipText("Pretty-format SNBT with indentation")
			);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			int statusY = y + Math.max(30, height - 24) + 8;
			if (problem == null) {
				graphics.text(ctx.font(), Component.translatable("ici.module.snbt.valid"), x + 64, statusY, 0xFF4ADE80);
			} else {
				problem.draw(graphics, ctx.font(), x + 64, statusY - 4, Math.max(20, width - 64), 2, mouseX, mouseY);
			}
		}
	}
}
