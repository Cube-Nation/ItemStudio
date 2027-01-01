package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.font.GlyphProvider;
import de.cubenation.itemstudio.mixin.FontManagerAccessor;
import de.cubenation.itemstudio.mixin.FontSetAccessor;
import de.cubenation.itemstudio.mixin.MinecraftFontAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.providers.UnihexProvider;

import java.lang.Character.UnicodeBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The emojis and symbols the game can draw right now, found by asking the loaded font: those in its own pixel font (also
 * from resource packs) look best, the others come from the thin replacement font Unifont. What no font has is left out, and
 * so are emojis of several characters (flags, skin tones), which the game draws as their parts.
 */
public final class Symbols {
	public enum Group {
		SMILEYS("Smileys", "☺"), HANDS("People", "☞"), HEARTS("Hearts & stars", "❤"), NATURE("Nature", "☀"), FOOD("Food", "🍖"),
		TOOLS("Tools & things", "⛏"), PLACES("Places", "⚓"), GAMES("Games & music", "♫"), ARROWS("Arrows", "→"), SHAPES("Shapes & lines", "■"),
		SIGNS("Signs & marks", "✔"), LETTERS("Letters & digits", "①"), MATH("Math & money", "±");

		public final String label;
		public final String icon;

		Group(String label, String icon) {
			this.label = label;
			this.icon = icon;
		}
	}

	/** @param pixel whether the pixel font has it */
	public record Symbol(String text, String name, String search, Group group, boolean pixel) {
	}

	private static final Set<UnicodeBlock> BLOCKS = Set.of(UnicodeBlock.ARROWS, UnicodeBlock.SUPPLEMENTAL_ARROWS_A, UnicodeBlock.MISCELLANEOUS_SYMBOLS, UnicodeBlock.DINGBATS,
		UnicodeBlock.GEOMETRIC_SHAPES, UnicodeBlock.MISCELLANEOUS_SYMBOLS_AND_ARROWS, UnicodeBlock.BOX_DRAWING, UnicodeBlock.BLOCK_ELEMENTS, UnicodeBlock.CURRENCY_SYMBOLS,
		UnicodeBlock.NUMBER_FORMS, UnicodeBlock.ENCLOSED_ALPHANUMERICS, UnicodeBlock.SUPERSCRIPTS_AND_SUBSCRIPTS, UnicodeBlock.MATHEMATICAL_OPERATORS,
		UnicodeBlock.MISCELLANEOUS_SYMBOLS_AND_PICTOGRAPHS, UnicodeBlock.EMOTICONS, UnicodeBlock.TRANSPORT_AND_MAP_SYMBOLS, UnicodeBlock.SUPPLEMENTAL_SYMBOLS_AND_PICTOGRAPHS,
		UnicodeBlock.SYMBOLS_AND_PICTOGRAPHS_EXTENDED_A);
	private static final String SMALL_CAPITALS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡʏᴢ";

	/** Groups of the emoji blocks, which are sorted by topic: the first code point of each part, the next one ends it. */
	private static final Object[][] PARTS = {
		{0x1F300, Group.NATURE}, {0x1F301, Group.PLACES}, {0x1F308, Group.NATURE}, {0x1F309, Group.PLACES}, {0x1F30A, Group.NATURE}, {0x1F32D, Group.FOOD}, {0x1F330, Group.NATURE},
		{0x1F345, Group.FOOD}, {0x1F380, Group.TOOLS}, {0x1F386, Group.GAMES}, {0x1F392, Group.TOOLS}, {0x1F396, Group.GAMES}, {0x1F3A3, Group.TOOLS}, {0x1F3A4, Group.GAMES},
		{0x1F3D4, Group.PLACES}, {0x1F3F0, Group.PLACES}, {0x1F3F1, Group.SIGNS}, {0x1F3F8, Group.GAMES}, {0x1F3F9, Group.TOOLS}, {0x1F400, Group.NATURE}, {0x1F440, Group.HANDS},
		{0x1F451, Group.TOOLS}, {0x1F464, Group.HANDS}, {0x1F479, Group.SMILEYS}, {0x1F481, Group.HANDS}, {0x1F488, Group.TOOLS}, {0x1F48B, Group.HEARTS}, {0x1F48E, Group.TOOLS}, {0x1F490, Group.NATURE}, {0x1F492, Group.PLACES},
		{0x1F493, Group.HEARTS}, {0x1F4A0, Group.SIGNS}, {0x1F4A1, Group.TOOLS}, {0x1F4A2, Group.SIGNS}, {0x1F4A3, Group.TOOLS}, {0x1F4A4, Group.SIGNS}, {0x1F4A9, Group.SMILEYS},
		{0x1F4AA, Group.HANDS}, {0x1F4AB, Group.HEARTS}, {0x1F4AC, Group.SIGNS}, {0x1F4B0, Group.MATH}, {0x1F4BA, Group.TOOLS}, {0x1F4FF, Group.TOOLS}, {0x1F500, Group.ARROWS},
		{0x1F505, Group.SIGNS}, {0x1F50A, Group.TOOLS}, {0x1F517, Group.TOOLS}, {0x1F518, Group.SIGNS}, {0x1F525, Group.NATURE}, {0x1F526, Group.TOOLS}, {0x1F52F, Group.SIGNS},
		{0x1F531, Group.TOOLS}, {0x1F532, Group.SHAPES}, {0x1F53E, Group.SIGNS}, {0x1F550, Group.TOOLS}, {0x1F568, Group.TOOLS}, {0x1F574, Group.HANDS}, {0x1F576, Group.TOOLS},
		{0x1F577, Group.NATURE}, {0x1F579, Group.GAMES}, {0x1F57A, Group.HANDS}, {0x1F57B, Group.TOOLS}, {0x1F58E, Group.HANDS}, {0x1F5A4, Group.HEARTS}, {0x1F5A5, Group.TOOLS},
		{0x1F5E2, Group.HANDS}, {0x1F5E3, Group.HANDS}, {0x1F5E4, Group.SIGNS}, {0x1F5FB, Group.PLACES}, {0x1F600, Group.SMILEYS}, {0x1F645, Group.HANDS}, {0x1F648, Group.NATURE},
		{0x1F64B, Group.HANDS}, {0x1F680, Group.PLACES}, {0x1F6A6, Group.SIGNS}, {0x1F6B2, Group.PLACES}, {0x1F6B3, Group.SIGNS}, {0x1F6CB, Group.TOOLS}, {0x1F6CC, Group.TOOLS},
		{0x1F6D0, Group.SIGNS}, {0x1F6D5, Group.PLACES}, {0x1F6DC, Group.SIGNS}, {0x1F6DD, Group.PLACES}, {0x1F6E0, Group.TOOLS}, {0x1F6E3, Group.PLACES}, {0x1F7E0, Group.SHAPES}, {0x1F7F0, Group.MATH},
		{0x1F900, Group.SIGNS}, {0x1F90C, Group.HANDS}, {0x1F90D, Group.HEARTS}, {0x1F90F, Group.HANDS}, {0x1F910, Group.SMILEYS}, {0x1F918, Group.HANDS}, {0x1F920, Group.SMILEYS},
		{0x1F926, Group.HANDS}, {0x1F927, Group.SMILEYS}, {0x1F930, Group.HANDS}, {0x1F93A, Group.GAMES}, {0x1F940, Group.NATURE}, {0x1F941, Group.GAMES}, {0x1F942, Group.FOOD},
		{0x1F945, Group.GAMES}, {0x1F950, Group.FOOD}, {0x1F970, Group.SMILEYS}, {0x1F97B, Group.TOOLS}, {0x1F980, Group.NATURE}, {0x1F9AF, Group.TOOLS}, {0x1F9B0, Group.HANDS},
		{0x1F9BA, Group.TOOLS}, {0x1F9BB, Group.HANDS}, {0x1F9BC, Group.TOOLS}, {0x1F9C0, Group.FOOD}, {0x1F9CD, Group.HANDS}, {0x1F9D0, Group.SMILEYS}, {0x1F9D1, Group.HANDS},
		{0x1F9E0, Group.HANDS}, {0x1F9E1, Group.HEARTS}, {0x1F9E2, Group.TOOLS}, {0x1F9E9, Group.GAMES}, {0x1F9EA, Group.TOOLS}, {0x1FA70, Group.TOOLS}, {0x1FA80, Group.GAMES},
		{0x1FA90, Group.TOOLS}, {0x1FAB0, Group.NATURE}, {0x1FAC0, Group.HANDS}, {0x1FACE, Group.NATURE}, {0x1FAD0, Group.FOOD}, {0x1FAE0, Group.SMILEYS}, {0x1FAF0, Group.HANDS}, {0x1FB00, null}};

	/** Words in the official names that tell the group of the older symbols. */
	private static final Object[][] WORDS = {{"PICK|SWORD|ANCHOR|HAMMER|SCISSORS|PENCIL|NIB|ENVELOPE|TELEPHONE|WATCH|HOURGLASS|CLOCK|ALEMBIC|GEAR|SCALES|SHOVEL|CHAINS|HELMET|COFFIN|URN|SHIELD", Group.TOOLS},
		{"SUIT|CHESS|DIE FACE|NOTE|MUSIC|SHOGI|DRAUGHTS|SOCCER|BASEBALL|BEAMED|JOKER", Group.GAMES}, {"POINTING INDEX|HAND|FIST|PERSON", Group.HANDS},
		{"SMILING|FROWNING|FACE", Group.SMILEYS}, {"SUN|CLOUD|SNOW|SNOWMAN|SNOWFLAKE|THUNDERSTORM|FLORETTE|UMBRELLA|RAIN|MOON|COMET|LIGHTNING|THUNDER|FLOWER|FLORETTE|SHAMROCK|LEAF|HIGH VOLTAGE", Group.NATURE},
		{"HOT BEVERAGE", Group.FOOD}, {"AIRPLANE|RAILWAY|CHURCH|MOUNTAIN|FOUNTAIN|GOLF|FERRY|SAILBOAT|TENT|FUEL|CASTLE|FACTORY|CAR|TRUCK", Group.PLACES},
		{"CIRCLED|PARENTHESIZED|DIGIT|NUMBER|LETTER|ROMAN|NUMERO|SUPERSCRIPT|SUBSCRIPT|FULL STOP", Group.LETTERS}, {"SQUARE|CIRCLE|TRIANGLE|DIAMOND|LOZENGE|PENTAGON|HEXAGON|RECTANGLE|ELLIPSE", Group.SHAPES}};

	/** What people look for, and a word of the official names it stands for. */
	private static final String[][] ALIASES = {{"SMILING", "smile happy"}, {"GRINNING", "smile happy"}, {"TEARS OF JOY", "laugh lol"}, {"ROLLING ON THE FLOOR", "laugh rofl lol"}, {"CRYING", "cry sad tears"},
		{"FROWNING", "sad"}, {"HEART", "love"}, {"THUMBS UP", "like yes good"}, {"THUMBS DOWN", "dislike no bad"}, {"CHECK MARK", "tick yes ok done"}, {"CROSS MARK", "x no wrong"}, {"MULTIPLICATION X", "x no wrong cross"},
		{"SKULL", "dead death"}, {"PICK", "pickaxe mining"}, {"ALEMBIC", "brewing potion"}, {"TEST TUBE", "potion"}, {"DAGGER", "sword"}, {"CROSSED SWORDS", "pvp fight"}, {"FISHING POLE", "fishing rod"},
		{"TRIDENT", "trident"}, {"HIGH VOLTAGE", "lightning flash energy"}, {"MEAT ON BONE", "food steak hunger"}, {"WARNING", "attention danger"}, {"AIRPLANE", "plane flight"}, {"PILE OF POO", "shit poop"},
		{"PARTY POPPER", "celebrate tada"}, {"ENVELOPE", "mail message"}, {"GLOBE", "world earth"}, {"CROWN", "king owner"}, {"MONEY", "coin shop"}, {"BANKNOTE", "money shop"}, {"SPARKLES", "magic shiny"},
		{"HOURGLASS", "time wait"}, {"EIGHTH NOTE", "music"}, {"SMALL CAPITAL", "small caps"}, {"DIE FACE", "dice"}, {"FIRE", "hot flame"}, {"SNOWMAN", "winter christmas"}};

	private static List<GlyphProvider> foundWith;
	private static List<Symbol> found = List.of();

	private Symbols() {
	}

	private static List<GlyphProvider> providers() {
		var fonts = ((FontManagerAccessor) ((MinecraftFontAccessor) Minecraft.getInstance()).itemstudio$getFontManager()).itemstudio$getFontSets();
		var font = fonts.get(Minecraft.DEFAULT_FONT);
		return font == null ? List.of() : ((FontSetAccessor) font).itemstudio$getActiveProviders();
	}

	/** The first source that has the character, which is the one the game draws it with; null if it would be a box. */
	private static GlyphProvider source(List<GlyphProvider> providers, int codePoint) {
		for (GlyphProvider p : providers) if (p.getGlyph(codePoint) != null) return p;
		return null;
	}

	/** Whether the game can draw all of the text. */
	public static boolean drawable(String text) {
		List<GlyphProvider> providers = providers();
		return text.codePoints().allMatch(c -> source(providers, c) != null);
	}

	/** All symbols, those of the pixel font first. */
	public static List<Symbol> all() {
		List<GlyphProvider> providers = providers();
		// the list is a new one whenever resource packs or font options change
		if (providers == foundWith) return found;
		List<Symbol> pixel = new ArrayList<>(), thin = new ArrayList<>();
		for (int c = 0xA1; c < 0x1FB00; c++) {
			int type = Character.getType(c);
			boolean wanted = wanted(c, type);
			if (!wanted && !symbolType(type)) continue;
			GlyphProvider source = source(providers, c);
			if (source == null) continue;
			boolean isPixel = !(source instanceof UnihexProvider);
			if (!wanted && !isPixel) continue;
			String name = Character.getName(c);
			if (name == null) continue;
			StringBuilder search = new StringBuilder(name.toLowerCase(Locale.ROOT));
			for (String[] alias : ALIASES) if (name.contains(alias[0])) search.append(' ').append(alias[1]);
			(isPixel ? pixel : thin).add(new Symbol(Character.toString(c), readable(name), search.toString(), group(c, type, name), isPixel));
		}
		// the small capitals come from all over Unicode
		pixel.sort(java.util.Comparator.comparingInt(s -> SMALL_CAPITALS.indexOf(s.text())));
		pixel.addAll(thin);
		found = List.copyOf(pixel);
		foundWith = providers;
		return found;
	}

	private static boolean symbolType(int type) {
		return type == Character.OTHER_SYMBOL || type == Character.MATH_SYMBOL || type == Character.CURRENCY_SYMBOL || type == Character.OTHER_NUMBER;
	}

	private static boolean wanted(int c, int type) {
		// skin tones and the letters of flags only make sense in emojis of several characters
		if (type == Character.UNASSIGNED || c >= 0x1F3FB && c <= 0x1F3FF || c >= 0x1F1E6 && c <= 0x1F1FF) return false;
		return Character.isEmoji(c) || SMALL_CAPITALS.indexOf(c) >= 0 || BLOCKS.contains(UnicodeBlock.of(c));
	}

	private static Group group(int c, int type, String name) {
		if (type == Character.CURRENCY_SYMBOL) return Group.MATH;
		if (name.contains("HEART") && c != 0x1F60D && c != 0x1F63B && c != 0x1F970 || name.matches(".*\\b(STAR|SPARKLES|ASTERISK)\\b.*") && !name.contains("DAVID") && !name.contains("CRESCENT") && c != 0x1F929)
			return Group.HEARTS;
		if (c >= (int) PARTS[0][0]) {
			for (int i = PARTS.length - 2; i >= 0; i--) if (c >= (int) PARTS[i][0]) return (Group) PARTS[i][1];
		}
		if (name.startsWith("TRIGRAM")) return Group.SIGNS;
		if (SMALL_CAPITALS.indexOf(c) >= 0) return Group.LETTERS;
		UnicodeBlock block = UnicodeBlock.of(c);
		if (name.contains("ARROW") || block == UnicodeBlock.ARROWS) return Group.ARROWS;
		if (type == Character.OTHER_NUMBER || block == UnicodeBlock.ENCLOSED_ALPHANUMERICS || block == UnicodeBlock.NUMBER_FORMS || block == UnicodeBlock.SUPERSCRIPTS_AND_SUBSCRIPTS) return Group.LETTERS;
		if (block == UnicodeBlock.BOX_DRAWING || block == UnicodeBlock.BLOCK_ELEMENTS || block == UnicodeBlock.GEOMETRIC_SHAPES) return Group.SHAPES;
		for (Object[] words : WORDS) if (name.matches(".*\\b(" + words[0] + ")S?\\b.*")) return (Group) words[1];
		return type == Character.MATH_SYMBOL ? Group.MATH : Group.SIGNS;
	}

	/** HEAVY BLACK HEART → Heavy black heart */
	private static String readable(String name) {
		return name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
	}
}
