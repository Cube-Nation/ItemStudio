package de.cubenation.itemstudio;

import de.cubenation.itemstudio.ui.ScrollPane;
import de.cubenation.itemstudio.ui.StyledButton;
import de.cubenation.itemstudio.ui.ToggleSwitch;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Settings (opened from Mod Menu): sections with a heading; each setting shows its name and a short description on
 * the left and only its control on the right (a switch, a value button or "Choose…"). Scrolls on small screens.
 */
public class ModConfigScreen extends Screen {
	private static final int COL_BG = 0xEE0F172A;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_HEADING = 0xFF7DD3FC;
	private static final int COL_NAME = 0xFFF1F5F9;
	private static final int COL_DESC = 0xFF94A3B8;
	private static final int CONTROL_W = 84;

	private final Screen parent;
	private int scroll;
	private ScrollPane pane;
	private int panelX, panelY, panelW, panelH;
	/** Text drawn in the pane this frame (positions already include the scroll). */
	private final List<Text> texts = new ArrayList<>();
	private final List<int[]> separators = new ArrayList<>();

	private record Text(FormattedCharSequence line, int x, int y, int color) {
	}

	public ModConfigScreen(Screen parent) {
		super(Component.literal("Item Studio Settings"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		// only the widgets are rebuilt (not rebuildWidgets): the dragged scrollbar keeps the mouse
		this.clearWidgets();
		texts.clear();
		separators.clear();
		ModConfig cfg = ModConfig.get();
		panelW = Math.min(this.width - 12, 380);
		panelH = this.height - 12;
		panelX = (this.width - panelW) / 2;
		panelY = 6;
		this.addRenderableWidget(new StyledButton(panelX + panelW - 66, panelY + 6, 60, 18, Component.literal("Done"), this::onClose, 0xFF22C55E));

		int top = panelY + 30;
		pane = new ScrollPane(panelX + 1, top, panelW - 2, panelY + panelH - 1 - top);
		Consumer<AbstractWidget> add = pane.adder(this::addRenderableWidget);
		int[] y = {top + 6 - scroll};
		int left = panelX + 10;
		int right = panelX + panelW - 12;
		int textW = right - CONTROL_W - 10 - left;

		Row row = new Row(add, y, left, right, textW);

		row.heading("General");
		row.toggle("Close after apply", "The inspector closes as soon as your changes are sent.",
			() -> cfg.closeAfterApply, v -> cfg.closeAfterApply = v);
		row.toggle("Commands in Survival (OP)", "Without Creative but with OP, changes are sent as /item modify commands "
			+ "(in Creative the whole item is always sent at once).", () -> cfg.allowCommandFallback, v -> cfg.allowCommandFallback = v);
		row.toggle("Fit tooltips on screen", "Every tooltip, also from the game and other mods, stays on the screen: long ones are "
			+ "wrapped wider or drawn smaller. Turn it off if another mod already does this.", () -> cfg.fitTooltips, v -> cfg.fitTooltips = v);
		row.action("Key bindings", "Inspect item, Text Studio, item library, Delete key, … (several are unbound at first).",
			"Controls…", () -> this.minecraft.gui.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(this, this.minecraft.options)));

		row.heading("Inventories");
		row.cycle("Trash can", "Next to every inventory (Creative or OP): place an item on it to delete it, click it to get deleted items back.",
			new String[]{"Button", "Icon only", "Off"}, () -> Math.max(0, Math.min(2, cfg.containerTrash)), v -> cfg.containerTrash = v);
		row.toggle("Controls button", "A \"?\" button next to every inventory (Creative or OP) that lists the extra keys and clicks.",
			() -> cfg.controlsButton, v -> cfg.controlsButton = v);
		row.toggle("Ctrl + wheel changes counts", "Ctrl + mouse wheel over a stack in your inventory changes its count (Creative). "
			+ "Turn it off if another mod uses Ctrl + wheel.", () -> cfg.inventoryCountWheel, v -> cfg.inventoryCountWheel = v);
		row.toggle("Middle click copies", "Ctrl + middle click puts one item on the cursor, Shift + middle click copies a full stack "
			+ "into the other inventory (Creative).", () -> cfg.inventoryMiddleClick, v -> cfg.inventoryMiddleClick = v);
		row.toggle("Search by item id", "The creative search also finds items by their id (\"diamond_sword\"), in any language. "
			+ "Turn it off if another mod already does this.", () -> cfg.idSearch, v -> cfg.idSearch = v);
		row.note("The Delete key that deletes stacks can be changed or unbound in Controls.");

		row.heading("Item library");
		row.toggle("Library button", "A bookshelf button left of every inventory (Creative or OP) with your saved items, hotbars and kits.",
			() -> cfg.libraryButton, v -> cfg.libraryButton = v);
		row.action("Item library", "Folders of saved items, on every server. Minecraft's saved hotbars are in there too.", "Open…",
			() -> de.cubenation.itemstudio.library.LibraryScreen.open(this));

		row.heading("Text Studio");
		row.cycle("Chat button", "A button in the open chat that opens Text Studio and puts the result into the input line.",
			new String[]{"Prominent", "Grey frame", "Icon only", "Off"},
			() -> !cfg.chatTextStudioButton ? 3 : Math.max(0, Math.min(2, cfg.chatTextStudioButtonStyle)),
			v -> {
				cfg.chatTextStudioButton = v != 3;
				if (v != 3) cfg.chatTextStudioButtonStyle = v;
			});
		row.action("Export formats", "Which outputs Text Studio offers: /tellraw, /title, JSON, MiniMessage, & codes, …",
			"Choose…", () -> this.minecraft.gui.setScreen(new de.cubenation.itemstudio.ui.TextStudioOutputsScreen(this)));

		row.heading("Mod");
		row.toggle("Item Studio enabled", "Off turns off everything above, the item search and the chat button included; "
			+ "only this screen stays.", () -> cfg.enabled, v -> cfg.enabled = v);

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
		private final int left, right, textW;
		private boolean first = true;

		Row(Consumer<AbstractWidget> add, int[] y, int left, int right, int textW) {
			this.add = add;
			this.y = y;
			this.left = left;
			this.right = right;
			this.textW = textW;
		}

		void heading(String title) {
			if (!first) {
				y[0] += 6;
				separators.add(new int[]{left, y[0], right});
				y[0] += 6;
			}
			first = false;
			texts.add(new Text(Component.literal(title).withStyle(s -> s.withBold(true)).getVisualOrderText(), left, y[0], COL_HEADING));
			y[0] += 14;
		}

		/** Name and description; returns the y of the row's middle for the control. */
		private int describe(String name, String desc) {
			int startY = y[0];
			texts.add(new Text(Component.literal(name).getVisualOrderText(), left, y[0], COL_NAME));
			y[0] += 11;
			for (FormattedCharSequence line : font.split(Component.literal(desc), textW)) {
				texts.add(new Text(line, left, y[0], COL_DESC));
				y[0] += 10;
			}
			y[0] += 7;
			return startY;
		}

		void toggle(String name, String desc, Supplier<Boolean> get, Consumer<Boolean> set) {
			int ry = describe(name, desc);
			ToggleSwitch sw = new ToggleSwitch(right - ToggleSwitch.WIDTH, ry, Component.literal(name), get.get(), set);
			add.accept(sw);
		}

		StyledButton cycle(String name, String desc, String[] values, Supplier<Integer> get, IntConsumer set) {
			int ry = describe(name, desc);
			StyledButton[] b = new StyledButton[1];
			b[0] = new StyledButton(right - CONTROL_W, ry - 2, CONTROL_W, 18, Component.literal(values[get.get()]), () -> {
				int next = (get.get() + 1) % values.length;
				set.accept(next);
				b[0].setMessage(Component.literal(values[next]));
			}).withTooltipText("Click for the next option: " + String.join(", ", values));
			add.accept(b[0]);
			return b[0];
		}

		void action(String name, String desc, String label, Runnable run) {
			int ry = describe(name, desc);
			add.accept(new StyledButton(right - CONTROL_W, ry - 2, CONTROL_W, 18, Component.literal(label), run));
		}

		void note(String text) {
			for (FormattedCharSequence line : font.split(Component.literal(text), right - left)) {
				texts.add(new Text(line, left, y[0], 0xFF64748B));
				y[0] += 10;
			}
			y[0] += 6;
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		g.fill(0, 0, this.width, this.height, 0x88000000);
		g.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG);
		g.outline(panelX, panelY, panelW, panelH, COL_BORDER);
		g.text(this.font, this.title, panelX + 10, panelY + 11, COL_NAME);
		g.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		pane.enableScissor(g);
		for (int[] s : separators) g.fill(s[0], s[1], s[2], s[1] + 1, 0xFF1E293B);
		for (Text t : texts) g.text(this.font, t.line(), t.x(), t.y(), t.color(), false);
		g.disableScissor();
		super.extractRenderState(g, mouseX, mouseY, partialTick);
		pane.renderScrollbar(g, scroll);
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
