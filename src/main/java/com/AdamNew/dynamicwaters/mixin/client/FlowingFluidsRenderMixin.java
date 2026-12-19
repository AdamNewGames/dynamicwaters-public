package com.AdamNew.dynamicwaters.mixin.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "traben.flowing_fluids.FFRiverFlowClient", remap = false)
public abstract class FlowingFluidsRenderMixin {
    @Inject(method = "alterRenderFlow", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void dynamicwaters$riverCurrentDrawn(Vec3 flow, BlockPos pos, FluidState state,
            CallbackInfoReturnable<Vec3> cir) {
        if (state.isSource() && (flow.x != 0.0 || flow.z != 0.0)) cir.setReturnValue(flow);
    }
}
