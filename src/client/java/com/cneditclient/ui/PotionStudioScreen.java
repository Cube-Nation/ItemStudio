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
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Full-screen Potion & Effects Studio:
 * - Left pane: Custom color hex + active Custom Effects list (click any effect to edit!)
 * - Right pane: Fuzzy-searchable MobEffect list (with effect color dots), Duration (s / ∞),
 *   Amplifier (1-255), Ambient/Particles/Icon toggles, and Add/Update/Delete.
 */
public class PotionStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT_PRIMARY = 0xFFF1F5F9;
	private static final int COL_TEXT_MUTED = 0xFF94A3B8;
	private static final int COL_ACCENT_BLUE = 0xFF3B82F6;
	private static final int COL_ACCENT_GREEN = 0xFF22C55E;
	private static final int COL_ACCENT_RED = 0xFFEF4444;
	private static final int LIST_ROW_H = 26;

	private final Screen parent;
	private final Consumer<PotionContents> onSave;
	private Optional<Holder<Potion>> basePotion;
	private Optional<Integer> customColor;
	private Optional<String> customName;
	private final List<MobEffectInstance> effects = new ArrayList<>();

	private int editingIdx = -1;
	private String draftEffectId = "minecraft:speed";
	private String draftDurationSec = "60";
	private boolean draftInfinite = false;
	private int draftLevel = 1; // 1-based UI (amplifier = draftLevel - 1)
	private boolean draftAmbient = false;
	private boolean draftParticles = true;
	private boolean draftIcon = true;
	private String draftSearch = "";
	private String draftColorHex = "";
	private double listScroll = 0;

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listY, listH;

	public PotionStudioScreen(Screen parent, PotionContents initial, Consumer<PotionContents> onSave) {
		super(Component.literal("Potion & Effects Studio"));
		this.parent = parent;
		this.onSave = onSave;
		if (initial != null) {
			this.basePotion = initial.potion();
			this.customColor = initial.customColor();
			this.customName = initial.customName();
			this.effects.addAll(initial.customEffects());
			this.draftColorHex = customColor.map(c -> String.format("#%06X", c & 0xFFFFFF)).orElse("");
		} else {
			this.basePotion = Optional.empty();
			this.customColor = Optional.empty();
			this.customName = Optional.empty();
		}
		// Start in New Effect mode; click any left entry to edit it.
		this.editingIdx = -1;
	}

	private void loadEffectIntoDraft(int idx) {
		if (idx < 0 || idx >= effects.size()) {
			editingIdx = -1;
			return;
		}
		editingIdx = idx;
		MobEffectInstance e = effects.get(idx);
		draftEffectId = e.getEffect().unwrapKey().map(k -> k.identifier().toString()).orElse("minecraft:speed");
		draftInfinite = e.isInfiniteDuration();
		draftDurationSec = draftInfinite ? "60" : String.valueOf(Math.max(1, e.getDuration() / 20));
		draftLevel = e.getAmplifier() + 1;
		draftAmbient = e.isAmbient();
		draftParticles = e.isVisible();
		draftIcon = e.showIcon();
	}

	@Override
	protected void init() {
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

		leftW = Math.max(165, Math.min(235, (int) (panelW * 0.36)));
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
				if (onSave != null) {
					onSave.accept(new PotionContents(basePotion, customColor, List.copyOf(effects), customName));
				}
				this.onClose();
			}, COL_ACCENT_GREEN)
		);

		// Left Pane: Custom Color + New Effect + Effects List
		EditBox colorBox = new EditBox(this.font, leftX + 6, leftY + 18, leftW - 56, 16, Component.literal("Color"));
		colorBox.setHint(Component.literal("#RRGGBB (opt)"));
		colorBox.setValue(draftColorHex);
		colorBox.setResponder(v -> {
			draftColorHex = v.trim();
			if (draftColorHex.isEmpty()) {
				customColor = Optional.empty();
			} else {
				Integer rgb = RichTextDocument.parseHexRgb(draftColorHex);
				if (rgb != null) customColor = Optional.of(rgb);
			}
		});
		this.addRenderableWidget(colorBox);
		this.addRenderableWidget(
			new StyledButton(leftX + leftW - 46, leftY + 18, 40, 16, Component.literal("Clear"), () -> {
				draftColorHex = "";
				customColor = Optional.empty();
				this.init();
			})
		);

		this.addRenderableWidget(
			new StyledButton(leftX + 6, leftY + 40, leftW - 12, 18, Component.literal("+ New Effect"), () -> {
				editingIdx = -1;
				this.init();
			}, COL_ACCENT_GREEN).setHighlighted(editingIdx == -1)
		);
		listY = leftY + 62;
		listH = Math.max(40, leftH - 68);

		// Right Pane: Effect Search + Duration/Level/Toggles
		buildRightEditor();
	}

	private void buildRightEditor() {
		int rx = rightX + 8;
		int rw = rightW - 16;
		int cy = rightY + 20;

		RegistrySearchList.SearchEditBox searchBox = new RegistrySearchList.SearchEditBox(this.font, rx, cy, rw, 18, Component.literal("Effect"));
		searchBox.setHint(Component.literal("Search effect (e.g. speed, regen, strength)…"));
		searchBox.setValue(draftSearch);

		List<RegistrySearchList.Entry> effEntries = new ArrayList<>();
		for (Identifier id : BuiltInRegistries.MOB_EFFECT.keySet()) {
			MobEffect eff = BuiltInRegistries.MOB_EFFECT.getValue(id);
			if (eff != null) {
				effEntries.add(RegistrySearchList.Entry.ofColor(id.toString(), eff.getDisplayName().getString(), eff.getColor()));
			}
		}

		int bottomH = 98;
		int searchH = Math.max(46, Math.min(130, rightH - 44 - bottomH));
		RegistrySearchList list = new RegistrySearchList(this.font, rx, cy + 21, rw, searchH, effEntries, entry -> {
			draftEffectId = entry.id();
		}).withSelectedId(draftEffectId);
		list.setFilter(draftSearch);
		searchBox.linkList(list);
		searchBox.setResponder(q -> {
			draftSearch = q;
			list.setFilter(q);
		});
		this.addRenderableWidget(searchBox);
		this.addRenderableWidget(list);

		cy += 21 + searchH + 8;

		// Row: Duration (s) + ∞ + Level stepper
		EditBox durBox = new EditBox(this.font, rx, cy, 48, 18, Component.literal("Sec"));
		durBox.setValue(draftInfinite ? "∞" : draftDurationSec);
		durBox.setEditable(!draftInfinite);
		durBox.setResponder(v -> draftDurationSec = v.trim());
		this.addRenderableWidget(durBox);

		this.addRenderableWidget(
			new StyledButton(rx + 51, cy, 24, 18, Component.literal("∞"), () -> {
				draftInfinite = !draftInfinite;
				this.init();
			}, draftInfinite ? COL_ACCENT_BLUE : 0).setHighlighted(draftInfinite).withTooltipText("Toggle infinite duration")
		);

		int lx = rx + 82;
		this.addRenderableWidget(
			new StyledButton(lx, cy, 18, 18, Component.literal("-"), () -> {
				draftLevel = Math.max(1, draftLevel - 1);
				this.init();
			})
		);
		this.addRenderableWidget(
			new StyledButton(lx + 20, cy, 44, 18, Component.literal("Lv " + draftLevel), () -> {
				draftLevel = Math.min(255, draftLevel + 1);
				this.init();
			}).withTooltipText("Effect level (1-255)")
		);
		this.addRenderableWidget(
			new StyledButton(lx + 66, cy, 18, 18, Component.literal("+"), () -> {
				draftLevel = Math.min(255, draftLevel + 1);
				this.init();
			})
		);

		cy += 22;

		// Row: Toggles (Ambient, Particles, Icon)
		int tw = Math.max(54, (rw - 6) / 3);
		this.addRenderableWidget(
			new StyledButton(rx, cy, tw, 17, Component.literal((draftAmbient ? "✓ " : "") + "Ambient"), () -> {
				draftAmbient = !draftAmbient;
				this.init();
			}).setHighlighted(draftAmbient)
		);
		this.addRenderableWidget(
			new StyledButton(rx + tw + 3, cy, tw, 17, Component.literal((draftParticles ? "✓ " : "") + "Particles"), () -> {
				draftParticles = !draftParticles;
				this.init();
			}).setHighlighted(draftParticles)
		);
		this.addRenderableWidget(
			new StyledButton(rx + (tw + 3) * 2, cy, tw, 17, Component.literal((draftIcon ? "✓ " : "") + "Icon"), () -> {
				draftIcon = !draftIcon;
				this.init();
			}).setHighlighted(draftIcon)
		);

		cy += 24;

		// Action row
		if (editingIdx >= 0 && editingIdx < effects.size()) {
			int updW = Math.min(120, rw - 70);
			this.addRenderableWidget(
				new StyledButton(rx, cy, updW, 20, Component.literal("Update Effect"), () -> commitEffect(true), COL_ACCENT_BLUE)
			);
			this.addRenderableWidget(
				new StyledButton(rx + updW + 6, cy, 62, 20, Component.literal("Delete"), () -> {
					effects.remove(editingIdx);
					editingIdx = effects.isEmpty() ? -1 : Math.min(editingIdx, effects.size() - 1);
					if (editingIdx >= 0) loadEffectIntoDraft(editingIdx);
					this.init();
				}, COL_ACCENT_RED)
			);
		} else {
			this.addRenderableWidget(
				new StyledButton(rx, cy, Math.min(130, rw), 20, Component.literal("+ Add Effect"), () -> commitEffect(false), COL_ACCENT_GREEN)
			);
		}
	}

	private void commitEffect(boolean update) {
		Identifier id = Identifier.tryParse(draftEffectId);
		if (id == null) return;
		var opt = BuiltInRegistries.MOB_EFFECT.get(id);
		if (opt.isEmpty()) return;
		int durTicks = MobEffectInstance.INFINITE_DURATION;
		if (!draftInfinite) {
			try {
				durTicks = Math.max(1, Integer.parseInt(draftDurationSec)) * 20;
			} catch (NumberFormatException e) {
				durTicks = 60 * 20;
			}
		}
		MobEffectInstance inst = new MobEffectInstance(opt.get(), durTicks, Math.max(0, Math.min(254, draftLevel - 1)), draftAmbient, draftParticles, draftIcon);
		if (update && editingIdx >= 0 && editingIdx < effects.size()) {
			effects.set(editingIdx, inst);
		} else {
			effects.add(inst);
			editingIdx = effects.size() - 1;
		}
		this.init();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);
		graphics.text(this.font, "Potion & Effects Studio  (" + effects.size() + " effects)", panelX + 10, panelY + 11, COL_TEXT_PRIMARY);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);

		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE, COL_BORDER);
		boolean isEdit = editingIdx >= 0;
		int modeCol = isEdit ? COL_ACCENT_BLUE : COL_ACCENT_GREEN;
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE, modeCol);
		graphics.fill(rightX + 1, rightY + 1, rightX + rightW - 1, rightY + 3, modeCol);

		graphics.text(this.font, "Custom Color:", leftX + 6, leftY + 6, COL_TEXT_MUTED);
		if (customColor.isPresent()) {
			graphics.fill(leftX + 82, leftY + 6, leftX + 94, leftY + 14, 0xFF000000 | customColor.get());
		}

		String badge = isEdit ? "✎ EDIT #" + (editingIdx + 1) : "+ NEW";
		int bw = this.font.width(badge) + 8;
		graphics.fill(rightX + 8, rightY + 5, rightX + 8 + bw, rightY + 16, isEdit ? 0x443B82F6 : 0x4422C55E);
		graphics.text(this.font, badge, rightX + 12, rightY + 7, modeCol);
		String effShort = draftEffectId.startsWith("minecraft:") ? draftEffectId.substring(10) : draftEffectId;
		graphics.text(this.font, effShort, rightX + 12 + bw, rightY + 7, COL_TEXT_PRIMARY);

		renderEffectsList(graphics, mouseX, mouseY);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	private void renderEffectsList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int lx = leftX + 4;
		int lw = leftW - 8;
		if (effects.isEmpty()) {
			graphics.text(this.font, "No custom effects.", lx + 6, listY + 10, COL_TEXT_MUTED);
			return;
		}
		int maxScroll = Math.max(0, effects.size() * LIST_ROW_H - listH);
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		graphics.enableScissor(lx, listY, lx + lw, listY + listH);
		for (int i = 0; i < effects.size(); i++) {
			int ry = listY + i * LIST_ROW_H - (int) listScroll;
			if (ry + LIST_ROW_H < listY || ry > listY + listH) continue;
			MobEffectInstance e = effects.get(i);
			boolean sel = i == editingIdx;
			boolean hov = mouseX >= lx && mouseX < lx + lw && mouseY >= Math.max(listY, ry) && mouseY < Math.min(listY + listH, ry + LIST_ROW_H);
			graphics.fill(lx, ry, lx + lw, ry + LIST_ROW_H - 2, sel ? 0x662563EB : (hov ? 0x443B82F6 : 0x441E293B));
			int col = e.getEffect().value().getColor();
			graphics.fill(lx + 4, ry + 5, lx + 8, ry + 19, 0xFF000000 | col);
			String name = e.getEffect().value().getDisplayName().getString() + " " + (e.getAmplifier() + 1);
			String dur = e.isInfiniteDuration() ? "∞" : (e.getDuration() / 20) + "s";
			graphics.text(this.font, this.font.plainSubstrByWidth(name, lw - 16), lx + 12, ry + 3, COL_TEXT_PRIMARY);
			graphics.text(this.font, dur, lx + 12, ry + 13, COL_TEXT_MUTED);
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
				if (idx >= 0 && idx < effects.size()) {
					loadEffectIntoDraft(idx);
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
			int maxScroll = Math.max(0, effects.size() * LIST_ROW_H - listH);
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
