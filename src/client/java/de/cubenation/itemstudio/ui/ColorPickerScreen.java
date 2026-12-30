package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.ModConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.ToIntFunction;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Popup to choose any RGB color: the {@link ColorField} (HSV, RGB, OKLCH), hex and R/G/B boxes, the 16 dye colors and the
 * colors used last. Opened by {@link ColorButton}; the parent is initialized again afterwards.
 */
public final class ColorPickerScreen extends PopupScreen {
	private static final int FIELD_W = 169, FIELD_H = 94;

	private final IntConsumer onPick;
	private final ToIntFunction<DyeColor> dyes;
	private final int old;
	private final ColorField field;
	private final EditBox[] channels = new EditBox[3];
	private EditBox hexBox;
	private boolean syncing;
	private int rightX, rightW;

	/** @param dyes color of a dye for this use (cloth, fireworks, …) */
	public ColorPickerScreen(Screen parent, String title, int rgb, ToIntFunction<DyeColor> dyes, IntConsumer onPick) {
		super(parent, Component.literal(title));
		this.titleOffset = 11;
		this.old = rgb & 0xFFFFFF;
		this.dyes = dyes;
		this.onPick = onPick;
		this.field = new ColorField(rgb, () -> showNumbers(null));
	}

	/** Writes the color into all boxes except the one being typed in. */
	private void showNumbers(EditBox typing) {
		int rgb = field.rgb();
		syncing = true;
		if (hexBox != typing) set(hexBox, ColorListEditor.hex(rgb));
		for (int i = 0; i < 3; i++) if (channels[i] != typing) set(channels[i], Integer.toString(rgb >> 16 - 8 * i & 0xFF));
		syncing = false;
	}

	private static void set(EditBox box, String text) {
		box.setValue(text);
		box.setTextColor(0xFFE0E0E0);
	}

	@Override
	protected void init() {
		this.clearWidgets();
		List<String> recent = ModConfig.get().recentColors;
		boolean hasRecent = recent != null && !recent.isEmpty();
		layoutPanel(268, 32 + 18 + FIELD_H + 16 + 16 + (hasRecent ? 18 : 0) + 4);
		this.addRenderableWidget(new StyledButton(px + pw - 58, py + 6, 50, 18, Component.literal("Cancel"), this::onClose));
		this.addRenderableWidget(new StyledButton(px + pw - 112, py + 6, 50, 18, Component.literal("Apply"), this::apply, COL_OK));

		int x = px + 8, y = py + 32;
		ColorField.modeButtons(x, y, this::addRenderableWidget, this::init);
		this.addRenderableWidget(field.place(x, y + 18, FIELD_W, FIELD_H));
		this.addRenderableWidget(new TextLabel(x, y + 18 + FIELD_H + 4, pw - 16, 10, () -> Component.literal(field.values()), COL_MUTED));

		rightX = x + FIELD_W + 7;
		rightW = px + pw - 8 - rightX;
		hexBox = box(rightX, y + 30, rightW, 7, "Hex");
		hexBox.setTooltip(Tooltip.create(Component.literal("Color as #RRGGBB")));
		hexBox.setResponder(t -> {
			if (syncing) return;
			Integer c = ColorListEditor.parseHex(t);
			hexBox.setTextColor(c == null ? COL_ERROR : 0xFFE0E0E0);
			if (c != null) {
				field.setRgb(c);
				showNumbers(hexBox);
			}
		});
		String[] names = {"Red", "Green", "Blue"};
		int[] colors = {0xFFF87171, 0xFF4ADE80, 0xFF60A5FA};
		for (int i = 0; i < 3; i++) {
			int shift = 16 - 8 * i;
			int cy = y + 58 + i * 18;
			this.addRenderableWidget(new TextLabel(rightX, cy, 34, 16, Component.literal(names[i]), colors[i]));
			EditBox b = box(rightX + 36, cy, rightW - 36, 3, names[i]);
			b.setTooltip(Tooltip.create(Component.literal(names[i] + ", 0 to 255")));
			b.setResponder(t -> {
				if (syncing) return;
				int v = t.matches("\\d{1,3}") ? Integer.parseInt(t) : 256;
				b.setTextColor(v > 255 ? COL_ERROR : 0xFFE0E0E0);
				if (v <= 255) {
					field.setRgb(field.rgb() & ~(0xFF << shift) | v << shift);
					showNumbers(b);
				}
			});
			channels[i] = b;
		}
		showNumbers(null);

		y += 18 + FIELD_H + 18;
		DyeColor[] all = DyeColor.values();
		for (int i = 0; i < all.length; i++) {
			swatch(x + i * (pw - 16) / all.length, y, dyes.applyAsInt(all[i]) & 0xFFFFFF, Choices.pretty(all[i].getSerializedName()));
		}
		if (!hasRecent) return;
		y += 18;
		this.addRenderableWidget(new TextLabel(x, y, 40, 14, Component.literal("Recent"), COL_MUTED));
		int n = 0;
		for (String hex : recent) {
			Integer c = ColorListEditor.parseHex(hex);
			if (c != null && n < 12) swatch(x + 44 + n++ * 17, y, c, "Used recently");
		}
	}

	private EditBox box(int x, int y, int w, int length, String name) {
		EditBox b = new EditBox(this.font, x, y, w, 16, Component.literal(name));
		b.setMaxLength(length);
		return this.addRenderableWidget(b);
	}

	private void swatch(int x, int y, int color, String name) {
		this.addRenderableWidget(new ColorButton(x, y, 14, 14, () -> color, () -> {
			field.setRgb(color);
			showNumbers(null);
		})).setTooltip(Tooltip.create(Component.literal(name + " (" + ColorListEditor.hex(color) + ")")));
	}

	private void apply() {
		ModConfig.pushRecentColor(field.rgb());
		onPick.accept(field.rgb());
		onClose();
	}

	@Override
	protected void renderPanel(GuiGraphicsExtractor g) {
		int y = py + 32, half = rightW / 2, rgb = field.rgb();
		g.fill(rightX, y, rightX + half, y + 26, 0xFF000000 | old);
		g.fill(rightX + half, y, rightX + rightW, y + 26, 0xFF000000 | rgb);
		g.outline(rightX, y, rightW, 26, COL_BORDER);
		g.centeredText(this.font, "Old", rightX + half / 2, y + 9, ColorMath.contrastText(old));
		g.centeredText(this.font, "New", rightX + half + half / 2, y + 9, ColorMath.contrastText(rgb));
	}
}
