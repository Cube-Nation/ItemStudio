package de.cubenation.itemstudio.gametest;

import de.cubenation.itemstudio.ui.RichTextDocument;
import de.cubenation.itemstudio.ui.RichTextDocument.DocToken;
import de.cubenation.itemstudio.ui.RichTextDocument.TokenStyle;
import de.cubenation.itemstudio.ui.TextCapabilities;
import de.cubenation.itemstudio.ui.TextStudioScreen;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Text Studio: what every output format writes is imported again and must be the same text. First each element and event on
 * its own, then random texts of all of them. The formats with & and § codes only hold colors and decorations.
 */
final class TextFormatsTest {
	private static final int TELLRAW = 0, TITLE = 1, JSON = 2, SNBT = 3, MINI = 4, AMPERSAND = 5, SECTION = 6;
	private static final String[] NAMES = {"tellraw", "title", "json", "snbt", "minimessage", "ampersand", "section"};
	private static final int RANDOM_TEXTS = 1500;
	private static final int[] CHAT_COLORS = {0x000000, 0xAA0000, 0xFFAA00, 0x5555FF, 0xFFFFFF};

	private static final Map<String, Integer> problems = new LinkedHashMap<>();
	private static int compared;

	private TextFormatsTest() {
	}

	static void run(ClientGameTestContext context, net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext world) {
		problems.clear();
		compared = 0;
		context.runOnClient(mc -> {
			TextStudioScreen screen = new TextStudioScreen(null, "x", TextCapabilities.FULL, null);
			mc.gui.setScreen(screen);
			for (TokenStyle style : styles()) {
				all(screen, mc, "style " + style, List.of(ch('a', TokenStyle.DEFAULT), ch('b', style), ch('c', style), ch('d', TokenStyle.DEFAULT)));
			}
			for (DocToken object : objects(TokenStyle.DEFAULT)) all(screen, mc, "object " + object.kind, List.of(ch('a', TokenStyle.DEFAULT), object, ch('b', TokenStyle.DEFAULT)));
			for (DocToken head : List.of(DocToken.ofHead("", true, SKIN, null), DocToken.ofHead("Notch", false, SKIN, null), DocToken.ofHead("f7c77d99-9f15-4a66-a87d-c4a51ef30d19", true, SKIN, null))) {
				all(screen, mc, "own skin of " + head.keybind, List.of(ch('a', TokenStyle.DEFAULT), head, ch('b', TokenStyle.DEFAULT)));
				// the pages of a book and templates are kept as MiniMessage
				RichTextDocument doc = RichTextDocument.ofMiniMessage("");
				doc.tokens().add(head);
				check("kept", "own skin of " + head.keybind, doc.toMiniMessage(), List.of(head), RichTextDocument.ofMiniMessage(doc.toMiniMessage()).tokens());
			}
			for (String text : TEXTS) all(screen, mc, "text " + text, chars(text, TokenStyle.DEFAULT));
			gradient(screen, mc);
			exotic(screen, mc);
			Random random = new Random(7);
			for (int i = 0; i < RANDOM_TEXTS; i++) all(screen, mc, "random", randomText(random));
			foreign();
			pictures();
			try {
				java.nio.file.Files.write(mc.gameDirectory.toPath().resolve("minimessage-exports.txt"), exported);
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
			opened();
			mc.gui.setScreen(null);
		});
		events(context);
		filledIn(context, world);
		popovers(context);
		System.out.println("[text-formats] " + compared + " exports imported again, " + problems.size() + " kinds of problems");
		if (!problems.isEmpty()) {
			problems.forEach((what, count) -> System.out.println("[text-formats] " + count + "x " + what));
			throw new AssertionError("[text-formats] " + problems.size() + " kinds of problems, see the log");
		}
	}

	private static final List<String> TEXTS = List.of("plain", " spaces around ", "two\nlines", "quotes \" and '", "'single'", "\"double\"", "back\\slash", "two \\\\ of them", "ends with \\",
		"\\<b>", "I <3 you", "a < b > c", "<b>not bold</b>", "[Shop]", "[Shop] Steve", "{braces}", "[]", "{}", "50% & more", "ä ß ✎ ★ 日本", "emoji 😀 end", "/tellraw it", "https://example.com/a?b=c&d=e", "{\"text\":1}", "%s {0}", "#FF0000", ":");

	// ---------------------------------------------------------------- samples

	private static DocToken ch(char c, TokenStyle style) {
		return DocToken.ofChar(c, style);
	}

	private static List<DocToken> chars(String text, TokenStyle style) {
		List<DocToken> out = new ArrayList<>();
		for (char c : text.toCharArray()) out.add(ch(c, style));
		return out;
	}

	private static List<TokenStyle> styles() {
		TokenStyle d = TokenStyle.DEFAULT;
		List<TokenStyle> out = new ArrayList<>(List.of(d.withBold(true), d.withItalic(true), d.withNoItalic(true), d.withUnderlined(true), d.withStrikethrough(true),
			d.withObfuscated(true), d.withFontId("minecraft:alt"), d.withColorRgb(0x123456), d.withShadow("none", ""), d.withShadow("custom", "#80123456"),
			d.withShadow("custom", "#FFABCDEF"), d.withInsertion("it's \\ <b>\"x\"</b>")));
		for (int c : CHAT_COLORS) out.add(d.withColorRgb(c));
		for (String text : List.of("plain", "<red>It's</red> \\<b> 'x' \"y\" \\\\ z", "a\nb", "<hover:show_text:'it\\'s'>nested</hover>")) out.add(d.withHover("text", text));
		for (String item : List.of("minecraft:diamond", "minecraft:diamond 5", "minecraft:diamond_sword[minecraft:custom_name={text:\"It's \\\"x\\\"\",color:\"red\"},minecraft:enchantments={\"minecraft:sharpness\":5}]",
			"minecraft:apple[minecraft:max_stack_size=16] 3")) {
			out.add(d.withHover("item", item));
		}
		out.add(d.withHover("entity", "minecraft:zombie|f7c77d99-9f15-4a66-a87d-c4a51ef30d19|"));
		out.add(d.withHover("entity", "minecraft:player|f7c77d99-9f15-4a66-a87d-c4a51ef30d19|<red>It's</red> me"));
		String[][] clicks = {{"run_command", "/say it's \"<b>\" \\ :x"}, {"suggest_command", "/msg Steve "}, {"copy_to_clipboard", "a:b\n'c'"}, {"open_url", "https://example.com/a?b=c&d=e"},
			{"change_page", "2"}, {"show_dialog", "minecraft:server_links"}, {"custom", "my:menu"}, {"custom", "my:menu|{a:\"it's\",b:[1,2]}"}};
		for (String[] c : clicks) out.add(d.withClick(c[0], c[1]));
		return out;
	}

	private static List<DocToken> objects(TokenStyle s) {
		return List.of(DocToken.ofSprite("<sprite:item/diamond>", s), DocToken.ofSprite("<sprite:block/stone>", s), DocToken.ofSprite("<sprite:minecraft:gui:icon/checkmark>", s),
			DocToken.ofKeybind("key.jump", s), DocToken.ofScore("@s", "kills", s), DocToken.ofScore("@e[type=minecraft:pig,limit=1]", "a.b-c", s),
			DocToken.ofSelector("@p", s), DocToken.ofSelector("@e[type=minecraft:pig,name=\"it's\"]", s), DocToken.ofTranslatable("item.minecraft.diamond", s),
			DocToken.ofTranslatable("Hi: %s <b>", "it's a fallback", List.of("<red>it's</red>", "b\\<"), s), DocToken.ofHead("Notch", true, s),
			DocToken.ofSelector("@a", "<gold> & ", s), DocToken.ofHead("", true, "minecraft:entity/player/wide/steve", s),
			DocToken.ofHead("f7c77d99-9f15-4a66-a87d-c4a51ef30d19", false, s));
	}

	/** A skin of a head database. */
	private static final String SKIN = base64("{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/1a4af718455d4aab528e7a61f86fa25e6a369d1768dcb13f7df319a713eb810b\"}}}");

	private static List<DocToken> randomText(Random r) {
		String alphabet = "abc  <>/\\'\"&§:{}[]#!1\nß✎";
		List<TokenStyle> styles = styles();
		List<DocToken> out = new ArrayList<>();
		int parts = 1 + r.nextInt(6);
		for (int p = 0; p < parts; p++) {
			TokenStyle s = TokenStyle.DEFAULT;
			for (int k = r.nextInt(4); k > 0; k--) s = mix(s, styles.get(r.nextInt(styles.size())));
			if (r.nextInt(5) == 0) {
				List<DocToken> objects = objects(s);
				out.add(objects.get(r.nextInt(objects.size())));
				continue;
			}
			for (int n = 1 + r.nextInt(6); n > 0; n--) {
				if (r.nextInt(12) == 0) out.addAll(chars("😀", s));
				else out.add(ch(alphabet.charAt(r.nextInt(alphabet.length())), s));
			}
		}
		return out;
	}

	/** {@code a} with everything that {@code b} sets. */
	private static TokenStyle mix(TokenStyle a, TokenStyle b) {
		if (b.bold()) a = a.withBold(true);
		if (b.italic()) a = a.withItalic(true).withNoItalic(false);
		if (b.noItalic() && !a.italic()) a = a.withNoItalic(true);
		if (b.underlined()) a = a.withUnderlined(true);
		if (b.strikethrough()) a = a.withStrikethrough(true);
		if (b.obfuscated()) a = a.withObfuscated(true);
		if (!b.fontId().equals("minecraft:default")) a = a.withFontId(b.fontId());
		if (b.colorRgb() != null) a = a.withColorRgb(b.colorRgb());
		if (!b.shadowMode().equals("default")) a = a.withShadow(b.shadowMode(), b.shadowHex());
		if (b.hasHover()) a = a.withHover(b.hoverMode(), b.hoverText());
		if (b.hasClick()) a = a.withClick(b.clickAction(), b.clickValue());
		if (b.hasInsertion()) a = a.withInsertion(b.insertion());
		return a;
	}

	// ---------------------------------------------------------------- round trips

	private static void all(TextStudioScreen screen, Minecraft mc, String what, List<DocToken> tokens) {
		RichTextDocument doc = RichTextDocument.ofMiniMessage("");
		tokens.forEach(t -> doc.tokens().add(t.copy()));
		for (int format = 0; format < NAMES.length; format++) {
			String out = export(screen, doc, format);
			List<DocToken> want = doc.tokens();
			if (format >= AMPERSAND) {
				want = codesOnly(want, format == SECTION);
				if (want == null) continue;
			}
			RichTextDocument back = RichTextDocument.ofMiniMessage("");
			// MiniMessage has no dialogs and no skin values
			if (format == MINI && tokens.stream().anyMatch(t -> t.style.clickAction().equals("show_dialog") || t.skin.equals(SKIN))) continue;
			if (format == MINI) {
				exported.add(base64(out) + "\t" + base64(de.cubenation.itemstudio.ComponentCodecHelper.encodeToCompactJson(
					net.minecraft.core.component.DataComponents.CUSTOM_NAME, doc.toComponent(), mc.level.registryAccess())));
				check(NAMES[format] + " opened", what, out, want, RichTextDocument.ofMiniMessage(out).tokens());
				// without a tag, or in quotes, a text can't be told from the other formats
				if (!out.contains("<") || !out.contains(">") || "\"'{[/".indexOf(out.strip().isEmpty() ? '/' : out.strip().charAt(0)) >= 0) continue;
			}
			back.importFromClipboard(out);
			if (format >= MINI) want = withoutEnd(want);
			check(NAMES[format], what, out, want, format >= MINI ? withoutEnd(back.tokens()) : back.tokens());
		}
	}

	/** MiniMessage and the JSON it must stand for, in a file: for a comparison with the library that servers use. */
	private static final List<String> exported = new ArrayList<>();

	private static String base64(String s) {
		return java.util.Base64.getEncoder().encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	private static String export(TextStudioScreen screen, RichTextDocument doc, int format) {
		try {
			var docField = TextStudioScreen.class.getDeclaredField("doc");
			docField.setAccessible(true);
			docField.set(screen, doc);
			var formatField = TextStudioScreen.class.getDeclaredField("exportFormatIdx");
			formatField.setAccessible(true);
			formatField.set(screen, format);
			var export = TextStudioScreen.class.getDeclaredMethod("computeCurrentExportString");
			export.setAccessible(true);
			return (String) export.invoke(screen);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** What remains of a text in codes; null if it can't be told apart from codes, tags or commands. */
	private static List<DocToken> codesOnly(List<DocToken> tokens, boolean chatColors) {
		List<DocToken> out = new ArrayList<>();
		StringBuilder text = new StringBuilder();
		for (DocToken t : tokens) {
			if (t.kind != DocToken.Kind.CHAR || "&§<>\\\"'{[/".indexOf(t.ch) >= 0) return null;
			text.append(t.ch);
			TokenStyle s = t.style, d = TokenStyle.DEFAULT.withBold(s.bold()).withItalic(s.italic()).withUnderlined(s.underlined()).withStrikethrough(s.strikethrough()).withObfuscated(s.obfuscated());
			Integer c = s.colorRgb();
			if (c != null && chatColors && RichTextDocument.exactLegacyColor(c) == null) return null;
			out.add(ch(t.ch, c == null ? d : d.withColorRgb(c)));
		}
		return text.toString().isBlank() ? null : out;
	}

	/** An import drops line breaks at the end. */
	private static List<DocToken> withoutEnd(List<DocToken> tokens) {
		int end = tokens.size();
		while (end > 0 && tokens.get(end - 1).kind == DocToken.Kind.CHAR && tokens.get(end - 1).ch == '\n') end--;
		return tokens.subList(0, end);
	}

	private static void check(String format, String what, String out, List<DocToken> want, List<DocToken> got) {
		compared++;
		String diff = difference(want, got);
		if (diff == null) return;
		String key = format + ", " + (what.equals("random") ? "random: " + diff.replaceAll("^token \\d+ of \\d+", "token") : what + ": " + diff);
		if (problems.size() < 60 || problems.containsKey(key)) problems.merge(key.length() > 400 ? key.substring(0, 400) : key, 1, Integer::sum);
		if (problems.size() < 20) System.out.println("[text-formats] " + format + " wrote " + out);
	}

	private static String difference(List<DocToken> want, List<DocToken> got) {
		for (int i = 0; i < Math.min(want.size(), got.size()); i++) {
			DocToken a = want.get(i), b = got.get(i);
			Component x = a.toSingleComponent(Style.EMPTY), y = b.toSingleComponent(Style.EMPTY);
			if (a.kind != b.kind || !x.equals(y)) return "token " + i + " of " + want.size() + ": " + x + " became " + y;
			Style s = a.style.toVanillaStyle(), t = b.style.toVanillaStyle();
			if (a.kind == DocToken.Kind.CHAR && (a.ch == ' ' || a.ch == '\n') && !a.style.underlined() && !a.style.strikethrough()) {
				// the color of a space can't be seen, exports choose the one that is written shortest
				s = visibleOnSpace(s);
				t = visibleOnSpace(t);
			}
			// a gradient may be off by a little, it is written with as few colors as possible
			if (!s.withColor((TextColor) null).equals(t.withColor((TextColor) null)) || !near(s.getColor(), t.getColor())) return "token " + i + " of " + want.size() + ": " + s + " became " + t;
		}
		return want.size() == got.size() ? null : want.size() + " tokens became " + got.size();
	}

	private static Style visibleOnSpace(Style s) {
		return s.withColor((TextColor) null).withItalic(null).withObfuscated(null).applyTo(Style.EMPTY.withShadowColor(0)).withShadowColor(0);
	}

	private static boolean near(TextColor a, TextColor b) {
		if (a == null || b == null) return a == b;
		for (int shift = 0; shift <= 16; shift += 8) if (Math.abs((a.getValue() >> shift & 255) - (b.getValue() >> shift & 255)) > 2) return false;
		return true;
	}

	private static void gradient(TextStudioScreen screen, Minecraft mc) {
		for (String text : List.of("A longer gradient text", "with 😀 emoji 😀", "two\nlines")) {
			for (boolean oklab : new boolean[] {false, true}) {
				for (boolean shadow : new boolean[] {false, true}) {
					RichTextDocument doc = RichTextDocument.ofMiniMessage(text);
					doc.selectAll();
					if (shadow) doc.applyShadowGradientToSelection(new int[] {0xFF0000, 0x00FF00, 0x0000FF}, false, oklab);
					else doc.applyGradientToSelection(new int[] {0xFF0000, 0x00FF00, 0x0000FF}, false, oklab);
					all(screen, mc, "gradient " + text, doc.tokens());
				}
			}
		}
	}

	/** Sprites and heads keep their own colors: coloring text leaves them alone, and typing after one goes on in the color of the text. */
	private static void pictures() {
		RichTextDocument doc = RichTextDocument.ofMiniMessage("<red>ab");
		doc.setCursor(1, false);
		doc.insertSprite("<sprite:item/diamond>", 0xFFFFFF);
		picture("inserted in red text", doc, "<red>a<white><sprite:items:item/diamond></white>b");
		doc.setCursor(2, false);
		doc.insertChar('x');
		picture("typed after it", doc, "<red>a<white><sprite:items:item/diamond></white>xb");
		doc.selectAll();
		doc.applyColor(0x5555FF);
		picture("text colored", doc, "<blue>a<white><sprite:items:item/diamond></white>xb");
		doc.clearFormatting(0xFFFFFF);
		picture("formatting cleared", doc, "a<white><sprite:items:item/diamond></white>xb");
		doc.selectRange(1, 2);
		if (!doc.onlyPicturesSelected()) problems.merge("picture: not recognized as the only thing selected", 1, Integer::sum);
		doc.applyColor(0x5555FF);
		String shown = RichTextDocument.withPlaceholders(RichTextDocument.ofMiniMessage("a<score:@s:kills>b<sel:@s>c<tr:%s:'<sel:@e[type=pig]>'>").toComponent()).getString();
		String self = Minecraft.getInstance().player.getScoreboardName();
		if (!shown.equals("a[kills]b" + self + "c[@e[type=pig]]")) problems.merge("placeholders: " + shown, 1, Integer::sum);
		picture("tinted", doc, "a<blue><sprite:items:item/diamond></blue>xb");
	}

	private static void picture(String what, RichTextDocument got, String want) {
		check("picture", what, got.toMiniMessage(), RichTextDocument.ofMiniMessage(want).tokens(), got.tokens());
	}

	/** Texts as people write them, and some nobody would: how long every format is, next to what the game itself would write. */
	private static void exotic(TextStudioScreen screen, Minecraft mc) {
		String[][] samples = {
			{"word", "Hi"}, {"red", "<red>Hi"}, {"two words", "<red>Red</red> <blue>Blue</blue>"}, {"same color", "<red>one</red> <red>two</red> <red>three</red>"},
			{"prefix", "<dark_gray>[<gold><b>Shop</b></gold>]</dark_gray> <gray>Welcome, <white>Steve</white>!</gray>"},
			{"button", "<click:run_command:'/spawn'><hover:show_text:'<gray>Teleport to spawn'><green>[Spawn]</green></hover></click>"},
			{"crossing", "aa<b>bb<i>cc</i></b><i>dd<u>ee</u></i><u>ff</u>gg"}, {"nested", "<red>a<blue>b<green>c</green>b</blue>a</red>x"},
			{"bold islands", "<b>a</b>b<b>c</b>d<b>e</b>"}, {"checkerboard", "<red>a<blue>b<red>c<blue>d<red>e<blue>f"},
			{"gradient", "<gradient:red:blue>A gradient over text</gradient>"}, {"bold in gradient", "<gradient:#FF0000:#00FFFF>Some <b>bold</b> in the middle</gradient> end"},
			{"gradient in bold", "<b>x<gradient:gold:aqua>gradient</gradient>y</b>z"}, {"gradient crossing", "<gradient:gold:aqua>aaaa<u>bbbb</u></gradient><u>cccc</u>"},
			{"two gradients", "<gradient:red:gold>first one</gradient> <gradient:aqua:blue>second one</gradient>"}, {"rainbow", "<rainbow>All the colors of it</rainbow>"}, {"trans", "<pride:trans>Trans rights</pride>"},
			{"pride 😀", "<pride>😀 pride 😀 flag</pride>"}, {"reversed rainbow", "<rainbow:!3>All the colors</rainbow>"}, {"gradient phase", "<gradient:red:blue:0.3>Shifted gradient</gradient>"},
			{"sprites", "<sprite:items:item/diamond><sprite:block/stone> <sprite:gui:icon/checkmark> x<head:Notch>"}, {"divider", "<dark_gray><st>                    </st></dark_gray>"},
			{"sword", "<hover:show_item:diamond_sword:1:enchantments:'{sharpness:5}':custom_name:'{text:\"It\\'s\",color:red}'><aqua>[Sword]</aqua></hover>"},
			{"zombie", "<hover:show_entity:zombie:f7c77d99-9f15-4a66-a87d-c4a51ef30d19:'<red>It'>a zombie</hover>"}, {"quotes", "He said \"it's <b>\\'fine\\'</b>\" \\\\o/"},
			{"hover in hover", "<hover:show_text:'<hover:show_text:\\'<red>deep\\'>inner'>outer</hover>"}, {"everything", "<b><i><u><st><obf><red><shadow:blue:1><font:alt><insert:x>all</insert></font></shadow></red></obf></st></u></i></b>"},
			{"not italic", "<!i>a</!i> b <!i>c"}, {"score", "<gray>Kills: <yellow><score:@s:kills></yellow> by <sel:@a[distance=..5]>"}, {"translation", "<tr:commands.give.success.single:'<red>1':x:y> <tr_or:no.key:'it\\'s not there'>"},
			{"slash", "a/b <click:open_url:'https://example.com/'>link</click>"}, {"words that are values", "true"}, {"null", "null"}, {"number", "42"}, {"minus", "-5b"}, {"uuid", "f7c77d99-9f15"}, {"array", "[I;1,2]"}, {"empty tag", "<>"},
			{"closing tag", "a\\</b>c"}, {"many lines", "<gold>1</gold>\n<gold>2</gold>\n\n<gold>3</gold>"},
		};
		for (String[] s : samples) {
			List<DocToken> tokens = new ArrayList<>(RichTextDocument.ofMiniMessage(s[1]).tokens());
			all(screen, mc, s[0], tokens);
			RichTextDocument doc = RichTextDocument.ofMiniMessage(s[1]);
			StringBuilder line = new StringBuilder("[text-lengths] " + s[0] + ":");
			for (int f : new int[] {TELLRAW, JSON, SNBT, MINI, AMPERSAND}) {
				String out = export(screen, doc, f);
				line.append("\n\t").append(out.length()).append('\t').append(out.replace("\n", "⏎"));
			}
			int before = de.cubenation.itemstudio.ComponentCodecHelper.encodeToCompactJson(net.minecraft.core.component.DataComponents.CUSTOM_NAME, doc.toComponent(), mc.level.registryAccess()).length();
			System.out.println(line.append("\n\tgame's JSON ").append(before));
		}
		// a gradient blended in OKLab, written with just its colors
		for (int[] colors : new int[][] {{0xFF5555, 0x5555FF}, {0xFF0000, 0x00FF00, 0x0000FF}, {0x123456, 0xFEDCBA, 0x00FFCC, 0xFFAA00}}) {
			RichTextDocument doc = RichTextDocument.ofMiniMessage("A gradient that is\nlong enough");
			doc.selectAll();
			doc.applyGradientToSelection(colors, false, true);
			var config = de.cubenation.itemstudio.ModConfig.get();
			String exact = export(screen, doc, MINI);
			config.shortGradients = true;
			String small = export(screen, doc, MINI);
			config.shortGradients = false;
			System.out.println("[text-lengths] OKLab exact " + exact.length() + ", short " + small.length() + ": " + small.replace("\n", "⏎"));
			if (small.split(">")[0].split(":").length != colors.length + 1) problems.merge("short gradient of " + colors.length + " colors: " + small, 1, Integer::sum);
		}
		// long texts: how long looking for the shortest takes
		Random random = new Random(3);
		List<DocToken> longText = new ArrayList<>();
		while (longText.size() < 1500) longText.addAll(randomText(random));
		for (int f = 0; f < NAMES.length; f++) {
			RichTextDocument doc = RichTextDocument.ofMiniMessage("");
			doc.tokens().addAll(longText);
			long start = System.nanoTime();
			int length = export(screen, doc, f).length();
			System.out.println("[text-lengths] 1500 random characters as " + NAMES[f] + ": " + length + " in " + (System.nanoTime() - start) / 1000000 + " ms");
		}
	}

	// ---------------------------------------------------------------- editing an event

	/** An existing click event is edited as a whole, page 0 is refused, and what was typed isn't lost without a question. */
	private static void events(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			TextStudioScreen screen = new TextStudioScreen(null, "Kitty<click:change_page:2>yy yy</click>yy", TextCapabilities.FULL, null);
			mc.gui.setScreen(screen);
			call(screen, "openTokenContextMenu", new Class<?>[] {int.class, int.class, int.class}, 6, 50, 50);
			expect("right-click selects", selection(screen), "5-10");
			((RichTextDocument) get(screen, "doc")).setCursor(7, false);
			for (var child : screen.children()) {
				if (child instanceof net.minecraft.client.gui.components.AbstractWidget w && w.getMessage().getString().startsWith("Click")) {
					w.onClick(new net.minecraft.client.input.MouseButtonEvent(w.getX() + 2, w.getY() + 2, new net.minecraft.client.input.MouseButtonInfo(1, 0)), false);
					break;
				}
			}
			expect("button selects", selection(screen), "5-10");
			expect("value", String.valueOf(get(screen, "draftClickValue")), "2");
			call(screen, "cancelPopover", new Class<?>[0]);
			expect("closes unchanged", String.valueOf(get(screen, "activePopover")), "NONE");
			call(screen, "openTokenContextMenu", new Class<?>[] {int.class, int.class, int.class}, 6, 50, 50);
			call(screen, "editEventAtCursor", new Class<?>[] {get(screen, "activePopover").getClass()}, enumValue(get(screen, "activePopover"), "CLICK"));
			set(screen, "draftClickValue", "0");
			call(screen, "applyClick", new Class<?>[0]);
			expect("page 0 stays open", String.valueOf(get(screen, "activePopover")), "CLICK");
			call(screen, "cancelPopover", new Class<?>[0]);
			expect("asks first", String.valueOf(get(screen, "activePopover")), "CLICK");
		});
		context.waitTicks(3);
		context.takeScreenshot("text_click_popover");
		context.runOnClient(mc -> {
			TextStudioScreen screen = (TextStudioScreen) mc.gui.screen();
			call(screen, "cancelPopover", new Class<?>[0]);
			expect("then closes", String.valueOf(get(screen, "activePopover")), "NONE");
			mc.gui.setScreen(null);
		});
	}

	/** The server names all objectives, and fills in scores and selectors of a book. */
	private static void filledIn(ClientGameTestContext context, net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext world) {
		for (String command : List.of("scoreboard objectives add hidden_one dummy", "scoreboard objectives add shown_one dummy", "scoreboard objectives setdisplay sidebar shown_one",
			"scoreboard players set @a hidden_one 7", "scoreboard players set @a shown_one 5")) world.getServer().runCommand(command);
		context.waitTicks(10);
		var found = new java.util.concurrent.atomic.AtomicReference<String>();
		context.runOnClient(mc -> {
			try {
				var m = Class.forName("de.cubenation.itemstudio.ui.ScoreChoices").getDeclaredMethod("objectives", java.util.function.Consumer.class);
				m.setAccessible(true);
				m.invoke(null, (java.util.function.Consumer<List<de.cubenation.itemstudio.editor.RegistrySearchList.Entry>>) list ->
					found.set(String.join(", ", list.stream().map(e -> e.displayName()).toList())));
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		});
		context.waitFor(mc -> found.get() != null);
		expect("objectives", found.get(), "hidden_one, shown_one  —  you: 5");
		String self = context.computeOnClient(mc -> mc.player.getScoreboardName());
		Component page = context.computeOnClient(mc -> RichTextDocument.ofMiniMessage("<score:@s:hidden_one> <sel:@p>").toComponent());
		for (boolean resolved : new boolean[] {false, true}) {
			String text = world.getServer().computeOnServer(server -> {
				var player = server.getPlayerList().getPlayers().getFirst();
				var book = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WRITTEN_BOOK);
				book.set(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT, new net.minecraft.world.item.component.WrittenBookContent(
					net.minecraft.server.network.Filterable.passThrough("t"), "a", 0, List.of(net.minecraft.server.network.Filterable.passThrough(page)), resolved));
				net.minecraft.world.item.component.WrittenBookContent.resolveForItem(book,
					net.minecraft.network.chat.ResolutionContext.create(player.createCommandSourceStack()), server.registryAccess());
				return book.get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT).pages().getFirst().raw().getString();
			});
			expect("book, resolved " + resolved, text, resolved ? " @p" : "7 " + self);
		}
	}

	/** Pictures of the popovers that insert something, in the smallest window. */
	private static void popovers(ClientGameTestContext context) {
		for (String kind : List.of("Score", "Selector", "Translation", "Head")) {
			context.runOnClient(mc -> {
				TextStudioScreen screen = new TextStudioScreen(null, "Some text", TextCapabilities.FULL, null);
				mc.gui.setScreen(screen);
				if (kind.equals("Score")) set(screen, "draftScoreObj", "shown_one");
				if (kind.equals("Translation")) set(screen, "draftTransKey", "commands.give.success.single");
				if (kind.equals("Head")) set(screen, "draftHeadSkin", SKIN);
				call(screen, "open" + kind + "Popover", new Class<?>[] {int.class}, -1);
			});
			context.waitTicks(kind.equals("Head") ? 80 : 5);
			context.takeScreenshot("text_insert_" + kind.toLowerCase(java.util.Locale.ROOT));
		}
		// every inserted thing can be edited, and what was changed isn't lost without a question
		context.runOnClient(mc -> {
			for (DocToken token : objects(TokenStyle.DEFAULT)) {
				if (token.kind == DocToken.Kind.SPRITE) continue;
				TextStudioScreen screen = new TextStudioScreen(null, "", TextCapabilities.FULL, null);
				mc.gui.setScreen(screen);
				RichTextDocument doc = (RichTextDocument) get(screen, "doc");
				doc.tokens().clear();
				doc.tokens().add(token.copy());
				call(screen, "editInsert", new Class<?>[] {int.class}, 0);
				String kind = String.valueOf(get(screen, "activePopover"));
				expect("edits " + token.kind, kind, token.kind.toString());
				String field = switch (token.kind) {
					case KEYBIND -> "draftKeybind";
					case SCORE -> "draftScoreObj";
					case SELECTOR -> "draftSeparator";
					case TRANSLATABLE -> "draftTransFallback";
					default -> "draftHeadPlayer";
				};
				Object before = get(screen, field);
				set(screen, field, "changed");
				call(screen, "cancelPopover", new Class<?>[0]);
				expect("asks first, " + token.kind, String.valueOf(get(screen, "activePopover")), kind);
				set(screen, field, before);
				call(screen, "cancelPopover", new Class<?>[0]);
				expect("closes, " + token.kind, String.valueOf(get(screen, "activePopover")), "NONE");
			}
		});
		context.runOnClient(mc -> mc.gui.setScreen(null));
	}

	private static String selection(TextStudioScreen screen) {
		RichTextDocument doc = (RichTextDocument) get(screen, "doc");
		return doc.getSelectionStart() + "-" + doc.getSelectionEnd();
	}

	private static void expect(String what, String got, String want) {
		if (!got.equals(want)) problems.merge("events, " + what + ": " + got + " instead of " + want, 1, Integer::sum);
	}

	private static Object enumValue(Object sample, String name) {
		for (Object o : sample.getClass().getEnumConstants()) if (o.toString().equals(name)) return o;
		throw new IllegalStateException(name);
	}

	private static Object get(Object target, String field) {
		try {
			var f = TextStudioScreen.class.getDeclaredField(field);
			f.setAccessible(true);
			return f.get(target);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void set(Object target, String field, Object value) {
		try {
			var f = TextStudioScreen.class.getDeclaredField(field);
			f.setAccessible(true);
			f.set(target, value);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void call(Object target, String name, Class<?>[] types, Object... args) {
		try {
			var m = TextStudioScreen.class.getDeclaredMethod(name, types);
			m.setAccessible(true);
			m.invoke(target, args);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	// ---------------------------------------------------------------- texts from elsewhere

	/** Written by people and plugins, compared with what they mean in our own writing. */
	private static void foreign() {
		String[][] samples = {
			{"{\"text\":\"a\",\"bold\":true}", "<b>a</b>"}, {"{text:'a',bold:1b}", "<b>a</b>"}, {"[\"\",{\"text\":\"a\",\"color\":\"red\"},\"b\"]", "<red>a</red>b"},
			{"/tellraw @a {\"text\":\"a\"}", "a"}, {"/minecraft:tellraw Steve [{text:\"a\"},{text:\"b\",italic:true}]", "a<i>b</i>"}, {"/title @a actionbar \"a\"", "a"},
			{"/title @a subtitle {text:a}", "a"}, {"[Shop]", "[Shop]"}, {"&aHi &lthere", "<green>Hi <b>there"}, {"§cHi§r x", "<red>Hi</red> x"}, {"&#12ab34Hi", "<#12AB34>Hi"},
			{"&x&1&2&a&b&3&4Hi", "<#12AB34>Hi"}, {"<red>a<br/>b<newline>c", "<red>a\nb\nc"}, {"<key:key.jump/><b>x", "<key:key.jump><b>x"}, {"<sel:@e[type=minecraft:pig]>", "<selector:'@e[type=minecraft:pig]'>"},
			{"<score:Steve:kills/>", "<score:Steve:kills>"}, {"<shadow:#FF000080>a", "<shadow:#FF0000:0.502>a"}, {"<b>a</bold>b", "<b>a</b>b"}, {"<#FF5555>a</color>b", "<red>a</red>b"}, {"<b><red>a</b>b", "<b><red>a</red></b>b"}, {"a</b>c", "a\\</b>c"},
			{"<transition:red:blue:0>a", "<red>a"}, {"<dark_grey>a", "<dark_gray>a"}, {"<red>a<reset>b</reset>", "<red>a</red>b"}, {"<hover:show_text:\"it's\">a", "<hover:show_text:'it\\'s'>a"}, {"<insert:'a\\b'>a", "<insert:'a\\\\b'>a"}, {"<!shadow>a", "<shadow:#00000000>a"}, {"<shadow:red>a", "<shadow:#FF555540>a"},
			{"<hover:show_item:diamond_sword:1:enchantments:'{sharpness:3}'>a", "<hover:show_item:'minecraft:diamond_sword[enchantments={sharpness:3}]'>a"},
			{"<hover:show_item:minecraft:diamond:5>a", "<hover:show_item:'diamond 5'>a"}, {"<sprite:blocks:block/stone>", "<sprite:block/stone>"}, {"<sprite:\"minecraft:items\":item/porkchop>", "<sprite:item/porkchop>"},
			{"<click:open_url:https://example.com/a>a</click> b", "<click:open_url:'https://example.com/a'>a</click> b"}, {"a\r\nb\r\n", "a\nb"},
		};
		for (String[] s : samples) {
			RichTextDocument got = RichTextDocument.ofMiniMessage("");
			got.importFromClipboard(s[0]);
			check("import", s[0], s[0], RichTextDocument.ofMiniMessage(s[1]).tokens(), got.tokens());
		}
		// what no game accepts is no event
		for (String bad : List.of("<click:change_page:0>a", "<click:open_url:example.com>a")) {
			for (DocToken t : RichTextDocument.ofMiniMessage(bad).tokens()) if (t.style.hasClick()) problems.merge("accepted: " + bad, 1, Integer::sum);
		}
	}

	/** An existing text is shown as it is, nothing in it is taken for another format. */
	private static void opened() {
		for (String text : TEXTS) {
			TextStudioScreen screen = new TextStudioScreen(null, RichTextDocument.itemComponentToMiniMessage(Component.literal(text)), TextCapabilities.FULL, c -> { });
			try {
				var field = TextStudioScreen.class.getDeclaredField("doc");
				field.setAccessible(true);
				check("open", text, text, chars(text, TokenStyle.DEFAULT), ((RichTextDocument) field.get(screen)).tokens());
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}
	}
}
