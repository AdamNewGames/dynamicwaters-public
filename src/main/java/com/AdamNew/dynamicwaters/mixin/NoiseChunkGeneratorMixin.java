package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.HydrologyManager;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NoiseBasedChunkGenerator.class)
public class NoiseChunkGeneratorMixin {
    private static final ThreadLocal<int[][]> ORIGINAL_HEIGHT_CACHE = ThreadLocal.withInitial(() -> new int[16][16]);

    private static final ThreadLocal<HydrologyManager.RiverCarving[]> SURFACE_CARVINGS = new ThreadLocal<>();

    private static final boolean LAB_CARVE_CHECK = Boolean.getBoolean("dynamicwaters.labCarveCheck");

    @org.spongepowered.asm.mixin.Unique
    private static final int[] DYNAMICWATERS$SIDE_X = {1, -1, 0, 0};
    @org.spongepowered.asm.mixin.Unique
    private static final int[] DYNAMICWATERS$SIDE_Z = {0, 0, 1, -1};

    @org.spongepowered.asm.mixin.Unique
    private static final int DYNAMICWATERS$HOLD_UNDER = 12;

    @org.spongepowered.asm.mixin.Unique
    private static final int DYNAMICWATERS$LEDGE_DROP = 3;

    @org.spongepowered.asm.mixin.Unique
    private static final int DYNAMICWATERS$RIM_REACH = 6;

    @org.spongepowered.asm.mixin.Unique
    private static void dynamicwaters$containWater(ChunkAccess chunk, int startX, int startZ,
            HydrologyManager.RiverCarving[] carvings, int[] original, boolean[] repaired, java.util.BitSet[] protectedMap,
            int minH) {
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        final int[] bed = new int[256];
        for (int i = 0; i < 256; i++) {
            final HydrologyManager.RiverCarving c = HydrologyManager.riverCarve(carvings[i]);
            bed[i] = Integer.MAX_VALUE;
            if (c == null || !(HydrologyManager.holdsWater(c) || repaired[i])) continue;
            final int floor = c.modifies ? c.targetY : original[i];
            if (c.isWatershedWall || c.waterLevel <= floor) continue;
            bed[i] = floor;
            low = Math.min(low, floor + 1);
            high = Math.max(high, c.waterLevel);
        }
        if (low > high) return;
        HydrologyManager.rememberWaterBand(chunk.getPos().toLong(), low, high);
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            if (bed[i] == Integer.MAX_VALUE) continue;
            final int x = i & 15, z = i >> 4, level = HydrologyManager.riverCarve(carvings[i]).waterLevel;
            for (int y = bed[i] + 1; y <= level; y++) {
                if (!chunk.getBlockState(at.set(startX + x, y, startZ + z)).is(Blocks.WATER)) continue;
                for (int d = 0; d < 4; d++) {
                    final int nx = x + DYNAMICWATERS$SIDE_X[d], nz = z + DYNAMICWATERS$SIDE_Z[d];
                    if (nx < 0 || nx > 15 || nz < 0 || nz > 15) continue;
                    final int j = nx + nz * 16;

                    final HydrologyManager.RiverCarving n = HydrologyManager.carveAt(carvings[j], y);

                    if ((HydrologyManager.holdsWater(n) || repaired[j] && n != null) && HydrologyManager.ownWater(n)
                            && y > n.waterLevel) continue;

                    if (dynamicwaters$levelRim(n, y - DYNAMICWATERS$LEDGE_DROP)
                            && dynamicwaters$rimReachesWater(carvings, repaired, nx, nz, x, z, n.waterLevel, DYNAMICWATERS$RIM_REACH)) continue;
                    if (n != null && n.fallLedge && (n.modifies ? n.targetY : original[j]) < y
                            && dynamicwaters$ledgeOverFall(carvings, original, repaired, nx, nz, x, z, y, true)) continue;
                    final java.util.BitSet p = protectedMap[j];
                    if (p != null && y >= minH && p.get(y - minH)) continue;
                    at.set(startX + nx, y, startZ + nz);
                    if (!chunk.getBlockState(at).isAir()) continue;
                    final BlockState fill = HydrologyManager.holdFill(chunk, at);
                    chunk.setBlockState(at.set(startX + nx, y, startZ + nz), fill, false);

                    for (int k = 1; k <= DYNAMICWATERS$HOLD_UNDER; k++) {
                        final int ky = y - k;
                        if (p != null && ky >= minH && p.get(ky - minH)) break;
                        if (!chunk.getBlockState(at.set(startX + nx, ky, startZ + nz)).isAir()) break;
                        chunk.setBlockState(at, fill, false);
                    }
                }
            }
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean dynamicwaters$levelRim(HydrologyManager.RiverCarving c, int most) {
        return c != null && c.modifies && !c.isWatershedWall && c.waterLevel == c.targetY && HydrologyManager.ownWater(c)
                && c.waterLevel <= most;
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean dynamicwaters$rimReachesWater(HydrologyManager.RiverCarving[] carvings, boolean[] repaired,
            int lx, int lz, int fromX, int fromZ, int level, int steps) {
        for (int d = 0; d < 4; d++) {
            final int mx = lx + DYNAMICWATERS$SIDE_X[d], mz = lz + DYNAMICWATERS$SIDE_Z[d];
            if (mx == fromX && mz == fromZ) continue;
            if (mx < 0 || mx > 15 || mz < 0 || mz > 15) return true;
            final int k = mx + mz * 16;
            final HydrologyManager.RiverCarving m = HydrologyManager.carveAt(carvings[k], level);
            if (m == null) continue;
            if ((HydrologyManager.holdsWater(m) || repaired[k]) && HydrologyManager.ownWater(m) && m.waterLevel <= level) return true;
            if (steps > 1 && m.waterLevel == level && dynamicwaters$levelRim(m, level)
                    && dynamicwaters$rimReachesWater(carvings, repaired, mx, mz, lx, lz, level, steps - 1)) return true;
        }
        return false;
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean dynamicwaters$ledgeOverFall(HydrologyManager.RiverCarving[] carvings, int[] original,
            boolean[] repaired, int lx, int lz, int fromX, int fromZ, int y, boolean further) {
        for (int d = 0; d < 4; d++) {
            final int mx = lx + DYNAMICWATERS$SIDE_X[d], mz = lz + DYNAMICWATERS$SIDE_Z[d];
            if (mx < 0 || mx > 15 || mz < 0 || mz > 15 || mx == fromX && mz == fromZ) continue;
            final int k = mx + mz * 16;
            final HydrologyManager.RiverCarving m = HydrologyManager.carveAt(carvings[k], y);
            if (m == null) continue;
            if ((HydrologyManager.holdsWater(m) || repaired[k] || m.modifies && !m.isWatershedWall && m.waterLevel == m.targetY)
                    && HydrologyManager.ownWater(m) && m.waterLevel <= y - DYNAMICWATERS$LEDGE_DROP) return true;
            if (further && (m.modifies ? m.targetY : original[k]) <= y - DYNAMICWATERS$LEDGE_DROP
                    && dynamicwaters$ledgeOverFall(carvings, original, repaired, mx, mz, lx, lz, y, false)) return true;
        }
        return false;
    }

    @org.spongepowered.asm.mixin.Shadow
    private net.minecraft.world.level.levelgen.NoiseChunk createNoiseChunk(ChunkAccess chunk, StructureManager structureManager,
            net.minecraft.world.level.levelgen.blending.Blender blender, RandomState random) {
        throw new AssertionError();
    }

    @org.spongepowered.asm.mixin.Unique
    private void dynamicwaters$setRiverBiome(ChunkAccess chunk, int x, int y, int z, Holder<Biome> riverBiome, Holder<Biome> frozenRiverBiome) {
    }

    @org.spongepowered.asm.mixin.Unique
    private static java.util.BitSet[] dynamicwaters$buildProtectionMap(WorldGenRegion level, StructureManager structureManager,
            ChunkPos chunkPos, int startX, int startZ) {
        java.util.List<net.minecraft.world.level.levelgen.structure.StructureStart> chunkStructures = structureManager.startsForStructure(chunkPos, s -> true);
        java.util.BitSet[] protectedBlocksMap = new java.util.BitSet[256];
        int minH = level.getMinBuildHeight();

        for (net.minecraft.world.level.levelgen.structure.StructureStart start : chunkStructures) {
            if (com.AdamNew.dynamicwaters.AbridgedCompat.isBridge(start.getStructure())) continue;
            net.minecraft.world.level.levelgen.structure.BoundingBox sBox = start.getBoundingBox();
            int pad = 8;

            if (sBox.maxX() + pad >= startX && sBox.minX() - pad <= startX + 15 &&
                sBox.maxZ() + pad >= startZ && sBox.minZ() - pad <= startZ + 15) {
                for (net.minecraft.world.level.levelgen.structure.StructurePiece piece : start.getPieces()) {
                    if (com.AdamNew.dynamicwaters.StructureBlend.followsGround(piece)) continue;
                    net.minecraft.world.level.levelgen.structure.BoundingBox pBox = piece.getBoundingBox();
                    if (pBox.maxX() + pad >= startX && pBox.minX() - pad <= startX + 15 &&
                        pBox.maxZ() + pad >= startZ && pBox.minZ() - pad <= startZ + 15) {
                        int pMinX = Math.max(0, pBox.minX() - startX);
                        int pMaxX = Math.min(15, pBox.maxX() - startX);
                        int pMinZ = Math.max(0, pBox.minZ() - startZ);
                        int pMaxZ = Math.min(15, pBox.maxZ() - startZ);

                        for (int px = pMinX; px <= pMaxX; px++) {
                            for (int pz = pMinZ; pz <= pMaxZ; pz++) {
                                int idx = px + pz * 16;
                                if (protectedBlocksMap[idx] == null) {
                                    protectedBlocksMap[idx] = new java.util.BitSet(level.getMaxBuildHeight() - minH + 1);
                                }
                                for (int sy = pBox.minY(); sy <= pBox.maxY(); sy++) {
                                    int bitIndex = sy - minH;
                                    if (bitIndex >= 0) {
                                        protectedBlocksMap[idx].set(bitIndex);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return protectedBlocksMap;
    }

        @Inject(method = "fillFromNoise", at = @At("HEAD"))
    //? if >=1.20.5 {
    private void dynamicwaters$prefetchRivers(net.minecraft.world.level.levelgen.blending.Blender blender, net.minecraft.world.level.levelgen.RandomState randomState, net.minecraft.world.level.StructureManager structureManager, net.minecraft.world.level.chunk.ChunkAccess chunk, CallbackInfoReturnable<java.util.concurrent.CompletableFuture<net.minecraft.world.level.chunk.ChunkAccess>> cir) {
    //?} else {
    /*private void dynamicwaters$prefetchRivers(java.util.concurrent.Executor executor, net.minecraft.world.level.levelgen.blending.Blender blender, net.minecraft.world.level.levelgen.RandomState randomState, net.minecraft.world.level.StructureManager structureManager, net.minecraft.world.level.chunk.ChunkAccess chunk, CallbackInfoReturnable<java.util.concurrent.CompletableFuture<net.minecraft.world.level.chunk.ChunkAccess>> cir) {
    *///?}

        if ((Object) this != HydrologyManager.getGlobalGenerator()) {
            return;
        }

        net.minecraft.world.level.ChunkPos pos = chunk.getPos();
        com.AdamNew.dynamicwaters.MainRivers.prefetchAround(
            pos.getMiddleBlockX(), pos.getMiddleBlockZ(),
            HydrologyManager.getGlobalGenerator(), chunk, randomState);

        com.AdamNew.dynamicwaters.HydrologyManager.prefetchWatershedsAround(
            pos.getMiddleBlockX(), pos.getMiddleBlockZ(),
            HydrologyManager.getGlobalGenerator(), chunk, randomState);
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean dynamicwaters$noBeard(ChunkAccess chunk) {
        for (net.minecraft.world.level.levelgen.structure.Structure s : chunk.getAllReferences().keySet()) {
            if (s.terrainAdaptation() != net.minecraft.world.level.levelgen.structure.TerrainAdjustment.NONE) return false;
        }
        return true;
    }

    @Inject(method = "buildSurface", at = @At("HEAD"))
    private void dynamicwaters$carveAndFillRiver(WorldGenRegion level, StructureManager structureManager, RandomState random, ChunkAccess chunk, CallbackInfo ci) {
        if (level.getLevel().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            return;
        }

        HydrologyManager.setSeed(level.getLevel().getSeed());
        HydrologyManager.setSeaLevel(((NoiseBasedChunkGenerator)(Object)this).getSeaLevel());

        net.minecraft.core.Registry<Biome> biomeRegistry = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        Holder<Biome> riverBiome = biomeRegistry.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.RIVER);
        HydrologyManager.riverBiomeHolder = riverBiome;
        Holder<Biome> frozenRiverBiome = biomeRegistry.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.FROZEN_RIVER);

        ChunkPos chunkPos = chunk.getPos();
        int startX = chunkPos.getMinBlockX();
        int startZ = chunkPos.getMinBlockZ();

        int seaLevel = ((NoiseBasedChunkGenerator)(Object)this).getSeaLevel();

        int minH = level.getMinBuildHeight();
        java.util.BitSet[] protectedBlocksMap = dynamicwaters$buildProtectionMap(level, structureManager, chunkPos, startX, startZ);

        final int[] preCarve = new int[256];
        HydrologyManager.rememberPreCarveHeights(chunkPos.toLong(), preCarve);

        final BlockState poolGround = ((NoiseBasedChunkGenerator) (Object) this).generatorSettings().value().defaultBlock();

        final com.AdamNew.dynamicwaters.SurfaceGround surfaceGround = new com.AdamNew.dynamicwaters.SurfaceGround(
                (NoiseBasedChunkGenerator) (Object) this, level, chunk, random,
                () -> chunk.getOrCreateNoiseChunk(c -> this.createNoiseChunk(c, structureManager,
                        net.minecraft.world.level.levelgen.blending.Blender.of(level), random)));

        @SuppressWarnings("unchecked")
        final Holder<Biome>[] columnBiomes = new Holder[256];

        final float[] openingSamples = HydrologyManager.caveOpeningSamples(startX, startZ,
                (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, random);

        final int[] noiseGround = dynamicwaters$noBeard(chunk)
                && net.minecraft.world.level.levelgen.blending.Blender.of(level) == net.minecraft.world.level.levelgen.blending.Blender.empty()
                ? new int[256] : null;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int originalY = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                if (noiseGround != null) noiseGround[x + z * 16] = originalY;

                final int opening = HydrologyManager.caveOpeningFloor(startX + x, startZ + z, originalY, seaLevel,
                        startX, startZ, openingSamples);
                if (opening > originalY && HydrologyManager.nearModWater(startX + x, startZ + z,
                        (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, chunk, random)) {
                    final int was = originalY;
                    originalY = HydrologyManager.fillHollow(chunk, startX + x, startZ + z, was, opening, poolGround,
                            protectedBlocksMap[x + z * 16], minH);
                    if (originalY != was) com.AdamNew.dynamicwaters.terrain.WatershedStats.caveOpeningsFilled.increment();
                }

                net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biomeHolder = chunk.getNoiseBiome(x >> 2, originalY >> 2, z >> 2);

                if (originalY < seaLevel - 1 && HydrologyManager.poolFilled(startX + x, startZ + z, originalY, seaLevel,
                        biomeHolder, (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, random)) {
                    final java.util.BitSet guard = protectedBlocksMap[x + z * 16];
                    final int g0 = Math.max(0, originalY - 2 - minH), g1 = Math.max(0, seaLevel + 2 - minH);
                    if (guard == null || guard.nextSetBit(g0) < 0 || guard.nextSetBit(g0) > g1) {
                        originalY = HydrologyManager.fillPool(chunk, startX + x, startZ + z, originalY, seaLevel, poolGround);
                    }
                }
                preCarve[x + z * 16] = originalY;
                columnBiomes[x + z * 16] = biomeHolder;
            }
        }
        com.AdamNew.dynamicwaters.LakeHollows.setChunkGround(startX, startZ, preCarve);
        HydrologyManager.rememberNoiseGround(chunkPos.toLong(), noiseGround);

        final HydrologyManager.RiverCarving[] carvings = new HydrologyManager.RiverCarving[256];
        for (int i = 0; i < 256; i++) {
            if (HydrologyManager.isOceanBiome(columnBiomes[i]) && preCarve[i] < seaLevel - 4) continue;
            carvings[i] = HydrologyManager.calculateRiverCarving(startX + (i & 15), startZ + (i >> 4), preCarve[i], seaLevel,
                    (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, chunk, random);
        }
        final int[] guard = HydrologyManager.caveGuard(carvings);

        final boolean[] mouths = new boolean[256];
        boolean refilled = false;
        for (int i = 0; i < 256; i++) {
            final int sx = startX + (i & 15), sz = startZ + (i >> 4);
            final HydrologyManager.RiverCarving shaft = carvings[i];
            if (shaft == null || !HydrologyManager.dryHollow(chunk, sx, sz, preCarve[i], seaLevel)) continue;

            final boolean lays = shaft.modifies
                    ? HydrologyManager.holdsWater(shaft) && shaft.targetY >= preCarve[i]
                    : shaft.waterLevel > preCarve[i] && HydrologyManager.repairsColumn(sx, sz,
                            (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, chunk, random);
            if (lays) {
                mouths[i] = true;
                guard[i] = Math.max(guard[i], shaft.waterLevel);
                continue;
            }
            if (guard[i] == Integer.MIN_VALUE) continue;
            final int was = preCarve[i];
            preCarve[i] = HydrologyManager.fillHollow(chunk, sx, sz, was, seaLevel - 1, poolGround, protectedBlocksMap[i], minH);
            if (preCarve[i] == was) continue;
            refilled = true;

            int rim = preCarve[i];
            for (int dz = -3; dz <= 3; dz++) {
                for (int dx = -3; dx <= 3; dx++) {
                    final int nx = (i & 15) + dx, nz = (i >> 4) + dz;
                    if (nx >= 0 && nx < 16 && nz >= 0 && nz < 16) rim = Math.max(rim, preCarve[nx + nz * 16]);
                }
            }
            HydrologyManager.gorgeDress(chunk, sx, sz, preCarve[i], seaLevel - 1, false, protectedBlocksMap[i], minH,
                    surfaceGround, rim);
        }

        final int[] laidBed = new int[256];
        System.arraycopy(preCarve, 0, laidBed, 0, 256);
        final boolean[] channelBed = new boolean[256];
        final boolean[] unknown = new boolean[256];
        for (int i = 0; i < 256; i++) {
            if (!mouths[i]) continue;
            final int water = carvings[i].waterLevel;
            final HydrologyManager.RiverCarving bed = HydrologyManager.calculateRiverCarving(startX + (i & 15), startZ + (i >> 4),
                    water + 1, seaLevel, (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, chunk, random);
            if (bed.modifies && !bed.isWatershedWall && bed.waterLevel >= water && bed.targetY < water - 1) {
                laidBed[i] = bed.targetY;
                channelBed[i] = true;
            } else {
                unknown[i] = true;
            }
        }
        for (int i = 0; i < 256; i++) {
            if (!mouths[i]) continue;
            final int was = preCarve[i];
            final int sx = startX + (i & 15), sz = startZ + (i >> 4);
            if (channelBed[i]) {
                final int floor = Math.min(laidBed[i], HydrologyManager.shaftFloor(i, Integer.MIN_VALUE, carvings[i].waterLevel,
                        laidBed, carvings, unknown, channelBed));
                preCarve[i] = floor < was ? HydrologyManager.digHollow(chunk, sx, sz, was, floor, protectedBlocksMap[i], minH)
                        : HydrologyManager.fillHollow(chunk, sx, sz, was, floor, poolGround, protectedBlocksMap[i], minH);
            } else {
                final int floor = HydrologyManager.shaftFloor(i, was, carvings[i].waterLevel, laidBed, carvings, unknown, channelBed);
                preCarve[i] = HydrologyManager.fillHollow(chunk, sx, sz, was, floor, poolGround, protectedBlocksMap[i], minH);
            }
            if (preCarve[i] != was) refilled = true;
        }
        for (int i = 0; i < 256; i++) {
            if (guard[i] == Integer.MIN_VALUE) continue;
            HydrologyManager.cancelCaves(chunk, startX + (i & 15), startZ + (i >> 4), preCarve[i], guard[i], poolGround,
                    protectedBlocksMap[i], minH);
        }

        if (refilled) {
            for (int i = 0; i < 256; i++) {
                carvings[i] = HydrologyManager.isOceanBiome(columnBiomes[i]) && preCarve[i] < seaLevel - 4 ? null
                        : HydrologyManager.calculateRiverCarving(startX + (i & 15), startZ + (i >> 4), preCarve[i], seaLevel,
                                (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, chunk, random);
            }
        }
        HydrologyManager.dropVoidBerms(carvings, preCarve, startX, startZ, seaLevel,
                (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, chunk, random);

        HydrologyManager.sinkFallPosts(carvings, preCarve, startX, startZ, seaLevel,
                (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, chunk, random);

        HydrologyManager.fillNotches(carvings, preCarve, startX, startZ, seaLevel,
                (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, chunk, random);

        HydrologyManager.openPillars(carvings, preCarve, startX, startZ, seaLevel,
                (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, chunk, random);

        com.AdamNew.dynamicwaters.StructureBlend.easeChunk(carvings, startX, startZ, preCarve,
                com.AdamNew.dynamicwaters.StructureBlend.piecesNear(structureManager, chunkPos),
                (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, chunk, random);

        final HydrologyManager.RiverCarving[] laidCarvings = new HydrologyManager.RiverCarving[256];

        final int[] ownWater = new int[256];
        java.util.Arrays.fill(ownWater, Integer.MIN_VALUE);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                double worldX = startX + x;
                double worldZ = startZ + z;

                int originalY = preCarve[x + z * 16];
                final net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biomeHolder = columnBiomes[x + z * 16];
                if (HydrologyManager.isOceanBiome(biomeHolder) && originalY < seaLevel - 4) {
                    continue;
                }

                HydrologyManager.RiverCarving carving = carvings[x + z * 16] != null ? carvings[x + z * 16]
                        : HydrologyManager.calculateRiverCarving(worldX, worldZ, originalY, seaLevel, ((net.minecraft.world.level.chunk.ChunkGenerator)(Object)this), chunk, random);
                laidCarvings[x + z * 16] = carving;
                int targetY = carving.targetY;
                int cavernRoofY = carving.cavernRoofY;
                int carveTopY = Math.min(originalY, cavernRoofY);

                java.util.BitSet protectedBlocks = protectedBlocksMap[x + z * 16];
                if (protectedBlocks == null) {
                    protectedBlocks = new java.util.BitSet(0);
                }

                boolean hasSurfaceStructure = false;
                if (!protectedBlocks.isEmpty()) {
                    for (int sy = targetY - 2; sy <= carveTopY + 5; sy++) {
                        int bitIndex = sy - minH;
                        if (bitIndex >= 0 && protectedBlocks.get(bitIndex)) {
                            hasSurfaceStructure = true;
                            break;
                        }
                    }
                }

                if (carving.gorgeSeal && !hasSurfaceStructure) {
                    HydrologyManager.gorgeSeal(chunk, startX + x, startZ + z, seaLevel, originalY, protectedBlocks, minH);
                }

                if (carving.modifies) {
                    BlockState topBlock = Blocks.GRASS_BLOCK.defaultBlockState();
                    BlockState fillerBlock = Blocks.DIRT.defaultBlockState();
                    BlockState baseBlock = Blocks.STONE.defaultBlockState();

                    for (int ty = originalY; ty > Math.max(level.getMinBuildHeight(), originalY - 10); ty--) {
                        BlockState s = chunk.getBlockState(new BlockPos(startX + x, ty, startZ + z));
                        boolean isSOre = s.is(com.AdamNew.dynamicwaters.platform.ModTags.ORES);
                        if (s.isSolid() && !isSOre) {
                            topBlock = s;
                            fillerBlock = s;
                            baseBlock = s;

                            for (int fy = ty - 1; fy > Math.max(level.getMinBuildHeight(), ty - 6); fy--) {
                                BlockState fs = chunk.getBlockState(new BlockPos(startX + x, fy, startZ + z));
                                boolean isFsOre = fs.is(com.AdamNew.dynamicwaters.platform.ModTags.ORES);
                                if (fs.isSolid() && !fs.equals(topBlock) && !isFsOre) {
                                    fillerBlock = fs;
                                    baseBlock = fs;

                                    for (int by = fy - 1; by > Math.max(level.getMinBuildHeight(), fy - 15); by--) {
                                        BlockState bs = chunk.getBlockState(new BlockPos(startX + x, by, startZ + z));
                                        boolean isBsOre = bs.is(com.AdamNew.dynamicwaters.platform.ModTags.ORES);
                                        if (bs.isSolid() && !bs.equals(fillerBlock) && !isBsOre) {
                                            baseBlock = bs;
                                            break;
                                        }
                                    }
                                    break;
                                }
                            }
                            break;
                        }
                    }

                    if (hasSurfaceStructure) {
                        continue;
                    }

                    if (carving.isWatershedWall && targetY < originalY) {
                        for (int y = carveTopY; y > targetY; y--) {
                            if (y >= minH && protectedBlocks.get(y - minH)) continue;
                            chunk.setBlockState(new BlockPos(startX + x, y, startZ + z), Blocks.AIR.defaultBlockState(), false);
                        }
                        if (targetY >= minH && !protectedBlocks.get(targetY - minH)) {
                            boolean steep = (carving.waterLevel > targetY + 3);
                            if (steep) {
                                chunk.setBlockState(new BlockPos(startX + x, targetY, startZ + z), Blocks.GRAVEL.defaultBlockState(), false);
                                chunk.setBlockState(new BlockPos(startX + x, targetY - 1, startZ + z), baseBlock, false);
                                chunk.setBlockState(new BlockPos(startX + x, targetY - 2, startZ + z), baseBlock, false);
                            } else {
                                chunk.setBlockState(new BlockPos(startX + x, targetY, startZ + z), topBlock, false);
                                chunk.setBlockState(new BlockPos(startX + x, targetY - 1, startZ + z), fillerBlock, false);
                                chunk.setBlockState(new BlockPos(startX + x, targetY - 2, startZ + z), fillerBlock, false);
                            }
                        }
                    }

                    if (carving.isWatershedWall && targetY > originalY) {
                        for (int y = originalY + 1; y <= targetY; y++) {
                            if (y >= minH && protectedBlocks.get(y - minH)) continue;
                            if (y == targetY) {
                                chunk.setBlockState(new BlockPos(startX + x, y, startZ + z), topBlock, false);
                            } else if (y >= targetY - 2) {
                                chunk.setBlockState(new BlockPos(startX + x, y, startZ + z), fillerBlock, false);
                            } else {
                                chunk.setBlockState(new BlockPos(startX + x, y, startZ + z), baseBlock, false);
                            }
                        }
                    }

                    if (originalY >= 90) {
                        for (int y = seaLevel; y <= originalY; y++) {
                            if (y >= minH && protectedBlocks.get(y - minH)) continue;
                            BlockState currentState = chunk.getBlockState(new BlockPos(startX + x, y, startZ + z));
                            if (currentState.isAir()) {
                                chunk.setBlockState(new BlockPos(startX + x, y, startZ + z), baseBlock, false);
                            }
                        }
                    }

                    int fillFrom = Math.max(minH, Math.min(carving.sealFloorY, targetY));

                    for (int scan = fillFrom; scan <= targetY; scan++) {
                        if (scan >= minH && protectedBlocks.get(scan - minH)) continue;
                        BlockPos pos = new BlockPos(startX + x, scan, startZ + z);
                        BlockState s = chunk.getBlockState(pos);

                        boolean isBuildingUp = scan > originalY;
                        boolean canPlace = s.isAir() || (!s.getFluidState().isEmpty() && (!isBuildingUp || !carving.isWatershedWall));

                        if (canPlace) {
                            BlockState stateToPlace;
                            if (carving.isWatershedWall) {
                                boolean sealSteep = (carving.waterLevel > targetY + 3);
                                if (scan == targetY) {
                                    stateToPlace = sealSteep ? Blocks.GRAVEL.defaultBlockState() : topBlock;
                                } else if (scan >= targetY - 2) {
                                    stateToPlace = sealSteep ? baseBlock : fillerBlock;
                                } else {
                                    stateToPlace = baseBlock;
                                }
                            } else {
                                stateToPlace = (originalY > carving.waterLevel + 2) ? baseBlock : fillerBlock;
                            }

                            if (stateToPlace.getBlock() instanceof net.minecraft.world.level.block.FallingBlock && scan - 1 >= minH) {
                                BlockPos belowPos = new BlockPos(startX + x, scan - 1, startZ + z);
                                BlockState belowS = chunk.getBlockState(belowPos);
                                if (belowS.isAir() || !belowS.getFluidState().isEmpty()) {
                                    chunk.setBlockState(belowPos, Blocks.STONE.defaultBlockState(), false);
                                }
                            }

                            chunk.setBlockState(pos, stateToPlace, false);
                        }
                    }

                    if (targetY < carveTopY) {
                        for (int y = carveTopY; y > targetY; y--) {
                            if (y >= minH && protectedBlocks.get(y - minH)) continue;
                            chunk.setBlockState(new BlockPos(startX + x, y, startZ + z), Blocks.AIR.defaultBlockState(), false);
                        }
                    }

                    if (targetY < originalY && carveTopY >= originalY) {
                        for (int y = Math.max(originalY, seaLevel - 1) + 1; y < level.getMaxBuildHeight(); y++) {
                            if (y >= minH && protectedBlocks.get(y - minH)) break;
                            final BlockPos above = new BlockPos(startX + x, y, startZ + z);
                            if (!chunk.getBlockState(above).is(Blocks.WATER)) break;
                            chunk.setBlockState(above, Blocks.AIR.defaultBlockState(), false);
                        }
                    }

                    HydrologyManager.carveUnder(chunk, startX + x, startZ + z, carving, protectedBlocks, minH, false);

                    if (targetY > originalY + 4 && !carving.isWatershed) {
                        continue;
                    } else if (targetY > originalY && !carving.isWatershed) {
                        targetY = originalY;
                    }

                    if (targetY <= carving.waterLevel && !carving.isWatershedWall) {
                        ownWater[x + z * 16] = carving.waterLevel;
                        for (int y = carving.waterLevel; y >= targetY + 1; y--) {
                            if (y >= minH && protectedBlocks.get(y - minH)) continue;

                            BlockState riverWater = Blocks.WATER.defaultBlockState();

                            if (carving.isMountainRiver && y < carving.waterLevel) {
                                riverWater = riverWater.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LEVEL, 8);
                            }

                            if (!carving.isWatershed && carving.channelWidth >= 4.0 && carving.distanceFromCenter < carving.channelWidth - 3.5) {
                                dynamicwaters$setRiverBiome(chunk, startX + x, y, startZ + z, riverBiome, frozenRiverBiome);
                            }
                            chunk.setBlockState(new BlockPos(startX + x, y, startZ + z), riverWater, false);

                            if ((carving.isMountainRiver || carving.fallLip) && y == carving.waterLevel) {
                                chunk.markPosForPostprocessing(new BlockPos(startX + x, y, startZ + z));
                            }
                        }
                        if (carving.isWatershed) {
                            int depth = carving.waterLevel - targetY;
                            int hash = (int)(startX + x) * 31337 + (int)(startZ + z) * 42069;
                            hash ^= (hash >> 16);
                            int hashAbs = Math.abs(hash % 100);
                            if (depth >= 3 && hashAbs < 5 && targetY >= minH - 1 && !protectedBlocks.get(targetY + 1 - minH) && !protectedBlocks.get(targetY + 2 - minH)) {
                                chunk.setBlockState(new BlockPos(startX + x, targetY + 1, startZ + z), Blocks.TALL_SEAGRASS.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER), false);
                                chunk.setBlockState(new BlockPos(startX + x, targetY + 2, startZ + z), Blocks.TALL_SEAGRASS.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), false);
                            } else if (depth >= 2 && hashAbs < 15 && targetY >= minH - 1 && !protectedBlocks.get(targetY + 1 - minH)) {
                                chunk.setBlockState(new BlockPos(startX + x, targetY + 1, startZ + z), Blocks.SEAGRASS.defaultBlockState(), false);
                            }
                        }

                        if (targetY < originalY && (targetY < minH || !protectedBlocks.get(targetY - minH))) {
                            chunk.setBlockState(new BlockPos(startX + x, targetY, startZ + z), Blocks.STONE.defaultBlockState(), false);
                            int hash = (int)(startX + x) * 31337 + (int)(startZ + z) * 42069;
                            hash ^= (hash >> 16);
                            hash ^= (hash << 5);
                            int hashAbs = Math.abs(hash % 100);

                            final int waterTop = carving.raisedWater != Integer.MIN_VALUE ? carving.raisedWater + 1 : seaLevel;
                            if (targetY < waterTop - 2) {
                                if (hashAbs < 3 && targetY < waterTop - 3 && targetY >= minH - 1 && !protectedBlocks.get(targetY + 1 - minH) && !protectedBlocks.get(targetY + 2 - minH)) {
                                    chunk.setBlockState(new BlockPos(startX + x, targetY + 1, startZ + z), Blocks.TALL_SEAGRASS.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER), false);
                                    chunk.setBlockState(new BlockPos(startX + x, targetY + 2, startZ + z), Blocks.TALL_SEAGRASS.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), false);
                                } else if (hashAbs < 10 && targetY >= minH - 1 && !protectedBlocks.get(targetY + 1 - minH)) {
                                    chunk.setBlockState(new BlockPos(startX + x, targetY + 1, startZ + z), Blocks.SEAGRASS.defaultBlockState(), false);
                                }
                            }
                        }
                    }

                    if ((carving.gorgeWall || carving.dressCut) && targetY >= carving.waterLevel && targetY < originalY) {
                        HydrologyManager.gorgeDress(chunk, startX + x, startZ + z, targetY, carving.waterLevel,
                                carving.gorgeSteep, protectedBlocks, minH, surfaceGround, originalY);
                    }
                }
            }
        }
        HydrologyManager.rememberSurfaceCarvings(chunkPos.toLong(), laidCarvings);
        HydrologyManager.lowerPonds(chunk, startX, startZ, ownWater, protectedBlocksMap, minH,
                (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, random);
        com.AdamNew.dynamicwaters.LakeHollows.clearChunkGround();

        com.AdamNew.dynamicwaters.OpenedGroundBiomes.repaint(chunk, preCarve, random.sampler());
    }

    //? if >=26 {
    /*@Inject(method = "applyCarvers", at = @At("HEAD"))
    private void dynamicwaters$saveHeightsBeforeCarvers(WorldGenRegion level, long seed, RandomState randomState, net.minecraft.world.level.biome.BiomeManager biomeManager, StructureManager structureManager, ChunkAccess chunk, CallbackInfo ci) {
        dynamicwaters$beforeCarvers(level, chunk, true);
    }

    @Inject(method = "applyCarvers", at = @At("RETURN"))
    private void dynamicwaters$carversLaid(WorldGenRegion level, long seed, RandomState randomState, net.minecraft.world.level.biome.BiomeManager biomeManager, StructureManager structureManager, ChunkAccess chunk, CallbackInfo ci) {
        HydrologyManager.laidChunk(chunk.getPos().x, chunk.getPos().z, false);
    }

    @Inject(method = "applyCarvers", at = @At("RETURN"))
    private void dynamicwaters$repairRiverAfterCarvers(WorldGenRegion level, long seed, RandomState randomState, net.minecraft.world.level.biome.BiomeManager biomeManager, StructureManager structureManager, ChunkAccess chunk, CallbackInfo ci) {
        dynamicwaters$repairRiver(level, randomState, structureManager, chunk, true);
    }
    *///?} else {
    @Inject(method = "applyCarvers", at = @At("HEAD"))
    private void dynamicwaters$saveHeightsBeforeCarvers(WorldGenRegion level, long seed, RandomState randomState, net.minecraft.world.level.biome.BiomeManager biomeManager, StructureManager structureManager, ChunkAccess chunk, net.minecraft.world.level.levelgen.GenerationStep.Carving step, CallbackInfo ci) {
        dynamicwaters$beforeCarvers(level, chunk, step == net.minecraft.world.level.levelgen.GenerationStep.Carving.AIR || step == net.minecraft.world.level.levelgen.GenerationStep.Carving.LIQUID);
    }

    @Inject(method = "applyCarvers", at = @At("RETURN"))
    private void dynamicwaters$carversLaid(WorldGenRegion level, long seed, RandomState randomState, net.minecraft.world.level.biome.BiomeManager biomeManager, StructureManager structureManager, ChunkAccess chunk, net.minecraft.world.level.levelgen.GenerationStep.Carving step, CallbackInfo ci) {
        HydrologyManager.laidChunk(chunk.getPos().x, chunk.getPos().z, false);
    }

    @Inject(method = "applyCarvers", at = @At("RETURN"))
    private void dynamicwaters$repairRiverAfterCarvers(WorldGenRegion level, long seed, RandomState randomState, net.minecraft.world.level.biome.BiomeManager biomeManager, StructureManager structureManager, ChunkAccess chunk, net.minecraft.world.level.levelgen.GenerationStep.Carving step, CallbackInfo ci) {
        dynamicwaters$repairRiver(level, randomState, structureManager, chunk, step == net.minecraft.world.level.levelgen.GenerationStep.Carving.AIR || step == net.minecraft.world.level.levelgen.GenerationStep.Carving.LIQUID);
    }
    //?}

    @org.spongepowered.asm.mixin.Unique
    private void dynamicwaters$beforeCarvers(WorldGenRegion level, ChunkAccess chunk, boolean carved) {
        if (level.getLevel().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            return;
        }
        if (carved) {
            int[][] heights = ORIGINAL_HEIGHT_CACHE.get();

            final int[] pre = HydrologyManager.takePreCarveHeights(chunk.getPos().toLong());
            final HydrologyManager.RiverCarving[] surface = HydrologyManager.takeSurfaceCarvings(chunk.getPos().toLong());
            SURFACE_CARVINGS.set(pre != null ? surface : null);
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    heights[x][z] = pre != null ? pre[x + z * 16] : chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                }
            }

            HydrologyManager.layingChunk(chunk.getPos().x, chunk.getPos().z);
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private void dynamicwaters$repairRiver(WorldGenRegion level, RandomState randomState, StructureManager structureManager, ChunkAccess chunk, boolean carved) {
        if (level.getLevel().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            return;
        }

        HydrologyManager.setSeed(level.getLevel().getSeed());

        net.minecraft.core.Registry<Biome> biomeRegistry = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        Holder<Biome> riverBiome = biomeRegistry.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.RIVER);
        HydrologyManager.riverBiomeHolder = riverBiome;
        Holder<Biome> frozenRiverBiome = biomeRegistry.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.FROZEN_RIVER);

        if (carved) {
            ChunkPos chunkPos = chunk.getPos();
            int startX = chunkPos.getMinBlockX();
            int startZ = chunkPos.getMinBlockZ();
            int seaLevel = ((NoiseBasedChunkGenerator)(Object)this).getSeaLevel();
            int minH = level.getMinBuildHeight();
            java.util.BitSet[] protectedBlocksMap2 = dynamicwaters$buildProtectionMap(level, structureManager, chunkPos, startX, startZ);

            final HydrologyManager.RiverCarving[] skinCarvings = new HydrologyManager.RiverCarving[256];
            final int[] skinOriginal = new int[256];

            final boolean[] repairedWater = new boolean[256];

            final int[][] preHeights = ORIGINAL_HEIGHT_CACHE.get();
            final int[] repairGround = new int[256];
            for (int i = 0; i < 256; i++) repairGround[i] = preHeights[i & 15][i >> 4];
            com.AdamNew.dynamicwaters.LakeHollows.setChunkGround(startX, startZ, repairGround);

            final boolean repairsNone = HydrologyManager.repairsNoneInChunk(startX, startZ,
                    (net.minecraft.world.level.chunk.ChunkGenerator) (Object) this, chunk, randomState);
            com.AdamNew.dynamicwaters.terrain.WatershedStats.repairChunks.increment();
            if (repairsNone) com.AdamNew.dynamicwaters.terrain.WatershedStats.repairChunksSkipped.increment();

            java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> blendPieces2 = null;
            for (int x = 0; x < 16 && !repairsNone; x++) {
                for (int z = 0; z < 16; z++) {
                    double worldX = startX + x;
                    double worldZ = startZ + z;

                    net.minecraft.world.level.chunk.ChunkGenerator generator = ((net.minecraft.world.level.chunk.ChunkGenerator)(Object)this);

                    com.AdamNew.dynamicwaters.river.RiverContext macroInfo =
                        com.AdamNew.dynamicwaters.MainRivers.findNearest(worldX, worldZ, generator, chunk, randomState);
                    boolean inRiver = HydrologyManager.repairsColumn(worldX, worldZ, generator, chunk, randomState, macroInfo);
                    final double macroWidth = macroInfo != null ? Math.sqrt(macroInfo.widthSq()) : 0.0;

                    boolean skinOnly = false;
                    if (!inRiver) {
                        final double skinR = macroInfo == null ? 0.0 : HydrologyManager.normalRiverSkinRadius(macroWidth);

                        if ((macroInfo == null || macroInfo.distSq() >= skinR * skinR)
                                && !com.AdamNew.dynamicwaters.RiverHeadLakes.dressed(worldX, worldZ, seaLevel, generator, randomState)) {
                            continue;
                        }
                        skinOnly = true;
                    }

                    int originalY = ORIGINAL_HEIGHT_CACHE.get()[x][z];

                    net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biomeHolder = chunk.getNoiseBiome(x >> 2, originalY >> 2, z >> 2);

                    if (HydrologyManager.isOceanBiome(biomeHolder) && originalY < seaLevel - 15) {
                        continue;
                    }

                    final HydrologyManager.RiverCarving[] laid = SURFACE_CARVINGS.get();
                    HydrologyManager.RiverCarving carving = laid != null ? laid[x + z * 16] : null;
                    if (carving == null) {
                        carving = HydrologyManager.calculateRiverCarving(worldX, worldZ, originalY, seaLevel, ((net.minecraft.world.level.chunk.ChunkGenerator)(Object)this), chunk, randomState);

                        if (blendPieces2 == null) {
                            blendPieces2 = com.AdamNew.dynamicwaters.StructureBlend.piecesNear(structureManager, chunkPos);
                        }
                        com.AdamNew.dynamicwaters.StructureBlend.ease(carving, startX + x, startZ + z, originalY, blendPieces2,
                                generator, chunk, randomState);
                    } else {
                        com.AdamNew.dynamicwaters.terrain.WatershedStats.carvingsReused.increment();
                        if (LAB_CARVE_CHECK) {
                            final HydrologyManager.RiverCarving fresh = HydrologyManager.calculateRiverCarving(worldX, worldZ, originalY,
                                    seaLevel, ((net.minecraft.world.level.chunk.ChunkGenerator) (Object) this), chunk, randomState);
                            if (blendPieces2 == null) {
                                blendPieces2 = com.AdamNew.dynamicwaters.StructureBlend.piecesNear(structureManager, chunkPos);
                            }
                            com.AdamNew.dynamicwaters.StructureBlend.ease(fresh, startX + x, startZ + z, originalY, blendPieces2,
                                    generator, chunk, randomState);
                            com.AdamNew.dynamicwaters.terrain.WatershedStats.carvingsChecked.increment();
                            if (!HydrologyManager.sameCarving(carving, fresh)) {
                                com.AdamNew.dynamicwaters.terrain.WatershedStats.carvingsDiffering.increment();
                                com.mojang.logging.LogUtils.getLogger().info("[labCarveCheck] differs at {} {} ground {}",
                                        startX + x, startZ + z, originalY);
                            }
                        }
                    }
                    HydrologyManager.labCarveDump(startX + x, startZ + z, originalY, carving,
                            ((net.minecraft.world.level.chunk.ChunkGenerator)(Object)this), chunk, randomState);
                    int targetY = carving.modifies ? carving.targetY : originalY;
                    int cavernRoofY = carving.cavernRoofY;
                    int carveTopY = Math.min(originalY, cavernRoofY);

                    java.util.BitSet protectedBlocks2 = protectedBlocksMap2[x + z * 16];
                    if (protectedBlocks2 == null) {
                        protectedBlocks2 = new java.util.BitSet(0);
                    }
                    boolean hasSurfaceStructure2 = false;
                    if (!protectedBlocks2.isEmpty()) {
                        for (int sy = targetY - 2; sy <= carveTopY + 5; sy++) {
                            int bitIndex = sy - minH;
                            if (bitIndex >= 0 && protectedBlocks2.get(bitIndex)) {
                                hasSurfaceStructure2 = true;
                                break;
                            }
                        }
                    }

                    if (hasSurfaceStructure2) {
                        continue;
                    }
                    skinCarvings[x + z * 16] = carving;
                    skinOriginal[x + z * 16] = originalY;
                    if (skinOnly) continue;

                    if (carving.isPillar) {
                        for (int y = originalY; y >= seaLevel - 15; y--) {
                            if (y >= minH && protectedBlocks2.get(y - minH)) continue;
                            BlockState s = chunk.getBlockState(new BlockPos(startX + x, y, startZ + z));
                            if (s.isAir() || s.is(Blocks.WATER)) {
                                chunk.setBlockState(new BlockPos(startX + x, y, startZ + z), Blocks.STONE.defaultBlockState(), false);
                            }
                        }
                        continue;
                    }

                    if (!carving.isWatershedWall && targetY == originalY && carving.waterLevel <= originalY) {
                        continue;
                    }
                    if (!carving.isWatershedWall && carving.waterLevel > targetY) repairedWater[x + z * 16] = true;

                    BlockState topBlock2 = Blocks.GRASS_BLOCK.defaultBlockState();
                    BlockState fillerBlock2 = Blocks.DIRT.defaultBlockState();
                    BlockState baseBlock2 = Blocks.STONE.defaultBlockState();
                    for (int ty2 = Math.max(originalY, targetY + 1); ty2 > Math.max(level.getMinBuildHeight(), Math.max(originalY, targetY + 1) - 12); ty2--) {
                        BlockState s2 = chunk.getBlockState(new BlockPos(startX + x, ty2, startZ + z));
                        boolean isOre2 = s2.is(com.AdamNew.dynamicwaters.platform.ModTags.ORES);
                        if (s2.isSolid() && !isOre2 && !s2.is(Blocks.WATER)) {
                            topBlock2 = s2;
                            fillerBlock2 = s2;
                            baseBlock2 = s2;
                            for (int fy2 = ty2 - 1; fy2 > Math.max(level.getMinBuildHeight(), ty2 - 6); fy2--) {
                                BlockState fs2 = chunk.getBlockState(new BlockPos(startX + x, fy2, startZ + z));
                                boolean isFsOre2 = fs2.is(com.AdamNew.dynamicwaters.platform.ModTags.ORES);
                                if (fs2.isSolid() && !fs2.equals(topBlock2) && !isFsOre2) {
                                    fillerBlock2 = fs2;
                                    baseBlock2 = fs2;
                                    for (int by2 = fy2 - 1; by2 > Math.max(level.getMinBuildHeight(), fy2 - 15); by2--) {
                                        BlockState bs2 = chunk.getBlockState(new BlockPos(startX + x, by2, startZ + z));
                                        boolean isBsOre2 = bs2.is(com.AdamNew.dynamicwaters.platform.ModTags.ORES);
                                        if (bs2.isSolid() && !bs2.equals(fillerBlock2) && !isBsOre2) {
                                            baseBlock2 = bs2;
                                            break;
                                        }
                                    }
                                    break;
                                }
                            }
                            break;
                        }
                    }

                    int sealedFloorY = targetY;
                    for (int scan = targetY; scan >= minH; scan--) {
                        if (protectedBlocks2.get(scan - minH)) break;
                        BlockPos scanPos = new BlockPos(startX + x, scan, startZ + z);
                        BlockState s = chunk.getBlockState(scanPos);

                        if (s.isAir() || s.is(Blocks.WATER) || s.is(Blocks.LAVA) || !com.AdamNew.dynamicwaters.platform.Compat.solidRender(s, chunk, scanPos)) {
                            BlockState sealState = (targetY - scan < 3) ? fillerBlock2 : baseBlock2;
                            chunk.setBlockState(scanPos, sealState, false);
                            sealedFloorY = scan;
                        } else {
                            break;
                        }
                    }

                    int repairBottomY = Math.min(sealedFloorY, carving.waterLevel - 8);
                    if (carving.isWatershedWall) {
                        int maxPipeDepth = carving.waterLevel - 5;
                        repairBottomY = Math.max(maxPipeDepth, Math.min(repairBottomY, originalY));
                    }

                    int repairTopY = carving.isWatershedWall ? Math.max(originalY, targetY + 2) : Math.max(carveTopY, carving.waterLevel);

                    for (int y = repairTopY; y > repairBottomY; y--) {
                        if (y >= minH && protectedBlocks2.get(y - minH)) continue;
                        BlockPos pos = new BlockPos(startX + x, y, startZ + z);

                        BlockState stateToPlace = null;
                        boolean postProcessWater = false;

                        if (y > targetY) {
                            if (!carving.isWatershedWall && y <= carving.waterLevel) {
                                boolean isMainTunnel = (!carving.isWatershed && carving.cavernRoofY < originalY - 2 && originalY > carving.waterLevel + 5);
                                boolean isStoneWall = (carving.distanceFromCenter >= carving.channelWidth + 2.0);
                                if (isMainTunnel && isStoneWall) {
                                    stateToPlace = Blocks.STONE.defaultBlockState();
                                } else {
                                    stateToPlace = Blocks.WATER.defaultBlockState();
                                    postProcessWater = carving.isMountainRiver;

                                    if (!carving.isWatershed && carving.channelWidth >= 4.0 && carving.distanceFromCenter < carving.channelWidth - 3.5) {
                                        dynamicwaters$setRiverBiome(chunk, startX + x, y, startZ + z, riverBiome, frozenRiverBiome);
                                    }
                                }
                            } else {
                                stateToPlace = Blocks.AIR.defaultBlockState();
                            }
                        } else {
                            if (!carving.isWatershedWall) {
                                stateToPlace = (originalY > carving.waterLevel + 2) ? baseBlock2 : fillerBlock2;
                            } else {
                                if (y == targetY && targetY >= carving.waterLevel) {
                                    stateToPlace = topBlock2;
                                } else {
                                    stateToPlace = (originalY > carving.waterLevel + 2) ? baseBlock2 : fillerBlock2;
                                }
                            }
                        }

                        BlockState currentState = chunk.getBlockState(pos);
                        boolean shouldOverwrite = (currentState.isAir() || currentState.is(Blocks.WATER) || currentState.is(Blocks.LAVA) || !com.AdamNew.dynamicwaters.platform.Compat.solidRender(currentState, chunk, pos) || y > targetY);

                        if (shouldOverwrite && stateToPlace != null) {
                            chunk.setBlockState(pos, stateToPlace, false);
                            if (postProcessWater) {
                                chunk.markPosForPostprocessing(pos);
                            }
                        }
                    }

                    if (repairTopY >= originalY && repairTopY > targetY) {
                        for (int y = repairTopY + 1; y < chunk.getMaxBuildHeight(); y++) {
                            if (y >= minH && protectedBlocks2.get(y - minH)) break;
                            final BlockPos pos = new BlockPos(startX + x, y, startZ + z);
                            final BlockState s = chunk.getBlockState(pos);
                            if (s.isAir() || !s.getFluidState().isEmpty()) break;
                            chunk.setBlockState(pos, Blocks.AIR.defaultBlockState(), false);
                        }
                    }

                    HydrologyManager.carveUnder(chunk, startX + x, startZ + z, carving, protectedBlocks2, minH, true);
                }
            }

            dynamicwaters$containWater(chunk, startX, startZ, skinCarvings, skinOriginal, repairedWater, protectedBlocksMap2, minH);
            com.AdamNew.dynamicwaters.LakeHollows.clearChunkGround();
            com.AdamNew.dynamicwaters.shore.ShoreSkin.apply(chunk, skinCarvings, skinOriginal, repairedWater, protectedBlocksMap2, minH, startX, startZ,
                    ((net.minecraft.world.level.chunk.ChunkGenerator)(Object)this).getBiomeSource(), randomState.sampler());

            com.AdamNew.dynamicwaters.shore.RiverBeach.dress(chunk, skinCarvings, protectedBlocksMap2, minH, startX, startZ,
                    ((net.minecraft.world.level.chunk.ChunkGenerator)(Object)this).getBiomeSource(), randomState.sampler());

            com.AdamNew.dynamicwaters.shore.Boulders.fordRocks(chunk, skinCarvings, protectedBlocksMap2, minH, startX, startZ,
                    ((net.minecraft.world.level.chunk.ChunkGenerator)(Object)this).getBiomeSource(), randomState);

            com.AdamNew.dynamicwaters.shore.WaterPlants.plant(chunk, skinCarvings, skinOriginal, protectedBlocksMap2, minH, startX, startZ,
                    ((net.minecraft.world.level.chunk.ChunkGenerator)(Object)this).getBiomeSource(), randomState.sampler());
            com.AdamNew.dynamicwaters.shore.Boulders.place(chunk, skinCarvings, protectedBlocksMap2, minH, startX, startZ,
                    ((net.minecraft.world.level.chunk.ChunkGenerator)(Object)this).getBiomeSource(), randomState);
        }
    }
}
