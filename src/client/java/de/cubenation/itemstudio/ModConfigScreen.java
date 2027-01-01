package de.cubenation.itemstudio;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import de.cubenation.itemstudio.ui.PickerScreen;
import de.cubenation.itemstudio.ui.ScrollPane;
import de.cubenation.itemstudio.ui.StyledButton;
import de.cubenation.itemstudio.ui.TabSwitch;
import de.cubenation.itemstudio.ui.ToggleSwitch;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Settings (opened from Mod Menu or a button's menu), split into tabs. Each setting is its name, one short dimmed
 * line and its control on the right (a switch, a value button or "Choose…"); details are in the row's tooltip.
 * Scrolls on small screens.
 */
public class ModConfigScreen extends Screen {
	private static final int COL_DESC = 0xFF708199;
	private static final int CONTROL_W = 104;

	public static final int TAB_GENERAL = 0, TAB_INVENTORIES = 1, TAB_TEXT = 2;
	private static final List<TabSwitch.Tab> TABS = List.of(
		new TabSwitch.Tab("General", "General", COL_ACCENT, null),
		new TabSwitch.Tab("Inventories", "Items", COL_ACCENT, null),
		new TabSwitch.Tab("Text Studio", "Text", COL_ACCENT, null));

	private final Screen parent;
	private int tab;
	private int scroll;
	private ScrollPane pane;
	private int panelX, panelY, panelW, panelH;
	/** Text drawn in the pane this frame (positions already include the scroll). */
	private final List<Text> texts = new ArrayList<>();
	private final List<Tip> tips = new ArrayList<>();

	private record Text(FormattedCharSequence line, int x, int y, int color) {
	}

	/** Details of the row between the two y positions. */
	private record Tip(int y0, int y1, String text) {
	}

	public ModConfigScreen(Screen parent) {
		this(parent, TAB_GENERAL);
	}

	public ModConfigScreen(Screen parent, int tab) {
		super(Component.literal("Item Studio Settings"));
		this.parent = parent;
		this.tab = tab;
	}

	@Override
	protected void init() {
		// only the widgets are rebuilt (not rebuildWidgets): the dragged scrollbar keeps the mouse
		this.clearWidgets();
		texts.clear();
		tips.clear();
		ModConfig cfg = ModConfig.get();
		panelW = Math.min(this.width - 12, 380);
		panelH = Math.min(this.height - 12, 296); // room for the longest tab, the same for all tabs
		panelX = (this.width - panelW) / 2;
		panelY = (this.height - panelH) / 2;
		this.addRenderableWidget(new StyledButton(panelX + panelW - 66, panelY + 6, 60, 18, Component.literal("Done"), this::onClose, 0xFF22C55E));
		int tabX = panelX + 18 + this.font.width("Settings");
		this.addRenderableWidget(new TabSwitch(tabX, panelY + 6, panelX + panelW - 74 - tabX, 18, TABS, tab, i -> {
			tab = i;
			scroll = 0;
			this.init();
		}));

		int top = panelY + 30;
		pane = new ScrollPane(panelX + 1, top, panelW - 2, panelY + panelH - 1 - top);
		Consumer<AbstractWidget> add = pane.adder(this::addRenderableWidget);
		int[] y = {top + 6 - scroll};
		int left = panelX + 10;
		int right = panelX + panelW - 12;
		Row row = new Row(add, y, left, right);

		if (tab == TAB_GENERAL) {
			row.toggle("Item Studio enabled", "Turns the whole mod on or off.",
				"Off also turns off the item search, the fitted tooltips and all buttons. Only this screen stays.",
				() -> cfg.enabled, v -> cfg.enabled = v);
			row.toggle("Close after apply", "Closes the inspector once your changes are sent.", null,
				() -> cfg.closeAfterApply, v -> cfg.closeAfterApply = v);
			row.toggle("Edit in Survival (OP)", "Sends changes as /item modify commands.",
				"Needs OP. In Creative the whole item is always sent at once, without commands.",
				() -> cfg.allowCommandFallback, v -> cfg.allowCommandFallback = v);
			row.toggle("Fit tooltips on screen", "Wraps or shrinks tooltips that are too long.",
				"Also those of the game and other mods. Turn it off if another mod already does this.",
				() -> cfg.fitTooltips, v -> cfg.fitTooltips = v);
			row.action("Key bindings", "Inspector, Text Studio, library and Delete.",
				"Opening Text Studio and the item library have no key at first.", "Controls…",
				() -> this.minecraft.gui.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(this, this.minecraft.options)));
		} else if (tab == TAB_INVENTORIES) {
			row.choice("Show buttons", "Game modes in which the buttons below appear.",
				"The Delete key works in both cases, in Creative or with OP.",
				new String[]{"Creative + OP", "Creative only"}, () -> cfg.buttonsCreativeOnly ? 1 : 0, v -> cfg.buttonsCreativeOnly = v == 1);
			row.choice("Trash can", "Drop items on it to delete them, click to undo.",
				"The deleted items are kept until you quit the game.",
				new String[]{"Button", "Icon only", "Off"}, () -> Math.max(0, Math.min(2, cfg.containerTrash)), v -> cfg.containerTrash = v);
			row.toggle("Library button", "Opens your saved items next to the inventory.", "Drop an item on it to save it.",
				() -> cfg.libraryButton, v -> cfg.libraryButton = v);
			row.toggle("Controls button", "Lists all extra keys and clicks when you point at it.", null,
				() -> cfg.controlsButton, v -> cfg.controlsButton = v);
			row.choice("Ctrl + wheel", "Scroll over a stack to change its count (Creative).",
				"Choose \"Own inventory\" if it triggers buttons in a server's chest menus, \"Off\" if another mod uses Ctrl + wheel.",
				new String[]{"Everywhere", "Own inventory", "Off"}, () -> !cfg.inventoryCountWheel ? 2 : cfg.containerCountWheel ? 0 : 1,
				v -> {
					cfg.inventoryCountWheel = v != 2;
					if (v != 2) cfg.containerCountWheel = v == 0;
				});
			row.toggle("Middle click copies", "Ctrl takes one item, Shift copies a stack across.",
				"In Creative. Ctrl puts one copy on the cursor. Shift copies a full stack between your inventory and the open container, Ctrl + Shift only one item.",
				() -> cfg.inventoryMiddleClick, v -> cfg.inventoryMiddleClick = v);
			row.toggle("Search by item id", "The Creative search also finds ids like \"diamond_sword\".",
				"Works in any language. Turn it off if another mod already does this.", () -> cfg.idSearch, v -> cfg.idSearch = v);
			row.toggle("All spawn eggs", "Adds eggs for displays, minecarts, TNT and more.",
				"At the end of the Creative tab with the spawn eggs. They also work on servers and for players without the mod.",
				() -> cfg.allSpawnEggs, v -> {
					cfg.allSpawnEggs = v;
					SpawnEggs.refreshTab();
				});
			row.action("Item library", "Opens all your saved items in full screen.", null, "Open…",
				() -> de.cubenation.itemstudio.library.LibraryScreen.open(this));
		} else {
			row.toggle("Text Studio in chat", "A button above the chat line opens Text Studio.", "The finished text goes into the chat's input line.",
				() -> cfg.chatTextStudioButton, v -> cfg.chatTextStudioButton = v);
			row.toggle("Symbols in chat", "A button for emojis, symbols and emoticons.",
				"Only shows those the game can draw, as they look in the chat. Text Studio has them, too.",
				() -> cfg.chatSymbolButton, v -> cfg.chatSymbolButton = v);
			row.choice("Chat buttons look", "How much the buttons in the chat stand out.", null,
				new String[]{"Prominent", "Grey frame", "Icon only"}, () -> Math.max(0, Math.min(2, cfg.chatTextStudioButtonStyle)), v -> cfg.chatTextStudioButtonStyle = v);
			row.action("Export formats", "Which outputs Text Studio offers.",
				"/tellraw, /title, JSON, SNBT, MiniMessage, & codes and § codes.", "Choose…",
				() -> this.minecraft.gui.setScreen(new de.cubenation.itemstudio.ui.TextStudioOutputsScreen(this)));
		}

		int clamped = pane.finish(y[0], scroll, s -> {
			scroll = s;
			this.init();
		});
		if (clamped != scroll) {
			scroll = clamped;
			this.init();
		}
	}

	/** Builds the rows top to bottom. */
	private final class Row {
		private final Consumer<AbstractWidget> add;
		private final int[] y;
		private final int left, right;

		Row(Consumer<AbstractWidget> add, int[] y, int left, int right) {
			this.add = add;
			this.y = y;
			this.left = left;
			this.right = right;
		}

		/** Name and description beside a control of this width; returns the row's top. */
		private int describe(String name, String desc, String details, int controlW) {
			int startY = y[0];
			texts.add(new Text(Component.literal(name).withStyle(s -> s.withBold(true)).getVisualOrderText(), left, y[0], COL_TEXT));
			y[0] += 11;
			for (FormattedCharSequence line : font.split(Component.literal(desc), right - controlW - 10 - left)) {
				texts.add(new Text(line, left, y[0], COL_DESC));
				y[0] += 10;
			}
			if (details != null) tips.add(new Tip(startY, y[0], details));
			y[0] += 9;
			return startY;
		}

		void toggle(String name, String desc, String details, Supplier<Boolean> get, Consumer<Boolean> set) {
			int ry = describe(name, desc, details, ToggleSwitch.WIDTH);
			add.accept(new ToggleSwitch(right - ToggleSwitch.WIDTH, ry + 3, Component.literal(name), get.get(), set));
		}

		/** One of a few values, picked from a list. The mouse wheel is left to scrolling, so it can't change a setting by accident. */
		void choice(String name, String desc, String details, String[] values, Supplier<Integer> get, IntConsumer set) {
			int ry = describe(name, desc, details, CONTROL_W);
			add.accept(new StyledButton(right - CONTROL_W, ry + 1, CONTROL_W, 18, Component.literal(values[get.get()]), () -> {
				List<RegistrySearchList.Entry> options = new ArrayList<>();
				for (int i = 0; i < values.length; i++) {
					options.add(new RegistrySearchList.Entry(Integer.toString(i), values[i], ItemStack.EMPTY, 0, values[i].toLowerCase(Locale.ROOT), ""));
				}
				PickerScreen.open(name, "Search…", options, Integer.toString(get.get()), false, e -> set.accept(Integer.parseInt(e.id())));
			}, COL_ACCENT).withDropdownArrow());
		}

		void action(String name, String desc, String details, String label, Runnable run) {
			int ry = describe(name, desc, details, CONTROL_W);
			add.accept(new StyledButton(right - CONTROL_W, ry + 1, CONTROL_W, 18, Component.literal(label), run));
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		g.fill(0, 0, this.width, this.height, 0x88000000);
		g.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG_OUTER);
		g.outline(panelX, panelY, panelW, panelH, COL_BORDER);
		g.text(this.font, "Settings", panelX + 10, panelY + 11, COL_TEXT);
		g.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		pane.enableScissor(g);
		for (Text t : texts) g.text(this.font, t.line(), t.x(), t.y(), t.color(), false);
		g.disableScissor();
		super.extractRenderState(g, mouseX, mouseY, partialTick);
		pane.renderScrollbar(g, scroll);
		if (!pane.contains(mouseX, mouseY) || mouseX > panelX + panelW - 12 - CONTROL_W) return;
		for (Tip t : tips) {
			if (mouseY >= t.y0() && mouseY < t.y1())
				g.setTooltipForNextFrame(this.font, this.font.split(Component.literal(t.text()), 200), mouseX, mouseY);
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (pane != null && pane.contains(mouseX, mouseY)) {
			int next = pane.scrollBy(scroll, scrollY);
			if (next != scroll) {
				scroll = next;
				this.init();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void onClose() {
		ModConfig.save();
		this.minecraft.gui.setScreen(this.parent);
	}
}
