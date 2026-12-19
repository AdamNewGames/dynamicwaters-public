package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.FlowingFluidsCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class ServerLevelFluidMixin {
    @Inject(method = "tickFluid", at = @At("HEAD"), require = 0)
    private void dynamicwaters$riverTickStarts(BlockPos pos, Fluid fluid, CallbackInfo ci) {
        if (FlowingFluidsCompat.loaded()) FlowingFluidsCompat.tickStarts((ServerLevel) (Object) this, pos, fluid);
    }

    @Inject(method = "tickFluid", at = @At("RETURN"), require = 0)
    private void dynamicwaters$riverTickEnds(BlockPos pos, Fluid fluid, CallbackInfo ci) {
        if (FlowingFluidsCompat.loaded()) FlowingFluidsCompat.tickEnds();
    }
}
