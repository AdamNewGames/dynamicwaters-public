package com.AdamNew.dynamicwaters;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;

public final class RiverIce {
    private RiverIce() {
    }

    public static boolean staysOpen(LevelReader level, BlockPos pos) {
        final Config.MountainRiverIce ice = Config.MOUNTAIN_RIVER_ICE.get();
        if (ice == Config.MountainRiverIce.FULL || !riversHere(level)) return false;

        if (higherWaterBeside(level, pos)) return true;
        if (sea(level.getBiome(pos))) return false;
        final int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        if (HydrologyManager.nearLowlandFall(x, y, z)) return true;
        final boolean lowland = Config.dynamicNormalRivers()
                && HydrologyManager.inLowlandWater(x + 0.5, z + 0.5, SHALLOWS);
        if (lowland && (ice == Config.MountainRiverIce.OPEN || runsOffBeside(level, pos))) return true;
        if (wideWater(level, pos)) return false;
        return ice == Config.MountainRiverIce.OPEN && HydrologyManager.isMountainRiverWater(x, y, z)
                || HydrologyManager.nearMountainFall(x, y, z);
    }

    private static final double SHALLOWS = 4.0;

    public static boolean riverRuns(LevelReader level, BlockPos pos) {
        if (!riversHere(level) || sea(level.getBiome(pos))) return false;
        final int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        return HydrologyManager.nearLowlandFall(x, y, z) || !wideWater(level, pos)
                && (HydrologyManager.isMountainRiverWater(x, y, z) || HydrologyManager.nearMountainFall(x, y, z));
    }

    public static boolean riversHere(LevelReader level) {
        final Level home = level instanceof WorldGenRegion region ? region.getLevel() : level instanceof Level l ? l : null;
        return home != null && HydrologyManager.riversIn(home);
    }

    public static boolean wideWater(LevelReader level, BlockPos pos) {
        final Holder<Biome> biome = level.getBiome(pos);
        if (sea(biome)) return true;
        return (biome.is(BiomeTags.IS_RIVER) || RiverBiomeRules.gives(biome))
                && (!Config.dynamicNormalRivers() || HydrologyManager.inLowlandWater(pos.getX() + 0.5, pos.getZ() + 0.5));
    }

    private static boolean sea(Holder<Biome> biome) {
        return biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH);
    }

    private static boolean runsOffBeside(LevelReader level, BlockPos pos) {
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int k = 1; k <= 3; k++) {
                at.set(pos.getX() + d.getStepX() * k, pos.getY(), pos.getZ() + d.getStepZ() * k);
                if (!level.hasChunkAt(at)) break;
                final net.minecraft.world.level.block.state.BlockState state = level.getBlockState(at);
                if (state.getFluidState().is(FluidTags.WATER)) {
                    if (state.getFluidState().isSource()) continue;
                    return true;
                }
                if (state.is(net.minecraft.world.level.block.Blocks.ICE)) continue;
                if (state.isAir()) return true;
                break;
            }
        }
        return false;
    }

    private static boolean higherWaterBeside(LevelReader level, BlockPos pos) {
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int k = 1; k <= 2; k++) {
                at.set(pos.getX() + d.getStepX() * k, pos.getY() + 1, pos.getZ() + d.getStepZ() * k);
                if (!level.hasChunkAt(at)) break;
                if (level.getFluidState(at).is(FluidTags.WATER)) return true;
            }
        }
        return false;
    }
}
