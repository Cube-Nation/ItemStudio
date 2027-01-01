package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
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

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Studio for {@code banner_patterns}: the ordered list of pattern layers (bottom first) on the left,
 * pattern and colour of the selected layer on the right.
 */
public class BannerStudioScreen extends StudioScreen {
	private static final int ROW_H = 24;
	/** Width of the pictures in the list; banners are twice as high. */
	private static final int PICTURE_W = 10;
	/** Layers a vanilla loom accepts; more still render. */
	public static final int LOOM_LIMIT = 6;

	private final HolderLookup.Provider registries;
	private final Consumer<BannerPatternLayers> onSave;
	private final List<BannerPatternLayers.Layer> layers;
	private int selected;

	private final RowList list = addList(new LayerList());
	private final Column details = new Column();

	/** Base colour of the banner (from the item: red_banner, or a shield's base_color); white if unknown. */
	private DyeColor baseColor = DyeColor.WHITE;
	private net.minecraft.client.model.object.banner.BannerFlagModel flag;
	/** Live preview at the right edge of the right pane: banner box and the column it takes. */
	private int previewX, previewY, previewW, previewH, previewColW;

	public BannerStudioScreen(Screen parent, HolderLookup.Provider registries, BannerPatternLayers initial, Consumer<BannerPatternLayers> onSave) {
		super(parent, Component.literal("Banner Pattern Studio"));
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
	protected BannerPatternLayers result() {
		return new BannerPatternLayers(List.copyOf(layers));
	}

	@Override
	protected void init() {
		this.clearWidgets();
		if (flag == null) {
			flag = new net.minecraft.client.model.object.banner.BannerFlagModel(this.minecraft.getEntityModels()
				.bakeLayer(net.minecraft.client.model.geom.ModelLayers.STANDING_BANNER_FLAG));
		}
		layoutPanel();
		splitColumns(share(0.46, 180, 300));

		// Banner preview at the right edge of the right pane (1:2 like a banner), as large as the pane allows
		previewW = Math.max(20, Math.min(60, Math.min((rightW - 160) / 3, (rightH - 50) / 2)));
		previewH = previewW * 2;
		previewColW = Math.max(previewW, this.font.width("Preview")) + 16;
		previewX = rightX + rightW - 4 - previewColW / 2 - previewW / 2;
		previewY = rightY + 22;

		addSaveAndCancel("Write the changes back to the item", () -> {
			onSave.accept(result());
			close();
		});

		buildLeftPane();
		details.build(rightX, rightY, rightW - previewColW, rightH, selected, this::buildDetails);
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

		int listY = form.y();
		int listH = Math.max(ROW_H * 2, leftY + leftH - listY - 52);
		list.place(x, listY, w, listH);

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
			.withTooltipText("Move the selected layer down in the stack (drawn earlier, i.e. further below)" + RowDrag.HINT);
		StyledButton down = new StyledButton(x + half + 4, by2, w - half - 4, 18, Component.literal("▼ Down (later)"), () -> move(1))
			.withTooltipText("Move the selected layer up in the stack (drawn later, i.e. on top)" + RowDrag.HINT);
		up.active = has && selected > 0;
		down.active = has && selected < layers.size() - 1;
		this.addRenderableWidget(up);
		this.addRenderableWidget(down);
	}

	private void move(int delta) {
		selected = moveEntry(layers, selected, delta);
		this.init();
	}

	// ---------------------------------------------------------------- right pane

	private int buildDetails(Consumer<AbstractWidget> add, int scroll) {
		int x = rightX + 8;
		int w = rightW - 16 - previewColW;
		FormBuilder form = new FormBuilder(this.font, add, x, rightY + 8 - scroll, w);
		if (selected < 0 || selected >= layers.size()) {
			form.heading("No layer selected");
			form.note(layers.isEmpty() ? "This banner has no patterns. Use \"+ Add\" to create the first layer."
				: "Select a layer on the left.");
			form.note("The base colour comes from the item itself (e.g. red_banner) or, for shields, the base_color component.");
			return form.y();
		}
		BannerPatternLayers.Layer layer = layers.get(selected);
		form.heading("Layer #" + (selected + 1));
		form.dropdown("Pattern", "Banner pattern drawn on this layer (registry banner_pattern, includes datapack patterns).",
			patternOptions(), Choices.id(layer.pattern()), patternName(layer.pattern()), false, e -> {
				Holder<BannerPattern> p = pattern(e.id());
				if (p != null) replace(new BannerPatternLayers.Layer(p, current().color()));
			});
		form.dropdown("Colour", "Dye colour of this pattern layer.", colorOptions(), layer.color().getSerializedName(),
			Choices.name(layer.color()), false, e -> {
				DyeColor c = Choices.findEnum(DyeColor.values(), e.id(), current().color());
				replace(new BannerPatternLayers.Layer(current().pattern(), c));
			});
		form.gap(4);
		form.note("Shown in the tooltip as: " + layer.description().getString());
		form.note("Layers are drawn in list order: #1 first (bottom), the last one on top. In the list, the left picture shows the pattern alone, the right one the banner up to this layer.");
		return form.y();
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
			out.add(RegistrySearchList.Entry.ofColor(dc.getSerializedName(), Choices.name(dc), dc.getTextureDiffuseColor() & 0xFFFFFF));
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
		return Choices.name(pattern);
	}

	/** One-line description, e.g. "Black Stripe Bottom". */
	public static String summary(BannerPatternLayers.Layer layer) {
		return layer.description().getString();
	}

	// ---------------------------------------------------------------- rendering

	/** The banner as the loom shows it: base colour plus every layer, updated live. */
	@Override
	protected void renderBehind(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.text(this.font, "Preview", previewX + previewW / 2 - this.font.width("Preview") / 2, rightY + 8, COL_MUTED);
		graphics.fill(previewX - 3, previewY - 3, previewX + previewW + 3, previewY + previewH + 3, 0x66000000);
		graphics.outline(previewX - 3, previewY - 3, previewW + 6, previewH + 6, COL_BORDER);
		if (flag != null) {
			BannerPreviewRenderer.draw(graphics, flag, baseColor, new BannerPatternLayers(List.copyOf(layers)),
				previewX, previewY, previewW);
		}
		String base = Choices.name(baseColor);
		int bw = this.font.width(base);
		if (bw <= previewColW) {
			graphics.text(this.font, base, previewX + previewW / 2 - bw / 2, previewY + previewH + 6, COL_MUTED);
		}
	}

	private static boolean isLight(DyeColor color) {
		int c = color.getTextureDiffuseColor();
		return (c >> 16 & 255) * 0.3 + (c >> 8 & 255) * 0.59 + (c & 255) * 0.11 > 110;
	}

	private final class LayerList extends RowList {
		LayerList() {
			super(ROW_H);
		}

		@Override
		protected int size() {
			return layers.size();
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
		protected String emptyText() {
			return "Plain banner (no layers).";
		}

		@Override
		protected void drawRow(GuiGraphicsExtractor g, Font font, int index, int x, int y, int w, boolean hovered) {
			BannerPatternLayers.Layer l = layers.get(index);
			int py = y + (ROW_H - PICTURE_W * 2) / 2;
			// the pattern alone, on a banner it stands out from
			BannerPreviewRenderer.draw(g, flag, isLight(l.color()) ? DyeColor.BLACK : DyeColor.WHITE, new BannerPatternLayers(List.of(l)), x + 5, py, PICTURE_W);
			// what the banner looks like after this step
			BannerPreviewRenderer.draw(g, flag, baseColor, new BannerPatternLayers(List.copyOf(layers.subList(0, index + 1))), x + w - PICTURE_W - 5, py, PICTURE_W);
			// a dark pattern at the edge would vanish in the dark list
			g.outline(x + 4, py - 1, PICTURE_W + 2, PICTURE_W * 2 + 2, 0xFF64748B);
			g.outline(x + w - PICTURE_W - 6, py - 1, PICTURE_W + 2, PICTURE_W * 2 + 2, 0xFF64748B);
			int textW = w - 2 * PICTURE_W - 22;
			var lines = font.split(Component.literal((index + 1) + ". " + summary(l)), textW);
			int shown = Math.min(2, lines.size());
			for (int i = 0; i < shown; i++) {
				g.text(font, lines.get(i), x + PICTURE_W + 11, y + ROW_H / 2 - 5 * shown + 1 + i * 10, index >= LOOM_LIMIT ? COL_WARN : COL_TEXT);
			}
		}
	}
}
