package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ui.StyledButton;
import de.cubenation.itemstudio.mixin.ClientLevelMapsAccessor;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.FormBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Components whose value is small and typed but not a plain number/enum/registry entry, so the generic modules would
 * fall back to SNBT: {@code map_id}, {@code block_state}, {@code provides_banner_patterns}, {@code sign_text_*}.
 */
final class SimpleValueModules {
	private SimpleValueModules() {
	}

	static List<ComponentEditorModule> all() {
		return List.of(new MapIdModule(), new BlockStateModule(), new BannerPatternSetModule(), new SignTextModule(), new BeesModule());
	}

	// ---------------------------------------------------------------- map_id

	/** Map ID: a plain integer, plus the maps this client knows (with their picture). */
	private static final class MapIdModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.MAP_ID || currentValue instanceof MapId;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			int cur = ctx.currentValue() instanceof MapId m ? m.id() : 0;
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.number("Map ID", "Which map this item shows (the number in map_<n>.dat). The same number = the same map.",
				cur, 0, Integer.MAX_VALUE, 1, true, v -> ctx.onValueChanged().accept(new MapId((int) v)));

			Map<MapId, MapItemSavedData> known = knownMaps();
			if (!known.isEmpty()) {
				List<de.cubenation.itemstudio.editor.RegistrySearchList.Entry> options = new ArrayList<>();
				known.entrySet().stream().sorted(Map.Entry.comparingByKey(java.util.Comparator.comparingInt(MapId::id)))
					.forEach(en -> options.add(de.cubenation.itemstudio.editor.RegistrySearchList.Entry.of(
						String.valueOf(en.getKey().id()), "#" + en.getKey().id() + "  " + describe(en.getValue()))));
				form.dropdown("Known maps", "Maps this client has received so far (held, seen in item frames, ...).", options,
					String.valueOf(cur), known.containsKey(new MapId(cur)) ? "#" + cur : "Pick…", true, e -> {
						try {
							ctx.commitAndRebuild(new MapId(Integer.parseInt(e.id().trim())));
						} catch (NumberFormatException ignored) {
							ctx.setStatusMessage().accept("Not a map ID: " + e.id());
						}
					});
			}
			int size = Math.min(128, Math.min(width, y + height - form.y() - 16));
			if (size >= 48) {
				ctx.addWidget().accept(new MapPreview(x, form.y() + 2, size, () -> ctx.stack().get()));
				form.gap(size + 6);
			}
			Supplier<Component> status = () -> {
				MapId id = ctx.stack().get().get(DataComponents.MAP_ID);
				MapItemSavedData d = id == null || Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getMapData(id);
				return Component.literal(id == null ? "No map ID set."
					: d == null ? "Map #" + id.id() + " is not loaded on this client (the server sends it once you hold it)."
					: "Map #" + id.id() + ": " + describe(d));
			};
			form.dynamicNote(status);
		}

		private static Map<MapId, MapItemSavedData> knownMaps() {
			var level = Minecraft.getInstance().level;
			if (level == null) return Map.of();
			try {
				return new LinkedHashMap<>(((ClientLevelMapsAccessor) level).itemstudio$getAllMapData());
			} catch (RuntimeException e) {
				return Map.of();
			}
		}

		private static String describe(MapItemSavedData d) {
			return "scale 1:" + (1 << d.scale) + " · " + Choices.pretty(d.dimension.identifier().getPath())
				+ (d.locked ? " · locked" : "");
		}
	}

	/** Picture of the map the item currently points to. */
	private static final class MapPreview extends AbstractWidget {
		private final Supplier<ItemStack> stack;

		MapPreview(int x, int y, int size, Supplier<ItemStack> stack) {
			super(x, y, size, size, Component.literal("Map preview"));
			this.stack = stack;
			this.active = false;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
			Minecraft mc = Minecraft.getInstance();
			int x = getX(), y = getY(), s = getWidth();
			g.fill(x - 1, y - 1, x + s + 1, y + s + 1, 0xFF6B5636);
			MapId id = stack.get().get(DataComponents.MAP_ID);
			MapItemSavedData data = id != null && mc.level != null ? mc.level.getMapData(id) : null;
			if (data == null) {
				g.fill(x, y, x + s, y + s, 0xFFD9C9A3);
				g.centeredText(mc.font, "Not loaded", x + s / 2, y + s / 2 - 4, 0xFF6B5636);
				return;
			}
			g.blit(RenderPipelines.GUI_TEXTURED, mc.getMapTextureManager().prepareMapTexture(id, data), x, y, 0, 0, s, s, 128, 128, 128, 128);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
		}
	}

	// ---------------------------------------------------------------- block_state

	/** Block state properties used when the item is placed: one dropdown per property of the item's block. */
	private static final class BlockStateModule implements ComponentEditorModule {
		private static final String UNSET = "";

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.BLOCK_STATE || currentValue instanceof BlockItemStateProperties;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			Map<String, String> props = new LinkedHashMap<>(
				ctx.currentValue() instanceof BlockItemStateProperties b ? b.properties() : Map.of());
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			ItemStack stack = ctx.stack().get();
			if (!(stack.getItem() instanceof BlockItem bi)) {
				form.note("This item places no block, so these properties have no effect.");
				extra(ctx, form, props, Map.of());
				return;
			}
			BlockState def = bi.getBlock().defaultBlockState();
			var all = bi.getBlock().getStateDefinition().getProperties();
			if (all.isEmpty()) {
				form.note(bi.getBlock().getName().getString() + " has no block state properties.");
				extra(ctx, form, props, Map.of());
				return;
			}
			form.note("Used when the block is placed. \"Default\" lets the game decide (e.g. facing from where you look).");
			Map<String, Property<?>> byName = new LinkedHashMap<>();
			for (Property<?> p : all) {
				byName.put(p.getName(), p);
				List<RegistrySearchList.Entry> options = new ArrayList<>();
				String defName = valueName(p, def);
				options.add(RegistrySearchList.Entry.of(UNSET, "Default (" + defName + ")"));
				for (String v : names(p)) options.add(RegistrySearchList.Entry.of(v, v));
				String cur = props.get(p.getName());
				form.dropdown(Choices.pretty(p.getName()), "Property \"" + p.getName() + "\" of the placed block.", options,
					cur == null ? UNSET : cur, cur == null ? "Default (" + defName + ")" : cur, false, e -> {
						if (e.id().equals(UNSET)) props.remove(p.getName());
						else props.put(p.getName(), e.id());
						ctx.commitAndRebuild(new BlockItemStateProperties(props));
					});
			}
			extra(ctx, form, props, byName);
		}

		/** Entries the block does not have (kept, but listed so they can be removed). */
		private static void extra(EditorContext ctx, FormBuilder form, Map<String, String> props, Map<String, Property<?>> known) {
			for (var en : new ArrayList<>(props.entrySet())) {
				if (known.containsKey(en.getKey())) continue;
				form.button("✕ Remove unknown \"" + en.getKey() + "=" + en.getValue() + "\"",
					"This block has no such property; the game ignores it.", 0xFFF87171, () -> {
						props.remove(en.getKey());
						ctx.commitAndRebuild(new BlockItemStateProperties(props));
					});
			}
		}

		private static <T extends Comparable<T>> List<String> names(Property<T> p) {
			List<String> out = new ArrayList<>();
			for (T v : p.getPossibleValues()) out.add(p.getName(v));
			return out;
		}

		private static <T extends Comparable<T>> String valueName(Property<T> p, BlockState state) {
			return p.getName(state.getValue(p));
		}
	}

	// ---------------------------------------------------------------- provides_banner_patterns

	/** The patterns as pictures; whether they come from a tag makes no difference in the loom, so tags are not mentioned. */
	private static final class BannerPatternSetModule implements ComponentEditorModule {
		private static final int TILE = 52, GAP = 4;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.PROVIDES_BANNER_PATTERNS;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			List<String> current = ctx.currentValue() instanceof HolderSet<?> set ? set.stream().map(Choices::id).toList() : List.of();
			var patterns = (de.cubenation.itemstudio.ui.PictureList) Choices.registry(ctx.registries(), Registries.BANNER_PATTERN);
			Runnable choose = () -> de.cubenation.itemstudio.ui.PickerScreen.openSeveral("Loom patterns", patterns, current, null, ids -> {
					// the same patterns stay as they are, also as a tag
					if (ids.equals(new java.util.HashSet<>(current))) return;
					var registry = ctx.registries().lookupOrThrow(Registries.BANNER_PATTERN);
					ctx.onValueChanged().accept(HolderSet.direct(ids.stream()
						.map(id -> registry.getOrThrow(ResourceKey.create(Registries.BANNER_PATTERN, Identifier.parse(id)))).toList()));
				});
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.button("Choose patterns…", "Choose any number of patterns by their pictures", 0xFF38BDF8, choose);
			if (current.isEmpty()) {
				form.note("No patterns yet");
				return;
			}
			int cols = Math.max(1, (width + GAP) / (TILE + GAP));
			for (int i = 0; i < current.size(); i++) {
				ctx.addWidget().accept(patterns.tile(ctx.font(), current.get(i), x + i % cols * (TILE + GAP), form.y() + i / cols * (TILE + 10 + GAP), TILE, choose));
			}
		}
	}

	// ---------------------------------------------------------------- sign_text_front / sign_text_back

	/** Sign side: four lines, dye colour and glow (as applied when the sign is placed). */
	private static final class SignTextModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.SIGN_TEXT_FRONT || type == DataComponents.SIGN_TEXT_BACK || currentValue instanceof SignText;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			SignText cur = ctx.currentValue() instanceof SignText t ? t : SignText.EMPTY;
			Component[] lines = cur.getMessages(false).toArray(new Component[0]);
			Component[] filtered = cur.getMessages(true).toArray(new Component[0]);
			SignText[] state = {cur};
			// short labels beside the fields, also in a narrow window
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width, ctx.font().width("Line 4") + 8);
			net.minecraft.world.item.ItemStack stack = ctx.stack().get();
			// the sign as it will look, updated while typing
			de.cubenation.itemstudio.ui.SignPreview.Look look0 = de.cubenation.itemstudio.ui.SignPreview.Look.of(stack, cur.getColor(), cur.hasGlowingText());
			// beside the color and glow, so that the four lines below fit without scrolling; larger in a high window
			int signMaxH = Math.clamp(height - 105, 58, 100);
			float scale = Math.min(Math.min(width / 2, 188) / (float) de.cubenation.itemstudio.ui.SignPreview.width(look0),
				(float) signMaxH / de.cubenation.itemstudio.ui.SignPreview.height(look0));
			int signW = Math.round(de.cubenation.itemstudio.ui.SignPreview.width(look0) * scale);
			int signH = de.cubenation.itemstudio.ui.SignPreview.totalHeight(look0, scale);
			ctx.addWidget().accept(new SignWidget(x, y, signW, signH, scale, () -> state[0], stack));
			int cx = x + signW + 8, cw = Math.min(width - signW - 8, 190);
			ctx.addWidget().accept(FormBuilder.dropdownButton(ctx.font(), cx, y, cw, "color", de.cubenation.itemstudio.ui.BannerStudioScreen.colorOptions(), cur.getColor().getSerializedName(), Choices.name(cur.getColor()), false,
				e -> ctx.commitAndRebuild(state[0].withColor(DyeColor.byName(e.id(), DyeColor.BLACK)))).withTooltipText("Color of the text, like from a dye (black = normal). Signs only store these 16; for other colors format the text itself in Text Studio."));
			ctx.addWidget().accept(new StyledButton(cx, y + 21, cw, 18, Component.literal("Glowing text: ").append(FormBuilder.onOff(cur.hasGlowingText())),
				() -> ctx.commitAndRebuild(state[0].withGlowingText(!state[0].hasGlowingText())), 0xFF4ADE80).setHighlighted(cur.hasGlowingText())
				.withTooltipText("Bright text with an outline, like from a glow ink sac"));
			Runnable textStudio = () -> {
				net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
				SignText st = state[0];
				List<Component> current = st.getMessages(false);
				String mm = de.cubenation.itemstudio.ui.RichTextDocument.itemComponentToMiniMessage(de.cubenation.itemstudio.ui.LoreText.join(current));
				mc.gui.setScreen(new de.cubenation.itemstudio.ui.TextStudioScreen(mc.gui.screen(), mm, de.cubenation.itemstudio.ui.TextCapabilities.SIGN, text -> {
					List<Component> split = de.cubenation.itemstudio.ui.LoreText.split(text);
					Component[] out = new Component[SignText.LINES];
					for (int i = 0; i < out.length; i++) out[i] = i < split.size() ? split.get(i) : Component.empty();
					List<Component> msgs = List.of(out);
					ctx.commitAndRebuild(new SignText(msgs, msgs, st.getColor(), st.hasGlowingText()));
				}).withPreview(de.cubenation.itemstudio.ui.TextPreview.sign(de.cubenation.itemstudio.ui.SignPreview.Look.of(stack, st.getColor(), st.hasGlowingText()))));
			};
			ctx.addWidget().accept(new StyledButton(cx, y + 42, cw, 18, Component.literal("✎ Text Studio…"), textStudio, 0xFF38BDF8)
				.withTooltipText("All four lines in one text with full formatting and click events; Enter starts the next line"));
			form.gap(Math.max(signH, 62) + 2);
			for (int i = 0; i < lines.length; i++) {
				int idx = i;
				// formatting shows as tags, so that typing keeps it
				form.text("Line " + (i + 1), "Formatting and click events are shown as tags such as <red>. Text Studio above edits all four lines at once.",
					de.cubenation.itemstudio.ui.RichTextDocument.componentToMiniMessage(lines[i], true), null, 8192, v -> {
						lines[idx] = de.cubenation.itemstudio.MiniMessageParser.parse(v);
						// the filtered copy is what players with the profanity filter see: keep it in step
						filtered[idx] = lines[idx];
						state[0] = new SignText(List.of(lines), List.of(filtered), state[0].getColor(), state[0].hasGlowingText());
						ctx.onValueChanged().accept(state[0]);
					});
			}
		}

		/** Live sign preview of the module's current value. */
		private static final class SignWidget extends net.minecraft.client.gui.components.AbstractWidget {
			private final float scale;
			private final java.util.function.Supplier<SignText> value;
			private final net.minecraft.world.item.ItemStack stack;

			SignWidget(int x, int y, int w, int h, float scale, java.util.function.Supplier<SignText> value, net.minecraft.world.item.ItemStack stack) {
				super(x, y, w, h, Component.empty());
				this.scale = scale;
				this.value = value;
				this.stack = stack;
				this.active = false;
			}

			@Override
			protected void extractWidgetRenderState(net.minecraft.client.gui.GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
				SignText t = value.get();
				de.cubenation.itemstudio.ui.SignPreview.render(g, net.minecraft.client.Minecraft.getInstance().font, getX(), getY(), scale,
					de.cubenation.itemstudio.ui.SignPreview.Look.of(stack, t.getColor(), t.hasGlowingText()), t.getMessages(false), mouseX, mouseY);
			}

			@Override
			protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
			}
		}
	}
}
