package com.AdamNew.dynamicwaters;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public class WatershedPath {
    public static final double NODE_SPACING = com.AdamNew.dynamicwaters.terrain.BasinTile.NODE_SPACING;

    public static final double MAX_INFLUENCE = 70.0;

    private static final double BROOK_INFLUENCE = 40.0, BROOK_WIDTH = 2.0;

    public static final int SHEER_DROP = 3;
    public static final int CLIFF_DROP = 6;

    public static boolean isFall(int[] ys, int i) {
        final int rise = ys[i + 1] - ys[i];
        return rise >= CLIFF_DROP || (rise >= SHEER_DROP && i > 0 && ys[i] == ys[i - 1]);
    }

    public int gorgeFallAt(int node) {
        gorges();
        final int[] g = gorgeFalls;
        return node >= 0 && node < g.length ? g[node] : 0;
    }

    public int gorgeFaceAt(int node) {
        gorges();
        final int[] f = gorgeFaces;
        return node >= 0 && node < f.length ? f[node] : -1;
    }

    public int cutFallAt(int node) {
        gorges();
        final int[] g = cutFalls;
        return node >= 0 && node < g.length ? g[node] : 0;
    }

    public int cutFaceAt(int node) {
        gorges();
        final int[] f = cutFaces;
        return node >= 0 && node < f.length ? f[node] : -1;
    }

    private boolean wornBack(int i) {
        if (i + 1 >= segmentsTerrainY.length) return false;
        final int drop = segmentsTerrainY[i + 1] - segmentsTerrainY[i];
        return drop >= 0 && drop <= 1 && segmentsTerrainY[i] - segmentsY[i] <= WORN_OVER;
    }
    private static final int WORN_OVER = 3;

    private void gorges() {
        if (gorgeFaces != null) return;
        final int n = Math.min(validNodeCount, segmentsY.length);
        final int[] g = new int[Math.max(n, 1)], f = new int[Math.max(n, 1)];
        final int[] cg = new int[Math.max(n, 1)], cf = new int[Math.max(n, 1)];
        java.util.Arrays.fill(f, -1);
        java.util.Arrays.fill(cf, -1);
        final boolean tunnels = Config.MOUNTAIN_RIVER_TUNNELS.get();
        for (int i = n - 2; i >= 0; i--) {
            if (tunnels && HydrologyManager.roofedNode(this, i)) continue;
            final int rise = segmentsY[i + 1] - segmentsY[i];
            if (rise >= com.AdamNew.dynamicwaters.terrain.BasinTile.TALL_FALL_MIN) {
                g[i] = rise;
                f[i] = i;
            } else if (rise == 0 || g[i + 1] > 0 && !isFall(segmentsY, i) && (i == 0 && hitMainRiver || wornBack(i))) {
                g[i] = g[i + 1];
                f[i] = f[i + 1];
            }
            if (isFall(segmentsY, i)) {
                cg[i] = rise;
                cf[i] = i;
            } else if (rise == 0) {
                cg[i] = cg[i + 1];
                cf[i] = cf[i + 1];
            }
        }
        cutFalls = cg;
        cutFaces = cf;
        gorgeFalls = g;
        gorgeFaces = f;
    }

    public static final double FALL_FACE_T = 0.8;

    public static final double FALL_FACE_REACH = 3.0;

    private int nearFace(double x, double z, int lo, int hi, double reach, double[] side) {
        int best = -1;
        double bestSq = reach * reach;
        for (int f = Math.max(0, lo), end = Math.min(validNodeCount - 2, hi); f <= end; f++) {
            if (!isFall(segmentsY, f)) continue;
            final double dx = segmentsX[f + 1] - segmentsX[f], dz = segmentsZ[f + 1] - segmentsZ[f];
            final double len = Math.sqrt(dx * dx + dz * dz);
            if (len == 0.0) continue;
            final double ox = x - (segmentsX[f] + FALL_FACE_T * dx), oz = z - (segmentsZ[f] + FALL_FACE_T * dz);
            final double dSq = ox * ox + oz * oz;
            if (dSq >= bestSq) continue;
            bestSq = dSq;
            best = f;
            side[0] = (ox * dx + oz * dz) / len;
        }
        return best;
    }

    public RiverNodeData belowFace(double x, double z, double mx, double mz) {
        int k = -1;
        double kSq = Double.MAX_VALUE;
        for (int i = 0; i < validNodeCount; i++) {
            final double dx = segmentsX[i] - mx, dz = segmentsZ[i] - mz;
            final double dSq = dx * dx + dz * dz;
            if (dSq < kSq) {
                kSq = dSq;
                k = i;
            }
        }
        final int f = k - 1;
        if (f < 0 || f > validNodeCount - 2) return null;
        final boolean fall = isFall(segmentsY, f);
        final double t = fall ? FALL_FACE_T : 1.0;
        final double dx = segmentsX[f + 1] - segmentsX[f], dz = segmentsZ[f + 1] - segmentsZ[f];
        final double ox = x - (segmentsX[f] + t * dx), oz = z - (segmentsZ[f] + t * dz);
        if (ox * dx + oz * dz > 0.0) return null;
        final RiverNodeData own = getClosestNodeData(x, z);
        return fall && own.y > segmentsY[f] ? own.atLevel(segmentsY[f]) : own;
    }

    public static final double FALL_BANK_BLOCKS = 4.0;
    public static final double FALL_BANK_MAX = 10.0;

    public static double fallWing(int low, int high) {
        return Mth.clamp(high - low, FALL_BANK_BLOCKS, FALL_BANK_MAX);
    }

    public static int fallRamp(int low, int high, double below) {
        final double s = 1.0 - Mth.clamp(below / fallWing(low, high), 0.0, 1.0);
        return low + (int) Math.round((high - low) * s * s * (3.0 - 2.0 * s));
    }

    public static final double GORGE_RAMP_OUT = 8.0;

    public int gorgeRampAt(int face, double x, double z, double distance, double out, int ground) {
        final int n = Math.min(Math.min(validNodeCount, segmentsY.length), segmentsX.length);
        if (face < 0 || face + 1 >= n) return Integer.MIN_VALUE;
        final int low = segmentsY[face];
        final double wing = fallWing(low, segmentsY[face + 1]);
        if (ground <= low) return Integer.MIN_VALUE;

        double upSq = Double.MAX_VALUE;
        for (int i = face; i < n - 1; i++) {
            final double ax = i == face ? Mth.lerp(FALL_FACE_T, segmentsX[i], segmentsX[i + 1]) : segmentsX[i];
            final double az = i == face ? Mth.lerp(FALL_FACE_T, segmentsZ[i], segmentsZ[i + 1]) : segmentsZ[i];
            final double sx = segmentsX[i + 1] - ax, sz = segmentsZ[i + 1] - az;
            final double lenSq = sx * sx + sz * sz;
            final double t = lenSq > 0.0 ? Mth.clamp(((x - ax) * sx + (z - az) * sz) / lenSq, 0.0, 1.0) : 0.0;
            final double px = x - (ax + t * sx), pz = z - (az + t * sz);
            upSq = Math.min(upSq, px * px + pz * pz);
        }
        final double across = Math.sqrt(Math.max(0.0, upSq - distance * distance));
        final double nearer = Math.max(0.0, Math.sqrt(upSq) - distance);
        final double k = Mth.clamp(out / GORGE_RAMP_OUT, 0.0, 1.0);
        final double below = Mth.lerp(k * k * (3.0 - 2.0 * k), across, nearer);
        if (below >= wing) return Integer.MIN_VALUE;
        final double s = 1.0 - Mth.clamp(below / wing, 0.0, 1.0);
        return low + (int) Math.floor((ground - low) * s * s * (3.0 - 2.0 * s));
    }

    public int levelUpFrom(double along, double blocks) {
        final int n = Math.min(validNodeCount, segmentsY.length);
        if (n <= 1) return n == 1 ? segmentsY[0] : 0;
        final double a = Mth.clamp(along + blocks / NODE_SPACING, 0.0, n - 1.0);
        final int i = Math.min(n - 2, (int) Math.floor(a));
        final double t = a - i;
        if (isFall(segmentsY, i)) return t > FALL_FACE_T ? segmentsY[i + 1] : segmentsY[i];
        return (int) Math.round(segmentsY[i] + t * (segmentsY[i + 1] - segmentsY[i]));
    }

    public final double[] segmentsX;
    public final double[] segmentsZ;
    public final int[] segmentsY;
    public final int[] segmentsTerrainY;
    public final double[] segmentWidths;
    public boolean hitMainRiver;
    public int nodeCount;
    public int validNodeCount;
    public boolean intersectionsResolved = true;
    public final double minX, maxX, minZ, maxZ;
    private final double queryMargin, widest;

    private final double[] curvature;
    private final double[] slope;

    private final double[] widthForm;

    volatile HydrologyManager.Ravine ravine;

    volatile HydrologyManager.Ravine feeds;

    volatile double[] seaRun;

    volatile HydrologyManager.Ravine below;

    volatile byte gorgeEntry;

    volatile byte leftDry;

    volatile byte deltaFed;

    volatile byte mouthFall;

    volatile WatershedPath mouthInto;

    volatile int mouthIntoY = Integer.MIN_VALUE;

    volatile double[] isles;

    private volatile int[] gorgeFalls, gorgeFaces;

    private volatile int[] cutFalls, cutFaces;

    volatile int[] roofAway;

    public WatershedPath(int nodeCount, int validNodeCount, boolean hitMainRiver, double[] segmentsX,
            double[] segmentsZ, int[] segmentsY, int[] segmentsTerrainY, double[] segmentWidths) {
        this.nodeCount = nodeCount;
        this.validNodeCount = validNodeCount;
        this.hitMainRiver = hitMainRiver;
        this.segmentsX = segmentsX;
        this.segmentsZ = segmentsZ;
        this.segmentsY = segmentsY;
        this.segmentsTerrainY = segmentsTerrainY;
        this.segmentWidths = segmentWidths;

        double txMin = Double.MAX_VALUE, txMax = -Double.MAX_VALUE;
        double tzMin = Double.MAX_VALUE, tzMax = -Double.MAX_VALUE;
        double maxWidth = 0.0;
        for (int i = 0; i < nodeCount; i++) {
            if (segmentsX[i] < txMin) txMin = segmentsX[i];
            if (segmentsX[i] > txMax) txMax = segmentsX[i];
            if (segmentsZ[i] < tzMin) tzMin = segmentsZ[i];
            if (segmentsZ[i] > tzMax) tzMax = segmentsZ[i];
            if (segmentWidths[i] > maxWidth) maxWidth = segmentWidths[i];
        }
        this.minX = txMin;
        this.maxX = txMax;
        this.minZ = tzMin;
        this.maxZ = tzMax;
        this.widest = maxWidth;
        this.queryMargin = maxWidth + (maxWidth <= BROOK_WIDTH ? BROOK_INFLUENCE : MAX_INFLUENCE);

        this.curvature = new double[nodeCount];
        this.slope = new double[nodeCount];
        for (int j = 0; j < nodeCount; j++) {
            final int up = Math.min(nodeCount - 1, j + 2), dn = Math.max(0, j - 2);
            if (up == dn) continue;

            final double ax = segmentsX[j] - segmentsX[up], az = segmentsZ[j] - segmentsZ[up];
            final double bx = segmentsX[dn] - segmentsX[j], bz = segmentsZ[dn] - segmentsZ[j];
            final double la = Math.sqrt(ax * ax + az * az), lb = Math.sqrt(bx * bx + bz * bz);
            if (la > 1.0E-6 && lb > 1.0E-6) {
                curvature[j] = Math.atan2(ax * bz - az * bx, ax * bx + az * bz) / (0.5 * (la + lb));
            }
            if (la + lb > 1.0E-6) {
                slope[j] = Math.max(0, segmentsY[up] - segmentsY[dn]) / (la + lb);
            }
        }
        this.widthForm = com.AdamNew.dynamicwaters.terrain.ChannelForm.widthForm(segmentsX, segmentsZ, segmentsY,
                segmentsTerrainY, segmentWidths, Math.min(Math.min(validNodeCount, nodeCount), segmentWidths.length));
    }

    private double formAt(int i) {
        return widthForm.length == 0 ? 1.0 : widthForm[Mth.clamp(i, 0, widthForm.length - 1)];
    }

    public double influenceMinX() {
        return minX - queryMargin;
    }

    public double influenceMaxX() {
        return maxX + queryMargin;
    }

    public double influenceMinZ() {
        return minZ - queryMargin;
    }

    public double influenceMaxZ() {
        return maxZ + queryMargin;
    }

    private static final double BOX_MARGIN = 1.0E-3;

    public double widest() {
        return widest;
    }

    public double nodeBoxDistSq(double x, double z) {
        if (validNodeCount > nodeCount) return 0.0;
        final double ox = Math.max(Math.max(minX - BOX_MARGIN - x, x - maxX - BOX_MARGIN), 0.0);
        final double oz = Math.max(Math.max(minZ - BOX_MARGIN - z, z - maxZ - BOX_MARGIN), 0.0);
        return ox * ox + oz * oz;
    }

    public RiverNodeData getClosestNodeData(double x, double z) {
        if (x < minX - queryMargin || x > maxX + queryMargin || z < minZ - queryMargin || z > maxZ + queryMargin) {
            return new RiverNodeData(x, z, 0, 0, 0, Double.MAX_VALUE, Vec3.ZERO, 0);
        }
        if (validNodeCount <= 0) {
            return new RiverNodeData(x, z, 0, 0, 0, Double.MAX_VALUE, Vec3.ZERO, 0);
        }
        return closest(x, z, 0, validNodeCount - 1);
    }

    public RiverNodeData getClosestNodeDataNear(double x, double z, int node, int span) {
        if (validNodeCount <= 0) {
            return new RiverNodeData(x, z, 0, 0, 0, Double.MAX_VALUE, Vec3.ZERO, 0);
        }
        final int lo = Mth.clamp(node - span, 0, validNodeCount - 1);
        return closest(x, z, lo, Mth.clamp(node + span, lo, validNodeCount - 1));
    }

    private RiverNodeData closest(double x, double z, int lo, int hi) {
        final int searchCount = validNodeCount;

        double minDistSq = Double.MAX_VALUE;
        int bestIdx = lo;
        double bestT = 0.0, bestRawT = 0.0;
        boolean bestIsPoint = false;

        for (int i = lo; i < hi; i++) {
            final double sx = segmentsX[i], sz = segmentsZ[i];
            final double dx = segmentsX[i + 1] - sx, dz = segmentsZ[i + 1] - sz;
            final double len2 = dx * dx + dz * dz;
            double t = (len2 == 0) ? 0 : ((x - sx) * dx + (z - sz) * dz) / len2;
            final double rawT = t;
            if (t < 0) t = 0;
            else if (t > 1) t = 1;
            final double px = x - (sx + t * dx), pz = z - (sz + t * dz);
            final double dSq = px * px + pz * pz;
            if (dSq < minDistSq) {
                minDistSq = dSq;
                bestIdx = i;
                bestT = t;
                bestRawT = rawT;
            }
        }
        {
            final int last = hi;
            final double px = x - segmentsX[last], pz = z - segmentsZ[last];
            final double dSq = px * px + pz * pz;
            if (dSq < minDistSq) {
                minDistSq = dSq;
                bestIdx = last;
                bestIsPoint = true;
            }
        }

        double projY, projTerrainY, projWidth, projCurv, projSlope, projForm;

        double sideSign = 1.0;
        if (bestIsPoint || bestIdx >= searchCount - 1) {
            projY = segmentsY[bestIdx];
            projTerrainY = segmentsTerrainY[bestIdx];
            projWidth = segmentWidths[bestIdx];
            projCurv = curvature[bestIdx];
            projSlope = slope[bestIdx];
            projForm = formAt(bestIdx);
            if (bestIdx > 0) {
                final double fx = segmentsX[bestIdx - 1] - segmentsX[bestIdx];
                final double fz = segmentsZ[bestIdx - 1] - segmentsZ[bestIdx];
                sideSign = fx * (z - segmentsZ[bestIdx]) - fz * (x - segmentsX[bestIdx]) >= 0.0 ? 1.0 : -1.0;
            }
        } else {
            final int s = bestIdx;
            final double fx = segmentsX[s] - segmentsX[s + 1], fz = segmentsZ[s] - segmentsZ[s + 1];
            final double px = x - (segmentsX[s] - bestT * fx), pz = z - (segmentsZ[s] - bestT * fz);
            sideSign = fx * pz - fz * px >= 0.0 ? 1.0 : -1.0;
            projCurv = curvature[s] + bestT * (curvature[s + 1] - curvature[s]);
            projSlope = slope[s] + bestT * (slope[s + 1] - slope[s]);
            projForm = formAt(s) + bestT * (formAt(s + 1) - formAt(s));
            final int i = bestIdx;
            final double t = bestT;
            final int yDiff = segmentsY[i + 1] - segmentsY[i];
            if (isFall(segmentsY, i)) {
                if (t > FALL_FACE_T) {
                    projY = segmentsY[i + 1];
                    projTerrainY = segmentsTerrainY[i + 1];
                } else {
                    projY = segmentsY[i];
                    projTerrainY = segmentsTerrainY[i];
                }
            } else {
                projY = segmentsY[i] + t * yDiff;
                projTerrainY = segmentsTerrainY[i] + t * (segmentsTerrainY[i + 1] - segmentsTerrainY[i]);
            }
            projWidth = segmentWidths[i] + t * (segmentWidths[i + 1] - segmentWidths[i]);
        }

        {
            final double[] side = new double[1];
            final int f = nearFace(x, z, bestIdx - 2, bestIdx + 2, projWidth + FALL_FACE_REACH, side);
            if (f >= 0) {
                if (side[0] > 0.0) {
                    if (projY < segmentsY[f + 1]) {
                        projY = segmentsY[f + 1];
                        projTerrainY = segmentsTerrainY[f + 1];
                    }
                } else if (projY > segmentsY[f]) {
                    projY = segmentsY[f];
                    projTerrainY = segmentsTerrainY[f];
                }
            }
        }

        Vec3 flowDir;
        if (bestIdx > 0) {
            double fdx = segmentsX[bestIdx - 1] - segmentsX[bestIdx];
            double fdz = segmentsZ[bestIdx - 1] - segmentsZ[bestIdx];
            double flen = Math.sqrt(fdx * fdx + fdz * fdz);
            flowDir = flen > 0.01 ? new Vec3(fdx / flen, 0, fdz / flen) : Vec3.ZERO;
        } else if (searchCount > 1) {
            double fdx = segmentsX[0] - segmentsX[1];
            double fdz = segmentsZ[0] - segmentsZ[1];
            double flen = Math.sqrt(fdx * fdx + fdz * fdz);
            flowDir = flen > 0.01 ? new Vec3(fdx / flen, 0, fdz / flen) : Vec3.ZERO;
        } else {
            flowDir = Vec3.ZERO;
        }

        int bankFloor = Integer.MIN_VALUE;
        {
            final boolean onSegment = !bestIsPoint && bestIdx < searchCount - 1;
            final double along = (bestIdx + (onSegment ? bestT : 0.0)) * NODE_SPACING;
            final int span = (int) Math.ceil(FALL_BANK_MAX / NODE_SPACING) + 1;
            for (int f = bestIdx, fEnd = Math.min(searchCount - 2, bestIdx + span); f <= fEnd; f++) {
                if (!isFall(segmentsY, f)) continue;
                final double d = (f + FALL_FACE_T) * NODE_SPACING - along;
                if (d < 0.0) continue;
                if (d <= fallWing(segmentsY[f], segmentsY[f + 1])) bankFloor = fallRamp(segmentsY[f], segmentsY[f + 1], d) + 1;
                break;
            }
        }

        final boolean beyondEnd = lo == 0 && bestIdx == 0 && !bestIsPoint && bestRawT < 0.0
                || hi == validNodeCount - 1 && (bestIsPoint || bestIdx == hi - 1 && bestRawT > 1.0);
        final double dist = Math.sqrt(minDistSq);
        final double along = bestIdx + (bestIsPoint || bestIdx >= searchCount - 1 ? 0.0 : bestT);
        final RiverNodeData data = new RiverNodeData(
                segmentsX[bestIdx], segmentsZ[bestIdx], (int) Math.round(projY), (int) Math.round(projTerrainY),
                projWidth, dist, flowDir, bestIdx, dist * sideSign, projCurv, projSlope, bankFloor, beyondEnd,
                smoothedAlong(curvature, along, false), smoothedAlong(slope, along, true));
        data.along = along;
        data.widthForm = projForm;
        return data;
    }

    private static final double PACE_SMOOTH_NODES = 3.5;

    private double smoothedAlong(double[] values, double along, boolean skipFalls) {
        final int n = Math.min(values.length, validNodeCount);
        if (n <= 0) return 0.0;
        final int lo = Math.max(0, (int) Math.floor(along - PACE_SMOOTH_NODES));
        final int hi = Math.min(n - 1, (int) Math.ceil(along + PACE_SMOOTH_NODES));
        double sum = 0.0, weight = 0.0;
        for (int k = lo; k <= hi; k++) {
            if (skipFalls && (k + 1 < n && isFall(segmentsY, k) || k > 0 && isFall(segmentsY, k - 1))) continue;
            final double w = Math.max(0.0, 1.0 - Math.abs(k - along) / PACE_SMOOTH_NODES);
            sum += w * values[k];
            weight += w;
        }
        if (weight > 0.0) return sum / weight;
        return skipFalls ? 0.0 : values[Mth.clamp((int) Math.round(along), 0, n - 1)];
    }

    public static class RiverNodeData {
        public final double x, z;
        public final int y;
        public final int terrainY;
        public final double width;
        public final double distance;
        public final Vec3 flowDir;
        public final int nodeIndex;

        public final double lateral;

        public final double curvature;

        public final double slope;

        public final int bankFloor;

        public final boolean beyondEnd;

        public final double paceCurvature;
        public final double paceSlope;

        public double along;

        public double widthForm = Double.NaN;

        public RiverNodeData(double x, double z, int y, int terrainY, double width, double distance, Vec3 flowDir,
                int nodeIndex) {
            this(x, z, y, terrainY, width, distance, flowDir, nodeIndex, distance, 0.0, 0.0, Integer.MIN_VALUE, false);
        }

        public RiverNodeData(double x, double z, int y, int terrainY, double width, double distance, Vec3 flowDir,
                int nodeIndex, double lateral, double curvature, double slope, int bankFloor, boolean beyondEnd) {
            this(x, z, y, terrainY, width, distance, flowDir, nodeIndex, lateral, curvature, slope, bankFloor, beyondEnd,
                    curvature, slope);
        }

        public RiverNodeData(double x, double z, int y, int terrainY, double width, double distance, Vec3 flowDir,
                int nodeIndex, double lateral, double curvature, double slope, int bankFloor, boolean beyondEnd,
                double paceCurvature, double paceSlope) {
            this.paceCurvature = paceCurvature;
            this.paceSlope = paceSlope;
            this.along = nodeIndex;
            this.x = x;
            this.z = z;
            this.y = y;
            this.terrainY = terrainY;
            this.width = width;
            this.distance = distance;
            this.flowDir = flowDir;
            this.nodeIndex = nodeIndex;
            this.lateral = lateral;
            this.curvature = curvature;
            this.slope = slope;
            this.bankFloor = bankFloor;
            this.beyondEnd = beyondEnd;
        }

        public RiverNodeData atLevel(int y) {
            final RiverNodeData data = new RiverNodeData(x, z, y, terrainY, width, distance, flowDir, nodeIndex, lateral,
                    curvature, slope, bankFloor, beyondEnd, paceCurvature, paceSlope);
            data.along = along;
            data.widthForm = widthForm;
            return data;
        }
    }
}
