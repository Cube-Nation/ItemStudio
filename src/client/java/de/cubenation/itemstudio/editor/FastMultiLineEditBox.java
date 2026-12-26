package de.cubenation.itemstudio.editor;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Multi-line text editor widget wrapping Vanilla's {@link MultiLineEditBox} with 4x faster
 * mouse-wheel scrolling ({@value #SCROLL_RATE}px per notch instead of Vanilla's 9px).
 * <p>
 * In Minecraft 26.3, {@link MultiLineEditBox}'s constructor is private, so this widget
 * extends {@link AbstractWidget} and delegates rendering, focus, and input events to an
 * inner {@link MultiLineEditBox} while overriding {@link #mouseScrolled} with {@link #scrollRate()}.
 */
public class FastMultiLineEditBox extends AbstractWidget {
	public static final double SCROLL_RATE = 36.0;

	private final MultiLineEditBox delegate;

	public FastMultiLineEditBox(MultiLineEditBox delegate) {
		super(delegate.getX(), delegate.getY(), delegate.getWidth(), delegate.getHeight(), delegate.getMessage());
		this.delegate = delegate;
	}

	public static FastMultiLineEditBox create(
		Font font,
		int x,
		int y,
		int width,
		int height,
		Component placeholder,
		Component narrationTitle
	) {
		MultiLineEditBox box = MultiLineEditBox.builder()
			.setX(x)
			.setY(y)
			.setPlaceholder(placeholder)
			.build(font, width, height, narrationTitle);
		return new FastMultiLineEditBox(box);
	}

	private SnbtProblem problem;

	/** Marks the place of a syntax error in the text; null: nothing. */
	public void setProblem(SnbtProblem problem) {
		this.problem = problem;
	}

	public double scrollRate() {
		return SCROLL_RATE;
	}

	public MultiLineEditBox delegate() {
		return this.delegate;
	}

	public void setValue(String value) {
		this.delegate.setValue(value);
	}

	public void setValue(String value, boolean notifyListener) {
		this.delegate.setValue(value, notifyListener);
	}

	public String getValue() {
		return this.delegate.getValue();
	}

	public void setValueListener(Consumer<String> listener) {
		this.delegate.setValueListener(listener);
	}

	private int characterLimit = -1;

	public void setCharacterLimit(int limit) {
		this.characterLimit = limit;
		this.delegate.setCharacterLimit(limit);
	}

	public void setLineLimit(int limit) {
		this.delegate.setLineLimit(limit);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (!this.visible) {
			return false;
		}
		this.delegate.setScrollAmount(this.delegate.scrollAmount() - scrollY * this.scrollRate());
		return true;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		this.delegate.setX(this.getX());
		this.delegate.setY(this.getY());
		this.delegate.setWidth(this.getWidth());
		this.delegate.setHeight(this.getHeight());
		this.delegate.visible = this.visible;
		this.delegate.active = this.active;
		this.delegate.setAlpha(this.alpha);
		if (this.characterLimit > 0 && this.visible) {
			// Vanilla draws the "n/limit" counter just below the box (right-aligned). Give it a small framed
			// backdrop so it stays readable when it overlaps a panel border.
			Font font = net.minecraft.client.Minecraft.getInstance().font;
			Component counter = Component.translatable("gui.multiLineEditBox.character_limit", this.getValue().length(), this.characterLimit);
			int tw = font.width(counter);
			int right = this.getX() + this.getWidth() + 3;
			int left = this.getX() + this.getWidth() - tw - 3;
			int top = this.getY() + this.getHeight() + 2;
			int bottom = top + 12;
			graphics.fill(left, top, right, bottom, 0xFF334155);
			graphics.fill(left + 1, top + 1, right - 1, bottom - 1, 0xFF0B1220);
		}
		this.delegate.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (this.visible && problem != null && problem.pos() >= 0) markProblem(graphics);
	}

	/** Red mark at the error; at the end of the text it is a small block behind it. */
	private void markProblem(GuiGraphicsExtractor graphics) {
		Font font = net.minecraft.client.Minecraft.getInstance().font;
		String value = getValue();
		int pos = Math.min(problem.pos(), value.length());
		var field = ((de.cubenation.itemstudio.mixin.MultiLineEditBoxAccessor) this.delegate).itemstudio$getTextField();
		int[] line = Lines.at(field, pos);
		if (line == null) return;
		int x = getX() + 4 + font.width(value.substring(line[1], pos));
		int y = getY() + 4 + line[0] * 9 - (int) this.delegate.scrollAmount();
		int w = pos < line[2] ? Math.max(3, font.width(value.substring(pos, pos + 1))) : 5;
		graphics.enableScissor(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1);
		graphics.fill(x - 1, y - 1, x + w, y + 9, 0x66EF4444);
		graphics.fill(x - 1, y + 8, x + w, y + 9, 0xFFF87171);
		graphics.disableScissor();
	}

	/** Only a subclass may use the lines of the game's text field. */
	private static final class Lines extends net.minecraft.client.gui.components.MultilineTextField {
		private Lines(Font font) {
			super(font, 0);
		}

		/** {row, first index, last index} of the displayed line with this index, or null. */
		static int[] at(net.minecraft.client.gui.components.MultilineTextField field, int pos) {
			int row = 0;
			for (StringView line : field.iterateLines()) {
				if (pos >= line.beginIndex() && pos <= line.endIndex()) return new int[]{row, line.beginIndex(), line.endIndex()};
				row++;
			}
			return null;
		}
	}


	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
		if (!this.active || !this.visible) {
			return false;
		}
		return this.delegate.mouseClicked(event, isDoubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		return this.delegate.mouseReleased(event);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (!this.active || !this.visible) {
			return false;
		}
		return this.delegate.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		return this.delegate.keyPressed(event);
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		return this.delegate.keyReleased(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		return this.delegate.charTyped(event);
	}

	@Override
	public boolean preeditUpdated(PreeditEvent event) {
		return this.delegate.preeditUpdated(event);
	}

	@Override
	public boolean capturesInput() {
		return this.delegate.capturesInput();
	}

	@Override
	public boolean isMouseOver(double mouseX, double mouseY) {
		return this.delegate.isMouseOver(mouseX, mouseY);
	}

	@Override
	public void setFocused(boolean focused) {
		super.setFocused(focused);
		this.delegate.setFocused(focused);
	}

	@Override
	public boolean isFocused() {
		return this.delegate.isFocused();
	}

	@Override
	public void playDownSound(SoundManager soundManager) {
		this.delegate.playDownSound(soundManager);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.delegate.updateWidgetNarration(output);
	}
}
