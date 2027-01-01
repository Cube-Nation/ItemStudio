package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.MiniMessageParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.SignText;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Fields for one side of a sign: the sign as it will look, color, glow and the four lines. */
public final class SignTextEditor {
	private SignTextEditor() {
	}

	/**
	 * Adds the fields at the place of the form and advances it below them.
	 *
	 * @param height   room for all of it; the sign gets larger if there is a lot
	 * @param stack    the sign item
	 * @param onChange gets the text while typing
	 * @param commit   gets the text after other changes and rebuilds the screen
	 */
	public static void build(FormBuilder outer, Font font, Consumer<AbstractWidget> add, int height, ItemStack stack, SignText cur,
							 Consumer<SignText> onChange, Consumer<SignText> commit) {
		int x = outer.x(), y = outer.y(), width = outer.width();
		Component[] lines = cur.getMessages(false).toArray(new Component[0]);
		Component[] filtered = cur.getMessages(true).toArray(new Component[0]);
		SignText[] state = {cur};
		// short labels beside the fields, also in a narrow window
		FormBuilder form = new FormBuilder(font, add, x, y, width, font.width(RowDrag.GRIP_SPACE + "Line 4") + (width < 200 ? 4 : 8), false);
		// the sign as it will look, updated while typing
		SignPreview.Look look0 = SignPreview.Look.of(stack, cur.getColor(), cur.hasGlowingText());
		// beside the color and glow, so that the four lines below fit without scrolling; larger in a high window
		int signMaxH = Math.clamp(height - 105, 58, 100);
		float scale = Math.min(Math.min(width / 2, 188) / (float) SignPreview.width(look0),
			(float) signMaxH / SignPreview.height(look0));
		int signW = Math.round(SignPreview.width(look0) * scale);
		int signH = SignPreview.totalHeight(look0, scale);
		add.accept(new SignWidget(x, y, signW, signH, scale, () -> state[0], stack));
		int cx = x + signW + 8, cw = Math.min(width - signW - 8, 190);
		boolean narrow = cw < 104;
		add.accept(FormBuilder.dropdownButton(font, cx, y, cw, "color", BannerStudioScreen.colorOptions(), cur.getColor().getSerializedName(), Choices.name(cur.getColor()), false,
			e -> commit.accept(state[0].withColor(DyeColor.byName(e.id(), DyeColor.BLACK)))).withTooltipText("Color of the text, like from a dye (black = normal). Signs only store these 16; for other colors format the text itself in Text Studio."));
		add.accept(new StyledButton(cx, y + 21, cw, 18, Component.literal(narrow ? "Glow: " : "Glowing text: ").append(FormBuilder.onOff(cur.hasGlowingText())),
			() -> commit.accept(state[0].withGlowingText(!state[0].hasGlowingText())), 0xFF4ADE80).setHighlighted(cur.hasGlowingText())
			.withTooltipText("Bright text with an outline, like from a glow ink sac"));
		Runnable textStudio = () -> {
			Minecraft mc = Minecraft.getInstance();
			SignText st = state[0];
			List<Component> current = st.getMessages(false);
			String mm = RichTextDocument.itemComponentToMiniMessage(LoreText.join(current));
			mc.gui.setScreen(new TextStudioScreen(mc.gui.screen(), mm, TextCapabilities.SIGN, text -> {
				List<Component> split = LoreText.split(text);
				Component[] out = new Component[SignText.LINES];
				for (int i = 0; i < out.length; i++) out[i] = i < split.size() ? split.get(i) : Component.empty();
				List<Component> msgs = List.of(out);
				commit.accept(new SignText(msgs, msgs, st.getColor(), st.hasGlowingText()));
			}).withPreview(TextPreview.sign(SignPreview.Look.of(stack, st.getColor(), st.hasGlowingText()))));
		};
		add.accept(new StyledButton(cx, y + 42, cw, 18, Component.literal(narrow ? "✎ Edit all…" : "✎ Edit all lines…"), textStudio, 0xFF38BDF8)
			.withTooltipText("Text Studio with all four lines in one text, full formatting and click events; Enter starts the next line"));
		form.gap(Math.max(signH, 62) + 2);
		int linesY = form.y();
		for (int i = 0; i < lines.length; i++) {
			int idx = i;
			// formatting shows as tags, so that typing keeps it
			form.text(RowDrag.GRIP_SPACE + "Line " + (i + 1), null,
				RichTextDocument.componentToMiniMessage(lines[i], true), null, 8192, v -> {
					lines[idx] = MiniMessageParser.parse(v);
					// the filtered copy is what players with the profanity filter see: keep it in step
					filtered[idx] = lines[idx];
					state[0] = new SignText(List.of(lines), List.of(filtered), state[0].getColor(), state[0].hasGlowingText());
					onChange.accept(state[0]);
				}).setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Formatting and click events are shown as tags such as <red>. \"Edit all\" above opens Text Studio.")));
		}
		add.accept(new RowHandles(x, linesY, font.width(RowDrag.GRIP_SPACE + "Line 4") + 4, width,
			(form.y() - linesY) / lines.length, lines.length, (from, to) -> {
				List<Component> msgs = new ArrayList<>(List.of(lines)), forFilter = new ArrayList<>(List.of(filtered));
				msgs.add(to, msgs.remove(from));
				forFilter.add(to, forFilter.remove(from));
				commit.accept(new SignText(msgs, forFilter, state[0].getColor(), state[0].hasGlowingText()));
			}));
		outer.gap(form.y() - outer.y());
	}

	/** Live sign preview of the module's current value. */
	private static final class SignWidget extends AbstractWidget {
		private final float scale;
		private final Supplier<SignText> value;
		private final ItemStack stack;

		SignWidget(int x, int y, int w, int h, float scale, Supplier<SignText> value, ItemStack stack) {
			super(x, y, w, h, Component.empty());
			this.scale = scale;
			this.value = value;
			this.stack = stack;
			this.active = false;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
			SignText t = value.get();
			SignPreview.render(g, Minecraft.getInstance().font, getX(), getY(), scale,
				SignPreview.Look.of(stack, t.getColor(), t.hasGlowingText()), t.getMessages(false), mouseX, mouseY);
		}

		@Override
		protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
		}
	}
}
