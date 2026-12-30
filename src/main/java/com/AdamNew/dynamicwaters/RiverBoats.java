package com.AdamNew.dynamicwaters;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class RiverBoats {
    private RiverBoats() {
    }

    private static final double STEP_OVER = 1.75;

    public static double stepSurface(Entity boat) {
        final Level level = boat.level();
        if (!HydrologyManager.riversIn(level)) return Double.NaN;
        final AABB box = boat.getBoundingBox();
        final double most = box.minY + STEP_OVER;
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        double surface = Double.NEGATIVE_INFINITY;
        for (int x = Mth.floor(box.minX); x < Mth.ceil(box.maxX); x++) {
            for (int z = Mth.floor(box.minZ); z < Mth.ceil(box.maxZ); z++) {
                for (int y = Mth.floor(most); y >= Mth.floor(box.minY); y--) {
                    final FluidState water = level.getFluidState(at.set(x, y, z));
                    if (water.isEmpty()) continue;
                    surface = Math.max(surface, y + water.getHeight(level, at));
                    break;
                }
            }
        }
        if (!(surface > box.minY) || surface > most) return Double.NaN;
        return HydrologyManager.getRiverFlow(boat.getBlockX(), boat.getBlockY(), boat.getBlockZ(), level).equals(Vec3.ZERO)
                ? Double.NaN : surface;
    }
}
