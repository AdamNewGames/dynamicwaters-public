package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.river.RiverGraphEdge;
import com.AdamNew.dynamicwaters.river.RiverNetworkBuilder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class RiverBraids {
    private static final double HALF_LEAST = 75.0, HALF_MOST = 150.0;

    private static final double ROOM = 90.0;

    private static final double PEAK_FROM = 0.3, PEAK_TO = 0.7, LEAN_LEAST = 0.55, ROUGH = 0.45, BANK_WAVE = 34.0;

    private static final double ENDS = 0.34, FADE = 1.4, END_WANDER = 16.0;

    private static final double BANK_WATER = 4.0, BANK_WATER_MORE = 2.5;

    private static final double FLAT = 10.0, FLAT_OUT = 26.0, SAMPLE = 25.0;

    private static final double CLEAR = 24.0;

    private static final int NARROWEST = 10;

    private static final double MAIN = 0.17, SIDE_LEAST = 0.09, SIDE_MOST = 0.14;

    private RiverBraids() {
    }

    public static double width(double width) {
        return Mth.clamp(width * 1.55, width + 5.0, width + 10.0);
    }

    public static double widen(RiverGraphEdge edge, float[] braid, double width, double x, double z) {
        final double[] on = new double[3], way = new double[4];
        edge.fractal().nearestPointAlong(x, z, on);
        final double s = (on[2] - braid[0]) / (braid[1] - braid[0]);
        if (s <= 0.0 || s >= 1.0) return width;
        edge.fractal().pointAt(on[2], way);
        final double across = (z - on[1]) * way[2] - (x - on[0]) * way[3];
        final long salt = salt(braid);

        final double side = Mth.clamp(0.5 + across / HydrologyManager.normalRiverWaterRadius(width), 0.0, 1.0);
        final double open = Mth.lerp(side * side * (3.0 - 2.0 * side), bank(s, salt, 40), bank(s, salt, 44));
        final double rough = 1.0 + ROUGH * HydrologyManager.riverNoise(x / BANK_WAVE + 61.0, z / BANK_WAVE - 37.0);
        return Mth.lerp(Math.min(1.0, open * rough), width, width(width));
    }

    private static double bank(double s, long salt, int k) {
        final double peak = Mth.lerp(RiverFords.draw(salt, k), PEAK_FROM, PEAK_TO);
        final double t = s < peak ? s / peak : (1.0 - s) / (1.0 - peak);
        return Mth.lerp(RiverFords.draw(salt, k + 1), LEAN_LEAST, 1.0) * t * t * (3.0 - 2.0 * t);
    }

    private static long salt(float[] braid) {
        return (long) braid[2] * 0x9E3779B97F4A7C15L;
    }

    public static void lay(List<RiverGraphEdge> edges, long worldSeed, int seaLevel, ChunkGenerator generator, RandomState random) {
        final double chance = RiverNetworkBuilder.braids().chance;
        if (chance <= 0.0 || generator == null || random == null) return;
        Map<RiverGraphEdge, List<RiverGraphEdge>> ups = null;
        for (RiverGraphEdge e : edges) {
            if (barred(e) || e.width < NARROWEST) continue;
            final long own = worldSeed ^ Math.round(e.source().x()) * 0x9E6C63D0876A9A47L ^ Math.round(e.source().y()) * 0xD6E8FEB86659FD93L;
            final double length = e.fractal().length();
            if (RiverFords.draw(own, 0) >= chance * length) continue;
            if (ups == null) {
                ups = new IdentityHashMap<>();
                for (RiverGraphEdge u : edges) {
                    if (u.drainEdge() != null) ups.computeIfAbsent(u.drainEdge(), k -> new ArrayList<>(2)).add(u);
                }
            }
            final double half = Mth.lerp(RiverFords.draw(own, 1), HALF_LEAST, HALF_MOST);
            final Map<RiverGraphEdge, Double> stretch = stretch(e, -0.5 * length, half + ROOM, ups);
            if (stretch == null || !open(stretch, half, edges, seaLevel, generator, random)) continue;
            final int salt = (int) (RiverFords.draw(own, 2) * (1 << 23));
            stretch.forEach((edge, at) -> edge.setBraid(new float[] { (float) (-half - at), (float) (half - at), salt, e.width }));
            if (LAB) {
                final double[] p = new double[4];
                e.fractal().pointAt(0.5 * length, p);
                com.mojang.logging.LogUtils.getLogger().info("Dynamic Waters lab: braid at {} {} long {} width {}", Math.round(p[0]),
                        Math.round(p[1]), Math.round(2.0 * half), e.width);
            }
        }
    }

    private static final boolean LAB = Boolean.getBoolean("dynamicwaters.labBraids");

    private static boolean barred(RiverGraphEdge e) {
        return e.delta() || e.headEdge() != null || e.braid() != null || e.deep();
    }

    private static Map<RiverGraphEdge, Double> stretch(RiverGraphEdge middle, double at, double reach,
            Map<RiverGraphEdge, List<RiverGraphEdge>> ups) {
        final Map<RiverGraphEdge, Double> out = new IdentityHashMap<>();
        double s = at;
        for (RiverGraphEdge e = middle;; e = e.drainEdge()) {
            if (e == null || barred(e) || out.put(e, s) != null) return null;
            s += e.fractal().length();
            if (s >= reach) break;
        }
        s = at;
        for (RiverGraphEdge e = middle; s > -reach;) {
            RiverGraphEdge up = null;
            for (RiverGraphEdge u : ups.getOrDefault(e, List.of())) {
                if (up == null || u.width > up.width) up = u;
            }
            if (up == null || barred(up)) return null;
            s -= up.fractal().length();
            if (out.put(up, s) != null) return null;
            e = up;
        }
        return out;
    }

    private static boolean open(Map<RiverGraphEdge, Double> stretch, double half, List<RiverGraphEdge> edges, int seaLevel,
            ChunkGenerator generator, RandomState random) {
        final List<double[]> course = new ArrayList<>();
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (Map.Entry<RiverGraphEdge, Double> m : stretch.entrySet()) {
            final RiverGraphEdge e = m.getKey();
            for (double s = 0.0; s < e.fractal().length(); s += SAMPLE) {
                if (Math.abs(m.getValue() + s) > half) continue;
                final double[] p = new double[4];
                e.fractal().pointAt(s, p);
                final double r = HydrologyManager.normalRiverWaterRadius(width(e.widthAt(p[0], p[1])));
                course.add(new double[] { p[0], p[1], r });
                for (int side = -2; side <= 2; side++) {
                    final double off = side == 0 ? 0.0 : Math.signum(side) * (Math.abs(side) == 1 ? 0.6 * r : r + FLAT_OUT);
                    final double g = HydrologyManager.coarseGroundAt(p[0] - p[3] * off, p[1] + p[2] * off, generator, random);
                    low = Math.min(low, g);
                    high = Math.max(high, g);
                }
                if (high - low > FLAT || low < seaLevel) return false;
            }
        }
        final double[] on = new double[3];
        for (RiverGraphEdge e : edges) {
            if (stretch.containsKey(e) || e.drainEdge() != null && stretch.containsKey(e.drainEdge())) continue;
            for (double[] p : course) {
                final double room = p[2] + e.maxWaterRadius() + CLEAR;
                if (e.fractal().boxDistanceSq(p[0], p[1]) < room * room
                        && e.fractal().nearestPoint(p[0], p[1], on) < room * room) return false;
            }
        }
        return true;
    }

    static double depth(RiverGraphEdge edge, double x, double z) {
        RiverGraphEdge nearest = edge;
        final double[] on = new double[3], other = new double[3];
        double dSq = edge.fractal().nearestPointAlong(x, z, on);
        for (RiverGraphEdge e : MainRivers.riversAt(x, z)) {
            if (e == edge || !same(e, edge) || e.fractal().boxDistanceSq(x, z) >= dSq) continue;
            final double d = e.fractal().nearestPointAlong(x, z, other);
            if (d >= dSq) continue;
            dSq = d;
            nearest = e;
            System.arraycopy(other, 0, on, 0, 3);
        }
        final float[] b = nearest.braid();
        final double s = on[2] - b[0], length = b[1] - b[0], end = Math.min(s, length - s);
        if (end <= 0.0) return -1.0E9;
        final double[] way = new double[4];
        nearest.fractal().pointAt(on[2], way);
        final double across = (z - on[1]) * way[2] - (x - on[0]) * way[3];
        final double radius = HydrologyManager.waterRadiusAt(nearest, x, z);
        final long salt = salt(b);
        final int channels = b[3] < 13.0F ? 3 : b[3] < 22.0F ? 4 : 5;
        final int main = (int) (RiverFords.draw(salt, 0) * channels);
        final double ragged = 1.6 * HydrologyManager.riverNoise(x / 11.0 + 23.0, z / 11.0 - 5.0);
        double water = Double.MAX_VALUE;
        for (int i = 0; i < channels; i++) {
            final int k = 4 * i + 1;

            final double wave = length / Mth.lerp(RiverFords.draw(salt, k), 1.7, 3.1);
            final double swing = radius * Mth.lerp(RiverFords.draw(salt, k + 1), 0.6, 1.0) / channels;
            final double turn = 2.0 * Math.PI * (s / wave + RiverFords.draw(salt, k + 2));
            final double middle = 0.8 * radius * ((2 * i + 1.0) / channels - 1.0) + swing * Math.sin(turn);

            final double lean = swing * 2.0 * Math.PI / wave * Math.cos(turn);
            final double half = 1.2 + radius * (i == main ? MAIN : Mth.lerp(RiverFords.draw(salt, k + 3), SIDE_LEAST, SIDE_MOST));
            water = Math.min(water, Math.abs(across - middle) / Math.sqrt(1.0 + lean * lean) - half);
        }
        final double bank = radius - Math.abs(across) - BANK_WATER
                - BANK_WATER_MORE * HydrologyManager.riverNoise(x / 17.0 - 43.0, z / 17.0 + 19.0);
        final double from = end + END_WANDER * HydrologyManager.riverNoise(x / 26.0 + 7.0, z / 26.0 + 71.0);
        final double sunk = 1.0 - Mth.clamp(from / (ENDS * length), 0.0, 1.0);

        return Math.min(Math.min(water + ragged, bank) - FADE * radius * sunk * sunk, end - 2.0);
    }

    static boolean same(RiverGraphEdge a, RiverGraphEdge b) {
        final float[] p = a.braid(), q = b.braid();
        return p != null && q != null && p[2] == q[2];
    }
}
