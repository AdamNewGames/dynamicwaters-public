package com.AdamNew.dynamicwaters;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

public final class RiverCaves {
    static final double RIVER_CAVE_REACH = 12.0;

    static final int RIVER_CAVE_UP = 44;

    static final int RIVER_CAVE_COVER = 3;

    static final double GLOW_LEAST = 0.006, GLOW_PATCH_MORE = 0.1, GLOW_PATCH = 9.0;

    static final int WATER_WAY_DOWN = 32;

    static final double STALACTITE = 0.035, STALAGMITE = 0.018;

    static final double MOSS_SHARE = 0.55;

    static final double BREAKDOWN = 0.3, BREAKDOWN_PATCH = 6.0, BREAKDOWN_TALL = 0.25;

    static final double FLOWSTONE_PATCH = 4.0, FLOWSTONE_TALL = 3.0, FLOWSTONE_CALCITE = 0.75;

    static final double GLOW_FROM = 0.45, BREAKDOWN_FROM = 0.55, FLOWSTONE_FROM = 0.62;

    private RiverCaves() {
    }

    public static void dress(WorldGenLevel level, ChunkAccess chunk) {
        final boolean lowland = com.AdamNew.dynamicwaters.river.RiverGraphEdge.anyTunnel();
        if (!Config.MOUNTAIN_RIVER_TUNNELS.get() && !lowland) return;
        final ServerLevel server = level.getLevel();
        if (!HydrologyManager.riversIn(server)) return;
        final ChunkGenerator generator = server.getChunkSource().getGenerator();
        final RandomState randomState = server.getChunkSource().randomState();
        final int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ(), x1 = x0 + 15, z1 = z0 + 15;

        double[] nx = new double[64], nz = new double[64], nr = new double[64];
        int[] ny = new int[64];
        int count = 0;
        final double margin = RIVER_CAVE_REACH + 16.0;
        final java.util.List<WatershedPath> paths = new java.util.ArrayList<>();
        if (Config.MOUNTAIN_RIVER_TUNNELS.get()) {
            paths.addAll(HydrologyManager.mountainPathsIn(x0, z0, x1, z1, margin, generator, randomState));
        }
        final int mountain = paths.size();

        if (lowland) {
            for (com.AdamNew.dynamicwaters.river.RiverGraphEdge e : MainRivers.riversAt(x0 + 8.0, z0 + 8.0)) {
                if (e.tunnelCourse() != null) paths.add(e.tunnelCourse());
            }
        }
        for (int i = 0; i < paths.size(); i++) {
            final WatershedPath p = paths.get(i);
            Boolean carved = i >= mountain ? Boolean.TRUE : null;
            for (int k = 0; k < p.validNodeCount; k++) {
                if (!HydrologyManager.roofedNode(p, k)) continue;
                final double x = p.segmentsX[k], z = p.segmentsZ[k];
                if (x < x0 - margin || x > x1 + margin || z < z0 - margin || z > z1 + margin) continue;
                if (carved == null) carved = HydrologyManager.carvedRiver(p, generator, randomState);
                if (!carved) break;
                if (count == nx.length) {
                    nx = java.util.Arrays.copyOf(nx, count * 2);
                    nz = java.util.Arrays.copyOf(nz, count * 2);
                    nr = java.util.Arrays.copyOf(nr, count * 2);
                    ny = java.util.Arrays.copyOf(ny, count * 2);
                }
                nx[count] = x;
                nz[count] = z;
                ny[count] = p.segmentsY[k];
                nr[count] = k < p.segmentWidths.length ? p.segmentWidths[k] : 2.0;
                count++;
            }
        }
        if (count == 0) return;
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                final int x = x0 + lx, z = z0 + lz;

                int water = Integer.MAX_VALUE, waterTop = Integer.MIN_VALUE;
                for (int i = 0; i < count; i++) {
                    final double d = Math.hypot(x + 0.5 - nx[i], z + 0.5 - nz[i]);
                    if (d > 1.5 * nr[i] + RIVER_CAVE_REACH) continue;
                    water = Math.min(water, ny[i]);
                    waterTop = Math.max(waterTop, ny[i]);
                }
                if (water == Integer.MAX_VALUE) continue;
                final int surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, lx, lz);
                final int top = Math.min(waterTop + RIVER_CAVE_UP, surface - RIVER_CAVE_COVER);
                for (int y = water - 1; y <= top; y++) {
                    dressBlock(level, x, y, z, at);
                }

                for (int y = Math.max(water, top + 1); y <= surface - 2; y++) {
                    final Block b = level.getBlockState(at.set(x, y, z)).getBlock();
                    if (!soil(b)) continue;
                    if (!level.getBlockState(at.set(x, y - 1, z)).isAir()) continue;
                    level.setBlock(at.set(x, y, z), Blocks.STONE.defaultBlockState(), 2);
                }
            }
        }
    }

    private static void dressBlock(WorldGenLevel level, int x, int y, int z, BlockPos.MutableBlockPos at) {
        final BlockState here = level.getBlockState(at.set(x, y, z));
        final Block b = here.getBlock();

        final boolean grass = b == Blocks.GRASS_BLOCK || b == Blocks.PODZOL || b == Blocks.MYCELIUM;
        final boolean dirt = b == Blocks.DIRT || b == Blocks.COARSE_DIRT || b == Blocks.ROOTED_DIRT || b == Blocks.MUD;
        if (grass || dirt) {
            if (!exposed(level, x, y, z, at)) return;
            at.set(x, y, z);
            if (grass) {
                level.setBlock(at, hash(x, y, z, 11) < MOSS_SHARE ? Blocks.MOSS_BLOCK.defaultBlockState()
                        : Blocks.STONE.defaultBlockState(), 2);
            } else {
                final boolean borne = rock(level.getBlockState(at.set(x, y - 1, z)));
                at.set(x, y, z);
                level.setBlock(at, borne && hash(x, y, z, 12) < 0.35 ? Blocks.GRAVEL.defaultBlockState()
                        : Blocks.STONE.defaultBlockState(), 2);
            }
            return;
        }

        if (here.is(BlockTags.BASE_STONE_OVERWORLD)) {
            if (patch(x, y, z, FLOWSTONE_PATCH, FLOWSTONE_TALL, 53, FLOWSTONE_FROM) > 0.5 && caveWall(level, x, y, z, at)) {
                final boolean calcite = patch(x, y, z, 2.0 * FLOWSTONE_PATCH, FLOWSTONE_TALL, 55, 0.4) > FLOWSTONE_CALCITE;
                level.setBlock(at.set(x, y, z), (calcite ? Blocks.CALCITE : Blocks.DRIPSTONE_BLOCK).defaultBlockState(), 2);
            }
            return;
        }

        if (!here.isAir() && here.getFluidState().isEmpty() && isPlant(here)) {
            final boolean tall = level.getBlockState(at.set(x, y + 1, z)).getBlock() == b;
            at.set(x, y, z);
            level.setBlock(at, hash(x, y, z, 13) < 0.3 && !tall ? Blocks.MOSS_CARPET.defaultBlockState()
                    : Blocks.CAVE_AIR.defaultBlockState(), 2);
            if (tall) level.setBlock(at.set(x, y + 1, z), Blocks.CAVE_AIR.defaultBlockState(), 2);
            return;
        }
        if (!here.isAir() || inWaterWay(level, x, y, z, at)) return;
        final BlockState above = level.getBlockState(at.set(x, y + 1, z));
        final BlockState below = level.getBlockState(at.set(x, y - 1, z));
        final boolean roof = rock(above), floor = rock(below);

        if (roof && hash(x, y, z, 21) < STALACTITE && clearDown(level, x, y, z, 5, at)) {
            int len = 1 + (int) Math.floor(hash(x, y, z, 22) * 3.0);

            for (int i = 1; i < len; i++) {
                if (inWaterWay(level, x, y - i, z, at)) {
                    len = i;
                    break;
                }
            }
            for (int i = 0; i < len; i++) {
                final DripstoneThickness t = i == len - 1 ? DripstoneThickness.TIP
                        : i == len - 2 ? DripstoneThickness.FRUSTUM : DripstoneThickness.MIDDLE;
                level.setBlock(at.set(x, y - i, z), Blocks.POINTED_DRIPSTONE.defaultBlockState()
                        .setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.DOWN)
                        .setValue(PointedDripstoneBlock.THICKNESS, len == 1 ? DripstoneThickness.TIP : t), 2);
            }
            level.setBlock(at.set(x, y + 1, z), Blocks.DRIPSTONE_BLOCK.defaultBlockState(), 2);
            return;
        }

        if (floor && below.getFluidState().isEmpty() && hash(x, y, z, 23) < STALAGMITE && dryAround(level, x, y - 1, z, at)
                && level.getBlockState(at.set(x, y + 1, z)).isAir()) {
            final boolean two = hash(x, y, z, 24) < 0.5 && level.getBlockState(at.set(x, y + 2, z)).isAir();
            if (two) {
                level.setBlock(at.set(x, y, z), Blocks.POINTED_DRIPSTONE.defaultBlockState()
                        .setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.UP)
                        .setValue(PointedDripstoneBlock.THICKNESS, DripstoneThickness.FRUSTUM), 2);
                level.setBlock(at.set(x, y + 1, z), Blocks.POINTED_DRIPSTONE.defaultBlockState()
                        .setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.UP)
                        .setValue(PointedDripstoneBlock.THICKNESS, DripstoneThickness.TIP), 2);
            } else {
                level.setBlock(at.set(x, y, z), Blocks.POINTED_DRIPSTONE.defaultBlockState()
                        .setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.UP)
                        .setValue(PointedDripstoneBlock.THICKNESS, DripstoneThickness.TIP), 2);
            }
            level.setBlock(at.set(x, y - 1, z), Blocks.DRIPSTONE_BLOCK.defaultBlockState(), 2);
            return;
        }

        if (floor && hash(x, y, z, 41) < BREAKDOWN
                && hash(x, y, z, 41) < BREAKDOWN * patch(x, y, z, BREAKDOWN_PATCH, 1.0, 43, BREAKDOWN_FROM)
                && dryAround(level, x, y - 1, z, at)) {
            final BlockState fallen = rubble(below, x, y, z);
            if (fallen != null) {
                level.setBlock(at.set(x, y, z), fallen, 2);
                if (hash(x, y, z, 44) < BREAKDOWN_TALL && level.getBlockState(at.set(x, y + 1, z)).isAir()
                        && !inWaterWay(level, x, y + 1, z, at)) {
                    level.setBlock(at.set(x, y + 1, z), rubble(below, x, y + 1, z), 2);
                }
                return;
            }
        }

        final double chance = GLOW_LEAST + GLOW_PATCH_MORE * patch(x, y, z, GLOW_PATCH, 1.0, 31, GLOW_FROM);
        if (hash(x, y, z, 25) >= chance) return;
        BlockState lichen = Blocks.GLOW_LICHEN.defaultBlockState();
        boolean any = false;
        for (Direction d : Direction.values()) {
            if (d == Direction.DOWN && !below.getFluidState().isEmpty()) continue;
            final BlockPos face = new BlockPos(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ());
            final BlockState f = level.getBlockState(face);
            if (!rock(f) || !f.isFaceSturdy(level, face, d.getOpposite())) continue;
            lichen = lichen.setValue(MultifaceBlock.getFaceProperty(d), true);
            any = true;
        }
        if (any) level.setBlock(at.set(x, y, z), lichen, 2);
    }

    private static boolean soil(Block b) {
        return b == Blocks.GRASS_BLOCK || b == Blocks.PODZOL || b == Blocks.MYCELIUM || b == Blocks.DIRT
                || b == Blocks.COARSE_DIRT || b == Blocks.ROOTED_DIRT || b == Blocks.MUD;
    }

    private static boolean rock(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && s.isSolid()
                && !(s.getBlock() instanceof net.minecraft.world.level.block.FallingBlock) && !s.is(Blocks.ICE)
                && !s.is(Blocks.PACKED_ICE) && !s.is(Blocks.BLUE_ICE) && !isPlant(s);
    }

    private static boolean isPlant(BlockState s) {
        return s.getBlock() instanceof net.minecraft.world.level.block.BushBlock
                || s.is(net.minecraft.tags.BlockTags.FLOWERS) || s.is(net.minecraft.tags.BlockTags.SAPLINGS)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.SUGAR_CANE);
    }

    private static boolean inWaterWay(WorldGenLevel level, int x, int y, int z, BlockPos.MutableBlockPos at) {
        for (Direction d : Direction.values()) {
            if (d == Direction.DOWN) continue;
            if (!level.getFluidState(at.set(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ())).isEmpty()) return true;
        }
        for (int i = 1; i <= WATER_WAY_DOWN; i++) {
            final BlockState s = level.getBlockState(at.set(x, y - i, z));
            if (!s.getFluidState().isEmpty()) return true;
            if (!s.isAir()) return false;
        }
        return false;
    }

    private static boolean exposed(WorldGenLevel level, int x, int y, int z, BlockPos.MutableBlockPos at) {
        for (Direction d : Direction.values()) {
            final BlockState s = level.getBlockState(at.set(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ()));
            if (s.isAir() || !s.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    private static boolean clearDown(WorldGenLevel level, int x, int y, int z, int n, BlockPos.MutableBlockPos at) {
        for (int i = 1; i <= n; i++) {
            if (!level.getBlockState(at.set(x, y - i, z)).isAir()) return false;
        }
        return true;
    }

    private static boolean dryAround(WorldGenLevel level, int x, int y, int z, BlockPos.MutableBlockPos at) {
        for (Direction d : Direction.values()) {
            if (d == Direction.DOWN) continue;
            if (!level.getFluidState(at.set(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ())).isEmpty()) return false;
        }
        return true;
    }

    private static BlockState rubble(BlockState floor, int x, int y, int z) {
        final double r = hash(x, y, z, 45);
        if (floor.is(Blocks.DEEPSLATE) || floor.is(Blocks.COBBLED_DEEPSLATE)) {
            return (r < 0.5 ? Blocks.COBBLED_DEEPSLATE : Blocks.DEEPSLATE).defaultBlockState();
        }
        if (floor.is(BlockTags.BASE_STONE_OVERWORLD)) {
            return (r < 0.4 ? Blocks.COBBLESTONE : r < 0.65 ? Blocks.MOSSY_COBBLESTONE : floor.getBlock()).defaultBlockState();
        }
        if (floor.is(Blocks.COBBLESTONE) || floor.is(Blocks.MOSSY_COBBLESTONE)) {
            return (r < 0.5 ? Blocks.COBBLESTONE : Blocks.MOSSY_COBBLESTONE).defaultBlockState();
        }
        if (floor.is(BlockTags.TERRACOTTA) || floor.is(Blocks.SANDSTONE) || floor.is(Blocks.RED_SANDSTONE)
                || floor.is(Blocks.CALCITE) || floor.is(Blocks.SMOOTH_BASALT)) {
            return floor.getBlock().defaultBlockState();
        }
        return null;
    }

    private static boolean caveWall(WorldGenLevel level, int x, int y, int z, BlockPos.MutableBlockPos at) {
        boolean open = false;
        for (Direction d : Direction.values()) {
            final BlockState s = level.getBlockState(at.set(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ()));
            if (!s.getFluidState().isEmpty()) return false;
            if (d.getAxis() != Direction.Axis.Y && s.isAir()) open = true;
        }
        return open;
    }

    private static double patch(int x, int y, int z, double scale, double tall, int k, double from) {
        final double fx = x / scale, fy = y / (scale * tall), fz = z / scale;
        final int ix = Mth.floor(fx), iy = Mth.floor(fy), iz = Mth.floor(fz);
        final double tx = smooth(fx - ix), ty = smooth(fy - iy), tz = smooth(fz - iz);
        double v = 0.0;
        for (int c = 0; c < 8; c++) {
            final int dx = c & 1, dy = (c >> 1) & 1, dz = c >> 2;
            final double w = (dx == 1 ? tx : 1 - tx) * (dy == 1 ? ty : 1 - ty) * (dz == 1 ? tz : 1 - tz);
            v += w * hash(ix + dx, iy + dy, iz + dz, k);
        }

        return smooth(Mth.clamp((v - from) / 0.3, 0.0, 1.0));
    }

    private static double smooth(double t) {
        return t * t * (3.0 - 2.0 * t);
    }

    private static double hash(int x, int y, int z, int k) {
        long v = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L ^ k * 0x27D4EB2F165667C5L
                ^ HydrologyManager.worldSeed();
        v ^= v >>> 33;
        v *= 0xFF51AFD7ED558CCDL;
        v ^= v >>> 33;
        return (v >>> 11) * 0x1.0p-53;
    }
}
