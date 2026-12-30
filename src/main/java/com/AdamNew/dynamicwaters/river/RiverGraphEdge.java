/*
 * Adapted from TerraFirmaCraft (https://github.com/TerraFirmaCraft/TerraFirmaCraft),
 * specifically net.dries007.tfc.world.region.RiverEdge.
 * Original work Copyright (c) TerraFirmaCraft team, licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Modified for Dynamic Waters by AdamNew, 2026-07-13.
 * As a Derivative Work under the EUPL, this file remains available under the
 * EUPL v1.2, or a licence listed as compatible in the EUPL's Appendix
 * (e.g. GPLv3, LGPLv3, MPL2), for as long as it carries this notice.
 *
 * DIFFERENCES FROM UPSTREAM:
 *  - TFC works in an abstract "grid" coordinate space (1 grid unit = several
 *    blocks, see their Units.java) because TFC generates continents/oceans
 *    itself and needs a coarse space to do that cheaply. Dynamic Waters does
 *    not generate terrain, it overlays an existing world, so this version
 *    works directly in block coordinates - there is no grid<->block
 *    conversion layer.
 *  - The partition bounding box (reach) is sized off
 *    RiverNetworkBuilder.RIVER_STEP_LENGTH instead of AddRiversAndLakes.RIVER_LENGTH.
 *  - widthSq(x, z) fixes a small upstream bug where the interpolation call
 *    passes drain().y() twice instead of drain().x(), drain().y(), and grows
 *    an edge by at most one WIDTH_STEP toward its drain's width (drainWidth).
 */

package com.AdamNew.dynamicwaters.river;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

/**
 * Wraps a single {@link RiverInstance.Edge} (one segment of the macro-graph) with everything the rest of the pipeline
 * needs but the raw graph builder doesn't know about: its course (a {@link RiverPathFractal} at first, then the
 * smooth meandering curve {@link RiverShaper} lays through the whole river), the interpolated channel width, and the
 * link to whichever edge is immediately downstream of it.
 * <p>
 * One of these is created per {@link RiverInstance.Edge} once, right after {@link RiverInstance.MultiParallelBuilder#build} runs
 * for a region (see {@link RiverNetworkBuilder}), and is then immutable except for the width/link fields, which
 * {@link RiverNetworkBuilder} fills in during its downstream annotation pass.
 */
public final class RiverGraphEdge
{
    /**
     * Narrowest a headwater stream will render, and widest a main river - a measure, not blocks:
     * the water's radius is HydrologyManager.normalRiverWaterRadius of it, 12.8 to 26 blocks, a
     * river 26 to 52 across. (They were 6 and 14, 18 to 38 across: thin for a lowland river; then
     * 12 and 28, 33 to 72 across: too thick.) Everything that asks how wide a lowland river is -
     * its banks, its current, the trees kept off them, its biome, the routing's sinks - goes by
     * this, so it all grows together.
     */
    public static final int MIN_WIDTH = 9;
    public static final int MAX_WIDTH = 20;
    /** The widest a long river grows toward its mouth (LongRivers): half as wide again as any other. */
    public static final int LONG_WIDTH = 30;
    /**
     * How much wider a river is one edge further down its course: full width four edges from a
     * source. See RiverNetworkBuilder's annotation and {@link #widthAt}.
     */
    public static final int WIDTH_STEP = (MAX_WIDTH - MIN_WIDTH + 3) / 4;

    /**
     * How far (in blocks) from an edge's midpoint it could possibly still affect terrain: half the
     * step, the meanders (RiverShaper.MAX_SWING), and the widest river's banks or a gorge's walls -
     * BANK_REACH of them, wider in a world of wider rivers (affectingDistance).
     */
    static final int MAX_AFFECTING_BLOCK_DISTANCE = 1 + Mth.ceil(1.5f * RiverNetworkBuilder.RIVER_STEP_LENGTH) + 60;
    private static final int BANK_REACH = 60;

    /**
     * MAX_AFFECTING_BLOCK_DISTANCE in this world: its banks as wide as its rivers (HydrologyManager.riverScale), and
     * VALLEY_REACH_MORE further where they are cut as valleys (HydrologyManager.valleyLowland).
     */
    static int affectingDistance() {
        final double wide = Math.max(1.0, com.AdamNew.dynamicwaters.HydrologyManager.riverScale().lowlandWidth());
        final boolean realistic = RiverNetworkBuilder.style() == com.AdamNew.dynamicwaters.Config.LowlandRiverStyle.REALISTIC;
        return MAX_AFFECTING_BLOCK_DISTANCE + Mth.ceil(BANK_REACH * (wide - 1.0))
                + (com.AdamNew.dynamicwaters.HydrologyManager.valleyLowland() ? VALLEY_REACH_MORE : 0)
                + (realistic ? BREATH_REACH + NATURAL_VALLEY_MORE : 0)
                + longerReach();
    }

    /** How far round its middle this edge counts: LONG_REACH_MORE further for one wider than any river but a long one. */
    int reach() {
        final int most = affectingDistance(), more = longerReach();
        return more > 0 && maxWaterRadius() <= com.AdamNew.dynamicwaters.HydrologyManager.normalRiverWaterRadius(MAX_WIDTH * BREATH_MOST)
                ? most - more : most;
    }

    private static int longerReach() {
        return RiverNetworkBuilder.longRivers() != com.AdamNew.dynamicwaters.Config.LongRivers.OFF
                || RiverNetworkBuilder.braids() != com.AdamNew.dynamicwaters.Config.RiverBraids.OFF ? LONG_REACH_MORE : 0;
    }

    /** How much further a long river's banks reach (LONG_WIDTH): its wider water, swollen as it may be, and its sides. */
    private static final int LONG_REACH_MORE = 48;

    /** How much further a realistic world's valleys reach than the classic ones: HydrologyManager.NATURAL_VALLEY_REACH. */
    private static final int NATURAL_VALLEY_MORE = 106;

    /**
     * See breath: how much wider than its width a breathing river's water may grow - BREATH and SWELL at their most - and
     * how many blocks further its banks may then reach, at the widest river.
     */
    public static final double BREATH_MOST = 1.0 + 0.25 + 0.45;
    private static final int BREATH_REACH = 32 + 30;
    /** See breath: the waves of the width along a river, and the swells, in blocks. */
    private static final double BREATH_WAVE = 300.0, SWELL_WAVE = 400.0;
    private static final double BREATH = 0.25, SWELL = 0.45, SWELL_FROM = 0.6;
    /**
     * See rope: where along the rivers, as a noise over the ground ROPE_WAVE blocks a wave, past ROPE_FROM and fully
     * ROPE_RAMP further; and how much thinner the river runs there.
     */
    private static final double ROPE_WAVE = 600.0, ROPE_FROM = 0.6, ROPE_RAMP = 0.2;
    public static final double ROPE_THIN = 0.55;

    /**
     * How much wider or narrower than its width a breathing river is at (x, z) (Config.LowlandRiverStyle.REALISTIC): it
     * swells and narrows smoothly along its course over a few hundred blocks, BREATH either way at the most, here and
     * there it opens into a pool SWELL wider still, and along its rare ropes (rope) it runs ROPE_THIN thinner. (Its banks
     * also went in and out every few dozen blocks, a noise of their own: the same on both banks, it strung the river into
     * beads.) Of the place alone, not of the world's seed, so the client draws its water as the server does.
     */
    public static double breath(double x, double z)
    {
        final double n = 0.65 * valueNoise(x / BREATH_WAVE, z / BREATH_WAVE, 0x5DEECE66DL)
                + 0.35 * valueNoise(x / (0.45 * BREATH_WAVE), z / (0.45 * BREATH_WAVE), 0x2545F4914F6CDD1DL);
        final double swell = Math.max(0.0, valueNoise(x / SWELL_WAVE, z / SWELL_WAVE, 0x9E3779B97F4A7C15L) - SWELL_FROM)
                / (1.0 - SWELL_FROM);
        return (1.0 + BREATH * n + SWELL * swell * swell) * (1.0 - ROPE_THIN * rope(x, z));
    }

    /**
     * How much of a rope a river runs in at (x, z), 0 to 1: here and there, rarely, a river runs thin and loops tightly to
     * and fro across a broad valley floor for a stretch, as a rope dropped on the ground - RiverShaper.naturalMeanders
     * winds it, and breath thins it. Of the place alone, as breath.
     */
    public static double rope(double x, double z)
    {
        final double t = Mth.clamp((valueNoise(x / ROPE_WAVE, z / ROPE_WAVE, 0x7F4A7C159E3779B9L) - ROPE_FROM) / ROPE_RAMP, 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    /** Smooth noise from -1 to 1 over a unit grid: random values at its points, eased between them. */
    private static double valueNoise(double x, double z, long salt)
    {
        final int ix = Mth.floor(x), iz = Mth.floor(z);
        final double fx = x - ix, fz = z - iz;
        final double sx = fx * fx * (3.0 - 2.0 * fx), sz = fz * fz * (3.0 - 2.0 * fz);
        return Mth.lerp(sz, Mth.lerp(sx, lattice(ix, iz, salt), lattice(ix + 1, iz, salt)),
                Mth.lerp(sx, lattice(ix, iz + 1, salt), lattice(ix + 1, iz + 1, salt)));
    }

    private static double lattice(int x, int z, long salt)
    {
        final long h = it.unimi.dsi.fastutil.HashCommon.mix(salt ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL));
        return (h >>> 11) * 0x1.0p-53 * 2.0 - 1.0;
    }

    /** How much further a valley's slopes reach than a gorge's walls: HydrologyManager.VALLEY_REACH over GORGE_REACH. */
    private static final int VALLEY_REACH_MORE = 110;

    public int width = MIN_WIDTH;
    /** The cut along the course, sampled: see HydrologyManager.CUT_ALONG. Worked out on first asking. */
    public volatile Object cutAlong;
    /**
     * One of a delta's channels - see RiverShaper. Its water is {@link #deltaWaterRadius} of its
     * width, not a river's: a delta's channels are narrow, down to creeks three blocks across. An
     * arm leaves the river - or the arm - it divides from at that one's water radius,
     * {@code flareRadius}, and narrows to its own over the first {@code flareLength} blocks; a
     * creek that ends in the flats comes to a point over the last {@code tipLength}. See
     * {@link #deltaRadius}. {@code deltaMain}: one of the arms the river itself divides into at
     * the apex - the river going on, with its current; the rest of a delta's channels have none.
     */
    private boolean delta, deltaMain;
    private double flareRadius, flareLength, tipLength;
    /** See breath: whether this edge's width breathes along it - a river of a REALISTIC world's (RiverNetworkBuilder). */
    private boolean breathes;
    /**
     * See RiverLevels: how far over the sea's water (a block under its surface) this edge's water lies, in runs down its
     * course - run k from {@code levelFrom[k]} blocks down it to the next run's start, {@code levelRaise[k]} blocks up,
     * never higher than the run before it. Null: at the sea's water all along.
     */
    private float[] levelFrom;
    private short[] levelRaise;
    /**
     * See RiverLevels: the steps this edge's runs lie below, STEP_FLOATS to a step - (x, z, its drop, the raise of the run
     * below it, the course's direction there as a unit (dx, dz)): its own, in order down its course (the one run k + 1
     * begins at is the k-th), then those its upstream rivers come down by to the level it begins at. The gorge below a fall
     * opens out from each (HydrologyManager.STEP_GORGE). Null: none.
     */
    private float[] steps;
    /** See steps. */
    public static final int STEP_FLOATS = 6;
    /** RiverRiffles' own: this edge's riffles and pools, worked out when first asked for. */
    public volatile com.AdamNew.dynamicwaters.RiverRiffles.Riffle[] riffles;
    /**
     * See RiverLevels.GORGES and CANYON: points on this edge's course, and on its neighbours' near it, where the river
     * runs in a gorge - (x, z, the raise of the run there, over how many blocks the gorge opens out past it), GORGE_FLOATS
     * to a point, close enough together to make one gorge (HydrologyManager.stepGorgeAt). Null: none.
     */
    private float[] gorges;
    /** See gorges. */
    public static final int GORGE_FLOATS = 4;

    /**
     * Where this edge runs under the ground (LowlandTunnels): from and to, in blocks down its course, a tunnel after the
     * other, infinite where it runs on into the next edge under the ground; the places of its mouths, (x, z) after (x, z);
     * and its course as a tunnel's shape is worked out on, its mouth first, a node every WatershedPath.NODE_SPACING blocks.
     * Null for none. The server's alone.
     */
    private float[] tunnels, ownMouths, tunnelMouths;
    private com.AdamNew.dynamicwaters.WatershedPath tunnelCourse;
    /**
     * The edges with tunnels as near as this edge's valley may reach, itself among them if it has any; null for none. And
     * tunnelMouths, once set, are the mouths of all of them.
     */
    private RiverGraphEdge[] nearTunnels;
    private static volatile boolean anyTunnel;

    /** See tunnels. Before the edge is published. */
    public void setTunnels(float[] runs, float[] mouths, com.AdamNew.dynamicwaters.WatershedPath course)
    {
        this.tunnels = runs;
        this.ownMouths = mouths;
        this.tunnelCourse = course;
        anyTunnel = true;
    }

    /** Whether any river has a tunnel (tunnels) since the game started: only a gate, as anyRaised. */
    public static boolean anyTunnel()
    {
        return anyTunnel;
    }

    /** See nearTunnels. Before the edge is published. */
    public void setNearTunnels(RiverGraphEdge[] near, float[] mouths)
    {
        this.nearTunnels = near;
        this.tunnelMouths = mouths;
    }

    /** See nearTunnels: whether there is any, this edge's own or another's. */
    public boolean nearTunnel()
    {
        return nearTunnels != null;
    }

    /** See tunnels: the places of this edge's own mouths; null for none. */
    @Nullable
    public float[] ownMouths()
    {
        return ownMouths;
    }

    /** See nearTunnels; null for none. */
    @Nullable
    public float[] tunnelMouths()
    {
        return tunnelMouths;
    }

    /** See tunnels; null for none. */
    @Nullable
    public com.AdamNew.dynamicwaters.WatershedPath tunnelCourse()
    {
        return tunnelCourse;
    }

    /** See tunnels: whether the edge runs under the ground {@code along} blocks down its course. */
    public boolean tunnelAt(double along)
    {
        final float[] t = tunnels;
        for (int k = 0; t != null && k < t.length; k += 2)
        {
            if (along >= t[k] && along <= t[k + 1]) return true;
        }
        return false;
    }

    /**
     * nearestInRun of what of run {@code run} - of the whole course, for a run under 0 - lies in the open (tunnels), each
     * stretch rounded off at its ends: {@code limitSq} or more, and {@code out} as it was, where none comes nearer. Nearer
     * to a tunnel, its own or another river's, it is further off than it is: the hill closes over the way in
     * (HydrologyManager.pastMouth), and from a little before a mouth of its own (HydrologyManager.beforeMouth).
     */
    public double nearestOpen(int run, double x, double z, double limitSq, double[] out)
    {
        if (nearTunnels == null) return nearestStretch(run, x, z, limitSq, out);
        final double wasX = out[0], wasZ = out[1], was = out[2];
        final double sq = nearestStretch(run, x, z, limitSq, out);
        if (sq >= limitSq) return sq;
        // How far off the nearest tunnel is, where it is nearer.
        double tunnel = sq;
        double[] on = null;
        for (RiverGraphEdge e : nearTunnels)
        {
            if (e.fractal.boxDistanceSq(x, z) >= tunnel) continue;
            if (on == null) on = new double[3];
            for (int k = 0; k < e.tunnels.length; k += 2)
            {
                tunnel = Math.min(tunnel, e.fractal.nearestPointIn(x, z, e.tunnels[k], e.tunnels[k + 1], tunnel, on));
            }
        }
        final double off = Math.sqrt(sq), radius = maxWaterRadius();
        final double before = com.AdamNew.dynamicwaters.HydrologyManager.beforeMouth(off, radius, ownMouths, out[0], out[1]);
        if (tunnel >= sq && before <= 0.0) return sq;
        final double d = before + (tunnel >= sq ? off
                : com.AdamNew.dynamicwaters.HydrologyManager.pastMouth(off, Math.sqrt(tunnel), radius, tunnelMouths, x, z));
        if (d * d >= limitSq)
        {
            out[0] = wasX;
            out[1] = wasZ;
            out[2] = was;
        }
        return d * d;
    }

    /** nearestOpen, as far off as it is. */
    private double nearestStretch(int run, double x, double z, double limitSq, double[] out)
    {
        final float[] t = tunnels;
        double from = run < 0 ? Double.NEGATIVE_INFINITY : runFrom(run);
        final double end = run < 0 ? Double.POSITIVE_INFINITY : runTo(run);
        double best = limitSq;
        for (int k = 0; ; k += 2)
        {
            final boolean more = t != null && k < t.length;
            final double to = more ? Math.min(end, t[k]) : end;
            if (to > from) best = Math.min(best, fractal.nearestPointIn(x, z, from, to, best, out));
            if (!more) return best;
            from = Math.max(from, t[k + 1]);
        }
    }

    /** See levelFrom: how many blocks short of the next step down {@code along} lies; infinite where the edge has none. */
    public double lipFrom(double along)
    {
        final float[] f = levelFrom;
        for (int k = 1; f != null && k < f.length; k++)
        {
            if (f[k] > along) return f[k] - along;
        }
        return Double.POSITIVE_INFINITY;
    }

    private final RiverInstance.Vertex source, drain;
    /** The course itself: the builder's fractal at first, then the shaped curve - see RiverShaper. */
    private RiverPathFractal fractal;

    /** The middle the partition's box is laid round, reach() blocks out (RiverPartition.insert). */
    final int centerX, centerZ;

    private boolean sourceEdge;
    private @Nullable RiverGraphEdge drainEdge;
    /** See headEdge; set with the network's links (RiverNetworkBuilder.annotateNetwork). */
    @Nullable RiverGraphEdge head;

    public RiverGraphEdge(RiverInstance.Edge edge, RandomSource random)
    {
        this(edge, random, 4, MIN_WIDTH, false, null);
    }

    private int cachedDrainWidth;

    public RiverGraphEdge(RiverInstance.Edge edge, RandomSource random, int bisections, int width, boolean sourceEdge, @Nullable RiverGraphEdge drainEdge)
    {
        this.source = edge.source();
        this.drain = edge.drain();
        this.fractal = edge.fractal(random, bisections);
        this.width = width;
        this.cachedDrainWidth = width;

        this.centerX = (int) Math.round(0.5 * (edge.source().x() + edge.drain().x()));
        this.centerZ = (int) Math.round(0.5 * (edge.source().y() + edge.drain().y()));

        this.sourceEdge = sourceEdge;
        this.drainEdge = drainEdge;
    }

    /**
     * An edge whose course is already known, source first: one of a delta's channels - see
     * {@link #delta} and RiverShaper. Its partition box is centred on the course's middle point.
     */
    RiverGraphEdge(RiverInstance.Vertex source, RiverInstance.Vertex drain, double[] points, int width,
                   double flareRadius, double flareLength, double tipLength, boolean deltaMain)
    {
        this.source = source;
        this.drain = drain;
        this.fractal = RiverPathFractal.ofPoints(points);
        this.width = width;
        this.delta = true;
        this.deltaMain = deltaMain;
        this.flareRadius = flareRadius;
        this.flareLength = flareLength;
        this.tipLength = tipLength;
        this.cachedDrainWidth = width;
        final int mid = (points.length / 4) * 2;
        this.centerX = (int) Math.round(points[mid]);
        this.centerZ = (int) Math.round(points[mid + 1]);
        this.sourceEdge = true;
        this.drainEdge = null;
    }

    /** Replaces the course with a shaped one, source first. Before the edge is published only. */
    void reshape(double[] points)
    {
        this.fractal = RiverPathFractal.ofPoints(points);
    }

    /** See breath: sets whether this edge's width breathes. Before the edge is published only. */
    void breathe(boolean breathes)
    {
        this.breathes = breathes;
    }

    /** See breath. */
    public boolean breathes()
    {
        return breathes;
    }

    /** See levelFrom: sets the edge's runs, or none (null). Before the edge is published, or as the packet has them. */
    public void setLevels(@Nullable float[] from, @Nullable short[] raise)
    {
        if (from == null || raise == null || raise.length == 0 || from.length != raise.length)
        {
            this.levelFrom = null;
            this.levelRaise = null;
            return;
        }
        boolean any = false;
        for (short r : raise) any |= r != 0;
        this.levelFrom = any ? from : null;
        this.levelRaise = any ? raise : null;
        if (any) anyRaised = true;
    }

    /**
     * Where the river runs braided (RiverBraids): from and to, in blocks along this edge's course, which may lie past its
     * ends, the braid's own number, and the river's width by its middle; null where none is near.
     */
    private volatile float[] braid;
    private static volatile boolean anyBraid;

    @Nullable
    public float[] braid()
    {
        return braid;
    }

    /** See braid. Before the edge is published, or as the packet has it. */
    public void setBraid(@Nullable float[] value)
    {
        braid = value;
        if (value != null) anyBraid = true;
    }

    /** Whether any river has been braided since the game began, on this side. */
    public static boolean anyBraid()
    {
        return anyBraid;
    }

    /**
     * Where a long river's course lies deep (RiverReaches): from and to, in blocks along this edge's course, of its canyon
     * or loop, and of a loop alone, whose water keeps one level; null where none of it does. The server's alone.
     */
    private float[] deep;

    /**
     * A long river's own course on up from its mouth (RiverReaches): water over its ground is a marsh's or a lake's, never
     * the sea's (HydrologyManager.SEA_MOUTH). The server's alone.
     */
    private boolean inland;

    /** See inland. Before the edge is published. */
    void setInland()
    {
        inland = true;
    }

    public boolean inland()
    {
        return inland;
    }

    /** See deep. Before the edge is published. */
    void setDeep(@Nullable float[] value)
    {
        deep = value;
    }

    /** Whether any of the edge lies in a long river's canyon or loop. */
    public boolean deep()
    {
        return deep != null;
    }

    /** See deep: whether it does {@code along} blocks down the edge's course; {@code loop} for a loop alone. */
    public boolean deepAt(double along, boolean loop)
    {
        final float[] d = deep;
        return d != null && along >= d[loop ? 2 : 0] && along <= d[loop ? 3 : 1];
    }

    /** See anyRaised. */
    private static volatile boolean anyRaised;

    /**
     * Whether any edge's water has been raised (setLevels) since the game started - on this side, the server's or as the
     * packets brought them: only a gate before asking what only a raised river's water could answer.
     */
    public static boolean anyRaised()
    {
        return anyRaised;
    }

    /** See levelFrom: whether any of this edge's water lies over the sea's. */
    public boolean raised()
    {
        return levelRaise != null;
    }

    /** See steps; null for none. */
    @Nullable
    public float[] steps()
    {
        return steps;
    }

    /** See steps: sets them, or none (null or empty). Before the edge is published. */
    public void setSteps(@Nullable float[] value)
    {
        this.steps = value != null && value.length > 0 ? value : null;
    }

    /** See gorges; null for none. */
    @Nullable
    public float[] gorges()
    {
        return gorges;
    }

    /** See gorges: sets them, or none (null or empty). Before the edge is published. */
    public void setGorges(@Nullable float[] value)
    {
        this.gorges = value != null && value.length > 0 ? value : null;
    }

    /**
     * Whether the carve takes this edge a run at a time (HydrologyManager.lowlandPass): some of its water lies over the
     * sea's, a step comes down to it, or it runs in a gorge of its own (gorges).
     */
    public boolean levelled()
    {
        return levelRaise != null || steps != null || gorges != null;
    }

    /** See levelFrom: how many runs of one level the edge's course is in - one at the sea's water all along. */
    public int runs()
    {
        return levelFrom == null ? 1 : levelFrom.length;
    }

    /** See levelFrom: how many blocks down the course run {@code run} begins. */
    public double runFrom(int run)
    {
        return levelFrom == null ? 0.0 : levelFrom[run];
    }

    /** See levelFrom: how many blocks down the course run {@code run} ends - past the course's end for its last. */
    public double runTo(int run)
    {
        return levelFrom == null || run + 1 >= levelFrom.length ? Double.POSITIVE_INFINITY : levelFrom[run + 1];
    }

    /** See levelFrom: how far over the sea's water run {@code run} lies. */
    public int runRaise(int run)
    {
        return levelRaise == null ? 0 : levelRaise[run];
    }

    /**
     * RiverPathFractal.nearestPointIn over run {@code run}'s stretch of the course, rounded off at both of its ends: the
     * nearest point's (x, z) and its distance down the course into {@code out}; the square of the distance returned.
     */
    public double nearestInRun(int run, double x, double z, double[] out)
    {
        return fractal.nearestPointIn(x, z, runFrom(run), runTo(run), out);
    }

    /** See nearestInRun: {@code limitSq} or more, and {@code out} as it was, where the run comes no nearer than that. */
    public double nearestInRun(int run, double x, double z, double limitSq, double[] out)
    {
        return fractal.nearestPointIn(x, z, runFrom(run), runTo(run), limitSq, out);
    }

    /** See levelFrom; null where the edge lies at the sea's water all along. */
    @Nullable
    public float[] levelFrom()
    {
        return levelFrom;
    }

    /** See levelFrom; null where the edge lies at the sea's water all along. */
    @Nullable
    public short[] levelRaise()
    {
        return levelRaise;
    }

    /** See levelFrom: how far over the sea's water this edge's water lies {@code along} blocks down its course. */
    public int raiseAt(double along)
    {
        final short[] r = levelRaise;
        if (r == null) return 0;
        final float[] f = levelFrom;
        int k = 0;
        while (k + 1 < f.length && f[k + 1] <= along) k++;
        return r[k];
    }

    /** See levelFrom: the raise at the edge's head end, its highest. */
    public int headRaise()
    {
        return levelRaise == null ? 0 : levelRaise[0];
    }

    /** See levelFrom: the raise at the edge's drain end, its lowest. */
    public int drainRaise()
    {
        return levelRaise == null ? 0 : levelRaise[levelRaise.length - 1];
    }

    // Client-side constructor for networking
    public RiverGraphEdge(int width, boolean sourceEdge, int cachedDrainWidth, boolean delta, boolean deltaMain,
                          double flareRadius, double flareLength, double tipLength, double sourceX, double sourceZ,
                          double drainX, double drainZ, double[] fractalSegments, double fractalNorm, boolean breathes)
    {
        this.breathes = breathes;
        this.source = new RiverInstance.Vertex(sourceX, sourceZ, 0, 0, 0); // Fake vertex
        this.drain = new RiverInstance.Vertex(drainX, drainZ, 0, 0, 0); // Fake vertex
        this.fractal = new RiverPathFractal(fractalSegments, fractalNorm);
        this.width = width;
        this.delta = delta;
        this.deltaMain = deltaMain;
        this.flareRadius = flareRadius;
        this.flareLength = flareLength;
        this.tipLength = tipLength;
        this.cachedDrainWidth = cachedDrainWidth;
        this.sourceEdge = sourceEdge;
        this.drainEdge = null; // Doesn't matter for flow calculation on client

        this.centerX = (int) Math.round(0.5 * (sourceX + drainX));
        this.centerZ = (int) Math.round(0.5 * (sourceZ + drainZ));
    }

    public RiverInstance.Vertex source()
    {
        return source;
    }

    /** @return {@code true} if some other edge's drain links into this edge's source, i.e. this is a headwater. */
    public boolean sourceEdge()
    {
        return sourceEdge;
    }

    /**
     * The headwater whose source vertex this edge's water tapers from (HydrologyManager.HEAD_TAPER), or {@code null}:
     * a head is its own, and an edge below a short head, its source vertex within HydrologyManager.headReach of the
     * head's, is that head's - the farthest one's, below two that meet - so the taper runs on over the vertex between
     * them. Tapered within its own edge alone, a head shorter than the taper ended where the next edge began at its
     * full width: a round end as wide as the river. An edge from the network packet has it from the packet (taperFrom).
     */
    @Nullable
    public RiverGraphEdge headEdge()
    {
        if (head != null) return head;
        return sourceEdge ? null : this;
    }

    /** See headEdge: for an edge from the network packet, the head it tapers from. */
    public void taperFrom(RiverGraphEdge head)
    {
        this.head = head;
    }

    public RiverInstance.Vertex drain()
    {
        return drain;
    }

    /** @return The edge immediately downstream of this one, or {@code null} if this edge ends at a mouth. */
    @Nullable
    public RiverGraphEdge drainEdge()
    {
        return drainEdge;
    }

    public RiverPathFractal fractal()
    {
        return fractal;
    }

    public int widthSq()
    {
        return width * width;
    }

    /**
     * The channel width at a given (block) position: this edge's own width at its source, growing
     * along the edge to {@link #drainWidth} at its drain, so a river widens evenly down its course.
     * (Every consumer but the carve went by this; the carve took each edge's width whole, and the
     * river stepped a few blocks wider or narrower at every vertex.)
     */
    public double widthAt(double exactX, double exactZ)
    {
        final double lerpFac = RiverMathUtils.projectAlongLine(
            source().x(), source().y(),
            drain().x(), drain().y(),
            exactX, exactZ
        );
        final double even = Mth.lerp(lerpFac, width, drainWidth());
        final double w = breathes ? even * breath(exactX, exactZ) : even;
        final float[] b = braid;
        return b == null ? w : com.AdamNew.dynamicwaters.RiverBraids.widen(this, b, w, exactX, exactZ);
    }

    /** The water radius of a delta's channel {@code width} wide - see {@link #delta}. */
    public static double deltaWaterRadius(int width)
    {
        return 1.5 + width;
    }

    /**
     * A delta channel's water radius at a (block) position: its own, eased out of its flare at the
     * source and into its point at a blind end - see {@link #delta}.
     */
    public double deltaRadius(double exactX, double exactZ)
    {
        double r = deltaWaterRadius(width);
        if (flareLength > 0.0 && flareRadius > r) {
            final double t = Math.hypot(exactX - source.x(), exactZ - source.y()) / flareLength;
            if (t < 1.0) r = Mth.lerp(t * t * (3.0 - 2.0 * t), flareRadius, r);
        }
        if (tipLength > 0.0) {
            final double t = Math.hypot(exactX - drain.x(), exactZ - drain.y()) / tipLength;
            if (t < 1.0) r *= Math.sqrt(t * t * (3.0 - 2.0 * t));
        }
        return r;
    }

    /** The widest this edge's water is anywhere, in blocks: at its drain, or at a delta channel's flare. */
    public double maxWaterRadius()
    {
        if (delta) return Math.max(flareRadius, deltaWaterRadius(width));
        return com.AdamNew.dynamicwaters.HydrologyManager.normalRiverWaterRadius(widestWidth());
    }

    /** The widest this edge is anywhere: its width at its drain (drainWidth), as a breathing river may swell it. */
    public double widestWidth()
    {
        final double w = drainWidth() * (breathes ? BREATH_MOST : 1.0);
        return braid == null ? w : com.AdamNew.dynamicwaters.RiverBraids.width(w);
    }

    /** See {@link #delta}. */
    public boolean delta()
    {
        return delta;
    }

    /** See {@link #delta}: one of the river's own arms through its delta, which keep its current. */
    public boolean deltaMain()
    {
        return deltaMain;
    }

    public double flareRadius()
    {
        return flareRadius;
    }

    public double flareLength()
    {
        return flareLength;
    }

    public double tipLength()
    {
        return tipLength;
    }

    /**
     * The width this edge has grown to at its drain, and the widest it is anywhere: the drain
     * edge's width, but never more than a step past its own - a tributary is not drawn out to the
     * width of the river it joins (upstream's funnel at every confluence) - nor less than its own,
     * so a delta's distributary does not thin out ahead of its split.
     */
    public int drainWidth()
    {
        final int down = drainEdge == null ? cachedDrainWidth : drainEdge.width;
        return Mth.clamp(down, width, width + WIDTH_STEP);
    }

    /**
     * @return The interpolated channel width, squared, at a given (block) position - see {@link #widthAt}.
     */
    public double widthSq(double exactX, double exactZ)
    {
        final double realWidth = widthAt(exactX, exactZ);
        return realWidth * realWidth;
    }

    /** Undoes linkToDrain and the widening, for the network to be linked and widened again (RiverNetworkBuilder). */
    void unlink()
    {
        this.drainEdge = null;
        this.sourceEdge = false;
        this.head = null;
        this.width = MIN_WIDTH;
    }

    /**
     * Links this edge to the provided drain edge via {@code this --> edge}.
     */
    public void linkToDrain(@Nullable RiverGraphEdge edge)
    {
        this.drainEdge = edge;
        if (edge != null)
        {
            edge.sourceEdge = true;
        }
    }
}
