package de.cubenation.itemstudio.ui.sound;

import de.cubenation.itemstudio.ui.StudioColors;
import de.cubenation.itemstudio.ui.StyledButton;
import de.cubenation.itemstudio.ui.TextLabel;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Play button and waveform of one sound inside an editor, with the parts of the Sound Studio. There is only one at a
 * time: it goes on playing while the editor around it is rebuilt, and stops when it is no longer on the screen.
 */
public final class InlineSound {
	public static final int HEIGHT = 50;
	private static final int WAVE_H = 36;
	/** More than the game catches up on in one frame after a hang. */
	private static final int UNSEEN_TICKS = 12;

	private static final SoundPreviewPlayer player = new SoundPreviewPlayer();
	private static Identifier event;
	private static SoundClips.Variant variant;
	private static CompletableFuture<SoundClips.Clip> loading;
	private static SoundClips.Clip clip;
	private static String error;
	private static boolean playWhenLoaded;
	private static int ticksUnseen;

	static {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (event != null && ++ticksUnseen > UNSEEN_TICKS) show(null);
		});
	}

	private InlineSound() {
	}

	/** Adds the widgets, {@link #HEIGHT} high. */
	public static void add(Consumer<AbstractWidget> add, Identifier sound, int x, int y, int w) {
		if (!sound.equals(event)) show(sound);
		ticksUnseen = 0;
		StyledButton play = new StyledButton(x, y, 24, WAVE_H, Component.literal("▶"), InlineSound::toggle, StudioColors.COL_ACCENT)
			.withTooltipText("Play / pause");
		play.active = variant != null;
		add.accept(play);
		add.accept(new Waveform(x + 29, y + 1, w - 30, WAVE_H - 2, player, () -> clip, InlineSound::message) {
			@Override
			protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
				ticksUnseen = 0;
				// let go while another screen covered the editor or the game hung
				if (!sound.equals(event)) show(sound);
				poll();
				play.setMessage(Component.literal(player.isPlaying() ? "⏸" : "▶"));
				super.extractWidgetRenderState(g, mouseX, mouseY, partialTick);
			}
		});
		add.accept(new TextLabel(x + 28, y + WAVE_H + 2, w - 28, 10, () -> Component.literal(player.error() != null ? "⚠ " + player.error()
			: clip == null ? "" : Waveform.time(player.position()) + " / " + Waveform.time(player.duration())), StudioColors.COL_MUTED));
	}

	private static void show(Identifier sound) {
		player.release();
		event = sound;
		clip = null;
		loading = null;
		error = null;
		playWhenLoaded = false;
		List<SoundClips.Variant> variants = sound == null ? List.of() : SoundClips.variants(sound);
		variant = variants.isEmpty() ? null : variants.getFirst();
		// decoding a whole piece of music takes a while, so only when it is played
		if (variant != null && !variant.stream()) loading = SoundClips.load(variant.file(), new AtomicLong());
	}

	private static void toggle() {
		if (clip != null) {
			player.toggle();
		} else if (variant != null) {
			playWhenLoaded = true;
			if (loading == null) loading = SoundClips.load(variant.file(), new AtomicLong());
		}
	}

	private static void poll() {
		if (loading == null || !loading.isDone()) return;
		var done = loading;
		loading = null;
		try {
			clip = done.join();
			player.load(clip);
			player.setPitch(variant.pitch());
			player.setVolume(variant.volume());
			if (playWhenLoaded) player.play();
		} catch (RuntimeException e) {
			error = "No audio file on this client";
		}
	}

	private static String message() {
		return error != null ? error : variant == null ? "No sound file" : loading != null ? "Loading…" : "Press ▶ to load";
	}
}
