package de.cubenation.itemstudio.ui.sound;

import de.cubenation.itemstudio.ui.FormBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.Supplier;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/** Peaks of the clip, played part highlighted, playhead; click or drag to jump. */
class Waveform extends AbstractWidget {
	private final SoundPreviewPlayer player;
	private final Supplier<SoundClips.Clip> source;
	private final Supplier<String> message;

	/** @param message shown while there is no clip */
	Waveform(int x, int y, int w, int h, SoundPreviewPlayer player, Supplier<SoundClips.Clip> source, Supplier<String> message) {
		super(x, y, w, h, Component.literal("Waveform"));
		this.player = player;
		this.source = source;
		this.message = message;
	}

	static String time(double s) {
		int m = (int) (s / 60);
		double r = s - m * 60;
		return m > 0 ? String.format(Locale.ROOT, "%d:%04.1f", m, r) : String.format(Locale.ROOT, "%.1f s", r);
	}

	private double timeAt(double mx) {
		return Math.max(0, Math.min(1, (mx - getX()) / (double) getWidth())) * player.duration();
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		if (player.ready()) player.seek(timeAt(event.x()));
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double dx, double dy) {
		if (player.ready()) player.seek(timeAt(event.x()));
	}

	@Override
	public void playDownSound(net.minecraft.client.sounds.SoundManager soundManager) {
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		Font font = Minecraft.getInstance().font;
		SoundClips.Clip clip = source.get();
		int x = getX(), y = getY(), w = getWidth(), h = getHeight();
		g.fill(x, y, x + w, y + h, 0xFF0B1120);
		g.outline(x - 1, y - 1, w + 2, h + 2, COL_BORDER);
		int mid = y + h / 2;
		g.fill(x, mid, x + w, mid + 1, 0xFF1E293B);
		if (clip == null) {
			g.centeredText(font, FormBuilder.cut(font, message.get(), w - 6), x + w / 2, mid - 4, COL_MUTED);
			return;
		}
		float[] peaks = clip.peaks;
		double dur = player.duration();
		double pos = player.position();
		int playedX = (int) (x + (dur > 0 ? pos / dur : 0) * w);
		for (int c = 0; c < w; c++) {
			int i0 = (int) ((long) c * peaks.length / w), i1 = Math.max(i0 + 1, (int) ((long) (c + 1) * peaks.length / w));
			float m = 0;
			for (int i = i0; i < i1 && i < peaks.length; i++) m = Math.max(m, peaks[i]);
			int bh = Math.max(1, Math.round(m * (h / 2f - 2)));
			g.fill(x + c, mid - bh, x + c + 1, mid + bh, x + c < playedX ? 0xFF38BDF8 : 0xFF475569);
		}
		// time ticks
		double[] steps = {0.1, 0.25, 0.5, 1, 2, 5, 10, 15, 30, 60, 120};
		double tick = steps[steps.length - 1];
		for (double s : steps) {
			if (dur / s <= Math.max(2, w / 60)) {
				tick = s;
				break;
			}
		}
		for (double t = 0; dur > 0 && t <= dur + 1e-6; t += tick) {
			int tx = (int) (x + t / dur * w);
			g.fill(tx, y + h - 3, tx + 1, y + h, 0xFF64748B);
		}
		// playhead and hover time
		g.fill(playedX, y, playedX + 1, y + h, 0xFFF1F5F9);
		if (isHovered()) {
			int hx = Math.max(x, Math.min(x + w - 1, mouseX));
			g.fill(hx, y, hx + 1, y + h, 0x88F1F5F9);
			String t = time(timeAt(mouseX));
			int tw = font.width(t);
			int lx = Math.min(x + w - tw - 2, hx + 3);
			g.fill(lx - 1, y + 1, lx + tw + 1, y + 11, 0xCC000000);
			g.text(font, t, lx, y + 2, COL_TEXT);
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
	}
}
