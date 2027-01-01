package de.cubenation.itemstudio;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Optional;

/**
 * Encodes and decodes Minecraft Data Components to/from SNBT and JSON using the live registry lookup.
 */
public final class ComponentCodecHelper {
	private static final Gson COMPACT_GSON = new GsonBuilder().disableHtmlEscaping().create();

	private ComponentCodecHelper() {
	}

	/**
	 * Components the game only uses for itself (additional_trade_cost, creative_slot_lock, map_post_processing): they can't
	 * be saved on an item or used in commands, so the mod doesn't show them.
	 */
	public static boolean isInternal(DataComponentType<?> type) {
		return type.codec() == null;
	}

	public static String getComponentId(DataComponentType<?> type) {
		Identifier id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
		return id != null ? id.toString() : "unknown";
	}

	public static String getShortComponentId(DataComponentType<?> type) {
		String id = getComponentId(type);
		return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
	}

	@SuppressWarnings("unchecked")
	public static <T> DataResult<Tag> encodeToNbt(DataComponentType<T> type, Object value, HolderLookup.Provider registries) {
		Codec<T> codec = type.codec();
		if (codec == null) {
			return DataResult.error(() -> "Component has no codec.");
		}
		var ops = registries.createSerializationContext(NbtOps.INSTANCE);
		return codec.encodeStart(ops, (T) value);
	}

	@SuppressWarnings("unchecked")
	public static <T> DataResult<JsonElement> encodeToJson(DataComponentType<T> type, Object value, HolderLookup.Provider registries) {
		Codec<T> codec = type.codec();
		if (codec == null) {
			return DataResult.error(() -> "Component has no codec.");
		}
		var ops = registries.createSerializationContext(JsonOps.INSTANCE);
		return codec.encodeStart(ops, (T) value);
	}

	public static <T> String encodeToSnbt(DataComponentType<T> type, Object value, HolderLookup.Provider registries) {
		return encodeToNbt(type, value, registries)
			.result()
			.map(Tag::toString)
			.orElseGet(() -> String.valueOf(value));
	}

	public static <T> String encodeToCompactJson(DataComponentType<T> type, Object value, HolderLookup.Provider registries) {
		return encodeToJson(type, value, registries)
			.result()
			.map(COMPACT_GSON::toJson)
			.orElse("{}");
	}

	private static final java.util.regex.Pattern MISSING_ELEMENT = java.util.regex.Pattern.compile(
		"Failed to get element (?:ResourceKey\\[.*?/\\s*)?([a-z0-9_.\\-]+:[a-z0-9_./\\-]+)\\]?\\s+from registry(.*)", java.util.regex.Pattern.DOTALL);
	private static final java.util.regex.Pattern REGISTRY_ID = java.util.regex.Pattern.compile("([a-z0-9_.\\-]+:)?([a-z0-9_.\\-/]+)\\W*$");
	private static final java.util.regex.Pattern UNKNOWN_HOLDER = java.util.regex.Pattern.compile(
		"Can't find id for '.*?ResourceKey\\[[a-z0-9_.\\-]+:([a-z0-9_.\\-/]+) / ([a-z0-9_.\\-]+:[a-z0-9_./\\-]+)\\].*", java.util.regex.Pattern.DOTALL);
	private static final java.util.regex.Pattern TEXT_DUMP = java.util.regex.Pattern.compile(
		"\\s(?:literal|translation|keybind|score|pattern|nbt|object|empty)(?:\\{|\\[(?:style|siblings)=).*", java.util.regex.Pattern.DOTALL);
	private static final java.util.regex.Pattern BAD_ID = java.util.regex.Pattern.compile("Not a valid resource location: (\\S+).*", java.util.regex.Pattern.DOTALL);

	/**
	 * Shortens a codec/parser error for the one status line in the UI: well-known messages become a few words
	 * ("Unknown enchantment: minecraft:foo"), everything else loses the details after "at:" and extra whitespace.
	 */
	public static String shortError(String message) {
		if (message == null || message.isBlank()) {
			return "Invalid value";
		}
		String m = message.strip();
		var missing = MISSING_ELEMENT.matcher(m);
		if (missing.find()) {
			var reg = REGISTRY_ID.matcher(missing.group(2).strip());
			String kind = reg.find() ? reg.group(2).substring(reg.group(2).lastIndexOf('/') + 1).replace('_', ' ') : "entry";
			return "Unknown " + kind + ": " + missing.group(1);
		}
		var holder = UNKNOWN_HOLDER.matcher(m);
		if (holder.matches()) {
			return "Unknown " + holder.group(1).substring(holder.group(1).lastIndexOf('/') + 1).replace('_', ' ') + ": " + holder.group(2);
		}
		var badId = BAD_ID.matcher(m);
		if (badId.matches()) {
			return "Invalid ID: " + badId.group(1);
		}
		int at = m.indexOf(" at: ");
		if (at > 0) {
			m = m.substring(0, at);
		}
		// some messages end with the whole text they are about, in Java notation: "Value must be positive: 0 literal{…}[style=…"
		m = TEXT_DUMP.matcher(m).replaceFirst("").replaceAll("\\s+", " ").strip();
		return m.length() > 200 ? m.substring(0, 200) + "\u2026" : m;
	}

	public static <T> DataResult<T> decodeFromSnbt(DataComponentType<T> type, String snbt, HolderLookup.Provider registries) {
		Codec<T> codec = type.codec();
		if (codec == null) {
			return DataResult.error(() -> "Component has no codec.");
		}
		try {
			Tag parsed = TagParser.parseCompoundFully("{v:" + snbt + "}").get("v");
			if (parsed == null) {
				return DataResult.error(() -> "Empty value.");
			}
			var ops = registries.createSerializationContext(NbtOps.INSTANCE);
			return codec.parse(ops, parsed).mapError(ComponentCodecHelper::shortError);
		} catch (Exception e) {
			return DataResult.error(() -> "Syntax error: " + shortError(e.getMessage()));
		}
	}

	/**
	 * Escapes the characters Minecraft forbids in chat and commands (§, control characters): a server disconnects who
	 * sends one, and the chat drops them when pasting. They only occur inside quoted SNBT strings, which know \\u.
	 */
	public static String commandSafe(String command) {
		StringBuilder out = new StringBuilder();
		for (char c : command.toCharArray()) {
			if (net.minecraft.util.StringUtil.isAllowedChatCharacter(c)) out.append(c);
			else out.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c));
		}
		return out.toString();
	}

	/**
	 * Builds a full /give @s <item>[comp=val,!removed] <count> command for clipboard copy.
	 */
	public static String buildGiveCommand(ItemStack stack, HolderLookup.Provider registries) {
		Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
		StringBuilder sb = new StringBuilder();
		sb.append("/give @s ").append(itemId);

		DataComponentPatch patch = stack.getComponentsPatch();
		if (!patch.isEmpty()) {
			DataComponentPatch.SplitResult split = patch.split();
			sb.append('[');
			boolean first = true;
			for (var typed : split.added()) {
				DataComponentType<?> type = typed.type();
				if (type.codec() == null) {
					continue;
				}
				if (!first) {
					sb.append(',');
				}
				first = false;
				sb.append(getComponentId(type)).append('=').append(encodeToSnbt(type, typed.value(), registries));
			}
			for (DataComponentType<?> type : split.removed()) {
				if (type.codec() == null) {
					continue;
				}
				if (!first) {
					sb.append(',');
				}
				first = false;
				sb.append('!').append(getComponentId(type));
			}
			sb.append(']');
		}

		if (stack.getCount() > 1) {
			sb.append(' ').append(stack.getCount());
		}
		return commandSafe(sb.toString());
	}

	/**
	 * Pretty-prints an SNBT string with 2-space indentation for the multi-line SNBT editor.
	 */
	public static String prettyFormatSnbt(String snbt) {
		if (snbt == null || snbt.isEmpty()) {
			return "";
		}
		StringBuilder out = new StringBuilder();
		int indent = 0;
		boolean inQuotes = false;
		char quoteChar = 0;
		boolean escaped = false;

		for (int i = 0; i < snbt.length(); i++) {
			char c = snbt.charAt(i);
			if (escaped) {
				out.append(c);
				escaped = false;
				continue;
			}
			if (inQuotes) {
				out.append(c);
				if (c == '\\') {
					escaped = true;
				} else if (c == quoteChar) {
					inQuotes = false;
				}
				continue;
			}
			if (c == '"' || c == '\'') {
				inQuotes = true;
				quoteChar = c;
				out.append(c);
			} else if (c == '{' || c == '[') {
				out.append(c);
				if (i + 1 < snbt.length() && snbt.charAt(i + 1) != '}' && snbt.charAt(i + 1) != ']') {
					indent++;
					out.append('\n').append("  ".repeat(indent));
				}
			} else if (c == '}' || c == ']') {
				if (i > 0 && snbt.charAt(i - 1) != '{' && snbt.charAt(i - 1) != '[') {
					indent = Math.max(0, indent - 1);
					out.append('\n').append("  ".repeat(indent));
				}
				out.append(c);
			} else if (c == ',') {
				out.append(",\n").append("  ".repeat(indent));
			} else if (c == ':') {
				out.append(": ");
			} else if (!Character.isWhitespace(c)) {
				out.append(c);
			}
		}
		return out.toString();
	}
}
