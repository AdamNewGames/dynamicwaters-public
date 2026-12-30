package com.AdamNew.dynamicwaters.mixin;

import net.minecraft.client.gui.screens.TitleScreen;
//? if <1.21.11 {
import net.minecraft.client.renderer.CubeMap;
import net.minecraft.client.renderer.PanoramaRenderer;
//?}
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.DynamicWaters;

@Mixin(TitleScreen.class)
public class TitleScreenMixin {
    //? if >=1.21.11 {
    /*    //? if >=26 {
    @Inject(method = "extractRenderState", at = @At("HEAD"))
    //?} else {
    @Inject(method = "render", at = @At("HEAD"))
    //?}
    private void onRenderPanorama(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        com.AdamNew.dynamicwaters.client.gui.ConfigLab.open((TitleScreen) (Object) this);
        if (Config.CUSTOM_MAIN_MENU_PANORAMA != null && Config.CUSTOM_MAIN_MENU_PANORAMA.get()) {
            com.AdamNew.dynamicwaters.client.gui.DWPanorama.want();
        }
    }
    *///?} else {
    private static PanoramaRenderer DYNAMIC_WATERS_PANORAMA;
    //?}

    //? if >=1.21.11 {
    //?} else if >=1.20.5 {
    @Inject(method = {"renderPanorama", "m_280039_"}, at = @At("HEAD"), cancellable = true)
    private void onRenderPanorama(net.minecraft.client.gui.GuiGraphics graphics, float partialTick, CallbackInfo ci) {
        com.AdamNew.dynamicwaters.client.gui.ConfigLab.open((TitleScreen) (Object) this);
        if (Config.CUSTOM_MAIN_MENU_PANORAMA != null && Config.CUSTOM_MAIN_MENU_PANORAMA.get()) {
            if (DYNAMIC_WATERS_PANORAMA == null) {
                CubeMap customCubeMap = new CubeMap(ResourceLocation.fromNamespaceAndPath(DynamicWaters.MODID, "textures/gui/title/background/panorama"));
                DYNAMIC_WATERS_PANORAMA = new PanoramaRenderer(customCubeMap);
            }
            DYNAMIC_WATERS_PANORAMA.render(graphics, 0, 0, partialTick, com.AdamNew.dynamicwaters.client.gui.DWScreen.panoramaTurn());
            ci.cancel();
        }
    }
    //?} else {
    /*@org.spongepowered.asm.mixin.injection.Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/PanoramaRenderer;render(FF)V"))
    private void onRenderPanorama(PanoramaRenderer vanilla, float partialTick, float alpha) {
        com.AdamNew.dynamicwaters.client.gui.ConfigLab.open((TitleScreen) (Object) this);
        if (Config.CUSTOM_MAIN_MENU_PANORAMA != null && Config.CUSTOM_MAIN_MENU_PANORAMA.get()) {
            if (DYNAMIC_WATERS_PANORAMA == null) {
                CubeMap customCubeMap = new CubeMap(ResourceLocation.fromNamespaceAndPath(DynamicWaters.MODID, "textures/gui/title/background/panorama"));
                DYNAMIC_WATERS_PANORAMA = new PanoramaRenderer(customCubeMap);
            }
            DYNAMIC_WATERS_PANORAMA.render(partialTick, alpha);
        } else {
            vanilla.render(partialTick, alpha);
        }
    }
    *///?}
}
