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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Full-screen Consumable Studio:
 * - Left pane: Seconds, Particles, Animation, and active On-Consume Effects list (click to delete)
 * - Right pane: Add On-Consume Effects (Status Effect with Duration/Level/Chance %, Clear All, Teleport Randomly, Play Sound)
 */
public class ConsumableStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT_PRIMARY = 0xFFF1F5F9;
	private static final int COL_TEXT_MUTED = 0xFF94A3B8;
	private static final int COL_ACCENT_BLUE = 0xFF3B82F6;
	private static final int COL_ACCENT_GREEN = 0xFF22C55E;
	private static final int COL_ACCENT_RED = 0xFFEF4444;
	private static final int COL_ACCENT_PURPLE = 0xFFA855F7;
	private static final int ROW_H = 22;

	private final Screen parent;
	private final Consumer<Consumable> onSave;

	private float seconds;
	private ItemUseAnimation animation;
	private Holder<SoundEvent> sound;
	private boolean particles;
	private final List<ConsumeEffect> effects;

	// Right-pane Add Effect tabs: 0=Status Effect, 1=Clear All, 2=Teleport, 3=Animation
	private int rightTab = 0;
	private String draftEffectId = "minecraft:regeneration";
	private String draftEffectSearch = "";
	private String draftDurSec = "10";
	private int draftLevel = 1;
	private String draftChancePct = "100";
	private String draftTeleportDiam = "16";
	private double listScroll = 0;

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listY, listH;

	public ConsumableStudioScreen(Screen parent, Consumable initial, Consumer<Consumable> onSave) {
		super(Component.literal("Consumable Studio"));
		this.parent = parent;
		this.onSave = onSave;
		Consumable c = initial != null
			? initial
			: new Consumable(Consumable.DEFAULT_CONSUME_SECONDS, ItemUseAnimation.EAT, SoundEvents.GENERIC_EAT, true, List.of());
		this.seconds = c.consumeSeconds();
		this.animation = c.animation();
		this.sound = c.sound();
		this.particles = c.hasConsumeParticles();
		this.effects = new ArrayList<>(c.onConsumeEffects());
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

		leftW = Math.max(170, Math.min(245, (int) (panelW * 0.40)));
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
					onSave.accept(new Consumable(seconds, animation, sound, particles, List.copyOf(effects)));
				}
				this.onClose();
			}, COL_ACCENT_GREEN)
		);

		// Left Pane: Seconds + Particles + Active Effects List
		EditBox secBox = new EditBox(this.font, leftX + 6, leftY + 18, 54, 17, Component.literal("Sec"));
		secBox.setValue(String.format(Locale.ROOT, "%.1f", seconds));
		secBox.setResponder(t -> {
			try {
				float v = Float.parseFloat(t.trim());
				if (v >= 0f && !Float.isNaN(v)) seconds = v;
			} catch (NumberFormatException ignored) {}
		});
		this.addRenderableWidget(secBox);

		this.addRenderableWidget(
			new StyledButton(leftX + 64, leftY + 18, leftW - 70, 17, Component.literal("Particles: " + (particles ? "ON" : "OFF")), () -> {
				particles = !particles;
				this.init();
			}, particles ? COL_ACCENT_GREEN : 0).setHighlighted(particles)
		);

		listY = leftY + 54;
		listH = Math.max(40, leftH - 60);

		// Right Pane: Mode Tabs (Status Effect | Animation | Special)
		int rx = rightX + 8;
		int rw = rightW - 16;
		int tabW = Math.max(54, (rw - 6) / 3);
		String[] tabs = {"+ Status Effect", "Animation", "Special"};
		for (int i = 0; i < tabs.length; i++) {
			final int idx = i;
			this.addRenderableWidget(
				new StyledButton(rx + i * (tabW + 3), rightY + 6, tabW, 18, Component.literal(tabs[i]), () -> {
					rightTab = idx;
					this.init();
				}, rightTab == idx ? COL_ACCENT_BLUE : 0).setHighlighted(rightTab == idx)
			);
		}

		int cy = rightY + 30;
		if (rightTab == 0) {
			buildStatusEffectTab(rx, cy, rw, rightH - 36);
		} else if (rightTab == 1) {
			buildAnimationTab(rx, cy, rw, rightH - 36);
		} else {
			buildSpecialTab(rx, cy, rw);
		}
	}

	private void buildStatusEffectTab(int rx, int cy, int rw, int availH) {
		RegistrySearchList.SearchEditBox searchBox = new RegistrySearchList.SearchEditBox(this.font, rx, cy, rw, 18, Component.literal("Effect"));
		searchBox.setHint(Component.literal("Search effect (e.g. regen, absorption, poison)…"));
		searchBox.setValue(draftEffectSearch);

		List<RegistrySearchList.Entry> effEntries = new ArrayList<>();
		for (Identifier id : BuiltInRegistries.MOB_EFFECT.keySet()) {
			MobEffect eff = BuiltInRegistries.MOB_EFFECT.getValue(id);
			if (eff != null) {
				effEntries.add(RegistrySearchList.Entry.ofColor(id.toString(), eff.getDisplayName().getString(), eff.getColor()));
			}
		}

		int listHeight = Math.max(46, availH - 76);
		RegistrySearchList list = new RegistrySearchList(this.font, rx, cy + 21, rw, listHeight, effEntries, entry -> {
			draftEffectId = entry.id();
		}).withSelectedId(draftEffectId);
		list.setFilter(draftEffectSearch);
		searchBox.linkList(list);
		searchBox.setResponder(q -> {
			draftEffectSearch = q;
			list.setFilter(q);
		});
		this.addRenderableWidget(searchBox);
		this.addRenderableWidget(list);

		cy += 21 + listHeight + 6;

		// Row: Duration (s) + Level + Chance (%)
		EditBox durBox = new EditBox(this.font, rx, cy, 42, 18, Component.literal("Sec"));
		durBox.setValue(draftDurSec);
		durBox.setResponder(v -> draftDurSec = v.trim());
		this.addRenderableWidget(durBox);

		int lx = rx + 48;
		this.addRenderableWidget(new StyledButton(lx, cy, 16, 18, Component.literal("-"), () -> {
			draftLevel = Math.max(1, draftLevel - 1);
			this.init();
		}));
		this.addRenderableWidget(new StyledButton(lx + 18, cy, 38, 18, Component.literal("Lv " + draftLevel), () -> {
			draftLevel = Math.min(255, draftLevel + 1);
			this.init();
		}));
		this.addRenderableWidget(new StyledButton(lx + 58, cy, 16, 18, Component.literal("+"), () -> {
			draftLevel = Math.min(255, draftLevel + 1);
			this.init();
		}));

		int cx = lx + 80;
		EditBox chanceBox = new EditBox(this.font, cx, cy, 38, 18, Component.literal("%"));
		chanceBox.setValue(draftChancePct);
		chanceBox.setResponder(v -> draftChancePct = v.trim());
		this.addRenderableWidget(chanceBox);

		cy += 24;
		this.addRenderableWidget(
			new StyledButton(rx, cy, Math.min(150, rw), 20, Component.literal("+ Add Status Effect"), () -> {
				Identifier id = Identifier.tryParse(draftEffectId);
				if (id == null) return;
				var opt = BuiltInRegistries.MOB_EFFECT.get(id);
				if (opt.isEmpty()) return;
				int ticks = 200;
				try { ticks = Math.max(1, Integer.parseInt(draftDurSec)) * 20; } catch (NumberFormatException ignored) {}
				float prob = 1.0f;
				try { prob = Math.max(0.01f, Math.min(1.0f, Float.parseFloat(draftChancePct) / 100.0f)); } catch (NumberFormatException ignored) {}
				MobEffectInstance inst = new MobEffectInstance(opt.get(), ticks, Math.max(0, Math.min(254, draftLevel - 1)));
				effects.add(new ApplyStatusEffectsConsumeEffect(inst, prob));
				this.init();
			}, COL_ACCENT_GREEN)
		);
	}

	private void buildAnimationTab(int rx, int cy, int rw, int availH) {
		ItemUseAnimation[] anims = ItemUseAnimation.values();
		List<RegistrySearchList.Entry> entries = new ArrayList<>();
		for (ItemUseAnimation a : anims) {
			entries.add(RegistrySearchList.Entry.of(a.getSerializedName(), a.getSerializedName()));
		}
		RegistrySearchList list = new RegistrySearchList(this.font, rx, cy, rw, Math.max(60, availH - 8), entries, entry -> {
			for (ItemUseAnimation a : anims) {
				if (a.getSerializedName().equals(entry.id())) {
					animation = a;
					break;
				}
			}
		}).withSelectedId(animation.getSerializedName());
		this.addRenderableWidget(list);
	}

	private void buildSpecialTab(int rx, int cy, int rw) {
		this.addRenderableWidget(
			new StyledButton(rx, cy, Math.min(180, rw), 20, Component.literal("+ Clear All Effects (Milk)"), () -> {
				effects.add(ClearAllStatusEffectsConsumeEffect.INSTANCE);
				this.init();
			}, COL_ACCENT_BLUE).withTooltipText("Removes all active status effects when consumed")
		);

		cy += 30;
		EditBox diamBox = new EditBox(this.font, rx, cy, 48, 18, Component.literal("Diameter"));
		diamBox.setValue(draftTeleportDiam);
		diamBox.setResponder(v -> draftTeleportDiam = v.trim());
		this.addRenderableWidget(diamBox);

		this.addRenderableWidget(
			new StyledButton(rx + 54, cy, Math.min(150, rw - 54), 18, Component.literal("+ Random Teleport"), () -> {
				float d = 16.0f;
				try { d = Math.max(1f, Float.parseFloat(draftTeleportDiam)); } catch (NumberFormatException ignored) {}
				effects.add(new TeleportRandomlyConsumeEffect(d, false));
				this.init();
			}, COL_ACCENT_PURPLE).withTooltipText("Teleports randomly within diameter (like Chorus Fruit)")
		);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);
		graphics.text(this.font, "Consumable Studio  (" + animation.getSerializedName() + ", " + effects.size() + " effects)", panelX + 10, panelY + 11, COL_TEXT_PRIMARY);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);

		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE, COL_BORDER);
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE, COL_BORDER);

		graphics.text(this.font, "Seconds:", leftX + 6, leftY + 6, COL_TEXT_MUTED);
		graphics.text(this.font, "On-Consume Effects (click × to remove):", leftX + 6, leftY + 42, COL_ACCENT_BLUE);

		renderEffectsList(graphics, mouseX, mouseY);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	private void renderEffectsList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int lx = leftX + 4;
		int lw = leftW - 8;
		if (effects.isEmpty()) {
			graphics.text(this.font, "No on-consume effects.", lx + 6, listY + 10, COL_TEXT_MUTED);
			return;
		}
		int maxScroll = Math.max(0, effects.size() * ROW_H - listH);
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		graphics.enableScissor(lx, listY, lx + lw, listY + listH);
		for (int i = 0; i < effects.size(); i++) {
			int ry = listY + i * ROW_H - (int) listScroll;
			if (ry + ROW_H < listY || ry > listY + listH) continue;
			boolean hov = mouseX >= lx && mouseX < lx + lw && mouseY >= Math.max(listY, ry) && mouseY < Math.min(listY + listH, ry + ROW_H);
			graphics.fill(lx, ry, lx + lw, ry + ROW_H - 2, hov ? 0x44EF4444 : 0x441E293B);
			String summary = summarizeEffect(effects.get(i));
			graphics.text(this.font, this.font.plainSubstrByWidth(summary, lw - 20), lx + 5, ry + 6, COL_TEXT_PRIMARY);
			graphics.text(this.font, "×", lx + lw - 12, ry + 6, COL_ACCENT_RED);
		}
		graphics.disableScissor();
	}

	private static String summarizeEffect(ConsumeEffect eff) {
		if (eff instanceof ApplyStatusEffectsConsumeEffect a) {
			String pct = Math.round(a.probability() * 100) + "%";
			if (!a.effects().isEmpty()) {
				MobEffectInstance m = a.effects().getFirst();
				return m.getEffect().value().getDisplayName().getString() + " " + (m.getAmplifier() + 1)
					+ " (" + (m.getDuration() / 20) + "s, " + pct + ")";
			}
			return "Apply Status (" + pct + ")";
		}
		if (eff instanceof ClearAllStatusEffectsConsumeEffect) return "Clear All Effects";
		if (eff instanceof TeleportRandomlyConsumeEffect t) return "Random Teleport (" + (int) t.diameter() + "m)";
		if (eff instanceof PlaySoundConsumeEffect p) return "Sound: " + p.sound().unwrapKey().map(k -> k.identifier().getPath()).orElse("?");
		return eff.getClass().getSimpleName();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int lx = leftX + 4;
			int lw = leftW - 8;
			if (event.x() >= lx && event.x() < lx + lw && event.y() >= listY && event.y() < listY + listH) {
				int idx = (int) ((event.y() - listY + listScroll) / ROW_H);
				if (idx >= 0 && idx < effects.size()) {
					effects.remove(idx);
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
			int maxScroll = Math.max(0, effects.size() * ROW_H - listH);
			if (maxScroll > 0) {
				listScroll = Math.max(0, Math.min(maxScroll, listScroll - scrollY * ROW_H));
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
