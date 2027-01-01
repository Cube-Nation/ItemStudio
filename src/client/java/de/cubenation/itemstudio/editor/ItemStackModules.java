package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.ItemComponentInspectorScreen;
import de.cubenation.itemstudio.ui.ItemListStudioScreen;
import de.cubenation.itemstudio.ui.PlacedBlocks;
import de.cubenation.itemstudio.ui.SlotBoard;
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
				v -> ((UseRemainder) v).convertInto().create(), t -> new UseRemainder(t)),
			new SingleStackModule(DataComponents.SULFUR_CUBE_CONTENT, "Absorbed block",
				"The block a sulfur cube has absorbed. A cube placed from the bucket has it inside.",
				v -> ((SulfurCubeContent) v).absorbedBlockItemStack().create(), t -> new SulfurCubeContent(t)),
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

		SingleStackModule(DataComponentType<?> type, String label, String help, Function<Object, ItemStack> read,
						  Function<ItemStackTemplate, Object> write) {
			this.type = type;
			this.label = label;
			this.help = help;
			this.read = read;
			this.write = write;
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
			return ItemStack.EMPTY;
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
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.note(help);
			form.item(label, help, cur, 99, false, picked -> commit(ctx, picked, true));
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
			int slots = mode == ItemListStudioScreen.Mode.CONTAINER ? PlacedBlocks.slotCount(ctx.stack().get()) : 0;
			// the component ends at the last filled slot: show the empty ones behind it too
			while (shown.size() < slots) shown.add(ItemStack.EMPTY);
			ctx.addWidget().accept(new StyledButton(x, y, width, 20, Component.literal("✦ Open " + mode.name().charAt(0)
				+ mode.name().substring(1).toLowerCase() + " editor"), () -> Minecraft.getInstance().gui.setScreen(
				new ItemListStudioScreen(Minecraft.getInstance().gui.screen(), mode, read(ctx.currentValue()),
					slots, stacks -> ctx.commitAndRebuild(write(stacks)))), 0xFF38BDF8)
				.withTooltipText("Add, remove and reorder items, change counts and edit each item's components"));
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			int py = y + 28;
			long filled = shown.stream().filter(s -> !s.isEmpty()).count();
			String title = "Read-only overview — " + filled + " stack(s), edit in the studio:";
			graphics.text(ctx.font(), ctx.font().width(title) <= width ? title : filled + " stack(s), edit in the editor:", x, py, 0xFF64748B);
			py += 14;
			int cols = Math.max(1, Math.min(9, width / 18));
			int maxRows = Math.max(1, (y + height - py) / 18);
			int i = 0;
			ItemStack hovered = null;
			for (ItemStack s : shown) {
				int r = i / cols;
				if (r >= maxRows) break;
				int cx = x + (i % cols) * 18;
				int cy = py + r * 18;
				boolean over = mouseX >= cx && mouseX < cx + 18 && mouseY >= cy && mouseY < cy + 18;
				SlotBoard.drawSlot(graphics, cx, cy, 18, over && !s.isEmpty());
				if (!s.isEmpty()) {
					graphics.item(s, cx + 1, cy + 1);
					graphics.itemDecorations(ctx.font(), s, cx + 1, cy + 1);
					if (over) hovered = s;
				}
				i++;
			}
			if (hovered != null) {
				graphics.setTooltipForNextFrame(ctx.font(), hovered, mouseX, mouseY);
			}
		}
	}
}
