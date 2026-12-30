package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.river.RiverGraphEdge;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class LowlandTunnels {
    private static final double STEP = WatershedPath.NODE_SPACING;

    private static final double LEAST = 45.0, HEAD_CLEAR = 130.0, SEA_CLEAR = 48.0;

    private static final double JOIN_CLEAR = 36.0;

    private static final double MEET_NEAR = 4.0, MEET_CLEAR = 10.0;

    private static final double ENTRY_OVER = 5.0, ENTRY_CLEAR = 16.0;
    private static final int ENTRY_NODES = 6, ENTRY_COVER = 9;

    private static final double SIDE_OUT = 6.0, SIDE_COVER = 10.0;

    private static final double VAULT_MORE = 26.0;

    private static final double BROW = 14.0;

    private static final double LIP_FROM = 6.0, LIP_WIDE = 0.5;

    private static final double WAY_IN_NEAR = 10.0, WAY_IN_FAR = 28.0;

    private LowlandTunnels() {
    }

    public static void assign(List<RiverGraphEdge> edges, ChunkGenerator generator, RandomState randomState, int seaLevel) {
        if (!Config.newRiverTunnels() || generator == null || randomState == null) return;
        final List<RiverGraphEdge> rivers = new ArrayList<>();
        for (RiverGraphEdge e : edges) {
            if (!e.delta()) rivers.add(e);
        }
        final int n = rivers.size();
        if (n == 0) return;
        final Map<RiverGraphEdge, Integer> index = new IdentityHashMap<>();
        for (int i = 0; i < n; i++) index.put(rivers.get(i), i);

        final double[][] xs = new double[n][], zs = new double[n][], ground = new double[n][], wide = new double[n][];
        final boolean[][] roofed = new boolean[n][];
        final int[] down = new int[n], joins = new int[n];
        final double[] at = new double[4], on = new double[3];
        boolean any = false;
        for (int i = 0; i < n; i++) {
            final RiverGraphEdge e = rivers.get(i);
            final Integer d = e.drainEdge() == null ? null : index.get(e.drainEdge());
            down[i] = d == null ? -1 : d;
            final double len = e.fractal().length();
            final int m = (int) Math.floor(len / STEP) + 1;
            xs[i] = new double[m];
            zs[i] = new double[m];
            ground[i] = new double[m];
            wide[i] = new double[m];
            roofed[i] = new boolean[m];
            final RiverGraphEdge head = e.headEdge();
            for (int k = 0; k < m; k++) {
                final double along = k * STEP;
                e.fractal().pointAt(along, at);
                xs[i][k] = at[0];
                zs[i][k] = at[1];
                final double r = wide[i][k] = HydrologyManager.waterRadiusAt(e, at[0], at[1]);
                final double g = ground[i][k] = HydrologyManager.coarseGroundAt(at[0], at[1], generator, randomState);
                final int water = seaLevel - 1 + e.raiseAt(along);
                if (g - water <= HydrologyManager.roofDepth(r) || down[i] < 0 && along > len - SEA_CLEAR
                        || head != null && Math.hypot(at[0] - head.source().x(), at[1] - head.source().y()) < HEAD_CLEAR
                        || e.deepAt(along, false) || braided(e, along)) {
                    continue;
                }
                final double out = r + SIDE_OUT;
                roofed[i][k] = HydrologyManager.coarseGroundAt(at[0] - at[3] * out, at[1] + at[2] * out, generator, randomState)
                        >= water + SIDE_COVER
                        && HydrologyManager.coarseGroundAt(at[0] + at[3] * out, at[1] - at[2] * out, generator, randomState)
                                >= water + SIDE_COVER;
                any |= roofed[i][k];
            }
        }
        if (!any) return;

        final int[][] meets = new int[n][];
        for (int i = 0; i < n; i++) {
            meets[i] = meets(rivers, xs, zs, wide, i, down[i], on);

            down[i] = meets[i].length == 0 ? -1 : meets[i][0];
            joins[i] = meets[i].length == 0 ? 0 : meets[i][1];
        }

        for (boolean again = true; again; ) {
            again = false;
            for (int i = 0; i < n; i++) {
                final int last = roofed[i].length - 1;
                for (int k = 0; k < meets[i].length; k += 3) {
                    final int d = meets[i][k], join = meets[i][k + 1];
                    final double clear = meets[i][k + 2] == 0 ? MEET_CLEAR : JOIN_CLEAR;
                    final int nearOwn = (int) Math.ceil((clear + wide[d][join]) / STEP);
                    final int nearIts = (int) Math.ceil((clear + wide[i][last]) / STEP);
                    if (all(roofed[i], last - nearOwn, last) && all(roofed[d], join - nearIts, join + nearIts)) continue;
                    again |= clear(roofed[i], last - nearOwn, last);
                    again |= clear(roofed[d], join - nearIts, join + nearIts);
                }
            }
            for (int i = 0; i < n; i++) {
                final boolean[] r = roofed[i];
                for (int a = 0; a < r.length; a++) {
                    if (!r[a]) continue;
                    int b = a;
                    while (b + 1 < r.length && r[b + 1]) b++;
                    int nodes = b - a + 1;

                    if (b == r.length - 1 && down[i] >= 0) nodes += stretch(roofed[down[i]], joins[i]);
                    for (int u = 0; a == 0 && u < n; u++) {
                        if (down[u] == i && joins[u] <= b) nodes += stretch(roofed[u], roofed[u].length - 1);
                    }
                    if (nodes * STEP < LEAST) again |= clear(r, a, b);
                    a = b;
                }
            }
        }
        for (int i = 0; i < n; i++) set(rivers.get(i), xs[i], zs[i], ground[i], wide[i], roofed[i], seaLevel);
        tellNear(edges, rivers, xs, zs, roofed);
        labDump(rivers, xs, zs, ground, wide, roofed, seaLevel);
    }

    private static int[] meets(List<RiverGraphEdge> rivers, double[][] xs, double[][] zs, double[][] wide, int i, int drain,
            double[] on) {
        if (drain < 0) return new int[0];
        final int last = xs[i].length - 1;
        final double ex = xs[i][last], ez = zs[i][last];
        final it.unimi.dsi.fastutil.ints.IntArrayList met = new it.unimi.dsi.fastutil.ints.IntArrayList();
        double most = Double.MAX_VALUE;
        for (int d = 0; d < xs.length; d++) {
            final RiverGraphEdge e = rivers.get(d);
            final double far = e.maxWaterRadius() + MEET_NEAR;
            if (d == i || e.fractal().boxDistanceSq(ex, ez) >= far * far) continue;
            final double off = Math.sqrt(e.fractal().nearestPointAlong(ex, ez, on));
            final int at = Mth.clamp((int) Math.round(on[2] / STEP), 0, xs[d].length - 1);
            if (off >= wide[d][at] + MEET_NEAR) continue;

            final double in = off - wide[d][at] + (at == xs[d].length - 1 && d != drain ? far + off : 0.0);
            met.addElements(in < most ? 0 : met.size(), new int[] {d, at, d == drain || off < 0.5 * wide[d][at] ? 1 : 0});
            most = Math.min(most, in);
        }
        if (met.isEmpty()) {
            rivers.get(drain).fractal().nearestPointAlong(ex, ez, on);
            met.add(drain);
            met.add(Mth.clamp((int) Math.round(on[2] / STEP), 0, xs[drain].length - 1));
            met.add(1);
        }
        return met.toIntArray();
    }

    private static boolean braided(RiverGraphEdge e, double along) {
        final float[] b = e.braid();
        return b != null && along > b[0] - JOIN_CLEAR && along < b[1] + JOIN_CLEAR;
    }

    private static boolean all(boolean[] of, int from, int to) {
        for (int k = Math.max(0, from); k <= Math.min(of.length - 1, to); k++) {
            if (!of[k]) return false;
        }
        return true;
    }

    private static boolean clear(boolean[] of, int from, int to) {
        boolean any = false;
        for (int k = Math.max(0, from); k <= Math.min(of.length - 1, to); k++) {
            any |= of[k];
            of[k] = false;
        }
        return any;
    }

    private static int stretch(boolean[] of, int at) {
        if (!of[at]) return 0;
        int a = at, b = at;
        while (a > 0 && of[a - 1]) a--;
        while (b + 1 < of.length && of[b + 1]) b++;
        return b - a + 1;
    }

    private static void tellNear(List<RiverGraphEdge> edges, List<RiverGraphEdge> rivers, double[][] xs, double[][] zs,
            boolean[][] roofed) {
        final double reach = 2.0 * HydrologyManager.valleyReach();
        for (RiverGraphEdge e : edges) {
            final List<RiverGraphEdge> near = new ArrayList<>();
            final it.unimi.dsi.fastutil.floats.FloatArrayList mouths = new it.unimi.dsi.fastutil.floats.FloatArrayList();
            for (int i = 0; i < xs.length; i++) {
                final RiverGraphEdge t = rivers.get(i);
                if (t.tunnelCourse() == null) continue;
                boolean in = t == e;
                for (int k = 0; k < roofed[i].length && !in; k += 4) {
                    in = roofed[i][k] && e.fractal().boxDistanceSq(xs[i][k], zs[i][k]) < reach * reach;
                }
                if (!in) continue;
                near.add(t);
                mouths.addAll(it.unimi.dsi.fastutil.floats.FloatArrayList.wrap(t.ownMouths()));
            }
            if (!near.isEmpty()) e.setNearTunnels(near.toArray(new RiverGraphEdge[0]), mouths.toFloatArray());
        }
    }

    private static void set(RiverGraphEdge e, double[] xs, double[] zs, double[] ground, double[] wide, boolean[] roofed,
            int seaLevel) {
        final int m = roofed.length;
        final it.unimi.dsi.fastutil.floats.FloatArrayList runs = new it.unimi.dsi.fastutil.floats.FloatArrayList();
        final it.unimi.dsi.fastutil.floats.FloatArrayList mouths = new it.unimi.dsi.fastutil.floats.FloatArrayList();
        final double[] at = new double[4];
        for (int a = 0; a < m; a++) {
            if (!roofed[a]) continue;
            int b = a;
            while (b + 1 < m && roofed[b + 1]) b++;
            final double from = a == 0 ? Double.NEGATIVE_INFINITY : (a - 0.5) * STEP;
            final double to = b == m - 1 ? Double.POSITIVE_INFINITY : (b + 0.5) * STEP;
            runs.add((float) from);
            runs.add((float) to);
            for (double end : new double[] {from, to}) {
                if (Double.isInfinite(end)) continue;
                e.fractal().pointAt(end, at);
                mouths.add((float) at[0]);
                mouths.add((float) at[1]);
            }
            a = b;
        }
        if (runs.isEmpty()) return;
        final double[] px = new double[m], pz = new double[m], pw = new double[m];
        final int[] py = new int[m], pt = new int[m], away = new int[m];
        for (int k = 0; k < m; k++) {
            final int j = m - 1 - k;
            px[j] = xs[k];
            pz[j] = zs[k];
            pw[j] = wide[k];
            py[j] = seaLevel - 1 + e.raiseAt(k * STEP);
            pt[j] = Mth.floor(ground[k]);
            away[j] = roofed[k] ? 0 : HydrologyManager.NO_ROOF;
        }
        for (int j = 1; j < m; j++) away[j] = Math.min(away[j], away[j - 1] + 1);
        for (int j = m - 2; j >= 0; j--) away[j] = Math.min(away[j], away[j + 1] + 1);
        final WatershedPath course = new WatershedPath(m, m, false, px, pz, py, pt, pw);
        course.roofAway = away;
        e.setTunnels(runs.toFloatArray(), mouths.toFloatArray(), course);
    }

    static HydrologyManager.RiverCarving lay(HydrologyManager.RiverCarving cut, double x, double z, int originalY, int seaLevel,
            double floorNoise) {
        HydrologyManager.RiverCarving result = cut, vault = null;
        double[] on = null;

        int over = originalY, beside = originalY;
        double thin = Double.MAX_VALUE;
        final double ledge = Config.MOUNTAIN_TUNNEL_LEDGE.get();
        for (RiverGraphEdge e : MainRivers.riversAt(x, z)) {
            final WatershedPath course = e.tunnelCourse();
            if (course == null) continue;
            final double reach = e.maxWaterRadius() + ledge + VAULT_MORE;
            if (e.fractal().boxDistanceSq(x, z) >= reach * reach) continue;
            if (on == null) on = new double[3];
            if (e.fractal().nearestPointAlong(x, z, on) >= reach * reach || !e.tunnelAt(on[2])) continue;
            final int level = seaLevel - 1 + e.raiseAt(on[2]);
            final int node = course.nodeCount - 1 - (int) Math.round(on[2] / STEP);
            WatershedPath.RiverNodeData data = course.getClosestNodeDataNear(x, z, node, 3);
            if (data.y != level) data = data.atLevel(level);
            final double chanW = HydrologyManager.waterRadiusAt(e, x, z);

            final int open = cut.modifies ? Math.min(cut.targetY, originalY) : originalY;
            final HydrologyManager.Vault v = HydrologyManager.vaultAt(course, data, chanW, ledge, x, z, originalY);
            cut.rock(data.distance - v.r, level, v.h);
            int top = open;
            if (v.mouth != null) {
                v.mouth.side = open;
                v.mouth.lipShare = HydrologyManager.MOUTH_LIP
                        / (HydrologyManager.MOUTH_LIP + LIP_WIDE * Math.max(0.0, chanW - LIP_FROM));
                if (open < originalY) {
                    top = HydrologyManager.portalLean(v.mouth, data, v.r, v.crown(course, data), originalY);
                    if (top > open) {
                        top = data.distance >= v.r ? open : Math.max(open, Math.min(top, browOver(v, course, data, originalY)));
                    }
                } else {
                    v.mouth.top = originalY;
                }
            }
            if (v.mouth == null && data.distance < v.r) top = Math.max(top, browOver(v, course, data, originalY));
            final int sunk = HydrologyManager.skylightLean(course, data, v.r, v.h, x, z, originalY);
            top = Math.min(top, sunk);
            if (data.distance >= v.r) {
                if (top < open) beside = Math.min(beside, top);
                continue;
            }
            final boolean wet = data.distance < chanW;
            int floor;
            if (wet) {
                final double t = data.distance / chanW;
                floor = Mth.floor(level - HydrologyManager.lowlandBowl(chanW) * (1.0 - t * t)
                        + floorNoise * Math.max(0.0, 1.0 - 2.0 * t));

                final double lip = e.lipFrom(on[2]);
                if (lip < HydrologyManager.STEP_SILL_RUN
                        && level - (seaLevel - 1) - e.raiseAt(on[2] + lip + 0.5) >= HydrologyManager.STEP_RAPID) floor = Math.max(floor, HydrologyManager.sillAt(level, lip));
                floor = Math.min(floor, level - 1);
            } else {
                floor = level + HydrologyManager.ledgeRise((data.distance - chanW) / (v.r - chanW));
            }
            int roof = HydrologyManager.vaultTop(course, data, v.mouth, v.r, v.h, v.mouth == null ? top : originalY,
                    x, z);
            if (v.mouth != null && v.mouth.thick < HydrologyManager.MOUTH_LIP) {
                thin = Math.min(thin, v.mouth.thick);
                top -= (int) Math.round(HydrologyManager.lipWear(v.mouth.thick));
            } else if (roof < top || sunk < originalY && originalY - sunk < HydrologyManager.TUNNEL_UNDER_CRUST) {
                roof = Math.min(roof, Math.max(top - HydrologyManager.TUNNEL_UNDER_CRUST,
                        level + HydrologyManager.TUNNEL_LEAST_CLEAR));
            }
            over = Math.min(over, top);
            if (vault == null) {
                vault = HydrologyManager.uncut(originalY, seaLevel);
                vault.modifies = true;
                vault.targetY = Integer.MAX_VALUE;
                vault.waterLevel = level;
                vault.cavernRoofY = Integer.MIN_VALUE;
            }
            if (wet && !vault.isMainRiverWater || wet == vault.isMainRiverWater && level < vault.waterLevel) {
                vault.waterLevel = level;
            }
            if (e.raised()) vault.raisedWater = vault.waterLevel;
            vault.isMainRiverWater |= wet;
            vault.fallLip |= wet && e.lipFrom(on[2]) < HydrologyManager.STEP_LIP;
            vault.targetY = Math.min(vault.targetY, floor);
            vault.cavernRoofY = Math.max(vault.cavernRoofY, roof);
            vault.skinLevel = Math.max(vault.skinLevel, level);
            vault.sealFloorY = Math.min(vault.sealFloorY, floor - 3);
            if (data.distance < vault.distanceFromCenter) {
                vault.distanceFromCenter = data.distance;
                vault.channelWidth = chanW;
                vault.waterRadius = chanW;
            }
            vault.waterEdge = Math.min(vault.waterEdge, data.distance - chanW);
            if (v.mouth != null) {
                vault.wayIn = Math.max(vault.wayIn, HydrologyManager.smooth01((WAY_IN_FAR - v.mouth.in) / (WAY_IN_FAR - WAY_IN_NEAR)));
            }
        }
        if (vault == null) {
            if (beside < (cut.modifies ? Math.min(cut.targetY, originalY) : originalY)) {
                return ground(cut, beside, originalY, seaLevel, false);
            }
            return cut;
        }

        if (cut.modifies && cut.isMainRiverWater) return cut;
        vault.raisedBank = vault.raisedWater != Integer.MIN_VALUE && !vault.isMainRiverWater;
        final int least = thin < HydrologyManager.MOUTH_LIP ? HydrologyManager.MOUTH_LIP_LEAST : HydrologyManager.TUNNEL_UNDER_CRUST;
        if (vault.targetY >= Math.min(over, originalY)) {
            return cut;
        }
        if (vault.cavernRoofY > Math.min(over, originalY) - least) {
            vault.cavernRoofY = HydrologyManager.skyY;
            vault.dressCut = !vault.isMainRiverWater;
            vault.gorgeSteep = !vault.isMainRiverWater;
            return vault;
        }
        if (over < originalY) {
            final boolean lip = thin < HydrologyManager.MOUTH_LIP;
            result = ground(cut, over, originalY, seaLevel, lip);
            if (lip) {
                result.dressCut = thin > HydrologyManager.MOUTH_LIP_BARE;
                vault.lipThick = thin;
            }
        } else {
            result = HydrologyManager.uncut(originalY, seaLevel);
        }
        vault.overGround = Math.min(over, originalY);
        vault.lowRoof = vault.cavernRoofY;
        vault.lowFloor = vault.targetY;
        result.low = vault;
        return result;
    }

    private static int browOver(HydrologyManager.Vault v, WatershedPath course, WatershedPath.RiverNodeData data, int originalY) {
        final double t = data.distance / v.r;
        return Math.min(originalY, (int) Math.floor(data.y + v.crown(course, data) * Math.sqrt(Math.max(0.0, 1.0 - t * t)) + BROW));
    }

    public static void entry(double[] xs, double[] zs, int[] ys, int[] tys, int[] ground, double[] widths) {
        if (!RiverGraphEdge.anyTunnel() || !comesUnder(xs[0], zs[0])) return;
        int most = 1;
        while (most < xs.length && comesUnder(xs[most], zs[most])) most++;
        most = Math.max(most, ENTRY_NODES);
        if (most >= xs.length) return;
        for (int k = 0; k < most; k++) {
            if (ground[k] - ys[k] < ENTRY_COVER) return;
        }
        for (int k = 0; k < most; k++) {
            tys[k] = Math.max(Math.max(tys[k], ground[k]), ys[k] + 1 + (int) Math.ceil(HydrologyManager.roofDepth(widths[k])));
        }
    }

    private static boolean comesUnder(double x, double z) {
        final double over = Config.MOUNTAIN_TUNNEL_LEDGE.get() + ENTRY_OVER;
        final double[] on = new double[3];
        for (RiverGraphEdge e : MainRivers.getNearbyRivers(x, z)) {
            if (e.tunnelCourse() == null) continue;
            final double reach = e.maxWaterRadius() + over;
            if (e.fractal().boxDistanceSq(x, z) >= reach * reach) continue;
            final double off = Math.sqrt(e.fractal().nearestPointAlong(x, z, on));
            if (off >= HydrologyManager.waterRadiusAt(e, x, z) + over || !e.tunnelAt(on[2])) continue;
            final float[] m = e.ownMouths();
            boolean clear = true;
            for (int k = 0; k < m.length && clear; k += 2) clear = Math.hypot(m[k] - x, m[k + 1] - z) >= ENTRY_CLEAR;
            if (clear) return true;
        }
        return false;
    }

    private static HydrologyManager.RiverCarving ground(HydrologyManager.RiverCarving cut, int top, int originalY, int seaLevel,
            boolean lip) {
        final HydrologyManager.RiverCarving c = HydrologyManager.uncut(originalY, seaLevel);
        c.targetY = top;
        c.modifies = true;
        c.sealFloorY = top - HydrologyManager.PORTAL_LEAN_SEAL;
        c.cavernRoofY = HydrologyManager.skyY;
        c.dressCut = true;
        c.gorgeWall = cut.gorgeWall;
        c.gorgeSteep = lip || cut.gorgeSteep;
        c.gorgeSeal = cut.gorgeSeal;
        c.waterLevel = Math.min(cut.waterLevel, top);
        c.raisedWater = cut.raisedWater;
        c.raisedBank = cut.raisedBank;
        c.raisedBankOut = cut.raisedBankOut;
        c.raisedBankGive = cut.raisedBankGive;
        c.raisedBankWater = cut.raisedBankWater;
        return c;
    }

    private static void labDump(List<RiverGraphEdge> rivers, double[][] xs, double[][] zs, double[][] ground, double[][] wide,
            boolean[][] roofed, int seaLevel) {
        final String file = System.getProperty("dynamicwaters.labLowTunnels");
        if (file == null) return;
        final StringBuilder sb = new StringBuilder();
        double km = 0.0;
        for (int i = 0; i < rivers.size(); i++) {
            final RiverGraphEdge e = rivers.get(i);
            km += e.fractal().length();
            final boolean[] r = roofed[i];
            for (int a = 0; a < r.length; a++) {
                if (!r[a]) continue;
                int b = a;
                double most = 0.0;
                while (b + 1 < r.length && r[b + 1]) b++;
                for (int k = a; k <= b; k++) most = Math.max(most, ground[i][k] - (seaLevel - 1) - e.raiseAt(k * STEP));
                final int mid = (a + b) / 2;
                sb.append("T ").append(Math.round((b - a + 1) * STEP)).append(' ').append(Math.round(wide[i][mid])).append(' ')
                        .append(e.raiseAt(a * STEP)).append(' ').append(e.raiseAt(b * STEP)).append(' ').append(Math.round(most))
                        .append(' ').append(Math.round(xs[i][a])).append(' ').append(Math.round(zs[i][a]))
                        .append(' ').append(Math.round(xs[i][mid])).append(' ').append(Math.round(zs[i][mid]))
                        .append(' ').append(Math.round(xs[i][b])).append(' ').append(Math.round(zs[i][b]))
                        .append(a == 0 ? " on" : " mouth").append(b == r.length - 1 ? " on" : " mouth").append('\n');
                a = b;
            }
        }
        sb.append("R ").append(rivers.size()).append(' ').append(Math.round(km)).append('\n');
        synchronized (LowlandTunnels.class) {
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of(file), sb.toString(), java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.APPEND);
            } catch (java.io.IOException ignored) {
            }
        }
    }
}
