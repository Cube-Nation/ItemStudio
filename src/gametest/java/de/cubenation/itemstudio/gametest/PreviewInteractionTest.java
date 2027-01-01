package de.cubenation.itemstudio.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import de.cubenation.itemstudio.ui.EntityDataStudioScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityTypes;

import java.lang.reflect.Field;

/**
 * Checks the entity preview in a real client: dragging over it turns the model, and a mannequin with a player
 * profile gets that player's skin. Results go to the log ("[preview-test]"); a failure fails the test run.
 */
public class PreviewInteractionTest implements FabricClientGameTest {
	// 26.3 numbers mouse buttons like SDL: left 1, middle 2, right 3 (InputConstants.MOUSE_BUTTON_*)
	private static final int LEFT = 1;
	private static final int RIGHT = 3;
	@Override
	public void runTest(ClientGameTestContext context) {
		boolean preview = ScreenshotTest.wantedCheck("preview");
		boolean pose = ScreenshotTest.wantedCheck("pose");
		boolean color = ScreenshotTest.wantedCheck("color_picker");
		boolean slots = ScreenshotTest.wantedCheck("slots");
		boolean search = ScreenshotTest.wantedCheck("search");
		boolean library = ScreenshotTest.wantedCheck("library");
		boolean refused = ScreenshotTest.wantedCheck("refused");
		boolean book = ScreenshotTest.wantedCheck("book_pages");
		boolean rename = ScreenshotTest.wantedCheck("rename");
		boolean discard = ScreenshotTest.wantedCheck("discard");
		boolean setups = ScreenshotTest.wantedCheck("setups");
		boolean defaults = ScreenshotTest.wantedCheck("defaults");
		boolean inspectKey = ScreenshotTest.wantedCheck("inspect_key");
		boolean links = ScreenshotTest.wantedCheck("link_tooltip");
		boolean trims = ScreenshotTest.wantedCheck("trim_");
		boolean mobPicker = ScreenshotTest.wantedCheck("mob_picker");
		boolean rowDrag = ScreenshotTest.wantedCheck("row_drag");
		boolean textFormats = ScreenshotTest.wantedCheck("text_formats");
		boolean symbols = ScreenshotTest.wantedCheck("symbols");
		if (!symbols && !textFormats && !rowDrag && !discard && !mobPicker && !trims && !links && !inspectKey && !defaults && !setups && !rename && !book && !preview && !slots && !search && !library && !refused && !pose && !color) return;
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(ui -> ui.setAllowCommands(true)).create()) {
			world.getServer().runCommand("gamemode creative @a");
			context.waitFor(mc -> mc.player != null);
			context.waitTicks(20);
			if (links) linkTooltips(context);
			if (trims) checkTrimPicker(context);
			if (mobPicker) checkMobPicker(context);
			if (inspectKey) checkInspectKey(context);
			if (search) checkCreativeSearch(context);
			if (library) LibraryTest.run(context, world);
			if (slots || refused) {
				checkRefusingMenu(context, world);
				checkPluginMenu(context, world);
				checkSweep(context, world);
			}
			if (slots) {
				paletteOnInventory();
				checkSlots(context);
				checkInventoryShadow(context, world);
				checkSlotKeys(context, world);
				checkWorn(context, world);
				checkInventoryTools(context, world);
				checkFullInventory(context, world);
				checkButtonModes(context, world);
			}
			if (color) {
				checkColorPicker(context, 0, 0x400000, 0xFF0000);
				checkColorPicker(context, 1, 0x004000, 0xFF4000);
			}
			if (discard) checkDiscard(context);
			if (book) checkBookPages(context);
			if (setups) context.runOnClient(mc -> SetupsTest.run(mc.level.registryAccess()));
			if (defaults) DefaultsTest.run(context);
			if (rename) checkRename(context);
			if (pose) PoseTest.run(context);
			if (rowDrag) RowDragTest.run(context);
			if (textFormats) TextFormatsTest.run(context, world);
			if (symbols) SymbolsTest.run(context);
			if (preview) {
				checkDrag(context);
				checkMannequinSkin(context);
			}
		}
	}

	/** All entity types: how long frames take (in the log), and the scrollbar follows the mouse all the way down. */
	private static void checkMobPicker(ClientGameTestContext context) {
		int limit = context.computeOnClient(mc -> {
			int old = mc.options.framerateLimit().get();
			mc.options.framerateLimit().set(260);
			mc.options.enableVsync().set(false);
			return old;
		});
		java.util.List<Long> frames = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
		context.runOnClient(mc -> {
			de.cubenation.itemstudio.ui.PickerScreen.openSeveral("Blocks", de.cubenation.itemstudio.ui.Choices.blocks(), java.util.List.of(), null, ids -> { });
			net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterExtract(mc.gui.screen()).register((s, g, mx, my, d) -> frames.add(System.nanoTime()));
		});
		context.waitTicks(20);
		frames.clear();
		context.waitTicks(60);
		frameTimes("plain list", frames);
		context.runOnClient(mc -> {
			mc.gui.setScreen(null);
			long start = System.nanoTime();
			var types = EntityDataStudioScreen.entityTypeEntries();
			de.cubenation.itemstudio.ui.PickerScreen.openSeveral("Entity types", types, java.util.List.of(), null, ids -> { });
			System.out.println("[mob-picker] opened in " + (System.nanoTime() - start) / 1000000 + " ms");
			net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterExtract(mc.gui.screen()).register((s, g, mx, my, d) -> frames.add(System.nanoTime()));
		});
		frames.clear();
		context.waitTicks(10);
		frameTimes("first pictures", frames);
		context.waitTicks(20);
		frames.clear();
		context.waitTicks(60);
		frameTimes("pictures, still", frames);
		for (String run : new String[]{"scrolling, new", "scrolling, known"}) {
			context.runOnClient(mc -> scrollPicker(mc.gui.screen(), 1000));
			frames.clear();
			for (int i = 0; i < 60; i++) {
				context.runOnClient(mc -> scrollPicker(mc.gui.screen(), -2));
				context.waitTicks(1);
			}
			frameTimes(run, frames);
		}
		context.runOnClient(mc -> scrollPicker(mc.gui.screen(), 1000));
		context.waitTicks(2);
		double[] bar = context.computeOnClient(mc -> {
			for (var w : mc.gui.screen().children()) {
				if (w instanceof net.minecraft.client.gui.components.AbstractWidget b && b.getMessage().getString().equals("Scrollbar")) {
					double[] top = gui(mc, b.getX() + b.getWidth() / 2.0, b.getY() + 5), bottom = gui(mc, 0, b.getY() + b.getHeight());
					return new double[]{top[0], top[1], bottom[1]};
				}
			}
			throw new AssertionError("No scrollbar");
		});
		var input = context.getInput();
		input.setCursorPos(bar[0], bar[1]);
		context.waitTicks(2);
		input.holdMouse(LEFT);
		context.waitTicks(1);
		for (int i = 1; i <= 10; i++) {
			input.setCursorPos(bar[0], bar[1] + (bar[2] - bar[1]) * i / 10);
			context.waitTicks(1);
		}
		input.releaseMouse(LEFT);
		context.waitTicks(1);
		int[] at = context.computeOnClient(mc -> new int[]{(int) get(mc.gui.screen(), "scroll"), ((de.cubenation.itemstudio.ui.ScrollPane) get(mc.gui.screen(), "pane")).maxScroll()});
		context.runOnClient(mc -> {
			mc.options.framerateLimit().set(limit);
			mc.gui.setScreen(null);
		});
		System.out.println("[mob-picker] dragged the scrollbar to " + at[0] + " of " + at[1]);
		if (at[0] != at[1]) throw new AssertionError("The scrollbar was lost while dragging: " + at[0] + " of " + at[1]);
	}

	private static void scrollPicker(net.minecraft.client.gui.screens.Screen screen, double amount) {
		var pane = (de.cubenation.itemstudio.ui.ScrollPane) get(screen, "pane");
		screen.mouseScrolled(screen.width / 2.0, pane.top() + 10, 0, amount);
	}

	private static void frameTimes(String what, java.util.List<Long> frames) {
		long[] times = new long[Math.max(0, frames.size() - 1)];
		for (int i = 0; i < times.length; i++) times[i] = (frames.get(i + 1) - frames.get(i)) / 1000;
		if (times.length == 0) return;
		java.util.Arrays.sort(times);
		System.out.printf("[mob-picker] %-18s %4d frames, median %5.1f ms, 99%% %6.1f ms, longest %6.1f ms%n", what, times.length,
			times[times.length / 2] / 1000.0, times[times.length * 99 / 100] / 1000.0, times[times.length - 1] / 1000.0);
	}

	/** Trim patterns: dragging over the pictures turns all of them and picks nothing, a click picks and closes. */
	private static void checkTrimPicker(ClientGameTestContext context) {
		String[] picked = {null};
		context.runOnClient(mc -> mc.gui.setScreen(ScreenshotTest.trimPicker(Items.DIAMOND_CHESTPLATE, e -> picked[0] = e.id())));
		context.waitTicks(3);
		double[] at = context.computeOnClient(mc -> {
			for (var w : mc.gui.screen().children()) {
				if (w instanceof net.minecraft.client.gui.components.AbstractWidget b && b.getMessage().getString().equals("Dune")) {
					return gui(mc, b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0);
				}
			}
			throw new AssertionError("No picture of Dune");
		});
		var input = context.getInput();
		float before = context.computeOnClient(mc -> (float) get(get(mc.gui.screen(), "view"), "yaw"));
		input.setCursorPos(at[0], at[1]);
		context.waitTicks(2);
		input.holdMouse(LEFT);
		context.waitTicks(2);
		input.setCursorPos(at[0] + 60, at[1]);
		context.waitTicks(2);
		input.releaseMouse(LEFT);
		context.waitTicks(2);
		if (picked[0] != null || !context.computeOnClient(mc -> mc.gui.screen() instanceof de.cubenation.itemstudio.ui.TrimPickerScreen)) {
			throw new AssertionError("Dragging over the trim patterns picked " + picked[0]);
		}
		float after = context.computeOnClient(mc -> (float) get(get(mc.gui.screen(), "view"), "yaw"));
		if (before == after) throw new AssertionError("Dragging does not turn the trim patterns");
		context.takeScreenshot("trim_patterns_turned");
		input.setCursorPos(at[0], at[1]);
		context.waitTicks(2);
		input.pressMouse(LEFT);
		context.waitTicks(2);
		if (!"minecraft:dune".equals(picked[0])) throw new AssertionError("A click on Dune picked " + picked[0]);
		System.out.println("[trim-test] passed: turned from " + before + " to " + after + ", picked " + picked[0]);
	}

	/** Pictures of the tooltips of the links to other components and setups. */
	private static void linkTooltips(ClientGameTestContext context) {
		ItemStack named = new ItemStack(Items.STICK);
		named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Wand"));
		linkTooltip(context, "go", named, net.minecraft.core.component.DataComponents.ITEM_NAME, "→");
		linkTooltip(context, "add", named, net.minecraft.core.component.DataComponents.ITEM_MODEL, "+ custom");
		linkTooltip(context, "setup", new ItemStack(Items.IRON_SPEAR), net.minecraft.core.component.DataComponents.KINETIC_WEAPON, "✦ Spear");
		ItemStack stick = new ItemStack(Items.STICK);
		stick.set(net.minecraft.core.component.DataComponents.UNBREAKABLE, net.minecraft.util.Unit.INSTANCE);
		stick.set(net.minecraft.core.component.DataComponents.GLIDER, net.minecraft.util.Unit.INSTANCE);
		linkTooltip(context, "needed", stick, net.minecraft.core.component.DataComponents.UNBREAKABLE, "+ max");
		linkTooltip(context, "glider", stick, net.minecraft.core.component.DataComponents.GLIDER, "✦ Glider");
		editorScroll(context);
		context.runOnClient(mc -> mc.gui.setScreen(null));
	}

	/** An editor higher than its area stays inside it and scrolls with the wheel. */
	private static void editorScroll(ClientGameTestContext context) {
		context.runOnClient(mc -> mc.gui.setScreen(ScreenshotTest.inspector(new ItemStack(Items.IRON_SPEAR), net.minecraft.core.component.DataComponents.KINETIC_WEAPON)));
		context.waitTicks(3);
		double[] at = context.computeOnClient(mc -> {
			Object s = mc.gui.screen();
			return gui(mc, (int) get(s, "rightX") + 12, (int) get(s, "rightY") + (int) get(s, "rightH") - 12);
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(2);
		context.getInput().scroll(-3);
		context.waitTicks(2);
		int scrolled = context.computeOnClient(mc -> (int) get(mc.gui.screen(), "editorScroll"));
		if (scrolled <= 0) throw new AssertionError("A long editor does not scroll");
		context.takeScreenshot("link_tooltip_scrolled");
	}

	private static void linkTooltip(ClientGameTestContext context, String name, ItemStack stack, net.minecraft.core.component.DataComponentType<?> type, String label) {
		context.runOnClient(mc -> mc.gui.setScreen(ScreenshotTest.inspector(stack, type)));
		context.waitTicks(3);
		double[] at = context.computeOnClient(mc -> {
			for (var w : mc.gui.screen().children()) {
				if (w instanceof net.minecraft.client.gui.components.AbstractWidget b && b.getMessage().getString().startsWith(label)) {
					return gui(mc, b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0);
				}
			}
			throw new AssertionError("No link " + label);
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(3);
		context.takeScreenshot("link_tooltip_" + name);
	}

	/** In the world: tapping the key opens Item Studio on release, also while walking; as part of a shortcut it doesn't. */
	private static void checkInspectKey(ClientGameTestContext context) {
		var input = context.getInput();
		int key = InputConstants.KEY_I;
		input.holdKey(key);
		context.waitTicks(3);
		expectScreen(context, false, "while the key is held");
		input.releaseKey(key);
		context.waitTicks(3);
		expectScreen(context, true, "after a tap");
		input.holdKey(key);
		context.waitTicks(2);
		input.pressKey(InputConstants.KEY_R);
		context.waitTicks(2);
		input.releaseKey(key);
		context.waitTicks(3);
		expectScreen(context, false, "after I + R");
		input.holdKey(key);
		input.pressMouse(RIGHT);
		input.releaseKey(key);
		context.waitTicks(3);
		expectScreen(context, false, "after I + right click");
		input.holdKey(InputConstants.KEY_W);
		context.waitTicks(2);
		input.holdKey(key);
		input.pressKey(InputConstants.KEY_D);
		input.releaseKey(key);
		context.waitTicks(3);
		input.releaseKey(InputConstants.KEY_W);
		expectScreen(context, true, "after a tap while walking");
		System.out.println("[inspect-key-test] passed");
	}

	/** Checks whether a screen is open and closes it. */
	private static void expectScreen(ClientGameTestContext context, boolean open, String when) {
		boolean is = context.computeOnClient(mc -> mc.gui.screen() != null);
		if (is != open) throw new AssertionError("Item Studio is " + (is ? "open " : "closed ") + when);
		context.runOnClient(mc -> mc.gui.setScreen(null));
		context.waitTicks(2);
	}

	/** Color popup: dragging to the top right corner of the field (HSV) or the first slider to its end (RGB), then Apply. */
	private static void checkColorPicker(ClientGameTestContext context, int mode, int start, int want) {
		int[] picked = {-1};
		context.runOnClient(mc -> de.cubenation.itemstudio.ModConfig.get().colorPickerMode = mode);
		context.runOnClient(mc -> mc.gui.setScreen(new de.cubenation.itemstudio.ui.ColorPickerScreen(null, "Color", start,
			net.minecraft.world.item.DyeColor::getFireworkColor, c -> picked[0] = c)));
		context.waitTicks(3);
		double[] at = context.computeOnClient(mc -> new double[]{(int) get(mc.gui.screen(), "px"), (int) get(mc.gui.screen(), "py"),
			mc.getWindow().getGuiScale(), (int) get(mc.gui.screen(), "pw")});
		context.getInput().setCursorPos((at[0] + 50) * at[2], (at[1] + 60) * at[2]);
		context.waitTick();
		context.getInput().holdMouse(LEFT);
		context.waitTick();
		context.getInput().setCursorPos((at[0] + 190) * at[2], (at[1] + 25) * at[2]);
		context.waitTick();
		context.getInput().releaseMouse(LEFT);
		context.waitTick();
		context.getInput().setCursorPos((at[0] + at[3] - 87) * at[2], (at[1] + 15) * at[2]);
		context.waitTick();
		context.getInput().pressMouse(LEFT);
		context.waitTicks(2);
		System.out.println("[color-test] picked " + Integer.toHexString(picked[0]));
		context.runOnClient(mc -> de.cubenation.itemstudio.ModConfig.get().colorPickerMode = 0);
		if (picked[0] != want) throw new AssertionError("The color popup gave " + Integer.toHexString(picked[0]) + " instead of " + Integer.toHexString(want));
	}

	private static boolean asks(ClientGameTestContext context) {
		return context.computeOnClient(mc -> mc.gui.screen() != null && mc.gui.screen().children().stream().anyMatch(w ->
			w instanceof net.minecraft.client.gui.components.AbstractWidget b && java.util.List.of("Discard?", "Sure?").contains(b.getMessage().getString())));
	}

	/** Escape and Cancel in a studio: without a change it closes, with one it asks; Save never asks. */
	static void checkDiscard(ClientGameTestContext context) {
		int[] saved = {0};
		for (String step : java.util.List.of("unchanged", "keep", "discard", "save")) {
			context.runOnClient(mc -> mc.gui.setScreen(new de.cubenation.itemstudio.ui.ToolStudioScreen(null, mc.level.registryAccess(),
				Items.IRON_PICKAXE.getDefaultInstance().get(net.minecraft.core.component.DataComponents.TOOL), t -> saved[0]++)));
			context.waitTicks(2);
			if (!step.equals("unchanged")) context.runOnClient(mc -> {
				try {
					var f = mc.gui.screen().getClass().getDeclaredField("damagePerBlock");
					f.setAccessible(true);
					f.setInt(mc.gui.screen(), 7);
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			});
			if (step.equals("save")) {
				clickButton(context, "Save");
			} else {
				if (step.equals("discard")) clickButton(context, "Cancel");
				else context.getInput().pressKey(InputConstants.KEY_ESCAPE);
				context.waitTicks(2);
				if (asks(context) == step.equals("unchanged")) throw new AssertionError(step + ": question " + asks(context));
			}
			if (step.equals("keep")) {
				context.takeScreenshot("discard_question");
				context.waitTicks(90);
				if (asks(context) || !context.computeOnClient(mc -> mc.gui.screen() instanceof de.cubenation.itemstudio.ui.ToolStudioScreen s && (int) get(s, "damagePerBlock") == 7)) {
					throw new AssertionError("The question did not go away by itself");
				}
				continue;
			}
			// the same place again
			if (step.equals("discard")) context.getInput().pressMouse(LEFT);
			context.waitTicks(2);
			if (context.computeOnClient(mc -> mc.gui.screen() != null)) throw new AssertionError(step + ": the studio is still open");
		}
		if (saved[0] != 1) throw new AssertionError("saved " + saved[0] + " times");
		System.out.println("[discard-test] passed");
	}

	/** Text Studio on a book: turn the page, type, add a page, turn back, Apply; unchanged pages stay the same objects. */
	private static void checkBookPages(ClientGameTestContext context) {
		var pages = java.util.List.of(page("\n\nOne"), page("Two"), page("Three"));
		context.runOnClient(mc -> {
			var book = de.cubenation.itemstudio.ui.BookStudioScreen.written(null, null, new net.minecraft.world.item.component.WrittenBookContent(
				net.minecraft.server.network.Filterable.passThrough("Book"), "Author", 0, pages, true), b -> { });
			mc.gui.setScreen(book);
			try {
				var edit = book.getClass().getDeclaredMethod("editInTextStudio", int.class);
				edit.setAccessible(true);
				edit.invoke(book, 0);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
		context.waitTicks(3);
		context.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
		context.waitTick();
		context.getInput().typeChars("!");
		context.waitTick();
		context.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
		context.waitTick();
		clickButton(context, "+");
		context.getInput().typeChars("Four");
		context.waitTick();
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTick();
		if (!asks(context)) throw new AssertionError("Escape threw away the changes of several pages at once");
		clickButton(context, "◀");
		clickButton(context, "Apply");
		context.runOnClient(mc -> {
			var now = (java.util.List<?>) get(mc.gui.screen(), "writtenPages");
			var texts = now.stream().map(p -> ((net.minecraft.network.chat.Component) ((net.minecraft.server.network.Filterable<?>) p).raw()).getString()).toList();
			System.out.println("[book-test] " + texts + " selected " + get(mc.gui.screen(), "selected"));
			if (!texts.equals(java.util.List.of("\n\nOne", "Two!", "Three", "Four")) || now.get(0) != pages.get(0) || now.get(2) != pages.get(2)
				|| (int) get(mc.gui.screen(), "selected") != 2) {
				throw new AssertionError("Pages edited in Text Studio came back wrong: " + texts);
			}
		});
	}

	/** Rename in the inspector: as item name (removes the custom name), then back as custom name; a potion has no item name. */
	private static void checkRename(ClientGameTestContext context) {
		var customName = net.minecraft.core.component.DataComponents.CUSTOM_NAME;
		var itemName = net.minecraft.core.component.DataComponents.ITEM_NAME;
		ItemStack named = new ItemStack(Items.STICK);
		named.set(customName, net.minecraft.network.chat.Component.literal("Wand"));
		openRename(context, named);
		clickButton(context, "Item name");
		clickButton(context, "Apply");
		ItemStack[] now = {context.computeOnClient(mc -> (ItemStack) get(mc.gui.screen(), "workingStack"))};
		if (now[0].has(customName) || !now[0].get(itemName).getString().equals("Wand")) throw new AssertionError("Item name was not set: " + now[0].getComponentsPatch());
		openRename(context, now[0]);
		clickButton(context, "Custom name");
		clickButton(context, "Apply");
		now[0] = context.computeOnClient(mc -> (ItemStack) get(mc.gui.screen(), "workingStack"));
		if (!now[0].has(customName) || !now[0].getHoverName().getString().equals("Wand")) throw new AssertionError("Custom name was not set: " + now[0].getComponentsPatch());
		// the inline field shows the name with its formatting and stores the same again
		ItemStack styled = new ItemStack(Items.STICK);
		styled.set(customName, de.cubenation.itemstudio.MiniMessageParser.parse("<!i><red>Hot <b>Wand</b></red>"));
		context.runOnClient(mc -> mc.gui.setScreen(ScreenshotTest.inspector(styled, customName)));
		context.waitTicks(3);
		String[] text = context.computeOnClient(mc -> {
			for (var w : mc.gui.screen().children()) {
				if (w instanceof net.minecraft.client.gui.components.EditBox box && box.getValue().contains("Wand")) {
					String value = box.getValue();
					box.setValue(value + "!");
					ItemStack stack = (ItemStack) get(mc.gui.screen(), "workingStack");
					return new String[]{value, de.cubenation.itemstudio.ui.RichTextDocument.componentToMiniMessage(stack.get(customName), true)};
				}
			}
			throw new AssertionError("No name field");
		});
		System.out.println("[rename-test] " + text[0] + " -> " + text[1]);
		if (!text[0].contains("<red>Hot <b>Wand") || !text[1].contains("<red>Hot <b>Wand!") || !text[1].contains("<!i>")) throw new AssertionError("The name field loses formatting");
		checkItalicButton(context);
		checkGlintChoice(context);
		openRename(context, new ItemStack(Items.POTION));
		boolean active = context.computeOnClient(mc -> mc.gui.screen().children().stream().anyMatch(w ->
			w instanceof net.minecraft.client.gui.components.AbstractWidget b && b.getMessage().getString().equals("Item name") && b.active));
		if (active) throw new AssertionError("A potion never shows its item_name");
		checkTooltipPane(context);
		System.out.println("[rename-test] passed");
	}

	/** The three states of the glint, also on an item that has one of its own: without a value it is removed there. */
	private static void checkGlintChoice(ClientGameTestContext context) {
		var glint = net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE;
		for (var item : java.util.List.of(Items.STICK, Items.NETHER_STAR)) {
			ItemStack stack = new ItemStack(item);
			stack.set(glint, false);
			context.runOnClient(mc -> mc.gui.setScreen(ScreenshotTest.inspector(stack, glint)));
			context.waitTicks(3);
			for (String choice : new String[]{"When", "On", "Off", "When", "On"}) {
				clickButton(context, choice);
				ItemStack now = context.computeOnClient(mc -> (ItemStack) get(mc.gui.screen(), "workingStack"));
				Boolean expected = switch (choice) {
					case "On" -> Boolean.TRUE;
					case "Off" -> Boolean.FALSE;
					default -> null;
				};
				if (!java.util.Objects.equals(now.get(glint), expected) || expected == new ItemStack(item).get(glint) && !now.getComponentsPatch().isEmpty())
					throw new AssertionError("Glint " + choice + " on " + item + ": " + now.getComponentsPatch());
			}
		}
	}

	/** The italic button of the inline name field: a plain custom name is italic, the button turns that off and on again. */
	private static void checkItalicButton(ClientGameTestContext context) {
		var customName = net.minecraft.core.component.DataComponents.CUSTOM_NAME;
		ItemStack plain = new ItemStack(Items.STICK);
		plain.set(customName, net.minecraft.network.chat.Component.literal("Wand"));
		context.runOnClient(mc -> mc.gui.setScreen(ScreenshotTest.inspector(plain, customName)));
		context.waitTicks(3);
		context.takeScreenshot("rename_inline_italic");
		for (String expected : new String[]{"<!i>Wand", "Wand"}) {
			clickButton(context, "I");
			String now = context.computeOnClient(mc -> de.cubenation.itemstudio.ui.RichTextDocument.componentToMiniMessage(
				((ItemStack) get(mc.gui.screen(), "workingStack")).get(customName), true));
			if (!now.equals(expected)) throw new AssertionError("Italic button: " + now + " instead of " + expected);
			if (expected.startsWith("<")) context.takeScreenshot("rename_inline_upright");
		}
	}

	/** A tooltip too long and too wide for the preview moves with the wheel, Shift + wheel and by dragging. */
	private static void checkTooltipPane(ClientGameTestContext context) {
		ItemStack big = new ItemStack(Items.STICK);
		java.util.List<net.minecraft.network.chat.Component> lore = new java.util.ArrayList<>();
		for (int i = 0; i < 60; i++) lore.add(net.minecraft.network.chat.Component.literal("A very long line of lore ".repeat(12) + i));
		big.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(lore));
		openRename(context, big);
		double[] pane = context.computeOnClient(mc -> {
			Object p = get(mc.gui.screen(), "tooltipPane");
			double scale = mc.getWindow().getGuiScale();
			return new double[]{((int) get(p, "x") + (int) get(p, "w") / 2.0) * scale, ((int) get(p, "y") + (int) get(p, "h") / 2.0) * scale, scale};
		});
		context.getInput().setCursorPos(pane[0], pane[1]);
		context.waitTicks(2);
		context.getInput().scroll(-2);
		context.waitTicks(2);
		double[] wheel = scrolled(context);
		if (wheel[0] != 0 || wheel[1] <= 0) throw new AssertionError("Wheel moves the tooltip to " + java.util.Arrays.toString(wheel));
		context.getInput().holdShift();
		context.getInput().scroll(-2);
		context.waitTicks(2);
		context.getInput().releaseShift();
		double[] shift = scrolled(context);
		if (shift[0] <= 0 || shift[1] != wheel[1]) throw new AssertionError("Shift + wheel moves the tooltip to " + java.util.Arrays.toString(shift));
		context.getInput().holdMouse(LEFT);
		context.waitTick();
		context.getInput().setCursorPos(pane[0] - 10 * pane[2], pane[1] - 5 * pane[2]);
		context.waitTicks(2);
		context.getInput().releaseMouse(LEFT);
		context.waitTicks(2);
		double[] drag = scrolled(context);
		if (drag[0] <= shift[0] || drag[1] <= shift[1]) throw new AssertionError("Dragging moves the tooltip to " + java.util.Arrays.toString(drag));
	}

	private static double[] scrolled(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			Object p = get(mc.gui.screen(), "tooltipPane");
			return new double[]{(double) get(p, "scrollX"), (double) get(p, "scrollY")};
		});
	}

	private static void openRename(ClientGameTestContext context, ItemStack stack) {
		context.runOnClient(mc -> ScreenshotTest.openRename(stack));
		context.waitTicks(3);
	}

	private static net.minecraft.server.network.Filterable<net.minecraft.network.chat.Component> page(String text) {
		return net.minecraft.server.network.Filterable.passThrough(net.minecraft.network.chat.Component.literal(text));
	}

	private static void clickButton(ClientGameTestContext context, String label) {
		double[] at = context.computeOnClient(mc -> {
			for (var w : mc.gui.screen().children()) {
				if (w instanceof net.minecraft.client.gui.components.AbstractWidget b && (b.getMessage().getString() + " ").startsWith(label + " ")) {
					double scale = mc.getWindow().getGuiScale();
					return new double[]{(b.getX() + b.getWidth() / 2.0) * scale, (b.getY() + b.getHeight() / 2.0) * scale};
				}
			}
			throw new AssertionError("No button " + label);
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(LEFT);
		context.waitTicks(2);
	}

	private static void checkDrag(ClientGameTestContext context) {
		context.runOnClient(mc -> mc.gui.setScreen(new EntityDataStudioScreen(null, mc.level.registryAccess(),
			EntityTypes.ARMOR_STAND, new CompoundTag(), t -> { })));
		context.waitTicks(10);
		double[] center = context.computeOnClient(mc -> {
			Object screen = mc.gui.screen();
			int x = (int) get(screen, "previewX");
			int w = (int) get(screen, "previewW");
			int py = (int) get(screen, "panelY");
			int ph = (int) get(screen, "panelH");
			double scale = mc.getWindow().getGuiScale();
			return new double[]{(x + w / 2.0) * scale, (py + ph / 2.0) * scale};
		});
		float before = yaw(context);
		context.getInput().setCursorPos(center[0], center[1]);
		context.waitTick();
		context.getInput().holdMouse(LEFT);
		for (int i = 0; i < 5; i++) {
			context.getInput().moveCursor(20, 0);
			context.waitTick();
		}
		context.getInput().releaseMouse(LEFT);
		context.waitTick();
		float after = yaw(context);
		System.out.println("[preview-test] drag: yaw " + before + " -> " + after);
		context.runOnClient(mc -> mc.gui.setScreen(null));
		if (before == after) throw new AssertionError("Dragging over the preview did not turn it (yaw stayed " + before + ")");
	}

	/** Slot controls: click picks up and puts down, right-click takes half, Shift+click from the search adds a copy. */
	private static void checkSlots(ClientGameTestContext context) {
		java.util.List<net.minecraft.world.item.ItemStack>[] result = new java.util.List[1];
		context.runOnClient(mc -> mc.gui.setScreen(new de.cubenation.itemstudio.ui.ItemListStudioScreen(null,
			de.cubenation.itemstudio.ui.ItemListStudioScreen.Mode.CONTAINER,
			java.util.List.of(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 12)), 27, l -> result[0] = l)));
		context.waitTicks(5);
		click(context, 0, LEFT);       // pick up 12 diamonds
		click(context, 1, LEFT);       // put them into slot 2
		click(context, 1, RIGHT);      // right-click: take half (6)
		click(context, 2, LEFT);       // put the 6 into slot 3
		String state = context.computeOnClient(mc -> {
			java.util.List<?> stacks = (java.util.List<?>) get(mc.gui.screen(), "stacks");
			return stacks.get(0) + " | " + stacks.get(1) + " | " + stacks.get(2);
		});
		System.out.println("[slots-test] after click/right-click: " + state);
		context.runOnClient(mc -> mc.gui.setScreen(null));
		if (!state.equals("0 minecraft:air | 6 minecraft:diamond | 6 minecraft:diamond")) {
			throw new AssertionError("Slot controls gave " + state);
		}
	}

	/**
	 * Inventory shadow: clicking the shadowed slot again puts the stack back (no doubling), an edited slot gets a copy,
	 * another inventory slot gets the stack moved.
	 */
	/** The palette remembers its tab; the screenshots may have left it on Search or Library. */
	private static void paletteOnInventory() {
		try {
			for (String name : new String[]{"searchTab", "libraryTab"}) {
				java.lang.reflect.Field tab = de.cubenation.itemstudio.ui.ItemPalette.class.getDeclaredField(name);
				tab.setAccessible(true);
				tab.set(null, false);
			}
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void checkInventoryShadow(ClientGameTestContext context, TestSingleplayerContext world) {
		// the palette remembers its tab; another test (or the item_search screenshot) may have left it on Search
		try {
			java.lang.reflect.Field tab = de.cubenation.itemstudio.ui.ItemPalette.class.getDeclaredField("searchTab");
			tab.setAccessible(true);
			tab.set(null, false);
			de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.clear();
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		world.getServer().runCommand("clear @a");
		world.getServer().runCommand("item replace entity @a inventory.0 with minecraft:emerald 5");
		context.waitTicks(10);
		context.runOnClient(mc -> mc.gui.setScreen(new de.cubenation.itemstudio.ui.ItemListStudioScreen(null,
			de.cubenation.itemstudio.ui.ItemListStudioScreen.Mode.CONTAINER, java.util.List.of(), 27, l -> { })));
		context.waitTicks(5);
		click(context, "INVENTORY", 9, LEFT);   // take the emeralds (shadow stays)
		click(context, "INVENTORY", 9, LEFT);   // back onto the shadow
		String back = state(context);
		click(context, "INVENTORY", 9, LEFT);
		click(context, "EDIT", 0, LEFT);        // copy into the container
		String copied = state(context);
		click(context, "INVENTORY", 9, LEFT);
		click(context, "INVENTORY", 10, LEFT);  // move within the inventory
		context.waitTicks(5);
		String moved = state(context);
		click(context, "INVENTORY", 10, LEFT);
		click(context, "TRASH", -1, LEFT);     // destroy slot: gone from the inventory too
		context.waitTicks(5);
		String trashed = state(context);
		click(context, "TRASH", -1, RIGHT);    // show the recently destroyed items
		context.waitTicks(2);
		click(context, "BIN", 0, LEFT);        // take the emeralds back
		String restored = state(context) + " bin=" + de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.size();
		click(context, "INVENTORY", 9, LEFT);  // an empty slot: down with them
		click(context, "INVENTORY", 9, LEFT);  // and up again as a shadow
		context.runOnClient(mc -> de.cubenation.itemstudio.ui.SlotBoard.remember(new ItemStack(net.minecraft.world.item.Items.DIAMOND, 2)));
		click(context, "BIN", 0, LEFT);        // swapped with the diamonds, gone from the inventory
		String swapped = state(context) + " bin=" + count(de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.getFirst());
		click(context, "BIN", 0, LEFT);
		if (!swapped.equals("edit0=5 minecraft:emerald inv9=0 minecraft:air inv10=0 minecraft:air carried=2 minecraft:diamond bin=5 emerald")
			|| !state(context).endsWith("carried=5 minecraft:emerald")) throw new AssertionError("Swap in the trash: " + swapped + ", then " + state(context));
		de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.clear();
		click(context, "TRASH", -1, LEFT);
		System.out.println("[slots-test] shadow: back=" + back + "  copied=" + copied + "  moved=" + moved + "  trashed=" + trashed + "  restored=" + restored);
		context.runOnClient(mc -> mc.gui.setScreen(null));
		String expectBack = "edit0=0 minecraft:air inv9=5 minecraft:emerald inv10=0 minecraft:air carried=0 minecraft:air";
		String expectCopied = "edit0=5 minecraft:emerald inv9=5 minecraft:emerald inv10=0 minecraft:air carried=0 minecraft:air";
		String expectMoved = "edit0=5 minecraft:emerald inv9=0 minecraft:air inv10=5 minecraft:emerald carried=0 minecraft:air";
		String expectTrashed = "edit0=5 minecraft:emerald inv9=0 minecraft:air inv10=0 minecraft:air carried=0 minecraft:air";
		if (!back.equals(expectBack) || !copied.equals(expectCopied) || !moved.equals(expectMoved) || !trashed.equals(expectTrashed)
			|| !restored.equals("edit0=5 minecraft:emerald inv9=0 minecraft:air inv10=0 minecraft:air carried=5 minecraft:emerald bin=0")
			|| de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.size() != 1) {
			throw new AssertionError("Inventory shadow: back=" + back + " copied=" + copied + " moved=" + moved + " trashed=" + trashed + " restored=" + restored);
		}
	}

	/** Ctrl + wheel, Ctrl / Shift + middle-click and Delete in a bundle and in the inventory beside it. */
	private static void checkSlotKeys(ClientGameTestContext context, TestSingleplayerContext world) {
		de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.clear();
		world.getServer().runCommand("clear @a");
		world.getServer().runCommand("item replace entity @a inventory.0 with minecraft:emerald 5");
		context.waitTicks(10);
		context.runOnClient(mc -> mc.gui.setScreen(new de.cubenation.itemstudio.ui.ItemListStudioScreen(null,
			de.cubenation.itemstudio.ui.ItemListStudioScreen.Mode.BUNDLE, java.util.List.of(
				new ItemStack(net.minecraft.world.item.Items.DIAMOND, 3), new ItemStack(net.minecraft.world.item.Items.APPLE, 4)), l -> { })));
		context.waitTicks(5);
		java.util.List<String> got = new java.util.ArrayList<>();
		hoverSlot(context, "EDIT", 0);
		ctrlWheel(context);
		got.add("wheel: " + state(context));
		hoverSlot(context, "INVENTORY", 9);
		ctrlWheel(context);
		context.waitTicks(5);
		got.add("wheelInv: " + state(context));
		boardMiddle(context, "EDIT", 0, CTRL);
		got.add("one: " + state(context));
		click(context, "TRASH", -1, LEFT);
		boardMiddle(context, "EDIT", 0, CTRL | SHIFT);
		context.waitTicks(5);
		got.add("oneToInv: " + state(context));
		hoverSlot(context, "INVENTORY", 9);
		context.getInput().pressKey(InputConstants.KEY_DELETE);
		context.waitTicks(5);
		got.add("deleteInv: " + state(context));
		hoverSlot(context, "EDIT", 0);
		context.getInput().pressKey(InputConstants.KEY_DELETE);
		context.waitTicks(5);
		got.add("delete: " + state(context));
		// held down over one slot of a list: only that entry goes, not the ones moving up
		hoverSlot(context, "INVENTORY", 10);
		context.getInput().holdKey(InputConstants.KEY_DELETE);
		context.waitTicks(5);
		hoverSlot(context, "EDIT", 0);
		context.waitTicks(5);
		context.getInput().releaseKey(InputConstants.KEY_DELETE);
		context.waitTicks(2);
		got.add("sweep: " + context.computeOnClient(mc -> ((java.util.List<?>) get(mc.gui.screen(), "stacks")).size() + " left, inv10=" + mc.player.getInventory().getItem(10)));
		context.runOnClient(mc -> mc.gui.setScreen(null));
		de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.clear();
		String air = "0 minecraft:air";
		java.util.List<String> expected = java.util.List.of(
			"wheel: edit0=4 minecraft:diamond inv9=5 minecraft:emerald inv10=" + air + " carried=" + air,
			"wheelInv: edit0=4 minecraft:diamond inv9=6 minecraft:emerald inv10=" + air + " carried=" + air,
			"one: edit0=4 minecraft:diamond inv9=6 minecraft:emerald inv10=" + air + " carried=1 minecraft:diamond",
			"oneToInv: edit0=4 minecraft:diamond inv9=6 minecraft:emerald inv10=1 minecraft:diamond carried=" + air,
			"deleteInv: edit0=4 minecraft:diamond inv9=" + air + " inv10=1 minecraft:diamond carried=" + air,
			"delete: edit0=4 minecraft:apple inv9=" + air + " inv10=1 minecraft:diamond carried=" + air,
			"sweep: 0 left, inv10=" + air);
		System.out.println("[slots-test] keys: " + String.join(" | ", got));
		if (!got.equals(expected)) throw new AssertionError("Slot keys: " + String.join(" | ", got));
	}

	/** Your armor and off hand beside the inventory: taking, moving, one item per armor slot, Shift+click to the fitting slot. */
	private static void checkWorn(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runCommand("clear @a");
		world.getServer().runCommand("item replace entity @a armor.head with minecraft:iron_helmet");
		world.getServer().runCommand("item replace entity @a inventory.0 with minecraft:emerald 5");
		context.waitTicks(10);
		context.runOnClient(mc -> mc.gui.setScreen(new de.cubenation.itemstudio.ui.ItemListStudioScreen(null,
			de.cubenation.itemstudio.ui.ItemListStudioScreen.Mode.BUNDLE, java.util.List.of(), l -> { })));
		context.waitTicks(5);
		java.util.List<String> got = new java.util.ArrayList<>();
		click(context, "INVENTORY", 39, LEFT);
		click(context, "INVENTORY", 40, LEFT);
		got.add("helmet to off hand: " + worn(context, world));
		click(context, "INVENTORY", 9, LEFT);
		click(context, "INVENTORY", 39, LEFT);
		click(context, "INVENTORY", 9, LEFT);
		hoverSlot(context, "INVENTORY", 39);
		ctrlWheel(context);
		got.add("one on the head: " + worn(context, world));
		click(context, "INVENTORY", 40, LEFT);
		click(context, "INVENTORY", 39, LEFT);
		got.add("swapped: " + worn(context, world));
		context.runOnClient(mc -> {
			var data = new net.minecraft.nbt.CompoundTag();
			mc.gui.setScreen(new de.cubenation.itemstudio.ui.EquipmentScreen(null, new de.cubenation.itemstudio.entity.EntityEdit(data,
				de.cubenation.itemstudio.entity.EntityProbe.of(net.minecraft.world.entity.EntityTypes.ZOMBIE), mc.level.registryAccess()), false,
				d -> { }));
		});
		context.waitTicks(5);
		double[] pos = slotPos(context, "INVENTORY", 39);
		context.runOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			mc.gui.screen().mouseClicked(new net.minecraft.client.input.MouseButtonEvent(pos[0] / scale, pos[1] / scale,
				new net.minecraft.client.input.MouseButtonInfo(LEFT, SHIFT)), false);
		});
		context.waitTicks(2);
		got.add("selected " + context.computeOnClient(mc -> ((de.cubenation.itemstudio.ui.SlotBoard) field(mc.gui.screen(), de.cubenation.itemstudio.ui.SlotScreen.class, "board")).selected()));
		context.runOnClient(mc -> mc.gui.setScreen(null));
		java.util.List<String> expected = java.util.List.of(
			"helmet to off hand: head=0 air offhand=1 iron_helmet inv9=5 emerald",
			"one on the head: head=1 emerald offhand=1 iron_helmet inv9=4 emerald",
			"swapped: head=1 iron_helmet offhand=1 emerald inv9=4 emerald",
			"selected 2");
		System.out.println("[slots-test] worn: " + String.join(" | ", got));
		if (!got.equals(expected)) throw new AssertionError("Worn slots: " + String.join(" | ", got));
	}

	/** What the server has, so it also shows that the changes got there. */
	private static String worn(ClientGameTestContext context, TestSingleplayerContext world) {
		context.waitTicks(10);
		return world.getServer().computeOnServer(server -> {
			var inv = server.getPlayerList().getPlayers().getFirst().getInventory();
			return ("head=" + inv.getItem(39) + " offhand=" + inv.getItem(40) + " inv9=" + inv.getItem(9)).replace("minecraft:", "");
		});
	}

	private static void hoverSlot(ClientGameTestContext context, String kind, int key) {
		double[] pos = slotPos(context, kind, key);
		context.getInput().setCursorPos(pos[0], pos[1]);
		context.waitTicks(2);
	}

	private static void ctrlWheel(ClientGameTestContext context) {
		context.getInput().holdControl();
		context.waitTick();
		context.getInput().scroll(1);
		context.waitTick();
		context.getInput().releaseControl();
		context.waitTicks(2);
	}

	private static void boardMiddle(ClientGameTestContext context, String kind, int key, int mods) {
		double[] pos = slotPos(context, kind, key);
		context.runOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			mc.gui.screen().mouseClicked(new net.minecraft.client.input.MouseButtonEvent(pos[0] / scale, pos[1] / scale,
				new net.minecraft.client.input.MouseButtonInfo(MIDDLE, mods)), false);
		});
		context.waitTicks(2);
	}

	private static String state(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			java.util.List<?> stacks = (java.util.List<?>) get(mc.gui.screen(), "stacks");
			var inv = mc.player.getInventory();
			return "edit0=" + stacks.get(0) + " inv9=" + inv.getItem(9) + " inv10=" + inv.getItem(10)
				+ " carried=" + get(get(mc.gui.screen(), "board"), "carried");
		});
	}

	/** Creative search finds items by id without a colon (FullTextSearchTreeMixin), also with a space for "_". */
	private static void checkCreativeSearch(ClientGameTestContext context) {
		String found = context.computeOnClient(mc -> {
			java.util.List<net.minecraft.world.item.ItemStack> items = java.util.List.of(
				new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD),
				new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE));
			var tree = new net.minecraft.client.searchtree.FullTextSearchTree<net.minecraft.world.item.ItemStack>(
				st -> java.util.stream.Stream.of(st.is(net.minecraft.world.item.Items.STONE) ? "Stein" : "Diamantschwert"), st -> java.util.stream.Stream.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem())), items);
			return tree.search("diamond").size() + "/" + tree.search("diamond sword").size() + "/" + tree.search("schwert").size();
		});
		System.out.println("[search-test] diamond/diamond sword/schwert: " + found);
		if (!found.equals("1/1/1")) throw new AssertionError("Creative search by id: " + found);
	}

	static Object field(Object target, Class<?> type, String name) {
		try {
			var f = (type != null ? type : target.getClass()).getDeclaredField(name);
			f.setAccessible(true);
			return f.get(target);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	static void invoke(Object target, String name, boolean value) {
		try {
			var m = target.getClass().getDeclaredMethod(name, boolean.class);
			m.setAccessible(true);
			m.invoke(target, value);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	static int call(Object target, String name) {
		try {
			var m = target.getClass().getDeclaredMethod(name);
			m.setAccessible(true);
			return (int) m.invoke(target);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	static void setStatic(ClassLoader loader, String type, String name, Object value) {
		try {
			var f = Class.forName(type, true, loader).getDeclaredField(name);
			f.setAccessible(true);
			f.set(null, value);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	static double[] gui(Minecraft mc, double x, double y) {
		double scale = mc.getWindow().getGuiScale();
		return new double[]{x * scale, y * scale};
	}

	/**
	 * Inventory tools (ContainerTools) in the real inventory and a chest: Ctrl + middle click takes one, the trash can
	 * deletes the cursor stack, Shift + middle click copies into the other inventory, the Delete key deletes.
	 */
	private static void checkInventoryTools(ClientGameTestContext context, TestSingleplayerContext world) {
		de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.clear();
		world.getServer().runCommand("clear @a");
		world.getServer().runCommand("item replace entity @a inventory.0 with minecraft:emerald 5");
		// a chest next to the player (in Creative the plain inventory screen turns into the creative one)
		world.getServer().runCommand("execute at @p run setblock ~2 ~ ~ minecraft:chest");
		world.getServer().runCommand("execute at @p run item replace block ~2 ~ ~ container.0 with minecraft:diamond 3");
		context.waitTicks(10);
		context.runOnClient(mc -> {
			mc.gui.setScreen(null);
			net.minecraft.core.BlockPos pos = mc.player.blockPosition().east(2);
			mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(
				net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false));
		});
		context.waitTicks(10);
		java.util.List<String> got = new java.util.ArrayList<>();
		hoverInv(context, 9);
		middle(context, CTRL);
		context.waitTicks(10);
		got.add("one: " + inv(context));
		hoverTrash(context);
		context.getInput().pressMouse(LEFT);
		context.waitTicks(5);
		got.add("trashed: " + inv(context));
		hoverInv(context, 9);
		middle(context, SHIFT);
		context.waitTicks(10);
		got.add("stackIntoChest: " + inv(context));
		hoverInv(context, 9);
		context.getInput().pressKey(InputConstants.KEY_DELETE);
		context.waitTicks(5);
		got.add("deleted: " + inv(context));
		hoverMenuSlot(context, 0);
		middle(context, SHIFT);
		context.waitTicks(10);
		got.add("stackFromChest: " + inv(context));
		hoverMenuSlot(context, 0);
		context.getInput().pressKey(InputConstants.KEY_DELETE);
		context.waitTicks(5);
		got.add("chestDeleted: " + inv(context));
		hoverInv(context, 9);
		middle(context, CTRL | SHIFT);
		context.waitTicks(10);
		got.add("oneIntoChest: " + inv(context));
		hoverTrash(context);
		context.getInput().pressMouse(LEFT);   // empty cursor: open the recently deleted items
		context.waitTicks(3);
		context.takeScreenshot("container_trash");
		// a stack on the cursor lies on top of the popup (only drawn here, the server knows nothing of it)
		context.runOnClient(mc -> mc.player.containerMenu.setCarried(new ItemStack(net.minecraft.world.item.Items.DIAMOND, 7)));
		double[] onPopup = context.computeOnClient(mc -> {
			return gui(mc, (int) field(tools("can"), null, "px") + 60, (int) field(tools("can"), null, "py") + 40);
		});
		context.getInput().setCursorPos(onPopup[0], onPopup[1]);
		context.waitTicks(2);
		context.takeScreenshot("container_trash_cursor");
		context.runOnClient(mc -> mc.player.containerMenu.setCarried(ItemStack.EMPTY));
		checkTrashList(context);
		hoverTrash(context);
		context.getInput().pressMouse(LEFT);   // close it again: the trash can tooltip
		context.waitTicks(3);
		context.takeScreenshot("container_trash_tooltip");
		checkButtonMenus(context);
		context.runOnClient(mc -> mc.gui.setScreen(null));
		String report = String.join(" | ", got);
		System.out.println("[slots-test] inventory tools: " + report);
		String expect = String.join(" | ",
			"one: inv9=5 emerald inv10=0 air carried=1 emerald chest0=3 diamond chest1=0 air bin=0",
			"trashed: inv9=5 emerald inv10=0 air carried=0 air chest0=3 diamond chest1=0 air bin=1",
			"stackIntoChest: inv9=5 emerald inv10=0 air carried=0 air chest0=3 diamond chest1=64 emerald bin=1",
			"deleted: inv9=0 air inv10=0 air carried=0 air chest0=3 diamond chest1=64 emerald bin=1",
			"stackFromChest: inv9=64 diamond inv10=0 air carried=0 air chest0=3 diamond chest1=64 emerald bin=1",
			"chestDeleted: inv9=64 diamond inv10=0 air carried=0 air chest0=0 air chest1=64 emerald bin=2",
			"oneIntoChest: inv9=64 diamond inv10=0 air carried=0 air chest0=1 diamond chest1=64 emerald bin=2");
		if (!report.equals(expect)) throw new AssertionError("Inventory tools:\n  got    " + report + "\n  wanted " + expect);
	}

	private static void scale(ClientGameTestContext context, int scale) {
		context.runOnClient(mc -> {
			mc.options.guiScale().set(scale);
			mc.resizeGui();
		});
		context.waitTicks(3);
	}

	/** Key names are English like the rest of the mod, also when the game is set to German ("Entf"). */
	private static void checkKeyNames(ClientGameTestContext context) {
		String got = context.computeOnClient(mc -> {
			var before = net.minecraft.locale.Language.getInstance();
			net.minecraft.locale.Language.inject(new net.minecraft.locale.Language() {
				@Override
				public String getOrDefault(String key, String fallback) {
					return key.equals("key.keyboard.delete") ? "Entf" : before.getOrDefault(key, fallback);
				}

				@Override
				public boolean has(String key) {
					return before.has(key);
				}

				@Override
				public boolean isDefaultRightToLeft() {
					return false;
				}

				@Override
				public net.minecraft.util.FormattedCharSequence getVisualOrder(net.minecraft.network.chat.FormattedText text) {
					return before.getVisualOrder(text);
				}
			});
			try {
				var key = (net.minecraft.client.KeyMapping) tools("deleteKey");
				return key.getTranslatedKeyMessage().getString() + " -> " + de.cubenation.itemstudio.ui.HelpText.key(key);
			} finally {
				net.minecraft.locale.Language.inject(before);
			}
		});
		System.out.println("[slots-test] key names: " + got);
		if (!got.equals("Entf -> Delete")) throw new AssertionError("Key names: " + got);
	}

	/** The controls button hides through its menu and comes back through the one of the trash can. */
	private static void checkButtonMenus(ClientGameTestContext context) {
		double[] shelf = context.computeOnClient(mc -> gui(mc, call(tools("popup"), "buttonX") + 9, call(tools("popup"), "buttonY") + 9));
		context.getInput().setCursorPos(shelf[0], shelf[1]);
		context.waitTicks(3);
		context.takeScreenshot("container_library_tooltip");
		for (boolean open : new boolean[]{true, false}) {
			context.getInput().setCursorPos(shelf[0], shelf[1]);
			context.getInput().pressMouse(RIGHT);
			context.waitTicks(3);
			if (open) context.takeScreenshot("container_library_menu");
			clickMenu(context, open ? "Show the item library" : "Close the item library");
			context.waitTicks(2);
			if (context.computeOnClient(mc -> (boolean) field(tools("popup"), null, "open")) != open) throw new AssertionError("Library menu: open should be " + open);
		}
		context.getInput().setCursorPos(shelf[0], shelf[1]);
		context.waitTicks(2);
		// with room beside the window the tooltips open away from it
		int scale = context.computeOnClient(mc -> mc.options.guiScale().get());
		scale(context, 1);
		for (String button : new String[]{"info", "can"}) {
			moveOn(context, button, 9, 9);
			context.takeScreenshot("container_wide_" + button);
		}
		scale(context, scale);
		checkKeyNames(context);
		moveOn(context, "info", 9, 9);
		context.takeScreenshot("container_controls_tooltip");
		context.getInput().pressMouse(LEFT);
		context.waitTicks(3);
		context.takeScreenshot("container_controls_menu");
		clickMenu(context, "Hide this button");
		String got = "hidden=" + context.computeOnClient(mc -> !de.cubenation.itemstudio.ModConfig.get().controlsButton);
		hoverTrash(context);
		context.getInput().pressMouse(RIGHT);
		context.waitTicks(3);
		context.takeScreenshot("container_trash_menu");
		clickMenu(context, "Show the controls button");
		got += " shown=" + context.computeOnClient(mc -> de.cubenation.itemstudio.ModConfig.get().controlsButton);
		hoverTrash(context);
		context.getInput().pressMouse(RIGHT);
		context.waitTicks(3);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		got += " escape=" + context.computeOnClient(mc -> tools("menu") == null && mc.gui.screen() != null);
		// there and back: the chest is still open
		moveOn(context, "info", 9, 9);
		context.getInput().pressMouse(RIGHT);
		context.waitTicks(3);
		clickMenu(context, "Settings…");
		got += " " + context.computeOnClient(mc -> mc.gui.screen().getClass().getSimpleName());
		context.runOnClient(mc -> mc.gui.screen().onClose());
		context.waitTicks(3);
		got += " back=" + context.computeOnClient(mc -> mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>);
		System.out.println("[slots-test] button menus: " + got);
		if (!got.equals("hidden=true shown=true escape=true ModConfigScreen back=true")) throw new AssertionError("Button menus: " + got);
	}

	/** A chest with a completely full inventory: wheel, copies and Delete work, and the server's inventory stays as it was. */
	private static void checkFullInventory(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runCommand("clear @a");
		for (int i = 0; i < 36; i++) {
			world.getServer().runCommand("item replace entity @a " + (i < 9 ? "hotbar." + i : "inventory." + (i - 9)) + " with minecraft:emerald " + (i + 1));
		}
		world.getServer().runCommand("execute at @p run setblock ~2 ~ ~ minecraft:air");
		world.getServer().runCommand("execute at @p run setblock ~2 ~ ~ minecraft:chest");
		world.getServer().runCommand("execute at @p run item replace block ~2 ~ ~ container.0 with minecraft:diamond 3");
		world.getServer().runCommand("execute at @p run item replace block ~2 ~ ~ container.1 with minecraft:apple[custom_name=\"Named\"] 2");
		context.waitTicks(10);
		context.runOnClient(mc -> {
			net.minecraft.core.BlockPos pos = mc.player.blockPosition().east(2);
			mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(
				net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false));
		});
		context.waitTicks(10);
		java.util.List<String> got = new java.util.ArrayList<>();
		hoverMenuSlot(context, 0);
		ctrlWheel(context);
		context.waitFor(mc -> tools("wheeled") == null);
		context.waitTicks(10);
		got.add("wheel " + serverChest(world));
		context.runOnClient(mc -> de.cubenation.itemstudio.ModConfig.get().containerCountWheel = false);
		ctrlWheel(context);
		context.waitTicks(10);
		context.runOnClient(mc -> de.cubenation.itemstudio.ModConfig.get().containerCountWheel = true);
		got.add("off " + serverChest(world));
		hoverMenuSlot(context, 1);
		context.getInput().pressKey(InputConstants.KEY_DELETE);
		context.waitTicks(10);
		got.add("delete " + serverChest(world));
		hoverInv(context, 9);
		middle(context, CTRL | SHIFT);
		context.waitTicks(10);
		got.add("copy " + serverChest(world));
		hoverMenuSlot(context, 0);
		middle(context, CTRL);
		context.waitTicks(10);
		got.add("cursor " + serverChest(world));
		hoverTrash(context);
		context.getInput().pressMouse(LEFT);
		context.waitTicks(10);
		got.add("trash " + serverChest(world));
		// out of the trash right into the chest: onto the same item, and into an empty slot
		context.getInput().pressMouse(LEFT);
		context.waitTicks(3);
		for (int slot : new int[]{0, 2}) {
			clickTrash(context, 0, LEFT);
			hoverMenuSlot(context, slot);
			context.getInput().pressMouse(LEFT);
			context.waitTicks(10);
		}
		got.add("held " + serverChest(world) + " slot2=" + world.getServer().computeOnServer(server ->
			s(server.getPlayerList().getPlayers().getFirst().containerMenu.getSlot(2).getItem())));
		// Survival with OP: Delete in the chest and one item into the trash can, by command
		world.getServer().runCommand("gamemode survival @a");
		context.waitFor(mc -> !mc.player.hasInfiniteMaterials());
		hoverMenuSlot(context, 2);
		context.getInput().pressKey(InputConstants.KEY_DELETE);
		context.waitTicks(10);
		got.add("op " + serverChest(world) + " slot2=" + world.getServer().computeOnServer(server ->
			s(server.getPlayerList().getPlayers().getFirst().containerMenu.getSlot(2).getItem())));
		hoverMenuSlot(context, 0);
		context.getInput().pressMouse(LEFT);
		context.waitTicks(5);
		hoverTrash(context);
		context.getInput().pressMouse(RIGHT);
		context.waitTicks(10);
		got.add("opOne " + serverChest(world));
		hoverMenuSlot(context, 0);
		context.getInput().pressMouse(LEFT);
		context.waitTicks(5);
		world.getServer().runCommand("gamemode creative @a");
		context.waitFor(mc -> mc.player.hasInfiniteMaterials());
		// several steps, then closed at once: the count is sent before the chest closes
		hoverMenuSlot(context, 0);
		context.runOnClient(mc -> de.cubenation.itemstudio.ModConfig.get().containerCountWheel = true);
		ctrlWheel(context);
		ctrlWheel(context);
		int shown = context.computeOnClient(mc -> mc.player.containerMenu.getSlot(0).getItem().getCount());
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(10);
		int kept = world.getServer().computeOnServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			return ((net.minecraft.world.Container) player.level().getBlockEntity(player.blockPosition().east(2))).getItem(0).getCount();
		});
		got.add("closed " + (shown > 4 && kept == shown ? "ok" : shown + " shown, " + kept + " on the server"));
		context.waitTicks(3);
		de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.clear();
		world.getServer().runCommand("kill @e[type=item]");
		world.getServer().runCommand("clear @a");
		System.out.println("[slots-test] full inventory: " + got);
		String expect = "[wheel 4 diamond, 2 apple, 0 air ok, off 4 diamond, 2 apple, 0 air ok, delete 4 diamond, 0 air, 0 air ok, "
			+ "copy 4 diamond, 1 emerald, 0 air ok, cursor 4 diamond, 1 emerald, 1 diamond ok, trash 4 diamond, 1 emerald, 0 air ok, held 5 diamond, 1 emerald, 0 air ok slot2=2 apple, "
			+ "op 5 diamond, 1 emerald, 0 air ok slot2=0 air, opOne 0 air, 1 emerald, 4 diamond ok, closed ok]";
		if (!got.toString().equals(expect)) throw new AssertionError("Full inventory:\n  got    " + got + "\n  wanted " + expect);
	}

	private static volatile boolean lateHotbar;

	/** Delete held down and dragged over a full chest whose server is a bit behind: all gone, and nothing counts as refused. */
	private static void checkSweep(ClientGameTestContext context, TestSingleplayerContext world) {
		for (int i = 0; i < 9; i++) world.getServer().runCommand("item replace entity @a hotbar." + i + " with minecraft:emerald " + (i + 1));
		world.getServer().runOnServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			var items = new net.minecraft.world.SimpleContainer(27);
			for (int i = 0; i < 27; i++) items.setItem(i, new ItemStack(net.minecraft.world.item.Items.DIAMOND, i + 1));
			player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inv, p) -> new net.minecraft.world.inventory.ChestMenu(
				net.minecraft.world.inventory.MenuType.GENERIC_9x3, id, inv, items, 3) {
				@Override
				public void clicked(int slot, int button, net.minecraft.world.inventory.ContainerInput input, net.minecraft.world.entity.player.Player who) {
					// the state from before the click is still on its way when the client has already gone on
					sendAllDataToRemote();
					super.clicked(slot, button, input, who);
					sendAllDataToRemote();
				}

				private final java.util.ArrayDeque<ItemStack> late = new java.util.ArrayDeque<>();

				/** The first hotbar slot is reported four ticks late, as over a slow connection. */
				@Override
				public void broadcastChanges() {
					if (!lateHotbar) {
						super.broadcastChanges();
						return;
					}
					late.add(player.getInventory().getItem(0).copy());
					if (late.size() < 5) return;
					ItemStack then = late.poll();
					if (!ItemStack.matches(then, late.peek())) {
						player.connection.send(new net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket(containerId, incrementStateId(), 54, late.peek()));
					}
				}
			}, net.minecraft.network.chat.Component.translatable("container.chest")));
		});
		context.waitTicks(10);
		java.util.Set<String> messages = new java.util.TreeSet<>();
		hoverMenuSlot(context, 0);
		context.getInput().holdKey(InputConstants.KEY_DELETE);
		for (int i = 0; i < 27; i++) {
			hoverMenuSlot(context, i < 9 || i >= 18 ? i : 26 - i);
			// long enough in between for the answers to be judged while the drag goes on
			context.waitTicks(i % 9 == 8 ? 30 : 1);
			messages.add(String.valueOf(tools("message")).replaceAll("[0-9]+", "n"));
		}
		context.getInput().releaseKey(InputConstants.KEY_DELETE);
		context.waitTicks(40);
		messages.add(String.valueOf(tools("message")).replaceAll("[0-9]+", "n"));
		String got = world.getServer().computeOnServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			int left = 0;
			for (int i = 0; i < 27; i++) if (player.containerMenu.getSlot(i).hasItem()) left++;
			boolean ok = true;
			for (int i = 0; i < 9; i++) ok &= s(player.getInventory().getItem(i)).equals((i + 1) + " emerald");
			return left + " left, hotbar " + (ok ? "ok" : "CHANGED");
		}) + " " + messages;
		// Ctrl + wheel in your own inventory: the answers to earlier steps never set the count back
		hoverInv(context, 0);
		lateHotbar = true;
		context.waitTicks(6);
		context.getInput().holdControl();
		java.util.List<Integer> counts = new java.util.ArrayList<>();
		for (int tick = 0; tick < 60; tick++) {
			if (tick < 6) context.getInput().scroll(1);
			context.waitTick();
			counts.add(context.computeOnClient(mc -> mc.player.getInventory().getItem(0).getCount()));
		}
		context.getInput().releaseControl();
		lateHotbar = false;
		int server0 = world.getServer().computeOnServer(server -> server.getPlayerList().getPlayers().getFirst().getInventory().getItem(0).getCount());
		System.out.println("[slots-test] own wheel: " + counts.stream().distinct().toList() + " server " + server0);
		for (int i = 1; i < counts.size(); i++) {
			if (counts.get(i) < counts.get(i - 1)) throw new AssertionError("Own wheel jumps back: " + counts);
		}
		if (server0 != counts.getLast() || server0 < 2) throw new AssertionError("Own wheel: " + counts + ", server " + server0);
		// the wheel still turns when Ctrl is let go: that changes nothing. Item Scroller (only with -Pmods) moves items with
		// the plain wheel, but not before the wheel has rested
		context.getInput().holdControl();
		context.getInput().scroll(-1);
		context.waitTick();
		context.getInput().releaseControl();
		java.util.List<String> after = new java.util.ArrayList<>();
		for (int tick = 0; tick < 50; tick++) {
			if (tick < 4 || tick == 30) context.getInput().scroll(1);
			context.waitTick();
			after.add(context.computeOnClient(mc -> mc.player.getInventory().getItem(0).getCount() + "/" + mc.player.containerMenu.getSlot(0).getItem().getCount()));
		}
		String server1 = world.getServer().computeOnServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			return player.getInventory().getItem(0).getCount() + "/" + player.containerMenu.getSlot(0).getItem().getCount();
		});
		boolean scroller = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("itemscroller");
		System.out.println("[slots-test] own wheel, Ctrl let go" + (scroller ? " (Item Scroller)" : "") + ": " + after.stream().distinct().toList() + " server " + server1);
		if (after.subList(0, 30).stream().distinct().count() != 1 || !after.getFirst().equals(server0 - 1 + "/0")
			|| !after.getLast().equals(server1) || !server1.equals(scroller ? server0 - 2 + "/1" : server0 - 1 + "/0")) {
			throw new AssertionError("Own wheel, Ctrl let go: " + after + ", server " + server1);
		}
		context.runOnClient(mc -> mc.player.closeContainer());
		context.waitTicks(5);
		world.getServer().runCommand("clear @a");
		de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.clear();
		System.out.println("[slots-test] sweep: " + got);
		if (!got.equals("0 left, hotbar ok [Deleted n× Diamond (trash can: get it back)]")) throw new AssertionError("Sweep: " + got);
	}

	/** A menu of a server plugin that refuses every click: whatever is pressed there, your inventory stays as it is. */
	private static void checkRefusingMenu(ClientGameTestContext context, TestSingleplayerContext world) {
		for (int i = 0; i < 36; i++) {
			world.getServer().runCommand("item replace entity @a " + (i < 9 ? "hotbar." + i : "inventory." + (i - 9)) + " with minecraft:emerald " + (i + 1));
		}
		context.waitTicks(10);
		String got = "";
		for (String action : new String[]{"delete", "wheel", "middle"}) {
			world.getServer().runOnServer(server -> {
				var player = server.getPlayerList().getPlayers().getFirst();
				var items = new net.minecraft.world.SimpleContainer(9);
				items.setItem(0, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 3));
				player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inv, p) -> new net.minecraft.world.inventory.ChestMenu(
					net.minecraft.world.inventory.MenuType.GENERIC_9x1, id, inv, items, 1) {
					@Override
					public void clicked(int slot, int button, net.minecraft.world.inventory.ContainerInput input, net.minecraft.world.entity.player.Player who) {
						// like a real server far away: the state in the middle of the steps arrives first, the final one later
						sendAllDataToRemote();
						quietUntil = who.tickCount + 5;
					}

					private int quietUntil;

					@Override
					public void broadcastChanges() {
						if (player.tickCount >= quietUntil) super.broadcastChanges();
					}
				}, net.minecraft.network.chat.Component.translatable("container.chest")));
			});
			context.waitTicks(10);
			hoverMenuSlot(context, 0);
			switch (action) {
				case "delete" -> {
					context.getInput().holdKey(InputConstants.KEY_DELETE);
					// the states in between are never shown
					for (int tick = 0; tick < 30; tick++) {
						context.waitTick();
						String hotbar = context.computeOnClient(mc -> java.util.stream.IntStream.range(0, 9)
							.mapToObj(i -> s(mc.player.getInventory().getItem(i))).collect(java.util.stream.Collectors.joining(",")));
						if (!hotbar.equals(java.util.stream.IntStream.range(1, 10).mapToObj(i -> i + " emerald").collect(java.util.stream.Collectors.joining(",")))) {
							throw new AssertionError("Hotbar flickers in tick " + tick + ": " + hotbar);
						}
					}
					context.getInput().releaseKey(InputConstants.KEY_DELETE);
				}
				case "wheel" -> {
					ctrlWheel(context);
					ctrlWheel(context);
				}
				default -> middle(context, CTRL);
			}
			context.waitTicks(60);
			got += action + " " + serverChest(world) + "; ";
			context.runOnClient(mc -> mc.player.closeContainer());
			context.waitTicks(5);
			for (int i = 0; i < 9; i++) world.getServer().runCommand("item replace entity @a hotbar." + i + " with minecraft:emerald " + (i + 1));
		}
		world.getServer().runCommand("clear @a");
		de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.clear();
		System.out.println("[slots-test] refusing menu: " + got);
		String same = " 3 diamond, 0 air, 0 air ok; ";
		if (!got.equals("delete" + same + "wheel" + same + "middle" + same)) throw new AssertionError("Refusing menu: " + got);
	}

	/** Creative slot packets the server got while the menu of checkPluginMenu was open: Shopkeepers closes it on the first. */
	private static final java.util.concurrent.atomic.AtomicInteger CREATIVE_PACKETS = new java.util.concurrent.atomic.AtomicInteger();

	private static void openPluginMenu(ClientGameTestContext context, TestSingleplayerContext world, boolean refusing) {
		world.getServer().runOnServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			var items = new net.minecraft.world.SimpleContainer(9);
			items.setItem(0, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 3));
			items.setItem(1, new ItemStack(net.minecraft.world.item.Items.APPLE, 2));
			player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inv, p) -> new net.minecraft.world.inventory.ChestMenu(
				net.minecraft.world.inventory.MenuType.GENERIC_9x1, id, inv, items, 1) {
				@Override
				public void clicked(int slot, int button, net.minecraft.world.inventory.ContainerInput input, net.minecraft.world.entity.player.Player who) {
					if (refusing) sendAllDataToRemote();
					else super.clicked(slot, button, input, who);
				}
			}, net.minecraft.network.chat.Component.literal("Shop")));
		});
		context.waitTicks(10);
	}

	/** The menu of a plugin such as Shopkeepers: changes go by command, a Creative slot packet would close it unsaved. */
	private static void checkPluginMenu(ClientGameTestContext context, TestSingleplayerContext world) {
		var config = de.cubenation.itemstudio.ModConfig.get();
		for (int i = 0; i < 36; i++) {
			world.getServer().runCommand("item replace entity @a " + (i < 9 ? "hotbar." + i : "inventory." + (i - 9)) + " with minecraft:emerald " + (i + 1));
		}
		// the server looks at your own inventory's window only when a Creative packet arrives while another one is open
		world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().getFirst().inventoryMenu.addSlotListener(
			new net.minecraft.world.inventory.ContainerListener() {
				@Override
				public void slotChanged(net.minecraft.world.inventory.AbstractContainerMenu menu, int slot, ItemStack stack) {
					CREATIVE_PACKETS.incrementAndGet();
				}

				@Override
				public void dataChanged(net.minecraft.world.inventory.AbstractContainerMenu menu, int id, int value) {
				}
			}));
		context.waitTicks(10);
		// room for the leftovers
		for (int i = 18; i < 27; i++) world.getServer().runCommand("item replace entity @a inventory." + i + " with minecraft:air");
		context.waitTicks(5);
		// no OP needed
		boolean commands = config.allowCommandFallback;
		config.allowCommandFallback = false;
		java.util.List<String> got = new java.util.ArrayList<>();
		openPluginMenu(context, world, false);
		CREATIVE_PACKETS.set(0);
		hoverMenuSlot(context, 0);
		ctrlWheel(context);
		// the item never leaves its slot and never shows up on the cursor
		for (int tick = 0; tick < 25; tick++) {
			String shown = context.computeOnClient(mc -> s(mc.player.containerMenu.getSlot(0).getItem()) + ", " + s(mc.player.containerMenu.getCarried()));
			if (!shown.equals("4 diamond, 0 air")) throw new AssertionError("Plugin menu flickers in tick " + tick + ": " + shown);
			context.waitTick();
		}
		got.add("up " + pluginMenu(world));
		wheel(context, -1);
		wheel(context, -1);
		context.waitTicks(25);
		got.add("down " + pluginMenu(world));
		// your own slot: the first emerald, one more
		hoverInv(context, 0);
		ctrlWheel(context);
		context.waitTicks(25);
		got.add("own " + pluginMenu(world));
		hoverMenuSlot(context, 1);
		context.getInput().pressKey(InputConstants.KEY_DELETE);
		context.waitTicks(25);
		got.add("delete " + pluginMenu(world));
		// closed right after scrolling: the count still arrives, and the leftovers are gone
		var menu = world.getServer().computeOnServer(server -> server.getPlayerList().getPlayers().getFirst().containerMenu);
		hoverMenuSlot(context, 0);
		ctrlWheel(context);
		int packets = CREATIVE_PACKETS.get();
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(25);
		got.add("closed " + world.getServer().computeOnServer(server -> s(menu.getSlot(0).getItem()))
			+ " left " + world.getServer().computeOnServer(server -> {
				var inv = server.getPlayerList().getPlayers().getFirst().getInventory();
				return s(inv.getItem(0)) + " and " + java.util.stream.IntStream.range(27, 36).filter(i -> !inv.getItem(i).isEmpty()).count() + " leftovers";
			}));
		got.add("creative packets " + packets);
		world.getServer().runCommand("item replace entity @a hotbar.0 with minecraft:emerald 1");
		context.waitTicks(5);
		openPluginMenu(context, world, true);
		hoverMenuSlot(context, 0);
		ctrlWheel(context);
		context.waitTicks(60);
		got.add("refusing " + pluginMenu(world));
		context.runOnClient(mc -> mc.player.closeContainer());
		context.waitTicks(5);
		config.allowCommandFallback = commands;
		world.getServer().runCommand("clear @a");
		de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.clear();
		System.out.println("[slots-test] plugin menu: " + got);
		String all = got.toString();
		if (!all.startsWith("[up 4 diamond, 2 apple, 0 air, 1 emerald, down 2 diamond, 2 apple, 0 air, 1 emerald, own 2 diamond, 2 apple, 0 air, 2 emerald, "
			+ "delete 2 diamond, 0 air, 0 air, 2 emerald, closed 3 diamond left 2 emerald and 0 leftovers, creative packets 0, refusing 3 diamond, 2 apple, 0 air, 1 emerald]")) {
			throw new AssertionError("Plugin menu: " + got);
		}
	}

	private static void wheel(ClientGameTestContext context, int dir) {
		context.getInput().holdControl();
		context.waitTick();
		context.getInput().scroll(dir);
		context.waitTick();
		context.getInput().releaseControl();
		context.waitTicks(4);
	}

	/** What the server has: the first two slots of the menu, the cursor and your first hotbar slot. */
	private static String pluginMenu(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			var menu = player.containerMenu;
			return s(menu.getSlot(0).getItem()) + ", " + s(menu.getSlot(1).getItem()) + ", " + s(menu.getCarried()) + ", " + s(player.getInventory().getItem(0));
		});
	}

	/** What the server has: the first two chest slots, the cursor, and whether the inventory of checkFullInventory is untouched. */
	private static String serverChest(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			var menu = player.containerMenu;
			boolean ok = true;
			for (int i = 0; i < 36; i++) ok &= s(player.getInventory().getItem(i)).equals((i + 1) + " emerald");
			return s(menu.getSlot(0).getItem()) + ", " + s(menu.getSlot(1).getItem()) + ", " + s(menu.getCarried()) + (ok ? " ok" : " INVENTORY CHANGED");
		});
	}

	/** The three buttons in Creative and in Survival with OP, with and without "Creative only". */
	private static void checkButtonModes(ClientGameTestContext context, TestSingleplayerContext world) {
		String got = "";
		for (String mode : new String[]{"survival", "creative"}) {
			world.getServer().runCommand("gamemode " + mode + " @a");
			context.waitFor(mc -> mc.player.hasInfiniteMaterials() == mode.equals("creative"));
			context.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)));
			context.waitTicks(3);
			for (boolean only : new boolean[]{false, true}) {
				got += context.computeOnClient(mc -> {
					de.cubenation.itemstudio.ModConfig.get().buttonsCreativeOnly = only;
					String shown = " ";
					for (String button : new String[]{"info", "can", "popup"}) {
						try {
							var m = tools(button).getClass().getDeclaredMethod("shown", Minecraft.class);
							m.setAccessible(true);
							shown += (boolean) m.invoke(tools(button), mc) ? "1" : "0";
						} catch (ReflectiveOperationException e) {
							throw new IllegalStateException(e);
						}
					}
					return shown;
				});
			}
			context.runOnClient(mc -> {
				de.cubenation.itemstudio.ModConfig.get().buttonsCreativeOnly = false;
				mc.gui.setScreen(null);
			});
		}
		System.out.println("[slots-test] button modes:" + got);
		if (!got.equals(" 111 000 111 111")) throw new AssertionError("Button modes:" + got);
	}

	/** Moves the mouse onto one of the buttons beside the window. */
	private static void moveOn(ClientGameTestContext context, String button, int dx, int dy) {
		double[] pos = context.computeOnClient(mc -> {
			Object b = tools(button);
			try {
				var x = b.getClass().getDeclaredMethod("x");
				var y = b.getClass().getDeclaredMethod("y");
				x.setAccessible(true);
				y.setAccessible(true);
				return gui(mc, (int) x.invoke(b) + dx, (int) y.invoke(b) + dy);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		});
		context.getInput().setCursorPos(pos[0], pos[1]);
		context.waitTicks(2);
	}

	private static void clickMenu(ClientGameTestContext context, String label) {
		double[] pos = context.computeOnClient(mc -> {
			Object menu = tools("menu");
			var entries = (java.util.List<?>) field(menu, null, "entries");
			for (int i = 0; i < entries.size(); i++) {
				if (((de.cubenation.itemstudio.ui.PopupMenu.Entry) entries.get(i)).label().equals(label)) {
					return gui(mc, (int) field(menu, null, "x") + 10, (int) field(menu, null, "y") + 3 + 13 * (i + 1) + 6);
				}
			}
			throw new AssertionError("No menu entry " + label);
		});
		context.getInput().setCursorPos(pos[0], pos[1]);
		context.waitTicks(2);
		context.getInput().pressMouse(LEFT);
		context.waitTicks(5);
	}

	/** The list of deleted items takes stacks like slots do: swap, put down, one by one, fill up. */
	private static void checkTrashList(ClientGameTestContext context) {
		java.util.List<String> got = new java.util.ArrayList<>();
		got.add(trashList(context));
		hoverInv(context, 9);
		context.getInput().pressMouse(LEFT);       // the real cursor stack: 64 diamonds
		context.waitTicks(5);
		clickTrash(context, 1, LEFT);
		got.add("swap " + trashList(context));
		clickTrash(context, 8, RIGHT);
		got.add("one " + trashList(context));
		clickTrash(context, 0, LEFT);
		got.add("fill " + trashList(context));
		clickTrash(context, 1, LEFT);
		clickTrash(context, 1, LEFT);  // onto the full stack: stays on the cursor
		got.add("full " + trashList(context));
		clickTrash(context, 8, LEFT);
		got.add("down " + trashList(context));
		String report = String.join(" | ", got);
		System.out.println("[slots-test] trash list: " + report);
		String expect = "3 diamond,6 emerald cursor=0 air inv9=64 diamond | swap 3 diamond,64 diamond cursor=6 emerald inv9=0 air"
			+ " | one 1 emerald,3 diamond,64 diamond cursor=5 emerald inv9=0 air | fill 6 emerald,3 diamond,64 diamond cursor=0 air inv9=0 air"
			+ " | full 6 emerald,64 diamond cursor=3 diamond inv9=0 air | down 3 diamond,6 emerald,64 diamond cursor=0 air inv9=0 air";
		if (!report.equals(expect)) throw new AssertionError("Trash list:\n  got    " + report + "\n  wanted " + expect);
	}

	private static Object tools(String name) {
		try {
			var f = de.cubenation.itemstudio.ContainerTools.class.getDeclaredField(name);
			f.setAccessible(true);
			return f.get(null);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void clickTrash(ClientGameTestContext context, int cell, int button) {
		double[] pos = context.computeOnClient(mc -> {
			Object can = tools("can");
			int cols = (int) field(can, null, "cols");
			return gui(mc, (int) field(can, null, "px") + 5 + cell % cols * 18 + 9, (int) field(can, null, "py") + 15 + cell / cols * 18 + 9);
		});
		context.getInput().setCursorPos(pos[0], pos[1]);
		context.waitTicks(2);
		context.getInput().pressMouse(button);
		context.waitTicks(5);
	}

	private static String trashList(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			ItemStack held = (ItemStack) field(field(tools("can"), null, "held"), null, "stack");
			ItemStack real = mc.player.containerMenu.getCarried();
			return de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.stream().map(PreviewInteractionTest::count).collect(java.util.stream.Collectors.joining(","))
				+ " cursor=" + count(held.isEmpty() ? real : held) + " inv9=" + count(mc.player.getInventory().getItem(9));
		});
	}

	private static String count(ItemStack s) {
		return s.getCount() + " " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
	}

	private static final int MIDDLE = 2;
	// SDL modifier bits as in InputWithModifiers: shift 0x3, ctrl 0xC0
	private static final int SHIFT = 3;
	private static final int CTRL = 192;

	/**
	 * Middle click with modifiers at the cursor. The test input does not pass held modifier keys on to mouse events, so
	 * this calls ContainerTools' handler the way Fabric's click hook does.
	 */
	private static void middle(ClientGameTestContext context, int mods) {
		// test ticks are faster than real ones: not a bouncing button
		setStatic(PreviewInteractionTest.class.getClassLoader(), "de.cubenation.itemstudio.ContainerTools", "lastMiddle", 0L);
		context.runOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			double x = mc.mouseHandler.xpos() / scale;
			double y = mc.mouseHandler.ypos() / scale;
			var event = new net.minecraft.client.input.MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(MIDDLE, mods));
			try {
				var m = de.cubenation.itemstudio.ContainerTools.class.getDeclaredMethod("middleClick", net.minecraft.client.Minecraft.class,
					net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class, net.minecraft.client.input.MouseButtonEvent.class);
				m.setAccessible(true);
				if (!(boolean) m.invoke(null, mc, mc.gui.screen(), event)) throw new AssertionError("middle click not handled");
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	private static void withKey(ClientGameTestContext context, int key, Runnable action) {
		context.getInput().holdKey(key);
		context.waitTick();
		action.run();
		context.waitTick();
		context.getInput().releaseKey(key);
	}

	private static String inv(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			var inv = mc.player.getInventory();
			var screen = mc.gui.screen();
			String chest = "-";
			String carried = "0 air";
			if (screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> acs) {
				carried = s(acs.getMenu().getCarried());
				if (acs.getMenu() instanceof net.minecraft.world.inventory.ChestMenu) {
					chest = s(acs.getMenu().getSlot(0).getItem()) + " chest1=" + s(acs.getMenu().getSlot(1).getItem());
				}
			}
			return "inv9=" + s(inv.getItem(9)) + " inv10=" + s(inv.getItem(10)) + " carried=" + carried + " chest0=" + chest
				+ " bin=" + de.cubenation.itemstudio.ui.SlotBoard.DESTROYED.size();
		});
	}

	private static String s(net.minecraft.world.item.ItemStack st) {
		return st.getCount() + " " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
	}

	static void hoverInv(ClientGameTestContext context, int invIdx) {
		hover(context, menu -> {
			for (var slot : menu.slots) {
				if (slot.container instanceof net.minecraft.world.entity.player.Inventory && slot.getContainerSlot() == invIdx) return slot;
			}
			throw new IllegalStateException("no inventory slot " + invIdx);
		});
	}

	static void hoverMenuSlot(ClientGameTestContext context, int index) {
		hover(context, menu -> menu.getSlot(index));
	}

	private static void hover(ClientGameTestContext context,
		java.util.function.Function<net.minecraft.world.inventory.AbstractContainerMenu, net.minecraft.world.inventory.Slot> find) {
		double[] pos = context.computeOnClient(mc -> {
			var acs = (net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) mc.gui.screen();
			var acc = (de.cubenation.itemstudio.mixin.AbstractContainerScreenAccessor) acs;
			var slot = find.apply(acs.getMenu());
			double scale = mc.getWindow().getGuiScale();
			return new double[]{(acc.itemstudio$leftPos() + slot.x + 8) * scale, (acc.itemstudio$topPos() + slot.y + 8) * scale};
		});
		context.getInput().setCursorPos(pos[0], pos[1]);
		context.waitTicks(2);
	}

	private static void hoverTrash(ClientGameTestContext context) {
		moveOn(context, "can", 9, 9);
	}

	/** Clicks the edited slot with the given key. */
	private static void click(ClientGameTestContext context, int key, int button) {
		click(context, "EDIT", key, button);
	}

	private static double[] slotPos(ClientGameTestContext context, String kind, int key) {
		return context.computeOnClient(mc -> {
			Object board = get(mc.gui.screen(), "board");
			for (Object slot : (java.util.List<?>) get(board, "slots")) {
				if ((int) get(slot, "key") == key && get(slot, "kind").toString().equals(kind)) {
					double scale = mc.getWindow().getGuiScale();
					return new double[]{((int) get(slot, "x") + 8) * scale, ((int) get(slot, "y") + 8) * scale};
				}
			}
			throw new IllegalStateException("no slot " + key);
		});
	}

	private static void click(ClientGameTestContext context, String kind, int key, int button) {
		double[] pos = slotPos(context, kind, key);
		context.getInput().setCursorPos(pos[0], pos[1]);
		context.waitTick();
		context.getInput().pressMouse(button);
		context.waitTick();
	}

	private static float yaw(ClientGameTestContext context) {
		return context.computeOnClient(mc -> (float) get(get(mc.gui.screen(), "view"), "yaw"));
	}

	private static void checkMannequinSkin(ClientGameTestContext context) {
		CompoundTag data = new CompoundTag();
		CompoundTag profile = new CompoundTag();
		profile.putString("name", "Notch");
		data.put("profile", profile);
		context.runOnClient(mc -> mc.gui.setScreen(new EntityDataStudioScreen(null, mc.level.registryAccess(),
			EntityTypes.MANNEQUIN, data, t -> { })));
		String result = "no skin after 10 s";
		for (int i = 0; i < 200; i++) {
			context.waitTick();
			String skin = context.computeOnClient(mc -> {
				Object preview = get(mc.gui.screen(), "preview");
				if (!(preview instanceof ClientMannequin m)) return "preview is " + (preview == null ? "null" : preview.getClass().getSimpleName());
				return m.getSkin().body().texturePath().toString();
			});
			if (skin.contains("skins/")) {
				result = "loaded " + skin + " after " + i + " ticks";
				break;
			}
			result = "still " + skin;
		}
		System.out.println("[preview-test] mannequin skin: " + result);
		context.runOnClient(mc -> mc.gui.setScreen(null));
		if (!result.startsWith("loaded")) throw new AssertionError("Mannequin skin was not loaded: " + result);
	}

	static Object get(Object target, String name) {
		try {
			Class<?> c = target.getClass();
			while (c != null) {
				try {
					Field f = c.getDeclaredField(name);
					f.setAccessible(true);
					return f.get(target);
				} catch (NoSuchFieldException e) {
					c = c.getSuperclass();
				}
			}
			throw new IllegalStateException("No field " + name);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}
}
