package com.AdamNew.dynamicwaters.river;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.HydrologyManager;
import com.AdamNew.dynamicwaters.terrain.CoarseHeightField;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class RiverReaches {
    private RiverReaches() {
    }

    static final byte CALM = 0, MEANDERS = 1, CANYON = 2, HORSESHOE = 3, DOUBLE = 4;

    record Course(double[] x, double[] z, double[] s, byte[] kind) {
        int size() {
            return x.length;
        }

        double length() {
            return s[s.length - 1];
        }

        int at(double along) {
            final int k = Arrays.binarySearch(s, along);
            return Mth.clamp(k >= 0 ? k : -k - 2, 0, s.length - 2);
        }

        void point(double along, double[] out) {
            final int k = at(along);
            final double t = Mth.clamp((along - s[k]) / Math.max(1.0E-9, s[k + 1] - s[k]), 0.0, 1.0);
            out[0] = Mth.lerp(t, x[k], x[k + 1]);
            out[1] = Mth.lerp(t, z[k], z[k + 1]);
        }
    }

    static final double DENSE = 3.0;

    private static final double STEP = 16.0;

    private static final double GATHERS = 2.4;

    private static final double EASE = 3.2, EASE_AGAIN = 1.6, SWAY = 1.5, SWAY_MORE = 0.7, SWAY_WAVE = 1150.0, SWAY_MORE_WAVE = 520.0;

    private static final double HIGH = 9.0;

    private static final double BLUFF = 18.0;

    private static final double HIGHEST = 58.0;

    private static final double LOOP_WIDTH = 40.0;

    private static final double LOOP_FROM = 10.0, LOOPS_APART = 14.0, LOOP_LUCK = 10.0;

    private static final double HEAD_CALM = 5.0, MOUTH_CALM = 4.0;

    private static final double NECK_ROCK = 62.0, NECK_SOFT = 0.6;

    private static final double NECK_LEAST = 104.0;

    private static final double CORNER = 30.0;

    private static final int SEASONS = 240, SETTLE = 60;

    private static final double OWN = -1.0, ABOVE = 2.5, FADE = 0.72, WEAR = 0.12;

    private static final double BEND_MOST = 0.9;

    private record Odds(double loop, double another, double horseshoe, double canyon, double meanders) {
        static Odds of(Config.LongRiverShapes often) {
            return often == Config.LongRiverShapes.RARE ? new Odds(0.4, 0.0, 0.65, 0.45, 0.35)
                    : new Odds(0.9, 0.35, 0.65, 0.70, 0.5);
        }
    }

    private static final class Way {
        LongRivers.Trunk trunk;
        RiverNetworkBuilder.LandGrid land;
        ChunkGenerator generator;
        RandomState randomState;
        long seed;
        int draws;

        int n;
        double[] x, z, level, width, wear;
        byte[] kind;
        double widest, total;
        final List<Loop> loops = new ArrayList<>();

        double draw() {
            long h = seed ^ ++draws * 0xD6E8FEB86659FD93L;
            h = it.unimi.dsi.fastutil.HashCommon.mix(it.unimi.dsi.fastutil.HashCommon.mix(h));
            return (h >>> 11) * 0x1.0p-53;
        }

        double ground(double px, double pz) {
            return land.relief(px, pz, generator, randomState);
        }

        int index(double along) {
            return Mth.clamp((int) (along / STEP), 0, n - 1);
        }
    }

    private record Loop(byte kind, int from, int to, double[] points, double value) {
    }

    private record Line(double[] x, double[] z, double[] u) {
    }

    static LongRivers.Trunk shape(LongRivers.Trunk trunk, long seed, Config.LongRiverShapes often, RiverNetworkBuilder.LandGrid land,
            ChunkGenerator generator, RandomState randomState) {
        if (often == Config.LongRiverShapes.OFF || trunk.size() < 8) return trunk;
        final Way way = new Way();
        way.trunk = trunk;
        way.land = land;
        way.generator = generator;
        way.randomState = randomState;
        way.seed = it.unimi.dsi.fastutil.HashCommon.mix(seed ^ trunk.cellX() * 0x8CB92BA72F3D8DD7L ^ trunk.cellZ() * 0x9FB21C651E98DF25L);
        warm(trunk, land, generator, randomState);
        layWay(way);
        final double[] off = plan(way, Odds.of(often));
        if (LAB) lab(way);
        final Line line = run(way, start(way, off));
        return onGrid(way, line);
    }

    private static final boolean LAB = Boolean.getBoolean("dynamicwaters.labLongRivers");

    private static void lab(Way way) {
        final StringBuilder sb = new StringBuilder();
        for (int i = 0, j; i < way.n; i = j) {
            for (j = i + 1; j < way.n && way.kind[j] == way.kind[i]; ) j++;
            sb.append(' ').append(way.kind[i]).append(':').append(Math.round(way.x[i])).append(',').append(Math.round(way.z[i]))
                    .append(',').append(Math.round(way.width[i])).append(',').append((int) ((j - i) * STEP));
        }
        com.mojang.logging.LogUtils.getLogger().info("Dynamic Waters lab: reaches {} {}:{}", way.trunk.cellX(), way.trunk.cellZ(), sb);
    }

    private static void warm(LongRivers.Trunk trunk, RiverNetworkBuilder.LandGrid land, ChunkGenerator generator,
            RandomState randomState) {
        final int round = 9;
        final it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet cells = new it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet();
        for (int k = 0; k < trunk.size(); k++) {
            for (int dz = -round; dz <= round; dz++) {
                for (int dx = -round; dx <= round; dx++) {
                    cells.add((long) (trunk.x()[k] + dx) << 32 | trunk.z()[k] + dz & 0xFFFFFFFFL);
                }
            }
        }
        final long[] all = cells.toLongArray();
        CoarseHeightField.forEachParallel(all.length, i -> land.relief((double) ((int) (all[i] >> 32) * LongRivers.FINE),
                (double) ((int) all[i] * LongRivers.FINE), generator, randomState));
    }

    private static double length(double x, double z) {
        return Math.sqrt(x * x + z * z);
    }

    private static double smooth(double t) {
        final double c = Mth.clamp(t, 0.0, 1.0);
        return c * c * (3.0 - 2.0 * c);
    }

    private static void layWay(Way way) {
        final LongRivers.Trunk t = way.trunk;
        final int m = t.size();
        final double[] px = new double[m], pz = new double[m], along = new double[m];
        for (int k = 0; k < m; k++) {
            px[k] = t.x()[m - 1 - k] * (double) LongRivers.FINE;
            pz[k] = t.z()[m - 1 - k] * (double) LongRivers.FINE;
            if (k > 0) along[k] = along[k - 1] + length(px[k] - px[k - 1], pz[k] - pz[k - 1]);
        }
        final int n = (int) (along[m - 1] / STEP) + 1;
        way.n = n;
        way.total = (n - 1) * STEP;
        way.x = new double[n];
        way.z = new double[n];
        way.level = new double[n];
        way.width = new double[n];
        for (int i = 0, k = 0; i < n; i++) {
            final double s = i * STEP;
            while (k < m - 2 && along[k + 1] < s) k++;
            final double f = (s - along[k]) / (along[k + 1] - along[k]);
            way.x[i] = px[k] + (px[k + 1] - px[k]) * f;
            way.z[i] = pz[k] + (pz[k + 1] - pz[k]) * f;
            way.level[i] = t.level()[m - 2 - k];
            way.width[i] = 2.0 * HydrologyManager.normalRiverWaterRadius(Math.min(RiverGraphEdge.LONG_WIDTH,
                    RiverNetworkBuilder.catchmentWidth(GATHERS * Math.max(s, 60.0))));
            way.widest = Math.max(way.widest, way.width[i]);
        }
        ease(way.x, way.z, way.width, EASE);
        ease(way.x, way.z, way.width, EASE_AGAIN);
        final long salt = way.seed ^ 0x5851F42D4C957F2DL;
        final double[] nx = new double[n], nz = new double[n];
        final double[] out = new double[2];
        for (int i = 0; i < n; i++) {
            across(way, i, out);
            final double w = way.width[i], s = i * STEP, ends = smooth(s / (6.0 * w)) * smooth((way.total - s) / (6.0 * w));
            final double by = ends * w * (SWAY * RiverNetworkBuilder.valueNoise(s / SWAY_WAVE, 3.3, salt)
                    + SWAY_MORE * RiverNetworkBuilder.valueNoise(s / SWAY_MORE_WAVE, 9.1, salt));
            nx[i] = way.x[i] + out[0] * by;
            nz[i] = way.z[i] + out[1] * by;

            if (way.level[i] > 0.0 && way.ground(nx[i], nz[i]) < way.level[i] - 1.0) {
                nx[i] = way.x[i];
                nz[i] = way.z[i];
            }
        }
        way.x = nx;
        way.z = nz;
        ease(way.x, way.z, way.width, 1.0);
    }

    private static void ease(double[] x, double[] z, double[] width, double widths) {
        final int n = x.length;
        final double[] ox = x.clone(), oz = z.clone();
        for (int i = 0; i < n; i++) {
            final int r = Math.min((int) (widths * width[i] / STEP), Math.min(i, n - 1 - i));
            double sx = 0.0, sz = 0.0, sw = 0.0;
            for (int q = -r; q <= r; q++) {
                final double f = (double) q / (r + 1), w = 1.0 - f * f;
                sx += w * ox[i + q];
                sz += w * oz[i + q];
                sw += w;
            }
            x[i] = sx / sw;
            z[i] = sz / sw;
        }
    }

    private static void across(Way way, int i, double[] out) {
        final int a = Math.max(0, i - 4), b = Math.min(way.n - 1, i + 4);
        final double dx = way.x[b] - way.x[a], dz = way.z[b] - way.z[a], l = Math.max(1.0E-9, length(dx, dz));
        out[0] = dz / l;
        out[1] = -dx / l;
    }

    private static double[] plan(Way way, Odds odds) {
        final int n = way.n;
        way.kind = new byte[n];
        way.wear = new double[n];
        final double[] off = new double[n], high = new double[n], side = new double[2];
        for (int i = 0; i < n; i++) {
            across(way, i, side);
            double low = way.ground(way.x[i], way.z[i]) - way.level[i] + 4.0;
            for (double d : new double[] { 2.2, 4.0 }) {
                final double r = d * way.width[i];
                low = Math.min(low, way.ground(way.x[i] + side[0] * r, way.z[i] + side[1] * r) - way.level[i]);
                low = Math.min(low, way.ground(way.x[i] - side[0] * r, way.z[i] - side[1] * r) - way.level[i]);
            }
            high[i] = low;
        }
        final double[] bend = { way.draw() < 0.5 ? 1.0 : -1.0 };
        loops(way, odds);
        int loop = 0;
        byte last = CALM;
        for (int i = 0; i < n;) {
            final double w = way.width[Math.min(n - 1, i + 4)];
            int to = Math.min(n, i + (int) ((9.0 + 8.0 * way.draw()) * w / STEP) + 1);
            final double calm = way.draw(), other = way.draw();
            byte kind;
            if (i * STEP < HEAD_CALM * w) {
                kind = CALM;
                to = Math.min(n, i + (int) ((HEAD_CALM + 3.0 * calm) * w / STEP) + 1);
            } else if (lowQuarter(high, i, to) >= HIGH) {
                kind = other < odds.canyon ? CANYON : CALM;
            } else {
                kind = other < (last == CALM ? Math.max(0.85, odds.meanders) : odds.meanders) ? MEANDERS : CALM;
            }
            if (kind == CALM && i * STEP >= HEAD_CALM * w) to = Math.min(n, i + (int) ((6.0 + 6.0 * way.draw()) * w / STEP) + 1);
            if (kind == MEANDERS) to = Math.min(n, i + (int) ((14.0 + 12.0 * way.draw()) * w / STEP) + 1);

            if (loop < way.loops.size()) {
                final Loop next = way.loops.get(loop);
                if (i == next.from) {
                    kind = next.kind;
                    to = next.to;
                    loop++;
                } else if (to > next.from - (int) (4.0 * w / STEP)) {
                    to = next.from;
                    if (to - i < (int) (6.0 * w / STEP) && kind == MEANDERS) kind = CALM;
                }
            }
            stretch(way, off, bend, i, to, kind);
            last = kind;
            i = to;
        }

        final double[] wear = way.wear.clone();
        for (int i = 0; i < n; i++) {
            double sum = 0.0;
            int count = 0;
            for (int q = Math.max(0, i - 6); q <= Math.min(n - 1, i + 6); q++, count++) sum += wear[q];
            way.wear[i] = sum / count;
        }
        return off;
    }

    private static void loops(Way way, Odds odds) {
        final double first = way.draw(), second = way.draw(), kind = way.draw();
        if (first >= odds.loop) return;
        final List<Loop> found = new ArrayList<>();
        final boolean shoe = kind < odds.horseshoe;
        final int end = way.n;
        for (int i = 0; i < end;) {
            final double w = way.width[i];
            if (i * STEP >= LOOP_FROM * w && w >= LOOP_WIDTH) {
                for (byte k = HORSESHOE; k <= DOUBLE; k++) {
                    final Loop l = loopFrom(way, i, k);
                    if (l != null) found.add(l);
                }
            }
            i += Math.max(1, (int) (2.5 * w / STEP));
        }

        Loop best = null;
        for (Loop l : found) {
            if (best == null || better(l, best, shoe)) best = l;
        }
        if (best == null) return;
        way.loops.add(best);
        if (second >= odds.another) return;
        Loop other = null;
        for (Loop l : found) {
            final double apart = LOOPS_APART * way.width[l.from] / STEP;
            if (l.from < best.to + apart && l.to > best.from - apart) continue;
            if (other == null || better(l, other, best.kind != HORSESHOE)) other = l;
        }
        if (other != null) way.loops.add(other.from < best.from ? 0 : 1, other);
    }

    private static boolean better(Loop a, Loop b, boolean shoe) {
        final boolean as = a.kind == HORSESHOE == shoe, bs = b.kind == HORSESHOE == shoe;
        return as != bs ? as : a.value > b.value;
    }

    private static double lowQuarter(double[] v, int from, int to) {
        final double[] part = Arrays.copyOfRange(v, from, to);
        Arrays.sort(part);
        return part[part.length / 4];
    }

    private static void stretch(Way way, double[] off, double[] bend, int i, int to, byte kind) {
        final double soft = kind == CALM ? 0.12 : kind == MEANDERS ? 1.5 : kind == CANYON ? 0.35 : 0.42;
        final double wear = soft * (0.8 + 0.4 * way.draw());
        for (int q = i; q < to; q++) {
            way.kind[q] = kind;
            way.wear[q] = wear;
        }
        if (kind != MEANDERS && kind != CANYON) return;

        double from = i * STEP, at = from, offFrom = 0.0;
        while (true) {
            final double w = way.width[way.index(at)], end = to * STEP;
            final double a = way.draw(), b = way.draw(), c = way.draw(), d = way.draw();
            at += (kind == MEANDERS ? 3.1 + 2.6 * a : 2.6 + 6.0 * a * b + 1.2 * c) * w;
            final boolean done = at > end - 1.5 * w;
            if (done) at = end;
            if (kind == MEANDERS || d < 0.8) bend[0] = -bend[0];
            final double size = kind == MEANDERS ? 0.55 + 0.8 * way.draw() : 0.5 + 1.5 * way.draw();
            final double offTo = done ? 0.0 : bend[0] * w * size;
            for (int q = Math.max(i, (int) Math.ceil(from / STEP)); q < to && q * STEP <= at; q++) {
                final double f = (q * STEP - from) / Math.max(1.0E-9, at - from);
                off[q] = offFrom + (offTo - offFrom) * (kind == CANYON ? f : smooth(f));
            }
            if (done) return;
            from = at;
            offFrom = offTo;
        }
    }

    private static Loop loopFrom(Way way, int i, byte kind) {
        final double w = way.width[Math.min(way.n - 1, i + 10)];
        Loop best = null;
        double bestValue = Double.NEGATIVE_INFINITY;
        for (int tries = 0; tries < 4; tries++) {
            final double turn = Math.toRadians(kind == HORSESHOE ? 100.0 + 18.0 * way.draw() : 92.0 + 16.0 * way.draw());
            final double radius = (1.45 + 0.5 * way.draw()) * w;
            final double skew = 0.10 * (way.draw() - 0.5);
            final int from = i + (int) (way.draw() * 2.5 * w / STEP);
            final double[] wave = wave(turn, 2.0 * Math.PI * turn * radius, kind == HORSESHOE ? 1 : 2, skew);
            final double chord = wave[wave.length - 2];
            int to = from;
            while (to < way.n && (to == from || length(way.x[to] - way.x[from], way.z[to] - way.z[from]) < chord)) to++;
            if (to > way.n - 1 - (int) (MOUTH_CALM * w / STEP)) continue;
            final double dx = way.x[to] - way.x[from], dz = way.z[to] - way.z[from], l = length(dx, dz);
            final double c = dx / l, s = dz / l, scale = l / chord;
            for (int hand = -1; hand <= 1; hand += 2) {
                final double[] p = new double[wave.length];
                final double[] over = new double[(wave.length / 2 + 2) / 3];
                for (int k = 0; k < p.length; k += 2) {
                    p[k] = way.x[from] + scale * (wave[k] * c - hand * wave[k + 1] * s);
                    p[k + 1] = way.z[from] + scale * (wave[k] * s + hand * wave[k + 1] * c);
                    if (k % 6 == 0) {
                        over[k / 6] = way.ground(p[k], p[k + 1]) - way.level[from + (int) ((long) (to - from) * k / p.length)];
                    }
                }
                Arrays.sort(over);
                final double lowest = over[0], third = over[over.length / 3], most = over[over.length - 3];
                if (lowest < 2.0 || third < HIGH || most > HIGHEST + 12.0) continue;
                final double value = Math.min(20.0, lowest) + Math.min(32.0, third) - 2.0 * Math.max(0.0, most - HIGHEST)
                        + LOOP_LUCK * way.draw();
                if (value <= bestValue) continue;
                bestValue = value;
                best = new Loop(kind, from, to, p, value);
            }
        }
        return best;
    }

    private static double[] wave(double turn, double length, int loops, double skew) {
        final int leg = 20, half = 30, m = 2 * leg + half * loops;
        final double h = length / (2 * half);
        final double[] p = new double[2 * (m + 1)];
        for (int k = 0; k < m; k++) {
            double f;
            if (k < leg) f = StrictMath.sin(0.5 * Math.PI * k / leg);
            else if (k < leg + half * loops) f = StrictMath.cos(Math.PI * (k - leg) / half);
            else f = ((loops & 1) == 0 ? 1.0 : -1.0) * StrictMath.cos(0.5 * Math.PI * (k - leg - half * loops) / leg);
            final double heading = turn * (f + skew * f * Math.abs(f));
            p[2 * k + 2] = p[2 * k] + h * StrictMath.cos(heading);
            p[2 * k + 3] = p[2 * k + 1] + h * StrictMath.sin(heading);
        }
        final double ex = p[2 * m], ez = p[2 * m + 1], l = length(ex, ez), c = ex / l, s = ez / l;
        for (int k = 0; k < p.length; k += 2) {
            final double a = p[k], b = p[k + 1];
            p[k] = a * c + b * s;
            p[k + 1] = b * c - a * s;
        }
        return p;
    }

    private static Line start(Way way, double[] off) {
        final it.unimi.dsi.fastutil.doubles.DoubleArrayList x = new it.unimi.dsi.fastutil.doubles.DoubleArrayList();
        final it.unimi.dsi.fastutil.doubles.DoubleArrayList z = new it.unimi.dsi.fastutil.doubles.DoubleArrayList();
        final it.unimi.dsi.fastutil.doubles.DoubleArrayList u = new it.unimi.dsi.fastutil.doubles.DoubleArrayList();
        final double[] side = new double[2];
        int loop = 0;
        for (int i = 0; i < way.n;) {
            if (loop < way.loops.size() && way.loops.get(loop).from == i) {
                final Loop l = way.loops.get(loop++);
                final int m = l.points.length - 2;
                for (int k = 0; k < m; k += 2) {
                    x.add(l.points[k]);
                    z.add(l.points[k + 1]);
                    u.add((l.from + (l.to - l.from) * (double) k / m) * STEP);
                }
                i = l.to;
                continue;
            }
            across(way, i, side);
            final double w = way.width[i], s = i * STEP, by = off[i] * smooth(s / (4.0 * w)) * smooth((way.total - s) / (4.0 * w));
            x.add(way.x[i] + side[0] * by);
            z.add(way.z[i] + side[1] * by);
            u.add(s);
            i++;
        }
        final double[] sx = x.toDoubleArray(), sz = z.toDoubleArray(), su = u.toDoubleArray(), widths = new double[su.length];
        for (int k = 0; k < su.length; k++) widths[k] = way.width[way.index(su[k])];
        ease(sx, sz, widths, 0.8);
        return spaced(way, sx, sz, su, su.length);
    }

    private static Line spaced(Way way, double[] x, double[] z, double[] u, int m) {
        final double[] ox = new double[m * 3 + 2], oz = new double[ox.length], ou = new double[ox.length];
        int n = 1;
        ox[0] = x[0];
        oz[0] = z[0];
        ou[0] = u[0];
        double need = 0.5 * way.width[way.index(u[0])];
        for (int k = 1; k < m; k++) {
            final double dx = x[k] - x[k - 1], dz = z[k] - z[k - 1], l = length(dx, dz);
            double at = 0.0;
            while (l - at >= need && n < ox.length - 1) {
                at += need;
                final double f = at / l;
                ox[n] = x[k - 1] + dx * f;
                oz[n] = z[k - 1] + dz * f;
                ou[n] = u[k - 1] + (u[k] - u[k - 1]) * f;
                need = 0.5 * way.width[way.index(ou[n])];
                n++;
            }
            need -= l - at;
        }
        if (n > 2 && length(ox[n - 1] - x[m - 1], oz[n - 1] - z[m - 1]) < 0.3 * way.width[way.index(u[m - 1])]) n--;
        ox[n] = x[m - 1];
        oz[n] = z[m - 1];
        ou[n] = u[m - 1];
        n++;
        return new Line(Arrays.copyOf(ox, n), Arrays.copyOf(oz, n), Arrays.copyOf(ou, n));
    }

    private static Line run(Way way, Line line) {
        for (int season = 0; season < SEASONS; season++) {
            final int m = line.x.length;
            final double[] near = new double[m];
            final int[] neck = nearest(way, line, near, season < SEASONS - SETTLE);
            final Line worn = wear(way, line, near, season < SEASONS - SETTLE);
            final double[] x = worn.x, z = worn.z, u = worn.u;
            int n = m;
            if (neck != null) {
                System.arraycopy(x, neck[1], x, neck[0] + 1, m - neck[1]);
                System.arraycopy(z, neck[1], z, neck[0] + 1, m - neck[1]);
                System.arraycopy(u, neck[1], u, neck[0] + 1, m - neck[1]);
                n = neck[0] + 1 + m - neck[1];
            }

            double bx = x[0], bz = z[0];
            for (int k = 1; k < n - 1; k++) {
                final double cx = x[k], cz = z[k];
                x[k] = (bx + 28.0 * cx + x[k + 1]) / 30.0;
                z[k] = (bz + 28.0 * cz + z[k + 1]) / 30.0;
                bx = cx;
                bz = cz;
            }
            line = spaced(way, x, z, u, n);
        }
        return line;
    }

    private static int[] nearest(Way way, Line line, double[] near, boolean cuts) {
        final double[] x = line.x, z = line.z;
        final int m = x.length;
        Arrays.fill(near, Double.POSITIVE_INFINITY);
        final double[] run = new double[m];
        for (int k = 1; k < m; k++) run[k] = run[k - 1] + length(x[k] - x[k - 1], z[k] - z[k - 1]);
        int[] neck = null;
        for (int i = 0; i < m; i++) {
            final double w = way.width[way.index(line.u[i])];
            final boolean soft = way.kind[way.index(line.u[i])] < CANYON;
            final double least = Math.max((1.0 + NECK_SOFT) * w, NECK_LEAST) + 0.1 * w;
            for (int j = i + 1; j < m;) {
                if (run[j] - run[i] < 4.2 * w) {
                    j++;
                    continue;
                }
                final double d = length(x[j] - x[i], z[j] - z[i]);
                near[i] = Math.min(near[i], d);
                near[j] = Math.min(near[j], d);
                if (cuts && soft && d < least && way.kind[way.index(line.u[j])] < CANYON
                        && (neck == null || j - i > neck[1] - neck[0])) neck = new int[] { i, j };

                j += Math.max(1, (int) ((d - 3.2 * w - NECK_ROCK) / (0.5 * way.widest)));
            }
        }
        return neck;
    }

    private static Line wear(Way way, Line line, double[] near, boolean cuts) {
        final double[] x = line.x, z = line.z, u = line.u;
        final int m = x.length;
        final double[] nx = x.clone(), nz = z.clone();
        double above = 0.0, weight = 0.0;
        for (int i = 1; i < m - 1; i++) {
            final int at = way.index(u[i]);
            final double w = way.width[at];
            final double ax = x[i] - x[i - 1], az = z[i] - z[i - 1], bx = x[i + 1] - x[i], bz = z[i + 1] - z[i];
            final double la = length(ax, az), lb = length(bx, bz);
            final double turn = StrictMath.atan2(ax * bz - az * bx, ax * bx + az * bz);
            final double bend = Mth.clamp(turn * w / Math.max(1.0E-6, 0.5 * (la + lb)), -BEND_MOST, BEND_MOST);
            final double fade = StrictMath.exp(-FADE * la / w);
            above = above * fade + bend;
            weight = weight * fade + 1.0;
            double by = WEAR * w * way.wear[at] * (OWN * bend + ABOVE * above / weight)
                    * smooth(u[i] / (5.0 * w)) * smooth((way.total - u[i]) / (5.0 * w));
            final double tx = ax + bx, tz = az + bz, l = Math.max(1.0E-9, length(tx, tz));
            final double ox = tz / l, oz = -tx / l, out = by > 0.0 ? 1.0 : -1.0;
            final boolean gorge = way.kind[at] >= CANYON;

            final double ground = way.ground(x[i] + ox * out * w, z[i] + oz * out * w);
            final double rise = ground - way.level[at], most = gorge ? HIGHEST : BLUFF;
            if (rise > most) by /= 1.0 + (rise - most) * (rise - most) / 64.0;
            if (way.level[at] > 0.0 && rise < -0.5 || ground < -4.0) by *= 0.05;

            if (gorge || !cuts) {
                final double neck = Math.max(NECK_LEAST, gorge ? w * Math.max(1.0, RiverGraphEdge.breath(x[i], z[i])) + NECK_ROCK
                        : (1.0 + NECK_SOFT) * w);
                by *= smooth((near[i] - neck) / (0.8 * w));
            }
            final double far = length(x[i] - way.x[at], z[i] - way.z[at]) / w;
            by *= 1.0 - 0.95 * smooth((far - (way.kind[at] >= HORSESHOE ? 7.0 : 3.2)) / 2.0);
            nx[i] += ox * by;
            nz[i] += oz * by;
        }
        return new Line(nx, nz, u.clone());
    }

    private static LongRivers.Trunk onGrid(Way way, Line line) {
        final Course course = course(way, line);
        final int n = course.size();
        final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap placed = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
        placed.defaultReturnValue(-1);
        final it.unimi.dsi.fastutil.longs.LongArrayList cells = new it.unimi.dsi.fastutil.longs.LongArrayList();
        final it.unimi.dsi.fastutil.doubles.DoubleArrayList along = new it.unimi.dsi.fastutil.doubles.DoubleArrayList();
        final double f = LongRivers.FINE;
        for (int k = 0; k < n; k++) {
            final int cx = (int) Math.round(course.x[k] / f), cz = (int) Math.round(course.z[k] / f);
            final long cell = (long) cx << 32 | cz & 0xFFFFFFFFL;
            final int at = placed.get(cell);
            if (at >= 0) {
                if (at == cells.size() - 1) continue;

                if (course.s[k] - along.getDouble(at) > 3.0 * f) {
                    com.mojang.logging.LogUtils.getLogger().debug("Dynamic Waters: a long river's course comes back onto itself at {} {}",
                            Math.round(course.x[k]), Math.round(course.z[k]));
                    return way.trunk;
                }
                while (cells.size() > at + 1) {
                    placed.remove(cells.removeLong(cells.size() - 1));
                    along.removeDouble(along.size() - 1);
                }
                continue;
            }
            placed.put(cell, cells.size());
            cells.add(cell);
            along.add(course.s[k]);
        }

        for (int k = cells.size() - 2; k > 0; k--) {
            final long a = cells.getLong(k - 1), b = cells.getLong(k + 1);
            if (along.getDouble(k + 1) - along.getDouble(k) < CORNER && Math.abs((int) (a >> 32) - (int) (b >> 32)) <= 1
                    && Math.abs((int) a - (int) b) <= 1) {
                cells.removeLong(k);
                along.removeDouble(k);
            }
        }
        along.add(course.length());
        final int[] reach = reach(way, cells);
        final int first = reach[0], m = reach[1] - first;
        if (m < 3) return way.trunk;
        final int[] x = new int[m], z = new int[m];
        final double[] level = new double[m], at = new double[m];
        double water = Double.POSITIVE_INFINITY;
        for (int k = m - 1; k >= 0; k--) {
            x[k] = (int) (cells.getLong(first + k) >> 32);
            z[k] = (int) cells.getLong(first + k);

            at[k] = 0.5 * (along.getDouble(first + k) + along.getDouble(first + k + 1));
            water = Math.max(0.0, Math.min(water, way.ground(x[k] * f, z[k] * f)));
            level[k] = water;
        }
        at[m - 1] = along.getDouble(first + m);
        return new LongRivers.Trunk(way.trunk.cellX(), way.trunk.cellZ(), x, z, level, course, at);
    }

    private static int[] reach(Way way, it.unimi.dsi.fastutil.longs.LongArrayList cells) {
        final int m = cells.size();
        final boolean[] sea = new boolean[m], wet = new boolean[m];
        for (int k = 0; k < m; k++) {
            final int x = (int) (cells.getLong(k) >> 32) * LongRivers.FINE, z = (int) cells.getLong(k) * LongRivers.FINE;
            sea[k] = HydrologyManager.isOceanBiomeAt(way.generator, x, z, way.randomState);
            wet[k] = sea[k] || way.ground(x, z) < RiverNetworkBuilder.FLOODED;
        }
        int from = 0, best = 0, to = 0;
        while (from + 1 < m && wet[from + 1]) from++;
        for (int k = from + 1; k <= m; k++) {
            int q = k;
            boolean open = k == m;
            while (q < m && wet[q]) open |= sea[q++];
            if (!open && q - k < RiverNetworkBuilder.MARSH_MOST) {
                k = q;
                if (k < m) continue;
            }

            final int end = Math.min(m, k + 1);
            if (end - from > to - best) {
                best = from;
                to = end;
            }
            from = q - 1;
            k = q;
        }
        return new int[] { best, to };
    }

    private static Course course(Way way, Line line) {
        final double[] px = line.x, pz = line.z;
        final int m = px.length;
        final it.unimi.dsi.fastutil.doubles.DoubleArrayList x = new it.unimi.dsi.fastutil.doubles.DoubleArrayList();
        final it.unimi.dsi.fastutil.doubles.DoubleArrayList z = new it.unimi.dsi.fastutil.doubles.DoubleArrayList();
        final it.unimi.dsi.fastutil.bytes.ByteArrayList kind = new it.unimi.dsi.fastutil.bytes.ByteArrayList();
        for (int k = m - 1; k > 0; k--) {
            final int a = Math.min(m - 1, k + 1), d = Math.max(0, k - 2);
            final int steps = Math.max(1, (int) Math.ceil(length(px[k - 1] - px[k], pz[k - 1] - pz[k]) / DENSE));
            for (int j = 0; j < steps; j++) {
                final double t = (double) j / steps;
                x.add(curve(px[a], px[k], px[k - 1], px[d], t));
                z.add(curve(pz[a], pz[k], pz[k - 1], pz[d], t));
                kind.add(way.kind[way.index(line.u[k] + (line.u[k - 1] - line.u[k]) * t)]);
            }
        }
        x.add(px[0]);
        z.add(pz[0]);
        kind.add(way.kind[0]);
        final double[] cx = x.toDoubleArray(), cz = z.toDoubleArray(), s = new double[cx.length];
        for (int k = 1; k < s.length; k++) s[k] = s[k - 1] + length(cx[k] - cx[k - 1], cz[k] - cz[k - 1]);
        return new Course(cx, cz, s, kind.toByteArray());
    }

    private static double curve(double a, double b, double c, double d, double t) {
        return 0.5 * (2.0 * b + (c - a) * t + (2.0 * a - 5.0 * b + 4.0 * c - d) * t * t + (3.0 * b - a - 3.0 * c + d) * t * t * t);
    }
}
