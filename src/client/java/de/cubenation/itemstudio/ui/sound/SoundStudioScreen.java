package de.cubenation.itemstudio.ui.sound;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.Sounds;
import de.cubenation.itemstudio.ui.StudioScreen;
import de.cubenation.itemstudio.ui.StyledButton;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Sound picker with a preview: every sound (registry and resource packs) on the left; on the right the files the
 * chosen sound plays (variants), each with its waveform and length. Click or drag in the waveform to jump, play from
 * anywhere, step back and forth, and try a different pitch.
 * <p>
 * Keys (while not typing): Space = play/pause, ← / → = 1 s (Shift: 5 s), Home = start.
 */
public class SoundStudioScreen extends StudioScreen {
	private final List<RegistrySearchList.Entry> entries;
	/** Sound of each option if the options are not sounds themselves (goat horns, music discs), else null. */
	private final Map<String, Identifier> sounds;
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
	/** In blocks; null = the normal one. Only offered where it does something. */
	private Float range;
	private final boolean ranged;
	/** No room for the line below the pitch. */
	private boolean pitchNote;
	private final SoundPreviewPlayer player = new SoundPreviewPlayer();

	private String query = "";
	private double listScroll;
	private StyledButton playBtn;
	private Waveform wave;

	public static void open(String title, List<RegistrySearchList.Entry> entries, String selectedId, boolean allowCustomId,
							Consumer<RegistrySearchList.Entry> onPick) {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(new SoundStudioScreen(mc.gui.screen(), title, entries, selectedId, allowCustomId, onPick));
	}

	private SoundStudioScreen(Screen parent, String title, List<RegistrySearchList.Entry> given, String selectedId,
							  boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
		super(parent, Component.literal("Sound Studio" + (title == null || title.isBlank() ? "" : " · " + title)));
		this.allowCustomId = allowCustomId;
		this.onPick = onPick;
		this.sounds = given instanceof Choices.SoundList list ? list.sounds() : null;
		this.range = Sounds.range(selectedId);
		this.ranged = range != null || given instanceof Choices.SoundList list && list.ranged;
		String selected = Sounds.plain(selectedId);
		// the given options, plus sounds only resource packs define
		List<RegistrySearchList.Entry> all = new ArrayList<>(given);
		Set<String> ids = new HashSet<>();
		for (var e : given) ids.add(e.id());
		List<Identifier> extra = sounds != null ? new ArrayList<>() : new ArrayList<>(Minecraft.getInstance().getSoundManager().getAvailableSounds());
		extra.sort(null);
		for (Identifier id : extra) {
			if (ids.add(id.toString())) all.add(RegistrySearchList.Entry.of(id.toString(), id.getPath() + "  (resource pack)"));
		}
		// a sound of a pack that isn't loaded
		if (sounds == null && selected.contains(":") && !ids.contains(selected)) all.add(RegistrySearchList.Entry.of(selected, Choices.shortId(selected) + "  (not loaded)"));
		this.entries = all;
		for (var e : all) {
			if (e.id().equals(selected)) {
				select(e, false);
				break;
			}
		}
	}

	// ---------------------------------------------------------------- model

	private Identifier soundId(RegistrySearchList.Entry e) {
		if (e == null) return null;
		if (sounds != null) return sounds.get(e.id());
		return Identifier.tryParse(e.id().contains(":") ? e.id() : "minecraft:" + e.id());
	}

	private void select(RegistrySearchList.Entry e, boolean play) {
		current = e;
		Identifier id = soundId(e);
		variants = id == null ? List.of() : SoundClips.variants(id);
		subtitle = id == null || sounds != null ? null : SoundClips.subtitle(id); // the same for every goat horn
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
		layoutPanel();
		splitColumns(share(0.34, 150, 240));

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose));
		StyledButton use = new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal(sounds != null ? "Use" : "Use sound"), () -> {
			if (current != null) pick(current);
		}, COL_GREEN).withTooltipText(sounds != null ? "Use the selected option" : "Use the selected sound");
		use.active = current != null;
		this.addRenderableWidget(use);

		// left: search + list
		RegistrySearchList.SearchEditBox search = new RegistrySearchList.SearchEditBox(this.font, leftX, contentY, leftW, 18, Component.literal("Search"));
		search.setMaxLength(256);
		de.cubenation.itemstudio.ui.FormBuilder.hint(search, sounds != null ? "Search…" : "Search sounds…");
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
		int room = contentH - (y - contentY) - (ranged ? 86 : 80);
		pitchNote = !ranged || room >= 36;
		int waveH = Math.max(ranged ? 36 : 50, Math.min(110, pitchNote ? room : room + 14));
		wave = new Waveform(rightX, y, rightW, waveH, player, () -> clip, () -> loading != null ? "Decoding…" : loadError != null ? "No waveform" : "");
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
		form.number("Pitch", "Plays faster and higher (2) or slower and deeper (0.5), the same as the pitch of /playsound or in sounds.json.", pitch, 0.5, 2, 0.05, false, v -> {
			pitch = (float) v;
			if (variant < variants.size()) player.setPitch(pitch * variants.get(variant).pitch());
		});
		if (ranged && current.id().contains(":")) {
			FormBuilder below = new FormBuilder(this.font, this::addRenderableWidget, rightX + 4, y + (pitchNote ? 47 : 34), 230, 90); // wide enough for one row
			EditBox[] box = {null};
			box[0] = below.text("Range (blocks)", "Only players within this distance hear the sound. Empty = normal (16 blocks).\nA larger range doesn't make it louder: most sounds fade out within 16 blocks. "
				+ "It only helps for stereo sounds and those that reach further by themselves.", range == null ? "" : FormBuilder.fmt(range, false), "normal", 8, t -> {
				Float parsed = Sounds.parseRange(t);
				boolean ok = parsed != null || t.isBlank();
				if (box[0] != null) box[0].setTextColor(ok ? 0xFFE0E0E0 : COL_ERROR);
				if (ok) range = parsed;
			});
			box[0].setWidth(Math.min(110, rightW - 8 - 96));
		}
	}

	private RegistrySearchList list;

	private void pick(RegistrySearchList.Entry e) {
		// "None" has no range
		if (range != null && e.id().contains(":")) {
			e = new RegistrySearchList.Entry(Sounds.withRange(e.id(), range), e.displayName(), e.icon(), e.colorDot(), e.searchBlob(), e.note());
		}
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
		super.onClose();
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
		super.extractRenderState(g, mouseX, mouseY, partialTick);
	}

	/** Only the right side has a background, a bit larger than its content. */
	@Override
	protected void drawColumns(GuiGraphicsExtractor g) {
		drawPanel(g, rightX - 4, contentY - 2, rightW + 8, contentH + 2, COL_BG_PANE);
	}

	@Override
	protected void renderBehind(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		if (current == null) {
			g.text(this.font, (sounds != null ? "Pick an entry" : "Pick a sound") + " on the left to see and hear it.", rightX + 4, contentY + 6, COL_MUTED);
		} else {
			g.text(this.font, FormBuilder.cut(this.font, sounds != null ? current.displayName() : Choices.pretty(Choices.shortId(current.id())), rightW - 8), rightX + 4, contentY + 2, COL_TEXT);
			String sub = current.id() + (subtitle != null ? "  ·  “" + subtitle + "”" : "");
			g.text(this.font, FormBuilder.cut(this.font, sub, rightW - 8), rightX + 4, contentY + 14, COL_MUTED);
			int vy = contentY + 30;
			if (variants.size() > 1) {
				g.text(this.font, "Variant", rightX + 4, vy + 4, COL_LABEL);
				vy += 20;
			}
			if (variants.isEmpty()) {
				g.text(this.font, "No sound file behind this id (silent, or unknown to this client).", rightX + 4, vy + 2, COL_MUTED);
			} else if (variant < variants.size()) {
				SoundClips.Variant v = variants.get(variant);
				String info = v.file().getPath().replaceFirst("^sounds/", "") + (variants.size() > 1 ? "  ·  " + (variant + 1) + "/" + variants.size() + ", " + Math.round(100f * v.weight() / Math.max(1, variants.stream().mapToInt(SoundClips.Variant::weight).sum())) + " % chance" : "")
					+ (v.volume() != 1f ? "  ·  volume " + fmt(v.volume()) : "") + (v.pitch() != 1f ? "  ·  pitch " + fmt(v.pitch()) : "");
				g.text(this.font, FormBuilder.cut(this.font, info, rightW - 8), rightX + 4, vy + 1, COL_MUTED);
			}
		}
	}

	@Override
	protected void renderAbove(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		if (wave != null) {
			String status = loadError != null ? "⚠ " + loadError
				: loading != null ? "Decoding… " + fmt(progress.get() / 44100.0) + " s"
				: player.error() != null ? "⚠ " + player.error()
				: clip == null ? ""
				: Waveform.time(player.position()) + " / " + Waveform.time(player.duration())
				+ (pitch != 1f ? "  ·  at pitch " + fmt(pitch) + ": " + Waveform.time(player.duration() / pitch) : "")
				+ (clip.channels == 1 ? "  ·  mono" : "  ·  stereo") + "  ·  " + clip.sampleRate + " Hz";
			g.text(this.font, FormBuilder.cut(this.font, status, rightW - 8), rightX + 4, wave.getY() + wave.getHeight() + 4, loadError != null ? 0xFFFBBF24 : COL_MUTED);
			// below the pitch field; stands out once a pitch is set
			if (pitchNote) g.text(this.font, FormBuilder.cut(this.font, "Pitch: only for listening, not saved", rightW - 8), rightX + 4, playBtn.getY() + 35, pitch != 1f ? 0xFFFBBF24 : COL_MUTED);
		}
	}

	private static String fmt(double d) {
		return d == Math.floor(d) ? String.format(Locale.ROOT, "%.0f", d) : String.format(Locale.ROOT, "%.2f", d).replaceAll("0+$", "").replaceAll("\\.$", "");
	}

}
