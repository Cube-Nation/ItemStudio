package de.cubenation.itemstudio.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** "Make item" tile: item icon, name, one-line description, "Edit" badge when the item already has this behaviour. */
public final class SetupTile extends AbstractWidget {
	public static final int HEIGHT = 34;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_BORDER = 0xFF334155;

	private final ItemSetup setup;
	private final ItemStack icon;
	private final boolean present;
	private final Runnable onOpen;
	public SetupTile(int x, int y, int w, ItemSetup setup, ItemStack base, Runnable onOpen) {
		super(x, y, w, HEIGHT, Component.literal(setup.name));
		this.setup = setup;
		this.onOpen = onOpen;
		ItemStack ic = SetupKit.proto(setup.iconItem);
		this.icon = ic.isEmpty() ? new ItemStack(Items.BARRIER) : ic;
		this.present = setup.isPresent(base);
		this.setTooltip(Tooltip.create(Component.literal(setup.name + "\n" + setup.description
			+ "\n\nWrites: " + String.join(", ", setup.writes())
			+ (present ? "\n\nThis item already has it: opens with its current values." : ""))));
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		onOpen.run();
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		int x = getX(), y = getY(), w = getWidth();
		boolean hover = this.isFocused() || this.isHovered();
		g.fill(x, y, x + w, y + HEIGHT, hover ? 0xFF1E293B : 0xFF111827);
		g.outline(x, y, w, HEIGHT, hover ? 0xFF60A5FA : (present ? 0xFF22C55E : COL_BORDER));
		g.item(icon, x + 6, y + 9);
		var font = Minecraft.getInstance().font;
		int textX = x + 28;
		int textW = w - 32;
		String badge = present ? "✔ Edit" : "";
		int badgeW = present ? font.width(badge) + 4 : 0;
		g.text(font, font.plainSubstrByWidth(setup.name, textW - badgeW), textX, y + 7, COL_TEXT);
		if (present) g.text(font, badge, x + w - badgeW - 2, y + 7, 0xFF4ADE80);
		String desc = setup.description;
		String shown = font.plainSubstrByWidth(desc, textW);
		if (shown.length() < desc.length()) shown = font.plainSubstrByWidth(desc, textW - font.width("…")) + "…";
		g.text(font, shown, textX, y + 19, FormBuilder.COL_MUTED);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
