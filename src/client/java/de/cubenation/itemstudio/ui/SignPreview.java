package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HangingSignBlock;
import net.minecraft.world.level.block.SignBlock;

import java.util.List;

/**
 * A sign drawn like the vanilla sign edit screen: the wood's sign texture with four centred lines (cut at the
 * sign's line width), the dye colour and the glow ink outline. Standing/wall signs show the board, hanging
 * signs the hanging sign texture. Below it a line shows the click event of the hovered text (signs run them).
 */
public final class SignPreview {
	/** How the sign looks: wood (texture name), hanging or not, text colour and glow. */
	public record Look(String wood, boolean hanging, DyeColor color, boolean glowing) {
		public static final Look DEFAULT = new Look("oak", false, DyeColor.BLACK, false);

		/** Wood and kind from the sign item; colour and glow from the sign text. */
		public static Look of(ItemStack stack, DyeColor color, boolean glowing) {
			Block b = stack == null ? null : PlacedBlocks.block(stack);
			if (!(b instanceof SignBlock)) return new Look("oak", false, color, glowing);
			return new Look(SignBlock.getWoodType(b).name(), b instanceof HangingSignBlock, color, glowing);
		}

		public Look with(DyeColor c, boolean glow) {
			return new Look(wood, hanging, c, glow);
		}
	}

	/** Size at scale 1 (texture × vanilla edit screen scale). */
	public static int width(Look look) {
		return look.hanging() ? 72 : 94;
	}

	public static int height(Look look) {
		return look.hanging() ? 72 : 47;
	}

	private static final int FOOTER = 11;

	private SignPreview() {
	}

	/** Total height incl. the click line below the sign. */
	public static int totalHeight(Look look, float scale) {
		return Math.round(height(look) * scale) + 2 + FOOTER;
	}

	/** Draws the sign with its top-left at {@code x, y}. {@code lines} may have fewer or more than 4 entries. */
	public static void render(GuiGraphicsExtractor g, Font font, int x, int y, float scale, Look look, List<Component> lines,
							  int mouseX, int mouseY) {
		boolean hanging = look.hanging();
		int lineH = hanging ? 9 : 10;
		int maxW = hanging ? 60 : 90;
		float textScale = hanging ? 1f : 0.9765628f;
		int textColor = look.glowing() ? look.color().getTextColor() : darkColor(look);
		int outline = darkColor(look);
		Style[] hovered = {null};

		g.pose().pushMatrix();
		g.pose().translate(x + width(look) * scale / 2f, y + (hanging ? 49 : 24) * scale);
		g.pose().scale(scale, scale);
		g.pose().pushMatrix();
		if (hanging) {
			g.pose().translate(0, -13);
			g.pose().scale(4.5f, 4.5f);
			g.blit(RenderPipelines.GUI_TEXTURED, texture("hanging_signs", look.wood()), -8, -8, 0, 0, 16, 16, 16, 16);
		} else {
			g.pose().translate(0, 27);
			g.pose().scale(3.9f, 3.9f);
			// the board only (the texture also holds the post below it)
			g.blit(RenderPipelines.GUI_TEXTURED, texture("signs", look.wood()), -12, -13, 0, 0, 24, 12, 24, 26);
		}
		g.pose().popMatrix();
		g.pose().scale(textScale, textScale);
		ActiveTextCollector text = g.textRenderer(GuiGraphicsExtractor.HoveredTextEffects.NONE, s -> hovered[0] = s);
		int mid = 4 * lineH / 2;
		for (int i = 0; i < Math.min(4, lines.size()); i++) {
			List<FormattedCharSequence> split = font.split(lines.get(i), maxW);
			if (split.isEmpty()) continue;
			FormattedCharSequence seq = split.getFirst();
			int ly = i * lineH - mid;
			if (look.glowing()) {
				FormattedCharSequence o = recolor(seq, outline, true);
				int w = font.width(seq);
				for (int dx = -1; dx <= 1; dx++) {
					for (int dy = -1; dy <= 1; dy++) {
						if (dx != 0 || dy != 0) g.text(font, o, -w / 2 + dx, ly + dy, outline, false);
					}
				}
			}
			text.accept(TextAlignment.CENTER, 0, ly, recolor(seq, textColor, false));
		}
		g.pose().popMatrix();

		Style h = hovered[0];
		if (h != null && h.getClickEvent() != null) {
			int fy = y + Math.round(height(look) * scale) + 3;
			g.text(font, font.plainSubstrByWidth(BookPageView.describe(h.getClickEvent()), Math.max(60, Math.round(width(look) * scale) + 120)),
				x, fy, 0xFF38BDF8);
		}
	}

	/** {@code force}: every glyph gets {@code color}; otherwise only glyphs without their own colour. */
	private static FormattedCharSequence recolor(FormattedCharSequence seq, int color, boolean force) {
		return sink -> seq.accept((i, style, cp) -> {
			Style drawn = force || style.getColor() == null ? style.withColor(color & 0xFFFFFF) : style;
			// text on signs has no shadow, except one of its own
			return sink.accept(i, force || style.getShadowColor() == null ? drawn.withoutShadow() : drawn, cp);
		});
	}

	/** Vanilla's dark sign text colour (AbstractSignRenderer.getDarkColor). */
	private static int darkColor(Look look) {
		int c = look.color().getTextColor();
		if (c == DyeColor.BLACK.getTextColor() && look.glowing()) return 0xFFF0EBCC;
		int r = (int) (((c >> 16) & 0xFF) * 0.4), gr = (int) (((c >> 8) & 0xFF) * 0.4), b = (int) ((c & 0xFF) * 0.4);
		return 0xFF000000 | r << 16 | gr << 8 | b;
	}

	private static Identifier texture(String dir, String wood) {
		Identifier id = Identifier.tryParse(wood);
		String ns = id == null ? "minecraft" : id.getNamespace();
		String path = id == null ? wood : id.getPath();
		return Identifier.fromNamespaceAndPath(ns, "textures/gui/" + dir + "/" + path + ".png");
	}
}
