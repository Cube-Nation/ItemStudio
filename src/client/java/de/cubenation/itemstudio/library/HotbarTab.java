package de.cubenation.itemstudio.library;

/**
 * The creative screen, to show changed hotbars at once in its tab of saved hotbars. An interface of our own instead of a
 * static accessor mixin: those lose their code when classes are replaced while the game runs (hotswap) and throw then.
 */
public interface HotbarTab {
	/** Fills the tab again if it is open. */
	void itemstudio$refreshHotbars();
}
