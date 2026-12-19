package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.HydrologyManager;
import com.AdamNew.dynamicwaters.RiverIce;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Biome.class)
public class BiomeFreezeMixin {
    @Inject(method = "shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z",
            at = @At("RETURN"), cancellable = true)
    private void dynamicwaters$runningWaterStaysOpen(LevelReader level, BlockPos pos, boolean mustBeAtEdge,
                                                     CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) {
            if (Config.MOUNTAIN_RIVER_ICE.get() == Config.MountainRiverIce.FULL && freezesRunning(level, pos)) {
                cir.setReturnValue(true);
            }
            return;
        }
        if (RiverIce.staysOpen(level, pos)) cir.setReturnValue(false);
    }

    private boolean freezesRunning(LevelReader level, BlockPos pos) {
        if (com.AdamNew.dynamicwaters.platform.Compat.warmEnoughToRain((Biome) (Object) this, pos)) return false;
        if (pos.getY() < level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight()) return false;
        if (level.getBrightness(LightLayer.BLOCK, pos) >= 10) return false;
        final FluidState fluid = level.getFluidState(pos);
        if (!fluid.is(FluidTags.WATER) || fluid.isSource() || !(level.getBlockState(pos).getBlock() instanceof LiquidBlock)) {
            return false;
        }
        if (!RiverIce.riversHere(level) || RiverIce.wideWater(level, pos)) return false;
        final int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        return HydrologyManager.isMountainRiverWater(x, y, z) || HydrologyManager.nearMountainFall(x, y, z);
    }
}
