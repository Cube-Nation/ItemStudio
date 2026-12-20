package de.cubenation.itemstudio.ui.sound;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.StyledButton;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Sound picker with a preview: every sound (registry and resource packs) on the left; on the right the files the
 * chosen sound plays (variants), each with its waveform and length. Click or drag in the waveform to jump, play from
 * anywhere, step back and forth, and try a different pitch.
 * <p>
 * Keys (while not typing): Space = play/pause, ← / → = 1 s (Shift: 5 s), Home = start.
 */
public class SoundStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_ACCENT = 0xFF38BDF8;
	private static final int COL_GREEN = 0xFF22C55E;

	private final Screen parent;
	private final List<RegistrySearchList.Entry> entries;
	private final boolean allowCustomId;
	private final Consumer<RegistrySearchList.Entry> onPick;

	private RegistrySearchList.Entry current;
	private List<SoundClips.Variant> variants = List.of();
	private int variant;
	private String subtitle;
	private CompletableFuture<SoundClips.Clip> loading;
	private final AtomicLong progress = new AtomicLong();
	private SoundClips.Clip clip;
	private String loadError;
	private boolean autoPlay;
	private float pitch = 1f;
	private final SoundPreviewPlayer player = new SoundPreviewPlayer();

	private String query = "";
	private double listScroll;
	private int panelX, panelY, panelW, panelH, leftX, leftW, rightX, rightW, contentY, contentH;
	private StyledButton playBtn;
	private Waveform wave;

	public static void open(String title, List<RegistrySearchList.Entry> entries, String selectedId, boolean allowCustomId,
							Consumer<RegistrySearchList.Entry> onPick) {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(new SoundStudioScreen(mc.gui.screen(), title, entries, selectedId, allowCustomId, onPick));
	}

	private SoundStudioScreen(Screen parent, String title, List<RegistrySearchList.Entry> given, String selectedId,
							  boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
		super(Component.literal("Sound Studio" + (title == null || title.isBlank() ? "" : " · " + title)));
		this.parent = parent;
		this.allowCustomId = allowCustomId;
		this.onPick = onPick;
		// the given options, plus sounds only resource packs define
		List<RegistrySearchList.Entry> all = new ArrayList<>(given);
		Set<String> ids = new HashSet<>();
		for (var e : given) ids.add(e.id());
		List<Identifier> extra = new ArrayList<>(Minecraft.getInstance().getSoundManager().getAvailableSounds());
		extra.sort(null);
		for (Identifier id : extra) {
			if (ids.add(id.toString())) all.add(RegistrySearchList.Entry.of(id.toString(), id.getPath() + "  (resource pack)"));
		}
		this.entries = all;
		for (var e : all) {
			if (e.id().equals(selectedId)) {
				select(e, false);
				break;
			}
		}
	}

	// ---------------------------------------------------------------- model

	private static Identifier soundId(RegistrySearchList.Entry e) {
		if (e == null) return null;
		return Identifier.tryParse(e.id().contains(":") ? e.id() : "minecraft:" + e.id());
	}

	private void select(RegistrySearchList.Entry e, boolean play) {
		current = e;
		Identifier id = soundId(e);
		variants = id == null ? List.of() : SoundClips.variants(id);
		subtitle = id == null ? null : SoundClips.subtitle(id);
		variant = 0;
		loadVariant(play);
	}

	private void loadVariant(boolean play) {
		player.release();
		clip = null;
		loadError = null;
		loading = null;
		autoPlay = play;
		if (variant < 0 || variant >= variants.size()) return;
		progress.set(0);
		loading = SoundClips.load(variants.get(variant).file(), progress);
	}

	private void playVariant(int index) {
		variant = index;
		loadVariant(true);
		this.init();
	}

	/** Called every frame: takes over a finished decode. */
	private void pollLoading() {
		if (loading == null || !loading.isDone()) return;
		var f = loading;
		loading = null;
		try {
			clip = f.join();
			player.load(clip);
			player.setPitch(pitch * variants.get(variant).pitch());
			player.setVolume(variants.get(variant).volume());
			if (autoPlay) player.play();
		} catch (RuntimeException ex) {
			Throwable c = ex.getCause() != null ? ex.getCause() : ex;
			loadError = c.getMessage() != null && c.getMessage().startsWith("No audio file")
				? "No audio file on this client (a sound from a server resource pack?)" : "Can't decode: " + c.getMessage();
		}
	}

	// ---------------------------------------------------------------- layout

	@Override
	protected void init() {
		this.clearWidgets();
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;
		contentY = panelY + 34;
		contentH = panelH - 42;
		leftX = panelX + 8;
		leftW = Math.max(150, Math.min(240, (int) (panelW * 0.34)));
		rightX = leftX + leftW + 8;
		rightW = panelX + panelW - rightX - 8;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose));
		StyledButton use = new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Use sound"), () -> {
			if (current != null) pick(current);
		}, COL_GREEN).withTooltipText("Use the selected sound");
		use.active = current != null;
		this.addRenderableWidget(use);

		// left: search + list
		RegistrySearchList.SearchEditBox search = new RegistrySearchList.SearchEditBox(this.font, leftX, contentY, leftW, 18, Component.literal("Search"));
		search.setMaxLength(256);
		search.setHint(Component.literal("Search sounds…").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
		search.setValue(query);
		int listY = contentY + 22;
		int listH = contentH - 22 - (allowCustomId ? 22 : 0);
		RegistrySearchList list = new RegistrySearchList(this.font, leftX, listY, leftW, listH, entries, e -> {
			select(e, true);
			this.init();
		}).withSelectedId(current == null ? "" : current.id()).withScrollY(listScroll);
		search.linkList(list);
		list.setFilter(query);
		search.setResponder(q -> {
			query = q;
			list.setFilter(q.trim());
		});
		this.addRenderableWidget(search);
		this.addRenderableWidget(list);
		this.list = list;
		if (allowCustomId) {
			this.addRenderableWidget(new StyledButton(leftX, listY + listH + 4, leftW, 18, Component.literal("Use typed ID"), () -> {
				String q = query.trim();
				Identifier id = Identifier.tryParse(q.contains(":") ? q : "minecraft:" + q);
				if (id != null && !q.isEmpty()) {
					select(RegistrySearchList.Entry.of(id.toString(), id.toString()), true);
					this.init();
				}
			}, COL_GREEN).withTooltipText("Preview and use exactly what you typed (e.g. a sound from a resource pack)"));
		}

		// right: variants, waveform, transport
		int y = contentY + 30;
		wave = null;
		playBtn = null;
		if (current == null) return;
		if (variants.size() > 1) {
			int bw = 22, navW = 14;
			int vx = rightX + 62;
			int perPage = Math.max(1, (rightW - 70) / (bw + 2));
			boolean paged = variants.size() > perPage;
			if (paged) perPage = Math.max(1, (rightW - 70 - (navW + 2) * 2) / (bw + 2));
			int first = variant / perPage * perPage;
			int end = Math.min(variants.size(), first + perPage);
			if (paged) {
				int prev = first - perPage;
				StyledButton back = new StyledButton(vx, y, navW, 16, Component.literal("<"), () -> playVariant(prev)).withTooltipText("Previous variants");
				back.active = prev >= 0;
				this.addRenderableWidget(back);
				vx += navW + 2;
			}
			for (int i = first; i < end; i++) {
				int idx = i;
				this.addRenderableWidget(new StyledButton(vx, y, bw, 16, Component.literal(String.valueOf(i + 1)), () -> playVariant(idx))
					.setHighlighted(i == variant).withTooltipText(variants.get(i).file().getPath()));
				vx += bw + 2;
			}
			if (paged) {
				StyledButton next = new StyledButton(vx, y, navW, 16, Component.literal(">"), () -> playVariant(end)).withTooltipText("More variants");
				next.active = end < variants.size();
				this.addRenderableWidget(next);
			}
			y += 20;
		}
		y += 12;
		int waveH = Math.max(50, Math.min(110, contentH - (y - contentY) - 80));
		wave = new Waveform(rightX, y, rightW, waveH);
		this.addRenderableWidget(wave);
		y += waveH + 16;

		// Narrow windows: smaller transport buttons, so the pitch field fits beside them
		boolean narrow = rightW < 230;
		int startW = narrow ? 20 : 24, stepW = narrow ? 24 : 34, playW = narrow ? 28 : 40;
		int bx = rightX;
		this.addRenderableWidget(new StyledButton(bx, y, startW, 18, Component.literal("⏮"), () -> player.seek(0)).withTooltipText("To the start (Home)"));
		bx += startW + 2;
		this.addRenderableWidget(new StyledButton(bx, y, stepW, 18, Component.literal(narrow ? "-1" : "-1 s"), () -> player.seek(player.position() - 1))
			.withTooltipText("Back 1 second (←, Shift: 5 s)"));
		bx += stepW + 2;
		playBtn = new StyledButton(bx, y, playW, 18, Component.literal("▶"), player::toggle, COL_ACCENT).withTooltipText("Play / pause (Space)");
		this.addRenderableWidget(playBtn);
		bx += playW + 2;
		this.addRenderableWidget(new StyledButton(bx, y, stepW, 18, Component.literal(narrow ? "+1" : "+1 s"), () -> player.seek(player.position() + 1))
			.withTooltipText("Forward 1 second (→, Shift: 5 s)"));
		bx += stepW + 6;
		FormBuilder form = new FormBuilder(this.font, this::addRenderableWidget, bx, y, Math.min(170, rightX + rightW - bx), 40);
		form.number("Pitch", "Preview only: plays faster and higher (2) or slower and deeper (0.5), like a pitch in sounds.json "
			+ "or a /playsound pitch. The item stores just the sound id.", pitch, 0.5, 2, 0.05, false, v -> {
			pitch = (float) v;
			if (variant < variants.size()) player.setPitch(pitch * variants.get(variant).pitch());
		});
	}

	private RegistrySearchList list;

	private void pick(RegistrySearchList.Entry e) {
		if (onPick != null) onPick.accept(e);
		onClose();
	}

	@Override
	public void removed() {
		player.release();
		super.removed();
	}

	@Override
	public void onClose() {
		player.release();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean keyPressed(KeyEvent event) {
		boolean typing = this.getFocused() instanceof EditBox;
		if (!typing && player.ready()) {
			double step = event.hasShiftDown() ? 5 : 1;
			switch (event.key()) {
				case InputConstants.KEY_SPACE -> {
					player.toggle();
					return true;
				}
				case InputConstants.KEY_LEFT -> {
					player.seek(player.position() - step);
					return true;
				}
				case InputConstants.KEY_RIGHT -> {
					player.seek(player.position() + step);
					return true;
				}
				case InputConstants.KEY_HOME -> {
					player.seek(0);
					return true;
				}
				default -> {
				}
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		boolean r = super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
		if (list != null) listScroll = list.getScrollY();
		return r;
	}

	// ---------------------------------------------------------------- rendering

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		pollLoading();
		if (list != null) listScroll = list.getScrollY();
		if (playBtn != null) playBtn.setMessage(Component.literal(player.isPlaying() ? "⏸" : "▶"));
		g.fill(0, 0, this.width, this.height, 0x88000000);
		g.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG_OUTER);
		g.outline(panelX, panelY, panelW, panelH, COL_BORDER);
		g.text(this.font, this.title, panelX + 10, panelY + 13, COL_TEXT);
		g.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		int rightH = contentH;
		g.fill(rightX - 4, contentY - 2, rightX + rightW + 4, contentY + rightH, COL_BG_PANE);
		g.outline(rightX - 4, contentY - 2, rightW + 8, rightH + 2, COL_BORDER);

		if (current == null) {
			g.text(this.font, "Pick a sound on the left to see and hear it.", rightX + 4, contentY + 6, COL_MUTED);
		} else {
			g.text(this.font, FormBuilder.cut(this.font, Choices.pretty(Choices.shortId(current.id())), rightW - 8), rightX + 4, contentY + 2, COL_TEXT);
			String sub = current.id() + (subtitle != null ? "  ·  “" + subtitle + "”" : "");
			g.text(this.font, FormBuilder.cut(this.font, sub, rightW - 8), rightX + 4, contentY + 14, COL_MUTED);
			int vy = contentY + 30;
			if (variants.size() > 1) {
				g.text(this.font, "Variant", rightX + 4, vy + 4, FormBuilder.COL_LABEL);
				vy += 20;
			}
			if (variants.isEmpty()) {
				g.text(this.font, "No sound file behind this id (silent, or unknown to this client).", rightX + 4, vy + 2, COL_MUTED);
			} else if (variant < variants.size()) {
				SoundClips.Variant v = variants.get(variant);
				String info = v.file().getPath().replaceFirst("^sounds/", "") + (variants.size() > 1 ? "  ·  " + (variant + 1) + "/" + variants.size() + ", weight " + v.weight() : "")
					+ (v.volume() != 1f ? "  ·  vol " + fmt(v.volume()) : "") + (v.pitch() != 1f ? "  ·  pitch " + fmt(v.pitch()) : "");
				g.text(this.font, FormBuilder.cut(this.font, info, rightW - 8), rightX + 4, vy + 1, COL_MUTED);
			}
		}
		super.extractRenderState(g, mouseX, mouseY, partialTick);
		if (wave != null) {
			String status = loadError != null ? "⚠ " + loadError
				: loading != null ? "Decoding… " + fmt(progress.get() / 44100.0) + " s"
				: player.error() != null ? "⚠ " + player.error()
				: clip == null ? ""
				: time(player.position()) + " / " + time(player.duration())
				+ (pitch != 1f ? "  ·  at pitch " + fmt(pitch) + ": " + time(player.duration() / pitch) : "")
				+ (clip.channels == 1 ? "  ·  mono" : "  ·  stereo") + "  ·  " + clip.sampleRate + " Hz";
			g.text(this.font, FormBuilder.cut(this.font, status, rightW - 8), rightX + 4, wave.getY() + wave.getHeight() + 4, loadError != null ? 0xFFFBBF24 : COL_MUTED);
		}
	}

	private static String fmt(double d) {
		return String.format(Locale.ROOT, d == Math.floor(d) ? "%.0f" : "%.2f", d).replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	private static String time(double s) {
		int m = (int) (s / 60);
		double r = s - m * 60;
		return m > 0 ? String.format(Locale.ROOT, "%d:%04.1f", m, r) : String.format(Locale.ROOT, "%.1f s", r);
	}

	// ---------------------------------------------------------------- waveform

	/** Peaks of the clip, played part highlighted, playhead; click or drag to jump. */
	private final class Waveform extends AbstractWidget {
		Waveform(int x, int y, int w, int h) {
			super(x, y, w, h, Component.literal("Waveform"));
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
			int x = getX(), y = getY(), w = getWidth(), h = getHeight();
			g.fill(x, y, x + w, y + h, 0xFF0B1120);
			g.outline(x - 1, y - 1, w + 2, h + 2, COL_BORDER);
			int mid = y + h / 2;
			g.fill(x, mid, x + w, mid + 1, 0xFF1E293B);
			if (clip == null) {
				String msg = loading != null ? "Decoding…" : loadError != null ? "No waveform" : "";
				g.centeredText(SoundStudioScreen.this.font, msg, x + w / 2, mid - 4, COL_MUTED);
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
				int tw = SoundStudioScreen.this.font.width(t);
				int lx = Math.min(x + w - tw - 2, hx + 3);
				g.fill(lx - 1, y + 1, lx + tw + 1, y + 11, 0xCC000000);
				g.text(SoundStudioScreen.this.font, t, lx, y + 2, COL_TEXT);
			}
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
		}
	}
}
