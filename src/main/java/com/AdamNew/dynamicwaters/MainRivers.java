/*
 * Part of Dynamic Waters. Not adapted from any TFC file directly, but glues
 * together river/RiverNetworkBuilder.java, river/RiverPartition.java and
 * FastConcurrentCache.java, all three of which are Derivative Works of
 * TerraFirmaCraft (EUPL v1.2) - see the notices in those files.
 *
 * Written by AdamNew, 2026-07-13.
 *
 * Wired into NoiseChunkGeneratorMixin: prefetchAround() runs at the NOISE stage (fillFromNoise HEAD) to
 * build regions in the background, and findNearest() is queried from applyCarvers. Building a region
 * synchronously on a decoration-stage thread (the old behaviour) is what caused the 0% worldgen freeze -
 * prefetchAround() exists specifically so that almost never happens anymore.
 */

package com.AdamNew.dynamicwaters;

import java.util.List;
import com.AdamNew.dynamicwaters.river.RiverGraphEdge;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentHashMap.KeySetView;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.jetbrains.annotations.Nullable;

import com.AdamNew.dynamicwaters.river.LongRivers;
import com.AdamNew.dynamicwaters.river.RiverFlow;

import com.AdamNew.dynamicwaters.river.RiverMathUtils;
import com.AdamNew.dynamicwaters.river.RiverContext;
import com.AdamNew.dynamicwaters.river.RiverPartition;
import com.AdamNew.dynamicwaters.river.RiverNetworkBuilder;

public final class MainRivers
{
    public static final int REGION_SIZE = HydrologyManager.REGION_SIZE;

    private static volatile long worldSeed = 0;

    private static volatile ConcurrentHashMap<Long, List<RiverGraphEdge>> regionCache = new ConcurrentHashMap<>();
    private static volatile RiverPartition partition = new RiverPartition();
    private static final ConcurrentHashMap<Long, Object> REGION_LOCKS = new ConcurrentHashMap<>();

    private static volatile ConcurrentHashMap<Long, CompletableFuture<RiverNetworkBuilder.Raw>> grown = new ConcurrentHashMap<>();

    private static volatile RiverNetworkBuilder.LandGrid land = new RiverNetworkBuilder.LandGrid();
    private static volatile ConcurrentHashMap<Long, CompletableFuture<List<RiverGraphEdge>>> building = new ConcurrentHashMap<>();

    private static volatile Longs longs = new Longs();

    private static final class Longs
    {
        final ConcurrentHashMap<Long, CompletableFuture<java.util.Optional<LongRivers.Trunk>>> trunks = new ConcurrentHashMap<>();
        final ConcurrentHashMap<Long, CompletableFuture<RiverNetworkBuilder.LongSystem>> systems = new ConcurrentHashMap<>();
    }

    private static long regionKey(int rx, int rz)
    {
        return it.unimi.dsi.fastutil.HashCommon.mix(RiverMathUtils.pack(rx, rz));
    }

    private static int queryRadius()
    {
        return Mth.ceil(RiverNetworkBuilder.queryReach() / (float) REGION_SIZE);
    }

    public static int sendRadius()
    {
        return queryRadius();
    }

    private static final int PREFETCH_THREADS = 2, LOADING_THREADS = 6;

    private static final ThreadPoolExecutor PREFETCH_POOL = new ThreadPoolExecutor(PREFETCH_THREADS, PREFETCH_THREADS, 0L,
        TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(), new ThreadFactory()
    {
        private final AtomicInteger count = new AtomicInteger();

        @Override
        public Thread newThread(Runnable r)
        {
            final Thread t = new Thread(r, "DynamicWaters-RegionPrefetch-" + count.incrementAndGet());
            t.setDaemon(true);
            return t;
        }
    });

    private static volatile KeySetView<Long, Boolean> inFlight = ConcurrentHashMap.newKeySet();

    private MainRivers() {}

    public static void setSeed(long seed)
    {
        if (worldSeed != seed)
        {
            worldSeed = seed;
            clearCaches();
        }
    }

    private static volatile int clears;

    public static int clears()
    {
        return clears;
    }

    private static final java.util.concurrent.atomic.AtomicInteger changes = new java.util.concurrent.atomic.AtomicInteger();

    public static int changes()
    {
        return changes.get();
    }

    public static void clearCaches()
    {
        clears++;
        regionCache = new ConcurrentHashMap<>();
        partition = new RiverPartition();
        REGION_LOCKS.clear();
        grown = new ConcurrentHashMap<>();
        land = new RiverNetworkBuilder.LandGrid();
        building = new ConcurrentHashMap<>();
        longs = new Longs();
        inFlight = ConcurrentHashMap.newKeySet();
        changes.incrementAndGet();
        LowlandLevels.forget();
    }

    public static void prefetchAround(int blockX, int blockZ,
        ChunkGenerator generator, LevelHeightAccessor level, RandomState randomState)
    {
        if (!com.AdamNew.dynamicwaters.Config.dynamicNormalRivers() || !HydrologyManager.terrainRivers()) return;

        final int homeRx = Math.floorDiv(blockX, REGION_SIZE);
        final int homeRz = Math.floorDiv(blockZ, REGION_SIZE);
        final int radius = queryRadius();
        begin(homeRx - radius, homeRz - radius, homeRx + radius, homeRz + radius, generator, level, randomState);
    }

    public static void begin(int rx0, int rz0, int rx1, int rz1,
        ChunkGenerator generator, LevelHeightAccessor level, RandomState randomState)
    {
        if (!com.AdamNew.dynamicwaters.Config.dynamicNormalRivers() || !HydrologyManager.terrainRivers()) return;

        final ConcurrentHashMap<Long, List<RiverGraphEdge>> cache = regionCache;
        final ConcurrentHashMap<Long, CompletableFuture<List<RiverGraphEdge>>> builds = building;
        final KeySetView<Long, Boolean> queued = inFlight;
        for (int x = rx0; x <= rx1; x++)
        {
            for (int z = rz0; z <= rz1; z++)
            {
                final int rx = x, rz = z;
                final long key = regionKey(rx, rz);
                if (cache.containsKey(key) || builds.containsKey(key)) continue;
                if (!queued.add(key)) continue;

                PREFETCH_POOL.submit(() -> {
                    try
                    {
                        if (!builds.containsKey(key)) getRegion(rx, rz, generator, level, randomState);
                    }
                    finally
                    {
                        queued.remove(key);
                    }
                });
            }
        }
    }

    static void loading(boolean on)
    {
        if (on)
        {
            PREFETCH_POOL.setMaximumPoolSize(LOADING_THREADS);
            PREFETCH_POOL.setCorePoolSize(LOADING_THREADS);
        }
        else
        {
            PREFETCH_POOL.setCorePoolSize(PREFETCH_THREADS);
            PREFETCH_POOL.setMaximumPoolSize(PREFETCH_THREADS);
        }
    }

    public static void buildRegions(int rx0, int rz0, int rx1, int rz1,
        ChunkGenerator generator, LevelHeightAccessor level, RandomState randomState)
    {
        final ConcurrentHashMap<Long, List<RiverGraphEdge>> cache = regionCache;
        final ConcurrentHashMap<Long, CompletableFuture<List<RiverGraphEdge>>> builds = building;
        for (int rz = rz0; rz <= rz1; rz++)
        {
            for (int rx = rx0; rx <= rx1; rx++)
            {
                final long key = regionKey(rx, rz);
                if (!cache.containsKey(key) && !builds.containsKey(key)) getRegion(rx, rz, generator, level, randomState);
            }
        }
        for (int rz = rz0; rz <= rz1; rz++)
        {
            for (int rx = rx0; rx <= rx1; rx++) getRegion(rx, rz, generator, level, randomState);
        }
    }

    public static int builtRegionCount() {
        return regionCache.size();
    }

    public static boolean builtAround(double x, double z)
    {
        if (!com.AdamNew.dynamicwaters.Config.dynamicNormalRivers() || !HydrologyManager.terrainRivers()) return true;
        final int homeRx = Math.floorDiv((int) Math.floor(x), REGION_SIZE);
        final int homeRz = Math.floorDiv((int) Math.floor(z), REGION_SIZE);
        final int radius = queryRadius();
        final ConcurrentHashMap<Long, List<RiverGraphEdge>> cache = regionCache;
        for (int drx = -radius; drx <= radius; drx++)
        {
            for (int drz = -radius; drz <= radius; drz++)
            {
                if (!cache.containsKey(regionKey(homeRx + drx, homeRz + drz))) return false;
            }
        }
        return true;
    }

    public static List<RiverGraphEdge> builtRegion(int rx, int rz) {
        return regionCache.get(regionKey(rx, rz));
    }

    public static List<RiverGraphEdge> getRegion(int rx, int rz,
        ChunkGenerator generator, LevelHeightAccessor level, RandomState randomState)
    {
        final ConcurrentHashMap<Long, List<RiverGraphEdge>> cache = regionCache;
        final long key = regionKey(rx, rz);
        List<RiverGraphEdge> cached = cache.get(key);
        if (cached != null) return cached;

        if (generator == null || randomState == null) return java.util.Collections.emptyList();

        if (!HydrologyManager.terrainRivers()) return java.util.Collections.emptyList();

        final ConcurrentHashMap<Long, CompletableFuture<List<RiverGraphEdge>>> builds = building;

        final ConcurrentHashMap<Long, CompletableFuture<RiverNetworkBuilder.Raw>> rivers = grown;
        final RiverNetworkBuilder.LandGrid ground = land;
        final Longs far = longs;
        final CompletableFuture<List<RiverGraphEdge>> mine = new CompletableFuture<>();
        final CompletableFuture<List<RiverGraphEdge>> theirs = builds.putIfAbsent(key, mine);
        if (theirs != null) return theirs.join();
        boolean wasGenerating = HydrologyManager.isGeneratingRivers();
        try
        {
            HydrologyManager.setGeneratingRivers(true);
            final int rings = RiverNetworkBuilder.neighbourRings(REGION_SIZE);

            for (int dx = -rings; dx <= rings; dx++)
            {
                for (int dz = -rings; dz <= rings; dz++)
                {
                    if (!rivers.containsKey(regionKey(rx + dx, rz + dz))) grow(rivers, ground, far, rx + dx, rz + dz, generator, randomState);
                }
            }
            final RiverNetworkBuilder.Raw own = grow(rivers, ground, far, rx, rz, generator, randomState);
            final RiverNetworkBuilder.Raw[] around = new RiverNetworkBuilder.Raw[(2 * rings + 1) * (2 * rings + 1) - 1];
            int n = 0;
            for (int dx = -rings; dx <= rings; dx++)
            {
                for (int dz = -rings; dz <= rings; dz++)
                {
                    if (dx != 0 || dz != 0) around[n++] = grow(rivers, ground, far, rx + dx, rz + dz, generator, randomState);
                }
            }
            final List<RiverNetworkBuilder.LongSystem> systems = systemsNear(far, ground, rx, rz, generator, randomState);
            List<RiverGraphEdge> edges = RiverNetworkBuilder.generate(rx, rz, worldSeed,
                generator, randomState, own, around, systems);
            if (!systems.isEmpty())
            {
                edges = new java.util.ArrayList<>(edges);
                for (RiverNetworkBuilder.LongSystem s : systems)
                {
                    for (RiverGraphEdge e : s.edges())
                    {
                        if (Math.floorDiv(Mth.floor(e.source().x()), REGION_SIZE) == rx
                            && Math.floorDiv(Mth.floor(e.source().y()), REGION_SIZE) == rz) edges.add(e);
                    }
                }
            }
            final List<RiverGraphEdge> published = publish(cache, key, edges);
            mine.complete(published);
            builds.remove(key, mine);
            return published;
        }
        catch (Throwable t)
        {
            builds.remove(key, mine);
            mine.completeExceptionally(t);
            throw t;
        }
        finally
        {
            HydrologyManager.setGeneratingRivers(wasGenerating);
        }
    }

    private static RiverNetworkBuilder.Raw grow(ConcurrentHashMap<Long, CompletableFuture<RiverNetworkBuilder.Raw>> all,
        RiverNetworkBuilder.LandGrid ground, Longs far, int rx, int rz, ChunkGenerator generator, RandomState randomState)
    {
        final long key = regionKey(rx, rz);
        final CompletableFuture<RiverNetworkBuilder.Raw> mine = new CompletableFuture<>();
        final CompletableFuture<RiverNetworkBuilder.Raw> theirs = all.putIfAbsent(key, mine);
        if (theirs != null) return theirs.join();
        try
        {
            final int halo = RiverNetworkBuilder.halo(), side = REGION_SIZE + 2 * halo;
            final int x0 = rx * REGION_SIZE - halo, z0 = rz * REGION_SIZE - halo;
            final RiverNetworkBuilder.Raw raw = RiverNetworkBuilder.grow(rx, rz, worldSeed, REGION_SIZE,
                generator, randomState, ground, trunksOver(far, ground, x0, z0, x0 + side, z0 + side, generator, randomState));
            mine.complete(raw);
            return raw;
        }
        catch (Throwable t)
        {
            all.remove(key, mine);
            mine.completeExceptionally(t);
            throw t;
        }
    }

    private static List<LongRivers.Trunk> trunksOver(Longs far, RiverNetworkBuilder.LandGrid ground, int x0, int z0, int x1, int z1,
        ChunkGenerator generator, RandomState randomState)
    {
        final Config.LongRivers often = RiverNetworkBuilder.longRivers();
        if (often == Config.LongRivers.OFF || generator == null || randomState == null) return List.of();
        final List<LongRivers.Trunk> out = new java.util.ArrayList<>();
        for (int cx = LongRivers.cellOf(x0, worldSeed); cx <= LongRivers.cellOf(x1, worldSeed); cx++)
        {
            for (int cz = LongRivers.cellOf(z0, worldSeed); cz <= LongRivers.cellOf(z1, worldSeed); cz++)
            {
                trunkOf(far, ground, cx, cz, often, generator, randomState).ifPresent(out::add);
            }
        }
        return out;
    }

    private static java.util.Optional<LongRivers.Trunk> trunkOf(Longs far, RiverNetworkBuilder.LandGrid ground, int cx, int cz,
        Config.LongRivers often, ChunkGenerator generator, RandomState randomState)
    {
        return once(far.trunks, regionKey(cx, cz), () -> java.util.Optional.ofNullable(
            LongRivers.find(cx, cz, worldSeed, often, ground, generator, randomState)));
    }

    public static double[] nearestLong(LongRivers.Sight what, double x, double z, int rings, ChunkGenerator generator,
        RandomState randomState)
    {
        final Config.LongRivers often = RiverNetworkBuilder.longRivers();
        if (often == Config.LongRivers.OFF || !HydrologyManager.terrainRivers()) return null;
        final Longs far = longs;
        final RiverNetworkBuilder.LandGrid ground = land;
        final int hx = LongRivers.cellOf(Mth.floor(x), worldSeed), hz = LongRivers.cellOf(Mth.floor(z), worldSeed);
        final boolean wasGenerating = HydrologyManager.isGeneratingRivers();
        double[] best = null;
        double bestSq = Double.MAX_VALUE;
        try
        {
            HydrologyManager.setGeneratingRivers(true);
            for (int ring = 0; ring <= rings; ring++)
            {
                final double in = Math.min(
                    Math.min(x - LongRivers.startOf(hx - ring + 1, worldSeed), LongRivers.startOf(hx + ring, worldSeed) - x),
                    Math.min(z - LongRivers.startOf(hz - ring + 1, worldSeed), LongRivers.startOf(hz + ring, worldSeed) - z));
                if (best != null && ring > 0 && Math.sqrt(bestSq) <= in) break;
                for (int cx = hx - ring; cx <= hx + ring; cx++)
                {
                    for (int cz = hz - ring; cz <= hz + ring; cz++)
                    {
                        if (Math.max(Math.abs(cx - hx), Math.abs(cz - hz)) != ring) continue;
                        final LongRivers.Trunk t = trunkOf(far, ground, cx, cz, often, generator, randomState).orElse(null);
                        final double[] at = t == null ? null : LongRivers.nearest(t, what, x, z);
                        if (at == null) continue;
                        final double d = (at[0] - x) * (at[0] - x) + (at[1] - z) * (at[1] - z);
                        if (d >= bestSq) continue;
                        bestSq = d;
                        best = at;
                    }
                }
            }
        }
        finally
        {
            HydrologyManager.setGeneratingRivers(wasGenerating);
        }
        return best;
    }

    private static List<RiverNetworkBuilder.LongSystem> systemsNear(Longs far, RiverNetworkBuilder.LandGrid ground, int rx, int rz,
        ChunkGenerator generator, RandomState randomState)
    {
        final int reach = RiverNetworkBuilder.longReach(), out = reach + RiverNetworkBuilder.LONG_ROOM;
        final int x0 = rx * REGION_SIZE, z0 = rz * REGION_SIZE, x1 = x0 + REGION_SIZE, z1 = z0 + REGION_SIZE;
        final List<RiverNetworkBuilder.LongSystem> near = new java.util.ArrayList<>();
        for (LongRivers.Trunk t : trunksOver(far, ground, x0 - out, z0 - out, x1 + out, z1 + out, generator, randomState))
        {
            final int[] b = RiverNetworkBuilder.longBox(t);
            if (b[0] > x1 + reach || b[2] < x0 - reach || b[1] > z1 + reach || b[3] < z0 - reach) continue;
            near.add(once(far.systems, regionKey(t.cellX(), t.cellZ()), () -> RiverNetworkBuilder.growLong(t,
                trunksOver(far, ground, b[0], b[1], b[2], b[3], generator, randomState), worldSeed, generator, randomState, ground)));
        }
        return near;
    }

    private static <T> T once(ConcurrentHashMap<Long, CompletableFuture<T>> all, long key, java.util.function.Supplier<T> work)
    {
        final CompletableFuture<T> mine = new CompletableFuture<>();
        final CompletableFuture<T> theirs = all.putIfAbsent(key, mine);
        if (theirs != null) return theirs.join();
        try
        {
            final T value = work.get();
            mine.complete(value);
            return value;
        }
        catch (Throwable t)
        {
            all.remove(key, mine);
            mine.completeExceptionally(t);
            throw t;
        }
    }

    public static void cacheRegion(int rx, int rz, List<RiverGraphEdge> edges) {
        publish(regionCache, regionKey(rx, rz), edges);
    }

    private static List<RiverGraphEdge> publish(ConcurrentHashMap<Long, List<RiverGraphEdge>> cache, long key,
        List<RiverGraphEdge> edges)
    {
        final Object lock = REGION_LOCKS.computeIfAbsent(key, k -> new Object());
        synchronized (lock)
        {
            final List<RiverGraphEdge> already = cache.get(key);
            if (already != null) return already;
            final RiverPartition p = partition;
            for (RiverGraphEdge edge : edges)
            {
                p.insert(edge);
            }
            changes.incrementAndGet();
            cache.put(key, edges);
            return edges;
        }
    }

    public static List<RiverGraphEdge> riversAt(double x, double z)
    {
        if (!com.AdamNew.dynamicwaters.Config.dynamicNormalRivers()) return java.util.Collections.emptyList();
        return partition.get((int) Math.floor(x), (int) Math.floor(z));
    }

    public static void buildForNearest(double x, double z,
        ChunkGenerator generator, LevelHeightAccessor level, RandomState randomState)
    {
        if (!com.AdamNew.dynamicwaters.Config.dynamicNormalRivers()) return;
        final int homeRx = Math.floorDiv((int) Math.floor(x), REGION_SIZE);
        final int homeRz = Math.floorDiv((int) Math.floor(z), REGION_SIZE);
        final int radius = queryRadius();

        final ConcurrentHashMap<Long, List<RiverGraphEdge>> cache = regionCache;
        final BuiltRound last = BUILT_ROUND.get();
        if (last.cache == cache && last.rx == homeRx && last.rz == homeRz && last.radius == radius) return;
        buildRegions(homeRx - radius, homeRz - radius, homeRx + radius, homeRz + radius, generator, level, randomState);
        if (generator == null || randomState == null) return;
        last.cache = cache;
        last.rx = homeRx;
        last.rz = homeRz;
        last.radius = radius;
    }

    private static final class BuiltRound
    {
        Object cache;
        int rx, rz, radius;
    }

    private static final ThreadLocal<BuiltRound> BUILT_ROUND = ThreadLocal.withInitial(BuiltRound::new);

    public static List<RiverGraphEdge> riversNearChunk(int startX, int startZ)
    {
        if (!com.AdamNew.dynamicwaters.Config.dynamicNormalRivers()) return java.util.Collections.emptyList();
        final RiverPartition p = partition;
        final List<RiverGraphEdge> out = new java.util.ArrayList<>();
        for (int dx = -RiverPartition.CELL_SIZE; dx <= RiverPartition.CELL_SIZE; dx += RiverPartition.CELL_SIZE)
        {
            for (int dz = -RiverPartition.CELL_SIZE; dz <= RiverPartition.CELL_SIZE; dz += RiverPartition.CELL_SIZE)
            {
                out.addAll(p.get(startX + dx, startZ + dz));
            }
        }
        return out;
    }

    private static final class ChunkNearest
    {
        RiverPartition partition;
        int version, cx, cz;

        RiverPartition askedPartition;
        int askedVersion, askedX, askedZ, asked;
        RiverGraphEdge[] edges = new RiverGraphEdge[0];
        int count;

        int[][] segs = new int[0][];
        int[] segCount = new int[0];

        void fill(RiverPartition p, int chunkX, int chunkZ)
        {
            version = p.version();
            partition = p;
            cx = chunkX;
            cz = chunkZ;
            final int startX = chunkX << 4, startZ = chunkZ << 4;
            final double mx = startX + 8.0, mz = startZ + 8.0;
            final double half = 8.0 * Math.sqrt(2.0);
            final java.util.List<RiverGraphEdge> all = this.all;
            all.clear();
            seen.clear();
            for (int dx = -RiverPartition.CELL_SIZE; dx <= RiverPartition.CELL_SIZE; dx += RiverPartition.CELL_SIZE)
            {
                for (int dz = -RiverPartition.CELL_SIZE; dz <= RiverPartition.CELL_SIZE; dz += RiverPartition.CELL_SIZE)
                {
                    for (RiverGraphEdge e : p.get(startX + dx, startZ + dz))
                    {
                        if (seen.put(e, Boolean.TRUE) == null) all.add(e);
                    }
                }
            }
            final int n = all.size();
            if (least.length < n) least = new double[n];
            double nearest = Double.MAX_VALUE;
            for (int k = 0; k < n; k++)
            {
                least[k] = Math.sqrt(all.get(k).fractal().intersectDistance(mx, mz));
                nearest = Math.min(nearest, least[k]);
            }
            if (edges.length < n)
            {
                edges = java.util.Arrays.copyOf(edges, n);
                segs = java.util.Arrays.copyOf(segs, n);
                segCount = new int[n];
            }
            count = 0;
            for (int k = 0; k < n; k++)
            {
                if (least[k] > nearest + 2.0 * half + CHUNK_SLACK) continue;
                final RiverGraphEdge e = all.get(k);
                final int segments = Math.max(0, e.fractal().segments.length / 2 - 1);
                int[] keep = segs[count];
                if (keep == null || keep.length < segments) keep = new int[segments];
                edges[count] = e;
                segs[count] = keep;
                segCount[count] = e.fractal().segmentsWithin(mx, mz, least[k] + 2.0 * half + CHUNK_SLACK, keep);
                count++;
            }
            for (int k = count; k < edges.length; k++) edges[k] = null;
            all.clear();
            seen.clear();
        }

        private final java.util.List<RiverGraphEdge> all = new java.util.ArrayList<>();
        private final java.util.IdentityHashMap<RiverGraphEdge, Boolean> seen = new java.util.IdentityHashMap<>();
        private double[] least = new double[0];

        double distanceSq(int k, double x, double z)
        {
            final double[] s = edges[k].fractal().segments;
            final int[] keep = segs[k];
            double min = Double.MAX_VALUE;
            for (int j = 0, m = segCount[k]; j < m; j++)
            {
                final int i = keep[j];
                final double d = RiverMathUtils.distancePointToLineSq(s[i], s[i + 1], s[i + 2], s[i + 3], x, z);
                if (d < min) min = d;
            }
            return min;
        }
    }

    private static final int FILL_ASKS = 3;

    private static final double CHUNK_SLACK = 1.0E-3;

    private static final ThreadLocal<ChunkNearest> CHUNK_NEAREST = ThreadLocal.withInitial(ChunkNearest::new);

    @Nullable
    public static List<RiverGraphEdge> getNearbyRivers(double x, double z)
    {
        if (!com.AdamNew.dynamicwaters.Config.dynamicNormalRivers()) return java.util.Collections.emptyList();

        final RiverPartition p = partition;
        List<RiverGraphEdge> results = new java.util.ArrayList<>();
        for (int dx = -RiverPartition.CELL_SIZE; dx <= RiverPartition.CELL_SIZE; dx += RiverPartition.CELL_SIZE)
        {
            for (int dz = -RiverPartition.CELL_SIZE; dz <= RiverPartition.CELL_SIZE; dz += RiverPartition.CELL_SIZE)
            {
                for (RiverGraphEdge candidate : p.get((int) Math.floor(x) + dx, (int) Math.floor(z) + dz))
                {
                    if (!results.contains(candidate))
                    {
                        results.add(candidate);
                    }
                }
            }
        }
        return results;
    }

    public static RiverContext findNearest(double x, double z,
        ChunkGenerator generator, LevelHeightAccessor level, RandomState randomState)
    {
        if (!com.AdamNew.dynamicwaters.Config.dynamicNormalRivers()) return null;

        buildForNearest(x, z, generator, level, randomState);

        RiverGraphEdge nearest = null;
        double nearestDistSq = Double.MAX_VALUE;
        final RiverPartition p = partition;
        final int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        final ChunkNearest chunk = CHUNK_NEAREST.get();
        final int version = p.version();
        if (chunk.partition != p || chunk.version != version || chunk.cx != bx >> 4 || chunk.cz != bz >> 4)
        {
            final boolean same = chunk.askedPartition == p && chunk.askedVersion == version && chunk.askedX == bx >> 4
                    && chunk.askedZ == bz >> 4;
            if (same && chunk.asked + 1 >= FILL_ASKS)
            {
                chunk.fill(p, bx >> 4, bz >> 4);
            }
            else
            {
                chunk.asked = same ? chunk.asked + 1 : 1;
                chunk.askedPartition = p;
                chunk.askedVersion = version;
                chunk.askedX = bx >> 4;
                chunk.askedZ = bz >> 4;

                for (int dx = -RiverPartition.CELL_SIZE; dx <= RiverPartition.CELL_SIZE; dx += RiverPartition.CELL_SIZE)
                {
                    for (int dz = -RiverPartition.CELL_SIZE; dz <= RiverPartition.CELL_SIZE; dz += RiverPartition.CELL_SIZE)
                    {
                        final List<RiverGraphEdge> cell = p.get(bx + dx, bz + dz);
                        for (int k = 0, n = cell.size(); k < n; k++)
                        {
                            final RiverGraphEdge candidate = cell.get(k);

                            if (candidate.fractal().boxDistanceSq(x, z) >= nearestDistSq) continue;
                            final double distSq = candidate.fractal().intersectDistance(x, z);
                            if (distSq < nearestDistSq)
                            {
                                nearestDistSq = distSq;
                                nearest = candidate;
                            }
                        }
                    }
                }
                return nearest == null ? null : context(nearest, x, z, nearestDistSq);
            }
        }
        for (int k = 0; k < chunk.count; k++)
        {
            final RiverGraphEdge candidate = chunk.edges[k];

            if (candidate.fractal().boxDistanceSq(x, z) >= nearestDistSq) continue;
            final double distSq = chunk.distanceSq(k, x, z);
            if (distSq < nearestDistSq)
            {
                nearestDistSq = distSq;
                nearest = candidate;
            }
        }

        return nearest == null ? null : context(nearest, x, z, nearestDistSq);
    }

    private static RiverContext context(RiverGraphEdge nearest, double x, double z, double distSq)
    {
        final RiverFlow flow = nearest.fractal().calculateFlow(x, z);
        final double widthSq = nearest.widthSq(x, z);
        return new RiverContext(nearest, flow, distSq, widthSq);
    }
}
