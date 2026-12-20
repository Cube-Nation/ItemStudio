package de.cubenation.itemstudio.entity;

/**
 * Implemented on the client mannequin (mixin): takes over a finished skin lookup. The game does this in tick(),
 * which preview entities never get.
 */
public interface SkinPoller {
	void itemstudio$pollSkin();
}
