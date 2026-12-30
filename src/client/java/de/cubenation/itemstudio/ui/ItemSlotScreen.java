package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;
import java.util.function.Predicate;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * One item slot (a remainder, the item in a frame, a hover item, …) with the usual {@link SlotBoard} controls:
 * put an item from your inventory or the search into it, change its count, edit its components.
 */
public class ItemSlotScreen extends SlotScreen {
	private static final int BIG = 26;

	private final String what;
	private final String help;
	private final int max;
	private final boolean allowEmpty;
	private final Predicate<ItemStack> accepts;
	private final Consumer<ItemStack> onSave;
	private ItemStack stack;

	/**
	 * @param what       what the item is (title and nested inspector), e.g. "Remainder item"
	 * @param help       one sentence shown in the details, or null
	 * @param max        most items the slot holds (1 for a frame)
	 * @param allowEmpty false: Save is refused while the slot is empty (components that need an item)
	 */
	public ItemSlotScreen(Screen parent, String what, String help, ItemStack initial, int max, boolean allowEmpty,
						  Predicate<ItemStack> accepts, Consumer<ItemStack> onSave) {
		super(parent, Component.literal(what));
		this.what = what;
		this.help = help;
		this.max = max;
		this.allowEmpty = allowEmpty;
		this.accepts = accepts == null ? s -> true : accepts;
		this.onSave = onSave;
		this.stack = initial == null ? ItemStack.EMPTY : initial.copy();
		board.select(0);
	}

	/** Opens the screen over the current one. */
	public static void open(String what, String help, ItemStack initial, int max, boolean allowEmpty, Consumer<ItemStack> onSave) {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(new ItemSlotScreen(mc.gui.screen(), what, help, initial, max, allowEmpty, null, onSave));
	}

	@Override
	protected String saveLabel() {
		return "Done";
	}

	@Override
	protected String subtitle() {
		return stack.isEmpty() ? "Empty" : stack.getHoverName().getString() + (stack.getCount() > 1 ? " ×" + stack.getCount() : "");
	}

	@Override
	protected int wantedEditHeight() {
		return BIG + 28;
	}

	@Override
	protected void buildSlots() {
		int x = editX + (editW - BIG) / 2;
		int y = editY + Math.max(0, (editH - BIG) / 2);
		board.edit(0, x, y, BIG, () -> stack, s -> stack = s).max(max).accepts(accepts)
			.emptyTip("Empty: click an item from your inventory or the search into it");
	}

	@Override
	protected void buildDetails(FormBuilder form) {
		if (help != null) form.note(help);
		StackDetails.build(form, this, stack, what.toLowerCase(java.util.Locale.ROOT), max, s -> stack = s, this::rebuild);
		if (stack.isEmpty() && !allowEmpty) form.note("⚠ Needs an item: Done keeps the old one while the slot is empty.");
	}

	@Override
	protected Object result() {
		return stack.copy();
	}

	@Override
	protected void save() {
		if (stack.isEmpty() && !allowEmpty) return;
		onSave.accept(stack.copy());
	}

	@Override
	protected void renderEdit(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (editH >= BIG + 14) {
			graphics.centeredText(this.font, FormBuilder.cut(this.font, what, editW), editX + editW / 2,
				editY + Math.max(0, (editH - BIG) / 2) - 11, COL_MUTED);
		}
	}
}
