package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ui.BlocksAttacksStudioScreen;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.HolderSetEditor;
import de.cubenation.itemstudio.ui.StyledButton;
import de.cubenation.itemstudio.ui.ToolStudioScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.DamageResistant;
import net.minecraft.world.item.component.MobVisibility;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.item.enchantment.Repairable;

import java.util.ArrayList;
import java.util.List;

/**
 * Editor modules for tool / combat related components: {@code tool} and {@code blocks_attacks} (summary + studio),
 * and inline editors for {@code damage_resistant}, {@code repairable} and {@code mob_visibility}.
 */
public final class ToolModules {
	private ToolModules() {
	}

	public static List<ComponentEditorModule> all() {
		return List.of(
			new ToolModule(),
			new BlocksAttacksModule(),
			new DamageResistantModule(),
			new RepairableModule(),
			new MobVisibilityModule()
		);
	}

	private static Screen currentScreen() {
		return Minecraft.getInstance().gui.screen();
	}

	private static Component kv(String key, String value) {
		return Component.literal(key + ": ").withStyle(ChatFormatting.GRAY).append(Component.literal(value).withStyle(ChatFormatting.WHITE));
	}

	private static String opt(java.util.Optional<? extends net.minecraft.core.Holder<?>> h) {
		return h.map(de.cubenation.itemstudio.ui.Choices::shortId).orElse("none");
	}

	/** Read-only summary + "open studio" button (same pattern as StudioModules). */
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

	// ------------------------------------------------------------------ tool

	private static final class ToolModule extends SummaryModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.TOOL;
		}

		private static Tool value(EditorContext ctx) {
			return ctx.currentValue() instanceof Tool t ? t : new Tool(List.of(), 1.0f, 1, true);
		}

		@Override
		protected List<Component> summarize(EditorContext ctx) {
			Tool t = value(ctx);
			List<Component> out = new ArrayList<>();
			out.add(kv("Default speed", FormBuilder.fmt(t.defaultMiningSpeed(), false)));
			out.add(kv("Durability per block", String.valueOf(t.damagePerBlock())));
			out.add(kv("Break in Creative", t.canDestroyBlocksInCreative() ? "yes" : "no"));
			out.add(kv("Rules", t.rules().isEmpty() ? "none" : String.valueOf(t.rules().size())));
			int n = 1;
			for (Tool.Rule r : t.rules()) {
				out.add(Component.literal("  " + n++ + ". " + ToolStudioScreen.summarize(r)).withStyle(ChatFormatting.AQUA));
			}
			return out;
		}

		@Override
		protected String studioLabel() {
			return "Open Tool Studio…";
		}

		@Override
		protected String studioTooltip() {
			return "Edit mining speed, durability per block and the per-block rules (speed and whether blocks drop)";
		}

		@Override
		protected void openStudio(EditorContext ctx) {
			Minecraft.getInstance().gui.setScreen(new ToolStudioScreen(currentScreen(), ctx.registries(), value(ctx), ctx.onValueChanged()::accept));
		}
	}

	// ------------------------------------------------------------------ blocks attacks

	private static final class BlocksAttacksModule extends SummaryModule {
		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.BLOCKS_ATTACKS;
		}

		private static BlocksAttacks value(EditorContext ctx) {
			return ctx.currentValue() instanceof BlocksAttacks b ? b : BlocksAttacksStudioScreen.defaultValue();
		}

		@Override
		protected List<Component> summarize(EditorContext ctx) {
			BlocksAttacks b = value(ctx);
			List<Component> out = new ArrayList<>();
			out.add(kv("Block delay", FormBuilder.fmt(b.blockDelaySeconds(), false) + " s"));
			out.add(kv("Disable time ×", FormBuilder.fmt(b.disableCooldownScale(), false)));
			out.add(kv("Durability", "≥ " + FormBuilder.fmt(b.itemDamage().threshold(), false) + " dmg: "
				+ FormBuilder.fmt(b.itemDamage().base(), false) + " + " + FormBuilder.fmt(b.itemDamage().factor(), false) + " × dmg"));
			out.add(kv("Bypassed by", b.bypassedBy().map(s -> HolderSetEditor.describe(s, 3)).orElse("nothing")));
			out.add(kv("Block sound", opt(b.blockSound())));
			out.add(kv("Disable sound", opt(b.disableSound())));
			out.add(kv("Reductions", b.damageReductions().isEmpty() ? "none (blocks nothing)" : String.valueOf(b.damageReductions().size())));
			int n = 1;
			for (BlocksAttacks.DamageReduction r : b.damageReductions()) {
				out.add(Component.literal("  " + n++ + ". " + BlocksAttacksStudioScreen.summarize(r)).withStyle(ChatFormatting.AQUA));
			}
			return out;
		}

		@Override
		protected String studioLabel() {
			return "Open Blocks Attacks Studio…";
		}

		@Override
		protected String studioTooltip() {
			return "Edit shield behaviour: block delay, damage reductions, durability loss, bypassing damage and sounds";
		}

		@Override
		protected void openStudio(EditorContext ctx) {
			Minecraft.getInstance().gui.setScreen(new BlocksAttacksStudioScreen(currentScreen(), ctx.registries(), value(ctx), ctx.onValueChanged()::accept));
		}
	}

	// ------------------------------------------------------------------ damage resistant

	private static final class DamageResistantModule implements ComponentEditorModule {
		private final HolderSetEditor<DamageType> editor = new HolderSetEditor<>(Registries.DAMAGE_TYPE, "damage type");

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.DAMAGE_RESISTANT;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			HolderSet<DamageType> set = ctx.currentValue() instanceof DamageResistant d ? d.types()
				: editor.resolveTag(ctx.registries(), "#minecraft:is_fire").orElseGet(() -> HolderSet.direct(List.of()));
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading("Immune to damage");
			form.note("The item entity (when dropped) is not destroyed by these damage types, and an equipped item does not lose "
				+ "durability from them. Netherite: #is_fire (survives lava and fire).");
			editor.build(ctx.font(), ctx.addWidget(), ctx.registries(), x, form.y(), width, y + height,
				set, s -> ctx.onValueChanged().accept(new DamageResistant(s)), ctx.requestRebuild());
		}
	}

	// ------------------------------------------------------------------ repairable

	private static final class RepairableModule implements ComponentEditorModule {
		private final HolderSetEditor<Item> editor = new HolderSetEditor<>(Registries.ITEM, "item");

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.REPAIRABLE;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			HolderSet<Item> set = ctx.currentValue() instanceof Repairable r ? r.items() : HolderSet.direct(List.of());
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading("Repair materials");
			form.note("Items that can repair this item in an anvil (e.g. diamonds for diamond tools, #repairs_iron_armor). "
				+ "Needs a max_damage component to have any effect.");
			editor.build(ctx.font(), ctx.addWidget(), ctx.registries(), x, form.y(), width, y + height,
				set, s -> ctx.onValueChanged().accept(new Repairable(s)), ctx.requestRebuild());
		}
	}

	// ------------------------------------------------------------------ mob visibility

	private static final class MobVisibilityModule implements ComponentEditorModule {
		private final HolderSetEditor<EntityType<?>> editor = new HolderSetEditor<>(Registries.ENTITY_TYPE, "entity type");
		private HolderSet<EntityType<?>> types = HolderSet.direct(List.of());
		private float visibility = 0.5f;

		@Override
		public boolean supports(DataComponentType<?> type, Object currentValue) {
			return type == DataComponents.MOB_VISIBILITY;
		}

		@Override
		public void build(EditorContext ctx, int x, int y, int width, int height) {
			if (ctx.currentValue() instanceof MobVisibility m) {
				types = m.targetingEntityTypes();
				visibility = m.visibility();
			} else {
				types = HolderSet.direct(List.of());
				visibility = 0.5f;
			}
			FormBuilder form = new FormBuilder(ctx.font(), ctx.addWidget(), x, y, width);
			form.heading("Mob visibility");
			form.number("Visibility ×", "Multiplier for the distance at which the mobs below notice the wearer. "
					+ "1 = normal, 0.5 = half the distance (like wearing a matching mob head), 0 = invisible to them, up to 10.",
				visibility, MobVisibility.MIN_VISIBILITY, MobVisibility.MAX_VISIBILITY, 0.1, false, v -> {
					visibility = (float) v;
					ctx.onValueChanged().accept(new MobVisibility(types, visibility));
				});
			form.gap(2);
			form.heading("Affected mobs");
			form.note("Only these entity types are affected while the item is worn.");
			editor.build(ctx.font(), ctx.addWidget(), ctx.registries(), x, form.y(), width, y + height,
				types, s -> {
					types = s;
					ctx.onValueChanged().accept(new MobVisibility(types, visibility));
				}, ctx.requestRebuild());
		}
	}
}
