package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.ComponentCatalog;
import de.cubenation.itemstudio.ComponentClipboard;
import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.ModConfig;
import de.cubenation.itemstudio.SyncHandler;
import de.cubenation.itemstudio.editor.ComponentEditorModule;
import de.cubenation.itemstudio.editor.EditorModules;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Clean, modular 2-pane native Minecraft UI for inspecting and editing Item Data Components.
 */
public class ItemComponentInspectorScreen extends Screen {
	private static final int COL_BG_OUTER = 0xE60F172A;
	private static final int COL_BG_PANEL = 0xCC1E293B;
	private static final int COL_BG_ROW_HOVER = 0x66334155;
	private static final int COL_BG_ROW_SELECTED = 0x883B82F6;
	private static final int COL_BG_ROW_ACTIVE = 0x2222C55E;
	private static final int COL_TEXT_PRIMARY = 0xFFF8FAFC;

	private static final int LIST_ROW_H = 28;
	private static final int PICKER_ROW_H = 40;

	/** Shared in-memory modular component clipboard (holds 1 component or a full patch). */

	private final Screen parent;
	private ItemStack originalStack;
	private ItemStack workingStack;
	private final SyncHandler.SlotTarget slotTarget;

	private boolean showDefaults;
	private boolean addPickerOpen = false;
	private boolean forceSnbtMode = false;

	private String listSearchQuery = "";
	private String pickerSearchQuery = "";
	/** Field to type into right away; set by a button, which would take the focus itself after the click. */
	private EditBox focusAfterClick;
	private EditBox pickerSearchBox;
	private StyledButton defaultsBtn;
	private String defaultsPrefix = "";

	private DataComponentType<?> selectedType = null;
	private Set<DataComponentType<?>> multiSelectedTypes = new LinkedHashSet<>();
	/** Left part of a list row (the checkbox) where a click ticks the component. */
	private static final int CHECK_ZONE = 18;
	private int lastClickedRowIdx = -1;
	private ComponentEditorModule activeModule = null;
	/** Scrolls an editor that is higher than its area, e.g. a long form in a small window. */
	private ScrollPane editorPane;
	private int editorScroll;
	private DataComponentType<?> editorScrollType;
	private ComponentEditorModule.EditorContext activeModuleCtx = null;

	private double listScroll = 0;
	private double pickerScroll = 0;

	private String toastMessage = null;
	private boolean toastIsError = false;
	private long toastUntilMs = 0;

	// Layout metrics
	private int panelX, panelY, panelW, panelH;
	private int headerH = 44;
	private int footerH = 34;
	private int leftW;
	private int listX, listY, listW, listH;
	private int rightX, rightY, rightW, rightH;
	private int editorBodyX, editorBodyY, editorBodyW, editorBodyH;
	private int pickerListX, pickerListY, pickerListW, pickerListH;

	private List<ComponentRow> visibleRows = List.of();
	private List<ComponentCatalog.Entry> pickerEntries = List.of();

	private record ComponentRow(
		DataComponentType<?> type,
		String shortId,
		String preview,
		RowKind kind
	) {
	}

	/** How a component differs from the plain item; everything but DEFAULT gets a badge in its row. */
	private enum RowKind {
		ADDED("Added", "+", COL_OK, "Not on the plain item"),
		CHANGED("Changed", "✎", COL_WARN, "Differs from the plain item"),
		REMOVED("Removed", "✕", COL_ERROR, "Only the plain item has it"),
		DEFAULT("", "", 0, "");

		final String label;
		/** For a narrow list. */
		final String symbol;
		final int color;
		final String tooltip;

		RowKind(String label, String symbol, int color, String tooltip) {
			this.label = label;
			this.symbol = symbol;
			this.color = color;
			this.tooltip = tooltip;
		}

		/** Added and changed ones together, then the removed ones, then the rest. */
		int order() {
			return this == ADDED ? CHANGED.ordinal() : ordinal();
		}
	}

	public ItemComponentInspectorScreen(Screen parent, ItemStack stack, SyncHandler.SlotTarget slotTarget) {
		super(Component.translatable("ici.title"));
		this.parent = parent;
		this.originalStack = stack.copy();
		this.workingStack = stack.copy();
		this.slotTarget = slotTarget;
		this.showDefaults = ModConfig.get().showDefaultComponentsByDefault;
		this.nestedSave = null;
		this.nestedLabel = null;
	}

	/**
	 * Nested mode: edits a stack stored inside another component (container slot, bundle entry, remainder...).
	 * Instead of syncing to the inventory, "Save" hands the edited stack back to {@code onSave}.
	 */
	public ItemComponentInspectorScreen(Screen parent, ItemStack stack, String nestedLabel, java.util.function.Consumer<ItemStack> onSave) {
		super(Component.translatable("ici.title"));
		this.parent = parent;
		this.originalStack = stack.copy();
		this.workingStack = stack.copy();
		this.slotTarget = new SyncHandler.SlotTarget(-1, null, nestedLabel);
		this.showDefaults = ModConfig.get().showDefaultComponentsByDefault;
		this.nestedSave = onSave;
		this.nestedLabel = nestedLabel;
	}

	private final java.util.function.Consumer<ItemStack> nestedSave;
	private final String nestedLabel;

	private void ensureInitialized() {
		if (headerH <= 0) headerH = 44;
		if (footerH <= 0) footerH = 34;
		if (listSearchQuery == null) listSearchQuery = "";
		if (pickerSearchQuery == null) pickerSearchQuery = "";
		if (visibleRows == null) visibleRows = List.of();
		if (pickerEntries == null) pickerEntries = List.of();
	}

	@Override
	protected void init() {
		ensureInitialized();
		this.clearWidgets();

		int marginX = Math.max(12, Math.min(28, this.width / 16));
		int marginY = Math.max(10, Math.min(22, this.height / 16));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		leftW = Math.max(170, Math.min(245, (int) (panelW * 0.35)));
		int contentY = panelY + headerH + 6;
		int contentH = panelH - headerH - footerH - 12;

		listX = panelX + 8;
		listY = contentY + 44;
		listW = leftW - 14;
		listH = Math.max(40, contentH - 46);

		rightX = panelX + leftW + 4;
		rightY = contentY;
		rightW = panelW - leftW - 12;
		rightH = contentH;

		// Header: Rename + Lore right after the item name; count stepper [-  N  +], then Apply and Close top right
		// (the same place as in every studio).
		int studioX = headerActionsX();

		int countBoxW = 28;
		int stepBtnW = 16;
		int countPlusX = studioX - stepBtnW - 6;
		int countBoxX = countPlusX - countBoxW;
		int countMinusX = countBoxX - stepBtnW;

		// Typed count input between the -/+ buttons. Values above max_stack_size turn amber; Enter (or right-click)
		// then raises max_stack_size so the count fits. Right-click on an in-range value fills the stack to max.
		EditBox countBox = new EditBox(this.font, countBoxX + 1, panelY + 13, countBoxW - 2, 18, Component.literal("Count")) {
			@Override
			public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
				int k = event.shortcutKey();
				if (k == InputConstants.KEYCODE_RETURN || k == InputConstants.KEYCODE_NUMPADENTER) {
					if (pendingCountAboveMax > 0) {
						raiseMaxStackSizeTo(pendingCountAboveMax);
					}
					return true;
				}
				return super.keyPressed(event);
			}

			@Override
			public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
				if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && this.isMouseOver(event.x(), event.y())) {
					if (pendingCountAboveMax > 0) {
						raiseMaxStackSizeTo(pendingCountAboveMax);
					} else {
						this.setValue(Integer.toString(Math.max(1, workingStack.getMaxStackSize())));
					}
					return true;
				}
				return super.mouseClicked(event, doubleClick);
			}
		};
		countBox.setMaxLength(2);
		countBox.setValue(Integer.toString(workingStack.getCount()));
		countBox.setTooltip(countTooltip());
		pendingCountAboveMax = 0;
		countBox.setResponder(text -> {
			int max = Math.max(1, workingStack.getMaxStackSize());
			pendingCountAboveMax = 0;
			int parsed;
			try {
				parsed = Integer.parseInt(text.trim());
			} catch (NumberFormatException e) {
				countBox.setTextColor(0xFFF87171);
				return;
			}
			if (parsed < 1 || parsed > 99) {
				countBox.setTextColor(0xFFF87171);
				return;
			}
			if (parsed > max) {
				countBox.setTextColor(0xFFFBBF24);
				pendingCountAboveMax = parsed;
				if (applyBtn != null && canApplySync && !countLocked()) applyBtn.active = true;
				showToast(countLocked()
					? SyncHandler.COMMANDS_REFUSE
					: parsed + " is above the max stack size " + max + " — Enter, right-click or Apply raises max_stack_size to " + parsed + ".",
					countLocked());
				return;
			}
			countBox.setTextColor(0xFFE0E0E0);
			if (parsed != workingStack.getCount()) {
				workingStack.setCount(parsed);
				updateDirtyButtons();
			}
		});
		this.addRenderableWidget(countBox);

		// Rename and Lore edit the name and tooltip shown left of them: they follow the item name
		// Narrow windows: icon-only buttons (full labels in the tooltip)
		boolean compact = headerButtonsCompact();
		int renameW = compact ? COMPACT_BTN_W : RENAME_BTN_W;
		int loreW = compact ? COMPACT_BTN_W : LORE_BTN_W;
		int renameX = headerTextX() + headerTextWidth() + 8;
		this.addRenderableWidget(new StyledButton(renameX, panelY + 13, renameW, 18,
			Component.literal(compact ? "✎" : "✎ Rename"), this::openRename, COL_ACCENT)
			.withTooltipText("Rename the item in Text Studio, as custom name or item name — also: click the item name"));
		this.addRenderableWidget(new StyledButton(renameX + renameW + 4, panelY + 13, loreW, 18,
			Component.literal(compact ? "≡" : "✎ Lore"), this::openLore, COL_ACCENT)
			.withTooltipText("Edit lore: all lines in one Text Studio (Enter starts a new line) — also: right-click the item name"));
		headerCountBox = countBox;

		headerMinusBtn = new StyledButton(countMinusX, panelY + 13, stepBtnW, 18, Component.literal("-"), () -> {
			if (workingStack.getCount() > 1) {
				countBox.setValue(Integer.toString(workingStack.getCount() - 1));
			}
		}).withTooltipText("Decrease stack count");
		headerMinusBtn.active = workingStack.getCount() > 1;
		this.addRenderableWidget(headerMinusBtn);

		headerPlusBtn = new StyledButton(countPlusX, panelY + 13, stepBtnW, 18, Component.literal("+"), () -> {
			int max = Math.max(1, workingStack.getMaxStackSize());
			if (workingStack.getCount() < max) {
				countBox.setValue(Integer.toString(workingStack.getCount() + 1));
			}
		}).withTooltipText("Increase stack count (max " + workingStack.getMaxStackSize() + ")");
		headerPlusBtn.active = workingStack.getCount() < Math.max(1, workingStack.getMaxStackSize());
		this.addRenderableWidget(headerPlusBtn);

		refreshComponentRows();

		// --- Left Pane Controls ---
		// Tabs for the right pane: Quick Setup (start page) | Add Component (picker). Selecting a component in the
		// list below shows its editor, then neither tab is active.
		int activeTab = addPickerOpen ? 1 : selectedType == null ? 0 : -1;
		this.addRenderableWidget(new TabSwitch(listX, contentY, listW, 20, List.of(
			new TabSwitch.Tab("✦ Quick Setup", "✦ Setup", 0xFFA78BFA,
				"Setups: make it a weapon, armor, tool, food, drink, totem, …\nA setup edits several components together, a studio edits a single one."),
			new TabSwitch.Tab("+ Add Component", "+ Add", COL_OK, "Browse and add single data components")),
			activeTab, i -> {
				if (i == 0) {
					showStartPage();
				} else {
					addPickerOpen = true;
					pickerScroll = 0;
					rebuild();
					// type to search; an older search is selected, so typing replaces it
					pickerSearchBox.moveCursorToEnd(false);
					pickerSearchBox.setHighlightPos(0);
					focusAfterClick = pickerSearchBox;
				}
			}));

		// Head of the list: search field and a pill that adds the defaults, colored while they are shown
		int rowY = contentY + 24;
		// the search gives way to the full text, down to the width of its hint; room for the highest count, which changes while editing
		String most = "+" + countAllComponents() + " defaults";
		int minSearchW = this.font.width("Search…") + 8;
		defaultsPrefix = listW - 3 - this.font.width("Show " + most) - 8 < minSearchW ? "" : "Show ";
		int defaultsW = this.font.width(defaultsPrefix + most) + 8;
		EditBox listSearch = new EditBox(this.font, listX, rowY, listW - defaultsW - 3, 16, Component.literal("Search"));
		FormBuilder.hint(listSearch, "Search…");
		listSearch.setValue(listSearchQuery);
		listSearch.setResponder(q -> {
			listSearchQuery = q;
			listScroll = 0;
			refreshComponentRows();
		});
		this.addRenderableWidget(listSearch);
		defaultsBtn = new StyledButton(listX + listW - defaultsW, rowY, defaultsW, 16, defaultsLabel(), () -> {
			showDefaults = !showDefaults;
			// remembered for the next inspector
			ModConfig.get().showDefaultComponentsByDefault = showDefaults;
			ModConfig.save();
			listScroll = 0;
			rebuild();
		}).setHighlighted(showDefaults).withTooltipText(showDefaults ? "Hide what the item has by default, show only what was changed"
			: "Also show what the item has by default, not only what was changed");
		this.addRenderableWidget(defaultsBtn);

		// --- Right Pane Controls ---
		if (addPickerOpen) {
			buildAddPicker();
		} else {
			buildComponentEditor();
		}

		// --- Footer Controls ---
		buildFooter();
	}

	private void rebuild() {
		this.init();
	}

	// ---------------------------------------------------------------- start page: "Make item" tiles

	private int startScroll = 0;
	private ScrollPane startPane;
	private final List<int[]> startHeadings = new ArrayList<>();
	private final List<String> startHeadingNames = new ArrayList<>();

	/** Right pane with nothing selected: the Quick Setup tiles, so the most common goals are one click away. */
	private void buildStartPage() {
		startHeadings.clear();
		startHeadingNames.clear();
		int top = rightY + 30;
		startPane = new ScrollPane(rightX, top, rightW, rightH - 31);
		java.util.function.Consumer<net.minecraft.client.gui.components.AbstractWidget> add = startPane.adder(this::addRenderableWidget);
		int innerX = rightX + 8;
		int innerW = rightW - 24;
		int cols = Math.max(1, Math.min(3, innerW / 150));
		int tileW = (innerW - (cols - 1) * 6) / cols;
		int y = top + 4 - startScroll;
		java.util.Map<String, List<ItemSetup>> groups = new java.util.LinkedHashMap<>();
		// what the item is about comes first, as a component of its own or as a whole setup (food: "Edible")
		List<ItemSetup> own = new ArrayList<>();
		for (ItemSetup st : ItemShortcuts.forItem(workingStack)) if (st.group.equals(ItemShortcuts.OWN_GROUP)) own.add(st);
		for (ItemSetup st : ItemSetups.all()) if (st.isKindOf(workingStack)) own.add(st);
		if (!own.isEmpty()) groups.put(ItemShortcuts.OWN_GROUP, own);
		for (ItemSetup st : ItemShortcuts.forItem(workingStack)) if (!st.group.equals(ItemShortcuts.OWN_GROUP)) groups.computeIfAbsent(st.group, k -> new ArrayList<>()).add(st);
		for (ItemSetup st : ItemSetups.all()) {
			if (!st.isKindOf(workingStack)) groups.computeIfAbsent(st.group, k -> new ArrayList<>()).add(st);
		}
		for (var g : groups.entrySet()) {
			startHeadings.add(new int[]{innerX, y});
			startHeadingNames.add(g.getKey());
			y += 13;
			int col = 0;
			for (ItemSetup st : g.getValue()) {
				add.accept(new SetupTile(innerX + col * (tileW + 6), y, tileW, st, workingStack, () -> openSetup(st)));
				if (++col == cols) {
					col = 0;
					y += SetupTile.HEIGHT + 5;
				}
			}
			if (col != 0) y += SetupTile.HEIGHT + 5;
			y += 3;
		}
		int clamped = startPane.finish(y, startScroll, v -> {
			startScroll = v;
			rebuild();
		});
		if (clamped != startScroll) {
			startScroll = clamped;
			rebuild();
		}
	}

	private void openSetup(ItemSetup setup) {
		openSetup(setup, null);
	}

	/** @param from the component whose editor links to the setup, or null */
	private void openSetup(ItemSetup setup, DataComponentType<?> from) {
		if (setup.opensComponent() == DataComponents.ATTRIBUTE_MODIFIERS) {
			// straight into the studio; no detour over the component editor
			net.minecraft.world.item.component.ItemAttributeModifiers current =
				workingStack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY);
			this.minecraft.gui.setScreen(new AttributeStudioScreen(this, current, updated -> {
				setTypedComponent(workingStack, DataComponents.ATTRIBUTE_MODIFIERS, updated);
				refreshComponentRows();
				updateDirtyButtons();
			}).withPreviewBase(workingStack));
			return;
		}
		if (setup.opensComponent() == DataComponents.ENCHANTMENTS) {
			net.minecraft.world.item.enchantment.ItemEnchantments current =
				workingStack.getOrDefault(DataComponents.ENCHANTMENTS, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
			this.minecraft.gui.setScreen(new EnchantmentStudioScreen(this, getRegistries(), current, updated -> {
				setTypedComponent(workingStack, DataComponents.ENCHANTMENTS, updated);
				refreshComponentRows();
				updateDirtyButtons();
			}));
			return;
		}
		if (setup.opensComponent() == DataComponents.BUCKET_ENTITY_DATA) {
			net.minecraft.world.entity.EntityType<?> mob = de.cubenation.itemstudio.entity.EntityFields.bucketType(workingStack);
			if (mob != null) {
				net.minecraft.world.item.component.CustomData current = workingStack.getOrDefault(DataComponents.BUCKET_ENTITY_DATA, net.minecraft.world.item.component.CustomData.EMPTY);
				this.minecraft.gui.setScreen(new EntityDataStudioScreen(this, getRegistries(), mob, current.copyTag(), updated -> {
					setTypedComponent(workingStack, DataComponents.BUCKET_ENTITY_DATA, net.minecraft.world.item.component.CustomData.of(updated));
					refreshComponentRows();
					updateDirtyButtons();
				}).item(workingStack).onlyKeys(de.cubenation.itemstudio.entity.EntityFields.BUCKET_KEYS,
					"A bucket only passes on AI, sounds, gravity, glow, invulnerability, health and despawning; variants have their own components."));
				return;
			}
		}
		if (setup.opensComponent() == DataComponents.ENTITY_DATA) {
			if (openEntityStudio()) return;
		}
		if (setup.opensComponent() != null) {
			if (isComponentPresent(setup.opensComponent())) {
				selectedType = setup.opensComponent();
				addPickerOpen = false;
				forceSnbtMode = false;
				rebuild();
			} else {
				addComponentFromCatalog(ComponentCatalog.getInfo(setup.opensComponent()));
			}
			return;
		}
		ItemSetupScreen screen = new ItemSetupScreen(this, this, setup, workingStack, getRegistries(), this::acceptMadeItem);
		if (from != null) setup.focus(from);
		this.minecraft.gui.setScreen(screen);
	}

	/** Everything about the entity that the item releases, stored in entity_data. False if it releases none. */
	private boolean openEntityStudio() {
		net.minecraft.world.item.component.TypedEntityData<net.minecraft.world.entity.EntityType<?>> stored = workingStack.get(DataComponents.ENTITY_DATA);
		net.minecraft.world.entity.EntityType<?> type = de.cubenation.itemstudio.editor.ItemLimits.released(workingStack);
		if (type == null && stored != null) type = stored.type();
		if (type == null) return false;
		boolean egg = workingStack.getItem() instanceof net.minecraft.world.item.SpawnEggItem;
		this.minecraft.gui.setScreen(new EntityDataStudioScreen(this, getRegistries(), type,
			stored != null && stored.type() == type ? stored.copyTagWithoutId() : new net.minecraft.nbt.CompoundTag(), egg, this::setEntityData).item(workingStack));
		return true;
	}

	private void setEntityData(net.minecraft.world.entity.EntityType<?> type, net.minecraft.nbt.CompoundTag data) {
		var own = workingStack.getPrototype().get(DataComponents.ENTITY_DATA);
		// without data the item is as it was: an egg keeps its own mob, everything else needs no entity_data
		if (data.isEmpty() && own != null && own.type() == type) workingStack.set(DataComponents.ENTITY_DATA, own);
		else if (data.isEmpty() && own == null) workingStack.remove(DataComponents.ENTITY_DATA);
		else setTypedComponent(workingStack, DataComponents.ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(type, data));
		refreshComponentRows();
		updateDirtyButtons();
	}

	private void acceptMadeItem(ItemStack result) {
		workingStack = result;
		addPickerOpen = false;
		refreshComponentRows();
		updateDirtyButtons();
	}

	/** Shared title bar of the right pane's Quick Setup / Add Component views. */
	private void renderPaneTitle(GuiGraphicsExtractor graphics, String title, String subtitle) {
		graphics.fill(rightX + 1, rightY + 1, rightX + rightW - 1, rightY + 22, 0x880B1120);
		graphics.text(this.font, title, rightX + 8, rightY + 8, COL_TEXT_PRIMARY);
		int subX = rightX + 8 + this.font.width(title) + 8;
		graphics.text(this.font, trimText(subtitle, rightX + rightW - 8 - subX), subX, rightY + 8, COL_MUTED);
		graphics.fill(rightX + 1, rightY + 22, rightX + rightW - 1, rightY + 23, COL_BORDER);
	}

	private void renderStartPage(GuiGraphicsExtractor graphics) {
		renderPaneTitle(graphics, "✦ Quick Setup", "What should the item become?");
		if (startPane == null) return;
		graphics.enableScissor(rightX + 1, rightY + 30, rightX + rightW - 1, rightY + rightH - 1);
		for (int i = 0; i < startHeadings.size(); i++) {
			graphics.text(this.font, startHeadingNames.get(i), startHeadings.get(i)[0], startHeadings.get(i)[1] + 2, COL_HEADING);
		}
		graphics.disableScissor();
	}

	/** Header icon click: pick the look (item_model) from any item. */
	private void openModelPicker() {
		List<de.cubenation.itemstudio.editor.RegistrySearchList.Entry> opts = new ArrayList<>();
		opts.add(de.cubenation.itemstudio.editor.RegistrySearchList.Entry.of("<default>", "Item default"));
		opts.addAll(Choices.items());
		String current = SetupKit.stringOf(workingStack, DataComponents.ITEM_MODEL, getRegistries(), "");
		PickerScreen.open("Select item model", "Search\u2026 or type namespace:name", opts, current, true, e -> {
			if ("<default>".equals(e.id())) {
				SetupKit.resetToDefault(workingStack, DataComponents.ITEM_MODEL);
			} else {
				try {
					SetupKit.putString(workingStack, DataComponents.ITEM_MODEL, e.id(), getRegistries());
				} catch (IllegalArgumentException ex) {
					showToast(ex.getMessage(), true);
					return;
				}
			}
			selectedType = DataComponents.ITEM_MODEL;
			addPickerOpen = false;
			refreshComponentRows();
			updateDirtyButtons();
		});
	}

	/** Header icon right-click: damage, max damage and unbreakable in one popup. */
	private void openDurability() {
		this.minecraft.gui.setScreen(new DurabilityScreen(this, workingStack, changed -> {
			workingStack = changed;
			refreshComponentRows();
			updateDirtyButtons();
		}));
	}

	/** Click on the id in the header: another item with the same changes. */
	private void openItemPicker() {
		String current = BuiltInRegistries.ITEM.getKey(workingStack.getItem()).toString();
		var items = Choices.items().stream().filter(e -> !e.id().equals("minecraft:air")).toList();
		PickerScreen.open("Change the item", "Search items…", items, current, false, e -> {
			if (e.id().equals(current)) return;
			workingStack = withItem(workingStack, BuiltInRegistries.ITEM.getValue(Identifier.parse(e.id())));
			multiSelectedTypes.clear();
			if (selectedType != null && !workingStack.has(selectedType)) selectedType = null;
			showToast("Now " + e.id() + ", your changes are kept", false);
			refreshComponentRows();
			updateDirtyButtons();
		});
	}

	/** The stack as another item: changed components stay, the others get the defaults of the new item. */
	public static ItemStack withItem(ItemStack stack, net.minecraft.world.item.Item item) {
		ItemStack out = stack.transmuteCopy(item, stack.getCount());
		// a stackable item that becomes a tool doesn't stack, unless it was made to do both
		if (SyncHandler.wearsAndStacks(out) && !SyncHandler.wearsAndStacks(stack)) out.set(DataComponents.MAX_STACK_SIZE, 1);
		out.setCount(Math.min(out.getCount(), out.getMaxStackSize()));
		return out;
	}

	private boolean isOverIcon(double mouseX, double mouseY) {
		int ix = panelX + 12;
		int iy = panelY + 12;
		return mouseX >= ix - 2 && mouseX <= ix + 18 && mouseY >= iy - 2 && mouseY <= iy + 18;
	}

	private static final int RENAME_BTN_W = 58;
	private static final int LORE_BTN_W = 46;
	private static final int COMPACT_BTN_W = 18;
	private EditBox headerCountBox;


	/** Mouse wheel over the count stepper changes the stack count. */
	private final CountWheel countWheel = new CountWheel();

	private boolean scrollCount(double mouseX, double mouseY, double scrollY) {
		int right = headerActionsX() - 6;
		int left = right - 16 - 28 - 16;
		if (headerCountBox == null || mouseX < left || mouseX > right || mouseY < panelY + 13 || mouseY > panelY + 31 || scrollY == 0) {
			return false;
		}
		int max = Math.max(1, workingStack.getMaxStackSize());
		// going above the max only marks it pending (yellow); max_stack_size changes on Enter, right-click or Apply
		int shown;
		try {
			shown = Integer.parseInt(headerCountBox.getValue().trim());
		} catch (NumberFormatException e) {
			shown = workingStack.getCount();
		}
		int next = countWheel.step(shown, max, countLocked(), scrollY);
		if (next != shown) headerCountBox.setValue(Integer.toString(next));
		return true;
	}

	/** Back to the start page (Quick Setup tiles in the right pane). */
	private void showStartPage() {
		selectedType = null;
		addPickerOpen = false;
		startScroll = 0;
		rebuild();
	}
	private static final int CLOSE_W = 48;

	/** Apply is "Save to parent" for nested items (wider). */
	private int applyW() {
		return nestedSave != null ? 84 : 62;
	}

	/** Apply sits top right in the header, left of Close. */
	private int applyX() {
		return panelX + panelW - 8 - CLOSE_W - 4 - applyW();
	}

	/** Right edge reserved in the header for the count stepper: left of Apply. */
	private int headerActionsX() {
		return applyX() - 4;
	}

	private int headerTextX() {
		return panelX + 12 + 26;
	}

	/** Room for the pencil behind the item id. */
	private static final int ID_PENCIL_W = 11;

	/** Width of the item name / id block (whichever is wider, cut to the space left). */
	private int headerTextWidth() {
		Identifier itemId = BuiltInRegistries.ITEM.getKey(workingStack.getItem());
		int w = Math.max(this.font.width(workingStack.getStyledHoverName()), this.font.width(itemId.toString()) + ID_PENCIL_W);
		return Math.min(w, titleMaxWidth());
	}
	private int pendingCountAboveMax = 0;

	/** Commands refuse items with durability that stack, so the count is locked where Apply uses commands. */
	private boolean countLocked() {
		return workingStack.has(DataComponents.MAX_DAMAGE) && nestedSave == null
			&& SyncHandler.resolveStatus(this.minecraft, slotTarget).mode() == SyncHandler.SyncMode.COMMAND_ITEM_MODIFY;
	}

	/** Why the count is locked, or null: then the header draws the controls. */
	private net.minecraft.client.gui.components.Tooltip countTooltip() {
		if (countLocked()) {
			return net.minecraft.client.gui.components.Tooltip.create(Component.literal(
				"Stack count (locked at 1)\n"
					+ SyncHandler.COMMANDS_REFUSE));
		}
		return null;
	}

	/** Small padlock in the right part of the count box while the count is locked. */
	private void drawCountLock(GuiGraphicsExtractor graphics) {
		if (!countLocked() || headerCountBox == null) {
			return;
		}
		// centred in the space right of the number
		int textEnd = headerCountBox.getX() + 4 + this.font.width(headerCountBox.getValue());
		int right = headerCountBox.getX() + headerCountBox.getWidth();
		int x = textEnd + Math.max(1, (right - textEnd - 7) / 2);
		int y = headerCountBox.getY() + 4;
		int c = 0xFFFBBF24;
		graphics.fill(x + 2, y, x + 5, y + 1, c);
		graphics.fill(x + 1, y + 1, x + 2, y + 4, c);
		graphics.fill(x + 5, y + 1, x + 6, y + 4, c);
		graphics.fill(x, y + 3, x + 7, y + 9, c);
		graphics.fill(x + 3, y + 5, x + 4, y + 7, 0xFF000000);
	}

	/** A count typed/scrolled above the max is only written (raising max_stack_size) on Enter, right-click or Apply. */
	private void commitPendingCount() {
		if (pendingCountAboveMax > 0 && !countLocked()) {
			workingStack.set(DataComponents.MAX_STACK_SIZE, pendingCountAboveMax);
			workingStack.setCount(pendingCountAboveMax);
		}
		pendingCountAboveMax = 0;
	}

	private void raiseMaxStackSizeTo(int count) {
		if (countLocked()) {
			showToast(SyncHandler.COMMANDS_REFUSE, true);
			return;
		}
		workingStack.set(DataComponents.MAX_STACK_SIZE, count);
		workingStack.setCount(count);
		pendingCountAboveMax = 0;
		showToast("max_stack_size set to " + count + ".", false);
		refreshComponentRows();
		rebuild();
	}

	/** Rename in Text Studio, as custom_name (a renamed item) or item_name (what the item is called). */
	private void openRename() {
		Component custom = workingStack.get(DataComponents.CUSTOM_NAME);
		ItemStack unnamed = workingStack.copy();
		SetupKit.resetToDefault(unnamed, DataComponents.CUSTOM_NAME);
		boolean ownItemName = SetupKit.changed(workingStack, DataComponents.ITEM_NAME);
		boolean itemNameShown = showsItemName(unnamed);
		Component current = custom != null ? custom : ownItemName && itemNameShown ? workingStack.get(DataComponents.ITEM_NAME) : null;
		String initial = current != null
			? RichTextDocument.itemComponentToMiniMessage(current)
			: workingStack.getHoverName().getString();
		int[] target = {custom == null && ownItemName && itemNameShown ? 1 : 0};
		ItemStack anvil = new ItemStack(net.minecraft.world.item.Items.ANVIL);
		ItemStack frame = new ItemStack(net.minecraft.world.item.Items.ITEM_FRAME);
		List<TextStudioScreen.Fact> customNameFacts = new ArrayList<>(List.of(new TextStudioScreen.Fact(anvil, "An anvil can change or remove it, then the item name is back", "Anvil can remove it"),
			new TextStudioScreen.Fact(frame, "Name pops up in an item frame", "Shown in frames")));
		List<TextStudioScreen.Fact> itemNameFacts = new ArrayList<>(List.of(new TextStudioScreen.Fact(anvil, "An anvil can only cover it, clearing that name brings it back", "Anvil only covers it"),
			new TextStudioScreen.Fact(frame, "No name popping up in an item frame", "Hidden in frames")));
		if (passesOnName(workingStack)) {
			boolean block = workingStack.getItem() instanceof net.minecraft.world.item.BlockItem;
			customNameFacts.add(new TextStudioScreen.Fact(unnamed, block ? "The placed block gets this name too" : "The spawned entity gets this name too", block ? "Names the block" : "Names the entity"));
			itemNameFacts.add(new TextStudioScreen.Fact(unnamed, block ? "The placed block keeps its normal name" : "Spawns without a name above it", block ? "Block stays as is" : "Spawns unnamed"));
		}
		if (workingStack.has(DataComponents.WEAPON) || workingStack.getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem
			|| workingStack.getItem() instanceof net.minecraft.world.item.FishingRodItem) {
			ItemStack skull = new ItemStack(net.minecraft.world.item.Items.SKELETON_SKULL);
			customNameFacts.add(new TextStudioScreen.Fact(skull, "Death messages mention it", "In death chat"));
			itemNameFacts.add(new TextStudioScreen.Fact(skull, "Death messages do not mention it", "Not in death chat"));
		}
		if (workingStack.has(DataComponents.MAP_ID)) {
			customNameFacts.add(new TextStudioScreen.Fact(unnamed, "Tooltip hides the map number", "Hides map number"));
			itemNameFacts.add(new TextStudioScreen.Fact(unnamed, "Tooltip still shows the map number", "Keeps map number"));
		}
		if (workingStack.is(net.minecraft.world.item.Items.NAME_TAG)) {
			customNameFacts.add(new TextStudioScreen.Fact(unnamed, "Gives mobs this name", "Names mobs"));
			itemNameFacts.add(new TextStudioScreen.Fact(unnamed, "Cannot name mobs", "Cannot name mobs"));
		}
		if (custom != null) itemNameFacts.add(new TextStudioScreen.Fact(new ItemStack(net.minecraft.world.item.Items.NAME_TAG), "Replaces the custom name", "No custom name"));
		List<TextStudioScreen.Target> targets = List.of(
			new TextStudioScreen.Target("Custom name", new ItemStack(net.minecraft.world.item.Items.ANVIL), 0xFFFB923C,
				List.of("Like an anvil rename, players can remove it", "Like an anvil rename, removable", "Like an anvil rename", "Removable"),
				customNameFacts,
				"Saves as custom_name, like renaming in an anvil.\nPlayers can change it in an anvil, or remove it by clearing the name: then the item name is back. "
					+ "It pops up in item frames, and placed containers and spawned mobs take it over.\n"
					+ "The recipe book does not use up items with a custom name.", TextPreview.itemComponent(workingStack, DataComponents.CUSTOM_NAME), true),
			new TextStudioScreen.Target("Item name", unnamed, 0xFF38BDF8,
				itemNameShown ? List.of("The item's own name, an anvil cannot remove it", "The item's own name, permanent", "The item's own name", "Permanent")
					: List.of("Not shown by this item", "Not shown"),
				itemNameFacts, itemNameShown
				? "Saves as item_name: what the item is called, as if it were an item of its own.\nAn anvil can only cover it with a custom name; once that is removed, the item name is back.\nNo name pops up in item frames or above spawned mobs."
					+ (custom != null ? "\nRemoves the custom name, which would hide it." : "")
				: "This item ignores item_name: the game makes its name from other data (potion, player head, book title, …).",
				TextPreview.itemComponent(unnamed, DataComponents.ITEM_NAME), itemNameShown));
		this.minecraft.gui.setScreen(new TextStudioScreen(this, initial, TextCapabilities.ITEM_NAME, name -> {
			boolean asItemName = target[0] == 1;
			if (asItemName) SetupKit.resetToDefault(workingStack, DataComponents.CUSTOM_NAME);
			selectedType = asItemName ? DataComponents.ITEM_NAME : DataComponents.CUSTOM_NAME;
			setTypedComponent(workingStack, selectedType, name);
			addPickerOpen = false;
			refreshComponentRows();
			updateDirtyButtons();
		}).withTargets(targets, target[0], i -> target[0] = i));
	}

	/** True for items that hand their custom name to what they place: containers and other nameable blocks, mobs. */
	private static boolean passesOnName(ItemStack stack) {
		if (stack.getItem() instanceof net.minecraft.world.item.BlockItem item && item.getBlock() instanceof net.minecraft.world.level.block.EntityBlock block) {
			var entity = block.newBlockEntity(net.minecraft.core.BlockPos.ZERO, item.getBlock().defaultBlockState());
			return entity instanceof net.minecraft.world.Nameable || entity instanceof net.minecraft.world.level.block.entity.SkullBlockEntity
				|| entity instanceof net.minecraft.world.level.block.entity.CommandBlockEntity;
		}
		return stack.getItem() instanceof net.minecraft.world.item.SpawnEggItem || stack.getItem() instanceof net.minecraft.world.item.MobBucketItem
			|| stack.getItem() instanceof net.minecraft.world.item.ArmorStandItem || stack.getItem() instanceof net.minecraft.world.item.BoatItem
			|| stack.getItem() instanceof net.minecraft.world.item.HangingEntityItem || stack.getItem() instanceof net.minecraft.world.item.CushionItem;
	}

	/** False for items whose name the game makes from other components (potions, player heads, colored shields, …). */
	private static boolean showsItemName(ItemStack unnamed) {
		ItemStack probe = unnamed.copy();
		probe.set(DataComponents.ITEM_NAME, Component.literal("itemstudio"));
		return probe.getHoverName().getString().equals("itemstudio");
	}

	private void openLore() {
		ItemLore current = workingStack.get(DataComponents.LORE);
		LoreText.openStudio(this, workingStack, current == null ? List.of() : current.lines(), lines -> {
			if (lines.isEmpty()) {
				workingStack.remove(DataComponents.LORE);
			} else {
				workingStack.set(DataComponents.LORE, new ItemLore(lines));
				selectedType = DataComponents.LORE;
			}
			addPickerOpen = false;
			refreshComponentRows();
			updateDirtyButtons();
		});
	}

	private boolean isOverTitle(double mx, double my) {
		int tx = panelX + 12 + 26;
		int titleW = Math.min(this.font.width(workingStack.getStyledHoverName()), titleMaxWidth());
		return mx >= tx - 2 && mx <= tx + titleW + 2 && my >= panelY + 8 && my <= panelY + 20;
	}

	/** Over the item id, the line below the title. */
	private boolean isOverItemId(double mx, double my, String id) {
		int tx = headerTextX();
		return mx >= tx && mx <= tx + Math.min(this.font.width(id) + ID_PENCIL_W, titleMaxWidth()) + 2 && my >= panelY + 22 && my <= panelY + 34;
	}

	/** Button width for a label: text plus padding, at least 18. */
	private int btnW(Component label) {
		return Math.max(18, this.font.width(label) + 14);
	}

	/** Width available for the title/subtitle: up to the Rename button left of the count stepper. */
	private int titleMaxWidth() {
		boolean compact = headerButtonsCompact();
		int buttonsW = compact ? COMPACT_BTN_W * 2 : RENAME_BTN_W + LORE_BTN_W;
		return Math.max(40, headerCountMinusX() - 8 - buttonsW - 4 - 8 - headerTextX());
	}

	private int headerCountMinusX() {
		return headerActionsX() - 16 - 6 - 28 - 16;
	}

	/** Rename / Lore shrink to icons when the full labels would leave the item name less than 90 px. */
	private boolean headerButtonsCompact() {
		return headerCountMinusX() - 8 - RENAME_BTN_W - 4 - LORE_BTN_W - 8 - headerTextX() < 90;
	}

	private void buildAddPicker() {
		EditBox pickerSearch = new EditBox(this.font, rightX + 8, rightY + 30, rightW - 16, 18, Component.translatable("ici.search.picker"));
		pickerSearch.setHint(Component.translatable("ici.search.picker"));
		pickerSearch.setValue(pickerSearchQuery);
		pickerSearch.setResponder(q -> {
			pickerSearchQuery = q;
			pickerScroll = 0;
			pickerEntries = ComponentCatalog.search(pickerSearchQuery);
		});
		this.addRenderableWidget(pickerSearch);
		pickerSearchBox = pickerSearch;

		pickerEntries = ComponentCatalog.search(pickerSearchQuery);
		pickerListX = rightX + 8;
		pickerListY = rightY + 54;
		pickerListW = rightW - 20; // room for the scrollbar, which sits at the pane edge like the left list's
		pickerListH = Math.max(40, rightH - 62);
	}

	private void buildComponentEditor() {
		activeModule = null;
		activeModuleCtx = null;

		if (selectedType == null) {
			buildStartPage();
			return;
		}

		HolderLookup.Provider registries = getRegistries();
		DataComponentPatch.SplitResult split = workingStack.getComponentsPatch().split();
		boolean noValue = split.removed().contains(selectedType);
		// an editor with a choice for "not set" stays usable
		boolean isRemoved = noValue && !startsUnset(selectedType);
		boolean isPatched = noValue || split.added().has(selectedType);
		Object currentVal = isRemoved ? null : workingStack.get(selectedType);
		boolean hasSpecialized = !isRemoved && EditorModules.hasSpecialized(selectedType, currentVal);

		int btnY = rightY + 32;
		int snbtW = 50;
		int rowRight = hasSpecialized ? rightX + rightW - snbtW - 8 - 4 : rightX + rightW - 8;
		boolean canRemove = !isRemoved && currentVal != null;
		// the text is only of interest while it is shown; the footer copies the component itself
		boolean canCopy = !isRemoved && currentVal != null && registries != null && (forceSnbtMode || !hasSpecialized);
		Component removeLbl = Component.translatable("ici.button.remove");
		Component copySnbtLbl = Component.translatable("ici.button.copy_snbt");
		Component resetLbl = Component.translatable("ici.button.reset_default");
		List<EditorLink> links = isRemoved ? List.of() : editorLinks(currentVal);
		int linksNeed = links.stream().mapToInt(l -> btnW(Component.literal(l.shortLabel())) + 4).sum();
		boolean linksInRow = rightX + 8 + linksNeed - 4 + (canRemove ? btnW(removeLbl) + 4 : 0) + (isPatched ? btnW(Component.literal("Reset")) + 4 : 0)
			+ (canCopy ? btnW(Component.literal("Copy")) + 4 : 0) <= rowRight;
		// Narrow panel, step by step until the row fits: "Reset Default" -> "Reset",
		// "Copy SNBT" -> "Copy" (the tooltip still says SNBT), "Remove" -> "✕"
		for (int step = 0; step <= 3; step++) {
			int need = (canRemove ? btnW(removeLbl) + 4 : 0) + (isPatched ? btnW(resetLbl) + 4 : 0)
				+ (canCopy ? btnW(copySnbtLbl) + 4 : 0) + (linksInRow ? linksNeed : 0);
			if (rightX + 8 + need - 4 <= rowRight) break;
			switch (step) {
				case 0 -> resetLbl = Component.literal("Reset");
				case 1 -> copySnbtLbl = Component.literal("Copy");
				case 2 -> removeLbl = Component.literal("✕");
				default -> { }
			}
		}
		int bx = rightX + 8;

		if (canRemove) {
			int w = btnW(removeLbl);
			this.addRenderableWidget(
				new StyledButton(bx, btnY, w, 17, removeLbl, () -> {
					workingStack.remove(selectedType);
					showToast(Component.translatable("ici.toast.removed", ComponentCodecHelper.getShortComponentId(selectedType)).getString(), false);
					rebuild();
				}, COL_ERROR).withTooltipComponent(Component.translatable("ici.button.remove.tooltip"))
			);
			bx += w + 4;
		}

		if (isPatched) {
			int w = btnW(resetLbl);
			this.addRenderableWidget(
				new StyledButton(bx, btnY, w, 17, resetLbl, () -> {
					resetComponentToDefault(selectedType);
					showToast(Component.translatable("ici.toast.reset_default").getString(), false);
					rebuild();
				}, COL_WARN).withTooltipComponent(Component.translatable("ici.button.reset_default.tooltip"))
			);
			bx += w + 4;
		}

		if (canCopy) {
			int w = btnW(copySnbtLbl);
			this.addRenderableWidget(
				new StyledButton(bx, btnY, w, 17, copySnbtLbl, () -> {
					String snbt = ComponentCodecHelper.encodeToSnbt(selectedType, currentVal, registries);
					this.minecraft.keyboardHandler.setClipboard(snbt);
					showToast(Component.translatable("ici.toast.copied_snbt").getString(), false);
				}).withTooltipComponent(Component.translatable("ici.button.copy_snbt.tooltip"))
			);
			bx += w + 4;
		}

		if (linksInRow) {
			boolean full = bx - 4 + links.stream().mapToInt(l -> btnW(Component.literal(l.label())) + 4).sum() <= rowRight;
			for (EditorLink link : links) {
				int w = btnW(Component.literal(full ? link.label() : link.shortLabel()));
				addEditorLink(link, bx, btnY, w, 17);
				bx += w + 4;
			}
		}

		if (hasSpecialized) {
			this.addRenderableWidget(
				new StyledButton(
					rightX + rightW - snbtW - 8,
					btnY,
					snbtW,
					17,
					Component.translatable(forceSnbtMode ? "ici.button.ui_mode" : "ici.button.snbt_mode"),
					() -> {
						forceSnbtMode = !forceSnbtMode;
						rebuild();
					},
					COL_ACCENT
				).setHighlighted(forceSnbtMode)
					.withTooltipComponent(Component.translatable("ici.button.snbt_toggle.tooltip"))
			);
		}

		editorBodyX = rightX + 8;
		editorBodyY = rightY + 60;
		editorBodyW = rightW - 16;
		if (!linksInRow && !links.isEmpty()) {
			int w = (editorBodyW - 4 * (links.size() - 1)) / links.size();
			for (int i = 0; i < links.size(); i++) addEditorLink(links.get(i), editorBodyX + i * (w + 4), editorBodyY - 2, w, 18);
			editorBodyY += 22;
		}
		RelatedComponents.Related needs = isRemoved ? null : RelatedComponents.missing(selectedType, workingStack);
		if (needs != null) {
			String id = ComponentCodecHelper.getShortComponentId(needs.type());
			String label = "+ " + id + " (needed)";
			this.addRenderableWidget(new StyledButton(editorBodyX, editorBodyY - 2, editorBodyW, 18, Component.literal(label),
				() -> addComponentFromCatalog(ComponentCatalog.getInfo(needs.type())), COL_WARN).withHelp(linkHelp("+ Add " + id, needs.why(), null)));
			editorBodyY += 22;
		}
		// a component that does nothing alone, such as glider: offer the setup that adds the rest
		for (ItemSetup setup : isRemoved ? List.<ItemSetup>of() : ItemSetups.all()) {
			String missing = setup.missing(workingStack);
			if (setup.mainComponent() != selectedType || missing == null && !(currentVal instanceof net.minecraft.util.Unit)) continue;
			String label = "✦ " + setup.name + " Setup…";
			if (missing != null && this.font.width(label + " (" + missing + ")") <= editorBodyW - 10) label += " (" + missing + ")";
			this.addRenderableWidget(new StyledButton(editorBodyX, editorBodyY - 2, editorBodyW, 18, Component.literal(label), () -> openSetup(setup), missing != null ? COL_WARN : 0xFFA78BFA)
				.withHelp(setupHelp(setup, missing)));
			editorBodyY += 22;
		}
		// what a component says about the entity is only a part of what can be set
		var released = isRemoved ? null : de.cubenation.itemstudio.entity.ItemLook.entityFor(selectedType, workingStack);
		if (released != null) {
			this.addRenderableWidget(new StyledButton(editorBodyX, editorBodyY - 2, editorBodyW, 18, Component.literal("✦ Open Entity Studio…"), this::openEntityStudio, 0xFFA78BFA)
				.withHelp(linkHelp("✦ Open Entity Studio", "Everything about this " + released.getDescription().getString() + " in one place: looks, name, behaviour, equipment and more. It is saved in entity_data.", null)));
			editorBodyY += 22;
			var data = de.cubenation.itemstudio.entity.ItemLook.withoutOverride(selectedType, workingStack);
			if (data != null) {
				String label = "⚠ entity_data wins: use this value";
				this.addRenderableWidget(new StyledButton(editorBodyX, editorBodyY - 2, editorBodyW, 18, Component.literal(label), () -> {
					setEntityData(released, data);
					rebuild();
				}, COL_WARN).withHelp(linkHelp("⚠ entity_data sets something else", "The game applies entity_data after this component, so the value here has no effect. This removes the other value from entity_data.", null)));
				editorBodyY += 22;
			}
		}
		editorBodyH = Math.max(60, rightY + rightH - 8 - editorBodyY); // the same gap as at the sides

		if (isRemoved || registries == null) {
			return;
		}

		DataComponentType<?> typeRef = selectedType;
		activeModule = EditorModules.resolve(typeRef, currentVal, forceSnbtMode);
		if (editorScrollType != typeRef) {
			editorScrollType = typeRef;
			editorScroll = 0;
		}
		int paneTop = editorBodyY - 4;
		editorPane = new ScrollPane(rightX, paneTop, rightW, rightY + rightH - paneTop);
		var paneAdder = editorPane.adder(this::addRenderableWidget);
		int[] bottom = {0};
		activeModuleCtx = new ComponentEditorModule.EditorContext(
			this.font,
			registries,
			typeRef,
			currentVal,
			w -> {
				paneAdder.accept(w);
				bottom[0] = Math.max(bottom[0], w.getY() + w.getHeight());
			},
			newValue -> {
				setTypedComponent(workingStack, typeRef, newValue);
				refreshComponentRows();
				updateDirtyButtons();
			},
			msg -> showToast(msg, false),
			this::rebuild,
			() -> workingStack
		);
		String limit = de.cubenation.itemstudio.editor.ItemLimits.warning(typeRef, workingStack);
		if (limit != null) {
			int top = editorBodyY - editorScroll;
			int used = new FormBuilder(this.font, activeModuleCtx.addWidget(), editorBodyX, top, editorBodyW).warning(limit).y() + 2 - top;
			editorBodyY += used;
			editorBodyH = Math.max(60, editorBodyH - used);
		}
		activeModule.build(activeModuleCtx, editorBodyX, editorBodyY - editorScroll, editorBodyW, editorBodyH);
		// the pane adds 8 px below its content; editors that fill their area already leave 8
		int clamped = editorPane.finish(bottom[0] - 4, editorScroll, v -> {
			editorScroll = v;
			rebuild();
		});
		if (clamped != editorScroll) {
			editorScroll = clamped;
			rebuild();
		}
	}

	/** Button from a component's editor to a setup that covers it, or to a component that works with it. */
	private record EditorLink(String label, String shortLabel, String tooltip, int color, Runnable open) {
	}

	private List<EditorLink> editorLinks(Object currentVal) {
		List<EditorLink> out = new ArrayList<>();
		for (ItemSetup setup : ItemSetups.linkedTo(selectedType, workingStack)) {
			// one that must add something missing gets its own row below
			if (setup.mainComponent() == selectedType && (setup.missing(workingStack) != null || currentVal instanceof net.minecraft.util.Unit)) continue;
			out.add(new EditorLink("✦ " + setup.name + " Setup…", "✦ " + setup.name, setupHelp(setup, null), 0xFFA78BFA, () -> openSetup(setup, selectedType)));
		}
		for (RelatedComponents.Related related : RelatedComponents.of(selectedType, workingStack)) {
			String id = ComponentCodecHelper.getShortComponentId(related.type());
			boolean present = isComponentPresent(related.type());
			if (!present && !related.addable()) continue;
			String label = (present ? "→ " : "+ ") + id;
			out.add(new EditorLink(label, label, linkHelp(present ? "→ Switch to " + id : "+ Add " + id, related.why() + (present ? ""
				: related.type() == DataComponents.CUSTOM_NAME ? "\n> Starts with the current name." : startsUnset(related.type()) ? "" : "\n> Starts with a sample value."), null), 0, () -> {
				if (present) {
					selectedType = related.type();
					forceSnbtMode = false;
					rebuild();
				} else {
					addComponentFromCatalog(ComponentCatalog.getInfo(related.type()));
				}
			}));
		}
		return out;
	}

	private void addEditorLink(EditorLink link, int x, int y, int w, int h) {
		String label = btnW(Component.literal(link.label())) <= w ? link.label() : link.shortLabel();
		this.addRenderableWidget(new StyledButton(x, y, w, h, Component.literal(label), link.open(), link.color()).withHelp(link.tooltip()));
	}

	/** Tooltip of every button that leads to another component or a setup: what a click does (with the sign of the button) and why. */
	private static String linkHelp(String title, String why, String components) {
		return "## " + title + "\n> " + why + (components == null || components.isEmpty() ? "" : "\n* " + components);
	}

	/** @param missing what the setup would add for the component to work, or null */
	private static String setupHelp(ItemSetup setup, String missing) {
		String all = setup.linkedComponents().stream().map(ComponentCodecHelper::getShortComponentId).collect(java.util.stream.Collectors.joining(", "));
		return linkHelp("✦ Open " + setup.name + " Setup", (missing != null ? ComponentCodecHelper.getShortComponentId(setup.mainComponent()) + " alone does nothing: it " + missing + ".\n> " : "")
			+ (all.isEmpty() ? "Edits everything that belongs together." : "Edits everything that belongs together:"), all);
	}

	private StyledButton applyBtn;
	private StyledButton resetBtn;
	private StyledButton headerMinusBtn;
	private StyledButton headerPlusBtn;
	private boolean canApplySync = false;

	private void updateDirtyButtons() {
		// Clamp stack count if max_stack_size was lowered, and live-sync header -/+ buttons
		int max = Math.max(1, workingStack.getMaxStackSize());
		if (workingStack.getCount() > max) {
			workingStack.setCount(max);
		}
		if (headerMinusBtn != null) {
			headerMinusBtn.active = workingStack.getCount() > 1;
		}
		if (headerPlusBtn != null) {
			headerPlusBtn.active = workingStack.getCount() < max;
			headerPlusBtn.withTooltipText("Increase stack count (max " + max + ")");
		}
		if (headerCountBox != null) {
			headerCountBox.setTooltip(countTooltip());
		}

		boolean dirty = hasUnsavedChanges();
		if (applyBtn != null) {
			applyBtn.active = canApplySync && dirty;
		}
		if (resetBtn != null) {
			resetBtn.active = dirty;
		}
	}

	private void buildFooter() {
		int fy = panelY + panelH - footerH + 7;
		boolean dirty = hasUnsavedChanges();
		int applyW;
		if (nestedSave != null) {
			canApplySync = true;
			applyW = 0;
			applyBtn = new StyledButton(applyX(), panelY + 13, applyW(), 18, Component.literal("Save to parent"), () -> {
				commitPendingCount();
				nestedSave.accept(workingStack.copy());
				this.minecraft.gui.setScreen(this.parent);
			}, COL_OK).withTooltipText("Write this item back into " + nestedLabel + " (the outer item still has to be applied there)");
			applyBtn.active = dirty;
			this.addRenderableWidget(applyBtn);
		} else {
			applyW = buildSyncApplyButton(fy, dirty);
		}
		buildFooterRest(fy, dirty, applyW);
	}

	private int buildSyncApplyButton(int fy, boolean dirty) {
		SyncHandler.SyncStatus status = SyncHandler.resolveStatus(this.minecraft, slotTarget);
		canApplySync = status.canApply();
		int applyW = 0;
		applyBtn = new StyledButton(
			applyX(),
			panelY + 13,
			applyW(),
			18,
			Component.literal(status.canApply() ? "Apply" : "Read-only"),
			() -> {
				HolderLookup.Provider registries = getRegistries();
				if (registries == null) {
					showToast("Registry unavailable.", true);
					return;
				}
				commitPendingCount();
				SyncHandler.ApplyResult res = SyncHandler.apply(this.minecraft, slotTarget, originalStack, workingStack, registries);
				showToast(res.message(), !res.success());
				if (res.success()) {
					// The applied state is the new baseline: Apply/Reset turn inactive and closing no longer warns.
					originalStack = workingStack.copy();
					confirmCloseUntilMs = 0L;
					updateDirtyButtons();
					if (ModConfig.get().closeAfterApply) {
						this.onClose();
					}
				}
			},
			status.canApply() ? COL_OK : 0
		).withTooltipText(status.applyButtonText() + "\n" + status.reasonTooltip());
		applyBtn.active = canApplySync && dirty;
		this.addRenderableWidget(applyBtn);
		return applyW;
	}

	private void buildFooterRest(int fy, boolean dirty, int applyW) {
		int bx = panelX + 8;
		// the library sits at the right end, the copy buttons share the room up to it
		boolean tight = panelW < 480;
		Component libraryLabel = Component.literal(tight ? "+ Library" : "Save to Library…");
		Component giveLabel = tight ? Component.literal("/give") : Component.translatable("ici.button.copy_give");
		int giveW = tight ? btnW(giveLabel) : 80;
		Component resetLabel = Component.translatable("ici.button.reset_all");
		int resetW = btnW(resetLabel);
		resetBtn = new StyledButton(bx, fy, resetW, 20, resetLabel, () -> {
			workingStack = originalStack.copy();
			multiSelectedTypes.clear();
			showToast(Component.translatable("ici.toast.reverted").getString(), false);
			rebuild();
		}, COL_WARN).withTooltipComponent(Component.translatable("ici.button.reset_all.tooltip"));
		resetBtn.active = dirty;
		this.addRenderableWidget(resetBtn);
		bx += resetW + 4;

		// a component that is gone from the item has no row any more to untick it
		DataComponentPatch.SplitResult patch = workingStack.getComponentsPatch().split();
		multiSelectedTypes.removeIf(type -> !workingStack.has(type) && !patch.removed().contains(type));
		int multiCount = multiSelectedTypes.size();

		// a narrow window needs the room for the buttons of the ticked components
		boolean all = !tight || multiCount == 0;
		int libraryX = panelX + panelW - 8 - (all ? btnW(libraryLabel) : -4);
		if (all) {
			this.addRenderableWidget(new StyledButton(bx, fy, giveW, 20, giveLabel, () -> {
				HolderLookup.Provider registries = getRegistries();
				if (registries != null) {
					String cmd = ComponentCodecHelper.buildGiveCommand(workingStack, registries);
					this.minecraft.keyboardHandler.setClipboard(cmd);
					boolean refused = SyncHandler.wearsAndStacks(workingStack);
					showToast(refused ? "Copied, but: " + SyncHandler.COMMANDS_REFUSE : Component.translatable("ici.toast.copied_give").getString(), refused);
				}
			}).withTooltipComponent(Component.translatable("ici.button.copy_give.tooltip")));
			bx += giveW + 4;
		}

		// Component clipboard: Copy <open component> and Copy All, or the actions for the ticked ones; Paste (M)
		// (without the number in a narrow window, the tooltip has it)
		Component pasteLabel = Component.literal(tight ? "Paste" : "Paste (" + ComponentClipboard.size() + ")");
		int pasteW = ComponentClipboard.isEmpty() ? 0 : btnW(pasteLabel) + 4;
		if (multiCount > 0) {
			Set<DataComponentType<?>> types = Set.copyOf(multiSelectedTypes);
			// the names, since a filter can hide ticked rows
			String names = multiSelectedTypes.stream().map(ComponentCodecHelper::getShortComponentId)
				.collect(java.util.stream.Collectors.joining(", "));
			bx += copyButton(bx, fy, 56, "Copy (" + multiCount + ")", COL_OK,
				"Copy the ticked components, to paste them onto another item:\n" + names, () -> buildPatchForTypes(types)) + 4;
			Component removeLabel = Component.literal("Remove (" + multiCount + ")");
			int removeW = btnW(removeLabel);
			this.addRenderableWidget(new StyledButton(bx, fy, removeW, 20, removeLabel, () -> {
				types.forEach(workingStack::remove);
				multiSelectedTypes.clear();
				showToast("Removed " + types.size() + (types.size() == 1 ? " component." : " components."), false);
				rebuild();
			}, COL_ERROR).withTooltipText("Remove the ticked components from the item:\n" + names));
			bx += removeW + 4;

			// the short label, or no Paste, where the room up to the library is too small
			Component defaultLabel = Component.literal("Reset Default (" + multiCount + ")");
			Component defaultShort = Component.literal("Reset (" + multiCount + ")");
			int room = libraryX - 4 - bx;
			if (btnW(defaultShort) + pasteW > room) pasteW = 0;
			if (btnW(defaultLabel) + pasteW > room) defaultLabel = defaultShort;
			int defaultW = btnW(defaultLabel);
			StyledButton defaultBtn = new StyledButton(bx, fy, defaultW, 20, defaultLabel, () -> {
				types.forEach(this::resetComponentToDefault);
				multiSelectedTypes.clear();
				showToast(Component.translatable("ici.toast.reset_default").getString(), false);
				rebuild();
			}, COL_WARN).withTooltipText("Give the ticked components the values of the plain item; added ones are removed:\n" + names);
			defaultBtn.active = types.stream().anyMatch(type -> patch.added().has(type) || patch.removed().contains(type));
			this.addRenderableWidget(defaultBtn);
			bx += defaultW + 4;
		} else if (selectedType != null && !addPickerOpen) {
			DataComponentType<?> type = selectedType;
			String name = ComponentCodecHelper.getShortComponentId(type);
			Component label = Component.literal("Copy " + name);
			int room = libraryX - 4 - bx - 60 - pasteW;
			// just "Copy" where hardly anything of the name would be left
			String shown = btnW(label) > room && room < 80 ? "Copy" : label.getString();
			bx += copyButton(bx, fy, Math.min(btnW(Component.literal(shown)), room), shown, COL_OK,
				"Copy only " + name + ", to paste it onto another item (tick several in the list to copy them together)",
				() -> buildPatchForTypes(Set.of(type))) + 4;
		}
		if (multiCount == 0) {
			bx += copyButton(bx, fy, 56, "Copy All", 0, "Copy all custom components, to paste them onto another item "
				+ "(tick some in the list to copy only those)", () -> workingStack.getComponentsPatch()) + 4;
		}

		if (pasteW > 0) {
			int n = ComponentClipboard.size();
			this.addRenderableWidget(
				new StyledButton(bx, fy, Math.min(btnW(pasteLabel), libraryX - 4 - bx), 20, pasteLabel, () -> {
					// rebuilt from data against the current server's registries (see ComponentClipboard)
					java.util.List<String> failed = new java.util.ArrayList<>();
					workingStack.applyComponents(ComponentClipboard.toPatch(getRegistries(), failed));
					if (failed.isEmpty()) {
						showToast("Pasted " + n + " component(s)!", false);
					} else {
						showToast("Skipped " + failed.size() + ": " + failed.getFirst(), true);
					}
					rebuild();
				}, COL_ACCENT).withTooltipText("Merge the " + n + " copied component(s) onto this item")
			);
		}

		// words instead of the bookshelf: that one opens the library everywhere else
		if (all) this.addRenderableWidget(new StyledButton(libraryX, fy, btnW(libraryLabel), 20, libraryLabel, () ->
			this.minecraft.gui.setScreen(new SaveToLibraryScreen(this, workingStack, saved -> showToast(saved.message(), saved.error())))
		).withTooltipText("Save this item in a folder of the library"));

		this.addRenderableWidget(
			new StyledButton(panelX + panelW - 8 - CLOSE_W, panelY + 13, CLOSE_W, 18, Component.translatable("ici.button.close"), this::onClose)
				.withTooltipComponent(Component.translatable("ici.button.close.tooltip"))
		);
	}

	/** A footer button that puts components on the component clipboard; returns its width. */
	private int copyButton(int x, int y, int w, String label, int accent, String tooltip, java.util.function.Supplier<DataComponentPatch> components) {
		this.addRenderableWidget(new StyledButton(x, y, w, 20, Component.literal(label), () -> {
			DataComponentPatch patch = components.get();
			if (patch.isEmpty()) {
				showToast("No components to copy.", true);
				return;
			}
			ComponentClipboard.copy(patch, getRegistries());
			var split = patch.split();
			DataComponentType<?> only = (split.added().isEmpty() ? split.removed() : split.added().keySet()).iterator().next();
			showToast(patch.size() == 1 && !label.equals("Copy All")
				? "Copied component: " + ComponentCodecHelper.getShortComponentId(only)
				: "Copied " + patch.size() + " components!", false);
			rebuild();
		}, accent).withTooltipText(tooltip));
		return w;
	}

	@SuppressWarnings("unchecked")
	private DataComponentPatch buildPatchForTypes(Set<DataComponentType<?>> types) {
		DataComponentPatch.Builder builder = DataComponentPatch.builder();
		DataComponentPatch.SplitResult split = workingStack.getComponentsPatch().split();
		for (DataComponentType<?> type : types) {
			if (split.removed().contains(type)) {
				builder.remove(type);
			} else {
				Object val = workingStack.get(type);
				if (val != null) {
					builder.set((DataComponentType<Object>) type, val);
				}
			}
		}
		return builder.build();
	}

	@SuppressWarnings("unchecked")
	private static <T> void setTypedComponent(ItemStack stack, DataComponentType<T> type, Object value) {
		stack.set(type, (T) value);
	}

	private void resetComponentToDefault(DataComponentType<?> type) {
		Object def = workingStack.getPrototype().get(type);
		if (def != null) {
			setTypedComponent(workingStack, type, def);
		} else {
			workingStack.remove(type);
		}
	}

	private boolean isComponentPresent(DataComponentType<?> type) {
		if (type == null || workingStack == null) {
			return false;
		}
		DataComponentPatch.SplitResult split = workingStack.getComponentsPatch().split();
		if (split.removed().contains(type)) {
			return false;
		}
		return split.added().has(type) || workingStack.getComponents().has(type);
	}

	private boolean hasUnsavedChanges() {
		return !ItemStack.matches(originalStack, workingStack);
	}

	private HolderLookup.Provider getRegistries() {
		if (this.minecraft != null && this.minecraft.level != null) {
			return this.minecraft.level.registryAccess();
		}
		return null;
	}

	private int countAllComponents() {
		Set<DataComponentType<?>> all = new LinkedHashSet<>();
		DataComponentMap map = workingStack.getComponents();
		all.addAll(map.keySet());
		DataComponentPatch.SplitResult split = workingStack.getComponentsPatch().split();
		all.addAll(split.added().keySet());
		all.addAll(split.removed());
		all.removeIf(ComponentCodecHelper::isInternal);
		return all.size();
	}

	private int countChangedComponents() {
		DataComponentPatch.SplitResult split = workingStack.getComponentsPatch().split();
		return (int) java.util.stream.Stream.concat(split.added().keySet().stream(), split.removed().stream())
			.filter(type -> !ComponentCodecHelper.isInternal(type)).count();
	}

	private void refreshComponentRows() {
		HolderLookup.Provider registries = getRegistries();
		DataComponentPatch.SplitResult split = workingStack.getComponentsPatch().split();
		Set<DataComponentType<?>> types = new LinkedHashSet<>();

		types.addAll(split.added().keySet());
		types.addAll(split.removed());
		if (showDefaults) {
			types.addAll(workingStack.getComponents().keySet());
		}
		types.removeIf(ComponentCodecHelper::isInternal);

		String q = listSearchQuery == null ? "" : listSearchQuery.trim();
		List<ComponentRow> rows = new ArrayList<>();

		for (DataComponentType<?> type : types) {
			String shortId = ComponentCodecHelper.getShortComponentId(type);
			String fullId = ComponentCodecHelper.getComponentId(type);
			if (!q.isEmpty() && de.cubenation.itemstudio.SearchRank.of(q, shortId, fullId) == de.cubenation.itemstudio.SearchRank.NONE) {
				continue;
			}

			RowKind kind;
			String preview;
			if (split.removed().contains(type)) {
				kind = RowKind.REMOVED;
				preview = "(removed)";
			} else {
				kind = !split.added().has(type) ? RowKind.DEFAULT
					: workingStack.getPrototype().has(type) ? RowKind.CHANGED : RowKind.ADDED;
				Object val = workingStack.get(type);
				if (val != null && registries != null && type.codec() != null) {
					preview = ComponentCodecHelper.encodeToSnbt(type, val, registries);
				} else {
					preview = String.valueOf(val);
				}
			}
			rows.add(new ComponentRow(type, shortId, preview, kind));
		}

		rows.sort(Comparator.comparingInt((ComponentRow r) -> q.isEmpty() ? 0 : de.cubenation.itemstudio.SearchRank.of(q, r.shortId()))
			.thenComparingInt(r -> r.kind().order()).thenComparing(ComponentRow::shortId));
		visibleRows = rows;
		if (defaultsBtn != null) defaultsBtn.setMessage(defaultsLabel());
	}

	private Component defaultsLabel() {
		return Component.literal(defaultsPrefix + "+" + (countAllComponents() - countChangedComponents()) + " defaults");
	}

	/**
	 * True for components whose editor also works without a value ("not set", an empty list, nothing chosen). Adding them changes nothing
	 * yet, so no made-up value looks like the default of the game.
	 */
	private boolean startsUnset(DataComponentType<?> type) {
		return type == DataComponents.ENCHANTMENT_GLINT_OVERRIDE || type == DataComponents.TOOLTIP_STYLE
			|| type == DataComponents.CAN_BREAK || type == DataComponents.CAN_PLACE_ON
			|| type == DataComponents.DAMAGE_RESISTANT || type == DataComponents.REPAIRABLE
			// what the item has by itself is shown as removed instead, with the way back
			|| !workingStack.getPrototype().has(type) && (type == DataComponents.ENTITY_DATA || type == DataComponents.BLOCK_ENTITY_DATA
				|| type == DataComponents.NOTE_BLOCK_SOUND || type == DataComponents.USE_REMAINDER || type == DataComponents.SULFUR_CUBE_CONTENT
				|| type == DataComponents.CONTAINER_LOOT || type == DataComponents.TRIM || EditorModules.isChoice(type));
	}

	private void addComponentFromCatalog(ComponentCatalog.Entry entry) {
		if (isComponentPresent(entry.type())) {
			selectedType = entry.type();
			addPickerOpen = false;
			forceSnbtMode = false;
			rebuild();
			return;
		}

		HolderLookup.Provider registries = getRegistries();
		if (registries == null) {
			return;
		}
		if (workingStack.getPrototype().has(entry.type())) {
			// removed before: back to what the item has by itself
			resetComponentToDefault(entry.type());
			selectedType = entry.type();
			addPickerOpen = false;
			forceSnbtMode = false;
			showToast(Component.translatable("ici.toast.added", entry.shortId()).getString(), false);
			rebuild();
			return;
		}
		var parsed = ComponentCodecHelper.decodeFromSnbt(entry.type(), entry.defaultSnbt(), registries);
		if (startsUnset(entry.type())) {
			// nothing is chosen yet: the editor opens on "not set"
			selectedType = entry.type();
			addPickerOpen = false;
			forceSnbtMode = false;
			rebuild();
		} else if (parsed.result().isPresent()) {
			// a custom name starts as the name the item shows now, instead of covering it with a sample
			setTypedComponent(workingStack, entry.type(), entry.type() == DataComponents.CUSTOM_NAME ? workingStack.getHoverName() : parsed.result().get());
			if (entry.type() == DataComponents.MAX_DAMAGE) {
				// the game refuses items that wear out and stack
				DurabilityForm durability = new DurabilityForm();
				durability.load(workingStack, 1);
				durability.apply(workingStack);
			}
			selectedType = entry.type();
			addPickerOpen = false;
			forceSnbtMode = false;
			showToast(Component.translatable("ici.toast.added", entry.shortId()).getString(), false);
			rebuild();
		} else {
			selectedType = entry.type();
			addPickerOpen = false;
			forceSnbtMode = true;
			showToast("SNBT template fallback — please edit manually.", true);
			rebuild();
		}
	}

	private void showToast(String msg, boolean isError) {
		this.toastMessage = msg;
		this.toastIsError = isError;
		this.toastUntilMs = System.currentTimeMillis() + 4500L;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		ensureInitialized();
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		StudioScreen.drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER);

		graphics.fill(panelX + 1, panelY + headerH, panelX + panelW - 1, panelY + headerH + 1, COL_BORDER);
		renderHeader(graphics, mouseX, mouseY);

		// the list and its head (search, defaults) share one frame
		StudioScreen.drawPanel(graphics, listX - 2, listY - 22, listW + 4, listH + 24, COL_BG_PANEL);
		graphics.fill(listX - 1, listY - 21, listX + listW + 1, listY - 2, 0x880B1120);
		graphics.fill(listX - 1, listY - 2, listX + listW + 1, listY - 1, COL_BORDER);
		renderComponentList(graphics, mouseX, mouseY);

		StudioScreen.drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANEL);
		if (addPickerOpen) {
			renderAddPicker(graphics, mouseX, mouseY);
		} else {
			renderEditorHeader(graphics, mouseX, mouseY);
			if (activeModule != null && activeModuleCtx != null) {
				editorPane.enableScissor(graphics);
				activeModule.renderExtras(graphics, activeModuleCtx, editorBodyX, editorBodyY - editorScroll, editorBodyW, editorBodyH, mouseX, mouseY);
				graphics.disableScissor();
			}
		}

		graphics.fill(panelX + 1, panelY + panelH - footerH, panelX + panelW - 1, panelY + panelH - footerH + 1, COL_BORDER);

		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		drawCountLock(graphics);
		if (!addPickerOpen && selectedType == null && startPane != null) startPane.renderScrollbar(graphics, startScroll);
		if (!addPickerOpen && activeModule != null && editorPane != null) editorPane.renderScrollbar(graphics, editorScroll);

		if (toastMessage != null && System.currentTimeMillis() < toastUntilMs) {
			int tw = Math.min(panelW - 40, this.font.width(toastMessage) + 20);
			int tx = panelX + (panelW - tw) / 2;
			int ty = panelY + panelH - footerH - 24;
			int bg = toastIsError ? 0xEE7F1D1D : 0xEE14532D;
			int border = toastIsError ? COL_ERROR : COL_OK;
			StudioScreen.drawPanel(graphics, tx, ty, tw, 18, bg, border);
			graphics.centeredText(this.font, toastMessage, tx + tw / 2, ty + 5, COL_TEXT_PRIMARY);
		}
	}

	private static String compactSyncBadge(SyncHandler.SyncMode mode) {
		return switch (mode) {
			case CREATIVE_PACKET -> "● Creative";
			case COMMAND_ITEM_MODIFY -> "● /item";
			case READ_ONLY -> "● ReadOnly";
		};
	}

	private void renderHeader(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int ix = panelX + 12;
		int iy = panelY + 12;
		boolean iconHovered = mouseX >= ix - 2 && mouseX <= ix + 18 && mouseY >= iy - 2 && mouseY <= iy + 18;
		StudioScreen.drawPanel(graphics, ix - 2, iy - 2, 20, 20, 0xFF0B1120, iconHovered ? COL_ACCENT : COL_BORDER);
		graphics.item(workingStack, ix, iy);
		// the pencil is always visible: the icon is clickable (change the item model)
		// and moves to the top corner when the durability bar needs the bottom
		int penY = workingStack.isBarVisible() ? iy - 2 : iy + 9;
		graphics.itemDecorations(this.font, workingStack, ix, iy, "");
		graphics.fill(ix + 10, penY, ix + 18, penY + 9, 0xCC0B1120);
		graphics.text(this.font, "\u270e", ix + 11, penY + 1, iconHovered ? COL_ACCENT : COL_MUTED);
		if (iconHovered) {
			List<Component> tip = new ArrayList<>(TextPreview.tooltip(workingStack));
			tip.add(Component.empty());
			HelpText.show(graphics, this.font, tip, "Click: Change how the item looks (item_model)\nRight-click: Durability"
				+ (workingStack.has(DataComponents.MAX_DAMAGE) ? " (" + DurabilityForm.left(workingStack) + ")" : ""), mouseX, mouseY);
		}

		if (headerCountBox != null && headerCountBox.isHovered() && !countLocked()) {
			HelpText.show(graphics, this.font, List.of(), "## Stack count (max stack size " + Math.max(1, workingStack.getMaxStackSize()) + ")\n"
				+ "Wheel: Change the count (scroll again at the max to go above it)\n"
				+ "Right-click: Fill to the max stack size\n"
				+ "Above the max (up to 99) Enter, right-click or Apply raises max_stack_size", mouseX, mouseY);
		}

		int py = panelY + 13;

		// Unified Count Stepper center box [-  ×N  +]
		int studioX = headerActionsX();
		int countBoxW = 28;
		int stepBtnW = 16;
		int countPlusX = studioX - stepBtnW - 6;
		int countBoxX = countPlusX - countBoxW;
		int countMinusX = countBoxX - stepBtnW;

		// Truncate title & subtitle cleanly before the count stepper so long IDs never overlap
		int maxTextW = titleMaxWidth();
		Identifier itemId = BuiltInRegistries.ITEM.getKey(workingStack.getItem());
		// the name as the tooltip shows it: rarity color, a custom name in italics, own formatting
		Component title = workingStack.getStyledHoverName();
		boolean cut = this.font.width(title) > maxTextW;
		graphics.text(this.font, cut ? net.minecraft.locale.Language.getInstance().getVisualOrder(net.minecraft.network.chat.FormattedText.composite(
			this.font.substrByWidth(title, Math.max(0, maxTextW - this.font.width("..."))), Component.literal("..."))) : title.getVisualOrderText(),
			ix + 26, panelY + 10, COL_TEXT_PRIMARY);
		if (isOverTitle(mouseX, mouseY)) {
			// the full name when the header cuts it
			HelpText.show(graphics, this.font, cut ? List.of(title) : List.of(), "Click: Rename it\nRight-click: Change the lore", mouseX, mouseY);
		}
		String idStr = itemId.toString();
		String idShown = trimText(idStr, maxTextW - ID_PENCIL_W);
		boolean overId = isOverItemId(mouseX, mouseY, idStr);
		graphics.text(this.font, idShown, ix + 26, panelY + 24, overId ? COL_ACCENT : COL_MUTED);
		graphics.text(this.font, "\u270e", ix + 26 + this.font.width(idShown) + 3, panelY + 24, overId ? COL_ACCENT : COL_MUTED);
		if (overId) {
			HelpText.show(graphics, this.font, idShown.equals(idStr) ? List.of() : List.of(Component.literal(idStr)),
				"Change the item, your changes are kept", mouseX, mouseY);
		}
	}

	private void renderComponentList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.enableScissor(listX, listY, listX + listW, listY + listH);
		int maxScroll = Math.max(0, visibleRows.size() * LIST_ROW_H - listH);
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));

		if (visibleRows.isEmpty()) {
			graphics.centeredText(this.font, listSearchQuery.isBlank() ? Component.translatable("ici.list.empty") : Component.literal("Nothing found"), listX + listW / 2, listY + 18, COL_MUTED);
		} else {
			int y = listY - (int) listScroll;
			for (ComponentRow row : visibleRows) {
				if (y + LIST_ROW_H >= listY && y <= listY + listH) {
					boolean selected = row.type() == selectedType && !addPickerOpen;
					boolean multiSel = multiSelectedTypes != null && multiSelectedTypes.contains(row.type());
					boolean hovered = mouseX >= listX && mouseX <= listX + listW
						&& mouseY >= Math.max(y, listY) && mouseY <= Math.min(y + LIST_ROW_H, listY + listH);
					if (selected) {
						graphics.fill(listX, y, listX + listW, y + LIST_ROW_H - 1, COL_BG_ROW_SELECTED);
					} else if (multiSel) {
						graphics.fill(listX, y, listX + listW, y + LIST_ROW_H - 1, 0x553B82F6);
					} else if (hovered) {
						graphics.fill(listX, y, listX + listW, y + LIST_ROW_H - 1, COL_BG_ROW_HOVER);
					}
					drawCheckbox(graphics, listX + 5, y + 9, multiSel, hovered && mouseX < listX + CHECK_ZONE);

					int nameW = listW - CHECK_ZONE - 6;
					if (row.kind() != RowKind.DEFAULT) {
						nameW -= drawBadge(graphics, row, listX + listW - 6, y + 2, hovered, mouseX, mouseY) + 4;
					}
					graphics.text(this.font, trimText(row.shortId(), nameW), listX + CHECK_ZONE + 1, y + 4, COL_TEXT_PRIMARY);
					graphics.text(this.font, trimText(row.preview(), listW - CHECK_ZONE - 6), listX + CHECK_ZONE + 1, y + 15, COL_MUTED);
				}
				y += LIST_ROW_H;
			}
		}
		graphics.disableScissor();
		drawScrollbar(graphics, listX + listW - 3, listY + 2, listH - 4, listScroll, maxScroll);
	}

	/** The badge of a row, ending at right; returns its width. */
	private int drawBadge(GuiGraphicsExtractor g, ComponentRow row, int right, int y, boolean rowHovered, int mouseX, int mouseY) {
		RowKind kind = row.kind();
		String text = listW < 200 ? kind.symbol : kind.label;
		int w = this.font.width(text) + 6;
		int x = right - w;
		StudioScreen.drawPanel(g, x, y, w, 12, (kind.color & 0xFFFFFF) | 0x33000000, (kind.color & 0xFFFFFF) | 0x88000000);
		g.text(this.font, text, x + 3, y + 2, kind.color);
		if (rowHovered && mouseX >= x && mouseX < right && mouseY >= y && mouseY < y + 12) {
			HelpText.show(g, this.font, List.of(), badgeTooltip(row), mouseX, mouseY);
		}
		return w;
	}

	/** What the badge means: the value of the plain item, which Reset Default brings back. */
	private String badgeTooltip(ComponentRow row) {
		String heading = "## " + row.kind().label + "\n";
		Object plain = workingStack.getPrototype().get(row.type());
		HolderLookup.Provider registries = getRegistries();
		if (plain == null || registries == null) return heading + row.kind().tooltip;
		String value = row.type().codec() == null ? String.valueOf(plain) : ComponentCodecHelper.encodeToSnbt(row.type(), plain, registries);
		value = switch (value) {
			case "{}", "[]", "\"\"" -> "(empty)";
			// about three lines
			default -> trimText(value.replace('\n', ' ').replace("\"minecraft:", "\""), 540);
		};
		return heading + "*Default: " + value;
	}

	/** A 9x9 checkbox; the check mark is drawn in pixels because the font's one looks thin. */
	public static void drawCheckbox(GuiGraphicsExtractor g, int x, int y, boolean checked, boolean hovered) {
		StudioScreen.drawPanel(g, x, y, 9, 9, checked ? COL_BLUE : 0xFF0B1120, hovered ? COL_TEXT_PRIMARY : checked ? COL_HEADING : COL_MUTED);
		if (!checked) return;
		int[] top = {4, 5, 4, 3, 2};
		for (int i = 0; i < top.length; i++) {
			g.fill(x + 2 + i, y + top[i], x + 3 + i, y + top[i] + 2, 0xFFFFFFFF);
		}
	}

	private void renderEditorHeader(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (selectedType == null) {
			renderStartPage(graphics);
			return;
		}
		ComponentCatalog.Entry info = ComponentCatalog.getInfo(selectedType);
		// Distinct darker header bar + 1px divider clearly separating component actions from the edit body
		graphics.fill(rightX + 1, rightY + 1, rightX + rightW - 1, rightY + 54, 0x880B1120);
		graphics.fill(rightX + 1, rightY + 54, rightX + rightW - 1, rightY + 55, COL_BORDER);

		graphics.text(this.font, info.id(), rightX + 8, rightY + 6, COL_TEXT_PRIMARY);
		graphics.text(this.font, trimText(info.description(), rightW - 16), rightX + 8, rightY + 18, COL_MUTED);
		// a cut description is readable as tooltip
		if (this.font.width(info.description()) > rightW - 16 && mouseX >= rightX + 8 && mouseX < rightX + rightW - 8 && mouseY >= rightY + 16 && mouseY < rightY + 28) {
			HelpText.show(graphics, this.font, List.of(), "> " + info.description(), mouseX, mouseY);
		}

		if (!startsUnset(selectedType) && workingStack.getComponentsPatch().split().removed().contains(selectedType)) {
			graphics.text(this.font, Component.translatable("ici.editor.removed_title"), rightX + 8, rightY + 66, COL_ERROR);
			graphics.text(this.font, Component.translatable("ici.editor.removed_hint"), rightX + 8, rightY + 80, COL_MUTED);
		}
	}

	private void renderAddPicker(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		renderPaneTitle(graphics, "+ Add Component", "Pick a single component");

		graphics.enableScissor(pickerListX, pickerListY, pickerListX + pickerListW, pickerListY + pickerListH);
		int maxScroll = Math.max(0, pickerEntries.size() * PICKER_ROW_H - pickerListH);
		pickerScroll = Math.max(0, Math.min(pickerScroll, maxScroll));

		String activeBadgeText = Component.translatable("ici.picker.badge.active").getString();
		int activeBadgeW = this.font.width(activeBadgeText) + 10;

		int y = pickerListY - (int) pickerScroll;
		for (ComponentCatalog.Entry entry : pickerEntries) {
			if (y + PICKER_ROW_H >= pickerListY && y <= pickerListY + pickerListH) {
				boolean present = isComponentPresent(entry.type());
				boolean hovered = mouseX >= pickerListX && mouseX <= pickerListX + pickerListW
					&& mouseY >= Math.max(y, pickerListY) && mouseY <= Math.min(y + PICKER_ROW_H, pickerListY + pickerListH);

				if (hovered) {
					graphics.fill(pickerListX, y, pickerListX + pickerListW, y + PICKER_ROW_H - 2, COL_BG_ROW_HOVER);
				} else if (present) {
					graphics.fill(pickerListX, y, pickerListX + pickerListW, y + PICKER_ROW_H - 2, COL_BG_ROW_ACTIVE);
				}

				int rightReserve;
				if (present) {
					int bxBadge = pickerListX + pickerListW - activeBadgeW - 6;
					StudioScreen.drawPanel(graphics, bxBadge, y + 11, activeBadgeW, 16, 0x3322C55E, COL_OK);
					graphics.text(this.font, activeBadgeText, bxBadge + 5, y + 15, COL_OK);
					rightReserve = activeBadgeW + 12;
				} else {
					if (hovered) {
						StudioScreen.drawPanel(graphics, pickerListX + pickerListW - 24, y + 10, 18, 18, 0x4422C55E, COL_OK);
						graphics.centeredText(this.font, "+", pickerListX + pickerListW - 15, y + 15, COL_OK);
					}
					rightReserve = 28;
				}

				String badge = "[" + entry.category() + "] ";
				int badgeColor = entry.featured() ? COL_OK : COL_MUTED;
				graphics.text(this.font, badge, pickerListX + 4, y + 4, badgeColor);
				int bx = pickerListX + 4 + this.font.width(badge);
				int titleColor = present ? COL_LABEL : COL_TEXT_PRIMARY;
				graphics.text(this.font, trimText(entry.shortId(), pickerListW - (bx - pickerListX) - rightReserve), bx, y + 4, titleColor);

				// Clean 2-line wrapped description (no ugly cut-off!)
				List<FormattedCharSequence> lines = this.font.split(Component.literal(entry.description()), Math.max(40, pickerListW - rightReserve - 6));
				for (int i = 0; i < Math.min(2, lines.size()); i++) {
					graphics.text(this.font, lines.get(i), pickerListX + 4, y + 16 + i * 10, COL_MUTED);
				}
				if (hovered && lines.size() > 2) HelpText.show(graphics, this.font, List.of(), "> " + entry.description(), mouseX, mouseY);
			}
			y += PICKER_ROW_H;
		}
		graphics.disableScissor();
		drawScrollbar(graphics, rightX + rightW - 5, pickerListY, pickerListH, pickerScroll, maxScroll);
	}

	private boolean draggingListScrollbar = false;
	private boolean draggingPickerScrollbar = false;

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		ensureInitialized();
		double mouseX = event.x();
		double mouseY = event.y();

		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && isOverIcon(mouseX, mouseY)) {
			openModelPicker();
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && isOverIcon(mouseX, mouseY)) {
			openDurability();
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT
			&& isOverItemId(mouseX, mouseY, BuiltInRegistries.ITEM.getKey(workingStack.getItem()).toString())) {
			openItemPicker();
			return true;
		}
		if (isOverTitle(mouseX, mouseY)) {
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
				openRename();
				return true;
			}
			if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
				openLore();
				return true;
			}
		}

		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			// Click inside left component list
			if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
				int maxScroll = Math.max(0, visibleRows.size() * LIST_ROW_H - listH);
				// Scrollbar track hit (rightmost 8px)
				if (maxScroll > 0 && mouseX >= listX + listW - 8) {
					draggingListScrollbar = true;
					double frac = Math.max(0.0, Math.min(1.0, (mouseY - listY) / (double) Math.max(1, listH)));
					listScroll = frac * maxScroll;
					return true;
				}
				double clampedScroll = Math.max(0, Math.min(listScroll, maxScroll));
				int idx = (int) ((mouseY - listY + clampedScroll) / (double) LIST_ROW_H);
				if (idx >= 0 && idx < visibleRows.size()) {
					this.setFocused(null);
					DataComponentType<?> clickedType = visibleRows.get(idx).type();
					boolean onCheckbox = mouseX < listX + CHECK_ZONE;
					if (onCheckbox && !event.hasShiftDown()) {
						// ticking only collects components, the open editor stays
						if (!multiSelectedTypes.remove(clickedType)) {
							multiSelectedTypes.add(clickedType);
						}
						lastClickedRowIdx = idx;
						rebuild();
						return true;
					}
					if (event.hasControlDownWithQuirk()) {
						if (multiSelectedTypes.isEmpty() && selectedType != null) {
							multiSelectedTypes.add(selectedType);
						}
						if (!multiSelectedTypes.remove(clickedType)) {
							multiSelectedTypes.add(clickedType);
						}
					} else if (event.hasShiftDown() && lastClickedRowIdx >= 0 && lastClickedRowIdx < visibleRows.size()) {
						int from = Math.min(lastClickedRowIdx, idx);
						int to = Math.max(lastClickedRowIdx, idx);
						for (int k = from; k <= to; k++) {
							multiSelectedTypes.add(visibleRows.get(k).type());
						}
					} else {
						multiSelectedTypes.clear();
					}
					selectedType = clickedType;
					lastClickedRowIdx = idx;
					addPickerOpen = false;
					forceSnbtMode = false;
					rebuild();
					return true;
				}
			}

			// Click inside Add Component Picker
			if (addPickerOpen && mouseX >= pickerListX && mouseX <= rightX + rightW
				&& mouseY >= pickerListY && mouseY <= pickerListY + pickerListH) {
				int maxScroll = Math.max(0, pickerEntries.size() * PICKER_ROW_H - pickerListH);
				if (maxScroll > 0 && mouseX >= pickerListX + pickerListW) {
					draggingPickerScrollbar = true;
					double frac = Math.max(0.0, Math.min(1.0, (mouseY - pickerListY) / (double) Math.max(1, pickerListH)));
					pickerScroll = frac * maxScroll;
					return true;
				}
				double clampedScroll = Math.max(0, Math.min(pickerScroll, maxScroll));
				int idx = (int) ((mouseY - pickerListY + clampedScroll) / (double) PICKER_ROW_H);
				if (idx >= 0 && idx < pickerEntries.size()) {
					this.setFocused(null);
					addComponentFromCatalog(pickerEntries.get(idx));
					return true;
				}
			}
		}

		focusAfterClick = null;
		boolean handled = super.mouseClicked(event, doubleClick);
		if (focusAfterClick != null) this.setFocused(focusAfterClick);
		return handled;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (draggingListScrollbar) {
			int maxScroll = Math.max(0, visibleRows.size() * LIST_ROW_H - listH);
			double frac = Math.max(0.0, Math.min(1.0, (event.y() - listY) / (double) Math.max(1, listH)));
			listScroll = frac * maxScroll;
			return true;
		}
		if (draggingPickerScrollbar) {
			int maxScroll = Math.max(0, pickerEntries.size() * PICKER_ROW_H - pickerListH);
			double frac = Math.max(0.0, Math.min(1.0, (event.y() - pickerListY) / (double) Math.max(1, pickerListH)));
			pickerScroll = frac * maxScroll;
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		draggingListScrollbar = false;
		draggingPickerScrollbar = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		ensureInitialized();
		if (scrollCount(mouseX, mouseY, scrollY)) {
			return true;
		}
		if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			listScroll -= scrollY * 48.0;
			return true;
		}
		if (addPickerOpen && mouseX >= pickerListX && mouseX <= pickerListX + pickerListW
			&& mouseY >= pickerListY && mouseY <= pickerListY + pickerListH) {
			pickerScroll -= scrollY * 60.0;
			return true;
		}
		if (!addPickerOpen && selectedType == null && startPane != null && startPane.contains(mouseX, mouseY) && startPane.maxScroll() > 0) {
			int next = startPane.scrollBy(startScroll, scrollY);
			if (next != startScroll) {
				startScroll = next;
				rebuild();
			}
			return true;
		}
		if (!addPickerOpen && activeModule != null && editorPane != null && editorPane.maxScroll() > 0 && !overInnerList(mouseX, mouseY)
			&& editorPane.contains(mouseX, mouseY)) {
			int next = editorPane.scrollBy(editorScroll, scrollY);
			if (next != editorScroll) {
				editorScroll = next;
				rebuild();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	/** Over a list or text box of the editor that scrolls by itself. */
	private boolean overInnerList(double mouseX, double mouseY) {
		for (var child : this.children()) {
			if ((child instanceof de.cubenation.itemstudio.editor.RegistrySearchList || child instanceof de.cubenation.itemstudio.editor.FastMultiLineEditBox)
				&& child.isMouseOver(mouseX, mouseY)) return true;
		}
		return false;
	}

	private String trimText(String text, int maxWidth) {
		if (text == null || maxWidth <= 8) {
			return "";
		}
		if (this.font.width(text) <= maxWidth) {
			return text;
		}
		return this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - this.font.width("..."))) + "...";
	}


	private static void drawScrollbar(GuiGraphicsExtractor graphics, int x, int y, int h, double scroll, int maxScroll) {
		ScrollPane.drawBar(graphics, x, y, y + h, scroll, maxScroll);
	}

	private long confirmCloseUntilMs = 0L;

	@Override
	public void onClose() {
		if (hasUnsavedChanges() && System.currentTimeMillis() > confirmCloseUntilMs) {
			confirmCloseUntilMs = System.currentTimeMillis() + 4000L;
			showToast("Unsaved changes: press Esc or Close again to discard them.", true);
			return;
		}
		this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
