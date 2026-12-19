package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.HydrologyManager;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.BlockColumn;
import net.minecraft.world.level.levelgen.SurfaceSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SurfaceSystem.class)
public abstract class SurfaceSystemMixin {
    @Inject(method = "erodedBadlandsExtension", at = @At("HEAD"), cancellable = true)
    private void dynamicwaters$noSpireOnCutGround(BlockColumn column, int x, int z, int height, LevelHeightAccessor level,
            CallbackInfo ci) {
        if (HydrologyManager.groundCutAt(x, z)) ci.cancel();
    }
}
