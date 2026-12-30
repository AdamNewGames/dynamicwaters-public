package com.AdamNew.dynamicwaters.client.gui;

public final class Gfx {
    private Gfx() {
    }

    public static void above(net.minecraft.client.gui.GuiGraphics graphics, Runnable draw) {
        //? if >=1.21.11 {
        /*graphics.nextStratum();
        draw.run();
        *///?} else {
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 400.0F);
        draw.run();
        graphics.pose().popPose();
        //?}
    }

    //? if >=1.21.11 {
    /*    public static int opaque(int color) {
        return (color & 0xFC000000) == 0 ? color | 0xFF000000 : color;
    }

    public static void text(net.minecraft.client.gui.GuiGraphics out, net.minecraft.client.gui.Font font,
            String text, int x, int y, int color) {
        out.drawString(font, text, x, y, opaque(color), true);
    }

    public static void text(net.minecraft.client.gui.GuiGraphics out, net.minecraft.client.gui.Font font,
            String text, int x, int y, int color, boolean shadow) {
        out.drawString(font, text, x, y, opaque(color), shadow);
    }

    public static void text(net.minecraft.client.gui.GuiGraphics out, net.minecraft.client.gui.Font font,
            net.minecraft.network.chat.Component text, int x, int y, int color) {
        out.drawString(font, text, x, y, opaque(color), true);
    }

    public static void text(net.minecraft.client.gui.GuiGraphics out, net.minecraft.client.gui.Font font,
            net.minecraft.network.chat.Component text, int x, int y, int color, boolean shadow) {
        out.drawString(font, text, x, y, opaque(color), shadow);
    }

    public static void text(net.minecraft.client.gui.GuiGraphics out, net.minecraft.client.gui.Font font,
            net.minecraft.util.FormattedCharSequence text, int x, int y, int color) {
        out.drawString(font, text, x, y, opaque(color), true);
    }

    public static void text(net.minecraft.client.gui.GuiGraphics out, net.minecraft.client.gui.Font font,
            net.minecraft.util.FormattedCharSequence text, int x, int y, int color, boolean shadow) {
        out.drawString(font, text, x, y, opaque(color), shadow);
    }

    public static void centeredText(net.minecraft.client.gui.GuiGraphics out, net.minecraft.client.gui.Font font,
            String text, int x, int y, int color) {
        out.drawCenteredString(font, text, x, y, opaque(color));
    }

    public static void centeredText(net.minecraft.client.gui.GuiGraphics out, net.minecraft.client.gui.Font font,
            net.minecraft.network.chat.Component text, int x, int y, int color) {
        out.drawCenteredString(font, text, x, y, opaque(color));
    }

    public static void centeredText(net.minecraft.client.gui.GuiGraphics out, net.minecraft.client.gui.Font font,
            net.minecraft.util.FormattedCharSequence text, int x, int y, int color) {
        out.drawCenteredString(font, text, x, y, opaque(color));
    }
    *///?}
}
