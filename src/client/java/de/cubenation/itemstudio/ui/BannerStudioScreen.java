package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Studio for {@code banner_patterns}: the ordered list of pattern layers (bottom first) on the left,
 * pattern and colour of the selected layer on the right.
 */
public class BannerStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_WARN = 0xFFFBBF24;
	private static final int COL_GREEN = 0xFF22C55E;
	private static final int COL_RED = 0xFFEF4444;
	private static final int ROW_H = 20;
	/** Layers a vanilla loom accepts; more still render. */
	public static final int LOOM_LIMIT = 6;

	private final Screen parent;
	private final HolderLookup.Provider registries;
	private final Consumer<BannerPatternLayers> onSave;
	private final List<BannerPatternLayers.Layer> layers;
	private int selected;
	private double listScroll = 0;

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listX, listY, listW, listH;
	/** Base colour of the banner (from the item: red_banner, or a shield's base_color); white if unknown. */
	private DyeColor baseColor = DyeColor.WHITE;
	private net.minecraft.client.model.object.banner.BannerFlagModel flag;
	/** Live preview at the right edge of the right pane: banner box and the column it takes. */
	private int previewX, previewY, previewW, previewH, previewColW;

	public BannerStudioScreen(Screen parent, HolderLookup.Provider registries, BannerPatternLayers initial, Consumer<BannerPatternLayers> onSave) {
		super(Component.literal("Banner Pattern Studio"));
		this.parent = parent;
		this.registries = registries;
		this.onSave = onSave;
		this.layers = new ArrayList<>(initial != null ? initial.layers() : List.of());
		this.selected = layers.isEmpty() ? -1 : 0;
	}

	/** Sets the base colour the preview is drawn on. */
	public BannerStudioScreen withBaseColor(DyeColor color) {
		this.baseColor = color != null ? color : DyeColor.WHITE;
		return this;
	}

	/** Base colour of a banner or shield stack: the banner item's colour, else the base_color component, else white. */
	public static DyeColor baseColorOf(net.minecraft.world.item.ItemStack stack) {
		if (stack == null || stack.isEmpty()) return DyeColor.WHITE;
		if (stack.getItem() instanceof net.minecraft.world.item.BannerItem banner) return banner.getColor();
		return stack.getOrDefault(net.minecraft.core.component.DataComponents.BASE_COLOR, DyeColor.WHITE);
	}

	@Override
	protected void init() {
		this.clearWidgets();
		if (flag == null) {
			flag = new net.minecraft.client.model.object.banner.BannerFlagModel(this.minecraft.getEntityModels()
				.bakeLayer(net.minecraft.client.model.geom.ModelLayers.STANDING_BANNER_FLAG));
		}
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int contentY = panelY + 34;
		int contentH = panelH - 42;
		leftW = Math.max(180, Math.min(300, (int) (panelW * 0.46)));
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;
		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;

		// Banner preview at the right edge of the right pane (1:2 like a banner), as large as the pane allows
		previewW = Math.max(20, Math.min(60, Math.min((rightW - 160) / 3, (rightH - 50) / 2)));
		previewH = previewW * 2;
		previewColW = Math.max(previewW, this.font.width("Preview")) + 16;
		previewX = rightX + rightW - 4 - previewColW / 2 - previewW / 2;
		previewY = rightY + 22;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), () -> {
			onSave.accept(new BannerPatternLayers(List.copyOf(layers)));
			onClose();
		}, COL_GREEN).withTooltipText("Write the changes back to the item"));

		buildLeftPane();
		buildRightPane();
	}

	// ---------------------------------------------------------------- left pane

	private void buildLeftPane() {
		int x = leftX + 8;
		int w = leftW - 16;
		FormBuilder form = new FormBuilder(this.font, this::addRenderableWidget, x, leftY + 8, w);
		form.heading("Layers (" + layers.size() + ") — bottom first");
		if (layers.size() > LOOM_LIMIT) {
			this.addRenderableWidget(new TextLabel(x, form.y(), w, 10,
				Component.literal("⚠ More than " + LOOM_LIMIT + " layers: renders fine, but a loom can't add more."), COL_WARN));
			form.gap(12);
		} else {
			form.note("Vanilla looms allow up to " + LOOM_LIMIT + " layers; more are allowed here.");
		}

		listX = x;
		listY = form.y();
		listW = w;
		listH = Math.max(ROW_H * 2, leftY + leftH - listY - 52);

		boolean has = selected >= 0 && selected < layers.size();
		int by = listY + listH + 6;
		int third = (w - 8) / 3;
		this.addRenderableWidget(FormBuilder.actionDropdown(this.font, x, by, third, "pattern for the new layer", patternOptions(), "+ Add", false, e -> {
			Holder<BannerPattern> p = pattern(e.id());
			if (p == null) return;
			DyeColor color = layers.isEmpty() ? DyeColor.BLACK : layers.getLast().color();
			layers.add(new BannerPatternLayers.Layer(p, color));
			selected = layers.size() - 1;
		}).withTooltipText("Add a new layer on top; choose its pattern"));
		StyledButton dup = new StyledButton(x + third + 4, by, third, 18, Component.literal("Duplicate"), () -> {
			if (selected >= 0 && selected < layers.size()) {
				layers.add(selected + 1, layers.get(selected));
				selected++;
				this.init();
			}
		}).withTooltipText("Copy the selected layer");
		dup.active = has;
		StyledButton remove = new StyledButton(x + (third + 4) * 2, by, w - (third + 4) * 2, 18, Component.literal("Remove"), () -> {
			if (selected >= 0 && selected < layers.size()) {
				layers.remove(selected);
				selected = Math.min(selected, layers.size() - 1);
				this.init();
			}
		}, COL_RED).withTooltipText("Remove the selected layer");
		remove.active = has;
		this.addRenderableWidget(dup);
		this.addRenderableWidget(remove);

		int by2 = by + 22;
		int half = (w - 4) / 2;
		StyledButton up = new StyledButton(x, by2, half, 18, Component.literal("▲ Up (earlier)"), () -> move(-1))
			.withTooltipText("Move the selected layer down in the stack (drawn earlier, i.e. further below)");
		StyledButton down = new StyledButton(x + half + 4, by2, w - half - 4, 18, Component.literal("▼ Down (later)"), () -> move(1))
			.withTooltipText("Move the selected layer up in the stack (drawn later, i.e. on top)");
		up.active = has && selected > 0;
		down.active = has && selected < layers.size() - 1;
		this.addRenderableWidget(up);
		this.addRenderableWidget(down);
	}

	private void move(int delta) {
		int target = selected + delta;
		if (selected < 0 || target < 0 || target >= layers.size()) return;
		BannerPatternLayers.Layer l = layers.remove(selected);
		layers.add(target, l);
		selected = target;
		this.init();
	}

	// ---------------------------------------------------------------- right pane

	private int rightScroll = 0;
	private int rightScrollFor = -1;
	private ScrollPane rightPane;
	private Consumer<net.minecraft.client.gui.components.AbstractWidget> rightAdd = this::addRenderableWidget;

	private void buildRightPane() {
		if (rightScrollFor != selected) {
			rightScroll = 0;
			rightScrollFor = selected;
		}
		rightPane = new ScrollPane(rightX, rightY, rightW - previewColW, rightH);
		rightAdd = rightPane.adder(this::addRenderableWidget);
		FormBuilder form = buildRightPaneContent();
		int clamped = rightPane.finish(form.y(), rightScroll, v -> { rightScroll = v; this.init(); });
		if (clamped != rightScroll) {
			rightScroll = clamped;
			this.init();
		}
	}

	private FormBuilder buildRightPaneContent() {
		int x = rightX + 8;
		int w = rightW - 16 - previewColW;
		FormBuilder form = new FormBuilder(this.font, rightAdd, x, rightY + 8 - rightScroll, w);
		if (selected < 0 || selected >= layers.size()) {
			form.heading("No layer selected");
			form.note(layers.isEmpty() ? "This banner has no patterns. Use \"+ Add\" to create the first layer."
				: "Select a layer on the left.");
			form.note("The base colour comes from the item itself (e.g. red_banner) or, for shields, the base_color component.");
			return form;
		}
		BannerPatternLayers.Layer layer = layers.get(selected);
		form.heading("Layer #" + (selected + 1));
		form.dropdown("Pattern", "Banner pattern drawn on this layer (registry banner_pattern, includes datapack patterns).",
			patternOptions(), Choices.id(layer.pattern()), patternName(layer.pattern()), false, e -> {
				Holder<BannerPattern> p = pattern(e.id());
				if (p != null) replace(new BannerPatternLayers.Layer(p, current().color()));
			});
		form.dropdown("Colour", "Dye colour of this pattern layer.", colorOptions(), layer.color().getSerializedName(),
			Choices.pretty(layer.color().getSerializedName()), false, e -> {
				DyeColor c = Choices.findEnum(DyeColor.values(), e.id(), current().color());
				replace(new BannerPatternLayers.Layer(current().pattern(), c));
			});
		form.gap(4);
		form.note("Shown in the tooltip as: " + layer.description().getString());
		form.note("Layers are drawn in list order: #1 first (bottom), the last one on top.");
		return form;
	}

	private BannerPatternLayers.Layer current() {
		return layers.get(selected);
	}

	private void replace(BannerPatternLayers.Layer l) {
		if (selected >= 0 && selected < layers.size()) {
			layers.set(selected, l);
		}
	}

	private List<RegistrySearchList.Entry> patternOptions() {
		return Choices.registry(registries, Registries.BANNER_PATTERN);
	}

	public static List<RegistrySearchList.Entry> colorOptions() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (DyeColor dc : DyeColor.values()) {
			out.add(RegistrySearchList.Entry.ofColor(dc.getSerializedName(), Choices.pretty(dc.getSerializedName()), dc.getTextureDiffuseColor() & 0xFFFFFF));
		}
		return out;
	}

	private Holder<BannerPattern> pattern(String id) {
		Identifier rl = Identifier.tryParse(id);
		if (rl == null || registries == null) return null;
		return registries.lookup(Registries.BANNER_PATTERN)
			.flatMap(l -> l.get(ResourceKey.create(Registries.BANNER_PATTERN, rl)))
			.map(r -> (Holder<BannerPattern>) r)
			.orElse(null);
	}

	public static String patternName(Holder<BannerPattern> pattern) {
		String id = Choices.id(pattern);
		return id.isEmpty() ? "custom" : Choices.pretty(id);
	}

	/** One-line description, e.g. "Black Stripe Bottom". */
	public static String summary(BannerPatternLayers.Layer layer) {
		return Choices.pretty(layer.color().getSerializedName()) + " " + patternName(layer.pattern());
	}

	// ---------------------------------------------------------------- rendering & input

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER);
		graphics.text(this.font, this.title, panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE);
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE);
		renderList(graphics, mouseX, mouseY);
		renderPreview(graphics);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}
	}

	/** The banner as the loom shows it: base colour plus every layer, updated live. */
	private void renderPreview(GuiGraphicsExtractor graphics) {
		graphics.text(this.font, "Preview", previewX + previewW / 2 - this.font.width("Preview") / 2, rightY + 8, COL_MUTED);
		graphics.fill(previewX - 3, previewY - 3, previewX + previewW + 3, previewY + previewH + 3, 0x66000000);
		graphics.outline(previewX - 3, previewY - 3, previewW + 6, previewH + 6, COL_BORDER);
		if (flag != null) {
			BannerPreviewRenderer.draw(graphics, flag, baseColor, new BannerPatternLayers(List.copyOf(layers)),
				previewX, previewY, previewW);
		}
		String base = Choices.pretty(baseColor.getSerializedName());
		int bw = this.font.width(base);
		if (bw <= previewColW) {
			graphics.text(this.font, base, previewX + previewW / 2 - bw / 2, previewY + previewH + 6, COL_MUTED);
		}
	}

	private void renderList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.fill(listX, listY, listX + listW, listY + listH, 0x66000000);
		graphics.outline(listX, listY, listW, listH, COL_BORDER);
		if (layers.isEmpty()) {
			graphics.text(this.font, "Plain banner (no layers).", listX + 6, listY + 6, COL_MUTED);
			return;
		}
		int maxScroll = Math.max(0, layers.size() * ROW_H - (listH - 2));
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		graphics.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
		for (int i = 0; i < layers.size(); i++) {
			int ry = listY + 1 + i * ROW_H - (int) listScroll;
			if (ry + ROW_H < listY || ry > listY + listH) continue;
			boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_H && mouseY >= listY && mouseY < listY + listH;
			int bg = i == selected ? 0x772563EB : hov ? 0x44334155 : 0;
			if (bg != 0) graphics.fill(listX + 1, ry, listX + listW - 1, ry + ROW_H, bg);
			BannerPatternLayers.Layer l = layers.get(i);
			graphics.fill(listX + 4, ry + 5, listX + 12, ry + 13, 0xFF0F172A);
			graphics.fill(listX + 5, ry + 6, listX + 11, ry + 12, 0xFF000000 | (l.color().getTextureDiffuseColor() & 0xFFFFFF));
			String text = (i + 1) + ". " + summary(l);
			int color = i >= LOOM_LIMIT ? COL_WARN : COL_TEXT;
			graphics.text(this.font, this.font.plainSubstrByWidth(text, listW - 20), listX + 15, ry + 6, color);
		}
		graphics.disableScissor();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			double mx = event.x();
			double my = event.y();
			if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
				int idx = (int) ((my - listY - 1 + listScroll) / ROW_H);
				if (idx >= 0 && idx < layers.size()) {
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
		if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			int maxScroll = Math.max(0, layers.size() * ROW_H - (listH - 2));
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
