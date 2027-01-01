package de.cubenation.itemstudio.gametest;

import de.cubenation.itemstudio.ui.BannerStudioScreen;
import de.cubenation.itemstudio.ui.BlocksAttacksStudioScreen;
import de.cubenation.itemstudio.ui.CustomModelDataStudioScreen;
import de.cubenation.itemstudio.ui.LoreStudioScreen;
import de.cubenation.itemstudio.ui.RowList;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/** Rows of a list are dragged to another place with the mouse: the first of four down by two, then back up; a click moves nothing. */
final class RowDragTest {
	private static final int LEFT = 1;

	private RowDragTest() {
	}

	static void run(ClientGameTestContext context) {
		check(context, "banner", 24, mc -> {
			var patterns = mc.level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
			List<BannerPatternLayers.Layer> layers = new ArrayList<>();
			var all = List.of(BannerPatterns.CREEPER, BannerPatterns.STRIPE_TOP, BannerPatterns.FLOWER, BannerPatterns.CURLY_BORDER);
			DyeColor[] colors = {DyeColor.WHITE, DyeColor.YELLOW, DyeColor.RED, DyeColor.BLACK};
			for (int i = 0; i < 4; i++) layers.add(new BannerPatternLayers.Layer(patterns.getOrThrow(all.get(i)), colors[i]));
			return new BannerStudioScreen(null, mc.level.registryAccess(), new BannerPatternLayers(layers), v -> { }).withBaseColor(DyeColor.LIGHT_BLUE);
		}, "layers");
		check(context, "blocks_attacks", 18, mc -> {
			List<BlocksAttacks.DamageReduction> reductions = new ArrayList<>();
			for (int i = 1; i <= 4; i++) reductions.add(new BlocksAttacks.DamageReduction(20f * i, Optional.empty(), 0f, 1f));
			return new BlocksAttacksStudioScreen(null, mc.level.registryAccess(),
				new BlocksAttacks(0, 1, reductions, BlocksAttacks.ItemDamageFunction.DEFAULT, Optional.empty(), Optional.empty(), Optional.empty()), v -> { });
		}, "reductions");
		check(context, "lore", 20, mc -> new LoreStudioScreen(null, new ItemLore(List.of(Component.literal("one"), Component.literal("two"),
			Component.literal("three"), Component.literal("four"))), v -> { }), "lines");
		check(context, "model_data", 22, mc -> new CustomModelDataStudioScreen(null, new CustomModelData(List.of(1f, 2f, 3f, 4f), List.of(), List.of(), List.of()),
			v -> { }), "floats");
		sign(context);
	}

	/** The four lines of a sign in the inspector are dragged at their labels. */
	private static void sign(ClientGameTestContext context) {
		int scale = context.computeOnClient(mc -> mc.options.guiScale().get());
		guiScale(context, 1); // all four lines in sight
		context.runOnClient(mc -> {
			List<Component> text = List.of(Component.literal("one"), Component.literal("two"), Component.literal("three"), Component.literal("four"));
			var stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_SIGN);
			stack.set(net.minecraft.core.component.DataComponents.SIGN_TEXT_FRONT, new net.minecraft.world.level.block.entity.SignText(text, text, DyeColor.BLACK, false));
			mc.gui.setScreen(ScreenshotTest.inspector(stack, net.minecraft.core.component.DataComponents.SIGN_TEXT_FRONT));
		});
		context.waitTicks(3);
		int[] at = context.computeOnClient(mc -> mc.gui.screen().children().stream().filter(w -> w instanceof de.cubenation.itemstudio.ui.RowHandles)
			.map(w -> (de.cubenation.itemstudio.ui.RowHandles) w).map(w -> new int[]{w.getX(), w.getY(), w.getHeight() / 4}).findFirst().orElseThrow());
		cursor(context, at[0] + 10, at[1] + at[2] + 9);
		context.waitTicks(2);
		context.takeScreenshot("row_drag_sign_hover");
		drag(context, at[0] + 10, at[1] + 9, at[1] + 3 * at[2] - 3, "row_drag_sign");
		List<String> now = context.computeOnClient(mc -> mc.gui.screen().children().stream().filter(w -> w instanceof net.minecraft.client.gui.components.EditBox)
			.map(w -> ((net.minecraft.client.gui.components.EditBox) w).getValue()).filter(List.of("one", "two", "three", "four")::contains).toList());
		expect("sign dragged down", now, List.of("two", "three", "one", "four"));
		System.out.println("[row-drag] sign ok");
		context.runOnClient(mc -> mc.gui.setScreen(null));
		guiScale(context, scale);
	}

	private static void guiScale(ClientGameTestContext context, int scale) {
		context.runOnClient(mc -> {
			mc.options.guiScale().set(scale);
			mc.resizeGui();
		});
		context.waitTicks(2);
	}

	private static void check(ClientGameTestContext context, String name, int fallbackRowH, Function<net.minecraft.client.Minecraft, Screen> open, String field) {
		context.runOnClient(mc -> mc.gui.setScreen(open.apply(mc)));
		context.waitTicks(3);
		List<?> before = entries(context, field);
		// x, y of the first row and the row height
		int[] at = context.computeOnClient(mc -> {
			Screen s = mc.gui.screen();
			if (name.equals("lore")) return new int[]{(int) PreviewInteractionTest.get(s, "listX") + 20, (int) PreviewInteractionTest.get(s, "listY") + 2, fallbackRowH};
			if (name.equals("model_data")) return new int[]{(int) PreviewInteractionTest.get(s, "rowsX") + 5, (int) PreviewInteractionTest.get(s, "rowsY"), fallbackRowH};
			RowList list = (RowList) PreviewInteractionTest.get(s, "list");
			return new int[]{list.x() + 30, list.y() + 1, (int) PreviewInteractionTest.get(list, "rowH")};
		});
		int x = at[0], half = at[2] / 2;
		cursor(context, x, at[1] + half);
		context.waitTicks(2);
		context.takeScreenshot("row_drag_hover_" + name);
		context.getInput().pressMouse(LEFT);
		context.waitTicks(20); // the next press must not count as a double click
		expect(name + " after a click", entries(context, field), before);

		// below the third row, which is where the list of the blocking studio ends
		drag(context, x, at[1] + half, at[1] + 3 * at[2] - 3, "row_drag_" + name);
		List<Object> moved = new ArrayList<>(before);
		moved.add(2, moved.removeFirst());
		expect(name + " dragged down", entries(context, field), moved);

		drag(context, x, at[1] + 2 * at[2] + half, at[1] - 20, null);
		expect(name + " dragged up", entries(context, field), before);
		System.out.println("[row-drag] " + name + " ok");
		context.runOnClient(mc -> mc.gui.setScreen(null));
	}

	private static void drag(ClientGameTestContext context, int x, int from, int to, String picture) {
		cursor(context, x, from);
		context.waitTick();
		context.getInput().holdMouse(LEFT);
		context.waitTick();
		for (int i = 1; i <= 4; i++) {
			cursor(context, x, from + (to - from) * i / 4.0);
			context.waitTick();
		}
		if (picture != null) context.takeScreenshot(picture);
		context.getInput().releaseMouse(LEFT);
		context.waitTicks(2);
	}

	private static List<?> entries(ClientGameTestContext context, String field) {
		return context.computeOnClient(mc -> List.copyOf((List<?>) PreviewInteractionTest.get(mc.gui.screen(), field)));
	}

	private static void expect(String what, List<?> is, List<?> wanted) {
		if (!is.equals(wanted)) throw new AssertionError(what + ": " + is + " instead of " + wanted);
	}

	private static void cursor(ClientGameTestContext context, double x, double y) {
		double scale = context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
		context.getInput().setCursorPos(x * scale, y * scale);
	}
}
