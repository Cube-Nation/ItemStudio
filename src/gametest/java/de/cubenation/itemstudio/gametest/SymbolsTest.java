package de.cubenation.itemstudio.gametest;

import de.cubenation.itemstudio.ModConfig;
import de.cubenation.itemstudio.ui.RichTextDocument;
import de.cubenation.itemstudio.ui.SymbolPickerScreen;
import de.cubenation.itemstudio.ui.Symbols;
import de.cubenation.itemstudio.ui.TextCapabilities;
import de.cubenation.itemstudio.ui.TextStudioScreen;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Emojis, symbols and emoticons: which ones the mod finds in the font, and that they arrive in the chat and in Text Studio. */
final class SymbolsTest {
	/** The emojis the game's own font has according to the wiki. */
	private static final String EMOJIS = "☀☁☂☃☄☑☔☠☮☯☹☺♀♂♠♣♥♦⚓⚔⚗⚠⚡⛄⛈⛏✉✔❣❤❄🔥🌊🗡🏹🪓🔱🎣🧪✂🍖🪣🔔⏳";

	private SymbolsTest() {
	}

	static void run(ClientGameTestContext context) {
		List<String> problems = new ArrayList<>();
		context.runOnClient(mc -> {
			long start = System.nanoTime();
			List<Symbols.Symbol> all = Symbols.all();
			System.out.println("[symbols] " + all.size() + " found in " + (System.nanoTime() - start) / 1000000 + " ms, " + all.stream().filter(Symbols.Symbol::pixel).count() + " in the pixel font");
			for (var group : Symbols.Group.values()) {
				for (boolean pixel : new boolean[] {true, false}) {
					System.out.println("[symbols] " + group.label + (pixel ? ", pixel: " : ", thin: ") + all.stream().filter(s -> s.group() == group && s.pixel() == pixel).map(Symbols.Symbol::text).collect(Collectors.joining()));
				}
			}
			EMOJIS.codePoints().mapToObj(Character::toString).filter(e -> all.stream().noneMatch(s -> s.text().equals(e) && s.pixel())).forEach(e -> problems.add("not found in the pixel font: " + e));
			if (Symbols.drawable("\uDBFF\uDFFD")) problems.add("a character without a picture counts as drawable");
			try {
				var groups = Class.forName("de.cubenation.itemstudio.ui.Emoticons").getDeclaredField("ALL");
				groups.setAccessible(true);
				int emoticons = 0;
				for (Object group : (List<?>) groups.get(null)) {
					var texts = group.getClass().getDeclaredMethod("texts");
					texts.setAccessible(true);
					for (Object text : (List<?>) texts.invoke(group)) {
						if (!Symbols.drawable((String) text)) problems.add("can't be drawn: " + text);
						if (((String) text).codePoints().anyMatch(c -> Character.getType(c) == Character.NON_SPACING_MARK)) problems.add("marks the game puts beside the letter: " + text);
						emoticons++;
						if (mc.font.width((String) text) > 210) System.out.println("[symbols] wide, " + mc.font.width((String) text) + ": " + text);
					}
				}
				System.out.println("[symbols] " + emoticons + " emoticons");
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			RichTextDocument doc = RichTextDocument.ofMiniMessage("a");
			doc.insertPlainText("🔥");
			doc.moveCursorLeft(false, false);
			expect(problems, "cursor before the emoji", doc.getCursor(), 1);
			doc.moveCursorRight(false, false);
			expect(problems, "cursor behind the emoji", doc.getCursor(), 3);
			doc.backspace();
			expect(problems, "characters after deleting", doc.size(), 1);
			ModConfig.get().recentSymbols = new ArrayList<>();
			mc.gui.setScreen(new ChatScreen("Hello ", false));
		});
		context.waitTicks(5);
		context.takeScreenshot("symbols_chat_button");
		context.runOnClient(mc -> SymbolPickerScreen.openForChat((ChatScreen) mc.gui.screen()));
		context.waitTicks(5);
		context.takeScreenshot("symbols_chat");
		search(context, "sword");
		context.takeScreenshot("symbols_search");
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN);
		context.waitTicks(3);
		context.runOnClient(mc -> {
			if (!(mc.gui.screen() instanceof ChatScreen)) problems.add("Enter doesn't return to the chat: " + mc.gui.screen());
			else expect(problems, "chat line", line(mc.gui.screen()), "Hello ⚔");
			TextStudioScreen studio = new TextStudioScreen(null, "Text 🔥 ", TextCapabilities.FULL, null);
			mc.gui.setScreen(studio);
		});
		context.waitTicks(3);
		context.takeScreenshot("symbols_text_studio");
		context.runOnClient(mc -> {
			set("emoticons", true);
			SymbolPickerScreen.open(mc.gui.screen(), t -> { });
		});
		context.waitTicks(5);
		context.takeScreenshot("symbols_emoticons");
		for (int group : new int[] {2, 15, 19, 20, 22, 23, 24, 25}) {
			context.runOnClient(mc -> {
				((int[]) get("chosen"))[1] = group;
				mc.gui.screen().resize(mc.gui.screen().width, mc.gui.screen().height);
			});
			context.waitTicks(2);
			context.takeScreenshot("symbols_emoticons_" + group);
		}
		context.runOnClient(mc -> {
			set("emoticons", false);
			((int[]) get("chosen"))[0] = 2;
			SymbolPickerScreen.open(null, t -> { });
		});
		context.waitTicks(5);
		context.takeScreenshot("symbols_smileys");
		context.runOnClient(mc -> mc.gui.setScreen(new de.cubenation.itemstudio.ModConfigScreen(null, de.cubenation.itemstudio.ModConfigScreen.TAB_TEXT)));
		context.waitTicks(3);
		context.takeScreenshot("symbols_settings");
		context.runOnClient(mc -> mc.gui.setScreen(null));
		if (!problems.isEmpty()) throw new AssertionError("[symbols] " + problems);
	}

	private static String line(Screen chat) {
		return ((EditBox) chat.children().stream().filter(EditBox.class::isInstance).findFirst().orElseThrow()).getValue();
	}

	private static void search(ClientGameTestContext context, String text) {
		context.runOnClient(mc -> ((EditBox) mc.gui.screen().children().stream().filter(EditBox.class::isInstance).findFirst().orElseThrow()).setValue(text));
		context.waitTicks(3);
	}

	private static void expect(List<String> problems, String what, Object got, Object want) {
		if (!got.equals(want)) problems.add(what + ": " + got + " instead of " + want);
	}

	private static Object get(String name) {
		try {
			var f = SymbolPickerScreen.class.getDeclaredField(name);
			f.setAccessible(true);
			return f.get(null);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void set(String name, Object value) {
		try {
			var f = SymbolPickerScreen.class.getDeclaredField(name);
			f.setAccessible(true);
			f.set(null, value);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}
}
