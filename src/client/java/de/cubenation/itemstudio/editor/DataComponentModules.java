package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.RichTextDocument;
import de.cubenation.itemstudio.ui.StyledButton;
import de.cubenation.itemstudio.ui.TextLabel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.item.component.SeededContainerLoot;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.PotDecorations;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Form editors for components that used to be SNBT-only: profile (player heads), container_loot, recipes,
 * pot_decorations, lodestone_tracker and lock.
 */
public final class DataComponentModules {
	private DataComponentModules() {
	}

	public static List<ComponentEditorModule> all() {
		return List.of(new ProfileModule(), new ContainerLootModule(), new RecipesModule(), new PotDecorationsModule(),
			new LodestoneModule(), new LockModule(), new MapDecorationsModule());
	}

	// ---------------------------------------------------------------- helpers

	@SuppressWarnings("unchecked")
	private static CompoundTag currentCompound(ComponentEditorModule.EditorContext ctx) {
		if (ctx.currentValue() == null) return new CompoundTag();
		Tag t = ComponentCodecHelper.encodeToNbt((DataComponentType<Object>) ctx.type(), ctx.currentValue(), ctx.registries())
			.result().orElse(null);
		if (t instanceof CompoundTag c) return c.copy();
		// Some codecs write the short form (e.g. a profile with only a name is just "Notch")
		CompoundTag c = new CompoundTag();
		if (t instanceof StringTag s && ctx.type() == DataComponents.PROFILE) c.putString("name", s.value());
		return c;
	}

	/** Decodes the tag with the component codec; on success stores it (and rebuilds if asked). */
	private static boolean commitTag(ComponentEditorModule.EditorContext ctx, Tag tag, boolean rebuild) {
		var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(), tag.toString(), ctx.registries());
		if (parsed.result().isPresent()) {
			if (rebuild) ctx.commitAndRebuild(parsed.result().get());
			else ctx.onValueChanged().accept(parsed.result().get());
			return true;
		}
		ctx.setStatusMessage().accept("Not accepted by the game: " + ComponentCodecHelper.shortError(parsed.error().map(e -> e.message()).orElse(null)));
		return false;
	}

	private static void label(ComponentEditorModule.EditorContext ctx, int x, int y, int w, String text, int color) {
		ctx.addWidget().accept(new TextLabel(x, y, w, 10, Component.literal(text), color));
	}

	// ---------------------------------------------------------------- profile

	/**
	 * Player head: owner (name or UUID, detected automatically, or picked from online players), optional skin
	 * texture (base64 value from a head database or a textures.minecraft.net URL) and resource-pack overrides.
	 */
	private static final class ProfileModule implements ComponentEditorModule {

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.PROFILE;
		}

		private final de.cubenation.itemstudio.ui.ProfileForm profileForm = new de.cubenation.itemstudio.ui.ProfileForm();
		private final de.cubenation.itemstudio.ui.EntityPreview view = new de.cubenation.itemstudio.ui.EntityPreview();

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			CompoundTag profile = currentCompound(ctx);
			int previewW = Math.max(72, Math.min(130, width / 4));
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width - previewW - 6);
			ctx.addWidget().accept(new de.cubenation.itemstudio.ui.ModelWidget(x + width - previewW, y, previewW, Math.max(70, Math.min(220, height)),
				new de.cubenation.itemstudio.ui.SkinFigure(profile), view));
			profileForm.build(form, ctx.font(), ctx.addWidget(), ctx.registries(), profile, (tag, rebuild) -> commitTag(ctx, tag, rebuild));
		}
	}

	// ---------------------------------------------------------------- container_loot

	private static final class ContainerLootModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.CONTAINER_LOOT;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			SeededContainerLoot cur = ctx.currentValue() instanceof SeededContainerLoot l ? l : null;
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			String table = cur == null ? "" : cur.lootTable().identifier().toString();
			form.dropdown("Loot table", "Filled in when the container is placed and opened for the first time. "
					+ "Chest tables first; data pack tables can be typed.", Choices.lootTables("chests"), table, cur == null ? "Choose…" : Choices.shortId(table), true, e -> {
					Identifier id = Identifier.tryParse(e.id());
					if (id != null) ctx.commitAndRebuild(new SeededContainerLoot(ResourceKey.create(Registries.LOOT_TABLE, id), cur == null ? 0L : cur.seed()));
				});
			if (cur == null) {
				form.note("Nothing is added to the item until you choose.");
				return;
			}
			long[] seed = {cur.seed()};
			form.text("Seed", "Same seed = same loot every time. 0 = random.", String.valueOf(cur.seed()), "0 = random", 20, v -> {
				try {
					seed[0] = v.isBlank() ? 0L : Long.parseLong(v.trim());
					ctx.onValueChanged().accept(new SeededContainerLoot(cur.lootTable(), seed[0]));
				} catch (NumberFormatException ignored) {
					ctx.setStatusMessage().accept("Seed must be a whole number");
				}
			});
			form.button("🎲 Random seed", "Pick a fixed random seed", 0xFF60A5FA, () ->
				ctx.commitAndRebuild(new SeededContainerLoot(cur.lootTable(), new java.util.Random().nextLong())));
			form.note("Works on chests, barrels, shulker boxes and other containers.");
		}
	}

	// ---------------------------------------------------------------- recipes (knowledge book)

	private static final class RecipesModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.RECIPES;
		}

		@Override
		@SuppressWarnings("unchecked")
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			List<ResourceKey<net.minecraft.world.item.crafting.Recipe<?>>> cur = ctx.currentValue() instanceof List<?> l
				? new ArrayList<>((List<ResourceKey<net.minecraft.world.item.crafting.Recipe<?>>>) l) : new ArrayList<>();
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.note("A knowledge book unlocks these recipes when used. Recipe ids usually match the item id (e.g. minecraft:stick).");
			ctx.addWidget().accept(FormBuilder.severalDropdown(ctx.font(), x, form.y(), width, "Choose recipes", Choices.items(), "Choose recipes…",
				cur.stream().map(k -> k.identifier().toString()).toList(), id -> true, ids -> ctx.commitAndRebuild(List.copyOf(de.cubenation.itemstudio.ui.Several.merge(
					cur, k -> k.identifier().toString(), ids, id -> ResourceKey.create(Registries.RECIPE, Identifier.parse(id)))))
			).withTooltipText("Choose items (their recipe ids) or type data pack recipe ids"));
			form.gap(22);
			if (cur.isEmpty()) form.note("No recipes yet.");
			int ry = form.y();
			for (int i = 0; i < cur.size(); i++) {
				final int idx = i;
				String id = cur.get(i).identifier().toString();
				label(ctx, x, ry + 4, width - 22, id, 0xFFE2E8F0);
				ctx.addWidget().accept(new StyledButton(x + width - 18, ry, 18, 16, Component.literal("×"), () -> {
					cur.remove(idx);
					ctx.commitAndRebuild(List.copyOf(cur));
				}, 0xFFF87171).withTooltipText("Remove " + id));
				ry += 18;
			}
		}
	}

	// ---------------------------------------------------------------- pot_decorations

	private static final class PotDecorationsModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.POT_DECORATIONS;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			PotDecorations cur = ctx.currentValue() instanceof PotDecorations p ? p : PotDecorations.EMPTY;
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.note("Pattern on each side of a decorated pot. Brick = plain side.");
			// the side itself beside its field
			form = new FormBuilder(ctx.font(), ctx.addWidget(), x, form.y(), width - 22);
			de.cubenation.itemstudio.ui.PictureList options = sherds();
			String[] names = {"Back", "Left", "Right", "Front"};
			List<Function<PotDecorations, Optional<ItemStackTemplate>>> getters = List.of(
				PotDecorations::back, PotDecorations::left, PotDecorations::right, PotDecorations::front);
			for (int i = 0; i < 4; i++) {
				final int side = i;
				String id = getters.get(i).apply(cur).map(t -> BuiltInRegistries.ITEM.getKey(t.typeHolder().value()).toString()).orElse("minecraft:brick");
				ctx.addWidget().accept(options.preview(id, x + width - 17, form.y() + 1, 16));
				form.dropdown(names[i], names[i] + " side of the pot", options, id, Choices.name(ctx.registries(), Registries.ITEM, id), false, e -> {
					Optional<ItemStackTemplate>[] sides = new Optional[4];
					for (int k = 0; k < 4; k++) sides[k] = getters.get(k).apply(cur);
					Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(e.id()));
					sides[side] = e.id().equals("minecraft:brick") ? Optional.empty() : Optional.of(new ItemStackTemplate(item));
					ctx.commitAndRebuild(new PotDecorations(sides[0], sides[1], sides[2], sides[3]));
				});
			}
		}

		private static de.cubenation.itemstudio.ui.PictureList sherds() {
			List<RegistrySearchList.Entry> out = new ArrayList<>();
			for (RegistrySearchList.Entry e : Choices.items()) {
				if (e.id().equals("minecraft:brick") || e.id().endsWith("_pottery_sherd")) out.add(e);
			}
			out.sort((a, b) -> a.id().equals("minecraft:brick") ? -1 : b.id().equals("minecraft:brick") ? 1 : a.id().compareTo(b.id()));
			return de.cubenation.itemstudio.ui.PictureList.potSides(out, "sides", id -> {
				var pattern = new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id))).get(DataComponents.PROVIDES_POTTERY_PATTERN);
				return pattern == null ? null : pattern.value().assetId();
			});
		}
	}

	// ---------------------------------------------------------------- lodestone_tracker

	private static final class LodestoneModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.LODESTONE_TRACKER;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			LodestoneTracker cur = ctx.currentValue() instanceof LodestoneTracker t ? t : new LodestoneTracker(Optional.empty(), false);
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			boolean hasTarget = cur.target().isPresent();
			form.toggle("Has target", "OFF = the compass spins randomly.", hasTarget, v ->
				ctx.commitAndRebuild(new LodestoneTracker(v ? Optional.of(defaultTarget()) : Optional.empty(), cur.tracked())));
			if (hasTarget) {
				GlobalPos gp = cur.target().get();
				String dim = gp.dimension().identifier().toString();
				form.dropdown("Dimension", "The compass only points there while you are in this dimension.", dimensions(), dim,
					Choices.pretty(Choices.shortId(dim)), true, e -> {
						Identifier id = Identifier.tryParse(e.id());
						if (id != null) ctx.commitAndRebuild(new LodestoneTracker(
							Optional.of(GlobalPos.of(ResourceKey.create(Registries.DIMENSION, id), gp.pos())), cur.tracked()));
					});
				int[] pos = {gp.pos().getX(), gp.pos().getY(), gp.pos().getZ()};
				String[] axes = {"X", "Y", "Z"};
				for (int i = 0; i < 3; i++) {
					final int a = i;
					form.number(axes[i], axes[i] + " coordinate of the target", pos[i], -30_000_000, 30_000_000, 1, true, v -> {
						pos[a] = (int) v;
						ctx.onValueChanged().accept(new LodestoneTracker(
							Optional.of(GlobalPos.of(gp.dimension(), new BlockPos(pos[0], pos[1], pos[2]))), cur.tracked()));
					});
				}
				form.button("⌖ Use my position", "Target the block you are standing on", 0xFF60A5FA, () ->
					ctx.commitAndRebuild(new LodestoneTracker(Optional.of(defaultTarget()), cur.tracked())));
			}
			form.toggle("Tracked", "ON = the target is forgotten when there is no lodestone at it (like a compass used on a lodestone). "
				+ "OFF = points there regardless.", cur.tracked(), v -> ctx.commitAndRebuild(new LodestoneTracker(cur.target(), v)));
		}

		private static GlobalPos defaultTarget() {
			Minecraft mc = Minecraft.getInstance();
			if (mc.player != null && mc.level != null) {
				return GlobalPos.of(mc.level.dimension(), mc.player.blockPosition());
			}
			return GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO);
		}

		private static List<RegistrySearchList.Entry> dimensions() {
			List<String> ids = new ArrayList<>(List.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"));
			Minecraft mc = Minecraft.getInstance();
			if (mc.getConnection() != null) {
				for (ResourceKey<Level> k : mc.getConnection().levels()) {
					String id = k.identifier().toString();
					if (!ids.contains(id)) ids.add(id);
				}
			}
			List<RegistrySearchList.Entry> out = new ArrayList<>();
			for (String id : ids) out.add(RegistrySearchList.Entry.of(id, Choices.pretty(Choices.shortId(id))));
			return out;
		}
	}

	// ---------------------------------------------------------------- map_decorations

	/** Markers on a filled map: one block per marker with icon type, world position and rotation. */
	private static final class MapDecorationsModule implements ComponentEditorModule {
		/** Survives the rebuild after every change, so the selection stays. */
		private final java.util.Set<String> selection = new java.util.LinkedHashSet<>();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.MAP_DECORATIONS;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			java.util.Map<String, net.minecraft.world.item.component.MapDecorations.Entry> map = new java.util.LinkedHashMap<>(
				ctx.currentValue() instanceof net.minecraft.world.item.component.MapDecorations d ? d.decorations() : java.util.Map.of());
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.button("✦ Open Map Marker Studio…", "Big map, marker list, icon palette (drag icons onto the map)", 0xFF38BDF8, () -> {
				Minecraft mc = Minecraft.getInstance();
				mc.gui.setScreen(new de.cubenation.itemstudio.ui.MapMarkerStudioScreen(mc.gui.screen(), ctx.registries(), ctx.stack().get(),
					new net.minecraft.world.item.component.MapDecorations(map), ctx.onValueChanged()::accept));
			});
			List<RegistrySearchList.Entry> types = Choices.registry(ctx.registries(), Registries.MAP_DECORATION_TYPE);
			int cy = form.y() + 2;
			// fit the editor area: leave room for the two lines below; too small = only the studio button
			int size = Math.min(Math.min(width, 256), y + height - cy - 32);
			if (size < 64) {
				form.note(map.size() + (map.size() == 1 ? " marker." : " markers.") + " Not enough room for the map here: use the studio.");
				return;
			}
			MapMarkerCanvas canvas = new MapMarkerCanvas(x + (width - size) / 2, cy, size, map, ctx.stack().get(), new MapMarkerCanvas.Host() {
				@Override
				public void live() {
					ctx.onValueChanged().accept(new net.minecraft.world.item.component.MapDecorations(map));
				}

				@Override
				public void commit() {
					ctx.commitAndRebuild(new net.minecraft.world.item.component.MapDecorations(map));
				}

				@Override
				public void pickIcon(String currentTypeId, java.util.function.Consumer<net.minecraft.core.Holder<net.minecraft.world.level.saveddata.maps.MapDecorationType>> onPick) {
					de.cubenation.itemstudio.ui.PickerScreen.open("Select map icon", "Search…", types, currentTypeId, false, pick -> {
						Identifier id = Identifier.tryParse(pick.id());
						if (id != null) ctx.registries().lookupOrThrow(Registries.MAP_DECORATION_TYPE)
							.get(ResourceKey.create(Registries.MAP_DECORATION_TYPE, id)).ifPresent(onPick);
					});
				}

				@Override
				public net.minecraft.core.Holder<net.minecraft.world.level.saveddata.maps.MapDecorationType> defaultType() {
					return net.minecraft.world.level.saveddata.maps.MapDecorationTypes.RED_X;
				}

				@Override
				public java.util.Set<String> selection() {
					return selection;
				}
			});
			ctx.addWidget().accept(canvas);
			form.gap(size + 6);
			form.hint(map.size() + (map.size() == 1 ? " marker" : " markers") + " · right-click the map to add one",
				"Right-click: Add a marker, or more options for this one\nDrag: Move a marker, or draw a box to select several\nWheel: Turn it\nCtrl + Click: Select more");
			form.hint(canvas.areaInfo(), canvas.areaHelp());
		}
	}

	// ---------------------------------------------------------------- lock

	/**
	 * Container lock: only an item matching the predicate opens it. The form covers the common case (item type and
	 * exact name); other predicate parts (count, more components) are kept as they are.
	 */
	private static final class LockModule implements ComponentEditorModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.LOCK;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			CompoundTag tag = currentCompound(ctx);
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.note("Placed containers with this lock only open for a player holding a matching key item.");

			List<String> chosen = new ArrayList<>();
			if (tag.get("items") instanceof StringTag s) chosen.add(s.value());
			else for (Tag t : tag.getListOrEmpty("items")) if (t instanceof StringTag s) chosen.add(s.value());
			List<String> names = chosen.stream().map(id -> Choices.name(ctx.registries(), Registries.ITEM, id)).toList();
			form.valueButton("Items", "Which items open it: any number of items, or one tag. None chosen = any item, only the name counts."
					+ (names.size() > 1 ? "\n" + Choices.members(names, 20) : ""),
				names.isEmpty() ? "Any item" : names.size() == 1 ? names.getFirst() : names.size() + " items: " + String.join(", ", names), 0xFF38BDF8,
				() -> de.cubenation.itemstudio.ui.PickerScreen.openSeveral("Choose key items", Choices.withTags(Choices.items(), ctx.registries(), Registries.ITEM), chosen, null, ids -> {
					if (ids.isEmpty()) tag.remove("items");
					else if (ids.size() == 1) tag.putString("items", ids.iterator().next());
					else {
						ListTag list = new ListTag();
						for (String id : ids) list.add(StringTag.valueOf(id));
						tag.put("items", list);
					}
					commitTag(ctx, tag, true);
				})).withDropdownArrow();

			CompoundTag comps = tag.getCompound("components").orElse(new CompoundTag());
			Tag nameTag = comps.get("minecraft:custom_name");
			String name = nameTag instanceof StringTag s ? s.value() : "";
			boolean complexName = nameTag != null && !(nameTag instanceof StringTag);
			form.text("Custom name", "Exact name the key needs (rename it in an anvil). Empty = any name.", name, "e.g. Secret Key", 256, v -> {
				CompoundTag c = tag.getCompound("components").orElse(new CompoundTag());
				if (v.isEmpty()) c.remove("minecraft:custom_name");
				else c.putString("minecraft:custom_name", v);
				if (c.isEmpty()) tag.remove("components");
				else tag.put("components", c);
				commitTag(ctx, tag, false);
			});
			if (complexName) form.note("⚠ The current name is formatted text; typing replaces it with plain text.");
			if (tag.isEmpty()) form.note("⚠ No condition: any item opens it.");
			if (tag.contains("count") || tag.contains("predicates") || comps.size() > (nameTag != null ? 1 : 0)) {
				form.note("Other conditions of this lock are kept (edit them as SNBT).");
			}
		}
	}
}
