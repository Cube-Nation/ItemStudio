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
import net.minecraft.world.level.storage.loot.BuiltInLootTables;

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
		ctx.setStatusMessage().accept("Not accepted by the game: " + parsed.error().map(e -> e.message()).orElse("?"));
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
		private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_]{1,16}");

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.PROFILE;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			CompoundTag tag = currentCompound(ctx);
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading("Owner");

			String owner = tag.getString("name").orElse("");
			if (owner.isEmpty() && tag.get("id") instanceof IntArrayTag ia && ia.getAsIntArray().length == 4) {
				owner = UUIDUtil.uuidFromIntArray(ia.getAsIntArray()).toString();
			}
			// the lookup status survives the rebuild after a pick, as long as the owner is still the looked-up one
			if (statusFor == null || !statusFor.equalsIgnoreCase(owner)) {
				statusFor = null;
				detected[0] = describe(owner);
			}
			int pickW = 20;
			int fy = form.y();
			EditBox box = new EditBox(ctx.font(), x, fy, width - pickW - 2, 18, Component.literal("Owner"));
			box.setMaxLength(40);
			box.setHint(Component.literal("Player name or UUID").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
			box.setValue(owner);
			box.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
				"Name (e.g. Notch) or UUID, with or without dashes. The profile and skin are fetched from Mojang "
					+ "and stored on the item, so the head keeps its skin everywhere.")));
			box.setResponder(v -> {
				statusFor = null;
				detected[0] = describe(v);
				// wait until typing pauses, so partial names are not looked up (Mojang rate-limits lookups)
				int gen = ++fetchGen;
				java.util.concurrent.CompletableFuture.delayedExecutor(600, java.util.concurrent.TimeUnit.MILLISECONDS)
					.execute(() -> Minecraft.getInstance().execute(() -> {
						if (gen == fetchGen) resolveOwner(ctx, tag, v.trim(), null, gen, false);
					}));
			});
			ctx.addWidget().accept(box);
			ctx.addWidget().accept(FormBuilder.actionDropdown(ctx.font(), x + width - pickW, fy, pickW, "player", Choices.onlinePlayers(), "", false, e -> {
				String[] p = e.id().split("\\|", 2);
				resolveOwner(ctx, tag, p[0], p.length > 1 ? RichTextDocument.parseFlexibleUuid(p[1]) : null, ++fetchGen, true);
			}).withTooltipText("Pick yourself or an online player"));
			form.gap(22);
			form.dynamicNote(() -> Component.literal(detected[0]));

			form.heading("Custom skin (optional)");
			String texValue = textureValue(tag);
			form.text("Texture value", "Base64 \"Value\" from a head database (e.g. minecraft-heads.com), or a "
					+ "http://textures.minecraft.net/texture/… URL. Shows that skin without needing the player. Leave empty to use the owner's skin.",
				texValue, "Paste value or skin URL", 32767, v -> {
					setTexture(tag, v.trim());
					commitTag(ctx, tag, false);
				});

			form.heading("Resource pack override (optional)");
			form.text("Texture", "Skin texture from a resource pack (namespace:path, e.g. minecraft:entity/player/wide/steve). Overrides the skin above.",
				tag.getString("texture").orElse(""), "namespace:path", 256, v -> {
					if (v.isBlank()) tag.remove("texture");
					else tag.putString("texture", v.trim());
					commitTag(ctx, tag, false);
				});
			String model = tag.getString("model").orElse("");
			form.dropdown("Model", "Arm width of the skin (only matters for the texture override).",
				List.of(RegistrySearchList.Entry.of("", "Default"), RegistrySearchList.Entry.of("wide", "Wide (Steve)"),
					RegistrySearchList.Entry.of("slim", "Slim (Alex)")),
				model, model.isEmpty() ? "Default" : model, false, e -> {
					if (e.id().isEmpty()) tag.remove("model");
					else tag.putString("model", e.id());
					commitTag(ctx, tag, true);
				});
		}

		private int fetchGen;
		/** Status line ("✔ Player name", "… Looking up", ...); kept by the module so a rebuild does not reset it. */
		private final String[] detected = {""};
		/** Owner the status belongs to (null = status is just the input check). */
		private String statusFor;

		/**
		 * Stores the owner and fetches the full profile (UUID, exact name, signed skin) from Mojang. Until the answer
		 * arrives, the item holds the plain name/UUID; if the lookup fails, that stays (the game may resolve it later).
		 */
		private void resolveOwner(EditorContext ctx, CompoundTag tag, String value, UUID knownId, int gen, boolean rebuild) {
			String desc = describe(value);
			if (value.isEmpty() || desc.startsWith("⚠")) {
				applyOwner(tag, value, knownId);
				commitTag(ctx, tag, rebuild);
				detected[0] = desc;
				return;
			}
			// set before committing: a rebuild must keep showing the lookup
			statusFor = value;
			detected[0] = "… Looking up " + value + " at Mojang";
			applyOwner(tag, value, knownId);
			commitTag(ctx, tag, rebuild);
			// only a newer lookup cancels this one (not the picker closing or the editor rebuilding)
			de.cubenation.itemstudio.ui.ProfileFetcher.fetch(knownId != null ? knownId.toString() : value, result -> {
				if (gen != fetchGen) return;
				if (result.isEmpty()) {
					detected[0] = "⚠ No Minecraft account found for " + value + " (kept as typed)";
					return;
				}
				var resolved = net.minecraft.world.item.component.ResolvableProfile.createResolved(result.get());
				Tag enc = ComponentCodecHelper.encodeToNbt(DataComponents.PROFILE, resolved, ctx.registries()).result().orElse(null);
				if (!(enc instanceof CompoundTag full)) return;
				boolean customSkin = !textureValue(tag).isEmpty();
				tag.remove("name");
				tag.remove("id");
				for (String k : new String[]{"name", "id"}) {
					if (full.get(k) != null) tag.put(k, full.get(k).copy());
				}
				if (!customSkin) {
					if (full.get("properties") != null) tag.put("properties", full.get("properties").copy());
					else tag.remove("properties");
				}
				statusFor = result.get().name();
				detected[0] = "✔ " + result.get().name() + ": profile and skin fetched";
				// rebuild so the owner field shows the exact name from Mojang
				commitTag(ctx, tag, rebuild);
			});
		}

		private static String describe(String v) {
			String t = v == null ? "" : v.trim();
			if (t.isEmpty()) return "No owner: uses the custom skin below, or Steve/Alex.";
			if (RichTextDocument.parseFlexibleUuid(t) != null) return "✔ UUID";
			if (NAME.matcher(t).matches()) return "✔ Player name";
			return "⚠ Not a valid name (1–16 letters, digits, _) or UUID";
		}

		private static void applyOwner(CompoundTag tag, String value, UUID knownId) {
			tag.remove("name");
			tag.remove("id");
			// a skin fetched for the previous owner (signed by Mojang) no longer applies; a pasted custom skin stays
			if (tag.get("properties") instanceof ListTag l && hasSigned(l)) tag.remove("properties");
			UUID uuid = knownId != null ? knownId : RichTextDocument.parseFlexibleUuid(value);
			if (knownId != null || uuid == null) {
				if (NAME.matcher(value).matches()) tag.putString("name", value);
			}
			if (uuid != null) tag.put("id", new IntArrayTag(UUIDUtil.uuidToIntArray(uuid)));
		}

		private static boolean hasSigned(ListTag list) {
			for (Tag t : list) {
				if (t instanceof CompoundTag p && p.get("signature") != null) return true;
			}
			return false;
		}

		/** The pasted custom skin; a skin fetched from Mojang (signed) is not shown as "custom". */
		private static String textureValue(CompoundTag tag) {
			if (tag.get("properties") instanceof ListTag list && !hasSigned(list)) {
				for (Tag t : list) {
					if (t instanceof CompoundTag p && "textures".equals(p.getString("name").orElse(""))) {
						return p.getString("value").orElse("");
					}
				}
			}
			return "";
		}

		/** Stores the base64 textures property; a skin URL is wrapped into the JSON the game expects. */
		private static void setTexture(CompoundTag tag, String v) {
			if (v.isEmpty()) {
				tag.remove("properties");
				return;
			}
			String value = v;
			if (v.startsWith("http://") || v.startsWith("https://")) {
				String url = v.replace("https://", "http://");
				value = Base64.getEncoder().encodeToString(("{\"textures\":{\"SKIN\":{\"url\":\"" + url + "\"}}}").getBytes(StandardCharsets.UTF_8));
			}
			CompoundTag prop = new CompoundTag();
			prop.putString("name", "textures");
			prop.putString("value", value);
			ListTag list = new ListTag();
			list.add(prop);
			tag.put("properties", list);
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
			SeededContainerLoot cur = ctx.currentValue() instanceof SeededContainerLoot l ? l
				: new SeededContainerLoot(BuiltInLootTables.SIMPLE_DUNGEON, 0L);
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			String table = cur.lootTable().identifier().toString();
			form.dropdown("Loot table", "Filled in when the container is placed and opened for the first time. "
					+ "Chest tables first; data pack tables can be typed.", lootTables(), table, Choices.shortId(table), true, e -> {
					Identifier id = Identifier.tryParse(e.id());
					if (id != null) ctx.commitAndRebuild(new SeededContainerLoot(ResourceKey.create(Registries.LOOT_TABLE, id), cur.seed()));
				});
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

		private static List<RegistrySearchList.Entry> lootTables() {
			List<String> ids = new ArrayList<>();
			for (ResourceKey<?> k : BuiltInLootTables.all()) ids.add(k.identifier().toString());
			ids.sort((a, b) -> {
				boolean ca = a.contains(":chests/"), cb = b.contains(":chests/");
				return ca != cb ? (ca ? -1 : 1) : a.compareTo(b);
			});
			List<RegistrySearchList.Entry> out = new ArrayList<>();
			for (String id : ids) out.add(RegistrySearchList.Entry.of(id, Choices.shortId(id)));
			return out;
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
			ctx.addWidget().accept(FormBuilder.actionDropdown(ctx.font(), x, form.y(), width, "recipe", Choices.items(), "+ Add recipe", true, e -> {
				Identifier id = Identifier.tryParse(e.id());
				if (id == null) return;
				ResourceKey<net.minecraft.world.item.crafting.Recipe<?>> key = ResourceKey.create(Registries.RECIPE, id);
				if (!cur.contains(key)) cur.add(key);
				ctx.commitAndRebuild(List.copyOf(cur));
			}).withTooltipText("Pick an item (its recipe id) or type a data pack recipe id"));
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
			List<RegistrySearchList.Entry> options = sherds();
			String[] names = {"Back", "Left", "Right", "Front"};
			List<Function<PotDecorations, Optional<ItemStackTemplate>>> getters = List.of(
				PotDecorations::back, PotDecorations::left, PotDecorations::right, PotDecorations::front);
			for (int i = 0; i < 4; i++) {
				final int side = i;
				String id = getters.get(i).apply(cur).map(t -> BuiltInRegistries.ITEM.getKey(t.typeHolder().value()).toString()).orElse("minecraft:brick");
				form.dropdown(names[i], names[i] + " side of the pot", options, id, Choices.pretty(Choices.shortId(id)), false, e -> {
					Optional<ItemStackTemplate>[] sides = new Optional[4];
					for (int k = 0; k < 4; k++) sides[k] = getters.get(k).apply(cur);
					Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(e.id()));
					sides[side] = e.id().equals("minecraft:brick") ? Optional.empty() : Optional.of(new ItemStackTemplate(item));
					ctx.commitAndRebuild(new PotDecorations(sides[0], sides[1], sides[2], sides[3]));
				});
			}
		}

		private static List<RegistrySearchList.Entry> sherds() {
			List<RegistrySearchList.Entry> out = new ArrayList<>();
			for (RegistrySearchList.Entry e : Choices.items()) {
				if (e.id().equals("minecraft:brick") || e.id().endsWith("_pottery_sherd")) out.add(e);
			}
			out.sort((a, b) -> a.id().equals("minecraft:brick") ? -1 : b.id().equals("minecraft:brick") ? 1 : a.id().compareTo(b.id()));
			return out;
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
			form.toggle("Needs lodestone", "ON = the target is forgotten when there is no lodestone at it (like a compass used on a lodestone). "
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
			// fit the editor area: leave room for the note below; too small = only the studio button
			int size = Math.min(Math.min(width, 256), y + height - cy - 44);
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
			form.note(canvas.areaInfo());
			form.note(map.size() + (map.size() == 1 ? " marker. " : " markers. ") + "Drag to move, wheel turns, right-click for more "
				+ "(also on empty spots to add one, and \"Map centre…\" if the map's position is only guessed). Ctrl+click or drag a box to move several at once. A marker only shows in game while it lies inside the map's area.");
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

			String item = tag.get("items") instanceof StringTag s ? s.value() : "";
			List<RegistrySearchList.Entry> items = new ArrayList<>();
			items.add(RegistrySearchList.Entry.of("", "Any item"));
			items.addAll(Choices.items());
			form.dropdown("Key item", "Item type the key must be. \"Any item\" = only the name counts.", items, item,
				item.isEmpty() ? "Any item" : Choices.pretty(Choices.shortId(item)), true, e -> {
					if (e.id().isEmpty()) tag.remove("items");
					else tag.putString("items", e.id());
					commitTag(ctx, tag, true);
				});

			CompoundTag comps = tag.getCompound("components").orElse(new CompoundTag());
			Tag nameTag = comps.get("minecraft:custom_name");
			String name = nameTag instanceof StringTag s ? s.value() : "";
			boolean complexName = nameTag != null && !(nameTag instanceof StringTag);
			form.text("Key name", "Exact name the key needs (rename it in an anvil). Empty = any name.", name, "e.g. Secret Key", 256, v -> {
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
