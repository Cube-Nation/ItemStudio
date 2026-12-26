package de.cubenation.itemstudio.library;

import de.cubenation.itemstudio.ItemStudio;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/** Shared folders and items as text files, chosen in the system's file dialogs. The game keeps running meanwhile. */
final class ShareFile {
	private static final long MAX_SIZE = 16 << 20;

	private ShareFile() {
	}

	/** The text of a file the player picks; {@code failed} gets a message if it can't be read. */
	static void open(Consumer<String> done, Consumer<String> failed) {
		dialog(null, file -> {
			try {
				if (Files.size(file) > MAX_SIZE) failed.accept("That file is too large.");
				else done.accept(Files.readString(file));
			} catch (IOException e) {
				failed.accept("Could not read " + file.getFileName() + " as text.");
			}
		}, failed);
	}

	static void save(String name, String text, Consumer<String> done, Consumer<String> failed) {
		String clean = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}§]+", "_").strip();
		if (clean.length() > 60) clean = clean.substring(0, 60).strip();
		dialog((clean.isEmpty() ? "items" : clean) + ".txt", chosen -> {
			Path file = chosen;
			if (!file.getFileName().toString().contains(".")) {
				file = file.resolveSibling(file.getFileName() + ".txt");
				// the dialog only asked about the name without the ending
				if (Files.exists(file)) {
					failed.accept(file.getFileName() + " exists already: choose another name.");
					return;
				}
			}
			try {
				Files.writeString(file, text);
				done.accept("Saved " + file.getFileName());
			} catch (IOException e) {
				failed.accept("Could not write " + file.getFileName() + ".");
			}
		}, failed);
	}

	/** saveAs: the suggested file name, or null to open one. */
	private static void dialog(String saveAs, Consumer<Path> chosen, Consumer<String> failed) {
		Minecraft mc = Minecraft.getInstance();
		ByteBuffer name = MemoryUtil.memUTF8("Text files");
		ByteBuffer pattern = MemoryUtil.memUTF8("txt");
		SDL_DialogFileFilter.Buffer filters = SDL_DialogFileFilter.calloc(1);
		filters.get(0).name(name).pattern(pattern);
		SDL_DialogFileCallback[] callback = new SDL_DialogFileCallback[1];
		// may be called from another thread; the paths are only valid inside the call
		callback[0] = SDL_DialogFileCallback.create((user, list, filter) -> {
			long first = list == MemoryUtil.NULL ? MemoryUtil.NULL : MemoryUtil.memGetAddress(list);
			String path = first == MemoryUtil.NULL ? null : MemoryUtil.memUTF8(first);
			boolean error = list == MemoryUtil.NULL;
			mc.execute(() -> {
				callback[0].free();
				filters.free();
				MemoryUtil.memFree(name);
				MemoryUtil.memFree(pattern);
				if (error) {
					ItemStudio.LOGGER.warn("File dialog failed: {}", org.lwjgl.sdl.SDLError.SDL_GetError());
					failed.accept("The file dialog could not be opened: use the clipboard instead.");
				} else if (path != null) {
					chosen.accept(Path.of(path));
				}
			});
		});
		long window = mc.getWindow().handle();
		if (saveAs == null) {
			SDLDialog.SDL_ShowOpenFileDialog(callback[0], MemoryUtil.NULL, window, filters, (CharSequence) null, false);
		} else {
			Path home = Path.of(System.getProperty("user.home", "."));
			Path downloads = home.resolve("Downloads");
			String start = (Files.isDirectory(downloads) ? downloads : home).resolve(saveAs).toString();
			SDLDialog.SDL_ShowSaveFileDialog(callback[0], MemoryUtil.NULL, window, filters, start);
		}
	}
}
