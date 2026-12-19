package com.AdamNew.dynamicwaters.river;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.HydrologyManager;
import com.AdamNew.dynamicwaters.terrain.CoarseHeightField;
import com.AdamNew.dynamicwaters.terrain.RiverChance;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

public final class LongRivers {
    public static final int CELL = 8192;

    static final int STEP = 128, FINE = 64;
    private static final int SIDE = CELL / STEP;

    private static final int ROUND = 8, EDGE = 5;

    private static final int SEA_LEAST = 100;

    private static final int HEAD_INLAND = 10, HEAD_LOW = 25, HEAD_HIGH = 110;
    private static final int HEADS = 64;

    private static final double LEAST = 3000.0, MOST_WINDING = 2.0;

    private static final int COAST = 5, COAST_LEAST = 4;
    private static final double MOUTH_RUN = 700.0;

    private static final int GORGE_FROM = 25, GORGE_MOST = 62;
    private static final double GORGE_SHARE = 0.35;

    private static final int CORRIDOR = 6;

    private static final int FLOOR = 3;
    private static final double FLOOR_COST = 0.12, FLOOR_MOST = 2.5, WANDER = 2.2, WANDER_SIZE = 620.0;
    private static final int[] NEAR_X = { 1, -1, 0, 0, 1, 1, -1, -1 }, NEAR_Z = { 0, 0, 1, -1, 1, -1, 1, -1 };

    private static final boolean LAB = Boolean.getBoolean("dynamicwaters.labLongRivers");

    private LongRivers() {
    }

    public record Trunk(int cellX, int cellZ, int[] x, int[] z, double[] level, RiverReaches.Course course, double[] along) {
        public int size() {
            return x.length;
        }

        public int[] box() {
            int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
            for (int k = 0; k < x.length; k++) {
                x0 = Math.min(x0, x[k] * FINE);
                z0 = Math.min(z0, z[k] * FINE);
                x1 = Math.max(x1, x[k] * FINE);
                z1 = Math.max(z1, z[k] * FINE);
            }
            return new int[] { x0, z0, x1, z1 };
        }
    }

    private static int shift(long seed) {
        return (int) (it.unimi.dsi.fastutil.HashCommon.mix(seed ^ 0x6A09E667F3BCC908L) & SIDE - 1) * STEP;
    }

    public static int cellOf(int block, long seed) {
        return Math.floorDiv(block - shift(seed), CELL);
    }

    private static double draw(long seed, int cellX, int cellZ, int n) {
        long h = seed ^ cellX * 0x9E3779B97F4A7C15L ^ cellZ * 0xC2B2AE3D27D4EB4FL ^ n * 0xD6E8FEB86659FD93L;
        h = it.unimi.dsi.fastutil.HashCommon.mix(it.unimi.dsi.fastutil.HashCommon.mix(h));
        return (h >>> 11) * 0x1.0p-53;
    }

    public static int startOf(int cell, long seed) {
        return cell * CELL + shift(seed);
    }

    public enum Sight {
        RIVER, HORSESHOE, DOUBLE_LOOP
    }

    public static double[] nearest(Trunk trunk, Sight what, double x, double z) {
        final RiverReaches.Course c = trunk.course();
        if (c == null && what != Sight.RIVER) return null;
        double best = Double.MAX_VALUE;
        double[] out = null;
        if (what == Sight.RIVER) {
            for (int k = 0; k < (c == null ? trunk.size() : c.size()); k++) {
                final double px = c == null ? trunk.x()[k] * (double) FINE : c.x()[k];
                final double pz = c == null ? trunk.z()[k] * (double) FINE : c.z()[k];
                final double d = (px - x) * (px - x) + (pz - z) * (pz - z);
                if (d >= best) continue;
                best = d;
                out = new double[] { px, pz, px, pz };
            }
            return out;
        }
        final byte kind = what == Sight.HORSESHOE ? RiverReaches.HORSESHOE : RiverReaches.DOUBLE;
        for (int i = 0, j; i < c.size(); i = j) {
            j = i + 1;
            if (c.kind()[i] != kind) continue;
            double sumX = c.x()[i], sumZ = c.z()[i];
            for (; j < c.size() && c.kind()[j] == kind; j++) {
                sumX += c.x()[j];
                sumZ += c.z()[j];
            }
            final int middle = (i + j - 1) / 2;
            final double px = c.x()[middle], pz = c.z()[middle];
            final double d = (px - x) * (px - x) + (pz - z) * (pz - z);
            if (d >= best) continue;
            best = d;
            out = new double[] { px, pz, sumX / (j - i), sumZ / (j - i) };
        }
        return out;
    }

    public static Trunk find(int cellX, int cellZ, long seed, Config.LongRivers often, RiverNetworkBuilder.LandGrid land,
            ChunkGenerator generator, RandomState randomState) {
        if (often.chance <= 0.0 || draw(seed, cellX, cellZ, 0) >= often.chance) return null;
        final long started = System.nanoTime();
        final int bx = cellX * CELL + shift(seed) - ROUND * STEP, bz = cellZ * CELL + shift(seed) - ROUND * STEP;
        final int w = SIDE + 2 * ROUND, n = w * w;
        final boolean[] sea = new boolean[n];
        final float[] height = new float[n];
        CoarseHeightField.forEachParallel(n, i -> {
            final int x = bx + i % w * STEP, z = bz + i / w * STEP;
            sea[i] = HydrologyManager.isOceanBiomeAt(generator, x, z, randomState);
            height[i] = (float) land.relief(x, z, generator, randomState);
        });
        final boolean[] big = bigSea(sea, w);
        final int[] inland = inland(big, w);
        final double[] cost = new double[n];
        for (int i = 0; i < n; i++) {
            final int x = i % w, z = i / w;
            cost[i] = 1.0 + Math.max(0.0, height[i] - 40.0) / 15.0;
            cost[i] += floor(height, i, w) + wander(bx + x * STEP, bz + z * STEP, seed);
            if (inland[i] < COAST) cost[i] *= 1.0 + 0.8 * (COAST - inland[i]);

            if (!big[i] && height[i] < -1.5) cost[i] *= 6.0;
            final boolean off = x < ROUND + EDGE || z < ROUND + EDGE || x >= w - ROUND - EDGE || z >= w - ROUND - EDGE;
            if (off || !big[i] && !RiverChance.lowlandAllows(bx + x * STEP, bz + z * STEP, seed, generator, randomState)) {
                cost[i] = Double.POSITIVE_INFINITY;
            }
        }
        int[] best = null;
        double bestLength = LEAST;
        for (int k = 0, tries = 0; k < HEADS && tries < HEADS * 8; tries++) {
            final int x = ROUND + EDGE + (int) (draw(seed, cellX, cellZ, 1 + 2 * tries) * (SIDE - 2 * EDGE));
            final int z = ROUND + EDGE + (int) (draw(seed, cellX, cellZ, 2 + 2 * tries) * (SIDE - 2 * EDGE));
            final int head = z * w + x;
            if (inland[head] < HEAD_INLAND || height[head] < HEAD_LOW || height[head] > HEAD_HIGH
                    || cost[head] == Double.POSITIVE_INFINITY) continue;
            k++;
            final int[] from = new int[n];
            final List<Integer> ends = routes(head, cost, big, from, w);
            for (int e = 0; e < ends.size(); e += 2) {
                final int[] route = route(ends.get(e), from);
                final double length = judge(route, height, inland, w);
                if (length > bestLength) {
                    bestLength = length;
                    best = route;
                }
            }
        }
        final Trunk trunk = best == null ? null : RiverReaches.shape(lay(best, w, bx, bz, cellX, cellZ, seed, land, generator,
                randomState), seed, RiverNetworkBuilder.longShapes(), land, generator, randomState);
        if (LAB) {
            final StringBuilder sb = new StringBuilder();
            if (trunk != null) {
                for (int k = 0; k < trunk.size(); k++) {
                    sb.append(' ').append(trunk.x[k] * FINE).append(',').append(trunk.z[k] * FINE).append(',')
                            .append(Math.round(trunk.level[k])).append(',')
                            .append(Math.round(land.relief(trunk.x[k] * FINE, trunk.z[k] * FINE, generator, randomState)));
                }
            }
            com.mojang.logging.LogUtils.getLogger().info("Dynamic Waters lab: long river {} {} long {} in {} ms:{}", cellX, cellZ,
                    trunk == null ? 0 : Math.round(bestLength), (System.nanoTime() - started) / 1_000_000L, sb);
        }
        return trunk;
    }

    private static double floor(float[] height, int i, int w) {
        final int x = i % w, z = i / w;
        float low = height[i];
        for (int dz = -FLOOR; dz <= FLOOR; dz++) {
            for (int dx = -FLOOR; dx <= FLOOR; dx++) {
                final int xx = x + dx, zz = z + dz;
                if (xx >= 0 && zz >= 0 && xx < w && zz < w) low = Math.min(low, height[zz * w + xx]);
            }
        }
        return Math.min(FLOOR_MOST, FLOOR_COST * Math.max(0.0F, height[i] - Math.max(0.0F, low)));
    }

    private static double wander(int x, int z, long seed) {
        final double a = RiverNetworkBuilder.valueNoise(x / WANDER_SIZE, z / WANDER_SIZE, seed ^ 0x7137449123EF65CDL);
        final double b = RiverNetworkBuilder.valueNoise(2.0 * x / WANDER_SIZE, 2.0 * z / WANDER_SIZE, seed ^ 0x59F111F1B605D019L);
        return WANDER * Math.max(0.0, 0.5 + 0.7 * a + 0.35 * b);
    }

    private static boolean[] bigSea(boolean[] sea, int w) {
        final int n = sea.length;
        final boolean[] seen = new boolean[n], big = new boolean[n];
        final int[] queue = new int[n];
        for (int s = 0; s < n; s++) {
            if (!sea[s] || seen[s]) continue;
            int head = 0, tail = 0;
            boolean open = false;
            queue[tail++] = s;
            seen[s] = true;
            while (head < tail) {
                final int c = queue[head++], x = c % w, z = c / w;
                open |= x == 0 || z == 0 || x == w - 1 || z == w - 1;
                for (int k = 0; k < 8; k++) {
                    final int xx = x + NEAR_X[k], zz = z + NEAR_Z[k];
                    if (xx < 0 || zz < 0 || xx >= w || zz >= w) continue;
                    final int j = zz * w + xx;
                    if (!sea[j] || seen[j]) continue;
                    seen[j] = true;
                    queue[tail++] = j;
                }
            }
            if (!open && tail < SEA_LEAST) continue;
            for (int q = 0; q < tail; q++) big[queue[q]] = true;
        }
        return big;
    }

    private static int[] inland(boolean[] big, int w) {
        final int n = big.length;
        final int[] out = new int[n], queue = new int[n];
        Arrays.fill(out, Integer.MAX_VALUE);
        int head = 0, tail = 0;
        for (int i = 0; i < n; i++) {
            if (!big[i]) continue;
            out[i] = 0;
            queue[tail++] = i;
        }
        while (head < tail) {
            final int c = queue[head++], x = c % w, z = c / w;
            for (int k = 0; k < 8; k++) {
                final int xx = x + NEAR_X[k], zz = z + NEAR_Z[k];
                if (xx < 0 || zz < 0 || xx >= w || zz >= w) continue;
                final int j = zz * w + xx;
                if (out[j] != Integer.MAX_VALUE) continue;
                out[j] = out[c] + 1;
                queue[tail++] = j;
            }
        }
        return out;
    }

    private static List<Integer> routes(int head, double[] cost, boolean[] end, int[] from, int w) {
        final int n = cost.length;
        final double[] d = new double[n];
        Arrays.fill(d, Double.POSITIVE_INFINITY);
        Arrays.fill(from, -1);
        final boolean[] done = new boolean[n];
        final List<Integer> ends = new ArrayList<>();
        final PriorityQueue<double[]> open = new PriorityQueue<>((a, b) -> a[0] != b[0] ? Double.compare(a[0], b[0])
                : Double.compare(a[1], b[1]));
        d[head] = 0.0;
        open.add(new double[] { 0.0, head });
        while (!open.isEmpty()) {
            final double[] top = open.poll();
            final int c = (int) top[1];
            if (done[c]) continue;
            done[c] = true;
            if (end[c]) {
                ends.add(c);
                continue;
            }
            final int x = c % w, z = c / w;
            for (int k = 0; k < 8; k++) {
                final int xx = x + NEAR_X[k], zz = z + NEAR_Z[k];
                if (xx < 0 || zz < 0 || xx >= w || zz >= cost.length / w) continue;
                final int j = zz * w + xx;
                if (done[j]) continue;
                final double t = top[0] + (k < 4 ? 1.0 : 1.4142135623730951) * (end[j] ? 1.0 : cost[j]);
                if (t < d[j]) {
                    d[j] = t;
                    from[j] = c;
                    open.add(new double[] { t, j });
                }
            }
        }
        return ends;
    }

    private static int[] route(int end, int[] from) {
        int count = 0;
        for (int c = end; c >= 0; c = from[c]) count++;
        final int[] out = new int[count];
        int k = 0;
        for (int c = end; c >= 0; c = from[c]) out[k++] = c;
        return out;
    }

    private static double judge(int[] route, float[] height, int[] inland, int w) {
        final int m = route.length;
        if (m < 2) return 0.0;
        final double[] run = new double[m];
        for (int k = 1; k < m; k++) {
            run[k] = run[k - 1] + STEP * Math.hypot(route[k] % w - route[k - 1] % w, route[k] / w - route[k - 1] / w);
            if (run[k] > MOUTH_RUN && inland[route[k]] < COAST_LEAST) return 0.0;
        }
        final double length = run[m - 1];
        if (length < LEAST) return 0.0;
        if (length > MOST_WINDING * STEP * Math.hypot(route[0] % w - route[m - 1] % w, route[0] / w - route[m - 1] / w)) return 0.0;

        double level = height[route[m - 1]], gorge = 0.0;
        for (int k = m - 2; k >= 0; k--) {
            level = Math.max(0.0, Math.min(level, height[route[k]]));
            final double over = height[route[k]] - level;
            if (over > GORGE_MOST) return 0.0;
            if (over > GORGE_FROM) gorge += run[k + 1] - run[k];
        }
        return gorge > GORGE_SHARE * length ? 0.0 : length;
    }

    private static Trunk lay(int[] route, int w, int bx, int bz, int cellX, int cellZ, long seed, RiverNetworkBuilder.LandGrid land,
            ChunkGenerator generator, RandomState randomState) {
        final int ratio = STEP / FINE;
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (int c : route) {
            x0 = Math.min(x0, c % w * ratio);
            z0 = Math.min(z0, c / w * ratio);
            x1 = Math.max(x1, c % w * ratio);
            z1 = Math.max(z1, c / w * ratio);
        }
        x0 -= CORRIDOR;
        z0 -= CORRIDOR;
        final int fw = x1 + CORRIDOR - x0 + 1, fh = z1 + CORRIDOR - z0 + 1, n = fw * fh;
        final double[] cost = new double[n];
        Arrays.fill(cost, Double.POSITIVE_INFINITY);
        for (int c : route) {
            final int cx = c % w * ratio - x0, cz = c / w * ratio - z0;
            for (int dz = -CORRIDOR; dz <= CORRIDOR; dz++) {
                for (int dx = -CORRIDOR; dx <= CORRIDOR; dx++) cost[(cz + dz) * fw + cx + dx] = 0.0;
            }
        }
        final int gx = Math.floorDiv(bx, FINE) + x0, gz = Math.floorDiv(bz, FINE) + z0;
        final double[] height = new double[n];
        CoarseHeightField.forEachParallel(n, i -> {
            if (cost[i] != 0.0) return;
            height[i] = land.relief((gx + i % fw) * FINE, (gz + i / fw) * FINE, generator, randomState);
        });
        for (int i = 0; i < n; i++) {
            if (cost[i] != 0.0) continue;
            cost[i] = 1.0 + Math.max(0.0, height[i] - 30.0) / 12.0
                    + wander((gx + i % fw) * FINE, (gz + i / fw) * FINE, seed)
                    + 0.6 * (1.0 + RiverNetworkBuilder.jitter((gx + i % fw) * FINE, (gz + i / fw) * FINE, seed));
        }
        final int head = (route[route.length - 1] / w * ratio - z0) * fw + route[route.length - 1] % w * ratio - x0;
        final int mouth = (route[0] / w * ratio - z0) * fw + route[0] % w * ratio - x0;
        final boolean[] end = new boolean[n];
        end[mouth] = true;
        final int[] from = new int[n];
        routes(head, cost, end, from, fw);
        final int[] cells = route(mouth, from);
        final int m = cells.length;
        final int[] x = new int[m], z = new int[m];
        final double[] level = new double[m];
        double water = Double.POSITIVE_INFINITY;
        for (int k = m - 1; k >= 0; k--) {
            x[k] = gx + cells[k] % fw;
            z[k] = gz + cells[k] / fw;
            water = Math.max(0.0, Math.min(water, height[cells[k]]));
            level[k] = water;
        }
        return new Trunk(cellX, cellZ, x, z, level, null, null);
    }
}
