package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

/** Popup for an item's durability (right-click on the item in the inspector header): wear, maximum, unbreakable. */
public class DurabilityScreen extends Screen {
	private static final int COL_GREEN = 0xFF4ADE80;

	private final Screen parent;
	private final ItemStack stack;
	private final Consumer<ItemStack> onApply;
	private final DurabilityForm durability = new DurabilityForm();
	private boolean wears;
	private StyledButton apply;
	private int px, py, pw, ph;

	public DurabilityScreen(Screen parent, ItemStack stack, Consumer<ItemStack> onApply) {
		super(Component.literal("Durability"));
		this.parent = parent;
		this.stack = stack.copy();
		this.onApply = onApply;
		this.wears = stack.has(DataComponents.MAX_DAMAGE);
		durability.load(stack, 250);
	}

	@Override
	protected void init() {
		this.clearWidgets();
		pw = Math.min(270, this.width - 20);
		ph = 30 + 22 * 2 + DurabilityForm.HEIGHT + 8;
		px = (this.width - pw) / 2;
		py = (this.height - ph) / 2;
		this.addRenderableWidget(new StyledButton(px + pw - 58, py + 6, 50, 18, Component.literal("Cancel"), this::onClose));
		apply = this.addRenderableWidget(new StyledButton(px + pw - 112, py + 6, 50, 18, Component.literal("Apply"), this::apply, COL_GREEN));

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
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (parent != null) {
			try {
				parent.extractRenderState(graphics, -1, -1, partialTick);
			} catch (RuntimeException ignored) {
				// the parent behind the popup is only decoration
			}
		}
		apply.active = !wears || !durability.invalid();
		graphics.fill(0, 0, this.width, this.height, 0x99000000);
		graphics.fill(px, py, px + pw, py + ph, 0xF00F172A);
		graphics.outline(px, py, pw, ph, 0xFF3B82F6);
		graphics.text(this.font, this.title, px + 8, py + 11, 0xFFF1F5F9);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
