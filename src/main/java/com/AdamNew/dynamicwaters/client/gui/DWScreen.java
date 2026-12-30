package com.AdamNew.dynamicwaters.client.gui;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public abstract class DWScreen extends Screen {
    protected DWScreen(Component title) {
        super(title);
    }

    private static final int ROOM_W = 600, ROOM_H = 320;

    protected boolean ownScale() {
        return true;
    }

    private static int gameScale() {
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        return mc.getWindow().calculateScale(mc.options.guiScale().get(), mc.isEnforceUnicode());
    }

    public static int screenScale() {
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        final com.mojang.blaze3d.platform.Window window = mc.getWindow();
        int scale = com.AdamNew.dynamicwaters.Config.CONFIG_SCREEN_SCALE.get();
        if (scale <= 0) {
            final int game = gameScale();
            scale = net.minecraft.util.Mth.clamp(Math.min(window.getWidth() / ROOM_W, window.getHeight() / ROOM_H),
                    Math.min(2, game), game);
        }
        return window.calculateScale(scale, mc.isEnforceUnicode());
    }

    public static int largestScale() {
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        return mc.getWindow().calculateScale(0, mc.isEnforceUnicode());
    }

    private void takeScale() {
        if (ownScale()) net.minecraft.client.Minecraft.getInstance().getWindow().setGuiScale(screenScale());
    }

    protected final void rescale() {
        takeScale();
        this.width = this.minecraft.getWindow().getGuiScaledWidth();
        this.height = this.minecraft.getWindow().getGuiScaledHeight();
        repositionElements();
    }

    @Override
    public void added() {
        super.added();
        takeScale();
    }

    @Override
    public void tick() {
        super.tick();
        if (ConfigLab.FOLDER != null) ConfigLab.tick(this);
    }

    @Override
    public void removed() {
        super.removed();
        net.minecraft.client.Minecraft.getInstance().getWindow().setGuiScale(gameScale());
    }

    //? if >=1.21.11 {
    /*@Override
    public void resize(int width, int height) {
        takeScale();
        final com.mojang.blaze3d.platform.Window window = net.minecraft.client.Minecraft.getInstance().getWindow();
        super.resize(window.getGuiScaledWidth(), window.getGuiScaledHeight());
    }
    *///?} else {
    @Override
    public void resize(net.minecraft.client.Minecraft mc, int width, int height) {
        takeScale();
        super.resize(mc, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
    }
    //?}

    public static float panoramaTurn() {
        //? if fabric && >=1.20.5 {
        /*return net.minecraft.client.Minecraft.getInstance().getTimer().getRealtimeDeltaTicks();
        *///?} else if fabric {
        /*return net.minecraft.client.Minecraft.getInstance().getDeltaFrameTime();
        *///?} else {
        return 1.0F;
        //?}
    }

    public final void tooltip(net.minecraft.client.gui.GuiGraphics graphics, java.util.List<net.minecraft.util.FormattedCharSequence> lines,
            int mouseX, int mouseY) {
        //? if >=1.21.11 {
        /*graphics.setTooltipForNextFrame(lines, mouseX, mouseY);
        *///?} else {
        setTooltipForNextRenderPass(lines);
        //?}
    }

    //? if >=26 {
    /*    @Override
    public final void extractBackground(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
    }

    public void renderBackground(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public final void extractRenderState(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        render(graphics, mouseX, mouseY, partialTick);
    }

    public void render(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }
    *///?}

    //? if >=1.21.11 {
    /*    private net.minecraft.client.input.MouseButtonEvent click;
    private boolean doubleClick;

    @Override
    public final boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        this.click = event;
        this.doubleClick = doubleClick;
        try {
            return mouseClicked(event.x(), event.y(), event.button());
        } finally {
            this.click = null;
        }
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        final int modifiers = click != null && click.button() == button ? click.modifiers() : 0;
        return super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(mouseX, mouseY,
                new net.minecraft.client.input.MouseButtonInfo(button, modifiers)), click != null && doubleClick);
    }
    *///?}

    //? if <1.20.5 {
    /*@Override
    public void render(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    public void renderBackground(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics);
    }

    @Override
    public final boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        return mouseScrolled(mouseX, mouseY, 0.0, delta);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return super.mouseScrolled(mouseX, mouseY, scrollY);
    }
    *///?}
}
