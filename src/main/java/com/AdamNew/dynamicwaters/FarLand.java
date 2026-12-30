package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.HydrologyManager.RiverCarving;
import com.AdamNew.dynamicwaters.HydrologyManager.WatershedContext;
import com.AdamNew.dynamicwaters.river.RiverContext;
import com.AdamNew.dynamicwaters.terrain.CoarseHeightField;
import com.AdamNew.dynamicwaters.terrain.WatershedLake;
import java.util.Arrays;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

public final class FarLand {
    public static final int DRY = Integer.MIN_VALUE;

    private static final int[] ROOFED = new int[0];

    private static final int BLOCK = 4, BLOCK_MOST = 16;

    private static final double THROUGH = 0.75;

    private static final class Blocks {
        static final int SIZE = 1 << 11;
        final long[] keys = new long[SIZE];
        final byte[] wet = new byte[SIZE];
        RandomState of;
        int epoch;
    }

    private static final ThreadLocal<Blocks> BLOCKS = ThreadLocal.withInitial(Blocks::new);

    private FarLand() {
    }

    public static int[] column(Level level, ChunkGenerator generator, RandomState randomState, int x, int z, int cell,
            int ground) {
        if (generator == null || randomState == null || !HydrologyManager.riversIn(level)) return null;
        if (cell <= BLOCK_MOST && !near(level, generator, randomState, x, z, cell)) return null;
        final double cx = x + cell * 0.5, cz = z + cell * 0.5;
        final int sea = generator.getSeaLevel();
        final int[] left = left(cx, cz, ground, sea, level, generator, randomState);
        if (left == ROOFED) return null;
        if (cell <= 1 || left != null && left[1] != DRY) return left;

        final double reach = cell * 0.5;
        int[] river = null;
        final RiverContext lowland = MainRivers.findNearest(cx, cz, generator, level, randomState);
        if (lowland != null) {
            final double to = HydrologyManager.flowWaterRadius(lowland.edge(), cx, cz) + reach;
            if (lowland.distSq() < to * to) {
                final double[] on = { cx, cz, 0.0 };
                lowland.edge().fractal().nearestPointIn(cx, cz, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, on);
                river = left(on[0], on[1], ground, sea, level, generator, randomState);
            }
        }
        if (river == null || river != ROOFED && river[1] == DRY) {
            final WatershedContext mountain = HydrologyManager.evaluateWatershedContext(cx, cz, generator, level, randomState,
                    false);
            if (mountain.bestPath != null && mountain.distance < mountain.width + reach) {
                final WatershedPath.RiverNodeData on = mountain.bestPath.getClosestNodeData(cx, cz);
                river = left(on.x, on.z, ground, sea, level, generator, randomState);
            }
        }
        return river != null && river != ROOFED && river[1] != DRY ? river : left;
    }

    private static int[] left(double x, double z, int ground, int sea, Level level, ChunkGenerator generator,
            RandomState randomState) {
        final RiverCarving c = HydrologyManager.calculateRiverCarving(x, z, ground, sea, generator, level, randomState);
        if (!c.modifies) return null;
        final boolean water = !c.isWatershedWall && c.waterLevel > c.targetY;
        if (c.cavernRoofY < ground && c.targetY < ground && !(water && c.waterLevel >= ground)) return ROOFED;
        if (water) return new int[] { Math.min(c.targetY, ground), c.waterLevel };

        final int top = Math.max(c.targetY, Math.min(ground, sea - 1));
        return top == ground || ground < sea - 1 ? null : new int[] { top, DRY };
    }

    private static boolean near(Level level, ChunkGenerator generator, RandomState randomState, int x, int z, int cell) {
        final Blocks blocks = BLOCKS.get();
        final int epoch = HydrologyManager.cachesCleared();
        if (blocks.of != randomState || blocks.epoch != epoch) {
            Arrays.fill(blocks.wet, (byte) 0);
            blocks.of = randomState;
            blocks.epoch = epoch;
        }
        final int size = BLOCK * cell, bx = Math.floorDiv(x, size), bz = Math.floorDiv(z, size);
        if (wet(blocks, level, generator, randomState, bx, bz, size)) return true;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if ((dx | dz) != 0 && wet(blocks, level, generator, randomState, bx + dx, bz + dz, size)) return true;
            }
        }
        return false;
    }

    private static boolean wet(Blocks blocks, Level level, ChunkGenerator generator, RandomState randomState, int bx, int bz,
            int size) {
        final long key = ((long) bx & 0x3FFFFFFL) << 32 | ((long) bz & 0x3FFFFFFL) << 6 | Integer.numberOfTrailingZeros(size);
        final int slot = (int) ((key * 0x9E3779B97F4A7C15L) >>> 53);
        if (blocks.wet[slot] == 0 || blocks.keys[slot] != key) {
            final boolean wet = findWet(level, generator, randomState, (bx + 0.5) * size, (bz + 0.5) * size, size);
            blocks.keys[slot] = key;
            blocks.wet[slot] = (byte) (wet ? 2 : 1);
        }
        return blocks.wet[slot] == 2;
    }

    private static boolean findWet(Level level, ChunkGenerator generator, RandomState randomState, double x, double z,
            int size) {
        final RiverContext lowland = MainRivers.findNearest(x, z, generator, level, randomState);
        if (lowland != null) {
            final double to = HydrologyManager.flowWaterRadius(lowland.edge(), x, z) + size * THROUGH;
            if (lowland.distSq() < to * to) return true;
        }
        final WatershedContext mountain = HydrologyManager.evaluateWatershedContext(x, z, generator, level, randomState, false);
        if (mountain.bestPath != null && mountain.distance < mountain.width + size * THROUGH) return true;
        final int rx = Math.floorDiv(Mth.floor(x), HydrologyManager.WATERSHED_REGION_SIZE);
        final int rz = Math.floorDiv(Mth.floor(z), HydrologyManager.WATERSHED_REGION_SIZE);
        final int cells = 1 + size / 2 / CoarseHeightField.CELL_SIZE;
        for (int dx = -HydrologyManager.WATERSHED_SCAN_RADIUS; dx <= HydrologyManager.WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -HydrologyManager.WATERSHED_SCAN_RADIUS; dz <= HydrologyManager.WATERSHED_SCAN_RADIUS; dz++) {
                final HydrologyManager.WatershedRegionData data = HydrologyManager.getWatershedRegion(rx + dx, rz + dz,
                        generator, level, randomState);
                if (data == null) continue;
                for (final WatershedLake lake : data.lakes) {
                    if (lake.near(x, z, cells)) return true;
                }
            }
        }
        final int ground = Mth.floor(HydrologyManager.coarseGroundAt(x, z, generator, randomState));
        return HydrologyManager.calculateRiverCarving(x, z, ground, generator.getSeaLevel(), generator, level,
                randomState).modifies;
    }
}
