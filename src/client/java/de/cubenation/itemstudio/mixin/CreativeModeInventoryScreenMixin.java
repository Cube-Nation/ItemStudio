package de.cubenation.itemstudio.mixin;

import de.cubenation.itemstudio.ContainerTools;
import de.cubenation.itemstudio.ModConfig;
import de.cubenation.itemstudio.library.HotbarTab;
import de.cubenation.itemstudio.library.Library;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps replaced hotbars; no tooltip of a creative tab that lies under one of the mod's popups. */
@Mixin(CreativeModeInventoryScreen.class)
public abstract class CreativeModeInventoryScreenMixin implements HotbarTab {
	@Shadow
	private static CreativeModeTab selectedTab;

	@Shadow
	protected abstract void selectTab(CreativeModeTab tab);

	@Override
	public void itemstudio$refreshHotbars() {
		if (selectedTab.getType() == CreativeModeTab.Type.HOTBAR) selectTab(selectedTab);
	}

	/** The saved hotbar that vanilla's key replaces is kept in the library. */
	@Inject(method = "handleHotbarLoadOrSave", at = @At("HEAD"))
	private static void itemstudio$keepReplaced(Minecraft mc, int index, boolean load, boolean save, CallbackInfo ci) {
		if (save && ModConfig.get().enabled) Library.beforeVanillaSave(index);
	}

	@Inject(method = "checkTabHovering", at = @At("HEAD"), cancellable = true)
	private void itemstudio$nothingUnderPopups(GuiGraphicsExtractor g, CreativeModeTab tab, int x, int y, CallbackInfoReturnable<Boolean> cir) {
		if (ContainerTools.covers((Screen) (Object) this, x, y)) cir.setReturnValue(false);
	}
}
