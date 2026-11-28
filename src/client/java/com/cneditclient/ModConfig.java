package com.cneditclient;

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
	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("cn-edit-client.json");
	private static ModConfig instance = new ModConfig();

	public boolean enabled = true;
	public boolean showDefaultComponentsByDefault = false;
	public boolean preferCreativeSync = true;
	public boolean allowCommandFallback = true;
	public boolean closeAfterApply = false;

	public static ModConfig get() {
		return instance;
	}

	public static void load() {
		if (Files.exists(CONFIG_PATH)) {
			try {
				String json = Files.readString(CONFIG_PATH);
				ModConfig loaded = GSON.fromJson(json, ModConfig.class);
				if (loaded != null) {
					instance = loaded;
					return;
				}
			} catch (Exception e) {
				CNEditClient.LOGGER.warn("Failed to load config, using defaults", e);
			}
		}
		save();
	}

	public static void save() {
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			Files.writeString(CONFIG_PATH, GSON.toJson(instance));
		} catch (IOException e) {
			CNEditClient.LOGGER.warn("Failed to save config", e);
		}
	}
}
