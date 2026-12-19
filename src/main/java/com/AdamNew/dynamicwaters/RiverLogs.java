package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.terrain.WatershedStats;
import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.material.FluidState;

public final class RiverLogs {
    private static final int MIN_GAP = 3;
    private static final int MAX_GAP = 10;

    private static final int MAX_REST = 3;

    private static final int MAX_GROUND = 2;

    private static final int ROW_EDGE = 3;

    private static final int PROBE = 4;

    private static final int MOSS_ONE_IN = 3;

    private static final double MOUNTAIN_SHARE = 0.18;

    private static final int DRY = Integer.MIN_VALUE;

    private static final int NONE = Integer.MIN_VALUE + 1;

    private RiverLogs() {
    }

    private static boolean lowlandWanted() {
        return Config.RIVER_SPLITS.get().chance > 0.0 && Config.dynamicNormalRivers() && !Config.NORMAL_RIVER_TUNNELS.get();
    }

    public static boolean wanted(WorldGenLevel level) {
        return Config.RIVER_FALLEN_LOGS.get().chance > 0.0 && (lowlandWanted() || Config.ENABLE_watersheds.get())
                && HydrologyManager.riversIn(level.getLevel());
    }

    public static void lay(WorldGenLevel level, ChunkAccess chunk) {
        final long t0 = System.nanoTime();
        final ChunkPos pos = chunk.getPos();
        final long hash = HashCommon.mix(level.getSeed() ^ 0x70661E5L
                ^ (pos.x * 341873128712L) ^ (pos.z * 132897987541L));
        final double chance = Config.RIVER_FALLEN_LOGS.get().chance;
        final double draw = (hash >>> 11) * 0x1.0p-53;
        boolean laid = false;
        if (draw < chance && lowlandWanted() && hasIsland(pos)) {
            laid = layIn(level, chunk, pos, hash, false);
        }
        if (!laid && draw < chance * MOUNTAIN_SHARE && Config.ENABLE_watersheds.get() && hasMountainRiver(level, pos)) {
            laid = layIn(level, chunk, pos, hash, true);
            if (laid) WatershedStats.mountainRiverLogs.increment();
        }
        if (laid) WatershedStats.riverLogs.increment();
        WatershedStats.riverLogNanos.add(System.nanoTime() - t0);
        WatershedStats.riverLogsAsked.increment();
    }

    private static boolean hasIsland(ChunkPos pos) {
        for (int i = PROBE / 2; i < 16; i += PROBE) {
            for (int j = PROBE / 2; j < 16; j += PROBE) {
                if (HydrologyManager.riverIsland(pos.getMinBlockX() + i + 0.5, pos.getMinBlockZ() + j + 0.5)) return true;
            }
        }
        return false;
    }

    private static boolean hasMountainRiver(WorldGenLevel level, ChunkPos pos) {
        final ServerLevel server = level.getLevel();
        final ChunkGenerator generator = server.getChunkSource().getGenerator();
        final RandomState randomState = server.getChunkSource().randomState();
        for (WatershedPath p : HydrologyManager.mountainPathsIn(pos.getMinBlockX(), pos.getMinBlockZ(), pos.getMaxBlockX(),
                pos.getMaxBlockZ(), 0.0, generator, randomState)) {
            if (HydrologyManager.carvedRiver(p, generator, randomState)) return true;
        }
        return false;
    }

    private static boolean layIn(WorldGenLevel level, ChunkAccess chunk, ChunkPos pos, long hash, boolean mountain) {
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        final int[] ground = new int[256], water = new int[256];
        surface(chunk, pos, ground, water, mountain, at);
        final int start = (int) (hash >>> 3) & 15;
        final boolean xFirst = (hash & 1L) == 0L;

        final int lowland = mountain ? Integer.MIN_VALUE
                : HydrologyManager.lowlandWaterY(pos.getMiddleBlockX() + 0.5, pos.getMiddleBlockZ() + 0.5, level.getSeaLevel());
        final Row row = new Row(level, chunk, pos, ground, water, lowland, hash, at);
        for (int pass = 0; pass < 2; pass++) {
            row.alongX = (pass == 0) == xFirst;

            for (int n = 0; n < 16; n++) {
                row.row = (start + n * 7) & 15;
                if (row.row >= ROW_EDGE && row.row <= 15 - ROW_EDGE && row.lay()) return true;
            }
        }
        return false;
    }

    private static void surface(ChunkAccess chunk, ChunkPos pos, int[] ground, int[] water, boolean mountain,
            BlockPos.MutableBlockPos at) {
        for (int i = 0; i < 256; i++) {
            final int x = pos.getMinBlockX() + (i & 15), z = pos.getMinBlockZ() + (i >> 4);
            final int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            final BlockState state = chunk.getBlockState(at.set(x, top, z));
            final FluidState fluid = state.getFluidState();
            water[i] = DRY;
            ground[i] = NONE;
            if (fluid.is(FluidTags.WATER) && (fluid.isSource() || !mountain) || state.is(Blocks.ICE)) {
                water[i] = top;
            } else if (state.isSolid() && fluid.isEmpty() && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES)) {
                ground[i] = top;
            }
        }
    }

    private static final class Row {
        final WorldGenLevel level;
        final ChunkAccess chunk;
        final ChunkPos pos;
        final int[] ground, water;

        final int lowland;
        final long hash;
        final BlockPos.MutableBlockPos at;
        int row;
        boolean alongX;

        Row(WorldGenLevel level, ChunkAccess chunk, ChunkPos pos, int[] ground, int[] water, int lowland, long hash,
                BlockPos.MutableBlockPos at) {
            this.level = level;
            this.chunk = chunk;
            this.pos = pos;
            this.ground = ground;
            this.water = water;
            this.lowland = lowland;
            this.hash = hash;
            this.at = at;
        }

        int index(int i) {
            return alongX ? row * 16 + i : i * 16 + row;
        }

        int x(int i) {
            return pos.getMinBlockX() + (alongX ? i : row);
        }

        int z(int i) {
            return pos.getMinBlockZ() + (alongX ? row : i);
        }

        boolean bank(int i, int level) {
            final int g = ground[index(i)];
            return g != NONE && g >= level && g <= level + MAX_GROUND;
        }

        boolean lay() {
            int i = 0;
            while (i < 15) {
                final int w = water[index(i + 1)];
                if (w == DRY || lowland != Integer.MIN_VALUE && w != lowland || !bank(i, w)) {
                    i++;
                    continue;
                }

                int j = i + 1;
                while (j < 16 && water[index(j)] == w) j++;
                final int gap = j - i - 1;
                if (j < 16 && bank(j, w) && gap >= MIN_GAP && gap <= MAX_GAP && trunk(i, j)) return true;
                i = j;
            }
            return false;
        }

        boolean trunk(int a, int b) {
            final double ax = x(a) + 0.5, az = z(a) + 0.5, bx = x(b) + 0.5, bz = z(b) + 0.5;
            final double mx = (ax + bx) * 0.5, mz = (az + bz) * 0.5;
            if (lowland != Integer.MIN_VALUE) {
                if (!HydrologyManager.riverIsland(ax, az) && !HydrologyManager.riverIsland(bx, bz)) return false;
                if (!HydrologyManager.inLowlandWater(mx, mz)) return false;
            } else {
                final ServerLevel server = level.getLevel();
                if (!HydrologyManager.mountainChannelNear(mx, mz, 0.0, server.getChunkSource().getGenerator(),
                        server.getChunkSource().randomState())) return false;
            }
            final int w = water[index(a + 1)];
            final int y = Math.max(ground[index(a)], ground[index(b)]) + 1;

            final int rest = 1 + (int) ((hash >>> 20) & 0xFF) % MAX_REST;
            int from = a, to = b;
            for (int k = 0; k < rest && from > 0 && restsOn(from - 1, y, w); k++) from--;
            for (int k = 0; k < rest && to < 15 && restsOn(to + 1, y, w); k++) to++;
            for (int i = from; i <= to; i++) {
                final BlockState state = chunk.getBlockState(at.set(x(i), y, z(i)));
                if (!state.isAir() && (!state.canBeReplaced() || state.getBlock() instanceof DoublePlantBlock)) return false;
            }
            final BlockState wood = wood(chunk, pos, y, at).setValue(RotatedPillarBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
            final boolean cold = com.AdamNew.dynamicwaters.platform.Compat.coldEnoughToSnow(chunk.getNoiseBiome(
                    QuartPos.fromBlock(x(a)), QuartPos.fromBlock(y), QuartPos.fromBlock(z(a))).value(), at.set(ax, y, az));
            for (int i = from; i <= to; i++) {
                chunk.setBlockState(at.set(x(i), y, z(i)), wood, false);
                if (cold || HashCommon.mix(hash + i) % MOSS_ONE_IN != 0) continue;
                if (chunk.getBlockState(at.set(x(i), y + 1, z(i))).isAir()) chunk.setBlockState(at, Blocks.MOSS_CARPET.defaultBlockState(), false);
            }
            return true;
        }

        boolean restsOn(int i, int y, int w) {
            return bank(i, w) && ground[index(i)] < y && ground[index(i)] >= y - 2;
        }
    }

    static BlockState wood(ChunkAccess chunk, ChunkPos pos, int y, BlockPos.MutableBlockPos at) {
        for (int i = 0; i < 256; i++) {
            final int x = pos.getMinBlockX() + (i & 15), z = pos.getMinBlockZ() + (i >> 4);
            final BlockState state = chunk.getBlockState(at.set(x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z));
            if (state.is(BlockTags.LOGS) && state.hasProperty(RotatedPillarBlock.AXIS)) {
                final String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
                if (name.endsWith("_log") && !name.startsWith("stripped_")) return state.getBlock().defaultBlockState();
            }
        }
        final boolean cold = com.AdamNew.dynamicwaters.platform.Compat.coldEnoughToSnow(chunk.getNoiseBiome(
                QuartPos.fromBlock(pos.getMinBlockX()), QuartPos.fromBlock(y), QuartPos.fromBlock(pos.getMinBlockZ())).value(),
                at.set(pos.getMinBlockX(), y, pos.getMinBlockZ()));
        return (cold ? Blocks.SPRUCE_LOG : Blocks.OAK_LOG).defaultBlockState();
    }
}
