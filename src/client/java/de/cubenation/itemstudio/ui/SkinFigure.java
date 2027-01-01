package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.storage.TagValueInput;

/** The whole skin of a player profile, shown on a mannequin. */
public final class SkinFigure implements EntityPreview.Model {
	private final CompoundTag profile;
	private CompoundTag shown;
	private Entity mannequin;
	private boolean failed;

	/** @param profile the tag that is edited: changes to it show up by themselves */
	public SkinFigure(CompoundTag profile) {
		this.profile = profile;
	}

	@Override
	public void draw(GuiGraphicsExtractor graphics, EntityPreview view, int x0, int y0, int x1, int y1) {
		if (failed) return;
		try {
			if (!profile.equals(shown)) load();
			if (mannequin != null) view.render(graphics, x0, y0, x1, y1, Math.min((x1 - x0) / 1.05f, (y1 - y0) / 2.1f), mannequin);
		} catch (RuntimeException e) {
			// a broken renderer must not take the screen down
			failed = true;
		}
	}

	private void load() {
		shown = profile.copy();
		var level = Minecraft.getInstance().level;
		if (level == null) return;
		// always a new one, else the last skin stays when the owner is removed
		mannequin = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.LOAD);
		if (mannequin == null) return;
		mannequin.setId(-1); // the renderer asks for an id, which only entities in the world have
		CompoundTag data = new CompoundTag();
		if (!shown.isEmpty()) data.put("profile", shown.copy());
		data.putBoolean("hide_description", true);
		mannequin.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data));
	}
}
