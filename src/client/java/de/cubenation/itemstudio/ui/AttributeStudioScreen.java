package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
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

/**
 * Full-screen studio for the {@code attribute_modifiers} component.
 * <p>
 * Left: list of modifiers (click a row to select it, × to remove it) with add / move / duplicate controls.
 * Right: labelled editor for every field of the selected entry: attribute, modifier id, amount, operation,
 * slot group and tooltip display (default / hidden / custom text).
 */
public class AttributeStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_GREEN = 0xFF22C55E;
	private static final int COL_RED = 0xFFEF4444;
	private static final int ROW_H = 24;
	private static final int X_W = 14;

	private final Screen parent;
	private final Consumer<ItemAttributeModifiers> onSave;
	private final List<ItemAttributeModifiers.Entry> entries;

	private int selected;
	private double listScroll = 0;
	/** Text currently typed in the modifier-id box; may be invalid (then the entry keeps its last valid id). */
	private String idDraft = null;
	private int idDraftFor = -1;

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int listX, listY, listW, listH;

	/** Item used for the tooltip preview in Text Studio (null = no item preview). */
	private net.minecraft.world.item.ItemStack previewBase;

	public AttributeStudioScreen withPreviewBase(net.minecraft.world.item.ItemStack stack) {
		this.previewBase = stack == null ? null : stack.copy();
		return this;
	}

	public AttributeStudioScreen(Screen parent, ItemAttributeModifiers initial, Consumer<ItemAttributeModifiers> onSave) {
		super(Component.literal("Attribute Modifiers Studio"));
		this.parent = parent;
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
	protected void init() {
		this.clearWidgets();
		if (idDraftFor != selected) {
			idDraft = null;
			idDraftFor = selected;
		}
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int contentY = panelY + 34;
		int contentH = panelH - 42;
		leftW = Math.max(170, Math.min(270, (int) (panelW * 0.38)));
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;
		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), () -> {
			if (onSave != null) {
				onSave.accept(new ItemAttributeModifiers(List.copyOf(entries)));
			}
			onClose();
		}, COL_GREEN).withTooltipText("Write all modifiers back to the item"));

		buildLeftPane();
		buildRightPane();
	}

	private void buildLeftPane() {
		int x = leftX + 8;
		int w = leftW - 16;
		this.addRenderableWidget(new TextLabel(x, leftY + 6, w, 12, Component.literal("Modifiers (" + entries.size() + ")"), FormBuilder.COL_HEADING));
		listX = x;
		listY = leftY + 22;
		listW = w;
		listH = Math.max(ROW_H * 2, leftY + leftH - listY - 52);

		int by = listY + listH + 6;
		this.addRenderableWidget(new StyledButton(x, by, w, 18, Component.literal("+ Add modifier"), () -> {
			Holder<Attribute> attr = Attributes.ATTACK_DAMAGE;
			EquipmentSlotGroup slot = EquipmentSlotGroup.MAINHAND;
			entries.add(entry(attr, new AttributeModifier(uniqueId(attr, slot, -1), 1.0, AttributeModifier.Operation.ADD_VALUE),
				slot, ItemAttributeModifiers.Display.attributeModifiers()));
			selected = entries.size() - 1;
			listScroll = Double.MAX_VALUE;
			this.init();
		}, COL_GREEN).withTooltipText("Add a new modifier (+1 Attack Damage in the main hand) and select it for editing"));

		boolean has = hasSelection();
		int by2 = by + 22;
		int third = (w - 8) / 3;
		StyledButton up = new StyledButton(x, by2, third, 18, Component.literal("▲ Up"), () -> move(-1))
			.withTooltipText("Move the selected modifier up (only affects tooltip order)");
		StyledButton down = new StyledButton(x + third + 4, by2, third, 18, Component.literal("▼ Down"), () -> move(1))
			.withTooltipText("Move the selected modifier down");
		StyledButton dup = new StyledButton(x + (third + 4) * 2, by2, w - (third + 4) * 2, 18, Component.literal("Duplicate"), () -> {
			if (!hasSelection()) return;
			ItemAttributeModifiers.Entry e = cur();
			AttributeModifier m = e.modifier();
			Identifier id = uniqueId(e.attribute(), e.slot(), -1);
			entries.add(selected + 1, entry(e.attribute(), new AttributeModifier(id, m.amount(), m.operation()), e.slot(), e.display()));
			selected++;
			this.init();
		}).withTooltipText("Copy the selected modifier (gets a new unique id) — e.g. to add the same bonus for another slot");
		up.active = has && selected > 0;
		down.active = has && selected < entries.size() - 1;
		dup.active = has;
		this.addRenderableWidget(up);
		this.addRenderableWidget(down);
		this.addRenderableWidget(dup);
	}

	private void move(int delta) {
		int target = selected + delta;
		if (!hasSelection() || target < 0 || target >= entries.size()) return;
		ItemAttributeModifiers.Entry e = entries.remove(selected);
		entries.add(target, e);
		selected = target;
		idDraftFor = selected;
		this.init();
	}

	private int rightScroll = 0;
	private int rightScrollFor = -1;
	private ScrollPane rightPane;
	private java.util.function.Consumer<net.minecraft.client.gui.components.AbstractWidget> rightAdd = this::addRenderableWidget;

	private void buildRightPane() {
		if (rightScrollFor != selected) {
			rightScroll = 0;
			rightScrollFor = selected;
		}
		rightPane = new ScrollPane(rightX, rightY, rightW, rightH);
		rightAdd = rightPane.adder(this::addRenderableWidget);
		int bottom = buildRightPaneContent();
		int clamped = rightPane.finish(bottom, rightScroll, v -> { rightScroll = v; this.init(); });
		if (clamped != rightScroll) {
			rightScroll = clamped;
			this.init();
		}
	}

	/** @return the y where the content ended */
	private int buildRightPaneContent() {
		if (!hasSelection()) return rightY;
		int x = rightX + 8;
		int w = rightW - 16;
		ItemAttributeModifiers.Entry e = cur();
		FormBuilder form = new FormBuilder(this.font, rightAdd, x, rightY + 8 - rightScroll, w, Math.min(110, w * 2 / 5));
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
		rightAdd.accept(new StyledButton(idBox.getX() + idBox.getWidth() + 4, idBox.getY(), autoW, 18, Component.literal("↻ Auto"), () -> {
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
		form.dropdown("Tooltip display", "How this modifier appears in the item tooltip.", displayEntries(),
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
			rightAdd.accept(new TextLabel(form.x(), form.y(), form.width(), 10,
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
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER);
		graphics.text(this.font, "Attribute Modifiers Studio", panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE);
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE);

		renderList(graphics, mouseX, mouseY);
		if (!hasSelection()) {
			graphics.text(this.font, entries.isEmpty() ? "No modifiers yet." : "Select a modifier on the left.", rightX + 10, rightY + 10, COL_MUTED);
			graphics.text(this.font, "Use \"+ Add modifier\" to create one.", rightX + 10, rightY + 24, COL_MUTED);
			graphics.text(this.font, this.font.plainSubstrByWidth("Saving an empty list removes the item's vanilla attributes.", rightW - 20), rightX + 10, rightY + 38, COL_MUTED);
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}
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

	private void renderList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.fill(listX, listY, listX + listW, listY + listH, 0x66000000);
		graphics.outline(listX, listY, listW, listH, COL_BORDER);
		if (entries.isEmpty()) {
			graphics.text(this.font, "No modifiers on this item.", listX + 6, listY + 6, COL_MUTED);
			return;
		}
		int maxScroll = Math.max(0, entries.size() * ROW_H - (listH - 2));
		listScroll = Math.max(0, Math.min(listScroll, maxScroll));
		graphics.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
		boolean inList = mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH;
		for (int i = 0; i < entries.size(); i++) {
			int ry = listY + 1 + i * ROW_H - (int) listScroll;
			if (ry + ROW_H < listY || ry > listY + listH) continue;
			boolean hov = inList && mouseY >= ry && mouseY < ry + ROW_H;
			int bg = i == selected ? 0x772563EB : hov ? 0x44334155 : 0;
			if (bg != 0) graphics.fill(listX + 1, ry, listX + listW - 1, ry + ROW_H, bg);
			ItemAttributeModifiers.Entry e = entries.get(i);
			int textW = listW - X_W - 12;
			graphics.text(this.font, this.font.plainSubstrByWidth((i + 1) + ". " + effectText(e), textW), listX + 5, ry + 3, COL_TEXT);
			String sub = "[" + e.slot().getSerializedName() + "]" + switch (e.display().type()) {
				case DEFAULT -> "";
				case HIDDEN -> " · hidden";
				case OVERRIDE -> " · custom text";
			};
			graphics.text(this.font, this.font.plainSubstrByWidth(sub, textW), listX + 5, ry + 13, COL_MUTED);
			// explicit remove button
			int bx = listX + listW - X_W - 4;
			int byy = ry + (ROW_H - X_W) / 2;
			boolean xHov = hov && mouseX >= bx && mouseX < bx + X_W && mouseY >= byy && mouseY < byy + X_W;
			graphics.fill(bx, byy, bx + X_W, byy + X_W, xHov ? 0xCCEF4444 : 0x66EF4444);
			graphics.centeredText(this.font, "×", bx + X_W / 2, byy + 3, COL_TEXT);
		}
		graphics.disableScissor();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			double mx = event.x();
			double my = event.y();
			if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
				int idx = (int) ((my - listY - 1 + listScroll) / ROW_H);
				if (idx >= 0 && idx < entries.size()) {
					int ry = listY + 1 + idx * ROW_H - (int) listScroll;
					int bx = listX + listW - X_W - 4;
					int byy = ry + (ROW_H - X_W) / 2;
					if (mx >= bx && mx < bx + X_W && my >= byy && my < byy + X_W) {
						entries.remove(idx);
						if (selected >= entries.size() || selected > idx) selected--;
						if (selected < 0 && !entries.isEmpty()) selected = 0;
						idDraftFor = -2;
					} else {
						selected = idx;
					}
					this.init();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
			int maxScroll = Math.max(0, entries.size() * ROW_H - (listH - 2));
			listScroll = Math.max(0, Math.min(maxScroll, listScroll - scrollY * ROW_H));
			return true;
		}
		if (rightPane != null && rightPane.contains(mouseX, mouseY) && rightPane.maxScroll() > 0) {
			int next = rightPane.scrollBy(rightScroll, scrollY);
			if (next != rightScroll) {
				rightScroll = next;
				this.init();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	private static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg) {
		g.fill(x, y, x + w, y + h, bg);
		g.outline(x, y, w, h, COL_BORDER);
	}
}
