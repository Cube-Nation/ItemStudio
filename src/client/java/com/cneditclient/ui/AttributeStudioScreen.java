package com.cneditclient.ui;

import com.cneditclient.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.component.ItemAttributeModifiers;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Full-screen Attribute Modifiers Studio:
 * - Left pane: Active modifiers list (click any modifier to edit or delete it)
 * - Right pane: Fuzzy-searchable Attribute picker, Amount + 3 Operation toggles,
 *   and a modular clickable EquipmentSlotGroup grid.
 */
public class AttributeStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT_PRIMARY = 0xFFF1F5F9;
	private static final int COL_TEXT_MUTED = 0xFF94A3B8;
	private static final int COL_ACCENT_BLUE = 0xFF3B82F6;
	private static final int COL_ACCENT_GREEN = 0xFF22C55E;
	private static final int COL_ACCENT_RED = 0xFFEF4444;
	private static final int COL_ACCENT_PURPLE = 0xFFA855F7;

	private static final int LIST_ROW_H = 26;

	private final Screen parent;
	private final Consumer<ItemAttributeModifiers> onSave;
	private final List<ItemAttributeModifiers.Entry> entries;

	// Selection & draft state
	private int editingIdx = -1; // -1 = creating new modifier
	private String draftAttrId = "minecraft:attack_damage";
	private String draftAmount = "2.0";
	private AttributeModifier.Operation draftOp = AttributeModifier.Operation.ADD_VALUE;
	private EquipmentSlotGroup draftSlot = EquipmentSlotGroup.MAINHAND;
	private java.util.Set<EquipmentSlotGroup> draftSlots = new java.util.LinkedHashSet<>(List.of(EquipmentSlotGroup.MAINHAND));
	private String draftSearch = "";
	private double listScroll = 0;
	private double attrListScroll = 0;
	private RegistrySearchList attrListWidget = null;

	// Layout
	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listY, listH;
	private String statusMsg = null;
	private long statusUntilMs = 0;

	public AttributeStudioScreen(Screen parent, ItemAttributeModifiers initial, Consumer<ItemAttributeModifiers> onSave) {
		super(Component.literal("Attribute Modifiers Studio"));
		this.parent = parent;
		this.onSave = onSave;
		this.entries = new ArrayList<>(initial != null ? initial.modifiers() : List.of());
		// Start in New Modifier mode (multi-slot ready); click any left entry to edit it.
		this.editingIdx = -1;
	}

	private static List<Holder<Attribute>> allAttributes() {
		List<Holder<Attribute>> popular = List.of(
			Attributes.ATTACK_DAMAGE, Attributes.ATTACK_SPEED, Attributes.MAX_HEALTH,
			Attributes.MOVEMENT_SPEED, Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS,
			Attributes.KNOCKBACK_RESISTANCE, Attributes.SCALE,
			Attributes.BLOCK_INTERACTION_RANGE, Attributes.ENTITY_INTERACTION_RANGE,
			Attributes.GRAVITY, Attributes.JUMP_STRENGTH
		);
		List<Holder<Attribute>> list = new ArrayList<>(popular);
		for (Identifier id : BuiltInRegistries.ATTRIBUTE.keySet()) {
			BuiltInRegistries.ATTRIBUTE.get(id).ifPresent(h -> {
				if (!list.contains(h)) list.add(h);
			});
		}
		return list;
	}

	private void loadEntryIntoDraft(int idx) {
		if (idx < 0 || idx >= entries.size()) {
			editingIdx = -1;
			return;
		}
		editingIdx = idx;
		ItemAttributeModifiers.Entry e = entries.get(idx);
		draftAttrId = e.attribute().unwrapKey().map(k -> k.identifier().toString()).orElse("minecraft:attack_damage");
		draftAmount = formatNum(e.modifier().amount());
		draftOp = e.modifier().operation();
		draftSlot = e.slot();
	}

	private static String formatNum(double v) {
		if (v == (long) v) return String.valueOf((long) v);
		return String.format(Locale.ROOT, "%.4f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	private void showStatus(String msg) {
		this.statusMsg = msg;
		this.statusUntilMs = System.currentTimeMillis() + 3000L;
	}

	@Override
	protected void init() {
		if (attrListWidget != null) {
			attrListScroll = attrListWidget.getScrollY();
		}
		this.clearWidgets();

		int marginX = Math.max(12, Math.min(36, this.width / 14));
		int marginY = Math.max(10, Math.min(24, this.height / 16));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int headerH = 30;
		int contentY = panelY + headerH + 4;
		int contentH = panelH - headerH - 12;

		leftW = Math.max(165, Math.min(240, (int) (panelW * 0.35)));
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;

		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;

		// Header buttons (Save & Close, Cancel)
		int cancelW = 62;
		int saveW = 92;
		this.addRenderableWidget(
			new StyledButton(panelX + panelW - cancelW - 8, panelY + 6, cancelW, 18, Component.literal("Cancel"), this::onClose)
				.withTooltipText("Discard changes and return")
		);
		this.addRenderableWidget(
			new StyledButton(panelX + panelW - cancelW - saveW - 14, panelY + 6, saveW, 18, Component.literal("Save & Close"), () -> {
				if (onSave != null) {
					onSave.accept(new ItemAttributeModifiers(List.copyOf(entries)));
				}
				this.onClose();
			}, COL_ACCENT_GREEN).withTooltipText("Apply all attribute modifiers back to the item")
		);

		// Left Pane: + New Modifier button + list area
		this.addRenderableWidget(
			new StyledButton(leftX + 6, leftY + 6, leftW - 12, 18, Component.literal("+ New Modifier"), () -> {
				editingIdx = -1;
				draftSearch = "";
				this.init();
			}, COL_ACCENT_GREEN).setHighlighted(editingIdx == -1)
				.withTooltipText("Create a new attribute modifier")
		);
		listY = leftY + 28;
		listH = Math.max(40, leftH - 34);

		// Right Pane: Editor
		buildRightEditor();
	}

	private void buildRightEditor() {
		int rx = rightX + 8;
		int rw = rightW - 16;
		int cy = rightY + 20;

		// 1. Attribute Fuzzy Search Box + List
		RegistrySearchList.SearchEditBox attrSearch = new RegistrySearchList.SearchEditBox(this.font, rx, cy, rw, 18, Component.literal("Attribute"));
		attrSearch.setHint(Component.literal("Search attribute (e.g. damage, speed, scale)…"));
		attrSearch.setValue(draftSearch);

		List<RegistrySearchList.Entry> attrEntries = new ArrayList<>();
		for (Holder<Attribute> h : allAttributes()) {
			String id = h.unwrapKey().map(k -> k.identifier().toString()).orElse("minecraft:attack_damage");
			String shortName = id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
			attrEntries.add(RegistrySearchList.Entry.of(id, shortName));
		}

		// Reserve space below for Amount + Ops + Slot Grid + Action buttons
		int bottomControlsH = 114;
		int searchListH = Math.max(46, Math.min(130, rightH - 44 - bottomControlsH));
		RegistrySearchList attrList = new RegistrySearchList(this.font, rx, cy + 21, rw, searchListH, attrEntries, entry -> {
			draftAttrId = entry.id();
		}).withSelectedId(draftAttrId);
		attrList.setFilter(draftSearch);
		attrList.withScrollY(attrListScroll);
		attrListWidget = attrList;
		attrSearch.linkList(attrList);
		attrSearch.setResponder(q -> {
			draftSearch = q;
			attrList.setFilter(q);
		});
		this.addRenderableWidget(attrSearch);
		this.addRenderableWidget(attrList);

		cy += 21 + searchListH + 8;

		// 2. Amount + 3 Operation Toggle Buttons
		int amtW = 64;
		EditBox amtBox = new EditBox(this.font, rx, cy, amtW, 18, Component.literal("Amount"));
		amtBox.setValue(draftAmount);
		amtBox.setResponder(v -> draftAmount = v.trim());
		this.addRenderableWidget(amtBox);

		int opStartX = rx + amtW + 6;
		int opAvailW = rw - amtW - 6;
		int opBtnW = Math.max(44, (opAvailW - 6) / 3);
		AttributeModifier.Operation[] ops = AttributeModifier.Operation.values();
		String[] opLabels = {"+ Wert", "+ % Basis", "× % Ges."};
		String[] opTips = {
			"add_value: Addiert den Wert direkt (+2.0 = +2)",
			"add_multiplied_base: Addiert Wert × Basis (0.5 = +50% Basis)",
			"add_multiplied_total: Multipliziert Gesamtwert mit (1 + Wert)"
		};
		for (int i = 0; i < ops.length; i++) {
			final AttributeModifier.Operation op = ops[i];
			int ox = opStartX + i * (opBtnW + 3);
			this.addRenderableWidget(
				new StyledButton(ox, cy, opBtnW, 18, Component.literal(opLabels[i]), () -> {
					draftOp = op;
					this.init();
				}, draftOp == op ? COL_ACCENT_PURPLE : 0)
					.setHighlighted(draftOp == op)
					.withTooltipText(opTips[i])
			);
		}

		cy += 24;

		// 3. Modular Slot Toggle Grid (single-select when editing, multi-select when creating new!)
		if (draftSlots == null || draftSlots.isEmpty()) {
			draftSlots = new java.util.LinkedHashSet<>(List.of(draftSlot != null ? draftSlot : EquipmentSlotGroup.MAINHAND));
		}
		boolean multiSlotMode = editingIdx < 0;
		EquipmentSlotGroup[] slots = EquipmentSlotGroup.values();
		int cols = Math.max(4, Math.min(6, rw / 52));
		int slotBtnW = Math.max(38, (rw - (cols - 1) * 3) / cols);
		for (int i = 0; i < slots.length; i++) {
			final EquipmentSlotGroup sg = slots[i];
			int col = i % cols;
			int row = i / cols;
			int sx = rx + col * (slotBtnW + 3);
			int sy = cy + row * 19;
			boolean isSel = multiSlotMode ? draftSlots.contains(sg) : (draftSlot == sg);
			this.addRenderableWidget(
				new StyledButton(sx, sy, slotBtnW, 17, Component.literal(sg.getSerializedName()), () -> {
					if (multiSlotMode) {
						if (draftSlots.contains(sg)) {
							if (draftSlots.size() > 1) draftSlots.remove(sg);
						} else {
							draftSlots.add(sg);
						}
						draftSlot = draftSlots.iterator().next();
					} else {
						draftSlot = sg;
						draftSlots.clear();
						draftSlots.add(sg);
					}
					this.init();
				}, isSel ? COL_ACCENT_BLUE : 0)
					.setHighlighted(isSel)
					.withTooltipText(multiSlotMode
						? "Toggle slot '" + sg.getSerializedName() + "' (multi-select creates 1 entry per slot)"
						: "Slot: " + sg.getSerializedName())
			);
		}

		int slotRows = (slots.length + cols - 1) / cols;
		cy += slotRows * 19 + 8;

		// 4. Action Row: Add / Update + Delete
		if (editingIdx >= 0 && editingIdx < entries.size()) {
			int updW = Math.min(120, rw - 72);
			this.addRenderableWidget(
				new StyledButton(rx, cy, updW, 20, Component.literal("Update Modifier"), () -> commitDraft(true), COL_ACCENT_BLUE)
					.withTooltipText("Save changes to the selected modifier")
			);
			this.addRenderableWidget(
				new StyledButton(rx + updW + 6, cy, 64, 20, Component.literal("Delete"), () -> {
					entries.remove(editingIdx);
					editingIdx = entries.isEmpty() ? -1 : Math.min(editingIdx, entries.size() - 1);
					if (editingIdx >= 0) loadEntryIntoDraft(editingIdx);
					showStatus("Modifier deleted.");
					this.init();
				}, COL_ACCENT_RED).withTooltipText("Remove this modifier")
			);
		} else {
			String addLbl = draftSlots.size() > 1 ? "+ Add (" + draftSlots.size() + " slots)" : "+ Add Modifier";
			this.addRenderableWidget(
				new StyledButton(rx, cy, Math.min(150, rw), 20, Component.literal(addLbl), () -> commitDraft(false), COL_ACCENT_GREEN)
					.withTooltipText("Add attribute modifier for all selected slots")
			);
		}
	}

	private void commitDraft(boolean updateExisting) {
		double amount;
		try {
			amount = Double.parseDouble(draftAmount);
		} catch (NumberFormatException e) {
			showStatus("Invalid number: " + draftAmount);
			return;
		}
		Identifier attrId = Identifier.tryParse(draftAttrId);
		if (attrId == null) {
			showStatus("Invalid attribute ID.");
			return;
		}
		var opt = BuiltInRegistries.ATTRIBUTE.get(attrId);
		if (opt.isEmpty()) {
			showStatus("Unknown attribute: " + draftAttrId);
			return;
		}
		Holder<Attribute> holder = opt.get();
		if (updateExisting && editingIdx >= 0 && editingIdx < entries.size()) {
			Identifier existingId = entries.get(editingIdx).modifier().id();
			AttributeModifier mod = new AttributeModifier(existingId, amount, draftOp);
			entries.set(editingIdx, new ItemAttributeModifiers.Entry(holder, mod, draftSlot));
			showStatus("Updated modifier!");
		} else {
			int added = 0;
			for (EquipmentSlotGroup sg : draftSlots) {
				String base = attrId.getPath() + "_" + sg.getSerializedName();
				Identifier modId = uniqueId(base);
				AttributeModifier mod = new AttributeModifier(modId, amount, draftOp);
				entries.add(new ItemAttributeModifiers.Entry(holder, mod, sg));
				added++;
			}
			editingIdx = entries.size() - 1;
			showStatus(added > 1 ? "Added " + added + " modifiers!" : "Added modifier!");
		}
		this.init();
	}

	private Identifier uniqueId(String base) {
		String clean = base.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
		int suffix = 0;
		while (true) {
			Identifier cand = Identifier.fromNamespaceAndPath("cnedit", suffix == 0 ? clean : clean + "_" + suffix);
			boolean taken = false;
			for (ItemAttributeModifiers.Entry e : entries) {
				if (e.modifier().id().equals(cand)) {
					taken = true;
					break;
				}
			}
			if (!taken) return cand;
			suffix++;
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);

		// Header
		graphics.text(this.font, "Attribute Modifiers Studio  (" + entries.size() + ")", panelX + 10, panelY + 11, COL_TEXT_PRIMARY);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);

		// Panes (with top accent bar + clear [ + NEW ] vs [ ✎ EDIT #N ] mode badge)
		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE, COL_BORDER);
		boolean isEdit = editingIdx >= 0;
		int modeCol = isEdit ? COL_ACCENT_BLUE : COL_ACCENT_GREEN;
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE, modeCol);
		graphics.fill(rightX + 1, rightY + 1, rightX + rightW - 1, rightY + 3, modeCol);

		String badge = isEdit ? "✎ EDIT #" + (editingIdx + 1) : "+ NEW";
		int bw = this.font.width(badge) + 8;
		graphics.fill(rightX + 8, rightY + 5, rightX + 8 + bw, rightY + 16, isEdit ? 0x443B82F6 : 0x4422C55E);
		graphics.text(this.font, badge, rightX + 12, rightY + 7, modeCol);

		String attrShort = draftAttrId.startsWith("minecraft:") ? draftAttrId.substring(10) : draftAttrId;
		String hint = isEdit ? attrShort : (attrShort + "  •  Multi-Slot");
		graphics.text(this.font, this.font.plainSubstrByWidth(hint, Math.max(40, rightW - bw - 22)), rightX + 12 + bw, rightY + 7, COL_TEXT_PRIMARY);

		// Left Pane: Active Modifiers List
		renderModifierList(graphics, mouseX, mouseY);

		super.extractRenderState(graphics, mouseX, mouseY, partialTick);

		if (statusMsg != null && System.currentTimeMillis() < statusUntilMs) {
			int tw = Math.min(220, this.font.width(statusMsg) + 14);
			int tx = panelX + (panelW - tw) / 2;
			int ty = panelY + 6;
			drawPanel(graphics, tx, ty, tw, 18, 0xEE14532D, COL_ACCENT_GREEN);
			graphics.centeredText(this.font, statusMsg, tx + tw / 2, ty + 5, COL_TEXT_PRIMARY);
		}
	}

	private void renderModifierList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int lx = leftX + 4;
		int lw = leftW - 8;
		if (entries.isEmpty()) {
			graphics.text(this.font, "No modifiers yet.", lx + 6, listY + 10, COL_TEXT_MUTED);
			return;
		}
		int totalH = entries.size() * LIST_ROW_H;
		int maxScroll = Math.max(0, totalH - listH);
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));

		graphics.enableScissor(lx, listY, lx + lw, listY + listH);
		for (int i = 0; i < entries.size(); i++) {
			int ry = listY + i * LIST_ROW_H - (int) listScroll;
			if (ry + LIST_ROW_H < listY || ry > listY + listH) continue;
			ItemAttributeModifiers.Entry e = entries.get(i);
			boolean sel = i == editingIdx;
			boolean hov = mouseX >= lx && mouseX < lx + lw && mouseY >= Math.max(listY, ry) && mouseY < Math.min(listY + listH, ry + LIST_ROW_H);
			if (sel) {
				graphics.fill(lx, ry, lx + lw, ry + LIST_ROW_H - 2, 0x662563EB);
			} else if (hov) {
				graphics.fill(lx, ry, lx + lw, ry + LIST_ROW_H - 2, 0x443B82F6);
			} else {
				graphics.fill(lx, ry, lx + lw, ry + LIST_ROW_H - 2, 0x441E293B);
			}
			String name = e.attribute().unwrapKey().map(k -> k.identifier().getPath()).orElse("attr");
			String amt = formatAmountOp(e.modifier().amount(), e.modifier().operation());
			String slot = "[" + e.slot().getSerializedName() + "]";
			graphics.text(this.font, this.font.plainSubstrByWidth(name, lw - 12), lx + 5, ry + 3, COL_TEXT_PRIMARY);
			graphics.text(this.font, this.font.plainSubstrByWidth(amt + "  " + slot, lw - 12), lx + 5, ry + 13, COL_TEXT_MUTED);
		}
		graphics.disableScissor();
	}

	private static String formatAmountOp(double amt, AttributeModifier.Operation op) {
		String sign = amt >= 0 ? "+" : "";
		return switch (op) {
			case ADD_VALUE -> sign + formatNum(amt);
			case ADD_MULTIPLIED_BASE -> sign + formatNum(amt * 100.0) + "% base";
			case ADD_MULTIPLIED_TOTAL -> sign + formatNum(amt * 100.0) + "% tot";
		};
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int lx = leftX + 4;
			int lw = leftW - 8;
			if (event.x() >= lx && event.x() < lx + lw && event.y() >= listY && event.y() < listY + listH) {
				int idx = (int) ((event.y() - listY + listScroll) / LIST_ROW_H);
				if (idx >= 0 && idx < entries.size()) {
					loadEntryIntoDraft(idx);
					this.init();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= leftX && mouseX <= leftX + leftW && mouseY >= listY && mouseY <= listY + listH) {
			int maxScroll = Math.max(0, entries.size() * LIST_ROW_H - listH);
			if (maxScroll > 0) {
				listScroll = Math.max(0, Math.min(maxScroll, listScroll - scrollY * LIST_ROW_H));
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	private static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg, int border) {
		g.fill(x, y, x + w, y + h, bg);
		g.fill(x, y, x + w, y + 1, border);
		g.fill(x, y + h - 1, x + w, y + h, border);
		g.fill(x, y, x + 1, y + h, border);
		g.fill(x + w - 1, y, x + w, y + h, border);
	}
}
