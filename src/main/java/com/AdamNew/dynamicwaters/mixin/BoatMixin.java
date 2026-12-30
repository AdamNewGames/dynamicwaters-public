package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.RiverBoats;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(net.minecraft.world.entity.vehicle.Boat.class)
public abstract class BoatMixin {
    @Shadow
    private double waterLevel;

    @Inject(method = "getStatus", at = @At("RETURN"), cancellable = true)
    private void dynamicwaters$floatsUpSteps(CallbackInfoReturnable<net.minecraft.world.entity.vehicle.Boat.Status> cir) {
        final net.minecraft.world.entity.vehicle.Boat.Status status = cir.getReturnValue();
        if (status != net.minecraft.world.entity.vehicle.Boat.Status.UNDER_FLOWING_WATER
                && status != net.minecraft.world.entity.vehicle.Boat.Status.UNDER_WATER) return;
        final double surface = RiverBoats.stepSurface((Entity) (Object) this);
        if (Double.isNaN(surface)) return;
        this.waterLevel = surface;
        cir.setReturnValue(net.minecraft.world.entity.vehicle.Boat.Status.IN_WATER);
    }
}
