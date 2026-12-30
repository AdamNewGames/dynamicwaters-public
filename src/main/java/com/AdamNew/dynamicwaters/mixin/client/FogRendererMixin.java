package com.AdamNew.dynamicwaters.mixin.client;

import com.AdamNew.dynamicwaters.client.ClearRiverWater;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//? if >=1.21.11 {
/*@Mixin(net.minecraft.client.renderer.fog.environment.WaterFogEnvironment.class)
public class FogRendererMixin {
    @Inject(method = "setupFog", at = @At("TAIL"))
    private void dynamicwaters$clearRiverWater(net.minecraft.client.renderer.fog.FogData fog, Camera camera,
            net.minecraft.client.multiplayer.ClientLevel level, float renderDistance,
            net.minecraft.client.DeltaTracker deltaTracker, CallbackInfo ci) {
        ClearRiverWater.apply(camera, renderDistance, fog);
    }
}
*///?} else {
@Mixin(net.minecraft.client.renderer.FogRenderer.class)
public class FogRendererMixin {
    @Inject(method = "setupFog", at = @At("TAIL"))
    private static void dynamicwaters$clearRiverWater(Camera camera, net.minecraft.client.renderer.FogRenderer.FogMode fogMode,
            float farPlaneDistance, boolean shouldCreateFog, float partialTick, CallbackInfo ci) {
        ClearRiverWater.apply(camera, farPlaneDistance);
    }
}
//?}
