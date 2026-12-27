package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import de.cubenation.itemstudio.entity.EntityEdit;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NumericTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Items an entity spawns with ({@code equipment}) as inventory slots ({@link SlotBoard} controls): head on top,
 * hands left and right of the chest, body/saddle below; on small screens two rows. Mobs also get the drop chance per
 * slot ({@code drop_chances}); armor stands get the slot lock ({@code DisabledSlots}) per slot. Works on a copy of
 * the entity data; Done hands it back.
 */
public class EquipmentScreen extends SlotScreen {
	private static final String[][] BODY = {
		{null, "head", null},
		{"mainhand", "chest", "offhand"},
		{"body", "legs", "saddle"},
		{null, "feet", null},
	};
	private static final String[][] COMPACT = {
		{"head", "chest", "legs", "feet"},
		{"mainhand", "offhand", "body", "saddle"},
	};
	private static final List<String> ORDER = List.of("mainhand", "offhand", "head", "chest", "legs", "feet", "body", "saddle");
	/** Default drop chance of mob equipment (Mob.DEFAULT_EQUIPMENT_DROP_CHANCE). */
	private static final float DEFAULT_DROP = 0.085f;
	private static final int GAP = 2;

	private final EntityEdit edit;
	private final boolean armorStand;
	private final Consumer<CompoundTag> onDone;
	private final List<String> usable = new ArrayList<>();

	public EquipmentScreen(Screen parent, EntityEdit source, boolean armorStand, Consumer<CompoundTag> onDone) {
		super(parent, Component.literal("Equipment"));
		this.edit = new EntityEdit(source.data().copy(), source.probe(), source.registries());
		this.armorStand = armorStand;
		this.onDone = onDone;
		for (String id : ORDER) {
			if (source.probe().canUseSlot(EquipmentSlot.byName(id))) usable.add(id);
		}
		// a helmet goes on the head first, …
		board.quickKey(s -> s.get(DataComponents.EQUIPPABLE) instanceof Equippable e ? ORDER.indexOf(e.slot().getName()) : -1);
		board.select(usable.isEmpty() ? -1 : ORDER.indexOf(usable.getFirst()));
	}

	@Override
	protected String saveLabel() {
		return "Done";
	}

	@Override
	protected void save() {
		onDone.accept(edit.data());
	}

	@Override
	protected String subtitle() {
		int n = 0;
		for (String id : usable) {
			if (!stackIn(id).isEmpty()) n++;
		}
		return n + " / " + usable.size() + " slots filled";
	}

	@Override
	protected int wantedEditHeight() {
		return BODY.length * (SlotBoard.CELL + GAP) - GAP;
	}

	@Override
	protected void buildSlots() {
		int cell = SlotBoard.CELL + GAP;
		String[][] grid = editH >= BODY.length * cell - GAP ? BODY : COMPACT;
		int cols = grid[0].length;
		int gx = editX + (editW - (cols * cell - GAP)) / 2;
		int gy = editY + Math.max(0, (editH - (grid.length * cell - GAP)) / 2);
		for (int r = 0; r < grid.length; r++) {
			for (int c = 0; c < cols; c++) {
				String id = grid[r][c];
				if (id == null || !usable.contains(id)) continue;
				board.edit(ORDER.indexOf(id), gx + c * cell, gy + r * cell, () -> stackIn(id), s -> setStack(id, s))
					.icon(icon(id)).emptyTip(SlotPickerScreen.label(id) + ": empty");
			}
		}
	}

	private static Identifier icon(String slot) {
		return switch (slot) {
			case "head" -> SlotBoard.HELMET;
			case "chest" -> SlotBoard.CHESTPLATE;
			case "legs" -> SlotBoard.LEGGINGS;
			case "feet" -> SlotBoard.BOOTS;
			case "offhand" -> SlotBoard.SHIELD;
			case "mainhand" -> SlotBoard.SWORD;
			case "saddle" -> SlotBoard.SADDLE;
			default -> SlotBoard.HORSE_ARMOR;
		};
	}

	@Override
	protected void buildDetails(FormBuilder form) {
		if (usable.isEmpty()) {
			form.note("This entity has no equipment slots.");
			return;
		}
		int sel = board.selected();
		if (sel < 0 || sel >= ORDER.size() || !usable.contains(ORDER.get(sel))) {
			form.note("Click a slot to see it here.");
			return;
		}
		String slot = ORDER.get(sel);
		form.heading(SlotPickerScreen.label(slot));
		StackDetails.build(form, this, stackIn(slot), SlotPickerScreen.label(slot).toLowerCase(), 99, s -> setStack(slot, s), this::rebuild);
		if (edit.probe().is(Mob.class)) {
			String path = "drop_chances." + slot;
			double chance = edit.stored(path) instanceof NumericTag n ? n.doubleValue() : DEFAULT_DROP;
			form.number("Drop chance", "Chance (0–1) that the item drops when the mob dies. Above 1: always drops, without damage. "
				+ "Default " + DEFAULT_DROP + ".", chance, 0, 2, 0.05, false, v -> {
					if (Math.abs(v - DEFAULT_DROP) < 1e-6) edit.remove(path);
					else edit.put(path, FloatTag.valueOf((float) v));
				});
			List<RegistrySearchList.Entry> presets = List.of(RegistrySearchList.Entry.of("0", "Never drops"),
				RegistrySearchList.Entry.of("default", "Default (8.5 %)"), RegistrySearchList.Entry.of("1", "Always drops"),
				RegistrySearchList.Entry.of("2", "Always, undamaged"));
			form.dropdown("Preset", "Common drop chances.", presets, "", "Choose…", false, e -> {
				if (e.id().equals("default")) edit.remove(path);
				else edit.put(path, FloatTag.valueOf(Float.parseFloat(e.id())));
				this.init();
			});
		}
		if (armorStand) {
			int bit = filterBit(slot);
			int mask = edit.stored("DisabledSlots") instanceof NumericTag n ? n.intValue() : 0;
			boolean all = (mask & (1 << bit)) != 0;
			boolean noTake = (mask & (1 << (bit + 8))) != 0;
			boolean noPut = (mask & (1 << (bit + 16))) != 0;
			String state = all ? "locked" : noTake ? "keep" : noPut ? "noput" : "free";
			List<RegistrySearchList.Entry> opts = List.of(RegistrySearchList.Entry.of("free", "Free"),
				RegistrySearchList.Entry.of("locked", "Locked (no taking, no adding)"),
				RegistrySearchList.Entry.of("keep", "Can't take the item out"),
				RegistrySearchList.Entry.of("noput", "Can't put an item in"));
			String shown = opts.stream().filter(o -> o.id().equals(state)).findFirst().map(RegistrySearchList.Entry::displayName).orElse("Free");
			form.dropdown("Players", "What players may do with this slot of the armor stand.", opts, state, shown, false, e -> {
				int m = mask & ~((1 << bit) | (1 << (bit + 8)) | (1 << (bit + 16)));
				switch (e.id()) {
					case "locked" -> m |= 1 << bit;
					case "keep" -> m |= 1 << (bit + 8);
					case "noput" -> m |= 1 << (bit + 16);
					default -> { }
				}
				if (m == 0) edit.remove("DisabledSlots");
				else edit.put("DisabledSlots", IntTag.valueOf(m));
				this.init();
			});
		}
		if (!armorStand && edit.probe().is(Mob.class)) {
			form.gap(4);
			form.note("Slots left empty may still get random gear when the mob spawns.");
		}
	}

	/** Bit of the slot in the armor stand's DisabledSlots (ArmorStand: slot filter bits). */
	private static int filterBit(String slot) {
		return switch (slot) {
			case "feet" -> 1;
			case "legs" -> 2;
			case "chest" -> 3;
			case "head" -> 4;
			case "offhand" -> 5;
			default -> 0;
		};
	}

	private ItemStack stackIn(String slot) {
		if (!(edit.stored("equipment." + slot) instanceof CompoundTag c)) return ItemStack.EMPTY;
		return ItemStack.CODEC.parse(edit.registries().createSerializationContext(NbtOps.INSTANCE), c).result().orElse(ItemStack.EMPTY);
	}

	private void setStack(String slot, ItemStack stack) {
		String path = "equipment." + slot;
		if (stack.isEmpty()) {
			edit.remove(path);
			return;
		}
		ItemStack.CODEC.encodeStart(edit.registries().createSerializationContext(NbtOps.INSTANCE), stack).result()
			.ifPresent(tag -> edit.put(path, tag));
	}

}
