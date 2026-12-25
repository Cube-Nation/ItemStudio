package de.cubenation.itemstudio.mixin;

import com.mojang.serialization.Dynamic;
import net.minecraft.client.player.inventory.Hotbar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** The raw stacks of a saved hotbar, so single places can be changed without touching the others. */
@Mixin(Hotbar.class)
public interface HotbarAccessor {
	@Accessor("items")
	List<Dynamic<?>> itemstudio$items();

	@Accessor("items")
	void itemstudio$setItems(List<Dynamic<?>> items);
}
