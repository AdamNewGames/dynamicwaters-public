package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.river.RiverGraphEdge;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.List;

public final class RiverFalls {
    public static final int LEAST_DROP = 3, LEAST_MOUNTAIN_DROP = 5;

    private static final double FOOT = 1.5;

    private static final double BESIDE = 2.4, BEHIND = 1.6;

    private static final double LANDS = 4.0, LANDS_BESIDE = 1.0;

    private static final double LIP_BACK = 8.0;

    private static final boolean LAB = Boolean.getBoolean("dynamicwaters.labFalls");

    private RiverFalls() {
    }

    public record Fall(double x, double z, double dirX, double dirZ, double half, int low, int high) {
        public int drop() {
            return high - low;
        }

        public double out(double px, double pz) {
            final double dx = px - x, dz = pz - z;
            final double along = dx * dirX + dz * dirZ - FOOT, across = Math.abs(dz * dirX - dx * dirZ);
            return Math.hypot(along < 0.0 ? along * BEHIND : along, Math.max(0.0, across - half) * BESIDE);
        }

        public boolean landsOn(double px, double pz) {
            final double dx = px - x, dz = pz - z;
            final double along = dx * dirX + dz * dirZ, across = Math.abs(dz * dirX - dx * dirZ);
            return along > -1.5 && along < LANDS && across < half + LANDS_BESIDE;
        }
    }

    public static boolean overLip(double x, int y, double z) {
        final int sea = HydrologyManager.getSeaLevel();
        for (RiverGraphEdge e : MainRivers.riversAt(x, z)) {
            final float[] s = e.steps();
            if (s == null) continue;
            for (int k = 0; k + RiverGraphEdge.STEP_FLOATS <= s.length; k += RiverGraphEdge.STEP_FLOATS) {
                if (Math.abs(sea - 1 + Math.round(s[k + 3]) + Math.round(s[k + 2]) - y) > 1) continue;
                final double dx = x - s[k], dz = z - s[k + 1];
                final double along = dx * s[k + 4] + dz * s[k + 5], across = Math.abs(dz * s[k + 4] - dx * s[k + 5]);
                if (along > -LIP_BACK && along < LANDS && across < e.maxWaterRadius() + LANDS) return true;
            }
        }
        return false;
    }

    public static List<Fall> near(double x, double z, double within, ChunkGenerator generator, LevelHeightAccessor level,
            RandomState randomState) {
        final List<Fall> out = new ArrayList<>();
        lowland(out, x, z, within, generator, level, randomState);
        if (Config.ENABLE_watersheds.get()) mountain(out, x, z, within, generator, level, randomState);
        return out;
    }

    private static void lowland(List<Fall> out, double x, double z, double within, ChunkGenerator generator,
            LevelHeightAccessor level, RandomState randomState) {
        MainRivers.findNearest(x, z, generator, level, randomState);
        final int sea = HydrologyManager.getSeaLevel();
        for (RiverGraphEdge e : MainRivers.riversAt(x, z)) {
            final float[] s = e.steps();
            if (s == null || e.delta()) continue;
            for (int k = 0; k + RiverGraphEdge.STEP_FLOATS <= s.length; k += RiverGraphEdge.STEP_FLOATS) {
                final double sx = s[k], sz = s[k + 1];
                if (s[k + 2] < LEAST_DROP || Math.hypot(sx - x, sz - z) >= within) continue;

                if (e.fractal().intersectDistance(sx, sz) > 9.0) continue;
                final double half = HydrologyManager.routeWaterRadius(e, sx - 3.0 * s[k + 4], sz - 3.0 * s[k + 5]);
                if (half < 1.0 || known(out, sx, sz)) continue;
                final int low = sea - 1 + Math.round(s[k + 3]);
                out.add(new Fall(sx, sz, s[k + 4], s[k + 5], half, low, low + Math.round(s[k + 2])));
            }
        }
    }

    private static void mountain(List<Fall> out, double x, double z, double within, ChunkGenerator generator,
            LevelHeightAccessor level, RandomState randomState) {
        final int cx = Mth.floor(x), cz = Mth.floor(z), size = HydrologyManager.WATERSHED_REGION_SIZE;
        final int reach = HydrologyManager.WATERSHED_SCAN_RADIUS;
        for (int rx = Math.floorDiv(cx, size) - reach; rx <= Math.floorDiv(cx, size) + reach; rx++) {
            for (int rz = Math.floorDiv(cz, size) - reach; rz <= Math.floorDiv(cz, size) + reach; rz++) {
                final HydrologyManager.WatershedRegionData data =
                        HydrologyManager.getWatershedRegion(rx, rz, generator, level, randomState);
                for (WatershedPath p : data.allPaths) {
                    if (x < p.influenceMinX() - within || x > p.influenceMaxX() + within
                            || z < p.influenceMinZ() - within || z > p.influenceMaxZ() + within) continue;
                    path(out, p, x, z, within, generator, level, randomState);
                }
            }
        }
    }

    private static void path(List<Fall> out, WatershedPath p, double x, double z, double within, ChunkGenerator generator,
            LevelHeightAccessor level, RandomState randomState) {
        final int n = Math.min(p.validNodeCount, p.nodeCount);
        if (n < 2) return;
        final int[] ys = p.segmentsY;
        if (Math.hypot(p.segmentsX[0] - x, p.segmentsZ[0] - z) < within) {
            final int below = HydrologyManager.mouthWaterY(p, HydrologyManager.getSeaLevel(), generator, level, randomState);
            if (ys[0] - below >= LEAST_MOUNTAIN_DROP) add(out, p, 0, below, ys[0]);
        }
        for (int i = 0; i + 1 < n; i++) {
            if (!WatershedPath.isFall(ys, i)) continue;
            final int foot = i;
            while (i + 2 < n && WatershedPath.isFall(ys, i + 1)) i++;
            if (ys[i + 1] - ys[foot] < LEAST_MOUNTAIN_DROP) continue;
            if (Math.hypot(p.segmentsX[foot] - x, p.segmentsZ[foot] - z) < within) add(out, p, foot, ys[foot], ys[i + 1]);
        }
    }

    private static void add(List<Fall> out, WatershedPath p, int node, int low, int high) {
        final double dx = p.segmentsX[node] - p.segmentsX[node + 1], dz = p.segmentsZ[node] - p.segmentsZ[node + 1];
        final double len = Math.hypot(dx, dz);
        if (len < 1.0E-6) return;
        out.add(new Fall(p.segmentsX[node], p.segmentsZ[node], dx / len, dz / len, p.segmentWidths[node], low, high));
        if (LAB) com.mojang.logging.LogUtils.getLogger().info("labfall {} {} {} {} {} {} {} node {}", Math.round(p.segmentsX[node]),
                Math.round(p.segmentsZ[node]), low, high, p.segmentWidths[node], dx / len, dz / len, node);
    }

    private static boolean known(List<Fall> falls, double x, double z) {
        for (Fall f : falls) {
            if (Math.abs(f.x() - x) < 1.0 && Math.abs(f.z() - z) < 1.0) return true;
        }
        return false;
    }
}
