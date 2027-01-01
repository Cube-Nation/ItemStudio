package de.cubenation.itemstudio.gametest;

import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import it.unimi.dsi.fastutil.ints.IntList;
import de.cubenation.itemstudio.ui.LoreStudioScreen;
import de.cubenation.itemstudio.ui.NbtStudioScreen;
import de.cubenation.itemstudio.ui.CustomModelDataStudioScreen;
import de.cubenation.itemstudio.ui.FireworksStudioScreen;
import de.cubenation.itemstudio.ui.PotionStudioScreen;
import de.cubenation.itemstudio.ui.EquippableStudioScreen;
import de.cubenation.itemstudio.ui.KineticWeaponStudioScreen;
import de.cubenation.itemstudio.ui.BlocksAttacksStudioScreen;
import de.cubenation.itemstudio.ui.ConsumableStudioScreen;
import de.cubenation.itemstudio.ui.ToolStudioScreen;
import de.cubenation.itemstudio.ui.EnchantmentStudioScreen;
import de.cubenation.itemstudio.MiniMessageParser;
import de.cubenation.itemstudio.SyncHandler;
import de.cubenation.itemstudio.ui.AttributeStudioScreen;
import de.cubenation.itemstudio.ui.BannerStudioScreen;
import de.cubenation.itemstudio.ui.BookStudioScreen;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.ItemSetup;
import de.cubenation.itemstudio.ui.ItemSetupScreen;
import de.cubenation.itemstudio.ui.ItemSetups;
import de.cubenation.itemstudio.ui.ItemComponentInspectorScreen;
import de.cubenation.itemstudio.ui.LoreText;
import de.cubenation.itemstudio.ui.MapMarkerStudioScreen;
import de.cubenation.itemstudio.ui.SignPreview;
import de.cubenation.itemstudio.ui.SlotPickerScreen;
import de.cubenation.itemstudio.ui.TextCapabilities;
import de.cubenation.itemstudio.ui.TextPreview;
import de.cubenation.itemstudio.ui.TextStudioScreen;
import de.cubenation.itemstudio.ui.sound.SoundPreviewPlayer;
import de.cubenation.itemstudio.ui.sound.SoundStudioScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.MapDecorations;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Opens the main screens in a test world and saves a screenshot of each, once per wanted {@link Profile}.
 * The README profile goes to screenshots/ (copied to docs/screenshots by ./gradlew updateScreenshots); the
 * other profiles go to screenshots/layout/&lt;name&gt;/ to check the layout on smaller GUI sizes.
 * Run: ./gradlew runClientGameTest. Opens a Minecraft window for about a minute; don't click into it.
 */
public class ScreenshotTest implements FabricClientGameTest {
	/**
	 * Window size and GUI scale. The layout only depends on the GUI size (window / scale), so a small window at
	 * scale 2 shows what a large monitor at a high scale shows, and fits on any screen.
	 */
	private record Profile(String dir, int width, int height, int guiScale) {
		String label() {
			return (width / guiScale) + "x" + (height / guiScale) + " GUI";
		}
	}

	/**
	 * Optional filters, set by Gradle: {@code -Pshots=entity,pose} takes only screenshots whose name contains one of
	 * the words, {@code -Psizes=427} only the matching sizes (800, 480, 427). Without sizes, single screenshots are only
	 * taken in 480 (the smallest that has to look good), and everything in all of them.
	 */
	private static final List<String> SHOTS = filter("itemstudio.shots");
	private static final List<String> SIZES = filter("itemstudio.sizes");

	private static List<String> filter(String property) {
		String v = System.getProperty(property, "").trim();
		return v.isEmpty() ? List.of() : java.util.Arrays.stream(v.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList();
	}

	/** Same filter for the other client tests (by their check name). */
	static boolean wantedCheck(String name) {
		return wanted(name);
	}

	private static boolean wanted(String shot) {
		return SHOTS.isEmpty() || SHOTS.stream().anyMatch(shot::contains);
	}

	private static List<Profile> profiles() {
		List<String> sizes = !SIZES.isEmpty() ? SIZES : SHOTS.isEmpty() ? List.of("800x", "480x", "427x") : List.of("480x");
		return PROFILES.stream().filter(p -> sizes.stream().anyMatch(p.label()::contains)).toList();
	}

	private static final List<Profile> PROFILES = List.of(
		new Profile(null, 1600, 900, 2),                  // README: 800x450 GUI
		new Profile("layout/gui_480x270", 960, 540, 2),   // 1080p monitor at auto GUI scale (4)
		new Profile("layout/gui_427x240", 854, 480, 2));  // vanilla minimum window at scale 2

	// Neutral sample content anyone understands at a glance (English like the UI, no particular server)
	private static final String SWORD = "/give @a diamond_sword["
		+ "custom_name={text:'Legendary Sword',italic:false,color:'#7DD3FC',bold:true},"
		+ "lore=[{text:'Forged in the depths of the Nether.',italic:false,color:'gray'},"
		+ "{text:'Prize for the build contest winner',italic:true,color:'dark_purple'}],"
		+ "enchantments={sharpness:5,unbreaking:3,looting:3},"
		+ "rarity=epic,"
		+ "attribute_modifiers=[{type:'attack_damage',amount:9,operation:'add_value',id:'itemstudio:attack_damage_mainhand',slot:'mainhand'}]"
		+ "] 1";

	private static final String BANNER = "/give @a white_banner[banner_patterns=["
		+ "{pattern:'gradient_up',color:'blue'},"
		+ "{pattern:'stripe_bottom',color:'cyan'},"
		+ "{pattern:'triangles_bottom',color:'light_blue'},"
		+ "{pattern:'flower',color:'yellow'},"
		+ "{pattern:'border',color:'black'}"
		+ "]] 1";

	// Where the map for Map Marker Studio is drawn (x/z = centre of a map, so a multiple of 128)
	private static final String MAP_SEED = "cnstudio";
	private static final int MAP_X = -1280;
	private static final int MAP_Z = 768;

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runCommand("time set noon");
			world.getServer().runCommand("weather clear");
			world.getServer().runCommand(SWORD.substring(1));
			context.waitFor(mc -> mc.player != null && !mc.player.getMainHandItem().isEmpty());
			context.waitTicks(20);

			ItemStack sword = context.computeOnClient(mc -> mc.player.getMainHandItem().copy());
			world.getServer().runCommand("clear @a");
			world.getServer().runCommand(BANNER.substring(1));
			context.waitFor(mc -> mc.player.getMainHandItem().has(DataComponents.BANNER_PATTERNS));
			ItemStack banner = context.computeOnClient(mc -> mc.player.getMainHandItem().copy());
			world.getServer().runCommand("clear @a");
			world.getServer().runCommand(SWORD.substring(1));
			context.waitFor(mc -> mc.player.getMainHandItem().has(DataComponents.ENCHANTMENTS));
			for (Profile profile : profiles()) {
				shootAll(context, profile, sword, banner);
			}
			if (wanted("entity_types")) {
				// what the pictures cost: the same number of ticks with and without them
				long[] ms = new long[2];
				int[] fps = new int[2];
				for (int round = 0; round < 2; round++) {
					boolean open = round == 1;
					context.runOnClient(mc -> mc.gui.setScreen(open ? entityTypes("") : new de.cubenation.itemstudio.ui.TextStudioScreen(null)));
					context.waitTicks(20);
					long start = System.nanoTime();
					context.waitTicks(60);
					fps[round] = context.computeOnClient(Minecraft::getFps);
					ms[round] = (System.nanoTime() - start) / 1_000_000;
				}
				System.out.println("[types-test] 60 ticks: " + ms[0] + " ms, " + fps[0] + " fps in Text Studio; " + ms[1] + " ms, " + fps[1] + " fps with entity pictures");
			}
		}
		// The test world above is flat; the map needs real terrain (slow, so only when the map shot is wanted)
		if (!wanted("map_studio")) return;
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false)
			.adjustSettings(ui -> ui.setSeed(MAP_SEED)).create()) {
			ItemStack map = exploredMap(context, world, MAP_X, MAP_Z);
			for (Profile profile : profiles()) {
				Path dir = setWindow(context, profile);
				show(context, profile, dir, "map_studio", () -> new MapMarkerStudioScreen(null,
					Minecraft.getInstance().level.registryAccess(), map, sampleMarkers(), d -> { }));
				ItemStack marked = map.copy();
				marked.set(DataComponents.MAP_DECORATIONS, sampleMarkers());
				show(context, profile, dir, "map_studio_inspector", () -> inspector(marked, DataComponents.MAP_DECORATIONS));
			}
		}
	}

	/** Puts a fresh map around x/z into the player's hand and waits until it is filled in. */
	private static ItemStack exploredMap(ClientGameTestContext context, TestSingleplayerContext world, int x, int z) {
		world.getServer().runCommand("gamemode spectator @a");
		world.getServer().runCommand("tp @a " + x + " 160 " + z);
		world.getServer().runOnServer(server -> {
			ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
			player.setItemInHand(InteractionHand.MAIN_HAND, MapItem.create(player.level(), x, z, (byte) 0, true, false));
		});
		context.waitFor(mc -> {
			MapId id = mc.player.getMainHandItem().get(DataComponents.MAP_ID);
			MapItemSavedData data = id == null ? null : mc.level.getMapData(id);
			if (data == null) return false;
			for (byte color : data.colors) {
				if (color == 0) return false;
			}
			return true;
		}, 20 * 120);
		return context.computeOnClient(mc -> mc.player.getMainHandItem().copy());
	}

	static MapDecorations sampleMarkers() {
		Map<String, MapDecorations.Entry> markers = new LinkedHashMap<>();
		markers.put("treasure", marker(MapDecorationTypes.RED_X, 7, 30));
		markers.put("base", marker(MapDecorationTypes.BLUE_BANNER, -37, -28));
		markers.put("mine", marker(MapDecorationTypes.MINESHAFT, 38, -14));
		markers.put("monument", marker(MapDecorationTypes.OCEAN_MONUMENT, -32, 44));
		markers.put("trial_chambers", marker(MapDecorationTypes.TRIAL_CHAMBERS, 46, 22));
		return new MapDecorations(markers);
	}

	/** A marker dx/dz blocks from the centre of the map. */
	private static MapDecorations.Entry marker(Holder<MapDecorationType> type, int dx, int dz) {
		return new MapDecorations.Entry(type, MAP_X + dx + 0.5, MAP_Z + dz + 0.5, 180f);
	}

	/** Sets window size and GUI scale; returns the folder for this profile's screenshots. */
	private static Path setWindow(ClientGameTestContext context, Profile p) {
		context.runOnClient(mc -> {
			mc.options.guiScale().set(p.guiScale());
			// fixed window size: screens lay out for this size, so every run gives the same images
			mc.getWindow().setWindowed(p.width(), p.height());
		});
		context.waitFor(mc -> mc.getWindow().getWidth() == p.width() && mc.getWindow().getHeight() == p.height());
		context.waitTicks(5);
		return context.computeOnClient(mc -> {
			Path root = mc.gameDirectory.toPath().resolve("screenshots");
			return p.dir() == null ? root : root.resolve(p.dir());
		});
	}

	private static void shootAll(ClientGameTestContext context, Profile p, ItemStack sword, ItemStack banner) {
		Path dir = setWindow(context, p);
		Shooter show = (name, screen) -> show(context, p, dir, name, screen);

		// Inspector start page (Quick Setup) and with a component selected
		show.take("inspector", () -> inspector(sword, null));
		show.take("inspector_enchantments", () -> inspector(sword, DataComponents.ENCHANTMENTS));
		for (Item kind : java.util.List.of(Items.GOLDEN_APPLE, Items.DIAMOND_AXE, Items.LEATHER_CHESTPLATE, Items.SHIELD)) {
			String kindName = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(kind).getPath();
			show.take("kind_" + kindName, () -> inspector(new ItemStack(kind), null));
		}
		show.take("inspector_sulfur_bucket", () -> inspector(new ItemStack(Items.SULFUR_CUBE_BUCKET), null));
		// damage and max damage together: component editor (also with damage above the max), header popup, setups
		show.take("durability_editor", () -> inspector(worn(1200), DataComponents.DAMAGE));
		show.take("durability_above_max", () -> inspector(worn(5000), DataComponents.MAX_DAMAGE));
		show.take("durability_attributes", () -> new AttributeStudioScreen(null, worn(1200).get(DataComponents.ATTRIBUTE_MODIFIERS), m -> { }).withPreviewBase(worn(1200)));
		show.take("durability_button", () -> inspector(remainder(worn(1200)), DataComponents.USE_REMAINDER));
		show.take("durability_popup", () -> new de.cubenation.itemstudio.ui.DurabilityScreen(inspector(worn(400), null), worn(400), st -> { }));
		for (String setup : java.util.List.of("Custom Look", "Durability & Stacking", "Tool")) {
			show.take("durability_" + (setup.startsWith("Custom") ? "look" : setup.equals("Tool") ? "tool" : "setup"), () -> new ItemSetupScreen(null, null,
				ItemSetups.all().stream().filter(st -> st.name.equals(setup)).findFirst().orElseThrow(), worn(400),
				Minecraft.getInstance().level.registryAccess(), st -> { }));
		}
		// every footer button at once: a long component name and something to paste; the SNBT view has Copy SNBT
		show.take("inspector_copy", () -> {
			de.cubenation.itemstudio.ComponentClipboard.copy(sword.getComponentsPatch(), Minecraft.getInstance().level.registryAccess());
			return inspector(sword, DataComponents.ATTRIBUTE_MODIFIERS);
		});
		// ticked components with their footer buttons, every badge of the list
		show.take("inspector_ticked", () -> {
			de.cubenation.itemstudio.ComponentClipboard.copy(sword.getComponentsPatch(), Minecraft.getInstance().level.registryAccess());
			ItemStack stack = sword.copy();
			stack.remove(DataComponents.BREAK_SOUND);
			Screen screen = inspector(stack, DataComponents.ATTRIBUTE_MODIFIERS);
			try {
				Field f = ItemComponentInspectorScreen.class.getDeclaredField("multiSelectedTypes");
				f.setAccessible(true);
				f.set(screen, new java.util.LinkedHashSet<>(java.util.List.of(DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.ENCHANTMENTS, DataComponents.LORE)));
			} catch (ReflectiveOperationException e) {
				throw new RuntimeException(e);
			}
			return screen;
		});
		// tooltip of the first row's badge, with the default value
		show(context, p, dir, "inspector_badge", () -> inspector(sword, DataComponents.ATTRIBUTE_MODIFIERS), () -> {
			double[] at = context.computeOnClient(mc -> {
				try {
					int[] list = new int[3];
					String[] names = {"listX", "listW", "listY"};
					for (int i = 0; i < 3; i++) {
						Field f = ItemComponentInspectorScreen.class.getDeclaredField(names[i]);
						f.setAccessible(true);
						list[i] = f.getInt(mc.gui.screen());
					}
					double scale = mc.getWindow().getGuiScale();
					return new double[]{(list[0] + list[1] - 11) * scale, (list[2] + 8) * scale};
				} catch (ReflectiveOperationException e) {
					throw new RuntimeException(e);
				}
			});
			context.getInput().setCursorPos(at[0], at[1]);
		});
		show.take("inspector_copy_snbt", () -> {
			Screen screen = inspector(sword, DataComponents.ATTRIBUTE_MODIFIERS);
			try {
				Field f = ItemComponentInspectorScreen.class.getDeclaredField("forceSnbtMode");
				f.setAccessible(true);
				f.set(screen, true);
			} catch (ReflectiveOperationException e) {
				throw new RuntimeException(e);
			}
			return screen;
		});

		studios(show, sword);

		// Text Studio with a styled message
		show.take("text_studio", () -> new TextStudioScreen(null,
			"<b><gradient:#7DD3FC:#C084FC>Welcome to the server!</gradient></b>\n"
				+ "<gray>Be friendly and have fun. Please read the "
				+ "<hover:show_text:'<green>Opens the rules'><click:run_command:'/rules'><u><aqua>rules</aqua></u></click></hover>"
				+ " first; press <key:key.inventory> for your inventory.</gray>\n"
				+ "<shadow:#80000000><gold>★ Happy building ★</gold></shadow>",
			TextCapabilities.FULL, null).withPreview(TextPreview.chat()));

		// Lore of the sword in one Text Studio, tooltip preview at the side
		show.take("lore_studio", () -> {
			ItemLore lore = sword.getOrDefault(DataComponents.LORE, ItemLore.EMPTY);
			LoreText.openStudio(null, sword, lore.lines(), l -> { });
			return Minecraft.getInstance().gui.screen();
		});

		// Quick Setup: the "Weapon" form with live item preview (second step after the tile overview)
		show.take("quick_setup_weapon", () -> {
			ItemSetup weapon = ItemSetups.all().stream().filter(st -> st.name.equals("Weapon")).findFirst().orElseThrow();
			HolderLookup.Provider regs = Minecraft.getInstance().level.registryAccess();
			return new ItemSetupScreen(null, null, weapon, new ItemStack(Items.IRON_SWORD), regs, st -> { });
		});

		// Attribute Studio with the sword's own modifiers
		show.take("attribute_studio", () -> new AttributeStudioScreen(null,
			sword.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY), m -> { })
			.withPreviewBase(sword));

		// Slot picker (multi mode) as used by the Attribute Studio
		show.take("slot_picker_armor", () -> new SlotPickerScreen(null, "Select slot", java.util.Set.of("head"), false,
			java.util.Set.of("head", "chest", "legs", "feet"), s -> { }));
		show.take("slot_picker", () -> new SlotPickerScreen(null, "Select slot", java.util.Set.of("mainhand", "head"), true, null, set -> { }));

		// Entity Studio: a zombie egg (general fields), an armor stand and a mannequin (their own tab)
		net.minecraft.nbt.CompoundTag zombie = new net.minecraft.nbt.CompoundTag();
		zombie.putBoolean("NoAI", true);
		zombie.putBoolean("Glowing", true);
		show.take("entity_studio", () -> new de.cubenation.itemstudio.ui.EntityDataStudioScreen(null, Minecraft.getInstance().level.registryAccess(),
			net.minecraft.world.entity.EntityTypes.ZOMBIE, zombie, true, (t, d) -> { }));
		net.minecraft.nbt.CompoundTag stand = new net.minecraft.nbt.CompoundTag();
		stand.putBoolean("ShowArms", true);
		stand.putBoolean("NoBasePlate", true);
		stand.put("Pose", de.cubenation.itemstudio.entity.EntityFields.poseTag(new float[][]{
			{0, 0, 0}, {0, 0, 0}, {-10, 0, -10}, {-160, 0, 20}, {-1, 0, -1}, {1, 0, 1}}));
		show.take("entity_armor_stand", () -> entityTab(new de.cubenation.itemstudio.ui.EntityDataStudioScreen(null, Minecraft.getInstance().level.registryAccess(),
			net.minecraft.world.entity.EntityTypes.ARMOR_STAND, stand, t -> { }), 2));
		net.minecraft.nbt.CompoundTag mannequin = new net.minecraft.nbt.CompoundTag();
		mannequin.putString("pose", "crouching");
		show.take("entity_mannequin", () -> entityTab(new de.cubenation.itemstudio.ui.EntityDataStudioScreen(null, Minecraft.getInstance().level.registryAccess(),
			net.minecraft.world.entity.EntityTypes.MANNEQUIN, mannequin, t -> { }), 2));
		show.take("entity_pose", () -> new de.cubenation.itemstudio.ui.PoseScreen(null, new de.cubenation.itemstudio.entity.EntityEdit(stand.copy(),
			de.cubenation.itemstudio.entity.EntityProbe.of(net.minecraft.world.entity.EntityTypes.ARMOR_STAND),
			Minecraft.getInstance().level.registryAccess()), () -> { }));
		show.take("entity_equipment", () -> {
			var reg = Minecraft.getInstance().level.registryAccess();
			var ops = reg.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
			net.minecraft.nbt.CompoundTag eq = new net.minecraft.nbt.CompoundTag();
			eq.put("head", net.minecraft.world.item.ItemStack.CODEC.encodeStart(ops, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_HELMET)).getOrThrow());
			eq.put("mainhand", net.minecraft.world.item.ItemStack.CODEC.encodeStart(ops, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD)).getOrThrow());
			net.minecraft.nbt.CompoundTag data = new net.minecraft.nbt.CompoundTag();
			data.put("equipment", eq);
			return new de.cubenation.itemstudio.ui.EquipmentScreen(null, new de.cubenation.itemstudio.entity.EntityEdit(data,
				de.cubenation.itemstudio.entity.EntityProbe.of(net.minecraft.world.entity.EntityTypes.ZOMBIE), reg), false, t -> { });
		});

		show.take("container_studio", () -> new de.cubenation.itemstudio.ui.ItemListStudioScreen(null,
			de.cubenation.itemstudio.ui.ItemListStudioScreen.Mode.CONTAINER, java.util.List.of(
				new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 12), net.minecraft.world.item.ItemStack.EMPTY,
				sword.copy(), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TORCH, 64)), 27, l -> { }));
		show.take("item_slot", () -> new de.cubenation.itemstudio.ui.ItemSlotScreen(null, "Remainder item",
			"The item left in the slot after this item is used up.", new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOWL),
			99, false, null, s -> { }));
		show.take("trash_popup", () -> {
			setStatic(de.cubenation.itemstudio.ui.ItemPalette.class, "searchTab", false);
			de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.clear();
			for (var it : java.util.List.of(net.minecraft.world.item.Items.GOLDEN_APPLE, net.minecraft.world.item.Items.ELYTRA,
				net.minecraft.world.item.Items.TNT, net.minecraft.world.item.Items.CAKE)) {
				de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.add(new net.minecraft.world.item.ItemStack(it, it == net.minecraft.world.item.Items.TNT ? 32 : 1));
			}
			var screen = new de.cubenation.itemstudio.ui.ItemListStudioScreen(null,
				de.cubenation.itemstudio.ui.ItemListStudioScreen.Mode.CONTAINER, java.util.List.of(
					new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 12)), 27, l -> { });
			try {
				Field pf = de.cubenation.itemstudio.ui.SlotScreen.class.getDeclaredField("palette");
				pf.setAccessible(true);
				Object palette = pf.get(screen);
				Field open = palette.getClass().getDeclaredField("binOpen");
				open.setAccessible(true);
				open.set(palette, true);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			return screen;
		});
		show.take("item_search", () -> {
			setStatic(de.cubenation.itemstudio.ui.ItemPalette.class, "searchTab", true);
			setStatic(de.cubenation.itemstudio.ui.ItemPalette.class, "query", "sword");
			return new de.cubenation.itemstudio.ui.ItemListStudioScreen(null,
				de.cubenation.itemstudio.ui.ItemListStudioScreen.Mode.BUNDLE, java.util.List.of(
					new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW, 16)), l -> { });
		});

		show.take("item_library", () -> {
			setStatic(de.cubenation.itemstudio.ui.ItemPalette.class, "searchTab", false);
			fillLibrary(sword);
			de.cubenation.itemstudio.library.LibraryScreen.open(null);
			return Minecraft.getInstance().gui.screen();
		});
		show.take("settings", () -> new de.cubenation.itemstudio.ModConfigScreen(null, 1));
		show.take("settings_general", () -> new de.cubenation.itemstudio.ModConfigScreen(null));
		show.take("settings_text", () -> new de.cubenation.itemstudio.ModConfigScreen(null, 2));
		show.take("library_popup", () -> {
			var mc = Minecraft.getInstance();
			var creative = new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(mc.player,
				mc.player.connection.enabledFeatures(), false);
			mc.gui.setScreen(creative);
			PreviewInteractionTest.invoke(PreviewInteractionTest.field(null, de.cubenation.itemstudio.ContainerTools.class, "popup"), "setOpen", true);
			return creative;
		});
		show.take("library_tab", () -> {
			setStatic(de.cubenation.itemstudio.ui.ItemPalette.class, "libraryTab", true);
			return new de.cubenation.itemstudio.ui.ItemListStudioScreen(null,
				de.cubenation.itemstudio.ui.ItemListStudioScreen.Mode.CONTAINER, java.util.List.of(
					new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 12)), 27, l -> { });
		});

		// Sign text in Text Studio with the real sign as preview
		show.take("sign_studio", () -> new TextStudioScreen(null,
			"<b><dark_green>★ Mining World ★</dark_green></b>\n"
				+ "<gray>Resets monthly</gray>\n"
				+ "<gradient:#B45309:#7C2D12>Right-click to join</gradient>\n"
				+ "<u><dark_blue>/warp mine</dark_blue></u>",
			TextCapabilities.SIGN, null).withPreview(TextPreview.sign(new SignPreview.Look("cherry", false, DyeColor.BLACK, false))));

		// Banner Studio with a layered pattern and the live banner preview
		show.take("banner_studio", () -> new BannerStudioScreen(null, Minecraft.getInstance().level.registryAccess(),
			banner.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY), b -> { })
			.withBaseColor(BannerStudioScreen.baseColorOf(banner)));

		// Book Studio with real pages
		show.take("book_studio", () -> BookStudioScreen.written(null, null, sampleBook(), b -> { }));

		// Sound Studio: search for "dragon", a sound with several variants, stopped partway through
		show(context, p, dir, "sound_studio", () -> {
			SoundStudioScreen.open(null, Choices.sounds(), "minecraft:entity.ender_dragon.growl", true, e -> { });
			return Minecraft.getInstance().gui.screen();
		}, () -> {
			context.waitFor(mc -> soundPlayer(mc.gui.screen()).ready());
			context.runOnClient(mc -> {
				SoundPreviewPlayer player = soundPlayer(mc.gui.screen());
				player.seek(player.duration() * 0.4);
				mc.gui.screen().children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
					.findFirst().orElseThrow().setValue("dragon");
			});
		});
	}

	private interface Shooter {
		void take(String name, Supplier<Screen> screen);
	}

	/** The preview stopped at a tick, so that the picture is the same every time. */
	private static FireworksStudioScreen fireworkAt(float ticks, FireworksStudioScreen screen) {
		try {
			Field preview = FireworksStudioScreen.class.getDeclaredField("preview");
			preview.setAccessible(true);
			Object p = preview.get(screen);
			Field time = p.getClass().getDeclaredField("ticks"), playing = p.getClass().getDeclaredField("playing"), length = p.getClass().getDeclaredField("length");
			time.setAccessible(true);
			playing.setAccessible(true);
			length.setAccessible(true);
			length.set(p, 100);
			time.set(p, ticks);
			playing.set(p, false);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		return screen;
	}

	/** The studios that aren't in the README, with the values of vanilla items ("-Pshots=studio_"). */
	private static void studios(Shooter show, ItemStack sword) {
		show.take("studio_enchantment", () -> new EnchantmentStudioScreen(null, registries(), sword.get(DataComponents.ENCHANTMENTS), v -> { }));
		show.take("studio_tool", () -> new ToolStudioScreen(null, registries(), new ItemStack(Items.DIAMOND_PICKAXE).get(DataComponents.TOOL), v -> { }));
		show.take("studio_consumable", () -> new ConsumableStudioScreen(null, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE).get(DataComponents.CONSUMABLE), v -> { }));
		show.take("studio_blocks_attacks", () -> new BlocksAttacksStudioScreen(null, registries(), new ItemStack(Items.SHIELD).get(DataComponents.BLOCKS_ATTACKS), v -> { }));
		show.take("studio_kinetic", () -> new KineticWeaponStudioScreen(null, new ItemStack(Items.IRON_SPEAR).get(DataComponents.KINETIC_WEAPON), v -> { }));
		show.take("studio_equippable", () -> new EquippableStudioScreen(null, registries(), new ItemStack(Items.ELYTRA).get(DataComponents.EQUIPPABLE), v -> { }));
		show.take("studio_potion", () -> new PotionStudioScreen(null, new PotionContents(java.util.Optional.of(Potions.TURTLE_MASTER), java.util.Optional.of(0x9B4DCA),
			java.util.List.of(new MobEffectInstance(MobEffects.SPEED, 600, 1), new MobEffectInstance(MobEffects.GLOWING, 200)), java.util.Optional.empty()), v -> { }));
		show.take("studio_color_picker", () -> new de.cubenation.itemstudio.ui.ColorPickerScreen(null, "Potion color", 0x9B4DCA,
			net.minecraft.world.item.DyeColor::getFireworkColor, c -> { }));
		show.take("studio_color_picker_oklch", () -> {
			de.cubenation.itemstudio.ModConfig.get().colorPickerMode = 2;
			de.cubenation.itemstudio.ModConfig.get().recentColors = new java.util.ArrayList<>(List.of("#FF8800", "#3AB3DA"));
			return new de.cubenation.itemstudio.ui.ColorPickerScreen(null, "Potion color", 0x9B4DCA, net.minecraft.world.item.DyeColor::getFireworkColor, c -> { });
		});
		show.take("studio_color_picker_text", () -> {
			de.cubenation.itemstudio.ModConfig.get().colorPickerMode = 0;
			TextStudioScreen screen = new TextStudioScreen(null, "Text", de.cubenation.itemstudio.ui.TextCapabilities.FULL, null);
			try {
				Field popover = TextStudioScreen.class.getDeclaredField("activePopover");
				popover.setAccessible(true);
				for (Object kind : popover.getType().getEnumConstants()) if (kind.toString().equals("HEX")) popover.set(screen, kind);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			return screen;
		});
		show.take("studio_color_picker_shadow", () -> {
			de.cubenation.itemstudio.ModConfig.get().colorPickerMode = 0;
			TextStudioScreen screen = new TextStudioScreen(null, "Text", de.cubenation.itemstudio.ui.TextCapabilities.FULL, null);
			try {
				Field popover = TextStudioScreen.class.getDeclaredField("activePopover");
				popover.setAccessible(true);
				for (Object kind : popover.getType().getEnumConstants()) if (kind.toString().equals("HEX")) popover.set(screen, kind);
				Field shadow = TextStudioScreen.class.getDeclaredField("popoverForShadow");
				shadow.setAccessible(true);
				shadow.set(screen, true);
				Field alpha = TextStudioScreen.class.getDeclaredField("pickerAlpha");
				alpha.setAccessible(true);
				alpha.set(screen, 0xA0);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			return screen;
		});
		show.take("studio_text_shadow", () -> {
			TextStudioScreen screen = new TextStudioScreen(null, "<black>Black</black> <dark_blue>dark blue</dark_blue> <white>white</white> <gold><shadow:#0000FFFF>shadow</shadow></gold>", de.cubenation.itemstudio.ui.TextCapabilities.FULL, null);
			try {
				Field popover = TextStudioScreen.class.getDeclaredField("activePopover");
				popover.setAccessible(true);
				for (Object kind : popover.getType().getEnumConstants()) if (kind.toString().equals("SHADOW")) popover.set(screen, kind);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			return screen;
		});
		show.take("studio_fireworks", () -> fireworkAt(18, new FireworksStudioScreen(null, new Fireworks(2, java.util.List.of(
			new FireworkExplosion(FireworkExplosion.Shape.STAR, IntList.of(0xFF0000, 0xFFAA00), IntList.of(0x0000FF), true, false),
			new FireworkExplosion(FireworkExplosion.Shape.CREEPER, IntList.of(0x00FF00), IntList.of(), false, true))), v -> { })));
		show.take("studio_firework_many", () -> fireworkAt(60, new FireworksStudioScreen(null, new Fireworks(1, java.util.Collections.nCopies(93,
			new FireworkExplosion(FireworkExplosion.Shape.BURST, IntList.of(0x7B2FBE, 0xABABAB, 0xDECF2A, 0xD88198, 0xB3312C, 0x253192, 0xF0F0F0), IntList.of(0x3366FF), true, true))), v -> { })));
		show.take("studio_firework_star", () -> fireworkAt(22, FireworksStudioScreen.forExplosion(null,
			new FireworkExplosion(FireworkExplosion.Shape.LARGE_BALL, IntList.of(0xFFAA00, 0xFF3333), IntList.of(0x3366FF), true, false), v -> { })));
		show.take("studio_model_data", () -> new CustomModelDataStudioScreen(null, new CustomModelData(java.util.List.of(1f, 2.5f), java.util.List.of(true),
			java.util.List.of("sword"), java.util.List.of(0xFF8800)), v -> { }));
		net.minecraft.nbt.CompoundTag nbt = new net.minecraft.nbt.CompoundTag();
		nbt.putString("name", "Test");
		nbt.putInt("level", 5);
		nbt.put("nested", nbt.copy());
		show.take("studio_nbt", () -> new NbtStudioScreen(null, "NBT Studio", nbt.copy(), v -> { }));
		String longPage = "a\n".repeat(16) + "aa\n" + "b\n".repeat(8) + "end";
		show.take("studio_book_quill", () -> BookStudioScreen.writable(null,
			new net.minecraft.world.item.component.WritableBookContent(List.of(Filterable.passThrough(longPage))), v -> { }));
		show.take("studio_rename", () -> openRename(new ItemStack(Items.DIAMOND_SWORD)));
		show.take("studio_rename_custom", () -> {
			ItemStack named = new ItemStack(Items.DIAMOND_SWORD);
			named.set(DataComponents.CUSTOM_NAME, Component.literal("Excalibur").withColor(0xFFAA00));
			return openRename(named);
		});
		show.take("studio_rename_egg", () -> openRename(new ItemStack(Items.CREEPER_SPAWN_EGG)));
		show.take("studio_rename_chest", () -> {
			ItemStack chest = new ItemStack(Items.CHEST);
			chest.set(DataComponents.CUSTOM_NAME, Component.literal("Loot"));
			Screen screen = openRename(chest);
			((net.minecraft.client.gui.components.AbstractButton) screen.children().stream().filter(w -> w instanceof net.minecraft.client.gui.components.AbstractButton b
				&& b.getMessage().getString().equals("Item name")).findFirst().orElseThrow()).onPress(null);
			return screen;
		});
		show.take("studio_rename_item", () -> {
			ItemStack named = new ItemStack(Items.DIAMOND_SWORD);
			named.set(DataComponents.ITEM_NAME, Component.literal("Excalibur"));
			return openRename(named);
		});
		// a tooltip longer than the column scrolls above the card, which stays at the bottom
		show.take("studio_rename_long", () -> {
			ItemStack named = new ItemStack(Items.DIAMOND_SWORD);
			named.set(DataComponents.ITEM_NAME, Component.literal("Excalibur"));
			List<Component> lore = new ArrayList<>();
			for (int i = 1; i <= 50; i++) lore.add(Component.literal("Lore line " + i + (i == 3 ? ", which is much wider than the column can show even when it is drawn at half its size, so it moves sideways" : "")));
			named.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(lore));
			return openRename(named);
		});
		show.take("studio_look_long", () -> {
			ItemStack stick = new ItemStack(Items.STICK);
			List<Component> lore = new ArrayList<>();
			for (int i = 1; i <= 30; i++) lore.add(Component.literal("A line of lore that is a bit wider than the preview, number " + i));
			stick.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(lore));
			return new ItemSetupScreen(null, null, ItemSetups.all().stream().filter(st -> st.name.equals("Custom Look")).findFirst().orElseThrow(), stick, registries(), st -> { });
		});
		show.take("studio_book_pages", () -> {
			BookStudioScreen book = BookStudioScreen.written(null, null, sampleBook(), b -> { });
			try {
				var edit = BookStudioScreen.class.getDeclaredMethod("editInTextStudio", int.class);
				edit.setAccessible(true);
				edit.invoke(book, 1);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			return Minecraft.getInstance().gui.screen();
		});
		show.take("studio_book_long", () -> BookStudioScreen.written(null, null, new WrittenBookContent(Filterable.passThrough("Long"), "Author", 0,
			List.of(Filterable.passThrough(Component.literal(longPage))), true), v -> { }));
		// an artist is only found by the names of the game, not by the sprite ids
		show.take("studio_sprites", () -> {
			try {
				Field f = de.cubenation.itemstudio.ui.SpritePickerScreen.class.getDeclaredField("savedSearchQuery");
				f.setAccessible(true);
				f.set(null, "zetterstrand 4×");
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			return new de.cubenation.itemstudio.ui.SpritePickerScreen(null, tag -> { });
		});
		show.take("studio_painting", () -> {
			ItemStack painting = new ItemStack(Items.PAINTING);
			painting.set(DataComponents.PAINTING_VARIANT, registries().lookupOrThrow(net.minecraft.core.registries.Registries.PAINTING_VARIANT)
				.getOrThrow(net.minecraft.world.entity.decoration.painting.PaintingVariants.SUNFLOWERS));
			return inspector(painting, DataComponents.PAINTING_VARIANT);
		});
		show.take("studio_weapon_list", () -> {
			checkWeaponTemplates();
			return new de.cubenation.itemstudio.ui.PickerScreen(null, "Select Based on", null,
				de.cubenation.itemstudio.ui.ItemTemplates.weapons(), "minecraft:trident", false, e -> { });
		});
		show.take("studio_totem_setup", () -> new ItemSetupScreen(null, null, ItemSetups.all().stream().filter(st -> st.name.startsWith("Totem")).findFirst().orElseThrow(),
			new ItemStack(Items.TOTEM_OF_UNDYING), registries(), st -> { }));
		show.take("studio_templates", () -> new de.cubenation.itemstudio.ui.PickerScreen(null, "Select template", null, java.util.List.of(
			de.cubenation.itemstudio.editor.RegistrySearchList.Entry.of("Golden Snack|Regeneration II + Absorption", "Golden Snack"),
			de.cubenation.itemstudio.editor.RegistrySearchList.Entry.of("Teleport Fruit|Random teleport, like chorus fruit", "Teleport Fruit"),
			de.cubenation.itemstudio.editor.RegistrySearchList.Entry.of("Potion|Strength (3 min), shown in the tooltip", "Potion"),
			de.cubenation.itemstudio.editor.RegistrySearchList.Entry.of("minecraft:hunger", "Hunger")), "", false, e -> { }));
		show.take("studio_tool_setup", () -> new ItemSetupScreen(null, null, ItemSetups.all().stream().filter(st -> st.name.equals("Tool")).findFirst().orElseThrow(),
			new ItemStack(Items.IRON_PICKAXE), registries(), s -> { }));
		show.take("studio_spear_setup", () -> new ItemSetupScreen(null, null, ItemSetups.all().stream().filter(st -> st.name.equals("Spear")).findFirst().orElseThrow(),
			new ItemStack(Items.GOLDEN_SPEAR), registries(), st -> { }));
		for (String tile : java.util.List.of("Spear", "Shield", "Tool", "Weapon")) {
			show.take("studio_hand_" + tile.toLowerCase(java.util.Locale.ROOT), () -> new ItemSetupScreen(null, null, ItemSetups.all().stream().filter(st -> st.name.equals(tile)).findFirst().orElseThrow(),
				new ItemStack(tile.equals("Tool") ? Items.IRON_SPEAR : Items.STICK), registries(), st -> { }));
		}
		show.take("studio_sign_setup", () -> {
			ItemStack stack = new ItemStack(Items.OAK_SIGN);
			java.util.List<Component> text = java.util.List.of(Component.literal("Welcome"), Component.literal("to our shop"), Component.empty(), Component.literal("Click me"));
			stack.set(DataComponents.SIGN_TEXT_FRONT, new net.minecraft.world.level.block.entity.SignText(text, text, net.minecraft.world.item.DyeColor.BLACK, false));
			stack.set(DataComponents.WAXED, net.minecraft.util.Unit.INSTANCE);
			return new ItemSetupScreen(null, null, ItemSetups.all().stream().filter(st -> st.name.equals("Sign")).findFirst().orElseThrow(), stack, registries(), st -> { });
		});
		show.take("studio_profile", () -> {
			ItemStack head = new ItemStack(Items.PLAYER_HEAD);
			head.set(DataComponents.PROFILE, net.minecraft.world.item.component.ResolvableProfile.createUnresolved("Notch"));
			return inspector(head, DataComponents.PROFILE);
		});
		show.take("studio_sign_start", () -> inspector(new ItemStack(Items.OAK_SIGN), null));
		show.take("studio_glider_setup", () -> new ItemSetupScreen(null, null, ItemSetups.all().stream().filter(st -> st.name.equals("Glider")).findFirst().orElseThrow(),
			new ItemStack(Items.GOLD_BLOCK), registries(), st -> { }));
		show.take("studio_link_consumable", () -> {
			ItemStack stick = new ItemStack(Items.STICK);
			stick.set(DataComponents.CONSUMABLE, net.minecraft.world.item.component.Consumable.builder().build());
			return inspector(stick, DataComponents.CONSUMABLE);
		});
		show.take("studio_link_food", () -> inspector(new ItemStack(Items.APPLE), DataComponents.CONSUMABLE));
		show.take("studio_link_sword", () -> inspector(new ItemStack(Items.DIAMOND_SWORD), DataComponents.ATTRIBUTE_MODIFIERS));
		show.take("studio_link_name", () -> {
			ItemStack stick = new ItemStack(Items.STICK);
			stick.set(DataComponents.CUSTOM_NAME, Component.literal("Wand"));
			return inspector(stick, DataComponents.CUSTOM_NAME);
		});
		show.take("studio_link_needed", () -> {
			ItemStack stick = new ItemStack(Items.STICK);
			stick.set(DataComponents.UNBREAKABLE, net.minecraft.util.Unit.INSTANCE);
			return inspector(stick, DataComponents.UNBREAKABLE);
		});
		show.take("studio_look_setup", () -> new ItemSetupScreen(null, null, ItemSetups.all().stream().filter(st -> st.name.equals("Custom Look")).findFirst().orElseThrow(),
			new ItemStack(Items.STICK), registries(), st -> { }));
		show.take("studio_link_stack", () -> inspector(new ItemStack(Items.STICK), DataComponents.MAX_STACK_SIZE));
		show.take("studio_glider_alone", () -> {
			ItemStack block = new ItemStack(Items.GOLD_BLOCK);
			block.set(DataComponents.GLIDER, net.minecraft.util.Unit.INSTANCE);
			return inspector(block, DataComponents.GLIDER);
		});
		show.take("studio_stand_equipment", () -> {
			var data = new net.minecraft.nbt.CompoundTag();
			data.putInt("DisabledSlots", 1 << 4 | 1 << 9 | 1 << 17); // head locked; feet: neither taking nor adding
			return new de.cubenation.itemstudio.ui.EquipmentScreen(null, new de.cubenation.itemstudio.entity.EntityEdit(data,
				de.cubenation.itemstudio.entity.EntityProbe.of(net.minecraft.world.entity.EntityTypes.ARMOR_STAND), registries()), true, t -> { });
		});
		show.take("studio_picker_tags", () -> {
			var options = new java.util.ArrayList<>(de.cubenation.itemstudio.ui.Choices.items());
			options.addAll(0, de.cubenation.itemstudio.ui.Choices.tags(registries(), net.minecraft.core.registries.Registries.ITEM));
			return new de.cubenation.itemstudio.ui.PickerScreen(null, "Select Repair with", null, options, "", true, e -> { });
		});
		// pickers with pictures and the menu for a group of patterns
		for (var key : java.util.List.of(net.minecraft.core.registries.Registries.DECORATED_POT_PATTERN, net.minecraft.core.registries.Registries.TRIM_MATERIAL)) {
			show.take(key == net.minecraft.core.registries.Registries.DECORATED_POT_PATTERN ? "pattern_pottery" : "studio_pictures_" + key.identifier().getPath(), () -> ((de.cubenation.itemstudio.ui.PicturePickerScreen.Pictures) de.cubenation.itemstudio.ui.Choices
				.registry(registries(), (net.minecraft.resources.ResourceKey) key)).picker(null, "Select pattern", "", true, e -> { }));
		}
		// looks of mobs and previews of entities that are no mobs
		for (var type : java.util.List.of(net.minecraft.world.entity.EntityTypes.OAK_BOAT, net.minecraft.world.entity.EntityTypes.ITEM_FRAME,
			net.minecraft.world.entity.EntityTypes.PAINTING, net.minecraft.world.entity.EntityTypes.MINECART)) {
			show.take("studio_look_" + net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath(), () ->
				new de.cubenation.itemstudio.ui.EntityDataStudioScreen(null, registries(), type, new net.minecraft.nbt.CompoundTag(), true, (t, data) -> { }));
		}
		show.take("studio_look_cushion", () -> inspector(new ItemStack(Items.CUSHION.pick(net.minecraft.world.item.DyeColor.RED)), DataComponents.CUSHION_COLOR));
		show.take("studio_look_collar", () -> {
			ItemStack egg = new ItemStack(Items.CAT_SPAWN_EGG);
			egg.set(DataComponents.CAT_COLLAR, net.minecraft.world.item.DyeColor.LIME);
			return inspector(egg, DataComponents.CAT_COLLAR);
		});
		show.take("egg_block_display", () -> {
			var type = net.minecraft.world.entity.EntityTypes.BLOCK_DISPLAY;
			var data = de.cubenation.itemstudio.SpawnEggs.egg(type, registries()).get(DataComponents.ENTITY_DATA).copyTagWithoutId();
			var studio = new de.cubenation.itemstudio.ui.EntityDataStudioScreen(null, registries(), type, data, true, (t, d) -> { });
			set(studio, studio.getClass(), "section", 1);
			return studio;
		});
		show.take("egg_item_display", () -> {
			var type = net.minecraft.world.entity.EntityTypes.ITEM_DISPLAY;
			var data = de.cubenation.itemstudio.SpawnEggs.egg(type, registries()).get(DataComponents.ENTITY_DATA).copyTagWithoutId();
			var studio = new de.cubenation.itemstudio.ui.EntityDataStudioScreen(null, registries(), type, data, true, (t, d) -> { });
			set(studio, studio.getClass(), "section", 1);
			return studio;
		});
		show.take("egg_text_display", () -> {
			var type = net.minecraft.world.entity.EntityTypes.TEXT_DISPLAY;
			var data = de.cubenation.itemstudio.SpawnEggs.egg(type, registries()).get(DataComponents.ENTITY_DATA).copyTagWithoutId();
			var studio = new de.cubenation.itemstudio.ui.EntityDataStudioScreen(null, registries(), type, data, true, (t, d) -> { });
			set(studio, studio.getClass(), "section", 1);
			return studio;
		});
		for (String at : new String[]{"allay", "ender_dragon", "interaction", "lightning_bolt", "text_display", "zombie"}) {
			show.take("entity_types_" + at, () -> entityTypes("minecraft:" + at));
		}
		show.take("entity_types_tooltip", () -> {
			ItemStack egg = de.cubenation.itemstudio.SpawnEggs.egg(net.minecraft.world.entity.EntityTypes.CHEST_MINECART, registries());
			egg.setCount(16);
			return inspector(egg, DataComponents.ENTITY_DATA);
		});
		show.take("egg_transform", () -> {
			var type = net.minecraft.world.entity.EntityTypes.BLOCK_DISPLAY;
			var data = de.cubenation.itemstudio.SpawnEggs.egg(type, registries()).get(DataComponents.ENTITY_DATA).copyTagWithoutId();
			var studio = new de.cubenation.itemstudio.ui.EntityDataStudioScreen(null, registries(), type, data, true, (t, d) -> { });
			set(studio, studio.getClass(), "section", 2);
			net.minecraft.client.Minecraft.getInstance().schedule(() -> {
				var boxes = studio.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.EditBox)
					.map(c -> (net.minecraft.client.gui.components.EditBox) c).toList();
				boxes.get(0).setValue("2");
				boxes.get(5).setValue("45");
				System.out.println("[egg-test] " + ((net.minecraft.nbt.CompoundTag) PreviewInteractionTest.field(studio, studio.getClass(), "data")).get("transformation"));
			});
			return studio;
		});
		show.take("egg_tab", () -> {
			var mc = net.minecraft.client.Minecraft.getInstance();
			var screen = new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), true);
			set(null, net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen.class, "selectedTab",
				net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("spawn_eggs")));
			mc.schedule(() -> {
				screen.getMenu().scrollTo(1);
				var search = mc.getConnection().searchTrees().creativeNameSearch();
				if (search.search("block_display").size() != 1) throw new AssertionError("block_display finds " + search.search("block_display"));
				if (search.search("minecart spawn egg").size() < 5) throw new AssertionError("minecart spawn egg finds " + search.search("minecart spawn egg"));
				if (search.search("chicken_spawn_egg").size() != 1) throw new AssertionError("chicken_spawn_egg finds " + search.search("chicken_spawn_egg"));
			});
			return screen;
		});
		show.take("studio_look_conflict", () -> {
			ItemStack egg = new ItemStack(Items.WOLF_SPAWN_EGG);
			egg.set(DataComponents.WOLF_VARIANT, registries().lookupOrThrow(net.minecraft.core.registries.Registries.WOLF_VARIANT)
				.getOrThrow(net.minecraft.world.entity.animal.wolf.WolfVariants.BLACK));
			var data = new net.minecraft.nbt.CompoundTag();
			data.putString("variant", "minecraft:snowy");
			egg.set(DataComponents.ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(net.minecraft.world.entity.EntityTypes.WOLF, data));
			return inspector(egg, DataComponents.WOLF_VARIANT);
		});
		show.take("studio_look_from_item", () -> {
			ItemStack egg = new ItemStack(Items.WOLF_SPAWN_EGG);
			egg.set(DataComponents.WOLF_VARIANT, registries().lookupOrThrow(net.minecraft.core.registries.Registries.WOLF_VARIANT)
				.getOrThrow(net.minecraft.world.entity.animal.wolf.WolfVariants.BLACK));
			var studio = new de.cubenation.itemstudio.ui.EntityDataStudioScreen(null, registries(), net.minecraft.world.entity.EntityTypes.WOLF,
				new net.minecraft.nbt.CompoundTag(), true, (t, d) -> { }).item(egg);
			set(studio, studio.getClass(), "section", 3);
			return studio;
		});
		show.take("studio_look_horse", () -> {
			ItemStack egg = new ItemStack(Items.HORSE_SPAWN_EGG);
			egg.set(DataComponents.HORSE_VARIANT, net.minecraft.world.entity.animal.equine.Variant.CHESTNUT);
			return inspector(egg, DataComponents.HORSE_VARIANT);
		});
		show.take("studio_look_salmon", () -> de.cubenation.itemstudio.ui.MobPickerScreen.forComponent(java.util.stream.Stream.of("small", "medium", "large")
			.map(size -> de.cubenation.itemstudio.editor.RegistrySearchList.Entry.of(size, size)).toList(), DataComponents.SALMON_SIZE, new ItemStack(Items.SALMON_BUCKET), registries())
			.picker(null, "Select Salmon Size", "medium", false, e -> { }));
		show.take("studio_look_villager", () -> {
			ItemStack egg = new ItemStack(Items.VILLAGER_SPAWN_EGG);
			egg.set(DataComponents.VILLAGER_VARIANT, registries().lookupOrThrow(net.minecraft.core.registries.Registries.VILLAGER_TYPE)
				.getOrThrow(net.minecraft.world.entity.npc.villager.VillagerType.DESERT));
			var edit = new de.cubenation.itemstudio.entity.EntityEdit(new net.minecraft.nbt.CompoundTag(),
				de.cubenation.itemstudio.entity.EntityProbe.of(net.minecraft.world.entity.EntityTypes.VILLAGER), registries(), egg);
			return de.cubenation.itemstudio.ui.MobPickerScreen.forField(de.cubenation.itemstudio.ui.Choices.registry(registries(),
				net.minecraft.core.registries.Registries.VILLAGER_PROFESSION), edit, "VillagerData.profession", net.minecraft.nbt.StringTag::valueOf)
				.picker(null, "Select Profession", "minecraft:farmer", true, e -> { });
		});
		// the chosen picture beside the field
		show.take("studio_chosen_sherd", () -> inspector(new ItemStack(Items.ANGLER_POTTERY_SHERD), DataComponents.PROVIDES_POTTERY_PATTERN));
		show.take("studio_chosen_trim", () -> inspector(new ItemStack(Items.AMETHYST_SHARD), DataComponents.PROVIDES_TRIM_MATERIAL));
		show.take("studio_chosen_horn", () -> inspector(new ItemStack(Items.GOAT_HORN), DataComponents.INSTRUMENT));
		show.take("studio_chosen_damage", () -> {
			ItemStack weapon = new ItemStack(Items.DIAMOND_SWORD);
			weapon.set(DataComponents.DAMAGE_TYPE, registries().lookupOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
				.getOrThrow(net.minecraft.world.damagesource.DamageTypes.SONIC_BOOM));
			return inspector(weapon, DataComponents.DAMAGE_TYPE);
		});
		show.take("studio_chosen_damages", () -> ((de.cubenation.itemstudio.ui.PicturePickerScreen.Pictures) de.cubenation.itemstudio.ui.Choices.registry(registries(),
			net.minecraft.core.registries.Registries.DAMAGE_TYPE)).picker(null, "Damage Type", "minecraft:explosion", true, e -> { }));
		show.take("studio_chosen_filtered", () -> {
			var picker = (de.cubenation.itemstudio.ui.DamagePickerScreen) ((de.cubenation.itemstudio.ui.PicturePickerScreen.Pictures) de.cubenation.itemstudio.ui.Choices
				.registry(registries(), net.minecraft.core.registries.Registries.DAMAGE_TYPE)).picker(null, "Damage Type", "", true, e -> { });
			picker.filter(0);
			return picker;
		});
		show.take("studio_chosen_horns", () -> {
			de.cubenation.itemstudio.ui.PickerScreen.open("Instrument", null, de.cubenation.itemstudio.ui.Choices.registry(registries(),
				net.minecraft.core.registries.Registries.INSTRUMENT), "minecraft:ponder_goat_horn", true, e -> { });
			return net.minecraft.client.Minecraft.getInstance().gui.screen();
		});
		show.take("studio_chosen_pot", () -> {
			ItemStack pot = new ItemStack(Items.DECORATED_POT);
			var sides = java.util.stream.Stream.of(Items.HEART_POTTERY_SHERD, Items.ANGLER_POTTERY_SHERD, Items.BLADE_POTTERY_SHERD, Items.HOWL_POTTERY_SHERD)
				.map(sherd -> java.util.Optional.of(new net.minecraft.world.item.ItemStackTemplate(sherd))).toList();
			pot.set(DataComponents.POT_DECORATIONS, new net.minecraft.world.level.block.entity.PotDecorations(sides.get(0), sides.get(1), sides.get(2), sides.get(3)));
			return inspector(pot, DataComponents.POT_DECORATIONS);
		});
		show.take("studio_pictures_loom", () -> inspector(new ItemStack(Items.FLOWER_BANNER_PATTERN), DataComponents.PROVIDES_BANNER_PATTERNS));
		show.take("pattern_picker", () -> ((de.cubenation.itemstudio.ui.PictureList) de.cubenation.itemstudio.ui.Choices
			.registry(registries(), net.minecraft.core.registries.Registries.BANNER_PATTERN)).picker(null, "Loom patterns", "", false, e -> { })
			.several(java.util.List.of("minecraft:creeper", "minecraft:flower", "minecraft:globe"), ids -> { }));
		show.take("studio_preset_compost", () -> inspector(new ItemStack(Items.APPLE), DataComponents.COMPOSTABLE));
		show.take("studio_preset_fuel", () -> inspector(new ItemStack(Items.COAL), DataComponents.COOKING_FUEL));
		for (var type : java.util.List.of(DataComponents.COMPOSTABLE, DataComponents.COOKING_FUEL, DataComponents.BLOCK_TRANSFORMER)) {
			show.take("studio_preset_list_" + net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type).getPath(), () -> {
				Screen screen = inspector(new ItemStack(type == DataComponents.COMPOSTABLE ? Items.APPLE : type == DataComponents.COOKING_FUEL ? Items.COAL : Items.IRON_AXE), type);
				Minecraft.getInstance().gui.setScreen(screen);
				// the dropdown of the editor
				for (var child : screen.children()) {
					if (child instanceof de.cubenation.itemstudio.ui.StyledButton b && b.getMessage().getString().matches("● (?!Fixed).*|(?i)axe")) {
						b.onPress(null);
						break;
					}
				}
				return Minecraft.getInstance().gui.screen();
			});
		}
		show.take("studio_sound_range", () -> {
			de.cubenation.itemstudio.ui.sound.SoundStudioScreen.open("Sound", de.cubenation.itemstudio.ui.Sounds.ranged(null, null), "minecraft:entity.cat.ambient@8", true, e -> { });
			return Minecraft.getInstance().gui.screen();
		});
		show.take("studio_sound_pitch", () -> {
			de.cubenation.itemstudio.ui.sound.SoundStudioScreen.open("Note block sound", de.cubenation.itemstudio.ui.Choices.sounds(), "minecraft:entity.cat.ambient", true, e -> { });
			return Minecraft.getInstance().gui.screen();
		});
		show.take("studio_left_scrolled_tool", () -> leftScrolled(new ToolStudioScreen(null, registries(), new ItemStack(Items.DIAMOND_PICKAXE).get(DataComponents.TOOL), v -> { })));
		show.take("studio_left_scrolled_consumable", () -> leftScrolled(new ConsumableStudioScreen(null, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE).get(DataComponents.CONSUMABLE), v -> { })));
		for (var chested : java.util.Map.of("donkey", net.minecraft.world.entity.EntityTypes.DONKEY, "chest_minecart", net.minecraft.world.entity.EntityTypes.CHEST_MINECART).entrySet()) {
			show.take("studio_entity_" + chested.getKey(), () -> {
				net.minecraft.nbt.CompoundTag data = new net.minecraft.nbt.CompoundTag();
				if (chested.getKey().equals("donkey")) data.putBoolean("ChestedHorse", true);
				return entityTab(new de.cubenation.itemstudio.ui.EntityDataStudioScreen(null, Minecraft.getInstance().level.registryAccess(), chested.getValue(), data, d -> { }),
					chested.getKey().equals("donkey") ? 3 : 2);
			});
		}
		show.take("studio_bees", () -> {
			ItemStack stack = new ItemStack(Items.BEE_NEST);
			net.minecraft.nbt.CompoundTag maja = new net.minecraft.nbt.CompoundTag();
			maja.putString("CustomName", "Maja");
			maja.putBoolean("HasNectar", true);
			maja.putInt("Age", -24000);
			var inside = new java.util.ArrayList<net.minecraft.world.level.block.entity.BeehiveBlockEntity.Occupant>();
			inside.add(net.minecraft.world.level.block.entity.BeehiveBlockEntity.Occupant.create(0));
			inside.add(new net.minecraft.world.level.block.entity.BeehiveBlockEntity.Occupant(net.minecraft.world.item.component.TypedEntityData.of(net.minecraft.world.entity.EntityTypes.BEE, maja), 0, 2400));
			inside.add(new net.minecraft.world.level.block.entity.BeehiveBlockEntity.Occupant(net.minecraft.world.item.component.TypedEntityData.of(net.minecraft.world.entity.EntityTypes.CAT, new net.minecraft.nbt.CompoundTag()), 0, 600));
			stack.set(DataComponents.BEES, new net.minecraft.world.item.component.Bees(inside));
			return inspector(stack, DataComponents.BEES);
		});
		// labels named like the fields of the game: they must fit
		for (Item sign : java.util.List.of(Items.OAK_SIGN, Items.OAK_HANGING_SIGN)) {
			show.take("studio_sign_text" + (sign == Items.OAK_SIGN ? "" : "_hanging"), () -> {
				ItemStack stack = new ItemStack(sign);
				java.util.List<Component> text = java.util.List.of(Component.literal("Welcome to"), Component.literal("Cube Town"), Component.empty(), Component.literal("Have fun!"));
				stack.set(DataComponents.SIGN_TEXT_FRONT, new net.minecraft.world.level.block.entity.SignText(text, text, net.minecraft.world.item.DyeColor.LIGHT_BLUE, true));
				return inspector(stack, DataComponents.SIGN_TEXT_FRONT);
			});
		}
		show.take("studio_labels_weapon", () -> inspector(new ItemStack(Items.IRON_SWORD), DataComponents.WEAPON));
		show.take("studio_labels_use_effects", () -> inspector(new ItemStack(Items.IRON_SPEAR), DataComponents.USE_EFFECTS));
		show.take("studio_labels_food", () -> inspector(new ItemStack(Items.APPLE), DataComponents.FOOD));
		show.take("studio_preset_speed", () -> {
			Screen screen = inspector(new ItemStack(Items.COAL), DataComponents.COOKING_FUEL);
			Minecraft.getInstance().gui.setScreen(screen);
			de.cubenation.itemstudio.ui.StyledButton last = null;
			for (var child : screen.children()) {
				if (child instanceof de.cubenation.itemstudio.ui.StyledButton b && b.getMessage().getString().matches("● (?!Fixed).*")) last = b;
			}
			last.onPress(null);
			return Minecraft.getInstance().gui.screen();
		});
		show.take("studio_preset_note", () -> inspector(new ItemStack(Items.PLAYER_HEAD), DataComponents.NOTE_BLOCK_SOUND));
		show.take("studio_several_mobs", () -> several("Choose entity types", de.cubenation.itemstudio.ui.EntityDataStudioScreen.entityTypeEntries(), false, "minecraft:zombie", "minecraft:bee"));
		show.take("studio_several_blocks", () -> several("Choose blocks", de.cubenation.itemstudio.ui.Choices.blocks(), true, "minecraft:stone", "minecraft:dirt"));
		show.take("studio_several_damage", () -> several("Choose damage types", de.cubenation.itemstudio.ui.DamageInfo.resistanceTypes(de.cubenation.itemstudio.ui.Choices.registry(
			registries(), net.minecraft.core.registries.Registries.DAMAGE_TYPE), true), true, "minecraft:lava", "minecraft:cactus"));
		show.take("studio_several_damage_item", () -> several("Choose damage types", de.cubenation.itemstudio.ui.DamageInfo.resistanceTypes(de.cubenation.itemstudio.ui.Choices.registry(
			registries(), net.minecraft.core.registries.Registries.DAMAGE_TYPE), false), true, "minecraft:lava"));
		show.take("studio_mob_visibility", () -> {
			ItemStack item = new ItemStack(Items.IRON_HELMET);
			item.set(DataComponents.MOB_VISIBILITY, new net.minecraft.world.item.component.MobVisibility(net.minecraft.core.HolderSet.direct(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
				.listElements().limit(9).map(h -> (net.minecraft.core.Holder<net.minecraft.world.entity.EntityType<?>>) h).toList()), 0.5f));
			return inspector(item, DataComponents.MOB_VISIBILITY);
		});
		show.take("studio_paintings", () -> new de.cubenation.itemstudio.ui.PaintingPickerScreen(null, "Select Painting Variant",
			(de.cubenation.itemstudio.ui.PaintingPickerScreen.PaintingList) de.cubenation.itemstudio.ui.Choices.registry(registries(),
				net.minecraft.core.registries.Registries.PAINTING_VARIANT), "minecraft:sunflowers", true, e -> { }));
		// the four pieces have different middles and sizes
		for (var piece : java.util.List.of(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS)) {
			String name = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(piece).getPath().replace("diamond_", "");
			boolean readme = piece == Items.DIAMOND_CHESTPLATE;
			show.take(readme ? "trim_editor" : "studio_trim_" + name, () -> inspector(trimmed(piece, "minecraft:sentry"), DataComponents.TRIM));
			show.take(readme ? "trim_patterns" : "studio_trims_" + name, () -> trimPicker(piece, e -> { }));
		}
		show.take("studio_lore", () -> new LoreStudioScreen(null, sword.getOrDefault(DataComponents.LORE, ItemLore.EMPTY), v -> { }).withPreviewBase(sword));
	}

	private static Screen several(String title, java.util.List<de.cubenation.itemstudio.editor.RegistrySearchList.Entry> options, boolean typed, String... chosen) {
		de.cubenation.itemstudio.ui.PickerScreen.openSeveral(title, options, java.util.List.of(chosen), typed ? id -> true : null, ids -> { });
		return Minecraft.getInstance().gui.screen();
	}

	/** A stick based on every weapon in turn: behaves like it, without leftovers of the one before; the spear keeps its own values. */
	private static void checkWeaponTemplates() {
		var templates = de.cubenation.itemstudio.ui.ItemTemplates.weapons();
		System.out.println("[weapon templates] " + templates.stream().map(e -> e.id().replace("minecraft:", "")).toList());
		for (String id : java.util.List.of("iron_sword", "iron_axe", "iron_spear", "mace", "trident")) {
			if (templates.stream().noneMatch(e -> e.id().equals("minecraft:" + id))) throw new AssertionError("no weapon template: " + id);
		}
		if (templates.stream().anyMatch(e -> e.id().endsWith("_pickaxe"))) throw new AssertionError("tools among the weapon templates");
		ItemStack stick = new ItemStack(Items.STICK);
		for (var e : templates) {
			var weapon = ItemSetups.all().stream().filter(st -> st.name.equals("Weapon")).findFirst().orElseThrow();
			weapon.load(stick, registries());
			try {
				var pick = weapon.getClass().getDeclaredMethod("pickBase", String.class, HolderLookup.Provider.class);
				pick.setAccessible(true);
				pick.invoke(weapon, e.id(), registries());
			} catch (ReflectiveOperationException ex) {
				throw new AssertionError(ex);
			}
			weapon.apply(stick, registries());
			for (var type : java.util.List.of(DataComponents.KINETIC_WEAPON, DataComponents.PIERCING_WEAPON, DataComponents.ATTACK_RANGE, DataComponents.DAMAGE_TYPE)) {
				if (!java.util.Objects.equals(stick.get(type), e.icon().get(type))) throw new AssertionError(e.id() + ": " + type + " is " + stick.get(type));
			}
		}
		ItemStack spear = new ItemStack(Items.GOLDEN_SPEAR), same = spear.copy();
		var setup = ItemSetups.all().stream().filter(st -> st.name.equals("Spear")).findFirst().orElseThrow();
		setup.load(same, registries());
		setup.apply(same, registries());
		for (var type : java.util.List.of(DataComponents.KINETIC_WEAPON, DataComponents.PIERCING_WEAPON, DataComponents.ATTACK_RANGE, DataComponents.MAX_DAMAGE,
			DataComponents.WEAPON, DataComponents.ENCHANTABLE, DataComponents.REPAIRABLE)) {
			if (!java.util.Objects.equals(spear.get(type), same.get(type))) throw new AssertionError("golden spear, unchanged: " + type + " is " + same.get(type));
		}
	}

	private static HolderLookup.Provider registries() {
		return Minecraft.getInstance().level.registryAccess();
	}

	private static ItemStack remainder(ItemStack left) {
		ItemStack stack = new ItemStack(Items.HONEY_BOTTLE);
		stack.set(DataComponents.USE_REMAINDER, new net.minecraft.world.item.component.UseRemainder(net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(left)));
		return stack;
	}

	private static ItemStack worn(int damage) {
		ItemStack stack = new ItemStack(Items.DIAMOND_PICKAXE);
		stack.set(DataComponents.DAMAGE, damage);
		return stack;
	}

	static Screen trimPicker(net.minecraft.world.item.Item piece, java.util.function.Consumer<de.cubenation.itemstudio.editor.RegistrySearchList.Entry> onPick) {
		return new de.cubenation.itemstudio.ui.TrimPickerScreen(null, "Select Pattern", new de.cubenation.itemstudio.ui.TrimPickerScreen.TrimList(
			de.cubenation.itemstudio.ui.Choices.registry(registries(), net.minecraft.core.registries.Registries.TRIM_PATTERN), net.minecraft.core.registries.Registries.TRIM_PATTERN,
			id -> trimmed(piece, id)), "minecraft:sentry", false, onPick);
	}

	private static ItemStack trimmed(net.minecraft.world.item.Item item, String pattern) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.TRIM, new net.minecraft.world.item.equipment.trim.ArmorTrim(
			registries().lookupOrThrow(net.minecraft.core.registries.Registries.TRIM_MATERIAL).listElements()
				.filter(m -> m.key().identifier().getPath().equals("gold")).findFirst().orElseThrow(),
			registries().lookupOrThrow(net.minecraft.core.registries.Registries.TRIM_PATTERN).listElements()
				.filter(p -> p.key().identifier().toString().equals(pattern)).findFirst().orElseThrow()));
		return stack;
	}

	static Screen inspector(ItemStack stack, DataComponentType<?> selected) {
		ItemComponentInspectorScreen screen = new ItemComponentInspectorScreen(null, stack,
			SyncHandler.SlotTarget.forMainhand(Minecraft.getInstance().player));
		if (selected != null) {
			try {
				Field f = ItemComponentInspectorScreen.class.getDeclaredField("selectedType");
				f.setAccessible(true);
				f.set(screen, selected);
			} catch (ReflectiveOperationException e) {
				throw new RuntimeException(e);
			}
		}
		return screen;
	}

	/** Opens the Entity Studio on another tab. */
	private static Screen entityTab(Screen screen, int section) {
		try {
			Field f = screen.getClass().getDeclaredField("section");
			f.setAccessible(true);
			f.set(screen, section);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
		return screen;
	}

	private static SoundPreviewPlayer soundPlayer(Screen screen) {
		try {
			Field f = SoundStudioScreen.class.getDeclaredField("player");
			f.setAccessible(true);
			return (SoundPreviewPlayer) f.get(screen);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	/** Opens the inspector of the item and its Rename. */
	static Screen openRename(ItemStack stack) {
		Screen screen = inspector(stack, null);
		Minecraft.getInstance().gui.setScreen(screen);
		try {
			var rename = ItemComponentInspectorScreen.class.getDeclaredMethod("openRename");
			rename.setAccessible(true);
			rename.invoke(screen);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		return Minecraft.getInstance().gui.screen();
	}

	private static WrittenBookContent sampleBook() {
		List<Filterable<Component>> pages = List.of(
			Filterable.passThrough(MiniMessageParser.parse(
				"<b><dark_aqua>Server Guide</dark_aqua></b>\n\n"
					+ "Welcome! Ask our <gold>team</gold> or other players <i>in game</i> or on "
					+ "<hover:show_text:'<blue>Link in /discord'><u>Discord</u></hover>.\n\n"
					+ "<click:change_page:2><blue><u>Protect your land →</u></blue></click>")),
			Filterable.passThrough(MiniMessageParser.parse(
				"<b>Protect your land</b>\n\nClaim your land so only your friends can build there. <dark_red>Griefing is not allowed.</dark_red>")));
		return new WrittenBookContent(Filterable.passThrough("Server Guide"), "Server Team", 0, pages, true);
	}

	private static void show(ClientGameTestContext context, Profile p, Path dir, String name, Supplier<Screen> screen) {
		show(context, p, dir, name, screen, () -> { });
	}

	/** {@code prepare} runs once the screen is open, before the screenshot (e.g. to wait for something to load). */
	private static void show(ClientGameTestContext context, Profile p, Path dir, String name, Supplier<Screen> screen, Runnable prepare) {
		if (!wanted(name)) return;
		context.runOnClient(mc -> {
			if (mc.getWindow().getWidth() != p.width() || mc.getWindow().getHeight() != p.height()) {
				throw new IllegalStateException("Window is " + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight()
					+ ", expected " + p.width() + "x" + p.height() + " (" + p.label() + ")");
			}
			Screen s = screen.get();
			if (mc.gui.screen() != s) mc.gui.setScreen(s);
		});
		prepare.run();
		context.waitTicks(10);
		context.runOnClient(mc -> mc.gui.toastManager().clear()); // e.g. "New Recipe(s) Unlocked"
		context.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix()
			.withSize(p.width(), p.height()).withDestinationDir(dir));
		context.runOnClient(mc -> {
			// only looked at: Cancel must not ask about changes
			if (mc.gui.screen() instanceof de.cubenation.itemstudio.ui.StudioScreen || mc.gui.screen() instanceof de.cubenation.itemstudio.ui.SlotScreen) {
				Screen open = mc.gui.screen();
				open.onClose();
				if (mc.gui.screen() == open && !name.equals("egg_transform")) { // that one types a value itself
					System.out.println("[discard-test] PROBLEM: " + name + " asks without a change");
				}
			}
			mc.gui.setScreen(null);
		});
		context.waitTick();
	}

	/** A library with some folders, icons and named rows. */
	private static void fillLibrary(ItemStack sword) {
		var none = ItemStack.EMPTY;
		de.cubenation.itemstudio.library.Library.clear();
		de.cubenation.itemstudio.library.Library.add(de.cubenation.itemstudio.library.Library.unsorted(), new ItemStack(Items.SPYGLASS));
		var town = de.cubenation.itemstudio.library.Library.newFolder("Old town", java.util.List.of(new ItemStack(Items.STONE_BRICKS, 64),
			new ItemStack(Items.MOSSY_STONE_BRICKS, 64), new ItemStack(Items.CRACKED_STONE_BRICKS, 64), new ItemStack(Items.SPRUCE_PLANKS, 64),
			new ItemStack(Items.SPRUCE_STAIRS, 64), new ItemStack(Items.LANTERN, 16)));
		de.cubenation.itemstudio.library.Library.newFolder("Shop", java.util.List.of(new ItemStack(Items.EMERALD, 64), new ItemStack(Items.OAK_SIGN, 16)));
		var event = de.cubenation.itemstudio.library.Library.newFolder("Halloween", java.util.List.of(
			sword.copy(), new ItemStack(Items.TRIDENT), new ItemStack(Items.ELYTRA), none, new ItemStack(Items.GOLDEN_APPLE, 8), none, none, none, new ItemStack(Items.FIREWORK_ROCKET, 64),
			new ItemStack(Items.JACK_O_LANTERN, 64), new ItemStack(Items.CANDLE, 16), new ItemStack(Items.SOUL_LANTERN, 16), new ItemStack(Items.COBWEB, 32), none, none, none, none, none,
			new ItemStack(Items.PLAYER_HEAD), new ItemStack(Items.CAKE), new ItemStack(Items.PUMPKIN_PIE, 16)));
		de.cubenation.itemstudio.library.Library.setIcon(event, event.get(9));
		de.cubenation.itemstudio.library.Library.nameRow(event, 0, "Boss fight");
		de.cubenation.itemstudio.library.Library.nameRow(event, 1, "Decoration");
		de.cubenation.itemstudio.library.Library.nameRow(event, 2, "Rewards");
		de.cubenation.itemstudio.library.Library.nameRow(town, 0, "Walls");
	}

	private static void setStatic(Class<?> owner, String name, Object value) {
		try {
			Field f = owner.getDeclaredField(name);
			f.setAccessible(true);
			f.set(null, value);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static net.minecraft.client.gui.screens.Screen entityTypes(String selected) {
		return ((de.cubenation.itemstudio.ui.PicturePickerScreen.Pictures) de.cubenation.itemstudio.ui.EntityDataStudioScreen.entityTypeEntries())
			.picker(null, "Entity type", selected, false, e -> { });
	}

	private static void set(Object target, Class<?> type, String name, Object value) {
		try {
			var f = type.getDeclaredField(name);
			f.setAccessible(true);
			f.set(target, value);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** The left column of a studio, scrolled to its end. */
	private static Screen leftScrolled(Screen screen) {
		Minecraft.getInstance().gui.setScreen(screen);
		for (int i = 0; i < 20; i++) screen.mouseScrolled(screen.width * 0.2, screen.height * 0.4, 0, -1);
		return screen;
	}
}
