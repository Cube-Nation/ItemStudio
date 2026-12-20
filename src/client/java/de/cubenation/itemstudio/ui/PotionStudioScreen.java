package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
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
import java.util.function.UnaryOperator;

/**
 * Studio for {@code potion_contents}: every field of {@link PotionContents} is editable.
 * <p>
 * Left: a list whose first row is "Potion settings" (base potion, colour, custom name), followed by the custom
 * effects. Buttons below the list add / reorder / duplicate / remove the selected effect.
 * Right: a labelled editor for whatever is selected (same effect editor as the Consumable Studio).
 */
public class PotionStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_GREEN = 0xFF22C55E;
	private static final int COL_RED = 0xFFEF4444;
	private static final int ROW_H = 20;
	private static final String NAME_PREFIX = "item.minecraft.potion.effect.";
	private static final String NONE_ID = "none";
	private static final String DEFAULT_COLOR_ID = "default";

	/** Row index of the "Potion settings" row; effect i is shown at row i + 1. */
	private static final int SETTINGS_ROW = 0;

	private final Screen parent;
	private final Consumer<PotionContents> onSave;
	private Optional<Holder<Potion>> basePotion;
	private Optional<Integer> customColor;
	private Optional<String> customName;
	private final List<MobEffectInstance> effects = new ArrayList<>();

	/** Selected list row: 0 = potion settings, n = effect n-1. */
	private int selectedRow = SETTINGS_ROW;
	private double listScroll = 0;
	private String colorError = null;

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listX, listY, listW, listH;

	public PotionStudioScreen(Screen parent, PotionContents initial, Consumer<PotionContents> onSave) {
		super(Component.literal("Potion Studio"));
		this.parent = parent;
		this.onSave = onSave;
		PotionContents pc = initial != null ? initial : PotionContents.EMPTY;
		this.basePotion = pc.potion();
		this.customColor = pc.customColor();
		this.customName = pc.customName();
		this.effects.addAll(pc.customEffects());
	}

	/** Effects-only mode (entity data): no base potion, color or name; row 0 is just a header. */
	private boolean effectsOnly;
	private String studioTitle = "Potion Studio";

	/** Edits a plain effect list, e.g. the effects a mob spawns with. */
	public static PotionStudioScreen forEffects(Screen parent, String title, List<MobEffectInstance> initial, Consumer<List<MobEffectInstance>> onSave) {
		PotionStudioScreen s = new PotionStudioScreen(parent, new PotionContents(Optional.empty(), Optional.empty(), initial, Optional.empty()),
			pc -> onSave.accept(pc.customEffects()));
		s.effectsOnly = true;
		s.studioTitle = title;
		return s;
	}

	private PotionContents current() {
		return new PotionContents(basePotion, customColor, List.copyOf(effects), customName);
	}

	private int selectedEffect() {
		int i = selectedRow - 1;
		return i >= 0 && i < effects.size() ? i : -1;
	}

	@Override
	protected void init() {
		this.clearWidgets();
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int contentY = panelY + 34;
		int contentH = panelH - 42;
		leftW = Math.max(140, Math.min(220, (int) (panelW * 0.36)));
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;
		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;

		if (selectedRow > effects.size()) {
			selectedRow = effects.size();
		}

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), () -> {
			if (onSave != null) {
				onSave.accept(current());
			}
			onClose();
		}, COL_GREEN).withTooltipText("Write the potion contents back to the item"));

		buildLeftPane();
		if (rightScrollFor != selectedRow) {
			rightScroll = 0;
			rightScrollFor = selectedRow;
		}
		rightPane = new ScrollPane(rightX, rightY, rightW, rightH);
		rightAdd = rightPane.adder(this::addRenderableWidget);
		rightForm = null;
		if (selectedRow == SETTINGS_ROW) {
			buildSettingsEditor();
		} else {
			buildEffectEditor();
		}
		int clamped = rightPane.finish(rightForm == null ? rightY : rightForm.y(), rightScroll, v -> { rightScroll = v; this.init(); });
		if (clamped != rightScroll) {
			rightScroll = clamped;
			this.init();
		}
	}

	private int rightScroll = 0;
	private int rightScrollFor = -1;
	private ScrollPane rightPane;
	private FormBuilder rightForm;
	private java.util.function.Consumer<net.minecraft.client.gui.components.AbstractWidget> rightAdd = this::addRenderableWidget;

	// ---------------------------------------------------------------- left pane

	private void buildLeftPane() {
		int x = leftX + 6;
		int w = leftW - 12;
		this.addRenderableWidget(new TextLabel(x, leftY + 6, w, 12, Component.literal(effectsOnly ? "Effects" : "Potion & custom effects"), FormBuilder.COL_HEADING));
		listX = x;
		listY = leftY + 20;
		listW = w;
		listH = Math.max(ROW_H * 2, leftY + leftH - listY - 50);

		int by = listY + listH + 4;
		this.addRenderableWidget(FormBuilder.actionDropdown(this.font, x, by, w, "status effect to add", Choices.mobEffects(), "+ Add custom effect", false, e -> {
			Holder<MobEffect> h = effectHolder(e.id());
			if (h != null) {
				effects.add(new MobEffectInstance(h, 3600, 0));
				selectedRow = effects.size();
				listScroll = Double.MAX_VALUE;
			}
		}).withTooltipText("Add a custom effect. Custom effects are applied in addition to the base potion's effects."));

		int sel = selectedEffect();
		boolean has = sel >= 0;
		int by2 = by + 22;
		int bw = (w - 9) / 4;
		StyledButton up = new StyledButton(x, by2, bw, 18, Component.literal("▲"), () -> move(-1))
			.withTooltipText("Move the selected effect up");
		StyledButton down = new StyledButton(x + bw + 3, by2, bw, 18, Component.literal("▼"), () -> move(1))
			.withTooltipText("Move the selected effect down");
		StyledButton dup = new StyledButton(x + (bw + 3) * 2, by2, bw, 18, Component.literal("Copy"), () -> {
			int i = selectedEffect();
			if (i >= 0) {
				effects.add(i + 1, new MobEffectInstance(effects.get(i)));
				selectedRow = i + 2;
				this.init();
			}
		}).withTooltipText("Duplicate the selected effect");
		StyledButton rm = new StyledButton(x + (bw + 3) * 3, by2, w - (bw + 3) * 3, 18, Component.literal("× Del"), () -> {
			int i = selectedEffect();
			if (i >= 0) {
				effects.remove(i);
				selectedRow = effects.isEmpty() ? SETTINGS_ROW : Math.max(1, Math.min(selectedRow, effects.size()));
				this.init();
			}
		}, COL_RED).withTooltipText("Remove the selected custom effect");
		up.active = has && sel > 0;
		down.active = has && sel < effects.size() - 1;
		dup.active = has;
		rm.active = has;
		this.addRenderableWidget(up);
		this.addRenderableWidget(down);
		this.addRenderableWidget(dup);
		this.addRenderableWidget(rm);
	}

	private void move(int delta) {
		int i = selectedEffect();
		int target = i + delta;
		if (i < 0 || target < 0 || target >= effects.size()) return;
		effects.add(target, effects.remove(i));
		selectedRow = target + 1;
		this.init();
	}

	// ---------------------------------------------------------------- right pane: potion settings

	private void buildSettingsEditor() {
		if (effectsOnly) {
			rightForm = new FormBuilder(this.font, rightAdd, rightX + 6, rightY + 6 - rightScroll, rightW - 12);
			rightForm.heading("Effects");
			rightForm.note("Add effects with \"+ Add custom effect\" and select one in the list to edit its level, duration and particles.");
			return;
		}
		int x = rightX + 6;
		int w = rightW - 12;
		FormBuilder form = new FormBuilder(this.font, rightAdd, x, rightY + 6 - rightScroll, w, Math.min(96, w * 2 / 5));
		rightForm = form;
		form.heading("Potion settings");

		String baseId = basePotion.map(Choices::id).orElse(NONE_ID);
		form.dropdown("Base potion",
			"The vanilla potion this item is based on. It supplies the default effects, the default colour and "
				+ "the default name. Choose \"None\" for a potion that only has custom effects.",
			potionOptions(), baseId, basePotion.map(PotionStudioScreen::potionName).orElse("None"), false, e -> {
				if (NONE_ID.equals(e.id())) {
					basePotion = Optional.empty();
				} else {
					Holder<Potion> h = potionHolder(e.id());
					if (h != null) basePotion = Optional.of(h);
				}
			});

		form.dropdown("Colour",
			"Liquid / particle colour. \"Default\" mixes the colours of all effects (or water blue). "
				+ "Pick a preset here or type any hex colour below.",
			colorOptions(), customColor.map(ColorListEditor::hex).orElse(DEFAULT_COLOR_ID),
			customColor.map(ColorListEditor::describe).orElse("Default (from effects)"), false, e -> {
				if (DEFAULT_COLOR_ID.equals(e.id())) {
					customColor = Optional.empty();
				} else {
					Integer rgb = ColorListEditor.parseHex(e.id());
					if (rgb != null) customColor = Optional.of(rgb);
				}
				colorError = null;
			});

		EditBox hex = form.text("Hex colour", "Custom colour as #RRGGBB (e.g. #FF8800). Leave empty to use the default colour.",
			customColor.map(ColorListEditor::hex).orElse(""), "#RRGGBB (empty = default)", 7, t -> {});
		int boxY = hex.getY();
		int boxRight = hex.getX() + hex.getWidth();
		hex.setWidth(Math.min(70, hex.getWidth() - 22));
		int swX = hex.getX() + hex.getWidth() + 4;
		ColorSwatch swatch = new ColorSwatch(swX, boxY + 2, 14, 14);
		rightAdd.accept(swatch);
		int errX = swX + 18;
		if (boxRight - errX > 20) {
			rightAdd.accept(new TextLabel(errX, boxY, boxRight - errX, 18,
				() -> colorError == null ? null : Component.literal("✗ " + colorError), FormBuilder.COL_ERROR));
		}
		hex.setResponder(t -> {
			if (t.isBlank()) {
				customColor = Optional.empty();
				colorError = null;
				hex.setTextColor(0xFFE0E0E0);
				return;
			}
			Integer rgb = ColorListEditor.parseHex(t);
			if (rgb == null) {
				colorError = "use #RRGGBB";
				hex.setTextColor(FormBuilder.COL_ERROR);
			} else {
				customColor = Optional.of(rgb);
				colorError = null;
				hex.setTextColor(0xFFE0E0E0);
			}
		});

		form.text("Custom name",
			"Overrides the translation key used for the item name: item.minecraft.potion.effect.<name> "
				+ "(splash_potion / lingering_potion / tipped_arrow use their own prefix). Example: \"swiftness\" → "
				+ "\"Potion of Swiftness\". This is NOT free text — for a free-text name use the custom_name component. "
				+ "Leave empty to use the base potion's name.",
			customName.orElse(""), "e.g. swiftness (empty = base potion)", 128, t -> {
				String s = t.trim();
				customName = s.isEmpty() ? Optional.empty() : Optional.of(s);
			});
		form.dynamicNote(this::namePreview);
		form.gap(4);

		form.heading("Effects from base potion");
		List<MobEffectInstance> base = basePotion.map(h -> h.value().getEffects()).orElse(List.of());
		if (base.isEmpty()) {
			form.note("(none) — only the custom effects on the left apply.");
		} else {
			List<String> names = new ArrayList<>();
			for (MobEffectInstance m : base) {
				names.add(ConsumableStudioScreen.describe(m));
			}
			form.note(String.join(", ", names) + ". Custom effects are applied in addition.");
		}
	}

	private Component namePreview() {
		String key = NAME_PREFIX + customName.orElseGet(() -> basePotion.map(h -> h.value().name()).orElse("empty"));
		boolean known = Language.getInstance().has(key);
		String shown = current().getName(NAME_PREFIX).getString();
		if (customName.isPresent() && !known) {
			return Component.literal("⚠ No translation for \"" + key + "\" — the raw key is shown").withStyle(ChatFormatting.GOLD);
		}
		return Component.literal("Shown as: ").append(Component.literal(shown).withStyle(ChatFormatting.WHITE));
	}

	private static List<RegistrySearchList.Entry> potionOptions() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		out.add(RegistrySearchList.Entry.ofColor(NONE_ID, "None (no base potion)", PotionContents.BASE_POTION_COLOR & 0xFFFFFF));
		List<RegistrySearchList.Entry> potions = new ArrayList<>();
		for (Identifier id : BuiltInRegistries.POTION.keySet()) {
			Potion p = BuiltInRegistries.POTION.getValue(id);
			if (p == null) continue;
			int color = PotionContents.getColorOptional(p.getEffects()).orElse(PotionContents.BASE_POTION_COLOR);
			String name = translated(NAME_PREFIX + p.name(), Choices.pretty(p.name()));
			potions.add(RegistrySearchList.Entry.ofColor(id.toString(), name + "  (" + Choices.shortId(id.toString()) + ")", color & 0xFFFFFF));
		}
		potions.sort((a, b) -> a.id().compareTo(b.id()));
		out.addAll(potions);
		return out;
	}

	private static String potionName(Holder<Potion> h) {
		return translated(NAME_PREFIX + h.value().name(), Choices.pretty(h.value().name())) + " (" + Choices.shortId(h) + ")";
	}

	private static String translated(String key, String fallback) {
		return Language.getInstance().has(key) ? Component.translatable(key).getString() : fallback;
	}

	private static List<RegistrySearchList.Entry> colorOptions() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		out.add(RegistrySearchList.Entry.ofColor(DEFAULT_COLOR_ID, "Default (mixed from the effects)", PotionContents.BASE_POTION_COLOR & 0xFFFFFF));
		List<RegistrySearchList.Entry> effectColors = new ArrayList<>();
		for (Identifier id : BuiltInRegistries.MOB_EFFECT.keySet()) {
			MobEffect eff = BuiltInRegistries.MOB_EFFECT.getValue(id);
			if (eff == null) continue;
			int rgb = eff.getColor() & 0xFFFFFF;
			effectColors.add(RegistrySearchList.Entry.ofColor(ColorListEditor.hex(rgb),
				eff.getDisplayName().getString() + " colour  " + ColorListEditor.hex(rgb), rgb));
		}
		effectColors.sort((a, b) -> a.displayName().compareToIgnoreCase(b.displayName()));
		out.addAll(ColorListEditor.dyeOptions());
		for (RegistrySearchList.Entry e : effectColors) {
			if (out.stream().noneMatch(o -> o.id().equals(e.id()))) out.add(e);
		}
		return out;
	}

	// ---------------------------------------------------------------- right pane: effect editor

	private void buildEffectEditor() {
		int idx = selectedEffect();
		if (idx < 0) return;
		int x = rightX + 6;
		int w = rightW - 12;
		FormBuilder form = new FormBuilder(this.font, rightAdd, x, rightY + 6 - rightScroll, w, Math.min(96, w * 2 / 5));
		rightForm = form;
		MobEffectInstance inst = effects.get(idx);
		form.heading("Custom effect #" + (idx + 1) + ": " + inst.getEffect().value().getDisplayName().getString());
		form.dropdown("Effect", "Which status effect is applied when the potion is drunk / splashes.", Choices.mobEffects(),
			Choices.id(inst.getEffect()), inst.getEffect().value().getDisplayName().getString(), false, e -> {
				Holder<MobEffect> h = effectHolder(e.id());
				if (h != null) updateEffect(i -> copy(h, i.getDuration(), i.getAmplifier(), i.isAmbient(), i.isVisible(), i.showIcon()));
			});
		boolean infinite = inst.isInfiniteDuration();
		form.toggle("Infinite duration", "Effect never runs out (shown as ∞).", infinite, v -> {
			updateEffect(i -> copy(i.getEffect(), v ? MobEffectInstance.INFINITE_DURATION : 3600, i.getAmplifier(), i.isAmbient(), i.isVisible(), i.showIcon()));
			this.init();
		});
		if (!infinite) {
			form.number("Duration (s)", "How long the effect lasts, in seconds (20 ticks = 1 s). Lingering potions / tipped arrows scale this down.",
				inst.getDuration() / 20.0, 0.05, 100_000_000, 5, false,
				v -> updateEffect(i -> copy(i.getEffect(), Math.max(1, (int) Math.min(Integer.MAX_VALUE, Math.round(v * 20))), i.getAmplifier(), i.isAmbient(), i.isVisible(), i.showIcon())));
		}
		form.number("Level", "Effect level as shown in-game (Level 1 = amplifier 0). Max 256.",
			inst.getAmplifier() + 1, 1, 256, 1, true,
			v -> updateEffect(i -> copy(i.getEffect(), i.getDuration(), (int) v - 1, i.isAmbient(), i.isVisible(), i.showIcon())));
		form.toggle("Show particles", "Swirling effect particles around the entity.", inst.isVisible(),
			v -> updateEffect(i -> copy(i.getEffect(), i.getDuration(), i.getAmplifier(), i.isAmbient(), v, i.showIcon())));
		form.toggle("Ambient (faint)", "Makes particles translucent, like beacon effects.", inst.isAmbient(),
			v -> updateEffect(i -> copy(i.getEffect(), i.getDuration(), i.getAmplifier(), v, i.isVisible(), i.showIcon())));
		form.toggle("Show HUD icon", "Show the effect icon in the top-right corner of the screen.", inst.showIcon(),
			v -> updateEffect(i -> copy(i.getEffect(), i.getDuration(), i.getAmplifier(), i.isAmbient(), i.isVisible(), v)));
	}

	private void updateEffect(UnaryOperator<MobEffectInstance> op) {
		int i = selectedEffect();
		if (i >= 0) {
			effects.set(i, op.apply(effects.get(i)));
		}
	}

	private static MobEffectInstance copy(Holder<MobEffect> effect, int duration, int amplifier, boolean ambient, boolean visible, boolean icon) {
		return new MobEffectInstance(effect, duration, Math.max(0, Math.min(MobEffectInstance.MAX_AMPLIFIER, amplifier)), ambient, visible, icon);
	}

	// ---------------------------------------------------------------- helpers

	private static Holder<MobEffect> effectHolder(String id) {
		Identifier rl = Identifier.tryParse(id);
		return rl == null ? null : BuiltInRegistries.MOB_EFFECT.get(rl).map(r -> (Holder<MobEffect>) r).orElse(null);
	}

	private static Holder<Potion> potionHolder(String id) {
		Identifier rl = Identifier.tryParse(id);
		return rl == null ? null : BuiltInRegistries.POTION.get(rl).map(r -> (Holder<Potion>) r).orElse(null);
	}

	// ---------------------------------------------------------------- rendering & input

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER);
		graphics.text(this.font, studioTitle, panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE);
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE);
		renderList(graphics, mouseX, mouseY);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}
	}

	private void renderList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.fill(listX, listY, listX + listW, listY + listH, 0x66000000);
		graphics.outline(listX, listY, listW, listH, COL_BORDER);
		int rows = effects.size() + 1;
		int maxScroll = Math.max(0, rows * ROW_H - (listH - 2));
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		graphics.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
		for (int r = 0; r < rows; r++) {
			int ry = listY + 1 + r * ROW_H - (int) listScroll;
			if (ry + ROW_H < listY || ry > listY + listH) continue;
			boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_H && mouseY >= listY && mouseY < listY + listH;
			int bg = r == selectedRow ? 0x772563EB : hov ? 0x44334155 : 0;
			if (bg != 0) graphics.fill(listX + 1, ry, listX + listW - 1, ry + ROW_H, bg);
			if (r == SETTINGS_ROW) {
				if (!effectsOnly) {
					graphics.fill(listX + 5, ry + 6, listX + 11, ry + 12, 0xFF000000 | current().getColor());
				}
				String text = effectsOnly ? "✦ Effects" : "⚗ " + basePotion.map(h -> Choices.pretty(Choices.id(h))).orElse("No base potion") + " · settings";
				graphics.text(this.font, this.font.plainSubstrByWidth(text, listW - 20), listX + 15, ry + 6, 0xFF93C5FD);
				graphics.fill(listX + 3, ry + ROW_H - 1, listX + listW - 3, ry + ROW_H, COL_BORDER);
			} else {
				MobEffectInstance m = effects.get(r - 1);
				graphics.fill(listX + 5, ry + 6, listX + 11, ry + 12, 0xFF000000 | m.getEffect().value().getColor());
				String text = r + ". " + ConsumableStudioScreen.describe(m);
				graphics.text(this.font, this.font.plainSubstrByWidth(text, listW - 20), listX + 15, ry + 6, COL_TEXT);
			}
		}
		if (effects.isEmpty()) {
			graphics.text(this.font, this.font.plainSubstrByWidth("No custom effects", listW - 12), listX + 6, listY + 1 + ROW_H + 6 - (int) listScroll, COL_MUTED);
		}
		graphics.disableScissor();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			double mx = event.x();
			double my = event.y();
			if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
				int r = (int) ((my - listY - 1 + listScroll) / ROW_H);
				if (r >= 0 && r <= effects.size()) {
					selectedRow = r;
					colorError = null;
					this.init();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			int maxScroll = Math.max(0, (effects.size() + 1) * ROW_H - (listH - 2));
			listScroll = Math.max(0, Math.min(maxScroll, listScroll - scrollY * ROW_H));
			return true;
		}
		if (rightPane != null && rightPane.contains(mouseX, mouseY) && rightPane.maxScroll() > 0) {
			int next = rightPane.scrollBy(rightScroll, scrollY);
			if (next != rightScroll) {
				rightScroll = next;
				this.init();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	private static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg) {
		g.fill(x, y, x + w, y + h, bg);
		g.outline(x, y, w, h, COL_BORDER);
	}

	/** Live swatch of the current potion colour (custom colour or the computed default). */
	private final class ColorSwatch extends net.minecraft.client.gui.components.AbstractWidget {
		ColorSwatch(int x, int y, int w, int h) {
			super(x, y, w, h, Component.empty());
			this.active = false;
			this.setTooltip(Tooltip.create(Component.literal("Current colour (custom or default)")));
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF0F172A);
			graphics.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1, 0xFF000000 | current().getColor());
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			return false;
		}

		@Override
		protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
		}
	}
}
