package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Tooltip styles (tooltip_style) of the loaded resource packs. The game has none itself: a style {@code ns:name} is the pair
 * of sprites {@code tooltip/name_background} and {@code tooltip/name_frame}; one that is not there is drawn as missing texture.
 */
public final class TooltipStyles {
	public static final String NONE_FOUND = "None of your resource packs has a tooltip style. You can still type an id for a pack others use.";

	private static final String FOLDER = "textures/gui/sprites/tooltip";
	private static final String BACKGROUND = "_background.png";
	private static final String FRAME = "_frame.png";

	/** @param pack where it comes from; {@code complete} is false if the background or the frame is missing */
	public record Style(String pack, boolean complete) {
	}

	private TooltipStyles() {
	}

	/** The styles by id, read from the packs that are loaded now. */
	public static Map<String, Style> load() {
		Map<String, Style> out = new TreeMap<>();
		var files = Minecraft.getInstance().getResourceManager().listResources(FOLDER, id -> id.getPath().endsWith(BACKGROUND) || id.getPath().endsWith(FRAME));
		files.forEach((file, resource) -> {
			String path = file.getPath().substring(FOLDER.length() + 1);
			boolean background = path.endsWith(BACKGROUND);
			Identifier style = file.withPath(path.substring(0, path.length() - (background ? BACKGROUND : FRAME).length()));
			Identifier other = file.withPath(FOLDER + "/" + style.getPath() + (background ? FRAME : BACKGROUND));
			out.put(style.toString(), new Style(resource.sourcePackId().replaceFirst("^file/", ""), files.containsKey(other)));
		});
		return out;
	}

	public static List<RegistrySearchList.Entry> entries(Map<String, Style> styles) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		styles.forEach((id, style) -> out.add(RegistrySearchList.Entry.of(id,
			Choices.pretty(Choices.shortId(id)) + " (" + style.pack() + (style.complete() ? ")" : ", incomplete)"))));
		return out;
	}
}
