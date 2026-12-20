package de.cubenation.itemstudio.mixin;

import net.minecraft.client.gui.components.MultilineTextField;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Selection start of a multi-line text field (the other end is {@code cursor()}). */
@Mixin(MultilineTextField.class)
public interface MultilineTextFieldAccessor {
	@Accessor("selectCursor")
	int itemstudio$getSelectCursor();
}
