package de.cubenation.itemstudio.editor;

import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.ui.Choices;
import de.cubenation.itemstudio.ui.EntityDataStudioScreen;
import de.cubenation.itemstudio.ui.FormBuilder;
import de.cubenation.itemstudio.ui.NbtStudioScreen;
import de.cubenation.itemstudio.ui.PickerScreen;
import de.cubenation.itemstudio.ui.StyledButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.ArrayList;
import java.util.List;

/**
 * Editor for {@code entity_data} and {@code block_entity_data}: the type ({@code id}) is picked from a list, the rest
 * of the data is edited in the NBT Studio or as SNBT. Without a value the type the item would spawn or place is
 * suggested (spawn egg type, entity or block entity with the item's id, block entity of the item's block).
 */
final class TypedEntityDataModule implements ComponentEditorModule {
	private String typeId;
	private CompoundTag data = new CompoundTag();
	private String snbtError;

	@Override
	public boolean supports(DataComponentType<?> type, Object currentValue) {
		return type == DataComponents.ENTITY_DATA || type == DataComponents.BLOCK_ENTITY_DATA;
	}

	private static boolean isEntity(EditorContext ctx) {
		return ctx.type() == DataComponents.ENTITY_DATA;
	}

	private static Registry<?> registry(EditorContext ctx) {
		return isEntity(ctx) ? BuiltInRegistries.ENTITY_TYPE : BuiltInRegistries.BLOCK_ENTITY_TYPE;
	}

	@Override
	public void build(EditorContext ctx, int x, int y, int width, int height) {
		snbtError = null;
		if (ctx.currentValue() instanceof TypedEntityData<?> current) {
			typeId = typeLocked(ctx) ? defaultTypeId(ctx) : idOf(registry(ctx), current.type());
			data = current.copyTagWithoutId();
		} else {
			typeId = defaultTypeId(ctx);
			data = new CompoundTag();
		}

		int typeW = Math.min(width, 200);
		boolean locked = typeLocked(ctx);
		StyledButton typeBtn = new StyledButton(x, y + 12, typeW, 18,
			Component.literal(typeId == null ? "Choose type…" : Choices.pretty(Choices.shortId(typeId)) + "  ▾"), () ->
			PickerScreen.open(isEntity(ctx) ? "Entity type" : "Block entity type", "Search…", typeEntries(ctx), typeId, false, pick -> {
				typeId = pick.id();
				commit(ctx, true);
			}));
		typeBtn.withTooltipText(locked
			? "This item always places this type; data for another type would be ignored. Spawn eggs can spawn any entity."
			: (isEntity(ctx) ? "Entity" : "Block entity") + " type stored as \"id\"" + (typeId == null ? "" : ": " + typeId));
		typeBtn.active = !locked;
		ctx.addWidget().accept(typeBtn);

		int nbtX = x + typeW + 4;
		if (nbtX + 60 <= x + width) {
			ctx.addWidget().accept(new StyledButton(nbtX, y + 12, x + width - nbtX, 18, Component.literal("✦ NBT Studio…"), () -> {
				Minecraft mc = Minecraft.getInstance();
				mc.gui.setScreen(new NbtStudioScreen(mc.gui.screen(), ComponentCodecHelper.getShortComponentId(ctx.type()) + " (" + Choices.shortId(typeId == null ? "?" : typeId) + ")",
					data.copy(), updated -> {
						data = isEntity(ctx) && typeId != null ? de.cubenation.itemstudio.entity.EntityFields.clean(Identifier.parse(typeId).getPath(), updated) : updated.copy();
						commit(ctx, true);
					}));
			}, 0xFF38BDF8).withTooltipText("Edit the data in the tree editor (without \"id\", which the type button sets)"));
		}

		int extra = isEntity(ctx) ? 22 : 0;
		if (isEntity(ctx)) {
			ctx.addWidget().accept(new StyledButton(x, y + 34, width, 18, Component.literal("✦ Open Entity Studio…"), () -> {
				Object type = typeId == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.tryParse(typeId)).orElse(null);
				if (!(type instanceof EntityType<?> et)) {
					ctx.setStatusMessage().accept("Choose the entity type first.");
					return;
				}
				Minecraft mc = Minecraft.getInstance();
				mc.gui.setScreen(new EntityDataStudioScreen(mc.gui.screen(), ctx.registries(), et, data.copy(), !typeLocked(ctx), (newType, updated) -> {
					typeId = idOf(BuiltInRegistries.ENTITY_TYPE, newType);
					data = updated.copy();
					commit(ctx, true);
				}));
			}, 0xFFA78BFA).withTooltipText("Name, behaviour, size, variants, armor stand and mannequin settings with a live preview"));
		}
		int boxY = y + 58 + extra;
		FastMultiLineEditBox snbtBox = FastMultiLineEditBox.create(ctx.font(), x, boxY, width, Math.max(40, height - (boxY - y)),
			Component.literal("{}"), Component.literal("SNBT"));
		snbtBox.setValue(current(ctx) == null ? "" : ComponentCodecHelper.encodeToSnbt(ctx.type(), current(ctx), ctx.registries()));
		snbtBox.setValueListener(text -> {
			var parsed = ComponentCodecHelper.decodeFromSnbt(ctx.type(), text.trim(), ctx.registries());
			if (parsed.result().isPresent() && parsed.result().get() instanceof TypedEntityData<?> typed) {
				typeId = idOf(registry(ctx), typed.type());
				data = typed.copyTagWithoutId();
				snbtError = null;
				ctx.onValueChanged().accept(typed);
			} else {
				snbtError = parsed.error().map(e -> e.message()).orElse("Invalid SNBT");
			}
		});
		ctx.addWidget().accept(snbtBox);
	}

	/** The value for the current type and data, or null while no type is chosen. */
	private Object current(EditorContext ctx) {
		if (typeId == null) return null;
		Object type = registry(ctx).getOptional(Identifier.tryParse(typeId)).orElse(null);
		return type == null ? null : TypedEntityData.of(type, data);
	}

	private void commit(EditorContext ctx, boolean rebuild) {
		Object value = current(ctx);
		if (value == null) return;
		if (rebuild) ctx.commitAndRebuild(value);
		else ctx.onValueChanged().accept(value);
	}

	@Override
	public void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
		graphics.text(ctx.font(), isEntity(ctx) ? "Entity spawned by this item:" : "Block entity data when placed:", x, y, 0xFF94A3B8);
		int extra = isEntity(ctx) ? 22 : 0;
		String warning = opOnlyWarning(ctx);
		if (warning != null) {
			graphics.text(ctx.font(), FormBuilder.cut(ctx.font(), warning, width), x, y + 34 + extra, 0xFFFBBF24);
		}
		if (snbtError == null) {
			graphics.text(ctx.font(), "SNBT with \"id\" (applied while you type):  ✓", x, y + 46 + extra, 0xFF4ADE80);
		} else {
			graphics.text(ctx.font(), FormBuilder.cut(ctx.font(), "✗ " + ComponentCodecHelper.shortError(snbtError), width), x, y + 46 + extra, 0xFFF87171);
		}
	}

	private String opOnlyWarning(EditorContext ctx) {
		if (typeId == null) return null;
		Object type = registry(ctx).getOptional(Identifier.tryParse(typeId)).orElse(null);
		boolean opOnly = type instanceof EntityType<?> e ? e.onlyOpCanSetNbt()
			: type instanceof BlockEntityType<?> b && b.onlyOpCanSetNbt();
		return opOnly ? "⚠ The server only applies this data for operators." : null;
	}

	private static String idOf(Registry<?> registry, Object value) {
		@SuppressWarnings({"unchecked", "rawtypes"})
		Identifier id = ((Registry) registry).getKey(value);
		return id == null ? null : id.toString();
	}

	/** Items other than spawn eggs only accept data for the type they place. */
	private static boolean typeLocked(EditorContext ctx) {
		if (!isEntity(ctx)) return false;
		ItemStack stack = ctx.stack().get();
		return !(stack.getItem() instanceof SpawnEggItem)
			&& (defaultTypeId(ctx) != null || de.cubenation.itemstudio.entity.EntityFields.placesEntityItself(stack));
	}

	/** The type the item would use without data, if it can be told from the item. */
	private static String defaultTypeId(EditorContext ctx) {
		ItemStack stack = ctx.stack().get();
		Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (isEntity(ctx)) {
			if (stack.getItem() instanceof SpawnEggItem) {
				return idOf(BuiltInRegistries.ENTITY_TYPE, SpawnEggItem.getType(stack));
			}
			EntityType<?> implied = de.cubenation.itemstudio.entity.EntityFields.impliedType(stack);
			return implied == null ? null : idOf(BuiltInRegistries.ENTITY_TYPE, implied);
		}
		if (BuiltInRegistries.BLOCK_ENTITY_TYPE.containsKey(itemId)) {
			return itemId.toString();
		}
		if (stack.getItem() instanceof BlockItem block) {
			for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
				if (type.isValid(block.getBlock().defaultBlockState())) {
					return idOf(BuiltInRegistries.BLOCK_ENTITY_TYPE, type);
				}
			}
		}
		return null;
	}

	private static List<de.cubenation.itemstudio.editor.RegistrySearchList.Entry> typeEntries(EditorContext ctx) {
		List<RegistrySearchList.Entry> out = new ArrayList<>();
		if (isEntity(ctx)) {
			for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
				Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
				String name = type.getDescription().getString();
				ItemStack icon = SpawnEggItem.byId(type).map(h -> new ItemStack(h.value()))
					.orElseGet(() -> new ItemStack(BuiltInRegistries.ITEM.getValue(id)));
				out.add(icon.isEmpty() ? RegistrySearchList.Entry.of(id.toString(), name) : RegistrySearchList.Entry.ofItem(id.toString(), name, icon));
			}
		} else {
			for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
				Identifier id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type);
				out.add(RegistrySearchList.Entry.of(id.toString(), Choices.pretty(id.getPath())));
			}
		}
		out.sort((a, b) -> a.displayName().compareToIgnoreCase(b.displayName()));
		return out;
	}
}
