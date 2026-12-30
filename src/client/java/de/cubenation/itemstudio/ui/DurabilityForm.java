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
import net.minecraft.util.ARGB;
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
	/** Pixels {@link #build} takes, 12 more in a narrow form where the label is above. */
	public static final int HEIGHT = 44;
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
	/** What is wrong with the numbers, or null; the bar shows it instead of what is left. */
	private String problem;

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

	public int max() {
		return max;
	}

	public boolean unbreakable() {
		return unbreakable;
	}

	public void setUnbreakable(boolean unbreakable) {
		this.unbreakable = unbreakable;
	}

	/** Makes the item wear out like this. An item that starts to wear out no longer stacks; one that already did keeps its stack size. */
	public void apply(ItemStack s) {
		if (!s.has(DataComponents.MAX_DAMAGE)) {
			if (s.getMaxStackSize() > 1) s.set(DataComponents.MAX_STACK_SIZE, 1);
			s.setCount(1);
		}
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
		// in line with the other fields if both boxes fit there
		int labelW = font.width("Durability") + 6, damageW = font.width("Damage") + 10, ofW = font.width("of") + 10;
		int column = form.controlX() - x;
		if (column > labelW && form.width() - column - damageW - ofW >= 2 * 40) labelW = column;
		boolean above = form.width() - labelW - damageW - ofW - 3 < 2 * 34;
		if (above) labelW = 0;
		int boxW = Mth.clamp((form.width() - labelW - damageW - ofW - 3) / 2, 34, 66);
		int frameX = x + labelW, frameW = damageW + boxW * 2 + ofW + 3;
		form.adder().accept(label(x, y, above ? form.width() : labelW, above ? 10 : 40, "Durability", "Uses left until it breaks: max minus damage."));
		if (above) y += 12;
		// one frame around the bar and the numbers below it: they show the same value
		form.adder().accept(new Frame(frameX, y, frameW, 40));
		form.adder().accept(new Bar(frameX, y, frameW, 18, v -> damageBox.setValue(Integer.toString(v))));
		y += 21;

		String damageHelp = "Durability already used. The item breaks at the max.";
		String maxHelp = "Uses until it breaks. Iron sword: 250, diamond: 1561, netherite: 2031.";
		form.adder().accept(label(frameX + 6, y, damageW - 6, 16, "Damage", damageHelp));
		damageBox = numberBox(font, frameX + damageW, y, boxW, "Damage", keepOneUse ? counted() : damage, damageHelp);
		form.adder().accept(damageBox);
		form.adder().accept(label(frameX + damageW + boxW + 5, y, ofW - 5, 16, "of", maxHelp));
		EditBox maxBox = numberBox(font, frameX + damageW + boxW + ofW, y, boxW, "Max durability", max, maxHelp);
		form.adder().accept(maxBox);

		Runnable check = () -> {
			Integer d = parse(damageBox.getValue()), m = parse(maxBox.getValue());
			boolean maxOk = m != null && m >= 1;
			boolean damageOk = d != null && d <= max;
			maxBox.setTextColor(maxOk ? COL_TEXT : COL_ERROR);
			damageBox.setTextColor(damageOk ? COL_TEXT : COL_ERROR);
			problem = !maxOk ? "Max must be 1 or more" : damageOk ? null
				: d == null ? "Damage: not a number" : "Above max: 0 left";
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
		form.gap(above ? HEIGHT + 12 : HEIGHT);
	}

	/** True while a box holds a number that can't be used. */
	public boolean invalid() {
		return invalid;
	}

	private static TextLabel label(int x, int y, int w, int h, String text, String tooltip) {
		TextLabel label = new TextLabel(x, y, w, h, Component.literal(text), COL_LABEL);
		label.setTooltip(Tooltip.create(Component.literal(tooltip)));
		return label;
	}

	private static EditBox numberBox(Font font, int x, int y, int w, String name, int value, String tooltip) {
		EditBox box = new EditBox(font, x, y, w, 16, Component.literal(name));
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

	/** The field behind the bar and the two numbers. */
	private static final class Frame extends AbstractWidget {
		Frame(int x, int y, int w, int h) {
			super(x, y, w, h, Component.empty());
			this.active = false;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
			g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF1E293B);
			g.outline(getX(), getY(), getWidth(), getHeight(), 0xFF475569);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
		}
	}

	/** The item's durability bar in large: click or drag sets what is left, the wheel changes it by 1 (Shift: 10). */
	final class Bar extends AbstractWidget {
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
			// a field like the buttons around it, filled as far as the item lasts
			g.fill(x, y, x + w, y + h, 0xFF1E293B);
			int end = x + 1 + Math.round(part * (w - 2));
			int color = part > 0.5f ? ARGB.srgbLerp((part - 0.5f) * 2, COL_WARN, COL_GREEN) : ARGB.srgbLerp(part * 2, COL_RED, COL_WARN);
			g.fill(x + 1, y + 1, end, y + h - 1, 0x55000000 | color & 0xFFFFFF);
			int handle = Mth.clamp(end, x + 3, x + w - 1);
			g.fill(handle - 2, y + 1, handle, y + h - 1, color);
			g.outline(x, y, w, h, isHovered() ? 0xFF60A5FA : 0xFF475569);
			String text = left + " of " + max + " (" + (left == 0 ? 0 : Math.max(1, (int) (part * 100))) + "%)";
			if (problem != null) text = problem;
			else if (unbreakable) text = "Never wears out";
			Font font = Minecraft.getInstance().font;
			g.centeredText(font, FormBuilder.cut(font, text, w - 8), x + w / 2, y + 5, problem != null ? COL_ERROR : 0xFFF8FAFC);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			this.defaultButtonNarrationText(output);
		}
	}
}
