package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.function.Supplier;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/** Notices whether something was changed since a studio was opened, so that Cancel and Escape ask before throwing it away. */
final class Unsaved {
	/** What Save would have written when the studio was opened. */
	private Object before;
	private boolean known;
	private final Supplier<Object> result;

	/** @param result what Save writes, a copy that later changes don't reach; null = nothing to lose */
	Unsaved(Supplier<Object> result) {
		this.result = result;
	}

	/** Call whenever the screen is shown; only the first time counts. */
	void opened() {
		if (known) return;
		known = true;
		try {
			before = result.get();
		} catch (RuntimeException e) {
			before = null;
		}
	}

	boolean changed() {
		if (!known) return false;
		try {
			return !same(before, result.get());
		} catch (RuntimeException e) {
			// not valid at the moment, so something was typed
			return true;
		}
	}

	private static boolean same(Object a, Object b) {
		if (a instanceof ItemStack s && b instanceof ItemStack t) return ItemStack.matches(s, t);
		if (a instanceof List<?> l && b instanceof List<?> m) {
			if (l.size() != m.size()) return false;
			for (int i = 0; i < l.size(); i++) if (!same(l.get(i), m.get(i))) return false;
			return true;
		}
		return java.util.Objects.equals(a, b);
	}

	private static final long ASK_MS = 4000;
	private long askUntil;
	private String text = "";

	/**
	 * Cancel or Escape was pressed. With changes the first press only turns the Cancel button into "Discard?", so the
	 * second one needs no other place.
	 *
	 * @return whether the screen may close now
	 */
	boolean mayClose() {
		return mayClose(changed(), "Your changes here are not saved yet.");
	}

	boolean mayClose(boolean changed, String text) {
		if (!changed || asking()) return true;
		this.text = text;
		askUntil = System.currentTimeMillis() + ASK_MS;
		return false;
	}

	boolean asking() {
		return System.currentTimeMillis() < askUntil;
	}

	/** Cancel or Close of a screen with an {@link Unsaved}, or another button that asks in red before something is lost. */
	static final class CancelButton extends StyledButton {
		private final String question, hint;
		private int accent;
		private final Unsaved unsaved;
		private final Component label;
		private final String tip;

		CancelButton(int x, int y, int w, int h, Component label, String tip, Runnable onClose, Unsaved unsaved) {
			this(x, y, w, h, label, tip, onClose, unsaved, "Discard?", "Press Esc or click again to discard.");
		}

		/** @param question label while it asks  @param hint second line of the text below it */
		CancelButton(int x, int y, int w, int h, Component label, String tip, Runnable onPress, Unsaved unsaved, String question, String hint) {
			super(x, y, w, h, label, onPress);
			this.question = question;
			this.hint = hint;
			this.unsaved = unsaved;
			this.label = label;
			this.tip = tip;
			withTooltipText(tip);
		}

		/** Its color while it doesn't ask. */
		@Override
		public StyledButton withAccent(int accentColor) {
			accent = accentColor;
			return super.withAccent(accentColor);
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			boolean asking = unsaved.asking();
			var font = Minecraft.getInstance().font;
			if (asking != (getMessage() != label)) {
				setMessage(!asking ? label : Component.literal(font.width(question) <= getWidth() - 6 ? question : "Sure?"));
				super.withAccent(asking ? COL_RED : accent);
				if (asking) setTooltip(null);
				else withTooltipText(tip);
			}
			super.extractContents(graphics, mouseX, mouseY, partialTick);
			if (!asking) return;
			graphics.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1, 0x44EF4444);
			int right = getX() + getWidth(), below = getY() + getHeight() + 6;
			graphics.setTooltipForNextFrame(font, font.split(Component.literal(unsaved.text + "\n" + hint), 220),
				(screenW, screenH, mx, my, tw, th) -> new org.joml.Vector2i(Math.max(4, right - tw), below), mouseX, mouseY, true);
		}
	}
}
