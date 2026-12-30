/*
 * Adapted from TerraFirmaCraft (https://github.com/TerraFirmaCraft/TerraFirmaCraft),
 * specifically net.dries007.tfc.world.region.AddRiversAndLakes.
 * Original work Copyright (c) TerraFirmaCraft team, licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Modified for Dynamic Waters by AdamNew, 2026-07-13.
 * As a Derivative Work under the EUPL, this file remains available under the
 * EUPL v1.2, or a licence listed as compatible in the EUPL's Appendix
 * (e.g. GPLv3, LGPLv3, MPL2), for as long as it carries this notice.
 *
 * WHY THIS LOOKS DIFFERENT FROM UPSTREAM:
 * TFC generates its own continents and oceans before it ever thinks about
 * rivers, so by the time AddRiversAndLakes runs, every Region.Point already
 * carries a precomputed land/ocean flag and a distanceToOcean field from
 * earlier passes (AddContinentsAndSetOceanDepths, AnnotateDistanceToOcean).
 * Dynamic Waters has no such luxury - it overlays terrain that already
 * exists (vanilla, or Tectonic/Lithosphere/Larion), so there is no
 * precomputed field to read. OceanField below recreates just enough of one,
 * on demand, per region: it samples the underlying chunk generator's base
 * height on a coarse grid (reusing HydrologyManager's cached height query,
 * the same primitive already used for mountain rivers) and runs a small
 * multi-source BFS to get a local distance-to-ocean value. This is the
 * direct counterpart of TFC's precomputed field, just derived instead of
 * authored, and computed lazily for one region (+ a halo) at a time instead
 * of for the whole world up front.
 *
 * Everything downstream of that field - findBestStartingAngle, the
 * MultiParallelBuilder + isLegal subclass, and the width/link annotation
 * pass - mirrors upstream's algorithm closely, because that part doesn't
 * care where the field came from.
 *
 * KNOWN LIMITATION (shared with upstream): a region's rivers are built
 * independently of its neighbours. A real drainage basin that crosses a
 * region seam will be generated as two separate graphs that happen to
 * line up, because both regions sample the same real coastline - there is
 * no cross-region edge stitching. Lakes and rainfall annotation are also
 * intentionally not ported yet; they weren't part of the requested plan.
 */

package com.AdamNew.dynamicwaters.river;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.AdamNew.dynamicwaters.client.LoadingProgressTracker;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

import com.AdamNew.dynamicwaters.HydrologyManager;

public final class RiverNetworkBuilder {
    /**
     * Length, in blocks, of one macro-graph step. Analogous to upstream's
     * AddRiversAndLakes.RIVER_LENGTH.
     */
    public static final float RIVER_STEP_LENGTH = 180f;
    /**
     * Max steps in a river's initial branch before it must have found the
     * sea-facing direction and committed.
     */
    public static final int RIVER_DEPTH = 20;
    /**
     * Two growing branches within this many blocks of each other merge instead of
     * crossing. (70 when the rivers were two thirds as wide: two side by side then ran bank to
     * bank. 110 for rivers a third wider than now.)
     */
    public static final float RIVER_FEATHER = 90f;

    /**
     * Spacing, in blocks, of the coarse land/ocean sampling grid. Increased to 32
     * for performance.
     */
    private static final int SAMPLE_STEP = 32;
    /**
     * How far past the region's own border we sample, purely so isLegal() has real
     * data near the seam.
     */
    private static final int HALO_BLOCKS = 8 * SAMPLE_STEP;

    /**
     * How far the world's lowland rivers grow inland (Config.LOWLAND_RIVER_LENGTH), as it was made (WorldShape): their
     * steps times its factor, over the region's ground and its halo past the edges - a river grows no further than the
     * land the region samples, so a longer one needs more of it round the region, or it stopped at its edge.
     */
    private static volatile com.AdamNew.dynamicwaters.Config.LowlandRiverLength length =
            com.AdamNew.dynamicwaters.Config.LowlandRiverLength.NORMAL;

    public static com.AdamNew.dynamicwaters.Config.LowlandRiverLength length() {
        return length;
    }

    /** Sets the world's length; true where it changed, and every region built must be built again. */
    public static boolean setLength(com.AdamNew.dynamicwaters.Config.LowlandRiverLength value) {
        if (value == length) return false;
        length = value;
        return true;
    }

    /** How the world's lowland rivers are laid out (Config.LOWLAND_RIVER_STYLE), as it was made (WorldShape). */
    private static volatile com.AdamNew.dynamicwaters.Config.LowlandRiverStyle style =
            com.AdamNew.dynamicwaters.Config.LowlandRiverStyle.CLASSIC;

    public static com.AdamNew.dynamicwaters.Config.LowlandRiverStyle style() {
        return style;
    }

    /** Sets the world's style; true where it changed, and every region built must be built again. */
    public static boolean setStyle(com.AdamNew.dynamicwaters.Config.LowlandRiverStyle value) {
        if (value == style) return false;
        style = value;
        return true;
    }

    /**
     * See drainage: no realistic river runs over ground more than drainMostRise() blocks above the sea - the world's
     * Config.LOWLAND_RIVER_CLIMB, as it was made (WorldShape): there it begins, at the foot of the high ground, and the
     * mountain rivers come down to it. Classic rivers went straight on inland, and cut through what stood in their way -
     * on high continents half of their course lay under ground 48 blocks or more above the water, and some of it under
     * 300. (Lab: -Ddynamicwaters.labDrainRise overrides it.)
     */
    private static volatile com.AdamNew.dynamicwaters.Config.LowlandRiverClimb climb =
            com.AdamNew.dynamicwaters.Config.LowlandRiverClimb.NORMAL;
    private static final String LAB_DRAIN_RISE = System.getProperty("dynamicwaters.labDrainRise");

    /**
     * See RiverLevels: at what height the world's lowland rivers' water lies (Config.LOWLAND_RIVER_LEVELS), and the chance in
     * percent a fall has a canyon (RiverLevels.CANYON, Config.LOWLAND_RIVER_GORGES), as it was made (WorldShape).
     */
    private static volatile com.AdamNew.dynamicwaters.Config.LowlandRiverLevels levels =
            com.AdamNew.dynamicwaters.Config.LowlandRiverLevels.SEA;
    private static volatile int gorges = 0;
    /** See levels: the chance in percent a step comes down as rapids (RiverLevels.RAPIDS, Config.LOWLAND_RIVER_RAPIDS). */
    private static volatile int rapids = 0;

    /** See levels: whether the world's lowland rivers lie at the ground's height. */
    public static boolean terraced() {
        return levels == com.AdamNew.dynamicwaters.Config.LowlandRiverLevels.TERRACED;
    }

    /** See levels. */
    public static int gorges() {
        return gorges;
    }

    /** See rapids. */
    public static int rapids() {
        return rapids;
    }

    /** Sets the world's levels; true where they changed, and every region built must be built again. */
    public static boolean setLevels(com.AdamNew.dynamicwaters.Config.LowlandRiverLevels value, int gorgeChance,
            int rapidsChance) {
        if (value == levels && gorgeChance == gorges && rapidsChance == rapids) return false;
        levels = value;
        gorges = gorgeChance;
        rapids = rapidsChance;
        return true;
    }

    /** Sets the world's climb; true where it changed, and every region built must be built again. */
    public static boolean setClimb(com.AdamNew.dynamicwaters.Config.LowlandRiverClimb value) {
        if (value == climb) return false;
        climb = value;
        return true;
    }

    /** How often a world's rivers run braided (RiverBraids, Config.RIVER_BRAIDS), as it was made (WorldShape). */
    private static volatile com.AdamNew.dynamicwaters.Config.RiverBraids braids = com.AdamNew.dynamicwaters.Config.RiverBraids.OFF;

    public static boolean setBraids(com.AdamNew.dynamicwaters.Config.RiverBraids value) {
        if (value == braids) return false;
        braids = value;
        return true;
    }

    /** See setBraids: a realistic world's alone. */
    public static com.AdamNew.dynamicwaters.Config.RiverBraids braids() {
        return style == com.AdamNew.dynamicwaters.Config.LowlandRiverStyle.REALISTIC ? braids
                : com.AdamNew.dynamicwaters.Config.RiverBraids.OFF;
    }

    /** How often a world has long rivers (LongRivers, Config.LONG_RIVERS), as it was made (WorldShape). */
    private static volatile com.AdamNew.dynamicwaters.Config.LongRivers longRivers = com.AdamNew.dynamicwaters.Config.LongRivers.OFF;

    /** Sets the world's long rivers; true where they changed, and every region built must be built again. */
    public static boolean setLongRivers(com.AdamNew.dynamicwaters.Config.LongRivers value) {
        if (value == longRivers) return false;
        longRivers = value;
        return true;
    }

    /** See setLongRivers: a realistic world's alone, whose rivers run as water does. */
    public static com.AdamNew.dynamicwaters.Config.LongRivers longRivers() {
        return style == com.AdamNew.dynamicwaters.Config.LowlandRiverStyle.REALISTIC ? longRivers
                : com.AdamNew.dynamicwaters.Config.LongRivers.OFF;
    }

    /** What the long rivers' courses are like (RiverReaches, Config.LONG_RIVER_SHAPES), as the world was made (WorldShape). */
    private static volatile com.AdamNew.dynamicwaters.Config.LongRiverShapes longShapes = com.AdamNew.dynamicwaters.Config.LongRiverShapes.OFF;

    /** Sets the shapes of the world's long rivers; true where they changed, and every region built must be built again. */
    public static boolean setLongShapes(com.AdamNew.dynamicwaters.Config.LongRiverShapes value) {
        if (value == longShapes) return false;
        longShapes = value;
        return true;
    }

    public static com.AdamNew.dynamicwaters.Config.LongRiverShapes longShapes() {
        return longShapes;
    }

    /** See climb. */
    private static double drainMostRise() {
        return LAB_DRAIN_RISE != null ? Double.parseDouble(LAB_DRAIN_RISE) : climb.rise;
    }

    /** See length: a river's steps. */
    public static int depth() {
        return (int) Math.round(RIVER_DEPTH * length.factor);
    }

    /** See length: how far past a region's edges its land is sampled, in blocks - NORMAL's as it always was. */
    public static int halo() {
        return Math.max(HALO_BLOCKS, length.halo);
    }

    /** How far past its region's halo a river's last step, its bends and a delta may lie, in blocks, at the most. */
    private static final int PAST_HALO = 128;

    /**
     * How far from a point, in blocks along either axis, the edge of a region may lie whose rivers count for a query at
     * the point: as far as its rivers run past its edges, and as far from a river's middle the cells round the point
     * hold it (RiverPartition, the cells beside the point's own too). It went by the length of a river's steps end to
     * end, which no river comes near: the land it grows on ends with its region's halo. Four times the regions were
     * built and looked up at every column, and nine times at the longest.
     */
    public static int queryReach() {
        return halo() + PAST_HALO + RiverGraphEdge.affectingDistance() + 2 * RiverPartition.CELL_SIZE;
    }

    /**
     * How many regions out a region's rivers are weighed against the neighbours' (NEIGHBOUR_ROOM): as far as two
     * regions' rivers may meet between them. (One, whatever the length: the longer rivers of two regions with a third
     * between them ran across each other in it.)
     */
    public static int neighbourRings(int regionSize) {
        final int room = (int) Math.ceil((2 * RiverGraphEdge.MAX_WIDTH + RiverGraphEdge.MIN_WIDTH) * NEIGHBOUR_ROOM);
        return 1 + (2 * (halo() + PAST_HALO) + room) / regionSize;
    }

    /**
     * A region's rivers as they grow from its own coast, linked and widened, with nothing of its
     * neighbours' weighed against them: the seed and the ground decide them alone. See generate.
     */
    public static final class Raw {
        public final int rx, rz;
        /** The region's land field and rivers, for its own build alone, which shapes the rivers in place. */
        private OceanField field;
        private List<RiverGraphEdge> edges;
        /**
         * Every river's course, width, middle and box as it grew, and how many of the region's
         * rivers its water comes down - itself and all above it: the region's own build and the
         * neighbours' go by these, never by the rivers as they are cut and shaped.
         */
        private final double[][] courses;
        private final int[] widths;
        private final double[] middles;
        private final double[] boxes;
        private final int[] reaches;
        /** Each river's drain point, x, z, and the river it runs into, -1 at a mouth: see RiverShaper.DELTA_RIVER_GAP. */
        private final double[] ends;
        private final int[] drains;
        private final long nanos;
        /** See FloodedSea; empty but for a realistic world. */
        private FloodedSea flood = new FloodedSea();

        private Raw(int rx, int rz, OceanField field, List<RiverGraphEdge> edges, long nanos) {
            this.rx = rx;
            this.rz = rz;
            this.field = field;
            this.edges = edges;
            this.nanos = nanos;
            final int n = edges.size();
            courses = new double[n][];
            widths = new int[n];
            middles = new double[2 * n];
            boxes = new double[4 * n];
            reaches = new int[n];
            final Map<RiverGraphEdge, Integer> index = new java.util.IdentityHashMap<>();
            for (int i = 0; i < n; i++) {
                final RiverGraphEdge e = edges.get(i);
                index.put(e, i);
                courses[i] = e.fractal().segments.clone();
                widths[i] = e.width;
                middles[2 * i] = (e.source().x() + e.drain().x()) * 0.5;
                middles[2 * i + 1] = (e.source().y() + e.drain().y()) * 0.5;
                box(courses[i], boxes, 4 * i);
            }
            for (RiverGraphEdge e : edges) {
                for (RiverGraphEdge d = e; d != null; d = d.drainEdge()) {
                    final Integer at = index.get(d);
                    if (at == null) break;
                    reaches[at]++;
                }
            }
            ends = new double[2 * n];
            drains = new int[n];
            for (int i = 0; i < n; i++) {
                final RiverGraphEdge e = edges.get(i);
                ends[2 * i] = e.drain().x();
                ends[2 * i + 1] = e.drain().y();
                final Integer d = e.drainEdge() == null ? null : index.get(e.drainEdge());
                drains[i] = d == null ? -1 : d;
            }
        }
    }

    /**
     * Grows a region's rivers - see Raw. Safe to call from any thread; MainRivers keeps every
     * region's, and builds each once. {@code land}: the world's, shared by its regions.
     */
    public static Raw grow(int rx, int rz, long worldSeed, int regionSize,
            ChunkGenerator generator, RandomState randomState, LandGrid land, List<LongRivers.Trunk> longs) {
        final long started = System.nanoTime();
        long regionKey = (((long) rx & 0xFFFFFFFFL) | (((long) rz & 0xFFFFFFFFL) << 32));
        final int minX = rx * regionSize, minZ = rz * regionSize;
        final int halo = halo();
        final OceanField field = OceanField.sample(regionKey, minX - halo, minZ - halo,
                regionSize + 2 * halo, regionSize + 2 * halo, generator, randomState, land);
        field.computeDistanceToOcean(regionKey);

        final long regionSeed = regionSeed(rx, rz, worldSeed);
        final RandomSource random = new XoroshiroRandomSource(regionSeed);

        final List<RiverGraphEdge> edges;
        final FloodedSea flood = new FloodedSea();
        if (style == com.AdamNew.dynamicwaters.Config.LowlandRiverStyle.REALISTIC && generator != null && randomState != null) {
            LoadingProgressTracker.setProgress(regionKey, 75, "Carving river beds...");
            edges = drainage(minX, minZ, regionSize, regionSize, halo, field, land, generator, randomState, worldSeed, random,
                    flood, longs, null, null);
        } else {
            final RegionRiverGenerator riverGenerator = new RegionRiverGenerator(field, worldSeed, generator, randomState);
            createInitialDrains(regionKey, riverGenerator, field, random, minX, minZ, regionSize);

            LoadingProgressTracker.setProgress(regionKey, 75, "Carving river beds...");
            edges = new java.util.ArrayList<>(riverGenerator.build(e -> new RiverGraphEdge(e, random)));
        }
        if (!edges.isEmpty()) {
            annotateNetwork(edges, RiverGraphEdge.MAX_WIDTH);
        }
        com.AdamNew.dynamicwaters.terrain.WatershedStats.lowlandGrown.increment();
        final Raw raw = new Raw(rx, rz, field, edges, System.nanoTime() - started);
        raw.flood = flood;
        return raw;
    }

    /**
     * A long river (LongRivers) with every river that runs into it, shaped: {@code raw} for the regions' rivers, which
     * all yield to it (generate). Each of its rivers is of the region its source lies in (MainRivers).
     */
    public record LongSystem(List<RiverGraphEdge> edges, Raw raw) {
    }

    /** See LongSystem: how far round a long river's course its branches are looked for, in blocks. */
    public static final int LONG_ROOM = 1024;

    /** See LongSystem: the ground a long river's branches are looked for on: least x, least z, most x, most z. */
    public static int[] longBox(LongRivers.Trunk trunk) {
        final int[] b = trunk.box();
        return new int[] { b[0] - LONG_ROOM, b[1] - LONG_ROOM, b[2] + LONG_ROOM, b[3] + LONG_ROOM };
    }

    /** How far off a region's edges a LongSystem's ground may lie and still have to do with the region's rivers, in blocks. */
    public static int longReach() {
        return halo() + 2 * PAST_HALO
                + (int) Math.ceil((2 * RiverGraphEdge.MAX_WIDTH + RiverGraphEdge.MIN_WIDTH) * NEIGHBOUR_ROOM);
    }

    /**
     * A long river and its branches, as drainage lays them with its course given, shaped with no regard to the rivers
     * round it: those make room. {@code longs}: every long river over its ground (longBox), itself among them.
     */
    public static LongSystem growLong(LongRivers.Trunk trunk, List<LongRivers.Trunk> longs, long worldSeed,
            ChunkGenerator generator, RandomState randomState, LandGrid land) {
        final int[] b = longBox(trunk);
        final long key = it.unimi.dsi.fastutil.HashCommon.mix(RiverMathUtils.pack(trunk.cellX(), trunk.cellZ()) ^ 0x1F83D9ABFB41BD6BL);
        final OceanField field = OceanField.sample(key, b[0], b[1], b[2] - b[0], b[3] - b[1], generator, randomState, land);
        final long seed = regionSeed(trunk.cellX(), trunk.cellZ(), worldSeed ^ 0x3C6EF372FE94F82BL);
        final FloodedSea flood = new FloodedSea();
        final OnCourse on = trunk.course() == null ? null : new OnCourse(trunk.course());
        final List<RiverGraphEdge> edges = drainage(b[0], b[1], b[2] - b[0], b[3] - b[1], 0, field, land, generator, randomState,
                worldSeed, new XoroshiroRandomSource(seed), flood, longs, trunk, on);
        List<RiverGraphEdge> shaped = edges;
        if (!edges.isEmpty()) {
            annotateNetwork(edges, RiverGraphEdge.LONG_WIDTH);
            final int seaLevel = generator.getSeaLevel();
            shaped = RiverShaper.shape(edges, seed, shaperLand(field, flood, generator, randomState, seaLevel),
                    new double[0][], new int[0], new double[0], on);
            com.AdamNew.dynamicwaters.RiverBraids.lay(shaped, worldSeed, seaLevel, generator, randomState);
            if (terraced()) {
                RiverLevels.assign(shaped, generator, randomState, seaLevel, worldSeed, trunk.cellX(), trunk.cellZ());
            }
            com.AdamNew.dynamicwaters.LowlandTunnels.assign(shaped, generator, randomState, seaLevel);
        }
        LoadingProgressTracker.completeRegion(key);
        labDump(trunk.cellX() + 90000, trunk.cellZ(), field, shaped);
        final Raw raw = new Raw(trunk.cellX(), trunk.cellZ(), null, shaped, 0L);
        java.util.Arrays.fill(raw.reaches, Integer.MAX_VALUE);
        raw.edges = null;
        return new LongSystem(shaped, raw);
    }

    /**
     * A long river's own course (RiverReaches) as its system is laid along it: how far up it each of its cells lies on the
     * drainage's grid (NaN for the others), and each vertex put on it.
     */
    static final class OnCourse {
        final RiverReaches.Course course;
        final Map<RiverInstance.Vertex, Double> vertices = new java.util.IdentityHashMap<>();
        private double[] cells;

        OnCourse(RiverReaches.Course course) {
            this.course = course;
        }

        /** The vertex {@code along} blocks up the course, {@code down} below it (null for the mouth). */
        RiverInstance.Vertex vertex(double along, RiverInstance.Vertex down) {
            final double[] p = new double[2];
            course.point(along, p);
            final RiverInstance.Vertex v = down == null ? new RiverInstance.Vertex(p[0], p[1], 0.0, 0.0, 0)
                    : new RiverInstance.Vertex(p[0], p[1], Math.atan2(p[1] - down.y(), p[0] - down.x()),
                            Math.hypot(p[0] - down.x(), p[1] - down.y()), down.distance() + 1);
            vertices.put(v, along);
            return v;
        }

        /** Whether {@code edge} is one of the river's own. */
        boolean has(RiverGraphEdge edge) {
            return vertices.containsKey(edge.source());
        }
    }

    /**
     * See FLOODED: of the drainage's grid, the cells of the sea's water over low ground that are the sea to the rivers - by
     * the nearest cell, for the deltas (generate).
     */
    static final class FloodedSea {
        private int gx0, gz0, w, h;
        private boolean[] sea;

        void set(int gx0, int gz0, int w, int h, boolean[] sea, boolean[] flooded) {
            this.gx0 = gx0;
            this.gz0 = gz0;
            this.w = w;
            this.h = h;
            this.sea = new boolean[w * h];
            for (int i = 0; i < w * h; i++) this.sea[i] = sea[i] && flooded[i];
        }

        boolean at(double x, double z) {
            if (sea == null) return false;
            final int i = (int) Math.round(x / DRAIN_CELL) - gx0, j = (int) Math.round(z / DRAIN_CELL) - gz0;
            return i >= 0 && j >= 0 && i < w && j < h && sea[j * w + i];
        }
    }

    /**
     * See FLOODED: each stretch of {@code flooded} cells (and their neighbours each way) that is the sea - FLOODED_CELLS of
     * them, or running into the sea's own cells or off the grid, where it may be any size - put in {@code sea}.
     */
    private static void floodedSea(boolean[] sea, boolean[] flooded, int w, int h) {
        final int n = w * h;
        final boolean[] seen = new boolean[n];
        final int[] queue = new int[n];
        for (int s = 0; s < n; s++) {
            if (!flooded[s] || seen[s]) continue;
            int head = 0, tail = 0;
            boolean open = false;
            queue[tail++] = s;
            seen[s] = true;
            while (head < tail) {
                final int c = queue[head++];
                final int x = c % w, z = c / w;
                if (x == 0 || z == 0 || x == w - 1 || z == h - 1) open = true;
                for (int k = 0; k < 8; k++) {
                    final int xx = x + NEAR_X[k], zz = z + NEAR_Z[k];
                    if (xx < 0 || xx >= w || zz < 0 || zz >= h) continue;
                    final int j = zz * w + xx;
                    if (sea[j] && !flooded[j]) open = true;
                    if (!flooded[j] || seen[j]) continue;
                    seen[j] = true;
                    queue[tail++] = j;
                }
            }
            if (!open && tail < FLOODED_CELLS) continue;
            for (int q = 0; q < tail; q++) sea[queue[q]] = true;
        }
    }

    private static long regionSeed(int rx, int rz, long worldSeed) {
        return (worldSeed + rx * 341873128712L + rz * 132897987541L) ^ 84213987123L;
    }

    /**
     * Builds the river macro-graph for a single region from its grown rivers ({@code own}) and its
     * neighbours' ({@code around}, neighbourRings of them out): see NEIGHBOUR_ROOM. A pure function of those - so of the
     * seed and the ground - and each region's to be built once (MainRivers), as it takes
     * {@code own}'s rivers and shapes them in place.
     */
    public static List<RiverGraphEdge> generate(int rx, int rz, long worldSeed,
            ChunkGenerator generator, RandomState randomState, Raw own, Raw[] around, List<LongSystem> longs) {
        final long started = System.nanoTime();
        long regionKey = (((long) rx & 0xFFFFFFFFL) | (((long) rz & 0xFFFFFFFFL) << 32));
        final OceanField field = own.field;
        final List<RiverGraphEdge> edges = own.edges;
        own.field = null;
        own.edges = null;
        final long regionSeed = regionSeed(rx, rz, worldSeed);
        // See NEIGHBOUR_ROOM, and LongSystem.
        final Raw[] over = longs.stream().map(LongSystem::raw).toArray(Raw[]::new);
        int yielded = 0;
        for (int i = edges.size() - 1; i >= 0; i--) {
            if (yields(own, i, around) || yields(own, i, over)) {
                edges.remove(i);
                yielded++;
            }
        }
        com.AdamNew.dynamicwaters.terrain.WatershedStats.lowlandYielded.add(yielded);
        // What lay upstream of an edge taken out above has lost its way to the sea: it went, with
        // the rest of its branch. Left in, it was a river running from nowhere to nowhere.
        boolean pruned = true;
        while (pruned) {
            final java.util.Set<RiverGraphEdge> live = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            live.addAll(edges);
            pruned = edges.removeIf(e -> e.drainEdge() != null && !live.contains(e.drainEdge()));
        }
        // A river that lost its upper course begins where it now begins: a head (sourceEdge) that
        // tapers in, and from there it widens as any river does. Left as it grew, it began at the
        // width its lost course had given it, square across, where the course was cut.
        if (yielded > 0) {
            for (RiverGraphEdge e : edges) e.unlink();
            annotateNetwork(edges, RiverGraphEdge.MAX_WIDTH);
        }
        final long shaping = System.nanoTime();
        // The neighbours' rivers as they grew, for the deltas to keep clear of (RiverShaper.DELTA_RIVER_GAP),
        // but not those that yield to this region's in their own build, nor the branches above them:
        // they are not there. (They stood in the way of the deltas of the rivers they yielded to.)
        final List<double[]> beside = new java.util.ArrayList<>();
        final List<Integer> besideWidths = new java.util.ArrayList<>();
        final List<Double> besideMouths = new java.util.ArrayList<>();
        final Raw[] self = { own };
        for (Raw n : around) {
            final int m = n.widths.length;
            final boolean[] gone = new boolean[m];
            for (int j = 0; j < m; j++) gone[j] = yields(n, j, self);
            for (boolean more = true; more; ) {
                more = false;
                for (int j = 0; j < m; j++) {
                    if (!gone[j] && n.drains[j] >= 0 && gone[n.drains[j]]) gone[j] = more = true;
                }
            }
            for (int j = 0; j < m; j++) {
                if (gone[j]) continue;
                beside.add(n.courses[j]);
                besideWidths.add(n.widths[j]);
                if (n.drains[j] < 0 && n.widths[j] >= RiverShaper.DELTA_MIN_WIDTH) {
                    besideMouths.add(n.ends[2 * j]);
                    besideMouths.add(n.ends[2 * j + 1]);
                }
            }
        }
        for (Raw n : over) {
            for (int j = 0; j < n.widths.length; j++) {
                beside.add(n.courses[j]);
                besideWidths.add(n.widths[j]);
                if (n.drains[j] < 0 && n.widths[j] >= RiverShaper.DELTA_MIN_WIDTH) {
                    besideMouths.add(n.ends[2 * j]);
                    besideMouths.add(n.ends[2 * j + 1]);
                }
            }
        }
        final int seaLevel = generator != null ? generator.getSeaLevel() : 63;
        final List<RiverGraphEdge> shaped = RiverShaper.shape(edges, regionSeed, shaperLand(field, own.flood, generator,
                randomState, seaLevel), beside.toArray(new double[0][]), besideWidths.stream().mapToInt(Integer::intValue).toArray(),
                besideMouths.stream().mapToDouble(Double::doubleValue).toArray(), null);
        com.AdamNew.dynamicwaters.RiverBraids.lay(shaped, worldSeed, seaLevel, generator, randomState);
        // See RiverLevels.
        if (terraced()) RiverLevels.assign(shaped, generator, randomState, seaLevel, worldSeed, rx, rz);
        com.AdamNew.dynamicwaters.LowlandTunnels.assign(shaped, generator, randomState, seaLevel);
        final long done = System.nanoTime();
        com.AdamNew.dynamicwaters.terrain.WatershedStats.lowlandRegions.increment();
        com.AdamNew.dynamicwaters.terrain.WatershedStats.lowlandRegionNanos.add(done - started + own.nanos);
        com.AdamNew.dynamicwaters.terrain.WatershedStats.lowlandShapeNanos.add(done - shaping);
        LoadingProgressTracker.completeRegion(regionKey);
        labDump(rx, rz, field, shaped);
        return shaped;
    }

    /**
     * The land as RiverShaper asks for it; its height for RiverShaper.DELTA_FLATS: the coarse height field, before any
     * river.
     */
    private static RiverShaper.Land shaperLand(OceanField field, FloodedSea flood, ChunkGenerator generator,
            RandomState randomState, int seaLevel) {
        return new RiverShaper.Land() {
            @Override
            public boolean isLand(double x, double z) {
                if (!field.isLand((int) Math.round(x), (int) Math.round(z))) return false;
                if (style != com.AdamNew.dynamicwaters.Config.LowlandRiverStyle.REALISTIC) return true;
                // See FLOODED: and to a delta's channels no ground under the sea's water is land, however shallow - its
                // creeks spread over the shallows in rows, like ribs on the bed.
                if (flood.at(x, z)) return false;
                // See DELTA_DRY_BY: the shallows by the sea alone.
                return !(height(x, z) < DELTA_DRY) || !bySea(x, z);
            }

            private boolean bySea(double x, double z) {
                for (int dz = -DELTA_DRY_BY; dz <= DELTA_DRY_BY; dz++) {
                    for (int dx = -DELTA_DRY_BY; dx <= DELTA_DRY_BY; dx++) {
                        final double px = x + dx * DRAIN_CELL, pz = z + dz * DRAIN_CELL;
                        if (!field.isLand((int) Math.round(px), (int) Math.round(pz)) || flood.at(px, pz)) return true;
                    }
                }
                return false;
            }

            @Override
            public double height(double x, double z) {
                if (generator == null || randomState == null) return Double.NaN;
                final int cell = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.CELL_SIZE;
                return com.AdamNew.dynamicwaters.terrain.CoarseHeightField.sample(
                        Math.floorDiv((int) Math.round(x), cell), Math.floorDiv((int) Math.round(z), cell),
                        generator, randomState) - seaLevel;
            }
        };
    }

    /**
     * NEIGHBOUR_ROOM: where a region's river and a neighbour's come within this many of their
     * widths and a smallest river's of each other - the one's course to the other's middle - one
     * of them goes, and with it all of its branch above (the prune in generate): the one with
     * less of its region's rivers above it (Raw.reaches), so the least is lost; of two alike, the
     * narrower; of two as wide, the river of the region first in (rx, rz) order. Both regions
     * come to the same answer, on the rivers as they grew, so a region is the same whatever was
     * built before it. (It went by whatever neighbours happened to be built already, as they had
     * been cut and shaped: a region came out with 177 rivers, or 248, or none - built again with
     * itself in the cache - and a river or a delta built in one world session was not there in
     * the next. Going first by which region's ground a river was in, a river whose mouth lay
     * over the seam - its drain is put out to sea, maybe past it - lost its whole tree to a
     * stream of the region next door - twenty kilometres of river, in one world.)
     */
    private static final double NEIGHBOUR_ROOM = 3.0;

    private static boolean yields(Raw own, int i, Raw[] around) {
        final double mx = own.middles[2 * i], mz = own.middles[2 * i + 1];
        final int width = own.widths[i], reach = own.reaches[i];
        for (Raw n : around) {
            for (int j = 0; j < n.widths.length; j++) {
                final double room = (n.widths[j] + width + RiverGraphEdge.MIN_WIDTH) * NEIGHBOUR_ROOM;
                final double nx = n.middles[2 * j], nz = n.middles[2 * j + 1];
                final boolean meets = inBox(n.boxes, 4 * j, mx, mz, room)
                        && distanceSq(n.courses[j], mx, mz) < room * room
                        || inBox(own.boxes, 4 * i, nx, nz, room) && distanceSq(own.courses[i], nx, nz) < room * room;
                if (!meets) continue;
                if (n.reaches[j] != reach) {
                    if (n.reaches[j] > reach) return true;
                    continue;
                }
                if (n.widths[j] != width) {
                    if (n.widths[j] > width) return true;
                    continue;
                }
                if (n.rx < own.rx || n.rx == own.rx && n.rz < own.rz) return true;
            }
        }
        return false;
    }

    /** A course's bounding box into {@code out} at {@code at}: min x, max x, min z, max z. */
    private static void box(double[] s, double[] out, int at) {
        double mnx = Double.MAX_VALUE, mxx = -Double.MAX_VALUE, mnz = Double.MAX_VALUE, mxz = -Double.MAX_VALUE;
        for (int k = 0; k < s.length; k += 2) {
            mnx = Math.min(mnx, s[k]);
            mxx = Math.max(mxx, s[k]);
            mnz = Math.min(mnz, s[k + 1]);
            mxz = Math.max(mxz, s[k + 1]);
        }
        out[at] = mnx;
        out[at + 1] = mxx;
        out[at + 2] = mnz;
        out[at + 3] = mxz;
    }

    private static boolean inBox(double[] b, int at, double x, double z, double reach) {
        return x >= b[at] - reach && x <= b[at + 1] + reach && z >= b[at + 2] - reach && z <= b[at + 3] + reach;
    }

    private static double distanceSq(double[] s, double x, double z) {
        double min = Double.MAX_VALUE;
        for (int i = 0; i < s.length - 2; i += 2) {
            min = Math.min(min, RiverMathUtils.distancePointToLineSq(s[i], s[i + 1], s[i + 2], s[i + 3], x, z));
        }
        return min;
    }

    private static final boolean LAB_DUMP_DRAIN = System.getProperty("dynamicwaters.labDumpDrain") != null;

    /**
     * LAB ONLY (-Ddynamicwaters.labDumpDrain=<file>): the drainage's grid - per cell 's' the sea by the land field, 'f'
     * flooded ground taken for the sea, 'F' flooded ground left land, else the relief (jitter off) rounded.
     */
    private static void labDumpDrain(int gx0, int gz0, int w, int h, boolean[] biomeSea, boolean[] sea, boolean[] flooded,
            double[] height, long worldSeed) {
        final StringBuilder sb = new StringBuilder("G ").append(gx0).append(' ').append(gz0).append(' ').append(w).append(' ')
                .append(h).append(' ').append(DRAIN_CELL);
        for (int i = 0; i < w * h; i++) {
            final int bx = (gx0 + i % w) * DRAIN_CELL, bz = (gz0 + i / w) * DRAIN_CELL;
            sb.append(' ').append(biomeSea[i] ? "s" : sea[i] ? "f" : flooded[i] ? "F"
                    : String.valueOf(Math.round(height[i] - DRAIN_JITTER * jitter(bx, bz, worldSeed))));
        }
        synchronized (RiverNetworkBuilder.class) {
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("dynamicwaters.labDumpDrain")),
                        sb.append('\n'), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            } catch (java.io.IOException ignored) {
            }
        }
    }

    /** LAB ONLY (-Ddynamicwaters.labDumpRivers=<file>): the region's land field and edges, for drawing. */
    private static void labDump(int rx, int rz, OceanField field, List<RiverGraphEdge> edges) {
        final String file = System.getProperty("dynamicwaters.labDumpRivers");
        if (file == null) return;
        final StringBuilder sb = new StringBuilder();
        sb.append("L ").append(rx).append(' ').append(rz).append(' ').append(field.originX).append(' ')
                .append(field.originZ).append(' ').append(field.cols).append(' ').append(field.rows).append(' ')
                .append(SAMPLE_STEP).append(' ');
        for (boolean b : field.land) sb.append(b ? '1' : '0');
        sb.append('\n');
        final Map<RiverGraphEdge, Integer> index = new HashMap<>();
        for (int i = 0; i < edges.size(); i++) index.put(edges.get(i), i);
        for (int i = 0; i < edges.size(); i++) {
            final RiverGraphEdge e = edges.get(i);
            final Integer d = e.drainEdge() == null ? null : index.get(e.drainEdge());
            sb.append("E ").append(rx).append(' ').append(rz).append(' ').append(i).append(' ').append(e.width)
                    .append(' ').append(e.sourceEdge() ? 1 : 0).append(' ').append(d == null ? -1 : d);
            for (double v : e.fractal().segments) sb.append(' ').append(Math.round(v * 10) / 10.0);
            sb.append('\n');
            if (e.delta()) {
                sb.append("D ").append(rx).append(' ').append(rz).append(' ').append(i).append(' ')
                        .append(Math.round(e.flareRadius() * 10) / 10.0).append(' ')
                        .append(Math.round(e.flareLength() * 10) / 10.0).append(' ')
                        .append(Math.round(e.tipLength() * 10) / 10.0).append(' ')
                        .append(e.deltaMain() ? 1 : 0).append('\n');
            }
        }
        synchronized (RiverNetworkBuilder.class) {
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of(file), sb, java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.APPEND);
            } catch (java.io.IOException ignored) {
            }
        }
    }

    /**
     * The side of the square of coast one river mouth is looked for on, per density level - see
     * {@code Config.NORMAL_RIVER_DENSITY}. What counts is how many squares fit along a 2048-block
     * region (a narrow leftover is skipped): 1, 2, 3, 4, 5, 8 - so 1, 4, 9, 16, 25, 64 mouths a
     * region. HIGH is the spacing the mod has always used. MEDIUM, between 4 and 9, is HIGH's
     * squares with a share of them left out - see {@link #drainKeep}.
     */
    public static int drainSpacing(com.AdamNew.dynamicwaters.Config.DensityLevel level) {
        return switch (level) {
            case VERY_LOW -> 2048;
            case LOW -> 1024;
            case MEDIUM, HIGH -> 704;
            case ULTRA -> 512;
            case EXTREME -> 410;
            case INSANE -> 256;
        };
    }

    /** A number in [0, 1) fixed by the seed and the square. */
    private static float unitHash(long seed, int x, int z) {
        final long h = it.unimi.dsi.fastutil.HashCommon.mix(seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL));
        return (h >>> 40) * 0x1.0p-24f;
    }

    /** Share of the squares that get a river mouth looked for at all. */
    static float drainKeep(com.AdamNew.dynamicwaters.Config.DensityLevel level) {
        return level == com.AdamNew.dynamicwaters.Config.DensityLevel.MEDIUM ? 0.65f : 1.0f;
    }

    private static void createInitialDrains(long regionKey, RegionRiverGenerator riverGenerator, OceanField field,
            RandomSource random, int minX, int minZ, int regionSize) {
        LoadingProgressTracker.setProgress(regionKey, 50, "Searching for river drains...");
        // Deliberately restricted to the region's own bounds (not the halo) - the halo
        // exists only so
        // isLegal() has real neighbours to check near the border, not so we spawn
        // duplicate river mouths
        // in what's really the neighbouring region's territory.
        final com.AdamNew.dynamicwaters.Config.DensityLevel density = com.AdamNew.dynamicwaters.Config.NORMAL_RIVER_DENSITY.get();
        final int DRAIN_STEP = drainSpacing(density);
        final float keep = drainKeep(density);
        // Drawn only when some squares are left out, so the other levels' rivers - HIGH's above
        // all - come out of the region's random exactly as they always have.
        final long thinSeed = keep < 1.0f ? random.nextLong() : 0L;
        for (int x = minX; x < minX + regionSize; x += DRAIN_STEP) {
            // A spacing that does not divide the region leaves a narrow last square. At under half
            // the spacing it is skipped, so each level has a whole number of squares a region.
            if (minX + regionSize - x < DRAIN_STEP / 2) continue;
            for (int z = minZ; z < minZ + regionSize; z += DRAIN_STEP) {
                if (minZ + regionSize - z < DRAIN_STEP / 2) continue;
                if (keep < 1.0f && unitHash(thinSeed, x, z) >= keep) continue;
                int bestShoreX = -1;
                int bestShoreZ = -1;
                for (int dx = 0; dx < DRAIN_STEP; dx += SAMPLE_STEP) {
                    for (int dz = 0; dz < DRAIN_STEP; dz += SAMPLE_STEP) {
                        if (field.isShore(x + dx, z + dz)) {
                            bestShoreX = x + dx;
                            bestShoreZ = z + dz;
                            break;
                        }
                    }
                    if (bestShoreX != -1)
                        break;
                }

                // NEW: Ocean start fallback. Rivers can start from the ocean!
                if (bestShoreX == -1) {
                    for (int dx = 0; dx < DRAIN_STEP; dx += SAMPLE_STEP) {
                        for (int dz = 0; dz < DRAIN_STEP; dz += SAMPLE_STEP) {
                            if (!field.isLand(x + dx, z + dz) && random.nextFloat() < 0.05f) { // 5% chance
                                bestShoreX = x + dx;
                                bestShoreZ = z + dz;
                                break;
                            }
                        }
                        if (bestShoreX != -1)
                            break;
                    }
                }

                if (bestShoreX != -1) {
                    float bestAngle = findBestStartingAngle(field, random, bestShoreX, bestShoreZ);
                    if (!Float.isNaN(bestAngle)) {
                        final RandomSource rng = new XoroshiroRandomSource(random.nextLong());
                        double extension = 60.0; // Increased to push drain further into ocean
                        double startX = bestShoreX + 0.5 - Math.cos(bestAngle) * extension;
                        double startZ = bestShoreZ + 0.5 - Math.sin(bestAngle) * extension;
                        // See SEA_SIDE: a mouth set out on land is set out into the sea instead.
                        if (field.isLand((int) Math.floor(startX), (int) Math.floor(startZ))) {
                            final float seaward = seawardAngle(field, bestShoreX, bestShoreZ);
                            if (!Float.isNaN(seaward)) {
                                bestAngle = seaward + (float) Math.PI;
                                startX = bestShoreX + 0.5 + Math.cos(seaward) * extension;
                                startZ = bestShoreZ + 0.5 + Math.sin(seaward) * extension;
                            }
                        }
                        // No mouth on a shore whose biome keeps rivers out (Config.BIOME_WATER_CHANCE) - left out
                        // once all is drawn for it, so the other rivers come out of the region's random as they were.
                        if (riverGenerator.allows(bestShoreX, bestShoreZ)) {
                            riverGenerator.add(new RiverInstance.Builder(rng, startX, startZ, bestAngle,
                                    RIVER_STEP_LENGTH, depth(), RIVER_FEATHER));
                        }
                    }
                }
            }
        }
    }

    /**
     * SEA_SIDE: the way from a shore point out to the sea - the mean of the directions to the ocean among its eight
     * neighbouring samples - or NaN where none is ocean. A river's mouth is set out from the shore away from the way
     * inland it starts on; where the coast bends or runs aslant, that way out lay along the coast, and the mouth on the
     * land of a stony shore or a cape: the river ended in a round pool forty blocks from the sea.
     */
    private static float seawardAngle(OceanField field, int x, int z) {
        double sx = 0.0, sz = 0.0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                if (field.isLand(x + dx * SAMPLE_STEP, z + dz * SAMPLE_STEP)) continue;
                final double len = Math.sqrt(dx * dx + dz * dz);
                sx += dx / len;
                sz += dz / len;
            }
        }
        return sx * sx + sz * sz < 1.0E-6 ? Float.NaN : (float) Math.atan2(sz, sx);
    }

    /**
     * Same algorithm as upstream's findBestStartingAngle: look at the 8
     * neighbouring sample cells, score each
     * by how much further from the ocean it is (favouring the one that also isn't
     * just diagonal padding), and
     * head that way with a little jitter so rivers don't all start on exact
     * 45-degree angles.
     */
    private static float findBestStartingAngle(OceanField field, RandomSource random, int x, int z) {
        float bestMetric = Float.MIN_VALUE;
        int bestCount = 0;
        float bestAngle = Float.NaN;

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0)
                    continue;

                final int nx = x + dx * SAMPLE_STEP, nz = z + dz * SAMPLE_STEP;
                if (field.isLand(nx, nz)) {
                    final float metric = field.distanceToOcean(nx, nz) - Math.abs(dx) - Math.abs(dz);
                    if (metric > bestMetric || (metric == bestMetric && random.nextInt(1 + bestCount) == 0)) {
                        if (metric > bestMetric) {
                            bestMetric = metric;
                            bestCount = 0;
                        }
                        bestCount += 1;
                        bestAngle = (float) Math.atan2(dz, dx);
                    }
                }
            }
        }
        if (!Float.isNaN(bestAngle)) {
            bestAngle += random.nextFloat() * 0.2f - 0.1f;
        } else {
            // If started deep in the ocean and no land is nearby, pick a random angle!
            bestAngle = random.nextFloat() * (float) Math.PI * 2.0f;
        }
        return bestAngle;
    }

    /**
     * Links every edge to whatever's immediately downstream of it, then walks each
     * headwater-to-mouth chain
     * once to taper width up as tributaries accumulate. Same two-pass approach as
     * upstream; lake placement and
     * rainfall annotation are not ported (out of scope for the macro-graph step).
     */
    /**
     * A realistic world's rivers (Config.LowlandRiverStyle.REALISTIC), as water finds its way to the sea: over a grid of
     * DRAIN_CELL blocks across the region and its halo, the ground's height (LandGrid.relief, with DRAIN_JITTER of smooth
     * noise on it, so that over flat ground the water does not run in straight lines side by side), every cell is given
     * the lowest way down to the sea - a priority flood from the coast inland, which fills the hollows on the way, as a
     * lake would - and gathers the water of every cell above it. Where DRAIN_RIVER cells' water has gathered, a river
     * runs: up from its mouth on the coast through every valley that gathers as much, round the mountains and up the
     * passes, until it rises over drainMostRise() (climb), where the mountain rivers take over, or into land its biome keeps
     * rivers out of. Long rivers up the valleys far inland, the more branches the more water, and a mountain range
     * never cut through. The region's own: the rivers whose mouths lie in it. Their cells' path, smoothed, laid as edges
     * DRAIN_STEP cells long, with a vertex at every junction. (Grown step by step from their mouths, choosing the lowest
     * of the steps drawn, the rivers stopped at the first hill in their way, and never reached the valleys beyond.)
     *
     * <p>{@code longs}: the long rivers over the ground (LongRivers), which take in the water that comes down to them as the
     * sea does, at their own height - none of the rivers running into one is laid here, they are its system's (growLong).
     * That lays {@code own}: its course as given, whatever water it gathers, with every river that comes down to it, those
     * up to drainMostRise() over its water where they join it.
     */
    private static List<RiverGraphEdge> drainage(int minX, int minZ, int sizeX, int sizeZ, int halo, OceanField field,
            LandGrid land, ChunkGenerator generator, RandomState randomState, long worldSeed, RandomSource random,
            FloodedSea flood, List<LongRivers.Trunk> longs, LongRivers.Trunk own, OnCourse on) {
        final int gx0 = Math.floorDiv(minX - halo, DRAIN_CELL) + 1, gz0 = Math.floorDiv(minZ - halo, DRAIN_CELL) + 1;
        final int gx1 = Math.floorDiv(minX + sizeX + halo, DRAIN_CELL) - 1, gz1 = Math.floorDiv(minZ + sizeZ + halo, DRAIN_CELL) - 1;
        final int w = gx1 - gx0 + 1, h = gz1 - gz0 + 1, n = w * h;
        final double[] height = new double[n];
        final boolean[] sea = new boolean[n], flooded = new boolean[n];
        com.AdamNew.dynamicwaters.terrain.CoarseHeightField.forEachParallel(n, i -> {
            final int bx = (gx0 + i % w) * DRAIN_CELL, bz = (gz0 + i / w) * DRAIN_CELL;
            sea[i] = !field.isLand(bx, bz);
            if (sea[i]) return;
            final double relief = land.relief(bx, bz, generator, randomState);
            // See FLOODED.
            if (relief < FLOODED) flooded[i] = true;
            height[i] = relief + DRAIN_JITTER * jitter(bx, bz, worldSeed);
        });
        final boolean[] biomeSea = LAB_DUMP_DRAIN ? sea.clone() : null;
        floodedSea(sea, flooded, w, h);
        flood.set(gx0, gz0, w, h, sea, flooded);
        if (LAB_DUMP_DRAIN) labDumpDrain(gx0, gz0, w, h, biomeSea, sea, flooded, height, worldSeed);
        // The long rivers' cells, each from the last it has before the sea on up: another's are as the sea, own's a river.
        final boolean[] trunk = new boolean[n];
        final double[] base = new double[n];
        final List<int[]> seeds = new java.util.ArrayList<>();
        int[] course = null;
        for (LongRivers.Trunk t : longs) {
            final int[] at = new int[t.size()];
            int from = 0;
            for (int k = 0; k < at.length; k++) {
                final int x = t.x()[k] - gx0, z = t.z()[k] - gz0;
                at[k] = x < 0 || z < 0 || x >= w || z >= h ? -1 : z * w + x;
                if (at[k] >= 0 && sea[at[k]]) from = k;
            }
            if (t.course() != null) {
                // Cut to its length already (RiverReaches.reach): a marsh it runs through is none of the sea's.
                from = 0;
                for (int k = 1; k < at.length; k++) {
                    if (at[k] >= 0) sea[at[k]] = false;
                }
            }
            if (t == own) {
                sea[at[from]] = true;
                course = java.util.Arrays.copyOfRange(at, from, at.length);
                if (on != null) {
                    on.cells = new double[n];
                    java.util.Arrays.fill(on.cells, Double.NaN);
                    for (int k = from; k < at.length; k++) on.cells[at[k]] = t.along()[k];
                }
            }
            for (int k = from + (t == own ? 1 : 0); k < at.length; k++) {
                if (at[k] < 0 || sea[at[k]]) continue;
                trunk[at[k]] = true;
                base[at[k]] = t.level()[k];
                seeds.add(new int[] { at[k], t == own ? at[k - 1] : -1 });
            }
        }
        // The priority flood, from the sea's cells beside the land.
        final int[] parent = new int[n];
        java.util.Arrays.fill(parent, -1);
        final boolean[] reached = new boolean[n];
        final int[] order = new int[n];
        int popped = 0;
        final java.util.PriorityQueue<double[]> open = new java.util.PriorityQueue<>((a, b) -> a[0] != b[0]
                ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
        long count = 0;
        for (int i = 0; i < n; i++) {
            if (!sea[i]) continue;
            reached[i] = true;
            final int x = i % w, z = i / w;
            for (int k = 0; k < 8; k++) {
                final int xx = x + NEAR_X[k], zz = z + NEAR_Z[k];
                if (xx >= 0 && xx < w && zz >= 0 && zz < h && !sea[zz * w + xx]) {
                    open.add(new double[] { 0.0, count++, i });
                    break;
                }
            }
        }
        for (int[] s : seeds) {
            reached[s[0]] = true;
            parent[s[0]] = s[1];
            if (s[1] < 0) sea[s[0]] = true;
            open.add(new double[] { base[s[0]], count++, s[0] });
        }
        while (!open.isEmpty()) {
            final double[] top = open.poll();
            final int c = (int) top[2];
            if (!sea[c]) order[popped++] = c;
            final int x = c % w, z = c / w;
            for (int k = 0; k < 8; k++) {
                final int xx = x + NEAR_X[k], zz = z + NEAR_Z[k];
                if (xx < 0 || xx >= w || zz < 0 || zz >= h) continue;
                final int j = zz * w + xx;
                if (reached[j]) continue;
                // Not across a long river, between two of its cells corner to corner.
                if (k >= 4 && trunk[z * w + xx] && trunk[zz * w + x]) continue;
                reached[j] = true;
                parent[j] = c;
                base[j] = base[c];
                open.add(new double[] { Math.max(height[j], top[0]), count++, j });
            }
        }
        // The water each cell gathers, from the top down.
        final float[] gathered = new float[n];
        java.util.Arrays.fill(gathered, 1.0f);
        // The sea's water too narrow for the sea (FLOODED) gathers none of its own: a river runs through it, none rises
        // in it. (Its flat floor ran water to the river below it in rows of short streams side by side, like ribs.)
        for (int i = 0; i < n; i++) {
            if (flooded[i] && !sea[i]) gathered[i] = 0.0f;
        }
        for (int k = popped - 1; k >= 0; k--) {
            final int c = order[k], p = parent[c];
            if (p >= 0 && !sea[p]) gathered[p] += gathered[c];
        }
        // Where a river runs, and its cells' branches upstream.
        final double threshold = DRAIN_RIVER * drainSpacing(com.AdamNew.dynamicwaters.Config.NORMAL_RIVER_DENSITY.get()) / 704.0
                / drainKeep(com.AdamNew.dynamicwaters.Config.NORMAL_RIVER_DENSITY.get());
        final boolean[] river = new boolean[n];
        final double mostRise = drainMostRise();
        final int[][] shared = own == null ? null : trunkCells(longs, own, gx0, gz0);
        for (int i = 0; i < n; i++) {
            if (sea[i] || gathered[i] < threshold || anothers(shared, i % w, i / w)) continue;
            final int bx = (gx0 + i % w) * DRAIN_CELL, bz = (gz0 + i / w) * DRAIN_CELL;
            river[i] = height[i] - DRAIN_JITTER * jitter(bx, bz, worldSeed) <= mostRise + base[i]
                    && com.AdamNew.dynamicwaters.terrain.RiverChance.lowlandAllows(bx, bz, worldSeed, generator, randomState);
        }
        // See DRAIN_HEAD and DRAIN_SIDE.
        final boolean[] may = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (sea[i] || river[i] || gathered[i] < DRAIN_LEAST || anothers(shared, i % w, i / w)) continue;
            final int bx = (gx0 + i % w) * DRAIN_CELL, bz = (gz0 + i / w) * DRAIN_CELL;
            may[i] = height[i] - DRAIN_JITTER * jitter(bx, bz, worldSeed) <= mostRise + base[i]
                    && com.AdamNew.dynamicwaters.terrain.RiverChance.lowlandAllows(bx, bz, worldSeed, generator, randomState);
        }
        final int[] most = mostAbove(order, popped, parent, sea, gathered);
        for (int k = 1; course != null && k < course.length; k++) {
            river[course[k]] = true;
            if (k + 1 < course.length) most[course[k]] = course[k + 1];
        }
        final double scale = threshold / DRAIN_RIVER;
        for (int k = 0; k < popped; k++) {
            final int c = order[k];
            // A long river's head is where its course ends.
            if (on != null && c == course[course.length - 1]) continue;
            if (river[c] && (most[c] < 0 || !river[most[c]])) lengthen(most[c], most, river, may, gathered, DRAIN_HEAD * scale);
        }
        sideBranches(order, popped, parent, sea, most, river, may, gathered, scale);
        final List<List<Integer>> above = new java.util.ArrayList<>(n);
        for (int i = 0; i < n; i++) above.add(null);
        for (int k = 0; k < popped; k++) {
            final int c = order[k], p = parent[c];
            if (!river[c] || p < 0 || (!river[p] && !sea[p])) continue;
            if (above.get(p) == null) above.set(p, new java.util.ArrayList<>(2));
            above.get(p).add(c);
        }
        final double[] runs = courses(order, popped, parent, river, w);
        // The region's rivers, up from each mouth: the sea's cell its last river cell runs into. The biggest first, so
        // they have the valleys (see DRAIN_CLAIM).
        final List<Integer> mouths = new java.util.ArrayList<>();
        for (int k = 0; k < popped; k++) {
            final int c = order[k], p = parent[c];
            if (!river[c] || p < 0 || !sea[p] || trunk[p] || own != null) continue;
            final double mx = (gx0 + p % w) * DRAIN_CELL, mz = (gz0 + p / w) * DRAIN_CELL;
            if (mx < minX || mx >= minX + sizeX || mz < minZ || mz >= minZ + sizeZ) continue;
            if (gathered[c] < threshold * DRAIN_MOUTH || runs[c] < DRAIN_COURSE * Math.sqrt(scale)) continue;
            mouths.add(c);
        }
        if (course != null && course.length > 1) mouths.add(course[1]);
        mouths.sort((a, b) -> Float.compare(gathered[b], gathered[a]));
        drainageStats(mouths, above, parent, river, sea, gathered, threshold, w, h);
        final List<RiverGraphEdge> edges = new java.util.ArrayList<>();
        final int[] claim = new int[n];
        for (int k = 1; course != null && k < course.length; k++) claim(course[k], Integer.MAX_VALUE, claim, w, h);
        final int[] branches = { 0 };
        for (int c : mouths) {
            final int p = parent[c];
            final double mx = (gx0 + p % w) * DRAIN_CELL, mz = (gz0 + p / w) * DRAIN_CELL;
            final double ox = (gx0 + c % w) * DRAIN_CELL, oz = (gz0 + c / w) * DRAIN_CELL;
            final RiverInstance.Vertex mouth = on != null ? on.vertex(Math.max(0.0, on.cells[p] - 0.5 * DRAIN_CELL), null)
                    : new RiverInstance.Vertex(mx + (mx - ox) * 0.5, mz + (mz - oz) * 0.5, 0.0, 0.0, 0);
            layBranch(c, mouth, above, gathered, claim, branches, trunk, gx0, gz0, w, h, edges, random, on);
        }
        return edges;
    }

    /**
     * LONG_APART: the land between two long rivers is the nearer one's, whose branches alone run there - none of the
     * other's nearer than this many cells more to their own. Each system is laid for itself, over ground of its own extent,
     * and where the water parts between the two each found its rivers a little differently: in the same valleys, across
     * each other.
     */
    private static final double LONG_APART = 2.0;

    /** See LONG_APART: the cells of {@code own}, then of the other long rivers, x and z in turn; null where it is alone. */
    private static int[][] trunkCells(List<LongRivers.Trunk> longs, LongRivers.Trunk own, int gx0, int gz0) {
        final it.unimi.dsi.fastutil.ints.IntArrayList mine = new it.unimi.dsi.fastutil.ints.IntArrayList();
        final it.unimi.dsi.fastutil.ints.IntArrayList others = new it.unimi.dsi.fastutil.ints.IntArrayList();
        for (LongRivers.Trunk t : longs) {
            for (int k = 0; k < t.size(); k++) {
                (t == own ? mine : others).add(t.x()[k] - gx0);
                (t == own ? mine : others).add(t.z()[k] - gz0);
            }
        }
        return others.isEmpty() ? null : new int[][] { mine.toIntArray(), others.toIntArray() };
    }

    private static boolean anothers(int[][] shared, int x, int z) {
        return shared != null && nearest(shared[0], x, z) + LONG_APART > nearest(shared[1], x, z);
    }

    private static double nearest(int[] cells, int x, int z) {
        long best = Long.MAX_VALUE;
        for (int k = 0; k < cells.length; k += 2) {
            final long dx = cells[k] - x, dz = cells[k + 1] - z;
            best = Math.min(best, dx * dx + dz * dz);
        }
        return Math.sqrt(best);
    }

    /** See drainage: by cell, the cell running into it that gathers the most water, -1 for none. */
    private static int[] mostAbove(int[] order, int popped, int[] parent, boolean[] sea, float[] gathered) {
        final int[] most = new int[parent.length];
        java.util.Arrays.fill(most, -1);
        for (int k = 0; k < popped; k++) {
            final int c = order[k], p = parent[c];
            if (p >= 0 && !sea[p] && (most[p] < 0 || gathered[c] > gathered[most[p]])) most[p] = c;
        }
        return most;
    }

    /** See DRAIN_HEAD: the river going on up from cell {@code c}, by the most water, while that is {@code least} or more. */
    private static void lengthen(int c, int[] most, boolean[] river, boolean[] may, float[] gathered, double least) {
        for (; c >= 0 && may[c] && !river[c] && gathered[c] >= least; c = most[c]) river[c] = true;
    }

    /**
     * See DRAIN_SIDE: along each river's way up from its mouth by the most water, where DRAIN_SIDE_EVERY cells have gone
     * by since its last branch, the next stream that gathers DRAIN_SIDE of the water and is DRAIN_SIDE_LEAST cells long
     * made a branch of it.
     */
    private static void sideBranches(int[] order, int popped, int[] parent, boolean[] sea, int[] most, boolean[] river,
            boolean[] may, float[] gathered, double scale) {
        final List<List<Integer>> into = new java.util.ArrayList<>(parent.length);
        for (int i = 0; i < parent.length; i++) into.add(null);
        for (int k = 0; k < popped; k++) {
            final int c = order[k], p = parent[c];
            if (p < 0 || sea[p] || most[p] == c) continue;
            if (into.get(p) == null) into.set(p, new java.util.ArrayList<>(2));
            into.get(p).add(c);
        }
        for (int k = 0; k < popped; k++) {
            final int mouth = order[k], p = parent[mouth];
            if (!river[mouth] || p < 0 || !sea[p]) continue;
            int since = 0;
            for (int c = mouth; c >= 0 && river[c]; c = most[c]) {
                since++;
                final List<Integer> sides = into.get(c);
                if (sides == null) continue;
                boolean joined = false;
                int best = -1;
                for (int q : sides) {
                    joined |= river[q];
                    if (may[q] && gathered[q] >= DRAIN_SIDE * scale && (best < 0 || gathered[q] > gathered[best])) best = q;
                }
                if (joined) {
                    since = 0;
                    continue;
                }
                if (best < 0 || since < DRAIN_SIDE_EVERY || most[c] < 0 || !river[most[c]]) continue;
                int length = 0;
                for (int q = best; q >= 0 && may[q] && gathered[q] >= DRAIN_LEAST; q = most[q]) length++;
                if (length < DRAIN_SIDE_LEAST) continue;
                lengthen(best, most, river, may, gathered, DRAIN_LEAST);
                since = 0;
            }
        }
    }

    /** See DRAIN_COURSE: by cell, the longest way up a river from it to a head, in blocks. */
    private static double[] courses(int[] order, int popped, int[] parent, boolean[] river, int w) {
        final double[] course = new double[parent.length];
        for (int k = popped - 1; k >= 0; k--) {
            final int c = order[k], p = parent[c];
            if (!river[c] || p < 0) continue;
            course[p] = Math.max(course[p], course[c] + Math.hypot(p % w - c % w, p / w - c / w) * DRAIN_CELL);
        }
        return course;
    }

    /**
     * See drainage, for the stats (terrain.WatershedStats): each of the region's rivers' longest course from its mouth,
     * and what ends each of its heads - ground too high (climb) or land its biome keeps rivers out of, with the water of a
     * river still running into it; the edge of the land the region samples (length); or too little water.
     */
    private static void drainageStats(List<Integer> mouths, List<List<Integer>> above, int[] parent, boolean[] river,
            boolean[] sea, float[] gathered, double threshold, int w, int h) {
        final java.util.ArrayDeque<double[]> todo = new java.util.ArrayDeque<>();
        for (int mouth : mouths) {
            double longest = 0.0;
            todo.add(new double[] { mouth, 0.0 });
            while (!todo.isEmpty()) {
                final double[] job = todo.poll();
                final int c = (int) job[0];
                longest = Math.max(longest, job[1]);
                final List<Integer> up = above.get(c);
                if (up != null && !up.isEmpty()) {
                    for (int u : up) {
                        todo.add(new double[] { u, job[1] + Math.hypot(u % w - c % w, u / w - c / w) * DRAIN_CELL });
                    }
                    continue;
                }
                final int x = c % w, z = c / w;
                boolean high = false;
                for (int k = 0; k < 8 && !high; k++) {
                    final int xx = x + NEAR_X[k], zz = z + NEAR_Z[k];
                    if (xx < 0 || xx >= w || zz < 0 || zz >= h) continue;
                    final int j = zz * w + xx;
                    high = parent[j] == c && !river[j] && !sea[j] && gathered[j] >= threshold;
                }
                if (high) com.AdamNew.dynamicwaters.terrain.WatershedStats.lowlandHeadsHigh.increment();
                else if (x <= 1 || z <= 1 || x >= w - 2 || z >= h - 2) com.AdamNew.dynamicwaters.terrain.WatershedStats.lowlandHeadsEdge.increment();
                else com.AdamNew.dynamicwaters.terrain.WatershedStats.lowlandHeadsSource.increment();
            }
            com.AdamNew.dynamicwaters.terrain.WatershedStats.lowlandRivers.increment();
            com.AdamNew.dynamicwaters.terrain.WatershedStats.lowlandLongestSum.add(Math.round(longest));
            final long l = Math.round(longest);
            com.AdamNew.dynamicwaters.terrain.WatershedStats.lowlandLongestMax.accumulateAndGet(l, Math::max);
        }
    }

    /**
     * See drainage: the branch up from {@code start}, its downstream end at {@code from}: a vertex every DRAIN_STEP cells and
     * at every junction, each cell's place smoothed with its neighbours' along the branch, and every other branch at a
     * junction laid from there, the one gathering most first. A branch ends where it comes into another's DRAIN_CLAIM,
     * but in its first DRAIN_CLAIM_FREE cells, by its own junction: over flat ground the water found three and four
     * lines down side by side, and each gathered enough for a river. {@code trunk}: a long river's cells, whose course is
     * given - it goes on at every junction, and nothing cuts it; its vertices lie on its course, where it has one (on).
     */
    private static void layBranch(int start, RiverInstance.Vertex from, List<List<Integer>> above, float[] gathered, int[] claim,
            int[] branches, boolean[] trunk, int gx0, int gz0, int w, int h, List<RiverGraphEdge> edges, RandomSource random,
            OnCourse on) {
        final java.util.ArrayDeque<Object[]> todo = new java.util.ArrayDeque<>();
        todo.add(new Object[] { start, from, false });
        while (!todo.isEmpty()) {
            final Object[] job = todo.poll();
            int c = (Integer) job[0];
            RiverInstance.Vertex down = (RiverInstance.Vertex) job[1];
            // See DRAIN_LEAST_HEAD: a side branch that comes to its head within it is not laid.
            if ((Boolean) job[2] && headWithin(c, above, DRAIN_LEAST_HEAD)) continue;
            final int own = ++branches[0];
            // The branch's cells, up to its head, the next junction or another branch's ground.
            final List<Integer> cells = new java.util.ArrayList<>();
            boolean cut = false;
            while (true) {
                if (cells.size() >= DRAIN_CLAIM_FREE && claim[c] != 0 && claim[c] != own && !trunk[c]) {
                    cut = true;
                    break;
                }
                cells.add(c);
                final List<Integer> up = above.get(c);
                if (up == null || up.size() != 1) break;
                c = up.get(0);
            }
            if (cells.isEmpty()) continue;
            // See DRAIN_CLAIM_FREE: nor one cut short by another's ground within them - one of a row of streams side by
            // side down an even slope, each cut where it came by the next, like ribs along the river.
            if ((Boolean) job[2] && cut && cells.size() <= DRAIN_CLAIM_FREE + 1) continue;
            for (int cell : cells) claim(cell, own, claim, w, h);
            // Vertices along it, smoothed; the last cell a junction or the branch's head.
            final int m = cells.size();
            int since = 0;
            for (int i = 0; i < m; i++) {
                since++;
                final boolean last = i == m - 1;
                if (since < DRAIN_STEP && !last) continue;
                since = 0;
                if (on != null && trunk[cells.get(i)]) {
                    final RiverInstance.Vertex v = on.vertex(on.cells[cells.get(i)], down);
                    edges.add(new RiverGraphEdge(new RiverInstance.Edge(v, down), random));
                    down = v;
                    continue;
                }
                double sx = 0.0, sz = 0.0, sw = 0.0;
                for (int j = -2; j <= 2; j++) {
                    final int cell = cells.get(Mth.clamp(i + j, 0, m - 1));
                    final double weight = 3 - Math.abs(j);
                    sx += weight * (gx0 + cell % w);
                    sz += weight * (gz0 + cell / w);
                    sw += weight;
                }
                final int b = cells.get(i);
                final double x = sx / sw * DRAIN_CELL, z = sz / sw * DRAIN_CELL;
                final double angle = Math.atan2(z - down.y(), x - down.x()), length = Math.hypot(x - down.x(), z - down.y());
                final RiverInstance.Vertex v = new RiverInstance.Vertex(last ? (gx0 + b % w) * (double) DRAIN_CELL : x,
                        last ? (gz0 + b / w) * (double) DRAIN_CELL : z, angle, length, down.distance() + 1);
                edges.add(new RiverGraphEdge(new RiverInstance.Edge(v, down), random));
                down = v;
            }
            // Every branch at the junction the stem ended at, the stem's own included, the one gathering most first.
            final List<Integer> up = cut ? null : above.get(cells.get(m - 1));
            if (up != null) {
                final List<Integer> sorted = new java.util.ArrayList<>(up);
                sorted.sort((a, b) -> trunk[a] != trunk[b] ? trunk[a] ? -1 : 1 : Float.compare(gathered[b], gathered[a]));
                // The first, gathering most, the river going on; the others its side branches.
                for (int k = 0; k < sorted.size(); k++) todo.add(new Object[] { sorted.get(k), down, (k > 0) });
            }
        }
    }

    /** See DRAIN_CLAIM: the free cells round {@code cell} made the branch {@code own}'s. */
    private static void claim(int cell, int own, int[] claim, int w, int h) {
        final int cx = cell % w, cz = cell / w;
        for (int dz = -DRAIN_CLAIM; dz <= DRAIN_CLAIM; dz++) {
            for (int dx = -DRAIN_CLAIM; dx <= DRAIN_CLAIM; dx++) {
                final int xx = cx + dx, zz = cz + dz;
                if (xx >= 0 && xx < w && zz >= 0 && zz < h && claim[zz * w + xx] == 0) claim[zz * w + xx] = own;
            }
        }
    }

    /** See layBranch: how many cells round its course a branch has, and how many of a branch's first cells may be another's. */
    private static final int DRAIN_CLAIM = 2, DRAIN_CLAIM_FREE = 3;
    /**
     * See layBranch: a side branch up from a junction - not the river going on - that comes to its head within this many
     * cells is left out. It was a
     * single straight edge a hundred blocks long or less with a blunt end, standing off a river like a stub - and widened
     * to the river's width where a mountain river ran into its head, a square bay. The mountain rivers run into the river
     * itself instead.
     */
    private static final int DRAIN_LEAST_HEAD = 2;

    /** See DRAIN_LEAST_HEAD: whether the branch up from cell {@code c} comes to its head, with no junction, within {@code cells} cells. */
    private static boolean headWithin(int c, List<List<Integer>> above, int cells) {
        for (int k = 0; k < cells; k++) {
            final List<Integer> up = above.get(c);
            if (up == null || up.isEmpty()) return true;
            if (up.size() != 1) return false;
            c = up.get(0);
        }
        return false;
    }

    /** See drainage: smooth noise from -1 to 1 over the ground, the world's own, as value noise at three scales. */
    static double jitter(double x, double z, long seed) {
        return 0.5 * valueNoise(x / 256.0, z / 256.0, seed ^ 0x51ED270B27C3D1F5L)
                + 0.3 * valueNoise(x / 128.0, z / 128.0, seed ^ 0x2545F4914F6CDD1DL)
                + 0.2 * valueNoise(x / 64.0, z / 64.0, seed ^ 0x9E3779B97F4A7C15L);
    }

    static double valueNoise(double x, double z, long salt) {
        final int ix = Mth.floor(x), iz = Mth.floor(z);
        final double fx = x - ix, fz = z - iz, sx = fx * fx * (3.0 - 2.0 * fx), sz = fz * fz * (3.0 - 2.0 * fz);
        return Mth.lerp(sz, Mth.lerp(sx, lattice(ix, iz, salt), lattice(ix + 1, iz, salt)),
                Mth.lerp(sx, lattice(ix, iz + 1, salt), lattice(ix + 1, iz + 1, salt)));
    }

    private static double lattice(int x, int z, long salt) {
        final long v = it.unimi.dsi.fastutil.HashCommon.mix(salt ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL));
        return (v >>> 11) * 0x1.0p-53 * 2.0 - 1.0;
    }

    /**
     * In a realistic world, ground lower than this under the sea's level, the sea's water two blocks deep over it or more,
     * is sea to the rivers - their drainage and their deltas - whatever its biome, where it is wide: FLOODED_CELLS of the
     * drainage's cells in one stretch, or running into the sea proper or out past the grid (floodedSea). A terrain
     * generator's lowlands sink under the sea by the thousand blocks in land biomes, and a river ran out over them, its
     * delta spreading its arms like ribs over the sea floor. (Every cell of it the sea, a broad river ended in a pool in
     * the bottom of a valley fifty blocks wide, and a delta grew in the middle of the land.)
     */
    static final double FLOODED = -1.5;
    private static final int FLOODED_CELLS = 12;
    /** See FLOODED: so many cells of it in a row are a lake to a long river's course (RiverReaches); fewer, a marsh's pools. */
    static final int MARSH_MOST = 8;
    /** See generate: ground lower than this under the sea's level is water to a realistic world's deltas. */
    private static final double DELTA_DRY = -0.5;
    /**
     * See DELTA_DRY: ground so low counts as water within this many of the drainage's cells of the sea alone. A dip in a
     * plain at the sea's level three hundred blocks inland was the sea to a delta: its two arms ran twenty blocks out
     * into it and stopped on dry land, and the river, cut at the apex, ended in nothing.
     */
    private static final int DELTA_DRY_BY = 2;

    /** See drainage: its grid, in blocks - LandGrid.relief's, so every height is one sample. */
    private static final int DRAIN_CELL = 64;
    /** See drainage: the noise laid over the ground, in blocks either way. */
    private static final double DRAIN_JITTER = Double.parseDouble(System.getProperty("dynamicwaters.labDrainJitter", "10"));
    /** See drainage: how many cells' water makes a river (HIGH density), and a mouth so many times as much. */
    private static final double DRAIN_RIVER = Double.parseDouble(System.getProperty("dynamicwaters.labDrainRiver", "12"));
    private static final double DRAIN_MOUTH = 1.5;
    /**
     * DRAIN_COURSE: a river is laid only where its longest course, from its mouth up to its farthest head, is this many
     * blocks (at the density of HIGH; by the square root of a river's cells at the others). Every cape and bay had a
     * stream of a few hundred blocks of its own with no branch: half of all the rivers were shorter than 600 blocks, and
     * three in four had none.
     */
    private static final double DRAIN_COURSE = 700.0;
    /**
     * DRAIN_HEAD: a river begins where DRAIN_RIVER cells' water has gathered, but the river that runs there comes from
     * further up: each head goes on up the way the most water comes down, to where this many cells' has. It ended where
     * the water for a river ran out, a few hundred blocks inland, the land above it empty.
     */
    private static final double DRAIN_HEAD = 4.0;
    /**
     * DRAIN_SIDE: a river that has run DRAIN_SIDE_EVERY cells with no branch takes in the next stream that gathers this
     * many cells' water and is DRAIN_SIDE_LEAST cells long, up to where DRAIN_LEAST cells' has gathered: a long river
     * with none to its head looked like a canal.
     */
    private static final double DRAIN_SIDE = 8.0;
    private static final int DRAIN_SIDE_EVERY = 12, DRAIN_SIDE_LEAST = 4;
    private static final double DRAIN_LEAST = 3.0;
    /** See drainage: an edge's length, in cells, but where a junction comes sooner. */
    private static final int DRAIN_STEP = 2;
    private static final int[] NEAR_X = { 1, -1, 0, 0, 1, 1, -1, -1 }, NEAR_Z = { 0, 0, 1, -1, 1, -1, 1, -1 };

    /**
     * Widths by catchment (Config.LowlandRiverStyle.REALISTIC): an edge is as wide as the length of river above its lower
     * end, its own and every branch's that runs into it - CATCHMENT_NARROWEST at a source, growing as the square root of
     * that length, to MAX_WIDTH at CATCHMENT_FULL blocks of river. A river grows with every branch it gathers, and its
     * upper reaches and small rivers stay narrow. Classic widths reached their full width four steps below any source,
     * a few hundred blocks: three quarters of the rivers' length was as wide as the widest. {@code widest}: MAX_WIDTH, or a
     * long river's LONG_WIDTH, which goes on widening with what it gathers (LongSystem).
     */
    private static void catchmentWidths(List<RiverGraphEdge> edges, int widest) {
        final Map<RiverGraphEdge, List<RiverGraphEdge>> above = new java.util.IdentityHashMap<>();
        for (RiverGraphEdge e : edges) {
            final RiverGraphEdge d = e.drainEdge();
            if (d != null) above.computeIfAbsent(d, k -> new java.util.ArrayList<>()).add(e);
        }
        final Map<RiverGraphEdge, Double> catchment = new java.util.IdentityHashMap<>();
        for (RiverGraphEdge e : edges) {
            final double c = catchment(e, above, catchment);
            e.width = (int) Math.round(Mth.clamp(catchmentWidth(c), CATCHMENT_NARROWEST, widest));
            e.breathe(true);
        }
    }

    /** See catchmentWidths: how wide {@code gathered} blocks of river make it, with no end to it. */
    static double catchmentWidth(double gathered) {
        return CATCHMENT_NARROWEST + (RiverGraphEdge.MAX_WIDTH - CATCHMENT_NARROWEST) * Math.sqrt(gathered / CATCHMENT_FULL);
    }

    private static double catchment(RiverGraphEdge e, Map<RiverGraphEdge, List<RiverGraphEdge>> above,
            Map<RiverGraphEdge, Double> known) {
        final Double k = known.get(e);
        if (k != null) return k;
        double sum = Math.hypot(e.source().x() - e.drain().x(), e.source().y() - e.drain().y());
        for (RiverGraphEdge u : above.getOrDefault(e, List.of())) sum += catchment(u, above, known);
        known.put(e, sum);
        return sum;
    }

    /** See catchmentWidths. */
    private static final int CATCHMENT_NARROWEST = Integer.getInteger("dynamicwaters.labWidthNarrowest", 3);
    private static final double CATCHMENT_FULL = Double.parseDouble(System.getProperty("dynamicwaters.labWidthFull", "5000"));

    /** Whether another of {@code ups}, the edges running into a vertex (null for none), is wider than {@code from}. */
    private static boolean joinsWider(List<RiverGraphEdge> ups, RiverGraphEdge from) {
        if (ups == null) return false;
        for (RiverGraphEdge u : ups) {
            if (u != from && u.width > from.width) return true;
        }
        return false;
    }

    private static void annotateNetwork(List<RiverGraphEdge> edges, int widest) {
        final Map<RiverInstance.Vertex, RiverGraphEdge> bySource = new HashMap<>();
        for (RiverGraphEdge edge : edges) {
            bySource.put(edge.source(), edge);
        }
        for (RiverGraphEdge edge : edges) {
            edge.linkToDrain(bySource.get(edge.drain()));
        }

        if (style == com.AdamNew.dynamicwaters.Config.LowlandRiverStyle.REALISTIC) {
            catchmentWidths(edges, widest);
        } else {
            for (RiverGraphEdge edge : edges) {
                if (!edge.sourceEdge()) {
                    int width = RiverGraphEdge.MIN_WIDTH;
                    RiverGraphEdge cursor = edge;
                    while (cursor != null) {
                        cursor.width = Math.max(cursor.width, width);
                        cursor = cursor.drainEdge();
                        // Full width four steps from a source, as it always was.
                        width = Math.min(width + RiverGraphEdge.WIDTH_STEP, RiverGraphEdge.MAX_WIDTH);
                    }
                }
            }
        }
        // See RiverGraphEdge.headEdge.
        final double reach = HydrologyManager.headReach();
        final Map<RiverGraphEdge, List<RiverGraphEdge>> upstream = new java.util.IdentityHashMap<>();
        for (RiverGraphEdge edge : edges) {
            edge.head = edge.sourceEdge() ? null : edge;
            if (edge.drainEdge() != null) upstream.computeIfAbsent(edge.drainEdge(), k -> new java.util.ArrayList<>()).add(edge);
        }
        for (RiverGraphEdge head : edges) {
            if (head.sourceEdge()) continue;
            RiverGraphEdge from = head;
            for (RiverGraphEdge e = head.drainEdge(); e != null; from = e, e = e.drainEdge()) {
                final double d = Math.hypot(e.source().x() - head.source().x(), e.source().y() - head.source().y());
                if (d >= reach) break;
                // Not where the head runs into a wider river as its tributary: the river below is that one's, and
                // tapered from the head's source it narrowed to a stream's width for a hundred blocks past the
                // junction.
                if (joinsWider(upstream.get(e), from)) break;
                if (e.head == null
                        || d > Math.hypot(e.source().x() - e.head.source().x(), e.source().y() - e.head.source().y())) {
                    e.head = head;
                }
            }
        }
    }

    /**
     * MultiParallelBuilder subclass whose legality check is "on land, and
     * monotonically further from the ocean".
     */
    private static final class RegionRiverGenerator extends RiverInstance.MultiParallelBuilder {
        private final OceanField field;
        final long seed;
        final ChunkGenerator generator;
        final RandomState randomState;

        RegionRiverGenerator(OceanField field, long seed, ChunkGenerator generator, RandomState randomState) {
            this.field = field;
            this.seed = seed;
            this.generator = generator;
            this.randomState = randomState;
        }

        /** See terrain.RiverChance: whether a river may run at (x, z) by the biome there. */
        boolean allows(double x, double z) {
            return com.AdamNew.dynamicwaters.terrain.RiverChance.lowlandAllows(x, z, seed, generator, randomState);
        }

        @Override
        protected boolean isLegal(RiverInstance.Vertex prev, RiverInstance.Vertex vertex) {
            if (vertex.distance() > 3) {
                if (!field.isLand(round(prev.x()), round(prev.y()))) {
                    return false;
                }
            }

            // Nothing of the neighbouring regions' rivers: a region's rivers grow alike whatever is
            // built round it (Raw), and meet the neighbours' in generate - see NEIGHBOUR_ROOM.
            if (vertex.distance() > 3) {
                if (!field.isLand(round(vertex.x()), round(vertex.y()))) {
                    return true;
                }
                // Not into the land its biome keeps rivers out of (Config.BIOME_WATER_CHANCE).
                if (!allows(vertex.x(), vertex.y())) return false;
                final int prevDist = field.distanceToOcean(round(prev.x()), round(prev.y()));
                final int nextDist = field.distanceToOcean(round(vertex.x()), round(vertex.y()));
                return nextDist >= prevDist || nextDist >= 12;
            }

            return true;
        }

        private static int round(double v) {
            return (int) Math.round(v);
        }
    }

    /**
     * The land at the points of the regions' sampling grid, SAMPLE_STEP apart: what the biome there is not an ocean. Kept
     * by squares of 8 x 8 points, a bit each, for regions' fields lie over each other by their halos - with long rivers
     * most of one is in its neighbours' - and under a heavy terrain generator every biome is costly.
     */
    public static final class LandGrid {
        private static final int SIDE = 8;
        /** See relief: the grid its heights are sampled on, in blocks. */
        private static final int RELIEF_CELL = 64;

        private final java.util.concurrent.ConcurrentHashMap<Long, Long> squares = new java.util.concurrent.ConcurrentHashMap<>();
        private final java.util.concurrent.ConcurrentHashMap<Long, Short> reliefCorners = new java.util.concurrent.ConcurrentHashMap<>();

        /**
         * The ground's height over the sea at (x, z) as the drainage reads it (drainage): the generator's surface,
         * nothing carved, sampled once a world every RELIEF_CELL blocks where a river comes near, and taken between the
         * samples bilinearly - a river's step is long, and a hill smaller than the grid is no obstacle to it.
         */
        double relief(double x, double z, ChunkGenerator generator, RandomState randomState) {
            final double fx = x / RELIEF_CELL, fz = z / RELIEF_CELL;
            final int cx = Mth.floor(fx), cz = Mth.floor(fz);
            final double tx = fx - cx, tz = fz - cz;
            final double h00 = corner(cx, cz, generator, randomState), h10 = corner(cx + 1, cz, generator, randomState);
            final double h01 = corner(cx, cz + 1, generator, randomState), h11 = corner(cx + 1, cz + 1, generator, randomState);
            return Mth.lerp(tz, Mth.lerp(tx, h00, h10), Mth.lerp(tx, h01, h11));
        }

        private double corner(int cx, int cz, ChunkGenerator generator, RandomState randomState) {
            final long key = it.unimi.dsi.fastutil.HashCommon.mix(RiverMathUtils.pack(cx, cz));
            final Short known = reliefCorners.get(key);
            if (known != null) return known;
            final int h = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.surfaceAt(cx * RELIEF_CELL, cz * RELIEF_CELL,
                    generator, randomState) - generator.getSeaLevel();
            final short s = (short) Mth.clamp(h, Short.MIN_VALUE, Short.MAX_VALUE);
            reliefCorners.put(key, s);
            return s;
        }

        /** The land of {@code cols} by {@code rows} points from the grid's point (gx0, gz0) on, row by row. */
        private boolean[] window(int gx0, int gz0, int cols, int rows, ChunkGenerator generator, RandomState randomState) {
            final int qx0 = Math.floorDiv(gx0, SIDE), qx1 = Math.floorDiv(gx0 + cols - 1, SIDE);
            final int qz0 = Math.floorDiv(gz0, SIDE), qz1 = Math.floorDiv(gz0 + rows - 1, SIDE);
            final int nqx = qx1 - qx0 + 1, nqz = qz1 - qz0 + 1;
            final long[] bits = new long[nqx * nqz];
            final int[] missing = new int[nqx * nqz];
            int n = 0;
            for (int k = 0; k < bits.length; k++) {
                final Long known = squares.get(RiverMathUtils.pack(qx0 + k % nqx, qz0 + k / nqx));
                if (known != null) bits[k] = known;
                else missing[n++] = k;
            }
            // Over the height sampler's threads: on one, a region's points took minutes on a heavy terrain generator,
            // and every chunk waited on it.
            com.AdamNew.dynamicwaters.terrain.CoarseHeightField.forEachParallel(n, m -> {
                final int k = missing[m], qx = qx0 + k % nqx, qz = qz0 + k / nqx;
                long square = 0L;
                for (int b = 0; b < SIDE * SIDE; b++) {
                    final int x = (qx * SIDE + b % SIDE) * SAMPLE_STEP, z = (qz * SIDE + b / SIDE) * SAMPLE_STEP;
                    if (!HydrologyManager.isOceanBiomeAt(generator, x, z, randomState)) square |= 1L << b;
                }
                bits[k] = square;
                squares.put(RiverMathUtils.pack(qx, qz), square);
            });
            final boolean[] land = new boolean[cols * rows];
            for (int j = 0; j < rows; j++) {
                final int gz = gz0 + j, row = (Math.floorDiv(gz, SIDE) - qz0) * nqx, bz = Math.floorMod(gz, SIDE) * SIDE;
                for (int i = 0; i < cols; i++) {
                    final int gx = gx0 + i;
                    land[j * cols + i] = (bits[row + Math.floorDiv(gx, SIDE) - qx0] >>> (bz + Math.floorMod(gx, SIDE)) & 1L) != 0L;
                }
            }
            return land;
        }
    }

    /**
     * A coarse, on-demand land/ocean/distance-to-ocean field over a rectangular
     * block-space window, sampled by
     * probing the chunk generator's base height. This is the derived stand-in for
     * TFC's precomputed Region.Point
     * data described in the class-level comment above.
     */
    private static final class OceanField {
        static OceanField sample(long regionKey, int originX, int originZ, int width, int depth,
                ChunkGenerator generator, RandomState randomState, LandGrid grid) {
            LoadingProgressTracker.setProgress(regionKey, 0, "Scanning terrain (Biomes)...");
            LoadingProgressTracker.isGenerating = true;
            final int cols = (width + SAMPLE_STEP - 1) / SAMPLE_STEP + 1;
            final int rows = (depth + SAMPLE_STEP - 1) / SAMPLE_STEP + 1;
            return new OceanField(originX, originZ, cols, rows,
                    grid.window(Math.floorDiv(originX, SAMPLE_STEP), Math.floorDiv(originZ, SAMPLE_STEP), cols, rows, generator, randomState));
        }

        private final int originX, originZ, cols, rows;
        private final boolean[] land;
        private int[] distanceToOcean;

        private OceanField(int originX, int originZ, int cols, int rows, boolean[] land) {
            this.originX = originX;
            this.originZ = originZ;
            this.cols = cols;
            this.rows = rows;
            this.land = land;
        }

        boolean isLand(int blockX, int blockZ) {
            final int idx = index(blockX, blockZ);
            return idx >= 0 && land[idx];
        }

        boolean isShore(int blockX, int blockZ) {
            if (!isLand(blockX, blockZ))
                return false;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0)
                        continue;
                    if (!isLand(blockX + dx * SAMPLE_STEP, blockZ + dz * SAMPLE_STEP))
                        return true;
                }
            }
            return false;
        }

        /**
         * @return BFS distance in sample-steps to the nearest ocean cell, or -1 if this
         *         cell is out of bounds.
         */
        int distanceToOcean(int blockX, int blockZ) {
            final int idx = index(blockX, blockZ);
            return idx >= 0 ? distanceToOcean[idx] : -1;
        }

        void computeDistanceToOcean(long regionKey) {
            LoadingProgressTracker.setProgress(regionKey, 25, "Calculating distance to oceans...");
            distanceToOcean = new int[cols * rows];
            java.util.Arrays.fill(distanceToOcean, -1);

            final int[] queue = new int[land.length];
            int head = 0, tail = 0;
            for (int i = 0; i < land.length; i++) {
                if (!land[i]) {
                    distanceToOcean[i] = 0;
                    queue[tail++] = i;
                }
            }
            while (head < tail) {
                final int idx = queue[head++];
                final int x = idx % cols, z = idx / cols;
                final int nextDist = distanceToOcean[idx] + 1;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dz == 0)
                            continue;
                        final int nx = x + dx, nz = z + dz;
                        if (nx < 0 || nx >= cols || nz < 0 || nz >= rows)
                            continue;
                        final int nIdx = nz * cols + nx;
                        if (distanceToOcean[nIdx] == -1) {
                            distanceToOcean[nIdx] = nextDist;
                            queue[tail++] = nIdx;
                        }
                    }
                }
            }
        }

        private int index(int blockX, int blockZ) {
            final int i = Math.round((float) (blockX - originX) / SAMPLE_STEP);
            final int j = Math.round((float) (blockZ - originZ) / SAMPLE_STEP);
            if (i < 0 || i >= cols || j < 0 || j >= rows)
                return -1;
            return j * cols + i;
        }
    }
}
