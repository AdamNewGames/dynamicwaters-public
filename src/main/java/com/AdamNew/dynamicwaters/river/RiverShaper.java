package com.AdamNew.dynamicwaters.river;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import com.AdamNew.dynamicwaters.HydrologyManager;

import net.minecraft.util.Mth;

public final class RiverShaper {
    private static final double STEP = 4.0;

    private static final double FINE = 1.5;
    private static final double WAVELENGTH = 6.5;
    private static final double AMPLITUDE = 0.4;
    private static final double CLEARANCE_SHARE = 0.4;
    private static final double CURVATURE_SHARE = 0.6;

    private static final double MAX_SWING = 60.0;

    private static final double JOIN_PULL = 0.9;

    private static final double GRID_SAMPLE = 8.0;
    private static final int GRID_CELL = 32;
    private static final int CLEARANCE_CELLS = 5;

    private static final int NATURAL_CLEARANCE_CELLS = 8;

    private static final double OWN_DETOUR = 2.0;

    private static final double TRIBUTARY_ROOM = 2.0, TRIBUTARY_SHIFT_FADE = 300.0;

    private static final double TRIBUTARY_LEAST_LEFT = 40.0, JOIN_DOWN = 1.5;

    private static final double JOIN_STAGGER = 3.0;

    static final int DELTA_MIN_WIDTH = 11;
    private static final float DELTA_CHANCE = 0.95f;
    private static final double DELTA_REACH = 9.0;
    private static final double DELTA_ABOVE = 4.0;

    public static final double DELTA_FLATS = 55.0;

    private static final double DELTA_ARM_SHARE = 0.75;
    private static final double DELTA_SPLIT_SHARE = 0.72;
    private static final double DELTA_CREEK_SHARE = 0.3;
    private static final int DELTA_CREEK_WIDTH = 3;
    private static final double DELTA_FAN = 1.2;
    private static final double DELTA_FAN_MORE = 0.3;
    private static final double DELTA_SPLIT_EVERY = 56.0;
    private static final double DELTA_SPLIT_TURN = 0.5;
    private static final double DELTA_SPLIT_SPREAD = 0.8;
    private static final int DELTA_LEVELS = 4;
    private static final int DELTA_BIG_MOUTH = 18;
    private static final int DELTA_MIN_ARM = 2;
    private static final double DELTA_CREEK_EVERY = 14.0;
    private static final double DELTA_CREEK_TURN = 0.85;
    private static final double DELTA_CREEK_LENGTH = 22.0;
    private static final double DELTA_CREEK_GROWTH = 14.0;
    private static final int DELTA_CREEK_DEPTH = 4;

    private static final double DELTA_SPREAD_MAX = 1.0;
    private static final double DELTA_COAST_FAR = 2.0;
    private static final double DELTA_COAST_SLACK = 16.0;

    private static final double[] DELTA_EASE = { 1.0, 0.75, 0.5, 0.25, 0.0 };
    private static final double DELTA_OUT = 24.0;
    private static final double DELTA_GAP = 4.0;
    private static final double DELTA_SWING = 0.85;
    private static final double DELTA_CREEK_SWING = 1.3;
    private static final double DELTA_WAVE_WIDTHS = 5.5;
    private static final double DELTA_WAVE_MIN = 16.0;

    private static final double DELTA_MAX_ARM = 480.0;
    private static final int DELTA_MAX_CHANNELS = 300;
    private static final double DELTA_STEP = 2.5;

    private static final double DELTA_TAPER = 1.5;

    private static final double DELTA_RIVER_GAP = 8.0;

    private record Sprout(double x, double z, double heading, int width, double parentRadius, int level, boolean arm,
            double bearing, int parent) {
    }

    private record Channel(double[] pts, int width, double flareRadius, double flareLength, double tipLength,
            boolean main) {
    }

    private static final class Occupied {
        private static final int DELTA_CELL = 16;
        private final Map<Long, List<double[]>> cells = new HashMap<>();

        void add(double x, double z, double r, int id) {
            cells.computeIfAbsent(key(Math.floorDiv((long) Math.floor(x), DELTA_CELL), Math.floorDiv((long) Math.floor(z), DELTA_CELL)),
                    k -> new ArrayList<>()).add(new double[] { x, z, r, id });
        }

        int hit(double x, double z, double r, double gap, int self, int skip, double sx, double sz, double clear,
                double[] at) {
            final long cx = Math.floorDiv((long) Math.floor(x), DELTA_CELL), cz = Math.floorDiv((long) Math.floor(z), DELTA_CELL);
            for (long i = cx - 2; i <= cx + 2; i++) {
                for (long j = cz - 2; j <= cz + 2; j++) {
                    final List<double[]> list = cells.get(key(i, j));
                    if (list == null) continue;
                    for (double[] p : list) {
                        final int id = (int) p[3];
                        if (id == self || id == skip) continue;
                        if (clear > 0.0 && (p[0] - sx) * (p[0] - sx) + (p[1] - sz) * (p[1] - sz) < clear * clear) continue;
                        final double reach = r + p[2] + gap;
                        final double dx = p[0] - x, dz = p[1] - z;
                        if (dx * dx + dz * dz < reach * reach) {
                            at[0] = p[0];
                            at[1] = p[1];
                            return id;
                        }
                    }
                }
            }
            return NONE;
        }

        private static long key(long i, long j) {
            return (i << 32) ^ (j & 0xFFFFFFFFL);
        }
    }

    private static final class Rivers {
        private static final int CELL = 32;

        static final int BESIDE = -2;
        private final Map<Long, List<double[]>> cells = new HashMap<>();

        private final Map<Integer, Integer> cutBelow = new HashMap<>();
        private double widest;

        private double[] mouths = new double[0];

        void add(double x, double z, double r, int river, int chain, int at) {
            cells.computeIfAbsent(key(x, z), k -> new ArrayList<>()).add(new double[] { x, z, r, river, chain, at });
            widest = Math.max(widest, r);
        }

        void addCourse(double[] pts, double r, int river) {
            for (int i = 0; i + 3 < pts.length; i += 2) {
                final double dx = pts[i + 2] - pts[i], dz = pts[i + 3] - pts[i + 1];
                final int n = Math.max(1, (int) Math.ceil(Math.hypot(dx, dz) / 3.0));
                for (int k = 0; k < n; k++) add(pts[i] + dx * k / n, pts[i + 1] + dz * k / n, r, river, -1, -1);
            }
            if (pts.length >= 2) add(pts[pts.length - 2], pts[pts.length - 1], r, river, -1, -1);
        }

        void cut(int chain, int at) {
            cutBelow.put(chain, at);
        }

        boolean theirs(double x, double z, double r, double mx, double mz) {
            final double own = Math.hypot(x - mx, z - mz) + DELTA_RIVER_GAP + 2.0 * r;
            for (int i = 0; i < mouths.length; i += 2) {
                if (Math.hypot(x - mouths[i], z - mouths[i + 1]) < own) return true;
            }
            return false;
        }

        boolean hit(double x, double z, double r, int own) {
            final int span = (int) Math.ceil((r + widest + DELTA_RIVER_GAP) / CELL);
            final long cx = Math.floorDiv((long) Math.floor(x), CELL), cz = Math.floorDiv((long) Math.floor(z), CELL);
            for (long i = cx - span; i <= cx + span; i++) {
                for (long j = cz - span; j <= cz + span; j++) {
                    final List<double[]> list = cells.get((i << 32) ^ (j & 0xFFFFFFFFL));
                    if (list == null) continue;
                    for (double[] p : list) {
                        if ((int) p[3] == own) continue;
                        final Integer cut = cutBelow.get((int) p[4]);
                        if (cut != null && p[5] >= 0 && p[5] < cut) continue;
                        final double reach = r + p[2] + DELTA_RIVER_GAP, dx = p[0] - x, dz = p[1] - z;
                        if (dx * dx + dz * dz < reach * reach) return true;
                    }
                }
            }
            return false;
        }

        private static long key(double x, double z) {
            final long i = Math.floorDiv((long) Math.floor(x), CELL), j = Math.floorDiv((long) Math.floor(z), CELL);
            return (i << 32) ^ (j & 0xFFFFFFFFL);
        }
    }

    private static double besideRadius(int width) {
        final double r = HydrologyManager.normalRiverWaterRadius(width);
        return r + Math.min(MAX_SWING, AMPLITUDE * WAVELENGTH * 2.0 * r);
    }

    private static final int NONE = Integer.MIN_VALUE, TRUNK = -1;

    private RiverShaper() {
    }

    private static final class Chain {
        final List<RiverGraphEdge> edges = new ArrayList<>();
        final Chain parent;

        final int parentVertex;
        int id;

        double[] qx, qz, qr;
        int[] vertexAt;

        final Map<Integer, Integer> joined = new HashMap<>();

        int lowestJoin = Integer.MAX_VALUE;

        Chain(Chain parent, int parentVertex) {
            this.parent = parent;
            this.parentVertex = parentVertex;
        }

        Chain root() {
            Chain c = this;
            while (c.parent != null) c = c.parent;
            return c;
        }
    }

    public interface Land {
        boolean isLand(double x, double z);

        default double height(double x, double z) {
            return Double.NaN;
        }
    }

    private static boolean flat(Land land, double x, double z) {
        return !(land.height(x, z) > DELTA_FLATS);
    }

    static List<RiverGraphEdge> shape(List<RiverGraphEdge> edges, long seed, Land land, double[][] beside,
            int[] besideWidths, double[] besideMouths, RiverNetworkBuilder.OnCourse on) {
        if (edges.isEmpty()) return edges;
        final Map<RiverGraphEdge, List<RiverGraphEdge>> upstream = new IdentityHashMap<>();
        for (RiverGraphEdge e : edges) upstream.put(e, new ArrayList<>());
        for (RiverGraphEdge e : edges) {
            final RiverGraphEdge d = e.drainEdge();
            if (d != null && upstream.containsKey(d)) upstream.get(d).add(e);
        }
        final Map<RiverGraphEdge, Integer> size = new IdentityHashMap<>();
        for (RiverGraphEdge e : edges) upstreamSize(e, upstream, size);

        final List<Chain> chains = new ArrayList<>();
        final Map<RiverGraphEdge, Chain> chainOf = new IdentityHashMap<>();
        final ArrayDeque<Chain> todo = new ArrayDeque<>();
        final ArrayDeque<RiverGraphEdge> starts = new ArrayDeque<>();
        for (RiverGraphEdge e : edges) {
            final RiverGraphEdge d = e.drainEdge();
            if (d == null || !upstream.containsKey(d)) {
                todo.add(new Chain(null, -1));
                starts.add(e);
            }
        }
        while (!todo.isEmpty()) {
            final Chain c = todo.poll();
            RiverGraphEdge e = starts.poll();
            c.id = chains.size();
            chains.add(c);
            while (e != null) {
                c.edges.add(e);
                chainOf.put(e, c);
                RiverGraphEdge main = null;
                final boolean own = on != null && on.has(e);
                for (RiverGraphEdge u : upstream.get(e)) {
                    if (own) {
                        if (on.has(u)) main = u;
                        continue;
                    }
                    if (main == null || u.width > main.width
                            || (u.width == main.width && size.get(u) > size.get(main))) main = u;
                }
                for (RiverGraphEdge u : upstream.get(e)) {
                    if (u == main) continue;
                    todo.add(new Chain(c, c.edges.size()));
                    starts.add(u);
                }
                e = main;
            }
        }

        final Map<Long, List<double[]>> grid = new HashMap<>();
        for (Chain c : chains) {
            final int joins = c.parent == null ? -1 : c.parent.id;
            double up = 0.0;
            for (int i = 0; i < c.edges.size(); i++) {
                final RiverGraphEdge e = c.edges.get(i);
                final double sx = e.drain().x(), sz = e.drain().y(), dx = e.source().x() - sx, dz = e.source().y() - sz;
                final double length = Math.hypot(dx, dz);
                final int n = Math.max(1, (int) Math.ceil(length / GRID_SAMPLE));
                final int downWidth = i == 0 ? e.width : c.edges.get(i - 1).width;
                for (int k = 0; k <= n; k++) {
                    final double t = (double) k / n, x = sx + dx * t, z = sz + dz * t;
                    grid.computeIfAbsent(cell(x, z), q -> new ArrayList<>()).add(new double[] { x, z, c.id, up + length * t,
                            HydrologyManager.normalRiverWaterRadius(Mth.lerp(t, downWidth, e.width)), joins });
                }
                up += length;
            }
        }

        if (RiverNetworkBuilder.style() == com.AdamNew.dynamicwaters.Config.LowlandRiverStyle.REALISTIC) {
            for (int i = 0; i < beside.length; i++) {
                final double[] course = beside[i];
                final double radius = HydrologyManager.normalRiverWaterRadius(besideWidths[i]);
                for (int k = 0; k + 3 < course.length; k += 2) {
                    final double sx = course[k], sz = course[k + 1], dx = course[k + 2] - sx, dz = course[k + 3] - sz;
                    final int n = Math.max(1, (int) Math.ceil(Math.hypot(dx, dz) / GRID_SAMPLE));
                    for (int j = 0; j < n; j++) {
                        final double x = sx + dx * j / n, z = sz + dz * j / n;
                        grid.computeIfAbsent(cell(x, z), q -> new ArrayList<>()).add(new double[] { x, z, Rivers.BESIDE, 0.0, radius, -1 });
                    }
                }
            }
        }

        final Laid laid = new Laid();
        for (Chain c : chains) {
            if (on != null && on.has(c.edges.get(0))) ownCourse(c, on);
            else shapeChain(c, grid, seed, laid);
            laid.add(c);
        }

        final Map<Chain, boolean[]> joined = new IdentityHashMap<>();
        for (Chain c : chains) joined.put(c, new boolean[c.edges.size() + 1]);
        for (Chain c : chains) {
            if (c.parent != null) joined.get(c.parent)[c.parentVertex] = true;
        }

        final Rivers rivers = new Rivers();
        for (Chain c : chains) {
            final int river = c.root().id;
            for (int k = 0; k < c.qx.length; k += 2) rivers.add(c.qx[k], c.qz[k], c.qr[k], river, c.id, k);
        }
        for (int i = 0; i < beside.length; i++) rivers.addCourse(beside[i], besideRadius(besideWidths[i]), Rivers.BESIDE);
        rivers.mouths = besideMouths;

        final List<RiverGraphEdge> out = new ArrayList<>(edges);
        for (Chain c : chains) {
            if (c.parent != null) continue;
            final RiverGraphEdge mouth = c.edges.get(0);
            if (mouth.drainEdge() != null || mouth.width < DELTA_MIN_WIDTH) continue;
            final long h = mix(seed ^ 0x4F1BBCDCBFA53E0BL, Math.round(mouth.drain().x()), Math.round(mouth.drain().y()));
            if (unit(h) >= DELTA_CHANCE) continue;
            delta(c, out, h, land, joined.get(c), rivers);
        }
        return out;
    }

    private static int upstreamSize(RiverGraphEdge e, Map<RiverGraphEdge, List<RiverGraphEdge>> upstream,
            Map<RiverGraphEdge, Integer> size) {
        final Integer known = size.get(e);
        if (known != null) return known;
        int s = 1;
        for (RiverGraphEdge u : upstream.get(e)) s += upstreamSize(u, upstream, size);
        size.put(e, s);
        return s;
    }

    private static void shapeChain(Chain c, Map<Long, List<double[]>> grid, long seed, Laid laid) {
        final int nv = c.edges.size() + 1;
        final double[] px = new double[nv], pz = new double[nv];
        px[0] = c.edges.get(0).drain().x();
        pz[0] = c.edges.get(0).drain().y();
        for (int i = 0; i < c.edges.size(); i++) {
            px[i + 1] = c.edges.get(i).source().x();
            pz[i + 1] = c.edges.get(i).source().y();
        }

        final boolean realistic = RiverNetworkBuilder.style() == com.AdamNew.dynamicwaters.Config.LowlandRiverStyle.REALISTIC;
        double shiftX = 0.0, shiftZ = 0.0;
        double bx = 2 * px[0] - px[1], bz = 2 * pz[0] - pz[1];
        if (c.parent != null) {
            final Chain p = c.parent;
            int at = p.vertexAt[c.parentVertex];

            final int nth = realistic ? p.joined.merge(c.parentVertex, 1, Integer::sum) - 1 : 0;
            if (nth > 0) {
                final int step = (int) Math.ceil(JOIN_STAGGER * p.qr[at] * ((nth + 1) / 2) / FINE);
                at = Mth.clamp(nth % 2 == 1 ? at - step : at + step, 0, p.qx.length - 1);
            }
            if (realistic) {
                shiftX = p.qx[at] - px[0];
                shiftZ = p.qz[at] - pz[0];
            } else {
                px[0] = p.qx[at];
                pz[0] = p.qz[at];
            }
            final int down = Math.max(0, at - 6);
            double fx = p.qx[down] - p.qx[at], fz = p.qz[down] - p.qz[at];
            final double fl = Math.hypot(fx, fz);
            if (fl > 1.0E-6) {
                final double len = Math.hypot(px[1] - px[0], pz[1] - pz[0]) * JOIN_PULL;
                bx = px[0] + fx / fl * len;
                bz = pz[0] + fz / fl * len;
            }
        }
        final double ax = 2 * px[nv - 1] - px[nv - 2], az = 2 * pz[nv - 1] - pz[nv - 2];

        final List<double[]> pts = new ArrayList<>();
        final int[] vertexAt = new int[nv];
        final double[] q = new double[2];
        for (int i = 0; i < nv - 1; i++) {
            final double x0 = i == 0 ? bx : px[i - 1], z0 = i == 0 ? bz : pz[i - 1];
            final double x3 = i + 2 < nv ? px[i + 2] : ax, z3 = i + 2 < nv ? pz[i + 2] : az;
            final int n = Math.max(2, (int) Math.ceil(Math.hypot(px[i + 1] - px[i], pz[i + 1] - pz[i]) / FINE));
            vertexAt[i] = pts.size();
            for (int j = 0; j < n; j++) {
                catmullRom(x0, z0, px[i], pz[i], px[i + 1], pz[i + 1], x3, z3, (double) j / n, q);
                pts.add(new double[] { q[0], q[1] });
            }
        }
        vertexAt[nv - 1] = pts.size();
        pts.add(new double[] { px[nv - 1], pz[nv - 1] });
        final int m = pts.size();
        final double shift = Math.hypot(shiftX, shiftZ);
        if (shift > 0.0) {
            double along = 0.0, lastX = pts.get(0)[0], lastZ = pts.get(0)[1];
            for (double[] pt : pts) {
                along += Math.hypot(pt[0] - lastX, pt[1] - lastZ);
                lastX = pt[0];
                lastZ = pt[1];
                final double fade = 1.0 - smooth(along / TRIBUTARY_SHIFT_FADE);
                pt[0] += shiftX * fade;
                pt[1] += shiftZ * fade;
            }
        }

        final double[] s = new double[m], nx = new double[m], nz = new double[m], full = new double[m];
        for (int i = 0; i < nv - 1; i++) {
            final RiverGraphEdge e = c.edges.get(i);
            final int downWidth = i == 0 ? e.width : c.edges.get(i - 1).width;
            for (int k = vertexAt[i]; k <= vertexAt[i + 1]; k++) {
                final double t = (double) (k - vertexAt[i]) / Math.max(1, vertexAt[i + 1] - vertexAt[i]);
                full[k] = 2.0 * HydrologyManager.normalRiverWaterRadius(Mth.lerp(t, downWidth, e.width));
            }
        }
        for (int k = 1; k < m; k++) {
            s[k] = s[k - 1] + Math.hypot(pts.get(k)[0] - pts.get(k - 1)[0], pts.get(k)[1] - pts.get(k - 1)[1]);
        }
        for (int k = 0; k < m; k++) {
            final double[] a = pts.get(Math.max(0, k - 1)), b = pts.get(Math.min(m - 1, k + 1));
            final double tx = b[0] - a[0], tz = b[1] - a[1], tl = Math.max(1.0E-9, Math.hypot(tx, tz));
            nx[k] = -tz / tl;
            nz[k] = tx / tl;
        }
        final double total = s[m - 1];

        final double[] up = new double[m];
        double edgesUp = 0.0;
        for (int i = 0; i < nv - 1; i++) {
            final RiverGraphEdge e = c.edges.get(i);
            final double length = Math.hypot(e.source().x() - e.drain().x(), e.source().y() - e.drain().y());
            final int span = Math.max(1, vertexAt[i + 1] - vertexAt[i]);
            for (int k = vertexAt[i]; k <= vertexAt[i + 1]; k++) up[k] = edgesUp + length * (k - vertexAt[i]) / span;
            edgesUp += length;
        }
        final double[] room = new double[m];
        final int every = Math.max(1, (int) Math.round(GRID_SAMPLE / FINE));
        for (int k = 0; k < m; k += every) {
            final double[] p = pts.get(k);
            final double clear = clearance(grid, p[0], p[1], c.id, up[k], full[k], realistic);
            final double bend = bendRadius(pts, k, (int) Math.round(10.0 / FINE));
            double r = Math.min(CLEARANCE_SHARE * Math.max(0.0, clear - full[k] * 0.5 - 6.0), CURVATURE_SHARE * bend);

            if (shift > 0.0) r = Math.min(r, Math.max(0.0, NATURAL_MAX_SWING - shift * (1.0 - smooth(s[k] / TRIBUTARY_SHIFT_FADE))));
            for (int j = k; j < Math.min(m, k + every); j++) room[j] = r;
        }

        final double[] eased = erodeAndEase(room, (int) Math.round(24.0 / FINE));

        final long h = mix(seed, Math.round(px[nv - 1]), Math.round(pz[nv - 1]));
        if (realistic) {
            naturalMeanders(c, pts, s, nx, nz, full, eased, vertexAt, h);
            if (c.parent != null) {
                joinOnContact(c);
                joinWithCurrent(c, grid, laid);
            }
            reshapeEdges(c);
            return;
        }
        double phase1 = unit(h) * Math.PI * 2.0, phase2 = unit(mix(h, 1, 2)) * Math.PI * 2.0;
        final double phase3 = unit(mix(h, 3, 4)) * Math.PI * 2.0;
        final double[] qx = new double[m], qz = new double[m];
        for (int k = 0; k < m; k++) {
            final double lambda = WAVELENGTH * full[k];
            if (k > 0) {
                final double ds = s[k] - s[k - 1];
                phase1 += 2.0 * Math.PI * ds / lambda;
                phase2 += 2.0 * Math.PI * ds / (0.47 * lambda);
            }
            final double strength = 0.65 + 0.35 * Math.sin(2.0 * Math.PI * s[k] / (4.3 * lambda) + phase3);
            final double taper = smooth(s[k] / (0.6 * lambda)) * smooth((total - s[k]) / (0.6 * lambda));
            final double amplitude = Math.min(Math.min(AMPLITUDE * lambda * strength, eased[k]), MAX_SWING) * taper;
            final double d = amplitude * (0.72 * Math.sin(phase1) + 0.28 * Math.sin(phase2));
            qx[k] = pts.get(k)[0] + nx[k] * d;
            qz[k] = pts.get(k)[1] + nz[k] * d;
        }
        c.qx = qx;
        c.qz = qz;
        c.qr = new double[m];
        for (int k = 0; k < m; k++) c.qr[k] = 0.5 * full[k];
        c.vertexAt = vertexAt;
        reshapeEdges(c);
    }

    private static void ownCourse(Chain c, RiverNetworkBuilder.OnCourse on) {
        final int nv = c.edges.size() + 1;
        final double[] along = new double[nv];
        along[0] = on.vertices.get(c.edges.get(0).drain());
        for (int i = 1; i < nv; i++) along[i] = on.vertices.get(c.edges.get(i - 1).source());
        final List<double[]> pts = new ArrayList<>();
        final it.unimi.dsi.fastutil.doubles.DoubleArrayList full = new it.unimi.dsi.fastutil.doubles.DoubleArrayList();
        final int[] vertexAt = new int[nv];
        for (int i = 0; i < nv - 1; i++) {
            final RiverGraphEdge e = c.edges.get(i);
            final int downWidth = i == 0 ? e.width : c.edges.get(i - 1).width;
            final int n = Math.max(2, (int) Math.round((along[i + 1] - along[i]) / FINE));
            vertexAt[i] = pts.size();
            for (int j = 0; j < n + (i == nv - 2 ? 1 : 0); j++) {
                final double t = (double) j / n;
                final double[] p = new double[2];
                on.course.point(Mth.lerp(t, along[i], along[i + 1]), p);
                pts.add(p);
                full.add(2.0 * HydrologyManager.normalRiverWaterRadius(Mth.lerp(t, downWidth, e.width)));
            }
            e.setDeep(deepOf(on.course, along[i], along[i + 1]));
            if (i > 0) e.setInland();
        }
        final int m = pts.size();
        vertexAt[nv - 1] = m - 1;
        easeTightBends(pts, full.toDoubleArray());
        c.qx = new double[m];
        c.qz = new double[m];
        c.qr = new double[m];
        for (int k = 0; k < m; k++) {
            c.qx[k] = pts.get(k)[0];
            c.qz[k] = pts.get(k)[1];
            c.qr[k] = 0.5 * full.getDouble(k);
        }
        c.vertexAt = vertexAt;
        reshapeEdges(c);
    }

    private static float[] deepOf(RiverReaches.Course course, double from, double to) {
        final float[] out = { Float.MAX_VALUE, -1.0f, Float.MAX_VALUE, -1.0f };
        for (int k = course.at(from); k < course.size() && course.s()[k] <= to; k++) {
            final float at = (float) Math.min(to - from, to - course.s()[k]);
            for (int kind = 0; kind < 2; kind++) {
                if (course.kind()[k] < (kind == 0 ? RiverReaches.CANYON : RiverReaches.HORSESHOE)) continue;
                out[2 * kind] = Math.min(out[2 * kind], at);
                out[2 * kind + 1] = Math.max(out[2 * kind + 1], at);
            }
        }
        return out[1] < 0.0f ? null : out;
    }

    private static void reshapeEdges(Chain c) {
        final int keep = Math.max(1, (int) Math.round(STEP / FINE));
        for (int i = 0; i < c.edges.size(); i++) {
            final int from = c.vertexAt[i], to = c.vertexAt[i + 1];
            final List<double[]> part = new ArrayList<>();
            for (int k = to; k > from; k -= keep) part.add(new double[] { c.qx[k], c.qz[k] });
            part.add(new double[] { c.qx[from], c.qz[from] });
            final double[] points = new double[part.size() * 2];
            for (int k = 0; k < part.size(); k++) {
                points[2 * k] = part.get(k)[0];
                points[2 * k + 1] = part.get(k)[1];
            }
            c.edges.get(i).reshape(points);
        }
    }

    private static void naturalMeanders(Chain c, List<double[]> pts, double[] s, double[] nx, double[] nz, double[] full,
            double[] room, int[] baseVertexAt, long h) {
        final int m = pts.size(), nv = baseVertexAt.length;
        final double[] vertexU = new double[nv];
        for (int i = 0; i < nv; i++) vertexU[i] = s[baseVertexAt[i]];
        final int[] vertexAt = new int[nv];

        final double[] damp = new double[m];
        java.util.Arrays.fill(damp, 1.0);
        java.util.ArrayList<double[]> out;
        int tries = 0;
        do {
            out = meanderCourse(pts, s, nx, nz, full, room, vertexU, vertexAt, damp, h);
        } while (tries++ < NATURAL_UNTANGLE_TRIES && untangle(out, damp));

        final double[] outFull = new double[out.size()];
        for (int k = 0; k < outFull.length; k++) outFull[k] = 2.0 * out.get(k)[2];
        easeTightBends(out, outFull);
        final int n = out.size();
        c.qx = new double[n];
        c.qz = new double[n];
        c.qr = new double[n];
        for (int k = 0; k < n; k++) {
            c.qx[k] = out.get(k)[0];
            c.qz[k] = out.get(k)[1];
            c.qr[k] = out.get(k)[2];
        }
        vertexAt[0] = 0;
        c.vertexAt = vertexAt;
    }

    private static final int NATURAL_UNTANGLE_TRIES = 8;
    private static final double NATURAL_UNTANGLE_GAP = 4.0, NATURAL_UNTANGLE_DAMP = 0.88;

    private static boolean untangle(List<double[]> out, double[] damp) {
        final int n = out.size();
        final double[] along = new double[n], radius = new double[n];
        for (int k = 0; k < n; k++) {
            final double[] p = out.get(k);
            if (k > 0) along[k] = along[k - 1] + Math.hypot(p[0] - out.get(k - 1)[0], p[1] - out.get(k - 1)[1]);
            radius[k] = p[2] * RiverGraphEdge.breath(p[0], p[1]);
        }
        final Map<Long, List<Integer>> cells = new HashMap<>();
        final boolean[] hit = new boolean[n];
        boolean found = false;
        for (int k = 0; k < n; k += 2) {
            final double[] p = out.get(k);
            final long cx = Math.floorDiv((long) Math.floor(p[0]), UNTANGLE_CELL), cz = Math.floorDiv((long) Math.floor(p[1]), UNTANGLE_CELL);
            for (long i = cx - 2; i <= cx + 2; i++) {
                for (long j = cz - 2; j <= cz + 2; j++) {
                    final List<Integer> list = cells.get((i << 32) ^ (j & 0xFFFFFFFFL));
                    if (list == null) continue;
                    for (int o : list) {
                        final double reach = radius[k] + radius[o];
                        if (along[k] - along[o] < Math.PI * reach + 2.0 * NATURAL_UNTANGLE_GAP) continue;
                        final double[] q = out.get(o);
                        if (Math.hypot(p[0] - q[0], p[1] - q[1]) < reach + NATURAL_UNTANGLE_GAP) {
                            hit[k] = hit[o] = true;
                            found = true;
                        }
                    }
                }
            }
            cells.computeIfAbsent((cx << 32) ^ (cz & 0xFFFFFFFFL), q -> new ArrayList<>()).add(k);
        }
        if (!found) return false;
        final boolean[] lowered = new boolean[damp.length];
        for (int k = 0; k < n; k++) {
            if (!hit[k] || out.get(k).length < 4) continue;
            final int at = (int) out.get(k)[3];

            final int half = (int) Math.ceil(NATURAL_WAVE * radius[k] / FINE);
            for (int i = Math.max(0, at - half); i <= Math.min(damp.length - 1, at + half); i++) lowered[i] = true;
        }
        for (int i = 0; i < damp.length; i++) {
            if (lowered[i]) damp[i] *= NATURAL_UNTANGLE_DAMP;
        }
        return true;
    }

    private static void joinOnContact(Chain c) {
        final Chain p = c.parent;
        final Map<Long, List<Integer>> cells = new HashMap<>();
        double widest = 0.0;
        final double[] radius = new double[p.qx.length];
        for (int j = 0; j < p.qx.length; j++) {
            radius[j] = p.qr[j] * RiverGraphEdge.breath(p.qx[j], p.qz[j]);
            widest = Math.max(widest, radius[j]);
            cells.computeIfAbsent(cell(p.qx[j], p.qz[j]), q -> new ArrayList<>()).add(j);
        }
        final int reach = (int) Math.ceil(widest / GRID_CELL);
        for (int k = c.qx.length - 1; k > 0; k--) {
            final long cx = Math.floorDiv((long) Math.floor(c.qx[k]), GRID_CELL), cz = Math.floorDiv((long) Math.floor(c.qz[k]), GRID_CELL);
            int onto = -1;
            double nearest = Double.MAX_VALUE;
            for (long i = cx - reach; i <= cx + reach; i++) {
                for (long j = cz - reach; j <= cz + reach; j++) {
                    final List<Integer> list = cells.get((i << 32) ^ (j & 0xFFFFFFFFL));
                    if (list == null) continue;
                    for (int o : list) {
                        final double d = Math.hypot(c.qx[k] - p.qx[o], c.qz[k] - p.qz[o]);
                        if (d < radius[o] && d < nearest) {
                            nearest = d;
                            onto = o;
                        }
                    }
                }
            }
            if (onto < 0) continue;

            double left = 0.0;
            for (int i = k; i < c.qx.length - 1 && left < TRIBUTARY_LEAST_LEFT; i++) {
                left += Math.hypot(c.qx[i + 1] - c.qx[i], c.qz[i + 1] - c.qz[i]);
            }
            if (left < TRIBUTARY_LEAST_LEFT) return;

            final int prev = Math.min(p.qx.length - 1, onto + 1), next = Math.max(0, onto - 1);
            double dx = p.qx[next] - p.qx[prev], dz = p.qz[next] - p.qz[prev];
            final double dl = Math.hypot(dx, dz);
            if (dl > 1.0E-9) {
                dx /= dl;
                dz /= dl;
            }
            final int end = Math.max(0, onto - (int) Math.ceil(JOIN_DOWN * radius[onto] / FINE));
            p.lowestJoin = Math.min(p.lowestJoin, end);
            final double fromX = c.qx[k], fromZ = c.qz[k], toX = p.qx[end], toZ = p.qz[end];
            final double half = 0.5 * Math.hypot(toX - fromX, toZ - fromZ);
            final double ctrlX = toX - dx * half, ctrlZ = toZ - dz * half;
            for (int i = 0; i < k; i++) {
                final double t = (double) (k - i) / k, s = 1.0 - t;
                c.qx[i] = s * s * fromX + 2.0 * s * t * ctrlX + t * t * toX;
                c.qz[i] = s * s * fromZ + 2.0 * s * t * ctrlZ + t * t * toZ;
                c.qr[i] = c.qr[k];
            }
            return;
        }
    }

    private static final class Laid {
        private final Map<Long, List<double[]>> cells = new HashMap<>();

        void add(Chain c) {
            for (int k = 0; k < c.qx.length; k += 4) {
                cells.computeIfAbsent(cell(c.qx[k], c.qz[k]), q -> new ArrayList<>())
                        .add(new double[] { c.qx[k], c.qz[k], c.qr[k], c.id });
            }
        }

        boolean near(double x, double z, double r, double gap, int a, int b) {
            return near(cells, x, z, r, gap, a, b, 2, 3);
        }

        static boolean near(Map<Long, List<double[]>> cells, double x, double z, double r, double gap, int a, int b,
                int radiusAt, int chainAt) {
            final long cx = Math.floorDiv((long) Math.floor(x), GRID_CELL), cz = Math.floorDiv((long) Math.floor(z), GRID_CELL);
            for (long i = cx - 2; i <= cx + 2; i++) {
                for (long j = cz - 2; j <= cz + 2; j++) {
                    final List<double[]> list = cells.get((i << 32) ^ (j & 0xFFFFFFFFL));
                    if (list == null) continue;
                    for (double[] p : list) {
                        if ((int) p[chainAt] == a || (int) p[chainAt] == b) continue;
                        final double reach = r + p[radiusAt] + gap;
                        if ((p[0] - x) * (p[0] - x) + (p[1] - z) * (p[1] - z) < reach * reach) return true;
                    }
                }
            }
            return false;
        }
    }

    private static final double JOIN_MOST = Math.toRadians(50.0);
    private static final double[] JOIN_BACK = { 36.0, 52.0, 72.0, 96.0, 124.0, 160.0 };
    private static final double[] JOIN_ON = { 0.0, 10.0, 20.0, 32.0, 46.0, 62.0, 80.0, 100.0 };
    private static final double[] JOIN_IN = { Math.toRadians(12.0), Math.toRadians(32.0) };
    private static final double JOIN_BEND = 1.1, JOIN_STRIP = 5.0, JOIN_STRIP_MOST = 36.0, JOIN_OTHERS = 10.0;

    private static final double JOIN_GAIN = Math.toRadians(12.0);

    private static final double JOIN_HEADING = 24.0;

    private static final int JOIN_LOOK = 320;

    private static void joinWithCurrent(Chain c, Map<Long, List<double[]>> grid, Laid laid) {
        final Chain p = c.parent;
        final double[] radius = new double[p.qx.length];
        for (int j = 0; j < radius.length; j++) radius[j] = p.qr[j] * RiverGraphEdge.breath(p.qx[j], p.qz[j]);
        final int n = c.qx.length;
        final double[] along = new double[n];
        for (int k = 1; k < n; k++) along[k] = along[k - 1] + Math.hypot(c.qx[k] - c.qx[k - 1], c.qz[k] - c.qz[k - 1]);

        int contact = 0, on = 0;
        while (contact < n - 2) {
            on = nearest(p, c.qx[contact], c.qz[contact], p.vertexAt[c.parentVertex], JOIN_LOOK);
            if (Math.hypot(c.qx[contact] - p.qx[on], c.qz[contact] - p.qz[on]) >= radius[on]) break;
            contact++;
        }
        final double before = joinAngle(p, on, headingInto(c, along, contact, JOIN_HEADING));
        if (before <= JOIN_MOST) return;

        final int top = p.vertexAt[c.parentVertex], low = p.vertexAt[c.parentVertex - 1];
        final int spare = (int) Math.ceil(8.0 / FINE);
        double best = Double.MAX_VALUE;
        double[] bestCourse = null;
        int bestFrom = 0, bestEnd = 0;
        for (double back : JOIN_BACK) {
            if (back > 0.7 * (along[n - 1] - along[contact])) break;
            int from = contact;
            while (from < n - 1 && along[from] - along[contact] < back) from++;
            final double[] h0 = headingInto(c, along, from, 10.0);
            for (double further : JOIN_ON) {
                int end = Math.min(on, top - spare);
                double down = 0.0;
                while (end > low + spare && down < further + radius[end] * JOIN_DOWN) {
                    down += Math.hypot(p.qx[end] - p.qx[end - 1], p.qz[end] - p.qz[end - 1]);
                    end--;
                }
                if (end <= low + spare || end >= p.qx.length - 5) continue;
                final double[] flow = flowAt(p, end);

                final double side = flow[0] * (c.qz[from] - p.qz[end]) - flow[1] * (c.qx[from] - p.qx[end]) > 0.0 ? -1.0 : 1.0;
                for (double in : JOIN_IN) {
                    final double cos = Math.cos(side * in), sin = Math.sin(side * in);
                    final double[] course = bend(c.qx[from], c.qz[from], h0, p.qx[end], p.qz[end],
                            new double[] { flow[0] * cos - flow[1] * sin, flow[0] * sin + flow[1] * cos }, from + 1);
                    final double angle = joinedAt(course, c, p, radius, from, grid, laid);
                    if (Double.isNaN(angle) || angle > before - JOIN_GAIN) continue;
                    final double cost = Math.max(0.0, Math.toDegrees(angle - JOIN_MOST)) * 4.0 + 0.4 * back + 0.5 * further;
                    if (cost < best) {
                        best = cost;
                        bestCourse = course;
                        bestFrom = from;
                        bestEnd = end;
                    }
                }
            }
        }
        if (bestCourse == null) return;
        p.lowestJoin = Math.min(p.lowestJoin, bestEnd);
        for (int k = 0; k < bestFrom; k++) {
            c.qx[k] = bestCourse[2 * k];
            c.qz[k] = bestCourse[2 * k + 1];
        }

        for (int k = 0; k < bestFrom; k += (int) Math.ceil(GRID_SAMPLE / FINE)) {
            grid.computeIfAbsent(cell(c.qx[k], c.qz[k]), q -> new ArrayList<>())
                    .add(new double[] { c.qx[k], c.qz[k], c.id, along[k], c.qr[k], p.id });
        }
    }

    private static int nearest(Chain p, double x, double z, int about, int reach) {
        int best = about;
        double d = Double.MAX_VALUE;
        for (int j = Math.max(0, about - reach), to = Math.min(p.qx.length - 1, about + reach); j <= to; j++) {
            final double q = (p.qx[j] - x) * (p.qx[j] - x) + (p.qz[j] - z) * (p.qz[j] - z);
            if (q < d) {
                d = q;
                best = j;
            }
        }
        return best;
    }

    private static double[] flowAt(Chain p, int j) {
        final int a = Math.min(p.qx.length - 1, j + 4), b = Math.max(0, j - 4);
        return unitOf(p.qx[b] - p.qx[a], p.qz[b] - p.qz[a]);
    }

    private static double[] headingInto(Chain c, double[] along, int k, double blocks) {
        int a = k;
        while (a < along.length - 1 && along[a] - along[k] < blocks) a++;
        return unitOf(c.qx[k] - c.qx[a], c.qz[k] - c.qz[a]);
    }

    private static double[] unitOf(double x, double z) {
        final double l = Math.max(1.0E-9, Math.hypot(x, z));
        return new double[] { x / l, z / l };
    }

    private static double joinAngle(Chain p, int on, double[] h) {
        final double[] flow = flowAt(p, on);
        return Math.acos(Mth.clamp(h[0] * flow[0] + h[1] * flow[1], -1.0, 1.0));
    }

    private static double[] bend(double x0, double z0, double[] h0, double x1, double z1, double[] h1, int n) {
        final double reach = Math.hypot(x1 - x0, z1 - z0) * 0.45;
        final double ax = x0 + h0[0] * reach, az = z0 + h0[1] * reach, bx = x1 - h1[0] * reach, bz = z1 - h1[1] * reach;
        final int fine = 4 * n;
        final double[] px = new double[fine + 1], pz = new double[fine + 1], s = new double[fine + 1];
        for (int i = 0; i <= fine; i++) {
            final double t = (double) i / fine, u = 1.0 - t;

            px[i] = u * u * u * x1 + 3.0 * u * u * t * bx + 3.0 * u * t * t * ax + t * t * t * x0;
            pz[i] = u * u * u * z1 + 3.0 * u * u * t * bz + 3.0 * u * t * t * az + t * t * t * z0;
            if (i > 0) s[i] = s[i - 1] + Math.hypot(px[i] - px[i - 1], pz[i] - pz[i - 1]);
        }
        final double[] out = new double[2 * n];
        int i = 0;
        for (int k = 0; k < n; k++) {
            final double at = s[fine] * k / (n - 1);
            while (i < fine - 1 && s[i + 1] < at) i++;
            final double t = Mth.clamp((at - s[i]) / Math.max(1.0E-9, s[i + 1] - s[i]), 0.0, 1.0);
            out[2 * k] = Mth.lerp(t, px[i], px[i + 1]);
            out[2 * k + 1] = Mth.lerp(t, pz[i], pz[i + 1]);
        }
        return out;
    }

    private static double joinedAt(double[] course, Chain c, Chain p, double[] radius, int from, Map<Long, List<double[]>> grid,
            Laid laid) {
        final int n = course.length / 2;
        final double step = Math.hypot(course[2] - course[0], course[3] - course[1]);

        final double width = 2.0 * c.qr[from];
        final int span = Math.max(1, (int) Math.ceil(0.5 * width / Math.max(0.1, step)));
        for (int k = span; k + span < n; k += 2) {
            final double[] a = unitOf(course[2 * k] - course[2 * (k - span)], course[2 * k + 1] - course[2 * (k - span) + 1]);
            final double[] b = unitOf(course[2 * (k + span)] - course[2 * k], course[2 * (k + span) + 1] - course[2 * k + 1]);
            if (Math.acos(Mth.clamp(a[0] * b[0] + a[1] * b[1], -1.0, 1.0)) > 0.5 / JOIN_BEND) return Double.NaN;
        }
        double angle = Double.NaN, strip = 0.0;
        for (int k = n - 1; k >= 0; k--) {
            final double x = course[2 * k], z = course[2 * k + 1];
            final int on = nearest(p, x, z, p.vertexAt[c.parentVertex], JOIN_LOOK);
            final double off = Math.hypot(x - p.qx[on], z - p.qz[on]) - radius[on];
            if (!Double.isNaN(angle)) {
                if (off > 1.0) return Double.NaN;
                continue;
            }
            if (off < 0.0) {
                final int a = Math.min(n - 1, k + Math.max(1, (int) Math.ceil(JOIN_HEADING * 0.5 / Math.max(0.1, step))));
                angle = joinAngle(p, on, unitOf(x - course[2 * a], z - course[2 * a + 1]));
                continue;
            }
            if (off - c.qr[k] < JOIN_STRIP && (strip += step) > JOIN_STRIP_MOST + 2.0 * c.qr[k]) return Double.NaN;
            if (k % 3 == 0 && off > c.qr[k] && (laid.near(x, z, c.qr[k], JOIN_OTHERS, c.id, p.id)
                    || Laid.near(grid, x, z, c.qr[k], JOIN_OTHERS, c.id, p.id, 4, 2))) return Double.NaN;
        }
        return angle;
    }

    private static final double END_EASE_FROM = 0.5, END_EASE_WIDTHS = 2.0, END_EASE_PER_BLOCK = 6.0;

    private static final int UNTANGLE_CELL = 32;

    private static java.util.ArrayList<double[]> meanderCourse(List<double[]> pts, double[] s, double[] nx, double[] nz,
            double[] full, double[] room, double[] vertexU, int[] vertexAt, double[] damp, long h) {
        final int m = pts.size(), nv = vertexU.length;
        final double total = s[m - 1];
        final java.util.ArrayList<double[]> out = new java.util.ArrayList<>(m * 2);

        final java.util.ArrayList<double[]> laid = new java.util.ArrayList<>(m * 2);
        double u = 0.0, v = 0.0, vMean = 0.0, phase = Math.PI * 0.5, reach = unit(mix(h, 5, 6)) * 64.0, arc = 0.0;
        int cursor = 0, nextVertex = 1;
        out.add(new double[] { pts.get(0)[0], pts.get(0)[1], 0.5 * full[0], 0 });
        laid.add(new double[] { 0.0, 0.0, 0 });
        for (int guard = 0; u < total && guard < m * 40; guard++) {
            while (cursor < m - 2 && s[cursor + 1] <= u) cursor++;
            while (cursor > 0 && s[cursor] > u) cursor--;
            final double t = Mth.clamp((u - s[cursor]) / Math.max(1.0E-9, s[cursor + 1] - s[cursor]), 0.0, 1.0);

            final double rope = RiverGraphEdge.rope(Mth.lerp(t, pts.get(cursor)[0], pts.get(cursor + 1)[0]),
                    Mth.lerp(t, pts.get(cursor)[1], pts.get(cursor + 1)[1]));
            final double width = Mth.lerp(t, full[cursor], full[cursor + 1]) * (1.0 - RiverGraphEdge.ROPE_THIN * rope);
            final double wave = NATURAL_WAVE * width;

            final double lambda = wave * (1.0 + NATURAL_WAVE_SPREAD * (1.0 - rope)
                    * (2.0 * valueNoise1(phase / (2.0 * Math.PI) * 0.7, mix(h, 11, 12)) - 1.0));
            final double taper = smooth(u / (0.6 * wave)) * smooth((total - u) / (0.6 * wave));

            reach += FINE / (NATURAL_REACH * wave);
            final double want = Mth.lerp(rope,
                    NATURAL_TURN_LEAST + (NATURAL_TURN_MOST - NATURAL_TURN_LEAST) * smooth(valueNoise1(reach, h)), ROPE_TURN)
                    * Mth.lerp(t, damp[cursor], damp[cursor + 1]);
            final double swing = Math.min(Mth.lerp(t, room[cursor], room[cursor + 1]), NATURAL_MAX_SWING) * taper;
            final double turn0 = turnFor(swing, lambda, want);

            phase += 2.0 * Math.PI * FINE * waveAdvance(turn0) / lambda;
            vMean += (v - vMean) * FINE / lambda;
            final double pull = Math.atan((vMean + 3.0 * (1.0 - taper) * v) / (2.0 * lambda));
            final double dir = turn(turn0, phase) - pull;
            u += FINE * Math.cos(dir);
            v += FINE * Math.sin(dir);
            while (nextVertex < nv - 1 && u >= vertexU[nextVertex]) vertexAt[nextVertex++] = out.size();
            if (u >= total) break;

            arc += FINE;
            final double wiggle = NATURAL_WIGGLE * width * taper * (2.0 * valueNoise1(arc / NATURAL_WIGGLE_WAVE, mix(h, 9, 10)) - 1.0);
            out.add(natural(pts, s, nx, nz, full, Mth.clamp(u, 0.0, total), v + wiggle, cursor));
            laid.add(new double[] { Mth.clamp(u, 0.0, total), v + wiggle, cursor });
        }

        final double vEnd = laid.get(laid.size() - 1)[1];
        if (laid.size() > 2 && Math.abs(vEnd) > END_EASE_FROM) {
            final double ease = Math.min(0.5 * total, Math.max(END_EASE_WIDTHS * full[m - 1], END_EASE_PER_BLOCK * Math.abs(vEnd)));
            for (int i = 1; i < laid.size(); i++) {
                final double[] l = laid.get(i);
                if (l[0] <= total - ease) continue;
                out.set(i, natural(pts, s, nx, nz, full, l[0], l[1] - vEnd * smooth((l[0] - (total - ease)) / ease), (int) l[2]));
            }
        }
        while (nextVertex < nv - 1) vertexAt[nextVertex++] = out.size();
        vertexAt[nv - 1] = out.size();
        out.add(new double[] { pts.get(m - 1)[0], pts.get(m - 1)[1], 0.5 * full[m - 1], m - 1 });
        return out;
    }

    private static double[] natural(List<double[]> pts, double[] s, double[] nx, double[] nz, double[] full, double along,
            double across, int k) {
        final double t = Mth.clamp((along - s[k]) / Math.max(1.0E-9, s[k + 1] - s[k]), 0.0, 1.0);
        final double bx = Mth.lerp(t, pts.get(k)[0], pts.get(k + 1)[0]), bz = Mth.lerp(t, pts.get(k)[1], pts.get(k + 1)[1]);
        double ux = Mth.lerp(t, nx[k], nx[k + 1]), uz = Mth.lerp(t, nz[k], nz[k + 1]);
        final double l = Math.max(1.0E-9, Math.hypot(ux, uz));
        return new double[] { bx + ux / l * across, bz + uz / l * across, 0.5 * Mth.lerp(t, full[k], full[k + 1]), k };
    }

    private static final double NATURAL_WAVE = 11.0, NATURAL_WAVE_SPREAD = 0.2;

    private static final double NATURAL_TURN_LEAST = 0.3, NATURAL_TURN_MOST = 1.6, NATURAL_REACH = 4.0, ROPE_TURN = 1.95;

    private static final double NATURAL_WIGGLE = 0.08, NATURAL_WIGGLE_WAVE = 55.0;

    private static final double NATURAL_MAX_SWING = 90.0;

    private static final double NATURAL_SKEW = 0.03, NATURAL_FAT = 0.01;
    private static final double TURN_TABLE_STEP = 0.05, TURN_TABLE_MOST = Math.max(NATURAL_TURN_MOST, ROPE_TURN);

    private static final double[] SWING_PER_ARC, ADVANCE_PER_ARC;

    static {
        final int n = (int) Math.ceil(TURN_TABLE_MOST / TURN_TABLE_STEP) + 2;
        SWING_PER_ARC = new double[n];
        ADVANCE_PER_ARC = new double[n];
        final int steps = 4000;
        for (int i = 0; i < n; i++) {
            final double turn0 = i * TURN_TABLE_STEP;
            double a = 0.0, v = 0.0, lo = 0.0, hi = 0.0;
            for (int j = 0; j < steps; j++) {
                final double dir = turn(turn0, Math.PI * 0.5 + 2.0 * Math.PI * (j + 0.5) / steps);
                a += Math.cos(dir) / steps;
                v += Math.sin(dir) / steps;
                lo = Math.min(lo, v);
                hi = Math.max(hi, v);
            }
            SWING_PER_ARC[i] = 0.5 * (hi - lo);
            ADVANCE_PER_ARC[i] = Math.max(1.0E-3, a);
        }
    }

    private static double turn(double turn0, double phase) {
        final double cube = turn0 * turn0 * turn0;
        return turn0 * Math.sin(phase) + cube * (NATURAL_SKEW * Math.cos(3.0 * phase) - NATURAL_FAT * Math.sin(3.0 * phase));
    }

    private static double waveAdvance(double turn0) {
        final int i = Mth.clamp((int) Math.round(turn0 / TURN_TABLE_STEP), 0, ADVANCE_PER_ARC.length - 1);
        return ADVANCE_PER_ARC[i];
    }

    private static double turnFor(double swing, double lambda, double want) {
        int i = Mth.clamp((int) Math.floor(Math.min(want, TURN_TABLE_MOST) / TURN_TABLE_STEP + 1.0E-9), 0, SWING_PER_ARC.length - 1);
        while (i > 0 && SWING_PER_ARC[i] / ADVANCE_PER_ARC[i] * lambda > swing) i--;
        return i * TURN_TABLE_STEP;
    }

    private static double valueNoise1(double x, long h) {
        final long i = (long) Math.floor(x);
        final double f = x - i, e = f * f * (3.0 - 2.0 * f);
        return Mth.lerp(e, unit(mix(h, i, 7)), unit(mix(h, i + 1, 7)));
    }

    private static void delta(Chain c, List<RiverGraphEdge> out, long h, Land land, boolean[] joined, Rivers rivers) {
        final RiverGraphEdge mouth = c.edges.get(0);
        final int nv = c.edges.size() + 1;

        int free = 1;
        while (free < nv - 1 && !joined[free]) free++;
        final double[] qx = c.qx, qz = c.qz;
        final int top = Math.min(c.vertexAt[free], c.lowestJoin), head = c.vertexAt[nv - 1];
        if (top < 8) return;
        final double[] s = new double[head + 1];
        for (int k = 1; k <= head; k++) s[k] = s[k - 1] + Math.hypot(qx[k] - qx[k - 1], qz[k] - qz[k - 1]);
        final double full = 2.0 * HydrologyManager.normalRiverWaterRadius(mouth.width);

        int coastAt = 0;
        while (coastAt < top && !land.isLand(qx[coastAt], qz[coastAt])) coastAt++;
        final double highest = Math.min(0.85 * s[top], s[head] - DELTA_ABOVE * full);
        if (highest < 90.0) return;

        final int inland = com.AdamNew.dynamicwaters.Config.DELTA_INLAND_REACH.get();
        if (inland <= 0) return;
        final double back = Mth.clamp(s[coastAt] + Math.min(DELTA_REACH * full, Math.max(90.0, inland)), 90.0, highest);
        int a = 0;
        while (a < top && s[a] < back) a++;

        while (a > coastAt && !flat(land, qx[a], qz[a])) a--;
        if (s[a] - s[coastAt] < full) return;
        if (a < 4 || a >= top) return;
        final double apexX = qx[a], apexZ = qz[a];

        double fx = qx[a - 4] - apexX, fz = qz[a - 4] - apexZ;
        double sx = qx[0] - apexX, sz = qz[0] - apexZ;
        final double fl = Math.hypot(fx, fz), sl = Math.hypot(sx, sz);
        if (fl < 1.0E-6 || sl < 1.0E-6) return;
        fx /= fl;
        fz /= fl;
        sx /= sl;
        sz /= sl;

        int k = 0;
        while (k + 1 < free && c.vertexAt[k + 1] <= a) k++;
        final RiverGraphEdge held = c.edges.get(k);

        final SplittableRandom rnd = new SplittableRandom(h);
        final int count = 2;
        final double fan = DELTA_FAN + DELTA_FAN_MORE * rnd.nextDouble();
        final double skew = 0.1 * (rnd.nextDouble() - 0.5);
        final double sea = Math.atan2(sz, sx), current = Math.atan2(fz, fx);
        final double straight = coast(apexX, apexZ, sx, sz, land);
        if (Double.isNaN(straight)) return;
        final int levels = mouth.width >= DELTA_BIG_MOUTH ? DELTA_LEVELS : DELTA_LEVELS - 1;
        final double trunk = HydrologyManager.normalRiverWaterRadius(held.width);
        final int width = Math.max(DELTA_MIN_ARM + 1, deltaWidthFor(trunk * DELTA_ARM_SHARE));

        final Occupied occupied = new Occupied();
        for (int j = a; j <= top && s[j] - s[a] <= 6.0 * trunk; j++) occupied.add(qx[j], qz[j], trunk, TRUNK);
        final ArrayDeque<Sprout> todo = new ArrayDeque<>();
        final List<Channel> channels = new ArrayList<>();
        int arms = 0;
        for (int b = 0; b < count; b++) {
            final double middle = skew - fan + fan * (2 * b + 1) / count;
            for (double ease : DELTA_EASE) {
                final double bearing = sea + middle * ease;
                final double far = coast(apexX, apexZ, Math.cos(bearing), Math.sin(bearing), land);
                if (Double.isNaN(far) || far > DELTA_COAST_FAR * straight + DELTA_COAST_SLACK) continue;

                final double toward = Math.atan2(Math.sin(bearing - current), Math.cos(bearing - current));
                final Channel ch = grow(new Sprout(apexX, apexZ, current + 0.6 * toward, width, trunk, 0, true, bearing, TRUNK),
                        channels.size(), levels, sea, occupied, rivers, c.id, mouth, land, rnd, todo);
                if (ch == null) continue;
                channels.add(ch);
                arms++;
                break;
            }
        }
        if (arms < 2) return;
        while (!todo.isEmpty() && channels.size() < DELTA_MAX_CHANNELS) {
            final Channel ch = grow(todo.poll(), channels.size(), levels, sea, occupied, rivers, c.id, mouth, land, rnd, todo);
            if (ch != null) channels.add(ch);
        }

        final int keep = Math.max(1, (int) Math.round(STEP / FINE));
        final List<double[]> part = new ArrayList<>();
        for (int j = c.vertexAt[k + 1]; j > a; j -= keep) part.add(new double[] { qx[j], qz[j] });
        part.add(new double[] { apexX, apexZ });
        if (part.size() < 2) return;
        final double[] points = new double[part.size() * 2];
        for (int j = 0; j < part.size(); j++) {
            points[2 * j] = part.get(j)[0];
            points[2 * j + 1] = part.get(j)[1];
        }
        held.reshape(points);
        held.linkToDrain(null);
        final java.util.Set<RiverGraphEdge> gone = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (int j = 0; j < k; j++) gone.add(c.edges.get(j));
        out.removeIf(gone::contains);
        for (Channel ch : channels) out.add(edgeOf(ch, mouth.source().distance()));

        rivers.cut(c.id, a);
        for (Channel ch : channels) rivers.addCourse(ch.pts(), RiverGraphEdge.deltaWaterRadius(ch.width()), c.id);
    }

    private static Channel grow(Sprout sp, int id, int levels, double sea, Occupied occupied, Rivers rivers, int river,
            RiverGraphEdge mouth, Land land, SplittableRandom rnd, ArrayDeque<Sprout> todo) {
        final double r = RiverGraphEdge.deltaWaterRadius(sp.width());
        final double lambda = Math.max(DELTA_WAVE_MIN, DELTA_WAVE_WIDTHS * 2.0 * r) * (0.8 + 0.4 * rnd.nextDouble());
        final double swing = (sp.arm() ? DELTA_SWING : DELTA_CREEK_SWING) * (0.75 + 0.5 * rnd.nextDouble());
        final double phase = rnd.nextDouble() * Math.PI * 2.0;
        final double length = sp.arm() ? DELTA_MAX_ARM
                : (DELTA_CREEK_LENGTH + DELTA_CREEK_GROWTH * sp.width()) * (0.6 + 0.8 * rnd.nextDouble());

        final double free = 1.6 * (sp.parentRadius() + r + DELTA_GAP) + DELTA_STEP;
        final List<Sprout> sent = new ArrayList<>();
        final double[] at = new double[2];
        double[] pts = new double[64];
        int n = 0;
        pts[n++] = sp.x();
        pts[n++] = sp.z();
        double x = sp.x(), z = sp.z(), heading = sp.heading(), s = 0.0, out = -1.0;
        double nextArm = DELTA_SPLIT_EVERY * (0.6 + 0.8 * rnd.nextDouble());
        double nextCreek = free + DELTA_CREEK_EVERY * (0.3 + 0.7 * rnd.nextDouble());
        int side = rnd.nextBoolean() ? 1 : -1;
        boolean blind = true;
        int joined = NONE;
        while (s < length) {
            if (sp.arm()) {
                final double off = sp.bearing() - heading;
                heading += 0.06 * Math.atan2(Math.sin(off), Math.cos(off));
            }

            final double h = heading + swing * smooth(s / (0.5 * lambda)) * Math.sin(2.0 * Math.PI * s / lambda + phase);
            final double nx = x + Math.cos(h) * DELTA_STEP, nz = z + Math.sin(h) * DELTA_STEP;
            if (out < 0.0 && !land.isLand(nx, nz)) {
                blind = false;
                if (!sp.arm()) break;
                out = 0.0;
            }
            if (out >= 0.0) {
                out += DELTA_STEP;
                if (out > DELTA_OUT) break;
            } else {
                if (!flat(land, nx, nz) || rivers.hit(nx, nz, r, river)
                        || rivers.theirs(nx, nz, r, mouth.drain().x(), mouth.drain().y())) {
                    break;
                }
                final boolean leaving = s < free;
                final int other = occupied.hit(nx, nz, r, DELTA_GAP, id, leaving ? sp.parent() : NONE, sp.x(), sp.z(),
                        leaving ? free : 0.0, at);
                if (other != NONE) {
                    if (sp.arm()) {
                        pts = add(pts, n, at[0], at[1]);
                        n += 2;
                        blind = false;
                        joined = other;
                    }
                    break;
                }
            }
            x = nx;
            z = nz;
            s += DELTA_STEP;
            pts = add(pts, n, x, z);
            n += 2;
            if (out >= 0.0) continue;
            if (sp.arm() && sp.level() < levels && sp.width() > DELTA_MIN_ARM && s >= nextArm) {
                final double turn = side * DELTA_SPLIT_TURN * (0.75 + 0.5 * rnd.nextDouble());
                final int narrower = Math.max(DELTA_MIN_ARM, (int) Math.round(sp.width() * DELTA_SPLIT_SHARE));
                sent.add(new Sprout(x, z, h + turn, narrower, r, sp.level() + 1, true,
                        seaward(x, z, sp.bearing() + DELTA_SPLIT_SPREAD * turn, sea, land), id));
                side = -side;
                nextArm = s + DELTA_SPLIT_EVERY * (0.7 + 0.6 * rnd.nextDouble());
            }
            if (s >= nextCreek) {
                if (sp.level() < DELTA_CREEK_DEPTH) {
                    final int w = sp.arm() ? Math.min(DELTA_CREEK_WIDTH, (int) Math.round(sp.width() * DELTA_CREEK_SHARE))
                            : Math.max(0, sp.width() - 1);
                    sent.add(new Sprout(x, z, h + side * DELTA_CREEK_TURN * (0.8 + 0.6 * rnd.nextDouble()), w, r,
                            sp.level() + 1, false, Double.NaN, id));
                    if (rnd.nextDouble() < 0.75) side = -side;
                }
                nextCreek = s + DELTA_CREEK_EVERY * (sp.arm() ? 1.0 : 0.75) * (0.6 + 0.8 * rnd.nextDouble());
            }
        }
        if (n < 8) return null;

        if (sp.arm() && sp.level() == 0 && out < 0.0 && (joined == NONE || joined == TRUNK)) return null;
        final double[] course = Arrays.copyOf(pts, n);
        for (int k = 0; k < n; k += 2) occupied.add(course[k], course[k + 1], r, id);
        todo.addAll(sent);
        return new Channel(course, sp.width(), sp.arm() ? sp.parentRadius() : 0.0,
                sp.arm() ? DELTA_TAPER * sp.parentRadius() : 0.0, blind ? Math.min(0.45 * s, 6.0 + 3.0 * sp.width()) : 0.0,
                sp.arm() && sp.level() == 0);
    }

    private static int deltaWidthFor(double radius) {
        return Math.max(0, (int) Math.round(radius - RiverGraphEdge.deltaWaterRadius(0)));
    }

    private static double[] add(double[] a, int n, double x, double z) {
        final double[] b = n + 2 > a.length ? Arrays.copyOf(a, a.length * 2) : a;
        b[n] = x;
        b[n + 1] = z;
        return b;
    }

    private static double seaward(double x, double z, double bearing, double sea, Land land) {
        final double off = Mth.clamp(Math.atan2(Math.sin(bearing - sea), Math.cos(bearing - sea)),
                -DELTA_SPREAD_MAX, DELTA_SPREAD_MAX);
        final double straight = coast(x, z, Math.cos(sea), Math.sin(sea), land);
        if (Double.isNaN(straight)) return sea + off;
        for (double ease : DELTA_EASE) {
            final double b = sea + off * ease;
            final double far = coast(x, z, Math.cos(b), Math.sin(b), land);
            if (!Double.isNaN(far) && far <= DELTA_COAST_FAR * straight + DELTA_COAST_SLACK) return b;
        }
        return sea;
    }

    private static double coast(double x, double z, double bx, double bz, Land land) {
        for (double d = 8.0; d <= DELTA_MAX_ARM; d += 8.0) {
            if (!land.isLand(x + bx * d, z + bz * d)) return d;
        }
        return Double.NaN;
    }

    private static RiverGraphEdge edgeOf(Channel ch, int distance) {
        final double[] p = ch.pts();
        final int n = p.length / 2;
        final RiverInstance.Vertex from = new RiverInstance.Vertex(p[0], p[1], Math.atan2(p[3] - p[1], p[2] - p[0]), 0.0,
                distance);
        final RiverInstance.Vertex to = new RiverInstance.Vertex(p[2 * n - 2], p[2 * n - 1],
                Math.atan2(p[2 * n - 1] - p[2 * n - 3], p[2 * n - 2] - p[2 * n - 4]), 0.0, distance);
        return new RiverGraphEdge(from, to, p, ch.width(), ch.flareRadius(), ch.flareLength(), ch.tipLength(), ch.main());
    }

    private static long cell(double x, double z) {
        final long cx = Math.floorDiv((long) Math.floor(x), GRID_CELL), cz = Math.floorDiv((long) Math.floor(z), GRID_CELL);
        return (cx << 32) ^ (cz & 0xFFFFFFFFL);
    }

    private static double clearance(Map<Long, List<double[]>> grid, double x, double z, int own, double up, double full,
            boolean realistic) {
        final long cx = Math.floorDiv((long) Math.floor(x), GRID_CELL), cz = Math.floorDiv((long) Math.floor(z), GRID_CELL);
        final int cells = realistic ? NATURAL_CLEARANCE_CELLS : CLEARANCE_CELLS;
        double best = (cells + 1) * GRID_CELL;
        for (long i = cx - cells; i <= cx + cells; i++) {
            for (long j = cz - cells; j <= cz + cells; j++) {
                final List<double[]> list = grid.get((i << 32) ^ (j & 0xFFFFFFFFL));
                if (list == null) continue;
                for (double[] p : list) {
                    final double d = Math.hypot(p[0] - x, p[1] - z);
                    if (d - p[4] >= best) continue;
                    if ((int) p[2] == own && Math.abs(p[3] - up) < OWN_DETOUR * d + full) continue;
                    if (realistic && (int) p[5] == own) {
                        final double moved = smooth(p[3] / TRIBUTARY_SHIFT_FADE);
                        if (moved < 0.1) continue;
                        final double tapered = 1.0 - smooth(p[3] / (0.6 * NATURAL_WAVE * 2.0 * p[4]));
                        best = Math.min(best, (d - p[4]) * (1.0 + (TRIBUTARY_ROOM - 1.0) * tapered) / moved);
                        continue;
                    }
                    best = d - p[4];
                }
            }
        }
        return Math.max(0.0, best);
    }

    private static final double BEND_LEAST = 1.5, BEND_SIGMA = 1.0, BEND_KEEP = 1.5;
    private static final int BEND_PASSES = 6;

    private static void easeTightBends(List<double[]> pts, double[] full) {
        final int m = pts.size();
        if (m < 7) return;
        for (int pass = 0; pass < BEND_PASSES; pass++) {
            final double[] tight = new double[m];
            boolean any = false;
            for (int k = 1; k < m - 1; k++) {
                final int half = Math.max(2, (int) Math.round(full[k] / FINE));
                final double r = bendRadius(pts, k, half), want = BEND_LEAST * full[k];
                if (r < want) {
                    tight[k] = Math.min(1.0, want / Math.max(1.0E-6, r) - 1.0);
                    any = true;
                }
            }
            if (!any) return;

            final double[] w = new double[m];
            for (int k = 0; k < m; k++) {
                final int half = Math.max(2, (int) Math.round(full[k] / FINE));
                double most = 0.0;
                for (int j = Math.max(0, k - half); j <= Math.min(m - 1, k + half); j++) most = Math.max(most, tight[j]);
                w[k] = most;
            }
            final double[] eased = new double[m];
            for (int k = 0; k < m; k++) {
                final int half = Math.max(2, (int) Math.round(full[k] / FINE));
                double sum = 0.0;
                int cnt = 0;
                for (int j = Math.max(0, k - half); j <= Math.min(m - 1, k + half); j++) {
                    sum += w[j];
                    cnt++;
                }
                final double keep = BEND_KEEP * full[k] / FINE;
                eased[k] = sum / cnt * smooth(Math.min(k, m - 1 - k) / Math.max(1.0, keep));
            }

            final double[][] moved = new double[m][];
            for (int k = 1; k < m - 1; k++) {
                if (eased[k] <= 0.0) continue;
                final double sigma = Math.max(2.0, BEND_SIGMA * full[k] / FINE);
                final int reach = (int) Math.ceil(2.5 * sigma);
                double sx = 0.0, sz = 0.0, sw = 0.0;
                for (int j = Math.max(0, k - reach); j <= Math.min(m - 1, k + reach); j++) {
                    final double d = (j - k) / sigma, wt = Math.exp(-0.5 * d * d);
                    sx += wt * pts.get(j)[0];
                    sz += wt * pts.get(j)[1];
                    sw += wt;
                }
                final double[] p = pts.get(k);
                moved[k] = new double[] { Mth.lerp(eased[k], p[0], sx / sw), Mth.lerp(eased[k], p[1], sz / sw) };
            }

            for (int k = 1; k < m - 1; k++) {
                if (moved[k] == null) continue;
                pts.get(k)[0] = moved[k][0];
                pts.get(k)[1] = moved[k][1];
            }
        }
    }

    private static double bendRadius(List<double[]> pts, int k, int half) {
        final int a = Math.max(0, k - half), b = Math.min(pts.size() - 1, k + half);
        if (b - a < 2) return 1.0E9;
        final double[] pa = pts.get(a), pk = pts.get(k), pb = pts.get(b);
        final double t1 = Math.atan2(pk[1] - pa[1], pk[0] - pa[0]), t2 = Math.atan2(pb[1] - pk[1], pb[0] - pk[0]);
        double turn = Math.abs(t2 - t1);
        if (turn > Math.PI) turn = 2.0 * Math.PI - turn;
        final double arc = Math.hypot(pk[0] - pa[0], pk[1] - pa[1]) + Math.hypot(pb[0] - pk[0], pb[1] - pk[1]);
        return turn < 1.0E-6 ? 1.0E9 : arc / turn;
    }

    private static double[] erodeAndEase(double[] v, int r) {
        final int m = v.length;
        final double[] lo = new double[m], out = new double[m];
        for (int k = 0; k < m; k++) {
            double x = v[k];
            for (int j = Math.max(0, k - r); j <= Math.min(m - 1, k + r); j++) x = Math.min(x, v[j]);
            lo[k] = x;
        }
        for (int k = 0; k < m; k++) {
            double sum = 0.0;
            int cnt = 0;
            for (int j = Math.max(0, k - r); j <= Math.min(m - 1, k + r); j++) {
                sum += lo[j];
                cnt++;
            }
            out[k] = Math.min(lo[k] * 1.5, sum / cnt);
        }
        return out;
    }

    private static void catmullRom(double x0, double z0, double x1, double z1, double x2, double z2, double x3, double z3,
            double t, double[] out) {
        final double t0 = 0.0;
        final double t1 = t0 + Math.max(1.0E-4, Math.sqrt(Math.hypot(x1 - x0, z1 - z0)));
        final double t2 = t1 + Math.max(1.0E-4, Math.sqrt(Math.hypot(x2 - x1, z2 - z1)));
        final double t3 = t2 + Math.max(1.0E-4, Math.sqrt(Math.hypot(x3 - x2, z3 - z2)));
        final double u = t1 + t * (t2 - t1);
        final double a1x = ((t1 - u) * x0 + (u - t0) * x1) / (t1 - t0), a1z = ((t1 - u) * z0 + (u - t0) * z1) / (t1 - t0);
        final double a2x = ((t2 - u) * x1 + (u - t1) * x2) / (t2 - t1), a2z = ((t2 - u) * z1 + (u - t1) * z2) / (t2 - t1);
        final double a3x = ((t3 - u) * x2 + (u - t2) * x3) / (t3 - t2), a3z = ((t3 - u) * z2 + (u - t2) * z3) / (t3 - t2);
        final double b1x = ((t2 - u) * a1x + (u - t0) * a2x) / (t2 - t0), b1z = ((t2 - u) * a1z + (u - t0) * a2z) / (t2 - t0);
        final double b2x = ((t3 - u) * a2x + (u - t1) * a3x) / (t3 - t1), b2z = ((t3 - u) * a2z + (u - t1) * a3z) / (t3 - t1);
        out[0] = ((t2 - u) * b1x + (u - t1) * b2x) / (t2 - t1);
        out[1] = ((t2 - u) * b1z + (u - t1) * b2z) / (t2 - t1);
    }

    private static double smooth(double t) {
        final double c = Mth.clamp(t, 0.0, 1.0);
        return c * c * (3.0 - 2.0 * c);
    }

    private static long mix(long seed, long a, long b) {
        long h = seed ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    private static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }
}
