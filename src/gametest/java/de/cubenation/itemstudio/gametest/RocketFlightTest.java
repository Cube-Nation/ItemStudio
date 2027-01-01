package de.cubenation.itemstudio.gametest;

import de.cubenation.itemstudio.ui.FireworksStudioScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Fireworks;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;

/** Lets real rockets fly and compares height and time with what the rocket studio says. Run alone with {@code -Pshots=rocket_flight}. */
public class RocketFlightTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!ScreenshotTest.wantedCheck("rocket_flight")) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(mc -> mc.player != null && mc.level != null);
			world.getServer().runOnServer(RocketFlightTest::fly);
		}
	}

	private static void fly(MinecraftServer server) {
		var level = server.overworld();
		var spawn = server.getPlayerList().getPlayers().getFirst().position();
		for (int flight = 0; flight <= 3; flight++) {
			ItemStack stack = new ItemStack(Items.FIREWORK_ROCKET);
			stack.set(DataComponents.FIREWORKS, new Fireworks(flight, List.of()));
			int shortest = Integer.MAX_VALUE, longest = 0;
			double lowest = Double.MAX_VALUE, highest = 0;
			for (int i = 0; i < 1000; i++) {
				FireworkRocketEntity rocket = new FireworkRocketEntity(level, spawn.x, 100, spawn.z, stack);
				int ticks = 0;
				while (!rocket.isRemoved() && ticks < 1000) {
					rocket.tick();
					ticks++;
				}
				double height = rocket.getY() - 100;
				if (Math.abs(height - (double) studio("height", double.class, (double) ticks)) > 0.01) {
					throw new AssertionError("a rocket with flight duration " + flight + " is at " + height + " after " + ticks + " ticks");
				}
				shortest = Math.min(shortest, ticks);
				longest = Math.max(longest, ticks);
				lowest = Math.min(lowest, height);
				highest = Math.max(highest, height);
			}
			System.out.println(String.format(Locale.ROOT, "[rocket-flight] %d: %.1f - %.1f blocks, %d - %d ticks", flight, lowest, highest, shortest, longest));
			int expected = (int) studio("minTicks", int.class, flight);
			if (shortest != expected || longest != expected + 11) {
				throw new AssertionError("flight duration " + flight + " takes " + shortest + " - " + longest + " ticks, the studio says from " + expected);
			}
		}
	}

	private static Object studio(String method, Class<?> type, Object value) {
		try {
			Method m = FireworksStudioScreen.class.getDeclaredMethod(method, type);
			m.setAccessible(true);
			return m.invoke(null, value);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}
}
