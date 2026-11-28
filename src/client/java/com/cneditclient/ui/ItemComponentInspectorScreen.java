package com.cneditclient.ui;

import com.cneditclient.ComponentCatalog;
import com.cneditclient.ComponentCodecHelper;
import com.cneditclient.ModConfig;
import com.cneditclient.SyncHandler;
import com.cneditclient.editor.ComponentEditorModule;
import com.cneditclient.editor.EditorModules;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Clean, modular 2-pane native Minecraft UI for inspecting and editing Item Data Components.
 */
public class ItemComponentInspectorScreen extends Screen {
	private static final int COL_BG_OUTER = 0xE60F172A;
	private static final int COL_BG_PANEL = 0xCC1E293B;
	private static final int COL_BG_ROW_HOVER = 0x66334155;
	private static final int COL_BG_ROW_SELECTED = 0x883B82F6;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT_PRIMARY = 0xFFF8FAFC;
	private static final int COL_TEXT_MUTED = 0xFF94A3B8;
	private static final int COL_ACCENT_GREEN = 0xFF4ADE80;
	private static final int COL_ACCENT_AMBER = 0xFFFBBF24;
	private static final int COL_ACCENT_RED = 0xFFF87171;

	private static final int LIST_ROW_H = 28;
	private static final int PICKER_ROW_H = 40;

	private final Screen parent;
	private final ItemStack originalStack;
	private ItemStack workingStack;
	private final SyncHandler.SlotTarget slotTarget;

	private boolean showDefaults;
	private boolean addPickerOpen = false;
	private boolean forceSnbtMode = false;

	private String listSearchQuery = "";
	private String pickerSearchQuery = "";

	private DataComponentType<?> selectedType = null;
	private ComponentEditorModule activeModule = null;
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

	private enum RowKind {
		MODIFIED,
		REMOVED,
		DEFAULT
	}

	public ItemComponentInspectorScreen(Screen parent, ItemStack stack, SyncHandler.SlotTarget slotTarget) {
		super(Component.translatable("ici.title"));
		this.parent = parent;
		this.originalStack = stack.copy();
		this.workingStack = stack.copy();
		this.slotTarget = slotTarget;
		this.showDefaults = ModConfig.get().showDefaultComponentsByDefault;
	}

	@Override
	protected void init() {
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
		listY = contentY + 46;
		listW = leftW - 14;
		listH = Math.max(40, contentH - 72);

		rightX = panelX + leftW + 4;
		rightY = contentY;
		rightW = panelW - leftW - 12;
		rightH = contentH;

		// Header: Standalone Text Studio button next to Sync Pill
		SyncHandler.SyncStatus syncStatus = SyncHandler.resolveStatus(this.minecraft, slotTarget);
		int pillW = this.font.width("● " + syncStatus.badgeText()) + 14;
		int studioBtnW = 78;
		this.addRenderableWidget(
			Button.builder(Component.literal("Text Studio"), b -> this.minecraft.gui.setScreen(new TextStudioScreen(this)))
				.bounds(panelX + panelW - pillW - studioBtnW - 16, panelY + 13, studioBtnW, 18)
				.tooltip(Tooltip.create(Component.literal("Open standalone Rich-Text / MiniMessage & /tellraw Studio")))
				.build()
		);

		refreshComponentRows();
		if (selectedType == null && !visibleRows.isEmpty()) {
			selectedType = visibleRows.getFirst().type();
		}

		// --- Left Pane Controls ---
		EditBox listSearch = new EditBox(this.font, listX, contentY, listW, 18, Component.translatable("ici.search.components"));
		listSearch.setHint(Component.translatable("ici.search.components"));
		listSearch.setValue(listSearchQuery);
		listSearch.setResponder(q -> {
			listSearchQuery = q;
			listScroll = 0;
			refreshComponentRows();
		});
		this.addRenderableWidget(listSearch);

		int customCount = workingStack.getComponentsPatch().size();
		int totalCount = countAllComponents();
		Component filterLabel = showDefaults
			? Component.translatable("ici.filter.all", totalCount)
			: Component.translatable("ici.filter.custom", customCount);
		this.addRenderableWidget(
			Button.builder(filterLabel, b -> {
				showDefaults = !showDefaults;
				listScroll = 0;
				rebuild();
			}).bounds(listX, contentY + 22, listW, 18)
				.tooltip(Tooltip.create(Component.translatable("ici.settings.show_defaults.tooltip")))
				.build()
		);

		this.addRenderableWidget(
			Button.builder(
				Component.translatable(addPickerOpen ? "ici.button.back_to_editor" : "ici.button.add_component"),
				b -> {
					addPickerOpen = !addPickerOpen;
					pickerScroll = 0;
					rebuild();
				}
			).bounds(listX, listY + listH + 4, listW, 20).build()
		);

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

	private void buildAddPicker() {
		EditBox pickerSearch = new EditBox(this.font, rightX + 8, rightY + 26, rightW - 16, 18, Component.translatable("ici.search.picker"));
		pickerSearch.setHint(Component.translatable("ici.search.picker"));
		pickerSearch.setValue(pickerSearchQuery);
		pickerSearch.setResponder(q -> {
			pickerSearchQuery = q;
			pickerScroll = 0;
			pickerEntries = ComponentCatalog.search(pickerSearchQuery);
		});
		this.addRenderableWidget(pickerSearch);

		pickerEntries = ComponentCatalog.search(pickerSearchQuery);
		pickerListX = rightX + 8;
		pickerListY = rightY + 50;
		pickerListW = rightW - 16;
		pickerListH = Math.max(40, rightH - 58);
	}

	private void buildComponentEditor() {
		activeModule = null;
		activeModuleCtx = null;

		if (selectedType == null) {
			return;
		}

		HolderLookup.Provider registries = getRegistries();
		DataComponentPatch.SplitResult split = workingStack.getComponentsPatch().split();
		boolean isRemoved = split.removed().contains(selectedType);
		boolean isPatched = isRemoved || split.added().has(selectedType);
		Object currentVal = isRemoved ? null : workingStack.get(selectedType);
		boolean hasSpecialized = !isRemoved && EditorModules.hasSpecialized(selectedType, currentVal);

		int btnY = rightY + 46;
		int bx = rightX + 8;

		if (!isRemoved) {
			this.addRenderableWidget(
				Button.builder(Component.translatable("ici.button.remove"), b -> {
					workingStack.remove(selectedType);
					showToast(Component.translatable("ici.toast.removed", ComponentCodecHelper.getShortComponentId(selectedType)).getString(), false);
					rebuild();
				}).bounds(bx, btnY, 72, 18).build()
			);
			bx += 76;
		}

		if (isPatched) {
			this.addRenderableWidget(
				Button.builder(Component.translatable("ici.button.reset_default"), b -> {
					resetComponentToDefault(selectedType);
					showToast(Component.translatable("ici.toast.reset_default").getString(), false);
					rebuild();
				}).bounds(bx, btnY, 84, 18).build()
			);
			bx += 88;
		}

		if (!isRemoved && currentVal != null && registries != null) {
			this.addRenderableWidget(
				Button.builder(Component.translatable("ici.button.copy_snbt"), b -> {
					String snbt = ComponentCodecHelper.encodeToSnbt(selectedType, currentVal, registries);
					this.minecraft.keyboardHandler.setClipboard(snbt);
					showToast(Component.translatable("ici.toast.copied_snbt").getString(), false);
				}).bounds(bx, btnY, 84, 18).build()
			);
			bx += 88;
		}

		if (hasSpecialized && bx + 64 <= rightX + rightW - 8) {
			this.addRenderableWidget(
				Button.builder(Component.translatable(forceSnbtMode ? "ici.button.ui_mode" : "ici.button.snbt_mode"), b -> {
					forceSnbtMode = !forceSnbtMode;
					rebuild();
				}).bounds(rightX + rightW - 68, btnY, 60, 18)
					.tooltip(Tooltip.create(Component.translatable("ici.button.snbt_toggle.tooltip")))
					.build()
			);
		}

		editorBodyX = rightX + 8;
		editorBodyY = rightY + 72;
		editorBodyW = rightW - 16;
		editorBodyH = Math.max(60, rightH - 80);

		if (isRemoved || registries == null) {
			return;
		}

		DataComponentType<?> typeRef = selectedType;
		activeModule = EditorModules.resolve(typeRef, currentVal, forceSnbtMode);
		activeModuleCtx = new ComponentEditorModule.EditorContext(
			this.font,
			registries,
			typeRef,
			currentVal,
			this::addRenderableWidget,
			newValue -> {
				setTypedComponent(workingStack, typeRef, newValue);
				refreshComponentRows();
			},
			msg -> showToast(msg, false)
		);
		activeModule.build(activeModuleCtx, editorBodyX, editorBodyY, editorBodyW, editorBodyH);
	}

	private void buildFooter() {
		int fy = panelY + panelH - footerH + 7;
		SyncHandler.SyncStatus status = SyncHandler.resolveStatus(this.minecraft, slotTarget);
		boolean dirty = hasUnsavedChanges();

		int applyW = Math.min(185, Math.max(140, this.font.width(status.applyButtonText()) + 20));
		Button applyBtn = Button.builder(Component.literal(status.applyButtonText()), b -> {
			HolderLookup.Provider registries = getRegistries();
			if (registries == null) {
				showToast("Registry unavailable.", true);
				return;
			}
			SyncHandler.ApplyResult res = SyncHandler.apply(this.minecraft, slotTarget, originalStack, workingStack, registries);
			showToast(res.message(), !res.success());
			if (res.success() && ModConfig.get().closeAfterApply) {
				this.onClose();
			}
		}).bounds(panelX + 8, fy, applyW, 20)
			.tooltip(Tooltip.create(Component.literal(status.reasonTooltip())))
			.build();
		applyBtn.active = status.canApply() && dirty;
		this.addRenderableWidget(applyBtn);

		int bx = panelX + 8 + applyW + 6;
		Button resetBtn = Button.builder(Component.translatable("ici.button.reset_all"), b -> {
			workingStack = originalStack.copy();
			showToast(Component.translatable("ici.toast.reverted").getString(), false);
			rebuild();
		}).bounds(bx, fy, 80, 20).build();
		resetBtn.active = dirty;
		this.addRenderableWidget(resetBtn);
		bx += 86;

		this.addRenderableWidget(
			Button.builder(Component.translatable("ici.button.copy_give"), b -> {
				HolderLookup.Provider registries = getRegistries();
				if (registries != null) {
					String cmd = ComponentCodecHelper.buildGiveCommand(workingStack, registries);
					this.minecraft.keyboardHandler.setClipboard(cmd);
					showToast(Component.translatable("ici.toast.copied_give").getString(), false);
				}
			}).bounds(bx, fy, 88, 20)
				.tooltip(Tooltip.create(Component.translatable("ici.button.copy_give.tooltip")))
				.build()
		);

		this.addRenderableWidget(
			Button.builder(Component.translatable("ici.button.close"), b -> this.onClose())
				.bounds(panelX + panelW - 78, fy, 70, 20)
				.build()
		);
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
		return all.size();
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

		String q = listSearchQuery == null ? "" : listSearchQuery.trim().toLowerCase(Locale.ROOT);
		List<ComponentRow> rows = new ArrayList<>();

		for (DataComponentType<?> type : types) {
			String shortId = ComponentCodecHelper.getShortComponentId(type);
			String fullId = ComponentCodecHelper.getComponentId(type);
			if (!q.isEmpty() && !shortId.toLowerCase(Locale.ROOT).contains(q) && !fullId.toLowerCase(Locale.ROOT).contains(q)) {
				continue;
			}

			RowKind kind;
			String preview;
			if (split.removed().contains(type)) {
				kind = RowKind.REMOVED;
				preview = "(removed)";
			} else {
				kind = split.added().has(type) ? RowKind.MODIFIED : RowKind.DEFAULT;
				Object val = workingStack.get(type);
				if (val != null && registries != null && type.codec() != null) {
					preview = ComponentCodecHelper.encodeToSnbt(type, val, registries);
				} else {
					preview = String.valueOf(val);
				}
			}
			rows.add(new ComponentRow(type, shortId, preview, kind));
		}

		rows.sort(Comparator.comparingInt((ComponentRow r) -> r.kind().ordinal()).thenComparing(ComponentRow::shortId));
		visibleRows = rows;
	}

	private void addComponentFromCatalog(ComponentCatalog.Entry entry) {
		HolderLookup.Provider registries = getRegistries();
		if (registries == null) {
			return;
		}
		var parsed = ComponentCodecHelper.decodeFromSnbt(entry.type(), entry.defaultSnbt(), registries);
		if (parsed.result().isPresent()) {
			setTypedComponent(workingStack, entry.type(), parsed.result().get());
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
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);

		graphics.fill(panelX + 1, panelY + headerH, panelX + panelW - 1, panelY + headerH + 1, COL_BORDER);
		renderHeader(graphics);

		drawPanel(graphics, listX - 2, listY - 2, listW + 4, listH + 4, COL_BG_PANEL, COL_BORDER);
		renderComponentList(graphics, mouseX, mouseY);

		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANEL, COL_BORDER);
		if (addPickerOpen) {
			renderAddPicker(graphics, mouseX, mouseY);
		} else {
			renderEditorHeader(graphics);
			if (activeModule != null && activeModuleCtx != null) {
				activeModule.renderExtras(graphics, activeModuleCtx, editorBodyX, editorBodyY, editorBodyW, editorBodyH, mouseX, mouseY);
			}
		}

		graphics.fill(panelX + 1, panelY + panelH - footerH, panelX + panelW - 1, panelY + panelH - footerH + 1, COL_BORDER);

		super.extractRenderState(graphics, mouseX, mouseY, partialTick);

		if (toastMessage != null && System.currentTimeMillis() < toastUntilMs) {
			int tw = Math.min(panelW - 40, this.font.width(toastMessage) + 20);
			int tx = panelX + (panelW - tw) / 2;
			int ty = panelY + panelH - footerH - 24;
			int bg = toastIsError ? 0xEE7F1D1D : 0xEE14532D;
			int border = toastIsError ? COL_ACCENT_RED : COL_ACCENT_GREEN;
			drawPanel(graphics, tx, ty, tw, 18, bg, border);
			graphics.centeredText(this.font, toastMessage, tx + tw / 2, ty + 5, COL_TEXT_PRIMARY);
		}
	}

	private void renderHeader(GuiGraphicsExtractor graphics) {
		int ix = panelX + 12;
		int iy = panelY + 12;
		drawPanel(graphics, ix - 2, iy - 2, 20, 20, 0xFF0B1120, COL_BORDER);
		graphics.item(workingStack, ix, iy);

		Identifier itemId = BuiltInRegistries.ITEM.getKey(workingStack.getItem());
		graphics.text(this.font, workingStack.getHoverName(), ix + 26, panelY + 10, COL_TEXT_PRIMARY);
		String sub = itemId + " ×" + workingStack.getCount() + "  •  " + slotTarget.displayLabel();
		graphics.text(this.font, sub, ix + 26, panelY + 24, COL_TEXT_MUTED);

		SyncHandler.SyncStatus status = SyncHandler.resolveStatus(this.minecraft, slotTarget);
		int pillColor = switch (status.mode()) {
			case CREATIVE_PACKET -> COL_ACCENT_GREEN;
			case COMMAND_ITEM_MODIFY -> COL_ACCENT_AMBER;
			case READ_ONLY -> COL_TEXT_MUTED;
		};
		int pillBg = switch (status.mode()) {
			case CREATIVE_PACKET -> 0x3322C55E;
			case COMMAND_ITEM_MODIFY -> 0x33F59E0B;
			case READ_ONLY -> 0x3364748B;
		};
		String pillText = "● " + status.badgeText();
		int pw = this.font.width(pillText) + 14;
		int px = panelX + panelW - pw - 10;
		int py = panelY + 13;
		drawPanel(graphics, px, py, pw, 18, pillBg, pillColor);
		graphics.text(this.font, pillText, px + 7, py + 5, pillColor);
	}

	private void renderComponentList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.enableScissor(listX, listY, listX + listW, listY + listH);
		int maxScroll = Math.max(0, visibleRows.size() * LIST_ROW_H - listH);
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));

		if (visibleRows.isEmpty()) {
			graphics.centeredText(this.font, Component.translatable("ici.list.empty"), listX + listW / 2, listY + 18, COL_TEXT_MUTED);
		} else {
			int y = listY - (int) listScroll;
			for (ComponentRow row : visibleRows) {
				if (y + LIST_ROW_H >= listY && y <= listY + listH) {
					boolean selected = row.type() == selectedType && !addPickerOpen;
					boolean hovered = mouseX >= listX && mouseX <= listX + listW
						&& mouseY >= Math.max(y, listY) && mouseY <= Math.min(y + LIST_ROW_H, listY + listH);
					if (selected) {
						graphics.fill(listX, y, listX + listW, y + LIST_ROW_H - 1, COL_BG_ROW_SELECTED);
					} else if (hovered) {
						graphics.fill(listX, y, listX + listW, y + LIST_ROW_H - 1, COL_BG_ROW_HOVER);
					}

					int dotColor = switch (row.kind()) {
						case MODIFIED -> COL_ACCENT_GREEN;
						case REMOVED -> COL_ACCENT_RED;
						case DEFAULT -> COL_TEXT_MUTED;
					};
					String prefix = row.kind() == RowKind.REMOVED ? "!" : "";
					graphics.fill(listX + 4, y + 6, listX + 7, y + 14, dotColor);
					graphics.text(this.font, trimText(prefix + row.shortId(), listW - 16), listX + 11, y + 4, COL_TEXT_PRIMARY);
					graphics.text(this.font, trimText(row.preview(), listW - 16), listX + 11, y + 15, COL_TEXT_MUTED);
				}
				y += LIST_ROW_H;
			}
		}
		graphics.disableScissor();
		drawScrollbar(graphics, listX + listW - 3, listY, listH, listScroll, maxScroll);
	}

	private void renderEditorHeader(GuiGraphicsExtractor graphics) {
		if (selectedType == null) {
			graphics.centeredText(this.font, Component.translatable("ici.editor.empty"), rightX + rightW / 2, rightY + rightH / 2 - 4, COL_TEXT_MUTED);
			return;
		}
		ComponentCatalog.Entry info = ComponentCatalog.getInfo(selectedType);
		graphics.text(this.font, info.id(), rightX + 8, rightY + 8, COL_TEXT_PRIMARY);

		// Wrap description up to 2 clean lines
		List<FormattedCharSequence> descLines = this.font.split(Component.literal(info.description()), Math.max(40, rightW - 16));
		for (int i = 0; i < Math.min(2, descLines.size()); i++) {
			graphics.text(this.font, descLines.get(i), rightX + 8, rightY + 21 + i * 10, COL_TEXT_MUTED);
		}

		if (workingStack.getComponentsPatch().split().removed().contains(selectedType)) {
			graphics.text(this.font, Component.translatable("ici.editor.removed_title"), rightX + 8, rightY + 78, COL_ACCENT_RED);
			graphics.text(this.font, Component.translatable("ici.editor.removed_hint"), rightX + 8, rightY + 92, COL_TEXT_MUTED);
		}
	}

	private void renderAddPicker(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.text(this.font, Component.translatable("ici.picker.title"), rightX + 8, rightY + 10, COL_TEXT_PRIMARY);

		graphics.enableScissor(pickerListX, pickerListY, pickerListX + pickerListW, pickerListY + pickerListH);
		int maxScroll = Math.max(0, pickerEntries.size() * PICKER_ROW_H - pickerListH);
		pickerScroll = Math.max(0, Math.min(pickerScroll, maxScroll));

		int y = pickerListY - (int) pickerScroll;
		for (ComponentCatalog.Entry entry : pickerEntries) {
			if (y + PICKER_ROW_H >= pickerListY && y <= pickerListY + pickerListH) {
				boolean hovered = mouseX >= pickerListX && mouseX <= pickerListX + pickerListW
					&& mouseY >= Math.max(y, pickerListY) && mouseY <= Math.min(y + PICKER_ROW_H, pickerListY + pickerListH);
				if (hovered) {
					graphics.fill(pickerListX, y, pickerListX + pickerListW, y + PICKER_ROW_H - 2, COL_BG_ROW_HOVER);
					// Clear visual [+] click affordance
					drawPanel(graphics, pickerListX + pickerListW - 22, y + 10, 18, 18, 0x4422C55E, COL_ACCENT_GREEN);
					graphics.centeredText(this.font, "+", pickerListX + pickerListW - 13, y + 15, COL_ACCENT_GREEN);
				}

				String badge = "[" + entry.category() + "] ";
				int badgeColor = entry.featured() ? COL_ACCENT_GREEN : COL_TEXT_MUTED;
				graphics.text(this.font, badge, pickerListX + 4, y + 4, badgeColor);
				int bx = pickerListX + 4 + this.font.width(badge);
				graphics.text(this.font, trimText(entry.shortId(), pickerListW - (bx - pickerListX) - 28), bx, y + 4, COL_TEXT_PRIMARY);

				// Clean 2-line wrapped description (no ugly cut-off!)
				List<FormattedCharSequence> lines = this.font.split(Component.literal(entry.description()), Math.max(40, pickerListW - 30));
				for (int i = 0; i < Math.min(2, lines.size()); i++) {
					graphics.text(this.font, lines.get(i), pickerListX + 4, y + 16 + i * 10, COL_TEXT_MUTED);
				}
			}
			y += PICKER_ROW_H;
		}
		graphics.disableScissor();
		drawScrollbar(graphics, listX + listW - 3, listY, listH, listScroll, maxScroll);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mouseX = event.x();
		double mouseY = event.y();

		if (event.button() == 0) {
			// Click inside left component list
			if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
				int idx = (int) ((mouseY - listY + listScroll) / (double) LIST_ROW_H);
				if (idx >= 0 && idx < visibleRows.size()) {
					this.setFocused(null);
					selectedType = visibleRows.get(idx).type();
					addPickerOpen = false;
					forceSnbtMode = false;
					rebuild();
					return true;
				}
			}

			// Click inside Add Component Picker
			if (addPickerOpen && mouseX >= pickerListX && mouseX <= pickerListX + pickerListW
				&& mouseY >= pickerListY && mouseY <= pickerListY + pickerListH) {
				int idx = (int) ((mouseY - pickerListY + pickerScroll) / (double) PICKER_ROW_H);
				if (idx >= 0 && idx < pickerEntries.size()) {
					this.setFocused(null);
					addComponentFromCatalog(pickerEntries.get(idx));
					return true;
				}
			}
		}

		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			listScroll -= scrollY * 48.0;
			return true;
		}
		if (addPickerOpen && mouseX >= pickerListX && mouseX <= pickerListX + pickerListW
			&& mouseY >= pickerListY && mouseY <= pickerListY + pickerListH) {
			pickerScroll -= scrollY * 60.0;
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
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

	private static void drawPanel(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int bgColor, int borderColor) {
		graphics.fill(x, y, x + w, y + h, bgColor);
		graphics.fill(x, y, x + w, y + 1, borderColor);
		graphics.fill(x, y + h - 1, x + w, y + h, borderColor);
		graphics.fill(x, y, x + 1, y + h, borderColor);
		graphics.fill(x + w - 1, y, x + w, y + h, borderColor);
	}

	private static void drawScrollbar(GuiGraphicsExtractor graphics, int x, int y, int h, double scroll, int maxScroll) {
		if (maxScroll <= 0 || h <= 10) {
			return;
		}
		graphics.fill(x, y, x + 3, y + h, 0x33000000);
		int thumbH = Math.max(16, (int) ((double) h * h / (h + maxScroll)));
		int thumbY = y + (int) ((scroll / maxScroll) * (h - thumbH));
		graphics.fill(x, thumbY, x + 3, thumbY + thumbH, 0xAA60A5FA);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
