package com.AdamNew.dynamicwaters.client.gui;

import net.minecraft.client.gui.components.ObjectSelectionList;

public abstract class DWEntry<E extends DWEntry<E>> extends ObjectSelectionList.Entry<E> {
    //? if >=1.21.11 {
    /*@Override
    public final void renderContent(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, boolean hovering,
            float partialTick) {
        render(graphics, 0, getContentY(), getContentX(), getContentWidth(), getContentHeight(), mouseX, mouseY, hovering,
                partialTick);
    }

    public abstract void render(net.minecraft.client.gui.GuiGraphics graphics, int index, int top, int left, int width,
            int height, int mouseX, int mouseY, boolean hovering, float partialTick);

    @Override
    public final boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        return mouseClicked(event.x(), event.y(), event.button());
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return false;
    }
    *///?}
}
