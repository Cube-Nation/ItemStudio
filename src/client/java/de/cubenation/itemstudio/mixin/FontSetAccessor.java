package de.cubenation.itemstudio.mixin;

import com.mojang.blaze3d.font.GlyphProvider;
import net.minecraft.client.gui.font.FontSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** The sources of a font in the order the game asks them, so that the mod can tell which one draws a character. */
@Mixin(FontSet.class)
public interface FontSetAccessor {
	@Accessor("activeProviders")
	List<GlyphProvider> itemstudio$getActiveProviders();
}
