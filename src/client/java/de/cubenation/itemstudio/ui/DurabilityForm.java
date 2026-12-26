package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.function.IntConsumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Damage and max damage as one thing: a durability bar to drag and the two numbers next to each other. Both editors
 * ({@code damage}, {@code max_damage}), the header popup and the setups use it. Damage can't go above the maximum here;
 * the game would treat it as "nothing left".
 */
public final class DurabilityForm {
	/** Pixels {@link #build} takes. */
	public static final int HEIGHT = 56;
	private static final int COL_TEXT = 0xFFE0E0E0;

	private int max;
	private int damage;
	private boolean unbreakable;
	/** A maximum below the damage leaves one use instead of none, see {@link #loadMax}. */
	private boolean keepOneUse;
	private EditBox damageBox;
	/** The damage box follows the maximum; what was typed stays in {@link #damage} until the maximum is typed out. */
	private boolean syncing;
	private boolean invalid;

	public void load(ItemStack s, int fallbackMax) {
		max = Math.max(1, s.getOrDefault(DataComponents.MAX_DAMAGE, fallbackMax));
		damage = Math.max(0, s.getOrDefault(DataComponents.DAMAGE, 0));
		unbreakable = s.has(DataComponents.UNBREAKABLE);
	}

	/**
	 * Takes over only the maximum, e.g. of a vanilla item used as a template. The damage stays, and a smaller maximum
	 * doesn't use the item up: one use is left.
	 */
	public void loadMax(ItemStack template, int fallbackMax) {
		max = Math.max(1, template.getOrDefault(DataComponents.MAX_DAMAGE, fallbackMax));
		keepOneUse = true;
	}

	/** Damage as the game counts it: never above the maximum. */
	private int counted() {
		if (damage <= max) return damage;
		return keepOneUse ? max - 1 : max;
	}

	public boolean unbreakable() {
		return unbreakable;
	}

	public void setUnbreakable(boolean unbreakable) {
		this.unbreakable = unbreakable;
	}

	/** Makes the item wear out like this; such items don't stack. */
	public void apply(ItemStack s) {
		if (s.getMaxStackSize() > 1) s.set(DataComponents.MAX_STACK_SIZE, 1);
		s.setCount(1);
		s.set(DataComponents.MAX_DAMAGE, max);
		s.set(DataComponents.DAMAGE, counted());
	}

	/** "1200 of 1561 left". */
	public static String left(ItemStack s) {
		return (s.getMaxDamage() - s.getDamageValue()) + " of " + s.getMaxDamage() + " left";
	}

	/** @param changed called after every valid change */
	public void build(FormBuilder form, Runnable changed) {
		Font font = form.font();
		int x = form.x(), y = form.y();
		form.adder().accept(new Bar(x, y, form.width(), 18, v -> damageBox.setValue(Integer.toString(v))));
		y += 22;

		int labelW = font.width("Damage") + 6, ofW = font.width("of max") + 10;
		int boxW = Mth.clamp((form.width() - labelW - ofW) / 2, 40, 80);
		form.adder().accept(new TextLabel(x, y, labelW, 18, Component.literal("Damage"), COL_LABEL));
		damageBox = numberBox(font, x + labelW, y, boxW, "Damage", keepOneUse ? counted() : damage,
			"Durability already used. The item breaks at the max.");
		form.adder().accept(damageBox);
		form.adder().accept(new TextLabel(x + labelW + boxW + 5, y, ofW - 5, 18, Component.literal("of max"), COL_LABEL));
		EditBox maxBox = numberBox(font, x + labelW + boxW + ofW, y, boxW, "Max durability", max,
			"Uses until it breaks. Iron sword: 250, diamond: 1561, netherite: 2031.");
		form.adder().accept(maxBox);
		y += 22;

		String[] problem = {null};
		Runnable check = () -> {
			Integer d = parse(damageBox.getValue()), m = parse(maxBox.getValue());
			boolean maxOk = m != null && m >= 1;
			boolean damageOk = d != null && d <= max;
			maxBox.setTextColor(maxOk ? COL_TEXT : COL_ERROR);
			damageBox.setTextColor(damageOk ? COL_TEXT : COL_ERROR);
			problem[0] = !maxOk ? "Max durability must be 1 or more" : damageOk ? null
				: d == null ? "Damage must be a number" : "Above max counts as 0 left";
			invalid = !maxOk || !damageOk;
		};
		damageBox.setResponder(t -> {
			Integer d = parse(t);
			if (!syncing && d != null && d <= max) {
				damage = d;
				changed.run();
			}
			check.run();
		});
		maxBox.setResponder(t -> {
			Integer m = parse(t);
			if (m != null && m >= 1) {
				max = m;
				syncing = true;
				damageBox.setValue(Integer.toString(counted()));
				syncing = false;
				changed.run();
			}
			check.run();
		});
		check.run();
		form.adder().accept(new TextLabel(x, y, form.width(), 10, () -> problem[0] != null
			? Component.literal(problem[0]).withColor(COL_ERROR)
			: unbreakable ? Component.literal("Unbreakable: doesn't wear out, shows no bar") : null, COL_MUTED));
		form.gap(HEIGHT);
	}

	/** True while a box holds a number that can't be used. */
	public boolean invalid() {
		return invalid;
	}

	private static EditBox numberBox(Font font, int x, int y, int w, String name, int value, String tooltip) {
		EditBox box = new EditBox(font, x, y, w, 18, Component.literal(name));
		box.setMaxLength(10);
		box.setValue(Integer.toString(value));
		box.setTooltip(Tooltip.create(Component.literal(tooltip)));
		return box;
	}

	private static Integer parse(String t) {
		try {
			int v = Integer.parseInt(t.trim());
			return v < 0 ? null : v;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** The item's durability bar in large: click or drag sets what is left, the wheel changes it by 1 (Shift: 10). */
	private final class Bar extends AbstractWidget {
		private final IntConsumer setDamage;

		Bar(int x, int y, int w, int h, IntConsumer setDamage) {
			super(x, y, w, h, Component.literal("Durability left"));
			this.setDamage = setDamage;
			setTooltip(Tooltip.create(Component.literal("Drag: Set how much is left\nWheel: 1 more or less (Shift: 10)")));
		}

		private void setFromMouse(double mouseX) {
			double part = Mth.clamp((mouseX - getX() - 2) / Math.max(1, getWidth() - 4), 0, 1);
			setDamage.accept(max - (int) Math.round(part * max));
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			setFromMouse(event.x());
		}

		@Override
		protected void onDrag(MouseButtonEvent event, double dx, double dy) {
			setFromMouse(event.x());
		}

		@Override
		public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
			if (!isMouseOver(mouseX, mouseY) || scrollY == 0) return false;
			int step = Minecraft.getInstance().hasShiftDown() ? 10 : 1;
			setDamage.accept(Mth.clamp(counted() - (int) Math.signum(scrollY) * step, 0, max));
			return true;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
			int x = getX(), y = getY(), w = getWidth(), h = getHeight();
			int left = max - counted();
			float part = (float) left / max;
			g.fill(x, y, x + w, y + h, isHovered() ? 0xFF64748B : 0xFF334155);
			g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF0B1120);
			// same colors as the bar on the item, green to red
			int end = x + 2 + Math.round(part * (w - 4));
			g.fill(x + 2, y + h - 5, end, y + h - 2, 0xFF000000 | Mth.hsvToRgb(part / 3f, 1f, 1f));
			g.fill(end - 1, y + h - 7, end + 1, y + h - 1, 0xFFE2E8F0);
			String text = left + " of " + max + " left (" + (left == 0 ? 0 : Math.max(1, (int) (part * 100))) + "%)";
			Font font = Minecraft.getInstance().font;
			g.centeredText(font, FormBuilder.cut(font, text, w - 6), x + w / 2, y + 2, 0xFFF1F5F9);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			this.defaultButtonNarrationText(output);
		}
	}
}
