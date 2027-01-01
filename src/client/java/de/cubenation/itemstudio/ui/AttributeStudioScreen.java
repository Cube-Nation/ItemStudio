package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.component.ItemAttributeModifiers;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Full-screen studio for the {@code attribute_modifiers} component.
 * <p>
 * Left: list of modifiers (click a row to select it, × to remove it) with add / move / duplicate controls.
 * Right: labelled editor for every field of the selected entry: attribute, modifier id, amount, operation,
 * slot group and tooltip display (default / hidden / custom text).
 */
public class AttributeStudioScreen extends StudioScreen {
	private static final int ROW_H = 24;

	private final Consumer<ItemAttributeModifiers> onSave;
	private final List<ItemAttributeModifiers.Entry> entries;

	private int selected;
	/** Text currently typed in the modifier-id box; may be invalid (then the entry keeps its last valid id). */
	private String idDraft = null;
	private int idDraftFor = -1;

	private final Column details = new Column();
	private final RowList list = addList(new ModifierList());

	/** Item used for the tooltip preview in Text Studio (null = no item preview). */
	private net.minecraft.world.item.ItemStack previewBase;

	public AttributeStudioScreen withPreviewBase(net.minecraft.world.item.ItemStack stack) {
		this.previewBase = stack == null ? null : stack.copy();
		return this;
	}

	public AttributeStudioScreen(Screen parent, ItemAttributeModifiers initial, Consumer<ItemAttributeModifiers> onSave) {
		super(parent, Component.literal("Attribute Modifiers Studio"));
		this.onSave = onSave;
		this.entries = new ArrayList<>(initial != null ? initial.modifiers() : List.of());
		this.selected = entries.isEmpty() ? -1 : 0;
	}

	// ---------------------------------------------------------------- option lists

	private static List<Holder<Attribute>> allAttributes() {
		List<Holder<Attribute>> list = new ArrayList<>(List.of(
			Attributes.ATTACK_DAMAGE, Attributes.ATTACK_SPEED, Attributes.MAX_HEALTH,
			Attributes.MOVEMENT_SPEED, Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS,
			Attributes.KNOCKBACK_RESISTANCE, Attributes.SCALE,
			Attributes.BLOCK_INTERACTION_RANGE, Attributes.ENTITY_INTERACTION_RANGE,
			Attributes.GRAVITY, Attributes.JUMP_STRENGTH
		));
		List<Holder<Attribute>> rest = new ArrayList<>();
		for (Identifier id : BuiltInRegistries.ATTRIBUTE.keySet()) {
			BuiltInRegistries.ATTRIBUTE.get(id).ifPresent(h -> {
				if (!list.contains(h)) rest.add(h);
			});
		}
		rest.sort((a, b) -> attrName(a).compareToIgnoreCase(attrName(b)));
		list.addAll(rest);
		return list;
	}

	private static List<RegistrySearchList.Entry> attributeEntries() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (Holder<Attribute> h : allAttributes()) {
			out.add(RegistrySearchList.Entry.of(Choices.id(h), attrName(h) + "  (" + Choices.shortId(h) + ")"));
		}
		return out;
	}

	public static String attrName(Holder<Attribute> h) {
		return Component.translatable(h.value().getDescriptionId()).getString();
	}

	private static Holder<Attribute> attributeHolder(String id) {
		Identifier rl = Identifier.tryParse(id);
		return rl == null ? null : BuiltInRegistries.ATTRIBUTE.get(rl).map(r -> (Holder<Attribute>) r).orElse(null);
	}

	private static String opLabel(AttributeModifier.Operation op) {
		return switch (op) {
			case ADD_VALUE -> "Add (+ amount)";
			case ADD_MULTIPLIED_BASE -> "+% of base value";
			case ADD_MULTIPLIED_TOTAL -> "×% of total value";
		};
	}

	private static List<RegistrySearchList.Entry> operationEntries() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		out.add(RegistrySearchList.Entry.of("add_value", "Add (+ amount) — amount is added directly: 2 → +2"));
		out.add(RegistrySearchList.Entry.of("add_multiplied_base", "+% of base value — base × amount is added: 0.5 → +50% of base"));
		out.add(RegistrySearchList.Entry.of("add_multiplied_total", "×% of total value — final value × (1 + amount): 0.5 → ×1.5"));
		return out;
	}

	private static String displayLabel(ItemAttributeModifiers.Display.Type t) {
		return switch (t) {
			case DEFAULT -> "Default tooltip line";
			case HIDDEN -> "Hidden (no tooltip line)";
			case OVERRIDE -> "Custom text";
		};
	}

	private static List<RegistrySearchList.Entry> displayEntries() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		out.add(RegistrySearchList.Entry.of("default", "Default tooltip line — vanilla text like \"+2 Attack Damage\""));
		out.add(RegistrySearchList.Entry.of("hidden", "Hidden — the modifier still works but shows no tooltip line"));
		out.add(RegistrySearchList.Entry.of("override", "Custom text — replace the tooltip line with your own text"));
		return out;
	}

	// ---------------------------------------------------------------- model helpers

	private boolean hasSelection() {
		return selected >= 0 && selected < entries.size();
	}

	private ItemAttributeModifiers.Entry cur() {
		return entries.get(selected);
	}

	private static ItemAttributeModifiers.Entry entry(Holder<Attribute> attr, AttributeModifier mod, EquipmentSlotGroup slot, ItemAttributeModifiers.Display display) {
		return new ItemAttributeModifiers.Entry(attr, mod, slot, display);
	}

	private void update(UnaryOperator<ItemAttributeModifiers.Entry> op) {
		if (hasSelection()) {
			entries.set(selected, op.apply(cur()));
		}
	}

	private static String autoBase(Holder<Attribute> attr, EquipmentSlotGroup slot) {
		String path = attr.unwrapKey().map(k -> k.identifier().getPath()).orElse("attribute");
		return (path + "_" + slot.getSerializedName()).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_./-]", "_");
	}

	/** True if the id looks like one this studio generated for the given attribute + slot. */
	private static boolean isAutoId(Identifier id, Holder<Attribute> attr, EquipmentSlotGroup slot) {
		String ns = id.getNamespace();
		if (!ns.equals("itemstudio") && !ns.equals("cnstudio") && !ns.equals("cnedit")) return false; // the last two: ids from before the renames
		String base = autoBase(attr, slot);
		return id.getPath().equals(base) || id.getPath().matches(java.util.regex.Pattern.quote(base) + "_\\d+");
	}

	private Identifier uniqueId(Holder<Attribute> attr, EquipmentSlotGroup slot, int ignoreIdx) {
		String base = autoBase(attr, slot);
		for (int suffix = 0; ; suffix++) {
			Identifier cand = Identifier.fromNamespaceAndPath("itemstudio", suffix == 0 ? base : base + "_" + suffix);
			boolean taken = false;
			for (int i = 0; i < entries.size(); i++) {
				if (i != ignoreIdx && entries.get(i).modifier().id().equals(cand)) {
					taken = true;
					break;
				}
			}
			if (!taken) return cand;
		}
	}

	/** Changes attribute and/or slot; regenerates the id if it was auto-generated for the old combination. */
	private void changeAttrOrSlot(Holder<Attribute> attr, EquipmentSlotGroup slot) {
		if (!hasSelection()) return;
		ItemAttributeModifiers.Entry e = cur();
		AttributeModifier m = e.modifier();
		Identifier id = m.id();
		if (isAutoId(id, e.attribute(), e.slot())) {
			id = uniqueId(attr, slot, selected);
			idDraft = null;
		}
		entries.set(selected, entry(attr, new AttributeModifier(id, m.amount(), m.operation()), slot, e.display()));
	}

	/** The slot picker's result: this entry takes the first slot group, every further group becomes a copy right after it. */
	private void applySlots(java.util.Set<String> slots) {
		if (!hasSelection()) return;
		List<String> groups = SlotPickerScreen.groups(slots);
		if (groups.isEmpty()) return;
		EquipmentSlotGroup first = Choices.findEnum(EquipmentSlotGroup.values(), groups.getFirst(), null);
		if (first != null) changeAttrOrSlot(cur().attribute(), first);
		int insertAt = selected + 1;
		for (int i = 1; i < groups.size(); i++) {
			EquipmentSlotGroup g = Choices.findEnum(EquipmentSlotGroup.values(), groups.get(i), null);
			if (g == null) continue;
			ItemAttributeModifiers.Entry e = cur();
			AttributeModifier m = e.modifier();
			entries.add(insertAt++, entry(e.attribute(), new AttributeModifier(uniqueId(e.attribute(), g, -1), m.amount(), m.operation()), g, e.display()));
		}
	}

	private int duplicateIdIndex() {
		if (!hasSelection()) return -1;
		ItemAttributeModifiers.Entry e = cur();
		for (int i = 0; i < entries.size(); i++) {
			if (i == selected) continue;
			ItemAttributeModifiers.Entry o = entries.get(i);
			if (o.modifier().id().equals(e.modifier().id()) && Choices.id(o.attribute()).equals(Choices.id(e.attribute()))) {
				return i;
			}
		}
		return -1;
	}

	// ---------------------------------------------------------------- layout

	@Override
	protected ItemAttributeModifiers result() {
		return new ItemAttributeModifiers(List.copyOf(entries));
	}

	@Override
	protected void init() {
		this.clearWidgets();
		if (idDraftFor != selected) {
			idDraft = null;
			idDraftFor = selected;
		}
		layoutPanel();
		splitColumns(share(0.38, 170, 270));
		addSaveAndCancel("Write all modifiers back to the item", () -> {
			if (onSave != null) {
				onSave.accept(result());
			}
			close();
		});

		buildLeftPane();
		details.build(rightX, rightY, rightW, rightH, selected, this::buildDetails);
	}

	private void buildLeftPane() {
		int x = leftX + 8;
		int w = leftW - 16;
		this.addRenderableWidget(new TextLabel(x, leftY + 6, w, 12, Component.literal("Modifiers (" + entries.size() + ")"), COL_HEADING));
		int listY = leftY + 22;
		int listH = Math.max(ROW_H * 2, leftY + leftH - listY - 52);
		list.place(x, listY, w, listH);

		int by = listY + listH + 6;
		this.addRenderableWidget(new StyledButton(x, by, w, 18, Component.literal("+ Add modifier"), () -> {
			Holder<Attribute> attr = Attributes.ATTACK_DAMAGE;
			EquipmentSlotGroup slot = EquipmentSlotGroup.MAINHAND;
			entries.add(entry(attr, new AttributeModifier(uniqueId(attr, slot, -1), 1.0, AttributeModifier.Operation.ADD_VALUE),
				slot, ItemAttributeModifiers.Display.attributeModifiers()));
			selected = entries.size() - 1;
			list.scrollToEnd();
			this.init();
		}, COL_GREEN).withTooltipText("Add a new modifier (+1 Attack Damage in the main hand) and select it for editing"));

		addMoveButtons(this::addRenderableWidget, x, by + 22, w, selected, entries.size(), this::move, () -> {
			if (!hasSelection()) return;
			ItemAttributeModifiers.Entry e = cur();
			AttributeModifier m = e.modifier();
			Identifier id = uniqueId(e.attribute(), e.slot(), -1);
			entries.add(selected + 1, entry(e.attribute(), new AttributeModifier(id, m.amount(), m.operation()), e.slot(), e.display()));
			selected++;
			this.init();
		}, "Move the selected modifier up (only affects tooltip order)", "Move the selected modifier down",
			"Copy the selected modifier (gets a new unique id) — e.g. to add the same bonus for another slot");
	}

	private void move(int delta) {
		selected = moveEntry(entries, selected, delta);
		idDraftFor = selected;
		this.init();
	}

	private int buildDetails(java.util.function.Consumer<net.minecraft.client.gui.components.AbstractWidget> add, int scroll) {
		if (!hasSelection()) return rightY;
		int x = rightX + 8;
		int w = rightW - 16;
		ItemAttributeModifiers.Entry e = cur();
		FormBuilder form = new FormBuilder(this.font, add, x, rightY + 8 - scroll, w, Math.min(110, w * 2 / 5));
		form.heading("Modifier #" + (selected + 1));

		// Attribute
		form.dropdown("Attribute", "Which attribute this modifier changes.", attributeEntries(), Choices.id(e.attribute()),
			attrName(e.attribute()), false, pick -> {
				Holder<Attribute> h = attributeHolder(pick.id());
				if (h != null && hasSelection()) changeAttrOrSlot(h, cur().slot());
			});
		form.dynamicNote(() -> hasSelection() ? Component.literal(attributeInfo(cur().attribute())) : null);

		// Modifier id (text + inline validation + auto button)
		int autoW = 46;
		EditBox idBox = form.text("Modifier ID", "Unique id (namespace:path) of this modifier. Two modifiers with the same id on the same "
				+ "attribute replace each other. Changing attribute/slot regenerates an auto-generated id.",
			idDraft != null ? idDraft : e.modifier().id().toString(), "namespace:path", 256, t -> {
				idDraft = t;
				idDraftFor = selected;
				Identifier id = Identifier.tryParse(t.trim());
				if (id != null && !t.isBlank()) {
					update(en -> entry(en.attribute(), new AttributeModifier(id, en.modifier().amount(), en.modifier().operation()), en.slot(), en.display()));
				}
			});
		idBox.setWidth(Math.max(40, idBox.getWidth() - autoW - 4));
		add.accept(new StyledButton(idBox.getX() + idBox.getWidth() + 4, idBox.getY(), autoW, 18, Component.literal("↻ Auto"), () -> {
			if (!hasSelection()) return;
			Identifier id = uniqueId(cur().attribute(), cur().slot(), selected);
			update(en -> entry(en.attribute(), new AttributeModifier(id, en.modifier().amount(), en.modifier().operation()), en.slot(), en.display()));
			idDraft = null;
			this.init();
		}).withTooltipText("Generate a unique id from attribute + slot (itemstudio:<attribute>_<slot>)"));
		form.dynamicNote(this::idStatus);
		Identifier baseId = baseIdFor(e.attribute());
		if (baseId != null && !baseId.equals(e.modifier().id())) {
			form.button("Use the vanilla base id", "Weapon look: with " + baseId + " the tooltip merges this modifier into the green "
				+ "\"x Attack ...\" line like a vanilla weapon (the player's base value is added to the amount) instead of a separate blue \"+x\" line.",
				0xFF38BDF8, () -> {
					update(en -> entry(en.attribute(), new AttributeModifier(baseId, en.modifier().amount(), en.modifier().operation()), en.slot(), en.display()));
					idDraft = null;
					this.init();
				});
		} else if (baseId != null) {
			form.note("Vanilla base id: the tooltip adds the player's base value to the amount and shows one total line.");
		}

		// Amount
		form.number("Amount", "Modifier value. For the two % operations the value is a fraction: 0.5 = 50%, -0.25 = -25%.",
			e.modifier().amount(), -1_000_000, 1_000_000, 0.5, false,
			v -> update(en -> entry(en.attribute(), new AttributeModifier(en.modifier().id(), v, en.modifier().operation()), en.slot(), en.display())));

		// Operation
		form.dropdown("Operation", "How the amount is combined with the attribute value.\n"
				+ "Add: +amount\n+% of base: + base × amount\n×% of total: total × (1 + amount)\n"
				+ "Order in-game: all Add, then all +% of base, then all ×% of total.",
			operationEntries(), e.modifier().operation().getSerializedName(), opLabel(e.modifier().operation()), false, pick -> {
				AttributeModifier.Operation op = Choices.findEnum(AttributeModifier.Operation.values(), pick.id(), null);
				if (op != null) update(en -> entry(en.attribute(), new AttributeModifier(en.modifier().id(), en.modifier().amount(), op), en.slot(), en.display()));
			});
		form.dynamicNote(() -> hasSelection() ? Component.literal("→ " + effectText(cur())) : null);

		// Slot
		form.slotPicker("Slot", "Equipment slot(s) the item must be in for the modifier to apply. Picking several slots adds a copy "
				+ "of this modifier for each group (both hands = one entry, all armor = one entry).",
			SlotPickerScreen.expand(e.slot().getSerializedName()), true, null, this::applySlots);

		// Display
		ItemAttributeModifiers.Display.Type dtype = e.display().type();
		form.dropdown("Display", "How this modifier appears in the item tooltip.", displayEntries(),
			dtype.getSerializedName(), displayLabel(dtype), false, pick -> {
				ItemAttributeModifiers.Display d = switch (pick.id()) {
					case "hidden" -> ItemAttributeModifiers.Display.hidden();
					case "override" -> ItemAttributeModifiers.Display.override(
						cur().display() instanceof ItemAttributeModifiers.Display.OverrideText o ? o.component() : Component.literal(effectText(cur())));
					default -> ItemAttributeModifiers.Display.attributeModifiers();
				};
				update(en -> entry(en.attribute(), en.modifier(), en.slot(), d));
			});
		if (e.display() instanceof ItemAttributeModifiers.Display.OverrideText o) {
			Component text = o.component();
			form.button("✎ Edit custom text in Text Studio…", "Open the rich text editor (colours, formatting) for the tooltip line", 0xFF38BDF8, () -> {
				int idx = selected;
				String mm = RichTextDocument.itemComponentToMiniMessage(text);
				TextStudioScreen studio = new TextStudioScreen(this, mm, TextCapabilities.TOOLTIP_LINE, c -> {
					if (idx >= 0 && idx < entries.size()) {
						ItemAttributeModifiers.Entry en = entries.get(idx);
						entries.set(idx, entry(en.attribute(), en.modifier(), en.slot(), ItemAttributeModifiers.Display.override(c)));
					}
				});
				if (previewBase != null) {
					studio.withPreview(TextPreview.tooltipLine(previewBase));
				}
				Minecraft.getInstance().gui.setScreen(studio);
			});
			add.accept(new TextLabel(form.x(), form.y(), form.width(), 10,
				Component.literal("Preview: ").withStyle(ChatFormatting.GRAY).append(text.copy()), COL_TEXT));
			return form.y() + 12;
		}
		return form.y();
	}

	/** The vanilla id that makes the tooltip show attack damage/speed as one merged weapon line (null for other attributes). */
	private static Identifier baseIdFor(Holder<Attribute> attr) {
		if (attr.is(Attributes.ATTACK_DAMAGE)) return net.minecraft.world.item.Item.BASE_ATTACK_DAMAGE_ID;
		if (attr.is(Attributes.ATTACK_SPEED)) return net.minecraft.world.item.Item.BASE_ATTACK_SPEED_ID;
		return null;
	}

	private Component idStatus() {
		if (!hasSelection()) return null;
		if (idDraft != null && (idDraft.isBlank() || Identifier.tryParse(idDraft.trim()) == null)) {
			return Component.literal("✗ Invalid id: use lowercase a-z 0-9 _ - . / (namespace:path). Keeping " + cur().modifier().id())
				.withStyle(ChatFormatting.RED);
		}
		int dup = duplicateIdIndex();
		if (dup >= 0) {
			return Component.literal("⚠ Same id + attribute as #" + (dup + 1) + " — one will override the other")
				.withStyle(ChatFormatting.GOLD);
		}
		return Component.literal("✓ " + cur().modifier().id()).withStyle(ChatFormatting.DARK_GREEN);
	}

	private static String attributeInfo(Holder<Attribute> h) {
		Attribute a = h.value();
		String s = Choices.id(h) + " · default " + FormBuilder.fmt(a.getDefaultValue(), false);
		if (a instanceof RangedAttribute r) {
			s += " · range " + FormBuilder.fmt(r.getMinValue(), false) + " – " + FormBuilder.fmt(r.getMaxValue(), false);
		}
		return s;
	}

	/** Plain-language result, e.g. "+2 Attack Damage", "+50% of base Movement Speed", "Max Health × 1.5". */
	public static String effectText(ItemAttributeModifiers.Entry e) {
		double amt = e.modifier().amount();
		String name = attrName(e.attribute());
		String sign = amt >= 0 ? "+" : "";
		return switch (e.modifier().operation()) {
			case ADD_VALUE -> sign + FormBuilder.fmt(amt, false) + " " + name;
			case ADD_MULTIPLIED_BASE -> sign + FormBuilder.fmt(amt * 100.0, false) + "% of base " + name;
			case ADD_MULTIPLIED_TOTAL -> name + " × " + FormBuilder.fmt(1.0 + amt, false) + " (" + sign + FormBuilder.fmt(amt * 100.0, false) + "% total)";
		};
	}

	// ---------------------------------------------------------------- rendering & input

	@Override
	protected void renderBehind(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (!hasSelection()) {
			graphics.text(this.font, entries.isEmpty() ? "No modifiers yet." : "Select a modifier on the left.", rightX + 10, rightY + 10, COL_MUTED);
			graphics.text(this.font, "Use \"+ Add modifier\" to create one.", rightX + 10, rightY + 24, COL_MUTED);
			graphics.text(this.font, this.font.plainSubstrByWidth("Saving an empty list removes the item's vanilla attributes.", rightW - 20), rightX + 10, rightY + 38, COL_MUTED);
		}
	}

	@Override
	protected void renderAbove(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		renderTooltipPreview(graphics, mouseX, mouseY);
	}

	/** The item next to the title shows its real tooltip with the modifiers as they are right now. */
	private void renderTooltipPreview(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (previewBase == null) return;
		int ix = panelX + 10 + this.font.width("Attribute Modifiers Studio") + 10;
		int iy = panelY + 6;
		net.minecraft.world.item.ItemStack stack = previewBase.copy();
		stack.set(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS, new ItemAttributeModifiers(List.copyOf(entries)));
		graphics.item(stack, ix, iy);
		graphics.itemDecorations(this.font, stack, ix, iy);
		if (mouseX >= ix && mouseX < ix + 16 && mouseY >= iy && mouseY < iy + 16) {
			List<Component> tip = new ArrayList<>(TextPreview.tooltip(stack));
			tip.add(Component.empty());
			tip.add(Component.literal("Live tooltip preview").withStyle(ChatFormatting.DARK_GRAY));
			graphics.setComponentTooltipForNextFrame(this.font, tip, mouseX, mouseY);
		}
	}

	private final class ModifierList extends RowList {
		ModifierList() {
			super(ROW_H);
		}

		@Override
		protected int size() {
			return entries.size();
		}

		@Override
		protected int selected() {
			return selected;
		}

		@Override
		protected int firstMovable() {
			return 0;
		}

		@Override
		protected void moveSelected(int by) {
			move(by);
		}

		@Override
		protected void select(int index) {
			selected = index;
		}

		@Override
		protected String emptyText() {
			return "No modifiers on this item.";
		}

		@Override
		protected boolean removable() {
			return true;
		}

		@Override
		protected void remove(int index) {
			entries.remove(index);
			selected = selectionAfterRemove(selected, index, entries.size());
			idDraftFor = -2;
		}

		@Override
		protected void drawRow(GuiGraphicsExtractor g, Font font, int index, int x, int y, int w, boolean hovered) {
			ItemAttributeModifiers.Entry e = entries.get(index);
			int textW = w - 8;
			g.text(font, font.plainSubstrByWidth((index + 1) + ". " + effectText(e), textW), x + 5, y + 3, COL_TEXT);
			String sub = "[" + e.slot().getSerializedName() + "]" + switch (e.display().type()) {
				case DEFAULT -> "";
				case HIDDEN -> " · hidden";
				case OVERRIDE -> " · custom text";
			};
			g.text(font, font.plainSubstrByWidth(sub, textW), x + 5, y + 13, COL_MUTED);
		}
	}
}
