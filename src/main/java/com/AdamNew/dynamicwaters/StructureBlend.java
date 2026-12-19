package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.river.RiverContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.FeaturePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

import java.util.ArrayList;
import java.util.List;

public final class StructureBlend {
    public static final double BLEND = 12.0;

    private static final double WATER_CLEAR = 3.0;

    private StructureBlend() {
    }

    public static boolean followsGround(StructurePiece piece) {
        if (!(piece instanceof PoolElementStructurePiece pool)) return false;
        final StructurePoolElement element = pool.getElement();
        return element instanceof FeaturePoolElement
                || element.getProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING;
    }

    public static List<BoundingBox> piecesNear(StructureManager structureManager, ChunkPos chunkPos) {
        final int x0 = chunkPos.getMinBlockX(), z0 = chunkPos.getMinBlockZ(), reach = (int) Math.ceil(BLEND);
        List<BoundingBox> out = null;
        for (StructureStart start : structureManager.startsForStructure(chunkPos,
                s -> s.terrainAdaptation() != TerrainAdjustment.NONE)) {
            if (AbridgedCompat.isBridge(start.getStructure())) continue;
            for (StructurePiece piece : start.getPieces()) {
                if (followsGround(piece)) continue;
                final BoundingBox b = piece.getBoundingBox();
                if (b.maxX() + reach < x0 || b.minX() - reach > x0 + 15 || b.maxZ() + reach < z0 || b.minZ() - reach > z0 + 15) {
                    continue;
                }
                if (out == null) out = new ArrayList<>();
                out.add(b);
            }
        }
        return out == null ? List.of() : out;
    }

    private static final boolean LAB_BLEND = Boolean.getBoolean("dynamicwaters.labBlend");

    public static void easeChunk(HydrologyManager.RiverCarving[] carvings, int startX, int startZ, int[] ground,
            List<BoundingBox> pieces, ChunkGenerator generator, LevelHeightAccessor level, RandomState randomState) {
        if (pieces.isEmpty()) return;
        int eased = 0, deepest = 0;
        for (int i = 0; i < 256; i++) {
            final HydrologyManager.RiverCarving c = carvings[i];
            final int was = c != null ? c.targetY : 0;
            if (ease(c, startX + (i & 15), startZ + (i >> 4), ground[i], pieces, generator, level, randomState)) {
                eased++;
                deepest = Math.max(deepest, ground[i] - was);
            }
        }
        if (LAB_BLEND && eased > 0) {
            com.mojang.logging.LogUtils.getLogger().info("[labBlend] chunk at {} {}: {} columns eased, cut up to {} deep",
                    startX, startZ, eased, deepest);
        }
    }

    public static boolean ease(HydrologyManager.RiverCarving c, int x, int z, int ground, List<BoundingBox> pieces,
            ChunkGenerator generator, LevelHeightAccessor level, RandomState randomState) {
        if (pieces.isEmpty() || c == null || !c.modifies || c.targetY >= ground) return false;

        if (c.isMainRiverWater || c.isLake || c.waterLevel >= c.targetY - 1 || HydrologyManager.holdsWater(c)) return false;
        if (c.cavernRoofY >= c.targetY && c.cavernRoofY < ground) return false;

        double fromWater = Math.min(c.waterEdge, c.mountainEdge) - WATER_CLEAR;
        if (fromWater <= 0.0) return false;
        double nearest = Double.MAX_VALUE;
        for (BoundingBox b : pieces) {
            if (b.maxY() < c.targetY - 2 || b.minY() > ground + 5) continue;
            final int dx = Math.max(0, Math.max(b.minX() - x, x - b.maxX()));
            final int dz = Math.max(0, Math.max(b.minZ() - z, z - b.maxZ()));
            nearest = Math.min(nearest, Math.sqrt((double) dx * dx + (double) dz * dz));
        }
        if (nearest >= BLEND) return false;
        final double t = nearest / BLEND;
        int eased = ground - (int) Math.round((ground - c.targetY) * t * t * (3.0 - 2.0 * t));
        if (eased <= c.targetY) return false;

        fromWater = Math.min(fromWater, waterFrom(x, z, generator, level, randomState) - WATER_CLEAR);
        if (fromWater <= 0.0) return false;
        if (fromWater < eased - c.targetY) eased = c.targetY + (int) Math.floor(fromWater);
        if (eased <= c.targetY) return false;
        c.targetY = eased;
        com.AdamNew.dynamicwaters.terrain.WatershedStats.structureBlendColumns.increment();
        return true;
    }

    private static double waterFrom(int x, int z, ChunkGenerator generator, LevelHeightAccessor level, RandomState randomState) {
        double edge = Double.MAX_VALUE;
        if (generator == null || randomState == null) return edge;
        final HydrologyManager.WatershedContext mountain = HydrologyManager.evaluateWatershedContext(x, z, generator, level,
                randomState, true);
        if (mountain.bestPath != null) edge = mountain.distance - mountain.width;
        final RiverContext lowland = MainRivers.findNearest(x, z, generator, level, randomState);
        if (lowland != null) edge = Math.min(edge, Math.sqrt(lowland.distSq()) - Math.sqrt(lowland.widthSq()));
        return edge;
    }
}
