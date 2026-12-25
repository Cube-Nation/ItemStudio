package de.cubenation.itemstudio.mixin;

import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** To show changed hotbars at once in the tab of the saved hotbars. */
@Mixin(CreativeModeInventoryScreen.class)
public interface CreativeModeInventoryScreenAccessor {
	@Accessor("selectedTab")
	static CreativeModeTab itemstudio$selectedTab() {
		throw new AssertionError();
	}

	@Invoker("selectTab")
	void itemstudio$selectTab(CreativeModeTab tab);
}
