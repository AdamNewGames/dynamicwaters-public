package com.AdamNew.dynamicwaters.terrain;

import java.util.concurrent.atomic.LongAdder;

public final class WatershedStats {
    public static final LongAdder baseHeightCalls = new LongAdder();
    public static final LongAdder baseHeightNanos = new LongAdder();
    public static final LongAdder heightBlocksBuilt = new LongAdder();

    public static final LongAdder tileBuilds = new LongAdder();
    public static final LongAdder tileNanos = new LongAdder();
    public static final LongAdder tileSampleNanos = new LongAdder();
    public static final LongAdder tileFloodNanos = new LongAdder();
    public static final LongAdder tileExtractNanos = new LongAdder();
    public static final LongAdder tileWaits = new LongAdder();

    public static final LongAdder pathsEmitted = new LongAdder();

    public static final LongAdder endSea = new LongAdder();
    public static final LongAdder endMainRiver = new LongAdder();
    public static final LongAdder endLake = new LongAdder();
    public static final LongAdder endJunction = new LongAdder();
    public static final LongAdder endNowhere = new LongAdder();

    public static final LongAdder dryLakeBridges = new LongAdder();

    public static final LongAdder mouthsWalked = new LongAdder();
    public static final LongAdder mouthsFellBack = new LongAdder();

    public static final LongAdder mouthsPastPuddle = new LongAdder();

    public static final LongAdder confluencesEasedOut = new LongAdder();

    public static final LongAdder bendsEasedPieces = new LongAdder(), bendsEasedNodes = new LongAdder();

    public static final LongAdder apartClashes = new LongAdder(), apartLeft = new LongAdder(), apartMoved = new LongAdder(),
            elbowsEased = new LongAdder();

    public static final LongAdder structureBlendColumns = new LongAdder();

    public static final LongAdder clearanceStarts = new LongAdder(), clearanceRefused = new LongAdder(),
            clearancePiecesDropped = new LongAdder(), clearanceNanos = new LongAdder(), clearanceWaitNanos = new LongAdder();

    public static final LongAdder lowlandRivers = new LongAdder();
    public static final LongAdder lowlandLongestSum = new LongAdder();
    public static final java.util.concurrent.atomic.AtomicLong lowlandLongestMax = new java.util.concurrent.atomic.AtomicLong();
    public static final LongAdder lowlandHeadsHigh = new LongAdder();
    public static final LongAdder lowlandHeadsEdge = new LongAdder();
    public static final LongAdder lowlandHeadsSource = new LongAdder();

    public static final LongAdder necksCut = new LongAdder();
    public static final LongAdder foldsEased = new LongAdder();

    public static final LongAdder joinsAlongside = new LongAdder();

    public static final LongAdder fusesWide = new LongAdder();
    public static final LongAdder lakesEmitted = new LongAdder();

    public static final LongAdder lakesSettled = new LongAdder();
    public static final LongAdder lakesDropped = new LongAdder();
    public static final LongAdder lakesUndercut = new LongAdder();

    public static final LongAdder lakesClosed = new LongAdder();

    public static final LongAdder lakesLedOut = new LongAdder(), lakesNotLedOut = new LongAdder();

    public static final LongAdder lakesCapped = new LongAdder();

    public static final LongAdder deadEndLakes = new LongAdder();
    public static final LongAdder deadEndsLeft = new LongAdder();

    public static final LongAdder riversCarriedOn = new LongAdder();
    public static final LongAdder riversNotCarriedOn = new LongAdder();

    public static final LongAdder riversTakenOn = new LongAdder();

    public static final LongAdder riverSystems = new LongAdder();
    public static final LongAdder riverSystemsDropped = new LongAdder();
    public static final LongAdder riverSystemsFixed = new LongAdder();

    public static final LongAdder flowLoopsCut = new LongAdder();

    public static final LongAdder floodedSeaCells = new LongAdder();

    public static final LongAdder seamLakes = new LongAdder();

    public static final LongAdder riverBiomeAsked = new LongAdder();
    public static final LongAdder riverBiomeChunks = new LongAdder();
    public static final LongAdder riverBiomeColumns = new LongAdder();
    public static final LongAdder riverBiomeNanos = new LongAdder();

    public static final LongAdder biomeLookups = new LongAdder();
    public static final LongAdder biomeLookupNanos = new LongAdder();
    public static final LongAdder biomeMemoChecked = new LongAdder();
    public static final LongAdder biomeMemoDiffering = new LongAdder();

    public static final LongAdder biomeSeaKept = new LongAdder();

    public static final LongAdder openedGroundChunks = new LongAdder();

    public static final LongAdder iceFloeTicks = new LongAdder();
    public static final LongAdder iceFloeNanos = new LongAdder();

    public static final LongAdder iceFloeLooks = new LongAdder();
    public static final LongAdder iceFloeOverlaps = new LongAdder();
    public static final LongAdder iceFloeCrowded = new LongAdder();

    public static final LongAdder riverLogsAsked = new LongAdder();
    public static final LongAdder riverLogs = new LongAdder();
    public static final LongAdder riverLogNanos = new LongAdder();

    public static final LongAdder mountainRiverLogs = new LongAdder();

    public static final LongAdder mountainIsles = new LongAdder();
    public static final LongAdder regionsFromDisk = new LongAdder();

    public static final LongAdder groundKept = new LongAdder();
    public static final LongAdder groundScanned = new LongAdder();

    public static final LongAdder groundChecked = new LongAdder();
    public static final LongAdder groundDiffering = new LongAdder();

    public static final LongAdder repairChunksSkipped = new LongAdder();
    public static final LongAdder repairChunks = new LongAdder();
    public static final LongAdder deadEndStreams = new LongAdder();

    public static final LongAdder lakeHollowsFlooded = new LongAdder();
    public static final LongAdder lakeHollowsHeld = new LongAdder();

    public static final LongAdder seamSidesTaken = new LongAdder();
    public static final LongAdder seamSidesPooled = new LongAdder();
    public static final LongAdder seamSidesKept = new LongAdder();
    public static final LongAdder seamNeighbourRoutes = new LongAdder();

    public static final LongAdder seamRoutesKept = new LongAdder();

    public static final LongAdder seamCyclesBroken = new LongAdder();
    public static final LongAdder seamCyclesLeft = new LongAdder();
    public static final LongAdder seamFlowLoops = new LongAdder();
    public static final LongAdder seamCycleRoundTrips = new LongAdder();

    public static final LongAdder seamExitsHeld = new LongAdder();

    public static final LongAdder seamPassingThrough = new LongAdder();

    public static final LongAdder seamPassingClimb = new LongAdder();

    public static final LongAdder riversThinned = new LongAdder(), riversClimbing = new LongAdder();

    public static final LongAdder brooks = new LongAdder(), brookBlocks = new LongAdder(), headsWithoutFalls = new LongAdder();

    public static final LongAdder sharedLakeUndercuts = new LongAdder();

    public static final LongAdder riversUnderSharedRim = new LongAdder();

    public static final LongAdder deadEndOutletsClosed = new LongAdder();

    public static final LongAdder seamWidenedAsTold = new LongAdder();

    public static final LongAdder loweredAlongside = new LongAdder();

    public static final LongAdder fastColumns = new LongAdder();
    public static final LongAdder rockColumns = new LongAdder();

    public static final LongAdder voidBerms = new LongAdder();

    public static final LongAdder swayWanted = new LongAdder();
    public static final LongAdder swayGot = new LongAdder();

    public static final LongAdder caveSpikesFilled = new LongAdder();

    public static final LongAdder bankSkins = new LongAdder();

    public static final LongAdder waterPlants = new LongAdder();

    public static final LongAdder gorgeNodes = new LongAdder();
    public static final java.util.concurrent.atomic.AtomicInteger maxGorge = new java.util.concurrent.atomic.AtomicInteger();

    public static final LongAdder underStretches = new LongAdder();
    public static final LongAdder underCells = new LongAdder();

    public static final LongAdder underNotHere = new LongAdder();
    public static final LongAdder underNotClear = new LongAdder();
    public static final LongAdder underNoRoom = new LongAdder();
    public static final LongAdder underByChance = new LongAdder();

    public static final LongAdder hillPasses = new LongAdder(), hillPassesWide = new LongAdder(), hillPassCells = new LongAdder(),
            passNoWay = new LongAdder();

    public static final LongAdder carveCalls = new LongAdder();
    public static final LongAdder carveNanos = new LongAdder();

    public static final LongAdder carvingsReused = new LongAdder();
    public static final LongAdder carvingsChecked = new LongAdder();
    public static final LongAdder carvingsDiffering = new LongAdder();

    public static final LongAdder caveOpeningsFilled = new LongAdder();

    public static final LongAdder lowlandPassNanos = new LongAdder();

    public static final LongAdder lowlandRegions = new LongAdder();
    public static final LongAdder lowlandRegionNanos = new LongAdder();
    public static final LongAdder lowlandShapeNanos = new LongAdder();

    public static final LongAdder lowlandGrown = new LongAdder();
    public static final LongAdder lowlandYielded = new LongAdder();

    private WatershedStats() {
    }

    public static void reset() {
        baseHeightCalls.reset();
        baseHeightNanos.reset();
        heightBlocksBuilt.reset();
        tileBuilds.reset();
        tileNanos.reset();
        tileSampleNanos.reset();
        tileFloodNanos.reset();
        tileExtractNanos.reset();
        tileWaits.reset();
        pathsEmitted.reset();
        endSea.reset();
        endMainRiver.reset();
        endLake.reset();
        endJunction.reset();
        endNowhere.reset();
        dryLakeBridges.reset();
        mouthsWalked.reset();
        mouthsFellBack.reset();
        mouthsPastPuddle.reset();
        confluencesEasedOut.reset();
        bendsEasedPieces.reset();
        bendsEasedNodes.reset();
        apartClashes.reset();
        apartLeft.reset();
        apartMoved.reset();
        elbowsEased.reset();
        structureBlendColumns.reset();
        clearanceStarts.reset();
        clearanceRefused.reset();
        clearancePiecesDropped.reset();
        clearanceNanos.reset();
        clearanceWaitNanos.reset();
        lowlandRivers.reset();
        lowlandLongestSum.reset();
        lowlandLongestMax.set(0L);
        lowlandHeadsHigh.reset();
        lowlandHeadsEdge.reset();
        lowlandHeadsSource.reset();
        necksCut.reset();
        foldsEased.reset();
        joinsAlongside.reset();
        fusesWide.reset();
        lakesEmitted.reset();
        lakesSettled.reset();
        lakesDropped.reset();
        lakesUndercut.reset();
        lakesClosed.reset();
        lakesCapped.reset();
        deadEndLakes.reset();
        deadEndsLeft.reset();
        riversCarriedOn.reset();
        riversNotCarriedOn.reset();
        riversTakenOn.reset();
        riverSystems.reset();
        riverSystemsDropped.reset();
        riverSystemsFixed.reset();
        flowLoopsCut.reset();
        floodedSeaCells.reset();
        seamLakes.reset();
        riverBiomeAsked.reset();
        riverBiomeChunks.reset();
        riverBiomeColumns.reset();
        riverBiomeNanos.reset();
        openedGroundChunks.reset();
        iceFloeTicks.reset();
        iceFloeNanos.reset();
        iceFloeLooks.reset();
        iceFloeOverlaps.reset();
        iceFloeCrowded.reset();
        riverLogsAsked.reset();
        riverLogs.reset();
        riverLogNanos.reset();
        mountainRiverLogs.reset();
        mountainIsles.reset();
        regionsFromDisk.reset();
        groundKept.reset();
        groundScanned.reset();
        groundChecked.reset();
        groundDiffering.reset();
        repairChunksSkipped.reset();
        repairChunks.reset();
        deadEndStreams.reset();
        lakeHollowsFlooded.reset();
        lakeHollowsHeld.reset();
        seamSidesTaken.reset();
        seamSidesPooled.reset();
        seamSidesKept.reset();
        seamNeighbourRoutes.reset();
        seamRoutesKept.reset();
        seamCyclesBroken.reset();
        seamCyclesLeft.reset();
        seamFlowLoops.reset();
        seamCycleRoundTrips.reset();
        seamExitsHeld.reset();
        seamPassingThrough.reset();
        seamPassingClimb.reset();
        riversThinned.reset();
        riversClimbing.reset();
        brooks.reset();
        brookBlocks.reset();
        headsWithoutFalls.reset();
        sharedLakeUndercuts.reset();
        riversUnderSharedRim.reset();
        deadEndOutletsClosed.reset();
        seamWidenedAsTold.reset();
        loweredAlongside.reset();
        fastColumns.reset();
        rockColumns.reset();
        voidBerms.reset();
        swayWanted.reset();
        swayGot.reset();
        caveSpikesFilled.reset();
        bankSkins.reset();
        waterPlants.reset();
        gorgeNodes.reset();
        maxGorge.set(0);
        underStretches.reset();
        underCells.reset();
        underNotHere.reset();
        underNotClear.reset();
        underNoRoom.reset();
        underByChance.reset();
        hillPasses.reset();
        hillPassesWide.reset();
        hillPassCells.reset();
        passNoWay.reset();
        carveCalls.reset();
        carveNanos.reset();
        carvingsReused.reset();
        carvingsChecked.reset();
        carvingsDiffering.reset();
        caveOpeningsFilled.reset();
        lowlandPassNanos.reset();
        lowlandRegions.reset();
        lowlandRegionNanos.reset();
        lowlandShapeNanos.reset();
        lowlandGrown.reset();
        lowlandYielded.reset();
    }

    public static String summary() {
        long tiles = tileBuilds.sum();
        long hCalls = baseHeightCalls.sum();
        long carves = carveCalls.sum();
        StringBuilder sb = new StringBuilder(512);
        sb.append("DynamicWaters watershed stats\n");
        sb.append(String.format("  getBaseHeight calls: %d (%.1f ms total, %.1f us avg)\n",
                hCalls, baseHeightNanos.sum() / 1e6, hCalls == 0 ? 0.0 : baseHeightNanos.sum() / 1e3 / hCalls));
        sb.append(String.format("  height blocks built: %d\n", heightBlocksBuilt.sum()));
        final long lowland = lowlandRivers.sum();
        sb.append(String.format("  realistic lowland rivers planned: %d, longest course mean %.0f, max %d blocks; heads under"
                + " high ground %d, at the edge of the land sampled %d, where the water runs out %d%n", lowland,
                lowland == 0 ? 0.0 : (double) lowlandLongestSum.sum() / lowland, lowlandLongestMax.get(),
                lowlandHeadsHigh.sum(), lowlandHeadsEdge.sum(), lowlandHeadsSource.sum()));
        sb.append(String.format("  tiles built: %d (%.1f ms avg; sample %.1f / flood %.1f / extract %.1f ms avg), waits: %d\n",
                tiles,
                tiles == 0 ? 0.0 : tileNanos.sum() / 1e6 / tiles,
                tiles == 0 ? 0.0 : tileSampleNanos.sum() / 1e6 / tiles,
                tiles == 0 ? 0.0 : tileFloodNanos.sum() / 1e6 / tiles,
                tiles == 0 ? 0.0 : tileExtractNanos.sum() / 1e6 / tiles,
                tileWaits.sum()));
        sb.append(String.format("  height calls per tile: %.0f (per 256-region equivalent: %.0f)\n",
                tiles == 0 ? 0.0 : (double) hCalls / tiles,
                tiles == 0 ? 0.0 : (double) hCalls / tiles / 16.0));
        sb.append(String.format("  paths emitted: %d, lakes emitted: %d\n", pathsEmitted.sum(), lakesEmitted.sum()));
        sb.append(String.format("  lakes given another level: %d, dropped: %d (for a river running in under them: %d)%n",
                lakesSettled.sum(), lakesDropped.sum(), lakesUndercut.sum()));
        sb.append(String.format("  lakes closed (keeping their water): %d; lakes with no way out given a river: %d, no way for one: %d%n",
                lakesClosed.sum(), lakesLedOut.sum(), lakesNotLedOut.sum()));
        sb.append(String.format("  lakes kept to the level a too wide bowl reached: %d%n", lakesCapped.sum()));
        sb.append(String.format("  rivers ended in a lake before a seam: %d (no room for one: %d; side streams ended with them: %d;"
                + " under the water of a lake over a seam: %d, ended under its rim: %d; lake outlets closed instead: %d)%n",
                deadEndLakes.sum(), deadEndsLeft.sum(), deadEndStreams.sum(), sharedLakeUndercuts.sum(), riversUnderSharedRim.sum(),
                deadEndOutletsClosed.sum()));
        sb.append(String.format("  cells of the sea's water over ground no biome calls the sea: %d%n", floodedSeaCells.sum()));
        sb.append(String.format("  rivers carried on into the next tile (reach): %d, not for no water near past the seam: %d;"
                + " taken in so: %d%n", riversCarriedOn.sum(), riversNotCarriedOn.sum(), riversTakenOn.sum()));
        sb.append(String.format("  river systems wholly in a tile: %d, not laid: %d; over a seam or out of a lake: %d%n",
                riverSystems.sum(), riverSystemsDropped.sum(), riverSystemsFixed.sum()));
        sb.append(String.format("  ways down running round in a loop, cut: %d%n", flowLoopsCut.sum()));
        sb.append(String.format("  lakes over a stretch of seam with no way out, by each tile: %d%n", seamLakes.sum()));
        sb.append(String.format("  mountain river biome: %d chunks asked, %d got it (%d columns), %.3f ms a chunk%n",
                riverBiomeAsked.sum(), riverBiomeChunks.sum(), riverBiomeColumns.sum(),
                riverBiomeNanos.sum() / 1.0e6 / Math.max(1L, riverBiomeAsked.sum())));
        sb.append(String.format("  cut-open ground given the surface's biome: %d chunks%n", openedGroundChunks.sum()));
        sb.append(String.format("  hollows beside a lake's water: %d columns flooded, %d raised to hold it%n",
                lakeHollowsFlooded.sum(), lakeHollowsHeld.sum()));
        sb.append(String.format("  seam sides: %d taken over (%d for water pooled by the seam), %d kept to the tile's own routing;"
                + " neighbours routed for them: %d, their own builds went on from %d%n",
                seamSidesTaken.sum(), seamSidesPooled.sum(), seamSidesKept.sum(), seamNeighbourRoutes.sum(), seamRoutesKept.sum()));
        sb.append(String.format("  seam cycles: %d led out, %d ended in lakes either side, %d flow loops;"
                + " ways out refused for coming round a corner: %d; crossings held up to the next tile's water: %d;"
                + " rivers through a corner ended before it: %d (%d that would have climbed); river cells widened to the water"
                + " told next door: %d%n",
                seamCyclesBroken.sum(), seamCyclesLeft.sum(), seamFlowLoops.sum(), seamCycleRoundTrips.sum(), seamExitsHeld.sum(),
                seamPassingThrough.sum(), seamPassingClimb.sum(), seamWidenedAsTold.sum()));
        sb.append(String.format("  rivers with nowhere to go on thinned out at the edge of a tile: %d, of them that would have climbed: %d%n",
                riversThinned.sum(), riversClimbing.sum()));
        sb.append(String.format("  narrow streams: %d, %d blocks of them; river heads relaid without falls: %d%n", brooks.sum(),
                brookBlocks.sum(), headsWithoutFalls.sum()));
        sb.append(String.format("  river pieces brought down to the river they join alongside: %d%n", loweredAlongside.sum()));
        sb.append(String.format("  cave openings filled in the heightfield: %d%n", caveSpikesFilled.sum()));
        sb.append(String.format("  rocks in the rivers: %d columns of %d they could stand in%n", rockColumns.sum(), fastColumns.sum()));
        sb.append(String.format("  built-up banks holding no water, taken down: %d%n", voidBerms.sum()));
        sb.append(String.format("  mountain bends: swayed %.1f%% of the sway wanted (%d of %d blocks)%n",
                swayWanted.sum() > 0 ? 100.0 * swayGot.sum() / swayWanted.sum() : 0.0, swayGot.sum() / 10, swayWanted.sum() / 10));
        sb.append(String.format("  columns dressed in a riverbank palette: %d%n", bankSkins.sum()));
        sb.append(String.format("  water plants planted: %d%n", waterPlants.sum()));
        sb.append(String.format("  gorge nodes (water > 12 under terrain): %d, deepest gorge: %d blocks%n",
                gorgeNodes.sum(), maxGorge.get()));
        sb.append(String.format("  river stretches sent underground: %d, %d cells of river; feet passed over: not here %d,"
                + " not clear below %d, no room %d, not drawn %d%n", underStretches.sum(), underCells.sum(), underNotHere.sum(),
                underNotClear.sum(), underNoRoom.sum(), underByChance.sum()));
        sb.append(String.format("  rivers through a hill: %d (%d wide), %d cells under a roof; no way %d%n", hillPasses.sum(),
                hillPassesWide.sum(), hillPassCells.sum(), passNoWay.sum()));
        sb.append(String.format("  ice floes: %d floe ticks, %.4f ms each; of %d looks round, %d overlapping, %d well over%n", iceFloeTicks.sum(),
                iceFloeNanos.sum() / 1.0e6 / Math.max(1L, iceFloeTicks.sum()), iceFloeLooks.sum(), iceFloeOverlaps.sum(), iceFloeCrowded.sum()));
        sb.append(String.format("  fallen trunks: %d (%d over mountain rivers) in %d chunks asked, %.3f ms a chunk%n", riverLogs.sum(),
                mountainRiverLogs.sum(), riverLogsAsked.sum(), riverLogNanos.sum() / 1.0e6 / Math.max(1L, riverLogsAsked.sum())));
        sb.append(String.format("  mountain river islands planned: %d; regions read from disk: %d%n", mountainIsles.sum(), regionsFromDisk.sum()));
        sb.append(String.format("  ground by valley slopes read off the chunk: %d, scanned: %d (checked %d, differing %d)%n",
                groundKept.sum(), groundScanned.sum(), groundChecked.sum(), groundDiffering.sum()));
        sb.append(String.format("  repair pass: %d of %d chunks with nothing in reach%n", repairChunksSkipped.sum(), repairChunks.sum()));
        sb.append(String.format("  reach ends: sea %d, main river %d, lake %d, junction/region %d, NOWHERE %d; on through a dry lake %d%n",
                endSea.sum(), endMainRiver.sum(), endLake.sum(), endJunction.sum(), endNowhere.sum(), dryLakeBridges.sum()));
        sb.append(String.format("  mouths walked onto real water: %d (past a puddle on the shore: %d), fell back on the sample point: %d%n",
                mouthsWalked.sum(), mouthsPastPuddle.sum(), mouthsFellBack.sum()));
        sb.append(String.format("  rivers out of a confluence eased out of its sway: %d%n", confluencesEasedOut.sum()));
        sb.append(String.format("  too tight bends eased: %d pieces, %d nodes moved; cut columns eased up to a structure: %d%n",
                bendsEasedPieces.sum(), bendsEasedNodes.sum(), structureBlendColumns.sum()));
        sb.append(String.format("  channels run into each other off their confluences: %d node pairs, %d left after moving them apart (%d nodes moved); elbows at shared nodes eased: %d%n",
                apartClashes.sum(), apartLeft.sum(), apartMoved.sum(), elbowsEased.sum()));
        sb.append(String.format("  structure starts held up against the rivers: %d, turned away %d, pieces taken off %d; %.1f ms (%.2f ms each), of it waiting on the rivers' tiles %.1f ms%n",
                clearanceStarts.sum(), clearanceRefused.sum(), clearancePiecesDropped.sum(), clearanceNanos.sum() / 1e6,
                clearanceStarts.sum() > 0 ? clearanceNanos.sum() / 1e6 / clearanceStarts.sum() : 0.0,
                clearanceWaitNanos.sum() / 1e6));
        sb.append(String.format("  necks cut through: %d, folded bends eased: %d, streams joined alongside: %d,"
                + " led over to one too close: %d%n", necksCut.sum(), foldsEased.sum(), joinsAlongside.sum(), fusesWide.sum()));
        sb.append(String.format("  column carve calls: %d (%.2f us avg)\n",
                carves, carves == 0 ? 0.0 : carveNanos.sum() / 1e3 / carves));
        sb.append(String.format("  carves the repair pass took from the surface pass: %d; checked afresh: %d, differing: %d\n",
                carvingsReused.sum(), carvingsChecked.sum(), carvingsDiffering.sum()));
        sb.append(String.format("  columns of caves open to the sky by the water filled to the planned ground: %d\n",
                caveOpeningsFilled.sum()));
        sb.append(String.format("  lowland river pass: %.2f us avg per column\n",
                carves == 0 ? 0.0 : lowlandPassNanos.sum() / 1e3 / carves));
        final long regions = lowlandRegions.sum();
        sb.append(String.format("  lowland river regions built: %d (%.1f ms avg, of it shaping %.1f ms)\n", regions,
                regions == 0 ? 0.0 : lowlandRegionNanos.sum() / 1e6 / regions,
                regions == 0 ? 0.0 : lowlandShapeNanos.sum() / 1e6 / regions));
        sb.append(String.format("  lowland regions grown: %d, rivers yielded to a neighbour's: %d\n",
                lowlandGrown.sum(), lowlandYielded.sum()));
        final long lookups = biomeLookups.sum();
        sb.append(String.format("  biome lookups: %d (%.1f us avg), %d more at the sea's level remembered; checked without the memo: %d, differing: %d\n",
                lookups, lookups == 0 ? 0.0 : biomeLookupNanos.sum() / 1e3 / lookups, biomeSeaKept.sum(),
                biomeMemoChecked.sum(), biomeMemoDiffering.sum()));
        return sb.toString();
    }
}
