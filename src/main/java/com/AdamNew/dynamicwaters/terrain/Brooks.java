package com.AdamNew.dynamicwaters.terrain;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.HydrologyManager;
import com.AdamNew.dynamicwaters.WatershedPath;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Mth;

final class Brooks {
    private static final double CLIMB = 1.0 / BasinTile.NODE_SPACING;

    private static final double DIG = 5.0, MOUTH_DIG = 5.0, MOUTH_RUN = 40.0;

    private static final double HEAD_DIG = 2.5;

    private static final double GATHERED = 0.6, LEAST = 48.0;

    private static final double HEAD_WIDTH = 1.0, FOOT_WIDTH = 1.8, TIP = 18.0;

    private static final int SEAM = 5;

    private static final double SWUNG = 40.0;

    private static final double BESIDE = 10.0, BESIDE_SHARE = 0.3;

    private static final double APART = 24.0;
    private static final int APART_NODES = 12;

    private static final double SWAY = 2.6;

    private static final int PIECE = 50;

    private static final double FALL_LEAST = 2.0;

    private static final double FALL_EASE = 0.12;

    private static final int HEAD_CUT = 4, HEAD_LEFT = 4;

    private static final int MOST_PIECES = 200;

    private final BasinTile.Builder b;
    private final BasinTile tile;
    private final double share;
    private final List<WatershedPath> laid = new ArrayList<>(), brooks = new ArrayList<>();
    private final boolean[] brook = new boolean[BasinTile.N], live = new boolean[BasinTile.N];
    private final float[] along = new float[BasinTile.N];
    private final int[] up = new int[BasinTile.N];

    private WatershedPath river;
    private WatershedPath.RiverNodeData on;

    private Brooks(BasinTile.Builder b, BasinTile tile, double share) {
        this.b = b;
        this.tile = tile;
        this.share = share;
    }

    static void lay(BasinTile.Builder b, BasinTile tile) {
        final double share = Config.MOUNTAIN_STREAMS.get().share;
        final Brooks brooks = new Brooks(b, tile, share);
        brooks.noFallsAtHeads();
        if (share <= 0.0) return;
        for (final List<WatershedPath> list : tile.pathsByRegion.values()) brooks.laid.addAll(list);
        if (brooks.laid.isEmpty()) return;
        brooks.gather();
        brooks.layAll();
    }

    private void noFallsAtHeads() {
        final Map<Long, List<WatershedPath>> into = new HashMap<>();
        final java.util.Set<Long> tops = new java.util.HashSet<>();
        for (final List<WatershedPath> list : tile.pathsByRegion.values()) {
            for (final WatershedPath p : list) {
                if (p.validNodeCount < 2) continue;
                into.computeIfAbsent(place(p, 0), k -> new ArrayList<>()).add(p);
                tops.add(place(p, p.validNodeCount - 1));
            }
        }
        final java.util.IdentityHashMap<WatershedPath, WatershedPath> made = new java.util.IdentityHashMap<>();
        for (final Map.Entry<Long, List<WatershedPath>> e : into.entrySet()) {
            if (tops.contains(e.getKey())) continue;
            for (final WatershedPath p : e.getValue()) settle(p, Integer.MIN_VALUE, into, made, 0);
        }
        if (made.isEmpty()) return;
        for (final List<WatershedPath> list : tile.pathsByRegion.values()) {
            for (int i = list.size() - 1; i >= 0; i--) {
                final WatershedPath was = list.get(i);
                if (!made.containsKey(was)) continue;
                final WatershedPath now = made.get(was);
                if (now == null) list.remove(i);
                else list.set(i, now);
                WatershedStats.headsWithoutFalls.increment();
            }
        }
    }

    private static long place(WatershedPath p, int node) {
        return (long) Math.round(p.segmentsX[node] * 8.0) << 32 ^ Math.round(p.segmentsZ[node] * 8.0) & 0xFFFFFFFFL;
    }

    private double settle(WatershedPath p, int level, Map<Long, List<WatershedPath>> into,
            java.util.IdentityHashMap<WatershedPath, WatershedPath> made, int depth) {
        final List<WatershedPath> ups = depth > MOST_PIECES ? List.of() : into.getOrDefault(place(p, p.validNodeCount - 1), List.of());
        final boolean ended = ups.isEmpty() && p.segmentWidths[p.validNodeCount - 1] <= 0.3;
        WatershedPath now = p;
        boolean falls = false;
        if (level != Integer.MIN_VALUE || p.segmentWidths[p.validNodeCount - 1] < FALL_LEAST) {
            final WatershedPath eased = withoutFalls(p, level);
            if (eased != null) {
                final int last = p.validNodeCount - 1;
                final boolean cut = eased.validNodeCount <= last;
                if (!cut && (ended || !ups.isEmpty() || eased.segmentsY[last] == p.segmentsY[last])) {
                    now = eased;
                } else if (cut && ends(p, into, depth)) {
                    if (eased.validNodeCount < HEAD_LEFT && !overEdge(p)) {
                        leaveOut(p, into, made, depth);
                        return -1.0;
                    }

                    if (mayEnd(eased, p)) {
                        for (final WatershedPath up : ups) leaveOut(up, into, made, depth + 1);
                        now = eased;

                        for (int pass = 0; pass < 8; pass++) {
                            final WatershedPath next = withoutFalls(now, Integer.MIN_VALUE);
                            if (next == null) break;
                            if (!mayEnd(next, p)) {
                                made.put(p, piece(now, now.validNodeCount, widened(now, 0.0)));
                                return FALL_LEAST;
                            }
                            now = next;
                        }
                        made.put(p, now);
                        return 0.0;
                    }
                }
                falls = now == p;
            }
        }
        if (now == p && level != Integer.MIN_VALUE && level != p.segmentsY[0]) {
            final int[] ys = p.segmentsY.clone();
            ys[0] = level;
            now = new WatershedPath(p.validNodeCount, p.validNodeCount, p.hitMainRiver, p.segmentsX, p.segmentsZ, ys,
                    p.segmentsTerrainY, p.segmentWidths);
        }
        final int last = now.validNodeCount - 1;
        final int top = now.segmentsY[last] != p.segmentsY[last] ? now.segmentsY[last] : Integer.MIN_VALUE;
        boolean fed = ups.isEmpty();
        double least = 0.0;
        for (final WatershedPath up : ups) {
            final double needs = settle(up, top, into, made, depth + 1);
            fed |= needs >= 0.0;
            least = Math.max(least, needs);
        }
        if (!fed) now = piece(now, last + 1, headed(now.segmentWidths, last));
        if (falls || least > 0.0) {
            now = piece(now, last + 1, widened(now, least));
            least = now.segmentWidths[0] <= FALL_LEAST ? FALL_LEAST : 0.0;
        }
        if (now != p) made.put(p, now);
        return least;
    }

    private static double[] widened(WatershedPath p, double least) {
        final double[] w = p.segmentWidths.clone();
        int fall = w.length - 2;
        while (fall >= 0 && !WatershedPath.isFall(p.segmentsY, fall)) fall--;
        for (int k = 0; k < w.length; k++) {
            final double here = k <= fall + 1 ? FALL_LEAST : fall < 0 ? 0.0
                    : FALL_LEAST - (k - fall - 1) * BasinTile.NODE_SPACING * FALL_EASE;
            w[k] = Math.max(w[k], Math.max(least, here));
        }
        return w;
    }

    private static boolean ends(WatershedPath p, Map<Long, List<WatershedPath>> into, int depth) {
        final List<WatershedPath> ups = into.get(place(p, p.validNodeCount - 1));
        if (ups == null) return p.segmentWidths[p.validNodeCount - 1] <= 0.3;
        if (depth > MOST_PIECES) return false;
        for (final WatershedPath up : ups) if (!ends(up, into, depth + 1)) return false;
        return true;
    }

    private static void leaveOut(WatershedPath p, Map<Long, List<WatershedPath>> into,
            java.util.IdentityHashMap<WatershedPath, WatershedPath> made, int depth) {
        made.put(p, null);
        if (depth > MOST_PIECES) return;
        for (final WatershedPath up : into.getOrDefault(place(p, p.validNodeCount - 1), List.of())) leaveOut(up, into, made, depth + 1);
    }

    private boolean mayEnd(WatershedPath cut, WatershedPath p) {
        return cut.validNodeCount >= HEAD_LEFT && (!overEdge(p) || cut.segmentWidths[0] > p.segmentWidths[0] - 0.5);
    }

    private boolean overEdge(WatershedPath p) {
        final double x = p.segmentsX[0] - tile.tileX * (double) BasinTile.TILE_SIZE, z = p.segmentsZ[0] - tile.tileZ * (double) BasinTile.TILE_SIZE;
        final double edge = 2.0 * BasinTile.CELL;
        return x < edge || z < edge || x > BasinTile.TILE_SIZE - edge || z > BasinTile.TILE_SIZE - edge;
    }

    private static WatershedPath withoutFalls(WatershedPath p, int level) {
        final int n = p.validNodeCount;
        int narrow = 0;
        if (level == Integer.MIN_VALUE) {
            narrow = n - 1;
            while (narrow > 0 && p.segmentWidths[narrow] < FALL_LEAST) narrow--;
            boolean falls = false;
            for (int k = narrow; k < n - 1; k++) falls |= WatershedPath.isFall(p.segmentsY, k);
            if (!falls) return null;
        }
        final int[] ys = p.segmentsY.clone();
        if (level != Integer.MIN_VALUE) ys[0] = level;
        double water = ys[narrow] + 0.5;
        int foot = narrow;
        for (int k = narrow + 1; k < n; k++) {
            water = Math.max(water, Math.min(p.segmentsY[k] + 0.5, water + CLIMB * BasinTile.NODE_SPACING));
            ys[k] = Mth.floor(water);
            if (p.segmentsY[k] - ys[k] <= 0) foot = k;
            if (p.segmentsY[k] - ys[k] > HEAD_CUT) {
                return new WatershedPath(foot + 1, foot + 1, p.hitMainRiver, java.util.Arrays.copyOf(p.segmentsX, foot + 1),
                        java.util.Arrays.copyOf(p.segmentsZ, foot + 1), java.util.Arrays.copyOf(ys, foot + 1),
                        java.util.Arrays.copyOf(p.segmentsTerrainY, foot + 1), headed(p.segmentWidths, foot));
            }
        }
        return new WatershedPath(n, n, p.hitMainRiver, p.segmentsX, p.segmentsZ, ys, p.segmentsTerrainY, p.segmentWidths);
    }

    private static double[] headed(double[] widths, int last) {
        final double[] w = java.util.Arrays.copyOf(widths, last + 1);
        final double taper = Math.max(1.0, Math.min(BasinTile.SOURCE_TAPER, 0.5 * last * BasinTile.NODE_SPACING));
        for (int j = last; j >= 0; j--) {
            final double s = (last - j) * BasinTile.NODE_SPACING;
            w[j] = Math.min(w[j], BasinTile.headWidth(s)) * Math.pow(Math.min(1.0, s / taper), BasinTile.SOURCE_TIP_POWER);
        }
        return w;
    }

    private static WatershedPath piece(WatershedPath p, int n, double[] widths) {
        return new WatershedPath(n, n, p.hitMainRiver, java.util.Arrays.copyOf(p.segmentsX, n), java.util.Arrays.copyOf(p.segmentsZ, n),
                java.util.Arrays.copyOf(p.segmentsY, n), java.util.Arrays.copyOf(p.segmentsTerrainY, n), widths);
    }

    private void gather() {
        for (int c = 0; c < BasinTile.N; c++) {
            up[c] = -1;
            brook[c] = mayRun(c) && b.wet[c] >= b.needRain[c] * share && b.acc[c] >= b.needConvergence[c] * GATHERED * b.flowLen[c];
        }

        for (int k = b.orderCount - 1; k >= 0; k--) {
            final int c = b.order[k];
            if (!brook[c]) continue;
            final int d = b.downstream(c);
            if (d < 0 || !brook[d]) continue;
            final float way = along[c] + BasinTile.DIST[b.dir[c]] * BasinTile.CELL;
            if (way > along[d]) {
                along[d] = way;
                up[d] = c;
            }
        }
    }

    private boolean mayRun(int c) {
        final int i = (c & BasinTile.W_MASK) - BasinTile.HALO, j = (c >> BasinTile.W_SHIFT) - BasinTile.HALO;
        return i >= SEAM && j >= SEAM && i < BasinTile.CORE - SEAM && j < BasinTile.CORE - SEAM
                && !b.chan[c] && !b.sink[c] && !b.mainRiver[c] && !b.cut[c] && !b.nearRiver[c] && !b.dropped[c]
                && b.lakeId[c] < 0 && b.lakeShore[c] < 0 && b.h[c] > b.seaLevel;
    }

    private void layAll() {
        final List<Integer> starts = new ArrayList<>();
        for (int c = 0; c < BasinTile.N; c++) {
            if (!brook[c] || along[c] < LEAST) continue;
            final int d = b.downstream(c);
            if (d < 0 || !(brook[d] ? up[d] != c : b.chan[d] && joinable(d))) continue;
            starts.add(c);
        }

        starts.sort((p, q) -> along[p] != along[q] ? Float.compare(along[q], along[p]) : Integer.compare(p, q));
        for (final int start : starts) {
            final int d = b.downstream(start);
            if (!brook[d] || live[d]) layOne(start, d);
        }
    }

    private boolean joinable(int c) {
        return (b.underCells == null || !b.underCells[c]) && b.lakeId[c] < 0 && !b.cut[c] && !b.mainRiver[c] && !b.dropped[c];
    }

    private void layOne(int start, int into) {
        final it.unimi.dsi.fastutil.ints.IntArrayList cells = new it.unimi.dsi.fastutil.ints.IntArrayList();
        cells.add(into);
        for (int c = start; c >= 0; c = up[c]) cells.add(c);
        final int m = cells.size();
        double[] pts = new double[m * 3];
        for (int k = 0; k < m; k++) {
            final int c = cells.getInt(k);
            pts[k * 3] = (b.cx0 + (c & BasinTile.W_MASK)) << BasinTile.CS;
            pts[k * 3 + 1] = (b.cz0 + (c >> BasinTile.W_SHIFT)) << BasinTile.CS;
            pts[k * 3 + 2] = k;
        }
        final WatershedPath grown = b.chan[into] && b.upCount[into] == 0 ? headAt(pts[0], pts[1]) : null;
        if (grown != null) {
            pts[0] = grown.segmentsX[grown.validNodeCount - 1];
            pts[1] = grown.segmentsZ[grown.validNodeCount - 1];
        } else {
            if (!nearest(pts[0], pts[1], SWUNG)) return;
            pts[0] = on.x;
            pts[1] = on.z;
        }
        pts = sway(BasinTile.resample(BasinTile.spline(pts, 1), BasinTile.NODE_SPACING), start);
        int n = pts.length / 3;

        int mouth = 0;
        double mx = pts[0], mz = pts[1];
        int level = grown != null ? grown.segmentsY[grown.validNodeCount - 1] : 0;
        for (int k = n - 1; k >= (grown != null ? 4 : 1) && mouth == 0; k--) {
            if (nearest(pts[k * 3], pts[k * 3 + 1], 0.0)) mouth = k;
        }
        if (mouth > 0 || grown == null) {
            if (!nearest(pts[mouth * 3], pts[mouth * 3 + 1], SWUNG)) return;
            if (fallBy(river, on.nodeIndex)) return;
            mx = on.x;
            mz = on.z;
            level = on.y;
        }
        final double[] line = new double[(n - mouth + 1) * 3];
        System.arraycopy(pts, mouth * 3, line, 3, (n - mouth) * 3);
        line[0] = mx;
        line[1] = mz;
        line[2] = line[5];
        pts = BasinTile.resample(line, BasinTile.NODE_SPACING);
        n = pts.length / 3;
        if (n * BasinTile.NODE_SPACING < LEAST) return;
        for (int k = APART_NODES; k < n; k += APART_NODES) if (brookBy(pts[k * 3], pts[k * 3 + 1])) return;

        final int[] ys = new int[n], tys = new int[n];
        final boolean valleys = !Config.oldRiverTunnels() && LowlandCut.anyValley();
        double water = level + 0.5;
        int head = -1, beside = 0;
        for (int k = 0; k < n; k++) {
            final double x = pts[k * 3], z = pts[k * 3 + 1], u = Mth.clamp(pts[k * 3 + 2], 0.0, m - 1), s = k * BasinTile.NODE_SPACING;
            final int i0 = Math.min(m - 2, (int) u), c0 = cells.getInt(i0), c1 = cells.getInt(i0 + 1);
            final double t = u - i0, ground = Mth.lerp(t, b.h[c0], b.h[c1]);
            double bed = Math.min(ground, Mth.lerp(t, b.breached[c0], b.breached[c1]));
            if (valleys) bed = Math.min(bed, HydrologyManager.valleyGroundAt(x, z, ground, b.generator, b.randomState));
            final boolean inRiver = nearest(x, z, BESIDE) && on.distance < on.width;
            if (river != null && !inRiver && s > SWUNG) beside++;
            if (k > 0 && !inRiver) water = Math.max(water, Math.min(bed - BasinTile.CHANNEL_INCISION + 0.5, water + CLIMB * BasinTile.NODE_SPACING));
            ys[k] = Mth.floor(water);
            tys[k] = Math.max(ys[k], (int) Math.round(ground));
            final double deep = ground - water;
            if (!inRiver && (deep > DIG + MOUTH_DIG * Math.max(0.0, 1.0 - s / MOUTH_RUN) || lakeBy(t < 0.5 ? c0 : c1))) break;
            if (deep <= HEAD_DIG) head = k;
        }
        n = head + 1;
        if (n * BasinTile.NODE_SPACING < LEAST || beside > BESIDE_SHARE * n) return;

        final double[] ws = new double[n];
        for (int k = 0; k < n; k++) {
            final int c = cells.getInt((int) Math.round(Mth.clamp(pts[k * 3 + 2], 1.0, m - 1)));
            final double grownTo = Mth.clamp((b.wet[c] / (double) Math.max(1, b.needRain[c]) - share) / (1.0 - share), 0.0, 1.0);
            final double tip = Math.min(1.0, (n - 1 - k) * BasinTile.NODE_SPACING / TIP);
            ws[k] = Mth.lerp(grownTo, HEAD_WIDTH, FOOT_WIDTH) * Math.sqrt(tip);
        }
        for (int k = n - 2; k >= 0; k--) ws[k] = Math.max(ws[k], ws[k + 1]);
        for (int k = 0; k < n; k++) live[cells.getInt(Mth.clamp((int) pts[k * 3 + 2], 1, m - 1))] = true;

        for (int from = 0; from < n - 1; from += PIECE) {
            final int to = n - 1 - from < PIECE + 8 ? n - 1 : from + PIECE, size = to - from + 1;
            final double[] xs = new double[size], zs = new double[size];
            for (int k = 0; k < size; k++) {
                xs[k] = pts[(from + k) * 3];
                zs[k] = pts[(from + k) * 3 + 1];
            }
            final WatershedPath path = new WatershedPath(size, size, false, xs, zs, java.util.Arrays.copyOfRange(ys, from, to + 1),
                    java.util.Arrays.copyOfRange(tys, from, to + 1), java.util.Arrays.copyOfRange(ws, from, to + 1));
            final List<WatershedPath> list = tile.pathsByRegion.get(HydrologyManager.getRegionKey(
                    Math.floorDiv(Mth.floor(xs[size / 2]), BasinTile.REGION_SIZE), Math.floorDiv(Mth.floor(zs[size / 2]), BasinTile.REGION_SIZE)));
            if (list == null) return;
            list.add(path);
            laid.add(path);
            brooks.add(path);
            if (to == n - 1) break;
        }
        if (grown != null && mouth == 0) growOn(grown, ws[0]);
        WatershedStats.brooks.increment();
        WatershedStats.brookBlocks.add((long) (n * BasinTile.NODE_SPACING));
    }

    private WatershedPath headAt(double x, double z) {
        WatershedPath best = null;
        double nearest = 24.0 * 24.0;
        for (final WatershedPath p : laid) {
            final int last = p.validNodeCount - 1;
            if (last < 1 || p.segmentWidths[last] > 0.3) continue;
            final double dx = p.segmentsX[last] - x, dz = p.segmentsZ[last] - z, d = dx * dx + dz * dz;
            if (d < nearest) {
                nearest = d;
                best = p;
            }
        }
        return best;
    }

    private void growOn(WatershedPath p, double width) {
        final double[] w = p.segmentWidths.clone();
        for (int k = 0; k < w.length; k++) w[k] = Math.max(w[k], width);
        final WatershedPath wider = piece(p, p.validNodeCount, w);
        for (final List<WatershedPath> list : tile.pathsByRegion.values()) java.util.Collections.replaceAll(list, p, wider);
        java.util.Collections.replaceAll(laid, p, wider);
    }

    private static boolean fallBy(WatershedPath p, int node) {
        final int lo = Math.max(0, node - 3), hi = Math.min(p.validNodeCount - 1, node + 4);
        for (int k = lo; k < hi; k++) if (WatershedPath.isFall(p.segmentsY, k)) return true;
        return false;
    }

    private boolean brookBy(double x, double z) {
        for (final WatershedPath p : brooks) {
            if (p.nodeBoxDistSq(x, z) < APART * APART && p.getClosestNodeData(x, z).distance < APART) return true;
        }
        return false;
    }

    private boolean lakeBy(int c) {
        for (int dz = -2; dz <= 2; dz++) {
            for (int dx = -2; dx <= 2; dx++) if (b.lakeId[c + dz * BasinTile.W + dx] >= 0) return true;
        }
        return false;
    }

    private boolean nearest(double x, double z, double within) {
        river = null;
        on = null;
        double best = within;
        for (final WatershedPath p : laid) {
            final double far = best + p.widest();
            if (p.nodeBoxDistSq(x, z) > far * far) continue;
            final WatershedPath.RiverNodeData d = p.getClosestNodeData(x, z);
            if (d.distance - d.width > best) continue;
            best = d.distance - d.width;
            river = p;
            on = d;
        }
        return river != null;
    }

    private double[] sway(double[] line, int start) {
        final int n = line.length / 3;
        double[] p = line;
        for (int pass = 0; pass < 4; pass++) {
            final double[] q = p.clone();
            for (int k = 1; k < n - 1; k++) {
                for (int i = 0; i < 2; i++) q[k * 3 + i] = 0.25 * p[k * 3 - 3 + i] + 0.5 * p[k * 3 + i] + 0.25 * p[k * 3 + 3 + i];
            }
            p = q;
        }
        final long hash = it.unimi.dsi.fastutil.HashCommon.mix(b.seed ^ (b.cx0 + (start & BasinTile.W_MASK)) * 0x9E3779B97F4A7C15L
                ^ (b.cz0 + (start >> BasinTile.W_SHIFT)) * 0xC2B2AE3D27D4EB4FL);
        final double one = (hash & 0xFFFF) / 65536.0 * Math.PI * 2.0, two = (hash >>> 16 & 0xFFFF) / 65536.0 * Math.PI * 2.0;
        final double[] out = p.clone();
        for (int k = 1; k < n - 1; k++) {
            final double dx = p[k * 3 + 3] - p[k * 3 - 3], dz = p[k * 3 + 4] - p[k * 3 - 2], l = Math.hypot(dx, dz);
            if (l < 1.0E-6) continue;
            final double s = k * BasinTile.NODE_SPACING;
            final double off = SWAY * Math.min(1.0, s / 24.0) * (0.65 * Math.sin(s / 7.2 + one) + 0.35 * Math.sin(s / 3.9 + two));
            out[k * 3] -= dz / l * off;
            out[k * 3 + 1] += dx / l * off;
        }
        return out;
    }
}
