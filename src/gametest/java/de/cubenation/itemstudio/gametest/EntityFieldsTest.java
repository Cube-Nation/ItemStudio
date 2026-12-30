package de.cubenation.itemstudio.gametest;

import de.cubenation.itemstudio.entity.EntityEdit;
import de.cubenation.itemstudio.entity.EntityField;
import de.cubenation.itemstudio.entity.EntityFields;
import de.cubenation.itemstudio.entity.EntityProbe;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MobBucketItem;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Regression test for the Entity Studio against the game version: for every entity type, every field the studio
 * offers is set to a sample value, the entity is loaded with that data and saved again, and the value must come back
 * under the same key. When Mojang renames or drops a key, this lists it. Also checks that every item that places an
 * entity and every mob bucket still resolves to an entity type, and that the bucket keys still reach the mob.
 *
 * <p>Report: {@code build/run/clientGameTest/entity-fields-report.txt}. Run alone with {@code -Pshots=fields}.
 */
public class EntityFieldsTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!ScreenshotTest.wantedCheck("fields")) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(mc -> mc.player != null && mc.level != null);
			context.waitTicks(10);
			Report report = context.computeOnClient(mc -> run(mc));
			world.getServer().runOnServer(server -> checkEggs(server, report));
			java.util.Map<String, CompoundTag> followed = context.computeOnClient(mc -> followed(mc, report));
			world.getServer().runOnServer(server -> checkFollowed(server, followed, report));
			Path file = context.computeOnClient(mc -> mc.gameDirectory.toPath().resolve("entity-fields-report.txt"));
			try {
				Files.writeString(file, report.text());
			} catch (Exception e) {
				System.out.println("[fields-test] could not write report: " + e);
			}
			// the preview draws every entity: a renderer that can't do without a real world would end the game here
			List<EntityType<?>> types = new ArrayList<>();
			BuiltInRegistries.ENTITY_TYPE.forEach(types::add);
			for (EntityType<?> type : types) {
				context.runOnClient(mc -> mc.gui.setScreen(new de.cubenation.itemstudio.ui.EntityDataStudioScreen(null, mc.level.registryAccess(), type,
					new CompoundTag(), true, (t, data) -> { })));
				context.waitTicks(2);
			}
			context.runOnClient(mc -> mc.gui.setScreen(null));
			System.out.println("[fields-test] " + types.size() + " previews drawn");
			System.out.println("[fields-test] " + report.summary());
			report.problems.forEach(p -> System.out.println("[fields-test] FAIL " + p));
			if (!report.problems.isEmpty()) {
				throw new AssertionError(report.problems.size() + " entity field(s) don't survive a save in this game version; see " + file);
			}
		}
	}

	private static final class Report {
		final List<String> problems = new ArrayList<>();
		final List<String> unchecked = new ArrayList<>();
		int checked;
		int types;

		String summary() {
			return checked + " field values checked on " + types + " entity types, " + problems.size() + " problem(s), "
				+ unchecked.size() + " custom field(s) without a sample";
		}

		String text() {
			StringBuilder sb = new StringBuilder(summary()).append("\n\nProblems:\n");
			problems.forEach(p -> sb.append("  ").append(p).append('\n'));
			sb.append("\nNot checked (custom fields without a sample value):\n");
			unchecked.forEach(u -> sb.append("  ").append(u).append('\n'));
			return sb.toString();
		}
	}

	private static Report run(Minecraft mc) {
		Report report = new Report();
		HolderLookup.Provider registries = mc.level.registryAccess();
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			EntityProbe probe = EntityProbe.of(type);
			if (!probe.is(net.minecraft.world.entity.Entity.class)) continue;
			String name = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
			CompoundTag data = new CompoundTag();
			EntityEdit sampleEdit = new EntityEdit(data, probe, registries);
			List<String> keys = new ArrayList<>();
			for (EntityField f : EntityFields.applicable(probe)) {
				Tag sample = sample(f, probe, registries);
				if (sample == null) {
					if (!report.unchecked.contains(f.key())) report.unchecked.add(f.key());
					continue;
				}
				sampleEdit.put(f.key(), sample);
				keys.add(f.key());
			}
			if (keys.isEmpty()) continue;
			report.types++;
			CompoundTag saved;
			try {
				saved = probe.roundTrip(data);
			} catch (RuntimeException e) {
				report.problems.add(name + ": loading the sample data failed: " + e);
				continue;
			}
			if (saved == null) continue;
			EntityEdit savedEdit = new EntityEdit(saved, probe, registries);
			for (String key : keys) {
				report.checked++;
				Tag expected = sampleEdit.stored(key);
				Tag actual = savedEdit.stored(key);
				if (!covers(actual, expected)) {
					report.problems.add(name + "." + key + ": set " + expected + ", saved " + (actual == null ? "nothing" : actual.toString()));
				}
			}
		}
		checkBuckets(report);
		checkItems(report);
		checkLooks(report, registries);
		return report;
	}

	/** Values that need others with them, as the studio stores them; the checks that need no server are made here. */
	private static java.util.Map<String, CompoundTag> followed(Minecraft mc, Report report) {
		HolderLookup.Provider r = mc.level.registryAccess();
		java.util.function.BiConsumer<Boolean, String> check = (ok, text) -> {
			report.checked++;
			if (!ok) report.problems.add(text);
		};
		EntityProbe golem = EntityProbe.of(net.minecraft.world.entity.EntityTypes.IRON_GOLEM), zombie = EntityProbe.of(net.minecraft.world.entity.EntityTypes.ZOMBIE);
		check.accept(golem.attribute("minecraft:max_health") == 100, "iron golem: max health " + golem.attribute("minecraft:max_health"));
		check.accept(Math.abs(zombie.attribute("minecraft:movement_speed") - 0.23) < 1e-6, "zombie: speed " + zombie.attribute("minecraft:movement_speed"));
		check.accept(EntityFields.applicable(zombie).stream().anyMatch(f -> f.key().equals("Attack damage")), "zombie: no attack damage");
		for (EntityType<?> t : List.of(net.minecraft.world.entity.EntityTypes.NAUTILUS, net.minecraft.world.entity.EntityTypes.ZOMBIE_NAUTILUS, net.minecraft.world.entity.EntityTypes.DONKEY, net.minecraft.world.entity.EntityTypes.HORSE)) {
			check.accept(EntityProbe.of(t).canUseSlot(EquipmentSlot.SADDLE), t + ": no saddle");
		}
		java.util.function.Function<EntityType<?>, Boolean> age = t -> EntityFields.applicable(EntityProbe.of(t)).stream().anyMatch(f -> f.key().equals("Age"));
		check.accept(age.apply(net.minecraft.world.entity.EntityTypes.ZOGLIN) && age.apply(net.minecraft.world.entity.EntityTypes.COW) && age.apply(net.minecraft.world.entity.EntityTypes.PIGLIN), "age missing");
		check.accept(!age.apply(net.minecraft.world.entity.EntityTypes.FROG) && !age.apply(net.minecraft.world.entity.EntityTypes.PARROT) && !age.apply(net.minecraft.world.entity.EntityTypes.SLIME), "age where there are no babies");

		java.util.Map<String, CompoundTag> out = new java.util.LinkedHashMap<>();
		java.util.function.Function<EntityType<?>, EntityEdit> fresh = t -> new EntityEdit(new CompoundTag(), EntityProbe.of(t), r);
		EntityEdit slime = fresh.apply(net.minecraft.world.entity.EntityTypes.SLIME);
		EntityFields.setCubeSize(slime, 2);
		EntityFields.setCubeSize(slime, 5);
		out.put("slime", slime.data().copy());
		EntityFields.setCubeSize(slime, 0);
		check.accept(slime.data().isEmpty(), "slime without a size keeps " + slime.data());
		EntityEdit villager = fresh.apply(net.minecraft.world.entity.EntityTypes.VILLAGER);
		villager.put("VillagerData.profession", StringTag.valueOf("minecraft:farmer"));
		EntityFields.follow(villager, "VillagerData.profession");
		out.put("villager", villager.data().copy());
		EntityEdit wolf = fresh.apply(net.minecraft.world.entity.EntityTypes.WOLF);
		EntityFields.setOwner(wolf, mc.player.getUUID());
		out.put("wolf", wolf.data().copy());
		EntityFields.setOwner(wolf, null);
		check.accept(wolf.data().isEmpty(), "wolf without an owner keeps " + wolf.data());
		CompoundTag team = new CompoundTag();
		team.putString("Team", "itemstudio_test");
		team.putString("DeathLootTable", "minecraft:empty");
		out.put("cow", team);
		return out;
	}

	/** The mobs spawned with this data are as the studio says, some of them also after living for a while. */
	private static void checkFollowed(net.minecraft.server.MinecraftServer server, java.util.Map<String, CompoundTag> followed, Report report) {
		var level = server.overworld();
		var player = server.getPlayerList().getPlayers().getFirst();
		var pos = player.blockPosition().offset(6, 0, 6);
		server.getScoreboard().addPlayerTeam("itemstudio_test");
		followed.forEach((name, data) -> {
			report.checked++;
			EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(name));
			ItemStack egg = de.cubenation.itemstudio.SpawnEggs.egg(type, level.registryAccess());
			egg.set(net.minecraft.core.component.DataComponents.ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(type, data));
			// the slime spawns with a random size: several times
			for (int i = 0; i < (name.equals("slime") ? 8 : 1); i++) {
				var e = (net.minecraft.world.entity.Mob) type.spawn(level, egg, player, pos, net.minecraft.world.entity.EntitySpawnReason.SPAWN_ITEM_USE, true, false);
				String problem = switch (e) {
					case null -> "not spawned";
					case net.minecraft.world.entity.monster.cubemob.Slime s -> s.getSize() == 5 && s.getMaxHealth() == 25 && s.getHealth() == 25
						&& Math.abs(s.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) - 0.7) < 1e-3 ? null
						: "size " + s.getSize() + ", health " + s.getHealth() + "/" + s.getMaxHealth() + ", speed " + s.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
					case net.minecraft.world.entity.animal.wolf.Wolf w -> w.isTame() && w.isOwnedBy(player) && w.getMaxHealth() == 40 && w.getHealth() == 40 ? null
						: "tame " + w.isTame() + ", health " + w.getHealth() + "/" + w.getMaxHealth();
					case net.minecraft.world.entity.npc.villager.Villager v -> {
						for (int t = 0; t < 200; t++) v.tick();
						yield v.getVillagerData().profession().is(net.minecraft.world.entity.npc.villager.VillagerProfession.FARMER) ? null : "profession " + v.getVillagerData().profession();
					}
					default -> e.getTeam() != null && e.getTeam().getName().equals("itemstudio_test") ? null : "team " + e.getTeam();
				};
				if (problem != null) {
					report.problems.add(name + " with " + data + ": " + problem);
					break;
				}
				if (e != null) e.discard();
			}
		});
	}

	/** What every component about an entity sets can also be set in the Entity Studio, and entity_data that says something else is noticed. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void checkLooks(Report report, HolderLookup.Provider registries) {
		int looks = 0;
		for (net.minecraft.core.component.DataComponentType type : BuiltInRegistries.DATA_COMPONENT_TYPE) {
			for (String mob : de.cubenation.itemstudio.editor.ItemLimits.mobsOf(type)) {
				EntityType<?> entity = BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(mob));
				EntityProbe probe = EntityProbe.of(entity);
				Object first = de.cubenation.itemstudio.ComponentCodecHelper.decodeFromSnbt(type, de.cubenation.itemstudio.ComponentCatalog.getInfo(type).defaultSnbt(), registries).result().orElse(null);
				List<Object> values = new ArrayList<>();
				if (first instanceof Enum<?> e) values.addAll(List.of(e.getDeclaringClass().getEnumConstants()));
				else if (first instanceof net.minecraft.core.Holder<?> h) registries.lookupOrThrow((ResourceKey) h.unwrapKey().orElseThrow().registryKey()).listElements().forEach(values::add);
				else if (first != null) values.add(first);
				CompoundTag seen = null;
				Object seenValue = null;
				for (Object value : values) {
					report.checked++;
					ItemStack egg = de.cubenation.itemstudio.SpawnEggs.egg(entity, registries);
					egg.set(type, value);
					CompoundTag saved = probe.savedWith(egg);
					EntityEdit savedEdit = new EntityEdit(saved, probe, registries);
					// the value as the studio would store it: every key it knows, defaults too as the lists store them
					CompoundTag studio = new CompoundTag();
					EntityEdit studioEdit = new EntityEdit(studio, probe, registries);
					for (EntityField f : EntityFields.applicable(probe)) {
						Tag t = savedEdit.stored(f.key());
						if (t != null) studioEdit.put(f.key(), t.copy());
					}
					var shown = probe.preview(studio);
					if (shown == null || !java.util.Objects.equals(shown.get(type), value)) {
						report.problems.add(type + " = " + value + ": the Entity Studio can't set this on " + mob);
						break;
					}
					if (seen != null && !studio.equals(seen)) {
						// this value as component, the one before as data
						egg.set(net.minecraft.core.component.DataComponents.ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(entity, seen));
						CompoundTag free = de.cubenation.itemstudio.entity.ItemLook.withoutOverride(type, egg);
						if (!seen.isEmpty() && (free == null || !java.util.Objects.equals(probe.preview(free, egg).get(type), value))) {
							report.problems.add(type + ": entity_data with " + seenValue + " wins over " + value + " unnoticed");
							break;
						}
					}
					seen = studio;
					seenValue = value;
				}
				looks++;
			}
		}
		System.out.println("[fields-test] " + looks + " components about entities checked");
	}

	/** Every added spawn egg spawns its entity on the server, with the data to start with, and has a picture. */
	private static void checkEggs(net.minecraft.server.MinecraftServer server, Report report) {
		var level = server.overworld();
		var player = server.getPlayerList().getPlayers().getFirst();
		var pos = player.blockPosition().offset(6, 0, 6);
		List<EntityType<?>> types = de.cubenation.itemstudio.SpawnEggs.missing();
		for (EntityType<?> type : types) {
			report.checked++;
			String name = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
			ItemStack egg = de.cubenation.itemstudio.SpawnEggs.egg(type, level.registryAccess());
			if (de.cubenation.itemstudio.SpawnEggs.icon(type).isEmpty()) report.problems.add("egg " + name + ": no picture");
			try {
				var entity = type.spawn(level, egg, player, pos, net.minecraft.world.entity.EntitySpawnReason.SPAWN_ITEM_USE, true, false);
				if (entity == null) {
					report.problems.add("egg " + name + ": spawns nothing");
					continue;
				}
				var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess());
				entity.saveWithoutId(out);
				CompoundTag saved = out.buildResult();
				CompoundTag wanted = egg.get(net.minecraft.core.component.DataComponents.ENTITY_DATA).copyTagWithoutId();
				for (String key : wanted.keySet()) {
					if (!covers(saved.get(key), wanted.get(key))) report.problems.add("egg " + name + "." + key + ": set " + wanted.get(key) + ", entity has " + saved.get(key));
				}
				if (entity.isRemoved()) System.out.println("[fields-test] egg " + name + ": gone at once");
				entity.discard();
			} catch (RuntimeException e) {
				report.problems.add("egg " + name + ": " + e);
			}
		}
		// buckets take entity_data as well, and it wins over the component
		ItemStack bucket = new ItemStack(Items.SALMON_BUCKET);
		bucket.set(net.minecraft.core.component.DataComponents.SALMON_SIZE, net.minecraft.world.entity.animal.fish.Salmon.Variant.SMALL);
		CompoundTag large = new CompoundTag();
		large.putString("type", "large");
		bucket.set(net.minecraft.core.component.DataComponents.ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(net.minecraft.world.entity.EntityTypes.SALMON, large));
		((MobBucketItem) Items.SALMON_BUCKET).checkExtraContent(player, level, bucket, pos);
		var salmon = level.getEntitiesOfClass(net.minecraft.world.entity.animal.fish.Salmon.class, new net.minecraft.world.phys.AABB(pos).inflate(3));
		if (salmon.size() != 1 || salmon.getFirst().getVariant() != net.minecraft.world.entity.animal.fish.Salmon.Variant.LARGE) {
			report.problems.add("salmon bucket: entity_data large and component small gave " + salmon.stream().map(x -> x.getVariant().toString()).toList());
		}
		salmon.forEach(net.minecraft.world.entity.Entity::discard);
		System.out.println("[fields-test] " + types.size() + " spawn eggs added: " + types.stream().map(t -> BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath()).toList());
	}

	/** The mob keeps every key the studio offers for buckets when it is poured out. */
	private static void checkBuckets(Report report) {
		for (Item item : BuiltInRegistries.ITEM) {
			if (!(item instanceof MobBucketItem)) continue;
			EntityType<?> type = EntityFields.bucketType(new ItemStack(item));
			if (type == null) continue;
			CompoundTag data = new CompoundTag();
			data.putBoolean("NoAI", true);
			data.putBoolean("Silent", true);
			data.putBoolean("NoGravity", true);
			data.putBoolean("Glowing", true);
			data.putBoolean("Invulnerable", true);
			data.putFloat("Health", 1.5f);
			data.putBoolean("PersistenceRequired", true);
			CompoundTag saved = EntityProbe.of(type).bucketRoundTrip(data);
			if (saved == null) continue;
			for (String key : EntityFields.BUCKET_KEYS) {
				report.checked++;
				if (!covers(saved.get(key), data.get(key))) {
					report.problems.add("bucket " + BuiltInRegistries.ITEM.getKey(item).getPath() + "." + key + ": set " + data.get(key)
						+ ", mob has " + saved.get(key));
				}
			}
		}
	}

	/** Items that place an entity and mob buckets still map to an entity type. */
	private static void checkItems(Report report) {
		// "+ Add" must be able to start every component with a value
		var registries = net.minecraft.client.Minecraft.getInstance().level.registryAccess();
		// the biome of a villager can come from the item and the profession from the entity data
		ItemStack egg = new ItemStack(Items.VILLAGER_SPAWN_EGG);
		egg.set(net.minecraft.core.component.DataComponents.VILLAGER_VARIANT, registries.lookupOrThrow(net.minecraft.core.registries.Registries.VILLAGER_TYPE)
			.getOrThrow(net.minecraft.world.entity.npc.villager.VillagerType.DESERT));
		CompoundTag job = new CompoundTag();
		job.putString("profession", "minecraft:farmer");
		CompoundTag data = new CompoundTag();
		data.put("VillagerData", job);
		var villager = (net.minecraft.world.entity.npc.villager.Villager) EntityProbe.of(net.minecraft.world.entity.EntityTypes.VILLAGER).preview(data, egg);
		if (!villager.getVillagerData().type().is(net.minecraft.world.entity.npc.villager.VillagerType.DESERT)
			|| !villager.getVillagerData().profession().is(net.minecraft.world.entity.npc.villager.VillagerProfession.FARMER)) {
			report.problems.add("villager: biome and profession don't show together: " + villager.getVillagerData());
		}
		for (var type : BuiltInRegistries.DATA_COMPONENT_TYPE) {
			if (type.codec() == null) continue;
			report.checked++;
			var entry = de.cubenation.itemstudio.ComponentCatalog.getInfo(type);
			if (entry.descriptionKey() == null) report.problems.add(type + ": no entry in ComponentCatalog");
			de.cubenation.itemstudio.ComponentCodecHelper.decodeFromSnbt(type, entry.defaultSnbt(), registries).error()
				.ifPresent(e -> report.problems.add(type + ": the start value " + entry.defaultSnbt() + " is refused: " + e.message()));
			// components that change the look of a mob are shown on it
			ItemStack none = new ItemStack(Items.STICK);
			EntityType<?> mob = de.cubenation.itemstudio.editor.ItemLimits.lookOf(type, none);
			if (mob == null) continue;
			String value = entry.defaultSnbt().replace("\"", "");
			if (!de.cubenation.itemstudio.ui.MobPickerScreen.forComponent(List.of(), type, none, registries).shows(value)) {
				report.problems.add(type + ": no picture of " + value);
			}
		}
		for (Item item : BuiltInRegistries.ITEM) {
			ItemStack stack = new ItemStack(item);
			String id = BuiltInRegistries.ITEM.getKey(item).toString();
			if (EntityFields.placesEntityItself(stack) && EntityFields.impliedType(stack) == null) {
				report.problems.add(id + ": places an entity, but no entity type is known for it");
			}
			if (item instanceof MobBucketItem && EntityFields.bucketType(stack) == null) {
				report.problems.add(id + ": mob bucket without a known mob");
			}
			// what an item has by default works on it
			stack.getPrototype().forEach(c -> {
				report.checked++;
				String warning = de.cubenation.itemstudio.editor.ItemLimits.warning(c.type(), stack);
				if (warning != null) report.problems.add(id + " has " + c.type() + ", but the editor says: " + warning);
			});
		}
	}

	/** A value that differs from most defaults, in the field's own format; null for custom fields without a sample. */
	private static Tag sample(EntityField f, EntityProbe probe, HolderLookup.Provider registries) {
		return switch (f.kind()) {
			// hiding the description would drop the description sample
			case TOGGLE -> "hide_description".equals(f.key()) ? null : ByteTag.valueOf(true);
			case INT -> IntTag.valueOf((int) pick(f));
			case SHORT -> ShortTag.valueOf((short) pick(f));
			case BYTE -> ByteTag.valueOf((byte) pick(f));
			case FLOAT -> FloatTag.valueOf((float) Math.max(f.min(), Math.min(f.max(), 0.5)));
			case CHOICE -> {
				List<EntityField.Choice> choices = f.choices();
				yield choices.isEmpty() ? null : choices.getLast().tag().copy();
			}
			case REGISTRY -> firstId(registries, f.registry()).map(StringTag::valueOf).orElse(null);
			case TEXT -> StringTag.valueOf("Test");
			case CUSTOM -> customSample(f.key(), probe, registries);
		};
	}

	private static double pick(EntityField f) {
		return Math.max(f.min(), Math.min(f.max(), 3));
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Optional<String> firstId(HolderLookup.Provider registries, ResourceKey<? extends Registry<?>> key) {
		return registries.lookup((ResourceKey) key).flatMap(l -> ((HolderLookup.RegistryLookup<?>) l).listElementIds().findFirst())
			.map(k -> ((ResourceKey<?>) k).identifier().toString());
	}

	private static Tag parse(String snbt) {
		try {
			return net.minecraft.nbt.TagParser.parseCompoundFully(snbt);
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Samples for custom fields whose stored format is fixed; others are reported as not checked. */
	private static Tag customSample(String key, EntityProbe probe, HolderLookup.Provider registries) {
		var ops = registries.createSerializationContext(NbtOps.INSTANCE);
		switch (key) {
			case "Owner" -> {
				return net.minecraft.core.UUIDUtil.CODEC.encodeStart(NbtOps.INSTANCE, new java.util.UUID(1, 2)).result().orElse(null);
			}
			case "DeathLootTable", "LootTable" -> {
				return StringTag.valueOf("minecraft:empty");
			}
			case "ChestedHorse" -> {
				return ByteTag.valueOf(true);
			}
			case "next_weather_age" -> {
				return net.minecraft.nbt.LongTag.valueOf(-2);
			}
			case "Tags" -> {
				ListTag tags = new ListTag();
				tags.add(StringTag.valueOf("itemstudio_test"));
				return tags;
			}
			case "Variant" -> {
				if (probe.type() != net.minecraft.world.entity.EntityTypes.TROPICAL_FISH) return null;
				return net.minecraft.world.entity.animal.fish.TropicalFish.Variant.CODEC.encodeStart(NbtOps.INSTANCE,
					net.minecraft.world.entity.animal.fish.TropicalFish.COMMON_VARIANTS.get(1)).result().orElse(null);
			}
			case "DisabledSlots" -> {
				return IntTag.valueOf(0x3F3F3F);
			}
			case "Pose" -> {
				// the game saves only the parts that differ from the default pose
				CompoundTag pose = new CompoundTag();
				pose.put("RightArm", EntityFields.poseTag(EntityFields.POSES[1]).get("RightArm").copy());
				return pose;
			}
			case "transformation" -> {
				return parse("{translation:[-1f,0f,-1f],left_rotation:[0f,0f,0f,1f],scale:[2f,2f,2f],right_rotation:[0f,0f,0f,1f]}");
			}
			case "text_opacity" -> {
				return ByteTag.valueOf((byte) -128);
			}
			case "background", "glow_color_override" -> {
				return IntTag.valueOf(0x80112233);
			}
			case "DisplayState", "block_state", "carriedBlockState" -> {
				return net.minecraft.world.level.block.state.BlockState.CODEC.encodeStart(NbtOps.INSTANCE,
					net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()).result().orElse(null);
			}
			case "Item", "item" -> {
				return ItemStack.CODEC.encodeStart(ops, new ItemStack(Items.DIAMOND)).result().orElse(null);
			}
			case "equipment" -> {
				for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.MAINHAND, EquipmentSlot.BODY, EquipmentSlot.SADDLE)) {
					if (!probe.canUseSlot(slot)) continue;
					Item item = slot == EquipmentSlot.HEAD ? Items.GOLDEN_HELMET : slot == EquipmentSlot.MAINHAND ? Items.STICK
						: slot == EquipmentSlot.SADDLE ? Items.SADDLE : Items.IRON_HORSE_ARMOR;
					Tag stack = ItemStack.CODEC.encodeStart(ops, new ItemStack(item)).result().orElse(null);
					if (stack == null) return null;
					CompoundTag eq = new CompoundTag();
					eq.put(slot.getSerializedName(), stack);
					return eq;
				}
				return null;
			}
			case "active_effects" -> {
				if (!probe.is(LivingEntity.class)) return null;
				return MobEffectInstance.CODEC.listOf().encodeStart(ops, List.of(new MobEffectInstance(MobEffects.SPEED, 600, 1)))
					.result().orElse(null);
			}
			case "profile" -> {
				CompoundTag profile = new CompoundTag();
				profile.putString("name", "Notch");
				return profile;
			}
			default -> {
				return null;
			}
		}
	}

	/**
	 * True if {@code actual} holds everything in {@code expected}: numbers equal (with float tolerance), compounds
	 * contain every expected key, lists match element by element, other tags are equal.
	 */
	private static boolean covers(Tag actual, Tag expected) {
		if (actual == null) return false;
		if (expected instanceof NumericTag e && actual instanceof NumericTag a) {
			return Math.abs(e.doubleValue() - a.doubleValue()) < 1e-3;
		}
		if (expected instanceof CompoundTag e && actual instanceof CompoundTag a) {
			for (String k : e.keySet()) {
				if (!covers(a.get(k), e.get(k))) return false;
			}
			return true;
		}
		if (expected instanceof ListTag e && actual instanceof ListTag a) {
			if (e.size() > a.size()) return false;
			for (int i = 0; i < e.size(); i++) {
				if (!covers(a.get(i), e.get(i))) return false;
			}
			return true;
		}
		return expected.equals(actual);
	}
}
