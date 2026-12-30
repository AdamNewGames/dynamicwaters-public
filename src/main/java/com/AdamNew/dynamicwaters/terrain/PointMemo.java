package com.AdamNew.dynamicwaters.terrain;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;

public final class PointMemo {
    private static final ThreadLocal<PointMemo> OWN = ThreadLocal.withInitial(PointMemo::new);
    private static final ThreadLocal<PointMemo> ACTIVE = new ThreadLocal<>();

    private static final boolean CHECK = Boolean.getBoolean("dynamicwaters.labMemoCheck");

    private static final Set<RandomState> CHECKED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<RandomState> REFUSED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static final int[][] CHECK_POINTS = {
            {0, 15, 0}, {517, 15, -1033}, {-2049, 15, 777}, {3001, 16, 3001}, {-4099, 20, -2311}, {1201, 10, -4777},
            {-733, 30, 5119}, {6143, 15, -63}, {-5555, 15, -5555}, {2222, 40, 1111}, {77, 2, -77}, {-1, 15, 9000}};

    private boolean lookingUp;

    public static boolean lookingUp() {
        final PointMemo memo = ACTIVE.get();
        return memo != null && memo.lookingUp;
    }

    private int depth;
    private RandomState state;
    private Climate.Sampler sampler;
    private DensityFunction[] climate;

    private PointMemo() {
    }

    public static Climate.TargetPoint sampleFor(Climate.Sampler asked, int x, int y, int z) {
        final PointMemo memo = ACTIVE.get();
        if (memo == null || memo.climate == null || memo.sampler != asked) return null;
        return read(memo.climate, x, y, z);
    }

    private static Climate.TargetPoint read(DensityFunction[] f, int x, int y, int z) {
        final DensityFunction.SinglePointContext ctx = new DensityFunction.SinglePointContext(QuartPos.toBlock(x),
                QuartPos.toBlock(y), QuartPos.toBlock(z));
        return Climate.target((float) f[0].compute(ctx), (float) f[1].compute(ctx), (float) f[2].compute(ctx),
                (float) f[3].compute(ctx), (float) f[4].compute(ctx), (float) f[5].compute(ctx));
    }

    private static PointMemo enter(RandomState randomState) {
        final PointMemo memo = OWN.get();
        if (memo.depth++ == 0) {
            memo.bind(randomState);
            ACTIVE.set(memo);
        }
        return memo;
    }

    private void exit() {
        if (--depth == 0) ACTIVE.remove();
    }

    private void bind(RandomState randomState) {
        if (randomState == null || REFUSED.contains(randomState)) {
            climate = null;
            return;
        }
        if (randomState != state) {
            state = randomState;
            sampler = randomState.sampler();
            climate = copy(WiredRouter.of(randomState));
        }
        if (!CHECKED.contains(randomState)) {
            for (int[] p : CHECK_POINTS) {
                if (!read(climate, p[0], p[1], p[2]).equals(sampler.sample(p[0], p[1], p[2]))) {
                    REFUSED.add(randomState);
                    com.mojang.logging.LogUtils.getLogger().warn(
                            "[Dynamic Waters] Biome lookups: the climate does not read as the world's own sampler reads it; using the sampler's.");
                    climate = null;
                    break;
                }
            }
            CHECKED.add(randomState);
        }
    }

    private static DensityFunction[] copy(NoiseRouter router) {
        final Map<DensityFunction, DensityFunction> one = new HashMap<>();
        final DensityFunction.Visitor visitor = f -> one.computeIfAbsent(f, g -> {
            if (g instanceof DensityFunctions.HolderHolder holder) return holder.function().value();
            if (g instanceof DensityFunctions.MarkerOrMarked marker) return new Remembered(marker.wrapped());
            return g;
        });
        return new DensityFunction[] {router.temperature().mapAll(visitor), router.vegetation().mapAll(visitor),
                router.continents().mapAll(visitor), router.erosion().mapAll(visitor), router.depth().mapAll(visitor),
                router.ridges().mapAll(visitor)};
    }

    private static final java.util.List<java.lang.ref.WeakReference<RandomState>> STATES =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void made(RandomState randomState) {
        STATES.removeIf(r -> r.get() == null);
        STATES.add(new java.lang.ref.WeakReference<>(randomState));
    }

    private static RandomState stateOf(Climate.Sampler sampler) {
        final RandomState world = com.AdamNew.dynamicwaters.HydrologyManager.getGlobalRandomState();
        if (world != null && world.sampler() == sampler) return world;
        for (java.lang.ref.WeakReference<RandomState> r : STATES) {
            final RandomState state = r.get();
            if (state != null && state.sampler() == sampler) return state;
        }
        return null;
    }

    public static void open(Climate.Sampler sampler) {
        enter(stateOf(sampler));
    }

    public static void close() {
        final PointMemo memo = OWN.get();
        if (memo.depth > 0) memo.exit();
    }

    public static Holder<Biome> biome(ChunkGenerator generator, int qx, int qy, int qz, RandomState randomState) {
        return biome(generator.getBiomeSource(), qx, qy, qz, randomState.sampler(), randomState);
    }

    public static Holder<Biome> biome(BiomeSource source, int qx, int qy, int qz, Climate.Sampler sampler) {
        return biome(source, qx, qy, qz, sampler, stateOf(sampler));
    }

    private static Holder<Biome> biome(BiomeSource source, int qx, int qy, int qz, Climate.Sampler sampler,
            RandomState randomState) {
        final long t0 = System.nanoTime();
        final PointMemo memo = enter(randomState);
        final boolean was = memo.lookingUp;
        memo.lookingUp = true;
        final Holder<Biome> found;
        try {
            found = source.getNoiseBiome(qx, qy, qz, sampler);
        } finally {
            memo.lookingUp = was;
            memo.exit();
        }
        WatershedStats.biomeLookups.increment();
        WatershedStats.biomeLookupNanos.add(System.nanoTime() - t0);
        if (CHECK && memo.depth == 0) {
            WatershedStats.biomeMemoChecked.increment();
            if (!found.equals(source.getNoiseBiome(qx, qy, qz, sampler))) WatershedStats.biomeMemoDiffering.increment();
        }
        return found;
    }

    private static final int SEA_SLOTS = 1 << 17;

    private record Kept(long key, Holder<Biome> biome) {
    }

    private record SeaCache(ChunkGenerator generator, RandomState state, int clears, Kept[] slots) {
    }

    private static volatile SeaCache sea;

    public static Holder<Biome> seaBiome(ChunkGenerator generator, int qx, int qy, int qz, RandomState randomState) {
        final int clears = com.AdamNew.dynamicwaters.MainRivers.clears();
        SeaCache c = sea;
        if (c == null || c.generator() != generator || c.state() != randomState || c.clears() != clears) {
            c = new SeaCache(generator, randomState, clears, new Kept[SEA_SLOTS]);
            sea = c;
        }
        final long key = (qx & 0xFFFFFFL) | (qz & 0xFFFFFFL) << 24 | (qy & 0x3FFL) << 48
                | (com.AdamNew.dynamicwaters.HydrologyManager.isGeneratingRivers() ? 1L : 0L) << 58
                | (com.AdamNew.dynamicwaters.Config.dynamicNormalRivers() ? 1L : 0L) << 59
                | (com.AdamNew.dynamicwaters.Config.oldRiverTunnels() ? 1L : 0L) << 60;
        long h = key * 0x9E3779B97F4A7C15L;
        final int slot = (int) (h ^ (h >>> 32)) & (SEA_SLOTS - 1);
        final Kept kept = c.slots()[slot];
        if (kept != null && kept.key() == key) {
            WatershedStats.biomeSeaKept.increment();
            return kept.biome();
        }
        final Holder<Biome> found = biome(generator, qx, qy, qz, randomState);
        c.slots()[slot] = new Kept(key, found);
        return found;
    }

    public static Climate.TargetPoint climate(RandomState randomState, int qx, int qy, int qz) {
        final PointMemo memo = enter(randomState);
        try {
            return randomState.sampler().sample(qx, qy, qz);
        } finally {
            memo.exit();
        }
    }

    static final class Remembered implements DensityFunction {
        private final DensityFunction wrapped;
        private boolean known;
        private int x, y, z;
        private double value;

        Remembered(DensityFunction wrapped) {
            this.wrapped = wrapped;
        }

        DensityFunction wrapped() {
            return wrapped;
        }

        @Override
        public double compute(FunctionContext ctx) {
            final int bx = ctx.blockX(), by = ctx.blockY(), bz = ctx.blockZ();
            if (known && bx == x && by == y && bz == z) return value;
            final double v = wrapped.compute(ctx);
            x = bx;
            y = by;
            z = bz;
            value = v;
            known = true;
            return v;
        }

        @Override
        public void fillArray(double[] out, ContextProvider provider) {
            provider.fillAllDirectly(out, this);
        }

        //? if >=26.2 {
        /*@Override
        public DensityFunction mapChildren(Visitor visitor) {
            return new Remembered(visitor.apply(wrapped));
        }
        *///?} else {
        @Override
        public DensityFunction mapAll(Visitor visitor) {
            return visitor.apply(new Remembered(wrapped.mapAll(visitor)));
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
