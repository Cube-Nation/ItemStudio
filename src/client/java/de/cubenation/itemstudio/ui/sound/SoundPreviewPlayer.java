package de.cubenation.itemstudio.ui.sound;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

import java.nio.ShortBuffer;

/**
 * Plays a decoded clip directly through OpenAL (the game's sound engine can only start sounds from the beginning),
 * so the Sound Studio can start anywhere, pause and seek. The source is not positioned in the world. Uses the
 * context the game made current; everything here runs on the render thread.
 */
public final class SoundPreviewPlayer {
	private int source;
	private int buffer;
	private SoundClips.Clip clip;
	private boolean playing;
	/** Position in seconds of the clip while not playing. */
	private double pos;
	private float pitch = 1f;
	private float volume = 1f;
	private String error;

	public void load(SoundClips.Clip c) {
		release();
		clip = c;
		pos = 0;
		if (c == null) return;
		try {
			buffer = AL10.alGenBuffers();
			ShortBuffer sb = BufferUtils.createShortBuffer(c.pcm.length);
			sb.put(c.pcm).flip();
			AL10.alBufferData(buffer, c.channels == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16, sb, c.sampleRate);
			source = AL10.alGenSources();
			AL10.alSourcei(source, AL10.AL_BUFFER, buffer);
			AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
			AL10.alSource3f(source, AL10.AL_POSITION, 0, 0, 0);
			AL10.alSourcef(source, AL10.AL_ROLLOFF_FACTOR, 0);
			applyParams();
			error = AL10.alGetError() == AL10.AL_NO_ERROR ? null : "OpenAL refused the clip";
		} catch (Throwable t) {
			error = "Preview not available: " + t.getMessage();
			source = 0;
			buffer = 0;
		}
	}

	public String error() {
		return error;
	}

	public boolean ready() {
		return source != 0 && clip != null;
	}

	public double duration() {
		return clip == null ? 0 : clip.seconds();
	}

	public boolean isPlaying() {
		if (playing && ready() && AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) == AL10.AL_STOPPED) {
			playing = false;
			pos = duration();
		}
		return playing;
	}

	/** Current position in seconds (of the clip, not of real time: pitch changes the speed). */
	public double position() {
		if (isPlaying()) return AL10.alGetSourcef(source, AL11.AL_SEC_OFFSET);
		return pos;
	}

	public void play() {
		if (!ready()) return;
		if (pos >= duration() - 0.01) pos = 0;
		AL10.alSourceStop(source);
		AL10.alSourceRewind(source);
		applyParams();
		AL10.alSourcef(source, AL11.AL_SEC_OFFSET, (float) pos);
		AL10.alSourcePlay(source);
		playing = true;
	}

	public void pause() {
		if (!ready()) return;
		pos = position();
		AL10.alSourcePause(source);
		playing = false;
	}

	public void toggle() {
		if (isPlaying()) pause();
		else play();
	}

	public void seek(double seconds) {
		double s = Math.max(0, Math.min(duration(), seconds));
		if (isPlaying()) {
			if (s >= duration() - 0.01) {
				pause();
				pos = duration();
			} else {
				AL10.alSourcef(source, AL11.AL_SEC_OFFSET, (float) s);
			}
		} else {
			pos = s;
		}
	}

	public void setPitch(float p) {
		pitch = p;
		if (ready()) applyParams();
	}

	/** Volume of the sound itself (from sounds.json); the game's master volume is applied on top. */
	public void setVolume(float v) {
		volume = v;
		if (ready()) applyParams();
	}

	private void applyParams() {
		float master = Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER);
		AL10.alSourcef(source, AL10.AL_PITCH, Math.max(0.5f, Math.min(2f, pitch)));
		AL10.alSourcef(source, AL10.AL_GAIN, Math.max(0f, Math.min(1f, volume * master)));
	}

	public void release() {
		try {
			if (source != 0) {
				AL10.alSourceStop(source);
				AL10.alDeleteSources(source);
			}
			if (buffer != 0) AL10.alDeleteBuffers(buffer);
		} catch (Throwable ignored) {
		}
		source = 0;
		buffer = 0;
		playing = false;
	}
}
