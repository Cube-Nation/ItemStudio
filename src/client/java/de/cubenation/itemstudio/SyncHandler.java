package de.cubenation.itemstudio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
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
			return new SlotTarget(menuSlot, "weapon.mainhand", "Main hand (hotbar " + (selected + 1) + ")");
		}

		/** Player inventory index (0-8 hotbar, 9-35 main, 36-39 armor feet..head, 40 offhand). */
		public static SlotTarget forInventoryIndex(int invIdx) {
			if (invIdx >= 0 && invIdx <= 8) {
				return new SlotTarget(36 + invIdx, "hotbar." + invIdx, "Hotbar " + (invIdx + 1));
			}
			if (invIdx >= 9 && invIdx <= 35) {
				return new SlotTarget(invIdx, "inventory." + (invIdx - 9), "Inventory slot " + (invIdx - 8));
			}
			return switch (invIdx) {
				case 36 -> new SlotTarget(8, "armor.feet", "Boots");
				case 37 -> new SlotTarget(7, "armor.legs", "Leggings");
				case 38 -> new SlotTarget(6, "armor.chest", "Chestplate");
				case 39 -> new SlotTarget(5, "armor.head", "Helmet");
				case 40 -> new SlotTarget(45, "weapon.offhand", "Off hand");
				default -> new SlotTarget(-1, null, "Unknown slot");
			};
		}

		public static SlotTarget forContainerSlot(Slot slot, LocalPlayer player) {
			if (slot == null) {
				return new SlotTarget(-1, null, "Unknown slot");
			}
			// Creative inventory: use the wrapped real slot (its container slot is the inventory index)
			if (slot instanceof de.cubenation.itemstudio.mixin.SlotWrapperAccessor wrapper) {
				slot = wrapper.itemstudio$getTarget();
			}
			if (slot.container instanceof Inventory) {
				SlotTarget own = forInventoryIndex(slot.getContainerSlot());
				if (own.supportsCreativeSync()) return own;
			}
			return new SlotTarget(-1, null, "Container slot #" + slot.index + " (read only)");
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
			return new SyncStatus(SyncMode.READ_ONLY, "Read only", "No rights (read only)",
				"No player found.");
		}

		ModConfig cfg = ModConfig.get();
		boolean isCreative = creativeWrites(mc);
		boolean hasCommandRights = hasCommandPermission(mc, player);

		if (isCreative && target.supportsCreativeSync()) {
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

		if (target.supportsCreativeSync() && PluginMenu.isOpen(mc)) {
			return new SyncStatus(SyncMode.READ_ONLY, "Read-Only", "Plugin menu (Read-Only)",
				"The menu of a plugin is still open and would close without saving. " + PluginMenu.NEEDS_OP);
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

	/** True if the inventory can be written with Creative slot packets: in Creative, but not while a plugin's menu is open. */
	public static boolean creativeWrites(Minecraft mc) {
		return mc.player != null && mc.player.hasInfiniteMaterials() && !PluginMenu.isOpen(mc);
	}

	/** True if items can be written into the player's inventory (Creative packet or /item replace with OP). */
	public static boolean canWriteInventory(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.gameMode == null) {
			return false;
		}
		return creativeWrites(mc) || (ModConfig.get().allowCommandFallback && hasCommandPermission(mc, player));
	}

	public static final String COMMANDS_REFUSE = "Commands refuse items with durability (max_damage) that stack above 1. In Creative mode it works.";

	/** Durability and a stack size above 1: fine in the game and in Creative, but /give and /item don't accept it. */
	public static boolean wearsAndStacks(ItemStack stack) {
		return stack.has(DataComponents.MAX_DAMAGE) && stack.getMaxStackSize() > 1;
	}

	/** True if the server takes this stack in a Creative slot packet. */
	static boolean creativeAccepts(Minecraft mc, ItemStack stack) {
		return stack.isEmpty() || stack.getCount() <= Math.min(99, stack.getMaxStackSize()) && mc.level != null
			&& stack.isItemEnabled(mc.level.enabledFeatures()) && encodeProblem(mc, stack) == null;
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
		if (creativeWrites(mc)) {
			ItemStack copy = stack.copy();
			String problem = copy.isEmpty() ? null : encodeProblem(mc, copy);
			if (problem != null) {
				return new ApplyResult(false, problem);
			}
			// a copy of its own for the packet: it is sent later, and a click right after this may already empty the slot's stack
			PendingWrites.drop(mc.player.inventoryMenu.getSlot(target.inventoryMenuSlot()));
			mc.gameMode.handleCreativeModeItemAdd(copy.copy(), target.inventoryMenuSlot());
			player.inventoryMenu.getSlot(target.inventoryMenuSlot()).set(copy);
			return new ApplyResult(true, "Copied to " + target.displayLabel() + ".");
		}
		if (ModConfig.get().allowCommandFallback && hasCommandPermission(mc, player) && player.connection != null) {
			if (wearsAndStacks(stack)) return new ApplyResult(false, COMMANDS_REFUSE);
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
		return new ApplyResult(false, PluginMenu.isOpen(mc) ? PluginMenu.NEEDS_OP : "Needs Creative mode or OP rights to change your inventory.");
	}

	/**
	 * Survival with OP: deletes the stack on the cursor, or one item of it, by command. The client shows it once the
	 * server answers; if the command comes too early or fails, the stack just stays on the cursor.
	 */
	static boolean deleteFromCursor(Minecraft mc, boolean one) {
		LocalPlayer player = mc.player;
		if (player == null || player.connection == null || !ModConfig.get().allowCommandFallback || !hasCommandPermission(mc, player)) return false;
		player.connection.sendCommand(itemCommand(mc) + (one ? " modify entity @s player.cursor {type:\"minecraft:set_count\",count:-1,add:true}"
			: " replace entity @s player.cursor with minecraft:air"));
		return true;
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
			String component = unsendableComponent(mc, stack);
			return "Can't send this item, " + (component != null ? component + " has" : "it holds") + " a value the game or this server doesn't accept: "
				+ ComponentCodecHelper.shortError(e.getMessage());
		} finally {
			raw.release();
		}
	}

	/** The component that makes the item impossible to send, or null if none does on its own. */
	private static String unsendableComponent(Minecraft mc, ItemStack stack) {
		var added = stack.getComponentsPatch().split().added();
		for (DataComponentType<?> type : added.keySet()) {
			if (!canSend(mc, type, added.get(type))) return ComponentCodecHelper.getShortComponentId(type);
		}
		return null;
	}

	@SuppressWarnings("unchecked")
	private static <T> boolean canSend(Minecraft mc, DataComponentType<T> type, Object value) {
		io.netty.buffer.ByteBuf raw = io.netty.buffer.Unpooled.buffer();
		try {
			type.streamCodec().encode(new net.minecraft.network.RegistryFriendlyByteBuf(raw, mc.player.connection.registryAccess()), (T) value);
			return true;
		} catch (RuntimeException e) {
			return false;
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
			PendingWrites.drop(mc.player.inventoryMenu.getSlot(target.inventoryMenuSlot()));
			mc.gameMode.handleCreativeModeItemAdd(copy.copy(), target.inventoryMenuSlot());
			mc.player.inventoryMenu.getSlot(target.inventoryMenuSlot()).set(copy);
			return new ApplyResult(true, "Changes applied.");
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
			return new ApplyResult(false, "Not connected to a server.");
		}
		if (wearsAndStacks(editedStack)) return new ApplyResult(false, COMMANDS_REFUSE);
		String itemCommand = itemCommand(mc);

		DataComponentPatch.SplitResult oldSplit = originalStack.getComponentsPatch().split();
		DataComponentPatch.SplitResult newSplit = editedStack.getComponentsPatch().split();

		Set<DataComponentType<?>> allTypes = new LinkedHashSet<>();
		// these depend on each other (commands refuse an item that is damageable and stackable), so they go into the same command
		allTypes.add(DataComponents.MAX_STACK_SIZE);
		allTypes.add(DataComponents.MAX_DAMAGE);
		allTypes.add(DataComponents.DAMAGE);
		allTypes.addAll(oldSplit.added().keySet());
		allTypes.addAll(oldSplit.removed());
		allTypes.addAll(newSplit.added().keySet());
		allTypes.addAll(newSplit.removed());

		List<String> commands = new ArrayList<>();
		List<String> tooLong = new ArrayList<>();
		// "type" since 26.3 ("function" before); short names, because a command holds only 256 characters
		String head = itemCommand + " modify entity @s " + target.commandSlotName() + " {type:set_components,components:{";
		StringBuilder entries = new StringBuilder();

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

			String compId = ComponentCodecHelper.getShortComponentId(type);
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

			entryJson = ComponentCodecHelper.commandSafe(entryJson);
			int length = head.length() + entryJson.length() + 3;
			if (length > MAX_CHAT_COMMAND_LENGTH) {
				tooLong.add(ComponentCodecHelper.getShortComponentId(type) + " (" + length + " characters)");
				continue;
			}
			// as many changes per command as fit
			if (!entries.isEmpty() && length + entries.length() + 1 > MAX_CHAT_COMMAND_LENGTH) {
				commands.add(head + entries + "}}");
				entries.setLength(0);
			}
			if (!entries.isEmpty()) entries.append(',');
			entries.append(entryJson);
		}
		if (!entries.isEmpty()) commands.add(head + entries + "}}");
		// another item first: it takes over the components, the changes to them come after it
		if (!editedStack.is(originalStack.getItem())) {
			commands.addFirst(itemCommand + " modify entity @s " + target.commandSlotName() + " {type:set_item,item:\""
				+ net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(editedStack.getItem()) + "\"}");
		}

		if (editedStack.getCount() != originalStack.getCount()) {
			String countCmd = itemCommand + " modify entity @s " + target.commandSlotName()
				+ " {type:set_count,count:" + editedStack.getCount() + "}";
			// the count must fit the stack size before and after: fewer items first, more items last
			if (editedStack.getCount() < originalStack.getCount()) commands.addFirst(countCmd);
			else commands.add(countCmd);
		}

		if (!tooLong.isEmpty()) {
			return new ApplyResult(false, "Too long for /item modify (over 256 characters): " + String.join(", ", tooLong) + ". Copy the /give command instead.");
		}

		if (commands.isEmpty()) {
			return new ApplyResult(true, "No changes to send.");
		}

		for (String cmd : commands) {
			mc.player.connection.sendCommand(cmd);
		}
		return new ApplyResult(true, "Changes sent with /item modify.");
	}
}
