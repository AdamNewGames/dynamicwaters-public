package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.FlowingFluidsCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "traben.flowing_fluids.config.FFConfig", remap = false)
public abstract class FlowingFluidsConfigMixin {
    @Inject(method = "isFluidAllowed", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void dynamicwaters$riverWaterIsTheGames(CallbackInfoReturnable<Boolean> cir) {
        if (FlowingFluidsCompat.vanillaTick()) cir.setReturnValue(false);
    }
}
