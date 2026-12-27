package de.cubenation.itemstudio.library;

import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.SlotScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The full library: the {@link LibraryPanel} at full height with your inventory and the item search beside it. */
public final class LibraryScreen extends SlotScreen {
	private LibraryScreen(Screen parent) {
		super(parent, Component.literal("Item Library"));
		palette().withoutLibrary();
		// Shift+click in the inventory or the search: into the open folder
		board.quickAdd(stack -> {
			Library.Saved saved = Library.add(Library.active(), stack);
			board.status(saved.message(), saved.error());
		});
	}

	public static void open(Screen parent) {
		Minecraft.getInstance().gui.setScreen(new LibraryScreen(parent));
	}

	@Override
	protected boolean isLibrary() {
		return true;
	}

	@Override
	protected boolean hasCancel() {
		return false;
	}

	@Override
	protected String saveLabel() {
		return "Done";
	}

	@Override
	protected void save() {
	}

	@Override
	protected String help() {
		return LibraryPanel.controls() + "\n## Your inventory\nShift + Click: Save to this folder";
	}

	@Override
	protected String subtitle() {
		int items = Library.folders().stream().mapToInt(Library.Folder::size).sum();
		return items + " items in " + Library.folders().size() + (Library.folders().size() == 1 ? " folder" : " folders");
	}

	@Override
	protected void buildSlots() {
		libraryPanel().place(editX, editY, editW, editH);
	}

	@Override
	protected void buildDetails(FormBuilder form) {
	}
}
