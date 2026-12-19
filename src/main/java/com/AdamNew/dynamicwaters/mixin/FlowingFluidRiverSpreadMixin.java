package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.FlowingFluidsCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlowingFluid.class)
public abstract class FlowingFluidRiverSpreadMixin {
    @Inject(method = "spreadTo", at = @At("HEAD"), cancellable = true, require = 0)
    private void dynamicwaters$riverWaterStaysIn(LevelAccessor level, BlockPos pos, BlockState state, Direction direction,
            FluidState fluid, CallbackInfo ci) {
        if (!FlowingFluidsCompat.maySpreadTo(pos)) ci.cancel();
    }
}
