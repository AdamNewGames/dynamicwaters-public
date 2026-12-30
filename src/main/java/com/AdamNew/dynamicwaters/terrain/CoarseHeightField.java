package com.AdamNew.dynamicwaters.terrain;

import com.AdamNew.dynamicwaters.FastConcurrentCache;
import com.AdamNew.dynamicwaters.HydrologyManager;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

public final class CoarseHeightField {
    public static final int CELL_SHIFT = 3;
    public static final int CELL_SIZE = 1 << CELL_SHIFT;
    public static final int BLOCK_SHIFT = 4;
    public static final int BLOCK_CELLS = 1 << BLOCK_SHIFT;
    private static final int BLOCK_MASK = BLOCK_CELLS - 1;
    private static final int BLOCK_AREA = BLOCK_CELLS * BLOCK_CELLS;

    private static final int CACHE_BLOCKS = 16384;

    private static volatile FastConcurrentCache<short[]> blocks = new FastConcurrentCache<>(CACHE_BLOCKS);

    private static final int HEIGHT_THREADS = Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() / 2));

    private static final ExecutorService HEIGHT_POOL = Executors.newFixedThreadPool(HEIGHT_THREADS, new ThreadFactory() {
        private final AtomicInteger n = new AtomicInteger();

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "DynamicWaters-HeightSampler-" + n.incrementAndGet());
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        }
    });

    private CoarseHeightField() {
    }

    public static void reset() {
        blocks = new FastConcurrentCache<>(CACHE_BLOCKS);
    }

    public static int sample(int cellX, int cellZ, ChunkGenerator generator, RandomState randomState) {
        short[] b = block(cellX >> BLOCK_SHIFT, cellZ >> BLOCK_SHIFT, generator, randomState);
        return b[((cellZ & BLOCK_MASK) << BLOCK_SHIFT) | (cellX & BLOCK_MASK)];
    }

    public static void warm(double[] points, int count, ChunkGenerator generator, RandomState randomState) {
        final FastConcurrentCache<short[]> cache = blocks;
        final it.unimi.dsi.fastutil.longs.LongOpenHashSet seen = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        final List<int[]> missing = new ArrayList<>();
        for (int k = 0; k + 1 < count; k += 2) {
            final int i = net.minecraft.util.Mth.floor(points[k] / CELL_SIZE), j = net.minecraft.util.Mth.floor(points[k + 1] / CELL_SIZE);
            for (int bz = j >> BLOCK_SHIFT; bz <= (j + 1) >> BLOCK_SHIFT; bz++) {
                for (int bx = i >> BLOCK_SHIFT; bx <= (i + 1) >> BLOCK_SHIFT; bx++) {
                    if (seen.add(((long) bx << 32) | (bz & 0xFFFFFFFFL)) && cache.getIfPresent(bx, bz) == null) {
                        missing.add(new int[] { bx, bz });
                    }
                }
            }
        }
        forEachParallel(missing.size(), k -> {
            final int bx = missing.get(k)[0], bz = missing.get(k)[1];
            if (cache.getIfPresent(bx, bz) == null) cache.set(bx, bz, compute(bx, bz, generator, randomState));
        });
    }

    public static void fillWindow(int cx0, int cz0, int w, int h, float[] out,
            ChunkGenerator generator, RandomState randomState) {
        final int bx0 = cx0 >> BLOCK_SHIFT, bx1 = (cx0 + w - 1) >> BLOCK_SHIFT;
        final int bz0 = cz0 >> BLOCK_SHIFT, bz1 = (cz0 + h - 1) >> BLOCK_SHIFT;
        final FastConcurrentCache<short[]> cache = blocks;

        List<long[]> missing = new ArrayList<>();
        for (int bz = bz0; bz <= bz1; bz++) {
            for (int bx = bx0; bx <= bx1; bx++) {
                if (cache.getIfPresent(bx, bz) == null) {
                    missing.add(new long[] { bx, bz });
                }
            }
        }

        forEachParallel(missing.size(), k -> {
            final int bx = (int) missing.get(k)[0], bz = (int) missing.get(k)[1];
            if (cache.getIfPresent(bx, bz) != null) return;
            cache.set(bx, bz, compute(bx, bz, generator, randomState));
        });

        for (int bz = bz0; bz <= bz1; bz++) {
            final int cellZStart = Math.max(cz0, bz << BLOCK_SHIFT);
            final int cellZEnd = Math.min(cz0 + h, (bz + 1) << BLOCK_SHIFT);
            for (int bx = bx0; bx <= bx1; bx++) {
                short[] b = cache.getIfPresent(bx, bz);
                if (b == null) {
                    b = compute(bx, bz, generator, randomState);
                    cache.set(bx, bz, b);
                }
                final int cellXStart = Math.max(cx0, bx << BLOCK_SHIFT);
                final int cellXEnd = Math.min(cx0 + w, (bx + 1) << BLOCK_SHIFT);
                for (int cz = cellZStart; cz < cellZEnd; cz++) {
                    final int srcRow = (cz & BLOCK_MASK) << BLOCK_SHIFT;
                    final int dstRow = (cz - cz0) * w;
                    for (int cx = cellXStart; cx < cellXEnd; cx++) {
                        out[dstRow + (cx - cx0)] = b[srcRow | (cx & BLOCK_MASK)];
                    }
                }
            }
        }
    }

    public static void forEachParallel(int count, java.util.function.IntConsumer task) {
        final int workers = Math.min(count, HEIGHT_THREADS + 1);
        if (workers <= 1) {
            for (int k = 0; k < count; k++) task.accept(k);
            return;
        }
        final Shares shares = new Shares(count, Math.max(1, count / (workers * SHARES_EACH)), task);
        for (int w = 1; w < workers; w++) HEIGHT_POOL.execute(shares);
        shares.run();
        shares.finish();
    }

    private static final int SHARES_EACH = 8;

    private static final class Shares implements Runnable {
        private final int count, each;
        private final java.util.function.IntConsumer task;
        private final boolean generating = HydrologyManager.isGeneratingRivers();
        private final AtomicInteger next = new AtomicInteger();
        private final java.util.concurrent.CountDownLatch left;
        private volatile Throwable failed;

        Shares(int count, int each, java.util.function.IntConsumer task) {
            this.count = count;
            this.each = each;
            this.task = task;
            this.left = new java.util.concurrent.CountDownLatch((count + each - 1) / each);
        }

        @Override
        public void run() {
            if (next.get() >= count) return;
            final boolean was = HydrologyManager.isGeneratingRivers();
            HydrologyManager.setGeneratingRivers(generating);
            try {
                for (int from; (from = next.getAndAdd(each)) < count; ) {
                    try {
                        final int to = Math.min(count, from + each);
                        for (int k = from; k < to && failed == null; k++) task.accept(k);
                    } catch (Throwable t) {
                        failed = t;
                    } finally {
                        left.countDown();
                    }
                }
            } finally {
                HydrologyManager.setGeneratingRivers(was);
            }
        }

        void finish() {
            try {
                left.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
            final Throwable t = failed;
            if (t instanceof RuntimeException e) throw e;
            if (t instanceof Error e) throw e;
            if (t != null) throw new RuntimeException(t);
        }
    }

    private static short[] block(int bx, int bz, ChunkGenerator generator, RandomState randomState) {
        final FastConcurrentCache<short[]> cache = blocks;
        short[] b = cache.getIfPresent(bx, bz);
        if (b != null) return b;
        b = compute(bx, bz, generator, randomState);
        cache.set(bx, bz, b);
        return b;
    }

    private static short[] compute(int bx, int bz, ChunkGenerator generator, RandomState randomState) {
        final short[] b = new short[BLOCK_AREA];
        if (generator == null || randomState == null) {
            java.util.Arrays.fill(b, (short) HydrologyManager.getSeaLevel());
            return b;
        }
        final int minY = generator.getMinY();
        final int maxY = minY + generator.getGenDepth();
        final LevelHeightAccessor accessor = LevelHeightAccessor.create(minY, generator.getGenDepth());

        final NoiseRouter router = generator instanceof NoiseBasedChunkGenerator ? WiredRouter.of(randomState) : null;
        final SurfaceScan scan = router != null ? scan(generator, router, minY, maxY) : null;
        final int cellX0 = bx << BLOCK_SHIFT, cellZ0 = bz << BLOCK_SHIFT;
        final boolean was = HydrologyManager.isGeneratingRivers();
        HydrologyManager.setGeneratingRivers(true);
        final long t0 = System.nanoTime();
        try {
            for (int j = 0; j < BLOCK_CELLS; j++) {
                final int blockZ = (cellZ0 + j) << CELL_SHIFT;
                final int row = j << BLOCK_SHIFT;
                for (int i = 0; i < BLOCK_CELLS; i++) {
                    final int blockX = (cellX0 + i) << CELL_SHIFT;
                    int y = scan != null
                            ? scan.surfaceAt(blockX, blockZ)
                            : generator.getBaseHeight(blockX, blockZ, Heightmap.Types.OCEAN_FLOOR_WG, accessor, randomState);
                    b[row | i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, y));
                }
            }
        } finally {
            HydrologyManager.setGeneratingRivers(was);
            WatershedStats.baseHeightCalls.add(BLOCK_AREA);
            WatershedStats.baseHeightNanos.add(System.nanoTime() - t0);
            WatershedStats.heightBlocksBuilt.increment();
        }
        return b;
    }

    public static int surfaceAt(int x, int z, ChunkGenerator generator, RandomState randomState) {
        if (generator == null || randomState == null) return HydrologyManager.getSeaLevel();
        final int minY = generator.getMinY();
        final int maxY = minY + generator.getGenDepth();
        final boolean was = HydrologyManager.isGeneratingRivers();
        HydrologyManager.setGeneratingRivers(true);
        final long t0 = System.nanoTime();
        try {
            if (generator instanceof NoiseBasedChunkGenerator) {
                return scan(generator, WiredRouter.of(randomState), minY, maxY).surfaceAt(x, z);
            }
            return generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                    LevelHeightAccessor.create(minY, generator.getGenDepth()), randomState);
        } finally {
            HydrologyManager.setGeneratingRivers(was);
            WatershedStats.baseHeightCalls.increment();
            WatershedStats.baseHeightNanos.add(System.nanoTime() - t0);
        }
    }

    private static SurfaceScan scan(ChunkGenerator generator, NoiseRouter router, int minY, int maxY) {
        final NoiseSettings noise = ((NoiseBasedChunkGenerator) generator).generatorSettings().value().noiseSettings();
        return SurfaceScan.of(router, minY, maxY, noise.getCellWidth(), noise.getCellHeight());
    }
}
