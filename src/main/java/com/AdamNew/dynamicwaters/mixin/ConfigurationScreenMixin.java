package com.AdamNew.dynamicwaters.mixin;

import net.minecraft.client.gui.screens.Screen;
//? if <1.21.11 {
import net.minecraft.client.renderer.CubeMap;
import net.minecraft.client.renderer.PanoramaRenderer;
import net.minecraft.resources.ResourceLocation;
import com.AdamNew.dynamicwaters.DynamicWaters;
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.AdamNew.dynamicwaters.Config;

@Mixin(Screen.class)
public abstract class ConfigurationScreenMixin {
    //? if >=1.21.11 {
    /*//? if >=26 {
    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    //?} else {
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    //?}
    private void onRenderBackground(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (!dynamicwaters$panoramaHere()) return;
        final Screen screen = (Screen) (Object) this;
        com.AdamNew.dynamicwaters.client.gui.DWPanorama.extract(graphics, screen.width, screen.height);
    *///?} else if >=1.20.5 {
    @Inject(method = {"renderBackground", "m_280273_"}, at = @At("HEAD"), cancellable = true)
    private void onRenderBackground(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (!dynamicwaters$panoramaHere()) return;
        final Screen screen = (Screen) (Object) this;

        dynamicwaters$panorama().render(graphics, 0, 0, partialTick, com.AdamNew.dynamicwaters.client.gui.DWScreen.panoramaTurn());
    //?} else {
    /*@Inject(method = {"renderBackground", "m_280273_"}, at = @At("HEAD"), cancellable = true)
    private void onRenderBackground(net.minecraft.client.gui.GuiGraphics graphics, CallbackInfo ci) {
        if (!dynamicwaters$panoramaHere()) return;
        final Screen screen = (Screen) (Object) this;
        dynamicwaters$panorama().render(net.minecraft.client.Minecraft.getInstance().getDeltaFrameTime(), 1.0F);
    *///?}

        graphics.fill(0, 0, screen.width, screen.height, 0xAA000000);
        ci.cancel();
    }

    @org.spongepowered.asm.mixin.Unique
    private boolean dynamicwaters$panoramaHere() {
        final String className = ((Screen) (Object) this).getClass().getSimpleName();
        return (className.contains("Config") || className.contains("Configuration"))
                && Config.CUSTOM_MAIN_MENU_PANORAMA != null && Config.CUSTOM_MAIN_MENU_PANORAMA.get();
    }

    //? if <1.21.11 {
    private static PanoramaRenderer DYNAMIC_WATERS_PANORAMA;

    @org.spongepowered.asm.mixin.Unique
    private static PanoramaRenderer dynamicwaters$panorama() {
        if (DYNAMIC_WATERS_PANORAMA == null) {
            CubeMap customCubeMap = new CubeMap(ResourceLocation.fromNamespaceAndPath(DynamicWaters.MODID, "textures/gui/title/background/panorama"));
            DYNAMIC_WATERS_PANORAMA = new PanoramaRenderer(customCubeMap);
        }
        return DYNAMIC_WATERS_PANORAMA;
    }
    //?}
}
