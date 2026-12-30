package de.cubenation.itemstudio.entity;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

import java.util.HashMap;
import java.util.Map;

/**
 * A sample entity of one type, created in the client world but never added to it. It tells which fields apply (by
 * class), supplies the real default values (its saved data) and builds the preview. Cached per type and dropped when
 * the world changes, because the instances hold registry entries of that connection.
 */
public final class EntityProbe {
	private static final Map<EntityType<?>, EntityProbe> CACHE = new HashMap<>();
	private static Level cachedLevel;
	/** Ids for preview entities: negative, so they never clash with real entities of the world. */
	private static int nextPreviewId = -1000;

	private final EntityType<?> type;
	private final Entity entity;
	private final CompoundTag defaults;

	private EntityProbe(EntityType<?> type, Entity entity, CompoundTag defaults) {
		this.type = type;
		this.entity = entity;
		this.defaults = defaults;
	}

	public static EntityProbe of(EntityType<?> type) {
		Level level = Minecraft.getInstance().level;
		if (level != cachedLevel) {
			CACHE.clear();
			cachedLevel = level;
		}
		return CACHE.computeIfAbsent(type, t -> create(t, level));
	}

	private static EntityProbe create(EntityType<?> type, Level level) {
		if (level == null) {
			return new EntityProbe(type, null, new CompoundTag());
		}
		try {
			Entity e = type.create(level, EntitySpawnReason.LOAD);
			if (e != null) {
				CompoundTag defaults = save(e, level);
				// saddles and armor only fit on tamed animals
				if (e instanceof net.minecraft.world.entity.TamableAnimal t) t.setTame(true, false);
				if (e instanceof net.minecraft.world.entity.animal.equine.AbstractHorse h) h.setTamed(true);
				return new EntityProbe(type, e, defaults);
			}
		} catch (RuntimeException ignored) {
			// some technical entities can't be created without a server; they get the general fields only
		}
		return new EntityProbe(type, null, new CompoundTag());
	}

	private static CompoundTag save(Entity e, Level level) {
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		e.saveWithoutId(out);
		return out.buildResult();
	}

	public EntityType<?> type() {
		return type;
	}

	/** True if the sample entity is an instance of {@code c} (false if no sample could be made). */
	public boolean is(Class<?> c) {
		return entity != null && c.isInstance(entity);
	}

	/** True if the entity wears or holds items in this slot. */
	public boolean canUseSlot(net.minecraft.world.entity.EquipmentSlot slot) {
		return entity instanceof net.minecraft.world.entity.LivingEntity l && l.canUseSlot(slot);
	}

	/** Base value of an attribute as the type has it, or null if it doesn't have the attribute. */
	@SuppressWarnings("unchecked")
	public Double attribute(String id) {
		if (!(entity instanceof net.minecraft.world.entity.LivingEntity) || !net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(type)) return null;
		var supplier = net.minecraft.world.entity.ai.attributes.DefaultAttributes.getSupplier((EntityType<? extends net.minecraft.world.entity.LivingEntity>) type);
		return net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE.get(net.minecraft.resources.Identifier.parse(id))
			.filter(supplier::hasAttribute).map(supplier::getBaseValue).orElse(null);
	}

	/** Slots of a minecart or boat with a chest or hopper, else 0. */
	public int containerSize() {
		return entity instanceof net.minecraft.world.entity.vehicle.ContainerEntity c ? c.getContainerSize() : 0;
	}

	/** The saved data of a fresh entity: the values used where the item's data sets nothing. */
	public CompoundTag defaults() {
		return defaults;
	}

	/**
	 * Applies {@code data} to a new entity and saves it again: what the game keeps of the data. Used by the
	 * regression test to see whether every field's key still exists. Null if no entity could be made.
	 */
	public CompoundTag roundTrip(CompoundTag data) {
		Entity e = preview(data);
		Level level = Minecraft.getInstance().level;
		return e == null || level == null ? null : save(e, level);
	}

	/** Like {@link #roundTrip}, but the data goes through the mob bucket path (only bucket keys are taken). */
	public CompoundTag bucketRoundTrip(CompoundTag bucketData) {
		Entity e = preview(new CompoundTag());
		Level level = Minecraft.getInstance().level;
		if (!(e instanceof net.minecraft.world.entity.Mob mob) || level == null) return null;
		net.minecraft.world.entity.Bucketable.loadDefaultDataFromBucketTag(mob, bucketData);
		return save(mob, level);
	}

	/** What the entity saves when it only has the components of the item. */
	public CompoundTag savedWith(ItemStack item) {
		Entity e = preview(new CompoundTag(), item);
		Level level = Minecraft.getInstance().level;
		return e == null || level == null ? new CompoundTag() : save(e, level);
	}

	/** A new entity with {@code data} applied the way the game does it (merged over the defaults), or null. */
	public Entity preview(CompoundTag data) {
		return preview(data, ItemStack.EMPTY);
	}

	/** The entity as the item releases it: first the components of the item (villager/variant …), then {@code data}, like the game. */
	public Entity preview(CompoundTag data, ItemStack item) {
		Level level = Minecraft.getInstance().level;
		if (level == null || entity == null) {
			return null;
		}
		try {
			Entity e = type.create(level, EntitySpawnReason.LOAD);
			if (e == null) return null;
			e.setId(nextPreviewId--);
			CompoundTag base = defaults.copy();
			if (!item.isEmpty()) {
				e.applyComponentsFromItemStack(item);
				base = save(e, level);
			}
			CompoundTag merged = base.merge(data);
			// loading it would put the preview into the team
			merged.remove("Team");
			e.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), merged));
			if (e instanceof net.minecraft.world.entity.Display.TextDisplay text && merged.get("text") instanceof net.minecraft.nbt.Tag t) {
				net.minecraft.network.chat.ComponentSerialization.CODEC.parse(level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), t).result()
					.ifPresent(((de.cubenation.itemstudio.mixin.TextDisplayAccessor) text)::itemstudio$setText);
			}
			// a display works out what it shows in its first tick
			if (e instanceof net.minecraft.world.entity.Display) e.tick();
			return e;
		} catch (RuntimeException ex) {
			return null;
		}
	}
}
