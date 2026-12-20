package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ClearAllStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.item.consume_effects.PlaySoundConsumeEffect;
import net.minecraft.world.item.consume_effects.RemoveStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.TeleportRandomlyConsumeEffect;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Studio for {@code consumable} and for any other list of consume effects ({@code death_protection}).
 * <p>
 * Left: consumption properties (consumable only) and the effect list (select, reorder, duplicate, remove).
 * Right: a labelled editor for the selected effect, covering every field of all five vanilla effect types.
 */
public class ConsumableStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_GREEN = 0xFF22C55E;
	private static final int COL_RED = 0xFFEF4444;
	private static final int COL_BLUE = 0xFF3B82F6;
	private static final int ROW_H = 20;

	private enum EffectKind {
		APPLY("apply_effects", "Apply status effects", "Gives one or more status effects, with a chance to apply."),
		REMOVE("remove_effects", "Remove specific effects", "Removes only the listed status effects."),
		CLEAR("clear_all_effects", "Clear all effects", "Removes every status effect, like drinking milk."),
		TELEPORT("teleport_randomly", "Random teleport", "Teleports the consumer randomly, like a chorus fruit."),
		SOUND("play_sound", "Play sound", "Plays a sound when consumed.");

		final String id;
		final String label;
		final String description;

		EffectKind(String id, String label, String description) {
			this.id = id;
			this.label = label;
			this.description = description;
		}

		static EffectKind of(ConsumeEffect e) {
			if (e instanceof ApplyStatusEffectsConsumeEffect) return APPLY;
			if (e instanceof RemoveStatusEffectsConsumeEffect) return REMOVE;
			if (e instanceof ClearAllStatusEffectsConsumeEffect) return CLEAR;
			if (e instanceof TeleportRandomlyConsumeEffect) return TELEPORT;
			if (e instanceof PlaySoundConsumeEffect) return SOUND;
			return null;
		}
	}

	private final Screen parent;
	private final boolean consumableMode;
	private final Consumer<Consumable> onSaveConsumable;
	private final Consumer<List<ConsumeEffect>> onSaveEffects;
	private final String studioTitle;

	private float seconds;
	private ItemUseAnimation animation;
	private Holder<SoundEvent> sound;
	private boolean particles;
	private final List<ConsumeEffect> effects;

	private int selected = -1;
	private int selectedInstance = 0;
	private double listScroll = 0;

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listX, listY, listW, listH;
	private int instListX, instListY, instListW, instListH;

	public ConsumableStudioScreen(Screen parent, Consumable initial, Consumer<Consumable> onSave) {
		super(Component.literal("Consumable Studio"));
		this.parent = parent;
		this.consumableMode = true;
		this.onSaveConsumable = onSave;
		this.onSaveEffects = null;
		this.studioTitle = "Consumable Studio";
		Consumable c = initial != null
			? initial
			: new Consumable(Consumable.DEFAULT_CONSUME_SECONDS, ItemUseAnimation.EAT, SoundEvents.GENERIC_EAT, true, List.of());
		this.seconds = c.consumeSeconds();
		this.animation = c.animation();
		this.sound = c.sound();
		this.particles = c.hasConsumeParticles();
		this.effects = new ArrayList<>(c.onConsumeEffects());
		this.selected = effects.isEmpty() ? -1 : 0;
	}

	private ConsumableStudioScreen(Screen parent, String title, List<ConsumeEffect> initial, Consumer<List<ConsumeEffect>> onSave) {
		super(Component.literal(title));
		this.parent = parent;
		this.consumableMode = false;
		this.onSaveConsumable = null;
		this.onSaveEffects = onSave;
		this.studioTitle = title;
		this.seconds = 0;
		this.animation = ItemUseAnimation.NONE;
		this.sound = SoundEvents.GENERIC_EAT;
		this.particles = false;
		this.effects = new ArrayList<>(initial);
		this.selected = effects.isEmpty() ? -1 : 0;
	}

	/** Effects-only variant, e.g. for {@code death_protection}. */
	public static ConsumableStudioScreen forEffects(Screen parent, String title, List<ConsumeEffect> initial, Consumer<List<ConsumeEffect>> onSave) {
		return new ConsumableStudioScreen(parent, title, initial, onSave);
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
		leftW = Math.max(190, Math.min(300, (int) (panelW * 0.44)));
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;
		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), this::save, COL_GREEN)
			.withTooltipText("Write the changes back to the item"));

		buildLeftPane();
		buildRightPane();
	}

	private void save() {
		if (consumableMode && onSaveConsumable != null) {
			onSaveConsumable.accept(new Consumable(seconds, animation, sound, particles, List.copyOf(effects)));
		} else if (onSaveEffects != null) {
			onSaveEffects.accept(List.copyOf(effects));
		}
		onClose();
	}

	// ---------------------------------------------------------------- left pane

	private void buildLeftPane() {
		int x = leftX + 8;
		int w = leftW - 16;
		FormBuilder form = new FormBuilder(this.font, this::addRenderableWidget, x, leftY + 8, w, Math.min(110, w / 2));
		if (consumableMode) {
			form.heading("Consumption");
			form.number("Consume time (s)", "How long the use button must be held. Vanilla food: 1.6, potions: 1.6, dried kelp: 0.8.",
				seconds, 0, 3600, 0.1, false, v -> seconds = (float) v);
			form.dropdown("Animation", "Hand/arm animation while using the item.", Choices.ofEnum(ItemUseAnimation.values()),
				animation.getSerializedName(), Choices.pretty(animation.getSerializedName()), false, e -> {
					animation = Choices.findEnum(ItemUseAnimation.values(), e.id(), animation);
				});
			form.dropdown("Sound", "Sound played repeatedly while consuming.", Choices.sounds(),
				Choices.id(sound), Choices.shortId(sound), true, e -> {
					Holder<SoundEvent> h = soundHolder(e.id());
					if (h != null) sound = h;
				});
			form.toggle("Particles", "Show item particles while consuming.", particles, v -> particles = v);
			form.gap(4);
		}
		form.heading(consumableMode ? "Effects when consumed" : "Effects");

		listX = x;
		listY = form.y();
		listW = w;
		listH = Math.max(ROW_H * 2, leftY + leftH - listY - 56);

		int by = listY + listH + 6;
		int half = (w - 4) / 2;
		this.addRenderableWidget(FormBuilder.actionDropdown(this.font, x, by, half, "effect type to add", kindEntries(), "+ Add effect", false, e -> {
			for (EffectKind k : EffectKind.values()) {
				if (k.id.equals(e.id())) {
					effects.add(createDefault(k));
					selected = effects.size() - 1;
					selectedInstance = 0;
				}
			}
		}).withTooltipText("Add a new effect of the chosen type"));

		boolean has = selected >= 0 && selected < effects.size();
		StyledButton remove = new StyledButton(x + half + 4, by, w - half - 4, 18, Component.literal("Remove"), () -> {
			if (selected >= 0 && selected < effects.size()) {
				effects.remove(selected);
				selected = Math.min(selected, effects.size() - 1);
				selectedInstance = 0;
				this.init();
			}
		}, COL_RED).withTooltipText("Remove the selected effect");
		remove.active = has;
		this.addRenderableWidget(remove);

		int by2 = by + 22;
		int third = (w - 8) / 3;
		StyledButton up = new StyledButton(x, by2, third, 18, Component.literal("▲ Up"), () -> move(-1)).withTooltipText("Move the selected effect up (effects run in order)");
		StyledButton down = new StyledButton(x + third + 4, by2, third, 18, Component.literal("▼ Down"), () -> move(1)).withTooltipText("Move the selected effect down");
		StyledButton dup = new StyledButton(x + (third + 4) * 2, by2, w - (third + 4) * 2, 18, Component.literal("Duplicate"), () -> {
			if (selected >= 0 && selected < effects.size()) {
				effects.add(selected + 1, effects.get(selected));
				selected++;
				this.init();
			}
		}).withTooltipText("Copy the selected effect");
		up.active = has && selected > 0;
		down.active = has && selected < effects.size() - 1;
		dup.active = has;
		this.addRenderableWidget(up);
		this.addRenderableWidget(down);
		this.addRenderableWidget(dup);
	}

	private void move(int delta) {
		int target = selected + delta;
		if (selected < 0 || target < 0 || target >= effects.size()) return;
		ConsumeEffect e = effects.remove(selected);
		effects.add(target, e);
		selected = target;
		this.init();
	}

	private static List<RegistrySearchList.Entry> kindEntries() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (EffectKind k : EffectKind.values()) {
			out.add(RegistrySearchList.Entry.of(k.id, k.label + " — " + k.description));
		}
		return out;
	}

	private static ConsumeEffect createDefault(EffectKind k) {
		return switch (k) {
			case APPLY -> new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 0), 1.0f);
			case REMOVE -> new RemoveStatusEffectsConsumeEffect(HolderSet.direct(MobEffects.POISON));
			case CLEAR -> new ClearAllStatusEffectsConsumeEffect();
			case TELEPORT -> new TeleportRandomlyConsumeEffect();
			case SOUND -> new PlaySoundConsumeEffect(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.PLAYER_BURP));
		};
	}

	// ---------------------------------------------------------------- right pane

	private int rightScroll = 0;
	private int rightScrollFor = -1;
	private ScrollPane rightPane;
	private java.util.function.Consumer<net.minecraft.client.gui.components.AbstractWidget> rightAdd = this::addRenderableWidget;

	private void buildRightPane() {
		if (rightScrollFor != selected) {
			rightScroll = 0;
			rightScrollFor = selected;
		}
		rightPane = new ScrollPane(rightX, rightY, rightW, rightH);
		rightAdd = rightPane.adder(this::addRenderableWidget);
		FormBuilder form = buildRightPaneContent();
		int clamped = rightPane.finish(form == null ? rightY : form.y(), rightScroll, v -> { rightScroll = v; this.init(); });
		if (clamped != rightScroll) {
			rightScroll = clamped;
			this.init();
		}
	}

	private FormBuilder buildRightPaneContent() {
		int x = rightX + 8;
		int w = rightW - 16;
		if (selected < 0 || selected >= effects.size()) {
			return null;
		}
		ConsumeEffect eff = effects.get(selected);
		EffectKind kind = EffectKind.of(eff);
		FormBuilder form = new FormBuilder(this.font, rightAdd, x, rightY + 8 - rightScroll, w);
		form.heading("Effect #" + (selected + 1) + ": " + (kind == null ? eff.getClass().getSimpleName() : kind.label));
		if (kind != null) {
			form.note(kind.description);
		}
		if (kind == null) {
			form.note("This effect type is not supported by the studio. Use SNBT mode to edit it.");
			return form;
		}
		switch (kind) {
			case APPLY -> buildApplyEditor(form, (ApplyStatusEffectsConsumeEffect) eff);
			case REMOVE -> buildRemoveEditor(form, (RemoveStatusEffectsConsumeEffect) eff);
			case CLEAR -> form.note("This effect has no settings.");
			case TELEPORT -> {
				TeleportRandomlyConsumeEffect t = (TeleportRandomlyConsumeEffect) eff;
				form.number("Diameter (blocks)", "Size of the area the consumer can be teleported within. Chorus fruit: 16.",
					t.diameter(), 1, 512, 1, false, v -> replace(new TeleportRandomlyConsumeEffect((float) v, currentTeleport().directionalParticles())));
				form.toggle("Directional particles", "Show the trail of particles from the old to the new position.",
					t.directionalParticles(), v -> replace(new TeleportRandomlyConsumeEffect(currentTeleport().diameter(), v)));
			}
			case SOUND -> {
				PlaySoundConsumeEffect s = (PlaySoundConsumeEffect) eff;
				form.dropdown("Sound", "Sound played once when the item is consumed.", Choices.sounds(),
					Choices.id(s.sound()), Choices.shortId(s.sound()), true, e -> {
						Holder<SoundEvent> h = soundHolder(e.id());
						if (h != null) replace(new PlaySoundConsumeEffect(h));
					});
			}
		}
		return form;
	}

	private TeleportRandomlyConsumeEffect currentTeleport() {
		return (TeleportRandomlyConsumeEffect) effects.get(selected);
	}

	private void replace(ConsumeEffect e) {
		if (selected >= 0 && selected < effects.size()) {
			effects.set(selected, e);
		}
	}

	private void buildApplyEditor(FormBuilder form, ApplyStatusEffectsConsumeEffect apply) {
		form.number("Chance (%)", "Probability that the effects are applied at all (one roll for the whole list).",
			apply.probability() * 100.0, 0, 100, 5, false, v -> {
				ApplyStatusEffectsConsumeEffect cur = (ApplyStatusEffectsConsumeEffect) effects.get(selected);
				replace(new ApplyStatusEffectsConsumeEffect(cur.effects(), (float) (v / 100.0)));
			});
		form.gap(2);
		form.heading("Status effects (" + apply.effects().size() + ")");

		List<MobEffectInstance> list = apply.effects();
		selectedInstance = list.isEmpty() ? -1 : Math.max(0, Math.min(selectedInstance, list.size() - 1));
		instListX = form.x();
		instListY = form.y();
		instListW = form.width();
		instListH = ROW_H * Math.max(2, Math.min(4, list.size()));
		form.gap(instListH + 4);

		int half = (form.width() - 4) / 2;
		rightAdd.accept(FormBuilder.actionDropdown(this.font, form.x(), form.y(), half, "status effect to add", Choices.mobEffects(), "+ Add status effect", false, e -> {
			Holder<MobEffect> h = effectHolder(e.id());
			if (h == null) return;
			List<MobEffectInstance> next = new ArrayList<>(currentApply().effects());
			next.add(new MobEffectInstance(h, 200, 0));
			replace(new ApplyStatusEffectsConsumeEffect(next, currentApply().probability()));
			selectedInstance = next.size() - 1;
		}).withTooltipText("Add another status effect to this entry"));
		StyledButton rm = new StyledButton(form.x() + half + 4, form.y(), form.width() - half - 4, 18, Component.literal("Remove status effect"), () -> {
			List<MobEffectInstance> next = new ArrayList<>(currentApply().effects());
			if (selectedInstance >= 0 && selectedInstance < next.size()) {
				next.remove(selectedInstance);
				replace(new ApplyStatusEffectsConsumeEffect(next, currentApply().probability()));
				this.init();
			}
		}, COL_RED).withTooltipText("Remove the selected status effect");
		rm.active = selectedInstance >= 0;
		rightAdd.accept(rm);
		form.gap(24);

		if (selectedInstance < 0) {
			form.note("No status effects yet. Add one above.");
			return;
		}
		MobEffectInstance inst = list.get(selectedInstance);
		form.heading("Selected: " + inst.getEffect().value().getDisplayName().getString());
		form.dropdown("Effect", "Which status effect is applied.", Choices.mobEffects(), Choices.id(inst.getEffect()),
			inst.getEffect().value().getDisplayName().getString(), false, e -> {
				Holder<MobEffect> h = effectHolder(e.id());
				if (h != null) updateInstance(i -> copy(i, h, i.getDuration(), i.getAmplifier(), i.isAmbient(), i.isVisible(), i.showIcon()));
			});
		boolean infinite = inst.isInfiniteDuration();
		form.toggle("Infinite duration", "Effect never runs out (shown as ∞).", infinite, v -> {
			updateInstance(i -> copy(i, i.getEffect(), v ? MobEffectInstance.INFINITE_DURATION : 200, i.getAmplifier(), i.isAmbient(), i.isVisible(), i.showIcon()));
			this.init();
		});
		if (!infinite) {
			form.number("Duration (s)", "How long the effect lasts, in seconds (20 ticks = 1 s).",
				inst.getDuration() / 20.0, 0.05, 1_000_000, 5, false,
				v -> updateInstance(i -> copy(i, i.getEffect(), Math.max(1, (int) Math.round(v * 20)), i.getAmplifier(), i.isAmbient(), i.isVisible(), i.showIcon())));
		}
		form.number("Level", "Effect level as shown in-game (Level 1 = amplifier 0). Max 256.",
			inst.getAmplifier() + 1, 1, 256, 1, true,
			v -> updateInstance(i -> copy(i, i.getEffect(), i.getDuration(), (int) v - 1, i.isAmbient(), i.isVisible(), i.showIcon())));
		form.toggle("Show particles", "Swirling effect particles around the player.", inst.isVisible(),
			v -> updateInstance(i -> copy(i, i.getEffect(), i.getDuration(), i.getAmplifier(), i.isAmbient(), v, i.showIcon())));
		form.toggle("Ambient (faint)", "Makes particles translucent, like beacon effects.", inst.isAmbient(),
			v -> updateInstance(i -> copy(i, i.getEffect(), i.getDuration(), i.getAmplifier(), v, i.isVisible(), i.showIcon())));
		form.toggle("Show HUD icon", "Show the effect icon in the top-right corner.", inst.showIcon(),
			v -> updateInstance(i -> copy(i, i.getEffect(), i.getDuration(), i.getAmplifier(), i.isAmbient(), i.isVisible(), v)));
	}

	private ApplyStatusEffectsConsumeEffect currentApply() {
		return (ApplyStatusEffectsConsumeEffect) effects.get(selected);
	}

	private void updateInstance(java.util.function.UnaryOperator<MobEffectInstance> op) {
		ApplyStatusEffectsConsumeEffect cur = currentApply();
		List<MobEffectInstance> next = new ArrayList<>(cur.effects());
		if (selectedInstance < 0 || selectedInstance >= next.size()) return;
		next.set(selectedInstance, op.apply(next.get(selectedInstance)));
		replace(new ApplyStatusEffectsConsumeEffect(next, cur.probability()));
	}

	private static MobEffectInstance copy(MobEffectInstance base, Holder<MobEffect> effect, int duration, int amplifier, boolean ambient, boolean visible, boolean icon) {
		return new MobEffectInstance(effect, duration, Math.max(0, Math.min(255, amplifier)), ambient, visible, icon);
	}

	private void buildRemoveEditor(FormBuilder form, RemoveStatusEffectsConsumeEffect remove) {
		HolderSet<MobEffect> set = remove.effects();
		if (set.unwrapKey().isPresent()) {
			form.note("Currently uses the tag #" + set.unwrapKey().get().location() + ". Adding an effect below converts it into an explicit list.");
		}
		List<Holder<MobEffect>> list = set.unwrapKey().isPresent() ? new ArrayList<>() : new ArrayList<>(set.stream().toList());
		form.heading("Effects to remove (" + list.size() + ")");
		for (int i = 0; i < list.size(); i++) {
			Holder<MobEffect> h = list.get(i);
			int idx = i;
			int rowY = form.y();
			rightAdd.accept(new TextLabel(form.x() + 4, rowY, form.width() - 30, 18,
				Component.literal("• " + h.value().getDisplayName().getString()), COL_TEXT));
			rightAdd.accept(new StyledButton(form.x() + form.width() - 22, rowY, 22, 18, Component.literal("×"), () -> {
				List<Holder<MobEffect>> next = new ArrayList<>(list);
				next.remove(idx);
				replace(new RemoveStatusEffectsConsumeEffect(HolderSet.direct(next)));
				this.init();
			}, COL_RED).withTooltipText("Remove from list"));
			form.gap(20);
		}
		rightAdd.accept(FormBuilder.actionDropdown(this.font, form.x(), form.y(), Math.min(200, form.width()), "effect to remove",
			Choices.mobEffects(), "+ Add effect to remove", false, e -> {
				Holder<MobEffect> h = effectHolder(e.id());
				if (h == null || list.contains(h)) return;
				List<Holder<MobEffect>> next = new ArrayList<>(list);
				next.add(h);
				replace(new RemoveStatusEffectsConsumeEffect(HolderSet.direct(next)));
			}));
	}

	// ---------------------------------------------------------------- helpers

	private static Holder<MobEffect> effectHolder(String id) {
		Identifier rl = Identifier.tryParse(id);
		return rl == null ? null : BuiltInRegistries.MOB_EFFECT.get(rl).map(r -> (Holder<MobEffect>) r).orElse(null);
	}

	private static Holder<SoundEvent> soundHolder(String id) {
		Identifier rl = Identifier.tryParse(id);
		if (rl == null) return null;
		return BuiltInRegistries.SOUND_EVENT.get(rl).map(r -> (Holder<SoundEvent>) r)
			.orElseGet(() -> Holder.direct(SoundEvent.createVariableRangeEvent(rl)));
	}

	public static String summary(ConsumeEffect eff) {
		return summarize(eff);
	}

	static String summarize(ConsumeEffect eff) {
		if (eff instanceof ApplyStatusEffectsConsumeEffect a) {
			String chance = a.probability() >= 0.999f ? "" : " · " + Math.round(a.probability() * 100) + "%";
			if (a.effects().isEmpty()) return "Apply: (none)" + chance;
			MobEffectInstance m = a.effects().getFirst();
			String more = a.effects().size() > 1 ? " +" + (a.effects().size() - 1) + " more" : "";
			return "Apply: " + describe(m) + more + chance;
		}
		if (eff instanceof RemoveStatusEffectsConsumeEffect r) {
			if (r.effects().unwrapKey().isPresent()) return "Remove: #" + r.effects().unwrapKey().get().location().getPath();
			List<String> names = r.effects().stream().map(h -> h.value().getDisplayName().getString()).toList();
			return "Remove: " + (names.isEmpty() ? "(none)" : String.join(", ", names));
		}
		if (eff instanceof ClearAllStatusEffectsConsumeEffect) return "Clear all effects";
		if (eff instanceof TeleportRandomlyConsumeEffect t) return "Random teleport · " + FormBuilder.fmt(t.diameter(), false) + " blocks";
		if (eff instanceof PlaySoundConsumeEffect p) return "Play sound · " + Choices.shortId(p.sound());
		return eff.getClass().getSimpleName();
	}

	static String describe(MobEffectInstance m) {
		String dur = m.isInfiniteDuration() ? "∞" : FormBuilder.fmt(m.getDuration() / 20.0, false) + "s";
		return m.getEffect().value().getDisplayName().getString() + " " + (m.getAmplifier() + 1) + " (" + dur + ")";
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

		renderEffectList(graphics, mouseX, mouseY);
		if (selected < 0 || selected >= effects.size()) {
			graphics.text(this.font, effects.isEmpty() ? "No effects yet." : "Select an effect on the left.", rightX + 10, rightY + 10, COL_MUTED);
			graphics.text(this.font, "Use \"+ Add effect\" to create one.", rightX + 10, rightY + 24, COL_MUTED);
		} else if (EffectKind.of(effects.get(selected)) == EffectKind.APPLY && rightPane != null) {
			rightPane.enableScissor(graphics);
			renderInstanceList(graphics, mouseX, mouseY);
			graphics.disableScissor();
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}
	}

	private void renderEffectList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.fill(listX, listY, listX + listW, listY + listH, 0x66000000);
		graphics.outline(listX, listY, listW, listH, COL_BORDER);
		if (effects.isEmpty()) {
			graphics.text(this.font, "Nothing happens when consumed.", listX + 6, listY + 6, COL_MUTED);
			return;
		}
		int maxScroll = Math.max(0, effects.size() * ROW_H - (listH - 2));
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		graphics.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
		for (int i = 0; i < effects.size(); i++) {
			int ry = listY + 1 + i * ROW_H - (int) listScroll;
			if (ry + ROW_H < listY || ry > listY + listH) continue;
			boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_H && mouseY >= listY && mouseY < listY + listH;
			int bg = i == selected ? 0x772563EB : hov ? 0x44334155 : 0;
			if (bg != 0) graphics.fill(listX + 1, ry, listX + listW - 1, ry + ROW_H, bg);
			ConsumeEffect e = effects.get(i);
			int dot = e instanceof ApplyStatusEffectsConsumeEffect a && !a.effects().isEmpty()
				? 0xFF000000 | a.effects().getFirst().getEffect().value().getColor()
				: 0xFF64748B;
			graphics.fill(listX + 5, ry + 6, listX + 11, ry + 12, dot);
			String text = (i + 1) + ". " + summarize(e);
			graphics.text(this.font, this.font.plainSubstrByWidth(text, listW - 20), listX + 15, ry + 6, COL_TEXT);
		}
		graphics.disableScissor();
	}

	private void renderInstanceList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		List<MobEffectInstance> list = currentApply().effects();
		graphics.fill(instListX, instListY, instListX + instListW, instListY + instListH, 0x66000000);
		graphics.outline(instListX, instListY, instListW, instListH, COL_BORDER);
		if (list.isEmpty()) {
			graphics.text(this.font, "(empty — add a status effect)", instListX + 6, instListY + 6, COL_MUTED);
			return;
		}
		graphics.enableScissor(instListX + 1, instListY + 1, instListX + instListW - 1, instListY + instListH - 1);
		for (int i = 0; i < list.size(); i++) {
			int ry = instListY + 1 + i * ROW_H;
			if (ry > instListY + instListH) break;
			boolean hov = mouseX >= instListX && mouseX < instListX + instListW && mouseY >= ry && mouseY < ry + ROW_H;
			int bg = i == selectedInstance ? 0x772563EB : hov ? 0x44334155 : 0;
			if (bg != 0) graphics.fill(instListX + 1, ry, instListX + instListW - 1, ry + ROW_H, bg);
			MobEffectInstance m = list.get(i);
			graphics.fill(instListX + 5, ry + 6, instListX + 11, ry + 12, 0xFF000000 | m.getEffect().value().getColor());
			graphics.text(this.font, this.font.plainSubstrByWidth(describe(m), instListW - 20), instListX + 15, ry + 6, COL_TEXT);
		}
		graphics.disableScissor();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			double mx = event.x();
			double my = event.y();
			if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
				int idx = (int) ((my - listY - 1 + listScroll) / ROW_H);
				if (idx >= 0 && idx < effects.size()) {
					selected = idx;
					selectedInstance = 0;
					this.init();
					return true;
				}
			}
			if (selected >= 0 && selected < effects.size() && effects.get(selected) instanceof ApplyStatusEffectsConsumeEffect a
				&& rightPane != null && rightPane.contains(mx, my)
				&& mx >= instListX && mx < instListX + instListW && my >= instListY && my < instListY + instListH) {
				int idx = (int) ((my - instListY - 1) / ROW_H);
				if (idx >= 0 && idx < a.effects().size()) {
					selectedInstance = idx;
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
			int maxScroll = Math.max(0, effects.size() * ROW_H - (listH - 2));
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
}
