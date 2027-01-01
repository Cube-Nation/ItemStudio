package de.cubenation.itemstudio;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Persistent JSON configuration for Item Component Inspector.
 */
public class ModConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("itemstudio.json");
	/** Config files of the earlier names of this mod; the first one found is moved over once on first start. */
	private static final String[] LEGACY_CONFIGS = {"cnstudio.json", "cn-edit-client.json"};
	private static ModConfig instance = new ModConfig();

	/** Master switch: off turns off every feature of the mod (keys, inventory tools, library button, search, tooltips, chat button). */
	public boolean enabled = true;
	/** The inspector's "all / custom components" filter, remembered from the last time it was switched. */
	public boolean showDefaultComponentsByDefault = false;
	public boolean allowCommandFallback = true;
	/** Tooltips taller than the screen are wrapped wider or scaled down, and every tooltip is kept on the screen. */
	public boolean fitTooltips = true;
	public boolean closeAfterApply = false;
	/** Text Studio: last used target selector and export format (0=/tellraw, 1=/title, 2=JSON, 3=SNBT, 4=MiniMessage). */
	public String textStudioScope = "@a";
	public int textStudioExportFormat = 0;
	/** Text Studio color picker: 0=HSV, 1=RGB, 2=OKLCH. */
	public int colorPickerMode = 0;
	/** Gradients interpolate in OKLab (perceptually even) instead of RGB. */
	public boolean gradientOklab = true;
	/** MiniMessage output: gradients with just their colors, even if the ones in between then differ a little. */
	public boolean shortGradients = false;
	/** Most recently applied colors (#RRGGBB), newest first. */
	public java.util.List<String> recentColors = new java.util.ArrayList<>();
	/** Saved Text Studio snippets (MiniMessage). */
	public java.util.List<TextTemplate> textTemplates = new java.util.ArrayList<>();
	/** Whether the shadow tags of the saved snippets are in the order of MiniMessage (#RRGGBBAA, before it was #AARRGGBB). */
	public boolean standardShadowTags = false;
	/** Version of the example templates already added (examples become normal, deletable templates). */
	public int templateSeedVersion = 0;
	/** Old flag (version 1 of the examples); migrated to templateSeedVersion. */
	public boolean templatesSeeded = false;
	/**
	 * Output formats shown in the Text Studio footer (ids from TextStudioScreen.FORMAT_IDS).
	 * The section-sign format is off by default: it is only needed for MOTDs and plain string fields.
	 */
	public java.util.List<String> textStudioOutputs = new java.util.ArrayList<>(
		java.util.List.of("tellraw", "title", "json", "snbt", "minimessage", "ampersand"));
	/** Small Text Studio button in the open chat. */
	public boolean chatTextStudioButton = true;
	/** Small button in the open chat for emojis, symbols and emoticons. */
	public boolean chatSymbolButton = true;
	/** Symbols and emoticons inserted last, newest first. */
	public java.util.List<String> recentSymbols = new java.util.ArrayList<>();
	/**
	 * Look of both chat buttons: 0 = prominent "✎ Text Studio" with purple frame (default, so people notice it),
	 * 1 = "✎ Text Studio" with grey frame, 2 = small "✎" only.
	 */
	public int chatTextStudioButtonStyle = 0;
	/** The buttons next to inventories (trash can, library, controls) only show in Creative, not in Survival with OP. */
	public boolean buttonsCreativeOnly = false;
	/** Trash can next to inventory and container screens: 0 = slot with frame, 1 = icon only, 2 = off. */
	public int containerTrash = 0;
	/** Controls button (mouse icon) above the trash can that lists the extra controls in inventories. */
	public boolean controlsButton = true;
	/** Library button left of every inventory (Creative or OP), opening the library popup. */
	public boolean libraryButton = true;
	/** Ctrl + wheel over a stack in an inventory screen changes its count (Creative). */
	public boolean inventoryCountWheel = true;
	/** Ctrl + wheel also in the slots of chests and other containers, not only in your own inventory. */
	public boolean containerCountWheel = true;
	/** Ctrl / Shift + middle click in inventory screens copy items (Creative). */
	public boolean inventoryMiddleClick = true;
	/** The creative / recipe book search also matches item ids without a colon. */
	public boolean idSearch = true;
	/** Spawn eggs of the entities the game has none for, in the creative spawn egg tab. */
	public boolean allSpawnEggs = true;
	/**
	 * Map centres, keyed "world|mapId" (the server never sends them to the client). {@code kind}: "detected" (found
	 * exactly once and remembered), "world" (read from the singleplayer world) or "manual" (set by the user).
	 */
	public java.util.Map<String, MapCenter> mapCenters = new java.util.HashMap<>();

	public static class MapCenter {
		public double x;
		public double z;
		public int scale;
		public String kind;

		public MapCenter() {
		}

		public MapCenter(double x, double z, int scale, String kind) {
			this.x = x;
			this.z = z;
			this.scale = scale;
			this.kind = kind;
		}
	}

	public static class TextTemplate {
		public String name;
		public String miniMessage;

		public TextTemplate() {
		}

		public TextTemplate(String name, String miniMessage) {
			this.name = name;
			this.miniMessage = miniMessage;
		}
	}

	/** Remembers a color in the recent list (max 12, newest first, no duplicates). */
	public static void pushRecentColor(int rgb) {
		String hex = String.format("#%06X", rgb & 0xFFFFFF);
		ModConfig cfg = get();
		if (cfg.recentColors == null) cfg.recentColors = new java.util.ArrayList<>();
		cfg.recentColors.remove(hex);
		cfg.recentColors.add(0, hex);
		while (cfg.recentColors.size() > 12) cfg.recentColors.remove(cfg.recentColors.size() - 1);
		save();
	}

	public static ModConfig get() {
		return instance;
	}

	public static void load() {
		for (String legacy : LEGACY_CONFIGS) {
			Path old = FabricLoader.getInstance().getConfigDir().resolve(legacy);
			if (!Files.exists(CONFIG_PATH) && Files.exists(old)) {
				try {
					Files.move(old, CONFIG_PATH);
				} catch (IOException e) {
					ItemStudio.LOGGER.warn("Failed to move the old config " + legacy, e);
				}
			}
		}
		if (Files.exists(CONFIG_PATH)) {
			try {
				String json = Files.readString(CONFIG_PATH);
				ModConfig loaded = GSON.fromJson(json, ModConfig.class);
				if (loaded != null) {
					if (loaded.templatesSeeded && loaded.templateSeedVersion < 1) {
						loaded.templateSeedVersion = 1;
					}
					if (!loaded.standardShadowTags) {
						loaded.standardShadowTags = true;
						if (loaded.textTemplates != null) {
							for (TextTemplate t : loaded.textTemplates) if (t != null) t.miniMessage = standardShadows(t.miniMessage);
						}
					}
					instance = loaded;
					return;
				}
			} catch (Exception e) {
				ItemStudio.LOGGER.warn("Failed to load config, using defaults", e);
			}
		}
		save();
	}

	private static String standardShadows(String mini) {
		return mini == null ? null : mini.replaceAll("(?i)<shadow:#([0-9a-f]{2})([0-9a-f]{6})>", "<shadow:#$2$1>")
			.replaceAll("(?i)<shadow:#([0-9a-f]{6})>", "<shadow:#$1FF>");
	}

	public static void save() {
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			Files.writeString(CONFIG_PATH, GSON.toJson(instance));
		} catch (IOException e) {
			ItemStudio.LOGGER.warn("Failed to save config", e);
		}
	}
}
