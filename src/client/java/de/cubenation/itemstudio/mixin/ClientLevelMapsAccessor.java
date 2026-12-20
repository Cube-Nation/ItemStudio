package de.cubenation.itemstudio.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Map;

/** Lists the maps this client has received (the map_id editor offers them). */
@Mixin(ClientLevel.class)
public interface ClientLevelMapsAccessor {
	@Invoker("getAllMapData")
	Map<MapId, MapItemSavedData> itemstudio$getAllMapData();
}
