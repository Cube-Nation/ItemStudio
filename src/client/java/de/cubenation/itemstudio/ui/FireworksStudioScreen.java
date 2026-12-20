package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Studio for {@code fireworks} (rocket: flight duration + explosion list) and {@code firework_explosion}
 * (a single firework star). Rocket mode shows the explosion list on the left and the selected explosion on the right;
 * star mode shows just the explosion editor.
 */
public class FireworksStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_GREEN = 0xFF22C55E;
	private static final int COL_RED = 0xFFEF4444;
	private static final int ROW_H = 20;
	private static final int MAX_FLIGHT = 127;

	private final Screen parent;
	private final boolean rocketMode;
	private final Consumer<Fireworks> onSaveRocket;
	private final Consumer<FireworkExplosion> onSaveStar;
	private final String studioTitle;

	private int flight;
	private final List<FireworkExplosion> explosions;
	private int selected;
	private double listScroll = 0;

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listX, listY, listW, listH;

	/** Rocket mode ({@code fireworks}). */
	public FireworksStudioScreen(Screen parent, Fireworks initial, Consumer<Fireworks> onSave) {
		super(Component.literal("Firework Rocket Studio"));
		this.parent = parent;
		this.rocketMode = true;
		this.onSaveRocket = onSave;
		this.onSaveStar = null;
		this.studioTitle = "Firework Rocket Studio";
		Fireworks f = initial != null ? initial : new Fireworks(1, List.of());
		this.flight = f.flightDuration();
		this.explosions = new ArrayList<>(f.explosions());
		this.selected = explosions.isEmpty() ? -1 : 0;
	}

	private FireworksStudioScreen(Screen parent, FireworkExplosion initial, Consumer<FireworkExplosion> onSave) {
		super(Component.literal("Firework Star Studio"));
		this.parent = parent;
		this.rocketMode = false;
		this.onSaveRocket = null;
		this.onSaveStar = onSave;
		this.studioTitle = "Firework Star Studio";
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
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int contentY = panelY + 34;
		int contentH = panelH - 42;
		if (rocketMode) {
			leftW = Math.max(180, Math.min(280, (int) (panelW * 0.40)));
			leftX = panelX + 8;
			rightX = leftX + leftW + 8;
		} else {
			leftW = 0;
			leftX = panelX + 8;
			rightX = panelX + 8;
		}
		leftY = contentY;
		leftH = contentH;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), this::save, COL_GREEN)
			.withTooltipText("Write the changes back to the item"));

		if (rocketMode) {
			buildLeftPane();
		}
		buildExplosionEditor();
	}

	private void save() {
		if (rocketMode && onSaveRocket != null) {
			onSaveRocket.accept(new Fireworks(flight, List.copyOf(explosions)));
		} else if (onSaveStar != null && !explosions.isEmpty()) {
			onSaveStar.accept(explosions.getFirst());
		}
		onClose();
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

		listX = x;
		listY = form.y();
		listW = w;
		listH = Math.max(ROW_H * 2, leftY + leftH - listY - 52);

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
		int target = selected + delta;
		if (selected < 0 || target < 0 || target >= explosions.size()) return;
		FireworkExplosion e = explosions.remove(selected);
		explosions.add(target, e);
		selected = target;
		this.init();
	}

	// ---------------------------------------------------------------- explosion editor

	private int rightScroll = 0;
	private int rightScrollFor = -1;
	private ScrollPane rightPane;
	private Consumer<net.minecraft.client.gui.components.AbstractWidget> rightAdd = this::addRenderableWidget;

	private void buildExplosionEditor() {
		if (rightScrollFor != selected) {
			rightScroll = 0;
			rightScrollFor = selected;
		}
		rightPane = new ScrollPane(rightX, rightY, rightW, rightH);
		rightAdd = rightPane.adder(this::addRenderableWidget);
		FormBuilder form = buildExplosionEditorContent();
		int clamped = rightPane.finish(form == null ? rightY : form.y(), rightScroll, v -> { rightScroll = v; this.init(); });
		if (clamped != rightScroll) {
			rightScroll = clamped;
			this.init();
		}
	}

	private FormBuilder buildExplosionEditorContent() {
		if (selected < 0 || selected >= explosions.size()) {
			return null;
		}
		FireworkExplosion exp = explosions.get(selected);
		int x = rightX + 8;
		int w = rightW - 16;
		FormBuilder form = new FormBuilder(this.font, rightAdd, x, rightY + 8 - rightScroll, w);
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
		ColorListEditor.build(form, this.font, rightAdd, "Colours",
			"Colours of the burst particles. One is picked at random per particle. At least one is needed for a visible burst.",
			exp.colors(), list -> {
				FireworkExplosion c = current();
				replace(new FireworkExplosion(c.shape(), list, c.fadeColors(), c.hasTrail(), c.hasTwinkle()));
			}, this::init);
		if (exp.colors().isEmpty()) {
			form.note("Without colours the burst is barely visible. Add at least one.");
		}
		form.gap(2);
		ColorListEditor.build(form, this.font, rightAdd, "Fade colours",
			"Colours the particles fade to before disappearing. Optional.",
			exp.fadeColors(), list -> {
				FireworkExplosion c = current();
				replace(new FireworkExplosion(c.shape(), c.colors(), list, c.hasTrail(), c.hasTwinkle()));
			}, this::init);
		return form;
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

	// ---------------------------------------------------------------- rendering & input

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER);
		graphics.text(this.font, studioTitle, panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		if (rocketMode) {
			drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE);
		}
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE);
		if (rocketMode) {
			renderList(graphics, mouseX, mouseY);
			if (selected < 0 || selected >= explosions.size()) {
				graphics.text(this.font, explosions.isEmpty() ? "No explosions: the rocket just flies." : "Select an explosion on the left.",
					rightX + 10, rightY + 10, COL_MUTED);
				graphics.text(this.font, "Use \"+ Add\" to create one.", rightX + 10, rightY + 24, COL_MUTED);
			}
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}
	}

	private void renderList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.fill(listX, listY, listX + listW, listY + listH, 0x66000000);
		graphics.outline(listX, listY, listW, listH, COL_BORDER);
		if (explosions.isEmpty()) {
			graphics.text(this.font, "No explosions yet.", listX + 6, listY + 6, COL_MUTED);
			return;
		}
		int maxScroll = Math.max(0, explosions.size() * ROW_H - (listH - 2));
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		graphics.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
		for (int i = 0; i < explosions.size(); i++) {
			int ry = listY + 1 + i * ROW_H - (int) listScroll;
			if (ry + ROW_H < listY || ry > listY + listH) continue;
			boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_H && mouseY >= listY && mouseY < listY + listH;
			int bg = i == selected ? 0x772563EB : hov ? 0x44334155 : 0;
			if (bg != 0) graphics.fill(listX + 1, ry, listX + listW - 1, ry + ROW_H, bg);
			FireworkExplosion e = explosions.get(i);
			int dot = e.colors().isEmpty() ? 0xFF64748B : 0xFF000000 | (e.colors().getInt(0) & 0xFFFFFF);
			graphics.fill(listX + 5, ry + 6, listX + 11, ry + 12, dot);
			String text = (i + 1) + ". " + summary(e);
			graphics.text(this.font, this.font.plainSubstrByWidth(text, listW - 20), listX + 15, ry + 6, COL_TEXT);
		}
		graphics.disableScissor();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (rocketMode && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			double mx = event.x();
			double my = event.y();
			if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
				int idx = (int) ((my - listY - 1 + listScroll) / ROW_H);
				if (idx >= 0 && idx < explosions.size()) {
					selected = idx;
					this.init();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (rocketMode && mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			int maxScroll = Math.max(0, explosions.size() * ROW_H - (listH - 2));
			listScroll = Math.max(0, Math.min(maxScroll, listScroll - scrollY * ROW_H));
			return true;
		}
		if (rightPane != null && rightPane.contains(mouseX, mouseY) && rightPane.maxScroll() > 0) {
			int next = rightPane.scrollBy(rightScroll, scrollY);
			if (next != rightScroll) {
				rightScroll = next;
				this.init();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	private static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg) {
		g.fill(x, y, x + w, y + h, bg);
		g.outline(x, y, w, h, COL_BORDER);
	}
}
