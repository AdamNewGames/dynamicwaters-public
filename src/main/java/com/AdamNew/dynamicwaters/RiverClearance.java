package com.AdamNew.dynamicwaters;

import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;

import java.util.ArrayList;
import java.util.List;

public final class RiverClearance {
    private static final int SAMPLE_STEP = 4;

    private static final int CUT_DEPTH = 2;

    private static final int STANDS_ON = 32;

    private static final int UNDER_FLOOR = 2;

    private static final int DEEPEST_BED = 9;

    private static final int SLOPE_DROP_MOST = 12, SLOPE_OVER_WATER = 4, SLOPE_WATER_CLEAR = SAMPLE_STEP + 2;

    private RiverClearance() {
    }

    private static final int MOUNTAIN_MARGIN = 128;

    private static final double PIECEWISE_SHARE = 0.25;

    private static final boolean LAB_CLEARANCE = Boolean.getBoolean("dynamicwaters.labClearance");

    public static StructureStart clear(StructureStart start, ChunkGenerator generator, RandomState randomState) {
        final long began = System.nanoTime();
        final StructureStart cleared = clearPieces(start, generator, randomState);
        com.AdamNew.dynamicwaters.terrain.WatershedStats.clearanceNanos.add(System.nanoTime() - began);
        com.AdamNew.dynamicwaters.terrain.WatershedStats.clearanceStarts.increment();
        if (cleared == start) return cleared;
        final int lost = cleared.isValid() ? start.getPieces().size() - cleared.getPieces().size() : -1;
        if (lost < 0) com.AdamNew.dynamicwaters.terrain.WatershedStats.clearanceRefused.increment();
        else com.AdamNew.dynamicwaters.terrain.WatershedStats.clearancePiecesDropped.add(lost);
        if (LAB_CLEARANCE) {
            final BoundingBox b = start.getBoundingBox();
            com.mojang.logging.LogUtils.getLogger().info("[labClearance] {} at {} {} (x {}..{} z {}..{}): {}",
                    start.getPieces().get(0) instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece pool
                            ? pool.getElement().toString() : start.getPieces().get(0).getClass().getSimpleName(),
                    start.getChunkPos().x, start.getChunkPos().z,
                    b.minX(), b.maxX(), b.minZ(), b.maxZ(),
                    lost < 0 ? "turned away" : lost + " of " + start.getPieces().size() + " pieces taken off");
        }
        return cleared;
    }

    private static StructureStart clearPieces(StructureStart start, ChunkGenerator generator, RandomState randomState) {
        final boolean lowland = Config.dynamicNormalRivers();
        final boolean mountain = Config.ENABLE_watersheds.get();
        if (!lowland && !mountain || !HydrologyManager.terrainRivers()) return start;
        final BoundingBox all = start.getBoundingBox();

        if (lowland) {
            MainRivers.findNearest((all.minX() + all.maxX()) / 2.0, (all.minZ() + all.maxZ()) / 2.0, generator,
                    HydrologyManager.getDummyAccessor(), randomState);
        }
        if (mountain) {
            final long waited = System.nanoTime();
            mountainRegionsAround(all, generator, randomState);
            com.AdamNew.dynamicwaters.terrain.WatershedStats.clearanceWaitNanos.add(System.nanoTime() - waited);
        }
        final boolean mineshaft = start.getStructure().type() == StructureType.MINESHAFT;

        final boolean jigsaw = start.getStructure().type() == StructureType.JIGSAW;

        final boolean fitted = start.getStructure().terrainAdaptation() != TerrainAdjustment.NONE;
        final int seaLevel = generator.getSeaLevel();
        final List<StructurePiece> pieces = start.getPieces();
        List<StructurePiece> kept = null;
        List<BoundingBox> dropped = null;

        long builtVolume = 0, droppedVolume = 0;

        final Object hollows = mountain ? LakeHollows.setAside() : null;
        try {
            for (int i = 0; i < pieces.size(); i++) {
                final StructurePiece piece = pieces.get(i);

                final boolean street = StructureBlend.followsGround(piece);
                final BoundingBox box = standing(piece, start, generator, randomState);
                final long volume = street ? 0 : (long) box.getXSpan() * box.getYSpan() * box.getZSpan();
                builtVolume += volume;
                if (!(lowland && reached(box, seaLevel, fitted, street, generator, randomState))
                        && !(mountain && !street && reachedByMountain(box, seaLevel, fitted, generator, randomState))) {
                    if (kept != null) kept.add(piece);
                    continue;
                }
                if (!mineshaft && !(jigsaw && i > 0)) return StructureStart.INVALID_START;
                if (kept == null) {
                    kept = new ArrayList<>(pieces.subList(0, i));
                    dropped = new ArrayList<>();
                }
                dropped.add(box);
                droppedVolume += volume;
            }
        } finally {
            if (hollows != null) LakeHollows.restore(hollows);
        }
        if (kept == null) return start;
        if (LAB_CLEARANCE && jigsaw) {
            com.mojang.logging.LogUtils.getLogger().info("[labClearance] share taken off {} of {} = {}", droppedVolume,
                    builtVolume, String.format("%.3f", droppedVolume / (double) Math.max(1, builtVolume)));
        }
        if (jigsaw && droppedVolume > builtVolume * PIECEWISE_SHARE) return StructureStart.INVALID_START;

        final List<BoundingBox> gone = dropped;
        if (jigsaw) kept.removeIf(p -> within(p.getBoundingBox(), gone));
        if (kept.isEmpty()) return StructureStart.INVALID_START;
        return new StructureStart(start.getStructure(), start.getChunkPos(), start.getReferences(),
                new PiecesContainer(kept));
    }

    private static BoundingBox standing(StructurePiece piece, StructureStart start, ChunkGenerator generator,
            RandomState randomState) {
        final BoundingBox box = piece.getBoundingBox();
        if (piece instanceof PoolElementStructurePiece || start.getStructure().step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
            return box;
        }
        final int ground = Mth.floor(HydrologyManager.coarseGroundAt((box.minX() + box.maxX()) / 2.0,
                (box.minZ() + box.maxZ()) / 2.0, generator, randomState));
        return box.maxY() >= ground ? box : box.moved(0, ground - box.minY(), 0);
    }

    private static boolean within(BoundingBox box, List<BoundingBox> boxes) {
        for (BoundingBox b : boxes) {
            if (box.minX() >= b.minX() && box.maxX() <= b.maxX() && box.minY() >= b.minY() && box.maxY() <= b.maxY()
                    && box.minZ() >= b.minZ() && box.maxZ() <= b.maxZ()) {
                return true;
            }
        }
        return false;
    }

    private static void mountainRegionsAround(BoundingBox box, ChunkGenerator generator, RandomState randomState) {
        final int size = HydrologyManager.WATERSHED_REGION_SIZE;
        final int rx0 = Math.floorDiv(box.minX() - MOUNTAIN_MARGIN, size), rx1 = Math.floorDiv(box.maxX() + MOUNTAIN_MARGIN, size);
        final int rz0 = Math.floorDiv(box.minZ() - MOUNTAIN_MARGIN, size), rz1 = Math.floorDiv(box.maxZ() + MOUNTAIN_MARGIN, size);

        for (int rz = rz0; rz <= rz1; rz++) {
            for (int rx = rx0; rx <= rx1; rx++) HydrologyManager.prefetchWatershedRegion(rx, rz, generator, randomState);
        }
        for (int rz = rz0; rz <= rz1; rz++) {
            for (int rx = rx0; rx <= rx1; rx++) {
                HydrologyManager.getWatershedRegion(rx, rz, generator, HydrologyManager.getDummyAccessor(), randomState);
            }
        }
    }

    private static boolean reachedByMountain(BoundingBox box, int seaLevel, boolean fitted, ChunkGenerator generator,
            RandomState randomState) {
        final int radius = (Math.max(box.maxX() - box.minX(), box.maxZ() - box.minZ()) + 1) / 2 + 1;
        if (!HydrologyManager.isNearMountainWater((box.minX() + box.maxX()) / 2, (box.minZ() + box.maxZ()) / 2, radius)) {
            return false;
        }
        for (int x = box.minX(); ; x = Math.min(x + SAMPLE_STEP, box.maxX())) {
            for (int z = box.minZ(); ; z = Math.min(z + SAMPLE_STEP, box.maxZ())) {
                if (mountainReachedAt(box, x, z, seaLevel, fitted, generator, randomState)) return true;
                if (z == box.maxZ()) break;
            }
            if (x == box.maxX()) break;
        }
        return false;
    }

    private static boolean mountainReachedAt(BoundingBox box, int x, int z, int seaLevel, boolean fitted,
            ChunkGenerator generator, RandomState randomState) {
        if (!HydrologyManager.mountainMayShape(x, z)) return false;
        final int ground = Mth.floor(HydrologyManager.coarseGroundAt(x, z, generator, randomState)) - 1;
        final HydrologyManager.RiverCarving cut = HydrologyManager.calculateRiverCarving(x, z, ground, seaLevel, generator,
                HydrologyManager.getDummyAccessor(), randomState);

        if (!cut.modifies || !(cut.isWatershed || cut.isMountainRiver || cut.isLake)) return false;

        final boolean tunnel = cut.cavernRoofY >= cut.targetY && cut.cavernRoofY < ground;
        final int top = tunnel ? cut.cavernRoofY : ground;

        final boolean levee = cut.isWatershedWall && cut.targetY > ground;
        if (!(cut.isLake || HydrologyManager.holdsWater(cut) || levee)) {
            if (cut.targetY > top - CUT_DEPTH) return false;

            if (fitted && !tunnel && top - cut.targetY <= SLOPE_DROP_MOST && cut.mountainEdge >= SLOPE_WATER_CLEAR) {
                return false;
            }
        }
        final int over = tunnel ? top + 1 : Math.max(top, cut.targetY) + STANDS_ON;
        return box.minY() <= over && box.maxY() >= Math.min(cut.targetY, ground) - UNDER_FLOOR;
    }

    private static boolean reached(BoundingBox box, int seaLevel, boolean fitted, boolean street, ChunkGenerator generator,
            RandomState randomState) {
        if (box.maxY() < seaLevel - 1 - DEEPEST_BED - UNDER_FLOOR) return false;
        for (int x = box.minX(); ; x = Math.min(x + SAMPLE_STEP, box.maxX())) {
            for (int z = box.minZ(); ; z = Math.min(z + SAMPLE_STEP, box.maxZ())) {
                if (reachedAt(box, x, z, seaLevel, fitted, street, generator, randomState)) return true;
                if (z == box.maxZ()) break;
            }
            if (x == box.maxX()) break;
        }
        return false;
    }

    private static boolean reachedAt(BoundingBox box, int x, int z, int seaLevel, boolean fitted, boolean street,
            ChunkGenerator generator, RandomState randomState) {
        if (!HydrologyManager.lowlandMayReach(x, z)) return false;

        final int ground = Mth.floor(HydrologyManager.coarseGroundAt(x, z, generator, randomState)) - 1;
        final HydrologyManager.RiverCarving cut = HydrologyManager.lowlandCut(x, z, ground, seaLevel, generator,
                randomState);
        if (!cut.modifies) return false;
        if (street) return cut.isMainRiverWater;

        final int top = Math.min(ground, cut.cavernRoofY);
        if (!cut.isMainRiverWater && cut.targetY > top - CUT_DEPTH) return false;

        if (fitted && !cut.isMainRiverWater && cut.targetY >= cut.waterLevel + SLOPE_OVER_WATER
                && cut.waterEdge >= SLOPE_WATER_CLEAR && top - cut.targetY <= SLOPE_DROP_MOST) {
            return false;
        }
        return box.minY() <= top + STANDS_ON && box.maxY() >= cut.targetY - UNDER_FLOOR;
    }
}
