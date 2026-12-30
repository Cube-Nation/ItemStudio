package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.banner.BannerFlagModel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/** Options whose pictures are flat and don't need more than a way to draw them; {@link PickerScreen#open} shows the pictures. */
public final class PictureList extends ArrayList<RegistrySearchList.Entry> implements PicturePickerScreen.Pictures {
	/** Draws the picture of an option into a square. */
	public interface Picture {
		void draw(GuiGraphicsExtractor graphics, int x, int y, int size);
	}

	private final String noun;
	private final transient Function<String, Picture> pictures;

	/** @param pictures id of an option to its picture, asked once per screen; null = none */
	public PictureList(List<RegistrySearchList.Entry> entries, String noun, Function<String, Picture> pictures) {
		super(entries);
		this.noun = noun;
		this.pictures = pictures;
	}

	/** Banner patterns, each in black on a white banner. */
	static PictureList banners(List<RegistrySearchList.Entry> entries, HolderLookup.RegistryLookup<BannerPattern> patterns) {
		return new PictureList(entries, "patterns", id -> {
			Holder<BannerPattern> pattern = patterns.get(ResourceKey.create(Registries.BANNER_PATTERN, Identifier.parse(id))).orElse(null);
			if (pattern == null) return null;
			BannerFlagModel flag = new BannerFlagModel(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.STANDING_BANNER_FLAG));
			BannerPatternLayers layers = new BannerPatternLayers(List.of(new BannerPatternLayers.Layer(pattern, DyeColor.BLACK)));
			return (g, x, y, size) -> BannerPreviewRenderer.draw(g, flag, DyeColor.WHITE, layers, x + size / 4, y, size / 2);
		});
	}

	/** Sides of a decorated pot. @param asset id of an option to the pattern on the pot, null = plain */
	public static PictureList potSides(List<RegistrySearchList.Entry> entries, String noun, Function<String, Identifier> asset) {
		return new PictureList(entries, noun, id -> {
			Identifier pattern = asset.apply(id);
			Identifier texture = pattern == null ? Identifier.withDefaultNamespace("entity/decorated_pot/decorated_pot_side") : pattern.withPrefix("entity/decorated_pot/");
			var sprite = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.DECORATED_POT).getSprite(texture);
			return (g, x, y, size) -> {
				// whole pixels of the 16×16 texture
				int side = Math.max(16, size / 16 * 16);
				g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x + (size - side) / 2, y + (size - side) / 2, side, side);
			};
		});
	}

	/** Only the picture of an option, for beside its field. */
	public AbstractWidget preview(String id, int x, int y, int size) {
		Picture picture = pictures.apply(id);
		AbstractWidget preview = new AbstractWidget(x, y, size, size, Component.empty()) {
			@Override
			protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
				if (picture != null) picture.draw(graphics, getX(), getY(), width);
			}

			@Override
			protected void updateWidgetNarration(NarrationElementOutput output) {
			}
		};
		preview.active = false;
		return preview;
	}

	/** The option with its picture and name; a click runs the action. */
	public AbstractWidget tile(Font font, String id, int x, int y, int size, Runnable action) {
		RegistrySearchList.Entry entry = stream().filter(e -> e.id().equals(id)).findFirst().orElseGet(() -> RegistrySearchList.Entry.of(id, id));
		Picture picture = pictures.apply(id);
		AbstractWidget tile = new AbstractWidget(x, y, size, size + 10, Component.literal(entry.displayName())) {
			@Override
			public void onClick(MouseButtonEvent event, boolean doubleClick) {
				action.run();
			}

			@Override
			protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
				graphics.fill(getX(), getY(), getX() + width, getY() + height, isHoveredOrFocused() ? 0x883B82F6 : 0x440F172A);
				if (picture != null) picture.draw(graphics, getX() + 4, getY() + 4, width - 8);
				graphics.centeredText(font, FormBuilder.cut(font, entry.displayName(), width - 4), getX() + width / 2, getY() + height - 11, StudioColors.COL_LABEL);
			}

			@Override
			protected void updateWidgetNarration(NarrationElementOutput output) {
				defaultButtonNarrationText(output);
			}
		};
		tile.setTooltip(Tooltip.create(tooltip(entry)));
		return tile;
	}

	private static Component tooltip(RegistrySearchList.Entry entry) {
		return Component.literal(entry.displayName() + "\n").append(Component.literal(entry.id()).withColor(0x94A3B8));
	}

	@Override
	public PicturePickerScreen picker(Screen parent, String title, String selectedId, boolean allowCustomId, Consumer<RegistrySearchList.Entry> onPick) {
		return new PicturePickerScreen(parent, title, this, noun, "Search…", true, selectedId, allowCustomId, onPick) {
			private final Map<String, Picture> drawn = new HashMap<>();

			@Override
			protected void drawPicture(GuiGraphicsExtractor graphics, RegistrySearchList.Entry entry, int x, int y, int size) {
				if (!drawn.containsKey(entry.id())) drawn.put(entry.id(), pictures.apply(entry.id()));
				Picture picture = drawn.get(entry.id());
				if (picture != null) picture.draw(graphics, x, y, size);
			}

			@Override
			protected Component tooltip(RegistrySearchList.Entry entry) {
				return PictureList.tooltip(entry);
			}
		};
	}
}
