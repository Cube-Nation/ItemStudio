package de.cubenation.itemstudio.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import de.cubenation.itemstudio.ContainerTools;
import de.cubenation.itemstudio.library.Library;
import de.cubenation.itemstudio.library.LibraryScreen;
import de.cubenation.itemstudio.ui.SlotBoard;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The item library ({@code -Pshots=library}): vanilla hotbars stay vanilla; rows, kits, search, versions, undo, sharing,
 * the earlier file format; and the popup with real mouse and keyboard input in the creative inventory and a chest.
 */
final class LibraryTest {
	private static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;
	private static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;

	/** A folder with an unknown enchantment, an unknown item and 3 apples. */
	private static final String UNKNOWN = "itemstudio-folder:1:H4sIAAAAAAAACpWQwWoDMQxEf6XM2YekoRf9R0/dUhxb25jaUrCVLGXxvxd3WyjNKRchMeIxMytSBO0cxBcG4Vk+RBd5SMalwSEFFRDgEDRr3dbMZlzbdvgaTunKETT73NghcM4NtGI3xgCBsAa9iNHepUgTShIO1c9GMfmiEt/aojVOcEHLWYXFGq1//1jCyYuVoUwYmnGzxvXKleaqzSbQofcOh4H6NWff4bSm9/STQ3MEvbx2h/2tv6fN32AXjVQvx88J9zAfb5mH/5n9+Zz5Hmx3qLqMTnv/Aun1ueCxAQAA";

	private final ClientGameTestContext context;
	private final TestSingleplayerContext world;
	private final List<String> got = new ArrayList<>();
	private final List<String> want = new ArrayList<>();

	private LibraryTest(ClientGameTestContext context, TestSingleplayerContext world) {
		this.context = context;
		this.world = world;
	}

	static void run(ClientGameTestContext context, TestSingleplayerContext world) {
		LibraryTest t = new LibraryTest(context, world);
		t.start();
		t.data();
		t.unknownItems();
		t.earlierFormat();
		t.creativePopup();
		t.chestPopup();
		t.screen();
		t.savePopup();
		if (!t.got.equals(t.want)) {
			StringBuilder sb = new StringBuilder("Item library:");
			for (int i = 0; i < t.got.size(); i++) {
				if (!t.got.get(i).equals(t.want.get(i))) sb.append("\n  got    ").append(t.got.get(i)).append("\n  wanted ").append(t.want.get(i));
			}
			throw new AssertionError(sb.toString());
		}
	}

	private void check(String name, String expected, java.util.function.Function<Minecraft, Object> value) {
		want.add(name + ": " + expected);
		got.add(name + ": " + context.computeOnClient(value::apply));
	}

	private static String s(ItemStack stack) {
		return stack.isEmpty() ? "-" : stack.getCount() + " " + BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	private static String row(Library.Folder folder, int row) {
		List<String> out = new ArrayList<>();
		for (int i = 0; i < 3; i++) out.add(s(Library.stack(folder.get(row * 9 + i))));
		return String.join(",", out);
	}

	private static String inv(Minecraft mc, int from) {
		var inv = mc.player.getInventory();
		return s(inv.getItem(from)) + "," + s(inv.getItem(from + 1)) + "," + s(inv.getItem(from + 2));
	}

	private void command(String... commands) {
		for (String c : commands) world.getServer().runCommand(c);
		context.waitTicks(10);
	}

	private void data() {
		context.runOnClient(mc -> {
			mc.gui.setScreen(null);
			Library.clear();
			SlotBoard.DESTROYED.clear();
		});
		command("clear @a");
		context.runOnClient(mc -> {
			for (int b = 0; b < 9; b++) mc.getHotbarManager().get(b).storeFrom(mc.player.getInventory(), mc.level.registryAccess());
		});
		command("item replace entity @a hotbar.0 with minecraft:diamond_sword", "item replace entity @a hotbar.2 with minecraft:torch 16");
		// C + 5 saves into the vanilla hotbars and leaves the library alone
		context.runOnClient(mc -> CreativeModeInventoryScreen.handleHotbarLoadOrSave(mc, 4, false, true));
		check("vanilla key", "1 diamond_sword,16 torch library=0+2", mc -> {
			var items = mc.getHotbarManager().get(4).load(mc.level.registryAccess());
			return s(items.get(0)) + "," + s(items.get(2)) + " library=" + Library.unsorted().size() + "+" + Library.vanilla().size();
		});
		vanillaFolder();
		check("save hotbar", "2 rows 1 diamond_sword,-,16 torch", mc -> {
			Library.clear();
			Library.Folder folder = Library.newFolder("Halloween", List.of());
			Library.saveHotbar(folder, folder.rowCount());
			Library.saveHotbar(folder, folder.rowCount());
			// survives a restart
			Library.load();
			for (int b = 0; b < 9; b++) Library.clearRow(Library.vanilla(), b);
			SlotBoard.DESTROYED.clear();
			return Library.byId(folder.id).rowCount() + " rows " + row(Library.byId(folder.id), 1);
		});
		command("clear @a", "item replace entity @a hotbar.0 with minecraft:apple 3", "item replace entity @a hotbar.1 with minecraft:bread 2");
		// the hotbar looks like the row; replaced items move into the inventory, or into the trash if the library has them
		context.runOnClient(mc -> Library.loadRow(Library.active(), 0));
		context.waitTicks(10);
		check("load row", "1 diamond_sword,-,16 torch moved=3 apple,2 bread,- trash=0", mc -> inv(mc, 0) + " moved=" + inv(mc, 9)
			+ " trash=" + SlotBoard.DESTROYED.size());
		command("clear @a", "item replace entity @a hotbar.0 with minecraft:torch 16");
		context.runOnClient(mc -> Library.loadRow(Library.active(), 0));
		context.waitTicks(10);
		check("load over a saved item", "1 diamond_sword,-,16 torch moved=-,-,- trash=1", mc -> inv(mc, 0) + " moved=" + inv(mc, 9)
			+ " trash=" + SlotBoard.DESTROYED.size());
		command("clear @a", "item replace entity @a hotbar.0 with minecraft:apple 3");
		for (int i = 0; i < 27; i++) world.getServer().runCommand("item replace entity @a inventory." + i + " with minecraft:dirt");
		context.waitTicks(10);
		context.runOnClient(mc -> Library.loadRow(Library.active(), 0));
		context.waitTicks(10);
		check("load with a full inventory", "1 diamond_sword trash=3 apple", mc -> s(mc.player.getInventory().getItem(0)) + " trash="
			+ s(SlotBoard.DESTROYED.getFirst()));
		command("clear @a", "item replace entity @a hotbar.0 with minecraft:apple 3");
		context.runOnClient(mc -> Library.giveAll(Library.active()));
		context.waitTicks(10);
		check("give all", "1 diamond_sword,16 torch,1 diamond_sword", mc -> inv(mc, 9));

		check("search", "folder+item=2 id=1 lore=1 inside=1 keywords=1 none=0", mc -> {
			ItemStack paper = new ItemStack(Items.PAPER);
			paper.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(Component.literal("Vote reward"))));
			ItemStack box = new ItemStack(Items.SHULKER_BOX);
			box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.GOLDEN_CARROT, 8))));
			Library.add(Library.unsorted(), paper);
			Library.Ref boxRef = Library.add(Library.unsorted(), box).ref();
			Library.setWords(boxRef, "Startkit");
			return "folder+item=" + Library.find("halloween sword").size() + " id=" + Library.find("minecraft:paper").size() + " lore="
				+ Library.find("vote").size() + " inside=" + Library.find("golden carrot").size() + " keywords=" + Library.find("startkit").size()
				+ " none=" + Library.find("halloween paper").size();
		});
		check("versions", "copies=1 differs=count then 5 torch/16 torch, restored 16 torch old=1", mc -> {
			Library.Folder folder = Library.active();
			Library.Ref ref = new Library.Ref(folder.id, 2);
			List<Library.Ref> same = Library.replace(ref, new ItemStack(Items.TORCH, 5));
			Library.Item item = ref.item();
			String diff = Library.difference(item, item.old.getFirst());
			String then = s(Library.stack(item)) + "/" + s(Library.stack(folder.get(11)));
			Library.replaceAll(same, new ItemStack(Items.TORCH, 5));
			Library.undo();
			Library.restore(ref, 0);
			return "copies=" + same.size() + " differs=" + diff + " then " + then + ", restored " + s(Library.stack(ref.item())) + " old=" + ref.item().old.size();
		});
		check("undo", "delete folder Halloween 4 items, delete Diamond Sword", mc -> {
			Library.Folder folder = Library.active();
			long id = folder.id;
			Library.deleteFolder(folder);
			String label = Library.undo();
			String back = label + " " + Library.byId(id).size() + " items, ";
			Library.delete(new Library.Ref(id, 0));
			return back + Library.undo();
		});
		check("rows", "-,-,- / 1 diamond_sword,-,16 torch / 2 rows", mc -> {
			Library.Folder folder = Library.active();
			Library.shiftRows(folder, 0, 1);
			String a = row(folder, 0) + " / " + row(folder, 1);
			Library.shiftRows(folder, 0, -1);
			return a + " / " + folder.rowCount() + " rows";
		});
		check("share", "Halloween 2 1 diamond_sword,-,16 torch, broken=null", mc -> {
			Library.Folder in = Library.importText(Library.export(Library.active()));
			return in.name + " " + row(in, 0) + ", broken=" + Library.importText("itemstudio-folder:1:AAAA");
		});
	}

	private static String bar(Minecraft mc, int row) {
		var items = mc.getHotbarManager().get(row).load(mc.level.registryAccess());
		return s(items.get(0)) + "," + s(items.get(1)) + "," + s(items.get(2));
	}

	private double[] menuEntry(int i, int line) {
		return context.computeOnClient(mc -> {
			Object panel = PreviewInteractionTest.field(popup(), null, "panel");
			return PreviewInteractionTest.gui(mc, (int) PreviewInteractionTest.field(panel, null, "menuX") + 30,
				(int) PreviewInteractionTest.field(panel, null, "menuY") + 3 + 13 + i * line + line / 2);
		});
	}

	/** + and "New empty folder…": the question takes typed text (the system's text input is on, too). */
	private void nameFolder(String where, java.util.function.Supplier<Object> panel) {
		long before = context.computeOnClient(mc -> Library.active().id);
		Object p = panel.get();
		// too narrow for the column of folders: the question itself
		boolean column = context.computeOnClient(mc -> (int) PreviewInteractionTest.field(p, null, "side") > 0);
		if (column) click(side(p, 0), LEFT);
		else context.runOnClient(mc -> {
			try {
				var ask = p.getClass().getDeclaredMethod("newFolder");
				ask.setAccessible(true);
				ask.invoke(p);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		});
		context.waitTicks(2);
		context.takeScreenshot("library_new_folder_" + where);
		if (column) click(context.computeOnClient(mc -> PreviewInteractionTest.gui(mc, (int) PreviewInteractionTest.field(p, null, "menuX") + 20,
			(int) PreviewInteractionTest.field(p, null, "menuY") + 3 + 6)), LEFT);
		context.waitTicks(3);
		String input = context.computeOnClient(mc -> String.valueOf(PreviewInteractionTest.field(mc.textInputManager(), null, "textInputEnabled")));
		context.getInput().typeChars("Eis");
		context.waitTicks(2);
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(2);
		check("name in " + where, "Eis, text input true", mc -> Library.active().name + ", text input " + input);
		context.runOnClient(mc -> {
			Library.undo();
			Library.activate(before);
		});
		context.waitTicks(2);
		if (!column) return;
		click(side(p, 1), LEFT);
		context.waitTicks(2);
		context.takeScreenshot("library_import_" + where);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(2);
	}

	/** Moves the mouse onto the controls icon of a slot screen. */
	private void moveToHelp() {
		moveTo(context.computeOnClient(mc -> {
			var button = (net.minecraft.client.gui.components.AbstractWidget) PreviewInteractionTest.field(mc.gui.screen(), de.cubenation.itemstudio.ui.SlotScreen.class, "helpButton");
			return PreviewInteractionTest.gui(mc, button.getX() + 9, button.getY() + 9);
		}));
	}

	/** Opens the screen (null: stays), puts the mouse on the first matching widget and takes a picture of its tooltip. */
	private void hoverShot(String name, java.util.function.Supplier<net.minecraft.client.gui.screens.Screen> screen,
		java.util.function.Predicate<net.minecraft.client.gui.components.AbstractWidget> which) {
		if (screen != null) context.runOnClient(mc -> mc.gui.setScreen(screen.get()));
		context.waitTicks(3);
		moveTo(context.computeOnClient(mc -> {
			for (var child : mc.gui.screen().children()) {
				if (child instanceof net.minecraft.client.gui.components.AbstractWidget w && which.test(w)) {
					return PreviewInteractionTest.gui(mc, w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0);
				}
			}
			throw new IllegalStateException("nothing to hover for " + name);
		}));
		context.waitTicks(3);
		context.takeScreenshot(name);
	}

	/** The entries after the folders: 0 new folder, 1 import. */
	private double[] side(Object panel, int entry) {
		return context.computeOnClient(mc -> {
			try {
				var folders = panel.getClass().getDeclaredMethod("visibleFolders");
				folders.setAccessible(true);
				int n = ((List<?>) folders.invoke(panel)).size();
				var top = panel.getClass().getDeclaredMethod("sideTop", int.class, int.class, int.class);
				top.setAccessible(true);
				int from = (int) PreviewInteractionTest.field(panel, null, "sideScroll");
				return PreviewInteractionTest.gui(mc, (int) PreviewInteractionTest.field(panel, null, "x") + 9, (int) top.invoke(panel, n + entry, from, n) + 8);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	private static String look(Library.Folder s) {
		return (s.letters() + " " + PreviewInteractionTest.field(s, null, "color")).trim();
	}

	/** The folder of the vanilla hotbars shows and changes vanilla's own data. */
	/** Items of another server: shown as "?", but kept as they are when they are imported, moved, loaded and exported. */
	private void unknownItems() {
		String text = UNKNOWN;
		check("unknown items", "plain 3, quoted 3, broken 3, stacks -,-,3 apple, loaded 3 apple, moved testmod:ruby, exported testserver:frost true, repaired diamond_sword, 5 redstone", mc -> {
			String out = "";
			Library.Folder last = null;
			for (String t : List.of(text, "Set-Clipboard \"" + text + "\"", "<Steve> " + text.replaceAll("(.{80})", "$1\n"))) {
				last = Library.importAny(t, Library.unsorted()).folder();
				out += (out.isEmpty() ? "plain " : out.contains("quoted") ? ", broken " : ", quoted ") + (last == null ? "failed" : last.size());
			}
			if (last == null) return out;
			out += ", stacks " + row(last, 0) + ", loaded " + s(Library.loaded(last, 0).get(2));
			Library.Folder to = Library.newFolder("Elsewhere", List.of());
			Library.moveTo(new Library.Ref(last.id, 1), to);
			out += ", moved " + Library.itemId(to.get(0));
			Library.Folder again = Library.importText(Library.export(last));
			out += ", exported testserver:frost " + Library.export(again.get(0)).equals(Library.export(last.get(0)));
			var data = Library.data(last.get(0));
			data.getCompoundOrEmpty("components").getCompoundOrEmpty("minecraft:enchantments").remove("testserver:frost");
			boolean error = Library.repair(new Library.Ref(last.id, 0), data).error();
			out += ", repaired " + s(Library.stack(last.get(0))).replace("1 ", error ? "error " : "");
			// an unknown item id can be changed
			var ruby = Library.data(to.get(0));
			ruby.putString("id", "minecraft:redstone");
			Library.repair(new Library.Ref(to.id, 0), ruby);
			out += ", " + s(Library.stack(to.get(0)));
			de.cubenation.itemstudio.ItemStudio.LOGGER.info("Unknown item: {}", Library.error(Library.byId(again.id).get(0)));
			for (int i = 0; i < 8; i++) Library.undo();
			return out;
		});
		check("wrong entries", "[root.id] / [root.components.\"minecraft:enchantments\".\"testserver:frost\"]"
			+ " / [root.components.\"minecraft:enchantments\".\"a:b\", root.components.\"minecraft:enchantments\".\"a:c\", root.components.\"testmod:x\", root.id]"
			+ " / [root.components.\"minecraft:lore\"[1].color] / []", mc -> faults("{id:'testmod:ruby',count:5}")
			+ " / " + faults("{id:'minecraft:diamond_sword',components:{'minecraft:enchantments':{'testserver:frost':3,'minecraft:sharpness':2},'minecraft:damage':3}}")
			+ " / " + faults("{id:'testmod:ruby',components:{'testmod:x':1,'minecraft:enchantments':{'a:b':3,'minecraft:sharpness':2,'a:c':1}}}")
			+ " / " + faults("{id:'minecraft:stick',components:{'minecraft:lore':['a',{color:'nope',text:'b'},'c']}}")
			+ " / " + faults("{id:'minecraft:stick',count:2}"));
		context.runOnClient(mc -> mc.gui.setScreen(repair("{id:'minecraft:diamond_sword',count:1,components:{'minecraft:enchantments':{'testserver:frost':3,'minecraft:sharpness':2}}}")));
		context.waitTicks(3);
		context.takeScreenshot("library_repair");
		context.runOnClient(mc -> mc.gui.setScreen(null));
	}

	private static de.cubenation.itemstudio.ui.NbtStudioScreen repair(String snbt) {
		try {
			var data = net.minecraft.nbt.TagParser.parseCompoundFully(snbt);
			return new de.cubenation.itemstudio.ui.NbtStudioScreen(null, "Item", data, d -> { }).expandAll().markFaults(Library::problem);
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
			throw new AssertionError(e);
		}
	}

	private static String faults(String snbt) {
		var found = repair(snbt).faults();
		found.forEach((path, why) -> de.cubenation.itemstudio.ItemStudio.LOGGER.info("Wrong entry {}: {}", path, why));
		return found.keySet().stream().sorted().toList().toString();
	}

	private void vanillaFolder() {
		check("vanilla folder", "9 rows, 5: 1 diamond_sword,-,16 torch", mc -> Library.vanilla().rowCount() + " rows, 5: " + row(Library.vanilla(), 4));
		check("vanilla edit", "3 apple,1 diamond_sword,- undone 1 diamond_sword,-,16 torch", mc -> {
			Library.Folder bars = Library.vanilla();
			Library.addAt(bars, 37, new ItemStack(Items.APPLE, 3));
			Library.move(new Library.Ref(bars.id, 36), new Library.Ref(bars.id, 37));
			Library.delete(new Library.Ref(bars.id, 38));
			String edited = bar(mc, 4);
			for (int i = 0; i < 3; i++) Library.undo();
			return edited + " undone " + bar(mc, 4);
		});
		check("vanilla swap", "-,-,- / 1 diamond_sword,-,16 torch", mc -> {
			Library.swapRows(Library.vanilla(), 4, 0);
			String out = bar(mc, 4) + " / " + bar(mc, 0);
			Library.undo();
			return out;
		});
		check("vanilla keeps unknown items", "2 egg nope:thing", mc -> {
			var bar = (de.cubenation.itemstudio.mixin.HotbarAccessor) mc.getHotbarManager().get(6);
			var items = new ArrayList<>(bar.itemstudio$items());
			var tag = new net.minecraft.nbt.CompoundTag();
			tag.putString("id", "nope:thing");
			tag.putInt("count", 1);
			items.set(3, new com.mojang.serialization.Dynamic<>(net.minecraft.nbt.NbtOps.INSTANCE, tag));
			bar.itemstudio$setItems(items);
			Library.addAt(Library.vanilla(), 54, new ItemStack(Items.EGG, 2));
			try {
				var file = net.minecraft.nbt.NbtIo.read(FabricLoader.getInstance().getGameDir().resolve("hotbar.nbt"));
				String unknown = file.getListOrEmpty("6").getCompoundOrEmpty(3).getStringOr("id", "lost");
				return s(Library.stack(Library.vanilla().get(54))) + " " + unknown;
			} catch (java.io.IOException e) {
				throw new IllegalStateException(e);
			}
		});
		check("vanilla redo", "1 diamond_sword,1 apple,16 torch / 1 diamond_sword,-,16 torch / 1 diamond_sword,1 apple,16 torch / 1 diamond_sword,-,16 torch", mc -> {
			Library.addAt(Library.vanilla(), 37, new ItemStack(Items.APPLE));
			String out = bar(mc, 4);
			Library.undo();
			out += " / " + bar(mc, 4);
			Library.redo();
			out += " / " + bar(mc, 4);
			Library.undo();
			return out + " / " + bar(mc, 4);
		});
		check("vanilla replaced", "1 apple,-,- old 1 diamond_sword,-,16 torch, again 1 rows, undone 1 diamond_sword,-,16 torch folders=2", mc -> {
			Library.Folder kit = Library.newFolder("Kit", List.of(new ItemStack(Items.APPLE)));
			Library.copyRow(kit, 0, Library.vanilla(), 4);
			Library.Folder old = Library.byId(-2);
			String out = bar(mc, 4) + " old " + row(old, 0);
			// already kept: not a second time
			Library.copyRow(old, 0, Library.vanilla(), 4);
			Library.copyRow(kit, 0, Library.vanilla(), 4);
			out += ", again " + old.rowCount() + " rows";
			for (int i = 0; i < 4; i++) Library.undo();
			return out + ", undone " + bar(mc, 4) + " folders=" + Library.folders().size();
		});
		check("replaced hotbars folder", "Unsorted, Vanilla Hotbars, Replaced hotbars, Mine; renamed no, restored 1 apple,1 stick,- / 1 apple,-,-, emptied 0 rows, undone 1 rows", mc -> {
			long before = Library.active().id;
			Library.Folder mine = Library.newFolder("Mine", List.of(new ItemStack(Items.APPLE)));
			Library.addAt(Library.vanilla(), 45, new ItemStack(Items.APPLE));
			Library.copyRow(mine, 0, Library.vanilla(), 8);
			Library.addAt(Library.vanilla(), 73, new ItemStack(Items.STICK));
			Library.copyRow(mine, 0, Library.vanilla(), 8);
			String out = String.join(", ", Library.folders().stream().filter(f -> Library.fixed(f) || f.name.equals("Mine")).map(f -> f.name).toList());
			Library.rename(Library.byId(-2), "Other");
			out += "; renamed " + (Library.byId(-2).name.equals("Other") ? "yes" : "no");
			// back to where it was, in exchange for the one there now
			Library.deleteFolder(mine);
			int target = Library.replacedFrom(Library.byId(-2), 0);
			Library.restore(0, target);
			out += ", restored " + row(Library.vanilla(), target) + " / " + row(Library.byId(-2), 0);
			Library.emptyReplaced();
			out += ", emptied " + Library.byId(-2).rowCount() + " rows";
			Library.undo();
			out += ", undone " + Library.byId(-2).rowCount() + " rows";
			Library.emptyReplaced();
			Library.clearRow(Library.vanilla(), 8);
			Library.activate(before);
			return out;
		});
		check("old replaced hotbars", "2 rows, 30 and 40 days left, after 29 days 2, after 31 days 1: 1 stick,-,- Hotbar 2", mc -> {
			Library.Folder s = Library.newFolder("Expire", List.of(new ItemStack(Items.APPLE)));
			Library.addAt(s, 9, new ItemStack(Items.STICK));
			Library.nameRow(s, 0, "Hotbar 1");
			Library.nameRow(s, 1, "Hotbar 2");
			long now = s.get(0).at;
			long day = 86_400_000L;
			s.get(9).at = now + 10 * day;
			String out = s.rowCount() + " rows, " + Library.daysLeft(s, 0, now) + " and " + Library.daysLeft(s, 1, now) + " days left, after 29 days ";
			Library.expire(s, now + 29 * day);
			out += s.rowCount() + ", after 31 days ";
			Library.expire(s, now + 31 * day);
			out += s.rowCount() + ": " + row(s, 0) + " " + s.rowName(0);
			Library.deleteFolder(s);
			return out;
		});
		check("vanilla key keeps the old one", "Replaced hotbars 2 egg,-,-", mc -> {
			CreativeModeInventoryScreen.handleHotbarLoadOrSave(mc, 6, false, true);
			Library.Folder old = Library.byId(-2);
			return old.name + " " + row(old, 0);
		});
		check("unsorted", "1 sorted, left -,2 nautilus_shell,-, after move -,-,- / 1 apple,2 nautilus_shell,-", mc -> {
			Library.clearUnsorted();
			Library.Folder a = Library.newFolder("Sorted", List.of(new ItemStack(Items.APPLE)));
			Library.add(Library.unsorted(), new ItemStack(Items.APPLE, 5));
			Library.add(Library.unsorted(), new ItemStack(Items.NAUTILUS_SHELL, 2));
			String out = Library.sortedCount() + " sorted";
			Library.removeSorted();
			out += ", left " + row(Library.unsorted(), 0);
			// an occupied place: the next free one
			Library.moveTo(new Library.Ref(Library.unsorted().id, 1), a, 0);
			return out + ", after move " + row(Library.unsorted(), 0) + " / " + row(a, 0);
		});
		// the default name of a new server, as older and newer versions write it in German
		for (String name : List.of("Minecraft-Server", "Minecraft\u2010Server")) {
			check("origin " + name, "play.example.net", mc -> Library.serverLabel(name, "play.example.net:25565"));
		}
		check("origin", "play.example.net|play.example.net:25570|Build|true", mc -> Library.serverLabel("Minecraft Server", "play.example.net:25565")
			+ "|" + Library.serverLabel(net.minecraft.network.chat.Component.translatable("selectServer.defaultName").getString(), "play.example.net:25570")
			+ "|" + Library.serverLabel("Build", "play.example.net") + "|" + Library.isDefaultName(""));
		check("import", "item 2 apple words 'red', give 3 apple named Bob, lines 2 stick/1 egg + 1 bad, folder Mix 2, nothing null", mc -> {
			Library.Folder a = Library.newFolder("Mix", List.of(new ItemStack(Items.APPLE, 2)));
			Library.setWords(new Library.Ref(a.id, 0), "red");
			String item = Library.export(a.get(0));
			Library.Folder to = Library.newFolder("Target", List.of());
			Library.importAny("  " + item + "\n", to);
			String out = "item " + s(Library.stack(to.get(0))) + " words '" + to.get(0).words + "'";
			Library.importAny("/give @p[distance=..5] minecraft:apple[custom_name='Bob'] 3", to);
			out += ", give " + s(Library.stack(to.get(1))) + " named " + Library.name(to.get(1));
			Library.Imported lines = Library.importAny("minecraft:stick 2\n\negg\nnot an item!", to);
			out += ", lines " + s(Library.stack(to.get(2))) + "/" + s(Library.stack(to.get(3))) + (lines.message().contains("1 could not") ? " + 1 bad" : lines.message());
			out += ", folder " + Library.importAny(Library.export(a), to).folder().name;
			return out + ", nothing " + Library.importAny("hello world", to).folder();
		});
		check("folder look", "Hi red, copy Hi red, shared Hi red, item egg, back Kit Ki", mc -> {
			Library.Folder a = Library.newFolder("Kit", List.of(new ItemStack(Items.APPLE)));
			Library.setLook(a, "red", "Hiya");
			String out = look(a) + ", copy " + look(Library.duplicate(a)) + ", shared " + look(Library.importText(Library.export(a)));
			Library.setIcon(a, new ItemStack(Items.EGG));
			out += ", item " + BuiltInRegistries.ITEM.getKey(Library.icon(a).getItem()).getPath();
			Library.setLook(a, "", "");
			return out + ", back " + (Library.icon(a).isEmpty() ? a.name + " " + look(a) : "item");
		});
		check("move row", "0 rows, 2 rows 1 apple,-,-", mc -> {
			Library.Folder a = Library.newFolder("A", List.of(new ItemStack(Items.APPLE)));
			Library.Folder b = Library.newFolder("B", List.of(new ItemStack(Items.EGG)));
			Library.moveRow(a, 0, b);
			return a.rowCount() + " rows, " + b.rowCount() + " rows " + row(b, 1);
		});
	}

	/** Without a file there is a folder that explains itself; deleted, it stays away. */
	private void start() {
		check("start folder", "Start here 13 items 0 broken, then 2 folders", mc -> {
			try {
				Files.deleteIfExists(FabricLoader.getInstance().getConfigDir().resolve("itemstudio-library.json"));
			} catch (java.io.IOException e) {
				throw new IllegalStateException(e);
			}
			Library.load();
			Library.Folder start = Library.active();
			int broken = 0;
			for (int i = 0; i < 18; i++) if (start.get(i) != null && Library.stack(start.get(i)).isEmpty()) broken++;
			mc.gui.setScreen(null);
			LibraryScreen.open(null);
			return start.name + " " + start.size() + " items " + broken + " broken, then " + startDeleted();
		});
		context.waitTicks(3);
		context.runOnClient(mc -> Library.undo());
		context.runOnClient(mc -> Library.activate(Library.folders().getLast().id));
		moveTo(context.computeOnClient(mc -> {
			Object panel = screenPanel(mc);
			return PreviewInteractionTest.gui(mc, (int) PreviewInteractionTest.field(panel, null, "gx") + 13 + 3 * 18 + 9,
				(int) PreviewInteractionTest.field(panel, null, "gridY") + 9);
		}));
		context.takeScreenshot("library_start");
		context.runOnClient(mc -> mc.gui.setScreen(null));
	}

	private static String startDeleted() {
		Library.deleteFolder(Library.active());
		Library.load();
		return Library.folders().size() + " folders";
	}

	private static Object screenPanel(Minecraft mc) {
		try {
			var method = mc.gui.screen().getClass().getSuperclass().getDeclaredMethod("libraryPanel");
			method.setAccessible(true);
			return method.invoke(mc.gui.screen());
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** The first library's file: tagged entries, hotbars as rows of entry ids. */
	private void earlierFormat() {
		check("earlier format", "1 diamond=\"event deko\", Hotbars Hotbar 3 -,1 diamond,-", mc -> {
			Path file = FabricLoader.getInstance().getConfigDir().resolve("itemstudio-library.json");
			try {
				Files.writeString(file, "{\"version\":1,\"entries\":[{\"id\":7,\"item\":\"{count:1,id:\\\"minecraft:diamond\\\"}\",\"tags\":[\"event\",\"deko\"],"
					+ "\"favorite\":false,\"note\":\"\",\"added\":1,\"used\":1}],\"hotbars\":[[0,0],[0,0],[0,7,0,0,0,0,0,0,0]]}");
			} catch (java.io.IOException e) {
				throw new IllegalStateException(e);
			}
			Library.load();
			Library.Item item = Library.unsorted().get(0);
			Library.Folder bars = Library.folders().getLast();
			return s(Library.stack(item)) + "=\"" + item.words + "\", " + bars.name + " " + bars.rowName(0) + " " + row(bars, 0);
		});
		// folders were called shelves, and there was a pinned row
		check("pinned row", "Unsorted 1 diamond,1 apple,- / Kit 1 paper,-,- / 2 folders", mc -> {
			Path file = FabricLoader.getInstance().getConfigDir().resolve("itemstudio-library.json");
			String cell = "\"cells\":{\"0\":{\"item\":\"{count:1,id:\\\"minecraft:%s\\\"}\"}}";
			try {
				Files.writeString(file, "{\"version\":2,\"nextId\":4,\"active\":3,\"shelves\":[{\"id\":1,\"name\":\"Inbox\"," + cell.formatted("diamond")
					+ "},{\"id\":3,\"name\":\"Kit\"," + cell.formatted("paper") + "},{\"id\":2,\"name\":\"Pinned row\"," + cell.formatted("apple") + "}]}");
			} catch (java.io.IOException e) {
				throw new IllegalStateException(e);
			}
			Library.load();
			return Library.unsorted().name + " " + row(Library.unsorted(), 0) + " / " + Library.active().name + " " + row(Library.active(), 0) + " / "
				+ (Library.folders().size() - 1) + " folders";
		});
	}

	// ---------------------------------------------------------------- popup

	private static void setOpen(boolean open) {
		try {
			var m = popup().getClass().getDeclaredMethod("setOpen", boolean.class);
			m.setAccessible(true);
			m.invoke(popup(), open);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static Object popup() {
		return PreviewInteractionTest.field(null, ContainerTools.class, "popup");
	}

	private boolean isOpen() {
		return context.computeOnClient(mc -> (boolean) PreviewInteractionTest.field(popup(), null, "open"));
	}

	private void moveTo(double[] at) {
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(3);
	}

	private void click(double[] at, int button) {
		moveTo(at);
		context.getInput().pressMouse(button);
		context.waitTicks(3);
	}

	private double[] bookshelf() {
		return context.computeOnClient(mc -> PreviewInteractionTest.gui(mc, PreviewInteractionTest.call(popup(), "buttonX") + 9,
			PreviewInteractionTest.call(popup(), "buttonY") + 9));
	}

	private void openPopup() {
		if (!isOpen()) click(bookshelf(), LEFT);
	}

	/** Center of a cell of the open folder, column 9 the row's button, 10 its number. */
	/** The Restore button of the first replaced hotbar, or the one that deletes it. */
	private double[] caption(boolean restore) {
		return context.computeOnClient(mc -> {
			Object panel = PreviewInteractionTest.field(popup(), null, "panel");
			return PreviewInteractionTest.gui(mc, PreviewInteractionTest.call(panel, restore ? "restoreX" : "captionRight") + (restore ? 6 : -6),
				(int) PreviewInteractionTest.field(panel, null, "gridY") + 7);
		});
	}

	private double[] cell(int row, int col) {
		return context.computeOnClient(mc -> {
			Object panel = PreviewInteractionTest.field(popup(), null, "panel");
			int gx = (int) PreviewInteractionTest.field(panel, null, "gx");
			int gridY = (int) PreviewInteractionTest.field(panel, null, "gridY");
			return PreviewInteractionTest.gui(mc, gx + (col == 10 ? 6 : 13 + col * 18 + (col == 9 ? 6 : 9)), gridY + row * 18 + 9);
		});
	}

	private double[] searchBox() {
		return context.computeOnClient(mc -> {
			EditBox box = (EditBox) PreviewInteractionTest.field(PreviewInteractionTest.field(popup(), null, "panel"), null, "search");
			return PreviewInteractionTest.gui(mc, box.getX() + 8, box.getY() + 7);
		});
	}

	private static ItemStack carried(Minecraft mc) {
		return ((AbstractContainerScreen<?>) mc.gui.screen()).getMenu().getCarried();
	}

	private void creativePopup() {
		command("clear @a");
		context.runOnClient(mc -> {
			Library.clear();
			Library.newFolder("Boss", List.of(new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.TORCH, 16), new ItemStack(Items.APPLE, 3)));
		});
		check("vanilla tab", "CreativeModeInventoryScreen", mc -> {
			var creative = new CreativeModeInventoryScreen(mc.player, mc.player.connection.enabledFeatures(), false);
			mc.gui.setScreen(creative);
			CreativeModeTab hotbars = BuiltInRegistries.CREATIVE_MODE_TAB.stream()
				.filter(t -> t.getType() == CreativeModeTab.Type.HOTBAR).findFirst().orElseThrow();
			try {
				var select = CreativeModeInventoryScreen.class.getDeclaredMethod("selectTab", CreativeModeTab.class);
				select.setAccessible(true);
				select.invoke(creative, hotbars);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			return mc.gui.screen().getClass().getSimpleName();
		});
		context.waitTicks(5);
		openPopup();
		command("effect give @p minecraft:absorption 60", "effect give @p minecraft:night_vision 60", "effect give @p minecraft:jump_boost 60");
		context.takeScreenshot("library_popup_open");
		command("effect clear @p");
		click(cell(0, 1), LEFT);
		check("take", "16 torch", mc -> s(carried(mc)));
		// back onto its ghost, then moved within the folder
		moveTo(cell(1, 4));
		context.takeScreenshot("library_ghost");
		click(cell(0, 1), LEFT);
		check("ghost", "1 diamond_sword,16 torch,3 apple cursor=-", mc -> row(Library.active(), 0) + " cursor=" + s(carried(mc)));
		click(cell(0, 1), LEFT);
		click(cell(1, 1), LEFT);
		check("click moves", "1 diamond_sword,-,3 apple / -,16 torch,- cursor=-", mc -> row(Library.active(), 0) + " / " + row(Library.active(), 1) + " cursor=" + s(carried(mc)));
		context.runOnClient(mc -> Library.undo());
		// deleted with the key: a bar at the bottom offers to undo it, by clicking it too
		moveTo(cell(0, 1));
		context.getInput().pressKey(InputConstants.KEY_DELETE);
		context.waitTicks(2);
		moveTo(cell(1, 6));
		context.takeScreenshot("library_undo_bar");
		String deleted = context.computeOnClient(mc -> row(Library.active(), 0));
		click(context.computeOnClient(mc -> {
			Object panel = PreviewInteractionTest.field(popup(), null, "panel");
			int bottom = (int) PreviewInteractionTest.field(panel, null, "y") + (int) PreviewInteractionTest.field(panel, null, "h")
				- (int) PreviewInteractionTest.field(panel, null, "foot");
			return PreviewInteractionTest.gui(mc, (int) PreviewInteractionTest.field(panel, null, "gx") + 40, bottom - 9);
		}), LEFT);
		check("undo bar", "1 diamond_sword,-,3 apple then 1 diamond_sword,16 torch,3 apple", mc -> deleted + " then " + row(Library.active(), 0));
		// two full hotbars swapped with the creative screen open: at once, and it can be undone
		check("swap hotbars", "CreativeModeInventoryScreen 64 cobblestone / 64 stone, undone 64 stone, fast", mc -> {
			List<Integer> rows = List.of(7, 8);
			var items = List.of(Items.STONE, Items.COBBLESTONE);
			for (int r = 0; r < 2; r++) for (int i = 0; i < 9; i++) Library.addAt(Library.vanilla(), rows.get(r) * 9 + i, new ItemStack(items.get(r), 64));
			long worst = 0;
			String out = "";
			for (int n = 0; n < 5; n++) {
				long from = System.nanoTime();
				Library.swapRows(Library.vanilla(), 7, 8);
				worst = Math.max(worst, System.nanoTime() - from);
				if (n == 0) out = s(Library.stack(Library.vanilla().get(63))) + " / " + s(Library.stack(Library.vanilla().get(72)));
			}
			Library.undo();
			Library.undo();
			Library.undo();
			Library.undo();
			Library.undo();
			String undone = s(Library.stack(Library.vanilla().get(63)));
			long ms = worst / 1_000_000;
			de.cubenation.itemstudio.ItemStudio.LOGGER.info("Swapping hotbars took at most {} ms", ms);
			for (int r : rows) Library.clearRow(Library.vanilla(), r);
			return mc.gui.screen().getClass().getSimpleName() + " " + out + ", undone " + undone + (ms < 100 ? ", fast" : ", " + ms + " ms");
		});
		// archived folders are behind an entry below Import that is only there if there are any
		long shown = context.computeOnClient(mc -> Library.active().id);
		long kept = context.computeOnClient(mc -> {
			Library.Folder old = Library.newFolder("Old", List.of(new ItemStack(Items.APPLE)));
			Library.setArchived(old, true);
			Library.activate(shown);
			return old.id;
		});
		context.waitTicks(3);
		double[] archive = context.computeOnClient(mc -> {
			Object panel = PreviewInteractionTest.field(popup(), null, "panel");
			int last = (int) Library.folders().stream().filter(f -> !f.archived).count() + 2;
			// 19 px each, the line below the two fixed folders takes 5
			return PreviewInteractionTest.gui(mc, (int) PreviewInteractionTest.field(panel, null, "x") + 9,
				(int) PreviewInteractionTest.field(panel, null, "y") + last * 19 + 5 + 9);
		});
		moveTo(archive);
		context.waitTicks(3);
		context.takeScreenshot("library_archive");
		click(archive, LEFT);
		context.takeScreenshot("library_archive_menu");
		click(context.computeOnClient(mc -> {
			Object panel = PreviewInteractionTest.field(popup(), null, "panel");
			return PreviewInteractionTest.gui(mc, (int) PreviewInteractionTest.field(panel, null, "menuX") + 12,
				(int) PreviewInteractionTest.field(panel, null, "menuY") + 13 + 3 + 6);
		}), LEFT);
		check("archive entry", "opens Old", mc -> Library.active().id == kept ? "opens Old" : "still " + Library.active().name);
		context.runOnClient(mc -> {
			Library.deleteFolder(Library.byId(kept));
			Library.activate(shown);
		});
		context.waitTicks(2);
		moveTo(cell(0, 2));
		context.getInput().holdMouse(LEFT);
		context.waitTicks(2);
		moveTo(cell(1, 0));
		context.takeScreenshot("library_popup_drag");
		context.getInput().releaseMouse(LEFT);
		context.waitTicks(3);
		check("drag moves", "1 diamond_sword,16 torch,- / 3 apple,-,- cursor=-", mc -> row(Library.active(), 0) + " / " + row(Library.active(), 1) + " cursor=" + s(carried(mc)));
		// clicked in Unsorted and dropped in a folder: moved, not copied
		long boss = context.computeOnClient(mc -> {
			long id = Library.active().id;
			Library.clearUnsorted();
			Library.add(Library.unsorted(), new ItemStack(Items.EGG));
			Library.activate(Library.unsorted().id);
			return id;
		});
		context.waitTicks(2);
		click(cell(0, 0), LEFT);
		context.runOnClient(mc -> Library.activate(boss));
		context.waitTicks(2);
		click(cell(1, 4), LEFT);
		check("sort by click", "0 unsorted, egg, cursor=-", mc -> Library.unsorted().size() + " unsorted, "
			+ BuiltInRegistries.ITEM.getKey(Library.stack(Library.active().get(13)).getItem()).getPath() + ", cursor=" + s(carried(mc)));
		context.runOnClient(mc -> Library.delete(new Library.Ref(boss, 13)));
		// the search takes the keys, also E (which closes the inventory)
		click(searchBox(), LEFT);
		context.getInput().typeChars("apple");
		context.waitTicks(3);
		context.getInput().pressKey(InputConstants.KEY_E);
		context.waitTicks(3);
		check("search box", "CreativeModeInventoryScreen apple", mc -> mc.gui.screen().getClass().getSimpleName() + " "
			+ ((EditBox) PreviewInteractionTest.field(PreviewInteractionTest.field(popup(), null, "panel"), null, "search")).getValue());
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(3);
		check("enter takes", "3 apple", mc -> s(carried(mc)));
		context.runOnClient(mc -> {
			((AbstractContainerScreen<?>) mc.gui.screen()).getMenu().setCarried(ItemStack.EMPTY);
			PreviewInteractionTest.setStatic(de.cubenation.itemstudio.library.LibraryPanel.class.getClassLoader(),
				"de.cubenation.itemstudio.library.LibraryPanel", "query", "");
			mc.gui.setScreen(null);
			// like the inventory key: it replaces itself with the creative inventory
			mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
		});
		context.waitTicks(5);
		openPopup();
		command("item replace entity @p hotbar.0 with minecraft:stone 5", "item replace entity @p hotbar.4 with minecraft:dirt 5");
		moveTo(cell(0, 9));
		context.takeScreenshot("library_load_preview");
		moveTo(cell(0, 0));
		context.waitTicks(3);
		context.takeScreenshot("library_item_tooltip");
		moveTo(cell(0, 9));
		check("preview changes nothing", "5 stone,-,-", mc -> inv(mc, 0));
		command("clear @p");
		click(cell(0, 9), LEFT);
		context.waitTicks(10);
		check("load button", "1 diamond_sword,16 torch,-", mc -> inv(mc, 0));
		click(cell(0, 0), RIGHT);
		context.waitTicks(3);
		context.takeScreenshot("library_popup_menu");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		// the + of the first unused row saves the hotbar there
		moveTo(cell(2, 9));
		context.takeScreenshot("library_save_preview");
		click(cell(2, 9), LEFT);
		check("save button", "1 diamond_sword,16 torch,-", mc -> row(Library.active(), 2));
		// a row number dragged onto another row swaps them, a click opens its menu
		moveTo(cell(1, 10));
		context.getInput().holdMouse(LEFT);
		context.waitTicks(2);
		moveTo(cell(0, 3));
		context.takeScreenshot("library_row_drag");
		context.getInput().releaseMouse(LEFT);
		context.waitTicks(3);
		check("drag row", "3 apple,-,- / 1 diamond_sword,16 torch,-", mc -> row(Library.active(), 0) + " / " + row(Library.active(), 1));
		click(cell(1, 10), LEFT);
		context.takeScreenshot("library_row_menu");
		// the first entries: load, replace
		moveTo(context.computeOnClient(mc -> {
			Object panel = PreviewInteractionTest.field(popup(), null, "panel");
			return PreviewInteractionTest.gui(mc, (int) PreviewInteractionTest.field(panel, null, "menuX") + 20,
				(int) PreviewInteractionTest.field(panel, null, "menuY") + 3 + 13 + 13 + 6);
		}));
		context.takeScreenshot("library_replace_preview");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(2);
		click(cell(1, 9), RIGHT);
		context.takeScreenshot("library_arrow_menu");
		check("row menu", "open", mc -> PreviewInteractionTest.field(PreviewInteractionTest.field(popup(), null, "panel"), null, "menu") == null ? "closed" : "open");
		// third entry: the nine vanilla hotbars with their items
		moveTo(menuEntry(2, 13));
		context.getInput().pressMouse(LEFT);
		context.waitTicks(3);
		moveTo(menuEntry(6, 18));
		context.takeScreenshot("library_hotbar_choice");
		context.getInput().pressMouse(LEFT);
		context.waitTicks(3);
		check("copy to hotbar 7", "1 diamond_sword,16 torch,-", mc -> row(Library.vanilla(), 6));
		context.runOnClient(mc -> Library.undo());
		context.waitTicks(3);
		nameFolder("popup", () -> context.computeOnClient(mc -> PreviewInteractionTest.field(popup(), null, "panel")));
		context.runOnClient(mc -> {
			Library.copyRow(Library.active(), 1, Library.vanilla(), 3);
			Library.activate(Library.vanilla().id);
		});
		moveTo(cell(3, 10));
		context.takeScreenshot("library_vanilla");
		// Ctrl + wheel over an item: one change, also with a pause in between
		context.runOnClient(mc -> Library.addAt(Library.vanilla(), 45, new ItemStack(Items.STICK, 5)));
		moveTo(cell(5, 0));
		List<Integer> counts = new ArrayList<>();
		for (int turn = 0; turn < 2; turn++) {
			context.getInput().holdControl();
			context.waitTick();
			for (int n = 0; n < 3; n++) {
				context.getInput().scroll(1);
				context.waitTick();
			}
			context.getInput().releaseControl();
			context.waitTicks(15);
			counts.add(context.computeOnClient(mc -> Library.stack(Library.vanilla().get(45)).getCount()));
		}
		check("count wheel", "more true, undone 5 stick, empty true", mc -> {
			boolean more = counts.get(0) > 6 && counts.get(1) > counts.get(0);
			Library.undo();
			String undone = s(Library.stack(Library.vanilla().get(45)));
			Library.undo();
			return "more " + more + ", undone " + undone + ", empty " + (Library.vanilla().get(45) == null);
		});
		// another screen opened from here and closed again: the popup is open as before, a closed one stays closed
		check("popup after another screen", "true true, closed false", mc -> {
			var inventory = mc.gui.screen();
			boolean before = (boolean) PreviewInteractionTest.field(popup(), null, "open");
			// as if it covered the window: then a new inventory opens without it
			PreviewInteractionTest.setStatic(popup().getClass().getClassLoader(), popup().getClass().getName(), "stayOpen", false);
			mc.gui.setScreen(new de.cubenation.itemstudio.ui.NbtStudioScreen(inventory, "Item", null, d -> { }));
			mc.gui.screen().onClose();
			String out = before + " " + PreviewInteractionTest.field(popup(), null, "open");
			setOpen(false);
			mc.gui.setScreen(new de.cubenation.itemstudio.ui.NbtStudioScreen(inventory, "Item", null, d -> { }));
			mc.gui.screen().onClose();
			out += ", closed " + PreviewInteractionTest.field(popup(), null, "open");
			setOpen(true);
			return out;
		});
		// an item this server doesn't know, picked up and put down with clicks, then dropped on its own place
		context.runOnClient(mc -> Library.importText(UNKNOWN));
		context.waitTicks(3);
		click(cell(0, 1), LEFT);
		click(cell(1, 4), LEFT);
		check("move unknown item", "testmod:ruby, old place empty true, nothing on the cursor -", mc -> Library.itemId(Library.active().get(13))
			+ ", old place empty " + (Library.active().get(1) == null) + ", nothing on the cursor " + s(carried(mc)));
		click(cell(1, 4), LEFT);
		click(cell(1, 4), LEFT);
		click(cell(1, 5), LEFT);
		check("put unknown item back", "testmod:ruby", mc -> Library.itemId(Library.active().get(13)));
		context.runOnClient(mc -> {
			Library.undo();
			Library.undo();
			Library.activate(Library.vanilla().id);
		});
		// the replaced hotbars with their own buttons
		String was = context.computeOnClient(mc -> {
			Library.Folder kits = Library.folders().getLast();
			Library.copyRow(kits, 0, Library.vanilla(), 3);
			for (int n = 63; n <= 64; n++) {
				Library.addAt(Library.vanilla(), 30, new ItemStack(Items.STICK, n));
				Library.copyRow(kits, 0, Library.vanilla(), 3);
			}
			Library.activate(-2);
			return row(Library.byId(-2), 0);
		});
		context.waitTicks(3);
		int rows = context.computeOnClient(mc -> Library.byId(-2).rowCount());
		moveTo(caption(true));
		context.takeScreenshot("library_replaced");
		click(caption(true), LEFT);
		check("restore button", was + " " + (rows - 1), mc -> row(Library.vanilla(), 3) + " " + Library.byId(-2).rowCount());
		click(caption(false), LEFT);
		check("delete button", "" + (rows - 2), mc -> "" + Library.byId(-2).rowCount());
		context.runOnClient(mc -> Library.emptyReplaced());
		context.runOnClient(mc -> Library.activate(Library.folders().getLast().id));
		click(context.computeOnClient(mc -> {
			Object panel = PreviewInteractionTest.field(popup(), null, "panel");
			return PreviewInteractionTest.gui(mc, PreviewInteractionTest.call(panel, "menuButtonX") + 7, (int) PreviewInteractionTest.field(panel, null, "y") + 7);
		}), LEFT);
		context.takeScreenshot("library_folder_menu");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		click(cell(0, 0), RIGHT);
		check("item menu", "open", mc -> PreviewInteractionTest.field(PreviewInteractionTest.field(popup(), null, "panel"), null, "menu") == null ? "closed" : "open");
		context.runOnClient(mc -> mc.gui.setScreen(null));
	}

	/** "Save to Library" in the inspector: a click on a folder, or a new one. */
	private void savePopup() {
		ItemStack stack = new ItemStack(Items.GOLDEN_APPLE, 3);
		String[] said = new String[1];
		context.runOnClient(mc -> {
			Library.newFolder("Save here", List.of());
			mc.gui.setScreen(new de.cubenation.itemstudio.ui.SaveToLibraryScreen(null, stack, saved -> said[0] = saved.message()));
		});
		context.waitTicks(3);
		double[] row = context.computeOnClient(mc -> {
			Object screen = mc.gui.screen();
			var list = (de.cubenation.itemstudio.ui.RowList) PreviewInteractionTest.field(screen, null, "list");
			int index = ((List<?>) PreviewInteractionTest.field(screen, null, "folders")).size() - 1;
			return PreviewInteractionTest.gui(mc, list.x() + 40, list.y() + 1 + index * 18 + 9);
		});
		moveTo(row);
		context.takeScreenshot("library_save");
		click(row, LEFT);
		check("save popup", "closed true, 3 golden_apple", mc -> "closed " + (mc.gui.screen() == null) + ", " + s(Library.stack(Library.folders().getLast().get(0))));
		context.runOnClient(mc -> mc.gui.setScreen(new de.cubenation.itemstudio.ui.SaveToLibraryScreen(null, stack, saved -> said[0] = saved.message())));
		context.waitTicks(3);
		click(context.computeOnClient(mc -> {
			EditBox box = (EditBox) PreviewInteractionTest.field(mc.gui.screen(), null, "box");
			return PreviewInteractionTest.gui(mc, box.getX() + 10, box.getY() + 8);
		}), LEFT);
		context.getInput().typeChars("Fresh");
		context.waitTicks(2);
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(3);
		check("save into new folder", "Fresh 3 golden_apple, Saved in the new folder Fresh, undone Save here", mc -> {
			Library.Folder last = Library.folders().getLast();
			String out = last.name + " " + s(Library.stack(last.get(0))) + ", " + said[0];
			Library.undo();
			return out + ", undone " + Library.folders().getLast().name;
		});
	}

	private void chestPopup() {
		command("clear @a", "execute at @p run setblock ~2 ~ ~ minecraft:chest", "execute at @p run item replace block ~2 ~ ~ container.4 with minecraft:emerald 7");
		context.runOnClient(mc -> {
			net.minecraft.core.BlockPos pos = mc.player.blockPosition().east(2);
			mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(
				net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false));
		});
		context.waitTicks(10);
		openPopup();
		context.waitTicks(3);
		context.takeScreenshot("library_popup_chest");
		// the cursor of a chest lives on the server: the copy is held by the mod and put into a slot of yours
		click(cell(0, 0), LEFT);
		// the popup lies over the slots: it makes way once the mouse leaves it
		moveTo(new double[]{2, 2});
		PreviewInteractionTest.hoverInv(context, 9);
		context.getInput().pressMouse(LEFT);
		context.waitTicks(10);
		check("chest: take", "3 apple,-,-", mc -> inv(mc, 9));
		// the save key takes the hovered chest item into the unsorted ones (popup closed)
		context.runOnClient(mc -> PreviewInteractionTest.invoke(popup(), "setOpen", false));
		PreviewInteractionTest.hoverMenuSlot(context, 4);
		context.getInput().pressKey(InputConstants.KEY_L);
		context.waitTicks(3);
		check("chest: save key", "7 emerald", mc -> s(Library.stack(Library.unsorted().get(0))));
		check("chest: kit", "27 slots, 7 emerald", mc -> {
			List<ItemStack> stacks = ((de.cubenation.itemstudio.library.LibraryPanel.Host) popup()).container();
			Library.Folder kit = Library.newFolder("Kit", stacks);
			return stacks.size() + " slots, " + s(Library.stack(kit.get(4)));
		});
		context.runOnClient(mc -> mc.gui.setScreen(null));
		command("execute at @p run setblock ~2 ~ ~ minecraft:air");
	}

	private void screen() {
		// a long widget tooltip (the slot help) is wrapped wider so it fits the screen height
		check("help fits", "true", mc -> net.minecraft.client.gui.components.Tooltip.splitTooltip(mc, Component.literal(SlotBoard.controls())).size() * 10 + 16
			<= mc.getWindow().getGuiScaledHeight());
		context.runOnClient(mc -> {
			// a long folder, for the scrollbar
			Library.addAt(Library.active(), 9 * 15, new ItemStack(Items.APPLE));
			LibraryScreen.open(null);
		});
		context.waitTicks(5);
		context.takeScreenshot("library_long_folder");
		context.runOnClient(mc -> {
			var type = de.cubenation.itemstudio.library.LibraryPanel.class;
			Library.setLook(Library.active(), "purple", "K1");
			try {
				Object panel = screenPanel(mc);
				var made = Class.forName("de.cubenation.itemstudio.library.FolderLook").getDeclaredConstructors()[0];
				made.setAccessible(true);
				var look = type.getDeclaredField("look");
				look.setAccessible(true);
				look.set(panel, made.newInstance(Library.active(), mc.gui.screen(), mc.font, 60.0, 60.0));
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		});
		context.waitTicks(3);
		context.takeScreenshot("library_folder_look");
		// a click on a color, then Escape closes only the window (naming a folder comes after it)
		click(context.computeOnClient(mc -> PreviewInteractionTest.gui(mc, 60 + 8 + 6, 60 + 38 + 6)), LEFT);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		check("look window", "LibraryScreen K1", mc -> mc.gui.screen().getClass().getSimpleName() + " " + look(Library.active()));
		nameFolder("screen", () -> context.computeOnClient(LibraryTest::screenPanel));
		// Ctrl + Z as a German keyboard sends it (Z is where a US one has the Y), with the mouse beside the library
		context.getInput().setCursorPos(1, 1);
		context.waitTicks(2);
		check("ctrl z", "gone true back true, ctrl y gone true, new change: nothing to redo", mc -> {
			Library.Folder made = Library.newFolder("Undo me", List.of(new ItemStack(Items.APPLE)));
			Library.deleteFolder(made);
			boolean gone = Library.byId(made.id) == null;
			mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(InputConstants.KEY_Y, 'z', InputConstants.MOD_CONTROL));
			boolean back = Library.byId(made.id) != null;
			mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(InputConstants.KEY_Z, 'y', InputConstants.MOD_CONTROL));
			boolean again = Library.byId(made.id) == null;
			Library.undo();
			Library.deleteFolder(Library.byId(made.id));
			return "gone " + gone + " back " + back + ", ctrl y gone " + again + ", new change: " + (Library.redo() == null ? "nothing to redo" : "redone");
		});
		context.runOnClient(mc -> Library.activate(Library.vanilla().id));
		context.waitTicks(3);
		context.takeScreenshot("library_vanilla_full");
		moveToHelp();
		context.waitTicks(30);
		context.takeScreenshot("library_help_tooltip");
		context.runOnClient(mc -> mc.gui.setScreen(new de.cubenation.itemstudio.ui.ItemSlotScreen(null, "Remainder item",
			"", new ItemStack(Items.BUCKET), 99, false, null, st -> { })));
		context.waitTicks(3);
		moveToHelp();
		context.waitTicks(3);
		context.takeScreenshot("slots_help_tooltip");
		hoverShot("tab_help_tooltip", null, w -> w.getMessage().getString().startsWith("Lib"));
		hoverShot("inspector_count_tooltip", () -> new de.cubenation.itemstudio.ui.ItemComponentInspectorScreen(null, new ItemStack(Items.TORCH, 3),
			de.cubenation.itemstudio.SyncHandler.SlotTarget.forMainhand(net.minecraft.client.Minecraft.getInstance().player)),
			w -> w instanceof net.minecraft.client.gui.components.EditBox box && box.getValue().equals("3"));
		hoverShot("chat_tooltip", () -> new net.minecraft.client.gui.screens.ChatScreen("", false),
			w -> w.getClass().getSimpleName().equals("ChatStudioButton"));
		// a button of another mod in the same corner (like No Chat Reports): ours moves beside it
		context.runOnClient(mc -> net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(mc.gui.screen()).add(
			net.minecraft.client.gui.components.Button.builder(net.minecraft.network.chat.Component.literal("N"), b -> { })
				.bounds(mc.gui.screen().width - 23, mc.gui.screen().height - 37, 20, 20).build()));
		context.waitTicks(3);
		context.takeScreenshot("chat_other_button");
		int gap = context.computeOnClient(mc -> {
			for (var w : net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(mc.gui.screen())) {
				if (w.getClass().getSimpleName().equals("ChatStudioButton")) return mc.gui.screen().width - 23 - w.getX() - w.getWidth();
			}
			return -1;
		});
		if (gap != 2) throw new AssertionError("Chat button next to another mod's button: gap " + gap);
		// SNBT errors: words, place, mark in the text and the pop-out
		String problems = context.computeOnClient(mc -> {
			StringBuilder out = new StringBuilder();
			for (String t : new String[]{"{k}", "{a:1,\n b:}", "{a:1", "", "{a:1}"})
				out.append(de.cubenation.itemstudio.editor.SnbtProblem.of(t, "Does not fit").summary()).append(" | ");
			return out.toString();
		});
		System.out.println("SNBT problems: " + problems);
		if (!problems.startsWith("Expected ':' (column 3) | ") || !problems.contains("(line 2, column 4) | Closing bracket missing (column 5) | Nothing entered | Does not fit"))
			throw new AssertionError("SNBT problems: " + problems);
		context.runOnClient(mc -> {
			var screen = new de.cubenation.itemstudio.ui.ItemComponentInspectorScreen(null, new ItemStack(Items.TORCH, 3),
				de.cubenation.itemstudio.SyncHandler.SlotTarget.forMainhand(mc.player));
			try {
				for (Object[] set : new Object[][]{{"selectedType", net.minecraft.core.component.DataComponents.LORE}, {"forceSnbtMode", true}}) {
					var field = screen.getClass().getDeclaredField((String) set[0]);
					field.setAccessible(true);
					field.set(screen, set[1]);
				}
			} catch (ReflectiveOperationException e) {
				throw new RuntimeException(e);
			}
			mc.gui.setScreen(screen);
		});
		context.waitTicks(3);
		for (String text : new String[]{"[\n  {text: \"Hello\"},\n  {k}\n]", "{lines: 5, some_very_long_key_name: \"value\"}"}) {
			moveTo(context.computeOnClient(mc -> {
				for (var child : mc.gui.screen().children()) {
					if (child instanceof de.cubenation.itemstudio.editor.FastMultiLineEditBox box) {
						box.setValue(text);
						return PreviewInteractionTest.gui(mc, box.getX() + 80, box.getY() + box.getHeight() + 9);
					}
				}
				throw new IllegalStateException("no SNBT box");
			}));
			context.waitTicks(3);
			context.takeScreenshot(text.startsWith("[") ? "snbt_syntax" : "snbt_codec");
		}
		context.runOnClient(mc -> mc.gui.setScreen(new de.cubenation.itemstudio.ui.MapMarkerStudioScreen(null, mc.level.registryAccess(),
			new ItemStack(Items.FILLED_MAP), ScreenshotTest.sampleMarkers(), d -> { })));
		context.waitTicks(3);
		moveTo(context.computeOnClient(mc -> PreviewInteractionTest.gui(mc, (int) PreviewInteractionTest.field(mc.gui.screen(), null, "paletteX") + 8,
			(int) PreviewInteractionTest.field(mc.gui.screen(), null, "paletteY") + 8)));
		context.waitTicks(3);
		context.takeScreenshot("marker_palette_tooltip");
		context.runOnClient(mc -> mc.gui.setScreen(null));
	}
}
