package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import de.cubenation.itemstudio.entity.EntityEdit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Items an entity spawns with ({@code equipment}), arranged like a body: head on top, hands left and right of the
 * chest, body/saddle below. Mobs also get the drop chance per slot ({@code drop_chances}); armor stands get the slot
 * lock ({@code DisabledSlots}) per slot. Works on a copy of the entity data; Done hands it back.
 */
public class EquipmentScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final String[][] GRID = {
		{null, "head", null},
		{"mainhand", "chest", "offhand"},
		{"body", "legs", "saddle"},
		{null, "feet", null},
	};
	/** Default drop chance of mob equipment (Mob.DEFAULT_EQUIPMENT_DROP_CHANCE). */
	private static final float DEFAULT_DROP = 0.085f;

	private final Screen parent;
	private final EntityEdit edit;
	private final boolean armorStand;
	private final Consumer<CompoundTag> onDone;
	private String selected;

	private int panelX, panelY, panelW, panelH;
	private int gridX, gridY, tile, gap;
	private int formX, formY, formW, formH;
	private final List<String> usable = new ArrayList<>();

	public EquipmentScreen(Screen parent, EntityEdit source, boolean armorStand, Consumer<CompoundTag> onDone) {
		super(Component.literal("Equipment"));
		this.parent = parent;
		this.edit = new EntityEdit(source.data().copy(), source.probe(), source.registries());
		this.armorStand = armorStand;
		this.onDone = onDone;
		for (String[] row : GRID) {
			for (String id : row) {
				if (id != null && source.probe().canUseSlot(EquipmentSlot.byName(id))) usable.add(id);
			}
		}
		this.selected = usable.contains("mainhand") ? "mainhand" : usable.isEmpty() ? null : usable.getFirst();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;
		int right = panelX + panelW - 8;
		this.addRenderableWidget(new StyledButton(right - 62, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard the changes made here"));
		this.addRenderableWidget(new StyledButton(right - 62 - 68, panelY + 8, 62, 18, Component.literal("Done"), () -> {
			onDone.accept(edit.data());
			onClose();
		}, 0xFF22C55E).withTooltipText("Keep the equipment"));

		int bodyY = panelY + 34;
		int bodyH = panelY + panelH - 8 - bodyY;
		gap = 4;
		tile = Math.max(20, Math.min(34, (bodyH - 16 - gap * 3) / 4));
		int gridW = tile * 3 + gap * 2;
		gridX = panelX + 8 + 8;
		gridY = bodyY + 8;
		for (int r = 0; r < GRID.length; r++) {
			for (int c = 0; c < 3; c++) {
				String id = GRID[r][c];
				if (id == null || !usable.contains(id)) continue;
				StyledButton b = new StyledButton(gridX + c * (tile + gap), gridY + r * (tile + gap), tile, tile, Component.empty(), () -> {
					selected = id;
					this.init();
				}).setHighlighted(id.equals(selected));
				b.withTooltipText(SlotPickerScreen.label(id) + ": " + itemName(stackIn(id)));
				this.addRenderableWidget(b);
			}
		}

		formX = gridX + gridW + 16;
		formY = bodyY;
		formW = right - formX;
		formH = bodyH;
		if (selected != null) buildSlotForm();
	}

	private void buildSlotForm() {
		String slot = selected;
		FormBuilder form = new FormBuilder(this.font, this::addRenderableWidget, formX + 8, formY + 8, formW - 16);
		form.heading(SlotPickerScreen.label(slot));
		ItemStack current = stackIn(slot);
		List<RegistrySearchList.Entry> items = new ArrayList<>();
		items.add(RegistrySearchList.Entry.of("", "Empty"));
		items.addAll(Choices.items());
		form.dropdown("Item", "Item in this slot.", items, current.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(current.getItem()).toString(),
			itemName(current), false, e -> {
				Identifier id = Identifier.tryParse(e.id());
				setStack(slot, e.id().isEmpty() || id == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(id)));
				this.init();
			});
		int x = form.x();
		int w = form.width();
		int half = (w - 4) / 2;
		StyledButton inv = new StyledButton(x, form.y(), half, 18, Component.literal("From inventory…"), () ->
			InventoryPicker.open(picked -> {
				setStack(slot, picked.copy());
				this.init();
			}), 0xFF4ADE80).withTooltipText("Use an item from your inventory, with all its components");
		inv.active = InventoryPicker.available();
		this.addRenderableWidget(inv);
		StyledButton comps = new StyledButton(x + half + 4, form.y(), w - half - 4, 18, Component.literal("Components…"), () ->
			Minecraft.getInstance().gui.setScreen(new ItemComponentInspectorScreen(this, current.copy(), SlotPickerScreen.label(slot), edited -> {
				setStack(slot, edited);
				this.init();
			})), 0xFF38BDF8).withTooltipText("Open this item in a nested inspector: name, enchantments, trims, …");
		comps.active = !current.isEmpty();
		this.addRenderableWidget(comps);
		form.gap(22);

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

	private static String itemName(ItemStack stack) {
		return stack.isEmpty() ? "Empty" : stack.getHoverName().getString();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG_OUTER);
		graphics.outline(panelX, panelY, panelW, panelH, COL_BORDER);
		graphics.text(this.font, "Equipment", panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		int gridW = tile * 3 + gap * 2;
		graphics.fill(gridX - 8, formY, gridX + gridW + 8, formY + formH, COL_BG_PANE);
		graphics.outline(gridX - 8, formY, gridW + 16, formH, COL_BORDER);
		graphics.fill(formX, formY, formX + formW, formY + formH, COL_BG_PANE);
		graphics.outline(formX, formY, formW, formH, COL_BORDER);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		for (int r = 0; r < GRID.length; r++) {
			for (int c = 0; c < 3; c++) {
				String id = GRID[r][c];
				if (id == null || !usable.contains(id)) continue;
				int tx = gridX + c * (tile + gap);
				int ty = gridY + r * (tile + gap);
				ItemStack s = stackIn(id);
				if (!s.isEmpty()) {
					graphics.item(s, tx + (tile - 16) / 2, ty + (tile - 16) / 2);
				} else {
					String l = SlotPickerScreen.label(id);
					graphics.centeredText(this.font, FormBuilder.cut(this.font, l, tile - 2), tx + tile / 2, ty + (tile - 8) / 2, COL_MUTED);
				}
			}
		}
		if (usable.isEmpty()) {
			graphics.text(this.font, "This entity has no equipment slots.", formX + 8, formY + 8, COL_MUTED);
		}
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
