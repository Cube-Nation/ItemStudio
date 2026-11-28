package com.cneditclient.editor;

import com.cneditclient.ComponentCodecHelper;
import com.cneditclient.MiniMessageParser;
import com.cneditclient.ui.SpritePickerScreen;
import com.cneditclient.ui.StyledButton;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;

/**
 * Built-in modular editors for common Data Components plus MiniMessage Rich-Text & SNBT fallback.
 */
public final class EditorModules {
	private static final List<ComponentEditorModule> SPECIALIZED = List.of(
		new UnitModule(),
		new BooleanModule(),
		new IntegerModule(),
		new RarityModule(),
		new TextComponentModule(),
		new LoreModule()
	);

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

	// --- Unit (e.g. unbreakable) ---
	private static final class UnitModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return currentValue instanceof Unit || type == DataComponents.UNBREAKABLE;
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
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return currentValue instanceof Boolean || type == DataComponents.ENCHANTMENT_GLINT_OVERRIDE;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			boolean val = ctx.currentValue() instanceof Boolean b && b;
			ctx.addWidget().accept(
				CycleButton.onOffBuilder(val)
					.create(x, y, Math.min(200, width), 20, Component.translatable("ici.module.bool.label"), (btn, newVal) -> ctx.onValueChanged().accept(newVal))
			);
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
				ctx.addWidget().accept(
					Button.builder(Component.literal(label), b -> {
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
					}).bounds(bx, btnY, 38, 20).build()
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
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return currentValue instanceof Rarity || type == DataComponents.RARITY;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			Rarity current = ctx.currentValue() instanceof Rarity r ? r : Rarity.COMMON;
			int bx = x;
			int by = y;
			int bw = Math.min(110, (width - 12) / 2);
			int i = 0;
			for (Rarity rarity : Rarity.values()) {
				boolean selected = rarity == current;
				Component label = Component.literal((selected ? "â— " : "") + rarity.getSerializedName().toUpperCase())
					.withStyle(rarity.color());
				ctx.addWidget().accept(
					Button.builder(label, b -> ctx.onValueChanged().accept(rarity))
						.bounds(bx, by, bw, 20)
						.build()
				);
				i++;
				if (i % 2 == 0) {
					bx = x;
					by += 24;
				} else {
					bx += bw + 6;
				}
			}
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
			box.setValue(current.getString());
			box.setResponder(text -> {
				Component updated = MiniMessageParser.parse(text);
				preview = updated;
				ctx.onValueChanged().accept(updated);
			});
			ctx.addWidget().accept(box);

			// Quick-insert MiniMessage toolbar (2 compact styled rows)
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

			// Copy /tellraw button
			int tellrawY = y + 122;
			if (tellrawY + 18 <= y + height) {
				ctx.addWidget().accept(
					new StyledButton(x, tellrawY, 108, 18, Component.translatable("ici.button.copy_tellraw"), () -> {
						String json = ComponentCodecHelper.encodeToCompactJson(DataComponents.CUSTOM_NAME, preview, ctx.registries());
						Minecraft.getInstance().keyboardHandler.setClipboard("/tellraw @a " + json);
						ctx.setStatusMessage().accept(Component.translatable("ici.toast.copied_tellraw").getString());
					}, 0xFF4ADE80)
				);
			}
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

	// --- Lore (multi-line MiniMessage text) ---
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

			int boxHeight = Math.max(60, Math.min(120, height - 48));
			MultiLineEditBox box = MultiLineEditBox.builder()
				.setX(x)
				.setY(y + 14)
				.setPlaceholder(Component.literal("<!i><pride:trans>Line 1</pride>"))
				.build(ctx.font(), width, boxHeight, Component.literal("Lore"));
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

	// --- Universal SNBT Fallback Editor ---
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

			int boxHeight = Math.max(80, height - 48);
			MultiLineEditBox box = MultiLineEditBox.builder()
				.setX(x)
				.setY(y + 14)
				.setPlaceholder(Component.literal("SNBT..."))
				.build(ctx.font(), width, boxHeight, Component.literal("SNBT"));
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

			int btnY = y + 18 + boxHeight;
			ctx.addWidget().accept(
				Button.builder(Component.translatable("ici.button.format"), b -> {
					String formatted = ComponentCodecHelper.prettyFormatSnbt(box.getValue());
					box.setValue(formatted);
				}).bounds(x, btnY, 90, 18).build()
			);
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			graphics.text(ctx.font(), Component.translatable("ici.module.snbt.label"), x, y, 0xFF94A3B8);
			int statusY = y + Math.max(80, height - 48) + 22;
			if (valid) {
				graphics.text(ctx.font(), Component.translatable("ici.module.snbt.valid"), x + 98, statusY, 0xFF4ADE80);
			} else if (validationError != null) {
				String trimmed = validationError.length() > 65 ? validationError.substring(0, 62) + "..." : validationError;
				graphics.text(ctx.font(), "âœ— " + trimmed, x + 98, statusY, 0xFFF87171);
			}
		}
	}
}
