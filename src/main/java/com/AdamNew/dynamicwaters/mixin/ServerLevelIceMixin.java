package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.RiverIce;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ServerLevel.class)
public abstract class ServerLevelIceMixin {
    //? if >=1.21 {
    @ModifyArg(method = "tickPrecipitation", require = 0, index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    //?} else {
    /*@ModifyArg(method = "tickChunk", require = 0, index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    *///?}
    private BlockState dynamicwaters$runningWaterStaysOpen(BlockPos pos, BlockState state) {
        if (!state.is(Blocks.ICE)) return state;
        final ServerLevel level = (ServerLevel) (Object) this;
        return RiverIce.staysOpen(level, pos) ? level.getBlockState(pos) : state;
    }
}
