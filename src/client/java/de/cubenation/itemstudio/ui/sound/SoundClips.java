package de.cubenation.itemstudio.ui.sound;

import de.cubenation.itemstudio.mixin.WeighedSoundEventsAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.client.sounds.Weighted;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Sound files behind a sound event, decoded to 16-bit PCM for the Sound Studio (waveform, length, preview).
 * Decoding runs off-thread; decoded clips are cached (a few short ones, or one long piece of music).
 */
public final class SoundClips {
	/** One sound file of an event, with the volume/pitch/weight from sounds.json. */
	public record Variant(Identifier file, float volume, float pitch, int weight, boolean stream) {
	}

	/** Decoded audio. {@code pcm} is interleaved 16-bit; {@code peaks} holds |max| per 1/200 s (0 – 1). */
	public static final class Clip {
		public final short[] pcm;
		public final int channels;
		public final int sampleRate;
		public final float[] peaks;

		Clip(short[] pcm, int channels, int sampleRate) {
			this.pcm = pcm;
			this.channels = channels;
			this.sampleRate = sampleRate;
			int frames = pcm.length / Math.max(1, channels);
			int perPeak = Math.max(1, sampleRate / PEAKS_PER_SECOND);
			this.peaks = new float[(frames + perPeak - 1) / perPeak];
			for (int f = 0; f < frames; f++) {
				int m = 0;
				for (int c = 0; c < channels; c++) m = Math.max(m, Math.abs(pcm[f * channels + c]));
				int p = f / perPeak;
				peaks[p] = Math.max(peaks[p], m / 32768f);
			}
		}

		public double seconds() {
			return pcm.length / (double) Math.max(1, channels) / Math.max(1, sampleRate);
		}
	}

	public static final int PEAKS_PER_SECOND = 200;
	private static final long CACHE_SAMPLES = 40_000_000L;

	private static final Map<Identifier, CompletableFuture<Clip>> CACHE = new LinkedHashMap<>(16, 0.75f, true);

	private SoundClips() {
	}

	/** Every file a sound event can play (nested event references resolved), in sounds.json order. */
	public static List<Variant> variants(Identifier soundEvent) {
		List<Variant> out = new ArrayList<>();
		collect(soundEvent, out, 0);
		return out;
	}

	/** Subtitle of the event, or null. */
	public static String subtitle(Identifier soundEvent) {
		WeighedSoundEvents ev = Minecraft.getInstance().getSoundManager().getSoundEvent(soundEvent);
		return ev == null || ev.getSubtitle() == null ? null : ev.getSubtitle().getString();
	}

	private static void collect(Identifier id, List<Variant> out, int depth) {
		if (depth > 8) return;
		WeighedSoundEvents ev = Minecraft.getInstance().getSoundManager().getSoundEvent(id);
		if (ev == null) return;
		RandomSource rnd = RandomSource.create(0);
		for (Weighted<Sound> w : ((WeighedSoundEventsAccessor) ev).itemstudio$getList()) {
			if (w instanceof Sound s) {
				if (s.getType() == Sound.Type.SOUND_EVENT) {
					collect(s.getLocation(), out, depth + 1);
				} else {
					out.add(new Variant(s.getPath(), s.getVolume().sample(rnd), s.getPitch().sample(rnd), s.getWeight(), s.shouldStream()));
				}
			} else {
				// a reference to another event is wrapped in an anonymous Weighted: sample it to find its files
				java.util.Set<Identifier> seen = new java.util.HashSet<>();
				for (int seed = 0; seed < 24; seed++) {
					Object picked = w.getSound(RandomSource.create(seed));
					if (picked instanceof Sound s && s.getType() == Sound.Type.FILE && seen.add(s.getPath())) {
						out.add(new Variant(s.getPath(), s.getVolume().sample(rnd), s.getPitch().sample(rnd), s.getWeight(), s.shouldStream()));
					}
				}
			}
		}
	}

	/**
	 * Decodes a sound file (async). {@code progress} receives the decoded length in frames while decoding.
	 * The future fails if the file is missing (e.g. a sound only a server resource pack has).
	 */
	public static synchronized CompletableFuture<Clip> load(Identifier file, AtomicLong progress) {
		CompletableFuture<Clip> f = CACHE.get(file);
		if (f != null && !f.isCompletedExceptionally()) return f;
		f = CompletableFuture.supplyAsync(() -> decode(file, progress), Util.nonCriticalIoPool());
		CACHE.put(file, f);
		f.thenRun(SoundClips::trim);
		return f;
	}

	private static synchronized void trim() {
		long total = 0;
		List<Identifier> keys = new ArrayList<>(CACHE.keySet());
		// newest last (access order): keep from the newest backwards while under the budget
		for (int i = keys.size() - 1; i >= 0; i--) {
			CompletableFuture<Clip> f = CACHE.get(keys.get(i));
			Clip c = f != null && f.isDone() && !f.isCompletedExceptionally() ? f.getNow(null) : null;
			long size = c == null ? 0 : c.pcm.length;
			if (total + size > CACHE_SAMPLES && i < keys.size() - 1) CACHE.remove(keys.get(i));
			else total += size;
		}
	}

	private static Clip decode(Identifier file, AtomicLong progress) {
		var resource = Minecraft.getInstance().getResourceManager().getResource(file)
			.orElseThrow(() -> new IllegalStateException("No audio file on this client: " + file));
		try (InputStream in = resource.open(); JOrbisAudioStream ogg = new JOrbisAudioStream(in)) {
			var format = ogg.getFormat();
			int channels = format.getChannels();
			int rate = (int) format.getSampleRate();
			ShortBuf buf = new ShortBuf();
			while (ogg.readChunk(v -> buf.add((short) Math.round(Math.max(-1f, Math.min(1f, v)) * 32767f)))) {
				if (progress != null) progress.set(buf.size / Math.max(1, channels));
			}
			return new Clip(buf.toArray(), channels, rate);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private static final class ShortBuf {
		short[] data = new short[1 << 16];
		int size;

		void add(short v) {
			if (size == data.length) data = java.util.Arrays.copyOf(data, data.length * 2);
			data[size++] = v;
		}

		short[] toArray() {
			return java.util.Arrays.copyOf(data, size);
		}
	}
}
