package de.cubenation.itemstudio.ui;

import com.mojang.blaze3d.platform.InputConstants;
import de.cubenation.itemstudio.library.Library;
import de.cubenation.itemstudio.library.LibraryPanel;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/** Popup that asks for the folder an item is saved in: a click on one saves it there, or a new one gets a name below. */
public class SaveToLibraryScreen extends PopupScreen {
	private static final int ROW = 18;

	private final ItemStack stack;
	private final Consumer<Library.Saved> onSaved;
	private final List<Library.Folder> folders = new ArrayList<>();
	/** Folders that already hold exactly this item. */
	private final List<Library.Folder> having = new ArrayList<>();
	private String name = "";
	private EditBox box;
	private StyledButton create;

	private final RowList list = new RowList(ROW) {
		@Override
		protected int size() {
			return folders.size();
		}

		@Override
		protected int selected() {
			return -1;
		}

		@Override
		protected void select(int index) {
			done(Library.add(folders.get(index), stack));
		}

		@Override
		protected void drawRow(GuiGraphicsExtractor g, Font font, int index, int x, int y, int w, boolean hovered) {
			Library.Folder s = folders.get(index);
			LibraryPanel.icon(g, s, x + 4, y + 1);
			boolean has = having.contains(s);
			String info = has ? "has it" : String.valueOf(s.size());
			g.text(font, FormBuilder.cut(font, s.name, w - 40 - font.width(info)), x + 25, y + 5, COL_TEXT);
			g.text(font, info, x + w - 8 - font.width(info), y + 5, has ? COL_OK : COL_MUTED);
		}
	};

	public SaveToLibraryScreen(Screen parent, ItemStack stack, Consumer<Library.Saved> onSaved) {
		super(parent, Component.literal("Save to Library"));
		this.titleOffset = 11;
		this.stack = stack.copy();
		this.onSaved = onSaved;
		for (Library.Folder s : Library.folders()) {
			if (s.archived || Library.isVanilla(s) || Library.isReplaced(s)) continue;
			folders.add(s);
			if (Library.has(s, stack)) having.add(s);
		}
	}

	@Override
	protected void init() {
		this.clearWidgets();
		int rows = Math.max(3, Math.min(folders.size(), (Math.min(this.height - 20, 260) - 62) / ROW));
		layoutPanel(Math.min(240, this.width - 20), 62 + rows * ROW);
		this.addRenderableWidget(new StyledButton(px + pw - 58, py + 6, 50, 18, Component.literal("Cancel"), this::onClose));
		list.place(px + 8, py + 30, pw - 16, rows * ROW + 2);
		int by = py + ph - 24;
		box = new EditBox(this.font, px + 9, by + 1, pw - 18 - 58, 16, Component.literal("New folder"));
		box.setHint(Component.literal("New folder…"));
		box.setMaxLength(64);
		box.setValue(name);
		box.setResponder(v -> {
			name = v;
			create.active = !v.isBlank();
		});
		create = new StyledButton(px + pw - 8 - 54, by, 54, 18, Component.literal("Create"), this::create, COL_OK)
			.withTooltipText("Create this folder and save the item in it");
		create.active = !name.isBlank();
		this.addRenderableWidget(box);
		this.addRenderableWidget(create);
	}

	private void create() {
		if (name.isBlank()) return;
		// one change, so one undo takes both back
		Library.Folder s = Library.newFolder(name.trim(), List.of(stack));
		boolean error = s.size() == 0;
		done(new Library.Saved(new Library.Ref(s.id, 0), error ? "This item can't be saved." : "Saved in the new folder " + s.name, error));
	}

	private void done(Library.Saved saved) {
		onSaved.accept(saved);
		onClose();
	}

	@Override
	protected void renderPanel(GuiGraphicsExtractor graphics) {
		list.render(graphics, this.font, hoverX, hoverY);
	}

	private int hoverX, hoverY;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		hoverX = mouseX;
		hoverY = mouseY;
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && list.mouseClicked(event.x(), event.y())) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		return list.mouseScrolled(mouseX, mouseY, scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (this.getFocused() == box && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			create();
			return true;
		}
		return super.keyPressed(event);
	}
}
