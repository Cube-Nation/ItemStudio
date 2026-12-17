package com.cnstudio.gametest;

import com.cnstudio.MiniMessageParser;
import com.cnstudio.SyncHandler;
import com.cnstudio.ui.BannerStudioScreen;
import com.cnstudio.ui.BookStudioScreen;
import com.cnstudio.ui.ItemSetup;
import com.cnstudio.ui.ItemSetupScreen;
import com.cnstudio.ui.ItemSetups;
import com.cnstudio.ui.ItemComponentInspectorScreen;
import com.cnstudio.ui.LoreText;
import com.cnstudio.ui.SignPreview;
import com.cnstudio.ui.TextCapabilities;
import com.cnstudio.ui.TextPreview;
import com.cnstudio.ui.TextStudioScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.WrittenBookContent;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

/**
 * Opens the main screens in a test world and saves a screenshot of each, once per {@link Profile}.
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
		+ "attribute_modifiers=[{type:'attack_damage',amount:9,operation:'add_value',id:'cnstudio:attack_damage_mainhand',slot:'mainhand'}]"
		+ "] 1";

	private static final String BANNER = "/give @a white_banner[banner_patterns=["
		+ "{pattern:'gradient_up',color:'blue'},"
		+ "{pattern:'stripe_bottom',color:'cyan'},"
		+ "{pattern:'triangles_bottom',color:'light_blue'},"
		+ "{pattern:'flower',color:'yellow'},"
		+ "{pattern:'border',color:'black'}"
		+ "]] 1";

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
			for (Profile profile : PROFILES) {
				shootAll(context, profile, sword, banner);
			}
		}
	}

	private static void shootAll(ClientGameTestContext context, Profile p, ItemStack sword, ItemStack banner) {
		context.runOnClient(mc -> {
			mc.options.guiScale().set(p.guiScale());
			// fixed window size: screens lay out for this size, so every run gives the same images
			mc.getWindow().setWindowed(p.width(), p.height());
		});
		context.waitFor(mc -> mc.getWindow().getWidth() == p.width() && mc.getWindow().getHeight() == p.height());
		context.waitTicks(5);
		Path dir = context.computeOnClient(mc -> {
			Path root = mc.gameDirectory.toPath().resolve("screenshots");
			return p.dir() == null ? root : root.resolve(p.dir());
		});
		Shooter show = (name, screen) -> show(context, p, dir, name, screen);

		// Inspector start page (Quick Setup) and with a component selected
		show.take("inspector", () -> inspector(sword, null));
		show.take("inspector_enchantments", () -> inspector(sword, DataComponents.ENCHANTMENTS));

		// Text Studio with a styled message
		show.take("text_studio", () -> new TextStudioScreen(null,
			"<b><gradient:#7DD3FC:#C084FC>Welcome to the server!</gradient></b>\n"
				+ "<gray>Be friendly and have fun. Please read the "
				+ "<hover:show_text:'<green>Opens the rules'><click:run_command:'/rules'><u><aqua>rules</aqua></u></click></hover>"
				+ " first; press <key:key.inventory> for your inventory.</gray>\n"
				+ "<shadow:#00000080><gold>★ Happy building ★</gold></shadow>",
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
	}

	private interface Shooter {
		void take(String name, Supplier<Screen> screen);
	}

	private static Screen inspector(ItemStack stack, DataComponentType<?> selected) {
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
		context.runOnClient(mc -> {
			if (mc.getWindow().getWidth() != p.width() || mc.getWindow().getHeight() != p.height()) {
				throw new IllegalStateException("Window is " + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight()
					+ ", expected " + p.width() + "x" + p.height() + " (" + p.label() + ")");
			}
			Screen s = screen.get();
			if (mc.gui.screen() != s) mc.gui.setScreen(s);
		});
		context.waitTicks(10);
		context.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix()
			.withSize(p.width(), p.height()).withDestinationDir(dir));
		context.runOnClient(mc -> mc.gui.setScreen(null));
		context.waitTick();
	}
}
