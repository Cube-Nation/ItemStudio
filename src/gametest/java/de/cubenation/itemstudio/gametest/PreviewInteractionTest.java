package de.cubenation.itemstudio.gametest;

import de.cubenation.itemstudio.ui.EntityDataStudioScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityTypes;

import java.lang.reflect.Field;

/**
 * Checks the entity preview in a real client: dragging over it turns the model, and a mannequin with a player
 * profile gets that player's skin. Results go to the log ("[preview-test]"); a failure fails the test run.
 */
public class PreviewInteractionTest implements FabricClientGameTest {
	private static final int LEFT = 0; // GLFW_MOUSE_BUTTON_LEFT
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!ScreenshotTest.wantedCheck("preview")) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getServer().runCommand("gamemode creative @a");
			context.waitFor(mc -> mc.player != null);
			context.waitTicks(20);
			checkDrag(context);
			checkMannequinSkin(context);
		}
	}

	private static void checkDrag(ClientGameTestContext context) {
		context.runOnClient(mc -> mc.gui.setScreen(new EntityDataStudioScreen(null, mc.level.registryAccess(),
			EntityTypes.ARMOR_STAND, new CompoundTag(), t -> { })));
		context.waitTicks(10);
		double[] center = context.computeOnClient(mc -> {
			Object screen = mc.gui.screen();
			int x = (int) get(screen, "previewX");
			int w = (int) get(screen, "previewW");
			int py = (int) get(screen, "panelY");
			int ph = (int) get(screen, "panelH");
			double scale = mc.getWindow().getGuiScale();
			return new double[]{(x + w / 2.0) * scale, (py + ph / 2.0) * scale};
		});
		float before = yaw(context);
		context.getInput().setCursorPos(center[0], center[1]);
		context.waitTick();
		context.getInput().holdMouse(LEFT);
		for (int i = 0; i < 5; i++) {
			context.getInput().moveCursor(20, 0);
			context.waitTick();
		}
		context.getInput().releaseMouse(LEFT);
		context.waitTick();
		float after = yaw(context);
		System.out.println("[preview-test] drag: yaw " + before + " -> " + after);
		context.runOnClient(mc -> mc.gui.setScreen(null));
		if (before == after) throw new AssertionError("Dragging over the preview did not turn it (yaw stayed " + before + ")");
	}

	private static float yaw(ClientGameTestContext context) {
		return context.computeOnClient(mc -> (float) get(get(mc.gui.screen(), "view"), "yaw"));
	}

	private static void checkMannequinSkin(ClientGameTestContext context) {
		CompoundTag data = new CompoundTag();
		CompoundTag profile = new CompoundTag();
		profile.putString("name", "Notch");
		data.put("profile", profile);
		context.runOnClient(mc -> mc.gui.setScreen(new EntityDataStudioScreen(null, mc.level.registryAccess(),
			EntityTypes.MANNEQUIN, data, t -> { })));
		String result = "no skin after 10 s";
		for (int i = 0; i < 200; i++) {
			context.waitTick();
			String skin = context.computeOnClient(mc -> {
				Object preview = get(mc.gui.screen(), "preview");
				if (!(preview instanceof ClientMannequin m)) return "preview is " + (preview == null ? "null" : preview.getClass().getSimpleName());
				return m.getSkin().body().texturePath().toString();
			});
			if (skin.contains("skins/")) {
				result = "loaded " + skin + " after " + i + " ticks";
				break;
			}
			result = "still " + skin;
		}
		System.out.println("[preview-test] mannequin skin: " + result);
		context.runOnClient(mc -> mc.gui.setScreen(null));
		if (!result.startsWith("loaded")) throw new AssertionError("Mannequin skin was not loaded: " + result);
	}

	private static Object get(Object target, String name) {
		try {
			Class<?> c = target.getClass();
			while (c != null) {
				try {
					Field f = c.getDeclaredField(name);
					f.setAccessible(true);
					return f.get(target);
				} catch (NoSuchFieldException e) {
					c = c.getSuperclass();
				}
			}
			throw new IllegalStateException("No field " + name);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}
}
