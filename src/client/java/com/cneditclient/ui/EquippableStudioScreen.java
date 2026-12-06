package com.cneditclient.ui;

import com.cneditclient.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Studio covering all eleven fields of the {@code equippable} component.
 */
public class EquippableStudioScreen extends Screen {
	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final String NONE = "<none>";

	private final Screen parent;
	private final HolderLookup.Provider registries;
	private final Consumer<Equippable> onSave;

	private EquipmentSlot slot;
	private Holder<SoundEvent> equipSound;
	private Optional<ResourceKey<EquipmentAsset>> assetId;
	private Optional<Identifier> cameraOverlay;
	private Optional<HolderSet<EntityType<?>>> allowedEntities;
	private boolean dispensable;
	private boolean swappable;
	private boolean damageOnHurt;
	private boolean equipOnInteract;
	private boolean canBeSheared;
	private Holder<SoundEvent> shearingSound;

	private int panelX, panelY, panelW, panelH;
	private int leftX, rightX, colY, colW, colH;
	private int leftScroll = 0;
	private int rightScroll = 0;
	private ScrollPane leftPane;
	private ScrollPane rightPane;
	private java.util.function.Consumer<net.minecraft.client.gui.components.AbstractWidget> leftAdd = this::addRenderableWidget;

	public EquippableStudioScreen(Screen parent, HolderLookup.Provider registries, Equippable initial, Consumer<Equippable> onSave) {
		super(Component.literal("Equippable Studio"));
		this.parent = parent;
		this.registries = registries;
		this.onSave = onSave;
		this.slot = initial.slot();
		this.equipSound = initial.equipSound();
		this.assetId = initial.assetId();
		this.cameraOverlay = initial.cameraOverlay();
		this.allowedEntities = initial.allowedEntities();
		this.dispensable = initial.dispensable();
		this.swappable = initial.swappable();
		this.damageOnHurt = initial.damageOnHurt();
		this.equipOnInteract = initial.equipOnInteract();
		this.canBeSheared = initial.canBeSheared();
		this.shearingSound = initial.shearingSound();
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
		colY = panelY + 34;
		colH = panelH - 42;
		colW = (panelW - 24) / 2;
		leftX = panelX + 8;
		rightX = leftX + colW + 8;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), () -> {
			onSave.accept(new Equippable(slot, equipSound, assetId, cameraOverlay, allowedEntities, dispensable, swappable,
				damageOnHurt, equipOnInteract, canBeSheared, shearingSound));
			onClose();
		}, 0xFF22C55E).withTooltipText("Write the changes back to the item"));

		leftPane = new ScrollPane(leftX, colY, colW, colH);
		leftAdd = leftPane.adder(this::addRenderableWidget);
		FormBuilder left = new FormBuilder(this.font, leftAdd, leftX + 8, colY + 8 - leftScroll, colW - 16);
		left.heading("Where & how it looks");
		left.dropdown("Slot", "Equipment slot the item goes into.", Choices.ofEnum(EquipmentSlot.values()),
			slot.getSerializedName(), Choices.pretty(slot.getSerializedName()), false,
			e -> slot = Choices.findEnum(EquipmentSlot.values(), e.id(), slot));
		left.dropdown("Equip sound", "Sound played when the item is equipped.", Choices.sounds(), Choices.id(equipSound),
			Choices.shortId(equipSound), true, e -> {
				Holder<SoundEvent> h = sound(e.id());
				if (h != null) equipSound = h;
			});
		left.dropdown("Worn model (asset)", "Equipment asset rendered on the entity (e.g. diamond armor look). <none> = invisible.",
			assetOptions(), assetId.map(k -> k.identifier().toString()).orElse(NONE),
			assetId.map(k -> Choices.shortId(k.identifier().toString())).orElse("none"), true, e -> {
				if (NONE.equals(e.id())) {
					assetId = Optional.empty();
				} else {
					Identifier id = Identifier.tryParse(e.id());
					if (id != null) assetId = Optional.of(ResourceKey.create(EquipmentAssets.ROOT_ID, id));
				}
			});
		left.dropdown("Camera overlay", "Texture drawn over the screen while worn (e.g. carved pumpkin blur).",
			overlayOptions(), cameraOverlay.map(Identifier::toString).orElse(NONE),
			cameraOverlay.map(id -> Choices.shortId(id.toString())).orElse("none"), true, e -> {
				cameraOverlay = NONE.equals(e.id()) ? Optional.empty() : Optional.ofNullable(Identifier.tryParse(e.id()));
			});
		left.gap(4);
		left.heading("Who can wear it");
		buildAllowedEntities(left);
		int leftClamped = leftPane.finish(left.y(), leftScroll, v -> { leftScroll = v; this.init(); });

		rightPane = new ScrollPane(rightX, colY, colW, colH);
		FormBuilder right = new FormBuilder(this.font, rightPane.adder(this::addRenderableWidget), rightX + 8, colY + 8 - rightScroll, colW - 16);
		right.heading("Behaviour");
		right.toggle("Dispensable", "Dispensers can equip this item onto nearby entities.", dispensable, v -> dispensable = v);
		right.toggle("Swappable", "Right-click with the item swaps it with the equipped one.", swappable, v -> swappable = v);
		right.toggle("Damage on hurt", "Loses durability when the wearer takes damage (like armor).", damageOnHurt, v -> damageOnHurt = v);
		right.toggle("Equip on interact", "Right-clicking an entity equips the item onto it (like saddles).", equipOnInteract, v -> equipOnInteract = v);
		right.gap(4);
		right.heading("Shearing");
		right.toggle("Can be sheared off", "Shears can remove this item from an entity.", canBeSheared, v -> canBeSheared = v);
		right.dropdown("Shearing sound", "Sound played when the item is sheared off.", Choices.sounds(), Choices.id(shearingSound),
			Choices.shortId(shearingSound), true, e -> {
				Holder<SoundEvent> h = sound(e.id());
				if (h != null) shearingSound = h;
			});
		int rightClamped = rightPane.finish(right.y(), rightScroll, v -> { rightScroll = v; this.init(); });
		if (leftClamped != leftScroll || rightClamped != rightScroll) {
			leftScroll = leftClamped;
			rightScroll = rightClamped;
			this.init();
		}
	}

	private void buildAllowedEntities(FormBuilder form) {
		String current = allowedEntities.map(set -> set.unwrapKey().map(t -> "Tag #" + Choices.shortId(t.location().toString()))
			.orElse(set.size() + " entity type(s)")).orElse("Any entity");
		form.note("Currently: " + current);
		int x = form.x();
		int w = form.width();
		int third = (w - 8) / 3;
		leftAdd.accept(FormBuilder.actionDropdown(this.font, x, form.y(), third, "entity type", entityOptions(), "+ Entity", true, e -> {
			Identifier id = Identifier.tryParse(e.id());
			if (id == null) return;
			Optional<Holder.Reference<EntityType<?>>> h = BuiltInRegistries.ENTITY_TYPE.get(id);
			if (h.isEmpty()) return;
			List<Holder<EntityType<?>>> list = new ArrayList<>();
			allowedEntities.filter(s -> s.unwrapKey().isEmpty()).ifPresent(s -> s.forEach(list::add));
			if (!list.contains(h.get())) list.add(h.get());
			allowedEntities = Optional.of(HolderSet.direct(list));
		}).withTooltipText("Add one entity type that may wear the item"));
		leftAdd.accept(FormBuilder.actionDropdown(this.font, x + third + 4, form.y(), third, "entity tag",
			Choices.tags(registries, Registries.ENTITY_TYPE), "Use tag", true, e -> {
				Identifier id = Identifier.tryParse(e.id().startsWith("#") ? e.id().substring(1) : e.id());
				if (id == null) return;
				TagKey<EntityType<?>> tag = TagKey.create(Registries.ENTITY_TYPE, id);
				registries.lookup(Registries.ENTITY_TYPE).flatMap(l -> l.get(tag)).ifPresent(named -> allowedEntities = Optional.of(named));
			}).withTooltipText("Allow a whole entity tag instead"));
		leftAdd.accept(new StyledButton(x + (third + 4) * 2, form.y(), w - (third + 4) * 2, 18, Component.literal("Any"), () -> {
			allowedEntities = Optional.empty();
			this.init();
		}).withTooltipText("Remove the restriction"));
		form.gap(22);
		allowedEntities.filter(s -> s.unwrapKey().isEmpty()).ifPresent(set -> {
			List<Holder<EntityType<?>>> list = set.stream().toList();
			for (int i = 0; i < list.size(); i++) {
				int idx = i;
				leftAdd.accept(new TextLabel(x + 4, form.y(), w - 30, 18, Component.literal("• " + list.get(i).value().getDescription().getString()), COL_TEXT));
				leftAdd.accept(new StyledButton(x + w - 22, form.y(), 22, 18, Component.literal("×"), () -> {
					List<Holder<EntityType<?>>> next = new ArrayList<>(list);
					next.remove(idx);
					allowedEntities = next.isEmpty() ? Optional.empty() : Optional.of(HolderSet.direct(next));
					this.init();
				}, 0xFFF87171).withTooltipText("Remove"));
				form.gap(20);
			}
		});
	}

	private static List<RegistrySearchList.Entry> assetOptions() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		out.add(RegistrySearchList.Entry.of(NONE, "None (no worn model)"));
		for (Field f : EquipmentAssets.class.getFields()) {
			if (!Modifier.isStatic(f.getModifiers()) || f.getType() != ResourceKey.class || "ROOT_ID".equals(f.getName())) continue;
			try {
				Object v = f.get(null);
				if (v instanceof ResourceKey<?> k) {
					out.add(RegistrySearchList.Entry.of(k.identifier().toString(), Choices.pretty(k.identifier().getPath())));
				}
			} catch (IllegalAccessException ignored) {
			}
		}
		return out;
	}

	private static List<RegistrySearchList.Entry> overlayOptions() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		out.add(RegistrySearchList.Entry.of(NONE, "None"));
		out.add(RegistrySearchList.Entry.of("minecraft:misc/pumpkinblur", "Carved pumpkin blur"));
		out.add(RegistrySearchList.Entry.of("minecraft:misc/powder_snow_outline", "Powder snow frost"));
		out.add(RegistrySearchList.Entry.of("minecraft:misc/vignette", "Vignette"));
		out.add(RegistrySearchList.Entry.of("minecraft:misc/spyglass_scope", "Spyglass scope"));
		out.add(RegistrySearchList.Entry.of("minecraft:misc/underwater", "Underwater"));
		return out;
	}

	private static List<RegistrySearchList.Entry> entityOptions() {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		for (Identifier id : BuiltInRegistries.ENTITY_TYPE.keySet()) {
			out.add(RegistrySearchList.Entry.of(id.toString(), BuiltInRegistries.ENTITY_TYPE.getValue(id).getDescription().getString()));
		}
		out.sort((a, b) -> a.displayName().compareToIgnoreCase(b.displayName()));
		return out;
	}

	private static Holder<SoundEvent> sound(String id) {
		Identifier rl = Identifier.tryParse(id);
		if (rl == null) return null;
		return BuiltInRegistries.SOUND_EVENT.get(rl).map(r -> (Holder<SoundEvent>) r)
			.orElseGet(() -> Holder.direct(SoundEvent.createVariableRangeEvent(rl)));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG_OUTER);
		graphics.outline(panelX, panelY, panelW, panelH, COL_BORDER);
		graphics.text(this.font, "Equippable Studio", panelX + 10, panelY + 13, COL_TEXT);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		for (int x : new int[]{leftX, rightX}) {
			graphics.fill(x, colY, x + colW, colY + colH, COL_BG_PANE);
			graphics.outline(x, colY, colW, colH, COL_BORDER);
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (leftPane != null) {
			leftPane.renderScrollbar(graphics, leftScroll);
		}
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (leftPane != null && leftPane.contains(mouseX, mouseY) && leftPane.maxScroll() > 0) {
			int next = leftPane.scrollBy(leftScroll, scrollY);
			if (next != leftScroll) {
				leftScroll = next;
				this.init();
			}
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
}
