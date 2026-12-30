package com.AdamNew.dynamicwaters;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

public final class FlowingFluidsCompat {
    private FlowingFluidsCompat() {}

    public static boolean loaded() {
        return Present.LOADED;
    }

    private static final class Present {
        static final boolean LOADED = com.AdamNew.dynamicwaters.platform.Platform.isModLoaded("flowing_fluids");
    }

    private static Thread vanillaTicking;

    public static boolean vanillaTick() {
        final Thread ticking = vanillaTicking;
        return ticking != null && ticking == Thread.currentThread();
    }

    private static void vanillaTick(boolean on) {
        if (on) vanillaTicking = Thread.currentThread();
        else if (vanillaTick()) vanillaTicking = null;
    }

    public static void tickStarts(ServerLevel level, BlockPos pos, Fluid fluid) {
        final boolean over = fluid.isSame(Fluids.WATER) && pos.getY() >= level.getSeaLevel() && HydrologyManager.riversIn(level);
        final boolean games = over && riverWater(pos.getX(), pos.getY(), pos.getZ(), level);
        vanillaTick(games);
        if (LAB && over) labCount(games ? 0 : 1, pos);
    }

    private static final boolean LAB = Boolean.getBoolean("dynamicwaters.labFlowingFluids");
    private static final long LAB_EVERY = 10L;
    private static final int[] LAB_COUNTS = new int[4];
    private static long labSince;

    private static final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap[] LAB_WHERE = {
            new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap(), new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap() };

    private static String labTop(it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap where) {
        final StringBuilder b = new StringBuilder();
        where.long2IntEntrySet().stream().sorted((a, c) -> Integer.compare(c.getIntValue(), a.getIntValue())).limit(12)
                .forEach(e -> b.append(' ').append(BlockPos.getX(e.getLongKey())).append(',').append(BlockPos.getY(e.getLongKey()))
                        .append(',').append(BlockPos.getZ(e.getLongKey())).append('=').append(e.getIntValue()));
        return b.toString();
    }

    private static void labCount(int kind, BlockPos pos) {
        LAB_COUNTS[kind]++;
        LAB_WHERE[kind].addTo(pos.asLong(), 1);
        final long now = System.nanoTime();
        if (labSince == 0L) labSince = now;
        if (now - labSince < LAB_EVERY * 1_000_000_000L) return;
        LOG.info("[lab] flowing fluids ticks: river {} (unknown {}, kept in {}), left to it {} | river at{} | left at{}",
                LAB_COUNTS[0], LAB_COUNTS[2], LAB_COUNTS[3], LAB_COUNTS[1], labTop(LAB_WHERE[0]), labTop(LAB_WHERE[1]));
        java.util.Arrays.fill(LAB_COUNTS, 0);
        LAB_WHERE[0].clear();
        LAB_WHERE[1].clear();
        labSince = now;
    }
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    public static boolean maySpreadTo(BlockPos pos) {
        if (!vanillaTick() || pos.getY() < HydrologyManager.getSeaLevel() || riverWater(pos.getX(), pos.getY(), pos.getZ(), null)) return true;
        if (LAB) LAB_COUNTS[3]++;
        return false;
    }

    public static void tickEnds() {
        vanillaTick(false);
    }

    public static boolean mayWallIn(BlockPos pos, BlockState state) {
        return pos.getY() < HydrologyManager.getSeaLevel() || !state.getFluidState().is(FluidTags.WATER)
                || !riverWater(pos.getX(), pos.getY(), pos.getZ(), null);
    }

    private static final class Answers {
        final Long2ByteOpenHashMap byBlock = new Long2ByteOpenHashMap();
        long generation = -1;
    }

    private static final ThreadLocal<Answers> ANSWERS = ThreadLocal.withInitial(Answers::new);

    private static final int ANSWERS_KEPT = 1 << 16;

    private static boolean riverWater(int x, int y, int z, ServerLevel level) {
        final Answers answers = ANSWERS.get();
        final long generation = HydrologyManager.regionGeneration();
        if (answers.generation != generation || answers.byBlock.size() >= ANSWERS_KEPT) {
            answers.byBlock.clear();
            answers.generation = generation;
        }
        final long key = BlockPos.asLong(x, y, z);
        final byte known = answers.byBlock.get(key);
        if (known != 0) return known == 1;
        final int river = HydrologyManager.riverWaterAt(x, y, z);
        if (river == HydrologyManager.RIVER_WATER_UNKNOWN) {
            if (level != null) {
                HydrologyManager.warmRiverWater(x, z, level);
                if (LAB) LAB_COUNTS[2]++;
            }
            return true;
        }
        answers.byBlock.put(key, river == HydrologyManager.RIVER_WATER ? (byte) 1 : (byte) 2);
        return river == HydrologyManager.RIVER_WATER;
    }
}
