package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ui.BookStudioScreen;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.CustomModelDataStudioScreen;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.KineticWeaponStudioScreen;
import de.cubenation.itemstudio.ui.StyledButton;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.KineticWeapon;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Editor modules for books, custom model data and the spear-style weapon components
 * ({@code piercing_weapon}, {@code kinetic_weapon}).
 */
public final class MiscStudioModules {
	private static final String[] GENERATIONS = {"Original", "Copy of original", "Copy of a copy", "Tattered"};

	private MiscStudioModules() {
	}

	public static List<ComponentEditorModule> all() {
		return List.of(
			new WrittenBookModule(),
			new WritableBookModule(),
			new CustomModelDataModule(),
			new PiercingWeaponModule(),
			new KineticWeaponModule()
		);
	}

	static Screen currentScreen() {
		return Minecraft.getInstance().gui.screen();
	}

	static Component kv(String key, String value) {
		return Component.literal(key + ": ").withStyle(ChatFormatting.GRAY).append(Component.literal(value).withStyle(ChatFormatting.WHITE));
	}

	private static String oneLine(String s, int max) {
		String t = s.replace('\n', ' ').strip();
		if (t.isEmpty()) return "(empty)";
		return t.length() > max ? t.substring(0, max) + "…" : t;
	}

	/** Read-only summary + "open studio" button (same pattern as StudioModules.SummaryModule). */
	private abstract static class SummaryModule implements ComponentEditorModule {
		private List<Component> lines = List.of();

		protected abstract List<Component> summarize(EditorContext ctx);

		protected abstract String studioLabel();

		protected abstract String studioTooltip();

		protected abstract void openStudio(EditorContext ctx);

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			lines = summarize(ctx);
			ctx.addWidget().accept(new StyledButton(x, y, width, 20, Component.literal("✦ " + studioLabel()), () -> openStudio(ctx), 0xFF38BDF8)
				.withTooltipText(studioTooltip()));
		}

		@Override
		public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
			int py = y + 28;
			graphics.text(ctx.font(), "Read-only overview — edit in the studio:", x, py, 0xFF64748B);
			py += 14;
			for (Component line : lines) {
				if (py + 10 > y + height) {
					graphics.text(ctx.font(), "…", x + 4, py, 0xFF94A3B8);
					break;
				}
				graphics.text(ctx.font(), ctx.font().plainSubstrByWidth(line.getString(), width - 8).equals(line.getString()) ? line
					: Component.literal(ctx.font().plainSubstrByWidth(line.getString(), width - 16) + "…"), x + 4, py, 0xFFE2E8F0);
				py += 12;
			}
		}
	}

	// ------------------------------------------------------------------ books

	private static final class WrittenBookModule extends SummaryModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.WRITTEN_BOOK_CONTENT;
		}

		private static WrittenBookContent value(EditorContext ctx) {
			return ctx.currentValue() instanceof WrittenBookContent w ? w : WrittenBookContent.EMPTY;
		}

		@Override
		protected List<Component> summarize(EditorContext ctx) {
			WrittenBookContent b = value(ctx);
			List<Component> out = new ArrayList<>();
			out.add(kv("Title", b.title().raw().isEmpty() ? "(none)" : b.title().raw()));
			out.add(kv("Author", b.author().isEmpty() ? "(none)" : b.author()));
			int g = Math.max(0, Math.min(GENERATIONS.length - 1, b.generation()));
			out.add(kv("Generation", GENERATIONS[g]));
			out.add(kv("Resolved", b.resolved() ? "yes" : "no (resolved when first opened)"));
			out.add(kv("Pages", String.valueOf(b.pages().size())));
			int n = 1;
			for (Filterable<Component> p : b.pages()) {
				out.add(Component.literal("  " + n++ + ". " + oneLine(p.raw().getString(), 80)).withStyle(ChatFormatting.AQUA));
			}
			return out;
		}

		@Override
		protected String studioLabel() {
			return "Open Book Studio…";
		}

		@Override
		protected String studioTooltip() {
			return "Edit title, author, generation and the rich text pages of this written book";
		}

		@Override
		protected void openStudio(EditorContext ctx) {
			Minecraft.getInstance().gui.setScreen(BookStudioScreen.written(currentScreen(), ctx.registries(), value(ctx), ctx.onValueChanged()::accept));
		}
	}

	private static final class WritableBookModule extends SummaryModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.WRITABLE_BOOK_CONTENT;
		}

		private static WritableBookContent value(EditorContext ctx) {
			return ctx.currentValue() instanceof WritableBookContent w ? w : WritableBookContent.EMPTY;
		}

		@Override
		protected List<Component> summarize(EditorContext ctx) {
			WritableBookContent b = value(ctx);
			List<Component> out = new ArrayList<>();
			out.add(kv("Pages", b.pages().size() + " / " + WritableBookContent.MAX_PAGES));
			int n = 1;
			for (Filterable<String> p : b.pages()) {
				out.add(Component.literal("  " + n++ + ". " + oneLine(p.raw(), 80)).withStyle(ChatFormatting.AQUA));
			}
			return out;
		}

		@Override
		protected String studioLabel() {
			return "Open Book & Quill Studio…";
		}

		@Override
		protected String studioTooltip() {
			return "Edit the plain text pages of this book & quill (max " + WritableBookContent.MAX_PAGES + " pages, "
				+ WritableBookContent.PAGE_EDIT_LENGTH + " characters each)";
		}

		@Override
		protected void openStudio(EditorContext ctx) {
			Minecraft.getInstance().gui.setScreen(BookStudioScreen.writable(currentScreen(), value(ctx), ctx.onValueChanged()::accept));
		}
	}

	// ------------------------------------------------------------------ custom model data

	private static final class CustomModelDataModule extends SummaryModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.CUSTOM_MODEL_DATA;
		}

		private static CustomModelData value(EditorContext ctx) {
			return ctx.currentValue() instanceof CustomModelData c ? c : CustomModelData.EMPTY;
		}

		@Override
		protected List<Component> summarize(EditorContext ctx) {
			CustomModelData c = value(ctx);
			List<Component> out = new ArrayList<>();
			out.add(kv("Floats", indexed(c.floats().stream().map(f -> FormBuilder.fmt(f, false)).toList())));
			out.add(kv("Flags", indexed(c.flags().stream().map(String::valueOf).toList())));
			out.add(kv("Strings", indexed(c.strings().stream().map(s -> "\"" + s + "\"").toList())));
			out.add(kv("Colors", indexed(c.colors().stream().map(i -> String.format(Locale.ROOT, "#%06X", i & 0xFFFFFF)).toList())));
			out.add(Component.literal("Item models read entries by index (#0, #1, …).").withStyle(ChatFormatting.DARK_GRAY));
			return out;
		}

		private static String indexed(List<String> values) {
			if (values.isEmpty()) return "none";
			StringBuilder sb = new StringBuilder();
			for (int i = 0; i < values.size(); i++) {
				if (i > 0) sb.append(", ");
				sb.append('#').append(i).append('=').append(values.get(i));
			}
			return sb.toString();
		}

		@Override
		protected String studioLabel() {
			return "Open Custom Model Data Studio…";
		}

		@Override
		protected String studioTooltip() {
			return "Edit the float, flag, string and colour lists used by item model definitions";
		}

		@Override
		protected void openStudio(EditorContext ctx) {
			Minecraft.getInstance().gui.setScreen(new CustomModelDataStudioScreen(currentScreen(), value(ctx), ctx.onValueChanged()::accept));
		}
	}

	// ------------------------------------------------------------------ piercing weapon

	private static final class PiercingWeaponModule implements ComponentEditorModule {
		private boolean dealsKnockback;
		private boolean dismounts;
		private Optional<Holder<SoundEvent>> sound = Optional.empty();
		private Optional<Holder<SoundEvent>> hitSound = Optional.empty();

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.PIERCING_WEAPON;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			PiercingWeapon cur = ctx.currentValue() instanceof PiercingWeapon p ? p : new PiercingWeapon(true, false, Optional.empty(), Optional.empty());
			dealsKnockback = cur.dealsKnockback();
			dismounts = cur.dismounts();
			sound = cur.sound();
			hitSound = cur.hitSound();
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading("Piercing attack");
			form.note("A quick stab that hits every entity along the attack ray (like the spear's jab).");
			form.toggle("Deals knockback", "Entities hit by the stab are knocked back. Default ON.", dealsKnockback, v -> {
				dealsKnockback = v;
				emit(ctx);
			});
			form.toggle("Dismounts", "Entities hit by the stab are knocked off their mount. Default OFF.", dismounts, v -> {
				dismounts = v;
				emit(ctx);
			});
			form.gap(4);
			form.heading("Sounds");
			form.dropdown("Attack sound", "Sound played when stabbing. None = silent.", KineticWeaponStudioScreen.soundOptions(),
				sound.map(Choices::id).orElse(KineticWeaponStudioScreen.NONE), sound.map(Choices::shortId).orElse("none"), true, e -> {
					sound = KineticWeaponStudioScreen.pickSound(e.id());
					emit(ctx);
				});
			form.dropdown("Hit sound", "Sound played when the stab hits an entity. None = silent.", KineticWeaponStudioScreen.soundOptions(),
				hitSound.map(Choices::id).orElse(KineticWeaponStudioScreen.NONE), hitSound.map(Choices::shortId).orElse("none"), true, e -> {
					hitSound = KineticWeaponStudioScreen.pickSound(e.id());
					emit(ctx);
				});
		}

		private void emit(EditorContext ctx) {
			ctx.onValueChanged().accept(new PiercingWeapon(dealsKnockback, dismounts, sound, hitSound));
		}
	}

	// ------------------------------------------------------------------ kinetic weapon

	private static final class KineticWeaponModule implements ComponentEditorModule {
		private KineticWeapon value;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.KINETIC_WEAPON;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			value = ctx.currentValue() instanceof KineticWeapon k ? k : KineticWeaponStudioScreen.defaultValue();
			ctx.addWidget().accept(new StyledButton(x, y, width, 20, Component.literal("✦ Open Kinetic Weapon Studio…"), () ->
				Minecraft.getInstance().gui.setScreen(new KineticWeaponStudioScreen(currentScreen(), value, ctx.onValueChanged()::accept)), 0xFF38BDF8)
				.withTooltipText("Edit every field including the dismount, knockback and damage speed conditions"));
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y + 26, width);
			form.heading("Charge attack");
			form.number("Delay (ticks)", "Ticks the use button must be held before the charge becomes active (20 ticks = 1 s).",
				value.delayTicks(), 0, Integer.MAX_VALUE, 1, true,
				v -> emit(ctx, new KineticWeapon(value.contactCooldownTicks(), (int) v, value.dismountConditions(), value.knockbackConditions(),
					value.damageConditions(), value.forwardMovement(), value.damageMultiplier(), value.sound(), value.hitSound())));
			form.number("Contact cooldown", "Ticks before the same entity can be hit again during one charge. Default 10.",
				value.contactCooldownTicks(), 0, Integer.MAX_VALUE, 1, true,
				v -> emit(ctx, new KineticWeapon((int) v, value.delayTicks(), value.dismountConditions(), value.knockbackConditions(),
					value.damageConditions(), value.forwardMovement(), value.damageMultiplier(), value.sound(), value.hitSound())));
			form.number("Forward movement", "How far the user lunges forward when starting the charge. 0 = none.",
				value.forwardMovement(), -1000, 1000, 0.1, false,
				v -> emit(ctx, new KineticWeapon(value.contactCooldownTicks(), value.delayTicks(), value.dismountConditions(), value.knockbackConditions(),
					value.damageConditions(), (float) v, value.damageMultiplier(), value.sound(), value.hitSound())));
			form.number("Damage ×", "Multiplier applied to the speed-based damage. Default 1.",
				value.damageMultiplier(), -1000, 1000, 0.1, false,
				v -> emit(ctx, new KineticWeapon(value.contactCooldownTicks(), value.delayTicks(), value.dismountConditions(), value.knockbackConditions(),
					value.damageConditions(), value.forwardMovement(), (float) v, value.sound(), value.hitSound())));
			form.dropdown("Charge sound", "Sound played when the charge starts. None = silent.", KineticWeaponStudioScreen.soundOptions(),
				value.sound().map(Choices::id).orElse(KineticWeaponStudioScreen.NONE), value.sound().map(Choices::shortId).orElse("none"), true,
				e -> emit(ctx, new KineticWeapon(value.contactCooldownTicks(), value.delayTicks(), value.dismountConditions(), value.knockbackConditions(),
					value.damageConditions(), value.forwardMovement(), value.damageMultiplier(), KineticWeaponStudioScreen.pickSound(e.id()), value.hitSound())));
			form.dropdown("Hit sound", "Sound played when the charge hits an entity. None = silent.", KineticWeaponStudioScreen.soundOptions(),
				value.hitSound().map(Choices::id).orElse(KineticWeaponStudioScreen.NONE), value.hitSound().map(Choices::shortId).orElse("none"), true,
				e -> emit(ctx, new KineticWeapon(value.contactCooldownTicks(), value.delayTicks(), value.dismountConditions(), value.knockbackConditions(),
					value.damageConditions(), value.forwardMovement(), value.damageMultiplier(), value.sound(), KineticWeaponStudioScreen.pickSound(e.id()))));
			form.gap(2);
			form.heading("Conditions (edit in the studio)");
			form.note("Dismount: " + KineticWeaponStudioScreen.describe(value.dismountConditions()));
			form.note("Knockback: " + KineticWeaponStudioScreen.describe(value.knockbackConditions()));
			form.note("Damage: " + KineticWeaponStudioScreen.describe(value.damageConditions()));
		}

		private void emit(EditorContext ctx, KineticWeapon next) {
			value = next;
			ctx.onValueChanged().accept(next);
		}
	}
}
