package de.cubenation.itemstudio.entity;

import de.cubenation.itemstudio.editor.ItemLimits;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;

import java.util.Objects;

/**
 * Components such as villager/variant say the same as a value in entity_data. The game applies the components first and
 * entity_data after them, so entity_data wins where it sets the same value.
 */
public final class ItemLook {
	private ItemLook() {
	}

	/** The entity the item releases if this component changes it, else null. */
	public static EntityType<?> entityFor(DataComponentType<?> type, ItemStack stack) {
		return ItemLimits.changesEntity(type, stack) ? ItemLimits.released(stack) : null;
	}

	/**
	 * @return null if the component counts; else the entity data without the value that wins over it (unchanged if that
	 * value can't be told)
	 */
	public static CompoundTag withoutOverride(DataComponentType<?> type, ItemStack stack) {
		EntityType<?> entity = entityFor(type, stack);
		TypedEntityData<EntityType<?>> stored = stack.get(DataComponents.ENTITY_DATA);
		Object wanted = stack.get(type);
		if (entity == null || stored == null || wanted == null || stored.type() != entity) return null;
		EntityProbe probe = EntityProbe.of(entity);
		CompoundTag data = EntityFields.clean(BuiltInRegistries.ENTITY_TYPE.getKey(entity).getPath(), stored.copyTagWithoutId());
		if (data.isEmpty() || counts(probe, data, stack, type, wanted)) return null;
		for (EntityField field : EntityFields.applicable(probe)) {
			EntityEdit edit = new EntityEdit(data.copy(), probe, null, stack);
			if (!edit.has(field.key())) continue;
			edit.remove(field.key());
			if (counts(probe, edit.data(), stack, type, wanted)) return edit.data();
		}
		return data;
	}

	private static boolean counts(EntityProbe probe, CompoundTag data, ItemStack stack, DataComponentType<?> type, Object wanted) {
		Entity entity = probe.preview(data, stack);
		return entity == null || Objects.equals(entity.get(type), wanted);
	}
}
