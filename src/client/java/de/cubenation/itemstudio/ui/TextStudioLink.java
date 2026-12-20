package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Shared "✎" button that opens Text Studio for any plain string field (book title, author, book &amp; quill pages,
 * …). Plain strings cannot hold text components, so formatting is written as section-sign codes.
 */
public final class TextStudioLink {
	public static final int ACCENT = 0xFF38BDF8;

	private TextStudioLink() {
	}

	/**
	 * Button that opens Text Studio on the current value and hands the formatted result back.
	 *
	 * @param current  current field value (read when the button is pressed)
	 * @param caps     what the target supports (usually {@link TextCapabilities#plainString})
	 * @param maxLen   the field's character limit; longer results are cut off (codes count as characters)
	 * @param onApply  receives the new value
	 */
	public static StyledButton plainStringButton(int x, int y, int w, int h, String label, Supplier<String> current,
												 TextCapabilities caps, int maxLen, TextPreview preview, Consumer<String> onApply) {
		StyledButton b = new StyledButton(x, y, w, h, Component.literal(label), () -> open(current.get(), caps, maxLen, preview, onApply), ACCENT);
		b.withTooltipText(tooltip(caps, maxLen));
		return b;
	}

	public static void open(String value, TextCapabilities caps, int maxLen, TextPreview preview, Consumer<String> onApply) {
		Minecraft mc = Minecraft.getInstance();
		TextStudioScreen studio = TextStudioScreen.forPlainString(mc.gui.screen(), value, caps, s -> {
			String v = s == null ? "" : s;
			if (maxLen > 0 && v.length() > maxLen) {
				v = v.substring(0, maxLen);
			}
			onApply.accept(v);
		});
		if (preview != null) {
			studio.withPreview(preview);
		}
		mc.gui.setScreen(studio);
	}

	public static String tooltip(TextCapabilities caps, int maxLen) {
		return "Format in Text Studio (colors, bold, italic …).\n"
			+ "This is plain text, so formatting is saved as section-sign codes"
			+ (maxLen > 0 ? " (they count towards the " + maxLen + " characters)" : "") + ".\n"
			+ "Hover and click events cannot be stored here.";
	}
}
