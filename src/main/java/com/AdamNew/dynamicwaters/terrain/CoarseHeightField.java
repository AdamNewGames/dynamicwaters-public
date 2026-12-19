package com.AdamNew.dynamicwaters.terrain;

import com.AdamNew.dynamicwaters.FastConcurrentCache;
import com.AdamNew.dynamicwaters.HydrologyManager;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

        if (!missing.isEmpty()) {
            final int workers = Math.min(missing.size(), HEIGHT_THREADS + 1);
            final int per = (missing.size() + workers - 1) / workers;
            List<Future<?>> futures = new ArrayList<>(workers);
            for (int s = 1; s < workers; s++) {
                final int from = s * per, to = Math.min(missing.size(), from + per);
                if (from >= to) break;
                futures.add(HEIGHT_POOL.submit(() -> fillSlice(missing, from, to, cache, generator, randomState)));
            }
            fillSlice(missing, 0, Math.min(missing.size(), per), cache, generator, randomState);
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                } catch (java.util.concurrent.ExecutionException e) {
                    throw new RuntimeException(e.getCause());
                }
            }
        }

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
        final boolean generating = HydrologyManager.isGeneratingRivers();
        final int workers = Math.min(count, HEIGHT_THREADS + 1);
        if (workers <= 1) {
            for (int k = 0; k < count; k++) task.accept(k);
            return;
        }
        final int per = (count + workers - 1) / workers;
        final List<Future<?>> futures = new ArrayList<>(workers);
        for (int s = 1; s < workers; s++) {
            final int from = s * per, to = Math.min(count, from + per);
            if (from >= to) break;
            futures.add(HEIGHT_POOL.submit(() -> {
                final boolean was = HydrologyManager.isGeneratingRivers();
                HydrologyManager.setGeneratingRivers(generating);
                try {
                    for (int k = from; k < to; k++) task.accept(k);
                } finally {
                    HydrologyManager.setGeneratingRivers(was);
                }
            }));
        }
        for (int k = 0; k < Math.min(count, per); k++) task.accept(k);
        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            } catch (java.util.concurrent.ExecutionException e) {
                throw new RuntimeException(e.getCause());
            }
        }
    }

    private static void fillSlice(List<long[]> missing, int from, int to, FastConcurrentCache<short[]> cache,
            ChunkGenerator generator, RandomState randomState) {
        for (int k = from; k < to; k++) {
            long[] key = missing.get(k);
            int bx = (int) key[0], bz = (int) key[1];
            if (cache.getIfPresent(bx, bz) != null) continue;
            cache.set(bx, bz, compute(bx, bz, generator, randomState));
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
        final NoiseSettings noise = router != null ? noiseSettings(generator) : null;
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
                    int y = router != null
                            ? surfaceFromDensity(router, blockX, blockZ, minY, maxY, noise.getCellWidth(), noise.getCellHeight())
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
                final NoiseSettings noise = noiseSettings(generator);
                return surfaceFromDensity(WiredRouter.of(randomState), x, z, minY, maxY, noise.getCellWidth(), noise.getCellHeight());
            }
            return generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                    LevelHeightAccessor.create(minY, generator.getGenDepth()), randomState);
        } finally {
            HydrologyManager.setGeneratingRivers(was);
            WatershedStats.baseHeightCalls.increment();
            WatershedStats.baseHeightNanos.add(System.nanoTime() - t0);
        }
    }

    static int surfaceFromDensity(NoiseRouter router, int x, int z, int minY, int maxY, int cellWidth, int cellHeight) {
        final DensityFunction preliminary = wiredPreliminary(router);
        final DensityFunction density = interpolatedFinalDensity(router, cellWidth, cellHeight);

        //? if >=26 {
        /*        final int bracket = Math.max(minY, Mth.floor(preliminary.compute(new DensityFunction.SinglePointContext(x, 0, z))));
        *///?} else {
        int bracket = minY;
        for (int y = maxY - 1; y >= minY; y -= 8) {
            if (preliminary.compute(new DensityFunction.SinglePointContext(x, y, z)) > 0.390625) {
                bracket = y;
                break;
            }
        }
        //?}

        final int top = maxY - 1;
        int y = Math.floorDiv(Math.min(top, bracket + 24), cellHeight) * cellHeight;
        while (y + cellHeight <= top && density.compute(new DensityFunction.SinglePointContext(x, y, z)) > 0.0) {
            y += cellHeight;
        }
        for (; y >= minY; y -= cellHeight) {
            if (density.compute(new DensityFunction.SinglePointContext(x, y, z)) > 0.0) {
                for (int yy = Math.min(top, y + cellHeight - 1); yy > y; yy--) {
                    if (density.compute(new DensityFunction.SinglePointContext(x, yy, z)) > 0.0) {
                        return yy + 1;
                    }
                }
                return y + 1;
            }
        }
        return minY;
    }

    private static NoiseSettings noiseSettings(ChunkGenerator generator) {
        return ((NoiseBasedChunkGenerator) generator).generatorSettings().value().noiseSettings();
    }

    private record Interpolated(NoiseRouter router, DensityFunction density) {
    }

    private static final ThreadLocal<Interpolated> INTERPOLATED = new ThreadLocal<>();
    private static final ThreadLocal<Interpolated> PRELIMINARY = new ThreadLocal<>();

    static DensityFunction wiredPreliminary(NoiseRouter router) {
        Interpolated cur = PRELIMINARY.get();
        if (cur == null || cur.router() != router) {
            DensityFunction mapped;
            try {
                mapped = rebuild(router.initialDensityWithoutJaggedness(), false, 0, 0, new int[3]);
            } catch (RuntimeException unmappable) {
                mapped = router.initialDensityWithoutJaggedness();
            }
            cur = new Interpolated(router, mapped);
            PRELIMINARY.set(cur);
        }
        return cur.density();
    }

    private static DensityFunction rebuild(DensityFunction df, boolean interpolate, int cellWidth, int cellHeight,
            int[] rebuilt) {
        final java.util.Map<DensityFunction, DensityFunction> one = new java.util.HashMap<>();
        return df.mapAll(f -> one.computeIfAbsent(f, g -> {
            if (g instanceof DensityFunctions.HolderHolder holder) return holder.function().value();
            if (g instanceof DensityFunctions.MarkerOrMarked marker) {
                final Enum<?> type = marker.type();
                switch (type.name()) {
                    case "Interpolated":
                        if (!interpolate) break;
                        rebuilt[0]++;
                        return new CellInterpolated(marker.wrapped(), cellWidth, cellHeight);
                    case "FlatCache":
                        rebuilt[1]++;
                        return new FlatCached(marker.wrapped());
                    case "Cache2D":
                        rebuilt[2]++;
                        return new ColumnCached(marker.wrapped());
                    default:
                        break;
                }
                return new PointMemo.Remembered(marker.wrapped());
            }
            return g;
        }));
    }

    static DensityFunction interpolatedFinalDensity(NoiseRouter router, int cellWidth, int cellHeight) {
        Interpolated cur = INTERPOLATED.get();
        if (cur == null || cur.router() != router) {
            final int[] rebuilt = new int[3];
            DensityFunction mapped;
            try {
                mapped = rebuild(router.finalDensity(), true, cellWidth, cellHeight, rebuilt);
            } catch (RuntimeException unmappable) {
                mapped = router.finalDensity();
            }
            cur = new Interpolated(router, mapped);
            INTERPOLATED.set(cur);
            logOnce(router, rebuilt);
        }
        return cur.density();
    }

    private static final java.util.concurrent.atomic.AtomicReference<NoiseRouter> LOGGED = new java.util.concurrent.atomic.AtomicReference<>();

    private static void logOnce(NoiseRouter router, int[] rebuilt) {
        final NoiseRouter prev = LOGGED.get();
        if (prev == router || !LOGGED.compareAndSet(prev, router)) return;
        if (rebuilt[0] + rebuilt[1] > 0) {
            com.mojang.logging.LogUtils.getLogger().info(
                    "[Dynamic Waters] Height sampler: terrain rebuilt as the chunk generator builds it ({} interpolated, {} flat_cache, {} cache_2d).",
                    rebuilt[0], rebuilt[1], rebuilt[2]);
        } else {
            com.mojang.logging.LogUtils.getLogger().warn(
                    "[Dynamic Waters] Height sampler: no interpolated/flat_cache markers in the terrain ({}) - mountain river heights may be off.",
                    router.finalDensity().getClass().getName());
        }
    }

    private static final class ColumnCached implements DensityFunction {
        private final DensityFunction wrapped;
        private int lastX = Integer.MIN_VALUE, lastZ;
        private double lastValue;

        ColumnCached(DensityFunction wrapped) {
            this.wrapped = wrapped;
        }

        @Override
        public double compute(FunctionContext ctx) {
            final int x = ctx.blockX(), z = ctx.blockZ();
            if (x != lastX || z != lastZ) {
                lastValue = wrapped.compute(ctx);
                lastX = x;
                lastZ = z;
            }
            return lastValue;
        }

        @Override
        public void fillArray(double[] out, ContextProvider provider) {
            provider.fillAllDirectly(out, this);
        }

        //? if >=26 {
        /*@Override
        public DensityFunction mapChildren(Visitor visitor) {
            return new ColumnCached(visitor.apply(wrapped));
        }
        *///?} else {
        @Override
        public DensityFunction mapAll(Visitor visitor) {
            return visitor.apply(new ColumnCached(wrapped.mapAll(visitor)));
        }
        //?}

        @Override
        public double minValue() {
            return wrapped.minValue();
        }

        @Override
        public double maxValue() {
            return wrapped.maxValue();
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            return KeyDispatchDataCodec.of(com.mojang.serialization.MapCodec.unit(this));
        }
    }

    private static final class FlatCached implements DensityFunction {
        private final DensityFunction wrapped;

        private int lastX = Integer.MIN_VALUE, lastZ;
        private double lastValue;

        FlatCached(DensityFunction wrapped) {
            this.wrapped = wrapped;
        }

        @Override
        public double compute(FunctionContext ctx) {
            final int x = ctx.blockX() & ~3, z = ctx.blockZ() & ~3;
            if (x != lastX || z != lastZ) {
                lastValue = wrapped.compute(new DensityFunction.SinglePointContext(x, 0, z));
                lastX = x;
                lastZ = z;
            }
            return lastValue;
        }

        @Override
        public void fillArray(double[] out, ContextProvider provider) {
            provider.fillAllDirectly(out, this);
        }

        //? if >=26 {
        /*@Override
        public DensityFunction mapChildren(Visitor visitor) {
            return new FlatCached(visitor.apply(wrapped));
        }
        *///?} else {
        @Override
        public DensityFunction mapAll(Visitor visitor) {
            return visitor.apply(new FlatCached(wrapped.mapAll(visitor)));
        }
        //?}

        @Override
        public double minValue() {
            return wrapped.minValue();
        }

        @Override
        public double maxValue() {
            return wrapped.maxValue();
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            return KeyDispatchDataCodec.of(com.mojang.serialization.MapCodec.unit(this));
        }
    }

    private static final int CORNER_SLOTS = 1 << 12;

    private static final class CellInterpolated implements DensityFunction {
        private final DensityFunction wrapped;
        private final int cellWidth, cellHeight;
        private final long[] cornerKey = new long[CORNER_SLOTS];
        private final double[] cornerValue = new double[CORNER_SLOTS];

        CellInterpolated(DensityFunction wrapped, int cellWidth, int cellHeight) {
            this.wrapped = wrapped;
            this.cellWidth = cellWidth;
            this.cellHeight = cellHeight;

            java.util.Arrays.fill(cornerKey, Long.MIN_VALUE);
        }

        private double at(int x, int y, int z) {
            final long key = ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
            final int slot = (int) (it.unimi.dsi.fastutil.HashCommon.mix(key) & (CORNER_SLOTS - 1));
            if (cornerKey[slot] == key) return cornerValue[slot];
            final double v = wrapped.compute(new DensityFunction.SinglePointContext(x, y, z));
            cornerKey[slot] = key;
            cornerValue[slot] = v;
            return v;
        }

        @Override
        public double compute(FunctionContext ctx) {
            final int x = ctx.blockX(), y = ctx.blockY(), z = ctx.blockZ();
            final int x0 = Math.floorDiv(x, cellWidth) * cellWidth;
            final int y0 = Math.floorDiv(y, cellHeight) * cellHeight;
            final int z0 = Math.floorDiv(z, cellWidth) * cellWidth;
            final double fy = (y - y0) / (double) cellHeight;
            if (x == x0 && z == z0) {
                return Mth.lerp(fy, at(x0, y0, z0), at(x0, y0 + cellHeight, z0));
            }
            final double fx = (x - x0) / (double) cellWidth, fz = (z - z0) / (double) cellWidth;
            final int x1 = x0 + cellWidth, y1 = y0 + cellHeight, z1 = z0 + cellWidth;
            return Mth.lerp3(fx, fy, fz,
                    at(x0, y0, z0), at(x1, y0, z0), at(x0, y1, z0), at(x1, y1, z0),
                    at(x0, y0, z1), at(x1, y0, z1), at(x0, y1, z1), at(x1, y1, z1));
        }

        @Override
        public void fillArray(double[] out, ContextProvider provider) {
            provider.fillAllDirectly(out, this);
        }

        //? if >=26 {
        /*@Override
        public DensityFunction mapChildren(Visitor visitor) {
            return new CellInterpolated(visitor.apply(wrapped), cellWidth, cellHeight);
        }
        *///?} else {
        @Override
        public DensityFunction mapAll(Visitor visitor) {
            return visitor.apply(new CellInterpolated(wrapped.mapAll(visitor), cellWidth, cellHeight));
        }
        //?}

        @Override
        public double minValue() {
            return wrapped.minValue();
        }

        @Override
        public double maxValue() {
            return wrapped.maxValue();
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            return KeyDispatchDataCodec.of(com.mojang.serialization.MapCodec.unit(this));
        }
    }
}
