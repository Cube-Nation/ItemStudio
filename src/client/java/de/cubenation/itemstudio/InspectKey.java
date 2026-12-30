package de.cubenation.itemstudio;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * The inspect key in the world opens when it is released, and only if no other key was pressed meanwhile: shortcuts of
 * other mods that start with the same key (I + R) keep working.
 */
public final class InspectKey {
	private static boolean waiting;
	private static boolean combined;

	private InspectKey() {
	}

	/** Every key or mouse button pressed, before other mods can take it. */
	public static void pressed(boolean inspectKey, java.util.function.Predicate<KeyMapping> is) {
		if (inspectKey) {
			combined = false;
			return;
		}
		var options = Minecraft.getInstance().options;
		// walking on while tapping the key is no shortcut
		for (KeyMapping move : new KeyMapping[]{options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keyJump}) {
			if (is.test(move)) return;
		}
		combined = true;
	}

	/** Once per tick: true if the key was tapped alone. */
	static boolean tapped(Minecraft mc) {
		while (ItemStudio.inspectKey.consumeClick()) waiting = true;
		if (mc.gui.screen() != null) waiting = false;
		if (!waiting || ItemStudio.inspectKey.isDown()) return false;
		waiting = false;
		return !combined;
	}
}
