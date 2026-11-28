package com.AdamNew.dynamicwaters.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
//? !forge {
import com.AdamNew.dynamicwaters.DistantHorizonsCompat;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
//?}

@Pseudo
@Mixin(targets = {
        "com.seibel.distanthorizons.common.wrappers.worldGeneration.DhRoughSurfaceGenerator_neoforge",
        "com.seibel.distanthorizons.common.wrappers.worldGeneration.DhRoughSurfaceGenerator" }, remap = false)
public abstract class DhRoughSurfaceMixin {
    //? !forge {
    @Unique
    private Object[] dynamicwaters$params;

    @Unique
    private Object[] dynamicwaters$params() {
        Object[] p = dynamicwaters$params;
        if (p == null) dynamicwaters$params = p = DistantHorizonsCompat.params(this);
        return p;
    }

    @ModifyVariable(method = "generateSurface", at = @At(value = "LOAD", ordinal = 0), name = "waterHeight", remap = false, require = 0)
    private int dynamicwaters$riverWater(int waterHeight, @Local(name = "surfaceHeight") int surfaceHeight,
            @Local(name = "blockX") int blockX, @Local(name = "blockZ") int blockZ, @Local(argsOnly = true) byte detailLevel) {
        return DistantHorizonsCompat.waterHeight(dynamicwaters$params(), waterHeight, surfaceHeight, blockX, blockZ, detailLevel);
    }

    @ModifyVariable(method = "generateSurface", at = @At(value = "LOAD", ordinal = 2), name = "surfaceHeight", remap = false, require = 0)
    private int dynamicwaters$riverBed(int surfaceHeight, @Local(name = "blockX") int blockX, @Local(name = "blockZ") int blockZ,
            @Local(argsOnly = true) byte detailLevel) {
        return DistantHorizonsCompat.surfaceHeight(dynamicwaters$params(), surfaceHeight, blockX, blockZ, detailLevel);
    }
    //?}
}
