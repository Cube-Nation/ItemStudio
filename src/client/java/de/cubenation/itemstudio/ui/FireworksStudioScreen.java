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
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Studio for {@code fireworks} (rocket: flight duration + explosion list) and {@code firework_explosion}
 * (a single firework star). Rocket mode shows the explosion list on the left and the selected explosion on the right;
 * star mode shows just the explosion editor.
 */
public class FireworksStudioScreen extends StudioScreen {
	private static final int ROW_H = 20;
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
		splitColumns(share(0.40, 180, 280));
		if (!rocketMode) { // the explosion editor alone, over the whole width
			rightX = panelX + 8;
			rightW = panelW - 16;
		}
		addSaveAndCancel("Write the changes back to the item", this::save);

		if (rocketMode) {
			buildLeftPane();
		}
		editor.build(rightX, rightY, rightW, rightH, selected, this::buildExplosionEditor);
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
		form.heading("Rocket");
		form.number("Flight duration", "How high/long the rocket flies (gunpowder count). Vanilla crafting: 1 – 3. Values up to "
				+ MAX_FLIGHT + " are accepted; 0 explodes almost immediately.",
			flight, 0, MAX_FLIGHT, 1, true, v -> flight = (int) v);
		form.dynamicNote(() -> Component.literal(flight > 3 ? "Above 3 is not craftable: flies very high and long."
			: "Vanilla: 1 – 3 (more = higher)."));
		form.heading("Explosions (" + explosions.size() + ")");

		int listY = form.y();
		int listH = Math.max(ROW_H * 2, leftY + leftH - listY - 52);
		list.place(x, listY, w, listH);

		boolean has = selected >= 0 && selected < explosions.size();
		boolean full = explosions.size() >= Fireworks.MAX_EXPLOSIONS;
		int by = listY + listH + 6;
		int third = (w - 8) / 3;
		StyledButton add = new StyledButton(x, by, third, 18, Component.literal("+ Add"), () -> {
			explosions.add(has ? copyColors(explosions.get(selected)) : defaultExplosion());
			selected = explosions.size() - 1;
			this.init();
		}, COL_GREEN).withTooltipText("Add a new explosion (firework star). Max " + Fireworks.MAX_EXPLOSIONS + ".");
		add.active = !full;
		StyledButton dup = new StyledButton(x + third + 4, by, third, 18, Component.literal("Duplicate"), () -> {
			if (selected >= 0 && selected < explosions.size() && !full) {
				explosions.add(selected + 1, explosions.get(selected));
				selected++;
				this.init();
			}
		}).withTooltipText("Copy the selected explosion");
		dup.active = has && !full;
		StyledButton remove = new StyledButton(x + (third + 4) * 2, by, w - (third + 4) * 2, 18, Component.literal("Remove"), () -> {
			if (selected >= 0 && selected < explosions.size()) {
				explosions.remove(selected);
				selected = Math.min(selected, explosions.size() - 1);
				this.init();
			}
		}, COL_RED).withTooltipText("Remove the selected explosion");
		remove.active = has;
		this.addRenderableWidget(add);
		this.addRenderableWidget(dup);
		this.addRenderableWidget(remove);

		int by2 = by + 22;
		int half = (w - 4) / 2;
		StyledButton up = new StyledButton(x, by2, half, 18, Component.literal("▲ Up"), () -> move(-1))
			.withTooltipText("Move the selected explosion up");
		StyledButton down = new StyledButton(x + half + 4, by2, w - half - 4, 18, Component.literal("▼ Down"), () -> move(1))
			.withTooltipText("Move the selected explosion down");
		up.active = has && selected > 0;
		down.active = has && selected < explosions.size() - 1;
		this.addRenderableWidget(up);
		this.addRenderableWidget(down);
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
		int w = rightW - 16;
		FormBuilder form = new FormBuilder(this.font, add, x, rightY + 8 - scroll, w);
		form.heading(rocketMode ? "Explosion #" + (selected + 1) : "Firework star explosion");
		form.dropdown("Shape", "Burst shape. Crafting: small ball (none), large ball (fire charge), star (gold nugget), "
				+ "creeper (head), burst (feather).", shapeOptions(), exp.shape().getSerializedName(),
			exp.shape().getName().getString(), false, e -> {
				FireworkExplosion.Shape s = Choices.findEnum(FireworkExplosion.Shape.values(), e.id(), current().shape());
				FireworkExplosion c = current();
				replace(new FireworkExplosion(s, c.colors(), c.fadeColors(), c.hasTrail(), c.hasTwinkle()));
			});
		form.toggle("Trail", "Particles leave a trail behind them (crafted with a diamond).", exp.hasTrail(), v -> {
			FireworkExplosion c = current();
			replace(new FireworkExplosion(c.shape(), c.colors(), c.fadeColors(), v, c.hasTwinkle()));
		});
		form.toggle("Twinkle", "Particles crackle/flicker after the burst (crafted with glowstone dust).", exp.hasTwinkle(), v -> {
			FireworkExplosion c = current();
			replace(new FireworkExplosion(c.shape(), c.colors(), c.fadeColors(), c.hasTrail(), v));
		});
		form.gap(2);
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
		protected void select(int index) {
			selected = index;
		}

		@Override
		protected String emptyText() {
			return "No explosions yet.";
		}

		@Override
		protected void drawRow(GuiGraphicsExtractor g, Font font, int index, int x, int y, int w, boolean hovered) {
			FireworkExplosion e = explosions.get(index);
			int dot = e.colors().isEmpty() ? 0xFF64748B : 0xFF000000 | (e.colors().getInt(0) & 0xFFFFFF);
			g.fill(x + 5, y + 6, x + 11, y + 12, dot);
			String text = (index + 1) + ". " + summary(e);
			g.text(font, font.plainSubstrByWidth(text, w - 20), x + 15, y + 6, COL_TEXT);
		}
	}
}
