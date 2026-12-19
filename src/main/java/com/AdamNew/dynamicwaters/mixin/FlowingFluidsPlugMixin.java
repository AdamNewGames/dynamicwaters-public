package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.FlowingFluidsCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "traben.flowing_fluids.PlugWaterFeature", remap = false)
public abstract class FlowingFluidsPlugMixin {
    @Inject(method = "plugAround", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void dynamicwaters$riverWaterStaysOpen(@Coerce Object area, BlockPos source, BlockState sourceState,
            CallbackInfo ci) {
        if (!FlowingFluidsCompat.mayWallIn(source, sourceState)) ci.cancel();
    }
}
