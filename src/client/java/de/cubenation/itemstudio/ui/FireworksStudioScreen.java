package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Studio for {@code fireworks} (rocket: flight duration + explosion list) and {@code firework_explosion}
 * (a single firework star). Rocket mode shows the explosion list on the left and the selected explosion on the right;
 * star mode shows just the explosion editor.
 */
public class FireworksStudioScreen extends StudioScreen {
	private static final int ROW_H = 23;
	private static final int MAX_FLIGHT = 127;

	private final boolean rocketMode;
	private final Consumer<Fireworks> onSaveRocket;
	private final Consumer<FireworkExplosion> onSaveStar;

	private int flight;
	private final List<FireworkExplosion> explosions;
	private int selected;

	/** Rocket mode only. */
	private final RowList list = new ExplosionList();
	private final Column editor = new Column();
	private final FireworkPreview preview = new FireworkPreview();
	/** Rocket with several explosions: play only the selected one. */
	private boolean onlySelected;
	/** Part of the right pane left by the preview. */
	private int editW;

	/** Rocket mode ({@code fireworks}). */
	public FireworksStudioScreen(Screen parent, Fireworks initial, Consumer<Fireworks> onSave) {
		super(parent, Component.literal("Firework Rocket Studio"));
		this.rocketMode = true;
		this.onSaveRocket = onSave;
		this.onSaveStar = null;
		Fireworks f = initial != null ? initial : new Fireworks(1, List.of());
		this.flight = f.flightDuration();
		this.explosions = new ArrayList<>(f.explosions());
		this.selected = explosions.isEmpty() ? -1 : 0;
		addList(list);
	}

	private FireworksStudioScreen(Screen parent, FireworkExplosion initial, Consumer<FireworkExplosion> onSave) {
		super(parent, Component.literal("Firework Star Studio"));
		this.rocketMode = false;
		this.onSaveRocket = null;
		this.onSaveStar = onSave;
		this.flight = 0;
		this.explosions = new ArrayList<>(List.of(initial != null ? initial : defaultExplosion()));
		this.selected = 0;
	}

	/** Star mode ({@code firework_explosion}): a single explosion. */
	public static FireworksStudioScreen forExplosion(Screen parent, FireworkExplosion initial, Consumer<FireworkExplosion> onSave) {
		return new FireworksStudioScreen(parent, initial, onSave);
	}

	private static FireworkExplosion defaultExplosion() {
		return new FireworkExplosion(FireworkExplosion.Shape.SMALL_BALL, IntList.of(DyeColor.RED.getFireworkColor()), IntList.of(), false, false);
	}

	@Override
	protected void init() {
		this.clearWidgets();
		layoutPanel();
		splitColumns(share(0.27, 132, 200));
		if (!rocketMode) { // the explosion editor alone, over the whole width
			rightX = panelX + 8;
			rightW = panelW - 16;
		}
		addSaveAndCancel("Write the changes back to the item", this::save);

		if (rocketMode) {
			buildLeftPane();
		}
		placePreview();
		editor.build(rightX, rightY, editW, rightH, selected, this::buildExplosionEditor);
	}

	/** Beside the editor, over the whole height: explosions are round, so a flat picture would show them small. */
	private void placePreview() {
		editW = rightW;
		if (selected < 0 || selected >= explosions.size()) return;
		int w = Math.min(rightH, Math.max(rightW * 45 / 100, rightW - 150));
		int x = rightX + rightW - 8 - w, y = rightY + 8, h = rightH - 16;
		editW = rightW - w - 8;
		preview.place(x, y, w, h);
		StyledButton which = null;
		if (explosions.size() > 1) {
			which = this.addWidget(new StyledButton(x + w - 44, y + 4, 40, 14, Component.literal(onlySelected ? "Only #" + (selected + 1) : "All"), () -> {
				onlySelected = !onlySelected;
				this.init();
			}).withTooltipText("Play the whole rocket or only the selected explosion"));
		}
		this.addRenderableWidget(preview);
		// lies on the picture: clicked first, drawn last
		if (which != null) this.addRenderableOnly(which);
	}

	private void save() {
		if (rocketMode && onSaveRocket != null) {
			onSaveRocket.accept(rocket());
		} else if (onSaveStar != null && !explosions.isEmpty()) {
			onSaveStar.accept(explosions.getFirst());
		}
		close();
	}

	private Fireworks rocket() {
		return new Fireworks(flight, List.copyOf(explosions));
	}

	@Override
	protected Object result() {
		return rocketMode ? rocket() : List.copyOf(explosions);
	}

	// ---------------------------------------------------------------- left pane (rocket only)

	private void buildLeftPane() {
		int x = leftX + 8;
		int w = leftW - 16;
		FormBuilder form = new FormBuilder(this.font, this::addRenderableWidget, x, leftY + 8, w, Math.min(100, w / 2));
		form.number("Flight duration", "How long the rocket flies before it explodes: half a second per level plus a random 0.5 to 1.1 seconds. "
				+ "It gets faster on the way, so each level adds more height than the one before. Height and time below are for a rocket "
				+ "placed on a block under open sky; from a dispenser or crossbow it flies straight on at the same speed.\nCrafting: 1 – 3 (number of gunpowder).",
			flight, 0, MAX_FLIGHT, 1, true, v -> flight = (int) v);
		if (w < 150) {
			form.dynamicNote(() -> Component.literal(heightText(flight) + " high"));
			form.dynamicNote(() -> Component.literal("after " + timeText(flight)));
		} else {
			form.dynamicNote(() -> Component.literal(heightText(flight) + ", " + timeText(flight)));
		}
		form.heading("Explosions (" + explosions.size() + ")");

		int listY = form.y();
		int listH = Math.max(ROW_H * 2, leftY + leftH - listY - 32);
		list.place(x, listY, w, listH);

		boolean has = selected >= 0 && selected < explosions.size();
		boolean full = explosions.size() >= Fireworks.MAX_EXPLOSIONS;
		int by = listY + listH + 6;
		int addW = Math.min(60, (w - 12) * 36 / 100), dupW = w - addW - 48;
		StyledButton add = new StyledButton(x, by, addW, 18, Component.literal("+ Add"), () -> {
			explosions.add(has ? copyColors(explosions.get(selected)) : defaultExplosion());
			selected = explosions.size() - 1;
			this.init();
		}, COL_GREEN).withTooltipText("Add a new explosion (firework star). Max " + Fireworks.MAX_EXPLOSIONS
			+ ".\nThe first one deals up to 7 damage to players and mobs within 5 blocks, every other one 2 more.");
		add.active = !full;
		StyledButton dup = new StyledButton(x + w - dupW, by, dupW, 18, Component.literal(dupW < 62 ? "Copy" : "Duplicate"), () -> {
			if (selected >= 0 && selected < explosions.size() && !full) {
				explosions.add(selected + 1, explosions.get(selected));
				selected++;
				this.init();
			}
		}).withTooltipText("Copy the selected explosion");
		dup.active = has && !full;
		StyledButton up = new StyledButton(x + addW + 4, by, 18, 18, Component.literal("▲"), () -> move(-1))
			.withTooltipText("Move the selected explosion up: it explodes earlier" + RowDrag.HINT);
		StyledButton down = new StyledButton(x + addW + 26, by, 18, 18, Component.literal("▼"), () -> move(1))
			.withTooltipText("Move the selected explosion down: it explodes later" + RowDrag.HINT);
		this.addRenderableWidget(add);
		up.active = has && selected > 0;
		down.active = has && selected < explosions.size() - 1;
		this.addRenderableWidget(up);
		this.addRenderableWidget(down);
		this.addRenderableWidget(dup);
	}

	/** Shortest flight in ticks; 0 – 11 more at random. */
	private static int minTicks(int flight) {
		return 10 * (flight + 1) + 1;
	}

	/** e.g. "21 – 38 blocks"; from 10 on the difference hardly matters any more. */
	private static String heightText(int flight) {
		int ticks = minTicks(flight);
		return flight >= 10 ? "≈ " + Math.round(height(ticks + 5.5)) + " blocks"
			: Math.round(height(ticks)) + " – " + Math.round(height(ticks + 11)) + " blocks";
	}

	/** Time until it explodes, e.g. "1.6 – 2.1 s". */
	private static String timeText(int flight) {
		int ticks = minTicks(flight);
		return flight >= 10 ? String.format(Locale.ROOT, "%.1f s", (ticks + 5.5) / 20)
			: String.format(Locale.ROOT, "%.1f – %.1f s", ticks / 20.0, (ticks + 11) / 20.0);
	}

	/** Like {@code FireworkRocketEntity}: starts with 0.05 blocks per tick and gets 0.04 faster every tick. */
	private static double height(double ticks) {
		return 0.05 * ticks + 0.02 * ticks * (ticks + 1);
	}

	private static FireworkExplosion copyColors(FireworkExplosion base) {
		return new FireworkExplosion(FireworkExplosion.Shape.SMALL_BALL, new IntArrayList(base.colors()), IntList.of(), false, false);
	}

	private void move(int delta) {
		selected = moveEntry(explosions, selected, delta);
		this.init();
	}

	// ---------------------------------------------------------------- explosion editor

	private int buildExplosionEditor(Consumer<AbstractWidget> add, int scroll) {
		if (selected < 0 || selected >= explosions.size()) {
			return rightY;
		}
		FireworkExplosion exp = explosions.get(selected);
		int x = rightX + 8;
		int w = editW - 16;
		FormBuilder form = new FormBuilder(this.font, add, x, rightY + 8 - scroll, w);
		form.heading(rocketMode ? "Explosion #" + (selected + 1) : "Firework star explosion");
		form.dropdown("Shape", "Burst shape. Crafting: small ball (none), large ball (fire charge), star (gold nugget), "
				+ "creeper (head), burst (feather).", shapeOptions(), exp.shape().getSerializedName(),
			exp.shape().getName().getString(), false, e -> {
				FireworkExplosion.Shape s = Choices.findEnum(FireworkExplosion.Shape.values(), e.id(), current().shape());
				FireworkExplosion c = current();
				replace(new FireworkExplosion(s, c.colors(), c.fadeColors(), c.hasTrail(), c.hasTwinkle()));
			});
		// side by side in a narrow column, so that the fade colours are in sight too
		boolean narrow = w < 150;
		int half = (w - 4) / 2;
		FormBuilder trail = narrow ? new FormBuilder(this.font, add, x, form.y(), half) : form;
		FormBuilder twinkle = narrow ? new FormBuilder(this.font, add, x + half + 4, form.y(), w - half - 4) : form;
		trail.toggle("Trail", "Particles leave a trail behind them (crafted with a diamond).", exp.hasTrail(), v -> {
			FireworkExplosion c = current();
			replace(new FireworkExplosion(c.shape(), c.colors(), c.fadeColors(), v, c.hasTwinkle()));
		});
		twinkle.toggle("Twinkle", "Particles crackle/flicker after the burst (crafted with glowstone dust).", exp.hasTwinkle(), v -> {
			FireworkExplosion c = current();
			replace(new FireworkExplosion(c.shape(), c.colors(), c.fadeColors(), c.hasTrail(), v));
		});
		form.gap(narrow ? twinkle.y() - form.y() : 2);
		ColorListEditor.build(form, this.font, add, "Colours",
			"Colours of the burst particles. One is picked at random per particle. At least one is needed for a visible burst.",
			exp.colors(), list -> {
				FireworkExplosion c = current();
				replace(new FireworkExplosion(c.shape(), list, c.fadeColors(), c.hasTrail(), c.hasTwinkle()));
			}, this::init);
		if (exp.colors().isEmpty()) {
			form.note("Without colours the burst is barely visible. Add at least one.");
		}
		form.gap(2);
		ColorListEditor.build(form, this.font, add, "Fade colours",
			"Colours the particles fade to before disappearing. Optional.",
			exp.fadeColors(), list -> {
				FireworkExplosion c = current();
				replace(new FireworkExplosion(c.shape(), c.colors(), list, c.hasTrail(), c.hasTwinkle()));
			}, this::init);
		return form.y();
	}

	private FireworkExplosion current() {
		return explosions.get(selected);
	}

	private void replace(FireworkExplosion e) {
		if (selected >= 0 && selected < explosions.size()) {
			explosions.set(selected, e);
		}
	}

	private static List<RegistrySearchList.Entry> shapeOptions() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (FireworkExplosion.Shape s : FireworkExplosion.Shape.values()) {
			out.add(RegistrySearchList.Entry.of(s.getSerializedName(), s.getName().getString()));
		}
		return out;
	}

	/** One-line description, e.g. "Large Ball · Red, Blue · trail". */
	public static String summary(FireworkExplosion e) {
		StringBuilder sb = new StringBuilder(e.shape().getName().getString());
		sb.append(" · ").append(ColorListEditor.join(e.colors()));
		if (!e.fadeColors().isEmpty()) sb.append(" → ").append(ColorListEditor.join(e.fadeColors()));
		if (e.hasTrail()) sb.append(" · trail");
		if (e.hasTwinkle()) sb.append(" · twinkle");
		return sb.toString();
	}

	// ---------------------------------------------------------------- rendering

	@Override
	protected void drawColumns(GuiGraphicsExtractor g) {
		if (rocketMode) {
			super.drawColumns(g);
		} else {
			drawPanel(g, rightX, rightY, rightW, rightH, COL_BG_PANE);
		}
	}

	@Override
	protected void renderBehind(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		if (selected >= 0 && selected < explosions.size()) preview.show(onlySelected ? List.of(current()) : explosions, rocketMode ? 0.05f + 0.04f * (minTicks(flight) + 5) : 0);
		if (rocketMode && (selected < 0 || selected >= explosions.size())) {
			g.text(this.font, explosions.isEmpty() ? "No explosions: the rocket just flies." : "Select an explosion on the left.",
				rightX + 10, rightY + 10, COL_MUTED);
			g.text(this.font, "Use \"+ Add\" to create one.", rightX + 10, rightY + 24, COL_MUTED);
		}
	}

	private final class ExplosionList extends RowList {
		ExplosionList() {
			super(ROW_H);
		}

		@Override
		protected int size() {
			return explosions.size();
		}

		@Override
		protected int selected() {
			return selected;
		}

		@Override
		protected int firstMovable() {
			return 0;
		}

		@Override
		protected void moveSelected(int by) {
			move(by);
		}

		@Override
		protected void select(int index) {
			selected = index;
		}

		@Override
		protected boolean removable() {
			return true;
		}

		@Override
		protected void remove(int index) {
			explosions.remove(index);
			selected = selectionAfterRemove(selected, index, explosions.size());
		}

		@Override
		protected String emptyText() {
			return "No explosions yet.";
		}

		@Override
		protected void drawRow(GuiGraphicsExtractor g, Font font, int index, int x, int y, int w, boolean hovered) {
			FireworkExplosion e = explosions.get(index);
			int right = x + w - 4;
			g.text(font, FormBuilder.cut(font, (index + 1) + ". " + e.shape().getName().getString(), w - 10), x + 5, y + 3, COL_TEXT);
			int cx = dots(g, e.colors(), x + 5, y + 14, right);
			if (!e.fadeColors().isEmpty() && cx + 18 <= right) {
				g.text(font, "→", cx + 1, y + 12, COL_MUTED);
				cx = dots(g, e.fadeColors(), cx + 11, y + 14, right);
			}
			String effects = e.hasTrail() && e.hasTwinkle() ? "trail, twinkle" : e.hasTrail() ? "trail" : e.hasTwinkle() ? "twinkle" : "";
			if (cx + 4 + font.width(effects) <= right) g.text(font, effects, cx + 4, y + 12, COL_MUTED);
		}

		/** A small square per colour, as many as fit. @return the x behind them */
		private static int dots(GuiGraphicsExtractor g, IntList colors, int x, int y, int right) {
			for (int i = 0; i < colors.size() && x + 6 <= right; i++) {
				g.fill(x, y, x + 6, y + 6, 0xFF000000 | colors.getInt(i));
				x += 7;
			}
			return x;
		}
	}
}
