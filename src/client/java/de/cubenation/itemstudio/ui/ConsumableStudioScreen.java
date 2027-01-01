package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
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
import java.util.function.UnaryOperator;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Studio for {@code consumable} and for any other list of consume effects ({@code death_protection}).
 * <p>
 * Left: consumption properties (consumable only) and the effect list (select, reorder, duplicate, remove).
 * Right: a labelled editor for the selected effect, covering every field of all five vanilla effect types.
 */
public class ConsumableStudioScreen extends StudioScreen {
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

	private final boolean consumableMode;
	private final Consumer<Consumable> onSaveConsumable;
	private final Consumer<List<ConsumeEffect>> onSaveEffects;

	private float seconds;
	private ItemUseAnimation animation;
	private Holder<SoundEvent> sound;
	private boolean particles;
	private final List<ConsumeEffect> effects;

	private int selected = -1;
	private int selectedInstance = 0;

	private final Column general = new Column();
	private final Column details = new Column();
	private final RowList list = addList(new EffectList());
	/** Status effects of an "apply" effect. It is inside the scrolling column, so this class draws and clicks it itself. */
	private final RowList instances = new InstanceList();

	public ConsumableStudioScreen(Screen parent, Consumable initial, Consumer<Consumable> onSave) {
		super(parent, Component.literal("Consumable Studio"));
		this.consumableMode = true;
		this.onSaveConsumable = onSave;
		this.onSaveEffects = null;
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
		super(parent, Component.literal(title));
		this.consumableMode = false;
		this.onSaveConsumable = null;
		this.onSaveEffects = onSave;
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
		layoutPanel();
		splitColumns(share(0.44, 190, 300));
		addSaveAndCancel("Write the changes back to the item", this::save);

		general.build(leftX, leftY, leftW, leftH, 0, this::buildLeftPane);
		details.build(rightX, rightY, rightW, rightH, selected, this::buildDetails);
	}

	private void save() {
		if (consumableMode && onSaveConsumable != null) {
			onSaveConsumable.accept(consumable());
		} else if (onSaveEffects != null) {
			onSaveEffects.accept(List.copyOf(effects));
		}
		close();
	}

	private Consumable consumable() {
		return new Consumable(seconds, animation, sound, particles, List.copyOf(effects));
	}

	@Override
	protected Object result() {
		return consumableMode ? consumable() : List.copyOf(effects);
	}

	// ---------------------------------------------------------------- left pane

	/** @return the y where the content ended */
	private int buildLeftPane(Consumer<AbstractWidget> add, int scroll) {
		int x = leftX + 8;
		int w = leftW - 16;
		FormBuilder form = new FormBuilder(this.font, add, x, leftY + 8 - scroll, w, Math.min(110, w / 2));
		if (consumableMode) {
			form.heading("Consumption");
			form.number("Consume seconds", "How long the use button must be held. Vanilla food: 1.6, potions: 1.6, dried kelp: 0.8.",
				seconds, 0, 3600, 0.1, false, v -> seconds = (float) v);
			form.dropdown("Animation", "Hand/arm animation while using the item.", Choices.ofEnum(ItemUseAnimation.values()),
				animation.getSerializedName(), Choices.pretty(animation.getSerializedName()), false, e -> {
					animation = Choices.findEnum(ItemUseAnimation.values(), e.id(), animation);
				});
			form.dropdown("Sound", "Sound played repeatedly while consuming.", Sounds.ranged(null, null),
				Choices.id(sound), Choices.shortId(sound), true, e -> {
					Holder<SoundEvent> h = Sounds.holder(e.id());
					if (h != null) sound = h;
				});
			form.toggle("Consume particles", "Show item particles while consuming.", particles, v -> particles = v);
			form.gap(4);
		}
		form.heading(consumableMode ? "Effects when consumed" : "Effects");

		int listY = form.y();
		int listH = Math.max(ROW_H * 2, leftY + leftH - (listY + scroll) - 56);
		list.place(x, listY, w, listH, leftY + 1, leftY + leftH - 1);

		int by = listY + listH + 6;
		int half = (w - 4) / 2;
		add.accept(FormBuilder.actionDropdown(this.font, x, by, half, "effect type to add", kindEntries(), "+ Add effect", false, e -> {
			for (EffectKind k : EffectKind.values()) {
				if (k.id.equals(e.id())) {
					effects.add(createDefault(k));
					selected = effects.size() - 1;
					selectedInstance = 0;
				}
			}
		}).withTooltipText("Add a new effect of the chosen type"));

		StyledButton remove = new StyledButton(x + half + 4, by, w - half - 4, 18, Component.literal("Remove"), () -> {
			if (selected >= 0 && selected < effects.size()) {
				effects.remove(selected);
				selected = Math.min(selected, effects.size() - 1);
				selectedInstance = 0;
				this.init();
			}
		}, COL_RED).withTooltipText("Remove the selected effect");
		remove.active = selected >= 0 && selected < effects.size();
		add.accept(remove);

		addMoveButtons(add, x, by + 22, w, selected, effects.size(), this::move, () -> {
			if (selected >= 0 && selected < effects.size()) {
				effects.add(selected + 1, effects.get(selected));
				selected++;
				this.init();
			}
		}, "Move the selected effect up (effects run in order)", "Move the selected effect down", "Copy the selected effect");
		return by + 40;
	}

	private void move(int delta) {
		selected = moveEntry(effects, selected, delta);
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

	/** @return the y where the content ended */
	private int buildDetails(Consumer<AbstractWidget> add, int scroll) {
		int x = rightX + 8;
		int w = rightW - 16;
		if (selected < 0 || selected >= effects.size()) {
			return rightY;
		}
		ConsumeEffect eff = effects.get(selected);
		EffectKind kind = EffectKind.of(eff);
		FormBuilder form = new FormBuilder(this.font, add, x, rightY + 8 - scroll, w);
		form.heading("Effect #" + (selected + 1) + ": " + (kind == null ? eff.getClass().getSimpleName() : kind.label));
		if (kind != null) {
			form.note(kind.description);
		}
		if (kind == null) {
			form.note("This effect type is not supported by the studio. Use SNBT mode to edit it.");
			return form.y();
		}
		switch (kind) {
			case APPLY -> buildApplyEditor(form, add, (ApplyStatusEffectsConsumeEffect) eff);
			case REMOVE -> buildRemoveEditor(form, add, (RemoveStatusEffectsConsumeEffect) eff);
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
				form.dropdown("Sound", "Sound played once when the item is consumed.", Sounds.ranged(null, null),
					Choices.id(s.sound()), Choices.shortId(s.sound()), true, e -> {
						Holder<SoundEvent> h = Sounds.holder(e.id());
						if (h != null) replace(new PlaySoundConsumeEffect(h));
					});
			}
		}
		return form.y();
	}

	private TeleportRandomlyConsumeEffect currentTeleport() {
		return (TeleportRandomlyConsumeEffect) effects.get(selected);
	}

	private void replace(ConsumeEffect e) {
		if (selected >= 0 && selected < effects.size()) {
			effects.set(selected, e);
		}
	}

	private void buildApplyEditor(FormBuilder form, Consumer<AbstractWidget> add, ApplyStatusEffectsConsumeEffect apply) {
		form.number("Probability (%)", "Probability that the effects are applied at all (one roll for the whole list).",
			apply.probability() * 100.0, 0, 100, 5, false, v -> {
				ApplyStatusEffectsConsumeEffect cur = (ApplyStatusEffectsConsumeEffect) effects.get(selected);
				replace(new ApplyStatusEffectsConsumeEffect(cur.effects(), (float) (v / 100.0)));
			});
		form.gap(2);
		form.heading("Status effects (" + apply.effects().size() + ")");

		List<MobEffectInstance> list = apply.effects();
		selectedInstance = list.isEmpty() ? -1 : Math.max(0, Math.min(selectedInstance, list.size() - 1));
		instances.place(form.x(), form.y(), form.width(), ROW_H * Math.max(2, list.size()));
		form.gap(instances.height() + 4);

		int half = (form.width() - 4) / 2;
		add.accept(FormBuilder.severalDropdown(this.font, form.x(), form.y(), half, "Choose status effects", Choices.mobEffects(), "Choose effects…",
			list.stream().map(e -> Choices.id(e.getEffect())).toList(), null, ids -> {
				List<MobEffectInstance> next = Several.merge(currentApply().effects(), e -> Choices.id(e.getEffect()), ids, id -> {
					Holder<MobEffect> h = effectHolder(id);
					return h == null ? null : new MobEffectInstance(h, 200, 0);
				});
				if (next.size() > currentApply().effects().size()) selectedInstance = next.size() - 1;
				replace(new ApplyStatusEffectsConsumeEffect(next, currentApply().probability()));
			}).withTooltipText("Choose the status effects of this entry"));
		StyledButton rm = new StyledButton(form.x() + half + 4, form.y(), form.width() - half - 4, 18, Component.literal("Remove status effect"), () -> {
			List<MobEffectInstance> next = new ArrayList<>(currentApply().effects());
			if (selectedInstance >= 0 && selectedInstance < next.size()) {
				next.remove(selectedInstance);
				replace(new ApplyStatusEffectsConsumeEffect(next, currentApply().probability()));
				this.init();
			}
		}, COL_RED).withTooltipText("Remove the selected status effect");
		rm.active = selectedInstance >= 0;
		add.accept(rm);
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
		form.toggle("Show icon", "Show the effect icon in the top-right corner.", inst.showIcon(),
			v -> updateInstance(i -> copy(i, i.getEffect(), i.getDuration(), i.getAmplifier(), i.isAmbient(), i.isVisible(), v)));
	}

	private ApplyStatusEffectsConsumeEffect currentApply() {
		return (ApplyStatusEffectsConsumeEffect) effects.get(selected);
	}

	private void updateInstance(UnaryOperator<MobEffectInstance> op) {
		ApplyStatusEffectsConsumeEffect cur = currentApply();
		List<MobEffectInstance> next = new ArrayList<>(cur.effects());
		if (selectedInstance < 0 || selectedInstance >= next.size()) return;
		next.set(selectedInstance, op.apply(next.get(selectedInstance)));
		replace(new ApplyStatusEffectsConsumeEffect(next, cur.probability()));
	}

	private static MobEffectInstance copy(MobEffectInstance base, Holder<MobEffect> effect, int duration, int amplifier, boolean ambient, boolean visible, boolean icon) {
		return new MobEffectInstance(effect, duration, Math.max(0, Math.min(255, amplifier)), ambient, visible, icon);
	}

	private void buildRemoveEditor(FormBuilder form, Consumer<AbstractWidget> add, RemoveStatusEffectsConsumeEffect remove) {
		HolderSet<MobEffect> set = remove.effects();
		if (set.unwrapKey().isPresent()) {
			form.note("Currently uses the tag #" + set.unwrapKey().get().location() + ". Choosing single effects below replaces it.");
		}
		List<Holder<MobEffect>> list = set.unwrapKey().isPresent() ? new ArrayList<>() : new ArrayList<>(set.stream().toList());
		form.heading("Effects to remove (" + list.size() + ")");
		for (int i = 0; i < list.size(); i++) {
			Holder<MobEffect> h = list.get(i);
			int idx = i;
			int rowY = form.y();
			add.accept(new TextLabel(form.x() + 4, rowY, form.width() - 30, 18,
				Component.literal("• " + h.value().getDisplayName().getString()), COL_TEXT));
			add.accept(new StyledButton(form.x() + form.width() - 22, rowY, 22, 18, Component.literal("×"), () -> {
				List<Holder<MobEffect>> next = new ArrayList<>(list);
				next.remove(idx);
				replace(new RemoveStatusEffectsConsumeEffect(HolderSet.direct(next)));
				this.init();
			}, COL_RED).withTooltipText("Remove from list"));
			form.gap(20);
		}
		add.accept(FormBuilder.severalDropdown(this.font, form.x(), form.y(), Math.min(200, form.width()), "Choose effects to remove",
			Choices.withTags(Choices.mobEffects(), Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.registryAccess(), Registries.MOB_EFFECT),
			"Choose effects to remove…", set.unwrapKey().map(tag -> List.of("#" + tag.location())).orElseGet(() -> list.stream().map(Choices::id).toList()), null, ids -> {
				// either single effects or one tag
				String first = ids.isEmpty() ? "" : ids.iterator().next();
				if (first.startsWith("#")) {
					BuiltInRegistries.MOB_EFFECT.get(net.minecraft.tags.TagKey.create(Registries.MOB_EFFECT, Identifier.parse(first.substring(1))))
						.ifPresent(named -> replace(new RemoveStatusEffectsConsumeEffect(named)));
				} else {
					replace(new RemoveStatusEffectsConsumeEffect(HolderSet.direct(Several.merge(list, Choices::id, ids, ConsumableStudioScreen::effectHolder))));
				}
			}));
	}

	// ---------------------------------------------------------------- helpers

	private static Holder<MobEffect> effectHolder(String id) {
		Identifier rl = Identifier.tryParse(id);
		return rl == null ? null : BuiltInRegistries.MOB_EFFECT.get(rl).map(r -> (Holder<MobEffect>) r).orElse(null);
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
	protected void renderBehind(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		// the texts of empty lists aren't in RowList.emptyText(): that would cut them in the narrowest layout
		if (effects.isEmpty() && list.contains(list.x(), list.y() + 6) && list.contains(list.x(), list.y() + 14)) {
			graphics.text(this.font, "Nothing happens when consumed.", list.x() + 6, list.y() + 6, COL_MUTED);
		}
		if (selected < 0 || selected >= effects.size()) {
			graphics.text(this.font, effects.isEmpty() ? "No effects yet." : "Select an effect on the left.", rightX + 10, rightY + 10, COL_MUTED);
			graphics.text(this.font, "Use \"+ Add effect\" to create one.", rightX + 10, rightY + 24, COL_MUTED);
		} else if (effects.get(selected) instanceof ApplyStatusEffectsConsumeEffect apply) {
			details.pane().enableScissor(graphics);
			instances.render(graphics, this.font, mouseX, mouseY);
			if (apply.effects().isEmpty()) {
				graphics.text(this.font, "(empty — add a status effect)", instances.x() + 6, instances.y() + 6, COL_MUTED);
			}
			graphics.disableScissor();
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT
			&& selected >= 0 && selected < effects.size() && effects.get(selected) instanceof ApplyStatusEffectsConsumeEffect
			&& details.pane() != null && details.pane().contains(mx, my) && instances.mouseClicked(mx, my)) {
			this.init();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	private final class EffectList extends RowList {
		EffectList() {
			super(ROW_H);
		}

		@Override
		protected int size() {
			return effects.size();
		}

		@Override
		protected int selected() {
			return selected;
		}

		@Override
		protected int firstMovable() {
			return 0;
		}

		@Override
		protected void moveSelected(int by) {
			move(by);
		}

		@Override
		protected void select(int index) {
			selected = index;
			selectedInstance = 0;
		}

		@Override
		protected void drawRow(GuiGraphicsExtractor g, Font font, int index, int x, int y, int w, boolean hovered) {
			ConsumeEffect e = effects.get(index);
			int dot = e instanceof ApplyStatusEffectsConsumeEffect a && !a.effects().isEmpty()
				? 0xFF000000 | a.effects().getFirst().getEffect().value().getColor()
				: 0xFF64748B;
			g.fill(x + 5, y + 6, x + 11, y + 12, dot);
			String text = (index + 1) + ". " + summarize(e);
			g.text(font, font.plainSubstrByWidth(text, w - 20), x + 15, y + 6, COL_TEXT);
		}
	}

	/** Only used while an "apply" effect is selected. */
	private final class InstanceList extends RowList {
		InstanceList() {
			super(ROW_H);
		}

		@Override
		protected int size() {
			return currentApply().effects().size();
		}

		@Override
		protected int selected() {
			return selectedInstance;
		}

		@Override
		protected void select(int index) {
			selectedInstance = index;
		}

		@Override
		protected void drawRow(GuiGraphicsExtractor g, Font font, int index, int x, int y, int w, boolean hovered) {
			MobEffectInstance m = currentApply().effects().get(index);
			g.fill(x + 5, y + 6, x + 11, y + 12, 0xFF000000 | m.getEffect().value().getColor());
			g.text(font, font.plainSubstrByWidth(describe(m), w - 20), x + 15, y + 6, COL_TEXT);
		}
	}
}
