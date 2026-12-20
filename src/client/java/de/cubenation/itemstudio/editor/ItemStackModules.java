package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.ItemComponentInspectorScreen;
import de.cubenation.itemstudio.ui.ItemListStudioScreen;
import de.cubenation.itemstudio.ui.StyledButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.SulfurCubeContent;
import net.minecraft.world.item.component.UseRemainder;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Editors for components that store item stacks: {@code use_remainder} and {@code sulfur_cube_content} (one stack,
 * edited inline) and {@code container}, {@code bundle_contents}, {@code charged_projectiles} (several stacks, edited
 * in {@link ItemListStudioScreen}). Every stack's own components can be edited in a nested item inspector.
 */
public final class ItemStackModules {
	private ItemStackModules() {
	}

	public static List<ComponentEditorModule> all() {
		return List.of(
			new SingleStackModule(DataComponents.USE_REMAINDER, "Remainder item",
				"The item left in the slot after this item is used up (e.g. a bowl after soup, a bucket after milk).",
				v -> ((UseRemainder) v).convertInto().create(), t -> new UseRemainder(t), new ItemStack(Items.BOWL)),
			new SingleStackModule(DataComponents.SULFUR_CUBE_CONTENT, "Absorbed block",
				"The block item a sulfur cube has absorbed; it is released again when the cube is placed or broken.",
				v -> ((SulfurCubeContent) v).absorbedBlockItemStack().create(), t -> new SulfurCubeContent(t), new ItemStack(Items.STONE)),
			new MultiStackModule(DataComponents.CONTAINER, ItemListStudioScreen.Mode.CONTAINER),
			new MultiStackModule(DataComponents.BUNDLE_CONTENTS, ItemListStudioScreen.Mode.BUNDLE),
			new MultiStackModule(DataComponents.CHARGED_PROJECTILES, ItemListStudioScreen.Mode.PROJECTILES)
		);
	}

	static ItemStack withItem(ItemStack old, Item item) {
		Holder<Item> holder = BuiltInRegistries.ITEM.wrapAsHolder(item);
		return new ItemStack(holder, Math.max(1, old.getCount()), old.getComponentsPatch());
	}

	// ------------------------------------------------------------------ single stack, inline

	private static final class SingleStackModule implements ComponentEditorModule {
		private final DataComponentType<?> type;
		private final String label;
		private final String help;
		private final Function<Object, ItemStack> read;
		private final Function<ItemStackTemplate, Object> write;
		private final ItemStack fallback;
		private ItemStack shown = ItemStack.EMPTY;

		SingleStackModule(DataComponentType<?> type, String label, String help, Function<Object, ItemStack> read,
						  Function<ItemStackTemplate, Object> write, ItemStack fallback) {
			this.type = type;
			this.label = label;
			this.help = help;
			this.read = read;
			this.write = write;
			this.fallback = fallback;
		}

		@Override
		public boolean supports(DataComponentType<?> t, Object currentValue) {
			return t == type;
		}

		private ItemStack current(EditorContext ctx) {
			if (ctx.currentValue() != null) {
				try {
					ItemStack s = read.apply(ctx.currentValue());
					if (!s.isEmpty()) return s;
				} catch (RuntimeException ignored) {
				}
			}
			return fallback.copy();
		}

		private void commit(EditorContext ctx, ItemStack stack, boolean rebuild) {
			if (stack.isEmpty()) return;
			Object v = write.apply(ItemStackTemplate.fromNonEmptyStack(stack));
			if (rebuild) ctx.commitAndRebuild(v);
			else ctx.onValueChanged().accept(v);
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			ItemStack cur = current(ctx);
			shown = cur;
			ItemStack[] working = {cur.copy()};
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x + 24, y, width - 24);
			form.note(help);
			form.dropdown(label, "Choose the item (search by name or id).", Choices.items(),
				BuiltInRegistries.ITEM.getKey(cur.getItem()).toString(), cur.getHoverName().getString(), false, e -> {
					Identifier rl = Identifier.tryParse(e.id());
					if (rl == null) return;
					BuiltInRegistries.ITEM.getOptional(rl).filter(i -> i != Items.AIR)
						.ifPresent(item -> commit(ctx, withItem(working[0], item), true));
				});
			StyledButton inv = form.button("⬇ From inventory…", "Use a copy of a stack from your inventory (count and components included)",
				0xFF4ADE80, () -> de.cubenation.itemstudio.ui.InventoryPicker.open(picked -> commit(ctx, picked, true)));
			inv.active = de.cubenation.itemstudio.ui.InventoryPicker.available();
			form.number("Count", "Stack size (1 – 99).", cur.getCount(), 1, 99, 1, true, v -> {
				working[0].setCount((int) v);
				commit(ctx, working[0], false);
			});
			int changed = cur.getComponentsPatch().size();
			form.button("Edit components… (" + changed + " changed)", "Open this stack in a nested inspector (name, enchantments, …). "
				+ "Use \"Save to parent\" there to come back.", 0xFF38BDF8, () -> Minecraft.getInstance().gui.setScreen(
				new ItemComponentInspectorScreen(Minecraft.getInstance().gui.screen(), working[0], label.toLowerCase(),
					edited -> commit(ctx, edited, true))));
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			if (!shown.isEmpty()) {
				graphics.fill(x, y, x + 20, y + 20, 0xFF1E293B);
				graphics.item(shown, x + 2, y + 2);
				graphics.itemDecorations(ctx.font(), shown, x + 2, y + 2);
				if (mouseX >= x && mouseX < x + 20 && mouseY >= y && mouseY < y + 20) {
					graphics.setTooltipForNextFrame(ctx.font(), shown, mouseX, mouseY);
				}
			}
		}
	}

	// ------------------------------------------------------------------ several stacks, studio

	private static final class MultiStackModule implements ComponentEditorModule {
		private final DataComponentType<?> type;
		private final ItemListStudioScreen.Mode mode;
		private List<ItemStack> shown = List.of();

		MultiStackModule(DataComponentType<?> type, ItemListStudioScreen.Mode mode) {
			this.type = type;
			this.mode = mode;
		}

		@Override
		public boolean supports(DataComponentType<?> t, Object currentValue) {
			return t == type;
		}

		private List<ItemStack> read(Object v) {
			List<ItemStack> out = new ArrayList<>();
			if (v instanceof ItemContainerContents c) {
				c.itemCopies().forEach(out::add);
			} else if (v instanceof BundleContents b) {
				for (ItemStackTemplate t : b.items()) out.add(t.create());
			} else if (v instanceof ChargedProjectiles p) {
				for (ItemStackTemplate t : p.items()) out.add(t.create());
			}
			return out;
		}

		private Object write(List<ItemStack> stacks) {
			if (mode == ItemListStudioScreen.Mode.CONTAINER) {
				return ItemContainerContents.fromItems(stacks);
			}
			List<ItemStackTemplate> templates = new ArrayList<>();
			for (ItemStack s : stacks) {
				if (!s.isEmpty()) templates.add(ItemStackTemplate.fromNonEmptyStack(s));
			}
			return mode == ItemListStudioScreen.Mode.BUNDLE ? new BundleContents(templates) : new ChargedProjectiles(templates);
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			shown = read(ctx.currentValue());
			ctx.addWidget().accept(new StyledButton(x, y, width, 20, Component.literal("✦ Open " + mode.name().charAt(0)
				+ mode.name().substring(1).toLowerCase() + " editor"), () -> Minecraft.getInstance().gui.setScreen(
				new ItemListStudioScreen(Minecraft.getInstance().gui.screen(), mode, read(ctx.currentValue()),
					mode == ItemListStudioScreen.Mode.CONTAINER ? de.cubenation.itemstudio.ui.PlacedBlocks.slotCount(ctx.stack().get()) : 0,
					stacks -> ctx.commitAndRebuild(write(stacks)))), 0xFF38BDF8)
				.withTooltipText("Add, remove and reorder items, change counts and edit each item's components"));
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			int py = y + 28;
			long filled = shown.stream().filter(s -> !s.isEmpty()).count();
			graphics.text(ctx.font(), "Read-only overview — " + filled + " stack(s), edit in the studio:", x, py, 0xFF64748B);
			py += 14;
			int cols = Math.max(1, Math.min(9, width / 20));
			int maxRows = Math.max(1, (y + height - py) / 20);
			int i = 0;
			ItemStack hovered = null;
			for (ItemStack s : shown) {
				int r = i / cols;
				if (r >= maxRows) break;
				int cx = x + (i % cols) * 20;
				int cy = py + r * 20;
				graphics.fill(cx, cy, cx + 18, cy + 18, 0xFF1E293B);
				if (!s.isEmpty()) {
					graphics.item(s, cx + 1, cy + 1);
					graphics.itemDecorations(ctx.font(), s, cx + 1, cy + 1);
					if (mouseX >= cx && mouseX < cx + 18 && mouseY >= cy && mouseY < cy + 18) hovered = s;
				}
				i++;
			}
			if (hovered != null) {
				graphics.setTooltipForNextFrame(ctx.font(), hovered, mouseX, mouseY);
			}
		}
	}
}
