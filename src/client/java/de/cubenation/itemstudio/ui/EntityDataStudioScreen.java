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
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Form editor for the entity data of an item (spawn egg, armor stand, item frame, …): one tab per section of
 * {@link EntityFields}, a live preview of the entity on the right, and the NBT Studio for everything else.
 */
public class EntityDataStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;

	private final Screen parent;
	private final HolderLookup.Provider registries;
	private EntityType<?> type;
	private String typePath;
	private EntityProbe probe;
	private final java.util.function.BiConsumer<EntityType<?>, CompoundTag> onSave;
	/** Spawn eggs may spawn any entity; items that place their own entity keep their type. */
	private final boolean typeChangeable;
	private final EntityPreview view = new EntityPreview();
	private CompoundTag data;
	private EntityEdit edit;

	private List<EntityField> fields;
	/** If set, only fields with these keys are offered (bucket data: the game reads only a few keys). */
	private java.util.Set<String> onlyKeys;
	private String note;
	private List<String> sections;
	private int section = 0;
	private int scroll = 0;

	private int panelX, panelY, panelW, panelH;
	private int formX, formY, formW, formH;
	private int previewX, previewW;
	private ScrollPane pane;
	private Entity preview;
	private boolean previewDirty = true;

	/** Fixed type. */
	public EntityDataStudioScreen(Screen parent, HolderLookup.Provider registries, EntityType<?> type, CompoundTag data, Consumer<CompoundTag> onSave) {
		this(parent, registries, type, data, false, (t, d) -> onSave.accept(d));
	}

	/** With {@code typeChangeable}, the General tab starts with a "Spawns" picker and Save reports the chosen type. */
	public EntityDataStudioScreen(Screen parent, HolderLookup.Provider registries, EntityType<?> type, CompoundTag data, boolean typeChangeable,
			java.util.function.BiConsumer<EntityType<?>, CompoundTag> onSave) {
		super(Component.literal("Entity Studio"));
		this.parent = parent;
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
		this.scroll = 0;
	}

	/** Offers only the fields with these keys, with a note at the end of the first tab. */
	public EntityDataStudioScreen onlyKeys(java.util.Set<String> keys, String note) {
		this.onlyKeys = keys;
		this.note = note;
		setType(type, data);
		return this;
	}

	/** All entity types, with their spawn egg as icon where there is one. */
	public static List<RegistrySearchList.Entry> entityTypeEntries() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
			Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(t);
			String name = t.getDescription().getString();
			net.minecraft.world.item.ItemStack icon = net.minecraft.world.item.SpawnEggItem.byId(t).map(h -> new net.minecraft.world.item.ItemStack(h.value()))
				.orElseGet(() -> new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.getValue(id)));
			out.add(icon.isEmpty() ? RegistrySearchList.Entry.of(id.toString(), name) : RegistrySearchList.Entry.ofItem(id.toString(), name, icon));
		}
		out.sort((a, b) -> a.displayName().compareToIgnoreCase(b.displayName()));
		return out;
	}

	private void setData(CompoundTag tag) {
		this.data = EntityFields.clean(typePath, tag);
		this.edit = new EntityEdit(this.data, probe, registries);
		this.previewDirty = true;
	}

	@Override
	protected void init() {
		this.clearWidgets();
		previewDirty = true;
		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int right = panelX + panelW - 8;
		this.addRenderableWidget(new StyledButton(right - 62, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(right - 62 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), () -> {
			onSave.accept(type, EntityFields.clean(typePath, data));
			onClose();
		}, 0xFF22C55E).withTooltipText("Write the entity data back to the item"));
		int nbtW = 56;
		int nbtX = right - 62 - 98 - nbtW - 4;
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
		formX = panelX + 8;
		formW = bodyW - (previewW > 0 ? previewW + 8 : 0);
		previewX = formX + formW + 8;

		int tabY = panelY + 34;
		if (sections.size() > 1) {
			List<TabSwitch.Tab> tabs = new ArrayList<>();
			for (String s : sections) tabs.add(new TabSwitch.Tab(s, shortLabel(s), 0xFF38BDF8, s));
			this.addRenderableWidget(new TabSwitch(formX, tabY, formW, 20, tabs, section, i -> {
				section = i;
				scroll = 0;
				this.init();
			}));
			formY = tabY + 24;
		} else {
			formY = tabY;
		}
		formH = panelY + panelH - 8 - formY;

		pane = new ScrollPane(formX, formY, formW, formH);
		FormBuilder form = new FormBuilder(this.font, pane.adder(this::addRenderableWidget), formX + 8, formY + 8 - scroll, formW - 16);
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
		int clamped = pane.finish(form.y(), scroll, v -> { scroll = v; this.init(); });
		if (clamped != scroll) {
			scroll = clamped;
			this.init();
		}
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
				opts.add(RegistrySearchList.Entry.of("", "Default"));
				String sel = "";
				String shown = "Default";
				Tag stored = edit.stored(f.key());
				for (int i = 0; i < choices.size(); i++) {
					opts.add(RegistrySearchList.Entry.of(Integer.toString(i), choices.get(i).label()));
					if (choices.get(i).tag().equals(stored)) {
						sel = Integer.toString(i);
						shown = choices.get(i).label();
					}
				}
				if (stored != null && sel.isEmpty()) shown = "Custom: " + stored;
				form.dropdown(f.label(), f.tooltip(), opts, sel, shown, false, e -> {
					if (e.id().isEmpty()) edit.remove(f.key());
					else edit.put(f.key(), choices.get(Integer.parseInt(e.id())).tag().copy());
					rebuild();
				});
			}
			case REGISTRY -> {
				List<RegistrySearchList.Entry> opts = new ArrayList<>();
				opts.add(RegistrySearchList.Entry.of("", "Default"));
				opts.addAll(Choices.registry(registries, f.registry()));
				String sel = edit.stored(f.key()) instanceof StringTag s ? s.value() : "";
				form.dropdown(f.label(), f.tooltip(), opts, sel, sel.isEmpty() ? "Default" : Choices.pretty(Choices.shortId(sel)), true, e -> {
					if (e.id().isEmpty()) edit.remove(f.key());
					else edit.put(f.key(), StringTag.valueOf(e.id()));
					rebuild();
				});
			}
			case TEXT -> {
				String plain = EntityFields.plainText(edit, f.key());
				form.valueButton(f.label(), f.tooltip() + " Click to edit in Text Studio.", plain.isEmpty() ? "— none —" : plain, 0xFF38BDF8, () -> {
					Tag stored = edit.stored(f.key());
					Component current = stored == null ? Component.empty() : net.minecraft.network.chat.ComponentSerialization.CODEC
						.parse(registries.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), stored).result().orElse(Component.empty());
					Minecraft.getInstance().gui.setScreen(new TextStudioScreen(this, RichTextDocument.itemComponentToMiniMessage(current),
						TextCapabilities.ITEM_NAME, updated -> {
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

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG_OUTER);
		graphics.outline(panelX, panelY, panelW, panelH, COL_BORDER);
		graphics.text(this.font, "Entity Studio", panelX + 10, panelY + 9, COL_TEXT);
		graphics.text(this.font, FormBuilder.cut(this.font, type.getDescription().getString(), 120), panelX + 10, panelY + 19, COL_MUTED);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		graphics.fill(formX, formY, formX + formW, formY + formH, COL_BG_PANE);
		graphics.outline(formX, formY, formW, formH, COL_BORDER);
		if (previewW > 0) {
			int py = panelY + 34;
			int ph = panelY + panelH - 8 - py;
			graphics.fill(previewX, py, previewX + previewW, py + ph, COL_BG_PANE);
			graphics.outline(previewX, py, previewW, ph, COL_BORDER);
			renderPreview(graphics, previewX, py, previewW, ph, mouseX, mouseY);
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (pane != null) {
			pane.renderScrollbar(graphics, scroll);
		}
	}

	private void renderPreview(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int mouseX, int mouseY) {
		if (previewDirty) {
			preview = probe.preview(data);
			previewDirty = false;
		}
		if (preview instanceof LivingEntity living) {
			float size = Math.max(living.getBbHeight(), living.getBbWidth() * 1.2f);
			int scale = (int) Math.max(4, Math.min(80, Math.min((h - 34) / Math.max(0.5f, size) * 0.75f, (w - 12) / Math.max(0.9f, living.getBbWidth() * 1.8f))));
			try {
				view.render(graphics, x + 4, y + 4, x + w - 4, y + h - 16, scale, living);
			} catch (RuntimeException e) {
				// a renderer that needs a real world must not take the game down: drop the preview instead
				preview = null;
				previewW = 0;
			}
			view.hint(graphics, this.font, mouseX, mouseY, x + w / 2, y + h - 12, w - 6);
		} else {
			String msg = preview == null ? "No preview" : "Preview only for mobs";
			graphics.centeredText(this.font, FormBuilder.cut(this.font, msg, w - 6), x + w / 2, y + h / 2 - 4, COL_MUTED);
		}
	}

	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		if (previewW > 0 && view.mouseClicked(event, doubleClick)) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
		if (view.mouseDragged(dx, dy)) return true;
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
		if (view.mouseReleased()) return true;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (pane != null && pane.contains(mouseX, mouseY) && pane.maxScroll() > 0) {
			int next = pane.scrollBy(scroll, scrollY);
			if (next != scroll) {
				scroll = next;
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
}
