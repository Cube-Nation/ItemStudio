package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/** Popup for an item's durability (right-click on the item in the inspector header): wear, maximum, unbreakable. */
public class DurabilityScreen extends PopupScreen {
	private final ItemStack stack;
	private final Consumer<ItemStack> onApply;
	private final DurabilityForm durability = new DurabilityForm();
	private boolean wears;
	private StyledButton apply;

	public DurabilityScreen(Screen parent, ItemStack stack, Consumer<ItemStack> onApply) {
		super(parent, Component.literal("Durability"));
		this.titleOffset = 11;
		this.stack = stack.copy();
		this.onApply = onApply;
		this.wears = stack.has(DataComponents.MAX_DAMAGE);
		durability.load(stack, 250);
	}

	@Override
	protected void init() {
		this.clearWidgets();
		layoutPanel(Math.min(270, this.width - 20), 30 + 22 * 2 + DurabilityForm.HEIGHT + 8);
		this.addRenderableWidget(new StyledButton(px + pw - 58, py + 6, 50, 18, Component.literal("Cancel"), this::onClose));
		apply = this.addRenderableWidget(new StyledButton(px + pw - 112, py + 6, 50, 18, Component.literal("Apply"), this::apply, COL_OK));

		FormBuilder form = new FormBuilder(this.font, this::addRenderableWidget, px + 8, py + 32, pw - 16);
		form.toggle("Wears out", "Has durability. Such items don't stack.", wears, v -> {
			wears = v;
			this.init();
		});
		if (!wears) {
			form.note("Doesn't wear out. Turn this on to give it a durability.");
			return;
		}
		form.toggle("Unbreakable", "Never loses durability and shows no bar.", durability.unbreakable(), durability::setUnbreakable);
		durability.build(form, () -> { });
	}

	private void apply() {
		if (wears) {
			durability.apply(stack);
			if (durability.unbreakable()) stack.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
			else stack.remove(DataComponents.UNBREAKABLE);
		} else if (stack.has(DataComponents.MAX_DAMAGE)) {
			stack.remove(DataComponents.MAX_DAMAGE);
			stack.remove(DataComponents.DAMAGE);
			stack.remove(DataComponents.UNBREAKABLE);
		}
		onApply.accept(stack);
		onClose();
	}

	@Override
	protected void renderPanel(GuiGraphicsExtractor graphics) {
		apply.active = !wears || !durability.invalid();
	}
}
