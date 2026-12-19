package com.AdamNew.dynamicwaters.river;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

public final class RiverLevels {
    private RiverLevels() {
    }

    static final double SAMPLE = 8.0;

    static final int INCISE = 3;

    static final double BANK_SIDE = 5.0;

    static final int RAISE_MIN = 6;

    static final int STEP_MIN = 3;

    static final double RUN_MIN = 96.0;

    static final double CLIMB_GRADE = 0.2;

    static final double CLIMB_MOST = 96.0;

    static final int RAISE_MOST = 250;

    static final double HEAD_RUN_MIN = 24.0;
    static final int HEAD_RUN_TALL = 10;

    static final double JOINS_AT = 4.0;

    static final double CANYON_LEN_MIN = 60.0, CANYON_LEN_MAX = 220.0, CANYON_LEAST = 24.0;
    static final double CANYON_SIDE = 14.0, CANYON_SOURCE = 56.0;
    static final int CANYON_LEAST_DEEP = 6, CANYON_MIN_DROP = 8, CANYON_DEPTH_MAX = 36, CANYON_SLOPE_MAX = 56, CANYON_WIDTH_MAX = 12;

    static final double GORGE_PLACE = 288.0, GORGE_RUN = 24.0, GORGE_SOURCE = 120.0;
    static final int GORGE_LEAST = 9;

    static final float GORGE_FADE = 96.0f, CANYON_FADE = 36.0f, GORGE_NEAR_FADE = 48.0f;

    static final double GORGE_NEAR = 256.0;

    static final int RAPIDS_MOST = 12;
    static final double RAPIDS_GAP_MIN = 6.0, RAPIDS_GAP_MAX = 10.0, RAPIDS_GAP_LEAST = 4.0, RAPIDS_AFTER = 24.0;

    static final double MEET_CLEAR = 4.0, MEET_OWN = 2.5, RUN_MEET = 48.0;
    static final int MEET_ROUNDS = 6;

    private static final double BRAID_LEVEL = 20.0;

    private static boolean inBraid(RiverGraphEdge e, double along) {
        if (e.deepAt(along, true)) return true;
        final float[] b = e.braid();
        return b != null && along > b[0] - BRAID_LEVEL && along < b[1] + BRAID_LEVEL;
    }

    private static final double[] ACROSS = { 0.0, 1.0, -1.0, 0.5, -0.5 };

    public static void assign(List<RiverGraphEdge> edges, ChunkGenerator generator, RandomState randomState, int seaLevel,
            long worldSeed, int rx, int rz) {
        if (generator == null || randomState == null || edges.isEmpty()) return;
        final List<RiverGraphEdge> rivers = new ArrayList<>();
        for (RiverGraphEdge e : edges) {
            if (!e.delta()) rivers.add(e);
        }
        if (rivers.isEmpty()) return;
        final int n = rivers.size();
        final Map<RiverGraphEdge, Integer> index = new IdentityHashMap<>();
        for (int i = 0; i < n; i++) index.put(rivers.get(i), i);
        final int[] down = new int[n];
        final int[] depth = new int[n];
        for (int i = 0; i < n; i++) {
            final RiverGraphEdge d = rivers.get(i).drainEdge();
            final Integer at = d == null ? null : index.get(d);
            down[i] = at == null ? -1 : at;
        }
        for (int i = 0; i < n; i++) {
            int k = i, steps = 0;
            while (down[k] >= 0 && steps <= n) {
                k = down[k];
                steps++;
            }
            depth[i] = steps;
        }

        final Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> depth[b] != depth[a] ? Integer.compare(depth[b], depth[a]) : Integer.compare(a, b));

        final double[][] alongs = new double[n][];

        final double[] joins = new double[n];
        final double[] on = new double[3];
        for (int i = 0; i < n; i++) {
            if (down[i] < 0) continue;
            final double[] course = rivers.get(i).fractal().segments;
            rivers.get(down[i]).fractal().nearestPointAlong(course[course.length - 2], course[course.length - 1], on);
            joins[i] = on[2] < JOINS_AT ? 0.0 : on[2];
        }
        final double[] at = new double[4];

        final double[][] across = new double[n][];
        for (int i = 0; i < n; i++) {
            final RiverGraphEdge e = rivers.get(i);
            final RiverPathFractal f = e.fractal();
            final double len = f.length();
            final int m = Math.max(2, (int) Math.ceil(len / SAMPLE) + 1);
            final double[] points = new double[m * ACROSS.length * 2];
            for (int j = 0, k = 0; j < m; j++) {
                f.pointAt(len * j / (m - 1), at);
                final double r = com.AdamNew.dynamicwaters.HydrologyManager.waterRadiusAt(e, at[0], at[1]) + BANK_SIDE;
                for (double s : ACROSS) {
                    points[k++] = at[0] - at[3] * r * s;
                    points[k++] = at[1] + at[2] * r * s;
                }
            }
            across[i] = points;
        }
        final double[] all = new double[java.util.Arrays.stream(across).mapToInt(p -> p.length).sum()];
        int put = 0;
        for (double[] points : across) {
            System.arraycopy(points, 0, all, put, points.length);
            put += points.length;
        }
        com.AdamNew.dynamicwaters.terrain.CoarseHeightField.warm(all, all.length, generator, randomState);

        final double[][] land = new double[n][];
        for (int i = 0; i < n; i++) {
            final double len = rivers.get(i).fractal().length();
            final double[] points = across[i];
            final int m = points.length / (ACROSS.length * 2);
            final double[] w = new double[m], al = new double[m];
            for (int j = 0; j < m; j++) {
                al[j] = len * j / (m - 1);
                double low = Double.POSITIVE_INFINITY;
                for (int k = 0, p = j * ACROSS.length * 2; k < ACROSS.length; k++, p += 2) {
                    low = Math.min(low, ground(points[p], points[p + 1], generator, randomState));
                }
                w[j] = low - INCISE - (seaLevel - 1);
            }
            land[i] = w;
            alongs[i] = al;
        }

        final List<List<RiverGraphEdge>> ups = new ArrayList<>(n);
        for (int i = 0; i < n; i++) ups.add(new ArrayList<>());
        for (int i = 0; i < n; i++) {
            if (down[i] >= 0) ups.get(down[i]).add(rivers.get(i));
        }

        final boolean[][] touch = new boolean[n][];
        for (int i = 0; i < n; i++) touch[i] = new boolean[alongs[i].length];
        final int[] meets = meets(rivers, down, joins, alongs, touch);
        double[][] most;
        for (int round = 0; ; round++) {
            most = highest(land, alongs, down, joins, order, meets);
            climb(rivers, index, down, order, joins, ups, alongs, most, touch, generator, randomState, seaLevel, worldSeed);
            if (round >= MEET_ROUNDS || !lowered(rivers, alongs, meets, land)) break;
        }

        for (int i = 0; i < n; i++) {
            final RiverGraphEdge e = rivers.get(i);
            final it.unimi.dsi.fastutil.floats.FloatArrayList s = new it.unimi.dsi.fastutil.floats.FloatArrayList();
            ownSteps(e, s, at);
            fedSteps(ups.get(i), e.headRaise(), e.source().x(), e.source().y(), ups, index, s, FEED_HOPS, at);
            e.setSteps(s.isEmpty() ? null : s.toFloatArray());
        }

        final float[][] gorges = new float[n][];
        for (int i = 0; i < n; i++) gorges[i] = rivers.get(i).gorges();
        for (int i = 0; i < n; i++) {
            final RiverGraphEdge e = rivers.get(i);
            final it.unimi.dsi.fastutil.floats.FloatArrayList g = new it.unimi.dsi.fastutil.floats.FloatArrayList();
            if (gorges[i] != null) g.addElements(0, gorges[i]);
            if (down[i] >= 0) {
                gorgesNear(e, gorges[down[i]], g, on);
                for (RiverGraphEdge s : ups.get(down[i])) if (s != e) gorgesNear(e, gorges[index.get(s)], g, on);
            }
            gorgesAbove(e, i, gorges, ups, index, g, FEED_HOPS, on);
            e.setGorges(g.isEmpty() ? null : g.toFloatArray());
        }
        labDump(rx, rz, rivers, most, alongs, down, seaLevel);
    }

    private static void climb(List<RiverGraphEdge> rivers, Map<RiverGraphEdge, Integer> index, int[] down, Integer[] order,
            double[] joins, List<List<RiverGraphEdge>> ups, double[][] alongs, double[][] most, boolean[][] touch,
            ChunkGenerator generator, RandomState randomState, int seaLevel, long worldSeed) {
        final int n = rivers.size();
        final double[] at = new double[4];
        for (RiverGraphEdge e : rivers) {
            e.setLevels(null, null);
            e.setSteps(null);
            e.setGorges(null);
        }
        final int chance = RiverNetworkBuilder.gorges();
        final int rapids = RiverNetworkBuilder.rapids();
        final int[] headLevel = new int[n];
        final double[] headSince = new double[n], drainSince = new double[n];

        final double[] canyonLeft = new double[n];
        for (int o = n - 1; o >= 0; o--) {
            final int i = order[o];
            final RiverGraphEdge e = rivers.get(i);
            final double[] al = alongs[i];
            final boolean[] meet = touch[i];

            int level = 0;
            double since = 0.0;
            if (down[i] >= 0) {
                final RiverGraphEdge d = rivers.get(down[i]);
                if (joins[i] == 0.0) {
                    level = headLevel[down[i]];
                    since = headSince[down[i]];
                } else {
                    level = d.raiseAt(joins[i]);
                    int r = 0;
                    while (r + 1 < d.runs() && d.runFrom(r + 1) <= joins[i]) r++;
                    since = r + 1 < d.runs() ? d.runFrom(r + 1) - joins[i]
                            : d.fractal().length() - joins[i] + drainSince[down[i]];
                }
            }
            drainSince[i] = since;
            final double[] w = down[i] >= 0 ? valleySide(e, rivers.get(down[i]), ups.get(down[i]), level, most[i], al,
                    generator, randomState, seaLevel) : most[i];
            most[i] = w;
            final int m = w.length;
            e.setSteps(null);

            final List<double[]> steps = new ArrayList<>();

            final boolean[] canyon = new boolean[m];

            final boolean headwater = !e.sourceEdge() && ups.get(i).isEmpty();
            final double least = headwater ? HEAD_RUN_MIN : 0.0;
            boolean goesOn = false;
            for (RiverGraphEdge u : ups.get(i)) goesOn |= joins[index.get(u)] == 0.0;
            final double source = headwater ? CANYON_SOURCE : 0.0;
            int start = m - 1;
            boolean onPast = false;

            boolean carried = false;
            if (down[i] >= 0 && joins[i] == 0.0 && canyonLeft[down[i]] > 0.0 && e.width <= CANYON_WIDTH_MAX && e.braid() == null) {
                final double left = canyonLeft[down[i]];
                carried = true;
                int q = canyonUp(e, al, m - 1, left, level, source, goesOn, generator, randomState, seaLevel);

                while (q > 0 && q < m - 1 && meet[q]) q++;
                final double ran = al[m - 1] - al[q];
                if (q == 0) {
                    canyonLeft[i] = left - ran;
                    java.util.Arrays.fill(canyon, true);
                    since += ran;
                    onPast = true;
                } else if (q < m - 1 && w[q] - level >= CANYON_MIN_DROP) {
                    steps.add(new double[] { al[q], level });
                    java.util.Arrays.fill(canyon, q, m, true);
                    level = (int) Math.floor(w[q]);
                    since = 0.0;
                    start = q;
                }
            }
            for (int j = start; j >= 0 && !onPast; j--) {
                if (j < start) since += al[j + 1] - al[j];
                final int need = level == 0 ? RAISE_MIN : STEP_MIN;

                if (j == 0 || j == m - 1 || meet[j] || since < (meet[j - 1] ? RUN_MEET : RUN_MIN) || w[j] - level < need
                        || inBraid(e, al[j])) continue;

                int k = j;
                while (k > 1 && w[k - 1] - w[k] >= CLIMB_GRADE * (al[k] - al[k - 1]) && al[j] - al[k - 1] <= CLIMB_MOST
                        && !meet[k - 1] && !inBraid(e, al[k - 1])) k--;

                if (al[k] < least && w[k] - level < HEAD_RUN_TALL) {
                    while (k < j && al[k] < least) k++;
                    if (al[k] < least) break;
                }

                boolean held = false;
                if (chance > 0 && down[i] >= 0 && e.width <= CANYON_WIDTH_MAX && w[k] - level >= CANYON_MIN_DROP
                        && e.braid() == null) {
                    final double len = canyonLength(e, al[k], worldSeed, chance);
                    int q = len <= 0.0 ? k : canyonUp(e, al, k, len, level, source, goesOn, generator, randomState, seaLevel);
                    while (q > 0 && q < k && meet[q]) q++;
                    if (q == 0) {
                        canyonLeft[i] = len - (al[k] - al[0]);
                        java.util.Arrays.fill(canyon, 0, j + 1, true);
                        since += al[j] - al[0];
                        break;
                    }
                    if (al[k] - al[q] >= CANYON_LEAST) {
                        java.util.Arrays.fill(canyon, q, j + 1, true);
                        held = true;
                        k = q;
                    }
                }

                if (carried && steps.isEmpty()) {
                    java.util.Arrays.fill(canyon, k, m, true);
                    held = true;
                }

                final int top = (int) Math.floor(w[k]);
                final double[] rapid = !held && rapids > 0 && e.braid() == null && top - level <= RAPIDS_MOST
                        ? rapidsAt(e, al, w, k, level, top, al[j] + since, worldSeed, rapids, meet, least) : null;
                if (rapid != null) {
                    for (int r = 0; r < rapid.length; r++) steps.add(new double[] { rapid[r], level + r });
                    int q = k;
                    while (q > 1 && al[q] > rapid[rapid.length - 1]) q--;
                    level = top;
                    since = rapid[rapid.length - 1] - al[q];
                    j = q;
                    continue;
                }
                steps.add(new double[] { al[k], level });
                level = top;
                since = 0.0;
                j = k;
            }
            headLevel[i] = level;
            headSince[i] = since;
            if (level == 0) {
                e.setLevels(null, null);
                e.setGorges(gorgesOf(e, al, canyon, headwater, worldSeed, chance, generator, randomState, seaLevel));
                continue;
            }

            final int runs = steps.size() + 1;
            final float[] from = new float[runs];
            final short[] raise = new short[runs];
            from[0] = 0.0f;
            raise[0] = (short) level;
            for (int s = 0; s < steps.size(); s++) {
                final double[] step = steps.get(steps.size() - 1 - s);
                from[s + 1] = (float) step[0];
                raise[s + 1] = (short) step[1];
            }
            e.setLevels(from, raise);
            e.setGorges(gorgesOf(e, al, canyon, headwater, worldSeed, chance, generator, randomState, seaLevel));

            final it.unimi.dsi.fastutil.floats.FloatArrayList own = new it.unimi.dsi.fastutil.floats.FloatArrayList();
            ownSteps(e, own, at);
            e.setSteps(own.isEmpty() ? null : own.toFloatArray());
        }
    }

    private static int[] meets(List<RiverGraphEdge> rivers, int[] down, double[] joins, double[][] alongs, boolean[][] touch) {
        final int n = rivers.size();

        final int[] stem = new int[n];
        java.util.Arrays.fill(stem, -1);
        for (int i = 0; i < n; i++) {
            final int d = down[i];
            if (d < 0 || joins[i] > 0.0) continue;
            if (stem[d] < 0 || rivers.get(i).width > rivers.get(stem[d]).width) stem[d] = i;
        }
        final double[] reach = new double[n];
        for (int i = 0; i < n; i++) reach[i] = rivers.get(i).maxWaterRadius() + MEET_CLEAR;
        final it.unimi.dsi.fastutil.ints.IntArrayList out = new it.unimi.dsi.fastutil.ints.IntArrayList();
        final double[] at = new double[4];
        final double[] on = new double[3];
        for (int i = 0; i < n; i++) {
            final RiverGraphEdge e = rivers.get(i);
            final double[] al = alongs[i];
            for (int j = 0; j < al.length; j++) {
                e.fractal().pointAt(al[j], at);
                final double r = com.AdamNew.dynamicwaters.HydrologyManager.waterRadiusAt(e, at[0], at[1]) + MEET_CLEAR;
                for (int q = 0; q < n; q++) {
                    if (q == i) continue;
                    final RiverGraphEdge other = rivers.get(q);
                    final double far = r + reach[q];
                    if (other.fractal().boxDistanceSq(at[0], at[1]) > far * far) continue;
                    final double[] course = alongs[q];
                    final double len = course[course.length - 1];
                    for (double s : ACROSS) {
                        final double x = at[0] - at[3] * r * s, z = at[1] + at[2] * r * s;
                        final double d = Math.sqrt(other.fractal().nearestPointIn(x, z, 0.0, Double.POSITIVE_INFINITY, on));
                        final double wide = com.AdamNew.dynamicwaters.HydrologyManager.waterRadiusAt(other, x, z) + MEET_CLEAR;
                        if (d >= wide) continue;
                        final double there = Mth.clamp(on[2], 0.0, len);
                        final double near = MEET_OWN * (r + wide);
                        if (runsOn(i, al[al.length - 1] - al[j], q, there, near, down, stem, alongs)
                                || runsOn(q, len - there, i, al[j], near, down, stem, alongs)) continue;
                        final int k = (int) Math.round(there / len * (course.length - 1));
                        touch[i][j] = true;
                        touch[q][k] = true;
                        out.add(i);
                        out.add(j);
                        out.add(q);
                        out.add(k);
                        break;
                    }
                }
            }
        }
        return out.toIntArray();
    }

    private static boolean runsOn(int from, double left, int to, double along, double near, int[] down, int[] stem,
            double[][] alongs) {
        double ran = left;
        for (int k = from; ran < near && down[k] >= 0 && stem[down[k]] == k; ) {
            k = down[k];
            if (k == to) return ran + along < near;
            ran += alongs[k][alongs[k].length - 1];
        }
        return false;
    }

    private static double[][] highest(double[][] land, double[][] alongs, int[] down, double[] joins, Integer[] order,
            int[] meets) {
        final int n = land.length;
        while (true) {
            final double[][] most = new double[n][];
            final List<List<double[]>> inflow = new ArrayList<>(n);
            for (int i = 0; i < n; i++) inflow.add(null);
            for (int o = 0; o < n; o++) {
                final int i = order[o];
                final double[] al = alongs[i];
                final int m = al.length;
                final double[] w = new double[m];
                double run = Double.POSITIVE_INFINITY;
                final List<double[]> into = inflow.get(i);
                for (int j = 0; j < m; j++) {
                    if (into != null) {
                        for (double[] q : into) {
                            if (q[0] <= al[j] || j == m - 1) run = Math.min(run, q[1]);
                        }
                    }
                    run = Math.min(run, land[i][j]);
                    w[j] = Math.max(0.0, Math.min(RAISE_MOST, run));
                }
                most[i] = w;
                if (down[i] >= 0) {
                    if (inflow.get(down[i]) == null) inflow.set(down[i], new ArrayList<>(2));
                    inflow.get(down[i]).add(new double[] { joins[i], w[m - 1] });
                }
            }
            boolean again = false;
            for (int k = 0; k < meets.length; k += 4) {
                final double one = most[meets[k]][meets[k + 1]], other = most[meets[k + 2]][meets[k + 3]];
                if (one == other) continue;
                if (one > other) land[meets[k]][meets[k + 1]] = Math.min(land[meets[k]][meets[k + 1]], other);
                else land[meets[k + 2]][meets[k + 3]] = Math.min(land[meets[k + 2]][meets[k + 3]], one);
                again = true;
            }
            if (!again) return most;
        }
    }

    private static boolean lowered(List<RiverGraphEdge> rivers, double[][] alongs, int[] meets, double[][] land) {
        boolean any = false;
        for (int k = 0; k < meets.length; k += 4) {
            final int i = meets[k], j = meets[k + 1], q = meets[k + 2], at = meets[k + 3];
            final int one = rivers.get(i).raiseAt(alongs[i][j]), other = rivers.get(q).raiseAt(alongs[q][at]);
            if (one == other) continue;
            if (one > other) land[i][j] = Math.min(land[i][j], other);
            else land[q][at] = Math.min(land[q][at], one);
            any = true;
        }
        return any;
    }

    private static float[] gorgesOf(RiverGraphEdge e, double[] al, boolean[] canyon, boolean headwater, long worldSeed, int chance,
            ChunkGenerator generator, RandomState randomState, int seaLevel) {
        final boolean none = chance <= 0 || e.width > CANYON_WIDTH_MAX;
        if (none && !e.deep()) return null;
        final double[] at = new double[4];
        final int m = al.length;
        final boolean[] in = new boolean[m];
        for (int j = 0; j < m; j++) {
            if (e.deepAt(al[j], false)) {
                canyon[j] = in[j] = longCanyon(e, al[j], seaLevel - 1 + e.raiseAt(al[j]), at, generator, randomState);
                continue;
            }
            if (none) continue;
            if (!canyon[j]) {
                if (headwater && al[j] < GORGE_SOURCE) continue;
                e.fractal().pointAt(al[j], at);
                if (!gorgePlace(at[0], at[1], worldSeed, chance)) continue;
            }
            in[j] = canyonDeep(e, al[j], seaLevel - 1 + e.raiseAt(al[j]), canyon[j] ? CANYON_LEAST_DEEP : GORGE_LEAST, at,
                    generator, randomState);
        }
        it.unimi.dsi.fastutil.floats.FloatArrayList out = null;
        for (int j = 0; j < m; j++) {
            if (!in[j]) continue;
            int k = j;
            boolean worn = canyon[j];
            while (k + 1 < m && in[k + 1]) worn |= canyon[++k];
            if (worn || al[k] - al[j] >= GORGE_RUN) {
                if (out == null) out = new it.unimi.dsi.fastutil.floats.FloatArrayList();
                for (int q = j; q <= k; q = q < k ? Math.min(k, q + 4) : k + 1) {
                    e.fractal().pointAt(al[q], at);
                    out.add((float) at[0]);
                    out.add((float) at[1]);
                    out.add(e.raiseAt(al[q]));
                    out.add(canyon[q] && !e.deep() ? CANYON_FADE : GORGE_FADE);
                }
            }
            j = k;
        }
        return out == null ? null : out.toFloatArray();
    }

    private static boolean longCanyon(RiverGraphEdge e, double along, int water, double[] at, ChunkGenerator generator,
            RandomState randomState) {
        e.fractal().pointAt(along, at);
        final double r = com.AdamNew.dynamicwaters.HydrologyManager.waterRadiusAt(e, at[0], at[1]) + CANYON_SIDE;
        return Math.max(ground(at[0] - at[3] * r, at[1] + at[2] * r, generator, randomState),
                ground(at[0] + at[3] * r, at[1] - at[2] * r, generator, randomState)) - water >= GORGE_LEAST;
    }

    private static void gorgesAbove(RiverGraphEdge e, int i, float[][] gorges, List<List<RiverGraphEdge>> ups,
            Map<RiverGraphEdge, Integer> index, it.unimi.dsi.fastutil.floats.FloatArrayList out, int hops, double[] on) {
        for (RiverGraphEdge u : ups.get(i)) {
            final int k = index.get(u);
            gorgesNear(e, gorges[k], out, on);
            if (hops > 1) gorgesAbove(e, k, gorges, ups, index, out, hops - 1, on);
        }
    }

    private static void gorgesNear(RiverGraphEdge e, float[] others, it.unimi.dsi.fastutil.floats.FloatArrayList out, double[] on) {
        if (others == null) return;
        for (int k = 0; k < others.length; k += RiverGraphEdge.GORGE_FLOATS) {
            if (e.fractal().nearestPointIn(others[k], others[k + 1], 0.0, Double.POSITIVE_INFINITY, on) > GORGE_NEAR * GORGE_NEAR) continue;
            for (int q = 0; q < 3; q++) out.add(others[k + q]);
            out.add(Math.min(others[k + 3], GORGE_NEAR_FADE));
        }
    }

    private static boolean gorgePlace(double x, double z, long worldSeed, int chance) {
        final int ci = Mth.floor(x / GORGE_PLACE), cj = Mth.floor(z / GORGE_PLACE);
        double best = Double.POSITIVE_INFINITY;
        long of = 0L;
        for (int i = ci - 1; i <= ci + 1; i++) {
            for (int j = cj - 1; j <= cj + 1; j++) {
                final long h = it.unimi.dsi.fastutil.HashCommon.mix(worldSeed ^ 0x2545F4914F6CDD1DL
                        ^ (i * 0x9E3779B97F4A7C15L) ^ (j * 0xC2B2AE3D27D4EB4FL));
                final double px = (i + (h & 0xFFFFL) / 65536.0) * GORGE_PLACE, pz = (j + (h >>> 16 & 0xFFFFL) / 65536.0) * GORGE_PLACE;
                final double d = (px - x) * (px - x) + (pz - z) * (pz - z);
                if (d < best) {
                    best = d;
                    of = h;
                }
            }
        }
        return Math.floorMod(of >>> 32, 100L) < chance;
    }

    private static double canyonLength(RiverGraphEdge e, double along, long worldSeed, int chance) {
        final double[] at = new double[4];
        e.fractal().pointAt(along, at);
        final long h = it.unimi.dsi.fastutil.HashCommon.mix(worldSeed ^ 0x3C6EF372FE94F82BL
                ^ (Math.round(at[0]) * 0x9E3779B97F4A7C15L) ^ (Math.round(at[1]) * 0xC2B2AE3D27D4EB4FL));
        if (Math.floorMod(h, 100L) >= chance) return 0.0;
        return CANYON_LEN_MIN + (CANYON_LEN_MAX - CANYON_LEN_MIN) * (Math.floorMod(h >>> 8, 1000L) / 1000.0);
    }

    private static int canyonUp(RiverGraphEdge e, double[] al, int from, double len, int level, double least,
            boolean goesOn, ChunkGenerator generator, RandomState randomState, int seaLevel) {
        final double[] at = new double[4];
        final int water = seaLevel - 1 + level;
        int q = from;
        while (q > (goesOn ? 0 : 1) && al[q - 1] >= least && al[from] - al[q - 1] <= len
                && canyonDeep(e, al[q - 1], water, 1, at, generator, randomState)) q--;
        return q;
    }

    private static boolean canyonDeep(RiverGraphEdge e, double along, int water, int least, double[] at,
            ChunkGenerator generator, RandomState randomState) {
        e.fractal().pointAt(along, at);
        final double r = com.AdamNew.dynamicwaters.HydrologyManager.waterRadiusAt(e, at[0], at[1]) + CANYON_SIDE;
        final double px = -at[3], pz = at[2];
        final double c = ground(at[0], at[1], generator, randomState);
        final double a = ground(at[0] + px * r, at[1] + pz * r, generator, randomState);
        final double b = ground(at[0] - px * r, at[1] - pz * r, generator, randomState);
        return Math.min(c, Math.min(a, b)) - water >= least && Math.max(c, Math.min(a, b)) - water <= CANYON_DEPTH_MAX
                && Math.max(a, b) - water <= CANYON_SLOPE_MAX;
    }

    private static double[] rapidsAt(RiverGraphEdge e, double[] al, double[] w, int k, int level, int top, double below,
            long worldSeed, int chance, boolean[] meet, double least) {
        final int n = top - level;
        final int m = al.length;
        if (n < 2) return null;
        final double[] at = new double[4];
        e.fractal().pointAt(al[k], at);
        final long h = it.unimi.dsi.fastutil.HashCommon.mix(worldSeed ^ 0x6A09E667BB67AE85L
                ^ (Math.round(at[0]) * 0x9E3779B97F4A7C15L) ^ (Math.round(at[1]) * 0xC2B2AE3D27D4EB4FL));
        if (Math.floorMod(h, 100L) >= chance) return null;
        final double gap = RAPIDS_GAP_MIN + (RAPIDS_GAP_MAX - RAPIDS_GAP_MIN) * (Math.floorMod(h >>> 8, 1000L) / 1000.0);
        int under = k, over = k;
        while (under + 1 < m && !meet[under + 1]) under++;
        while (over > 0 && !meet[over - 1]) over--;
        final double lowest = Math.min(al[k] + (n - 1) * gap, Math.min(Math.min(al[m - 2] - 1.0, below - RAPIDS_AFTER),
                al[under]));
        final double first = Math.max(Math.max(al[1], al[over]), least);
        final double[] p = rapidsFrom(al, w, k, level, n, lowest, gap);
        if (p[n - 1] > first) return p;

        final double fit = (lowest - first - 1.0) / (n - 1);
        if (fit >= gap || fit < RAPIDS_GAP_LEAST) return null;
        final double[] q = rapidsFrom(al, w, k, level, n, lowest, fit);
        return q[n - 1] > first ? q : null;
    }

    private static double[] rapidsFrom(double[] al, double[] w, int k, int level, int n, double lowest, double gap) {
        final double[] p = new double[n];
        for (int r = 0; r < n; r++) {
            p[r] = Math.min(r == 0 ? lowest : p[r - 1] - gap, lowestAt(al, w, k, level + r + 1));
        }
        return p;
    }

    private static double lowestAt(double[] al, double[] w, int k, int level) {
        if (w[k] < level) return Double.NEGATIVE_INFINITY;
        int q = k;
        while (q + 1 < w.length && w[q + 1] >= level) q++;
        if (q + 1 >= w.length) return al[q];
        return al[q] + (al[q + 1] - al[q]) * (w[q] - level) / Math.max(1.0E-6, w[q] - w[q + 1]);
    }

    private static void ownSteps(RiverGraphEdge e, it.unimi.dsi.fastutil.floats.FloatArrayList out, double[] at) {
        for (int r = 1; r < e.runs(); r++) {
            e.fractal().pointAt(e.runFrom(r), at);
            out.add((float) at[0]);
            out.add((float) at[1]);
            out.add(e.runRaise(r - 1) - e.runRaise(r));
            out.add(e.runRaise(r));
            out.add((float) at[2]);
            out.add((float) at[3]);
        }
    }

    static final double FEED_REACH = 320.0;

    static final int FEED_HOPS = 3;

    private static void fedSteps(List<RiverGraphEdge> upstream, int headLevel, double hx, double hz, List<List<RiverGraphEdge>> ups,
            Map<RiverGraphEdge, Integer> index, it.unimi.dsi.fastutil.floats.FloatArrayList out, int hops, double[] at) {
        for (RiverGraphEdge u : upstream) {
            if (hops < FEED_HOPS && u.drainRaise() != headLevel) continue;
            final int level = u.drainRaise();
            final int last = u.runs() - 1;
            if (last > 0) {
                u.fractal().pointAt(u.runFrom(last), at);
                if ((at[0] - hx) * (at[0] - hx) + (at[1] - hz) * (at[1] - hz) > FEED_REACH * FEED_REACH) continue;
                out.add((float) at[0]);
                out.add((float) at[1]);
                out.add(u.runRaise(last - 1) - level);
                out.add(level);
                out.add((float) at[2]);
                out.add((float) at[3]);
            } else if (hops > 1) {
                final Integer k = index.get(u);
                if (k != null) fedSteps(ups.get(k), level, hx, hz, ups, index, out, hops - 1, at);
            }
        }
    }

    private static double[] valleySide(RiverGraphEdge e, RiverGraphEdge drain, List<RiverGraphEdge> siblings, int junction,
            double[] w, double[] al, ChunkGenerator generator, RandomState randomState, int seaLevel) {
        final double[] out = w.clone();
        final double reach = com.AdamNew.dynamicwaters.HydrologyManager.lowlandCorridorReach();
        final RiverPathFractal f = e.fractal();
        final double[] at = new double[4];
        final double[] side = { 0.0, 1.0, -1.0, 0.5, -0.5 };

        final List<RiverGraphEdge> lower = new ArrayList<>();
        int hops = 0;
        for (RiverGraphEdge q = drain; q != null && hops < 2; q = q.drainEdge(), hops++) lower.add(q);
        final int chain = lower.size();
        for (RiverGraphEdge s : siblings) {
            if (s != e) lower.add(s);
        }
        double run = Double.POSITIVE_INFINITY;
        for (int j = 0; j < w.length; j++) {
            f.pointAt(al[j], at);
            final double r = com.AdamNew.dynamicwaters.HydrologyManager.waterRadiusAt(e, at[0], at[1]) + BANK_SIDE;
            final double px = -at[3], pz = at[2];
            double low = Double.POSITIVE_INFINITY;
            for (int k = 0; k < lower.size(); k++) {
                final RiverGraphEdge q = lower.get(k);
                final double far = reach + r + q.maxWaterRadius();
                if (q.fractal().boxDistanceSq(at[0], at[1]) > far * far) continue;
                for (double s : side) {
                    final double x = at[0] + px * r * s, z = at[1] + pz * r * s;
                    low = Math.min(low, com.AdamNew.dynamicwaters.HydrologyManager.cutGroundOf(q, x, z,
                            ground(x, z, generator, randomState), generator, randomState, seaLevel, k < chain,
                            k < chain ? -1 : junction));
                }
            }
            if (low < Double.POSITIVE_INFINITY) run = Math.min(run, low - INCISE - (seaLevel - 1));
            out[j] = Math.max(0.0, Math.min(out[j], run));
        }
        return out;
    }

    private static double ground(double x, double z, ChunkGenerator generator, RandomState randomState) {
        final int cell = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.CELL_SIZE;
        final double fx = x / cell, fz = z / cell;
        final int i = Mth.floor(fx), j = Mth.floor(fz);
        final double tx = fx - i, tz = fz - j;
        final double h00 = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.sample(i, j, generator, randomState);
        final double h10 = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.sample(i + 1, j, generator, randomState);
        final double h01 = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.sample(i, j + 1, generator, randomState);
        final double h11 = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.sample(i + 1, j + 1, generator, randomState);
        return Mth.lerp(tz, Mth.lerp(tx, h00, h10), Mth.lerp(tx, h01, h11));
    }

    private static void labDump(int rx, int rz, List<RiverGraphEdge> rivers, double[][] most, double[][] alongs, int[] down,
            int seaLevel) {
        final String file = System.getProperty("dynamicwaters.labLevels");
        if (file == null) return;
        final StringBuilder sb = new StringBuilder();
        final double[] at = new double[4];
        for (int i = 0; i < rivers.size(); i++) {
            final RiverGraphEdge e = rivers.get(i);
            sb.append("R ").append(rx).append(' ').append(rz).append(' ').append(i).append(' ').append(down[i]).append(' ')
                    .append(e.width).append('\n');
            for (int j = 0; j < most[i].length; j++) {
                e.fractal().pointAt(alongs[i][j], at);
                sb.append(String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f %.1f %d %.1f%n", alongs[i][j], at[0], at[1],
                        most[i][j], e.raiseAt(alongs[i][j]),
                        com.AdamNew.dynamicwaters.HydrologyManager.waterRadiusAt(e, at[0], at[1])));
            }
            final float[] g = e.gorges();
            for (int k = 0; g != null && k < g.length; k += RiverGraphEdge.GORGE_FLOATS) {
                sb.append(String.format(java.util.Locale.ROOT, "G %.1f %.1f %.0f %.0f%n", g[k], g[k + 1], g[k + 2], g[k + 3]));
            }
            final float[] s = e.steps();
            for (int k = 0; s != null && k + RiverGraphEdge.STEP_FLOATS <= s.length; k += RiverGraphEdge.STEP_FLOATS) {
                sb.append(String.format(java.util.Locale.ROOT, "S %.1f %.1f drop %.0f raise %.0f dir %.2f %.2f%n",
                        s[k], s[k + 1], s[k + 2], s[k + 3], s[k + 4], s[k + 5]));
            }
        }
        synchronized (RiverLevels.class) {
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of(file), sb, java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.APPEND);
            } catch (java.io.IOException ignored) {
            }
        }
    }
}
