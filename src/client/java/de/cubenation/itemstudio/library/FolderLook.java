package de.cubenation.itemstudio.library;

import com.mojang.blaze3d.platform.InputConstants;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.PickerScreen;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;

/** Small window over the {@link LibraryPanel}: color and letters of a folder, or an item instead. Changes apply at once. */
final class FolderLook {
	private static final int W = 134;
	private static final int H = 88;
	private static final int SWATCH = 13;
	/** Swatches per row: the default color and the 16 dyes in two rows. */
	private static final int PER_ROW = 9;
	private static final int DEFAULT_COLOR = 0xFFD9AE62;

	private final long folder;
	private final Font font;
	private final Screen screen;
	private final int x, y;
	private final EditBox letters;

	FolderLook(Library.Folder folder, Screen screen, Font font, double mx, double my) {
		this.folder = folder.id;
		this.font = font;
		this.screen = screen;
		x = Math.max(2, Math.min(screen.width - W - 2, (int) mx));
		y = Math.max(2, Math.min(screen.height - H - 2, (int) my));
		letters = new EditBox(font, x + 74, y + 18, 28, 14, Component.literal("Letters"));
		letters.setMaxLength(4);
		letters.setValue(folder.letters);
		de.cubenation.itemstudio.ui.FormBuilder.hint(letters, folder.letters());
	}

	/** Color of the folder's face. */
	static int color(Library.Folder s) {
		DyeColor dye = DyeColor.byName(s.color, null);
		return dye == null ? DEFAULT_COLOR : 0xFF000000 | dye.getTextureDiffuseColor();
	}

	/** A readable color for letters on this face. */
	static int textColor(int face) {
		int light = ((face >> 16 & 255) * 299 + (face >> 8 & 255) * 587 + (face & 255) * 114) / 1000;
		return light > 110 ? 0xFF2A1D0C : 0xFFFFFFFF;
	}

	static int darker(int face) {
		return 0xFF000000 | (face >> 16 & 255) * 66 / 100 << 16 | (face >> 8 & 255) * 66 / 100 << 8 | (face & 255) * 66 / 100;
	}

	boolean covers(double mx, double my) {
		return in(mx, my, x, y, W, H);
	}

	private static boolean in(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private int swatchAt(double mx, double my) {
		if (!in(mx, my, x + 8, y + 38, PER_ROW * SWATCH, 2 * SWATCH)) return -1;
		int i = (int) ((my - y - 38) / SWATCH) * PER_ROW + (int) ((mx - x - 8) / SWATCH);
		return i <= DyeColor.values().length ? i : -1;
	}

	private boolean onItem(double mx, double my) {
		return in(mx, my, x + 8, y + H - 20, W - 16, 15);
	}

	/** Takes over the letters; an item as the icon makes way for them. */
	void apply() {
		Library.Folder s = Library.byId(folder);
		if (s != null && !letters.getValue().trim().equals(s.letters)) Library.setLook(s, s.color, letters.getValue());
	}

	/** Returns false if the window closes. */
	boolean mouseClicked(MouseButtonEvent event) {
		double mx = event.x();
		double my = event.y();
		Library.Folder s = Library.byId(folder);
		if (s == null || !covers(mx, my)) {
			apply();
			return false;
		}
		letters.setFocused(in(mx, my, letters.getX(), letters.getY(), letters.getWidth(), letters.getHeight()));
		if (letters.isFocused()) return true;
		apply();
		int swatch = swatchAt(mx, my);
		if (swatch >= 0) {
			Library.setLook(s, swatch == 0 ? "" : DyeColor.values()[swatch - 1].getName(), s.letters);
		} else if (onItem(mx, my)) {
			if (!Library.icon(s).isEmpty()) {
				Library.setIcon(s, ItemStack.EMPTY);
				return true;
			}
			PickerScreen.open("Item as the icon of " + s.name, "Search items…", Choices.items(), "", false, e -> {
				Identifier id = Identifier.tryParse(e.id());
				Library.Folder now = Library.byId(folder);
				if (id != null && now != null) Library.setIcon(now, new ItemStack(BuiltInRegistries.ITEM.getValue(id)));
			});
			return false;
		}
		return true;
	}

	/** Returns false if the window closes. */
	boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			apply();
			return false;
		}
		if (letters.isFocused()) letters.keyPressed(event);
		return true;
	}

	void charTyped(CharacterEvent event) {
		if (letters.isFocused()) letters.charTyped(event);
	}

	void render(GuiGraphicsExtractor g, int mx, int my, LibraryPanel panel) {
		Library.Folder s = Library.byId(folder);
		if (s == null) return;
		g.nextStratum();
		g.fill(x, y, x + W, y + H, 0xFF475569);
		g.fill(x + 1, y + 1, x + W - 1, y + H - 1, 0xFF0F172A);
		g.text(font, FormBuilder.cut(font, s.name, W - 14), x + 7, y + 5, 0xFF94A3B8);
		panel.icon(g, s, x + 8, y + 17);
		g.text(font, "Letters", x + 32, y + 21, 0xFFF1F5F9);
		letters.extractRenderState(g, mx, my, 0);
		int hover = swatchAt(mx, my);
		for (int i = 0; i <= DyeColor.values().length; i++) {
			int sx = x + 8 + i % PER_ROW * SWATCH;
			int sy = y + 38 + i / PER_ROW * SWATCH;
			DyeColor dye = i == 0 ? null : DyeColor.values()[i - 1];
			boolean on = (dye == null ? "" : dye.getName()).equals(s.color);
			g.fill(sx, sy, sx + SWATCH - 1, sy + SWATCH - 1, on ? 0xFFFFFFFF : i == hover ? 0xFF94A3B8 : 0xFF334155);
			g.fill(sx + 1, sy + 1, sx + SWATCH - 2, sy + SWATCH - 2, dye == null ? DEFAULT_COLOR : 0xFF000000 | dye.getTextureDiffuseColor());
		}
		int by = y + H - 20;
		g.fill(x + 8, by, x + W - 8, by + 15, 0xFF475569);
		g.fill(x + 9, by + 1, x + W - 9, by + 14, onItem(mx, my) ? 0xFF334155 : 0xFF1E293B);
		g.centeredText(font, Library.icon(s).isEmpty() ? "Use an item…" : "Remove the item", x + W / 2, by + 4, 0xFFF1F5F9);
	}
}
