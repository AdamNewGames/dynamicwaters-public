/*
 * Adapted from TerraFirmaCraft (https://github.com/TerraFirmaCraft/TerraFirmaCraft),
 * specifically net.dries007.tfc.world.river.MidpointFractal.
 * Original work Copyright (c) TerraFirmaCraft team, licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Modified for Dynamic Waters by AdamNew, 2026-07-13.
 * As a Derivative Work under the EUPL, this file remains available under the
 * EUPL v1.2, or a licence listed as compatible in the EUPL's Appendix
 * (e.g. GPLv3, LGPLv3, MPL2), for as long as it carries this notice.
 */

package com.AdamNew.dynamicwaters.river;

import com.google.common.base.Preconditions;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

public class RiverPathFractal
{
    private static final double JITTER_MAX = 0.2f;
    private static final double JITTER_MIN = 0.05f;

    private static final int MAX_BISECTIONS = 10;
    private static final double[] ENCOMPASSING_RANGES = new double[MAX_BISECTIONS];

    static
    {
        // All values are to be interpreted as linear functions of the initial inf-norm (n)
        double sqrt2 = (double) Math.sqrt(2);
        double delta = 0, midpointDelta = 0, prevMidpoint, norm = 1;
        for (int i = 0; i < MAX_BISECTIONS; i++)
        {
            ENCOMPASSING_RANGES[i] = Math.max(delta, midpointDelta);

            // Calculate the new midpoint, then the maximum two deltas will contain the midpoint, and max(delta, oldMidpoint)
            prevMidpoint = midpointDelta;
            midpointDelta = 0.5f * (delta + midpointDelta) + sqrt2 * JITTER_MAX * norm;
            delta = Math.max(prevMidpoint, delta);

            // Worst case reduction in the norm
            norm *= 0.5f + JITTER_MAX;
        }
    }

    /**
     * Performs {@code bisections} iterations of the line-bisection fractal algorithm.
     * The segments, both provided and returned, are a sequence of (x0, y0, x1, y1, ... xN, yN)
     */
    private static double[] bisect(RandomSource random, int bisections, double[] segments)
    {
        for (int i = 0; i < bisections; i++)
        {
            double[] splitSegments = new double[(segments.length << 1) - 2];

            // First point
            splitSegments[0] = segments[0];
            splitSegments[1] = segments[1];

            int splitIndex = 2;
            for (int index = 0; index < segments.length - 2; index += 2)
            {
                // Bisect the segment from [source, source + 1]
                // The first source should already be in the array, we need to set the bisection point and the drain

                double sourceX = segments[index];
                double sourceY = segments[index + 1];
                double drainX = segments[index + 2];
                double drainY = segments[index + 3];

                double norm = RiverMathUtils.normInf(sourceX - drainX, sourceY - drainY);

                // Bisect at the midpoint, plus some variance scaled by the inf-norm of the line segment
                double bisectX = randomJitter(random) * norm + (sourceX + drainX) * 0.5f;
                double bisectY = randomJitter(random) * norm + (sourceY + drainY) * 0.5f;

                // Copy the new split segments
                splitSegments[splitIndex] = bisectX;
                splitSegments[splitIndex + 1] = bisectY;
                splitSegments[splitIndex + 2] = drainX;
                splitSegments[splitIndex + 3] = drainY;

                splitIndex += 4;
            }

            segments = splitSegments;
        }
        return segments;
    }

    /** Return a value x in [-JITTER_MAX, JITTER_MAX] s.t. |x| > JITTER_MIN */
    private static double randomJitter(RandomSource random)
    {
        final double value = 2f * random.nextDouble() - 1; // In [0, 1]
        return (JITTER_MAX - JITTER_MIN) * value + (value < 0 ? -JITTER_MIN : JITTER_MIN);
    }

    public final double[] segments;
    private final double norm;
    /** The box around the path's points, so a column far from it is turned away without a look at them. */
    private final double minX, maxX, minY, maxY;

    // Client-side constructor for networking
    public RiverPathFractal(double[] segments, double norm) {
        this.segments = segments;
        this.norm = norm;
        double x0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y0 = Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (int i = 0; i < segments.length; i += 2) {
            x0 = Math.min(x0, segments[i]);
            x1 = Math.max(x1, segments[i]);
            y0 = Math.min(y0, segments[i + 1]);
            y1 = Math.max(y1, segments[i + 1]);
        }
        this.minX = x0;
        this.maxX = x1;
        this.minY = y0;
        this.maxY = y1;
        final int count = segments.length / 2 - 1;
        final int groups = Math.max(0, (count + GROUP - 1) / GROUP);
        this.groupBoxes = new double[groups * 4];
        for (int g = 0; g < groups; g++) {
            final int from = 2 * g * GROUP, to = Math.min(from + 2 * GROUP, segments.length - 2);
            double gx0 = Double.MAX_VALUE, gx1 = -Double.MAX_VALUE, gy0 = Double.MAX_VALUE, gy1 = -Double.MAX_VALUE;
            for (int i = from; i <= to; i += 2) {
                gx0 = Math.min(gx0, segments[i]);
                gx1 = Math.max(gx1, segments[i]);
                gy0 = Math.min(gy0, segments[i + 1]);
                gy1 = Math.max(gy1, segments[i + 1]);
            }
            groupBoxes[4 * g] = gx0;
            groupBoxes[4 * g + 1] = gx1;
            groupBoxes[4 * g + 2] = gy0;
            groupBoxes[4 * g + 3] = gy1;
        }
    }

    /**
     * The segments in runs of GROUP, each run's box (min x, max x, min y, max y) - for the nearest segment to a point: a
     * run whose box lies further off than the nearest found so far holds none nearer, and is passed over unread. The
     * answer is the same as reading every segment, to the bit: see farther.
     */
    private static final int GROUP = 8;
    private final double[] groupBoxes;

    /**
     * Whether no segment of run {@code g} can come nearer (x, y) than {@code min}, a squared distance: its box lies
     * further off - by a millionth of a block more, so rounding in either reckoning cannot make it so.
     */
    private boolean farther(int g, double x, double y, double min)
    {
        final double[] b = groupBoxes;
        final double dx = x < b[4 * g] ? b[4 * g] - x : (x > b[4 * g + 1] ? x - b[4 * g + 1] : 0.0);
        final double dy = y < b[4 * g + 2] ? b[4 * g + 2] - y : (y > b[4 * g + 3] ? y - b[4 * g + 3] : 0.0);
        final double lim = Math.sqrt(min) + 1.0E-6;
        return dx * dx + dy * dy > lim * lim;
    }

    /**
     * A path through the given points (x0, y0, x1, y1, ...), source first - a river's shaped
     * course, see RiverShaper. Its norm is how far the points stray from the straight line between
     * its ends.
     */
    public static RiverPathFractal ofPoints(double[] segments) {
        final int n = segments.length;
        double norm = 0.0;
        for (int i = 0; i < n; i += 2) {
            norm = Math.max(norm, Math.sqrt(RiverMathUtils.distancePointToLineSq(segments[0], segments[1],
                    segments[n - 2], segments[n - 1], segments[i], segments[i + 1])));
        }
        return new RiverPathFractal(segments, norm + 1.0);
    }

    public double getNorm() {
        return norm;
    }

    public RiverPathFractal(RandomSource random, int bisections, double sourceX, double sourceY, double drainX, double drainY)
    {
        this(bisect(checkBisections(random, bisections), bisections, new double[] {sourceX, sourceY, drainX, drainY}),
                ENCOMPASSING_RANGES[bisections] * RiverMathUtils.normInf(sourceX - drainX, sourceY - drainY));
    }

    private static RandomSource checkBisections(RandomSource random, int bisections)
    {
        Preconditions.checkArgument(bisections >= 0 && bisections < MAX_BISECTIONS, "Bisections must be within [0, MAX_BISECTIONS)");
        return random;
    }

    /**
     * The segments of the course no further than {@code limit} from (x, y): their starting indices into
     * {@link #segments} (two to a point), in order, written to {@code out} - which must hold one for every segment -
     * and how many. A run of segments whose box lies further off is passed over unread.
     */
    public int segmentsWithin(double x, double y, double limit, int[] out)
    {
        final double limitSq = limit * limit;
        final double[] b = groupBoxes;
        final int last = segments.length - 2;
        int m = 0;
        for (int g = 0, from = 0; from < last; g++, from += 2 * GROUP)
        {
            final double dx = x < b[4 * g] ? b[4 * g] - x : (x > b[4 * g + 1] ? x - b[4 * g + 1] : 0.0);
            final double dy = y < b[4 * g + 2] ? b[4 * g + 2] - y : (y > b[4 * g + 3] ? y - b[4 * g + 3] : 0.0);
            if (dx * dx + dy * dy > limitSq) continue;
            final int to = Math.min(from + 2 * GROUP, last);
            for (int i = from; i < to; i += 2)
            {
                if (RiverMathUtils.distancePointToLineSq(segments[i], segments[i + 1], segments[i + 2], segments[i + 3], x, y) <= limitSq)
                {
                    out[m++] = i;
                }
            }
        }
        return m;
    }

    /**
     * The box round what nearestPointIn takes of the course from {@code from} to {@code to} blocks down it:
     * {@code out[at .. at + 3]} is its least and greatest x and its least and greatest y.
     */
    public void boxIn(double from, double to, double[] out, int at)
    {
        final double[] w = walked();
        final int lastSeg = w.length - 2;
        double x0 = segments[0], x1 = x0, y0 = segments[1], y1 = y0;
        if (lastSeg >= 0)
        {
            final int k0 = stretchStart(w, from, lastSeg), k1 = stretchEnd(w, to, k0, lastSeg);
            x0 = y0 = Double.MAX_VALUE;
            x1 = y1 = -Double.MAX_VALUE;
            for (int k = k0; k <= k1; k++)
            {
                final double len = w[k + 1] - w[k];
                final double dx = segments[2 * k + 2] - segments[2 * k], dy = segments[2 * k + 3] - segments[2 * k + 1];
                for (int end = 0; end < 2; end++)
                {
                    final double t = end == 0 ? len > 0.0 ? Math.max(0.0, (from - w[k]) / len) : 0.0
                        : len > 0.0 ? Math.min(1.0, (to - w[k]) / len) : 1.0;
                    final double px = segments[2 * k] + t * dx, py = segments[2 * k + 1] + t * dy;
                    x0 = Math.min(x0, px);
                    x1 = Math.max(x1, px);
                    y0 = Math.min(y0, py);
                    y1 = Math.max(y1, py);
                }
            }
        }
        out[at] = x0;
        out[at + 1] = x1;
        out[at + 2] = y0;
        out[at + 3] = y1;
    }

    /** The segment {@code from} blocks down the course lies on. */
    private static int stretchStart(double[] walked, double from, int lastSeg)
    {
        int lo = 0, hi = lastSeg;
        while (lo < hi)
        {
            final int mid = (lo + hi + 1) >>> 1;
            if (walked[mid] <= from) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    /** The segment a stretch that begins on segment {@code first} ends on, {@code to} blocks down the course. */
    private static int stretchEnd(double[] walked, double to, int first, int lastSeg)
    {
        int lo = first, hi = lastSeg;
        while (lo < hi)
        {
            final int mid = (lo + hi + 1) >>> 1;
            if (walked[mid] < to) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    /** The distance from the box [x0, x1] x [y0, y1] to the box around the path's points; 0 where they meet. */
    public double boxGap(double x0, double x1, double y0, double y1)
    {
        final double gx = Math.max(0.0, Math.max(minX - x1, x0 - maxX));
        final double gy = Math.max(0.0, Math.max(minY - y1, y0 - maxY));
        return Math.sqrt(gx * gx + gy * gy);
    }

    /** Square of the distance from (x, y) to the box around the path's points; 0 inside it. */
    public double boxDistanceSq(double x, double y)
    {
        final double dx = x < minX ? minX - x : (x > maxX ? x - maxX : 0.0);
        final double dy = y < minY ? minY - y : (y > maxY ? y - maxY : 0.0);
        return dx * dx + dy * dy;
    }

    /**
     * Checks if a given point (x, y) comes within a minimum {@code distance} of the bounding box of the fractal, using a heuristic to estimate
     * if this is remotely possible. This is an overestimation vs {@link #intersect(double, double, double)}, and is much faster to compute.
     */
    public boolean maybeIntersect(double x, double y, double distance)
    {
        final double d = RiverMathUtils.distancePointToLineSq(segments[0], segments[1], segments[segments.length - 2], segments[segments.length - 1], x, y);
        final double t = distance + norm;
        return d <= t * t;
    }

    /**
     * @return {@code true} the provided point (x, y) comes within a minimum {@code distance} of the fractal.
     */
    public boolean intersect(double x, double y, double distance)
    {
        return maybeIntersect(x, y, distance) && intersectIndex(x, y, distance * distance) != -1;
    }

    /**
     * @return The square distance to the nearest river segment.
     */
    public double intersectDistance(double x, double y)
    {
        double min = Double.MAX_VALUE;
        final int last = segments.length - 2;
        for (int g = 0, from = 0; from < last; g++, from += 2 * GROUP)
        {
            if (farther(g, x, y, min)) continue;
            final int to = Math.min(from + 2 * GROUP, last);
            for (int i = from; i < to; i += 2)
            {
                double d = RiverMathUtils.distancePointToLineSq(segments[i], segments[i + 1], segments[i + 2], segments[i + 3], x, y);
                if (d < min)
                {
                    min = d;
                }
            }
        }
        return min;
    }

    /**
     * {@link #intersectDistance}, and the nearest point of the river itself written to
     * {@code out} as (x, y) - the foot of the perpendicular on the nearest segment.
     */
    public double nearestPoint(double x, double y, double[] out)
    {
        double min = Double.MAX_VALUE;
        int minIndex = -1;
        final int last = segments.length - 2;
        for (int g = 0, from = 0; from < last; g++, from += 2 * GROUP)
        {
            if (farther(g, x, y, min)) continue;
            final int to = Math.min(from + 2 * GROUP, last);
            for (int i = from; i < to; i += 2)
            {
                double d = RiverMathUtils.distancePointToLineSq(segments[i], segments[i + 1], segments[i + 2], segments[i + 3], x, y);
                if (d < min)
                {
                    min = d;
                    minIndex = i;
                }
            }
        }
        if (minIndex >= 0)
        {
            final double ax = segments[minIndex], ay = segments[minIndex + 1];
            final double dx = segments[minIndex + 2] - ax, dy = segments[minIndex + 3] - ay;
            final double lenSq = dx * dx + dy * dy;
            final double t = lenSq > 0 ? Math.max(0.0, Math.min(1.0, ((x - ax) * dx + (y - ay) * dy) / lenSq)) : 0.0;
            out[0] = ax + t * dx;
            out[1] = ay + t * dy;
        }
        return min;
    }

    /** Each point's distance down the course from its first, in blocks: see walked. Built on first use. */
    private volatile double[] walked;

    /** See walked: the distance down the course of each of its points, and the course's length last. */
    public double[] walked()
    {
        double[] w = walked;
        if (w != null) return w;
        w = new double[segments.length / 2];
        for (int i = 2, k = 1; i < segments.length; i += 2, k++)
        {
            final double dx = segments[i] - segments[i - 2], dy = segments[i + 1] - segments[i - 1];
            w[k] = w[k - 1] + Math.sqrt(dx * dx + dy * dy);
        }
        walked = w;
        return w;
    }

    /** The course's length, in blocks. */
    public double length()
    {
        final double[] w = walked();
        return w[w.length - 1];
    }

    /**
     * {@link #nearestPoint}, and how far down the course that point lies: {@code out} is its (x, y) and its distance from
     * the course's first point, in blocks. The same nearest segment as nearestPoint finds, so the same point. Behind the
     * course's first point - off its first segment's start - the distance is less than 0, by how far behind; past its
     * last, more than its length.
     */
    public double nearestPointAlong(double x, double y, double[] out)
    {
        double min = Double.MAX_VALUE;
        int minIndex = -1;
        final int last = segments.length - 2;
        for (int g = 0, from = 0; from < last; g++, from += 2 * GROUP)
        {
            if (farther(g, x, y, min)) continue;
            final int to = Math.min(from + 2 * GROUP, last);
            for (int i = from; i < to; i += 2)
            {
                double d = RiverMathUtils.distancePointToLineSq(segments[i], segments[i + 1], segments[i + 2], segments[i + 3], x, y);
                if (d < min)
                {
                    min = d;
                    minIndex = i;
                }
            }
        }
        if (minIndex >= 0)
        {
            final double ax = segments[minIndex], ay = segments[minIndex + 1];
            final double dx = segments[minIndex + 2] - ax, dy = segments[minIndex + 3] - ay;
            final double lenSq = dx * dx + dy * dy;
            final double raw = lenSq > 0 ? ((x - ax) * dx + (y - ay) * dy) / lenSq : 0.0;
            final double t = Math.max(0.0, Math.min(1.0, raw));
            out[0] = ax + t * dx;
            out[1] = ay + t * dy;
            final boolean first = minIndex == 0, lastOne = minIndex == last - 2;
            final double along = first && raw < 0.0 || lastOne && raw > 1.0 ? raw : t;
            out[2] = walked()[minIndex / 2] + along * Math.sqrt(lenSq);
        }
        return min;
    }

    /**
     * {@link #nearestPoint} over the stretch of the course from {@code from} to {@code to} blocks down it alone, the ends
     * of the stretch its ends: {@code out} is the nearest point's (x, y) and its distance down the course, within the
     * stretch. Returns the square of the distance to it.
     */
    public double nearestPointIn(double x, double y, double from, double to, double[] out)
    {
        return nearestPointIn(x, y, from, to, Double.MAX_VALUE, out);
    }

    /**
     * As {@link #nearestPointIn(double, double, double, double, double[])}, for a caller that has no use for a point
     * {@code limitSq} off or further, a squared distance: where the stretch comes no nearer, {@code limitSq} or more is
     * returned and {@code out} is left as it was. Its runs of segments further off than that are passed over unread.
     */
    public double nearestPointIn(double x, double y, double from, double to, double limitSq, double[] out)
    {
        final double[] w = walked();
        final int lastSeg = w.length - 2;
        if (lastSeg < 0)
        {
            out[0] = segments[0];
            out[1] = segments[1];
            out[2] = 0.0;
            return (x - out[0]) * (x - out[0]) + (y - out[1]) * (y - out[1]);
        }
        // The segments the stretch covers: k0, on which it begins, to k1, on which it ends.
        final int k0 = stretchStart(w, from, lastSeg), k1 = stretchEnd(w, to, k0, lastSeg);
        double min = limitSq;
        int minK = -1;
        for (int g = k0 / GROUP; g * GROUP <= k1; g++)
        {
            if (farther(g, x, y, min)) continue;
            final int end = Math.min(g * GROUP + GROUP - 1, k1);
            for (int k = Math.max(g * GROUP, k0); k <= end; k++)
            {
                final double len = w[k + 1] - w[k];
                final double t0 = len > 0.0 ? Math.max(0.0, (from - w[k]) / len) : 0.0;
                final double t1 = len > 0.0 ? Math.min(1.0, (to - w[k]) / len) : 1.0;
                final double ax = segments[2 * k], ay = segments[2 * k + 1];
                final double dx = segments[2 * k + 2] - ax, dy = segments[2 * k + 3] - ay;
                final double d = RiverMathUtils.distancePointToLineSq(ax + t0 * dx, ay + t0 * dy, ax + t1 * dx, ay + t1 * dy,
                        x, y);
                if (d < min)
                {
                    min = d;
                    minK = k;
                }
            }
        }
        if (minK >= 0)
        {
            final double len = w[minK + 1] - w[minK];
            final double t0 = len > 0.0 ? Math.max(0.0, (from - w[minK]) / len) : 0.0;
            final double t1 = len > 0.0 ? Math.min(1.0, (to - w[minK]) / len) : 1.0;
            final double ax = segments[2 * minK], ay = segments[2 * minK + 1];
            final double dx = segments[2 * minK + 2] - ax, dy = segments[2 * minK + 3] - ay;
            final double lenSq = dx * dx + dy * dy;
            final double t = lenSq > 0.0 ? Mth.clamp(((x - ax) * dx + (y - ay) * dy) / lenSq, t0, t1) : t0;
            out[0] = ax + t * dx;
            out[1] = ay + t * dy;
            out[2] = w[minK] + t * len;
        }
        return min;
    }

    /** The point {@code along} blocks down the course (clamped to it), into {@code out} as (x, y, unit dx, unit dy). */
    public void pointAt(double along, double[] out)
    {
        final double[] w = walked();
        final int n = w.length;
        if (n < 2)
        {
            out[0] = segments[0];
            out[1] = segments[1];
            out[2] = 1.0;
            out[3] = 0.0;
            return;
        }
        int lo = 0, hi = n - 1;
        while (hi - lo > 1)
        {
            final int mid = (lo + hi) >>> 1;
            if (w[mid] <= along) lo = mid;
            else hi = mid;
        }
        final double ax = segments[2 * lo], ay = segments[2 * lo + 1];
        final double dx = segments[2 * hi] - ax, dy = segments[2 * hi + 1] - ay;
        final double len = w[hi] - w[lo];
        final double t = len > 0.0 ? Math.max(0.0, Math.min(1.0, (along - w[lo]) / len)) : 0.0;
        out[0] = ax + t * dx;
        out[1] = ay + t * dy;
        final double l = Math.sqrt(dx * dx + dy * dy);
        out[2] = l > 0.0 ? dx / l : 1.0;
        out[3] = l > 0.0 ? dy / l : 0.0;
    }

    /** How many segments either side of a point of the course its bend is measured over - see nearestBend. */
    private static final int BEND_SPAN = 3;

    /**
     * {@link #nearestPoint}, and how the river bends there: {@code out} is the point's (x, y), then the bend, per
     * block, as a vector toward the inside of the bend. The bend at each point of the course is the turn of the
     * river's heading from BEND_SPAN segments before it to as many after, over the way between them; between two
     * points it is eased from one to the other, so it changes smoothly along the river. (Measured on the nearest
     * segment alone it stepped from one segment to the next: the current changed speed in bands across the river.)
     * (0, 0) on a straight stretch.
     */
    public double nearestBend(double x, double y, double[] out)
    {
        double min = Double.MAX_VALUE;
        int at = -1;
        for (int i = 0; i < segments.length - 2; i += 2)
        {
            final double d = RiverMathUtils.distancePointToLineSq(segments[i], segments[i + 1], segments[i + 2], segments[i + 3], x, y);
            if (d < min)
            {
                min = d;
                at = i;
            }
        }
        out[2] = 0.0;
        out[3] = 0.0;
        if (at < 0) return min;
        final double ax = segments[at], ay = segments[at + 1];
        final double dx = segments[at + 2] - ax, dy = segments[at + 3] - ay;
        final double lenSq = dx * dx + dy * dy;
        final double t = lenSq > 0 ? Math.max(0.0, Math.min(1.0, ((x - ax) * dx + (y - ay) * dy) / lenSq)) : 0.0;
        out[0] = ax + t * dx;
        out[1] = ay + t * dy;
        final double[] from = new double[2], to = new double[2];
        bendAtPoint(at, from);
        bendAtPoint(at + 2, to);
        out[2] = from[0] + t * (to[0] - from[0]);
        out[3] = from[1] + t * (to[1] - from[1]);
        return min;
    }

    /** See nearestBend: the bend at the course's point {@code j} (an index of its x), into {@code out}. */
    private void bendAtPoint(int j, double[] out)
    {
        out[0] = 0.0;
        out[1] = 0.0;
        final int last = segments.length - 2;
        final int b0 = Math.max(0, j - 2 * BEND_SPAN), a1 = Math.min(last, j + 2 * BEND_SPAN);
        if (b0 >= j || a1 <= j) return;
        final double bx = segments[j] - segments[b0], by = segments[j + 1] - segments[b0 + 1];
        final double ax = segments[a1] - segments[j], ay = segments[a1 + 1] - segments[j + 1];
        final double bl = Math.sqrt(bx * bx + by * by), al = Math.sqrt(ax * ax + ay * ay);
        final double way = 0.5 * (bl + al);
        if (bl < 1.0E-6 || al < 1.0E-6 || way < 1.0) return;
        out[0] = (ax / al - bx / bl) / way;
        out[1] = (ay / al - by / bl) / way;
    }

    /**
     * {@link #nearestPoint}, and how that point lies along the river: {@code out} is its (x, y), the
     * unit direction of the river there, how far down the river it is and how long the river is,
     * both in blocks.
     */
    public double nearestAlong(double x, double y, double[] out)
    {
        double min = Double.MAX_VALUE, walked = 0.0, along = 0.0;
        for (int i = 0; i < segments.length - 2; i += 2)
        {
            final double ax = segments[i], ay = segments[i + 1];
            final double dx = segments[i + 2] - ax, dy = segments[i + 3] - ay;
            final double len = Math.sqrt(dx * dx + dy * dy);
            final double d = RiverMathUtils.distancePointToLineSq(ax, ay, segments[i + 2], segments[i + 3], x, y);
            if (d < min && len > 0.0)
            {
                min = d;
                final double t = Math.max(0.0, Math.min(1.0, ((x - ax) * dx + (y - ay) * dy) / (len * len)));
                out[0] = ax + t * dx;
                out[1] = ay + t * dy;
                out[2] = dx / len;
                out[3] = dy / len;
                along = walked + t * len;
            }
            walked += len;
        }
        out[4] = along;
        out[5] = walked;
        return min;
    }

    /**
     * @return The best approximation of the flow near a point to this edge. Note that this will not return {@code RiverFlow.NONE}
     * if a suitable flow cannot be found, rather, it needs to be pre-tested that this edge is the nearest edge to the target point.
     */
    public RiverFlow calculateFlow(double x, double y)
    {
        if (segments.length < 4)
        {
            return RiverFlow.NONE;
        }
        double min = Double.MAX_VALUE;
        int minIndex = -1;
        for (int i = 0; i < segments.length - 2; i += 2)
        {
            double d = RiverMathUtils.distancePointToLineSq(segments[i], segments[i + 1], segments[i + 2], segments[i + 3], x, y);
            if (d < min)
            {
                min = d;
                minIndex = i;
            }
        }
        if (minIndex == -1)
        {
            return RiverFlow.NONE;
        }
        final double sourceX = segments[minIndex], sourceY = segments[minIndex + 1], drainX = segments[minIndex + 2], drainY = segments[minIndex + 3];
        final double angle = Mth.atan2(-(drainY - sourceY), drainX - sourceX);
        return RiverFlow.fromAngle(angle);
    }

    public net.minecraft.world.phys.Vec3 calculateContinuousFlow(double x, double y)
    {
        if (segments.length < 4)
        {
            return net.minecraft.world.phys.Vec3.ZERO;
        }
        double min = Double.MAX_VALUE;
        int minIndex = -1;
        for (int i = 0; i < segments.length - 2; i += 2)
        {
            double d = RiverMathUtils.distancePointToLineSq(segments[i], segments[i + 1], segments[i + 2], segments[i + 3], x, y);
            if (d < min)
            {
                min = d;
                minIndex = i;
            }
        }
        if (minIndex == -1)
        {
            return net.minecraft.world.phys.Vec3.ZERO;
        }

        final double sourceX = segments[minIndex], sourceY = segments[minIndex + 1], drainX = segments[minIndex + 2], drainY = segments[minIndex + 3];
        
        // Calculate projection factor t along the nearest segment
        double dx = drainX - sourceX;
        double dy = drainY - sourceY;
        double lenSq = dx * dx + dy * dy;
        double t = 0.5;
        if (lenSq > 0)
        {
            t = ((x - sourceX) * dx + (y - sourceY) * dy) / lenSq;
            t = Math.max(0.0, Math.min(1.0, t));
        }

        double angle;
        // Interpolate at transition areas to smooth the turns
        if (t < 0.25 && minIndex >= 2)
        {
            double prevAngle = Mth.atan2(-(segments[minIndex + 1] - segments[minIndex - 1]), segments[minIndex] - segments[minIndex - 2]);
            double currAngle = Mth.atan2(-dy, dx);
            double wPrev = 0.5 - 2.0 * t;
            double wCurr = 0.5 + 2.0 * t;
            double vx = wPrev * Mth.cos((float) prevAngle) + wCurr * Mth.cos((float) currAngle);
            double vy = wPrev * Mth.sin((float) prevAngle) + wCurr * Mth.sin((float) currAngle);
            angle = Mth.atan2(vy, vx);
        }
        else if (t > 0.75 && minIndex < segments.length - 4)
        {
            double currAngle = Mth.atan2(-dy, dx);
            double nextAngle = Mth.atan2(-(segments[minIndex + 5] - segments[minIndex + 3]), segments[minIndex + 4] - segments[minIndex + 2]);
            double u = t - 0.75;
            double wCurr = 1.0 - 2.0 * u;
            double wNext = 2.0 * u;
            double vx = wCurr * Mth.cos((float) currAngle) + wNext * Mth.cos((float) nextAngle);
            double vy = wCurr * Mth.sin((float) currAngle) + wNext * Mth.sin((float) nextAngle);
            angle = Mth.atan2(vy, vx);
        }
        else
        {
            angle = Mth.atan2(-dy, dx);
        }

        return new net.minecraft.world.phys.Vec3(Mth.cos((float) angle), 0.0, -Mth.sin((float) angle));
    }

    private int intersectIndex(double x, double y, double distSq)
    {
        for (int i = 0; i < segments.length - 2; i += 2)
        {
            double d = RiverMathUtils.distancePointToLineSq(segments[i], segments[i + 1], segments[i + 2], segments[i + 3], x, y);
            if (d < distSq)
            {
                return i;
            }
        }
        return -1;
    }
}
