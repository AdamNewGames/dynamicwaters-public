package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.terrain.PointMemo;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Climate.Sampler.class)
public abstract class ClimateSamplerMixin {
    @Inject(method = "sample", at = @At("HEAD"), cancellable = true)
    private void dynamicwaters$onceAtThePoint(int x, int y, int z, CallbackInfoReturnable<Climate.TargetPoint> cir) {
        final Climate.TargetPoint read = PointMemo.sampleFor((Climate.Sampler) (Object) this, x, y, z);
        if (read != null) cir.setReturnValue(read);
    }

    @Inject(method = "findSpawnPosition", at = @At("RETURN"))
    private void dynamicwaters$spawnFound(CallbackInfoReturnable<net.minecraft.core.BlockPos> cir) {
        com.AdamNew.dynamicwaters.HydrologyManager.spawnFound((Climate.Sampler) (Object) this, cir.getReturnValue());
    }
}
