package de.cubenation.itemstudio;

import de.cubenation.itemstudio.ui.ItemComponentInspectorScreen;
import de.cubenation.itemstudio.ui.TextStudioScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client entrypoint for Item Component Inspector.
 */
public class ItemStudio implements ClientModInitializer {
	public static final String MOD_ID = "itemstudio";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static KeyMapping inspectKey;
	public static KeyMapping textStudioKey;
	public static KeyMapping libraryKey;

	@Override
	public void onInitializeClient() {
		ModConfig.load();
		de.cubenation.itemstudio.ui.ChatStudioButton.register();
		de.cubenation.itemstudio.ui.BannerPreviewRenderer.register();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "general"));
		inspectKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.itemstudio.inspect",
			InputConstants.KEY_I,
			category
		));
		textStudioKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.itemstudio.text_studio",
			InputConstants.UNKNOWN.getValue(),
			category
		));
		libraryKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("Open item library", InputConstants.UNKNOWN.getValue(), category));
		ContainerTools.register(category);
		PluginMenu.register();

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			de.cubenation.itemstudio.library.Library.tick();
			PendingWrites.tick(client);
			PluginMenu.tick(client);
			if (!ModConfig.get().enabled || client.player == null) {
				return;
			}
			if (inspectKey != null) {
				while (inspectKey.consumeClick()) {
					if (client.gui.screen() == null) {
						ItemStack mainHand = client.player.getMainHandItem();
						if (!mainHand.isEmpty()) {
							SyncHandler.SlotTarget target = SyncHandler.SlotTarget.forMainhand(client.player);
							client.gui.setScreen(new ItemComponentInspectorScreen(null, mainHand, target));
						} else {
							client.gui.setScreen(new TextStudioScreen(null));
						}
					}
				}
			}
			while (libraryKey.consumeClick()) {
				if (client.gui.screen() == null) de.cubenation.itemstudio.library.LibraryScreen.open(null);
			}
			if (textStudioKey != null) {
				while (textStudioKey.consumeClick()) {
					if (client.gui.screen() == null) {
						client.gui.setScreen(new TextStudioScreen(null));
					}
				}
			}
		});
	}

	public static void openForSlot(Minecraft mc, Screen parent, Slot slot) {
		if (!ModConfig.get().enabled || mc.player == null) {
			return;
		}
		// the items of the creative tabs (also the saved hotbars) are only for taking: a change would have no place to go
		if (slot != null && parent instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen creative
			&& !creative.isInventoryOpen() && !(slot.container instanceof net.minecraft.world.entity.player.Inventory)) {
			ContainerTools.say("Take the item into your inventory first to edit it.", true);
			return;
		}
		if (slot != null && slot.hasItem()) {
			SyncHandler.SlotTarget target = SyncHandler.SlotTarget.forContainerSlot(slot, mc.player);
			mc.gui.setScreen(new ItemComponentInspectorScreen(parent, slot.getItem(), target));
		} else {
			mc.gui.setScreen(new TextStudioScreen(parent));
		}
	}
}
