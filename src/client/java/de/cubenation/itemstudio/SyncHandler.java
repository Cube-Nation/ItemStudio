package de.cubenation.itemstudio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Determines how edited items can be synced to the server (Creative packet, /item modify command, or Read-Only)
 * and executes the sync transparently.
 */
public final class SyncHandler {
	public static final int MAX_CHAT_COMMAND_LENGTH = 256;

	public enum SyncMode {
		CREATIVE_PACKET,
		COMMAND_ITEM_MODIFY,
		READ_ONLY
	}

	/**
	 * Describes the target slot of the inspected item.
	 */
	public record SlotTarget(int inventoryMenuSlot, String commandSlotName, String displayLabel) {
		public boolean supportsCreativeSync() {
			return inventoryMenuSlot >= 0;
		}

		public boolean supportsCommandSync() {
			return commandSlotName != null && !commandSlotName.isEmpty();
		}

		public static SlotTarget forMainhand(LocalPlayer player) {
			int selected = player.getInventory().getSelectedSlot();
			int menuSlot = 36 + selected;
			return new SlotTarget(menuSlot, "weapon.mainhand", "Haupthand (Hotbar " + (selected + 1) + ")");
		}

		/** Player inventory index (0-8 hotbar, 9-35 main, 36-39 armor feet..head, 40 offhand). */
		public static SlotTarget forInventoryIndex(int invIdx) {
			if (invIdx >= 0 && invIdx <= 8) {
				return new SlotTarget(36 + invIdx, "hotbar." + invIdx, "Hotbar " + (invIdx + 1));
			}
			if (invIdx >= 9 && invIdx <= 35) {
				return new SlotTarget(invIdx, "inventory." + (invIdx - 9), "Inventar Slot " + (invIdx - 8));
			}
			return switch (invIdx) {
				case 36 -> new SlotTarget(8, "armor.feet", "Rüstung: Schuhe");
				case 37 -> new SlotTarget(7, "armor.legs", "Rüstung: Hose");
				case 38 -> new SlotTarget(6, "armor.chest", "Rüstung: Brustplatte");
				case 39 -> new SlotTarget(5, "armor.head", "Rüstung: Helm");
				case 40 -> new SlotTarget(45, "weapon.offhand", "Nebenhand");
				default -> new SlotTarget(-1, null, "Unbekannter Slot");
			};
		}

		public static SlotTarget forContainerSlot(Slot slot, LocalPlayer player) {
			if (slot == null) {
				return new SlotTarget(-1, null, "Unbekannter Slot");
			}
			// Creative inventory: use the wrapped real slot (its container slot is the inventory index)
			if (slot instanceof de.cubenation.itemstudio.mixin.SlotWrapperAccessor wrapper) {
				slot = wrapper.itemstudio$getTarget();
			}
			if (slot.container instanceof Inventory) {
				int invIdx = slot.getContainerSlot();
				if (invIdx >= 0 && invIdx <= 8) {
					return new SlotTarget(36 + invIdx, "hotbar." + invIdx, "Hotbar " + (invIdx + 1));
				}
				if (invIdx >= 9 && invIdx <= 35) {
					return new SlotTarget(invIdx, "inventory." + (invIdx - 9), "Inventar Slot " + (invIdx - 8));
				}
				if (invIdx == 36) {
					return new SlotTarget(8, "armor.feet", "Rüstung: Schuhe");
				}
				if (invIdx == 37) {
					return new SlotTarget(7, "armor.legs", "Rüstung: Hose");
				}
				if (invIdx == 38) {
					return new SlotTarget(6, "armor.chest", "Rüstung: Brustplatte");
				}
				if (invIdx == 39) {
					return new SlotTarget(5, "armor.head", "Rüstung: Helm");
				}
				if (invIdx == 40) {
					return new SlotTarget(45, "weapon.offhand", "Nebenhand");
				}
			}
			return new SlotTarget(-1, null, "Container-Slot #" + slot.index + " (Nur Lesen)");
		}
	}

	public record SyncStatus(SyncMode mode, String badgeText, String applyButtonText, String reasonTooltip) {
		public boolean canApply() {
			return mode != SyncMode.READ_ONLY;
		}
	}

	public record ApplyResult(boolean success, String message) {
	}

	private SyncHandler() {
	}

	public static SyncStatus resolveStatus(Minecraft mc, SlotTarget target) {
		LocalPlayer player = mc.player;
		if (player == null || mc.gameMode == null) {
			return new SyncStatus(SyncMode.READ_ONLY, "Nur Lesen", "Keine Rechte (Read-Only)",
				"Kein aktiver Spieler gefunden.");
		}

		ModConfig cfg = ModConfig.get();
		boolean isCreative = player.hasInfiniteMaterials();
		boolean hasCommandRights = hasCommandPermission(mc, player);

		if (isCreative && cfg.preferCreativeSync && target.supportsCreativeSync()) {
			return new SyncStatus(
				SyncMode.CREATIVE_PACKET,
				net.minecraft.network.chat.Component.translatable("ici.sync.creative.badge").getString(),
				net.minecraft.network.chat.Component.translatable("ici.sync.creative.button").getString(),
				net.minecraft.network.chat.Component.translatable("ici.sync.creative.tooltip").getString()
			);
		}

		if (cfg.allowCommandFallback && hasCommandRights && target.supportsCommandSync()) {
			return new SyncStatus(
				SyncMode.COMMAND_ITEM_MODIFY,
				net.minecraft.network.chat.Component.translatable("ici.sync.command.badge").getString(),
				net.minecraft.network.chat.Component.translatable("ici.sync.command.button").getString(),
				net.minecraft.network.chat.Component.translatable("ici.sync.command.tooltip").getString()
			);
		}

		if (isCreative && target.supportsCreativeSync()) {
			return new SyncStatus(
				SyncMode.CREATIVE_PACKET,
				net.minecraft.network.chat.Component.translatable("ici.sync.creative.badge").getString(),
				net.minecraft.network.chat.Component.translatable("ici.sync.creative.button").getString(),
				net.minecraft.network.chat.Component.translatable("ici.sync.creative.tooltip").getString()
			);
		}

		if (!target.supportsCreativeSync() && !target.supportsCommandSync()) {
			return new SyncStatus(
				SyncMode.READ_ONLY,
				net.minecraft.network.chat.Component.translatable("ici.sync.readonly.badge").getString(),
				net.minecraft.network.chat.Component.translatable("ici.sync.container.button").getString(),
				net.minecraft.network.chat.Component.translatable("ici.sync.container.tooltip").getString()
			);
		}

		return new SyncStatus(
			SyncMode.READ_ONLY,
			net.minecraft.network.chat.Component.translatable("ici.sync.readonly.badge").getString(),
			net.minecraft.network.chat.Component.translatable("ici.sync.readonly.button").getString(),
			net.minecraft.network.chat.Component.translatable("ici.sync.readonly.tooltip").getString()
		);
	}

	/** True if items can be written into the player's inventory (Creative packet or /item replace with OP). */
	public static boolean canWriteInventory(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.gameMode == null) {
			return false;
		}
		return player.hasInfiniteMaterials() || (ModConfig.get().allowCommandFallback && hasCommandPermission(mc, player));
	}

	/**
	 * Puts a copy of {@code stack} into the given player inventory slot, replacing what is there
	 * (Creative: slot packet, otherwise /item replace when the player has command rights).
	 */
	public static ApplyResult putIntoInventory(Minecraft mc, int invIdx, ItemStack stack, HolderLookup.Provider registries) {
		LocalPlayer player = mc.player;
		SlotTarget target = SlotTarget.forInventoryIndex(invIdx);
		if (player == null || mc.gameMode == null || !target.supportsCreativeSync()) {
			return new ApplyResult(false, "No player / invalid slot.");
		}
		// the server refuses (or can't even read: over 99 = disconnect) a stack above its stack size
		if (!stack.isEmpty() && (stack.getCount() > 99 || stack.getCount() > stack.getMaxStackSize())) {
			return new ApplyResult(false, "Too many items for one slot (" + stack.getCount() + " > " + Math.min(99, stack.getMaxStackSize())
				+ "): lower the count or raise max_stack_size.");
		}
		if (player.hasInfiniteMaterials()) {
			ItemStack copy = stack.copy();
			String problem = copy.isEmpty() ? null : encodeProblem(mc, copy);
			if (problem != null) {
				return new ApplyResult(false, problem);
			}
			mc.gameMode.handleCreativeModeItemAdd(copy, target.inventoryMenuSlot());
			player.inventoryMenu.getSlot(target.inventoryMenuSlot()).set(copy);
			return new ApplyResult(true, "Copied to " + target.displayLabel() + ".");
		}
		if (ModConfig.get().allowCommandFallback && hasCommandPermission(mc, player) && player.connection != null) {
			String itemArg;
			if (stack.isEmpty()) {
				itemArg = "minecraft:air";
			} else {
				String give = ComponentCodecHelper.buildGiveCommand(stack, registries);
				itemArg = give.substring("/give @s ".length());
				if (stack.getCount() <= 1) {
					itemArg += " 1";
				}
			}
			String cmd = itemCommand(mc) + " replace entity @s " + target.commandSlotName() + " with " + itemArg;
			if (cmd.length() + 1 > MAX_CHAT_COMMAND_LENGTH) {
				return new ApplyResult(false, "Item too large for /item replace (" + (cmd.length() + 1) + " > 256 chars). Use Creative mode.");
			}
			player.connection.sendCommand(cmd);
			return new ApplyResult(true, "Sent /item replace for " + target.displayLabel() + ".");
		}
		return new ApplyResult(false, "Needs Creative mode or OP rights to change your inventory.");
	}

	/**
	 * Name of the /item command. Plugins such as Essentials replace /item with their own command; servers that
	 * list the namespaced vanilla command (Paper/Spigot: "minecraft:item") get that one, everything else plain "item".
	 */
	private static String itemCommand(Minecraft mc) {
		try {
			if (mc.player != null && mc.player.connection != null
				&& mc.player.connection.getCommands().getRoot().getChild("minecraft:item") != null) {
				return "minecraft:item";
			}
		} catch (Throwable ignored) {
			// fall through to the plain command
		}
		return "item";
	}

	/**
	 * Encodes the stack the way the creative slot packet will. A value this server's registries don't know (for example
	 * an enchantment taken over from another server) makes the real encoding throw, and a packet that fails to encode
	 * disconnects the player. Returns null if the stack can be sent, otherwise a message for the user.
	 */
	private static String encodeProblem(Minecraft mc, ItemStack stack) {
		// the packet reads counts 1-99 only: anything above disconnects the player
		if (stack.getCount() > 99) {
			return "Too many items for one slot (" + stack.getCount() + " > 99).";
		}
		if (mc.player == null || mc.player.connection == null) {
			return null;
		}
		io.netty.buffer.ByteBuf raw = io.netty.buffer.Unpooled.buffer();
		try {
			ItemStack.OPTIONAL_STREAM_CODEC.encode(new net.minecraft.network.RegistryFriendlyByteBuf(raw, mc.player.connection.registryAccess()), stack);
			return null;
		} catch (RuntimeException e) {
			return "Can't send this item: it holds a value this server doesn't know ("
				+ ComponentCodecHelper.shortError(e.getMessage()) + "). Remove or re-add that component.";
		} finally {
			raw.release();
		}
	}

	private static boolean hasCommandPermission(Minecraft mc, LocalPlayer player) {
		// In singleplayer with cheats or multiplayer with OP (level >= 2), command permissions are granted.
		// Check via integrated server or client permission level if available.
		try {
			// Minecraft 26.x / 1.21.11+ permission check: check if singleplayer allows commands or player has gamemaster permissions
			if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
				var serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(player.getUUID());
				if (serverPlayer != null) {
					return serverPlayer.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
				}
			}
			return player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
		} catch (Throwable ignored) {
			return false;
		}
	}

	public static ApplyResult apply(
		Minecraft mc,
		SlotTarget target,
		ItemStack originalStack,
		ItemStack editedStack,
		HolderLookup.Provider registries
	) {
		SyncStatus status = resolveStatus(mc, target);
		if (status.mode() == SyncMode.READ_ONLY) {
			return new ApplyResult(false, status.reasonTooltip());
		}

		if (status.mode() == SyncMode.CREATIVE_PACKET) {
			ItemStack copy = editedStack.copy();
			String problem = encodeProblem(mc, copy);
			if (problem != null) {
				return new ApplyResult(false, problem);
			}
			mc.gameMode.handleCreativeModeItemAdd(copy, target.inventoryMenuSlot());
			mc.player.inventoryMenu.getSlot(target.inventoryMenuSlot()).set(copy);
			return new ApplyResult(true, "Per Creative-Packet angewendet!");
		}

		// COMMAND_ITEM_MODIFY: compute diff per component and send /item modify
		return applyViaItemModify(mc, target, originalStack, editedStack, registries);
	}

	private static ApplyResult applyViaItemModify(
		Minecraft mc,
		SlotTarget target,
		ItemStack originalStack,
		ItemStack editedStack,
		HolderLookup.Provider registries
	) {
		if (mc.player == null || mc.player.connection == null) {
			return new ApplyResult(false, "Keine Serververbindung aktiv.");
		}
		String itemCommand = itemCommand(mc);

		DataComponentPatch.SplitResult oldSplit = originalStack.getComponentsPatch().split();
		DataComponentPatch.SplitResult newSplit = editedStack.getComponentsPatch().split();

		Set<DataComponentType<?>> allTypes = new LinkedHashSet<>();
		allTypes.addAll(oldSplit.added().keySet());
		allTypes.addAll(oldSplit.removed());
		allTypes.addAll(newSplit.added().keySet());
		allTypes.addAll(newSplit.removed());

		List<String> commands = new ArrayList<>();
		List<String> tooLong = new ArrayList<>();

		for (DataComponentType<?> type : allTypes) {
			if (type.codec() == null) {
				continue;
			}
			boolean oldRemoved = oldSplit.removed().contains(type);
			boolean newRemoved = newSplit.removed().contains(type);
			Object oldAdded = oldSplit.added().get(type);
			Object newAdded = newSplit.added().get(type);

			if (oldRemoved == newRemoved && Objects.equals(oldAdded, newAdded)) {
				continue;
			}

			String compId = ComponentCodecHelper.getComponentId(type);
			String entryJson;
			if (newRemoved) {
				entryJson = "\"!" + compId + "\":{}";
			} else if (newAdded != null) {
				entryJson = "\"" + compId + "\":" + ComponentCodecHelper.encodeToCompactJson(type, newAdded, registries);
			} else {
				// Reverted to default: set default value if present, otherwise remove
				Object def = editedStack.getPrototype().get(type);
				if (def != null) {
					entryJson = "\"" + compId + "\":" + ComponentCodecHelper.encodeToCompactJson(type, def, registries);
				} else {
					entryJson = "\"!" + compId + "\":{}";
				}
			}

			String cmd = itemCommand + " modify entity @s " + target.commandSlotName()
				+ " {\"function\":\"minecraft:set_components\",\"components\":{" + entryJson + "}}";

			if (cmd.length() + 1 > MAX_CHAT_COMMAND_LENGTH) {
				tooLong.add(ComponentCodecHelper.getShortComponentId(type) + " (" + (cmd.length() + 1) + " Zeichen)");
			} else {
				commands.add(cmd);
			}
		}

		// Also sync stack count changes in Survival/Command mode via minecraft:set_count
		if (editedStack.getCount() != originalStack.getCount()) {
			String countCmd = itemCommand + " modify entity @s " + target.commandSlotName()
				+ " {\"function\":\"minecraft:set_count\",\"count\":" + editedStack.getCount() + "}";
			commands.add(countCmd);
		}

		if (!tooLong.isEmpty()) {
			return new ApplyResult(false, "Zu lang für /item modify (>256 Zeichen): " + String.join(", ", tooLong) + ". Nutze '/give kopieren'.");
		}

		if (commands.isEmpty()) {
			return new ApplyResult(true, "Keine Änderungen zum Senden.");
		}

		for (String cmd : commands) {
			mc.player.connection.sendCommand(cmd);
		}
		return new ApplyResult(true, commands.size() + " Änderung(en) per /item modify gesendet!");
	}
}
