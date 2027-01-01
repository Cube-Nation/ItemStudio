package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.ComponentCodecHelper;
import de.cubenation.itemstudio.editor.RegistrySearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Form for a player profile (owner name or UUID with Mojang lookup, custom skin, resource pack override), used for
 * the player head {@code profile} component and for the profile of a mannequin. Works on the profile as NBT.
 * Keeps the lookup status between rebuilds, so use one instance per editor.
 */
public final class ProfileForm {
	private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_]{1,16}");

	/** Stores the changed profile tag; {@code rebuild} asks for the form to be built again. */
	public interface Commit {
		void accept(CompoundTag tag, boolean rebuild);
	}

	/** Adds the owner, custom skin and resource pack fields for the profile {@code tag} to the form. */
	public void build(FormBuilder form, Font font, Consumer<AbstractWidget> add, HolderLookup.Provider registries, CompoundTag tag, Commit commit) {
		int x = form.x();
		int width = form.width();
		form.heading("Owner");

		String owner = tag.getString("name").orElse("");
		if (owner.isEmpty() && tag.get("id") instanceof IntArrayTag ia && ia.getAsIntArray().length == 4) {
			owner = UUIDUtil.uuidFromIntArray(ia.getAsIntArray()).toString();
		}
		// the lookup status survives the rebuild after a pick, as long as the owner is still the looked-up one
		if (statusFor == null || !statusFor.equalsIgnoreCase(owner)) {
			statusFor = null;
			detected[0] = describe(owner);
		}
		String pickLabel = width >= 230 ? "Online players" : "Online";
		int pickW = font.width(pickLabel) + 26;
		int fy = form.y();
		EditBox box = new EditBox(font, x, fy, width - pickW - 2, 18, Component.literal("Owner"));
		box.setMaxLength(40);
		FormBuilder.hint(box, "Player name or UUID");
		box.setValue(owner);
		box.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
			"Name (e.g. Notch) or UUID, with or without dashes. The profile and skin are fetched from Mojang "
				+ "and stored on the item, so the head keeps its skin everywhere.")));
		box.setResponder(v -> {
			statusFor = null;
			detected[0] = describe(v);
			// wait until typing pauses, so partial names are not looked up (Mojang rate-limits lookups)
			int gen = ++fetchGen;
			java.util.concurrent.CompletableFuture.delayedExecutor(600, java.util.concurrent.TimeUnit.MILLISECONDS)
				.execute(() -> Minecraft.getInstance().execute(() -> {
					if (gen == fetchGen) resolveOwner(registries, commit, tag, v.trim(), null, gen, false);
				}));
		});
		add.accept(box);
		add.accept(FormBuilder.actionDropdown(font, x + width - pickW, fy, pickW, "player", Choices.onlinePlayers(), pickLabel, false, e -> {
			String[] p = e.id().split("\\|", 2);
			resolveOwner(registries, commit, tag, p[0], p.length > 1 ? RichTextDocument.parseFlexibleUuid(p[1]) : null, ++fetchGen, true);
		}).withTooltipText("Pick yourself or an online player"));
		form.gap(22);
		form.dynamicNote(() -> Component.literal(detected[0]));

		form.heading("Custom skin (optional)");
		String texValue = textureValue(tag);
		form.text("Texture value", "Base64 \"Value\" from a head database (e.g. minecraft-heads.com), or a "
				+ "http://textures.minecraft.net/texture/… URL. Shows that skin without needing the player. Leave empty to use the owner's skin; choosing a new owner replaces it with theirs.",
			texValue, "Paste value or skin URL", 32767, v -> {
				setTexture(tag, v.trim());
				commit.accept(tag, false);
			});

		form.heading("Resource pack override (optional)");
		form.text("Texture", "Skin texture from a resource pack (namespace:path, e.g. minecraft:entity/player/wide/steve). Overrides the skin above.",
			tag.getString("texture").orElse(""), "namespace:path", 256, v -> {
				if (v.isBlank()) tag.remove("texture");
				else tag.putString("texture", v.trim());
				commit.accept(tag, false);
			});
		String model = tag.getString("model").orElse("");
		form.dropdown("Model", "Arm width of the skin (only matters for the texture override).",
			List.of(RegistrySearchList.Entry.of("", "Default"), RegistrySearchList.Entry.of("wide", "Wide (Steve)"),
				RegistrySearchList.Entry.of("slim", "Slim (Alex)")),
			model, model.isEmpty() ? "Default" : model, false, e -> {
				if (e.id().isEmpty()) tag.remove("model");
				else tag.putString("model", e.id());
				commit.accept(tag, true);
			});
	}

	private int fetchGen;
	/** Status line ("✔ Player name", "… Looking up", ...); kept by the module so a rebuild does not reset it. */
	private final String[] detected = {""};
	/** Owner the status belongs to (null = status is just the input check). */
	private String statusFor;

	/**
	 * Stores the owner and fetches the full profile (UUID, exact name, signed skin) from Mojang. Until the answer
	 * arrives, the item holds the plain name/UUID; if the lookup fails, that stays (the game may resolve it later).
	 */
	private void resolveOwner(HolderLookup.Provider registries, Commit commit, CompoundTag tag, String value, UUID knownId, int gen, boolean rebuild) {
		String desc = describe(value);
		if (value.isEmpty() || desc.startsWith("⚠")) {
			applyOwner(tag, value, knownId);
			commit.accept(tag, rebuild);
			detected[0] = desc;
			return;
		}
		// set before committing: a rebuild must keep showing the lookup
		statusFor = value;
		detected[0] = "… Looking up " + value + " at Mojang";
		applyOwner(tag, value, knownId);
		commit.accept(tag, rebuild);
		// only a newer lookup cancels this one (not the picker closing or the editor rebuilding)
		ProfileFetcher.fetch(knownId != null ? knownId.toString() : value, result -> {
			if (gen != fetchGen) return;
			if (result.isEmpty()) {
				detected[0] = "⚠ No Minecraft account found for " + value + " (kept as typed)";
				return;
			}
			var resolved = net.minecraft.world.item.component.ResolvableProfile.createResolved(result.get());
			Tag enc = ComponentCodecHelper.encodeToNbt(DataComponents.PROFILE, resolved, registries).result().orElse(null);
			if (!(enc instanceof CompoundTag full)) return;
			// the texture box shows a pasted value: rebuild below so it doesn't keep showing the replaced one
			boolean hadPasted = !textureValue(tag).isEmpty();
			tag.remove("name");
			tag.remove("id");
			for (String k : new String[]{"name", "id"}) {
				if (full.get(k) != null) tag.put(k, full.get(k).copy());
			}
			// a new owner was chosen, so their skin replaces any texture value (also a pasted one);
			// a texture pasted after this stays until the owner changes again
			if (full.get("properties") != null) tag.put("properties", full.get("properties").copy());
			else tag.remove("properties");
			statusFor = result.get().name();
			detected[0] = "✔ " + result.get().name() + ": profile and skin fetched";
			// rebuild so the owner field shows the exact name from Mojang
			commit.accept(tag, rebuild || hadPasted);
		});
	}

	private static String describe(String v) {
		String t = v == null ? "" : v.trim();
		if (t.isEmpty()) return "No owner: uses the custom skin below, or Steve/Alex.";
		if (RichTextDocument.parseFlexibleUuid(t) != null) return "✔ UUID";
		if (NAME.matcher(t).matches()) return "✔ Player name";
		return "⚠ Not a valid name (1–16 letters, digits, _) or UUID";
	}

	private static void applyOwner(CompoundTag tag, String value, UUID knownId) {
		tag.remove("name");
		tag.remove("id");
		// a skin fetched for the previous owner (signed by Mojang) no longer applies; a pasted custom skin stays
		if (tag.get("properties") instanceof ListTag l && hasSigned(l)) tag.remove("properties");
		UUID uuid = knownId != null ? knownId : RichTextDocument.parseFlexibleUuid(value);
		if (knownId != null || uuid == null) {
			if (NAME.matcher(value).matches()) tag.putString("name", value);
		}
		if (uuid != null) tag.put("id", new IntArrayTag(UUIDUtil.uuidToIntArray(uuid)));
	}

	private static boolean hasSigned(ListTag list) {
		for (Tag t : list) {
			if (t instanceof CompoundTag p && p.get("signature") != null) return true;
		}
		return false;
	}

	/** The pasted custom skin; a skin fetched from Mojang (signed) is not shown as "custom". */
	private static String textureValue(CompoundTag tag) {
		if (tag.get("properties") instanceof ListTag list && !hasSigned(list)) {
			for (Tag t : list) {
				if (t instanceof CompoundTag p && "textures".equals(p.getString("name").orElse(""))) {
					return p.getString("value").orElse("");
				}
			}
		}
		return "";
	}

	/** The base64 value of a skin; its URL is wrapped into the JSON the game expects. */
	static String textureOf(String v) {
		if (!v.startsWith("http://") && !v.startsWith("https://")) return v;
		return Base64.getEncoder().encodeToString(("{\"textures\":{\"SKIN\":{\"url\":\"" + v.replace("https://", "http://") + "\"}}}").getBytes(StandardCharsets.UTF_8));
	}

	/** Whether the game can read a skin out of this base64 value. */
	static boolean isTexture(String value) {
		try {
			return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8).contains("textures.minecraft.net/texture/");
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	/** Stores the base64 textures property; a skin URL is wrapped into the JSON the game expects. */
	private static void setTexture(CompoundTag tag, String v) {
		if (v.isEmpty()) {
			tag.remove("properties");
			return;
		}
		String value = textureOf(v);
		CompoundTag prop = new CompoundTag();
		prop.putString("name", "textures");
		prop.putString("value", value);
		ListTag list = new ListTag();
		list.add(prop);
		tag.put("properties", list);
	}
}
