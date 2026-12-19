package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.river.RiverGraphEdge;
import com.AdamNew.dynamicwaters.shore.Patches;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

public final class RiverRiffles {
    static final double STEP = 120.0;

    static final double HALF_LEAST = 6.0, HALF_MOST = 11.0;

    static final double SLOPE = 4.0, SOFT = 6.0, SLOPE_REACH = SOFT * 0.5 + 9.0 * SLOPE;

    static final double THREAD = 0.3;
    static final int THREAD_SIZE = 7;

    static final double BED = 1.6;

    static final double POOL_FROM = 16.0, POOL_TO = 64.0;

    static final double POOL_HALF_LEAST = 9.0, POOL_HALF_MOST = 15.0, POOL_DEEP_LEAST = 2.0, POOL_DEEP_MOST = 4.0;
    static final double POOL_OUTSIDE = 0.5;

    static final double BEND_OVER = 14.0, BEND_FULL = 0.7;

    static final double POOLS_MORE = 2.5, BEND_LEAST = 0.35;

    static final double NARROWEST = 3.5;

    static final double WIDEST = 9.0;

    public record Riffle(double at, double half, double poolAt, double poolHalf, double poolDeep, double outside, int salt) {
    }

    private static final Riffle[] NONE = new Riffle[0];

    private static final int LAB = Integer.getInteger("dynamicwaters.labRiffles", -1);

    private RiverRiffles() {
    }

    static void at(RiverGraphEdge edge, double x, double z, double radius, double[] out) {
        out[0] = Double.POSITIVE_INFINITY;
        out[1] = 0.0;
        final Riffle[] riffles = of(edge);
        if (riffles.length == 0) return;
        final double[] on = new double[3];
        edge.fractal().nearestPointAlong(x, z, on);
        for (Riffle r : riffles) {
            final double off = Math.abs(on[2] - r.at()) - r.half();
            if (r.half() > 0.0 && off < SLOPE_REACH) {
                double drop = off <= 0.0 ? 0.0 : off < SOFT ? off * off / (2.0 * SOFT * SLOPE) : (off - SOFT * 0.5) / SLOPE;
                if (Patches.blob(Mth.floor(x), Mth.floor(z), THREAD_SIZE, r.salt()) < THREAD) drop += 1.0;
                out[0] = Math.min(out[0], drop);
            }
            final double t = (on[2] - r.poolAt()) / r.poolHalf();
            if (r.poolDeep() > 0.0 && Math.abs(t) < 1.0) {
                final double[] p = pointAt(edge, on[2]);
                final double across = Mth.clamp(((z - on[1]) * p[2] - (x - on[0]) * p[3]) / Math.max(1.0, radius), -1.0, 1.0);
                final double lengthways = 1.0 - t * t;
                out[1] = Math.max(out[1], r.poolDeep() * lengthways * (1.0 + POOL_OUTSIDE * across * r.outside()));
            }
        }
    }

    static Riffle[] of(RiverGraphEdge edge) {
        final Riffle[] known = edge.riffles;
        if (known != null) return known;
        final Riffle[] found = find(edge);
        if (LAB >= 0) com.mojang.logging.LogUtils.getLogger().info("Dynamic Waters lab: stretch {} {} long {} riffles {}",
                Math.round(edge.source().x()), Math.round(edge.source().y()), Math.round(edge.fractal().length()), found.length);
        edge.riffles = found;
        return found;
    }

    private static Riffle[] find(RiverGraphEdge edge) {
        final double chance = LAB > 0 ? LAB * 0.01 : Config.RIVER_SHALLOWS.get().chance;
        if (edge.delta() || chance <= 0.0 || HydrologyManager.riverSplits(edge)) return NONE;
        final double total = edge.fractal().length();
        final long seed = HydrologyManager.worldSeed() ^ Math.round(edge.source().x()) * 0x94D049BB133111EBL
                ^ Math.round(edge.source().y()) * 0xBF58476D1CE4E5B9L;
        final double ends = HALF_MOST + SLOPE_REACH + 1.5;
        final double fromStart = !edge.sourceEdge() ? Math.max(RiverFords.HEAD_CLEAR, ends)
                : RiverFords.inflows(edge) >= 2 ? Math.max(RiverFords.FORD_CLEAR, ends) : ends;
        final RiverGraphEdge down = edge.drainEdge();
        final double fromEnd = down == null || RiverFords.inflows(down) >= 2 ? Math.max(RiverFords.FORD_CLEAR, ends) : ends;
        List<Riffle> found = null;
        int k = 0;
        for (double at = fromStart; at <= total - fromEnd; at += STEP, k++) {
            final long own = seed ^ (k + 1) * 0x9E3779B97F4A7C15L;
            final double draw = RiverFords.draw(own, 0);
            if (draw >= chance * (1.0 + POOLS_MORE)) continue;
            final double[] p = pointAt(edge, at);
            final double w = HydrologyManager.waterRadiusAt(edge, p[0], p[1]);
            final boolean alone = draw >= chance || w > WIDEST;
            if (w < NARROWEST || RiverFords.nearStep(edge, p[0], p[1], ends + w + RiverFords.STEP_CLEAR)
                    || RiverFords.nearSea(p[0], p[1], w)) continue;
            final double half = Mth.lerp(RiverFords.draw(own, 1), HALF_LEAST, HALF_MOST);
            final Riffle r = withPool(edge, at, alone ? -1.0 : half, total - fromEnd, own, w);
            if (r == null) continue;
            if (found == null) found = new ArrayList<>();
            found.add(r);
            if (LAB >= 0) {
                final double[] q = pointAt(edge, r.poolAt());
                com.mojang.logging.LogUtils.getLogger().info("Dynamic Waters lab: riffle at {} {} half {} pool {} {} half {} deep {} water {}",
                        Math.round(p[0]), Math.round(p[1]), Math.round(half), Math.round(q[0]), Math.round(q[1]),
                        Math.round(r.poolHalf()), Math.round(r.poolDeep() * 10.0) / 10.0, Math.round(w));
            }
        }
        return found == null ? NONE : found.toArray(new Riffle[0]);
    }

    private static Riffle withPool(RiverGraphEdge edge, double at, double half, double end, long own, double w) {
        final double poolHalf = Mth.lerp(RiverFords.draw(own, 2), POOL_HALF_LEAST, POOL_HALF_MOST);
        final int salt = (int) (own >>> 33);
        double sharpest = -1.0, pool = 0.0, turn = 0.0;
        final boolean alone = half < 0.0;
        final double from = alone ? at : at + half + POOL_FROM + poolHalf;
        for (double s = from; s <= Math.min(end - poolHalf, from + POOL_TO - POOL_FROM); s += 4.0) {
            final double[] a = pointAt(edge, s - BEND_OVER), m = pointAt(edge, s), b = pointAt(edge, s + BEND_OVER);
            final double ux = m[0] - a[0], uz = m[1] - a[1], vx = b[0] - m[0], vz = b[1] - m[1];
            final double angle = Math.atan2(ux * vz - uz * vx, ux * vx + uz * vz);
            if (Math.abs(angle) <= sharpest || RiverFords.nearStep(edge, m[0], m[1], poolHalf + w + RiverFords.STEP_CLEAR)) continue;
            sharpest = Math.abs(angle);
            pool = s;
            turn = angle;
        }
        if (alone && sharpest < BEND_LEAST) return null;
        if (sharpest < 0.0) return new Riffle(at, half, at, 1.0, 0.0, 0.0, salt);
        return new Riffle(at, half, pool, poolHalf, Mth.lerp(RiverFords.draw(own, 3), POOL_DEEP_LEAST, POOL_DEEP_MOST),
                -Math.signum(turn) * Math.min(1.0, Math.abs(turn) / BEND_FULL), salt);
    }

    private static double[] pointAt(RiverGraphEdge edge, double at) {
        final double[] out = new double[4];
        edge.fractal().pointAt(at, out);
        return out;
    }
}
