package com.cneditclient.editor;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;

import java.util.function.Consumer;

/**
 * Contract for a modular component editor rendered inside the right pane of the Inspector screen.
 */
public interface ComponentEditorModule {
	boolean supports(DataComponentType<?> type, Object currentValue);

	void build(EditorContext ctx, int x, int y, int width, int height);

	default void renderExtras(GuiGraphicsExtractor graphics, EditorContext ctx, int x, int y, int width, int height, int mouseX, int mouseY) {
	}

	record EditorContext(
		Font font,
		HolderLookup.Provider registries,
		DataComponentType<?> type,
		Object currentValue,
		Consumer<AbstractWidget> addWidget,
		Consumer<Object> onValueChanged,
		Consumer<String> setStatusMessage
	) {
	}
}
