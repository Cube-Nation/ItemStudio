package de.cubenation.itemstudio.gametest;

import de.cubenation.itemstudio.ComponentCatalog;
import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.SyncHandler;
import de.cubenation.itemstudio.ui.ItemComponentInspectorScreen;
import de.cubenation.itemstudio.ui.TextCapabilities;
import de.cubenation.itemstudio.ui.TextStudioScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Regression test for every command the mod writes, run against the real server of the test world: Mojang renames keys
 * in them (26.3: "function" of an item modifier became "type"). In Survival with OP it adds, removes and resets each
 * component with /item modify and writes slots with /item replace, then compares what arrives in the inventory. The
 * copied /give, /tellraw and /title are run as well. Run alone with {@code -Pshots=commands}.
 */
public class CommandsTest implements FabricClientGameTest {
	private static final int FIRST = 9, SLOTS = 27;

	private final List<String> problems = new ArrayList<>();
	private final List<String> notes = new ArrayList<>();
	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	/** What a slot holds first and what the mod should turn it into. */
	private record Case(String name, ItemStack before, ItemStack after) {
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!ScreenshotTest.wantedCheck("commands")) return;
		this.context = context;
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(ui -> ui.setAllowCommands(true)).create()) {
			this.world = world;
			context.waitFor(mc -> mc.player != null && mc.level != null);
			run("gamemode survival @a");
			context.waitFor(mc -> !mc.player.hasInfiniteMaterials());

			modes();
			if (!problems.isEmpty()) throw new AssertionError(problems.toString());
			wornStack();
			modifyEveryComponent();
			modifySeveral();
			modifyEverySlot();
			replaceEverySlot();
			cursor();
			giveEveryComponent();
			texts();
		}
		notes.forEach(n -> System.out.println("[commands-test] " + n));
		problems.forEach(p -> System.out.println("[commands-test] FAIL " + p));
		if (!problems.isEmpty()) {
			throw new AssertionError(problems.size() + " command problem(s) in this game version, first: " + problems.getFirst());
		}
	}

	// ---------------------------------------------------------------- checks

	/** Survival with OP uses commands, without OP (or with the setting off) the inspector is read-only. */
	private void modes() {
		expect("mode with OP", "COMMAND_ITEM_MODIFY", mode());
		var cfg = de.cubenation.itemstudio.ModConfig.get();
		boolean was = cfg.allowCommandFallback;
		cfg.allowCommandFallback = false;
		expect("mode with the setting off", "READ_ONLY", mode());
		cfg.allowCommandFallback = was;
	}

	/** Durability and a stack size above 1: Creative takes it, commands don't, and the mod says so instead of sending them. */
	private void wornStack() {
		ItemStack plain = new ItemStack(Items.WOODEN_SWORD);
		ItemStack worn = plain.copy();
		worn.set(DataComponents.MAX_STACK_SIZE, 16);
		worn.set(DataComponents.DAMAGE, 20);
		worn.setCount(5);
		var target = SyncHandler.SlotTarget.forInventoryIndex(FIRST);
		run("clear @a");
		fill(slot -> plain, FIRST, 1);
		expect("worn stack by command", "false", context.computeOnClient(mc -> "" + SyncHandler.apply(mc, target, plain, worn, mc.level.registryAccess()).success()));
		if (execute(context.computeOnClient(mc -> ComponentCodecHelper.buildGiveCommand(worn, mc.level.registryAccess()))) == null) {
			notes.add("/give now accepts items with durability that stack: SyncHandler.wearsAndStacks is no longer needed");
		}
		run("clear @a");
		run("gamemode creative @a");
		context.waitFor(mc -> mc.player.hasInfiniteMaterials());
		expect("worn stack in Creative", "true", context.computeOnClient(mc -> "" + SyncHandler.apply(mc, target, ItemStack.EMPTY, worn, mc.level.registryAccess()).success()));
		context.waitTicks(10);
		boolean there = world.getServer().computeOnServer(server ->
			ItemStack.matches(worn, server.getPlayerList().getPlayers().getFirst().getInventory().getItem(FIRST)));
		expect("worn stack on the server", "true", "" + there);
		run("gamemode survival @a");
		context.waitFor(mc -> !mc.player.hasInfiniteMaterials());
		run("clear @a");
	}

	private String mode() {
		return context.computeOnClient(mc -> SyncHandler.resolveStatus(mc, SyncHandler.SlotTarget.forInventoryIndex(FIRST)).mode().name());
	}

	/** Each component: added to a plain item, removed from an item that has it, and put back to the item's default. */
	private void modifyEveryComponent() {
		Map<DataComponentType<?>, Object> samples = context.computeOnClient(CommandsTest::samples);
		List<Case> cases = context.computeOnClient(mc -> {
			List<Case> out = new ArrayList<>();
			samples.forEach((type, value) -> {
				String name = ComponentCodecHelper.getShortComponentId(type);
				ItemStack plain = new ItemStack(Items.STICK);
				if (Objects.equals(plain.get(type), value)) return;
				ItemStack with = plain.copy();
				set(with, type, value);
				out.add(new Case("add " + name, plain, with));
				out.add(new Case("undo " + name, with, plain));
			});
			for (DataComponentType<?> type : BuiltInRegistries.DATA_COMPONENT_TYPE) {
				if (type.codec() == null) continue;
				// any item that has it by default
				for (Item item : BuiltInRegistries.ITEM) {
					ItemStack plain = new ItemStack(item);
					if (item == Items.AIR || plain.get(type) == null) continue;
					ItemStack without = plain.copy();
					without.remove(type);
					String name = ComponentCodecHelper.getShortComponentId(type) + " of " + BuiltInRegistries.ITEM.getKey(item).getPath();
					out.add(new Case("remove " + name, plain, without));
					out.add(new Case("default " + name, without, plain));
					break;
				}
			}
			return out;
		});
		modify("/item modify", cases);
	}

	private void modifySeveral() {
		modify("/item modify, several", context.computeOnClient(mc -> {
			ItemStack before = new ItemStack(Items.DIAMOND_SWORD);
			before.set(DataComponents.CUSTOM_NAME, Component.literal("Old"));
			ItemStack after = new ItemStack(Items.DIAMOND_SWORD);
			after.set(DataComponents.ITEM_MODEL, net.minecraft.resources.Identifier.withDefaultNamespace("spectral_arrow"));
			after.set(DataComponents.CUSTOM_NAME, Component.literal("It's \"new\" {§} ✎ \\ äöü").withColor(0x38BDF8));
			after.remove(DataComponents.LORE);
			ItemStack few = new ItemStack(Items.TORCH, 3);
			ItemStack many = new ItemStack(Items.TORCH, 40);
			ItemStack one = new ItemStack(Items.TORCH, 1);
			ItemStack tool = one.copy();
			set(tool, DataComponents.MAX_DAMAGE, 100);
			tool.set(DataComponents.DAMAGE, 5);
			ItemStack big = one.copy();
			big.set(DataComponents.MAX_STACK_SIZE, 99);
			big.setCount(99);
			ItemStack all = after.transmuteCopy(Items.TORCH, 7);
			all.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(Component.literal("A line of lore that needs some room"),
				Component.literal("and another one with §acodes"))));
			all.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
			all.set(DataComponents.RARITY, net.minecraft.world.item.Rarity.EPIC);
			all.set(DataComponents.MAX_STACK_SIZE, 16);
			// another item, with the changes kept
			ItemStack worn = before.copy();
			worn.set(DataComponents.MAX_DAMAGE, 5000);
			worn.set(DataComponents.DAMAGE, 40);
			ItemStack netherite = ItemComponentInspectorScreen.withItem(worn, Items.NETHERITE_SWORD);
			netherite.set(DataComponents.CUSTOM_NAME, Component.literal("New"));
			ItemStack named = many.copy();
			named.set(DataComponents.CUSTOM_NAME, Component.literal("Torch"));
			return List.of(new Case("other item", worn, netherite), new Case("tool to a stackable item", worn, ItemComponentInspectorScreen.withItem(worn, Items.STICK)),
				new Case("stack to another tool", named, ItemComponentInspectorScreen.withItem(named, Items.IRON_AXE)),
				new Case("stack to another stack", named, ItemComponentInspectorScreen.withItem(named, Items.ENDER_PEARL)), new Case("name, model, removed lore", before, after), new Case("count up", few, many), new Case("count down", many, one),
				new Case("stack to tool", many, tool), new Case("tool to stack", tool, big), new Case("many changes", few, all));
		}));
	}

	/** The names of all slots: hotbar, inventory, armour, off hand. */
	private void modifyEverySlot() {
		Function<Integer, Case> cases = slot -> {
			ItemStack before = forSlot(slot, new ItemStack(Items.STICK));
			ItemStack after = before.copy();
			after.set(DataComponents.CUSTOM_NAME, Component.literal("Slot"));
			return new Case("slot " + slot, before, after);
		};
		run("clear @a");
		fill(slot -> cases.apply(slot).before(), 0, 41);
		context.runOnClient(mc -> {
			for (int i = 0; i <= 40; i++) apply(mc, i, cases.apply(i).before(), cases.apply(i).after(), "slot " + i);
		});
		context.waitTicks(10);
		compare("/item modify", 0, cases, 41);
	}

	/** The game only takes fitting armour in the feet, legs and chest slot. */
	private static ItemStack forSlot(int slot, ItemStack other) {
		if (other.isEmpty()) return other;
		return switch (slot) {
			case 36 -> new ItemStack(Items.DIAMOND_BOOTS);
			case 37 -> new ItemStack(Items.DIAMOND_LEGGINGS);
			case 38 -> new ItemStack(Items.DIAMOND_CHESTPLATE);
			default -> other;
		};
	}

	private void replaceEverySlot() {
		ItemStack[] items = context.computeOnClient(mc -> {
			ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
			sword.set(DataComponents.CUSTOM_NAME, Component.literal("It's \"new\""));
			sword.remove(DataComponents.ATTRIBUTE_MODIFIERS);
			return new ItemStack[]{new ItemStack(Items.TORCH), new ItemStack(Items.TORCH, 40), sword, ItemStack.EMPTY};
		});
		for (ItemStack item : items) {
			run("clear @a");
			fill(slot -> new ItemStack(Items.DIRT, 2), 0, 41);
			context.runOnClient(mc -> {
				for (int i = 0; i <= 40; i++) {
					var r = SyncHandler.putIntoInventory(mc, i, forSlot(i, item), mc.level.registryAccess());
					if (!r.success()) problems.add("/item replace slot " + i + ": " + r.message());
				}
			});
			context.waitTicks(10);
			compare("/item replace", 0, i -> new Case("slot " + i + " with " + (item.isEmpty() ? "nothing" : item.toString()), item, forSlot(i, item)), 41);
		}
	}

	/** "Copy /give" of an item with each component, run by the server. */
	private void giveEveryComponent() {
		Map<String, ItemStack> items = context.computeOnClient(mc -> {
			Map<String, ItemStack> out = new LinkedHashMap<>();
			samples(mc).forEach((type, value) -> {
				ItemStack s = new ItemStack(Items.STICK);
				set(s, type, value);
				out.put(ComponentCodecHelper.getShortComponentId(type), s);
			});
			ItemStack removed = new ItemStack(Items.DIAMOND_SWORD);
			removed.remove(DataComponents.ATTRIBUTE_MODIFIERS);
			removed.remove(DataComponents.MAX_DAMAGE);
			out.put("removed components", removed);
			out.put("count", new ItemStack(Items.TORCH, 40));
			return out;
		});
		List<Map.Entry<String, ItemStack>> all = new ArrayList<>(items.entrySet());
		for (int from = 0; from < all.size(); from += SLOTS) {
			var part = all.subList(from, Math.min(all.size(), from + SLOTS));
			List<ItemStack> given = new ArrayList<>();
			for (int i = 0; i < part.size(); i++) {
				ItemStack stack = part.get(i).getValue();
				// each into an empty inventory, so that equal ones don't stack
				world.getServer().runCommand("clear @a");
				String error = execute(context.computeOnClient(mc -> ComponentCodecHelper.buildGiveCommand(stack, mc.level.registryAccess())));
				if (error != null) problems.add("/give " + part.get(i).getKey() + ": " + error);
				given.add(world.getServer().computeOnServer(server -> {
					var inv = server.getPlayerList().getPlayers().getFirst().getInventory();
					for (int slot = 0; slot < 36; slot++) if (!inv.getItem(slot).isEmpty()) return inv.getItem(slot).copy();
					return ItemStack.EMPTY;
				}));
			}
			run("clear @a");
			fill(slot -> slot - FIRST < given.size() ? given.get(slot - FIRST) : ItemStack.EMPTY, FIRST, SLOTS);
			context.waitTicks(5);
			compare("/give", FIRST, i -> i < part.size() ? new Case(part.get(i).getKey(), part.get(i).getValue(), part.get(i).getValue()) : null, SLOTS);
		}
	}

	/** What Text Studio exports as /tellraw and /title, with every kind of element and event. */
	private void texts() {
		String[] samples = {
			"Plain \"quotes\" 'and' \\ backslash ✎ {braces} & §acode",
			"<b><gradient:#7DD3FC:#C084FC>Gradient</gradient></b> <shadow:#00000080>shadow</shadow> <font:minecraft:alt>font</font>\nsecond line",
			"<hover:show_text:'<green>Hover'>text</hover> <hover:show_item:'minecraft:diamond 5'>item</hover>",
			"<click:run_command:'/help'>run</click> <click:suggest_command:'/say hi'>suggest</click> <click:copy_to_clipboard:'x'>copy</click>"
				+ " <click:open_url:'https://example.com'>url</click> <insert:'x'>insert</insert>",
			"<key:key.inventory> <lang:item.minecraft.diamond> <lang:commands.give.success.single:'1':'a':'b'> <selector:@p> <score:@p:none>",
			"<sprite:items:item/diamond> <head:Notch>",
		};
		for (String text : samples) {
			for (int format = 0; format < 2; format++) {
				int f = format;
				String command = context.computeOnClient(mc -> {
					TextStudioScreen screen = new TextStudioScreen(null, text, TextCapabilities.FULL, null);
					mc.gui.setScreen(screen);
					try {
						var field = TextStudioScreen.class.getDeclaredField("exportFormatIdx");
						field.setAccessible(true);
						field.set(screen, f);
						var export = TextStudioScreen.class.getDeclaredMethod("computeCurrentExportString");
						export.setAccessible(true);
						return (String) export.invoke(screen);
					} catch (ReflectiveOperationException e) {
						throw new IllegalStateException(e);
					}
				});
				if (!command.startsWith(f == 0 ? "/tellraw " : "/title ")) problems.add("export is no command: " + command);
				String error = execute(command);
				if (error != null) problems.add(command + ": " + error);
			}
		}
		context.runOnClient(mc -> mc.gui.setScreen(null));
		notes.add(samples.length * 2 + " /tellraw and /title commands");
	}

	// ---------------------------------------------------------------- helpers

	/** A value for each component that can be saved: the one "+ Add" starts with, else from an item that has it. */
	private static Map<DataComponentType<?>, Object> samples(Minecraft mc) {
		Map<DataComponentType<?>, Object> out = new LinkedHashMap<>();
		for (DataComponentType<?> type : BuiltInRegistries.DATA_COMPONENT_TYPE) {
			if (type.codec() == null) continue;
			Object value = ComponentCodecHelper.decodeFromSnbt(type, ComponentCatalog.getInfo(type).defaultSnbt(), mc.level.registryAccess())
				.result().map(v -> (Object) v).orElse(null);
			for (Item item : BuiltInRegistries.ITEM) {
				if (value != null) break;
				value = new ItemStack(item).get(type);
			}
			if (value != null) out.put(type, value);
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	private static <T> void set(ItemStack stack, DataComponentType<T> type, Object value) {
		stack.set(type, (T) value);
		// commands refuse both together
		if (type == DataComponents.MAX_DAMAGE) stack.set(DataComponents.MAX_STACK_SIZE, 1);
	}

	private void modify(String what, List<Case> cases) {
		int skipped = 0;
		for (int from = 0; from < cases.size(); from += SLOTS) {
			List<Case> part = cases.subList(from, Math.min(cases.size(), from + SLOTS));
			run("clear @a");
			fill(slot -> slot - FIRST < part.size() ? part.get(slot - FIRST).before() : ItemStack.EMPTY, FIRST, SLOTS);
			boolean[] sent = new boolean[part.size()];
			context.runOnClient(mc -> {
				for (int i = 0; i < part.size(); i++) sent[i] = apply(mc, FIRST + i, part.get(i).before(), part.get(i).after(), part.get(i).name());
			});
			context.waitTicks(10);
			for (boolean b : sent) if (!b) skipped++;
			compare(what, FIRST, i -> i < part.size() && sent[i] ? part.get(i) : null, SLOTS);
		}
		notes.add(what + ": " + cases.size() + " changes, " + skipped + " too long for a command");
	}

	/** The trash can and Delete in containers: one item and the whole stack off the cursor. */
	private void cursor() {
		world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().getFirst().containerMenu.setCarried(new ItemStack(Items.TORCH, 5)));
		context.waitTicks(3);
		for (boolean one : new boolean[]{true, false}) {
			context.runOnClient(mc -> {
				try {
					var m = SyncHandler.class.getDeclaredMethod("deleteFromCursor", Minecraft.class, boolean.class);
					m.setAccessible(true);
					m.invoke(null, mc, one);
				} catch (ReflectiveOperationException e) {
					throw new IllegalStateException(e);
				}
			});
			context.waitTicks(10);
			expect("cursor, " + (one ? "one item" : "all"), one ? "4" : "0", world.getServer().computeOnServer(server ->
				String.valueOf(server.getPlayerList().getPlayers().getFirst().containerMenu.getCarried().getCount())));
		}
	}

	/** Same path as the inspector's Apply button. Returns false if the value is too long for a command. */
	private boolean apply(Minecraft mc, int slot, ItemStack before, ItemStack after, String name) {
		var r = SyncHandler.apply(mc, SyncHandler.SlotTarget.forInventoryIndex(slot), before, after, mc.level.registryAccess());
		if (r.success()) return true;
		if (r.message().startsWith("Too long")) notes.add(name + ": too long");
		else problems.add("/item modify " + name + ": " + r.message());
		return false;
	}

	/** Puts items into the server's inventory; waits until the client has them. */
	private void fill(Function<Integer, ItemStack> items, int from, int count) {
		world.getServer().runOnServer(server -> {
			var inv = server.getPlayerList().getPlayers().getFirst().getInventory();
			for (int i = from; i < from + count; i++) inv.setItem(i, items.apply(i).copy());
		});
		context.waitTicks(5);
	}

	private void compare(String what, int from, Function<Integer, Case> cases, int count) {
		// a busy computer brings the items late, so look again before calling them wrong
		List<String> wrong = differences(what, from, cases, count);
		for (int tries = 0; !wrong.isEmpty() && tries < 20; tries++) {
			context.waitTicks(5);
			wrong = differences(what, from, cases, count);
		}
		problems.addAll(wrong);
	}

	private List<String> differences(String what, int from, Function<Integer, Case> cases, int count) {
		return context.computeOnClient(mc -> {
			List<String> out = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				Case c = cases.apply(i);
				if (c == null) continue;
				ItemStack got = mc.player.getInventory().getItem(from + i);
				if (!ItemStack.matches(got, c.after())) out.add(what + " " + c.name() + ": wanted " + text(mc, c.after()) + ", got " + text(mc, got));
			}
			return out;
		});
	}

	private static String text(Minecraft mc, ItemStack stack) {
		String s = stack.isEmpty() ? "nothing" : ComponentCodecHelper.buildGiveCommand(stack, mc.level.registryAccess()).substring(9);
		return s.length() > 300 ? s.substring(0, 300) + "…" : s;
	}

	/** Runs a command as the player with OP; returns the error, null if it worked. */
	private String execute(String command) {
		return world.getServer().computeOnServer(server -> {
			var source = server.getPlayerList().getPlayers().getFirst().createCommandSourceStack();
			try {
				server.getCommands().getDispatcher().execute(command.substring(1), source);
				return null;
			} catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
				return e.getMessage();
			}
		});
	}

	private void run(String command) {
		world.getServer().runCommand(command);
		context.waitTicks(3);
	}

	private void expect(String what, String wanted, String got) {
		if (!wanted.equals(got)) problems.add(what + ": wanted " + wanted + ", got " + got);
	}
}
