package com.cneditclient.ui;

import com.cneditclient.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Full-screen Enchantment Studio:
 * - Left pane: Active enchantments with click-to-select, level stepper, quick presets (Max/10/255), and delete.
 * - Right pane: Fuzzy-searchable list of all registered Enchantments.
 */
public class EnchantmentStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT_PRIMARY = 0xFFF1F5F9;
	private static final int COL_TEXT_MUTED = 0xFF94A3B8;
	private static final int COL_ACCENT_BLUE = 0xFF3B82F6;
	private static final int COL_ACCENT_GREEN = 0xFF22C55E;
	private static final int COL_ACCENT_RED = 0xFFEF4444;
	private static final int COL_ACCENT_PURPLE = 0xFFA855F7;
	private static final int LIST_ROW_H = 22;

	private final Screen parent;
	private final HolderLookup.Provider registries;
	private final Consumer<ItemEnchantments> onSave;
	private final Map<Holder<Enchantment>, Integer> activeMap = new LinkedHashMap<>();

	private List<Holder<Enchantment>> activeKeys = new ArrayList<>();
	private Holder<Enchantment> selectedHolder = null;
	private int draftLevel = 1;
	private String draftSearch = "";
	private double listScroll = 0;

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listY, listH;

	public EnchantmentStudioScreen(Screen parent, HolderLookup.Provider registries, ItemEnchantments initial, Consumer<ItemEnchantments> onSave) {
		super(Component.literal("Enchantment Studio"));
		this.parent = parent;
		this.registries = registries;
		this.onSave = onSave;
		if (initial != null) {
			for (var entry : initial.entrySet()) {
				activeMap.put(entry.getKey(), entry.getIntValue());
			}
		}
		refreshKeys();
		if (!activeKeys.isEmpty()) {
			selectedHolder = activeKeys.getFirst();
			draftLevel = activeMap.getOrDefault(selectedHolder, 1);
		}
	}

	private void refreshKeys() {
		activeKeys = new ArrayList<>(activeMap.keySet());
	}

	private List<Holder.Reference<Enchantment>> allEnchantments() {
		if (registries == null) return List.of();
		return registries.lookup(Registries.ENCHANTMENT)
			.map(lookup -> lookup.listElements()
				.sorted(Comparator.comparing(h -> h.key().identifier().getPath()))
				.toList())
			.orElse(List.of());
	}

	private ItemEnchantments buildResult() {
		ItemEnchantments.Mutable mut = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		for (var e : activeMap.entrySet()) {
			mut.set(e.getKey(), Math.max(1, Math.min(255, e.getValue())));
		}
		return mut.toImmutable();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		refreshKeys();

		int marginX = Math.max(12, Math.min(36, this.width / 14));
		int marginY = Math.max(10, Math.min(24, this.height / 16));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int headerH = 30;
		int contentY = panelY + headerH + 4;
		int contentH = panelH - headerH - 12;

		leftW = Math.max(165, Math.min(240, (int) (panelW * 0.38)));
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;

		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;

		// Header buttons
		int cancelW = 62;
		int saveW = 92;
		this.addRenderableWidget(
			new StyledButton(panelX + panelW - cancelW - 8, panelY + 6, cancelW, 18, Component.literal("Cancel"), this::onClose)
		);
		this.addRenderableWidget(
			new StyledButton(panelX + panelW - cancelW - saveW - 14, panelY + 6, saveW, 18, Component.literal("Save & Close"), () -> {
				if (onSave != null) onSave.accept(buildResult());
				this.onClose();
			}, COL_ACCENT_GREEN).withTooltipText("Apply enchantments back to the item")
		);

		listY = leftY + 20;
		listH = Math.max(40, leftH - 26);

		// Right pane: Fuzzy Search + Level controls
		int rx = rightX + 8;
		int rw = rightW - 16;
		int cy = rightY + 20;

		RegistrySearchList.SearchEditBox searchBox = new RegistrySearchList.SearchEditBox(this.font, rx, cy, rw, 18, Component.literal("Search"));
		searchBox.setHint(Component.literal("Search enchantment (e.g. sharp, prot, mend)…"));
		searchBox.setValue(draftSearch);

		List<RegistrySearchList.Entry> entries = new ArrayList<>();
		Map<String, Holder<Enchantment>> byId = new LinkedHashMap<>();
		for (var h : allEnchantments()) {
			String id = h.key().identifier().toString();
			String name = h.value().description().getString();
			byId.put(id, h);
			entries.add(RegistrySearchList.Entry.of(id, name));
		}

		int controlsH = 74;
		int listHeight = Math.max(50, rightH - 44 - controlsH);
		String selId = selectedHolder != null ? selectedHolder.unwrapKey().map(k -> k.identifier().toString()).orElse("") : "";
		RegistrySearchList list = new RegistrySearchList(this.font, rx, cy + 21, rw, listHeight, entries, entry -> {
			Holder<Enchantment> h = byId.get(entry.id());
			if (h != null) {
				selectedHolder = h;
				draftLevel = activeMap.getOrDefault(h, Math.max(1, draftLevel));
				this.init();
			}
		}).withSelectedId(selId);
		list.setFilter(draftSearch);
		searchBox.linkList(list);
		searchBox.setResponder(q -> {
			draftSearch = q;
			list.setFilter(q);
		});
		this.addRenderableWidget(searchBox);
		this.addRenderableWidget(list);

		cy += 21 + listHeight + 8;

		// Level stepper + quick presets
		int stepW = 18;
		int lvlBoxW = 42;
		this.addRenderableWidget(
			new StyledButton(rx, cy, stepW, 18, Component.literal("-"), () -> {
				draftLevel = Math.max(1, draftLevel - 1);
				if (selectedHolder != null && activeMap.containsKey(selectedHolder)) {
					activeMap.put(selectedHolder, draftLevel);
				}
				this.init();
			})
		);
		EditBox lvlBox = new EditBox(this.font, rx + stepW + 2, cy, lvlBoxW, 18, Component.literal("Lv"));
		lvlBox.setValue(String.valueOf(draftLevel));
		lvlBox.setResponder(t -> {
			try {
				int v = Integer.parseInt(t.trim());
				if (v >= 1 && v <= 255) {
					draftLevel = v;
				}
			} catch (NumberFormatException ignored) {}
		});
		this.addRenderableWidget(lvlBox);
		this.addRenderableWidget(
			new StyledButton(rx + stepW + 4 + lvlBoxW, cy, stepW, 18, Component.literal("+"), () -> {
				draftLevel = Math.min(255, draftLevel + 1);
				if (selectedHolder != null && activeMap.containsKey(selectedHolder)) {
					activeMap.put(selectedHolder, draftLevel);
				}
				this.init();
			})
		);

		int px = rx + stepW * 2 + lvlBoxW + 10;
		int maxVanilla = selectedHolder != null ? selectedHolder.value().getMaxLevel() : 5;
		this.addRenderableWidget(
			new StyledButton(px, cy, 46, 18, Component.literal("Max(" + maxVanilla + ")"), () -> {
				draftLevel = maxVanilla;
				if (selectedHolder != null) activeMap.put(selectedHolder, draftLevel);
				this.init();
			}).withTooltipText("Set to Vanilla max level")
		);
		px += 49;
		if (px + 34 <= rx + rw) {
			this.addRenderableWidget(
				new StyledButton(px, cy, 34, 18, Component.literal("Lv10"), () -> {
					draftLevel = 10;
					if (selectedHolder != null) activeMap.put(selectedHolder, draftLevel);
					this.init();
				})
			);
			px += 37;
		}
		if (px + 40 <= rx + rw) {
			this.addRenderableWidget(
				new StyledButton(px, cy, 40, 18, Component.literal("Lv255"), () -> {
					draftLevel = 255;
					if (selectedHolder != null) activeMap.put(selectedHolder, draftLevel);
					this.init();
				}, COL_ACCENT_PURPLE)
			);
		}

		cy += 24;
		boolean alreadyActive = selectedHolder != null && activeMap.containsKey(selectedHolder);
		this.addRenderableWidget(
			new StyledButton(rx, cy, Math.min(130, rw - 70), 20, Component.literal(alreadyActive ? "Update Level" : "+ Add Enchantment"), () -> {
				if (selectedHolder != null) {
					activeMap.put(selectedHolder, Math.max(1, Math.min(255, draftLevel)));
					this.init();
				}
			}, alreadyActive ? COL_ACCENT_BLUE : COL_ACCENT_GREEN)
		);
		if (alreadyActive) {
			this.addRenderableWidget(
				new StyledButton(rx + Math.min(130, rw - 70) + 6, cy, 62, 20, Component.literal("Remove"), () -> {
					activeMap.remove(selectedHolder);
					this.init();
				}, COL_ACCENT_RED)
			);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);
		graphics.text(this.font, "Enchantment Studio  (" + activeMap.size() + ")", panelX + 10, panelY + 11, COL_TEXT_PRIMARY);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);

		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE, COL_BORDER);
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE, COL_BORDER);

		graphics.text(this.font, "Active Enchantments", leftX + 6, leftY + 6, COL_ACCENT_PURPLE);
		String selName = selectedHolder != null ? selectedHolder.value().description().getString() : "Select an enchantment";
		graphics.text(this.font, selName, rightX + 8, rightY + 6, COL_ACCENT_BLUE);

		renderActiveList(graphics, mouseX, mouseY);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	private void renderActiveList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int lx = leftX + 4;
		int lw = leftW - 8;
		if (activeKeys.isEmpty()) {
			graphics.text(this.font, "No enchantments yet.", lx + 6, listY + 10, COL_TEXT_MUTED);
			return;
		}
		int maxScroll = Math.max(0, activeKeys.size() * LIST_ROW_H - listH);
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		graphics.enableScissor(lx, listY, lx + lw, listY + listH);
		for (int i = 0; i < activeKeys.size(); i++) {
			int ry = listY + i * LIST_ROW_H - (int) listScroll;
			if (ry + LIST_ROW_H < listY || ry > listY + listH) continue;
			Holder<Enchantment> h = activeKeys.get(i);
			int lvl = activeMap.getOrDefault(h, 1);
			boolean sel = h.equals(selectedHolder);
			boolean hov = mouseX >= lx && mouseX < lx + lw && mouseY >= Math.max(listY, ry) && mouseY < Math.min(listY + listH, ry + LIST_ROW_H);
			graphics.fill(lx, ry, lx + lw, ry + LIST_ROW_H - 2, sel ? 0x662563EB : (hov ? 0x443B82F6 : 0x441E293B));
			String name = h.value().description().getString();
			String lvlStr = "Lv " + lvl;
			int lvlW = this.font.width(lvlStr);
			graphics.text(this.font, this.font.plainSubstrByWidth(name, lw - lvlW - 14), lx + 5, ry + 6, COL_TEXT_PRIMARY);
			graphics.text(this.font, lvlStr, lx + lw - lvlW - 5, ry + 6, COL_ACCENT_PURPLE);
		}
		graphics.disableScissor();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int lx = leftX + 4;
			int lw = leftW - 8;
			if (event.x() >= lx && event.x() < lx + lw && event.y() >= listY && event.y() < listY + listH) {
				int idx = (int) ((event.y() - listY + listScroll) / LIST_ROW_H);
				if (idx >= 0 && idx < activeKeys.size()) {
					selectedHolder = activeKeys.get(idx);
					draftLevel = activeMap.getOrDefault(selectedHolder, 1);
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
			int maxScroll = Math.max(0, activeKeys.size() * LIST_ROW_H - listH);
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
