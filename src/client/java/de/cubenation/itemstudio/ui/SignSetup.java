package de.cubenation.itemstudio.ui;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.entity.SignText;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Signs: the text of both sides and whether players can change it. */
final class SignSetup extends ItemSetup {
	private final Side front = new Side("Front", "The side facing you when you place it.", DataComponents.SIGN_TEXT_FRONT);
	private final Side back = new Side("Back", "The side facing away when you place it.", DataComponents.SIGN_TEXT_BACK);
	private final List<Side> sides = List.of(front, back);
	private boolean waxed;
	private ItemStack base = ItemStack.EMPTY;

	SignSetup() {
		super("Sign", SpecialSetups.GROUP, "Text on both sides, waxed", "minecraft:oak_sign");
	}

	@Override
	public boolean isKindOf(ItemStack s) {
		return PlacedBlocks.block(s) instanceof SignBlock;
	}

	@Override
	public boolean appliesTo(ItemStack s) {
		return isKindOf(s);
	}

	@Override
	public boolean isPresent(ItemStack s) {
		return isKindOf(s) && linkedComponents().stream().anyMatch(type -> SetupKit.changed(s, type));
	}

	@Override
	public List<DataComponentType<?>> linkedComponents() {
		return List.of(DataComponents.SIGN_TEXT_FRONT, DataComponents.SIGN_TEXT_BACK, DataComponents.WAXED);
	}

	@Override
	public void load(ItemStack s, HolderLookup.Provider r) {
		base = s.copy();
		waxed = s.has(DataComponents.WAXED);
		for (Side side : sides) side.text = side.loaded = s.getOrDefault(side.type, SignText.EMPTY);
	}

	@Override
	public List<? extends Section> sections() {
		return sides;
	}

	@Override
	public boolean sideBySide() {
		return true;
	}

	@Override
	public void build(FormBuilder form, SetupContext ctx) {
		form.toggle("Waxed", "Like with honeycomb: players can't change the placed sign any more. Click events in the text still work.", waxed, v -> waxed = v);
	}

	@Override
	public void apply(ItemStack s, HolderLookup.Provider r) {
		if (!waxed) s.remove(DataComponents.WAXED);
		else if (!s.has(DataComponents.WAXED)) s.set(DataComponents.WAXED, Unit.INSTANCE);
		for (Side side : sides) {
			if (side.text.equals(side.loaded)) continue;
			if (isEmpty(side.text)) SetupKit.resetToDefault(s, side.type);
			else s.set(side.type, side.text);
		}
	}

	private static boolean isEmpty(SignText t) {
		return t.getColor() == DyeColor.BLACK && !t.hasGlowingText() && t.getMessages(false).stream().allMatch(line -> line.getString().isEmpty());
	}

	/** Beside the heading. A side with something on it is only overwritten by a second press. */
	private void addCopyButton(Side from, FormBuilder form, SetupContext ctx) {
		Side to = from == front ? back : front;
		String other = to.name.toLowerCase(Locale.ROOT);
		int w = Math.max(ctx.font().width("← Copy to front"), ctx.font().width("Overwrite?")) + 10;
		Unsaved ask = new Unsaved(() -> null);
		var button = new Unsaved.CancelButton(form.x() + form.width() - w, form.y() - 17, w, 14, Component.literal(from == front ? "Copy to back →" : "← Copy to front"),
			"Gives the " + other + " the same text, color and glow", () -> {
				if (!ask.mayClose(!isEmpty(to.text) && !to.text.equals(from.text), "The " + other + " already has its own text or color.")) return;
				to.text = from.text;
				ctx.rebuild().run();
			}, ask, "Overwrite?", "Click again to overwrite it.");
		button.withAccent(0xFF38BDF8);
		ctx.add().accept(button);
	}

	private final class Side extends Section {
		private final DataComponentType<SignText> type;
		private SignText loaded = SignText.EMPTY, text = SignText.EMPTY;

		Side(String name, String help, DataComponentType<SignText> type) {
			super(name, help);
			this.type = type;
		}

		@Override
		public Boolean isOn() {
			return null;
		}

		@Override
		public void setOn(boolean on, HolderLookup.Provider registries) {
		}

		@Override
		public String summary() {
			String all = text.getMessages(false).stream().map(Component::getString).filter(line -> !line.isBlank()).collect(Collectors.joining(" "));
			return all.isEmpty() ? "no text" : all;
		}

		@Override
		public void build(FormBuilder form, SetupContext ctx) {
			addCopyButton(this, form, ctx);
			SignTextEditor.build(form, ctx.font(), ctx.add(), ctx.screen().height - 150, base, text, t -> text = t, t -> {
				text = t;
				ctx.rebuild().run();
			});
		}
	}
}
