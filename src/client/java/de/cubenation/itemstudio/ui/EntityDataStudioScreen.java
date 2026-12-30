package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import de.cubenation.itemstudio.entity.EntityEdit;
import de.cubenation.itemstudio.entity.EntityField;
import de.cubenation.itemstudio.entity.EntityFields;
import de.cubenation.itemstudio.entity.EntityProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static de.cubenation.itemstudio.ui.StudioColors.*;

/**
 * Form editor for the entity data of an item (spawn egg, armor stand, item frame, …): one tab per section of
 * {@link EntityFields}, a live preview of the entity on the right, and the NBT Studio for everything else.
 */
public class EntityDataStudioScreen extends EntityPreviewStudio {
	private final HolderLookup.Provider registries;
	private EntityType<?> type;
	private String typePath;
	private EntityProbe probe;
	private final java.util.function.BiConsumer<EntityType<?>, CompoundTag> onSave;
	/** Spawn eggs may spawn any entity; items that place their own entity keep their type. */
	private final boolean typeChangeable;
	private CompoundTag data;
	private EntityEdit edit;

	private List<EntityField> fields;
	/** If set, only fields with these keys are offered (bucket data: the game reads only a few keys). */
	private java.util.Set<String> onlyKeys;
	private String note;
	private List<String> sections;
	private int section = 0;
	private final Column form = new Column();

	/** Fixed type. */
	public EntityDataStudioScreen(Screen parent, HolderLookup.Provider registries, EntityType<?> type, CompoundTag data, Consumer<CompoundTag> onSave) {
		this(parent, registries, type, data, false, (t, d) -> onSave.accept(d));
	}

	private net.minecraft.world.item.ItemStack item = net.minecraft.world.item.ItemStack.EMPTY;

	/** With {@code typeChangeable}, the General tab starts with a "Spawns" picker and Save reports the chosen type. */
	public EntityDataStudioScreen(Screen parent, HolderLookup.Provider registries, EntityType<?> type, CompoundTag data, boolean typeChangeable,
			java.util.function.BiConsumer<EntityType<?>, CompoundTag> onSave) {
		super(parent, Component.literal("Entity Studio"));
		this.registries = registries;
		this.onSave = onSave;
		this.typeChangeable = typeChangeable;
		setType(type, data);
	}

	private void setType(EntityType<?> type, CompoundTag data) {
		this.type = type;
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
		this.typePath = id == null ? "" : id.getPath();
		this.probe = EntityProbe.of(type);
		setData(data);
		this.fields = EntityFields.applicable(probe).stream().filter(f -> onlyKeys == null || onlyKeys.contains(f.key())).toList();
		this.sections = EntityFields.sections(fields);
		this.section = 0;
	}

	/** The item with the data: its other components (villager/variant, cat/collar …) show in the pictures as well. */
	public EntityDataStudioScreen item(net.minecraft.world.item.ItemStack stack) {
		this.item = stack.copy();
		setData(data);
		return this;
	}

	/** Offers only the fields with these keys, with a note at the end of the first tab. */
	public EntityDataStudioScreen onlyKeys(java.util.Set<String> keys, String note) {
		this.onlyKeys = keys;
		this.note = note;
		setType(type, data);
		return this;
	}

	/** All entity types; the picker shows them in 3D, or their spawn egg or a fitting item. */
	public static List<RegistrySearchList.Entry> entityTypeEntries() {
		return entityTypeEntries(t -> true);
	}

	/** Everything with a body that can wear items and be hurt: mobs, players, armor stands and mannequins. */
	public static boolean isLiving(EntityType<?> type) {
		return net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(type);
	}

	/** Living entities that act on their own. */
	public static boolean isMob(EntityType<?> type) {
		return isLiving(type) && type != net.minecraft.world.entity.EntityTypes.PLAYER && type != net.minecraft.world.entity.EntityTypes.ARMOR_STAND
			&& type != net.minecraft.world.entity.EntityTypes.MANNEQUIN;
	}

	/** Only the tags with at least one type that fits. */
	public static List<RegistrySearchList.Entry> entityTags(List<RegistrySearchList.Entry> tags, java.util.function.Predicate<EntityType<?>> wanted) {
		return tags.stream().filter(e -> BuiltInRegistries.ENTITY_TYPE.get(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Identifier.parse(e.id().substring(1))))
			.map(set -> set.stream().anyMatch(h -> wanted.test(h.value()))).orElse(true)).toList();
	}

	public static List<RegistrySearchList.Entry> entityTypeEntries(java.util.function.Predicate<EntityType<?>> wanted) {
		var language = net.minecraft.locale.Language.getInstance();
		if (allTypesLanguage != language) {
			allTypes = readTypes();
			allTypesLanguage = language;
		}
		return MobPickerScreen.allTypes(allTypes.stream().filter(e -> wanted.test(BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(e.id())))).toList());
	}

	private static List<RegistrySearchList.Entry> allTypes = List.of();
	private static net.minecraft.locale.Language allTypesLanguage;

	private static List<RegistrySearchList.Entry> readTypes() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
			Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(t);
			String name = t.getDescription().getString();
			net.minecraft.world.item.ItemStack icon = de.cubenation.itemstudio.SpawnEggs.icon(t);
			out.add(icon.isEmpty() ? RegistrySearchList.Entry.of(id.toString(), name) : RegistrySearchList.Entry.ofItem(id.toString(), name, icon));
		}
		out.sort((a, b) -> a.displayName().compareToIgnoreCase(b.displayName()));
		return out;
	}

	private void setData(CompoundTag tag) {
		this.data = EntityFields.clean(typePath, tag);
		this.edit = new EntityEdit(this.data, probe, registries, item);
		this.previewDirty = true;
	}

	@Override
	protected Object result() {
		return List.of(type, EntityFields.clean(typePath, data));
	}

	@Override
	protected void init() {
		this.clearWidgets();
		previewDirty = true;
		layoutPanel();
		addSaveAndCancel("Write the entity data back to the item", () -> {
			onSave.accept(type, EntityFields.clean(typePath, data));
			close();
		});
		int nbtW = 56;
		int nbtX = panelX + panelW - 70 - 98 - nbtW - 4;
		if (nbtX > panelX + 10 + this.font.width("Entity Studio") + 8) {
			this.addRenderableWidget(new StyledButton(nbtX, panelY + 8, nbtW, 18, Component.literal("NBT…"), () ->
				Minecraft.getInstance().gui.setScreen(new NbtStudioScreen(this, "entity_data (" + typePath + ")", data.copy(), updated -> {
					setData(updated);
					this.init();
				})), 0xFF38BDF8).withTooltipText("All entity data as a tree, including values this studio has no field for"));
		}

		// preview column only when the form keeps enough room
		int bodyW = panelW - 16;
		previewW = Math.max(90, Math.min(180, bodyW * 3 / 10));
		if (bodyW - previewW - 8 < 230) previewW = 0;
		splitColumns(bodyW - (previewW > 0 ? previewW + 8 : 0));
		previewX = rightX;

		if (sections.size() > 1) {
			List<TabSwitch.Tab> tabs = new ArrayList<>();
			for (String s : sections) tabs.add(new TabSwitch.Tab(s, shortLabel(s), 0xFF38BDF8, s));
			this.addRenderableWidget(new TabSwitch(leftX, contentY, leftW, 20, tabs, section, i -> {
				section = i;
				this.init();
			}));
			leftY += 24;
			leftH -= 24;
		}
		form.build(leftX, leftY, leftW, leftH, typePath + "#" + section,
			(add, scroll) -> buildForm(new FormBuilder(this.font, add, leftX + 8, leftY + 8 - scroll, leftW - 16)));
	}

	private int buildForm(FormBuilder form) {
		if (fields.isEmpty() || sections.isEmpty()) {
			form.note("This entity has no fields in the studio. Use NBT… to edit its data.");
		} else {
			String current = sections.get(Math.min(section, sections.size() - 1));
			if (typeChangeable && EntityFields.GENERAL.equals(current)) {
				Identifier tid = BuiltInRegistries.ENTITY_TYPE.getKey(type);
				form.valueButton("Spawns", "Which entity the egg spawns. Fields that don't fit the new type are ignored by the game.",
					type.getDescription().getString() + "  ▾", 0xFFA78BFA, () ->
						PickerScreen.open("Entity type", "Search…", entityTypeEntries(), tid == null ? "" : tid.toString(), false, pick -> {
							EntityType<?> picked = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.tryParse(pick.id())).orElse(null);
							if (picked != null && picked != type) setType(picked, data);
						}));
				form.gap(4);
			}
			for (EntityField f : fields) {
				if (f.section().equals(current)) buildField(form, f);
			}
			if (EntityFields.GENERAL.equals(current)) {
				form.gap(4);
				form.note(notes());
			}
		}
		return form.y();
	}

	private String notes() {
		StringBuilder sb = new StringBuilder("Only values that differ from the defaults are stored; everything else stays as the game spawns it.");
		if (note != null) sb.append(" ").append(note);
		if (type.onlyOpCanSetNbt()) {
			sb.append(" ⚠ The server only applies this data for operators.");
		}
		return sb.toString();
	}

	private static String shortLabel(String s) {
		return s.length() <= 7 ? s : s.substring(0, 6) + ".";
	}

	private void changed() {
		previewDirty = true;
	}

	private void rebuild() {
		previewDirty = true;
		this.init();
	}

	/** Options that change the look of this kind of mob are shown on it. */
	private List<RegistrySearchList.Entry> pictures(EntityField f, List<RegistrySearchList.Entry> options, java.util.function.Function<String, Tag> tag) {
		boolean look = !List.of(EntityFields.GENERAL, EntityFields.LIVING, EntityFields.MOB).contains(f.section())
			&& !List.of("billboard", "brightness").contains(f.key())
			&& !List.of("sound_variant", "main_hand", "IsScreamingGoat").contains(f.key());
		// a turned item is only seen with an item in the frame, and a block can be moved without a picture
		if (f.key().equals("ItemRotation") && !edit.has("Item") || f.key().equals("DisplayOffset")) look = false;
		return look ? MobPickerScreen.forField(options, edit, f.key(), tag) : options;
	}

	private void buildField(FormBuilder form, EntityField f) {
		switch (f.kind()) {
			case TOGGLE -> {
				boolean v = edit.effective(f.key()) instanceof NumericTag n && n.intValue() != 0;
				form.toggle(f.label(), f.tooltip(), v, nv -> {
					edit.set(f.key(), ByteTag.valueOf(nv));
					changed();
				});
			}
			case INT, SHORT, BYTE, FLOAT -> {
				boolean integer = f.kind() != EntityField.Kind.FLOAT;
				double v = edit.effective(f.key()) instanceof NumericTag n ? n.doubleValue() : f.min();
				double step = integer ? 1 : (f.max() <= 2 ? 0.05 : 1);
				form.number(f.label(), f.tooltip(), v, f.min(), f.max(), step, integer, nv -> {
					Tag tag = switch (f.kind()) {
						case SHORT -> ShortTag.valueOf((short) nv);
						case BYTE -> ByteTag.valueOf((byte) nv);
						case FLOAT -> FloatTag.valueOf((float) nv);
						default -> IntTag.valueOf((int) nv);
					};
					edit.set(f.key(), tag);
					changed();
				});
			}
			case CHOICE -> {
				List<EntityField.Choice> choices = f.choices();
				List<RegistrySearchList.Entry> opts = new ArrayList<>();
				Tag fromItem = edit.fromItem(f.key());
				String itemValue = null;
				for (EntityField.Choice c : choices) if (c.tag().equals(fromItem)) itemValue = c.label();
				String none = itemValue == null ? "Default" : itemValue + " (from item)";
				opts.add(itemValue == null ? RegistrySearchList.Entry.of("", none) : edit.keepOption(f.key(), itemValue));
				String sel = "";
				String shown = none;
				Tag stored = edit.stored(f.key());
				for (int i = 0; i < choices.size(); i++) {
					opts.add(RegistrySearchList.Entry.of(Integer.toString(i), choices.get(i).label()));
					if (choices.get(i).tag().equals(stored)) {
						sel = Integer.toString(i);
						shown = choices.get(i).label();
					}
				}
				if (stored != null && sel.isEmpty()) shown = "Custom: " + stored;
				form.dropdown(f.label(), f.tooltip(), pictures(f, opts, id -> id.isEmpty() ? null : choices.get(Integer.parseInt(id)).tag()), sel, shown, false, e -> {
					if (e.id().isEmpty()) edit.remove(f.key());
					else edit.put(f.key(), choices.get(Integer.parseInt(e.id())).tag().copy());
					rebuild();
				});
			}
			case REGISTRY -> {
				List<RegistrySearchList.Entry> opts = new ArrayList<>();
				String itemValue = edit.fromItem(f.key()) instanceof StringTag s ? Choices.name(registries, f.registry(), s.value()) : null;
				String none = itemValue == null ? "Default" : itemValue + " (from item)";
				opts.add(itemValue == null ? RegistrySearchList.Entry.of("", none) : edit.keepOption(f.key(), itemValue));
				opts.addAll(Choices.registry(registries, f.registry()));
				String sel = edit.stored(f.key()) instanceof StringTag s ? s.value() : "";
				form.dropdown(f.label(), f.tooltip(), pictures(f, opts, id -> id.isEmpty() ? null : StringTag.valueOf(id)), sel, sel.isEmpty() ? none : Choices.name(registries, f.registry(), sel), true, e -> {
					if (e.id().isEmpty()) edit.remove(f.key());
					else edit.put(f.key(), StringTag.valueOf(e.id()));
					EntityFields.follow(edit, f.key());
					rebuild();
				});
			}
			case TEXT -> {
				String plain = EntityFields.plainText(edit, f.key());
				form.valueButton(f.label(), f.tooltip() + " Opens in Text Studio.", plain.isEmpty() ? "— none —" : plain, 0xFF38BDF8, () -> {
					Tag stored = edit.stored(f.key());
					Component current = stored == null ? Component.empty() : net.minecraft.network.chat.ComponentSerialization.CODEC
						.parse(registries.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), stored).result().orElse(Component.empty());
					Minecraft.getInstance().gui.setScreen(new TextStudioScreen(this, RichTextDocument.itemComponentToMiniMessage(current),
						f.key().equals("text") ? TextCapabilities.TEXT_DISPLAY : TextCapabilities.ITEM_NAME, updated -> {
							Tag tag = updated.getString().isEmpty() ? null : EntityFields.componentEncoder(edit).apply(updated);
							if (tag == null) edit.remove(f.key());
							else edit.put(f.key(), tag);
							previewDirty = true;
						}));
				});
			}
			case CUSTOM -> f.custom().build(form, edit, this::changed, this::rebuild);
		}
	}

	/** The form starts below the tabs, the preview goes up to the title bar. */
	@Override
	protected void drawColumns(GuiGraphicsExtractor graphics) {
		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE);
		if (previewW > 0) drawPanel(graphics, previewX, contentY, previewW, contentH, COL_BG_PANE);
	}

	@Override
	protected void drawTitle(GuiGraphicsExtractor graphics) {
		graphics.text(this.font, "Entity Studio", panelX + 10, panelY + 9, COL_TEXT);
		graphics.text(this.font, FormBuilder.cut(this.font, type.getDescription().getString(), 120), panelX + 10, panelY + 19, COL_MUTED);
	}

	@Override
	protected Entity createPreview() {
		view.glow = EntityFields.outline(edit);
		return edit.preview();
	}

	@Override
	protected float previewScale(Entity entity) {
		return Math.min(80, EntityPreview.Bounds.of(entity).scale(previewW - 8, contentH - 20));
	}

	@Override
	protected float previewMiddle(Entity entity) {
		return EntityPreview.Bounds.of(entity).middle();
	}

	@Override
	protected void drawNoPreview(GuiGraphicsExtractor graphics) {
		graphics.centeredText(this.font, FormBuilder.cut(this.font, "No preview", previewW - 6), previewX + previewW / 2, contentY + contentH / 2 - 4, COL_MUTED);
	}

	@Override
	protected void previewFailed() {
		previewW = 0;
	}
}
