package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

/**
 * The detail rows for the selected stack of a slot screen: name, count, "Edit components…" (a nested inspector, so
 * items inside items can be edited all the way down) and Clear.
 */
public final class StackDetails {
	private StackDetails() {
	}

	/** Icon and name of the stack. No button: it would look like the way to choose another item. */
	private static final class StackLabel extends TextLabel {
		private final ItemStack stack;

		private StackLabel(int x, int y, int width, ItemStack stack) {
			super(x + 20, y, width - 20, 18, stack.getHoverName(), StudioColors.COL_TEXT);
			this.stack = stack;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			super.extractWidgetRenderState(graphics, mouseX, mouseY, partialTick);
			graphics.item(stack, getX() - 20, getY() + 1);
			boolean over = mouseX >= getX() - 20 && mouseX < getX() + getWidth() && mouseY >= getY() && mouseY < getY() + getHeight();
			if (over) graphics.setTooltipForNextFrame(Minecraft.getInstance().font, stack, mouseX, mouseY);
		}
	}

	/**
	 * @param owner  the screen the nested inspector returns to
	 * @param what   what the stack is, for the nested inspector's title (e.g. "slot 3 of container")
	 * @param max    most items the slot holds
	 * @param set    stores the changed stack (EMPTY = cleared) without rebuilding (the count field calls it while typing)
	 * @param rebuild rebuilds the screen after Clear
	 */
	public static void build(FormBuilder form, Screen owner, ItemStack stack, String what, int max, Consumer<ItemStack> set,
							 Runnable rebuild) {
		if (stack.isEmpty()) {
			form.note("Empty. Take an item from your inventory or the search on the left and click it into the slot.");
			return;
		}
		form.adder().accept(new StackLabel(form.x(), form.y(), form.width(), stack));
		form.gap(20);
		form.note("For another item, take one on the left and click it into the slot.");
		if (max > 1) {
			int cap = Math.min(max, 99);
			form.number("Count", "Stack size (1 – " + cap + "). Above the item's max stack size its max_stack_size is raised too.",
				stack.getCount(), 1, cap, 1, true, v -> {
					ItemStack c = stack.copyWithCount((int) v);
					if (c.getCount() > stack.getMaxStackSize()) c.set(DataComponents.MAX_STACK_SIZE, c.getCount());
					set.accept(c);
				});
		}
		int changed = stack.getComponentsPatch().size();
		int w = form.width();
		int clearW = Math.min(60, w / 3);
		form.adder().accept(new StyledButton(form.x(), form.y(), w - clearW - 4, 18,
			Component.literal("✎ Components" + (changed > 0 ? " (" + changed + ")" : "") + "…"), () -> edit(owner, stack, what, set), 0xFF38BDF8)
			.withTooltipText("Open this stack in a nested inspector: name, enchantments, contents, … (items inside items work the same way)"));
		form.adder().accept(new StyledButton(form.x() + w - clearW, form.y(), clearW, 18, Component.literal("× Clear"),
			() -> {
				set.accept(ItemStack.EMPTY);
				rebuild.run();
			}, 0xFFF87171).withTooltipText("Empty this slot"));
		form.gap(22);
	}

	/** Opens the stack in a nested inspector; "Save to parent" there stores it through {@code set}. */
	public static void edit(Screen owner, ItemStack stack, String what, Consumer<ItemStack> set) {
		Minecraft.getInstance().gui.setScreen(new ItemComponentInspectorScreen(owner, stack.copy(), what, set::accept));
	}
}
