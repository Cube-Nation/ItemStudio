package de.cubenation.itemstudio.gametest;

import de.cubenation.itemstudio.ComponentCatalog;
import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.ui.ItemComponentInspectorScreen;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import de.cubenation.itemstudio.editor.RegistrySearchList;
import de.cubenation.itemstudio.ui.EntityDataStudioScreen;
import de.cubenation.itemstudio.ui.Several;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks the values components start with when they are added in the inspector: the game must accept every one. The report lists
 * them beside the values of the vanilla items, to see whether they still make sense.
 *
 * <p>Report: {@code build/run/clientGameTest/component-defaults-report.txt}. Run alone with {@code -Pshots=defaults}.
 */
final class DefaultsTest {
	private DefaultsTest() {
	}

	static void run(ClientGameTestContext context) {
		checkSeveral();
		context.runOnClient(DefaultsTest::checkSounds);
		context.runOnClient(DefaultsTest::checkPresets);
		context.runOnClient(DefaultsTest::checkValues);
		// adds every component in the inspector and draws its editor
		int added = 0, unset = 0;
		for (Item item : List.of(Items.STONE, Items.IRON_CHESTPLATE, Items.CAT_SPAWN_EGG, Items.SHIELD)) {
			for (ComponentCatalog.Entry entry : ComponentCatalog.search("")) {
				if (item != Items.STONE && !entry.shortId().matches("trim|cat/.*|base_color|entity_data|damage_resistant|repairable")) continue;
				boolean changed = context.computeOnClient(mc -> {
					ItemStack stack = new ItemStack(item);
					var screen = new ItemComponentInspectorScreen(null, stack, "test", s -> { });
					mc.gui.setScreen(screen);
					try {
						var add = ItemComponentInspectorScreen.class.getDeclaredMethod("addComponentFromCatalog", ComponentCatalog.Entry.class);
						add.setAccessible(true);
						add.invoke(screen, entry);
						var working = ItemComponentInspectorScreen.class.getDeclaredField("workingStack");
						working.setAccessible(true);
						return !((ItemStack) working.get(screen)).getComponentsPatch().isEmpty();
					} catch (ReflectiveOperationException e) {
						throw new AssertionError(entry.shortId() + " on " + item, e);
					}
				});
				context.waitTicks(1);
				if (changed) added++;
				else {
					unset++;
					System.out.println("[defaults-test] " + item + ": " + entry.shortId() + " starts without a value");
				}
			}
		}
		context.runOnClient(mc -> mc.gui.setScreen(null));
		System.out.println("[defaults-test] " + added + " added with a value, " + unset + " without");
	}

	/** The presets of compostable and the fuels are written in the code: compare them with those of the game. */
	private static void checkPresets(Minecraft mc) {
		var known = new java.util.TreeSet<String>();
		try {
			var field = Class.forName("de.cubenation.itemstudio.editor.NewComponentModules").getDeclaredField("PRESETS");
			field.setAccessible(true);
			for (Object preset : (List<?>) field.get(null)) {
				var id = preset.getClass().getDeclaredMethod("id");
				id.setAccessible(true);
				known.add((String) id.invoke(preset));
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
		var real = new java.util.TreeSet<String>();
		var registries = mc.getSingleplayerServer().reloadableRegistries().lookup();
		registries.lookupOrThrow(net.minecraft.core.registries.Registries.CONTEXT_INT_PROVIDER).listElementIds().forEach(k -> real.add(k.identifier().getPath()));
		registries.lookupOrThrow(net.minecraft.core.registries.Registries.CONTEXT_FLOAT_PROVIDER).listElementIds().forEach(k -> real.add(k.identifier().getPath()));
		// only used by other presets
		real.removeIf(id -> id.endsWith("_reduction_factor"));
		if (!known.equals(real)) throw new AssertionError("presets differ from the game: " + known + " / " + real);
		System.out.println("[defaults-test] " + known.size() + " presets passed");
	}

	/** Sounds with a range and of resource packs: accepted by the game, unchanged after reading them again, kept by the Sound Studio. */
	private static void checkSounds(Minecraft mc) {
		for (String id : List.of("minecraft:entity.cat.ambient", "minecraft:entity.cat.ambient@8", "minecraft:entity.cat.ambient@2.5", "mypack:own", "mypack:own@40")) {
			String snbt = "{sound:" + de.cubenation.itemstudio.ui.Sounds.tag(id) + "}";
			var value = de.cubenation.itemstudio.ComponentCodecHelper.decodeFromSnbt(net.minecraft.core.component.DataComponents.CONSUMABLE, snbt, mc.level.registryAccess())
				.getOrThrow(e -> new AssertionError(id + ": " + e));
			String read = de.cubenation.itemstudio.ui.Choices.id(((net.minecraft.world.item.component.Consumable) value).sound());
			if (!read.equals(id)) throw new AssertionError("sound " + id + " became " + read);
			String[] picked = {null};
			de.cubenation.itemstudio.ui.PickerScreen.open("Sound", null, de.cubenation.itemstudio.ui.Sounds.ranged(null, null), id, true, e -> picked[0] = e.id());
			for (var child : List.copyOf(mc.gui.screen().children())) {
				if (child instanceof de.cubenation.itemstudio.ui.StyledButton b && b.getMessage().getString().equals("Use sound")) b.onPress(null);
			}
			if (!id.equals(picked[0])) throw new AssertionError("Sound Studio made " + picked[0] + " of " + id);
			mc.gui.setScreen(null);
		}
		System.out.println("[defaults-test] sounds with range passed");
	}

	/** Choosing several options: settings of old elements stay, unmarked ones go, elements that aren't options are never lost. */
	private static void checkSeveral() {
		var merged = Several.merge(List.of("a=1", "b=2", "custom"), s -> s.contains("=") ? s.substring(0, 1) : "", new java.util.LinkedHashSet<>(List.of("a", "c", "x")),
			id -> id.equals("x") ? null : id + "=new");
		if (!merged.equals(List.of("a=1", "custom", "c=new"))) throw new AssertionError("Several.merge: " + merged);
		var options = List.of(RegistrySearchList.Entry.of("a", "A"), RegistrySearchList.Entry.of("b", "B"), RegistrySearchList.Entry.of("#t", "T"));
		List<String> applied = new ArrayList<>();
		Several several = new Several(options, List.of("a"), id -> id.equals("typed"), applied::addAll);
		several.toggle("b");
		several.type("typed");
		several.type("wrong");
		several.apply();
		if (!applied.equals(List.of("a", "b", "typed"))) throw new AssertionError("several: " + applied);
		several.toggle("#t");
		if (several.has("a") || !several.has("#t")) throw new AssertionError("a tag must replace single entries");
		several.toggle("a");
		if (several.has("#t")) throw new AssertionError("a single entry must replace the tag");
	}

	private static void checkValues(Minecraft mc) {
		// what counts as a mob is read from the attributes, compare it with the real entities
		int mobs = 0;
		for (var type : BuiltInRegistries.ENTITY_TYPE) {
			var entity = type.create(mc.level, net.minecraft.world.entity.EntitySpawnReason.LOAD);
			if (entity == null) continue;
			if (entity instanceof net.minecraft.world.entity.Mob != EntityDataStudioScreen.isMob(type)) throw new AssertionError("isMob is wrong for " + type);
			if (entity instanceof net.minecraft.world.entity.LivingEntity != EntityDataStudioScreen.isLiving(type)) throw new AssertionError("isLiving is wrong for " + type);
			if (EntityDataStudioScreen.isMob(type)) mobs++;
		}
		System.out.println("[defaults-test] " + mobs + " mobs");
		System.out.println("[defaults-test] mob tags: " + EntityDataStudioScreen.entityTags(de.cubenation.itemstudio.ui.Choices.tags(mc.level.registryAccess(),
			net.minecraft.core.registries.Registries.ENTITY_TYPE), EntityDataStudioScreen::isMob).stream().map(RegistrySearchList.Entry::id).toList());
		HolderLookup.Provider registries = mc.level.registryAccess();
		List<String> problems = new ArrayList<>();
		StringBuilder report = new StringBuilder();
		for (ComponentCatalog.Entry entry : ComponentCatalog.search("")) {
			DataComponentType<?> type = entry.type();
			var start = ComponentCodecHelper.decodeFromSnbt(type, entry.defaultSnbt(), registries);
			if (start.result().isEmpty()) problems.add(entry.shortId() + ": " + entry.defaultSnbt() + " " + start.error().map(e -> e.message()).orElse(""));
			Map<String, List<String>> values = new LinkedHashMap<>();
			for (Item item : BuiltInRegistries.ITEM) {
				Object value = new ItemStack(item).get(type);
				if (value == null) continue;
				values.computeIfAbsent(ComponentCodecHelper.encodeToSnbt(type, value, registries).replaceAll("\\s+", " "), k -> new ArrayList<>())
					.add(BuiltInRegistries.ITEM.getKey(item).getPath());
			}
			report.append(entry.shortId()).append("  starts with ").append(entry.defaultSnbt()).append('\n');
			var empty = ComponentCodecHelper.decodeFromSnbt(type, "{}", registries).result();
			empty.ifPresent(v -> report.append("    {} means ").append(v).append('\n'));
			values.entrySet().stream().sorted((a, b) -> b.getValue().size() - a.getValue().size()).limit(12).forEach(e -> report.append("    ")
				.append(e.getValue().size()).append("× ").append(e.getKey()).append("  (").append(String.join(", ", e.getValue().subList(0, Math.min(3, e.getValue().size())))).append(")\n"));
		}
		try {
			Files.writeString(mc.gameDirectory.toPath().resolve("component-defaults-report.txt"), report);
		} catch (java.io.IOException e) {
			problems.add("report not written: " + e);
		}
		problems.forEach(p -> System.out.println("[defaults-test] FAIL " + p));
		if (!problems.isEmpty()) throw new AssertionError(problems.size() + " component(s) start with a value the game refuses");
		System.out.println("[defaults-test] all start values accepted");
	}
}
