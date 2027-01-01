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
 * slot ({@code drop_chances}), with presets for one or all slots; armor stands get the slot lock
 * ({@code DisabledSlots}) for one or all slots. Works on a copy of the entity data; Done hands it back.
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
	/** The hands can't be used while the armor stand has no arms, but they are locked together with the rest. */
	private static final List<String> STAND_SLOTS = List.of("mainhand", "offhand", "head", "chest", "legs", "feet");
	private static final int GAP = 2;

	private final EntityEdit edit;
	private final boolean armorStand;
	private final Consumer<CompoundTag> onDone;
	private final List<String> usable = new ArrayList<>();
	/** Drop preset for all slots; its text follows the number typed for one slot. */
	private StyledButton allPresets;

	public EquipmentScreen(Screen parent, EntityEdit source, boolean armorStand, Consumer<CompoundTag> onDone) {
		super(parent, Component.literal("Equipment"));
		this.edit = source.with(source.data().copy());
		this.armorStand = armorStand;
		this.onDone = onDone;
		for (String id : ORDER) {
			if (source.probe().canUseSlot(EquipmentSlot.byName(id))) usable.add(id);
		}
		// a helmet goes on the head first, …
		board.quickKey(s -> s.get(DataComponents.EQUIPPABLE) instanceof Equippable e ? ORDER.indexOf(e.slot().getName()) : -1);
		board.selectFirst();
		board.select(usable.isEmpty() ? -1 : ORDER.indexOf(usable.getFirst()));
	}

	@Override
	protected String help() {
		return SlotBoard.controls().replace("Click: Pick up, put down or swap\n", "Click: Select the slot, or put down or swap\nClick: Pick up from the selected slot\n");
	}

	@Override
	protected String saveLabel() {
		return "Done";
	}

	@Override
	protected Object result() {
		return edit.data().copy();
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
		int gridW = cols * cell - GAP;
		int gx = editX + (editW - gridW) / 2;
		allPresets = null;
		boolean mob = edit.probe().is(Mob.class);
		if ((mob || armorStand) && !usable.isEmpty()) {
			// right of the slots; where that is too narrow the slots move to the left
			int w = Math.min(130, editW - gridW - 12);
			gx = Math.min(gx, editX + editW - w - 12 - gridW);
			int space = editX + editW - gx - gridW;
			FormBuilder form = new FormBuilder(this.font, this::addRenderableWidget, gx + gridW + (space - w + 12) / 2, editY + Math.max(0, (editH - 31) / 2), w);
			if (armorStand) lockDropdown(form, "Lock of All Slots", "What players may do with every slot of the armor stand, also with empty ones.", usable, STAND_SLOTS);
			else allPresets = dropPreset(form, "Drops of All Slots", "Sets the drop chance of every slot, also of empty ones. \"Always, undamaged\" is what "
				+ "the game does with items a mob picked up.", usable);
		}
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
		buildSlotDetails(form);
		if (edit.probe().is(Mob.class)) {
			form.gap(4);
			form.note("Slots left empty may still get random gear when the mob spawns.");
		}
	}

	private void buildSlotDetails(FormBuilder form) {
		int sel = board.selected();
		if (sel < 0 || sel >= ORDER.size() || !usable.contains(ORDER.get(sel))) {
			form.note("Click a slot to see it here.");
			return;
		}
		String slot = ORDER.get(sel);
		form.heading(SlotPickerScreen.label(slot));
		StackDetails.build(form, this, stackIn(slot), SlotPickerScreen.label(slot).toLowerCase(), 99, s -> setStack(slot, s), this::rebuild);
		if (edit.probe().is(Mob.class)) {
			StyledButton[] presets = new StyledButton[1];
			form.number("Drop chance", "Chance (0–1) that the item drops when the mob dies. Above 1: always drops, without damage. "
				+ "Default " + DEFAULT_DROP + ".", dropChance(slot), 0, 2, 0.05, false, v -> {
					setDropChance(slot, (float) v);
					if (presets[0] != null) presets[0].setMessage(Component.literal(presetName(List.of(slot))));
					if (allPresets != null) allPresets.setMessage(Component.literal(presetName(usable)));
				});
			presets[0] = dropPreset(form, "Drop Preset", "Common drop chances for this slot.", List.of(slot));
		}
		if (armorStand) {
			lockDropdown(form, "Slot Lock", "What players may do with this slot of the armor stand.", List.of(slot), List.of(slot));
		}
	}

	private static List<RegistrySearchList.Entry> locks() {
		return List.of(RegistrySearchList.Entry.of("free", "Free"), RegistrySearchList.Entry.of("locked", "Locked"),
			RegistrySearchList.Entry.of("keep", "No taking out"), RegistrySearchList.Entry.of("noput", "No putting in"));
	}

	/** Dropdown that locks the slots {@code all}; it shows the lock the {@code shown} ones have now, "Mixed" if they differ. */
	private void lockDropdown(FormBuilder form, String label, String tooltip, List<String> shown, List<String> all) {
		String now = lock(shown.getFirst());
		if (shown.stream().anyMatch(s -> !lock(s).equals(now))) {
			form.dropdown(label, tooltip, locks(), "", "Mixed", false, e -> setLock(all, e.id()));
		} else {
			form.dropdown(label, tooltip, locks(), now, SetupKit.label(locks(), now), false, e -> setLock(all, e.id()));
		}
	}

	private int lockMask() {
		return edit.stored("DisabledSlots") instanceof NumericTag n ? n.intValue() : 0;
	}

	private String lock(String slot) {
		int bits = lockMask() >> filterBit(slot);
		boolean noTake = (bits & 1 << 8) != 0, noPut = (bits & 1 << 16) != 0;
		// neither taking nor adding is the same as the lock of its own
		return (bits & 1) != 0 || noTake && noPut ? "locked" : noTake ? "keep" : noPut ? "noput" : "free";
	}

	private void setLock(List<String> slots, String lock) {
		int mask = lockMask();
		for (String slot : slots) {
			int bit = filterBit(slot);
			mask &= ~((1 << bit) | (1 << (bit + 8)) | (1 << (bit + 16)));
			switch (lock) {
				case "locked" -> mask |= 1 << bit;
				case "keep" -> mask |= 1 << (bit + 8);
				case "noput" -> mask |= 1 << (bit + 16);
				default -> { }
			}
		}
		if (mask == 0) edit.remove("DisabledSlots");
		else edit.put("DisabledSlots", IntTag.valueOf(mask));
		this.init();
	}

	private static List<RegistrySearchList.Entry> dropPresets() {
		return List.of(RegistrySearchList.Entry.of("0", "Never drops"),
			RegistrySearchList.Entry.of("" + DEFAULT_DROP, "Default (8.5 %)"), RegistrySearchList.Entry.of("1", "Always drops"),
			RegistrySearchList.Entry.of("2", "Always, undamaged"));
	}

	/** Dropdown that sets the drop chance of the slots; it shows the preset they have now, the mouse wheel steps through them. */
	private StyledButton dropPreset(FormBuilder form, String label, String tooltip, List<String> slots) {
		List<RegistrySearchList.Entry> presets = dropPresets();
		int current = presetIndex(slots);
		Consumer<RegistrySearchList.Entry> pick = e -> {
			for (String slot : slots) setDropChance(slot, Float.parseFloat(e.id()));
			this.init();
		};
		return form.dropdown(label, tooltip, presets, current < 0 ? "" : presets.get(current).id(), presetName(slots), false, pick)
			.onWheel(dir -> {
				// asks again: a chance typed in the number field changes the preset without rebuilding the screen.
				// Custom and mixed chances have no neighbour, the wheel leaves them alone.
				int now = presetIndex(slots);
				int next = now + dir;
				if (now >= 0 && next >= 0 && next < presets.size()) pick.accept(presets.get(next));
			});
	}

	/** Position of the preset all these slots have; -1 = another chance, -2 = they differ. */
	private int presetIndex(List<String> slots) {
		float chance = dropChance(slots.getFirst());
		for (String slot : slots) {
			if (Math.abs(dropChance(slot) - chance) > 1e-6) return -2;
		}
		List<RegistrySearchList.Entry> presets = dropPresets();
		for (int i = 0; i < presets.size(); i++) {
			if (Math.abs(Float.parseFloat(presets.get(i).id()) - chance) < 1e-6) return i;
		}
		return -1;
	}

	private String presetName(List<String> slots) {
		int i = presetIndex(slots);
		return i >= 0 ? dropPresets().get(i).displayName() : i == -1 ? "Custom" : "Mixed";
	}

	private float dropChance(String slot) {
		return edit.stored("drop_chances." + slot) instanceof NumericTag n ? n.floatValue() : DEFAULT_DROP;
	}

	private void setDropChance(String slot, float chance) {
		String path = "drop_chances." + slot;
		if (Math.abs(chance - DEFAULT_DROP) < 1e-6) edit.remove(path);
		else edit.put(path, FloatTag.valueOf(chance));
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
