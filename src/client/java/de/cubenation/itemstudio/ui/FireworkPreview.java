package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.component.FireworkExplosion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Plays the explosions of a rocket like the game does ({@code FireworkParticles}): one every two ticks, each spark slowed
 * down by the air and pulled down. The place of a spark is worked out from the time alone, so the bar below can jump
 * anywhere. Dragging the picture turns it. Keep one instance across {@code init()} and place it with {@link #place}.
 */
final class FireworkPreview extends AbstractWidget {
	private static final int BAR_H = 16, PLAY_W = 16;
	/** Blocks from the middle to the edge of the picture, and to the viewer. */
	private static final float VIEW = 7f, DISTANCE = 24f;
	/** The game draws no more sparks than this and leaves out more and more new ones from {@code FEWER_FROM} on. */
	private static final int MOST = 16384, FEWER_FROM = 12288;
	/** Height of the picture in blocks at most: sparks of a very fast rocket fly out of it. */
	private static final float MOST_HEIGHT = 36;
	private static final int PAUSE_AT_END = 10;
	private static final int MAX_AGE = 61;

	/** Way of a spark with speed 1 after n ticks (friction 0.91), and how far gravity (0.1) has pulled it. */
	private static final float[] WAY = new float[MAX_AGE + 2], FALL = new float[MAX_AGE + 2];

	static {
		float speed = 1, fallSpeed = 0;
		for (int i = 1; i < WAY.length; i++) {
			fallSpeed += 0.004f;
			WAY[i] = WAY[i - 1] + speed;
			FALL[i] = FALL[i - 1] + fallSpeed;
			speed *= 0.91f;
			fallSpeed *= 0.91f;
		}
	}

	private static final float[][] CREEPER = {{0, 0.2f}, {0.2f, 0.2f}, {0.2f, 0.6f}, {0.6f, 0.6f}, {0.6f, 0.2f}, {0.2f, 0.2f}, {0.2f, 0},
		{0.4f, 0}, {0.4f, -0.6f}, {0.2f, -0.6f}, {0.2f, -0.4f}, {0, -0.4f}};
	private static final float[][] STAR = {{0, 1}, {0.3455f, 0.309f}, {0.9511f, 0.309f}, {0.3796f, -0.1265f}, {0.6122f, -0.8041f}, {0, -0.3592f}};

	/** @param start tick it appears; @param age its age then (sparks of a trail start half old); @param fade -1 for none */
	private record Spark(float x, float y, float z, float vx, float vy, float vz, int start, int age, int life, float size, int color, int fade,
						 boolean trail, boolean twinkle) {
		int end() {
			return start + life - age + 1;
		}
	}

	private List<FireworkExplosion> explosions = List.of();
	private List<Spark> sparks = List.of();
	private int length = 1;
	/** Upward speed of the rocket when it explodes, in blocks per tick. */
	private float speed;
	/** What the picture shows, in blocks above the explosion. */
	private float top, bottom;
	/** Part of the sparks the game leaves out, because they are too many. */
	private float left;

	private float ticks;
	private boolean playing = true;
	private long lastFrame;
	private float yaw, pitch;
	/** What the mouse holds: 1 the picture, 2 the bar. */
	private int held;

	FireworkPreview() {
		super(0, 0, 0, 0, Component.literal("Preview of the explosion"));
	}

	FireworkPreview place(int x, int y, int w, int h) {
		setX(x);
		setY(y);
		setWidth(w);
		setHeight(h);
		return this;
	}

	/**
	 * What to play; call every frame, it only does something after a change.
	 *
	 * @param speed upward speed of the rocket when it explodes: the sparks of a burst take over half of it
	 */
	void show(List<FireworkExplosion> now, float speed) {
		if (now.equals(explosions) && speed == this.speed) return;
		explosions = List.copyOf(now);
		this.speed = speed;
		simulate();
		length = 1;
		top = 6.3f;
		bottom = -7.7f;
		for (Spark s : sparks) {
			length = Math.max(length, s.end());
			for (int n = 0; n <= s.life && s.age == 0; n += 6) {
				float y = s.vy * WAY[n] - FALL[n];
				top = Math.max(top, y + 0.7f);
				bottom = Math.min(bottom, y - 0.7f);
			}
		}
		top = Math.min(top, bottom + MOST_HEIGHT);
		ticks = Math.min(ticks, length);
		setTooltip(left < 0.005f ? null : Tooltip.create(Component.literal("Too many sparks at once: the game shows " + MOST
			+ " particles at most and leaves out " + Math.round(left * 100) + "% of the sparks of this rocket.")));
	}

	// ---------------------------------------------------------------- the sparks

	/** All sparks, tick by tick, because the game only takes new ones while there is room for them. */
	private void simulate() {
		List<Spark> out = new ArrayList<>(), trailing = new ArrayList<>(), fresh = new ArrayList<>();
		int[] ending = new int[explosions.size() * 2 + 200];
		Random random = new Random(0);
		int alive = 0, refused = 0;
		for (int tick = 0; tick < explosions.size() * 2 || !trailing.isEmpty(); tick++) {
			int now = tick;
			alive -= ending[tick];
			fresh.clear();
			trailing.removeIf(s -> now - s.start >= s.life / 2);
			for (Spark s : trailing) {
				int age = tick - s.start;
				if (age == 0 || (age + s.life) % 2 != 0) continue;
				int life = life(random);
				fresh.add(new Spark(s.vx * WAY[age], s.vy * WAY[age] - FALL[age], s.vz * WAY[age], 0, 0, 0, tick, life / 2, life, size(random),
					s.color, s.fade, false, s.twinkle));
			}
			if (tick % 2 == 0 && tick / 2 < explosions.size()) burst(fresh, explosions.get(tick / 2), tick, new Random(tick));
			for (Spark s : fresh) {
				float room = (MOST - alive) / (float) (MOST - FEWER_FROM);
				if (room <= 0 || room < 1 && random.nextFloat() >= room * room) {
					refused++;
					continue;
				}
				out.add(s);
				alive++;
				ending[s.end()]++;
				if (s.trail) trailing.add(s);
			}
		}
		sparks = out;
		left = refused == 0 ? 0 : refused / (float) (refused + out.size());
	}

	private void burst(List<Spark> out, FireworkExplosion e, int start, Random random) {
		switch (e.shape()) {
			case SMALL_BALL -> ball(out, e, start, random, 0.25, 2);
			case LARGE_BALL -> ball(out, e, start, random, 0.5, 4);
			case STAR -> shape(out, e, start, random, STAR, 0.34);
			case CREEPER -> shape(out, e, start, random, CREEPER, 0.034);
			case BURST -> {
				double dx = random.nextGaussian() * 0.05, dz = random.nextGaussian() * 0.05;
				for (int i = 0; i < 70; i++) {
					spark(out, e, start, random, random.nextGaussian() * 0.15 + dx, random.nextDouble() * 0.5 + speed * 0.5, random.nextGaussian() * 0.15 + dz);
				}
			}
		}
	}

	private static void ball(List<Spark> out, FireworkExplosion e, int start, Random random, double speed, int size) {
		for (int y = -size; y <= size; y++) {
			for (int x = -size; x <= size; x++) {
				for (int z = -size; z <= size; z++) {
					double vx = x + (random.nextDouble() - random.nextDouble()) * 0.5;
					double vy = y + (random.nextDouble() - random.nextDouble()) * 0.5;
					double vz = z + (random.nextDouble() - random.nextDouble()) * 0.5;
					double d = Math.sqrt(vx * vx + vy * vy + vz * vz) / speed + random.nextGaussian() * 0.05;
					spark(out, e, start, random, vx / d, vy / d, vz / d);
					// only the surface of the cube
					if (y != -size && y != size && x != -size && x != size) z += size * 2 - 1;
				}
			}
		}
	}

	/** The outline three times, turned a bit further each time. In game the first angle is random, here the middle one faces the viewer. */
	private static void shape(List<Spark> out, FireworkExplosion e, int start, Random random, float[][] outline, double turn) {
		spark(out, e, start, random, outline[0][0] * 0.5, outline[0][1] * 0.5, 0);
		for (int i = -1; i <= 1; i++) {
			double angle = i * Math.PI * turn;
			for (int p = 1; p < outline.length; p++) {
				for (double t = 0.25; t <= 1; t += 0.25) {
					double across = (outline[p - 1][0] + (outline[p][0] - outline[p - 1][0]) * t) * 0.5;
					double up = (outline[p - 1][1] + (outline[p][1] - outline[p - 1][1]) * t) * 0.5;
					for (int side = -1; side <= 1; side += 2) {
						spark(out, e, start, random, across * Math.cos(angle) * side, up, across * Math.sin(angle) * side);
					}
				}
			}
		}
	}

	private static void spark(List<Spark> out, FireworkExplosion e, int start, Random random, double vx, double vy, double vz) {
		int life = life(random);
		float size = size(random), colorPick = random.nextFloat(), fadePick = random.nextFloat();
		int color = e.colors().isEmpty() ? DyeColor.BLACK.getFireworkColor() : e.colors().getInt((int) (colorPick * e.colors().size()));
		int fade = e.fadeColors().isEmpty() ? -1 : e.fadeColors().getInt((int) (fadePick * e.fadeColors().size())) & 0xFFFFFF;
		out.add(new Spark(0, 0, 0, (float) vx, (float) vy, (float) vz, start, 0, life, size, color & 0xFFFFFF, fade, e.hasTrail(), e.hasTwinkle()));
	}

	private static int life(Random random) {
		return 48 + random.nextInt(12);
	}

	private static float size(Random random) {
		return 0.15f * (random.nextFloat() * 0.5f + 0.5f);
	}

	// ---------------------------------------------------------------- mouse

	private int barY() {
		return getY() + getHeight() - BAR_H;
	}

	private int trackX() {
		return getX() + PLAY_W + 6;
	}

	private int trackW() {
		return Math.max(10, getWidth() - PLAY_W - 6 - (timeInPicture() ? 2 : 62));
	}

	/** In a narrow preview the bar needs the room. */
	private boolean timeInPicture() {
		return getWidth() < 170;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		held = event.y() < barY() ? 1 : event.x() < trackX() - 3 ? 0 : 2;
		if (held == 0) {
			if (!playing && ticks >= length) ticks = 0;
			playing = !playing;
		} else if (held == 2) {
			seek(event.x());
		} else if (doubleClick) {
			yaw = pitch = 0;
		}
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double dx, double dy) {
		if (held == 2) seek(event.x());
		if (held == 1) {
			yaw += (float) dx * 0.015f;
			pitch = Math.clamp(pitch + (float) dy * 0.015f, -1.5f, 1.5f);
		}
	}

	private void seek(double mouseX) {
		playing = false;
		ticks = ColorMath.clamp01((float) (mouseX - trackX()) / trackW()) * length;
	}

	@Override
	public void playDownSound(net.minecraft.client.sounds.SoundManager soundManager) {
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		long now = System.nanoTime();
		if (playing) {
			// a long break (another screen was open) doesn't skip anything
			ticks += Math.min(0.1f, (now - lastFrame) / 1e9f) * 20;
			if (ticks > length + PAUSE_AT_END) ticks = 0;
		}
		lastFrame = now;

		int x = getX(), y = getY(), w = getWidth(), h = getHeight() - BAR_H - 2;
		g.fillGradient(x, y, x + w, y + h, 0xFF04060E, 0xFF121B36);
		float time = Math.min(ticks, length);
		g.guiRenderState.addGuiElement(picture(x + 1, y + 1, w - 2, h - 2, time));
		g.outline(x, y, w, h, COL_BORDER);
		if (left >= 0.005f) g.text(Minecraft.getInstance().font, "⚠ -" + Math.round(left * 100) + "%", x + 5, y + 5, COL_WARN);
		drawBar(g, mouseX, mouseY, time);
	}

	private void drawBar(GuiGraphicsExtractor g, int mouseX, int mouseY, float time) {
		var font = Minecraft.getInstance().font;
		int y = barY(), x = getX();
		boolean overBar = isHovered() && mouseY >= y, overPlay = overBar && mouseX < trackX() - 3;
		g.fill(x, y, x + PLAY_W, y + BAR_H, COL_BG_PANE);
		g.outline(x, y, PLAY_W, BAR_H, overPlay ? COL_ACCENT : COL_BORDER);
		if (playing) {
			g.fill(x + 5, y + 4, x + 7, y + 12, COL_TEXT);
			g.fill(x + 9, y + 4, x + 11, y + 12, COL_TEXT);
		} else {
			for (int i = 0; i < 4; i++) g.fill(x + 6 + i, y + 4 + i, x + 7 + i, y + 12 - i, COL_TEXT);
		}

		int tx = trackX(), tw = trackW(), at = tx + Math.round(time / length * tw);
		boolean overTrack = overBar && !overPlay || held == 2 && isFocused() && isHovered();
		g.fill(tx, y + 6, tx + tw, y + 10, COL_BORDER);
		g.fill(tx, y + 6, at, y + 10, COL_ACCENT);
		g.fill(at - 1, y + (overTrack ? 2 : 4), at + 2, y + (overTrack ? 14 : 12), 0xFFFFFFFF);
		String times = String.format(Locale.ROOT, "%.1f / %.1f s", time / 20, length / 20f);
		if (timeInPicture()) g.text(font, times, x + 5, y - 14, COL_MUTED);
		else g.text(font, times, tx + tw + 6, y + 4, COL_MUTED);
	}

	private Picture picture(int x, int y, int w, int h, float time) {
		TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES);
		TextureAtlasSprite[] sprites = new TextureAtlasSprite[8];
		for (int i = 0; i < 8; i++) sprites[i] = atlas.getSprite(Identifier.withDefaultNamespace("spark_" + (7 - i)));

		Quads quads = new Quads();
		float scale = Math.min(w / 2f / VIEW, h / (top - bottom)), midX = x + w / 2f, midY = y + h / 2f + (top + bottom) / 2 * scale;
		float cosY = (float) Math.cos(yaw), sinY = (float) Math.sin(yaw), cosP = (float) Math.cos(pitch), sinP = (float) Math.sin(pitch);
		int tick = (int) time;
		float part = time - tick;
		for (Spark s : sparks) {
			int n = tick - s.start, age = s.age + n;
			if (n < 0 || age > s.life) continue;
			if (s.twinkle && age >= s.life / 3 && (age + s.life) / 3 % 2 != 0) continue;
			float way = WAY[n] + (WAY[n + 1] - WAY[n]) * part, fall = FALL[n] + (FALL[n + 1] - FALL[n]) * part;
			float px = s.x + s.vx * way, py = s.y + s.vy * way - fall, pz = s.z + s.vz * way;
			float rx = px * cosY + pz * sinY, rz = pz * cosY - px * sinY;
			float ry = py * cosP - rz * sinP;
			rz = py * sinP + rz * cosP;
			float zoom = scale * DISTANCE / Math.max(4, DISTANCE - rz);

			int old = age - s.life / 2;
			float alpha = old > 0 ? 1 - (float) old / s.life : 0.99f;
			int color = old > 0 && s.fade >= 0 ? mix(s.color, s.fade, 1 - (float) Math.pow(0.8, old)) : s.color;
			quads.add(sprites[Math.min(7, age * 7 / s.life)], midX + rx * zoom, midY - ry * zoom, Math.max(1, s.size * zoom), (int) (alpha * 255) << 24 | color);
		}

		// the flash of each explosion, 4 ticks long
		TextureAtlasSprite flash = atlas.getSprite(Identifier.withDefaultNamespace("flash"));
		for (int i = 0; i < explosions.size(); i++) {
			float age = time - i * 2 - 1;
			if (age <= 0 || age >= 4) continue;
			var colors = explosions.get(i).colors();
			int color = colors.isEmpty() ? DyeColor.BLACK.getFireworkColor() : colors.getInt(0);
			quads.add(flash, midX, midY, 7.1f * scale * (float) Math.sin(age * 0.25 * Math.PI), (int) ((0.6f - age * 0.125f) * 255) << 24 | color & 0xFFFFFF);
		}
		return new Picture(quads.geometry(), quads.colors(), TextureSetup.singleTexture(atlas.getTextureView(), atlas.getSampler()), new ScreenRectangle(x, y, w, h));
	}

	private static int mix(int a, int b, float t) {
		int out = 0;
		for (int shift = 0; shift <= 16; shift += 8) {
			int from = a >> shift & 0xFF, to = b >> shift & 0xFF;
			out |= Math.round(from + (to - from) * t) << shift;
		}
		return out;
	}

	private static final class Quads {
		/** x0, y0, x1, y1, u0, v0, u1, v1 per quad */
		private float[] geometry = new float[1024 * 8];
		private int[] colors = new int[1024];
		private int size;

		void add(TextureAtlasSprite sprite, float x, float y, float half, int color) {
			if (size == colors.length) {
				geometry = Arrays.copyOf(geometry, geometry.length * 2);
				colors = Arrays.copyOf(colors, colors.length * 2);
			}
			float[] quad = {x - half, y - half, x + half, y + half, sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1()};
			System.arraycopy(quad, 0, geometry, size * 8, 8);
			colors[size++] = color;
		}

		float[] geometry() {
			return Arrays.copyOf(geometry, size * 8);
		}

		int[] colors() {
			return Arrays.copyOf(colors, size);
		}
	}

	/** All sparks as one element: one element each would be slow, the GUI compares every element with the others. */
	private record Picture(float[] quads, int[] colors, TextureSetup textureSetup, ScreenRectangle bounds) implements GuiElementRenderState {
		@Override
		public void buildVertices(VertexConsumer out) {
			for (int i = 0; i < colors.length; i++) {
				int q = i * 8;
				vertex(out, quads[q], quads[q + 1], quads[q + 4], quads[q + 5], colors[i]);
				vertex(out, quads[q], quads[q + 3], quads[q + 4], quads[q + 7], colors[i]);
				vertex(out, quads[q + 2], quads[q + 3], quads[q + 6], quads[q + 7], colors[i]);
				vertex(out, quads[q + 2], quads[q + 1], quads[q + 6], quads[q + 5], colors[i]);
			}
		}

		private static void vertex(VertexConsumer out, float x, float y, float u, float v, int color) {
			out.addVertex(x, y, 0).setUv(u, v).setColor(color);
		}

		@Override
		public RenderPipeline pipeline() {
			return RenderPipelines.GUI_TEXTURED;
		}

		@Override
		public ScreenRectangle scissorArea() {
			return bounds;
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
