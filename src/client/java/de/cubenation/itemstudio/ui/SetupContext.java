package de.cubenation.itemstudio.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;

import java.util.function.Consumer;

/** What a setup form needs from its screen: widgets go through {@code add}, {@code rebuild} re-lays out the form. */
public record SetupContext(Font font, Consumer<AbstractWidget> add, HolderLookup.Provider registries, Screen screen, Runnable rebuild) {
}
