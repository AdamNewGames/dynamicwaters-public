package com.AdamNew.dynamicwaters.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.minecraft.client.gui.render.GuiRenderer", remap = false)
public class GuiRendererPanoramaMixin {
    //? if >=26 {
    /*@org.spongepowered.asm.mixin.injection.Redirect(method = "render", at = @org.spongepowered.asm.mixin.injection.At(
            value = "INVOKE", target = "Lnet/minecraft/client/renderer/CubeMap;render(FF)V"), remap = false)
    private void dynamicwaters$panorama(net.minecraft.client.renderer.CubeMap vanilla, float fov, float spin) {
        com.AdamNew.dynamicwaters.client.gui.DWPanorama.pick(vanilla).render(fov, spin);
    }
    *///?}
}
