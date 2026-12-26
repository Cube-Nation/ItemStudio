package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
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

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Studio for {@code potion_contents}: every field of {@link PotionContents} is editable.
 * <p>
 * Left: a list whose first row is "Potion settings" (base potion, colour, custom name), followed by the custom
 * effects. Buttons below the list add / reorder / duplicate / remove the selected effect.
 * Right: a labelled editor for whatever is selected (same effect editor as the Consumable Studio).
 */
public class PotionStudioScreen extends StudioScreen {
	private static final int ROW_H = 20;
	private static final String NAME_PREFIX = "item.minecraft.potion.effect.";
	private static final String NONE_ID = "none";
	private static final String DEFAULT_COLOR_ID = "default";

	/** Row index of the "Potion settings" row; effect i is shown at row i + 1. */
	private static final int SETTINGS_ROW = 0;

	private final Consumer<PotionContents> onSave;
	private Optional<Holder<Potion>> basePotion;
	private Optional<Integer> customColor;
	private Optional<String> customName;
	private final List<MobEffectInstance> effects = new ArrayList<>();

	/** Selected list row: 0 = potion settings, n = effect n-1. */
	private int selectedRow = SETTINGS_ROW;
	private String colorError = null;
	/** Effects-only mode (entity data): no base potion, color or name; row 0 is just a header. */
	private final boolean effectsOnly;

	private final RowList list = addList(new EffectList());
	private final Column editor = new Column();

	public PotionStudioScreen(Screen parent, PotionContents initial, Consumer<PotionContents> onSave) {
		this(parent, "Potion Studio", false, initial, onSave);
	}

	private PotionStudioScreen(Screen parent, String title, boolean effectsOnly, PotionContents initial, Consumer<PotionContents> onSave) {
		super(parent, Component.literal(title));
		this.effectsOnly = effectsOnly;
		this.onSave = onSave;
		PotionContents pc = initial != null ? initial : PotionContents.EMPTY;
		this.basePotion = pc.potion();
		this.customColor = pc.customColor();
		this.customName = pc.customName();
		this.effects.addAll(pc.customEffects());
	}

	/** Edits a plain effect list, e.g. the effects a mob spawns with. */
	public static PotionStudioScreen forEffects(Screen parent, String title, List<MobEffectInstance> initial, Consumer<List<MobEffectInstance>> onSave) {
		return new PotionStudioScreen(parent, title, true, new PotionContents(Optional.empty(), Optional.empty(), initial, Optional.empty()),
			pc -> onSave.accept(pc.customEffects()));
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
		layoutPanel();
		splitColumns(share(0.36, 140, 220));

		if (selectedRow > effects.size()) {
			selectedRow = effects.size();
		}

		addSaveAndCancel("Write the potion contents back to the item", () -> {
			if (onSave != null) {
				onSave.accept(current());
			}
			onClose();
		});

		buildLeftPane();
		editor.build(rightX, rightY, rightW, rightH, selectedRow,
			selectedRow == SETTINGS_ROW ? this::buildSettingsEditor : this::buildEffectEditor);
	}

	// ---------------------------------------------------------------- left pane

	private void buildLeftPane() {
		int x = leftX + 6;
		int w = leftW - 12;
		this.addRenderableWidget(new TextLabel(x, leftY + 6, w, 12, Component.literal(effectsOnly ? "Effects" : "Potion & custom effects"), COL_HEADING));
		int listY = leftY + 20;
		int listH = Math.max(ROW_H * 2, leftY + leftH - listY - 50);
		list.place(x, listY, w, listH);

		int by = listY + listH + 4;
		this.addRenderableWidget(FormBuilder.actionDropdown(this.font, x, by, w, "status effect to add", Choices.mobEffects(), "+ Add custom effect", false, e -> {
			Holder<MobEffect> h = effectHolder(e.id());
			if (h != null) {
				effects.add(new MobEffectInstance(h, 3600, 0));
				selectedRow = effects.size();
				list.scrollToEnd();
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
		if (i < 0) return;
		selectedRow = moveEntry(effects, i, delta) + 1;
		this.init();
	}

	// ---------------------------------------------------------------- right pane: potion settings

	private int buildSettingsEditor(Consumer<AbstractWidget> add, int scroll) {
		if (effectsOnly) {
			FormBuilder info = new FormBuilder(this.font, add, rightX + 6, rightY + 6 - scroll, rightW - 12);
			info.heading("Effects");
			info.note("Add effects with \"+ Add custom effect\" and select one in the list to edit its level, duration and particles.");
			return info.y();
		}
		int x = rightX + 6;
		int w = rightW - 12;
		FormBuilder form = new FormBuilder(this.font, add, x, rightY + 6 - scroll, w, Math.min(96, w * 2 / 5));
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
		add.accept(swatch);
		int errX = swX + 18;
		if (boxRight - errX > 20) {
			add.accept(new TextLabel(errX, boxY, boxRight - errX, 18,
				() -> colorError == null ? null : Component.literal("✗ " + colorError), COL_ERROR));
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
				hex.setTextColor(COL_ERROR);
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
		return form.y();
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

	private int buildEffectEditor(Consumer<AbstractWidget> add, int scroll) {
		int idx = selectedEffect();
		if (idx < 0) return rightY;
		int x = rightX + 6;
		int w = rightW - 12;
		FormBuilder form = new FormBuilder(this.font, add, x, rightY + 6 - scroll, w, Math.min(96, w * 2 / 5));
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
		return form.y();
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

	// ---------------------------------------------------------------- rendering

	/** Row 0 is "Potion settings", then one row per custom effect. */
	private final class EffectList extends RowList {
		EffectList() {
			super(ROW_H);
		}

		@Override
		protected int size() {
			return effects.size() + 1;
		}

		@Override
		protected int selected() {
			return selectedRow;
		}

		@Override
		protected void select(int index) {
			selectedRow = index;
			colorError = null;
		}

		@Override
		protected void drawRow(GuiGraphicsExtractor g, Font font, int index, int x, int y, int w, boolean hovered) {
			if (index != SETTINGS_ROW) {
				MobEffectInstance m = effects.get(index - 1);
				g.fill(x + 5, y + 6, x + 11, y + 12, 0xFF000000 | m.getEffect().value().getColor());
				String text = index + ". " + ConsumableStudioScreen.describe(m);
				g.text(font, font.plainSubstrByWidth(text, w - 20), x + 15, y + 6, COL_TEXT);
				return;
			}
			if (!effectsOnly) {
				g.fill(x + 5, y + 6, x + 11, y + 12, 0xFF000000 | current().getColor());
			}
			String text = effectsOnly ? "✦ Effects" : "⚗ " + basePotion.map(h -> Choices.pretty(Choices.id(h))).orElse("No base potion") + " · settings";
			g.text(font, font.plainSubstrByWidth(text, w - 20), x + 15, y + 6, 0xFF93C5FD);
			g.fill(x + 3, y + ROW_H - 1, x + w - 3, y + ROW_H, COL_BORDER);
			if (effects.isEmpty()) { // where the first effect would be
				g.text(font, font.plainSubstrByWidth("No custom effects", w - 12), x + 6, y + ROW_H + 6, COL_MUTED);
			}
		}
	}

	/** Live swatch of the current potion colour (custom colour or the computed default). */
	private final class ColorSwatch extends AbstractWidget {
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
