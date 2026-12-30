package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.terrain.WatershedLake;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

public final class RiverRock {
    private static final double OUT = 11.0, OUT_WANDER = 3.0;

    private static final double UNDER = 7.0, ROUGH = 2.4, FINE = 1.0;

    private static final int LEAST = 4;

    private static final double OVER = 5.0, OVER_ROOF = 5.0;

    private static final double SKIN = 4.5, SKIN_ROUGH = 1.5;
    private static final int BEHIND = 2;

    private static final double PIT_LEVEL = 2.0, PIT_FALL = 0.3;

    private static final int SLIT = 3;

    public static final int MARGIN = (int) (OUT + OUT_WANDER) + 1;
    private static final int WINDOW = 16 + 2 * MARGIN;
    private static final float DIAGONAL = 1.4142f;
    private static final int NONE = Integer.MIN_VALUE;

    private final double[] out = new double[256];
    private final int[] level = new int[256], bed = new int[256];

    private final double[] high = new double[256];
    private final int startX, startZ;

    private RiverRock(int startX, int startZ) {
        this.startX = startX;
        this.startZ = startZ;
        Arrays.fill(out, Double.MAX_VALUE);
        Arrays.fill(level, NONE);
        Arrays.fill(bed, NONE);
    }

    public static RiverRock of(HydrologyManager.RiverCarving[] carvings, int startX, int startZ, List<WatershedLake> lakes) {
        boolean any = !lakes.isEmpty();
        for (int i = 0; i < 256 && !any; i++) {
            final HydrologyManager.RiverCarving c = carvings[i];
            any = c != null && (c.modifies || c.gorgeSeal || c.rockOut < OUT + OUT_WANDER);
        }
        if (!any) return null;
        final RiverRock rock = new RiverRock(startX, startZ);
        rock.waters(carvings, lakes);
        return rock;
    }

    private void waters(HydrologyManager.RiverCarving[] carvings, List<WatershedLake> lakes) {
        final float[] near = new float[WINDOW * WINDOW];
        final int[] from = new int[WINDOW * WINDOW];
        Arrays.fill(near, Float.MAX_VALUE);
        boolean any = false;
        for (int i = 0; i < 256; i++) {
            final HydrologyManager.RiverCarving c = carvings[i];
            if (c == null) continue;
            out[i] = c.rockOut;
            level[i] = c.rockLevel;
            high[i] = c.rockHigh;
            if (c.rockOut < 0.0 && c.underRoof != NONE && c.rockLevel == c.underWater) bed[i] = c.underBed;
            if (!HydrologyManager.holdsWater(c)) continue;
            if (level[i] != c.waterLevel || out[i] >= 0.0) {
                if (bed[i] == NONE || c.waterLevel < level[i]) level[i] = c.waterLevel;
                out[i] = Math.min(out[i], -0.5);
            }
            bed[i] = bed[i] == NONE ? c.targetY : Math.min(bed[i], c.targetY);
            final int k = (i & 15) + MARGIN + ((i >> 4) + MARGIN) * WINDOW;
            near[k] = 0.0f;
            from[k] = c.waterLevel;
            any = true;
        }
        for (WatershedLake lake : lakes) {
            for (int z = 0; z < WINDOW; z++) {
                for (int x = 0; x < WINDOW; x++) {
                    final int k = x + z * WINDOW;
                    if (near[k] == 0.0f || !lake.inside(startX + x - MARGIN, startZ + z - MARGIN)) continue;
                    near[k] = 0.0f;
                    from[k] = lake.waterY;
                    any = true;
                }
            }
        }
        if (!any) return;
        for (int z = 0; z < WINDOW; z++) {
            for (int x = 0; x < WINDOW; x++) {
                final int k = x + z * WINDOW;
                if (x > 0) take(near, from, k, k - 1, 1.0f);
                if (z == 0) continue;
                take(near, from, k, k - WINDOW, 1.0f);
                if (x > 0) take(near, from, k, k - WINDOW - 1, DIAGONAL);
                if (x < WINDOW - 1) take(near, from, k, k - WINDOW + 1, DIAGONAL);
            }
        }
        for (int z = WINDOW - 1; z >= 0; z--) {
            for (int x = WINDOW - 1; x >= 0; x--) {
                final int k = x + z * WINDOW;
                if (x < WINDOW - 1) take(near, from, k, k + 1, 1.0f);
                if (z == WINDOW - 1) continue;
                take(near, from, k, k + WINDOW, 1.0f);
                if (x < WINDOW - 1) take(near, from, k, k + WINDOW + 1, DIAGONAL);
                if (x > 0) take(near, from, k, k + WINDOW - 1, DIAGONAL);
            }
        }
        for (int i = 0; i < 256; i++) {
            final int k = (i & 15) + MARGIN + ((i >> 4) + MARGIN) * WINDOW;

            final double off = near[k] - 0.5;
            if (off >= out[i]) continue;
            out[i] = off;
            level[i] = from[k];
            high[i] = 0.0;
        }
    }

    private static void take(float[] near, int[] from, int k, int by, float step) {
        if (near[by] + step >= near[k]) return;
        near[k] = near[by] + step;
        from[k] = from[by];
    }

    private static double noise(double x, double z, double scale) {
        return HydrologyManager.getRiverBedNoise(x * scale, z * scale) / 1.5;
    }

    public void wet(int i, int water) {
        bed[i] = NONE;
        if (out[i] < 0.0 && level[i] >= water) return;
        out[i] = Math.min(out[i], -0.5);
        level[i] = water;
    }

    private double reach(int i) {
        return OUT + OUT_WANDER * noise(startX + (i & 15) + 3000.0, startZ + (i >> 4) - 500.0, 1.3);
    }

    private double rough(int i) {
        final int x = startX + (i & 15), z = startZ + (i >> 4);
        return ROUGH * noise(x, z, 2.2) + FINE * noise(x + 700.0, z, 6.0);
    }

    public int bottom(int i, int top) {
        final double reach = reach(i);
        if (out[i] >= reach) return Integer.MAX_VALUE;
        final double rough = rough(i);
        if (out[i] <= 0.0) {
            final int floor = Math.min(bed[i] != NONE ? bed[i] : top, level[i] - 1);
            return Mth.floor(floor - Math.max(LEAST, UNDER + rough));
        }
        final double t = out[i] / reach, share = Math.sqrt(1.0 - t * t);
        final double deep = UNDER * share + rough * Math.min(1.0, 2.0 * (1.0 - t));
        return Mth.floor(level[i] - 1 - (out[i] < BEHIND ? Math.max(LEAST, deep) : deep));
    }

    private int end(int i) {
        final double rough = rough(i);
        if (out[i] <= 0.0) return level[i] + (high[i] > 0.0 ? Mth.floor(high[i] + Math.max(3.0, OVER_ROOF + rough)) : 0);
        final double t = out[i] / reach(i);
        if (high[i] > 0.0) return level[i] + Mth.floor((high[i] + OVER_ROOF + rough) * Math.sqrt(Math.max(0.0, 1.0 - t * t)));
        return level[i] + 1 + (int) Math.max(0.0, (OVER + rough) * (1.0 - t));
    }

    public int pitTop(int i, int floor, int most) {
        if (out[i] >= reach(i)) return floor;
        final double off = Math.max(0.0, out[i] - PIT_LEVEL);
        final int up = Math.min(most, Mth.floor(level[i] - PIT_FALL * off * off + (off > 0.0 ? 0.5 * rough(i) : 0.0)));
        return up > floor && up >= bottom(i, floor) ? up : floor;
    }

    public void lay(ChunkAccess chunk, HydrologyManager.RiverCarving[] carvings, int[] tops, BlockState ground,
            BitSet[] protectedMap, int minH, int seaLevel, ChunkGenerator generator, LevelHeightAccessor heights,
            RandomState random) {
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            final int top = tops[i];
            final HydrologyManager.RiverCarving c = carvings[i];
            final int from = bottom(i, top);
            if (from != Integer.MAX_VALUE) {
                final int to = Math.min(top - 1, end(i));
                fill(chunk, at, i, from, to, ground, protectedMap[i], minH);
                slit(chunk, at, i, from - 1, -1, ground, protectedMap[i], minH, top);
                slit(chunk, at, i, to + 1, 1, ground, protectedMap[i], minH, top);
            }
            if (c == null) continue;
            final boolean roofed = roofed(c, top);
            if (roofed) {
                fill(chunk, at, i, c.targetY - LEAST, Math.min(top - 1, c.cavernRoofY + LEAST), ground, protectedMap[i], minH);
            }

            final int upTo = c.modifies && !roofed ? Math.min(top - 1, c.targetY) : top - 1;
            int low = cutBeside(carvings, tops, i);
            final double skin = SKIN + SKIN_ROUGH * noise(startX + (i & 15), startZ + (i >> 4), 3.0);
            final int least = Math.min(level[i] != NONE ? level[i] : seaLevel - 1, seaLevel - 1) - LEAST;
            if (acrossEdge(i) && (low != Integer.MAX_VALUE || c.gorgeSeal)
                    && hollow(chunk, at, i, least, Math.min(upTo, low == Integer.MAX_VALUE ? upTo : low - (int) skin))) {
                low = Math.min(low, cutAcross(i, top, seaLevel, generator, heights, random));
            }
            if (low != Integer.MAX_VALUE) fill(chunk, at, i, Mth.floor(low - skin), upTo, ground, protectedMap[i], minH);
        }
    }

    private static boolean roofed(HydrologyManager.RiverCarving c, int top) {
        return c.modifies && c.cavernRoofY < top && c.cavernRoofY > c.targetY;
    }

    private static int cutBeside(HydrologyManager.RiverCarving[] carvings, int[] tops, int i) {
        final int x = i & 15, z = i >> 4;
        int low = Integer.MAX_VALUE;
        for (int nz = Math.max(0, z - BEHIND); nz <= Math.min(15, z + BEHIND); nz++) {
            for (int nx = Math.max(0, x - BEHIND); nx <= Math.min(15, x + BEHIND); nx++) {
                final int j = nx + nz * 16;
                low = Math.min(low, cutTo(carvings[j], tops[j]));
            }
        }
        return low;
    }

    private static int cutTo(HydrologyManager.RiverCarving c, int top) {
        return c == null || !c.modifies || c.targetY >= top || roofed(c, top) ? Integer.MAX_VALUE : c.targetY;
    }

    private static boolean acrossEdge(int i) {
        final int x = i & 15, z = i >> 4;
        return x == 0 || x == 15 || z == 0 || z == 15;
    }

    private int cutAcross(int i, int top, int seaLevel, ChunkGenerator generator, LevelHeightAccessor heights, RandomState random) {
        final int x = i & 15, z = i >> 4;
        int low = Integer.MAX_VALUE;
        for (int d = 0; d < 4; d++) {
            final int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), nz = z + (d == 2 ? 1 : d == 3 ? -1 : 0);
            if (nx >= 0 && nx < 16 && nz >= 0 && nz < 16) continue;
            low = Math.min(low, cutTo(HydrologyManager.calculateRiverCarving(startX + nx, startZ + nz, top, seaLevel, generator,
                    heights, random), top));
        }
        return low;
    }

    private boolean hollow(ChunkAccess chunk, BlockPos.MutableBlockPos at, int i, int from, int to) {
        for (int y = from; y <= to; y++) {
            final BlockState here = chunk.getBlockState(at.set(startX + (i & 15), y, startZ + (i >> 4)));
            if (here.isAir() || !here.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    private void slit(ChunkAccess chunk, BlockPos.MutableBlockPos at, int i, int from, int way, BlockState ground, BitSet kept,
            int minH, int top) {
        for (int n = 0; n <= SLIT; n++) {
            final int y = from + n * way;
            if (y >= top || y < minH) return;
            final BlockState here = chunk.getBlockState(at.set(startX + (i & 15), y, startZ + (i >> 4)));
            if (here.isAir() || !here.getFluidState().isEmpty()) continue;
            if (n > 0) fill(chunk, at, i, Math.min(from, y), Math.max(from, y), ground, kept, minH);
            return;
        }
    }

    private void fill(ChunkAccess chunk, BlockPos.MutableBlockPos at, int i, int from, int to, BlockState ground,
            BitSet kept, int minH) {
        for (int y = Math.max(minH, from); y <= to; y++) {
            if (kept != null && kept.get(y - minH)) continue;
            final BlockState here = chunk.getBlockState(at.set(startX + (i & 15), y, startZ + (i >> 4)));
            if (here.isAir() || !here.getFluidState().isEmpty()) chunk.setBlockState(at, ground, false);
        }
    }

    static double edgeRough(double x, double z) {
        return Mth.clamp(0.75 * noise(x, z, 1.6) + 0.35 * noise(x + 700.0, z, 5.0), -1.0, 1.0);
    }

    static int keptUnder(double out, double reach, double deep) {
        final double t = Mth.clamp(out / reach, 0.0, 1.0);
        return (int) Math.round(deep * Math.sqrt(1.0 - t * t));
    }
}
