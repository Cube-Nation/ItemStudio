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
			Path file = context.computeOnClient(mc -> mc.gameDirectory.toPath().resolve("entity-fields-report.txt"));
			try {
				Files.writeString(file, report.text());
			} catch (Exception e) {
				System.out.println("[fields-test] could not write report: " + e);
			}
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
		return report;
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
		for (Item item : BuiltInRegistries.ITEM) {
			ItemStack stack = new ItemStack(item);
			String id = BuiltInRegistries.ITEM.getKey(item).toString();
			if (EntityFields.placesEntityItself(stack) && EntityFields.impliedType(stack) == null) {
				report.problems.add(id + ": places an entity, but no entity type is known for it");
			}
			if (item instanceof MobBucketItem && EntityFields.bucketType(stack) == null) {
				report.problems.add(id + ": mob bucket without a known mob");
			}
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

	/** Samples for custom fields whose stored format is fixed; others are reported as not checked. */
	private static Tag customSample(String key, EntityProbe probe, HolderLookup.Provider registries) {
		var ops = registries.createSerializationContext(NbtOps.INSTANCE);
		switch (key) {
			case "Tags" -> {
				ListTag tags = new ListTag();
				tags.add(StringTag.valueOf("itemstudio_test"));
				return tags;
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
			case "DisplayState" -> {
				return net.minecraft.world.level.block.state.BlockState.CODEC.encodeStart(NbtOps.INSTANCE,
					net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()).result().orElse(null);
			}
			case "Item" -> {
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
