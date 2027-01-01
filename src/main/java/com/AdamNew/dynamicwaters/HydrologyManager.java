package com.AdamNew.dynamicwaters;

import net.minecraft.world.level.LevelReader;
import com.AdamNew.dynamicwaters.terrain.BasinTile;
import com.AdamNew.dynamicwaters.terrain.ChannelForm;
import com.AdamNew.dynamicwaters.terrain.CoarseHeightField;
import com.AdamNew.dynamicwaters.terrain.WatershedLake;
import com.AdamNew.dynamicwaters.terrain.WatershedStats;
import net.minecraft.util.Mth;

public class HydrologyManager {
    private static net.minecraft.world.level.chunk.ChunkGenerator globalGenerator;
    private static net.minecraft.world.level.levelgen.RandomState globalRandomState;

    private static volatile net.minecraft.world.level.LevelHeightAccessor dummyAccessor = net.minecraft.world.level.LevelHeightAccessor
            .create(-64, 384);

    static volatile int skyY = 320;

    private static final ThreadLocal<Boolean> IS_GENERATING_RIVERS = ThreadLocal.withInitial(() -> false);

    public static boolean isGeneratingRivers() {
        return IS_GENERATING_RIVERS.get();
    }

    public static void setGeneratingRivers(boolean val) {
        IS_GENERATING_RIVERS.set(val);
    }

    public static net.minecraft.world.level.chunk.ChunkGenerator getGlobalGenerator() {
        return globalGenerator;
    }

    public static net.minecraft.world.level.levelgen.RandomState getGlobalRandomState() {
        return globalRandomState;
    }

    public static void setGlobalGenerator(net.minecraft.world.level.chunk.ChunkGenerator gen,
            net.minecraft.world.level.levelgen.RandomState rs) {
        globalGenerator = gen;
        globalRandomState = rs;
        if (gen instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator noise) {
            final net.minecraft.world.level.levelgen.NoiseSettings settings = noise.generatorSettings().value().noiseSettings();
            dummyAccessor = net.minecraft.world.level.LevelHeightAccessor.create(settings.minY(), settings.height());
            skyY = settings.minY() + settings.height();
        }
    }

    public static int skyY() {
        return skyY;
    }

    public static boolean riversIn(net.minecraft.world.level.Level level) {
        return terrainRivers && (level != null ? level.dimension() == net.minecraft.world.level.Level.OVERWORLD
                : drawnLevelRivers.getAsBoolean());
    }

    private static volatile boolean terrainRivers = true;

    public static boolean routesOn(net.minecraft.world.level.chunk.ChunkGenerator generator) {
        return !(generator instanceof net.minecraft.world.level.levelgen.FlatLevelSource)
                && !(generator instanceof net.minecraft.world.level.levelgen.DebugLevelSource);
    }

    public static void setTerrainRivers(boolean rivers) {
        terrainRivers = rivers;
    }

    public static boolean terrainRivers() {
        return terrainRivers;
    }

    private static volatile java.util.function.BooleanSupplier drawnLevelRivers = () -> true;

    public static void setDrawnLevelRivers(java.util.function.BooleanSupplier rivers) {
        drawnLevelRivers = rivers;
    }

    private static volatile java.util.function.Supplier<net.minecraft.world.level.Level> drawnLevel = () -> null;

    public static void setDrawnLevel(java.util.function.Supplier<net.minecraft.world.level.Level> level) {
        drawnLevel = level;
    }

    public static void resetForServer() {
        worldLoading = true;
        MainRivers.loading(true);
        forgetWorld();
    }

    public static void forgetWorld() {
        globalGenerator = null;
        globalRandomState = null;
        dummyAccessor = net.minecraft.world.level.LevelHeightAccessor.create(-64, 384);
        skyY = 320;
        terrainRivers = true;
        riverBiomeHolder = null;
        RIVER_SCALE = WorldShape.Scale.DEFAULT;
        clearCaches();
        MainRivers.clearCaches();
    }

    private static volatile boolean worldLoading;

    public static boolean worldLoading() {
        return worldLoading;
    }

    public static void worldLoaded() {
        worldLoading = false;
        MainRivers.loading(false);
    }

    public static void spawnFound(net.minecraft.world.level.biome.Climate.Sampler sampler, net.minecraft.core.BlockPos pos) {
        final net.minecraft.world.level.levelgen.RandomState randomState = globalRandomState;
        final net.minecraft.world.level.chunk.ChunkGenerator generator = globalGenerator;
        if (!worldLoading || generator == null || randomState == null || randomState.sampler() != sampler) return;
        prefetchWatershedsAround(pos.getX(), pos.getZ(), generator, dummyAccessor, randomState);
        if (com.AdamNew.dynamicwaters.Config.ENABLE_watersheds.get()) {
            BasinTile.beginRegionsRound(pos.getX(), pos.getZ(), generator, randomState);
        }
        MainRivers.prefetchAround(pos.getX(), pos.getZ(), generator, dummyAccessor, randomState);
    }

    public static void helpLoading(Runnable task) {
        PREFETCH_POOL.execute(task);
    }

    public static net.minecraft.world.level.LevelHeightAccessor getDummyAccessor() {
        return dummyAccessor;
    }

    public static net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> riverBiomeHolder;

    public static final int REGION_SIZE = 2048;

    public static final java.util.concurrent.ConcurrentHashMap<Long, WatershedRegionData> WATERSHED_REGION_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    public static final int WATERSHED_REGION_SIZE = 256;

    private static final int WATERSHED_CACHE_LIMIT = 4096;
    private static final java.util.concurrent.atomic.AtomicLong WATERSHED_CLOCK = new java.util.concurrent.atomic.AtomicLong();
    private static final Object EVICTION_LOCK = new Object();

    private static final java.util.concurrent.atomic.AtomicLong REGION_GENERATION = new java.util.concurrent.atomic.AtomicLong();

    public static final int WATERSHED_SCAN_RADIUS = 1;

    private static final int LAKE_SHORE_LIP = 3;

    private static final double LAKE_LIP_RIVER_GAP = 4.0;

    private static final int LAKE_SHORE_CUT = 12;

    private static final int LAKE_DEPTH = 8;

    private static final double NORMAL_RIVER_WIDTH_SCALE = 1.2;
    private static final double NORMAL_RIVER_WIDTH_EXTRA = 2.0;

    private static final double NORMAL_RIVER_DEPTH = 7.0;

    public static double normalRiverWaterRadius(double networkWidth) {
        return (networkWidth * NORMAL_RIVER_WIDTH_SCALE + NORMAL_RIVER_WIDTH_EXTRA) * RIVER_SCALE.lowlandWidth();
    }

    public static double normalRiverSkinRadius(double networkWidth) {
        final double r = normalRiverWaterRadius(networkWidth);
        return r + bankMeet(r) + 0.15 * r + 1.0;
    }

    private static final double STREAM_DEPTH_RATIO = 0.48;

    private static final int MAX_BOWL = 6;

    static final double TUNNEL_FROM_DEPTH = 8.0;

    public static double roofDepth(double halfWidth) {
        return Math.max(TUNNEL_FROM_DEPTH, vaultLeast(halfWidth) + CAVE_SWELL + CAVE_ROUGH + PORTAL_LINTEL);
    }

    private static final double VAULT_LEAST = 6.0, VAULT_LEAST_PER_WIDTH = 0.6, VAULT_LEAST_WIDE = 3.0;

    private static double vaultWhole(double halfWidth) {
        return Math.max(Config.MOUNTAIN_TUNNEL_HEIGHT.get(), 1.2 * halfWidth);
    }

    private static double vaultLeast(double halfWidth) {
        return Math.min(vaultWhole(halfWidth), Math.max(VAULT_LEAST, VAULT_LEAST_PER_WIDTH * halfWidth + VAULT_LEAST_WIDE));
    }

    private static double vaultPlain(WatershedPath path, WatershedPath.RiverNodeData data, double chanW) {
        final double whole = vaultWhole(chanW);
        return Mth.clamp(data.terrainY - rampLevel(path, data) - CAVE_SWELL - CAVE_ROUGH - PORTAL_LINTEL,
                Math.min(whole, vaultLeast(chanW)), whole);
    }

    private static final int ROOF_RUN = 6;

    static boolean roofedNode(WatershedPath path, int k) {
        final int[] away = roofAway(path);
        return k >= 0 && k < away.length && away[k] == 0;
    }

    private static int[] roofAway(WatershedPath path) {
        final int[] known = path.roofAway;
        if (known != null) return known;
        final int n = Math.max(0, Math.min(path.validNodeCount, Math.min(path.segmentsY.length,
                Math.min(path.segmentsTerrainY.length, path.segmentWidths.length))));
        final int[] away = new int[n];
        java.util.Arrays.fill(away, NO_ROOF);
        for (int k = 0; k < n; k++) {
            int end = k;
            while (end < n && path.segmentsTerrainY[end] - path.segmentsY[end] > roofDepth(path.segmentWidths[end])) end++;
            if (end - k >= ROOF_RUN) java.util.Arrays.fill(away, k, end, 0);
            k = Math.max(k, end);
        }
        for (int k = 1; k < n; k++) away[k] = Math.min(away[k], away[k - 1] + 1);
        for (int k = n - 2; k >= 0; k--) away[k] = Math.min(away[k], away[k + 1] + 1);
        path.roofAway = away;
        return away;
    }
    static final int NO_ROOF = 1 << 20;

    private static final double PORTAL_CUT_FROM = 4.0;
    private static final double PORTAL_CUT_NEAR = 6.0, PORTAL_CUT_EASE = 8.0;

    private static double portalCut(WatershedPath path, WatershedPath.RiverNodeData data, double gorge) {
        double share = Mth.clamp((gorge - PORTAL_CUT_FROM) / (TUNNEL_FROM_DEPTH - PORTAL_CUT_FROM), 0.0, 1.0);
        final int[] away = roofAway(path);
        if (share < 1.0 && away.length > 0) {
            final double along = Mth.clamp(data.along, 0.0, away.length - 1.0);
            final int k = Math.min((int) along, away.length - 1), up = Math.min(k + 1, away.length - 1);
            final double nodes = Mth.lerp(along - k, away[k], away[up]);
            share = Math.max(share, Mth.clamp(1.0 - (nodes - PORTAL_CUT_NEAR) / PORTAL_CUT_EASE, 0.0, 1.0));
        }
        return share * share * (3.0 - 2.0 * share);
    }

    private static final double PORTAL_LEAN_SHOULDER = 3.0, PORTAL_LEAN_BACK = 0.06;

    private static final int PORTAL_LEAN_NODES = 16;

    static final int PORTAL_LEAN_SEAL = 4;

    private static final double MOUTH_EDGE = 1.5, MOUTH_RUN = 9.0, MOUTH_WIDE = 3.0, MOUTH_HIGH = 1.5, MOUTH_RAGGED = 1.8;

    private static final double MOUTH_MERGE = 4.0;

    static final double MOUTH_LIP = 8.0, MOUTH_LIP_BARE = 5.5;
    static final int MOUTH_LIP_LEAST = 2;

    private static final double MOUTH_SIDE = 2.5;

    static final class Mouth {
        double in;

        double side, hill;

        double flare;

        double top = Double.MAX_VALUE, thick = Double.MAX_VALUE;

        double lipShare = 1.0;
    }

    static double lipWear(double thick) {
        final double t = Math.max(0.0, 1.0 - thick / MOUTH_LIP);
        return MOUTH_LIP * 0.5 * t * t;
    }

    private static Mouth mouthAt(WatershedPath path, WatershedPath.RiverNodeData data, double chanW, double x, double z) {
        final int[] away = roofAway(path);
        double openSq = Double.MAX_VALUE;
        int openY = data.y;
        final int last = Math.min(away.length - 2, data.nodeIndex + PORTAL_LEAN_NODES);
        for (int k = Math.max(0, data.nodeIndex - PORTAL_LEAN_NODES); k <= last; k++) {
            final boolean roofed = away[k] == 0, roofedUp = away[k + 1] == 0;
            if (roofed && roofedUp) continue;
            double from = 0.0, to = 1.0;
            if (roofed != roofedUp) {
                final double over = path.segmentsTerrainY[k] - path.segmentsY[k] - roofDepth(path.segmentWidths[k]);
                final double overUp = path.segmentsTerrainY[k + 1] - path.segmentsY[k + 1] - roofDepth(path.segmentWidths[k + 1]);
                final double mouth = over == overUp ? 0.5 : Mth.clamp(over / (over - overUp), 0.0, 1.0);
                if (roofed) from = mouth;
                else to = mouth;
            }
            final double ax = path.segmentsX[k], az = path.segmentsZ[k];
            final double sx = path.segmentsX[k + 1] - ax, sz = path.segmentsZ[k + 1] - az;
            final double lenSq = sx * sx + sz * sz;
            final double t = lenSq > 0.0 ? Mth.clamp(((x - ax) * sx + (z - az) * sz) / lenSq, from, to) : from;
            final double px = x - (ax + t * sx), pz = z - (az + t * sz);
            final double sq = px * px + pz * pz;
            if (sq < openSq) {
                openSq = sq;
                openY = path.segmentsY[roofed ? k + 1 : k];
            }
        }
        if (openSq == Double.MAX_VALUE) return null;
        final Mouth m = new Mouth();
        final double rise = GORGE_RISE + GORGE_RISE_SPREAD * RIVER_BED_NOISE.getValue(x * 0.03 + 17.0, z * 0.03 - 41.0);
        final double behind = Math.sqrt(Math.max(0.0, openSq - data.distance * data.distance));
        final double back = PORTAL_LEAN_BACK * behind * behind;
        final double rough = RIVER_BED_NOISE.getValue(x * 0.2 - 7.0, z * 0.2 + 3.0) * 1.2;
        m.in = Math.max(0.0, behind + MOUTH_RAGGED * (RIVER_BED_NOISE.getValue(x * 0.11 + 31.0, z * 0.11 - 13.0)
                + 0.35 * RIVER_BED_NOISE.getValue(x * 0.31 - 3.0, z * 0.31 + 57.0)));
        m.side = openY + rise * Math.max(0.0, Math.sqrt(openSq) - chanW) + back + rough;
        m.hill = rise * m.in + back + 0.6 * rough;
        m.flare = 1.0 - Math.min(1.0, m.in / MOUTH_RUN);
        m.flare *= m.flare;
        return m;
    }

    static int portalLean(Mouth m, WatershedPath.RiverNodeData data, double vaultR, double crown, int ground) {
        if (m == null) return Integer.MAX_VALUE;
        final double t = data.distance / vaultR;
        final double arch = data.y + (t < 1.0 ? TUNNEL_WAIST + (crown - TUNNEL_WAIST) * Math.sqrt(1.0 - t * t)
                : TUNNEL_WAIST - PORTAL_LEAN_SHOULDER * (data.distance - vaultR));
        final double brow = arch + MOUTH_EDGE + m.hill;
        final double merge = Math.max(0.0, MOUTH_MERGE - Math.abs(m.side - brow)) / MOUTH_MERGE;
        final double top = Math.max(m.side, brow) + MOUTH_MERGE * merge * merge * 0.25;

        final double h = Math.max(0.0, GORGE_RIM_ROUND - Math.abs(top - ground)) / GORGE_RIM_ROUND;
        m.top = Math.max(Math.min(top, ground) - GORGE_RIM_ROUND * h * h * 0.25, Math.min(brow, ground) - 1.0);
        return (int) Math.floor(m.top);
    }

    private static final int TUNNEL_WAIST = 3;

    private static final int TUNNEL_LOOK_NODES = 8;
    private static final int TUNNEL_CRUST = 3;

    private static final double PORTAL_CRUST = 8.0;
    private static final double PORTAL_FLARE = 5.0;

    private static final double CAVE_SWELL = 2.0;
    private static final double CAVE_ROUGH = 1.0;

    private static final double CHAMBER_SCALE = 0.0125, CHAMBER_FROM = 0.1, CHAMBER_FULL = 0.55;
    private static final double CHAMBER_HIGH = 12.0, CHAMBER_WIDE = 6.0;

    private static final double CHAMBER_CRUST_LEAST = 6.0, CHAMBER_CRUST_FULL = 18.0;

    private static final double BEDDING_BLOCKS = 5.0, BEDDING_JITTER = 1.2, BEDDING_DIP = 3.0, BEDDING_DIP_SCALE = 0.01;

    private static double bedPlane(double y, double x, double z) {
        final double dip = RIVER_BED_NOISE.getValue((x - 2048.0) * BEDDING_DIP_SCALE, (z + 1024.0) * BEDDING_DIP_SCALE)
                * BEDDING_DIP;
        final double t = y + dip;
        final int k0 = (int) Math.round(t / BEDDING_BLOCKS);
        double best = t, gap = Double.MAX_VALUE;
        for (int k = k0 - 1; k <= k0 + 1; k++) {
            final double plane = k * BEDDING_BLOCKS + RIVER_BED_NOISE.getValue(k * 0.737, 913.0) * BEDDING_JITTER;
            if (Math.abs(plane - t) < gap) {
                gap = Math.abs(plane - t);
                best = plane;
            }
        }
        return best - dip;
    }

    private static double caveRoofRough(double x, double z) {
        return RIVER_BED_NOISE.getValue((x + 512.0) * 0.14, (z - 512.0) * 0.14) * CAVE_ROUGH;
    }

    static final class Vault {
        double r, h;
        Mouth mouth;

        double crown(WatershedPath path, WatershedPath.RiverNodeData data) {
            return h + rampLevel(path, data) - data.y;
        }
    }

    static Vault vaultAt(WatershedPath path, WatershedPath.RiverNodeData data, double chanW, double ledge, double x, double z,
            int ground) {
        final double vaultSwell = RIVER_BED_NOISE.getValue(x * 0.02, z * 0.02) * CAVE_SWELL;
        final double wallRough = RIVER_BED_NOISE.getValue(x * 0.18, z * 0.18) * CAVE_ROUGH;

        final double plainH = vaultPlain(path, data, chanW) + vaultSwell + caveRoofRough(x, z);
        final double chamber = caveChamber(x, z) * Mth.clamp((ground - data.y - plainH - CHAMBER_CRUST_LEAST)
                / (CHAMBER_CRUST_FULL - CHAMBER_CRUST_LEAST), 0.0, 1.0) * awayFromFalls(path, data.nodeIndex);
        final double vaultH0 = plainH + CHAMBER_HIGH * chamber;
        double flare = Mth.clamp(1.0 - (ground - (data.y + vaultH0)) / PORTAL_CRUST, 0.0, 1.0);

        if (flare > 0.0) {
            final double room = ground - keptCrust(path, data.nodeIndex) - data.y - vaultH0;
            flare = Math.min(flare, Math.max(0.0, room / PORTAL_FLARE));
        }
        final Vault v = new Vault();

        v.mouth = mouthAt(path, data, chanW, x, z);
        final double mouthFlare = v.mouth != null ? v.mouth.flare : 0.0;
        double wider = vaultSwell + wallRough + PORTAL_FLARE * flare + CHAMBER_WIDE * chamber;
        wider += mouthFlare * Math.max(0.0, MOUTH_WIDE - wider);

        v.r = chanW + Math.max(1.0, ledge + wider);
        v.h = Math.max(TUNNEL_WAIST + 2.0, vaultH0 + PORTAL_FLARE * flare + MOUTH_HIGH * mouthFlare);
        return v;
    }

    static int ledgeRise(double s) {
        return (int) Math.round(TUNNEL_WAIST * (1.0 - Math.cos(s * Math.PI / 2.0)));
    }

    private static double caveChamber(double x, double z) {
        final double n = RIVER_BED_NOISE.getValue((x - 1024.0) * CHAMBER_SCALE, (z + 2048.0) * CHAMBER_SCALE);
        final double t = Mth.clamp((n - CHAMBER_FROM) / (CHAMBER_FULL - CHAMBER_FROM), 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    private static final int JUNCTION_CHAMBER = 2;

    private static final double BANK_ZONE_PER_WIDTH = 2.0;
    private static final double BANK_ZONE_MIN = 5.0;

    private static final double BANK_MEET_PER_WIDTH = 1.5;
    private static final double BANK_MEET_MIN = 5.0;

    private static final double BANK_TALUS = 1.0;
    private static final double LEVEE_TALUS = 0.5;

    private static final double LEVEE_SHOULDER = 3.0;

    private static final int LEVEE_LOW = 4, LEVEE_HIGH = 8;
    private static final double LEVEE_RUN = 6.0;

    private static final double OPEN_BANK_MEET_MARGIN = 2.0;

    private static final double OPEN_BANK_STREAM_CLEAR = 6.0;

    private static double bankMeet(double halfWidth) {
        return Math.max(BANK_MEET_MIN, BANK_MEET_PER_WIDTH * halfWidth);
    }

    public static boolean holdsWater(RiverCarving c) {
        return c != null && c.modifies && !c.isWatershedWall && c.waterLevel > c.targetY;
    }

    public static RiverCarving carveAt(RiverCarving c, int y) {
        return c != null && c.vault != null && y <= underTop(c.underRoof, c.underWater) ? c.vault : c;
    }

    public static RiverCarving riverCarve(RiverCarving c) {
        return c != null && c.vault != null ? c.vault : c;
    }

    private static final int VOID_BERM_REACH = 2, VOID_BERM_LEAST = 2;

    public static int dropVoidBerms(RiverCarving[] carvings, int[] ground, int startX, int startZ, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator, net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        int dropped = 0;
        java.util.Map<Long, RiverCarving> beyond = null;
        for (int i = 0; i < 256; i++) {
            final RiverCarving c = carvings[i];
            if (c == null || !c.modifies || !c.isWatershedWall || c.targetY < ground[i] + VOID_BERM_LEAST) continue;
            final int lx = i & 15, lz = i >> 4;
            int highest = Integer.MIN_VALUE;
            for (int dz = -VOID_BERM_REACH; dz <= VOID_BERM_REACH; dz++) {
                for (int dx = -VOID_BERM_REACH; dx <= VOID_BERM_REACH; dx++) {
                    if (dx == 0 && dz == 0) continue;
                    final int nx = lx + dx, nz = lz + dz;
                    final RiverCarving n;
                    if (nx >= 0 && nx < 16 && nz >= 0 && nz < 16) {
                        n = carvings[nx + nz * 16];
                    } else {
                        if (generator == null || randomState == null) continue;
                        if (beyond == null) beyond = new java.util.HashMap<>();
                        final int wx = startX + nx, wz = startZ + nz;
                        n = beyond.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(wx, wz), k -> calculateRiverCarving(wx, wz,
                                (int) Math.floor(coarseGroundAt(wx, wz, generator, randomState)) - 1, seaLevel, generator, level, randomState));
                    }
                    if (holdsWater(n)) highest = Math.max(highest, n.waterLevel);
                }
            }
            if (highest == Integer.MIN_VALUE || highest >= c.targetY - 1) continue;
            final int top = Math.max(ground[i], highest + 1);
            if (top >= c.targetY) continue;
            c.targetY = top;
            c.wallTopY = top;
            dropped++;
        }
        if (dropped > 0) WatershedStats.voidBerms.add(dropped);
        return dropped;
    }

    private static final int FALL_POST_DROP = 3;

    public static void sinkFallPosts(RiverCarving[] carvings, int[] ground, int startX, int startZ, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator, net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        java.util.Map<Long, RiverCarving> beyond = null;
        final int[] sx = {1, -1, 0, 0}, sz = {0, 0, 1, -1};
        for (int i = 0; i < 256; i++) {
            final RiverCarving c = riverCarve(carvings[i]);
            if (c == null || !c.modifies || c.isWatershedWall || c.waterLevel != c.targetY || !ownWater(c)
                    || c.distanceFromCenter == Double.MAX_VALUE) continue;
            final int lx = i & 15, lz = i >> 4, level0 = c.waterLevel;
            int own = 0, open = 0;
            for (int d = 0; d < 4; d++) {
                final int nx = lx + sx[d], nz = lz + sz[d];
                final RiverCarving n;
                final int top;
                if (nx >= 0 && nx < 16 && nz >= 0 && nz < 16) {
                    n = riverCarve(carvings[nx + nz * 16]);
                    top = n != null && n.modifies ? n.targetY : ground[nx + nz * 16];
                } else {
                    if (generator == null || randomState == null) continue;
                    if (beyond == null) beyond = new java.util.HashMap<>();
                    final int wx = startX + nx, wz = startZ + nz;
                    final int g = (int) Math.floor(coarseGroundAt(wx, wz, generator, randomState)) - 1;
                    n = riverCarve(beyond.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(wx, wz),
                            k -> calculateRiverCarving(wx, wz, g, seaLevel, generator, level, randomState)));
                    top = n != null && n.modifies ? n.targetY : g;
                }
                if (holdsWater(n) && n.waterLevel == level0) own++;
                else if (top <= level0 - FALL_POST_DROP && !(holdsWater(n) && n.waterLevel > level0 - FALL_POST_DROP)) open++;
            }
            if (own >= 1 && open >= 2) {
                c.targetY = level0 - 1;
                if (carvings[i].vault == c) carvings[i].underBed = c.targetY;
            }
        }
    }

    private static final int NOTCH_DEPTH = 3;

    public static int fillNotches(RiverCarving[] carvings, int[] ground, int startX, int startZ, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator, net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final NotchWindow w = new NotchWindow(carvings, ground, startX, startZ, seaLevel, generator, level, randomState);
        final int[] ax = {1, 0, 1, 1}, az = {0, 1, 1, -1};
        int[] fill = null;
        for (int i = 0; i < 256; i++) {
            final RiverCarving c = carvings[i];
            if (c == null || !c.modifies || holdsWater(c) || c.waterLevel > c.targetY || c.targetY >= ground[i]) continue;

            if (c.vault == null && c.vaultArch != Integer.MIN_VALUE && !c.isWatershedWall) continue;
            final int lx = i & 15, lz = i >> 4, t = c.targetY, high = t + NOTCH_DEPTH;
            int best = Integer.MIN_VALUE;
            for (int a = 0; a < 4; a++) {
                if (w.over(lx - ax[a], lz - az[a], lx + ax[a], lz + az[a], high)) {
                    best = Math.max(best, Math.min(w.top(lx - ax[a], lz - az[a]), w.top(lx + ax[a], lz + az[a])));
                    continue;
                }

                for (int s = -1; s <= 1; s += 2) {
                    final int px = lx - s * ax[a], pz = lz - s * az[a], qx = lx + 2 * s * ax[a], qz = lz + 2 * s * az[a];

                    if (NotchWindow.inside(px, pz) && w.top(px, pz) < high || NotchWindow.inside(qx, qz) && w.top(qx, qz) < high) continue;
                    if (w.top(lx + s * ax[a], lz + s * az[a]) < high && w.over(px, pz, qx, qz, high)) {
                        best = Math.max(best, Math.min(w.top(px, pz), w.top(qx, qz)));
                    }
                }
            }
            if (best == Integer.MIN_VALUE) continue;
            best = Math.min(best, ground[i]);
            if (best <= t || w.wetBeside(lx, lz)) continue;
            if (fill == null) {
                fill = new int[256];
                java.util.Arrays.fill(fill, Integer.MIN_VALUE);
            }
            fill[i] = best;
        }
        if (fill == null) return 0;
        int filled = 0;
        for (int i = 0; i < 256; i++) {
            if (fill[i] == Integer.MIN_VALUE) continue;
            final RiverCarving c = carvings[i];
            c.targetY = fill[i];
            if (c.isWatershedWall) c.wallTopY = Math.max(c.wallTopY, fill[i]);
            filled++;
        }
        return filled;
    }

    private static final int PILLAR_CLEAR = 5;

    private static int tunnelClear(RiverCarving c, int ground) {
        final RiverCarving v = riverCarve(c);
        if (v == null || !v.modifies || v.vaultArch == Integer.MIN_VALUE || v.isWatershedWall || v.isMainRiverWater) return 0;
        return tunnelRoof(c, ground) - Math.max(v.targetY, v.waterLevel);
    }

    private static int tunnelRoof(RiverCarving c, int ground) {
        return c.vault != null ? c.underRoof : c.cavernRoofY >= ground ? skyY : c.cavernRoofY;
    }

    public static int openPillars(RiverCarving[] carvings, int[] ground, int startX, int startZ, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator, net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final boolean[] open = new boolean[256];
        boolean any = false;
        for (int i = 0; i < 256; i++) {
            open[i] = tunnelClear(carvings[i], ground[i]) >= PILLAR_CLEAR;
            any |= open[i];
        }
        if (!any) return 0;
        final int[] sx = {1, -1, 0, 0}, sz = {0, 0, 1, -1};
        final RiverCarving[] side = new RiverCarving[4];
        final int[] sideGround = new int[4];
        RiverCarving[] opened = null;
        for (int i = 0; i < 256; i++) {
            final RiverCarving c = carvings[i];

            if (open[i] || c == null || c.underRoof != Integer.MIN_VALUE && c.vault == null || c.vault == null && holdsWater(c)
                    && c.vaultArch == Integer.MIN_VALUE) continue;
            final int lx = i & 15, lz = i >> 4;
            int count = 0, beyond = 0;
            for (int d = 0; d < 4; d++) {
                final int nx = lx + sx[d], nz = lz + sz[d];
                side[d] = null;
                if (nx < 0 || nx > 15 || nz < 0 || nz > 15) {
                    beyond++;
                } else if (open[nx + nz * 16]) {
                    side[d] = carvings[nx + nz * 16];
                    sideGround[d] = ground[nx + nz * 16];
                    count++;
                }
            }
            if (count + beyond < 3) continue;
            for (int d = 0; d < 4 && beyond > 0; d++) {
                final int nx = lx + sx[d], nz = lz + sz[d];
                if (nx >= 0 && nx < 16 && nz >= 0 && nz < 16 || generator == null || randomState == null) continue;
                final int wx = startX + nx, wz = startZ + nz;
                final int g = (int) Math.floor(coarseGroundAt(wx, wz, generator, randomState)) - 1;
                final RiverCarving n = calculateRiverCarving(wx, wz, g, seaLevel, generator, level, randomState);
                if (tunnelClear(n, g) < PILLAR_CLEAR) continue;
                side[d] = n;
                sideGround[d] = g;
                count++;
            }
            if (count < 3) continue;

            int best = -1, roof = skyY;
            for (int d = 0; d < 4; d++) {
                if (side[d] == null) continue;
                roof = Math.min(roof, tunnelRoof(side[d], sideGround[d]));
                if (best < 0) {
                    best = d;
                    continue;
                }
                final RiverCarving a = riverCarve(side[d]), b = riverCarve(side[best]);
                if (a.waterLevel != b.waterLevel ? a.waterLevel < b.waterLevel : holdsWater(b) && !holdsWater(a)) best = d;
            }
            final RiverCarving cave = riverCarve(side[best]).copy();
            final RiverCarving now;

            final boolean cut = c.vault != null || c.modifies && c.isWatershedWall && c.targetY <= ground[i];
            if (roof < ground[i]) {
                roof = Math.min(roof, cut ? c.targetY - MOUTH_LIP_LEAST : ground[i] - TUNNEL_CRUST);
                if (roof - Math.max(cave.targetY, cave.waterLevel) < TUNNEL_LEAST_CLEAR) continue;
            }
            cave.cavernRoofY = roof;
            if (cut && roof < ground[i]) {
                now = c.copy();
                now.vault = cave;
                now.underBed = cave.targetY;
                now.underWater = cave.waterLevel;
                now.underRoof = roof;
            } else {
                now = cave;
            }
            if (opened == null) opened = new RiverCarving[256];
            opened[i] = now;
        }
        if (opened == null) return 0;
        int n = 0;
        for (int i = 0; i < 256; i++) {
            if (opened[i] == null) continue;
            carvings[i] = opened[i];
            n++;
        }
        return n;
    }

    private static final class NotchWindow {
        private final RiverCarving[] carvings;
        private final int[] ground;
        private final int startX, startZ, seaLevel;
        private final net.minecraft.world.level.chunk.ChunkGenerator generator;
        private final net.minecraft.world.level.LevelHeightAccessor level;
        private final net.minecraft.world.level.levelgen.RandomState randomState;
        private java.util.Map<Long, long[]> beyond;

        NotchWindow(RiverCarving[] carvings, int[] ground, int startX, int startZ, int seaLevel,
                net.minecraft.world.level.chunk.ChunkGenerator generator, net.minecraft.world.level.LevelHeightAccessor level,
                net.minecraft.world.level.levelgen.RandomState randomState) {
            this.carvings = carvings;
            this.ground = ground;
            this.startX = startX;
            this.startZ = startZ;
            this.seaLevel = seaLevel;
            this.generator = generator;
            this.level = level;
            this.randomState = randomState;
        }

        private static boolean inside(int lx, int lz) {
            return lx >= 0 && lx < 16 && lz >= 0 && lz < 16;
        }

        boolean over(int ax, int az, int bx, int bz, int high) {
            if (!inside(ax, az)) return top(bx, bz) >= high && top(ax, az) >= high;
            return top(ax, az) >= high && top(bx, bz) >= high;
        }

        int top(int lx, int lz) {
            if (inside(lx, lz)) {
                final RiverCarving n = carvings[lx + lz * 16];
                return n != null && n.modifies ? n.targetY : ground[lx + lz * 16];
            }
            final long[] b = outside(lx, lz);
            return b == null ? Integer.MAX_VALUE : (int) b[0];
        }

        boolean wetBeside(int lx, int lz) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dz == 0) continue;
                    final int nx = lx + dx, nz = lz + dz;
                    if (inside(nx, nz)) {
                        final RiverCarving n = carvings[nx + nz * 16];
                        if (holdsWater(n) || (n == null || !n.modifies) && ground[nx + nz * 16] < seaLevel - 1) return true;
                    } else {
                        final long[] b = outside(nx, nz);
                        if (b == null || b[1] != 0L) return true;
                    }
                }
            }
            return false;
        }

        private long[] outside(int lx, int lz) {
            if (generator == null || randomState == null) return null;
            if (beyond == null) beyond = new java.util.HashMap<>();
            final int wx = startX + lx, wz = startZ + lz;
            return beyond.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(wx, wz), k -> {
                final int g = (int) Math.floor(coarseGroundAt(wx, wz, generator, randomState)) - 1;
                final RiverCarving n = calculateRiverCarving(wx, wz, g, seaLevel, generator, level, randomState);
                final boolean wet = holdsWater(n) || (n == null || !n.modifies) && g < seaLevel - 1;
                return new long[] {n != null && n.modifies ? n.targetY : g, wet ? 1L : 0L};
            });
        }
    }

    public static boolean ownWater(RiverCarving c) {
        return c != null && (c.isLake || c.isMainRiverWater || c.oxbow || c.deltaWater
                || c.distanceFromCenter < Double.MAX_VALUE);
    }

    public static net.minecraft.world.level.block.state.BlockState holdFill(net.minecraft.world.level.BlockGetter getter,
            net.minecraft.core.BlockPos.MutableBlockPos at) {
        final int y = at.getY();
        final net.minecraft.world.level.block.state.BlockState rock = y < 0
                ? net.minecraft.world.level.block.Blocks.DEEPSLATE.defaultBlockState()
                : net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        for (int up = 1; up <= 4; up++) {
            final net.minecraft.world.level.block.state.BlockState s = getter.getBlockState(at.setY(y + up));
            if (s.isAir() || !s.getFluidState().isEmpty()) continue;
            at.setY(y);
            if (s.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) || s.is(net.minecraft.world.level.block.Blocks.MYCELIUM)
                    || s.is(net.minecraft.world.level.block.Blocks.PODZOL) || s.is(net.minecraft.world.level.block.Blocks.DIRT)
                    || s.is(net.minecraft.world.level.block.Blocks.COARSE_DIRT) || s.is(net.minecraft.world.level.block.Blocks.ROOTED_DIRT)) {
                return net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
            }
            if (s.is(net.minecraft.world.level.block.Blocks.SAND) || s.is(net.minecraft.world.level.block.Blocks.SANDSTONE)) {
                return net.minecraft.world.level.block.Blocks.SANDSTONE.defaultBlockState();
            }
            if (s.is(net.minecraft.world.level.block.Blocks.RED_SAND) || s.is(net.minecraft.world.level.block.Blocks.RED_SANDSTONE)) {
                return net.minecraft.world.level.block.Blocks.RED_SANDSTONE.defaultBlockState();
            }
            if (s.is(net.minecraft.world.level.block.Blocks.CLAY) || s.is(net.minecraft.world.level.block.Blocks.MUD)) return s;

            final net.minecraft.world.level.block.state.BlockState own = holdRock(getter, at.setY(y + up), s);
            at.setY(y);
            if (own != null) return own;
            break;
        }
        at.setY(y);

        net.minecraft.world.level.block.state.BlockState under = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        for (int down = 1; down <= 8; down++) {
            under = getter.getBlockState(at.setY(y - down));
            if (!under.isAir() && under.getFluidState().isEmpty()) break;
        }
        at.setY(y);
        if (under.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) || under.is(net.minecraft.world.level.block.Blocks.DIRT)
                || under.is(net.minecraft.world.level.block.Blocks.COARSE_DIRT) || under.is(net.minecraft.world.level.block.Blocks.PODZOL)
                || under.is(net.minecraft.world.level.block.Blocks.ROOTED_DIRT) || under.is(net.minecraft.world.level.block.Blocks.MYCELIUM)) {
            return net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
        }
        if (under.is(net.minecraft.world.level.block.Blocks.SAND) || under.is(net.minecraft.world.level.block.Blocks.RED_SAND)
                || under.is(net.minecraft.world.level.block.Blocks.GRAVEL) || under.is(net.minecraft.world.level.block.Blocks.CLAY)
                || under.is(net.minecraft.world.level.block.Blocks.MUD)) {
            return under;
        }

        final int x = at.getX(), z = at.getZ();
        final net.minecraft.core.BlockPos.MutableBlockPos side = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int dist = 1; dist <= 2; dist++) {
            for (int d = 0; d < 4; d++) {
                final int sx = x + (d == 0 ? dist : d == 1 ? -dist : 0), sz = z + (d == 2 ? dist : d == 3 ? -dist : 0);
                final net.minecraft.world.level.block.state.BlockState s = getter.getBlockState(side.set(sx, y, sz));
                final net.minecraft.world.level.block.state.BlockState own = holdRock(getter, side, s);
                if (own != null) return own;
            }
        }
        final net.minecraft.world.level.block.state.BlockState own = holdRock(getter, side.set(x, at.getY(), z), under);
        return own != null ? own : rock;
    }

    static net.minecraft.world.level.block.state.BlockState holdRock(net.minecraft.world.level.BlockGetter getter,
            net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState s) {
        if (s.isAir() || !s.getFluidState().isEmpty()) return null;
        if (s.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) || s.is(net.minecraft.world.level.block.Blocks.MYCELIUM)
                || s.is(net.minecraft.world.level.block.Blocks.PODZOL) || s.is(net.minecraft.world.level.block.Blocks.DIRT)
                || s.is(net.minecraft.world.level.block.Blocks.COARSE_DIRT) || s.is(net.minecraft.world.level.block.Blocks.ROOTED_DIRT)) {
            return net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
        }
        if (s.is(net.minecraft.world.level.block.Blocks.SAND)) return net.minecraft.world.level.block.Blocks.SANDSTONE.defaultBlockState();
        if (s.is(net.minecraft.world.level.block.Blocks.RED_SAND)) {
            return net.minecraft.world.level.block.Blocks.RED_SANDSTONE.defaultBlockState();
        }
        if (s.getBlock() instanceof net.minecraft.world.level.block.FallingBlock
                || s.is(com.AdamNew.dynamicwaters.platform.ModTags.ORES)
                || s.is(net.minecraft.tags.BlockTags.LEAVES) || s.is(net.minecraft.tags.BlockTags.LOGS)
                || s.is(net.minecraft.tags.BlockTags.ICE) || !s.isCollisionShapeFullBlock(getter, pos)) {
            return null;
        }
        return s;
    }

    private static boolean underRoof(net.minecraft.world.level.BlockGetter getter, int x, int y, int z) {
        final net.minecraft.core.BlockPos.MutableBlockPos at = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int up = 1; up <= CONTAIN_ROOF_REACH; up++) {
            final net.minecraft.world.level.block.state.BlockState s = getter.getBlockState(at.set(x, y + up, z));
            if (s.isAir() || !s.getFluidState().isEmpty()) continue;
            if (s.is(net.minecraft.tags.BlockTags.LEAVES) || s.is(net.minecraft.tags.BlockTags.LOGS)) continue;
            if (com.AdamNew.dynamicwaters.platform.Compat.solidRender(s, getter, at)) return true;
        }
        return false;
    }

    private static final int CONTAIN_ROOF_REACH = 48;

    public static void containAcrossChunks(net.minecraft.world.level.WorldGenLevel level,
            net.minecraft.world.level.chunk.ChunkAccess chunk,
            net.minecraft.world.level.chunk.ChunkGenerator generator) {
        final net.minecraft.world.level.ChunkPos cp = chunk.getPos();
        final int[] band = takeWaterBand(cp.toLong());
        if (band == null) return;
        final int sx = cp.getMinBlockX(), sz = cp.getMinBlockZ();
        final int sea = generator.getSeaLevel();
        final net.minecraft.world.level.levelgen.RandomState random = level.getLevel().getChunkSource().randomState();
        final net.minecraft.core.BlockPos.MutableBlockPos at = new net.minecraft.core.BlockPos.MutableBlockPos();
        final net.minecraft.core.BlockPos.MutableBlockPos next = new net.minecraft.core.BlockPos.MutableBlockPos();
        final int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                if (lx != 0 && lx != 15 && lz != 0 && lz != 15) continue;
                for (int y = band[1]; y >= band[0]; y--) {
                    if (!chunk.getBlockState(at.set(sx + lx, y, sz + lz)).is(net.minecraft.world.level.block.Blocks.WATER)) continue;
                    for (int[] d : sides) {
                        final int nlx = lx + d[0], nlz = lz + d[1];
                        if (nlx >= 0 && nlx <= 15 && nlz >= 0 && nlz <= 15) continue;
                        final int nx = sx + nlx, nz = sz + nlz;
                        if (!level.getBlockState(next.set(nx, y, nz)).isAir()) continue;
                        if (!underRoof(level, nx, y, nz)) continue;
                        final RiverCarving n = carveAt(calculateRiverCarving(nx, nz,
                                generator.getBaseHeight(nx, nz, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, level, random) - 1,
                                sea, generator, level, random), y);
                        if (holdsWater(n) && ownWater(n) && y > n.waterLevel) continue;
                        level.setBlock(next, holdFill(level, next), 2);
                    }
                }
            }
        }
    }

    private static final int MAX_BANK_CUT = 8;

    private static final double STEEP_BANK_TALUS = 3.0;

    private static final double GORGE_RISE = 1.4;
    private static final double GORGE_RISE_SPREAD = 0.5;

    private static final double GORGE_HEAD_RISE = 3.0;
    private static final double GORGE_HEAD_RUN = 0.6;

    private static final double GORGE_RIM_ROUND = 10.0;

    private static double gorgeHeadRise(WatershedPath path, int face, int fall, double chanW, double x,
            double z, double rise) {
        if (face < 0 || fall <= 0 || face + 1 >= path.segmentsX.length) return rise;
        final double fx = Mth.lerp(WatershedPath.FALL_FACE_T, path.segmentsX[face], path.segmentsX[face + 1]);
        final double fz = Mth.lerp(WatershedPath.FALL_FACE_T, path.segmentsZ[face], path.segmentsZ[face + 1]);
        final double toFace = Math.max(0.0, Math.sqrt((x - fx) * (x - fx) + (z - fz) * (z - fz)) - chanW);
        final double t = Math.min(1.0, toFace / (GORGE_HEAD_RUN * fall));
        return Mth.lerp(t * t * (3.0 - 2.0 * t), Math.max(rise, GORGE_HEAD_RISE), rise);
    }

    private static final double SHELF_LEAST = 1.0, SHELF_MOST = 3.0, SHELF_NOISE = 0.07;
    private static final double SHELF_STEP_NEAR = 6.0, SHELF_STEP_CLEAR = 15.0;

    private static final double SHELF_PORTAL = 3.0;

    private static final double SHELF_RISER = 2.0;
    private static final double SHELF_HOLD = 4.0;

    private static final double BANK_HOLD_REACH = 1.5;
    private static final int BANK_HOLD_SPAN = 4;

    private static final int BANK_HOLD_OVER = 3;
    private static final double BANK_HOLD_NEAR = 10.0;

    private static final double RIM_SHOULDER_FLAT = 2.0;
    private static final double RIM_SHOULDER_SLOPE = 1.0;
    private static final double RIM_SHOULDER_RUN = 10.0;
    private static final double RIM_SHOULDER_SPREAD = 7.0;

    private static final int BANK_PARTING_DROP = 2;
    private static final int BANK_PARTING_OVER = 12;
    private static final double BANK_PARTING_NEAR = 6.0;

    private static final int RIM_FALL_DROP = 3;
    private static final double RIM_FALL_REACH = 3.0;

    private static final int CAP_YIELD_RISE = 4;
    private static final double CAP_YIELD_EDGE = 2.0;
    private static final int CAP_YIELD_UP = 6;

    private static double channelFullWidth(WatershedPath.RiverNodeData data, double x, double z) {
        final double form = Double.isNaN(data.widthForm)
                ? ChannelForm.gorgeWidth(data.terrainY - data.y) * ChannelForm.slopeWidth(data.slope) : data.widthForm;
        final double pinch = 0.6 * RIVER_BED_NOISE.getValue(x * 0.007, z * 0.007)
                + 0.4 * RIVER_BED_NOISE.getValue(x * 0.0018 + 91.0, z * 0.0018 - 37.0);
        return data.width * form * ChannelForm.pinchWidth(pinch);
    }

    private static int channelBowl(WatershedPath.RiverNodeData data, double chanW) {
        final int centerDepth = Mth.clamp((int) Math.round(STREAM_DEPTH_RATIO * chanW * RIVER_SCALE.mountainDepth()), 1, maxBowl());
        final double lat = Mth.clamp(data.lateral / chanW, -1.0, 1.0);
        final double skew = ChannelForm.bendSkew(data.curvature, chanW);
        return Math.min(maxBowl(), (int) Math.round(centerDepth * ChannelForm.bedDepth(lat, skew)));
    }

    private static final double FALL_LIP_RUN = 5.0, FALL_LIP_DEEPEN = 0.8;
    private static final int FALL_LIP_DEPTH = 1;

    private static double fallLipAhead(WatershedPath path, WatershedPath.RiverNodeData data, double x, double z) {
        final double along = data.along;
        final int[] ys = path.segmentsY;
        final int start = Math.min((int) Math.floor(along), path.validNodeCount - 2);
        final int span = (int) Math.ceil(FALL_LIP_RUN / WatershedPath.NODE_SPACING) + 1;
        for (int f = start; f >= Math.max(0, start - span); f--) {
            if (!WatershedPath.isFall(ys, f)) continue;
            final double face = f + WatershedPath.FALL_FACE_T;
            if (along < face) continue;
            final double t = WatershedPath.FALL_FACE_T;
            final double ux = path.segmentsX[f + 1] - path.segmentsX[f], uz = path.segmentsZ[f + 1] - path.segmentsZ[f];
            final double len = Math.hypot(ux, uz);
            if (len < 1.0E-6) return 0.0;
            final double fx = path.segmentsX[f] + t * ux, fz = path.segmentsZ[f] + t * uz;
            return Math.max(0.0, ((x - fx) * ux + (z - fz) * uz) / len);
        }
        return Double.MAX_VALUE;
    }

    private static boolean mouthFalls(WatershedPath path, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        byte known = path.mouthFall;
        if (known == 0) {
            int below;
            if (path.hitMainRiver) {
                below = seaLevel - 1;
            } else {
                final WatershedPath down = generator == null ? null : downstreamOf(path, generator, level, randomState);
                below = down == null ? Integer.MAX_VALUE : down.getClosestNodeData(path.segmentsX[0], path.segmentsZ[0]).y;
                path.mouthInto = down;
            }
            known = path.segmentsY[0] - below >= WatershedPath.SHEER_DROP ? (byte) 2 : (byte) 1;
            path.mouthFall = known;
        }
        return known == 2;
    }

    static int mouthWaterY(WatershedPath path, int seaLevel, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level, net.minecraft.world.level.levelgen.RandomState randomState) {
        if (path.hitMainRiver) return lowlandWaterY(path.segmentsX[0], path.segmentsZ[0], seaLevel);
        mouthFalls(path, seaLevel, generator, level, randomState);
        final WatershedPath down = path.mouthInto;
        return down == null ? path.segmentsY[0] : down.getClosestNodeData(path.segmentsX[0], path.segmentsZ[0]).y;
    }

    private static boolean mouthApart(WatershedPath path, int own, int low, java.util.List<PartingHit> rimLows, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (low == Integer.MAX_VALUE) return false;
        if (rimLows != null) {
            for (PartingHit h : rimLows) {
                if (h.path() != path && h.level() <= own - BANK_PARTING_DROP) return false;
            }
        }
        int into = path.mouthIntoY;
        if (into == Integer.MIN_VALUE) {
            if (path.hitMainRiver) {
                into = seaLevel - 1;
            } else {
                mouthFalls(path, seaLevel, generator, level, randomState);
                final WatershedPath down = path.mouthInto;
                into = down == null ? Integer.MAX_VALUE : down.getClosestNodeData(path.segmentsX[0], path.segmentsZ[0]).y;
            }
            path.mouthIntoY = into;
        }
        return into != Integer.MAX_VALUE && low <= into - BANK_PARTING_DROP;
    }

    private static final double OUTLET_EASE_RUN = 24.0;

    private static int outletEased(WatershedPath path, WatershedPath.RiverNodeData data, int level) {
        final double distToOutlet = data.nodeIndex * WatershedPath.NODE_SPACING;
        final int outletY = path.segmentsY[0];
        if (distToOutlet >= OUTLET_EASE_RUN || outletY >= level || data.beyondEnd && data.nodeIndex > 0) return level;
        for (int f = 0; f <= data.nodeIndex && f + 1 < path.validNodeCount; f++) {
            if (WatershedPath.isFall(path.segmentsY, f) && level > path.segmentsY[f]) return level;
        }
        final double run = Math.min(OUTLET_EASE_RUN, (path.validNodeCount - 2) * WatershedPath.NODE_SPACING);
        final double blend = run > 0.0 ? Math.min(1.0, distToOutlet / run) : 1.0;
        return (int) Math.floor(outletY + blend * (level - outletY));
    }

    private static int maxBowl() {
        return (int) Math.round(MAX_BOWL * RIVER_SCALE.mountainDepth());
    }

    private static boolean capYields(WatershedPath self, WatershedPath.RiverNodeData own, double x, double z,
            int colX, int colZ, int homeRx, int homeRz,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                final int mrx = homeRx + dx, mrz = homeRz + dz;
                final WatershedRegionData regionData = getWatershedRegion(mrx, mrz, generator, level, randomState);
                for (WatershedPath other : regionData.grid.getPathsNear(colX, colZ, mrx, mrz)) {
                    if (other == self) continue;
                    final WatershedPath.RiverNodeData d = other.getClosestNodeData(x, z);
                    if (d.beyondEnd || d.nodeIndex < CAP_YIELD_UP || d.y < own.y + CAP_YIELD_RISE) continue;
                    if (d.distance < channelFullWidth(d, x, z) + CAP_YIELD_EDGE) return true;
                }
            }
        }
        return false;
    }

    private static boolean capGoesOn(WatershedPath self, double x, double z, int colX, int colZ, int homeRx, int homeRz,
            int waterOver, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (self.validNodeCount < 2) return false;
        final int last = self.validNodeCount - 1;
        final boolean atMouth = Math.hypot(x - self.segmentsX[0], z - self.segmentsZ[0])
                <= Math.hypot(x - self.segmentsX[last], z - self.segmentsZ[last]);
        final boolean water = waterOver != Integer.MIN_VALUE;
        if (water && atMouth) return false;
        final double ex = atMouth ? self.segmentsX[0] : self.segmentsX[last];
        final double ez = atMouth ? self.segmentsZ[0] : self.segmentsZ[last];

        int mouths = 0, heads = 0;
        boolean onIt = false;
        final java.util.List<WatershedPath> seen = new java.util.ArrayList<>();
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                final int mrx = homeRx + dx, mrz = homeRz + dz;
                final WatershedRegionData regionData = getWatershedRegion(mrx, mrz, generator, level, randomState);
                for (WatershedPath other : regionData.grid.getPathsNear(colX, colZ, mrx, mrz)) {
                    if (other == self || other.validNodeCount < 2 || seen.contains(other)) continue;
                    seen.add(other);
                    final int o = other.validNodeCount - 1;
                    final boolean mouth = Math.abs(other.segmentsX[0] - ex) < 1.5 && Math.abs(other.segmentsZ[0] - ez) < 1.5;
                    final boolean head = Math.abs(other.segmentsX[o] - ex) < 1.5 && Math.abs(other.segmentsZ[o] - ez) < 1.5;
                    if (mouth) mouths++;
                    if (head) heads++;
                    if (!(atMouth ? head : mouth) || onIt) continue;
                    final WatershedPath.RiverNodeData d = other.getClosestNodeData(x, z);
                    if (d.beyondEnd) continue;
                    final double w = channelFullWidth(d, x, z);
                    onIt = water ? d.distance < w && d.y >= waterOver
                            : d.distance < w + Math.max(BANK_ZONE_MIN, BANK_ZONE_PER_WIDTH * w);
                }
            }
        }
        return onIt && (atMouth ? heads == 1 && mouths == 0 : mouths == 1 && heads == 0);
    }

    private static int bankHold(WatershedPath path, int node, int ownY, double x, double z, double chanW,
            Ravine ravine, Ravine fed, boolean overRim, int seaLevel, boolean wetOnly) {
        int hold = Integer.MIN_VALUE;
        for (int k = 0; k < 4; k++) {
            final double nx = x + (k == 0 ? 1.0 : k == 1 ? -1.0 : 0.0);
            final double nz = z + (k == 2 ? 1.0 : k == 3 ? -1.0 : 0.0);
            final WatershedPath.RiverNodeData nd = path.getClosestNodeDataNear(nx, nz, node, BANK_HOLD_SPAN);
            if (nd.distance >= chanW + 0.5) continue;
            if (wetOnly && channelBowl(nd, chanW) == 0) continue;
            if (ravine != null && (nd.nodeIndex < ravine.start || inRavineWay(ravine, nx, nz, true))) continue;
            if (fed != null && inRavineWay(fed, nx, nz, false)) continue;
            if (overRim && nd.y <= seaLevel + 1) continue;
            final int ny = outletEased(path, nd, nd.y);
            hold = Math.max(hold, ny > ownY || underStep(path, nd, nx, nz) ? ny + 1 : ny);
        }
        return hold;
    }

    private record PartingHit(WatershedPath path, WatershedPath.RiverNodeData data, int level, boolean wet) {}

    private static int partingHold(java.util.List<PartingHit> hits, int waterY, double x, double z) {
        boolean own = false;
        for (PartingHit h : hits) own |= h.wet() && h.level() == waterY;
        if (!own) return Integer.MIN_VALUE;
        int hold = Integer.MIN_VALUE;
        for (PartingHit high : hits) {
            if (high.data().beyondEnd || high.level() < waterY + BANK_PARTING_DROP || !partsFrom(high, hits, x, z)) continue;
            final WatershedPath hp = high.path();
            for (int k = 0; k < 4; k++) {
                final double nx = x + (k == 0 ? 1.0 : k == 1 ? -1.0 : 0.0);
                final double nz = z + (k == 2 ? 1.0 : k == 3 ? -1.0 : 0.0);
                final WatershedPath.RiverNodeData nd = hp.getClosestNodeDataNear(nx, nz, high.data().nodeIndex, BANK_HOLD_SPAN);
                if (nd.distance == Double.MAX_VALUE || nd.beyondEnd) continue;
                final int ny = outletEased(hp, nd, nd.y);
                if (ny < waterY + BANK_PARTING_DROP || !wetAt(nd, nx, nz) || lowerWaterAt(hits, hp, ny, nx, nz)) continue;
                hold = Math.max(hold, ny > high.level() || underStep(hp, nd, nx, nz) ? ny + 1 : ny);
            }
        }
        return hold;
    }

    private static boolean rimFalls(java.util.List<PartingHit> hits, java.util.List<PartingHit> lows, int channels,
            double x, double z) {
        int rims = 0;
        for (PartingHit high : hits) {
            final WatershedPath.RiverNodeData hd = high.data();
            if (hd.beyondEnd || hd.distance >= channelFullWidth(hd, x, z)) continue;
            if (high.wet()) return false;
            boolean falls = false;
            for (PartingHit low : lows) {
                if (fallsInto(high, low)) {
                    falls = true;
                    break;
                }
            }
            if (!falls) return false;
            rims++;
        }
        return rims > 0 && rims == channels;
    }

    private static boolean fallsInto(PartingHit high, PartingHit low) {
        final WatershedPath hp = high.path(), lp = low.path();
        if (lp == hp || low.level() > high.level() - RIM_FALL_DROP
                || high.data().nodeIndex * WatershedPath.NODE_SPACING >= OUTLET_EASE_RUN) return false;

        if (Math.abs(lp.segmentsX[0] - hp.segmentsX[0]) < 1.5 && Math.abs(lp.segmentsZ[0] - hp.segmentsZ[0]) < 1.5) return false;
        return mouthIn(hp, lp);
    }

    private static boolean fallLedge(java.util.List<PartingHit> highs, java.util.List<PartingHit> lows) {
        if (highs == null) return false;
        for (PartingHit low : lows) {
            for (PartingHit high : highs) {
                if (fallsInto(high, low)) return true;
            }
        }
        return false;
    }

    private static boolean lowerWaterAt(java.util.List<PartingHit> hits, WatershedPath high, int y, double x, double z) {
        for (PartingHit low : hits) {
            if (!low.wet() || low.path() == high || low.level() >= y) continue;
            final WatershedPath.RiverNodeData nd = low.path().getClosestNodeDataNear(x, z, low.data().nodeIndex, BANK_HOLD_SPAN);
            if (nd.distance != Double.MAX_VALUE && wetAt(nd, x, z)) return true;
        }
        return false;
    }

    private static boolean wetAt(WatershedPath.RiverNodeData nd, double x, double z) {
        final double w = channelFullWidth(nd, x, z);
        return nd.distance < w && channelBowl(nd, w) > 0;
    }

    private static boolean partsFrom(PartingHit high, java.util.List<PartingHit> hits, double x, double z) {
        final WatershedPath hp = high.path();
        final double mx = hp.segmentsX[0], mz = hp.segmentsZ[0];
        boolean beside = false;
        for (PartingHit low : hits) {
            if (!low.wet() || low.path() == hp || low.level() > high.level() - BANK_PARTING_DROP) continue;
            beside = true;
            if (low.data().beyondEnd) return false;
            final WatershedPath lp = low.path();
            if (Math.abs(lp.segmentsX[0] - mx) < 1.5 && Math.abs(lp.segmentsZ[0] - mz) < 1.5) {
                if (Math.hypot(x - mx, z - mz) < channelFullWidth(low.data(), x, z) + BANK_PARTING_NEAR) return false;
            } else if (mouthIn(hp, lp) || mouthIn(lp, hp)) {
                return false;
            }
        }
        return beside;
    }

    private static boolean mouthIn(WatershedPath a, WatershedPath b) {
        final double mx = a.segmentsX[0], mz = a.segmentsZ[0];
        final WatershedPath.RiverNodeData d = b.getClosestNodeData(mx, mz);
        return d.distance != Double.MAX_VALUE && d.distance < channelFullWidth(d, mx, mz) + BANK_HOLD_REACH;
    }

    private static boolean underStep(WatershedPath path, WatershedPath.RiverNodeData nd, double x, double z) {
        if (nd.flowDir.x == 0.0 && nd.flowDir.z == 0.0) return false;
        final WatershedPath.RiverNodeData up = path.getClosestNodeDataNear(x - nd.flowDir.x, z - nd.flowDir.z,
                nd.nodeIndex, 2);

        return up.distance != Double.MAX_VALUE && outletEased(path, up, up.y) > outletEased(path, nd, nd.y);
    }

    private static boolean inRavineWay(Ravine r, double x, double z, boolean ragged) {
        final double ox = x - r.px, oz = z - r.pz;
        final double along = ox * r.ux + oz * r.uz;
        if (along <= 0.0) return false;
        final double side = ragged ? r.across(x, z, ox, oz, along) : Math.abs(r.lateral(ox, oz, along));
        return side < r.width + RAVINE_SIDE;
    }

    private static final double LAKE_HOLE_INSET = 4.0;

    private static int lakeDepth(double shoreDistance) {
        final double s = 1.0 - Math.min(1.0, shoreDistance / WatershedLake.SHORE_REACH);
        final double deep = LAKE_DEPTH * Math.max(1.0, Math.max(RIVER_SCALE.lowlandDepth(), RIVER_SCALE.mountainDepth()));
        return (int) Math.round(deep - (deep - 1) * s * s);
    }

    private static final java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<Void>> TILE_BUILDS = new java.util.concurrent.ConcurrentHashMap<>();

    public static class WatershedSpatialGrid {
        private final java.util.List<WatershedPath>[][] grid;
        public static final int CELL_SIZE = 32;
        public static final int GRID_DIM = WATERSHED_REGION_SIZE / CELL_SIZE;

        @SuppressWarnings("unchecked")
        public WatershedSpatialGrid() {
            grid = new java.util.List[GRID_DIM][GRID_DIM];
            for (int i = 0; i < GRID_DIM; i++) {
                for (int j = 0; j < GRID_DIM; j++) {
                    grid[i][j] = new java.util.ArrayList<>();
                }
            }
        }

        public void addPath(WatershedPath path, int rx, int rz) {
            int originX = rx * WATERSHED_REGION_SIZE;
            int originZ = rz * WATERSHED_REGION_SIZE;

            int minCol = Math.max(0,
                    Math.min(GRID_DIM - 1, (int) Math.floor((path.influenceMinX() - originX) / CELL_SIZE)));
            int maxCol = Math.max(0,
                    Math.min(GRID_DIM - 1, (int) Math.floor((path.influenceMaxX() - originX) / CELL_SIZE)));
            int minRow = Math.max(0,
                    Math.min(GRID_DIM - 1, (int) Math.floor((path.influenceMinZ() - originZ) / CELL_SIZE)));
            int maxRow = Math.max(0,
                    Math.min(GRID_DIM - 1, (int) Math.floor((path.influenceMaxZ() - originZ) / CELL_SIZE)));

            for (int c = minCol; c <= maxCol; c++) {
                for (int r = minRow; r <= maxRow; r++) {
                    grid[c][r].add(path);
                }
            }
        }

        public java.util.List<WatershedPath> getPathsNear(int x, int z, int rx, int rz) {
            int originX = rx * WATERSHED_REGION_SIZE;
            int originZ = rz * WATERSHED_REGION_SIZE;
            int c = (int) Math.floor((x - originX) / (double) CELL_SIZE);
            int r = (int) Math.floor((z - originZ) / (double) CELL_SIZE);
            c = Math.max(0, Math.min(GRID_DIM - 1, c));
            r = Math.max(0, Math.min(GRID_DIM - 1, r));
            return grid[c][r];
        }
    }

    public static class WatershedRegionData {
        public final java.util.List<WatershedPath> allPaths;
        public final java.util.List<WatershedLake> lakes;
        public final WatershedSpatialGrid grid;
        public final int rx, rz;

        public long lastUsed;

        public WatershedRegionData(java.util.List<WatershedPath> paths, int rx, int rz) {
            this(paths, java.util.Collections.emptyList(), rx, rz);
        }

        public WatershedRegionData(java.util.List<WatershedPath> paths, java.util.List<WatershedLake> lakes, int rx, int rz) {
            this.allPaths = new java.util.ArrayList<>(paths);
            this.lakes = new java.util.ArrayList<>(lakes);
            this.rx = rx;
            this.rz = rz;
            this.grid = new WatershedSpatialGrid();
            for (WatershedPath p : paths) {
                this.grid.addPath(p, rx, rz);
            }
        }
    }

    public static boolean isOceanBiome(net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biomeHolder) {
        if (biomeHolder.is(net.minecraft.tags.BiomeTags.IS_OCEAN))
            return true;

        if (com.AdamNew.dynamicwaters.Config.isBiomeBlacklisted(biomeHolder))
            return true;

        net.minecraft.resources.ResourceLocation id = biomeHolder.unwrapKey()
                .map(net.minecraft.resources.ResourceKey::location).orElse(null);
        if (id != null) {
            String path = id.getPath();
            return path.contains("ocean") || (path.contains("deep_") && path.contains("ocean"));
        }
        return false;
    }

    public static boolean isWaterBiomeAt(net.minecraft.world.level.chunk.ChunkGenerator generator, int x, int z,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (generator == null || randomState == null)
            return false;
        try {
            net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biomeHolder = com.AdamNew.dynamicwaters.terrain.PointMemo
                    .seaBiome(generator, x >> 2, HydrologyManager.getSeaLevel() >> 2, z >> 2, randomState);

            if (isOceanBiome(biomeHolder))
                return true;
            if (biomeHolder.is(net.minecraft.tags.BiomeTags.IS_RIVER))
                return true;

            net.minecraft.resources.ResourceLocation id = biomeHolder.unwrapKey()
                    .map(net.minecraft.resources.ResourceKey::location).orElse(null);
            if (id != null) {
                String path = id.getPath();
                return path.contains("lake") || path.contains("water");
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isMouthBiomeAt(net.minecraft.world.level.chunk.ChunkGenerator generator, int x, int z,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (generator == null || randomState == null)
            return false;
        try {
            return isMouthBiome(com.AdamNew.dynamicwaters.terrain.PointMemo
                    .seaBiome(generator, x >> 2, HydrologyManager.getSeaLevel() >> 2, z >> 2, randomState));
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isMouthBiome(net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome) {
        if (biome.is(net.minecraft.tags.BiomeTags.IS_OCEAN) || biome.is(net.minecraft.tags.BiomeTags.IS_RIVER)
                || biome.is(net.minecraft.world.level.biome.Biomes.RIVER)
                || biome.is(net.minecraft.world.level.biome.Biomes.FROZEN_RIVER))
            return true;

        final net.minecraft.resources.ResourceLocation id = biome.unwrapKey()
                .map(net.minecraft.resources.ResourceKey::location).orElse(null);
        return id != null && (id.getPath().contains("ocean") || id.getPath().contains("river"));
    }

    public static final int MOUTH = 1, NO_MOUTH = 0, MOUTH_UNKNOWN = -1;

    public static int mouthBiomeOfLand(net.minecraft.world.level.chunk.ChunkGenerator generator, int x, int z,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (generator == null || randomState == null) return NO_MOUTH;
        try {
            final net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome = com.AdamNew.dynamicwaters.terrain.PointMemo
                    .seaBiome(generator, x >> 2, HydrologyManager.getSeaLevel() >> 2, z >> 2, randomState);
            return isMouthBiome(biome) ? MOUTH
                    : biome.is(com.AdamNew.dynamicwaters.platform.ModTags.IS_UNDERGROUND) ? MOUTH_UNKNOWN : NO_MOUTH;
        } catch (Exception e) {
            return MOUTH_UNKNOWN;
        }
    }

    public static final int POOL_FILL_DEPTH = 8;

    private static final int POOL_SEA_CLEAR = 32;

    private static final int POOL_MAX_CELLS = 64;

    private static final FastConcurrentCache<Boolean> POOL_BODIES = new FastConcurrentCache<>(1 << 16);

    private static final FastConcurrentCache<Boolean> POOL_CLEAR = new FastConcurrentCache<>(1 << 14);

    public static boolean poolFilled(int x, int z, int top, int seaLevel,
            net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (!com.AdamNew.dynamicwaters.Config.ENABLE_watersheds.get() || generator == null || randomState == null) {
            return false;
        }

        final int cell = CoarseHeightField.CELL_SIZE;
        final int cx = Math.floorDiv(x + cell / 2, cell), cz = Math.floorDiv(z + cell / 2, cell);
        if (poolPoint(cx, cz, seaLevel, generator, randomState)) {
            return poolBody(cx, cz, seaLevel, generator, randomState);
        }
        boolean near = false;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if ((dx | dz) == 0 || !poolPoint(cx + dx, cz + dz, seaLevel, generator, randomState)) continue;
                if (!poolBody(cx + dx, cz + dz, seaLevel, generator, randomState)) return false;
                near = true;
            }
        }
        if (near) return true;

        return seaLevel - 1 - top <= POOL_FILL_DEPTH && !keepsStandingWater(biome)
                && poolClear(cx, cz, generator, randomState);
    }

    public static boolean poolFilledAt(int cx, int cz, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        return com.AdamNew.dynamicwaters.Config.ENABLE_watersheds.get() && generator != null && randomState != null
                && poolPoint(cx, cz, seaLevel, generator, randomState) && poolBody(cx, cz, seaLevel, generator, randomState);
    }

    private static boolean poolPoint(int cx, int cz, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        return CoarseHeightField.sample(cx, cz, generator, randomState) - 1 < seaLevel - 1;
    }

    private static boolean poolBody(int cx, int cz, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final Boolean known = POOL_BODIES.getIfPresent(cx, cz);
        if (known != null) return known;
        final it.unimi.dsi.fastutil.longs.LongOpenHashSet body = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        final it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue open = new it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue();
        body.add(net.minecraft.world.level.ChunkPos.asLong(cx, cz));
        open.enqueue(net.minecraft.world.level.ChunkPos.asLong(cx, cz));
        boolean fill = true;
        search:
        while (!open.isEmpty()) {
            final long point = open.dequeueLong();
            final int px = net.minecraft.world.level.ChunkPos.getX(point), pz = net.minecraft.world.level.ChunkPos.getZ(point);
            if (seaLevel - CoarseHeightField.sample(px, pz, generator, randomState) > POOL_FILL_DEPTH
                    || keepsStandingWater(poolBiome(px, pz, generator, randomState))) {
                fill = false;
                break;
            }
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    if ((dx | dz) == 0 || !poolPoint(px + dx, pz + dz, seaLevel, generator, randomState)) continue;
                    final long next = net.minecraft.world.level.ChunkPos.asLong(px + dx, pz + dz);
                    if (!body.add(next)) continue;
                    if (body.size() > POOL_MAX_CELLS) {
                        fill = false;
                        break search;
                    }
                    open.enqueue(next);
                }
            }
        }
        final it.unimi.dsi.fastutil.longs.LongIterator points = body.iterator();
        while (points.hasNext()) {
            final long point = points.nextLong();
            POOL_BODIES.set(net.minecraft.world.level.ChunkPos.getX(point), net.minecraft.world.level.ChunkPos.getZ(point), fill);
        }
        return fill;
    }

    private static net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> poolBiome(int cx, int cz,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final int cell = CoarseHeightField.CELL_SIZE;
        return com.AdamNew.dynamicwaters.terrain.PointMemo.biome(generator, net.minecraft.core.QuartPos.fromBlock(cx * cell),
                net.minecraft.core.QuartPos.fromBlock(getSeaLevel()), net.minecraft.core.QuartPos.fromBlock(cz * cell),
                randomState);
    }

    private static boolean poolClear(int cx, int cz, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final Boolean known = POOL_CLEAR.getIfPresent(cx, cz);
        if (known != null) return known;
        final int x = cx * CoarseHeightField.CELL_SIZE, z = cz * CoarseHeightField.CELL_SIZE;
        boolean clear = true;
        for (int dz = -POOL_SEA_CLEAR; dz <= POOL_SEA_CLEAR && clear; dz += POOL_SEA_CLEAR / 2) {
            for (int dx = -POOL_SEA_CLEAR; dx <= POOL_SEA_CLEAR; dx += POOL_SEA_CLEAR / 2) {
                if (isMouthBiomeAt(generator, x + dx, z + dz, randomState)) {
                    clear = false;
                    break;
                }
            }
        }
        POOL_CLEAR.set(cx, cz, clear);
        return clear;
    }

    public static boolean keepsStandingWater(net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome) {
        if (biome.is(net.minecraft.tags.BiomeTags.IS_OCEAN) || biome.is(net.minecraft.tags.BiomeTags.IS_RIVER)
                || biome.is(net.minecraft.tags.BiomeTags.IS_BEACH)
                || biome.is(com.AdamNew.dynamicwaters.platform.ModTags.IS_SWAMP)) return true;
        final net.minecraft.resources.ResourceLocation id = biome.unwrapKey()
                .map(net.minecraft.resources.ResourceKey::location).orElse(null);
        if (id == null) return true;
        final String p = id.getPath();
        return p.contains("swamp") || p.contains("marsh") || p.contains("bog") || p.contains("fen")
                || p.contains("mangrove") || p.contains("wetland") || p.contains("lake") || p.contains("beach")
                || p.contains("shore") || p.contains("ocean") || p.contains("river");
    }

    public static int fillPool(net.minecraft.world.level.chunk.ChunkAccess chunk, int x, int z, int top, int seaLevel,
            net.minecraft.world.level.block.state.BlockState ground) {
        final net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
        int filled = top;
        for (int y = top + 1; y < seaLevel; y++) {
            pos.set(x, y, z);
            if (!chunk.getBlockState(pos).getFluidState().is(net.minecraft.tags.FluidTags.WATER)) break;
            chunk.setBlockState(pos, ground, false);
            filled = y;
        }
        return filled;
    }

    public static final int CAVE_OPENING_DEPTH = 6;

    private static final int CAVE_OPENING_REACH = 16;

    public static java.util.List<WatershedLake> lakesByChunk(int startX, int startZ, double margin,
            net.minecraft.world.level.chunk.ChunkGenerator generator, net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        java.util.List<WatershedLake> near = java.util.List.of();
        final int mrx = Math.floorDiv(startX, WATERSHED_REGION_SIZE), mrz = Math.floorDiv(startZ, WATERSHED_REGION_SIZE);
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                for (WatershedLake lake : getWatershedRegion(mrx + dx, mrz + dz, generator, level, randomState).lakes) {
                    if (startX - margin > lake.maxX || startX + 16 + margin < lake.minX || startZ - margin > lake.maxZ
                            || startZ + 16 + margin < lake.minZ || !laysLake(lake, WORLD_SEA_LEVEL)) continue;
                    if (near.isEmpty()) near = new java.util.ArrayList<>();
                    near.add(lake);
                }
            }
        }
        return near;
    }

    public static float[] caveOpeningSamples(int startX, int startZ,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        return com.AdamNew.dynamicwaters.terrain.BasinTile.plannedHeights(startX >> CoarseHeightField.CELL_SHIFT,
                startZ >> CoarseHeightField.CELL_SHIFT, generator, randomState);
    }

    public static int caveOpeningFloor(int x, int z, int top, int seaLevel, int startX, int startZ, float[] samples) {
        final double fx = (double) x / CoarseHeightField.CELL_SIZE, fz = (double) z / CoarseHeightField.CELL_SIZE;
        final int i = Mth.floor(fx), j = Mth.floor(fz);
        final int k = (j - (startZ >> CoarseHeightField.CELL_SHIFT)) * 3 + i - (startX >> CoarseHeightField.CELL_SHIFT);
        final float h00 = samples[k], h10 = samples[k + 1], h01 = samples[k + 3], h11 = samples[k + 4];

        if (top >= Math.min(Math.min(h00, h10), Math.min(h01, h11)) - 1 - CAVE_OPENING_DEPTH) return top;
        final double tx = fx - i, tz = fz - j;
        final int floor = Mth.floor(Mth.lerp(tz, Mth.lerp(tx, h00, h10), Mth.lerp(tx, h01, h11))) - 1;
        return floor >= seaLevel - 1 ? floor : top;
    }

    public static boolean nearModWater(int x, int z, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.chunk.ChunkAccess chunk, net.minecraft.world.level.levelgen.RandomState randomState) {
        final int mrx = Math.floorDiv(x, WATERSHED_REGION_SIZE), mrz = Math.floorDiv(z, WATERSHED_REGION_SIZE);
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                for (WatershedLake lake : getWatershedRegion(mrx + dx, mrz + dz, generator, chunk, randomState).lakes) {
                    if (lake.near(x, z, 2) && laysLake(lake, WORLD_SEA_LEVEL)) return true;
                }
            }
        }
        final WatershedContext mountain = evaluateWatershedContext(x, z, generator, chunk, randomState, false);
        if (mountain.bestPath != null && mountain.distance < mountain.width + CAVE_OPENING_REACH) return true;
        final com.AdamNew.dynamicwaters.river.RiverContext lowland = MainRivers.findNearest(x, z, generator, chunk, randomState);
        if (lowland == null) return false;
        final double reach = normalRiverWaterRadius(Math.sqrt(lowland.widthSq())) + CAVE_OPENING_REACH;
        return lowland.distSq() < reach * reach;
    }

    public static final int SHAFT_DEPTH = 3;

    private static final int SHAFT_REACH = 2;

    public static boolean repairsColumn(double x, double z, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.chunk.ChunkAccess chunk, net.minecraft.world.level.levelgen.RandomState randomState) {
        if (repairsBeside(x, z, generator, chunk, randomState)) return true;
        return inLowlandWater(MainRivers.findNearest(x, z, generator, chunk, randomState));
    }

    public static boolean repairsColumn(double x, double z, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.chunk.ChunkAccess chunk, net.minecraft.world.level.levelgen.RandomState randomState,
            com.AdamNew.dynamicwaters.river.RiverContext nearest) {
        return repairsBeside(x, z, generator, chunk, randomState) || inLowlandWater(nearest);
    }

    public static boolean repairsNoneInChunk(int startX, int startZ, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.chunk.ChunkAccess chunk, net.minecraft.world.level.levelgen.RandomState randomState) {
        final double x0 = startX, z0 = startZ, x1 = startX + 15, z1 = startZ + 15;
        final int mrx = Math.floorDiv(startX, WATERSHED_REGION_SIZE), mrz = Math.floorDiv(startZ, WATERSHED_REGION_SIZE);
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                final WatershedRegionData data = getWatershedRegion(mrx + dx, mrz + dz, generator, chunk, randomState);
                if (!data.lakes.isEmpty()) return false;
                for (WatershedPath p : data.allPaths) {
                    if (p.validNodeCount <= 0) continue;
                    double widest = 0.0;
                    for (int i = 0; i < p.validNodeCount; i++) widest = Math.max(widest, p.segmentWidths[i]);
                    if (boxGap(p.minX, p.maxX, p.minZ, p.maxZ, x0, x1, z0, z1) < widest + 41.0) return false;
                }
            }
        }
        if (!Config.dynamicNormalRivers()) return true;
        MainRivers.buildForNearest(startX + 8, startZ + 8, generator, chunk, randomState);
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge e : MainRivers.riversNearChunk(startX, startZ)) {
            final double skin = normalRiverSkinRadius(e.widestWidth());
            if (e.fractal().boxGap(x0, x1, z0, z1) < skin + 1.0) return false;
        }

        return !RiverHeadLakes.reachesChunk(startX, startZ, getSeaLevel(), generator, randomState);
    }

    private static double boxGap(double ax0, double ax1, double az0, double az1, double bx0, double bx1, double bz0, double bz1) {
        final double gx = Math.max(0.0, Math.max(ax0 - bx1, bx0 - ax1));
        final double gz = Math.max(0.0, Math.max(az0 - bz1, bz0 - az1));
        return Math.sqrt(gx * gx + gz * gz);
    }

    private static boolean repairsBeside(double x, double z, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.chunk.ChunkAccess chunk, net.minecraft.world.level.levelgen.RandomState randomState) {
        final WatershedContext mountainCtx = evaluateWatershedContext(x, z, generator, chunk, randomState, false);
        if (mountainCtx.bestPath != null && mountainCtx.distance < mountainCtx.width + 40.0) return true;
        return isInOrBesideLake(x, z);
    }

    private static boolean inLowlandWater(com.AdamNew.dynamicwaters.river.RiverContext nearest) {
        if (nearest == null) return false;

        final double waterR = normalRiverWaterRadius(Math.sqrt(nearest.widthSq()));
        return nearest.distSq() < waterR * waterR;
    }

    public static boolean dryHollow(net.minecraft.world.level.chunk.ChunkAccess chunk, int x, int z, int top, int seaLevel) {
        if (top >= seaLevel - 1) return false;
        return chunk.getBlockState(new net.minecraft.core.BlockPos(x, top + 1, z)).isAir();
    }

    public static int shaftFloor(int i, int top, int waterLevel, int[] ground, RiverCarving[] carvings, boolean[] mouths,
            boolean[] filled) {
        final int x = i & 15, z = i >> 4;
        int deepest = -1;
        double shore = Double.MAX_VALUE;
        for (int reach = SHAFT_REACH; deepest < 0 && reach <= 16; reach *= 2) {
            for (int nz = Math.max(0, z - reach); nz <= Math.min(15, z + reach); nz++) {
                for (int nx = Math.max(0, x - reach); nx <= Math.min(15, x + reach); nx++) {
                    final int j = nx + nz * 16;
                    final RiverCarving c = carvings[j];
                    if (j == i || mouths[j] || c == null) continue;
                    final int bed = c.modifies && !filled[j] ? Math.min(c.targetY, ground[j]) : ground[j];
                    final int depth = c.isWatershedWall ? 0 : Math.max(0, c.waterLevel - bed);
                    final double d = Math.sqrt((nx - x) * (nx - x) + (nz - z) * (nz - z));
                    if (depth == 0) {
                        shore = Math.min(shore, d);
                    } else if (d <= reach) {
                        deepest = Math.max(deepest, depth);
                    }
                }
            }
        }
        int depth = deepest >= 0 ? deepest : SHAFT_DEPTH;
        if (shore < Double.MAX_VALUE) depth = Math.min(depth, (int) shore + 1);
        return Math.max(top, waterLevel - Math.max(SHAFT_MIN_DEPTH, depth));
    }

    private static final int SHAFT_MIN_DEPTH = 2;

    public static int digHollow(net.minecraft.world.level.chunk.ChunkAccess chunk, int x, int z, int top, int floor,
            java.util.BitSet protectedBlocks, int minH) {
        final net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
        int dug = top;
        for (int y = top; y > floor; y--) {
            if (protectedBlocks != null && y >= minH && protectedBlocks.get(y - minH)) break;
            chunk.setBlockState(pos.set(x, y, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), false);
            dug = y - 1;
        }
        return dug;
    }

    public static int fillHollow(net.minecraft.world.level.chunk.ChunkAccess chunk, int x, int z, int top, int floor,
            net.minecraft.world.level.block.state.BlockState ground, java.util.BitSet protectedBlocks, int minH) {
        return fillHollow(chunk, x, z, top, Integer.MIN_VALUE, floor, ground, protectedBlocks, minH);
    }

    public static int fillHollow(net.minecraft.world.level.chunk.ChunkAccess chunk, int x, int z, int top, int from, int floor,
            net.minecraft.world.level.block.state.BlockState ground, java.util.BitSet protectedBlocks, int minH) {
        final net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
        int filled = top;
        for (int y = Math.max(top + 1, from); y <= floor; y++) {
            if (protectedBlocks != null && y >= minH && protectedBlocks.get(y - minH)) continue;
            final net.minecraft.world.level.block.state.BlockState here = chunk.getBlockState(pos.set(x, y, z));
            if (!here.isAir() && here.getFluidState().isEmpty()) break;
            chunk.setBlockState(pos, ground, false);
            filled = y;
        }
        return filled;
    }

    private static final int LAKE_POND_REACH = LakeHollows.LAKE_HOLLOW_REACH + 1;

    private static final double RIVER_POND_REACH = 32.0;

    private static final int POND_HEIGHT = 16;

    private static final int POND_TOP_SCAN = 32;

    private static final double LOWLAND_POND_REACH = 48.0;
    private static final int LOWLAND_POND_OVER = 8;

    public static void lowerPonds(net.minecraft.world.level.chunk.ChunkAccess chunk, int startX, int startZ,
            int[] ownWater, java.util.BitSet[] protectedBlocks, int minH,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
        final int[] top = new int[256];
        boolean any = false;
        for (int i = 0; i < 256; i++) {
            top[i] = Integer.MIN_VALUE;
            final int x = startX + (i & 15), z = startZ + (i >> 4);
            final int h = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, i & 15, i >> 4);
            for (int y = h; y > h - POND_TOP_SCAN && y > ownWater[i]; y--) {
                final net.minecraft.world.level.block.state.BlockState s = chunk.getBlockState(pos.set(x, y, z));
                if (s.isAir()) continue;
                if (s.is(net.minecraft.world.level.block.Blocks.WATER) && y > WORLD_SEA_LEVEL - 1) {
                    top[i] = y;
                    any = true;
                }
                break;
            }
        }
        if (!any) return;

        final double lakeMargin = LAKE_POND_REACH * (double) CoarseHeightField.CELL_SIZE;
        final java.util.List<WatershedLake> lakes = new java.util.ArrayList<>();
        final int mrx = Math.floorDiv(startX + 8, WATERSHED_REGION_SIZE), mrz = Math.floorDiv(startZ + 8, WATERSHED_REGION_SIZE);
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                final WatershedRegionData data = getWatershedRegion(mrx + dx, mrz + dz, generator, chunk, randomState);
                for (WatershedLake lake : data.lakes) {
                    if (!laysLake(lake, WORLD_SEA_LEVEL) || lakes.contains(lake)) continue;
                    if (lake.maxX + lakeMargin <= startX || lake.minX - lakeMargin >= startX + 16
                            || lake.maxZ + lakeMargin <= startZ || lake.minZ - lakeMargin >= startZ + 16) continue;
                    lakes.add(lake);
                }
            }
        }
        final java.util.List<WatershedPath> rivers = new java.util.ArrayList<>();
        for (WatershedPath p : mountainPathsIn(startX, startZ, startX + 15, startZ + 15, RIVER_POND_REACH + 16.0,
                generator, randomState)) {
            if (carvedRiver(p, generator, randomState)) rivers.add(p);
        }
        final boolean lowland = com.AdamNew.dynamicwaters.river.RiverGraphEdge.anyRaised()
                && !MainRivers.riversAt(startX + 8.0, startZ + 8.0).isEmpty();
        if (lakes.isEmpty() && rivers.isEmpty() && !lowland) return;

        final net.minecraft.world.level.block.state.BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        for (int i = 0; i < 256; i++) {
            if (top[i] == Integer.MIN_VALUE) continue;
            final int x = startX + (i & 15), z = startZ + (i >> 4);
            int surface = Integer.MAX_VALUE;
            if (lowland) {
                final int w = lowlandWaterNear(x + 0.5, z + 0.5, LOWLAND_POND_REACH);
                if (w != Integer.MIN_VALUE && top[i] - w <= LOWLAND_POND_OVER) surface = w;
            }
            for (WatershedLake lake : lakes) {
                if (lake.waterY < surface && lake.near(x, z, LAKE_POND_REACH)) surface = lake.waterY;
            }
            double nearest = RIVER_POND_REACH;
            int riverY = Integer.MAX_VALUE;
            for (WatershedPath p : rivers) {
                final WatershedPath.RiverNodeData d = p.getClosestNodeData(x + 0.5, z + 0.5);
                final double edge = d.distance - d.width;
                if (edge <= nearest) {
                    nearest = edge;
                    riverY = d.y;
                }
            }
            surface = Math.max(Math.min(surface, riverY), WORLD_SEA_LEVEL - 1);
            if (surface >= top[i]) continue;
            final java.util.BitSet guard = protectedBlocks[i];
            for (int y = Math.max(surface, ownWater[i]) + 1; y <= Math.min(top[i], surface + POND_HEIGHT); y++) {
                if (guard != null && y >= minH && guard.get(y - minH)) continue;
                if (chunk.getBlockState(pos.set(x, y, z)).is(net.minecraft.world.level.block.Blocks.WATER)) {
                    chunk.setBlockState(pos, air, false);
                }
            }
        }
    }

    public static boolean isOceanBiomeAt(net.minecraft.world.level.chunk.ChunkGenerator generator, int x, int z,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (generator == null || randomState == null)
            return false;
        try {
            net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biomeHolder = com.AdamNew.dynamicwaters.terrain.PointMemo
                    .seaBiome(generator, x >> 2, HydrologyManager.getSeaLevel() >> 2, z >> 2, randomState);
            return isOceanBiome(biomeHolder);
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isOceanAt(LevelReader level, net.minecraft.core.BlockPos pos) {
        if (level == null)
            return false;

        if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
            return false;
        }

        try {
            return isOceanBiome(level.getBiome(pos));
        } catch (Exception e) {
            return false;
        }
    }

    private static long WORLD_SEED = 0;
    private static volatile int WORLD_SEA_LEVEL = 63;

    public static void setLowlandCut(com.AdamNew.dynamicwaters.terrain.LowlandCut.Settings cut) {
        if (com.AdamNew.dynamicwaters.terrain.LowlandCut.configure(cut)) {
            MainRivers.clearCaches();
            clearCaches();
        }
    }

    public static boolean valleyLowland() {
        return com.AdamNew.dynamicwaters.terrain.LowlandCut.anyValley();
    }

    private static volatile WorldShape.Scale RIVER_SCALE = WorldShape.Scale.DEFAULT;

    public static void setRiverScale(WorldShape.Scale scale) {
        if (!RIVER_SCALE.equals(scale)) {
            RIVER_SCALE = scale;
            MainRivers.clearCaches();
            clearCaches();
        }
    }

    public static void setLowlandLength(Config.LowlandRiverLength length) {
        if (com.AdamNew.dynamicwaters.river.RiverNetworkBuilder.setLength(length)) {
            MainRivers.clearCaches();
            clearCaches();
        }
    }

    public static void setLowlandStyle(Config.LowlandRiverStyle style) {
        if (com.AdamNew.dynamicwaters.river.RiverNetworkBuilder.setStyle(style)) {
            MainRivers.clearCaches();
            clearCaches();
        }
    }

    public static void setLowlandClimb(Config.LowlandRiverClimb climb) {
        if (com.AdamNew.dynamicwaters.river.RiverNetworkBuilder.setClimb(climb)) {
            MainRivers.clearCaches();
            clearCaches();
        }
    }

    public static void setBraids(Config.RiverBraids often) {
        if (com.AdamNew.dynamicwaters.river.RiverNetworkBuilder.setBraids(often)) {
            MainRivers.clearCaches();
            clearCaches();
        }
    }

    public static void setLongRivers(Config.LongRivers often) {
        if (com.AdamNew.dynamicwaters.river.RiverNetworkBuilder.setLongRivers(often)) {
            MainRivers.clearCaches();
            clearCaches();
        }
    }

    public static void setLongShapes(Config.LongRiverShapes shapes) {
        if (com.AdamNew.dynamicwaters.river.RiverNetworkBuilder.setLongShapes(shapes)) {
            MainRivers.clearCaches();
            clearCaches();
        }
    }

    public static void setLowlandLevels(Config.LowlandRiverLevels levels, int gorges, int rapids) {
        if (com.AdamNew.dynamicwaters.river.RiverNetworkBuilder.setLevels(levels, gorges, rapids)) {
            MainRivers.clearCaches();
            clearCaches();
        }
    }

    private static volatile boolean headLakes = false;

    public static void setHeadLakes(boolean lakes) {
        if (headLakes != lakes) {
            headLakes = lakes;
            clearCaches();
        }
    }

    public static boolean headLakes() {
        return headLakes;
    }

    public static WorldShape.Scale riverScale() {
        return RIVER_SCALE;
    }

    private static final int[][] LAB_CARVE_AT = labRects(System.getProperty("dynamicwaters.labCarveAt"));

    private static int[][] labRects(String s) {
        if (s == null) return null;
        final String[] rects = s.split(";");
        final int[][] out = new int[rects.length][];
        for (int i = 0; i < rects.length; i++) {
            final String[] p = rects[i].split(",");
            out[i] = new int[] {Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()),
                    Integer.parseInt(p[3].trim())};
        }
        return out;
    }

    private static final String LAB_CARVE_TO = System.getProperty("dynamicwaters.labCarveTo");

    public static boolean labCarveHere(int x, int z) {
        if (LAB_CARVE_AT == null || LAB_CARVE_TO != null) return false;
        for (int[] r : LAB_CARVE_AT) {
            if (x >= r[0] && z >= r[1] && x <= r[2] && z <= r[3]) return true;
        }
        return false;
    }

    private static void labPass(double x, double z, com.AdamNew.dynamicwaters.river.RiverGraphEdge path, int run, int rl,
            double distance, double valleyShare, double gorge, int slopeY, int originalY) {
        if (!labCarveHere(Mth.floor(x), Mth.floor(z))) return;
        com.mojang.logging.LogUtils.getLogger().info("Dynamic Waters lab: pass {} {} edge {},{} run {} rl {} d {} valley {} gorge {} slope {} orig {}",
                Mth.floor(x), Mth.floor(z), Math.round(path.source().x()), Math.round(path.source().y()), run, rl,
                Math.round(distance * 10) / 10.0, valleyShare, gorge, slopeY, originalY);
    }

    public static void labCarveColumns(net.minecraft.server.level.ServerLevel level) {
        if (LAB_CARVE_AT == null) return;
        final net.minecraft.world.level.chunk.ChunkGenerator gen = level.getChunkSource().getGenerator();
        final net.minecraft.world.level.levelgen.RandomState rs = level.getChunkSource().randomState();
        if (LAB_CARVE_TO != null) {
            final int every = Integer.getInteger("dynamicwaters.labCarveEvery", 1);
            final String all = java.util.Arrays.stream(LAB_CARVE_AT).parallel().map(r -> {
                final StringBuilder sb = new StringBuilder();
                for (int z = r[1]; z <= r[3]; z += every) {
                    for (int x = r[0]; x <= r[2]; x += every) {
                        final int ground = CoarseHeightField.surfaceAt(x, z, gen, rs) - 1;
                        final RiverCarving c = calculateRiverCarving(x, z, ground, level.getSeaLevel(), gen, level, rs);
                        sb.append(x).append(' ').append(z).append(" orig ").append(ground).append(" targetY=").append(c.targetY)
                                .append(" waterLevel=").append(c.waterLevel).append(c.fallFace ? " fallFace=true\n" : "\n");
                    }
                }
                return sb.toString();
            }).collect(java.util.stream.Collectors.joining());
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of(LAB_CARVE_TO), all);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return;
        }
        for (int[] r : LAB_CARVE_AT) {
            for (int z = r[1]; z <= r[3]; z++) {
                for (int x = r[0]; x <= r[2]; x++) {
                    final int ground = CoarseHeightField.surfaceAt(x, z, gen, rs) - 1;
                    labCarveDump(x, z, ground, calculateRiverCarving(x, z, ground, level.getSeaLevel(), gen, level, rs),
                            gen, level, rs);
                }
            }
        }
    }

    public static void labCarveDump(int x, int z, int originalY, RiverCarving c,
            net.minecraft.world.level.chunk.ChunkGenerator generator, net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (!labCarveHere(x, z)) return;
        final StringBuilder sb = new StringBuilder("Dynamic Waters lab: carve ").append(x).append(' ').append(z)
                .append(" orig ").append(originalY);
        for (java.lang.reflect.Field f : RiverCarving.class.getFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            try {
                final Object v = f.get(c);
                if (v instanceof Boolean b && !b) continue;
                sb.append(' ').append(f.getName()).append('=').append(v);
            } catch (IllegalAccessException ignored) {
            }
        }
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge e : MainRivers.riversAt(x, z)) {
            final double[] on = new double[2];
            final double d = Math.sqrt(e.fractal().nearestPoint(x, z, on));
            if (d > 200.0) continue;
            final double[] s = new double[2];
            final double rg = generator != null && randomState != null ? coarseGroundAt(on[0], on[1], generator, randomState) : 0.0;
            if (generator != null && randomState != null) {
                cutSharesAt(e, x, z, on[0], on[1], rg, generator, randomState, s);
            }
            sb.append(" | edge ").append(Math.round(e.source().x())).append(',').append(Math.round(e.source().y()))
                    .append("->").append(Math.round(e.drain().x())).append(',').append(Math.round(e.drain().y()))
                    .append(" w ").append(e.width).append(" src ").append(e.sourceEdge()).append(" delta ").append(e.delta())
                    .append(" d ").append(Math.round(d * 10) / 10.0).append(" on ").append(Math.round(on[0])).append(',')
                    .append(Math.round(on[1])).append(" r ").append(Math.round(waterRadiusAt(e, x, z) * 10) / 10.0)
                    .append(" ground ").append(Math.round(rg)).append(" valley ").append(Math.round(s[0] * 100) / 100.0)
                    .append(" tunnel ").append(Math.round(s[1] * 100) / 100.0);
            if (riverSplits(e)) {
                sb.append(" split ").append(Math.round(riverSplitDepth(e, x, z, waterRadiusAt(e, x, z)) * 10) / 10.0);
            }
            if (e.levelled()) {
                final double[] at = new double[3];
                for (int run = 0; run < e.runs(); run++) {
                    final double rd = Math.sqrt(e.nearestInRun(run, x, z, at));
                    sb.append(" run ").append(run).append(" raise ").append(e.runRaise(run)).append(" d ")
                            .append(Math.round(rd * 10) / 10.0).append(" along ").append(Math.round(at[2] * 10) / 10.0)
                            .append(" stepGorge ").append(Math.round(stepGorgeAt(e, e.runRaise(run), x, z, rd) * 100) / 100.0);
                }
            }
            final com.AdamNew.dynamicwaters.river.RiverGraphEdge hd = e.headEdge();
            if (hd != null) {
                final HeadFeed f = headFeed(hd, generator, level, randomState);
                sb.append(" head ").append(Math.round(hd.source().x())).append(',').append(Math.round(hd.source().y()))
                        .append(" headRaise ").append(hd.headRaise()).append(" fed ").append(f != NO_FEED);
                if (f != NO_FEED) {
                    sb.append(" fedFrom ").append(Math.round((f.distToSource() - f.width()) * 10) / 10.0);
                }
            }
        }
        final WatershedContext m = evaluateWatershedContext(x, z, generator, level, randomState, true);
        if (m.bestPath != null) {
            sb.append(" | mtn mouth ").append(Math.round(m.bestPath.segmentsX[0])).append(',')
                    .append(Math.round(m.bestPath.segmentsZ[0])).append(" y ").append(m.bestPath.segmentsY[0])
                    .append(" d ").append(Math.round(m.distance * 10) / 10.0).append(" w ").append(Math.round(m.width * 10) / 10.0)
                    .append(" hitMain ").append(m.bestPath.hitMainRiver).append(" node ").append(m.bestNodeIndex)
                    .append(" y ").append(m.bestY);
            final int src = m.bestPath.validNodeCount - 1;
            if (src >= 0) {
                sb.append(" source ").append(Math.round(m.bestPath.segmentsX[src])).append(',')
                        .append(Math.round(m.bestPath.segmentsZ[src])).append(':').append(m.bestPath.segmentsY[src])
                        .append(" of ").append(m.bestPath.validNodeCount);
            }
            sb.append(" nodes");
            for (int i = 0; i < m.bestPath.validNodeCount; i++) {
                sb.append(' ').append(Math.round(m.bestPath.segmentsX[i])).append(',').append(Math.round(m.bestPath.segmentsZ[i]))
                        .append(':').append(m.bestPath.segmentsY[i]).append('/').append(m.bestPath.segmentsTerrainY[i])
                        .append(" w").append(Math.round(m.bestPath.segmentWidths[i] * 100) / 100.0)
                        .append(" g").append(m.bestPath.gorgeFallAt(i)).append('f').append(m.bestPath.gorgeFaceAt(i));
            }
        }

        {
            final int homeRx = Math.floorDiv(x, WATERSHED_REGION_SIZE), homeRz = Math.floorDiv(z, WATERSHED_REGION_SIZE);
            for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
                for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                    final WatershedRegionData rd = getWatershedRegion(homeRx + dx, homeRz + dz, generator, level, randomState);
                    for (WatershedPath p : rd.grid.getPathsNear(x, z, homeRx + dx, homeRz + dz)) {
                        final WatershedPath.RiverNodeData d = p.getClosestNodeData(x, z);
                        if (d.distance > 30.0) continue;
                        sb.append(" | path ").append(Math.round(p.segmentsX[0])).append(',').append(Math.round(p.segmentsZ[0]))
                                .append(" n").append(d.nodeIndex).append('/').append(p.validNodeCount).append(" y ").append(d.y)
                                .append(" d ").append(Math.round(d.distance * 10) / 10.0).append(" w ")
                                .append(Math.round(channelFullWidth(d, x, z) * 10) / 10.0).append(" (raw ").append(d.width)
                                .append(" form ").append(d.widthForm).append(')').append(d.beyondEnd ? " END" : "");
                        final int face = p.gorgeFaceAt(d.nodeIndex);
                        if (face >= 0 && p.gorgeFallAt(d.nodeIndex) > 0) {
                            sb.append(" gorge face ").append(face).append(" ramp ").append(p.gorgeRampAt(face, x, z,
                                    d.distance, d.distance - channelFullWidth(d, x, z), originalY));
                        }
                    }
                }
            }
        }
        final WatershedLake lake = findLake(x, z, generator, level, randomState, true);
        if (lake != null) sb.append(" | lake y ").append(lake.waterY).append(" inside ").append(lake.inside(x, z));
        final WatershedLake beside = lake != null ? lake : lakeBeside(x, z, originalY, generator, level, randomState, true);
        if (beside != null && originalY < beside.waterY) {
            sb.append(" | hollow ").append(LakeHollows.kind(beside, x, z, originalY, LAKE_SHORE_LIP, generator, randomState))
                    .append(" lays ").append(laysLake(beside, getSeaLevel())).append(" near ").append(beside.near(x, z, LakeHollows.LAKE_HOLLOW_REACH));
        }
        com.mojang.logging.LogUtils.getLogger().info(sb.toString());
    }

    public static void labClientFlow(net.minecraft.world.entity.Entity player) {
        final double x = player.getX(), z = player.getZ();
        final int y = Mth.floor(player.getY());
        final net.minecraft.world.phys.Vec3 flow = getRiverFlow(x, y, z, player.level());
        final com.AdamNew.dynamicwaters.river.RiverContext near = MainRivers.findNearest(x, z, null, dummyAccessor, null);
        com.mojang.logging.LogUtils.getLogger().info("[labClientFlow] {} {} {} water {} flow {} {} lowland {} regions {}/{} sea {} seed {}",
                Mth.floor(x), y, Mth.floor(z), player.isInWater(), String.format("%.3f", flow.x), String.format("%.3f", flow.z),
                near == null ? "none" : String.format("%.1f", Math.sqrt(near.distSq())), MainRivers.builtRegionCount(),
                WATERSHED_REGION_CACHE.size(), WORLD_SEA_LEVEL, WORLD_SEED);

        final String quit = System.getProperty("dynamicwaters.labClientQuitFile");
        if (quit != null && java.nio.file.Files.exists(java.nio.file.Path.of(quit))) {
            com.AdamNew.dynamicwaters.client.LabClientQuit.quit();
        }
    }

    public static long worldSeed() {
        return WORLD_SEED;
    }

    public static void setSeed(long seed) {
        if (WORLD_SEED != seed || RIVER_BED_NOISE == null) {
            WORLD_SEED = seed;
            MainRivers.setSeed(seed);
            clearCaches();
            RIVER_BED_NOISE = new net.minecraft.world.level.levelgen.synth.SimplexNoise(
                    new net.minecraft.world.level.levelgen.XoroshiroRandomSource(seed ^ 12345L));
            PILLAR_NOISE = new net.minecraft.world.level.levelgen.synth.SimplexNoise(
                    new net.minecraft.world.level.levelgen.XoroshiroRandomSource(seed ^ 67890L));
            SPELEOTHEM_NOISE = new net.minecraft.world.level.levelgen.synth.SimplexNoise(
                    new net.minecraft.world.level.levelgen.XoroshiroRandomSource(seed ^ 54321L));
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<Long, int[]> PRE_CARVE_HEIGHTS = new java.util.concurrent.ConcurrentHashMap<>();

    public static void rememberPreCarveHeights(long chunkKey, int[] heights) {
        if (PRE_CARVE_HEIGHTS.size() > 4096) PRE_CARVE_HEIGHTS.clear();
        PRE_CARVE_HEIGHTS.put(chunkKey, heights);
    }

    public static int[] takePreCarveHeights(long chunkKey) {
        return PRE_CARVE_HEIGHTS.remove(chunkKey);
    }

    private static final java.util.concurrent.ConcurrentHashMap<Long, int[]> NOISE_GROUND = new java.util.concurrent.ConcurrentHashMap<>();

    private static final class ChunkGround {
        int chunkX, chunkZ, epoch;
        int[] ground;
    }

    private static final ThreadLocal<ChunkGround> CHUNK_GROUND = ThreadLocal.withInitial(ChunkGround::new);

    private static volatile int groundEpoch;

    public static void rememberNoiseGround(long chunkKey, int[] ground) {
        if (ground == null) return;
        if (NOISE_GROUND.size() > 4096) NOISE_GROUND.clear();
        NOISE_GROUND.put(chunkKey, ground);
    }

    public static void layingChunk(int chunkX, int chunkZ) {
        final ChunkGround g = CHUNK_GROUND.get();
        g.chunkX = chunkX;
        g.chunkZ = chunkZ;
        g.epoch = groundEpoch;
        g.ground = NOISE_GROUND.get(net.minecraft.world.level.ChunkPos.asLong(chunkX, chunkZ));
    }

    public static void laidChunk(int chunkX, int chunkZ, boolean done) {
        CHUNK_GROUND.get().ground = null;
        if (done) NOISE_GROUND.remove(net.minecraft.world.level.ChunkPos.asLong(chunkX, chunkZ));
    }

    private static int groundAt(int x, int z, net.minecraft.world.level.chunk.ChunkGenerator gen,
            net.minecraft.world.level.levelgen.RandomState rs) {
        final ChunkGround g = CHUNK_GROUND.get();
        if (g.ground != null && x >> 4 == g.chunkX && z >> 4 == g.chunkZ && g.epoch == groundEpoch) {
            final int kept = g.ground[(x & 15) + (z & 15) * 16];
            WatershedStats.groundKept.increment();
            if (LAB_GROUND_CHECK) {
                WatershedStats.groundChecked.increment();
                if (kept != CoarseHeightField.surfaceAt(x, z, gen, rs) - 1) WatershedStats.groundDiffering.increment();
            }
            return kept;
        }
        WatershedStats.groundScanned.increment();
        return CoarseHeightField.surfaceAt(x, z, gen, rs) - 1;
    }

    private static final boolean LAB_GROUND_CHECK = Boolean.getBoolean("dynamicwaters.labGroundCheck");

    private static final java.util.concurrent.ConcurrentHashMap<Long, RiverCarving[]> SURFACE_CARVINGS = new java.util.concurrent.ConcurrentHashMap<>();

    public static void rememberSurfaceCarvings(long chunkKey, RiverCarving[] carvings) {
        if (SURFACE_CARVINGS.size() > 4096) SURFACE_CARVINGS.clear();
        SURFACE_CARVINGS.put(chunkKey, carvings);
    }

    public static RiverCarving[] takeSurfaceCarvings(long chunkKey) {
        return SURFACE_CARVINGS.remove(chunkKey);
    }

    public static boolean groundCutAt(int x, int z) {
        final long key = net.minecraft.world.level.ChunkPos.asLong(x >> 4, z >> 4);
        final RiverCarving[] laid = SURFACE_CARVINGS.get(key);
        final int[] before = PRE_CARVE_HEIGHTS.get(key);
        if (laid == null || before == null) return false;
        final int i = (x & 15) + (z & 15) * 16;
        final RiverCarving carving = laid[i];
        return carving != null && carving.modifies && carving.targetY < before[i];
    }

    public static boolean sameCarving(RiverCarving a, RiverCarving b) {
        try {
            for (java.lang.reflect.Field f : RiverCarving.class.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                final Object was = f.get(a), is = f.get(b);
                if (was instanceof RiverCarving u && is instanceof RiverCarving v ? !sameCarving(u, v)
                        : !java.util.Objects.equals(was, is)) return false;
            }
            return true;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<Long, int[]> WATER_BANDS = new java.util.concurrent.ConcurrentHashMap<>();

    public static void rememberWaterBand(long chunkKey, int low, int high) {
        if (WATER_BANDS.size() > 4096) WATER_BANDS.clear();
        WATER_BANDS.put(chunkKey, new int[] {low, high});
    }

    public static int[] takeWaterBand(long chunkKey) {
        return WATER_BANDS.remove(chunkKey);
    }

    public static void clearCaches() {
        WATERSHED_REGION_CACHE.clear();
        HEAD_FEEDS.clear();
        PRE_CARVE_HEIGHTS.clear();
        SURFACE_CARVINGS.clear();
        groundEpoch++;
        NOISE_GROUND.clear();
        WATER_BANDS.clear();
        TILE_BUILDS.clear();
        FAILED_TILES.clear();
        BasinTile.clearSeamCache();
        CoarseHeightField.reset();
        com.AdamNew.dynamicwaters.terrain.LowlandCut.clearCaches();
        com.AdamNew.dynamicwaters.terrain.RiverChance.clearCaches();
        POOL_BODIES.clear();
        POOL_CLEAR.clear();
        REGION_GENERATION.incrementAndGet();
    }

    static int cachesCleared() {
        return groundEpoch;
    }

    static net.minecraft.world.level.levelgen.synth.SimplexNoise RIVER_BED_NOISE;
    private static net.minecraft.world.level.levelgen.synth.SimplexNoise PILLAR_NOISE;
    private static net.minecraft.world.level.levelgen.synth.SimplexNoise SPELEOTHEM_NOISE;

    public static void setSeaLevel(int seaLevel) {
        WORLD_SEA_LEVEL = seaLevel;
    }

    public static int getSeaLevel() {
        return WORLD_SEA_LEVEL;
    }

    public static long getRegionKey(int rx, int rz) {
        return ((long) rx & 0xFFFFFFFFL) | (((long) rz & 0xFFFFFFFFL) << 32);
    }

    public static long regionCacheKey(int rx, int rz) {
        return it.unimi.dsi.fastutil.HashCommon.mix(getRegionKey(rx, rz));
    }

    public static WatershedRegionData getWatershedRegion(int rx, int rz,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final long key = regionCacheKey(rx, rz);
        WatershedRegionData data = WATERSHED_REGION_CACHE.get(key);
        if (data != null) {
            data.lastUsed = WATERSHED_CLOCK.get();
            return data;
        }
        if (!com.AdamNew.dynamicwaters.Config.ENABLE_watersheds.get() || !terrainRivers) {
            data = new WatershedRegionData(java.util.Collections.emptyList(), java.util.Collections.emptyList(), rx, rz);
            putRegion(data);
            return data;
        }
        if (generator == null || randomState == null) {
            return new WatershedRegionData(java.util.Collections.emptyList(), java.util.Collections.emptyList(), rx, rz);
        }

        final WatershedRegionData stored = com.AdamNew.dynamicwaters.async.MountainRiverScheduler.stored(rx, rz);
        if (stored != null) {
            com.AdamNew.dynamicwaters.terrain.WatershedStats.regionsFromDisk.increment();
            putRegion(stored);
            return stored;
        }
        ensureTileBuilt(BasinTile.tileCoord(rx), BasinTile.tileCoord(rz), generator, randomState);
        data = WATERSHED_REGION_CACHE.get(key);
        if (data == null) {
            return new WatershedRegionData(java.util.Collections.emptyList(), java.util.Collections.emptyList(), rx, rz);
        }
        data.lastUsed = WATERSHED_CLOCK.get();
        return data;
    }

    public static java.util.List<WatershedPath> getMountainRegionPaths(int rx, int rz,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        return getWatershedRegion(rx, rz, generator, level, randomState).allPaths;
    }

    public static void putRegion(WatershedRegionData data) {
        data.lastUsed = WATERSHED_CLOCK.incrementAndGet();
        WATERSHED_REGION_CACHE.put(regionCacheKey(data.rx, data.rz), data);
        REGION_GENERATION.incrementAndGet();
        if (WATERSHED_REGION_CACHE.size() > WATERSHED_CACHE_LIMIT) {
            evictLeastRecentlyUsed();
        }
    }

    private static void evictLeastRecentlyUsed() {
        synchronized (EVICTION_LOCK) {
            if (WATERSHED_REGION_CACHE.size() <= WATERSHED_CACHE_LIMIT) return;
            long[] stamps = new long[WATERSHED_REGION_CACHE.size()];
            int n = 0;
            for (WatershedRegionData d : WATERSHED_REGION_CACHE.values()) {
                if (n == stamps.length) break;
                stamps[n++] = d.lastUsed;
            }
            java.util.Arrays.sort(stamps, 0, n);
            final long cutoff = stamps[n / 4];
            WATERSHED_REGION_CACHE.values().removeIf(d -> d.lastUsed <= cutoff);
            REGION_GENERATION.incrementAndGet();
        }
    }

    private static void ensureTileBuilt(int tx, int tz,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final long tileKey = BasinTile.tileKey(tx, tz);
        if (FAILED_TILES.contains(tileKey)) return;
        final java.util.concurrent.CompletableFuture<Void> mine = new java.util.concurrent.CompletableFuture<>();
        final java.util.concurrent.CompletableFuture<Void> existing = TILE_BUILDS.putIfAbsent(tileKey, mine);
        if (existing != null) {
            WatershedStats.tileWaits.increment();
            existing.join();
            return;
        }
        try {
            final BasinTile tile = BasinTile.build(tx, tz, generator, randomState, WORLD_SEED, WORLD_SEA_LEVEL,
                    valleyStreams(BasinTile.channelThreshold(com.AdamNew.dynamicwaters.Config.MOUNTAIN_RIVER_DENSITY.get())),
                    com.AdamNew.dynamicwaters.Config.ENABLE_MOUNTAIN_LAKES.get());
            for (java.util.Map.Entry<Long, java.util.List<WatershedPath>> e : tile.pathsByRegion.entrySet()) {
                final long key = e.getKey();
                final int rx = (int) key;
                final int rz = (int) (key >> 32);
                final WatershedRegionData data = new WatershedRegionData(e.getValue(), tile.lakesByRegion.get(key), rx, rz);
                putRegion(data);
                com.AdamNew.dynamicwaters.async.MountainRiverScheduler.rememberIfBuilt(rx, rz, data);
            }
        } catch (Throwable t) {
            if (FAILED_TILES.add(tileKey)) {
                com.mojang.logging.LogUtils.getLogger().error("[Dynamic Waters] Basin tile {},{} (blocks {}..{}, {}..{}) failed to build;"
                        + " its mountain rivers are left out until the world is opened again. Please report this with the trace below.",
                        tx, tz, tx * BasinTile.TILE_SIZE, (tx + 1) * BasinTile.TILE_SIZE - 1,
                        tz * BasinTile.TILE_SIZE, (tz + 1) * BasinTile.TILE_SIZE - 1, t);
            }
        } finally {
            mine.complete(null);
            TILE_BUILDS.remove(tileKey, mine);
        }
    }

    private static final double FAR_PLAN_ON = BasinTile.TILE_SIZE * 0.5;

    static void planForFarLand(int minX, int minZ, int size, double x, double z,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (!com.AdamNew.dynamicwaters.Config.ENABLE_watersheds.get() || !terrainRivers) return;
        final int near = WATERSHED_REGION_SIZE * WATERSHED_SCAN_RADIUS;
        final int tx0 = Math.floorDiv(minX - near, BasinTile.TILE_SIZE), tx1 = Math.floorDiv(minX + size + near, BasinTile.TILE_SIZE);
        final int tz0 = Math.floorDiv(minZ - near, BasinTile.TILE_SIZE), tz1 = Math.floorDiv(minZ + size + near, BasinTile.TILE_SIZE);
        final double reach = Math.hypot(minX + size * 0.5 - x, minZ + size * 0.5 - z) + FAR_PLAN_ON;
        for (;;) {
            boolean taken = false;
            for (int tz = tz0; tz <= tz1; tz++) {
                for (int tx = tx0; tx <= tx1; tx++) {
                    if (tilePlanned(tx, tz)) continue;
                    if (TILE_BUILDS.containsKey(BasinTile.tileKey(tx, tz))) taken = true;
                    else planTile(tx, tz, generator, level, randomState);
                }
            }
            if (!taken) return;
            int nextX = 0, nextZ = 0;
            double nearest = reach;
            for (int tz = tz0 - 2; tz <= tz1 + 2; tz++) {
                for (int tx = tx0 - 2; tx <= tx1 + 2; tx++) {
                    final double off = Math.hypot((tx + 0.5) * BasinTile.TILE_SIZE - x, (tz + 0.5) * BasinTile.TILE_SIZE - z);
                    if (off >= nearest || tilePlanned(tx, tz) || TILE_BUILDS.containsKey(BasinTile.tileKey(tx, tz))) continue;
                    nearest = off;
                    nextX = tx;
                    nextZ = tz;
                }
            }
            if (nearest >= reach) return;
            planTile(nextX, nextZ, generator, level, randomState);
        }
    }

    private static boolean tilePlanned(int tx, int tz) {
        return FAILED_TILES.contains(BasinTile.tileKey(tx, tz)) || WATERSHED_REGION_CACHE.containsKey(
                regionCacheKey(tx * BasinTile.REGIONS_PER_SIDE, tz * BasinTile.REGIONS_PER_SIDE));
    }

    private static void planTile(int tx, int tz, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level, net.minecraft.world.level.levelgen.RandomState randomState) {
        getWatershedRegion(tx * BasinTile.REGIONS_PER_SIDE, tz * BasinTile.REGIONS_PER_SIDE, generator, level, randomState);
    }

    private static final java.util.Set<Long> FAILED_TILES = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static void labBuildTiles(String spec, net.minecraft.server.level.ServerLevel level) {
        final String[] p = spec.split(",");
        final int tx0 = Integer.parseInt(p[0].trim()), tz0 = Integer.parseInt(p[1].trim());
        final int tx1 = Integer.parseInt(p[2].trim()), tz1 = Integer.parseInt(p[3].trim());
        final net.minecraft.world.level.chunk.ChunkGenerator generator = level.getChunkSource().getGenerator();
        final net.minecraft.world.level.levelgen.RandomState randomState = level.getChunkSource().randomState();
        setSeed(level.getSeed());
        setSeaLevel(level.getSeaLevel());
        if (getGlobalGenerator() == null) setGlobalGenerator(generator, randomState);
        final Thread t = new Thread(() -> {
            final long t0 = System.nanoTime();
            final java.util.List<java.util.concurrent.Future<?>> jobs = new java.util.ArrayList<>();
            for (int tz = tz0; tz <= tz1; tz++) {
                for (int tx = tx0; tx <= tx1; tx++) {
                    final int x = tx, z = tz;
                    jobs.add(PREFETCH_POOL.submit(() -> ensureTileBuilt(x, z, generator, randomState)));
                }
            }
            for (java.util.concurrent.Future<?> f : jobs) {
                try {
                    f.get();
                } catch (Exception e) {
                    com.mojang.logging.LogUtils.getLogger().error("[Dynamic Waters] lab tile failed", e);
                }
            }

            if (System.getProperty("dynamicwaters.labDumpRavines") != null) {
                final int per = BasinTile.TILE_SIZE / WATERSHED_REGION_SIZE;
                for (int rz = tz0 * per; rz < (tz1 + 1) * per; rz++) {
                    for (int rx = tx0 * per; rx < (tx1 + 1) * per; rx++) {
                        warmRavines(getWatershedRegion(rx, rz, generator, level, randomState), generator, level, randomState);
                    }
                }
            }

            final String dump = System.getProperty("dynamicwaters.labDumpDryness");
            if (dump != null) {
                final StringBuilder sb = new StringBuilder();
                final int x0 = tx0 * BasinTile.TILE_SIZE, z0 = tz0 * BasinTile.TILE_SIZE;
                final int x1 = (tx1 + 1) * BasinTile.TILE_SIZE, z1 = (tz1 + 1) * BasinTile.TILE_SIZE;
                sb.append(x0).append(' ').append(z0).append(' ').append(32).append(' ')
                        .append((x1 - x0) / 32).append(' ').append((z1 - z0) / 32).append('\n');
                for (int z = z0; z < z1; z += 32) {
                    for (int x = x0; x < x1; x += 32) {
                        sb.append((int) Math.round(9.0 * BasinTile.labDryness(randomState, level.getSeed(), level.getSeaLevel(), x, z)));
                    }
                    sb.append('\n');
                }
                try {
                    java.nio.file.Files.writeString(java.nio.file.Path.of(dump), sb);
                } catch (java.io.IOException e) {
                    com.mojang.logging.LogUtils.getLogger().error("[Dynamic Waters] lab dryness dump failed", e);
                }
            }
            com.mojang.logging.LogUtils.getLogger().info("[Dynamic Waters] lab tiles built: {} in {} ms",
                    jobs.size(), (System.nanoTime() - t0) / 1_000_000L);        }, "DynamicWaters-LabTiles");
        t.setDaemon(true);
        t.start();
    }

    public static java.util.List<WatershedPath> getMountainRegionPathsIfCached(int rx, int rz) {
        WatershedRegionData data = WATERSHED_REGION_CACHE.get(regionCacheKey(rx, rz));
        return data != null ? data.allPaths : java.util.Collections.emptyList();
    }

    private static final java.util.concurrent.ExecutorService PREFETCH_POOL = java.util.concurrent.Executors
            .newFixedThreadPool(4, new java.util.concurrent.ThreadFactory() {
                private final java.util.concurrent.atomic.AtomicInteger count = new java.util.concurrent.atomic.AtomicInteger();

                @Override
                public Thread newThread(Runnable r) {
                    final Thread t = new Thread(r, "DynamicWaters-WatershedPrefetch-" + count.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                }
            });

    private static volatile java.util.concurrent.ConcurrentHashMap.KeySetView<Long, Boolean> inFlightTilePrefetch = java.util.concurrent.ConcurrentHashMap
            .newKeySet();

    public static void prefetchWatershedsAround(int blockX, int blockZ,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (RIVER_BED_NOISE == null) return;
        if (!com.AdamNew.dynamicwaters.Config.ENABLE_watersheds.get() || generator == null || randomState == null)
            return;

        final int homeRx = Math.floorDiv(blockX, WATERSHED_REGION_SIZE);
        final int homeRz = Math.floorDiv(blockZ, WATERSHED_REGION_SIZE);

        for (int drx = -WATERSHED_SCAN_RADIUS; drx <= WATERSHED_SCAN_RADIUS; drx++) {
            for (int drz = -WATERSHED_SCAN_RADIUS; drz <= WATERSHED_SCAN_RADIUS; drz++) {
                prefetchWatershedRegion(homeRx + drx, homeRz + drz, generator, randomState);
            }
        }
    }

    public static void prefetchWatershedRegion(int rx, int rz, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (RIVER_BED_NOISE == null) return;
        if (!com.AdamNew.dynamicwaters.Config.ENABLE_watersheds.get() || !terrainRivers || generator == null
                || randomState == null) return;
        if (WATERSHED_REGION_CACHE.get(regionCacheKey(rx, rz)) != null) return;
        final int tx = BasinTile.tileCoord(rx), tz = BasinTile.tileCoord(rz);
        final long tileKey = BasinTile.tileKey(tx, tz);
        if (TILE_BUILDS.containsKey(tileKey) || FAILED_TILES.contains(tileKey)) return;
        if (!inFlightTilePrefetch.add(tileKey)) return;

        PREFETCH_POOL.submit(() -> {
            try {
                if (!tileFromDisk(tx, tz)) ensureTileBuilt(tx, tz, generator, randomState);
            } catch (Throwable e) {
                com.mojang.logging.LogUtils.getLogger().error("[Dynamic Waters] Basin tile prefetch failed", e);
            } finally {
                inFlightTilePrefetch.remove(tileKey);
            }
        });
    }

    public static boolean mountainMayShape(int x, int z) {
        final WatershedContext ctx = evaluateWatershedContext(x, z, null, null, null, true);
        if (ctx.bestPath != null && ctx.distance <= ctx.width + WatershedPath.MAX_INFLUENCE) return true;
        final int mrx = Math.floorDiv(x, WATERSHED_REGION_SIZE), mrz = Math.floorDiv(z, WATERSHED_REGION_SIZE);
        final double reach = WatershedPath.MAX_INFLUENCE;
        for (int drx = -WATERSHED_SCAN_RADIUS; drx <= WATERSHED_SCAN_RADIUS; drx++) {
            for (int drz = -WATERSHED_SCAN_RADIUS; drz <= WATERSHED_SCAN_RADIUS; drz++) {
                final WatershedRegionData data = WATERSHED_REGION_CACHE.get(regionCacheKey(mrx + drx, mrz + drz));
                if (data == null) continue;
                for (WatershedLake lake : data.lakes) {
                    if (x >= lake.minX - reach && x <= lake.maxX + reach && z >= lake.minZ - reach && z <= lake.maxZ + reach) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean tileFromDisk(int tx, int tz) {
        final int per = BasinTile.TILE_SIZE / WATERSHED_REGION_SIZE;
        final java.util.List<WatershedRegionData> read = new java.util.ArrayList<>();
        for (int rz = tz * per; rz < (tz + 1) * per; rz++) {
            for (int rx = tx * per; rx < (tx + 1) * per; rx++) {
                if (WATERSHED_REGION_CACHE.get(regionCacheKey(rx, rz)) != null) continue;
                final WatershedRegionData stored = com.AdamNew.dynamicwaters.async.MountainRiverScheduler.stored(rx, rz);
                if (stored == null) return false;
                read.add(stored);
            }
        }
        for (WatershedRegionData data : read) putRegion(data);
        com.AdamNew.dynamicwaters.terrain.WatershedStats.regionsFromDisk.add(read.size());
        return true;
    }

    public static int getCachedBaseHeight(net.minecraft.world.level.chunk.ChunkGenerator generator, int x, int z,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (generator == null || randomState == null)
            return WORLD_SEA_LEVEL;
        return CoarseHeightField.sample(x >> CoarseHeightField.CELL_SHIFT, z >> CoarseHeightField.CELL_SHIFT, generator, randomState);
    }

    public static class WatershedContext {
        public double distance;
        public double width;
        public WatershedPath bestPath;
        public int bestY;
        public int bestNodeIndex;
        public net.minecraft.world.phys.Vec3 flowDir;
    }

    private static final ThreadLocal<WatershedContext> MOUNTAIN_RIVER_CONTEXT = ThreadLocal
            .withInitial(WatershedContext::new);

    private static final double PAST_MOUTH_YIELD = 4.0;

    public static WatershedContext evaluateWatershedContext(double x, double z,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, boolean useCacheOnly) {
        WatershedContext ctx = MOUNTAIN_RIVER_CONTEXT.get();
        ctx.distance = Double.MAX_VALUE;
        ctx.width = 3.0;
        ctx.bestPath = null;
        ctx.bestY = 0;
        ctx.bestNodeIndex = -1;
        ctx.flowDir = net.minecraft.world.phys.Vec3.ZERO;

        final int bx = Mth.floor(x), bz = Mth.floor(z);
        final int mrx = Math.floorDiv(bx, WATERSHED_REGION_SIZE);
        final int mrz = Math.floorDiv(bz, WATERSHED_REGION_SIZE);
        double bestRank = Double.MAX_VALUE;

        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                final int nrx = mrx + dx;
                final int nrz = mrz + dz;

                WatershedRegionData data;
                if (useCacheOnly) {
                    data = WATERSHED_REGION_CACHE.get(regionCacheKey(nrx, nrz));
                } else {
                    data = getWatershedRegion(nrx, nrz, generator, level, randomState);
                }
                if (data != null) {
                    for (WatershedPath mPath : data.grid.getPathsNear(bx, bz, nrx, nrz)) {
                        if (bestRank < Double.MAX_VALUE && mPath.nodeBoxDistSq(x, z) >= bestRank * bestRank) continue;
                        WatershedPath.RiverNodeData ndata = mPath.getClosestNodeData(x, z);

                        final boolean pastMouth = ndata.beyondEnd && ndata.nodeIndex == 0
                                && (x - ndata.x) * ndata.flowDir.x + (z - ndata.z) * ndata.flowDir.z > 0.0;
                        final double rank = ndata.distance + (pastMouth ? PAST_MOUTH_YIELD : 0.0);
                        if (rank < bestRank) {
                            bestRank = rank;
                            ctx.distance = ndata.distance;
                            ctx.bestPath = mPath;
                            ctx.width = ndata.width;
                            ctx.bestY = ndata.y;
                            ctx.bestNodeIndex = ndata.nodeIndex;
                            ctx.flowDir = ndata.flowDir;
                        }
                    }
                }
            }
        }
        return ctx;
    }

    private static final class ChunkProtection {
        int chunkX = Integer.MIN_VALUE, chunkZ = Integer.MIN_VALUE;
        long generation = -1;
        final boolean[] known = new boolean[256];

        final int[] bands = new int[256 * 6];
    }

    private static final ThreadLocal<ChunkProtection> CHUNK_PROTECTION = ThreadLocal.withInitial(ChunkProtection::new);

    public static boolean isRiverOrWallBlock(double x, int y, double z) {
        final int bx = Mth.floor(x), bz = Mth.floor(z);
        final ChunkProtection chunk = CHUNK_PROTECTION.get();
        final long generation = REGION_GENERATION.get();
        if (chunk.chunkX != bx >> 4 || chunk.chunkZ != bz >> 4 || chunk.generation != generation) {
            chunk.chunkX = bx >> 4;
            chunk.chunkZ = bz >> 4;
            chunk.generation = generation;
            java.util.Arrays.fill(chunk.known, false);
        }
        final int i = (bx & 15) | (bz & 15) << 4;
        final int[] b = chunk.bands;
        final int o = i * 6;
        if (!chunk.known[i]) {
            chunk.known[i] = true;
            final ColumnProtection cp = new ColumnProtection();
            protectedBands(x, z, cp);
            b[o] = cp.mountainLo;
            b[o + 1] = cp.mountainHi;
            b[o + 2] = cp.mainLo;
            b[o + 3] = cp.mainHi;
            b[o + 4] = cp.lakeLo;
            b[o + 5] = cp.lakeHi;
        }
        return (y >= b[o] && y <= b[o + 1]) || (y >= b[o + 2] && y <= b[o + 3]) || (y >= b[o + 4] && y <= b[o + 5]);
    }

    private static final class ColumnProtection {
        int mountainLo = 1, mountainHi = 0;
        int mainLo = 1, mainHi = 0;
        int lakeLo = 1, lakeHi = 0;
    }

    private static final int KEPT_NODES = 8;

    private static void protectedBands(double x, double z, ColumnProtection cp) {
        {
            final double rough = RiverRock.edgeRough(x, z);

            WatershedContext mCtx = evaluateWatershedContext(x, z, null, null, null, true);
            if (mCtx.bestPath != null) {
                double baseBankWidth = 6.0;
                double baseSegmentWidth = mCtx.bestPath.segmentWidths.length > 0 ? mCtx.bestPath.segmentWidths[0] : 1.0;
                if (baseSegmentWidth < 0.1)
                    baseSegmentWidth = 1.0;
                double bankWidth = baseBankWidth * (mCtx.width / baseSegmentWidth);
                double minBank = 4.0 * (mCtx.width / baseSegmentWidth);
                if (bankWidth < minBank)
                    bankWidth = minBank;
                double outerBlendWidth = Math.max(15.0, bankWidth * 2.5);
                if (mCtx.distance < mCtx.width + bankWidth + outerBlendWidth + 4.0 * rough) {
                    int lowest = mCtx.bestY;
                    for (int k = Math.max(0, mCtx.bestNodeIndex - KEPT_NODES); k <= Math.min(mCtx.bestPath.validNodeCount - 1,
                            mCtx.bestNodeIndex + KEPT_NODES); k++) {
                        lowest = Math.min(lowest, mCtx.bestPath.segmentsY[k]);
                    }
                    cp.mountainLo = lowest - 5 - RiverRock.keptUnder(mCtx.distance - mCtx.width, bankWidth + outerBlendWidth, 9.0)
                            + (int) Math.round(3.0 * rough);
                    cp.mountainHi = mCtx.bestY + 60;
                }
            }

            WatershedLake lake = findLake(x, z, null, null, null, true);
            if (lake == null) lake = lakeBeside(x, z, Integer.MIN_VALUE, null, null, null, true);
            if (lake != null) {
                cp.lakeLo = lake.waterY - 11 + (int) Math.round(3.0 * rough);
                cp.lakeHi = lake.waterY + 3;
            }

            final int headWater = com.AdamNew.dynamicwaters.RiverHeadLakes.protectedWater(x, z, WORLD_SEA_LEVEL);
            if (headWater != Integer.MIN_VALUE) {
                cp.lakeLo = cp.lakeLo > cp.lakeHi ? headWater - 12 : Math.min(cp.lakeLo, headWater - 12);
                cp.lakeHi = Math.max(cp.lakeHi, headWater + 3);
            }

            java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> nearbyRivers = com.AdamNew.dynamicwaters.MainRivers
                    .riversAt(x, z);
            for (com.AdamNew.dynamicwaters.river.RiverGraphEdge path : nearbyRivers) {
                final double near = path.width * 1.2 + 29.0;
                if (path.fractal().boxDistanceSq(x, z) >= near * near) continue;
                double rawDistance = Math.sqrt(path.fractal().intersectDistance(x, z));
                double jitter = getRiverJitter(x, z);
                double distance = Math.max(0, rawDistance + jitter * (path.width / 10.0));
                if (distance < path.width + 25.0 + 4.0 * rough) {
                    int riverY = WORLD_SEA_LEVEL - 1;
                    cp.mainLo = riverY - 4 - RiverRock.keptUnder(distance - path.width, 29.0, 8.0) + (int) Math.round(3.0 * rough);
                    cp.mainHi = riverY + 65;
                    break;
                }
            }

            if (inGorgeReach(x, z)) {
                cp.mainLo = Math.min(cp.mainLo <= cp.mainHi ? cp.mainLo : Integer.MAX_VALUE,
                        WORLD_SEA_LEVEL - 6 + (int) Math.round(3.0 * rough));
                cp.mainHi = Integer.MAX_VALUE;
            }
        }
    }

    public static boolean inRavine(double x, double z) {
        if (Config.oldRiverTunnels()) return false;
        final int colX = Mth.floor(x), colZ = Mth.floor(z);
        final int homeRx = Math.floorDiv(colX, WATERSHED_REGION_SIZE), homeRz = Math.floorDiv(colZ, WATERSHED_REGION_SIZE);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                final WatershedRegionData data = WATERSHED_REGION_CACHE.get(regionCacheKey(homeRx + dx, homeRz + dz));
                if (data == null) continue;
                for (WatershedPath p : data.grid.getPathsNear(colX, colZ, homeRx + dx, homeRz + dz)) {
                    final Ravine r = p.ravine;
                    if (r == null || r == NO_RAVINE) continue;
                    final double ox = x - r.px, oz = z - r.pz;
                    final double along = ox * r.ux + oz * r.uz;
                    if (along < -RAVINE_RIM || along > r.length + RAVINE_INTO) continue;
                    if (Math.abs(r.lateral(ox, oz, along)) < r.width + RAVINE_SIDE) return true;
                }
            }
        }
        return false;
    }

    private static net.minecraft.world.phys.Vec3 ravineFlow(double x, int y, double z) {
        if (Config.oldRiverTunnels()) return null;
        final int colX = Mth.floor(x), colZ = Mth.floor(z);
        final int homeRx = Math.floorDiv(colX, WATERSHED_REGION_SIZE), homeRz = Math.floorDiv(colZ, WATERSHED_REGION_SIZE);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                final WatershedRegionData data = WATERSHED_REGION_CACHE.get(regionCacheKey(homeRx + dx, homeRz + dz));
                if (data == null) continue;
                for (WatershedPath p : data.grid.getPathsNear(colX, colZ, homeRx + dx, homeRz + dz)) {
                    final Ravine r = p.ravine;
                    if (r == null || r == NO_RAVINE || y > r.top + 1 || y < WORLD_SEA_LEVEL - 10) continue;
                    final double ox = x - r.px, oz = z - r.pz;
                    final double along = ox * r.ux + oz * r.uz;
                    if (along < 0.0 || along > r.length) continue;
                    if (r.across(x, z, ox, oz, along) >= r.width + 1.0) continue;

                    final double bend = r.centre(along + 0.5) - r.centre(along - 0.5);
                    final double fx = r.ux + r.uz * bend, fz = r.uz - r.ux * bend;
                    final double fl = Math.hypot(fx, fz);
                    return new net.minecraft.world.phys.Vec3(fx / fl, 0.0, fz / fl);
                }
            }
        }
        return null;
    }

    public static void warmRavines(WatershedRegionData data,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (data == null || Config.oldRiverTunnels() || generator == null || randomState == null) return;
        for (WatershedPath p : data.allPaths) {
            if (p.ravine != null || p.validNodeCount < 2) continue;
            if (entersGorge(p, WORLD_SEA_LEVEL, generator, level, randomState)) {
                ravineOf(p, WORLD_SEA_LEVEL, generator, level, randomState);
            }
        }
    }

    public static boolean inGorgeReach(double x, double z) {
        if (Config.oldRiverTunnels()) return false;
        final net.minecraft.world.level.chunk.ChunkGenerator gen = getGlobalGenerator();
        final net.minecraft.world.level.levelgen.RandomState rs = getGlobalRandomState();
        if (gen == null || rs == null) return false;
        final double[] onRiver = new double[3];
        final boolean valleys = com.AdamNew.dynamicwaters.terrain.LowlandCut.anyValley();
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge path : com.AdamNew.dynamicwaters.MainRivers
                .riversAt(x, z)) {
            final boolean valleyHere = valleys && !path.delta();
            final double reach = path.maxWaterRadius() + (valleyHere ? valleyReach() + VALLEY_WARP + 1.0
                    : GORGE_REACH + GORGE_SEAL + 4.0 + (path.delta() ? DELTA_GORGE_FLATS : 0.0));
            if (path.fractal().boxDistanceSq(x, z) >= reach * reach) continue;
            final double dSq = path.nearTunnel() ? path.nearestOpen(-1, x, z, reach * reach, onRiver)
                    : path.fractal().nearestPoint(x, z, onRiver);
            if (dSq >= reach * reach) continue;
            final double riverGround = coarseGroundAt(onRiver[0], onRiver[1], gen, rs);
            final double[] s = CUT_SHARES.get();
            cutSharesAt(path, x, z, onRiver[0], onRiver[1], riverGround, gen, rs, s);
            if (valleyHere && s[0] >= 0.5) {
                if (inValleyCut(x, z, Math.sqrt(dSq) - waterRadiusAt(path, x, z), waterRadiusAt(path, x, z), gen, rs)) {
                    return true;
                }
                continue;
            }
            if (riverGround <= GORGE_FROM) continue;

            if (s[1] >= 0.5) continue;
            return true;
        }
        return false;
    }

    public static int raisedWaterBeside(double x, double z, double margin) {
        if (!com.AdamNew.dynamicwaters.river.RiverGraphEdge.anyRaised()) return Integer.MIN_VALUE;
        final double[] onRiver = new double[3];
        double nearest = margin;
        int level = Integer.MIN_VALUE;
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge path : com.AdamNew.dynamicwaters.MainRivers.riversAt(x, z)) {
            if (!path.levelled() || path.delta()) continue;
            final double r = waterRadiusAt(path, x, z);
            final double reach = r + margin;
            if (path.fractal().boxDistanceSq(x, z) >= reach * reach) continue;
            for (int run = 0, runs = path.runs(); run < runs; run++) {
                final double dSq = path.nearestInRun(run, x, z, reach * reach, onRiver);
                if (dSq >= reach * reach) continue;
                final int raise = path.runRaise(run);
                final double out = stepFaceDistance(path, raise, x, z, Math.sqrt(dSq), r) - r;
                if (out < nearest) {
                    nearest = out;
                    level = raise > 0 ? getSeaLevel() - 1 + raise : Integer.MIN_VALUE;
                }
            }
        }
        return level;
    }

    private static int lowlandWaterNear(double x, double z, double margin) {
        if (!com.AdamNew.dynamicwaters.river.RiverGraphEdge.anyRaised()) return Integer.MIN_VALUE;
        final double[] onRiver = new double[3];
        double nearest = margin;
        int level = Integer.MIN_VALUE;
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge path : MainRivers.riversAt(x, z)) {
            if (!path.levelled() || path.delta()) continue;
            final double r = waterRadiusAt(path, x, z);
            final double reach = r + margin;
            if (path.fractal().boxDistanceSq(x, z) >= reach * reach) continue;
            for (int run = 0, runs = path.runs(); run < runs; run++) {
                final int raise = path.runRaise(run);
                if (raise <= 0) continue;
                final double dSq = path.nearestInRun(run, x, z, reach * reach, onRiver);
                if (dSq >= reach * reach) continue;
                final double out = Math.sqrt(dSq) - r;
                if (out < nearest) {
                    nearest = out;
                    level = getSeaLevel() - 1 + raise;
                }
            }
        }
        return level;
    }

    public static double valleyGroundAt(double x, double z, double ground,
            net.minecraft.world.level.chunk.ChunkGenerator gen, net.minecraft.world.level.levelgen.RandomState rs) {
        if (!com.AdamNew.dynamicwaters.terrain.LowlandCut.anyValley() || Config.oldRiverTunnels()) {
            return Double.MAX_VALUE;
        }
        final int seaLevel = getSeaLevel();
        if (ground <= seaLevel - 1) return Double.MAX_VALUE;
        final double[] onRiver = new double[3];
        final double[] s = CUT_SHARES.get();
        double lowest = Double.MAX_VALUE;
        final java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> rivers = com.AdamNew.dynamicwaters.MainRivers.riversAt(x, z);

        final HighWaters high = com.AdamNew.dynamicwaters.river.RiverGraphEdge.anyRaised()
                ? HighWaters.near(rivers, x, z, seaLevel, onRiver) : null;
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge path : rivers) {
            if (path.delta()) continue;
            final double r = waterRadiusAt(path, x, z);
            final double reach = r + valleyReach() + VALLEY_WARP + 1.0;
            if (path.fractal().boxDistanceSq(x, z) >= reach * reach) continue;

            final boolean levelled = path.levelled();
            for (int run = 0, runs = levelled ? path.runs() : 1; run < runs; run++) {
                final double dSq = path.nearTunnel() ? path.nearestOpen(levelled ? run : -1, x, z, reach * reach, onRiver)
                        : levelled ? path.nearestInRun(run, x, z, reach * reach, onRiver)
                        : path.fractal().nearestPoint(x, z, onRiver);
                if (dSq >= reach * reach) continue;
                final int raise = path.runRaise(run);
                if (ground <= seaLevel - 1 + raise) continue;
                final double riverGround = coarseGroundAt(onRiver[0], onRiver[1], gen, rs);
                cutSharesAt(path, x, z, onRiver[0], onRiver[1], riverGround - raise, gen, rs, s);
                if (s[0] <= 0.0) continue;

                final double d = Math.sqrt(dSq);

                final double faced = levelled ? stepFaceDistance(path, raise, x, z, d, r) : d;
                if (faced == Double.POSITIVE_INFINITY) continue;
                final double out = Math.max(0.0, faced - r);
                double cut = lowlandRouteGround(x, z, ground, out, r, out, r, riverGround, s[0], s[1], seaLevel, false,
                        raise, cutGorge(path, levelled, raise, x, z, d), mouthGorge(path, x, z, d));
                if (high != null) {
                    final int held = high.hold(path, seaLevel - 1 + raise, out);
                    if (held > cut) cut = Math.min(ground, held);
                }
                if (cut < ground) lowest = Math.min(lowest, cut);
            }
        }
        return lowest;
    }

    private static boolean inValleyCut(double x, double z, double dOut, double halfWidth,
            net.minecraft.world.level.chunk.ChunkGenerator gen, net.minecraft.world.level.levelgen.RandomState rs) {
        final int ground = groundAt(Mth.floor(x), Mth.floor(z), gen, rs);
        final double base = getSeaLevel() - 1;
        if (ground <= base + 1 || valleyRiseLeast(Math.max(0.0, dOut - GORGE_SEAL), halfWidth) >= ground - base) return false;
        final double rise = valleyRise(x, z, Math.max(0.0, dOut - GORGE_SEAL), halfWidth, ground - base,
                coarseGroundAt(x, z, gen, rs) - base);
        return rise != Double.MAX_VALUE && base + rise < ground;
    }

    public static WatershedLake findLake(double x, double z,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, boolean useCacheOnly) {
        return findLake(x, z, Integer.MIN_VALUE, generator, level, randomState, useCacheOnly);
    }

    private static boolean laysLake(WatershedLake lake, int seaLevel) {
        return lake.waterY > seaLevel - 1 || lake.dig > WatershedLake.SHAVE;
    }

    private static final double LAKE_RIM_FLAT = 2.0;

    private static int lakeRimHold(double x, double z, int seaLevel, WatershedLake own,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (own != null && laysLake(own, seaLevel) && own.covers(x, z)) return own.waterY + 1;
        final int bx = Mth.floor(x), bz = Mth.floor(z);
        final int mrx = Math.floorDiv(bx, WATERSHED_REGION_SIZE), mrz = Math.floorDiv(bz, WATERSHED_REGION_SIZE);
        int hold = Integer.MIN_VALUE;
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                final WatershedRegionData data = WATERSHED_REGION_CACHE.get(regionCacheKey(mrx + dx, mrz + dz));
                if (data == null || data.lakes.isEmpty()) continue;
                for (WatershedLake lake : data.lakes) {
                    if (lake.waterY + 1 <= hold || !laysLake(lake, seaLevel) || !lake.near(x, z, 2)) continue;
                    final double d = lake.waterDistance(bx, bz);
                    if (d >= WatershedLake.SHORE_REACH) continue;
                    hold = Math.max(hold, lake.waterY + 1 - (int) Math.floor(Math.max(0.0, d - LAKE_RIM_FLAT)));
                }
            }
        }

        return Math.max(hold, com.AdamNew.dynamicwaters.RiverHeadLakes.rimHold(x, z, seaLevel, generator, randomState));
    }

    private static boolean lakeDrainsHere(WatershedLake lake, double x, double z,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (generator == null || randomState == null) return true;
        final int ci = Mth.floor(x) >> CoarseHeightField.CELL_SHIFT;
        final int cj = Mth.floor(z) >> CoarseHeightField.CELL_SHIFT;
        for (int dj = 0; dj <= 1; dj++) {
            for (int di = 0; di <= 1; di++) {
                if (lake.isLakeCell(ci + di, cj + dj)) continue;
                if (CoarseHeightField.sample(ci + di, cj + dj, generator, randomState) <= lake.waterY) return true;
            }
        }
        return false;
    }

    public static WatershedLake findLake(double x, double z, int columnY,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, boolean useCacheOnly) {
        return findLake(x, z, columnY, generator, level, randomState, useCacheOnly, false);
    }

    static WatershedLake findLake(double x, double z, int columnY,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, boolean useCacheOnly, boolean dugShores) {
        final int bx = Mth.floor(x), bz = Mth.floor(z);
        final int mrx = Math.floorDiv(bx, WATERSHED_REGION_SIZE);
        final int mrz = Math.floorDiv(bz, WATERSHED_REGION_SIZE);
        final boolean known = columnY != Integer.MIN_VALUE;
        WatershedLake insideAny = null;
        WatershedLake nearby = null;
        WatershedLake dugShore = null;
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                final int nrx = mrx + dx, nrz = mrz + dz;
                WatershedRegionData data = useCacheOnly
                        ? WATERSHED_REGION_CACHE.get(regionCacheKey(nrx, nrz))
                        : getWatershedRegion(nrx, nrz, generator, level, randomState);
                if (data == null || data.lakes.isEmpty()) continue;
                for (WatershedLake lake : data.lakes) {
                    final boolean holds = !known || lake.holdsColumn(columnY);
                    if (lake.inside(x, z)) {
                        if (holds) return lake;
                        if (insideAny == null) insideAny = lake;
                    } else if (nearby == null && lake.covers(x, z) && holds) {
                        nearby = lake;
                    } else if (dugShores && dugShore == null && known && columnY > lake.waterY
                            && lake.dig > WatershedLake.SHAVE && lake.covers(x, z)) {
                        dugShore = lake;
                    }
                }
            }
        }
        return nearby != null ? nearby : insideAny != null ? insideAny : dugShore;
    }

    static WatershedLake lakeBeside(double x, double z, int columnY,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, boolean useCacheOnly) {
        final int mrx = Math.floorDiv(Mth.floor(x), WATERSHED_REGION_SIZE);
        final int mrz = Math.floorDiv(Mth.floor(z), WATERSHED_REGION_SIZE);
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                final WatershedRegionData data = useCacheOnly
                        ? WATERSHED_REGION_CACHE.get(regionCacheKey(mrx + dx, mrz + dz))
                        : getWatershedRegion(mrx + dx, mrz + dz, generator, level, randomState);
                if (data == null || data.lakes.isEmpty()) continue;
                for (WatershedLake lake : data.lakes) {
                    if (columnY < lake.waterY && lake.near(x, z, LakeHollows.LAKE_HOLLOW_REACH)) return lake;
                }
            }
        }
        return null;
    }

    static boolean lakeWaterAt(WatershedLake lake, double x, double z, int ground,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (lake.inside(x, z) && (lake.bedColumn(ground)
                || ground < lake.waterY && lake.shoreDistance(Mth.floor(x), Mth.floor(z)) >= LAKE_HOLE_INSET)) return true;
        final boolean outer = lake.holdsColumn(ground) && lake.touchesInside(x, z)
                || ground < lake.waterY && lake.holdsColumn(ground) && lake.shoreBand(x, z)
                && !lake.touchesInside(x, z) && !lakeDrainsHere(lake, x, z, generator, randomState);
        return outer && !lakeRimBeside(lake, Mth.floor(x), Mth.floor(z), generator, randomState);
    }

    private static final int LAKE_RIVER_RIM_DROP = 2;

    private static final int[][] BESIDE = { { 0, 0 }, { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };

    static boolean lakeRimBeside(WatershedLake lake, int x, int z, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        return generator != null && randomState != null
                && channelBelow(x, z, lake.waterY - LAKE_RIVER_RIM_DROP + 1, true, generator, randomState);
    }

    public static java.util.List<WatershedPath> mountainPathsIn(int x0, int z0, int x1, int z1, double margin,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final java.util.List<WatershedPath> out = new java.util.ArrayList<>();
        if (generator == null || randomState == null) return out;
        final java.util.Set<WatershedPath> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        final int rx0 = Math.floorDiv(x0, WATERSHED_REGION_SIZE) - WATERSHED_SCAN_RADIUS;
        final int rx1 = Math.floorDiv(x1, WATERSHED_REGION_SIZE) + WATERSHED_SCAN_RADIUS;
        final int rz0 = Math.floorDiv(z0, WATERSHED_REGION_SIZE) - WATERSHED_SCAN_RADIUS;
        final int rz1 = Math.floorDiv(z1, WATERSHED_REGION_SIZE) + WATERSHED_SCAN_RADIUS;
        for (int rx = rx0; rx <= rx1; rx++) {
            for (int rz = rz0; rz <= rz1; rz++) {
                for (WatershedPath p : getWatershedRegion(rx, rz, generator, dummyAccessor, randomState).allPaths) {
                    if (p.validNodeCount < 2 || p.maxX + margin < x0 || p.minX - margin > x1 || p.maxZ + margin < z0
                            || p.minZ - margin > z1) continue;
                    if (seen.add(p)) out.add(p);
                }
            }
        }
        return out;
    }

    public static boolean carvedRiver(WatershedPath p, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (feedsDelta(p, generator, dummyAccessor, randomState)) return false;
        return Config.oldRiverTunnels() || !leftDry(p, getSeaLevel(), generator, dummyAccessor, randomState);
    }

    public static double mountainWidthAt(WatershedPath p, double x, double z) {
        final WatershedPath.RiverNodeData d = p.getClosestNodeData(x, z);
        return d.distance == Double.MAX_VALUE ? 0.0 : channelFullWidth(d, x, z);
    }

    static boolean mountainChannelNear(double x, double z, double clear,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        return mountainChannelAbove(x, z, clear, Integer.MIN_VALUE, null, 0.0, generator, randomState);
    }

    static boolean mountainChannelAbove(double x, double z, double clear, int waterY,
            java.util.function.BiPredicate<Double, Double> mouthIn, double mouthNear,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (generator == null || randomState == null) return false;
        final int cx = Mth.floor(x), cz = Mth.floor(z);
        final int mrx = Math.floorDiv(cx, WATERSHED_REGION_SIZE), mrz = Math.floorDiv(cz, WATERSHED_REGION_SIZE);
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                final WatershedRegionData data = getWatershedRegion(mrx + dx, mrz + dz, generator, dummyAccessor, randomState);
                for (WatershedPath p : data.grid.getPathsNear(cx, cz, mrx + dx, mrz + dz)) {
                    final WatershedPath.RiverNodeData d = p.getClosestNodeData(x, z);
                    if (d.distance == Double.MAX_VALUE || d.distance >= channelFullWidth(d, x, z) + clear) continue;
                    if (d.y <= waterY) continue;
                    if (mouthIn != null && p.nodeCount > 0 && d.nodeIndex * WatershedPath.NODE_SPACING < mouthNear
                            && mouthIn.test(p.segmentsX[0], p.segmentsZ[0])) continue;
                    if (feedsDelta(p, generator, dummyAccessor, randomState)) continue;
                    return true;
                }
            }
        }
        return false;
    }

    static boolean channelBelow(int x, int z, int waterY, boolean beside,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final int mrx = Math.floorDiv(x, WATERSHED_REGION_SIZE), mrz = Math.floorDiv(z, WATERSHED_REGION_SIZE);
        final int points = beside ? BESIDE.length : 1;
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                final WatershedRegionData data = getWatershedRegion(mrx + dx, mrz + dz, generator, dummyAccessor, randomState);
                for (WatershedPath p : data.grid.getPathsNear(x, z, mrx + dx, mrz + dz)) {
                    for (int k = 0; k < points; k++) {
                        final int px = x + BESIDE[k][0], pz = z + BESIDE[k][1];
                        final WatershedPath.RiverNodeData d = p.getClosestNodeData(px, pz);
                        if (d.distance == Double.MAX_VALUE || d.beyondEnd || d.y >= waterY) continue;
                        if (d.distance < channelFullWidth(d, px, pz)) return true;
                    }
                }
            }
        }
        return false;
    }

    private static int lipDepth(WatershedLake lake, boolean covered, LakeHollows.Kind hollow, double x, double z,
            int ground, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final int lip = covered ? LAKE_SHORE_LIP : -1;
        if (hollow == LakeHollows.Kind.OPEN && ground < lake.waterY - lip
                && ground >= lake.waterY - LakeHollows.LAKE_HOLD_DEPTH
                && LakeHollows.besideWater(lake, Mth.floor(x), Mth.floor(z), generator, randomState)) {
            return LakeHollows.LAKE_HOLD_DEPTH;
        }
        return lip;
    }

    private static int lipTop(WatershedLake lake, double x, double z, int ground, double riverGap,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final int bx = Mth.floor(x), bz = Mth.floor(z);
        final int fall = (int) Math.floor(Math.max(0.0, lake.waterDistance(bx, bz) - 0.5) / LAKE_LIP_FALL);
        final int top = Math.max(ground, lake.waterY - (int) Math.min(fall, Math.max(0.0, riverGap - LAKE_LIP_BY_RIVER)));
        return top >= lake.waterY || generator != null && randomState != null
                && !LakeHollows.besideWater(lake, bx, bz, generator, randomState) ? top : lake.waterY;
    }

    private static final double LAKE_LIP_FALL = 1.5, LAKE_LIP_BY_RIVER = 3.0;

    static long regionGeneration() {
        return REGION_GENERATION.get();
    }

    public static boolean isInLake(double x, double z) {
        return findLake(x, z, null, null, null, true) != null;
    }

    public static boolean inLakeWater(double x, int y, double z) {
        final WatershedLake lake = findLake(x, z, null, null, null, true);
        return lake != null && lake.inside(x, z) && Math.abs(lake.waterY - y) <= 1 && laysLake(lake, WORLD_SEA_LEVEL);
    }

    public static boolean isInOrBesideLake(double x, double z) {
        return isInLake(x, z) || lakeBeside(x, z, Integer.MIN_VALUE, null, null, null, true) != null;
    }

    public static int getTrueTerrainHeight(double x, double z, int baseHeight, int seaLevel) {
        RiverCarving carving = calculateRiverCarving(x, z, baseHeight, seaLevel, null, null, null);
        if (carving.modifies && carving.waterLevel > carving.targetY && !carving.isWatershedWall) {
            return carving.waterLevel;
        }
        return carving.targetY;
    }

    private static final double HEAD_TAPER = 100.0;

    private static final double HEAD_WATER_FROM = 20.0;

    private static final double HEAD_TIP_POWER = 1.6;

    private static final double HEAD_THIN = 0.95;

    private static final double HEAD_SKIN = 3.0;

    private static double headWater(double full, double taper, boolean tip) {
        return taper <= 0.0 ? 0.0 : Math.max(Math.min(full, HEAD_THIN), full * (tip ? Math.pow(taper, HEAD_TIP_POWER) : taper));
    }

    private static double fedWater(double dist, double from, double tipLen, double least, double full, double widen, double own) {
        return Math.max(own, dist >= from ? least + (full - least) * Math.pow((dist - from) / widen, HEAD_TIP_POWER)
                : headWater(least, Math.min(1.0, (dist - (from - tipLen)) / tipLen), true));
    }

    private static double lowlandBed(int level, double bowl, double noise) {
        return Math.min(level - 0.5, level - bowl + noise);
    }
    private static final double HEAD_DEPTH_PER_RADIUS = 0.9;
    private static final double HEAD_CLOSE = 0.45;
    private static final double HEAD_SLOT = 0.45;

    private static final int HEAD_SLOT_DEPTH = 20;

    private static final double DELTA_RAGGED = 0.2;
    private static final double DELTA_RAGGED_SCALE = 32.0;

    private static final double DELTA_PLAIN = 24.0;
    private static final double DELTA_PLAIN_SLOPE = 0.15;

    private static final double DELTA_GORGE_FLATS = 6.0;

    private static final int DELTA_FLAT_ABOVE = 2;

    public static double waterRadiusAt(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z) {
        return edge.delta() ? edge.deltaRadius(x, z) : normalRiverWaterRadius(edge.widthAt(x, z));
    }

    public static double routeWaterRadius(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z) {
        return routeWaterRadius(edge, waterRadiusAt(edge, x, z), x, z);
    }

    public static double routeWaterRadius(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double r, double x, double z) {
        final com.AdamNew.dynamicwaters.river.RiverGraphEdge head = edge.headEdge();
        if (head == null || edge.delta()) return r;
        final double dist = Math.hypot(x - head.source().x(), z - head.source().y());
        if (dist >= HEAD_TAPER) return r;
        return headWater(r, (dist - HEAD_WATER_FROM) / (HEAD_TAPER - HEAD_WATER_FROM), !Config.oldRiverTunnels());
    }

    private static final double TREE_OFF_BANK = 1.0;
    private static final double TREE_OFF_WIDTH = Math.sqrt(1.5);

    public static boolean treeKeptOff(com.AdamNew.dynamicwaters.river.RiverContext ctx, double x, double z) {
        final double r = Math.min(TREE_OFF_WIDTH * Math.sqrt(ctx.widthSq()), flowWaterRadius(ctx.edge(), x, z) + TREE_OFF_BANK);
        return ctx.distSq() < r * r;
    }

    private static final int TREE_OFF_OVER = 15;

    private static final double TREE_OFF_FALL = 8.0;

    public static int treeOffUnder(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z, int seaLevel) {
        int raise = edgeRaiseAt(edge, x, z);
        final float[] s = edge.steps();
        if (s != null) {
            final double reach = waterRadiusAt(edge, x, z) + TREE_OFF_FALL;
            for (int k = 0; k + com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS <= s.length;
                    k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
                final double dx = x - s[k], dz = z - s[k + 1];
                if (dx * dx + dz * dz < reach * reach) raise = Math.max(raise, Math.round(s[k + 3]) + Math.round(s[k + 2]));
            }
        }
        return seaLevel + raise + TREE_OFF_OVER;
    }

    public static boolean inHeadTaper(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z) {
        final com.AdamNew.dynamicwaters.river.RiverGraphEdge head = edge.headEdge();
        return head != null && !edge.delta() && Math.hypot(x - head.source().x(), z - head.source().y()) < HEAD_TAPER;
    }

    public static double headReach() {
        return HEAD_TAPER + HEAD_FEED_WIDEN;
    }

    private static double deltaRagged(double x, double z) {
        final double n = 0.65 * RIVER_BED_NOISE.getValue(x / DELTA_RAGGED_SCALE + 311.0, z / DELTA_RAGGED_SCALE - 173.0)
                + 0.35 * RIVER_BED_NOISE.getValue(x / (0.4 * DELTA_RAGGED_SCALE) - 59.0, z / (0.4 * DELTA_RAGGED_SCALE) + 97.0);
        return 1.0 + DELTA_RAGGED * Mth.clamp(n * 1.6, -1.0, 1.0);
    }

    private static final double HEAD_FEED_TIP = 3.0;
    private static final double HEAD_FEED_TIP_MIN = 10.0;
    private static final double HEAD_FEED_WIDEN = 60.0;

    private static final double HEAD_FEED_MARGIN = 1.15;

    private static final double HEAD_END_MAX = 24.0;
    private static final double HEAD_END_AIM = 8.0;

    private static double fedTipLen(double least, double fedFrom) {
        return Math.max(1.0, Math.min(Math.max(HEAD_FEED_TIP_MIN, HEAD_FEED_TIP * least), fedFrom + HEAD_END_MAX));
    }

    private static double fedTipLen(double least, double fedFrom, double[] under) {
        final double len = fedTipLen(least, fedFrom);
        return under == null ? len : Math.max(1.0, Math.min(len, fedFrom - under[0]));
    }

    private static double[] feedUnderStep(com.AdamNew.dynamicwaters.river.RiverGraphEdge head, HeadFeed feed) {
        if (feed == NO_FEED || !com.AdamNew.dynamicwaters.river.RiverGraphEdge.anyRaised()) return null;
        final double sx = head.source().x(), sz = head.source().y();
        double[] found = null;
        com.AdamNew.dynamicwaters.river.RiverGraphEdge e = head;
        for (int hops = 0; e != null && hops < RAISED_HOLD_HOPS; hops++, e = e.drainEdge()) {
            final float[] s = e.steps();
            final int own = s == null ? 0 : Math.min(s.length,
                    com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS * (e.runs() - 1));
            for (int k = 0; k < own; k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
                final double at = Math.hypot(s[k] - sx, s[k + 1] - sz);
                if (at >= feed.distToSource()) return found;
                if (s[k + 2] >= HEAD_FEED_FALL) found = new double[] { at, s[k + 3] };
            }
        }
        return found;
    }

    private static final int HEAD_FEED_FALL = 2;

    private static boolean pastSource(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z,
            double reach, HeadFeed feed, double least, double[] out) {
        final double[] s = edge.fractal().segments;
        if (s.length < 4) return false;
        final double sx = s[0], sz = s[1];
        double bx, bz;
        if (feed.distToSource() < least + HEAD_END_AIM && (feed.upX() != 0.0 || feed.upZ() != 0.0)) {
            bx = feed.upX();
            bz = feed.upZ();
        } else {
            int i = 2;
            while (i + 2 < s.length
                    && (s[i] - sx) * (s[i] - sx) + (s[i + 1] - sz) * (s[i + 1] - sz) < HEAD_END_AIM * HEAD_END_AIM) {
                i += 2;
            }
            final double len = Math.hypot(s[i] - sx, s[i + 1] - sz);
            if (len <= 0.0) return false;
            bx = (sx - s[i]) / len;
            bz = (sz - s[i + 1]) / len;
        }
        final double ox = x - sx, oz = z - sz;
        final double t = ox * bx + oz * bz;
        if (t <= 0.0) return false;
        final double across = Math.abs(ox * bz - oz * bx);
        out[0] = t <= reach ? across : Math.hypot(across, t - reach);
        out[1] = across - t;
        return true;
    }

    private record HeadFeed(double distToSource, double width, double upX, double upZ, double mouthX, double mouthZ) {
    }

    private static final HeadFeed NO_FEED = new HeadFeed(Double.MAX_VALUE, 0.0, 0.0, 0.0, 0.0, 0.0);

    private static double gorgeWaterRadius(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final double r = routeWaterRadius(edge, x, z);
        final com.AdamNew.dynamicwaters.river.RiverGraphEdge head = edge.headEdge();
        if (head == null || edge.delta()) return r;
        final double dist = Math.hypot(x - head.source().x(), z - head.source().y());
        if (dist >= HEAD_TAPER + HEAD_FEED_WIDEN) return r;
        final HeadFeed feed = headFeed(head, generator, level, randomState);
        return feed == NO_FEED ? r : fedWaterRadius(edge, head, x, z, dist, feed, r);
    }

    static double flowWaterRadius(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z) {
        final double r = routeWaterRadius(edge, x, z);
        final com.AdamNew.dynamicwaters.river.RiverGraphEdge head = edge.headEdge();
        if (head == null || edge.delta() || Config.oldRiverTunnels()) return r;
        final double dist = Math.hypot(x - head.source().x(), z - head.source().y());
        if (dist >= HEAD_TAPER + HEAD_FEED_WIDEN) return r;
        final HeadFeed feed = headFeed(head, null, null, null, true);
        return feed == NO_FEED ? r : fedWaterRadius(edge, head, x, z, dist, feed, r);
    }

    private static double flowWaterRadiusMost(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z,
            double round) {
        final com.AdamNew.dynamicwaters.river.RiverGraphEdge head = edge.headEdge();
        if (head != null && !edge.delta()) {
            final double dx = x - head.source().x(), dz = z - head.source().y(), fed = HEAD_TAPER + HEAD_FEED_WIDEN + round;
            if (dx * dx + dz * dz <= fed * fed) return Double.MAX_VALUE;
        }
        return edge.maxWaterRadius();
    }

    private static double fedWaterRadius(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge,
            com.AdamNew.dynamicwaters.river.RiverGraphEdge head, double x, double z, double dist, HeadFeed feed, double own) {
        final double maxRadius = waterRadiusAt(edge, x, z);
        final double fedFrom = feed.distToSource() - feed.width();
        final double widen = Math.max(HEAD_FEED_WIDEN, HEAD_TAPER - fedFrom);
        if (dist >= fedFrom + widen) return maxRadius;
        final double least = Math.min(maxRadius, feed.width() * HEAD_FEED_MARGIN);
        final double[] under = feedUnderStep(head, feed);
        final double tipLen = fedTipLen(least, fedFrom, under);

        double along = dist, closer = 0.0;
        final double[] past = new double[2];
        final double reach = tipLen - fedFrom;
        if (reach > 0.0 && pastSource(head, x, z, reach, feed, least, past) && past[0] < dist) {
            closer = dist - past[0];
            along = past[1];
        }
        return closer + fedWater(along, fedFrom, tipLen, least, maxRadius, widen, under == null ? own : 0.0);
    }

    private static final java.util.concurrent.ConcurrentHashMap<Long, HeadFeed> HEAD_FEEDS = new java.util.concurrent.ConcurrentHashMap<>();

    private static HeadFeed headFeed(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (generator == null || randomState == null) return NO_FEED;
        return headFeed(edge, generator, level, randomState, false);
    }

    static double[] headFeedMouth(com.AdamNew.dynamicwaters.river.RiverGraphEdge head,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final HeadFeed feed = headFeed(head, generator, dummyAccessor, randomState);
        return feed == NO_FEED ? null : new double[] {feed.mouthX(), feed.mouthZ()};
    }

    static double headFeedReach(com.AdamNew.dynamicwaters.river.RiverGraphEdge head) {
        return HEAD_TAPER + head.maxWaterRadius() + 2.0;
    }

    private static HeadFeed headFeed(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, boolean cacheOnly) {
        final double vx = edge.source().x(), vz = edge.source().y();
        final long key = (((long) Math.round(vx)) << 32) ^ (Math.round(vz) & 0xFFFFFFFFL);
        HeadFeed feed = HEAD_FEEDS.get(key);
        if (feed != null) return feed;

        final double reach = headFeedReach(edge);
        final int r0x = Math.floorDiv((int) Math.floor(vx - reach), WATERSHED_REGION_SIZE);
        final int r1x = Math.floorDiv((int) Math.ceil(vx + reach), WATERSHED_REGION_SIZE);
        final int r0z = Math.floorDiv((int) Math.floor(vz - reach), WATERSHED_REGION_SIZE);
        final int r1z = Math.floorDiv((int) Math.ceil(vz + reach), WATERSHED_REGION_SIZE);

        if (cacheOnly) {
            for (int rz = r0z; rz <= r1z; rz++) {
                for (int rx = r0x; rx <= r1x; rx++) {
                    if (!WATERSHED_REGION_CACHE.containsKey(regionCacheKey(rx, rz))) return NO_FEED;
                }
            }
        }
        double bestD = Double.MAX_VALUE, width = 0.0, upX = 0.0, upZ = 0.0, bestX = 0.0, bestZ = 0.0;
        boolean complete = true;
        for (int rz = r0z; rz <= r1z; rz++) {
            for (int rx = r0x; rx <= r1x; rx++) {
                final WatershedRegionData data = cacheOnly ? WATERSHED_REGION_CACHE.get(regionCacheKey(rx, rz))
                        : getWatershedRegion(rx, rz, generator, level, randomState);

                if (!WATERSHED_REGION_CACHE.containsKey(regionCacheKey(rx, rz))) complete = false;
                if (data == null) continue;
                for (WatershedPath p : data.allPaths) {
                    if (!p.hitMainRiver || p.nodeCount < 1) continue;
                    final double mx = p.segmentsX[0], mz = p.segmentsZ[0];
                    final double d = Math.hypot(mx - vx, mz - vz);
                    if (d >= HEAD_TAPER || !onHeadCourse(edge, mx, mz)) continue;
                    if (d < bestD) {
                        bestD = d;
                        bestX = mx;
                        bestZ = mz;

                        int k = 1;
                        while (k + 1 < p.nodeCount
                                && Math.hypot(p.segmentsX[k] - mx, p.segmentsZ[k] - mz) < HEAD_END_AIM) k++;
                        final double len = k < p.nodeCount ? Math.hypot(p.segmentsX[k] - mx, p.segmentsZ[k] - mz) : 0.0;
                        upX = len > 0.0 ? (p.segmentsX[k] - mx) / len : 0.0;
                        upZ = len > 0.0 ? (p.segmentsZ[k] - mz) / len : 0.0;
                    }
                    if (p.segmentWidths[0] > width) width = p.segmentWidths[0];
                }
            }
        }
        feed = bestD < Double.MAX_VALUE ? new HeadFeed(bestD, width, upX, upZ, bestX, bestZ) : NO_FEED;
        if (complete) HEAD_FEEDS.putIfAbsent(key, feed);
        return feed;
    }

    private static boolean onHeadCourse(com.AdamNew.dynamicwaters.river.RiverGraphEdge head, double x, double z) {
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge e = head; e != null && e.headEdge() == head; e = e.drainEdge()) {
            final double stampR = waterRadiusAt(e, x, z) + 2.0;
            if (e.fractal().intersectDistance(x, z) <= stampR * stampR) return true;
        }
        return false;
    }

    private static final double RIVER_SPLIT_MIN_LENGTH = 70.0;
    private static final double RIVER_SPLIT_END = 0.08;
    private static final double RIVER_SPLIT_SHOAL = 0.55;
    private static final double RIVER_SPLIT_BAR = 5.0;
    private static final double RIVER_SPLIT_RISE = 0.4;
    private static final int RIVER_SPLIT_TOP = 3;

    private static final double RIVER_SPLIT_ONE = 0.6;
    private static final double RIVER_SPLIT_MANY = 0.46;

    private static final double RIVER_SPLIT_OFF_ONE = 0.1;
    private static final double RIVER_SPLIT_OFF_MANY = 0.34;

    private static final double RIVER_SPLIT_END_MIN = 14.0;

    private static final double RIVER_SPLIT_MANY_FROM = 16.0;

    private static final double RIVER_SPLIT_SMALL = 0.13;
    private static final double RIVER_SPLIT_SMALL_MORE = 0.12;
    private static final double RIVER_SPLIT_OFF_SMALL = 0.1;
    private static final double RIVER_SPLIT_OFF_SMALL_MORE = 0.45;

    private static final double RIVER_SPLIT_LAND_IN = 2.0;
    private static final double RIVER_SPLIT_TREE_IN = 3.0;

    private static final double RIVER_SPLIT_FLOW_REACH = 8.0;
    private static final double RIVER_SPLIT_NONE = -1.0E9;

    private static final double GRASSY_SPLIT_MORE = 2.5;
    private static final double GRAVEL_BAR_HUMP = 4.0;
    private static final java.util.Map<Long, Boolean> GRASSY_STRETCHES = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile java.util.List<? extends String> gravelBarListRaw = null;
    private static volatile com.AdamNew.dynamicwaters.terrain.BiomeList gravelBarList =
            com.AdamNew.dynamicwaters.terrain.BiomeList.NONE;

    private static boolean grassyStretch(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge) {
        if (edge.braid() != null) return Config.RIVER_BEACHES.get();
        final net.minecraft.world.level.chunk.ChunkGenerator generator = globalGenerator;
        final net.minecraft.world.level.levelgen.RandomState random = globalRandomState;
        if (generator == null || random == null || !Config.RIVER_BEACHES.get()) return false;
        final java.util.List<? extends String> raw = Config.GRAVEL_BAR_BIOMES.get();
        if (raw != gravelBarListRaw) {
            gravelBarList = com.AdamNew.dynamicwaters.terrain.BiomeList.of(raw);
            gravelBarListRaw = raw;
            GRASSY_STRETCHES.clear();
        }
        if (raw.isEmpty()) return false;
        final long key = riverSplitHash(edge);
        final Boolean known = GRASSY_STRETCHES.get(key);
        if (known != null) return known;
        final double[] s = edge.fractal().segments;
        final int points = s.length / 2;

        final boolean was = isGeneratingRivers();
        setGeneratingRivers(true);
        int listed = 0;
        try {
            for (int k = 1; k <= 3 && points > 0; k++) {
                final int i = Math.min(points - 1, points * k / 4);
                final int px = (int) Math.floor(s[2 * i]), pz = (int) Math.floor(s[2 * i + 1]);
                final net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome = com.AdamNew.dynamicwaters.terrain.PointMemo
                        .biome(generator, net.minecraft.core.QuartPos.fromBlock(px), net.minecraft.core.QuartPos.fromBlock(getSeaLevel()),
                                net.minecraft.core.QuartPos.fromBlock(pz), random);
                if (gravelBarList.test(biome)) listed++;
            }
        } finally {
            setGeneratingRivers(was);
        }
        final boolean grassy = listed >= 2;
        GRASSY_STRETCHES.put(key, grassy);
        return grassy;
    }

    private static long riverSplitHash(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge) {
        long h = WORLD_SEED ^ 0x5DA7E1B1L;
        h = it.unimi.dsi.fastutil.HashCommon.mix(h + Math.round(edge.source().x()));
        h = it.unimi.dsi.fastutil.HashCommon.mix(h + Math.round(edge.source().y()));
        h = it.unimi.dsi.fastutil.HashCommon.mix(h + Math.round(edge.drain().x()));
        return it.unimi.dsi.fastutil.HashCommon.mix(h + Math.round(edge.drain().y()));
    }

    static boolean riverSplits(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge) {
        if (edge.braid() != null) return true;
        double chance = Config.RIVER_SPLITS.get().chance;

        if (chance <= 0.0 || edge.headEdge() != null || edge.delta()) return false;
        if (Math.hypot(edge.drain().x() - edge.source().x(), edge.drain().y() - edge.source().y()) < RIVER_SPLIT_MIN_LENGTH) {
            return false;
        }
        if (grassyStretch(edge)) chance = Math.min(1.0, chance * GRASSY_SPLIT_MORE);
        return (riverSplitHash(edge) >>> 11) * 0x1.0p-53 < chance && roomForIsland(edge);
    }

    private static boolean roomForIsland(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge) {
        if (!com.AdamNew.dynamicwaters.river.RiverNetworkBuilder.terraced()) return true;
        final double[] s = edge.fractal().segments;
        if (s.length < 6) return true;
        final int i = s.length / 4 * 2;
        final double x = s[i], z = s[i + 1];
        final double radius = waterRadiusAt(edge, x, z);
        return Math.min(Math.hypot(x - edge.source().x(), z - edge.source().y()),
                Math.hypot(x - edge.drain().x(), z - edge.drain().y()))
                >= radius * (2.0 + RIVER_SPLIT_LEAST) + RIVER_SPLIT_MOUTH;
    }

    private static double riverSplitDepth(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z, double radius) {
        if (edge.braid() != null) return clearOfMouths(edge, x, z, 0.0, RiverBraids.depth(edge, x, z));
        final double[] at = new double[6];
        edge.fractal().nearestAlong(x, z, at);

        if (at[4] <= 0.0 || at[4] >= at[5]) return RIVER_SPLIT_NONE;
        final double lateral = (z - at[1]) * at[2] - (x - at[0]) * at[3];
        final double along = at[4] / at[5];
        final long h = riverSplitHash(edge);
        final double end = Math.max(RIVER_SPLIT_END, RIVER_SPLIT_END_MIN / at[5]);
        final double span = 1.0 - 2.0 * end;

        final int kind = (int) ((h >>> 8 & 0xFF) * 10 / 256);
        final boolean scatter = kind >= 7;
        final int islands = scatter ? 4 + (int) (h >>> 17 & 3L)
                : kind < 4 || radius < RIVER_SPLIT_MANY_FROM ? 1 : 2 + (int) (h >>> 16 & 1L);
        final double side = (h & 1L) == 0L ? 1.0 : -1.0;

        final double ragged = 1.0 + 0.25 * RIVER_BED_NOISE.getValue(x / 14.0 + 41.0, z / 14.0 - 17.0);
        final double wander = 0.08 * radius * RIVER_BED_NOISE.getValue(x / 40.0 - 71.0, z / 40.0 + 23.0);
        double best = RIVER_SPLIT_NONE;
        for (int i = 0; i < islands; i++) {
            final long k = it.unimi.dsi.fastutil.HashCommon.mix(h + i + 1L);
            final double a = (k >>> 44) * 0x1.0p-20, b = (k >>> 24 & 0xFFFFFL) * 0x1.0p-20, c = (k >>> 4 & 0xFFFFFL) * 0x1.0p-20;
            final double turn = side * (i % 2 == 0 ? 1.0 : -1.0);
            final double middle, half, width, off;
            if (scatter) {
                middle = end + span * (i + 0.5 + 0.7 * (a - 0.5)) / islands;
                half = span / islands * (0.4 + 0.5 * b);
                width = radius * (RIVER_SPLIT_SMALL + RIVER_SPLIT_SMALL_MORE * c);
                off = turn * radius * (RIVER_SPLIT_OFF_SMALL + RIVER_SPLIT_OFF_SMALL_MORE * a);
            } else if (islands == 1) {
                middle = end + span / 2.0;
                half = span / 2.0;
                width = RIVER_SPLIT_ONE * radius;
                off = turn * RIVER_SPLIT_OFF_ONE * radius;
            } else {
                middle = end + span * (i + 0.5) / islands;
                half = span / (2.0 * islands) * 1.5;
                width = RIVER_SPLIT_MANY * radius;
                off = turn * RIVER_SPLIT_OFF_MANY * radius;
            }
            final double u = (along - middle) / half;
            final double across = Math.abs(lateral - off - wander);
            final double depth;
            if (Math.abs(u) >= 1.0) {
                depth = -Math.hypot(across, (Math.abs(u) - 1.0) * half * at[5]);
            } else {
                final double round = 1.0 - u * u;

                depth = width * ragged * (u < 0.0 ? Math.sqrt(round) : Math.pow(round, 1.4)) - across - 1.0;
            }
            best = Math.max(best, depth);
        }

        return clearOfMouths(edge, x, z, radius, Math.min(best, Math.min(at[4], at[5] - at[4]) - RIVER_SPLIT_FADE));
    }

    private static double clearOfMouths(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z, double radius,
            double depth) {
        if (depth > -RIVER_SPLIT_FADE && com.AdamNew.dynamicwaters.river.RiverNetworkBuilder.terraced()) {
            final float[] steps = edge.steps();
            if (steps != null) {
                for (int k = 0; k + 1 < steps.length; k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
                    depth = Math.min(depth, Math.hypot(x - steps[k], z - steps[k + 1]) - radius - RIVER_SPLIT_MOUTH);
                }
            }
            final double[] on = new double[3];
            for (com.AdamNew.dynamicwaters.river.RiverGraphEdge e : MainRivers.riversAt(x, z)) {
                if (e == edge || e.delta() || depth <= -RIVER_SPLIT_FADE || RiverBraids.same(e, edge)) continue;
                final double room = radius + RIVER_SPLIT_MOUTH + waterRadiusAt(e, x, z);
                final double reach = room + RIVER_SPLIT_FADE;
                if (e.fractal().boxDistanceSq(x, z) >= reach * reach) continue;
                depth = Math.min(depth, Math.sqrt(e.fractal().nearestPoint(x, z, on)) - room);
            }
        }
        return depth;
    }

    private static final double RIVER_SPLIT_FADE = (NORMAL_RIVER_DEPTH + 1.0) / RIVER_SPLIT_SHOAL;

    private static final double RIVER_SPLIT_MOUTH = 16.0;

    private static final double RIVER_SPLIT_LEAST = 0.25;

    private static boolean onRiverSplit(double x, double z, double in) {
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge edge : MainRivers.riversAt(x, z)) {
            if (edge.braid() == null && riverSplits(edge)
                    && riverSplitDepth(edge, x, z, waterRadiusAt(edge, x, z)) >= in) return true;
        }
        return false;
    }

    public static boolean riverSplitLand(double x, double z) {
        return onRiverSplit(x, z, RIVER_SPLIT_LAND_IN);
    }

    public static boolean riverIsland(double x, double z) {
        return onRiverSplit(x, z, 0.0);
    }

    private static final double NARROW_RIVER_WIDTH = 5.0;

    public static int lowlandWaterSound(double x, double z, int y, double narrow) {
        int kind = 0;
        double deepest = Double.MAX_VALUE;
        com.AdamNew.dynamicwaters.river.RiverGraphEdge river = null;
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge edge : MainRivers.riversAt(x, z)) {
            final double r = edge.delta() ? edge.deltaRadius(x, z) : flowWaterRadius(edge, x, z);
            if (edge.delta() && 2.0 * r <= narrow) continue;
            final double reach = r + 1.5;
            if (edge.fractal().boxDistanceSq(x, z) >= reach * reach) continue;
            final double dSq = edge.fractal().intersectDistance(x, z);
            if (dSq >= reach * reach) continue;
            final double in = Math.sqrt(dSq) - r;
            if (in >= deepest) continue;
            deepest = in;
            river = edge;
            kind = !edge.delta() && (2.0 * r <= NARROW_RIVER_WIDTH || riverSplits(edge)) ? 2 : 1;
        }

        if (river != null && Math.abs(y - edgeWaterNear(river, x, z, getSeaLevel(), y, LOWLAND_SOUND_LEVEL,
                LOWLAND_SOUND_LEVEL)) > LOWLAND_SOUND_LEVEL) return 0;
        return kind;
    }

    private static final int LOWLAND_SOUND_LEVEL = 2;

    public static int edgeRaiseAt(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z) {
        if (!edge.raised()) return 0;
        final int runs = edge.runs();
        if (runs == 1) return edge.runRaise(0);
        final double[] on = new double[3];
        final double r = waterRadiusAt(edge, x, z);
        double best = Double.MAX_VALUE;
        int raise = 0, covered = Integer.MAX_VALUE;
        for (int run = 0; run < runs; run++) {
            final double dSq = edge.nearestInRun(run, x, z, on);
            final int own = edge.runRaise(run);

            final double reach = r + stepPoolWiden(edge, own, x, z, r);
            if (dSq <= reach * reach && !aboveStepFace(edge, own, x, z, r)) covered = Math.min(covered, own);
            if (dSq < best) {
                best = dSq;
                raise = own;
            }
        }
        return covered != Integer.MAX_VALUE ? covered : raise;
    }

    public static int edgeWaterY(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z, int seaLevel) {
        return seaLevel - 1 + edgeRaiseAt(edge, x, z);
    }

    private static final double RUN_LEVEL_SLACK = 3.0;

    public static int edgeWaterNear(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z, int seaLevel,
            int y, int under, int over) {
        final int level = edgeWaterY(edge, x, z, seaLevel);
        if (level - y <= under && y - level <= over || !edge.raised() || edge.runs() == 1) return level;
        final double[] on = new double[3];
        final double reach = waterRadiusAt(edge, x, z) + RUN_LEVEL_SLACK;
        double best = reach * reach;
        int found = level;
        for (int run = 0; run < edge.runs(); run++) {
            final int w = seaLevel - 1 + edge.runRaise(run);
            if (w - y > under || y - w > over) continue;
            final double dSq = edge.nearestInRun(run, x, z, on);
            if (dSq <= best) {
                best = dSq;
                found = w;
            }
        }
        return found;
    }

    public static int lowlandWaterY(double x, double z, int seaLevel) {
        return lowlandWaterY(MainRivers.riversAt(x, z), x, z, seaLevel);
    }

    static int lowlandWaterY(java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> edges, double x, double z,
            int seaLevel) {
        boolean raised = false;
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge edge : edges) {
            if (edge.raised()) {
                raised = true;
                break;
            }
        }
        if (!raised) return seaLevel - 1;
        double nearest = Double.MAX_VALUE;
        com.AdamNew.dynamicwaters.river.RiverGraphEdge river = null;
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge edge : edges) {
            final double toBox = Math.sqrt(edge.fractal().boxDistanceSq(x, z));

            if (Math.max(0.0, toBox - flowWaterRadiusMost(edge, x, z, 0.0)) >= nearest) continue;
            final double r = edge.delta() ? edge.deltaRadius(x, z) : flowWaterRadius(edge, x, z);
            final double box = Math.max(0.0, toBox - r);
            if (box >= nearest) continue;
            final double out = Math.sqrt(edge.fractal().intersectDistance(x, z)) - r;
            if (out < nearest) {
                nearest = out;
                river = edge;
            }
        }
        return river == null ? seaLevel - 1 : edgeWaterY(river, x, z, seaLevel);
    }

    private static final double CHUNK_HALF = 7.5 * Math.sqrt(2.0) + 0.1;

    static java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> levelRiversIn(
            java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> edges, int chunkX, int chunkZ) {
        final double x = (chunkX << 4) + 7.5, z = (chunkZ << 4) + 7.5;
        double near = Double.MAX_VALUE;
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge edge : edges) {
            if (edge.fractal().boxDistanceSq(x, z) < near) near = Math.min(near, edge.fractal().intersectDistance(x, z));
        }
        final double reach = Math.sqrt(near) + 2.0 * CHUNK_HALF;
        final java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> out = new java.util.ArrayList<>();
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge edge : edges) {
            if (Math.sqrt(edge.fractal().boxDistanceSq(x, z)) - flowWaterRadiusMost(edge, x, z, CHUNK_HALF) < reach) out.add(edge);
        }
        return out;
    }

    public static boolean riverSplitHoldsTree(double x, double z) {
        return onRiverSplit(x, z, RIVER_SPLIT_TREE_IN);
    }

    private static net.minecraft.world.phys.Vec3 aroundRiverSplit(double x, double z, net.minecraft.world.phys.Vec3 flow) {
        if (flow.lengthSqr() < 1.0E-6 || Config.RIVER_SPLITS.get().chance <= 0.0
                && !com.AdamNew.dynamicwaters.river.RiverGraphEdge.anyBraid()) return flow;
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge edge : MainRivers.riversAt(x, z)) {
            if (!riverSplits(edge)) continue;
            final double r = waterRadiusAt(edge, x, z);
            final double depth = riverSplitDepth(edge, x, z, r);
            if (depth <= -RIVER_SPLIT_FLOW_REACH) continue;
            final double gx = riverSplitDepth(edge, x + 1.0, z, r) - riverSplitDepth(edge, x - 1.0, z, r);
            final double gz = riverSplitDepth(edge, x, z + 1.0, r) - riverSplitDepth(edge, x, z - 1.0, r);
            final double gl = Math.hypot(gx, gz);
            if (gl < 1.0E-6) continue;
            final double nx = gx / gl, nz = gz / gl;
            final double into = flow.x * nx + flow.z * nz;
            if (into <= 0.0) continue;
            final double near = Mth.clamp(1.0 + depth / RIVER_SPLIT_FLOW_REACH, 0.0, 1.0);
            final double fx = flow.x - near * into * nx, fz = flow.z - near * into * nz;
            final double fl = Math.hypot(fx, fz);
            if (fl < 1.0E-6) continue;
            final double speed = flow.horizontalDistance();
            return new net.minecraft.world.phys.Vec3(fx / fl * speed, flow.y, fz / fl * speed);
        }
        return flow;
    }

    private static final double ISLE_MIN_HALF = 5.0;
    private static final int ISLE_STEP = 10;
    private static final int ISLE_END_NODES = 8;
    private static final double ISLE_LENGTH = 2.0;
    private static final double ISLE_WIDTH = 0.36, ISLE_WIDTH_MORE = 0.12;
    private static final double ISLE_OFF = 0.2;
    private static final double ISLE_RISE = 0.4;
    private static final int ISLE_TOP = 2;
    private static final double ISLE_SHOAL = 0.6;
    private static final double ISLE_BAR = 2.0;
    private static final double ISLE_FLOW_REACH = 6.0, ISLE_FLOW_TURN = 0.8;
    private static final double ISLE_NONE = -1.0E9;

    private static double[] isles(WatershedPath p) {
        final double chance = Config.MOUNTAIN_RIVER_ISLANDS.get().chance;
        final double[] known = p.isles;
        if (known != null && known[0] == chance) return known;
        double[] out = { chance };
        final int n = p.validNodeCount;
        int free = ISLE_END_NODES;
        for (int m = ISLE_END_NODES; chance > 0.0 && m < n - ISLE_END_NODES; m += ISLE_STEP) {
            final long h = isleHash(p, m);
            if ((h >>> 11) * 0x1.0p-53 >= chance) continue;
            final double half = ISLE_LENGTH * p.segmentWidths[m] / WatershedPath.NODE_SPACING;
            final double middle = m + (((h >>> 3) & 0xFFL) / 255.0 - 0.5) * 0.5 * ISLE_STEP;
            final int lo = (int) Math.floor(middle - half) - 2, hi = (int) Math.ceil(middle + half) + 2;
            if (lo < free || hi > n - 1 - ISLE_END_NODES || !isleReach(p, lo, hi)) continue;
            out = java.util.Arrays.copyOf(out, out.length + 4);
            out[out.length - 4] = middle;
            out[out.length - 3] = half;
            out[out.length - 2] = ((h & 1L) == 0L ? 1.0 : -1.0) * ISLE_OFF * (0.3 + 0.7 * ((h >>> 20) & 0xFFL) / 255.0);
            out[out.length - 1] = ISLE_WIDTH + ISLE_WIDTH_MORE * ((h >>> 30) & 0xFFL) / 255.0;
            free = hi + 2;
            com.AdamNew.dynamicwaters.terrain.WatershedStats.mountainIsles.increment();
        }
        p.isles = out;
        return out;
    }

    private static boolean isleReach(WatershedPath p, int lo, int hi) {
        final boolean tunnels = Config.MOUNTAIN_RIVER_TUNNELS.get();
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int k = lo; k <= hi; k++) {
            if (p.segmentWidths[k] < ISLE_MIN_HALF) return false;
            if (tunnels && roofedNode(p, k)) return false;
            if (k < hi && (WatershedPath.isFall(p.segmentsY, k) || Math.abs(p.segmentsY[k + 1] - p.segmentsY[k]) > 1)) {
                return false;
            }
            low = Math.min(low, p.segmentsY[k]);
            high = Math.max(high, p.segmentsY[k]);
        }
        return high - low <= 1;
    }

    private static long isleHash(WatershedPath p, int m) {
        long h = WORLD_SEED ^ 0x15E1A7D5L;
        h = it.unimi.dsi.fastutil.HashCommon.mix(h + Math.round(p.segmentsX[0]));
        h = it.unimi.dsi.fastutil.HashCommon.mix(h + Math.round(p.segmentsZ[0]));
        return it.unimi.dsi.fastutil.HashCommon.mix(h + m);
    }

    private static double isleDepth(WatershedPath p, WatershedPath.RiverNodeData data, double chanW, double x, double z,
            double[] near) {
        final double[] isles = isles(p);
        double best = ISLE_NONE;
        for (int i = 1; i + 3 < isles.length; i += 4) {
            final double half = isles[i + 1];
            final double u = (data.along - isles[i]) / half;
            final double past = (Math.abs(u) - 1.0) * half * WatershedPath.NODE_SPACING;
            if (past > ISLE_FLOW_REACH + chanW) continue;
            final double side = data.lateral - isles[i + 2] * chanW;
            final double across = Math.abs(side);
            final double depth;
            if (past >= 0.0) {
                depth = -Math.hypot(across, past);
            } else {
                final double round = 1.0 - u * u;
                final double ragged = 1.0 + 0.2 * RIVER_BED_NOISE.getValue(x / 9.0 + 41.0, z / 9.0 - 17.0);

                depth = isles[i + 3] * chanW * ragged * (u > 0.0 ? Math.sqrt(round) : Math.pow(round, 1.4)) - across - 0.5;
            }
            if (depth > best) {
                best = depth;
                if (near != null) {
                    near[0] = u;
                    near[1] = side;
                }
            }
        }
        return best;
    }

    private static net.minecraft.world.phys.Vec3 aroundIsle(WatershedPath p, WatershedPath.RiverNodeData data, double x, double z,
            net.minecraft.world.phys.Vec3 flow) {
        if (flow.lengthSqr() < 1.0E-6 || data.flowDir.lengthSqr() < 1.0E-6 || isles(p).length < 5) return flow;
        final double[] near = new double[2];
        final double isle = isleDepth(p, data, channelFullWidth(data, x, z), x, z, near);

        if (isle <= -ISLE_FLOW_REACH || isle > 0.0 || near[0] < 0.0) return flow;

        final double push = ISLE_FLOW_TURN * (1.0 + isle / ISLE_FLOW_REACH) * (near[1] >= 0.0 ? 1.0 : -1.0);
        final double speed = flow.horizontalDistance();
        final double fx = flow.x - data.flowDir.z * push * speed, fz = flow.z + data.flowDir.x * push * speed;
        final double fl = Math.hypot(fx, fz);
        if (fl < 1.0E-6) return flow;
        return new net.minecraft.world.phys.Vec3(fx / fl * speed, flow.y, fz / fl * speed);
    }

    private static final double GORGE_FROM = 76.0;
    private static final double GORGE_RAMP = 10.0;

    private static final double GORGE_GRADE_SLOT = 5.0;
    private static final double GORGE_GRADE_TERRACED = 2.2;
    private static final double GORGE_BENCH_RISE = 20.0;
    private static final double GORGE_BENCH_MAX = 9.0;
    private static final double GORGE_BENCH_WARP = 6.0;
    private static final int GORGE_BAND_MIN = 3;
    private static final int GORGE_BAND_MAX = 8;
    private static final double GORGE_WARP = 3.0;

    private static final double GORGE_STEEP_RUN = 0.4;

    private static final double GORGE_ROUGH = 1.2;

    private static final double GORGE_COVE = 6.0, GORGE_COVE_SCALE = 0.035, GORGE_TALUS = 0.9;

    private static final double GORGE_RIM_HIGH = 12.0, GORGE_RIM_BACK = 6.0;

    private static final double GORGE_STRIP_MAX = 3.0;

    private static final double GORGE_REACH = 48.0;

    private static final double GORGE_HOLD = 4.0;

    private static final double GORGE_SEAL = 2.0;

    private static double gorgeClimb(double riverDepth, double ground, int base) {
        return Math.max(riverDepth, (ground - base) * 1.1 + 6.0);
    }

    private static final double BEACH_MIN = 1.0, BEACH_MORE = 1.6, BEACH_BED_IN = 3.0;

    private static final double BEACH_WATER_MIN = 1.0;

    private static final double BEACH_STEPS = 4.0;

    private static final double BEACH_RIM = 5.0;
    private static final int BEACH_RIM_RISE = 4;

    private static final double BEACH_EDGE_OUT = 1.0;

    public static final byte BEACH_SHORE = 1, BEACH_BED = 2, BEACH_TOP = 3, BEACH_EDGE = 4;

    public static final byte BEACH_TUFT = 5, BEACH_PUDDLE = 6;

    public static final byte BEACH_DEEP = 7;

    public static double beachWidth(double x, double z) {
        return BEACH_MIN + BEACH_MORE * (0.5 + 0.5 * RIVER_BED_NOISE.getValue(x * 0.045 + 61.0, z * 0.045 - 29.0));
    }

    private static double bankShelf(WatershedPath path, WatershedPath.RiverNodeData data, double gorge, int seaLevel,
            double x, double z) {
        if (!Config.MOUNTAIN_RIVER_SHELF.get() || data.bankFloor != Integer.MIN_VALUE || data.beyondEnd
                || data.y <= seaLevel - 1) {
            return 0.0;
        }
        final double portal = Config.MOUNTAIN_RIVER_TUNNELS.get()
                ? Mth.clamp((roofDepth(data.width) - gorge) / SHELF_PORTAL, 0.0, 1.0) : 1.0;
        if (portal <= 0.0) return 0.0;
        final int[] ys = path.segmentsY;
        final int count = Math.min(Math.min(path.nodeCount, ys.length), path.segmentsX.length);
        if (count <= 0) return 0.0;
        final int i = Mth.clamp(data.nodeIndex, 0, count - 1);
        if (data.y != ys[i]) return 0.0;

        final int span = (int) Math.ceil(SHELF_STEP_CLEAR / WatershedPath.NODE_SPACING) + 2;
        double near = SHELF_STEP_CLEAR;
        for (int k = 1; k <= span && i + k < count; k++) {
            if (ys[i + k] != data.y) {
                near = Math.min(near, stepDistance(path, i + k - 1, i + k, x, z));
                break;
            }
        }
        for (int k = 1; k <= span && i - k >= 0; k++) {
            if (ys[i - k] != data.y) {
                near = Math.min(near, stepDistance(path, i - k + 1, i - k, x, z));
                break;
            }
        }
        final double t = Mth.clamp((near - SHELF_STEP_NEAR) / (SHELF_STEP_CLEAR - SHELF_STEP_NEAR), 0.0, 1.0);
        return portal * t * t * (3.0 - 2.0 * t);
    }

    private static double stepDistance(WatershedPath path, int a, int b, double x, double z) {
        final double mx = 0.5 * (path.segmentsX[a] + path.segmentsX[b]), mz = 0.5 * (path.segmentsZ[a] + path.segmentsZ[b]);
        return Math.hypot(x - mx, z - mz);
    }

    private static double shelfWidth(double x, double z) {
        final double v = RIVER_BED_NOISE.getValue((x + 1733.0) * SHELF_NOISE, (z - 911.0) * SHELF_NOISE);
        return SHELF_LEAST + (SHELF_MOST - SHELF_LEAST) * Mth.clamp(0.5 + 0.5 * v, 0.0, 1.0);
    }

    private static double shelfMove(double dOut, double shelfOut, double outerReach) {
        final double from = Math.min(shelfOut + SHELF_HOLD, 0.5 * (shelfOut + outerReach));
        if (dOut <= from) return 1.0;
        if (dOut >= outerReach) return 0.0;
        return (outerReach - dOut) / (outerReach - from);
    }

    public static double beachBedIn() {
        return BEACH_BED_IN;
    }

    public static double beachEdgeOut() {
        return BEACH_EDGE_OUT;
    }

    public static double beachRim() {
        return BEACH_RIM;
    }

    public static int beachRimRise() {
        return BEACH_RIM_RISE;
    }

    public static double riverNoise(double x, double z) {
        return RIVER_BED_NOISE.getValue(x, z);
    }

    private static final double VALLEY_FLOOD = 0.8, VALLEY_FLOOD_MIN = 3.0;

    private static final double VALLEY_FOOT = 0.3, VALLEY_BOW = 0.007, VALLEY_SPAN = 70.0;
    private static final double VALLEY_WALL_AT = 96.0, VALLEY_WALL_DEPTH = 64.0;
    static final double VALLEY_REACH = VALLEY_WALL_AT + GORGE_REACH + GORGE_ROUGH;

    private static final double VALLEY_WARP = 6.0, VALLEY_ROUGH = 1.0;

    private static final double VALLEY_SPUR = 2.0, VALLEY_SPUR_HOLD = 1.5;

    private static final double VALLEY_STREAMS = 0.4;

    private static int valleyStreams(int threshold) {
        return com.AdamNew.dynamicwaters.terrain.LowlandCut.anyValley()
                ? Math.max(4, (int) Math.round(threshold * VALLEY_STREAMS)) : threshold;
    }

    private static int valleyStreamLevel(WatershedContext ctx) {
        final WatershedPath p = ctx.bestPath;
        final int i = ctx.bestNodeIndex;
        if (p == null || i < 0 || i >= p.validNodeCount) return ctx.bestY;
        int y = Math.max(ctx.bestY, p.segmentsY[i]);
        if (i > 0) y = Math.max(y, p.segmentsY[i - 1]);
        if (i + 1 < p.validNodeCount) y = Math.max(y, p.segmentsY[i + 1]);
        return y;
    }

    private static final double VALLEY_SKIN = 4.0;

    private static boolean naturalValleys() {
        return com.AdamNew.dynamicwaters.river.RiverNetworkBuilder.style() == Config.LowlandRiverStyle.REALISTIC;
    }

    public static double valleyReach() {
        return naturalValleys() ? NATURAL_VALLEY_REACH : VALLEY_REACH;
    }

    private static double naturalValleyRise(double x, double z, double d, double halfWidth, double groundOver,
            double climbOver) {
        final double flood = Math.max(NATURAL_FLOOD_MIN, NATURAL_FLOOD * halfWidth)
                * (1.0 + 0.5 * RIVER_BED_NOISE.getValue(x * 0.013 - 31.0, z * 0.013 + 17.0));
        if (d < flood) return 1.0;
        final double gorge = smoothStep((RIVER_BED_NOISE.getValue(x * 0.004 + 913.0, z * 0.004 - 271.0) - NATURAL_GORGE_FROM)
                / NATURAL_GORGE_RAMP);
        final double bank = NATURAL_BANK * (0.5 + 0.5 * RIVER_BED_NOISE.getValue(x * 0.05 - 140.0, z * 0.05 + 77.0))
                + (NATURAL_GORGE_BANK - NATURAL_BANK) * gorge;
        final double bankWidth = bank / NATURAL_BANK_STEEP;
        final double b = d - flood;
        if (b < bankWidth) return 1.0 + bank * b / Math.max(1.0E-9, bankWidth);
        final double e = Math.max(0.0, Math.min(d, NATURAL_WALL_AT) - flood - bankWidth);
        double rise = 1.0 + bank + NATURAL_FOOT * e + NATURAL_BOW * e * e;
        final double rough = 0.7 * RIVER_BED_NOISE.getValue(x * 0.09 + 300.0, z * 0.09 - 300.0)
                + 0.3 * RIVER_BED_NOISE.getValue(x * 0.27 - 500.0, z * 0.27 + 500.0);
        rise += VALLEY_ROUGH * rough * Math.min(1.0, rise / 12.0);
        if (d <= NATURAL_WALL_AT) return rise;
        return gorgeWallY(x, z, d - NATURAL_WALL_AT, (int) Math.floor(groundOver), (int) Math.floor(rise),
                gorgeClimb(VALLEY_WALL_DEPTH, climbOver, (int) Math.floor(rise)));
    }

    private static double smoothStep(double t) {
        final double c = Mth.clamp(t, 0.0, 1.0);
        return c * c * (3.0 - 2.0 * c);
    }

    private static final double NATURAL_FLOOD = 1.0, NATURAL_FLOOD_MIN = 4.0;
    private static final double NATURAL_BANK = 3.0, NATURAL_GORGE_BANK = 24.0, NATURAL_BANK_STEEP = 2.5;
    private static final double NATURAL_GORGE_FROM = 0.45, NATURAL_GORGE_RAMP = 0.25;
    private static final double NATURAL_FOOT = 0.15, NATURAL_BOW = 0.0022;
    private static final double NATURAL_WALL_AT = 200.0;
    static final double NATURAL_VALLEY_REACH = NATURAL_WALL_AT + GORGE_REACH + GORGE_ROUGH;

    private static double valleyRiseLeast(double dOut, double halfWidth) {
        final double d = Math.max(0.0, dOut - VALLEY_WARP * NOISE_MOST * Math.min(1.0, dOut / 8.0));
        final double wide = 1.0 + 0.5 * NOISE_MOST;
        if (naturalValleys()) {
            final double e = Math.min(d, NATURAL_WALL_AT) - Math.max(NATURAL_FLOOD_MIN, NATURAL_FLOOD * halfWidth) * wide;
            return e <= 0.0 ? 0.0 : 1.0 + NATURAL_FOOT * e + NATURAL_BOW * e * e
                    - NATURAL_BANK * 0.5 * (NOISE_MOST - 1.0) - VALLEY_ROUGH * NOISE_MOST;
        }
        final double e = Math.min(d, VALLEY_WALL_AT) - Math.max(VALLEY_FLOOD_MIN, VALLEY_FLOOD * halfWidth) * wide;
        if (e <= 0.0) return 0.0;
        final double low = Math.min(e, VALLEY_SPAN);
        return 1.0 + VALLEY_FOOT * low + VALLEY_BOW * low * low - VALLEY_ROUGH * NOISE_MOST;
    }

    private static final double NOISE_MOST = 1.1;

    private static double valleyRise(double x, double z, double dOut, double halfWidth, double groundOver,
            double climbOver) {
        final double warp = VALLEY_WARP * RIVER_BED_NOISE.getValue(x * 0.021 + 77.7, z * 0.021 - 55.5)
                * Math.min(1.0, dOut / 8.0);
        final double d = Math.max(0.0, dOut + warp);
        if (d >= valleyReach()) return Double.MAX_VALUE;
        if (d < 1.0) return 0.0;
        if (naturalValleys()) return naturalValleyRise(x, z, d, halfWidth, groundOver, climbOver);
        final double flood = Math.max(VALLEY_FLOOD_MIN, VALLEY_FLOOD * halfWidth)
                * (1.0 + 0.5 * RIVER_BED_NOISE.getValue(x * 0.013 - 31.0, z * 0.013 + 17.0));
        if (d < flood) return 1.0;
        final double e = Math.max(0.0, Math.min(d, VALLEY_WALL_AT) - flood);
        final double low = Math.min(e, VALLEY_SPAN);
        double rise = 1.0 + VALLEY_FOOT * low + VALLEY_BOW * low * low;
        if (e > VALLEY_SPAN) rise += (VALLEY_FOOT + 2.0 * VALLEY_BOW * VALLEY_SPAN) * (e - VALLEY_SPAN);
        final double rough = 0.7 * RIVER_BED_NOISE.getValue(x * 0.09 + 300.0, z * 0.09 - 300.0)
                + 0.3 * RIVER_BED_NOISE.getValue(x * 0.27 - 500.0, z * 0.27 + 500.0);
        rise += VALLEY_ROUGH * rough * Math.min(1.0, rise / 12.0);
        if (d <= VALLEY_WALL_AT) return rise;

        return gorgeWallY(x, z, d - VALLEY_WALL_AT, (int) Math.floor(groundOver), (int) Math.floor(rise),
                gorgeClimb(VALLEY_WALL_DEPTH, climbOver, (int) Math.floor(rise)));
    }

    private static final class GorgeProfile {
        static final int MAX_BENCHES = 16;
        double floor, floorRise, grade, rough;

        double rimFrom, rimHigh;
        int benches;
        final double[] benchH = new double[MAX_BENCHES], benchW = new double[MAX_BENCHES], benchT = new double[MAX_BENCHES];

        boolean lastSteep;

        double setback(double h) {
            if (h <= 0.0) return 0.0;
            if (h <= floorRise) return floor * h / floorRise;
            double d = floor + (h - floorRise) / grade;
            for (int b = 0; b < benches; b++) {
                final double t = Mth.clamp((h - benchH[b]) / benchT[b] + 0.5, 0.0, 1.0);
                d += benchW[b] * t * t * (3.0 - 2.0 * t);
            }
            if (h > rimFrom) {
                final double t = Math.min(1.0, (h - rimFrom) / rimHigh);
                d += GORGE_RIM_BACK * t * t;
            }
            return d;
        }
    }

    private static final ThreadLocal<GorgeProfile> GORGE_PROFILE = ThreadLocal.withInitial(GorgeProfile::new);

    private static int gorgeWallY(double x, double z, double dOut, int originalY, int waterY, double depth) {
        return gorgeWallY(x, z, dOut, originalY, waterY, depth, 0.0);
    }

    private static int gorgeWallY(double x, double z, double dOut, int originalY, int waterY, double depth, double mouth) {
        final GorgeProfile p = GORGE_PROFILE.get();
        p.lastSteep = false;
        final double style = Math.max(mouth, Mth.clamp(
                0.65 + 0.9 * RIVER_BED_NOISE.getValue(x * 0.004 + 1234.5, z * 0.004 - 987.6), 0.0, 1.0));
        p.rough = GORGE_ROUGH * (0.7 * RIVER_BED_NOISE.getValue(x * 0.12 + 300.0, z * 0.12 - 300.0)
                + 0.3 * RIVER_BED_NOISE.getValue(x * 0.33 - 500.0, z * 0.33 + 500.0));

        final double in = Mth.clamp(0.4 + 0.9 * RIVER_BED_NOISE.getValue(x * GORGE_COVE_SCALE + 71.0, z * GORGE_COVE_SCALE - 23.0),
                0.0, 1.0);
        final double cove = GORGE_COVE * in * in * (3.0 - 2.0 * in);
        final double d = dOut + p.rough - cove;
        if (d >= GORGE_REACH) return originalY;

        p.floor = Math.max(1.0, GORGE_STRIP_MAX
                * Mth.clamp(-0.1 + style + 0.4 * RIVER_BED_NOISE.getValue(x * 0.05 - 40.0, z * 0.05 + 40.0), 0.0, 1.0));
        p.floorRise = 1.0;

        p.benches = 0;
        double benchSum = 0.0, rise = 0.0;
        for (int b = 0; b < GorgeProfile.MAX_BENCHES; b++) {
            rise += GORGE_BENCH_RISE * (0.7 + 0.6 * ((gorgeHash(b, 0x2545F4914F6CDD1DL) >>> 11) * 0x1.0p-53));
            final double h = rise + GORGE_BENCH_WARP * RIVER_BED_NOISE.getValue(x * 0.015 + b * 41.3, z * 0.015 - b * 23.9);
            if (h >= depth) break;
            final double w = Mth.clamp(style * (1.5 + 6.0 * (0.5 + 0.5
                    * RIVER_BED_NOISE.getValue(x * 0.025 - b * 17.7, z * 0.025 + b * 29.1))), 0.0, GORGE_BENCH_MAX);
            p.benchH[p.benches] = Math.max(p.floorRise + 2.0, h);
            p.benchW[p.benches] = w;
            p.benchT[p.benches] = 2.5 + 2.5 * style;
            p.benches++;
            benchSum += w;
        }

        final double room = GORGE_REACH - 4.0 - p.floor - GORGE_RIM_BACK;
        if (benchSum > 0.5 * room) {
            final double k = 0.5 * room / benchSum;
            for (int b = 0; b < p.benches; b++) p.benchW[b] *= k;
            benchSum *= k;
        }
        p.grade = Math.max(Mth.lerp(style, GORGE_GRADE_SLOT, GORGE_GRADE_TERRACED),
                (depth - p.floorRise) / Math.max(4.0, room - benchSum));

        final int hMax = originalY - waterY;

        p.rimHigh = Math.max(1.0, Math.min(GORGE_RIM_HIGH, 0.5 * hMax));
        p.rimFrom = hMax - p.rimHigh;
        int h = 0;
        while (h < hMax && p.setback(h + 1) <= d) h++;
        if (h >= hMax) return originalY;
        p.lastSteep = p.setback(h + 1) - p.setback(h) < GORGE_STEEP_RUN;

        final int talus = Math.min(hMax, (int) Math.floor(GORGE_TALUS * Math.min(dOut + p.rough - 1.0, cove)));
        if (talus > h) {
            h = talus;
            p.lastSteep = false;
        }
        return waterY + h;
    }

    public static final double LOWLAND_CORRIDOR_REACH = GORGE_REACH + GORGE_ROUGH + BEACH_MIN + BEACH_MORE + 1.0;

    public static double lowlandCorridorReach() {
        return com.AdamNew.dynamicwaters.terrain.LowlandCut.anyValley() ? valleyReach() + VALLEY_WARP + 1.0
                : LOWLAND_CORRIDOR_REACH;
    }

    private static final ThreadLocal<double[]> CUT_SHARES = ThreadLocal.withInitial(() -> new double[2]);

    private static final double CUT_ALONG_STEP = 12.0, CUT_ALONG_SOFT = 12.0;

    private record CutAlong(com.AdamNew.dynamicwaters.river.RiverPathFractal of, float[] samples) {
    }

    private static float[] cutAlong(com.AdamNew.dynamicwaters.river.RiverGraphEdge path,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final com.AdamNew.dynamicwaters.river.RiverPathFractal course = path.fractal();
        if (path.cutAlong instanceof CutAlong c && c.of() == course) return c.samples();
        final double[] seg = course.segments;
        final java.util.ArrayList<double[]> points = new java.util.ArrayList<>();
        double carry = 0.0;
        for (int k = 0; k + 3 < seg.length; k += 2) {
            final double ax = seg[k], az = seg[k + 1], bx = seg[k + 2], bz = seg[k + 3];
            final double len = Math.sqrt((bx - ax) * (bx - ax) + (bz - az) * (bz - az));
            double t = carry;
            while (t <= len) {
                final double f = len > 0.0 ? t / len : 0.0;
                points.add(new double[] {ax + (bx - ax) * f, az + (bz - az) * f});
                t += CUT_ALONG_STEP;
            }
            carry = t - len;
        }
        if (seg.length >= 2) points.add(new double[] {seg[seg.length - 2], seg[seg.length - 1]});
        final float[] out = new float[points.size() * 4];
        final double[] s = new double[2];
        for (int i = 0; i < points.size(); i++) {
            final double px = points.get(i)[0], pz = points.get(i)[1];
            com.AdamNew.dynamicwaters.terrain.LowlandCut.shares(px, pz, coarseGroundAt(px, pz, generator, randomState),
                    generator, randomState, s);
            out[i * 4] = (float) px;
            out[i * 4 + 1] = (float) pz;
            out[i * 4 + 2] = (float) s[0];
            out[i * 4 + 3] = (float) s[1];
        }
        path.cutAlong = new CutAlong(course, out);
        return out;
    }

    public static void cutSharesAt(com.AdamNew.dynamicwaters.river.RiverGraphEdge path, double x, double z,
            double onX, double onZ, double riverGround, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState, double[] out) {
        if (generator == null || randomState == null || !com.AdamNew.dynamicwaters.terrain.LowlandCut.settings().mixed()) {
            com.AdamNew.dynamicwaters.terrain.LowlandCut.shares(onX, onZ, riverGround, generator, randomState, out);
            return;
        }
        final float[] s = cutAlong(path, generator, randomState);
        final int n = s.length / 4;
        if (n == 0) {
            com.AdamNew.dynamicwaters.terrain.LowlandCut.shares(onX, onZ, riverGround, generator, randomState, out);
            return;
        }
        double nearest = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            final double dx = s[i * 4] - x, dz = s[i * 4 + 1] - z;
            nearest = Math.min(nearest, dx * dx + dz * dz);
        }
        nearest = Math.sqrt(nearest);
        double sum = 0.0, valley = 0.0, tunnel = 0.0;
        for (int i = 0; i < n; i++) {
            final double dx = s[i * 4] - x, dz = s[i * 4 + 1] - z;
            final double far = (Math.sqrt(dx * dx + dz * dz) - nearest) / CUT_ALONG_SOFT;
            if (far > 3.0) continue;
            final double w = Math.exp(-far * far);
            sum += w;
            valley += w * s[i * 4 + 2];
            tunnel += w * s[i * 4 + 3];
        }
        valley /= sum;
        tunnel /= sum;

        if (tunnel >= 0.5) {
            out[0] = 0.0;
            out[1] = 1.0;
        } else {
            out[0] = tunnel > 0.0 ? Math.min(1.0, valley / (1.0 - tunnel)) : valley;
            out[1] = 0.0;
        }
    }

    public static double cutGorgeAt(double x, double z, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (com.AdamNew.dynamicwaters.terrain.LowlandCut.allValley()) return 0.0;
        if (!com.AdamNew.dynamicwaters.terrain.LowlandCut.settings().mixed() || generator == null || randomState == null) {
            return 1.0;
        }
        final double[] s = CUT_SHARES.get();
        com.AdamNew.dynamicwaters.terrain.LowlandCut.shares(x, z, coarseGroundAt(x, z, generator, randomState),
                generator, randomState, s);
        return 1.0 - s[0] - s[1];
    }
    public static final double LOWLAND_FALL_MIN = 6.0;

    private static final double GORGE_RIM_OUTLET = 0.5;
    private static final double GORGE_RIM_OUTLET_MIN = 2.5;
    private static final double GORGE_RIM_FUNNEL = 2.0;
    private static final double GORGE_RIM_FUNNEL_MIN = 8.0;

    private static int rimLevel(WatershedPath path, int node, int seaLevel) {
        int k = node;
        while (k < path.nodeCount && path.segmentsY[k] <= seaLevel + 1) k++;
        if (k >= path.nodeCount) return Integer.MIN_VALUE;
        final int lip = path.segmentsY[k];
        return lip >= seaLevel + 1 + LOWLAND_FALL_MIN ? lip : Integer.MIN_VALUE;
    }

    private static double rimDistance(WatershedPath path, int node, double x, double z, int seaLevel, double reach) {
        if (path.segmentsY[node] <= seaLevel + 1) return Double.NaN;
        final int span = (int) Math.ceil(reach / WatershedPath.NODE_SPACING) + 1;
        int k = node;
        while (k > 0 && node - k <= span && path.segmentsY[k - 1] > seaLevel + 1) k--;
        if (k == 0 || node - k > span || path.segmentsY[k] < seaLevel + 1 + LOWLAND_FALL_MIN) return Double.NaN;

        double t = 0.0;
        if (node + 1 < path.validNodeCount) {
            final double dx = path.segmentsX[node + 1] - path.segmentsX[node];
            final double dz = path.segmentsZ[node + 1] - path.segmentsZ[node];
            final double len2 = dx * dx + dz * dz;
            if (len2 > 0.0) t = Mth.clamp(((x - path.segmentsX[node]) * dx + (z - path.segmentsZ[node]) * dz) / len2, 0.0, 1.0);
        }
        final double d = (node - k + t) * WatershedPath.NODE_SPACING;
        return d <= reach ? d : Double.NaN;
    }

    private static double funnelDistance(WatershedPath path, int node, int start, double x, double z, double reach) {
        if (node < start) return Double.NaN;
        double t = 0.0;
        if (node + 1 < path.validNodeCount) {
            final double dx = path.segmentsX[node + 1] - path.segmentsX[node];
            final double dz = path.segmentsZ[node + 1] - path.segmentsZ[node];
            final double len2 = dx * dx + dz * dz;
            if (len2 > 0.0) t = Mth.clamp(((x - path.segmentsX[node]) * dx + (z - path.segmentsZ[node]) * dz) / len2, 0.0, 1.0);
        }
        final double d = (node - start + t) * WatershedPath.NODE_SPACING;
        return d <= reach ? d : Double.NaN;
    }

    private static final double RAVINE_SINK = 4.0;
    private static final int RAVINE_BACK = 15;
    private static final int RAVINE_POOL = 5;
    private static final int RAVINE_FALL_MIN = 3;
    private static final double RAVINE_GRADE = 1.0;
    private static final double RAVINE_FALL_GRADE = 2.5;
    private static final double RAVINE_BANK = 3.0;
    private static final double RAVINE_LEDGE = 2.0;
    private static final double RAVINE_LEDGE_SPREAD = 1.0;
    private static final double RAVINE_SIDE = 30.0;

    private static int ravineSideMeets(int side, double out, int ground) {
        if (side >= ground) return side;
        final double t = Mth.clamp(out / RAVINE_SIDE, 0.0, 1.0);
        return side + (int) Math.floor((ground - side) * t * t * t);
    }

    private static final int RAVINE_RIM_HOLD = 1;
    private static final double RAVINE_RIM = 3.0;

    private static final double RAVINE_NEAR = 2.0;

    private static final int RAVINE_RIM_BUILD = 3;

    private static final double RAVINE_BEND = 2.0;
    private static final double RAVINE_BEND_IN = 8.0;
    private static final double RAVINE_ROUGH = 1.2;
    private static final double RAVINE_ROUGH_SCALE = 0.08;
    private static final double RAVINE_LIP_ROUGH = 0.5;

    private static final double RAVINE_CURVE = 6.0;
    private static final double RAVINE_CURVE_FULL = 40.0;
    private static final double RAVINE_CURVE_WAVE = 44.0;
    private static final double RAVINE_CURVE_OUT = 16.0;
    private static final double RAVINE_MAX = 64.0;

    private static final double RAVINE_WATER_MIN = 2.0;

    private static final double RAVINE_MAX_PAST_HEAD = 128.0;

    private static final int RAVINE_LAST = 8;
    private static final double RAVINE_INTO = 8.0;

    private static final double RAVINE_EARLY_FALL = 8.0;

    static final class Ravine {
        final double px, pz, ux, uz, length, width;

        final int start, top;

        final double[] from;
        final int[] level;

        final double curveAmp, curvePhase;

        Ravine(double px, double pz, double ux, double uz, double length, double width, int start, int top,
                double[] from, int[] level, double curveAmp, double curvePhase) {
            this.px = px;
            this.pz = pz;
            this.ux = ux;
            this.uz = uz;
            this.length = length;
            this.width = width;
            this.start = start;
            this.top = top;
            this.from = from;
            this.level = level;
            this.curveAmp = curveAmp;
            this.curvePhase = curvePhase;
        }

        double curve(double along) {
            return ravineCurve(curveAmp, curvePhase, along, length);
        }

        double lateral(double ox, double oz, double along) {
            return ox * uz - oz * ux - curve(along);
        }

        double centre(double along) {
            return curve(along) + RAVINE_BEND * ravineSway(along, length) * RIVER_BED_NOISE.getValue(
                    (px + ux * along) * 0.06 + 71.0, (pz + uz * along) * 0.06 - 29.0);
        }

        double across(double x, double z, double ox, double oz, double along) {
            final double bend = RAVINE_BEND * ravineSway(along, length) * RIVER_BED_NOISE.getValue(
                    (px + ux * along) * 0.06 + 71.0, (pz + uz * along) * 0.06 - 29.0);
            return Math.max(0.0, Math.abs(lateral(ox, oz, along) - bend) + RAVINE_ROUGH
                    * RIVER_BED_NOISE.getValue(x * RAVINE_ROUGH_SCALE - 13.0, z * RAVINE_ROUGH_SCALE + 57.0));
        }

        int poolLevel(double x, double z, double along) {
            return levelAt(along + RAVINE_LIP_ROUGH * RIVER_BED_NOISE.getValue(x * 0.27 + 31.0, z * 0.27 - 83.0));
        }

        int waterAt(double x, double z) {
            final double ox = x - px, oz = z - pz;
            final double along = ox * ux + oz * uz;
            if (along < -RAVINE_NEAR || along > length + RAVINE_INTO || across(x, z, ox, oz, along) >= width) {
                return Integer.MIN_VALUE;
            }
            return poolLevel(x, z, along);
        }

        int levelAt(double t) {
            int i = from.length - 1;
            while (i > 0 && t < from[i]) i--;
            return level[i];
        }

        int fallenLevel(double x, double z, double along, int ground, int bowl) {
            final double t = along + RAVINE_LIP_ROUGH * RIVER_BED_NOISE.getValue(x * 0.27 + 31.0, z * 0.27 - 83.0);
            int i = from.length - 1;
            while (i > 0 && t < from[i]) i--;
            if (i + 1 >= from.length || from[i + 1] - t > RAVINE_EARLY_FALL) return Integer.MIN_VALUE;
            for (int j = i + 1; j < level.length; j++) {
                if (level[j] - bowl <= ground) return level[j];
            }
            return Integer.MIN_VALUE;
        }

        double sideLine(double t) {
            int j = from.length - 1;
            while (j > 0 && t < from[j]) j--;
            double line = j == 0 ? top : level[j];
            for (int i = 0; i < j; i++) {
                line = Math.max(line, (i == 0 ? top : level[i]) - RAVINE_FALL_GRADE * (t - from[i + 1]));
            }
            return line;
        }
    }

    private static final Ravine NO_RAVINE = new Ravine(0, 0, 0, 0, 0, 0, 0, 0, new double[] { 0.0 }, new int[] { 0 }, 0, 0);

    private static double ravineCurve(double amp, double phase, double along, double length) {
        if (amp <= 0.0) return 0.0;
        return amp * ravineSway(along, length) * Math.sin(2.0 * Math.PI * along / RAVINE_CURVE_WAVE + phase);
    }

    private static double ravineSway(double along, double length) {
        final double in = Mth.clamp(along / RAVINE_BEND_IN, 0.0, 1.0);
        final double out = Mth.clamp((length - along) / RAVINE_CURVE_OUT, 0.0, 1.0);
        return in * in * (3.0 - 2.0 * in) * out * out * (3.0 - 2.0 * out);
    }

    private static boolean feedsDelta(WatershedPath path,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (path.deltaFed != 0) return path.deltaFed == 2;
        final boolean fed = walksToDelta(path, new java.util.ArrayList<>(), generator, level, randomState);
        path.deltaFed = (byte) (fed ? 2 : 1);
        return fed;
    }

    private static boolean walksToDelta(WatershedPath path, java.util.List<WatershedLake> through,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        WatershedPath p = path;
        for (int guard = 0; guard < 64; guard++) {
            if (p.deltaFed != 0) return p.deltaFed == 2;
            if (p.hitMainRiver) return mouthInDelta(p, generator, level, randomState);
            final WatershedPath next = joins(p, generator, level, randomState);
            if (next == null) return lakeFeedsDelta(p, through, generator, level, randomState);
            p = next;
        }
        return false;
    }

    private static WatershedPath joins(WatershedPath p,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final WatershedPath down = downstreamOf(p, generator, level, randomState);
        if (down != null) return down;
        final double mx = p.segmentsX[0], mz = p.segmentsZ[0];
        final int colX = Mth.floor(mx), colZ = Mth.floor(mz);
        final int homeRx = Math.floorDiv(colX, WATERSHED_REGION_SIZE), homeRz = Math.floorDiv(colZ, WATERSHED_REGION_SIZE);
        WatershedPath best = null, after = null;
        double bestOut = DELTA_FED_JOIN, afterGap = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                final WatershedRegionData data = getWatershedRegion(homeRx + dx, homeRz + dz, generator, level, randomState);
                for (WatershedPath q : data.grid.getPathsNear(colX, colZ, homeRx + dx, homeRz + dz)) {
                    if (q == p || drainsInto(q, p) || q.validNodeCount < 1) continue;

                    final double together = 0.5 * (p.segmentWidths[0] + q.segmentWidths[0]) + DELTA_FED_JOIN * 2.0;
                    final double ex = q.segmentsX[0] - mx, ez = q.segmentsZ[0] - mz;
                    if (ex * ex + ez * ez < together * together) continue;

                    final int s = q.validNodeCount - 1;
                    final double gap = Math.hypot(q.segmentsX[s] - mx, q.segmentsZ[s] - mz);
                    if (gap < together && q.segmentsY[s] <= p.segmentsY[0] && gap < afterGap) {
                        afterGap = gap;
                        after = q;
                    }
                    final WatershedPath.RiverNodeData d = q.getClosestNodeData(mx, mz);
                    if (d.distance == Double.MAX_VALUE) continue;
                    final double out = d.distance - 0.5 * d.width;
                    if (out < bestOut) {
                        bestOut = out;
                        best = q;
                    }
                }
            }
        }
        return best != null ? best : after;
    }

    private static final double DELTA_FED_JOIN = 3.0;

    private static boolean drainsInto(WatershedPath q, WatershedPath p) {
        final double qx = q.segmentsX[0], qz = q.segmentsZ[0];
        for (int i = 1; i < p.validNodeCount; i++) {
            final double ex = p.segmentsX[i] - qx, ez = p.segmentsZ[i] - qz;
            if (ex * ex + ez * ez < 2.25) return true;
        }
        return false;
    }

    private static boolean mouthInDelta(WatershedPath p,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final double mx = p.segmentsX[0], mz = p.segmentsZ[0];
        MainRivers.findNearest(mx, mz, generator, level, randomState);
        com.AdamNew.dynamicwaters.river.RiverGraphEdge nearest = null;
        double best = DELTA_FED_REACH;
        final double[] on = new double[2];
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge e : MainRivers.riversAt(mx, mz)) {
            final double d = Math.sqrt(e.fractal().nearestPoint(mx, mz, on));
            final double out = d - waterRadiusAt(e, on[0], on[1]);
            if (out < best) {
                best = out;
                nearest = e;
            }
        }
        return nearest != null && nearest.delta();
    }

    private static final double DELTA_FED_REACH = 16.0;

    private static boolean lakeFeedsDelta(WatershedPath p, java.util.List<WatershedLake> through,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final WatershedLake lake = findLake(p.segmentsX[0], p.segmentsZ[0], generator, level, randomState, false);
        if (lake == null) return false;

        for (WatershedLake l : through) {
            if (l.waterY == lake.waterY && l.minCellX == lake.minCellX && l.minCellZ == lake.minCellZ) return false;
        }
        through.add(lake);
        final int reach = CoarseHeightField.CELL_SIZE;
        final int rx0 = Math.floorDiv(Mth.floor(lake.minX) - reach, WATERSHED_REGION_SIZE);
        final int rx1 = Math.floorDiv(Mth.floor(lake.maxX) + reach, WATERSHED_REGION_SIZE);
        final int rz0 = Math.floorDiv(Mth.floor(lake.minZ) - reach, WATERSHED_REGION_SIZE);
        final int rz1 = Math.floorDiv(Mth.floor(lake.maxZ) + reach, WATERSHED_REGION_SIZE);
        for (int rx = rx0; rx <= rx1; rx++) {
            for (int rz = rz0; rz <= rz1; rz++) {
                for (WatershedPath q : getWatershedRegion(rx, rz, generator, level, randomState).allPaths) {
                    if (q == p || q.validNodeCount < 2) continue;
                    final int s = q.validNodeCount - 1;
                    if (q.segmentsY[s] > lake.waterY || !lake.covers(q.segmentsX[s], q.segmentsZ[s])) continue;
                    if (walksToDelta(q, through, generator, level, randomState)) return true;
                }
            }
        }
        return false;
    }

    private static WatershedPath downstreamOf(WatershedPath p,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final double mx = p.segmentsX[0], mz = p.segmentsZ[0];
        final int colX = Mth.floor(mx), colZ = Mth.floor(mz);
        final int homeRx = Math.floorDiv(colX, WATERSHED_REGION_SIZE), homeRz = Math.floorDiv(colZ, WATERSHED_REGION_SIZE);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                final WatershedRegionData data = getWatershedRegion(homeRx + dx, homeRz + dz, generator, level, randomState);
                for (WatershedPath q : data.grid.getPathsNear(colX, colZ, homeRx + dx, homeRz + dz)) {
                    if (q == p) continue;
                    for (int i = 1; i < q.validNodeCount; i++) {
                        final double ex = q.segmentsX[i] - mx, ez = q.segmentsZ[i] - mz;
                        if (ex * ex + ez * ez < 2.25) return q;
                    }
                }
            }
        }
        return null;
    }

    private static Ravine ravineOf(WatershedPath path, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        Ravine r = path.ravine;
        if (r == null) {
            r = buildRavine(path, seaLevel, generator, level, randomState);
            path.ravine = r;
            labDumpRavine(path, r);
        }
        return r == NO_RAVINE ? null : r;
    }

    private static Ravine buildRavine(WatershedPath path, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        int k = 0;
        while (k < path.validNodeCount && path.segmentsY[k] <= seaLevel + 1) k++;
        if (k == 0 || k >= path.validNodeCount || path.segmentsY[k] < seaLevel + 1 + LOWLAND_FALL_MIN) return NO_RAVINE;
        final double[] on = new double[2];
        com.AdamNew.dynamicwaters.river.RiverGraphEdge river = nearestRiver(path.segmentsX[k], path.segmentsZ[k],
                generator, level, randomState, on);
        if (river == null) return NO_RAVINE;

        int start = k;
        for (int j = k + 1; j < path.validNodeCount && j <= k + RAVINE_BACK; j++) {
            final double toWater = toRiverWater(river, path.segmentsX[j], path.segmentsZ[j], generator, level, randomState, on);
            if (toWater > RAVINE_MAX - 4.0) break;
            final int a = j - 1, b = Math.min(path.validNodeCount - 1, j + 1);
            final double tx = path.segmentsX[b] - path.segmentsX[a], tz = path.segmentsZ[b] - path.segmentsZ[a];
            final double tl = Math.hypot(tx, tz);
            if (tl < 1.0E-6) break;
            final double half = 1.3 * path.segmentWidths[j] + RAVINE_RIM;
            final double jx = path.segmentsX[j], jz = path.segmentsZ[j], nx = -tz / tl * half, nz = tx / tl * half;
            final double low = Math.min(ravineWall(river, jx, jz, seaLevel, generator, level, randomState, on),
                    Math.min(ravineWall(river, jx + nx, jz + nz, seaLevel, generator, level, randomState, on),
                            ravineWall(river, jx - nx, jz - nz, seaLevel, generator, level, randomState, on)));
            if (low >= path.segmentsY[j] + RAVINE_SINK) break;
            start = j;
        }
        final double px = path.segmentsX[start], pz = path.segmentsZ[start];
        final int lip = path.segmentsY[start];

        river = nearestRiver(px, pz, generator, level, randomState, on);
        if (river == null) return NO_RAVINE;
        final double cx = on[0], cz = on[1];
        final double dc = Math.hypot(cx - px, cz - pz);
        final double out = dc - gorgeWaterRadius(river, cx, cz, generator, level, randomState);
        final boolean pastHead = Math.sqrt(river.fractal().nearestPoint(px, pz, on)) < out;
        if (out < 2.0 || out > (pastHead ? RAVINE_MAX_PAST_HEAD : RAVINE_MAX)) return NO_RAVINE;
        final double ux = (cx - px) / dc, uz = (cz - pz) / dc;

        final double curveAmp = RAVINE_CURVE * Math.min(1.0, out / RAVINE_CURVE_FULL);
        final double curvePhase = 2.0 * Math.PI * (it.unimi.dsi.fastutil.HashCommon.mix(
                Double.doubleToLongBits(px) * 31L + Double.doubleToLongBits(pz)) >>> 11) * 0x1.0p-53;

        final int n = (int) Math.ceil(out);
        final double[] wall = new double[n + 1];

        double stream = 0.0;
        for (int j = k; j <= start; j++) stream = Math.max(stream, path.segmentWidths[j]);
        final double width = Math.max(GORGE_RIM_OUTLET_MIN, stream);
        final double wx = -uz * (width + RAVINE_RIM), wz = ux * (width + RAVINE_RIM);
        for (int i = 0; i <= n; i++) {
            final double bent = ravineCurve(curveAmp, curvePhase, i, out);
            final double qx = px + ux * i + uz * bent, qz = pz + uz * i - ux * bent;
            wall[i] = Math.min(ravineWall(river, qx, qz, seaLevel, generator, level, randomState, on),
                    Math.min(ravineWall(river, qx + wx, qz + wz, seaLevel, generator, level, randomState, on),
                            ravineWall(river, qx - wx, qz - wz, seaLevel, generator, level, randomState, on)));
        }

        final int water = seaLevel - 1;
        for (int i = Math.max(1, n - RAVINE_LAST); i <= n; i++) wall[i] = Math.min(wall[i], water);
        final double[] from = new double[n + 2];
        final int[] lv = new int[n + 2];
        int pools = 1;
        lv[0] = lip;
        int w = lip;
        for (int i = 1; i <= n && w > water; i++) {
            if (wall[i] - RAVINE_SINK >= w) continue;
            double low = Double.MAX_VALUE;
            for (int j = i; j <= Math.min(n, i + RAVINE_POOL); j++) low = Math.min(low, wall[j] - RAVINE_SINK);
            final int next = Math.max(water, Math.min(w - RAVINE_FALL_MIN, Mth.floor(low)));
            if (next >= w) continue;
            from[pools] = i - 0.5;
            lv[pools++] = next;
            w = next;
        }
        if (w > water) {
            from[pools] = out - 0.5;
            lv[pools++] = water;
        }
        int top = lip;
        for (int j = start; j < Math.min(path.validNodeCount, start + 4); j++) top = Math.max(top, path.segmentsY[j]);

        top = feedersTop(px, pz, width + 3.0 * WatershedPath.NODE_SPACING, top, generator, level, randomState);
        return new Ravine(px, pz, ux, uz, out, width, start, top, java.util.Arrays.copyOf(from, pools),
                java.util.Arrays.copyOf(lv, pools), curveAmp, curvePhase);
    }

    private static boolean atRavineRim(WatershedContext ctx, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (generator == null || level == null || randomState == null) return false;

        Ravine r = entersGorge(ctx.bestPath, seaLevel, generator, level, randomState)
                ? ravineOf(ctx.bestPath, seaLevel, generator, level, randomState) : null;
        int start = r != null ? r.start : 0;
        if (r == null && feederRavine(ctx.bestPath, seaLevel, generator, level, randomState) == null) return false;
        return ctx.bestNodeIndex < start + Math.ceil((ctx.width + GORGE_HOLD) / WatershedPath.NODE_SPACING) + 1;
    }

    private static Ravine feederRavine(WatershedPath path, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        Ravine f = path.feeds;
        if (f == null) {
            f = NO_RAVINE;
            final WatershedPath down = path.hitMainRiver ? null : downstreamOf(path, generator, level, randomState);
            if (down != null) {
                final Ravine r = ravineOf(down, seaLevel, generator, level, randomState);
                if (r != null) {
                    final double mx = path.segmentsX[0], mz = path.segmentsZ[0];
                    for (int j = r.start; j < Math.min(down.validNodeCount, r.start + 3); j++) {
                        final double ex = down.segmentsX[j] - mx, ez = down.segmentsZ[j] - mz;
                        if (ex * ex + ez * ez < 2.25) {
                            f = r;
                            break;
                        }
                    }
                }
            }
            path.feeds = f;
        }
        return f == NO_RAVINE ? null : f;
    }

    private static boolean entersGorge(WatershedPath path, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (cutGorgeAt(path.segmentsX[0], path.segmentsZ[0], generator, randomState) < 0.5) return false;
        if (path.hitMainRiver) return true;
        if (path.gorgeEntry == 0) {
            boolean in = false;

            WatershedPath p = path;
            for (int hop = 0; hop < GORGE_ENTRY_HOPS && p.validNodeCount > 0 && p.segmentsY[0] <= seaLevel + 1; hop++) {
                p = downstreamOf(p, generator, level, randomState);
                if (p == null) break;
                if (p.hitMainRiver) {
                    in = true;
                    break;
                }
            }
            path.gorgeEntry = (byte) (in ? 2 : 1);
        }
        return path.gorgeEntry == 2;
    }

    private static final int GORGE_ENTRY_HOPS = 4;

    private static boolean leftDry(WatershedPath path, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        return leftDry(path, null, seaLevel, generator, level, randomState);
    }

    private record DryAsked(WatershedPath path, DryAsked below) {
    }

    private static boolean leftDry(WatershedPath path, DryAsked below, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (path.leftDry == 0) {
            for (DryAsked a = below; a != null; a = a.below) {
                if (a.path == path) return false;
            }

            path.leftDry = (byte) (drainedByRavines(path, below, seaLevel, generator, level, randomState) ? 2 : 1);
        }
        return path.leftDry == 2;
    }

    private static boolean drainedByRavines(WatershedPath path, DryAsked below, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (path.validNodeCount < 2) return false;
        for (int i = 0; i < path.validNodeCount; i++) {
            if (path.segmentsY[i] > seaLevel + 1) return false;
        }
        final int rx0 = Math.floorDiv(Mth.floor(path.minX), WATERSHED_REGION_SIZE) - 1;
        final int rx1 = Math.floorDiv(Mth.floor(path.maxX), WATERSHED_REGION_SIZE) + 1;
        final int rz0 = Math.floorDiv(Mth.floor(path.minZ), WATERSHED_REGION_SIZE) - 1;
        final int rz1 = Math.floorDiv(Mth.floor(path.maxZ), WATERSHED_REGION_SIZE) + 1;
        final DryAsked asked = new DryAsked(path, below);
        boolean fed = false;
        for (int rx = rx0; rx <= rx1; rx++) {
            for (int rz = rz0; rz <= rz1; rz++) {
                for (WatershedPath q : getWatershedRegion(rx, rz, generator, level, randomState).allPaths) {
                    if (q == path || q.validNodeCount < 2 || !joins(q, path)) continue;
                    final Ravine r = entersGorge(q, seaLevel, generator, level, randomState)
                            ? ravineOf(q, seaLevel, generator, level, randomState) : null;
                    if (r == null && !leftDry(q, asked, seaLevel, generator, level, randomState)) return false;
                    fed = true;
                }
            }
        }
        return fed;
    }

    private static boolean joins(WatershedPath q, WatershedPath path) {
        final double mx = q.segmentsX[0], mz = q.segmentsZ[0];
        if (mx < path.minX - 2.0 || mx > path.maxX + 2.0 || mz < path.minZ - 2.0 || mz > path.maxZ + 2.0) return false;
        for (int i = 1; i < path.validNodeCount; i++) {
            final double ex = path.segmentsX[i] - mx, ez = path.segmentsZ[i] - mz;
            if (ex * ex + ez * ez < 2.25) return true;
        }
        return false;
    }

    private static Ravine ravineAbove(WatershedPath path, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        Ravine r = path.below;
        if (r == null) {
            r = NO_RAVINE;
            final int head = path.validNodeCount - 1;
            if (head > 0) {
                final double hx = path.segmentsX[head], hz = path.segmentsZ[head];
                final int colX = Mth.floor(hx), colZ = Mth.floor(hz);
                final int homeRx = Math.floorDiv(colX, WATERSHED_REGION_SIZE), homeRz = Math.floorDiv(colZ, WATERSHED_REGION_SIZE);
                search:
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        final WatershedRegionData data = getWatershedRegion(homeRx + dx, homeRz + dz, generator, level, randomState);
                        for (WatershedPath q : data.grid.getPathsNear(colX, colZ, homeRx + dx, homeRz + dz)) {
                            if (q == path || q.validNodeCount < 2) continue;
                            final double ex = q.segmentsX[0] - hx, ez = q.segmentsZ[0] - hz;
                            if (ex * ex + ez * ez > 2.25) continue;
                            final Ravine qr = entersGorge(q, seaLevel, generator, level, randomState)
                                    ? ravineOf(q, seaLevel, generator, level, randomState) : null;
                            if (qr != null) {
                                r = qr;
                                break search;
                            }
                        }
                    }
                }
            }
            path.below = r;
        }
        return r == NO_RAVINE ? null : r;
    }

    private static int feedersTop(double px, double pz, double reach, int top,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final int colX = Mth.floor(px), colZ = Mth.floor(pz);
        final int homeRx = Math.floorDiv(colX, WATERSHED_REGION_SIZE), homeRz = Math.floorDiv(colZ, WATERSHED_REGION_SIZE);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                final WatershedRegionData data = getWatershedRegion(homeRx + dx, homeRz + dz, generator, level, randomState);
                for (WatershedPath q : data.grid.getPathsNear(colX, colZ, homeRx + dx, homeRz + dz)) {
                    if (q.hitMainRiver || q.validNodeCount < 1) continue;
                    final double ex = q.segmentsX[0] - px, ez = q.segmentsZ[0] - pz;
                    if (ex * ex + ez * ez > reach * reach) continue;
                    for (int j = 0; j < Math.min(q.validNodeCount, 4); j++) top = Math.max(top, q.segmentsY[j]);
                }
            }
        }
        return top;
    }

    private static void labDumpRavine(WatershedPath path, Ravine r) {
        final String file = System.getProperty("dynamicwaters.labDumpRavines");
        if (file == null || r == NO_RAVINE) return;
        final StringBuilder sb = new StringBuilder("R ");
        sb.append(Math.round(path.segmentsX[0])).append(' ').append(Math.round(path.segmentsZ[0])).append(" start ")
                .append(r.start).append(" P ").append(Math.round(r.px)).append(' ').append(Math.round(r.pz))
                .append(" u ").append(Math.round(r.ux * 100) / 100.0).append(' ').append(Math.round(r.uz * 100) / 100.0)
                .append(" len ").append(Math.round(r.length)).append(" w ").append(Math.round(r.width * 10) / 10.0)
                .append(" pools");
        for (int i = 0; i < r.level.length; i++) sb.append(' ').append(Math.round(r.from[i] * 10) / 10.0).append(':').append(r.level[i]);
        sb.append('\n');
        synchronized (HydrologyManager.class) {
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of(file), sb, java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.APPEND);
            } catch (java.io.IOException ignored) {
            }
        }
    }

    private static void labDumpPaths(net.minecraft.server.level.ServerLevel level) {
        final String rects = System.getProperty("dynamicwaters.labPathsAt");
        if (rects == null) return;
        final net.minecraft.world.level.chunk.ChunkGenerator gen = level.getChunkSource().getGenerator();
        final net.minecraft.world.level.levelgen.RandomState rs = level.getChunkSource().randomState();
        for (String rect : rects.split(";")) {
        final String[] r = rect.split(",");
        final int x0 = Integer.parseInt(r[0].trim()), z0 = Integer.parseInt(r[1].trim());
        final int x1 = Integer.parseInt(r[2].trim()), z1 = Integer.parseInt(r[3].trim());
        for (WatershedPath p : mountainPathsIn(x0, z0, x1, z1, 0.0, gen, rs)) {
            final StringBuilder sb = new StringBuilder("[labPaths] mouth ").append(Math.round(p.segmentsX[0])).append(',')
                    .append(Math.round(p.segmentsZ[0])).append(" n ").append(p.validNodeCount).append(" hitMain ")
                    .append(p.hitMainRiver).append(" carved ").append(carvedRiver(p, gen, rs)).append(" nodes");
            for (int i = 0; i < p.validNodeCount; i++) {
                sb.append(' ').append(Math.round(p.segmentsX[i])).append(',').append(Math.round(p.segmentsZ[i])).append(':')
                        .append(p.segmentsY[i]).append(':').append(p.segmentsTerrainY[i]).append(':')
                        .append(i < p.segmentWidths.length ? Math.round(p.segmentWidths[i]) : -1);
            }
            com.mojang.logging.LogUtils.getLogger().info(sb.toString());
        }
        }
    }

    public static void labDumpFlow(net.minecraft.server.level.ServerLevel level) {
        labDumpPaths(level);
        final String file = System.getProperty("dynamicwaters.labDumpFlow");
        final String rect = System.getProperty("dynamicwaters.labFlowRect");
        if (file == null || rect == null) return;
        final String[] r = rect.split(",");
        final int x0 = Integer.parseInt(r[0].trim()), x1 = Integer.parseInt(r[1].trim());
        final int z0 = Integer.parseInt(r[2].trim()), z1 = Integer.parseInt(r[3].trim());
        final StringBuilder sb = new StringBuilder();
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                final int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
                if (!level.getFluidState(new net.minecraft.core.BlockPos(x, top, z)).is(net.minecraft.tags.FluidTags.WATER)) continue;
                final net.minecraft.world.phys.Vec3 f = getRiverFlow(x, top, z, level);
                sb.append(String.format(java.util.Locale.ROOT, "%d %d %d %.3f %.3f %d%n", x, z, top, f.x, f.z,
                        inMountainRiverMiddle(x + 0.5, top, z + 0.5) ? 1 : 0));
            }
        }
        try {
            java.nio.file.Files.writeString(java.nio.file.Path.of(file), sb);
        } catch (java.io.IOException ignored) {
        }
    }

    private static com.AdamNew.dynamicwaters.river.RiverGraphEdge nearestRiver(double x, double z,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, double[] on) {
        MainRivers.findNearest(x, z, generator, level, randomState);
        com.AdamNew.dynamicwaters.river.RiverGraphEdge best = null;
        double out = Double.MAX_VALUE;
        final double[] p = new double[2];
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge e : MainRivers.riversAt(x, z)) {
            final double d = toRiverWater(e, x, z, generator, level, randomState, p);
            if (d < out) {
                out = d;
                best = e;
                on[0] = p[0];
                on[1] = p[1];
            }
        }
        return best;
    }

    private static double toRiverWater(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, double x, double z,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, double[] on) {
        final double d = Math.sqrt(river.fractal().nearestPoint(x, z, on));
        final double r = gorgeWaterRadius(river, on[0], on[1], generator, level, randomState);
        if (r >= RAVINE_WATER_MIN) return d - r;
        final double[] s = river.fractal().segments;
        double best = Double.MAX_VALUE;
        for (int i = 0; i + 1 < s.length; i += 2) {
            final double ri = gorgeWaterRadius(river, s[i], s[i + 1], generator, level, randomState);
            if (ri < RAVINE_WATER_MIN) continue;
            final double di = Math.hypot(s[i] - x, s[i + 1] - z) - ri;
            if (di < best) {
                best = di;
                on[0] = s[i];
                on[1] = s[i + 1];
            }
        }
        return best;
    }

    private static double ravineWall(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, double x, double z,
            int seaLevel, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, double[] on) {
        final double d = Math.sqrt(river.fractal().nearestPoint(x, z, on));

        final double r = Math.max(gorgeWaterRadius(river, on[0], on[1], generator, level, randomState),
                routeWaterRadius(river, on[0], on[1]));
        final double out = Math.max(0.0, d + getRiverJitter(x, z) * (r / 10.0)) - r;
        final int ground = CoarseHeightField.surfaceAt(Mth.floor(x), Mth.floor(z), generator, randomState) - 1;

        int raise = 0;
        if (river.raised()) {
            final double[] along = new double[3];
            river.fractal().nearestPointAlong(x, z, along);
            raise = river.raiseAt(along[2]);
        }
        final int base = seaLevel - 1 + raise;
        if (ground <= base || out <= 0.0) return ground;
        return openRouteGround(x, z, ground, out, r, coarseGroundAt(on[0], on[1], generator, randomState), base,
                river.delta(), coarseGroundAt(x, z, generator, randomState), raise, 0.0, 0.0);
    }

    public static double gorgeShare(double riverGround) {
        final double t = Mth.clamp((riverGround - GORGE_FROM) / GORGE_RAMP, 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    public static double lowlandGorgeAt(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState, double[] ground) {
        if (Config.oldRiverTunnels() || edge.delta()) return 0.0;
        final double g = coarseGroundAt(x, z, generator, randomState);
        ground[0] = g;
        final double[] s = new double[2];
        cutSharesAt(edge, x, z, x, z, g, generator, randomState, s);

        final double raise = edgeRaiseAt(edge, x, z);
        final double share = gorgeShare(g - raise) * Math.max(0.0, 1.0 - s[0] - s[1]);

        return edge.gorges() == null ? share : Math.max(share, stepGorgeAt(edge, (int) raise, x, z, 0.0));
    }

    public static boolean lowlandTunnelAt(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, double z,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (edge.delta()) return false;
        final boolean old = Config.oldRiverTunnels();
        if (!old && !com.AdamNew.dynamicwaters.terrain.LowlandCut.anyTunnel()) return false;
        final double g = coarseGroundAt(x, z, generator, randomState);
        if (old) return g >= Config.NORMAL_RIVER_CANYON_HEIGHT.get() + 4.0;
        final double[] s = new double[2];
        cutSharesAt(edge, x, z, x, z, g, generator, randomState, s);
        return s[1] >= 0.5;
    }

    private static final double MOUTH_SEEN = 16.0;

    public static int[] mouthNear(WatershedPath path, double x, double z, double limitSq) {
        final int n = roofAway(path).length;
        int mouth = -1, open = 0;
        double best = limitSq;
        for (int k = 0; k + 1 < n; k++) {
            final boolean here = roofedNode(path, k);
            if (here == roofedNode(path, k + 1)) continue;
            final int at = here ? k : k + 1;
            final double dx = path.segmentsX[at] - x, dz = path.segmentsZ[at] - z;
            if (dx * dx + dz * dz >= best) continue;
            best = dx * dx + dz * dz;
            mouth = at;
            open = here ? 1 : -1;
        }
        if (mouth < 0) return null;
        int stand = mouth + open;
        while (stand + open >= 0 && stand + open < n && !roofedNode(path, stand + open)
                && Math.abs(path.segmentsY[stand + open] - path.segmentsY[mouth]) <= 1
                && Math.abs(stand - mouth) * WatershedPath.NODE_SPACING < MOUTH_SEEN) {
            stand += open;
        }
        return new int[] { Mth.floor(path.segmentsX[mouth]), path.segmentsY[mouth], Mth.floor(path.segmentsZ[mouth]),
                Mth.floor(path.segmentsX[stand]), path.segmentsY[stand] + 1, Mth.floor(path.segmentsZ[stand]) };
    }

    public static double lowlandRouteGround(double x, double z, double ground, double dOut, double waterRadius,
            double valleyOut, double valleyRadius, double riverGround, double valley, double tunnel, int seaLevel,
            boolean delta) {
        return lowlandRouteGround(x, z, ground, dOut, waterRadius, valleyOut, valleyRadius, riverGround, valley, tunnel,
                seaLevel, delta, 0, 0.0, 0.0);
    }

    public static double cutGroundOf(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, double x, double z, double ground,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState, int seaLevel, boolean notBehind, int raiseAs) {
        final double[] on = new double[3];
        if (notBehind) {
            river.fractal().nearestPointAlong(x, z, on);
            if (on[2] < 0.0) return ground;
        }
        final double reach = lowlandCorridorReach();
        final int runs = raiseAs >= 0 ? 1 : river.runs();
        double low = ground;
        for (int run = 0; run < runs; run++) {
            final double d = Math.sqrt(river.nearTunnel() ? river.nearestOpen(raiseAs >= 0 ? -1 : run, x, z, Double.MAX_VALUE, on)
                    : raiseAs >= 0 ? river.fractal().nearestPointIn(x, z, 0.0, Double.POSITIVE_INFINITY, on)
                    : river.nearestInRun(run, x, z, on));
            final double waterR = routeWaterRadius(river, x, z);
            final double out = d - waterR;
            if (out >= reach) continue;
            final int raise = raiseAs >= 0 ? raiseAs : river.runRaise(run);
            if (out <= 0.0) {
                low = Math.min(low, seaLevel - 1 + raise);
                continue;
            }
            final double fullR = waterRadiusAt(river, x, z);
            final double riverGround = coarseGroundAt(on[0], on[1], generator, randomState);
            double valley = 0.0, tunnel = 0.0;
            if (!river.delta() && com.AdamNew.dynamicwaters.terrain.LowlandCut.anyValley()) {
                final double[] shares = new double[2];
                cutSharesAt(river, x, z, on[0], on[1], riverGround - raise, generator, randomState, shares);
                valley = shares[0];
                tunnel = shares[1];
            }
            low = Math.min(low, lowlandRouteGround(x, z, ground, out, waterR, d - fullR, fullR, riverGround, valley, tunnel,
                    seaLevel, river.delta(), raise, cutGorge(river, raiseAs < 0, raise, x, z, d),
                    mouthGorge(river, x, z, d)));
        }
        return low;
    }

    public static double lowlandRouteGround(double x, double z, double ground, double dOut, double waterRadius,
            double valleyOut, double valleyRadius, double riverGround, double valley, double tunnel, int seaLevel,
            boolean delta, int raise, double stepGorge, double mouth) {
        final double base = seaLevel - 1 + raise;
        if (ground <= base) return ground;
        final double v = delta ? 0.0 : valley * (1.0 - stepGorge), t = delta ? 0.0 : tunnel, g = 1.0 - v - t;
        double out = t * ground;

        if (v > 0.0) {
            final double far = Math.max(0.0, valleyOut);

            if (far + VALLEY_WARP * NOISE_MOST < (naturalValleys() ? NATURAL_WALL_AT : VALLEY_WALL_AT)
                    && Math.floor(base + valleyRiseLeast(far, valleyRadius)) >= ground) {
                out += v * ground;
            } else {
                final double rise = valleyRise(x, z, far, valleyRadius, ground - base, ground - base);
                out += v * (rise == Double.MAX_VALUE ? ground : Math.min(ground, Math.floor(base + rise)));
            }
        }
        if (g > 0.0) {
            out += g * (dOut <= 0.0 ? ground : openRouteGround(x, z, ground, dOut, waterRadius, riverGround, base, delta,
                    ground, raise, stepGorge, mouth));
        }
        return out;
    }

    private static double openRouteGround(double x, double z, double ground, double dOut, double waterRadius,
            double riverGround, double base, boolean delta, double climb, int raise, double stepGorge, double mouth) {
        final double bank = Math.min(ground, base + ChannelForm.bankRise(dOut, ground - base,
                delta ? DELTA_PLAIN : bankMeet(waterRadius), delta ? DELTA_PLAIN_SLOPE : BANK_TALUS));
        final double gorge = Math.max(gorgeShare(riverGround - raise), stepGorge);
        if (gorge < 0.5 || delta) return bank;
        if (dOut >= GORGE_REACH + GORGE_ROUGH + BEACH_MIN + BEACH_MORE) return ground;

        final double depth = gorgeClimb(Math.max(8.0, (riverGround - base) * 1.1 + 6.0), climb, (int) base);
        final double shore = Config.RIVER_BEACHES.get() && waterRadius >= BEACH_WATER_MIN ? beachWidth(x, z) : 0.0;
        final int wallY = gorgeWallY(x, z, dOut - shore, Mth.floor(ground), (int) base, depth, mouth);
        return bank + (Math.min(wallY, ground) - bank) * gorge;
    }

    private static int gorgeStrataBase(double x, double z, int waterY) {
        return waterY + 1
                + (int) Math.round(GORGE_WARP * RIVER_BED_NOISE.getValue(x * 0.009 - 77.0, z * 0.009 + 41.0));
    }

    public static int gorgeStratum(double x, double z, int y, int waterY) {
        int top = gorgeStrataBase(x, z, waterY);
        if (y <= top) return -1;
        for (int k = 0; k < 96; k++) {
            top += gorgeBand(k);
            if (y <= top) return k;
        }
        return 96;
    }

    private static int gorgeBand(int k) {
        return GORGE_BAND_MIN + (int) Long.remainderUnsigned(gorgeHash(k, 0x5DEECE66DL), GORGE_BAND_MAX - GORGE_BAND_MIN + 1);
    }

    public static long gorgeHash(int k, long salt) {
        long h = (WORLD_SEED ^ salt) + (k + 1) * 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    private static final net.minecraft.world.level.block.Block[] GORGE_BADLANDS_BANDS = {
            net.minecraft.world.level.block.Blocks.TERRACOTTA, net.minecraft.world.level.block.Blocks.TERRACOTTA,
            net.minecraft.world.level.block.Blocks.TERRACOTTA, net.minecraft.world.level.block.Blocks.ORANGE_TERRACOTTA,
            net.minecraft.world.level.block.Blocks.ORANGE_TERRACOTTA, net.minecraft.world.level.block.Blocks.RED_TERRACOTTA,
            net.minecraft.world.level.block.Blocks.YELLOW_TERRACOTTA, net.minecraft.world.level.block.Blocks.BROWN_TERRACOTTA,
            net.minecraft.world.level.block.Blocks.WHITE_TERRACOTTA, net.minecraft.world.level.block.Blocks.LIGHT_GRAY_TERRACOTTA };

    public static void gorgeDress(net.minecraft.world.level.chunk.ChunkAccess chunk, int wx, int wz, int topY,
            int waterY, boolean steep, java.util.BitSet protectedBlocks, int minH,
            @org.jetbrains.annotations.Nullable SurfaceGround ground, int groundY) {
        final net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome =
                chunk.getNoiseBiome(wx >> 2, (topY + 1) >> 2, wz >> 2);
        if (biome.is(net.minecraft.world.level.biome.Biomes.STONY_PEAKS)
                || biome.is(net.minecraft.world.level.biome.Biomes.JAGGED_PEAKS)
                || biome.is(net.minecraft.world.level.biome.Biomes.FROZEN_PEAKS)) {
            return;
        }
        final net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
        final boolean badlands = biome.is(net.minecraft.tags.BiomeTags.IS_BADLANDS);
        final boolean desert = !badlands && (biome.is(net.minecraft.world.level.biome.Biomes.DESERT)
                || biome.is(com.AdamNew.dynamicwaters.platform.ModTags.IS_DESERT));
        if (badlands || desert) {
            int k = Integer.MIN_VALUE;
            net.minecraft.world.level.block.state.BlockState bed = null;
            for (int y = waterY - 2; y <= topY; y++) {
                final int s = gorgeStratum(wx, wz, y, waterY);
                if (s != k) {
                    k = s;
                    final long h = gorgeHash(s, 0x6A09E667F3BCC909L);
                    bed = badlands
                            ? GORGE_BADLANDS_BANDS[(int) Long.remainderUnsigned(h, GORGE_BADLANDS_BANDS.length)].defaultBlockState()
                            : (Long.remainderUnsigned(h, 3) == 0 ? net.minecraft.world.level.block.Blocks.SMOOTH_SANDSTONE
                                    : net.minecraft.world.level.block.Blocks.SANDSTONE).defaultBlockState();
                }
                gorgeReplaceRock(chunk, pos.set(wx, y, wz), bed, protectedBlocks, minH);
            }

            if (desert ? !steep : topY <= waterY + 2) {
                final net.minecraft.world.level.block.state.BlockState sand = (desert
                        ? net.minecraft.world.level.block.Blocks.SAND
                        : net.minecraft.world.level.block.Blocks.RED_SAND).defaultBlockState();
                final net.minecraft.world.level.block.state.BlockState here = chunk.getBlockState(pos.set(wx, topY, wz));
                if (bed != null && here.is(bed.getBlock())
                        && !(protectedBlocks != null && topY >= minH && protectedBlocks.get(topY - minH))) {
                    chunk.setBlockState(pos, sand, false);
                }
            }
            return;
        }
        final net.minecraft.world.level.block.state.BlockState top, fill;
        if (biome.is(net.minecraft.world.level.biome.Biomes.MUSHROOM_FIELDS)) {
            top = net.minecraft.world.level.block.Blocks.MYCELIUM.defaultBlockState();
            fill = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
        } else if (biome.is(net.minecraft.world.level.biome.Biomes.SNOWY_SLOPES)
                || biome.is(net.minecraft.world.level.biome.Biomes.GROVE)) {
            if (steep) return;
            top = net.minecraft.world.level.block.Blocks.SNOW_BLOCK.defaultBlockState();
            fill = net.minecraft.world.level.block.Blocks.SNOW_BLOCK.defaultBlockState();
        } else {
            final net.minecraft.world.level.block.state.BlockState natural =
                    ground != null ? ground.top(wx, groundY, wz) : null;
            if (natural == null || natural.isAir() || !natural.getFluidState().isEmpty()
                    || natural.is(net.minecraft.tags.BlockTags.DIRT)
                    || natural.is(net.minecraft.world.level.block.Blocks.DIRT_PATH)) {
                top = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
                fill = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
            } else if (ground.rock(natural)) {
                return;
            } else if (natural.getBlock() instanceof net.minecraft.world.level.block.FallingBlock) {
                if (!gorgeRock(chunk.getBlockState(pos.set(wx, topY - 1, wz)))) return;
                gorgeReplaceRock(chunk, pos.set(wx, topY, wz), natural, protectedBlocks, minH);
                return;
            } else {
                top = natural.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)
                        ? net.minecraft.world.level.block.Blocks.SNOW_BLOCK.defaultBlockState()
                        : natural.is(net.minecraft.world.level.block.Blocks.ICE)
                                ? net.minecraft.world.level.block.Blocks.PACKED_ICE.defaultBlockState() : natural;
                fill = top;
            }
        }

        if (!gorgeReplaceRock(chunk, pos.set(wx, topY, wz), top, protectedBlocks, minH)) return;
        for (int y = topY - 1; y >= Math.max(waterY - 2, topY - (steep ? 1 : 3)); y--) {
            if (!gorgeReplaceRock(chunk, pos.set(wx, y, wz), fill, protectedBlocks, minH)) return;
        }
    }

    public static void gorgeSeal(net.minecraft.world.level.chunk.ChunkAccess chunk, int wx, int wz, int seaLevel,
            int originalY, java.util.BitSet protectedBlocks, int minH) {
        final net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
        final net.minecraft.world.level.block.state.BlockState rock = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        for (int y = seaLevel; y <= originalY; y++) {
            if (protectedBlocks != null && y >= minH && protectedBlocks.get(y - minH)) continue;
            final net.minecraft.world.level.block.state.BlockState here = chunk.getBlockState(pos.set(wx, y, wz));
            if (here.isAir() || !here.getFluidState().isEmpty()) chunk.setBlockState(pos, rock, false);
        }
    }

    private static boolean gorgeReplaceRock(net.minecraft.world.level.chunk.ChunkAccess chunk,
            net.minecraft.core.BlockPos.MutableBlockPos pos, net.minecraft.world.level.block.state.BlockState state,
            java.util.BitSet protectedBlocks, int minH) {
        final int y = pos.getY();
        if (protectedBlocks != null && y >= minH && protectedBlocks.get(y - minH)) return false;
        if (!gorgeRock(chunk.getBlockState(pos))) return false;
        chunk.setBlockState(pos, state, false);
        return true;
    }

    private static boolean gorgeRock(net.minecraft.world.level.block.state.BlockState here) {
        return here.is(net.minecraft.world.level.block.Blocks.STONE)
                || here.is(net.minecraft.world.level.block.Blocks.DEEPSLATE);
    }

    static double coarseGroundAt(double x, double z,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final double fx = x / CoarseHeightField.CELL_SIZE, fz = z / CoarseHeightField.CELL_SIZE;
        final int i = Mth.floor(fx), j = Mth.floor(fz);
        final double tx = fx - i, tz = fz - j;
        final double h00 = CoarseHeightField.sample(i, j, generator, randomState);
        final double h10 = CoarseHeightField.sample(i + 1, j, generator, randomState);
        final double h01 = CoarseHeightField.sample(i, j + 1, generator, randomState);
        final double h11 = CoarseHeightField.sample(i + 1, j + 1, generator, randomState);
        return Mth.lerp(tz, Mth.lerp(tx, h00, h10), Mth.lerp(tx, h01, h11));
    }

    static final double SEA_SHOAL_REACH = 24.0;

    private static final double SEA_RIVER_CLEAR = 4.0;

    private static final int SEA_DEPTH = 1;

    private static final double SEA_BIOME_OFF = 8.0;

    private static final int SEA_SHOAL_CELLS = (int) Math.ceil(SEA_SHOAL_REACH / CoarseHeightField.CELL_SIZE) + 1;

    private static boolean outAtSea(double x, double z, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        return generator != null && randomState != null
                && coarseGroundAt(x, z, generator, randomState) <= getSeaLevel() - SEA_DEPTH;
    }

    private static double pastCoast(WatershedPath path, int i, int seaLevel) {
        double[] run = path.seaRun;
        if (run == null) {
            final int[] ys = path.segmentsY, tys = path.segmentsTerrainY;
            final int count = Math.min(Math.min(path.nodeCount, ys.length), Math.min(tys.length,
                    Math.min(path.segmentsX.length, path.segmentWidths.length)));
            final net.minecraft.world.level.chunk.ChunkGenerator generator = getGlobalGenerator();
            final net.minecraft.world.level.levelgen.RandomState randomState = getGlobalRandomState();
            if (generator == null || randomState == null) return 0.0;
            run = new double[Math.max(0, count)];
            for (int k = count - 1; k >= 0; k--) {
                final boolean out = ys[k] <= seaLevel - 1 && tys[k] <= seaLevel - SEA_DEPTH && generator != null
                        && seaLand(path.segmentsX[k], path.segmentsZ[k], seaLevel, generator, randomState)
                                >= path.segmentWidths[k] + SEA_RIVER_CLEAR;
                run[k] = !out ? 0.0 : k + 1 < count && run[k + 1] > 0.0 ? run[k + 1] + WatershedPath.NODE_SPACING
                        : 0.5 * WatershedPath.NODE_SPACING;
            }
            path.seaRun = run;
        }
        return i >= 0 && i < run.length ? run[i] : 0.0;
    }

    private static boolean barAtSea(WatershedPath path, WatershedPath.RiverNodeData data, int originalY, int seaLevel) {
        return data.y <= seaLevel - 1 && originalY <= seaLevel && pastCoast(path, data.nodeIndex, seaLevel) > 0.0;
    }

    public static boolean seaTakesRiverBiome(double x, double z, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        return seaLand(x, z, getSeaLevel(), generator, randomState) >= SEA_BIOME_OFF;
    }

    private static double seaShoal(double x, double z, int seaLevel, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        final double land = seaLand(x, z, seaLevel, generator, randomState);
        if (land < 0.0) return -1.0;
        final double t = land / SEA_SHOAL_REACH;
        return t * t * (3.0 - 2.0 * t);
    }

    private static double seaLand(double x, double z, int seaLevel, net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        if (!outAtSea(x, z, generator, randomState)) return -1.0;
        final int cell = CoarseHeightField.CELL_SIZE;
        final int ci = Mth.floor(x / cell), cj = Mth.floor(z / cell);
        double nearest = SEA_SHOAL_REACH * SEA_SHOAL_REACH;
        for (int di = -SEA_SHOAL_CELLS; di <= SEA_SHOAL_CELLS; di++) {
            for (int dj = -SEA_SHOAL_CELLS; dj <= SEA_SHOAL_CELLS; dj++) {
                final double dx = (double) (ci + di) * cell - x, dz = (double) (cj + dj) * cell - z;
                final double d2 = dx * dx + dz * dz;
                if (d2 < nearest && CoarseHeightField.sample(ci + di, cj + dj, generator, randomState) >= seaLevel) {
                    nearest = d2;
                }
            }
        }
        return Math.sqrt(nearest);
    }

    private static int vaultRoof(double distance, double vaultR, double vaultH) {
        final double t = Math.min(1.0, distance / vaultR);

        return (int) Math.round(TUNNEL_WAIST + (vaultH - TUNNEL_WAIST) * Math.sqrt(1.0 - t * t));
    }

    static int vaultTop(WatershedPath path, WatershedPath.RiverNodeData data, Mouth mouth, double vaultR,
            double vaultH, int ground, double x, double z) {
        int level = data.y;
        final int last = Math.min(path.validNodeCount - 1, data.nodeIndex + TUNNEL_LOOK_NODES);
        for (int k = data.nodeIndex + 1; k <= last; k++) {
            level = Math.max(level, path.segmentsY[k] - (int) ((k - data.nodeIndex - 1) * WatershedPath.NODE_SPACING));
        }

        final double lift = rampLevel(path, data) - data.y;

        final double rough = caveRoofRough(x, z);
        double centre = bedPlane(data.y + vaultH + lift - rough, x, z) + rough - data.y;

        if (mouth != null) centre = Mth.lerp(smooth01((mouth.in - MOUTH_RUN) / MOUTH_RUN), vaultH + lift, centre);
        final int arch = vaultRoof(data.distance, vaultR, Math.max(TUNNEL_WAIST + 2.0, centre));

        final int crust = keptCrust(path, data.nodeIndex);

        if (mouth != null && (crust > TUNNEL_CRUST || mouth.in < MOUTH_RUN)) {
            final int under = Math.max(data.y + Math.max(TUNNEL_LEAST_CLEAR, arch), level + Math.min(arch, FALL_ROOF_CLEAR));
            mouth.thick = (Math.min(mouth.top, ground) - under) * mouth.lipShare;
            return mouth.thick < 0.5 * MOUTH_LIP ? skyY : under + (int) Math.round(lipWear(mouth.thick));
        }
        final int low = vaultRoof(data.distance, vaultR, Math.max(TUNNEL_WAIST + 2.0, Math.min(centre, ground - crust - data.y)));
        final int over = Math.max(data.y + TUNNEL_LEAST_CLEAR, Math.min(data.y + low, ground - crust));

        int roof = Math.max(over, Math.min(level + Math.min(arch, FALL_ROOF_CLEAR), ground - crust));

        final int sink = skylightSink(path, data, vaultR, vaultH + lift - caveRoofRough(x, z), x, z, ground);
        if (sink > 0 && ground - sink < roof + TUNNEL_UNDER_CRUST) roof = Math.max(roof, ground + 1);
        return roof;
    }

    private static boolean vaultKept(RiverCarving c) {
        return c.bankOver != Integer.MAX_VALUE && !c.openChannel && !c.isMainRiverWater && !c.oxbow
                && c.vaultArch < skyY && c.vaultArch > Integer.MIN_VALUE
                && c.bankOver - TUNNEL_UNDER_CRUST >= Math.min(c.vaultArch, c.vaultLeast);
    }

    private static final int VAULT_END_NODES = 15;

    private static int vaultOver(RiverCarving c, WatershedPath path, WatershedPath.RiverNodeData data, Mouth mouth,
            double vaultR, double vaultH, int ground, double x, double z) {
        final int top = vaultTop(path, data, mouth, vaultR, vaultH, ground, x, z);
        if (mouth != null) c.lipThick = Math.min(c.lipThick, mouth.thick);
        c.vaultEnds |= path.hitMainRiver && data.nodeIndex <= VAULT_END_NODES;
        c.vaultArch = Math.max(c.vaultArch, top);
        c.vaultLeast = Math.max(c.vaultLeast, data.y + vaultRoof(data.distance, vaultR,
                Math.max(TUNNEL_WAIST + 2.0, Math.min(vaultH, Config.MOUNTAIN_TUNNEL_HEIGHT.get()))));
        return top;
    }

    private static double deepShare(WatershedPath path, WatershedPath.RiverNodeData data) {
        final int most = SKYLIGHT_CLEAR_NODES + SKYLIGHT_CLEAR_EASE, i = (int) Math.floor(data.along);
        double near = most;
        for (int k = i - most; k <= i + most + 1; k++) {
            if (!roofedNode(path, k)) near = Math.min(near, Math.abs(k - data.along));
        }
        return Math.max(0.0, near - SKYLIGHT_CLEAR_NODES) / SKYLIGHT_CLEAR_EASE;
    }

    private static final int PORTAL_LINTEL = 6, PORTAL_LINTEL_NODES = 4;

    private static int keptCrust(WatershedPath path, int i) {
        int open = PORTAL_LINTEL_NODES;
        for (int d = 0; d < PORTAL_LINTEL_NODES; d++) {
            if (!roofedNode(path, i - d) || !roofedNode(path, i + d)) {
                open = d;
                break;
            }
        }
        final double t = (double) open / PORTAL_LINTEL_NODES;
        return (int) Math.round(Mth.lerp(t, PORTAL_LINTEL, TUNNEL_CRUST));
    }

    private static final int FALL_ROOF_CLEAR = 2;

    private static final int TUNNEL_RAMP_NODES = 4;

    private static double rampLevel(WatershedPath path, WatershedPath.RiverNodeData data) {
        final int[] ys = path.segmentsY;
        final int n = Math.min(path.validNodeCount, ys.length);
        if (n <= 0) return data.y;
        final double from = data.along - TUNNEL_RAMP_NODES, to = data.along + TUNNEL_RAMP_NODES;
        double sum = 0.0;
        for (int k = (int) Math.floor(from); k <= (int) Math.ceil(to); k++) {
            final double lo = Math.max(from, k - 1 + WatershedPath.FALL_FACE_T);
            final double hi = Math.min(to, k + WatershedPath.FALL_FACE_T);
            if (hi > lo) sum += (hi - lo) * ys[Mth.clamp(k, 0, n - 1)];
        }
        return sum / (to - from);
    }

    private static final int CHAMBER_FALL_NODES = 5;

    private static double awayFromFalls(WatershedPath path, int i) {
        final int[] ys = path.segmentsY;
        final int n = Math.min(path.validNodeCount, ys.length);
        int nearest = CHAMBER_FALL_NODES;
        for (int k = Math.max(0, i - CHAMBER_FALL_NODES); k <= Math.min(n - 2, i + CHAMBER_FALL_NODES); k++) {
            if (WatershedPath.isFall(ys, k)) nearest = Math.min(nearest, Math.abs(k - i));
        }
        final double t = (double) nearest / CHAMBER_FALL_NODES;
        return t * t * (3.0 - 2.0 * t);
    }

    private static final double SKYLIGHT_EASE_FROM = -0.45, SKYLIGHT_EASE_CRUST = 8.0, SKYLIGHT_BESIDE = 8.0;

    private static int skylightSink(WatershedPath path, WatershedPath.RiverNodeData data, double vaultR, double crown,
            double x, double z, int ground) {
        final double beside = 1.0 - (data.distance - vaultR) / SKYLIGHT_BESIDE;
        if (beside <= 0.0) return 0;
        final double rock = Math.max(TUNNEL_CRUST, ground - data.y - crown);
        final double thin = (SKYLIGHT_CRUST + SKYLIGHT_EASE_CRUST - rock) / SKYLIGHT_EASE_CRUST;
        if (thin <= 0.0) return 0;
        final double wide = Mth.clamp((path.segmentWidths[data.nodeIndex] - SKYLIGHT_WIDE_FROM)
                / (SKYLIGHT_WIDE_FULL - SKYLIGHT_WIDE_FROM), 0.0, 1.0);
        final double t = (skylightAt(x, z) - SKYLIGHT_WIDE * wide - SKYLIGHT_EASE_FROM)
                / (SKYLIGHT_FROM - SKYLIGHT_EASE_FROM);
        if (t <= 0.0) return 0;
        final double in = Math.min(1.0, t) * Math.min(1.0, beside) * deepShare(path, data);
        return (int) Math.round((rock + TUNNEL_UNDER_CRUST) * Math.min(1.0, thin) * in * in);
    }

    static int skylightLean(WatershedPath path, WatershedPath.RiverNodeData data, double vaultR, double vaultH,
            double x, double z, int ground) {
        final int sink = skylightSink(path, data, vaultR,
                vaultH + rampLevel(path, data) - data.y - caveRoofRough(x, z), x, z, ground);
        return sink > 0 ? ground - sink : Integer.MAX_VALUE;
    }

    private static int tunnelLean(RiverCarving c, WatershedPath path, WatershedPath.RiverNodeData data, Mouth mouth,
            double vaultR, double vaultH, double x, double z, int ground) {
        if (mouth != null && mouth.in < MOUTH_RUN && data.distance >= vaultR && data.distance < vaultR + MOUTH_SIDE) {
            c.lipSide = true;
        }
        return Math.min(portalLean(mouth, data, vaultR, vaultH + rampLevel(path, data) - data.y, ground),
                skylightLean(path, data, vaultR, vaultH, x, z, ground));
    }

    static final int TUNNEL_LEAST_CLEAR = 4;
    private static final int SKYLIGHT_CRUST = 10;

    private static final int SKYLIGHT_CLEAR_NODES = 5, SKYLIGHT_CLEAR_EASE = 4;
    private static final double SKYLIGHT_SCALE = 0.048, SKYLIGHT_FROM = 0.76;

    private static final double SKYLIGHT_WIDE = 0.5, SKYLIGHT_WIDE_FROM = 2.0, SKYLIGHT_WIDE_FULL = 7.0;

    private static double skylightAt(double x, double z) {
        return RIVER_BED_NOISE.getValue((x + 5555.0) * SKYLIGHT_SCALE, (z - 6630.0) * SKYLIGHT_SCALE);
    }

    public static class RiverCarving implements Cloneable {
        RiverCarving copy() {
            try {
                return (RiverCarving) clone();
            } catch (CloneNotSupportedException e) {
                throw new IllegalStateException(e);
            }
        }

        public int targetY;
        public int waterLevel;

        public int sealFloorY;
        public int cavernRoofY = -999;
        public boolean modifies;
        public boolean isPillar;
        public boolean isWatershed = false;
        public boolean isMountainRiver = false;
        public boolean isWatershedWall = false;
        public boolean isMainRiverWater = false;
        public boolean isLake = false;
        public int wallTopY;

        public int skinLevel = Integer.MIN_VALUE;

        public boolean pointBar = false;

        public boolean riverSplit = false;

        public boolean riffle = false;

        public int fordRock = Integer.MIN_VALUE;

        public boolean oxbow = false;

        public boolean headLake = false;

        public boolean deltaFlat = false;
        public double deltaShore = Double.MAX_VALUE;

        public boolean deltaWater = false;

        public boolean atSea = false;

        public byte beach = 0;

        public boolean dressCut = false;

        public boolean fallLedge = false;

        public boolean fallFace = false;

        public boolean fallLip = false;

        public int raisedWater = Integer.MIN_VALUE;

        public boolean raisedBank = false;

        public double raisedBankOut = Double.MAX_VALUE;
        public int raisedBankGive = Integer.MAX_VALUE;

        public int raisedBankWater;

        public boolean gorgeWall = false;

        public boolean gorgeSteep = false;

        public boolean gorgeSeal = false;
        public double distanceFromCenter = Double.MAX_VALUE;
        public double channelWidth = 0.0;
        public double waterRadius = 0.0;

        public double waterEdge = Double.MAX_VALUE;

        public double rockOut = Double.MAX_VALUE, rockHigh = 0.0;
        public int rockLevel = Integer.MIN_VALUE;

        void rock(double out, int water, double roof) {
            if (out >= rockOut) return;
            rockOut = out;
            rockLevel = water;
            rockHigh = roof;
        }

        RiverCarving rockOf(RiverCarving c) {
            if (c != this) rock(c.rockOut, c.rockLevel, c.rockHigh);
            return this;
        }

        public double mountainEdge = Double.MAX_VALUE;
        public int mountainEdgeY = Integer.MIN_VALUE;
        public double mountainEdgeSlope = 0.0;

        public boolean gravelBar = false;

        public double channelSlope = 0.0;

        public int underBed, underWater, underRoof = Integer.MIN_VALUE;
        public boolean underWall = false;

        public RiverCarving vault;

        public RiverCarving low;

        public int bankOver = Integer.MAX_VALUE, vaultFloor = Integer.MAX_VALUE;
        public int vaultArch = Integer.MIN_VALUE, vaultLeast = Integer.MIN_VALUE;

        public double lipThick = Double.MAX_VALUE;
        public boolean lipSide = false;

        public boolean openChannel = false;

        int overGround = Integer.MIN_VALUE, lowRoof = Integer.MIN_VALUE, lowFloor = Integer.MAX_VALUE;

        double wayIn = 0.0;
        boolean vaultEnds = false;
    }

    static final int TUNNEL_UNDER_CRUST = 4;

    private static boolean tunnelHere(RiverCarving c, int originalY) {
        final int top = underTop(c.cavernRoofY, c.isMainRiverWater ? c.waterLevel : Integer.MIN_VALUE);
        return c.modifies && top > c.targetY && top < originalY - TUNNEL_UNDER_CRUST;
    }

    private static int underTop(int roof, int water) {
        return Math.max(roof, water);
    }

    public static void carveUnder(net.minecraft.world.level.chunk.ChunkAccess chunk, int x, int z, RiverCarving c,
            java.util.BitSet protectedBlocks, int minH, boolean last) {
        if (c.underRoof == Integer.MIN_VALUE) return;
        final net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
        final net.minecraft.world.level.block.state.BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        final net.minecraft.world.level.block.state.BlockState water = c.underWall
                ? net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()
                : net.minecraft.world.level.block.Blocks.WATER.defaultBlockState();
        for (int y = underTop(c.underRoof, c.underWater); y > c.underBed; y--) {
            if (protectedBlocks != null && y >= minH && protectedBlocks.get(y - minH)) continue;
            chunk.setBlockState(pos.set(x, y, z), y > c.underWater ? air : water, false);
            if (c.vault != null && (y == c.underWater || last && y < c.underWater)) chunk.markPosForPostprocessing(pos);
        }
        final net.minecraft.world.level.block.state.BlockState bed = chunk.getBlockState(pos.set(x, c.underBed, z));
        if (bed.isAir() || !bed.getFluidState().isEmpty()) {
            chunk.setBlockState(pos, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), false);
        }
    }

    public static RiverCarving calculateRiverCarving(double x, double z, int originalY, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        return carve(x, z, originalY, seaLevel, generator, level, randomState, true, true);
    }

    public static RiverCarving lowlandCut(double x, double z, int ground, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState) {
        return carve(x, z, ground, seaLevel, generator, getDummyAccessor(), randomState, false, false);
    }

    public static boolean nearRiverHead(double x, double z, double margin) {
        final double reach = HEAD_TAPER + (Config.oldRiverTunnels() ? 0.0 : HEAD_FEED_WIDEN) + margin;
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge path : MainRivers.riversAt(x, z)) {
            if (path.sourceEdge()) continue;
            final double dx = x - path.source().x(), dz = z - path.source().y();
            if (dx * dx + dz * dz < reach * reach) return true;
        }
        return false;
    }

    public static boolean lowlandMayReach(double x, double z) {
        final boolean gorgeMode = !Config.oldRiverTunnels();

        final boolean valleys = gorgeMode && com.AdamNew.dynamicwaters.terrain.LowlandCut.anyValley();
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge path : MainRivers.riversAt(x, z)) {
            final double radius = path.maxWaterRadius() * (path.delta() ? 1.0 + DELTA_RAGGED : 1.0);
            double furthest = gorgeMode ? radius + GORGE_REACH + GORGE_ROUGH + 6.0 : radius * 2.0 + 1.0;
            if (valleys && !path.delta()) furthest = Math.max(furthest, radius + valleyReach() + VALLEY_WARP + 1.0);
            if (path.delta()) furthest = Math.max(furthest + (gorgeMode ? DELTA_GORGE_FLATS : 0.0), radius + DELTA_PLAIN + 1.0);
            if (gorgeMode && !path.sourceEdge()) furthest += HEAD_END_MAX;
            if (path.fractal().boxDistanceSq(x, z) < furthest * furthest) return true;
        }
        return false;
    }

    private static final WatershedContext NO_MOUNTAIN_RIVER = new WatershedContext();

    static RiverCarving uncut(int originalY, int seaLevel) {
        final RiverCarving c = new RiverCarving();
        c.targetY = originalY;
        c.waterLevel = seaLevel - 1;
        c.sealFloorY = originalY;
        c.wallTopY = -999;
        return c;
    }

    private static RiverCarving carve(double x, double z, int originalY, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, boolean whole, boolean overTunnels) {
        final long carveStart = System.nanoTime();
        RiverCarving result = uncut(originalY, seaLevel);

        double jitter = getRiverJitter(x, z);
        double floorNoise = getRiverBedNoise(x, z);

        final WatershedLake foundLake = (whole && generator != null && level != null && randomState != null)
                ? findLake(x, z, originalY, generator, level, randomState, false, true)
                : null;
        final boolean dugShore = foundLake != null && originalY > foundLake.waterY && !foundLake.inside(x, z);
        final WatershedLake columnLake = dugShore ? null : foundLake;

        final long lowlandStart = System.nanoTime();
        lowlandPass(result, x, z, originalY, seaLevel, generator, level, randomState, whole, jitter, floorNoise, columnLake,
                foundLake);

        if (com.AdamNew.dynamicwaters.river.RiverGraphEdge.anyTunnel()) {
            final RiverCarving open = result;
            result = LowlandTunnels.lay(result, x, z, originalY, seaLevel, floorNoise);
            if (result.low != null && (!overTunnels || !whole && !result.modifies)) result = result.low;
            result.rockOf(open);
        }
        if (!whole) return result;
        WatershedStats.lowlandPassNanos.add(System.nanoTime() - lowlandStart);
        return carveOn(result, x, z, originalY, seaLevel, generator, level, randomState, overTunnels, carveStart,
                foundLake, dugShore, columnLake).rockOf(result);
    }

    private static final double STEP_GORGE_RUN = 72.0, STEP_GORGE_HOLD = 20.0, STEP_GORGE_DROP = 6.0;

    private static final double STEP_PLUNGE_RUN = 14.0, STEP_PLUNGE_PER = 0.2, STEP_PLUNGE_MOST = 5.0;

    static final int STEP_RAPID = 2;

    static final double STEP_LIP = 2.5;

    static final double STEP_SILL_RUN = 6.0, STEP_SILL_TICK = 1.5, STEP_SILL_FOOT = 7.0, STEP_SILL_BEHIND = 3.0,
            STEP_SILL_NEXT = 2.0;

    public static double stepGorgeAt(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, int raise, double x, double z,
            double distance) {
        double most = 0.0;

        final float[] g = river.gorges();
        for (int k = 0; g != null && k < g.length; k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.GORGE_FLOATS) {
            if (Math.abs(g[k + 2] - raise) > GORGE_RAISE) continue;
            final double dx = x - g[k], dz = z - g[k + 1], fade = g[k + 3], far = distance + STEP_GORGE_HOLD + fade;
            final double dSq = dx * dx + dz * dz;
            if (dSq >= far * far) continue;
            most = Math.max(most, 1.0 - Math.max(0.0, Math.sqrt(dSq) - distance - STEP_GORGE_HOLD) / fade);
            if (most >= 1.0) return most;
        }
        final float[] s = river.steps();
        if (s == null || most >= 1.0) return most;
        for (int k = 0; k < s.length; k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
            if (s[k + 3] != raise) continue;
            final double dx = x - s[k], dz = z - s[k + 1];
            final double past = Math.sqrt(dx * dx + dz * dz) - distance;
            if (past >= STEP_GORGE_RUN) continue;
            most = Math.max(most, (1.0 - Math.max(0.0, past - STEP_GORGE_HOLD) / (STEP_GORGE_RUN - STEP_GORGE_HOLD))
                    * Mth.clamp((s[k + 2] - 1.0) / STEP_GORGE_DROP, 0.0, 1.0));
        }
        return most;
    }

    public static double cutGorge(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, boolean levelled, int raise, double x,
            double z, double distance) {
        final double steps = levelled ? stepGorgeAt(river, raise, x, z, distance) : 0.0;
        return river.nearTunnel() ? Math.max(steps, mouthGorgeAt(river, x, z, distance)) : steps;
    }

    private static final double MOUTH_GORGE_HOLD = 24.0, MOUTH_GORGE_RUN = 90.0;

    public static double mouthGorge(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, double x, double z, double distance) {
        return river.nearTunnel() ? mouthGorgeAt(river, x, z, distance) : 0.0;
    }

    public static double pastMouth(double distance, double tunnel, double radius, float[] mouths, double x, double z) {
        final double past = distance - tunnel;
        final double beside = 1.0 - Mth.clamp((tunnel - radius - MOUTH_GORGE_HOLD) / (MOUTH_GORGE_RUN - MOUTH_GORGE_HOLD), 0.0, 1.0);
        if (past <= 0.0 || beside <= 0.0) return distance;
        final double wander = 1.0 + MOUTH_CLOSE_WANDER * Mth.clamp(
                RIVER_BED_NOISE.getValue(x * STEP_FACE_WANDER_SCALE + 911.0, z * STEP_FACE_WANDER_SCALE - 377.0), -1.0, 1.0);
        double further = past * past / MOUTH_CLOSE;
        double end = Double.MAX_VALUE;
        for (int k = 0; mouths != null && k < mouths.length; k += 2) {
            end = Math.min(end, Math.hypot(x - mouths[k], z - mouths[k + 1]));
        }
        final double own = 1.0 - Math.max(0.0, end - distance) / MOUTH_HEAD_NEAR;
        if (own > 0.0) {
            final double in = Math.sqrt(distance * distance - tunnel * tunnel);
            further = Math.max(further, own * (MOUTH_HEAD * in + in * in / MOUTH_HEAD_BACK));
        }
        return distance + further * wander * beside * beside * (3.0 - 2.0 * beside);
    }

    private static final double MOUTH_CLOSE = 70.0, MOUTH_CLOSE_WANDER = 0.5;
    private static final double MOUTH_HEAD = 1.0, MOUTH_HEAD_BACK = 30.0, MOUTH_HEAD_NEAR = 12.0;

    public static double beforeMouth(double distance, double radius, float[] mouths, double ox, double oz) {
        if (mouths == null || distance <= radius) return 0.0;
        double near = MOUTH_AHEAD;
        for (int k = 0; k < mouths.length; k += 2) near = Math.min(near, Math.hypot(ox - mouths[k], oz - mouths[k + 1]));
        final double t = 1.0 - near / MOUTH_AHEAD;
        return MOUTH_AHEAD_IN * (distance - radius) * t * t * (3.0 - 2.0 * t);
    }

    private static final double MOUTH_AHEAD = 32.0, MOUTH_AHEAD_IN = 0.9;

    private static double mouthGorgeAt(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, double x, double z, double distance) {
        final float[] m = river.tunnelMouths();
        double most = 0.0;
        for (int k = 0; m != null && k < m.length; k += 2) {
            final double dx = x - m[k], dz = z - m[k + 1], past = Math.sqrt(dx * dx + dz * dz) - distance;
            most = Math.max(most, 1.0 - Mth.clamp((past - MOUTH_GORGE_HOLD) / (MOUTH_GORGE_RUN - MOUTH_GORGE_HOLD), 0.0, 1.0));
        }
        return most * most * (3.0 - 2.0 * most);
    }

    private static final int GORGE_RAISE = 12;

    private static final double STEP_FACE_CLOSE = 4.0;

    private static final double STEP_FACE_WANDER = 10.0, STEP_FACE_WANDER_FROM = 5.0, STEP_FACE_WANDER_RAMP = 14.0,
            STEP_FACE_WANDER_SCALE = 0.04;

    public static double stepFaceDistance(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, int raise, double x,
            double z, double distance, double waterRadius) {
        if (aboveStepFace(river, raise, x, z, waterRadius)) return Double.POSITIVE_INFINITY;
        if (distance <= waterRadius) return distance;
        final float[] s = river.steps();
        if (s == null) return distance;

        final double far = waterRadius + Math.max(valleyReach() + VALLEY_WARP, GORGE_REACH + GORGE_ROUGH + 6.0) + 1.0;
        if (distance >= far) return distance;
        double most = distance;
        for (int k = 0; k < s.length; k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
            if (s[k + 3] != raise) continue;
            final double dx = x - s[k], dz = z - s[k + 1];
            final double line = -(dx * s[k + 4] + dz * s[k + 5]);
            if (line <= -STEP_FACE_WANDER) continue;
            final double off = Math.sqrt(dx * dx + dz * dz) - waterRadius;
            if (off >= STEP_GORGE_RUN) continue;

            final double wander = Mth.clamp((off - STEP_FACE_WANDER_FROM) / STEP_FACE_WANDER_RAMP, 0.0, 1.0);
            final double behind = wander <= 0.0 ? line : line + STEP_FACE_WANDER * wander
                    * Mth.clamp(RIVER_BED_NOISE.getValue(x * STEP_FACE_WANDER_SCALE + 911.0, z * STEP_FACE_WANDER_SCALE - 377.0),
                            -1.0, 1.0);
            if (behind <= 0.0) continue;
            final double t = 1.0 - Math.max(0.0, off - STEP_GORGE_HOLD) / (STEP_GORGE_RUN - STEP_GORGE_HOLD);
            final double closed = Math.min(far, waterRadius + (distance - waterRadius) * (1.0 + STEP_FACE_CLOSE * behind));
            most = Math.max(most, distance + (closed - distance) * t * t * (3.0 - 2.0 * t));
        }
        return most;
    }

    private static final double STEP_FACE_KEEP = 3.0;

    private static final double STEP_POOL_WIDEN = 2.0, STEP_POOL_BASE = 0.5, STEP_POOL_PER = 0.15, STEP_POOL_RUN = 10.0;

    private static double stepPoolWiden(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, int raise, double x, double z,
            double waterRadius) {
        final float[] s = river.steps();
        if (s == null || waterRadius <= 0.0) return 0.0;
        double near = Double.POSITIVE_INFINITY;
        for (int k = 0; k < s.length; k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
            if (s[k + 3] == raise && s[k + 2] >= STEP_RAPID) near = Math.min(near, Math.hypot(x - s[k], z - s[k + 1]));
        }
        final double past = near - waterRadius;
        if (past >= STEP_POOL_RUN) return 0.0;
        return Math.min(STEP_POOL_WIDEN, STEP_POOL_BASE + STEP_POOL_PER * waterRadius)
                * Math.min(1.0, 1.0 - past / STEP_POOL_RUN);
    }

    private static final double HEAD_STEP_WET = 12.0;

    private static final double STEP_HEAD_TIP = 20.0, STEP_HEAD_TAPER = 64.0;

    private static final double STEP_HEAD_CLOSE = 0.15;

    private static double dryStepFrom(com.AdamNew.dynamicwaters.river.RiverGraphEdge path,
            com.AdamNew.dynamicwaters.river.RiverGraphEdge head, int raise, double dryTo, double x, double z) {
        final double sx = head.source().x(), sz = head.source().y();
        com.AdamNew.dynamicwaters.river.RiverGraphEdge e = head;
        for (int hops = 0; e != null && hops < RAISED_HOLD_HOPS; hops++, e = e.drainEdge()) {
            final float[] s = e.steps();
            if (s != null) {
                final int own = Math.min(s.length,
                        com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS * (e.runs() - 1));
                for (int k = 0; k < own; k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
                    if (s[k + 3] != raise) continue;
                    return Math.hypot(s[k] - sx, s[k + 1] - sz) < dryTo ? Math.hypot(x - s[k], z - s[k + 1]) : Double.NaN;
                }
            }
            if (e == path) break;
        }
        return Double.NaN;
    }

    private static boolean dryAbove(com.AdamNew.dynamicwaters.river.RiverGraphEdge path,
            com.AdamNew.dynamicwaters.river.RiverGraphEdge head, int raise, double dryTo) {
        final double sx = head.source().x(), sz = head.source().y();
        com.AdamNew.dynamicwaters.river.RiverGraphEdge e = head;
        for (int hops = 0; e != null && hops < RAISED_HOLD_HOPS; hops++, e = e.drainEdge()) {
            final float[] s = e.steps();
            final int own = s == null ? 0 : Math.min(s.length,
                    com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS * (e.runs() - 1));
            for (int k = 0; k < own; k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
                if (Math.hypot(s[k] - sx, s[k + 1] - sz) >= dryTo) return false;
                if (Math.round(s[k + 3]) + Math.round(s[k + 2]) == raise) return true;
            }
            if (e == path) return false;
        }
        return false;
    }

    private static double stepFaceUp(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, int raise, double x, double z,
            double waterRadius) {
        final float[] s = river.steps();
        if (s == null) return Double.NaN;
        final double reach = waterRadius + STEP_FACE_KEEP;
        double up = Double.NaN;
        for (int k = 0; k < s.length; k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
            if (s[k + 3] != raise) continue;
            final double dx = x - s[k], dz = z - s[k + 1];
            final double ahead = dx * s[k + 4] + dz * s[k + 5];
            if (dx * dx + dz * dz < reach * reach && ahead < 0.0 && !(up <= -ahead)) up = -ahead;
        }
        return up;
    }

    public static boolean aboveStepFace(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, int raise, double x, double z,
            double waterRadius) {
        final float[] s = river.steps();
        if (s == null) return false;
        final double reach = waterRadius + STEP_FACE_KEEP;
        for (int k = 0; k < s.length; k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
            if (s[k + 3] != raise) continue;
            final double dx = x - s[k], dz = z - s[k + 1];
            if (dx * dx + dz * dz < reach * reach && dx * s[k + 4] + dz * s[k + 5] < 0.0) return true;
        }
        return false;
    }

    private static double stepPlungeAt(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, int raise, double x, double z) {
        final float[] s = river.steps();
        if (s == null) return 0.0;
        double most = 0.0;
        for (int k = 0; k < s.length; k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
            if (s[k + 3] != raise || s[k + 2] < STEP_RAPID) continue;
            final double dx = x - s[k], dz = z - s[k + 1];
            final double r = Math.sqrt(dx * dx + dz * dz);
            if (r >= STEP_PLUNGE_RUN) continue;
            most = Math.max(most, Math.min(STEP_PLUNGE_MOST, 1.0 + s[k + 2] * STEP_PLUNGE_PER) * (1.0 - r / STEP_PLUNGE_RUN));
        }
        return most;
    }

    private static boolean overStepLip(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, int run, double x, double z,
            double waterRadius) {
        final float[] s = river.steps();
        if (s == null || run < 0 || run + 1 >= river.runs()) return false;
        final int k = com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS * run;
        final double dx = x - s[k], dz = z - s[k + 1];
        final double reach = waterRadius + STEP_LIP;
        return dx * dx + dz * dz < reach * reach;
    }

    private static final double RAISED_HOLD = 32.0, RAISED_RISE = 0.2, RAISED_SPUR = 1.0;

    private static final double JUNCTION_FREE = 48.0;

    private static final double RAISED_GIVE = 1.0, RAISED_KEEP = 3.0;

    private static final double RAISED_BANK_REACH = RAISED_KEEP + 16.0;

    private static final double ESCARP_HOLD = 16.0, ESCARP_FADE = 16.0, ESCARP_FOOT = 6.0;
    private static final double ESCARP_SIDE = 6.0, ESCARP_SIDE_FADE = 10.0, ESCARP_SIDE_JITTER = 3.0,
            ESCARP_SIDE_SCALE = 0.09;

    private static final double RAISED_HOLD_REACH = RAISED_HOLD + 64.0;

    private static final int RAISED_HOLD_MOST = 8, RAISED_HOLD_HOPS = 64;

    public static final class HighWaters {
        final com.AdamNew.dynamicwaters.river.RiverGraphEdge[] edge =
                new com.AdamNew.dynamicwaters.river.RiverGraphEdge[RAISED_HOLD_MOST];
        final int[] level = new int[RAISED_HOLD_MOST];
        final int[] run = new int[RAISED_HOLD_MOST];
        final double[] out = new double[RAISED_HOLD_MOST];
        int count;

        double x, z;
        int seaLevel;

        public static java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> within(
                java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> rivers, double x0, double x1, double z0, double z1) {
            final java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> in = new java.util.ArrayList<>();
            for (com.AdamNew.dynamicwaters.river.RiverGraphEdge e : rivers) {
                if (!e.raised() || e.delta()) continue;
                if (e.fractal().boxGap(x0, x1, z0, z1) < e.maxWaterRadius() + RAISED_HOLD_REACH + 1.0) in.add(e);
            }
            return in;
        }

        public static HighWaters near(java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> rivers, double x, double z,
                int seaLevel, double[] on) {
            HighWaters h = null;
            for (com.AdamNew.dynamicwaters.river.RiverGraphEdge e : rivers) {
                if (!e.raised() || e.delta()) continue;
                final double r = waterRadiusAt(e, x, z);
                final double reach = r + RAISED_HOLD_REACH;
                if (e.fractal().boxDistanceSq(x, z) >= reach * reach) continue;
                for (int run = 0; run < e.runs(); run++) {
                    final int raise = e.runRaise(run);
                    if (raise <= 0) continue;
                    final double dSq = e.nearestInRun(run, x, z, reach * reach, on);
                    if (dSq >= reach * reach) continue;
                    final double out = Math.sqrt(dSq) - r;
                    if (out >= RAISED_HOLD_REACH) continue;
                    if (h == null) {
                        h = new HighWaters();
                        h.x = x;
                        h.z = z;
                        h.seaLevel = seaLevel;
                    }
                    int at = h.count;
                    if (at == RAISED_HOLD_MOST) {
                        at = 0;
                        for (int k = 1; k < RAISED_HOLD_MOST; k++) {
                            if (h.out[k] > h.out[at]) at = k;
                        }
                        if (out >= h.out[at]) continue;
                    } else {
                        h.count++;
                    }
                    h.edge[at] = e;
                    h.run[at] = run;
                    h.level[at] = seaLevel - 1 + raise;
                    h.out[at] = out;
                }
            }
            return h;
        }

        public int hold(com.AdamNew.dynamicwaters.river.RiverGraphEdge path, int rl, double lowOut) {
            int hold = Integer.MIN_VALUE;
            for (int i = 0; i < count; i++) {
                if (level[i] <= rl) continue;

                if (drainsInto(edge[i], path) && !overFall(edge[i], path, level[i], rl) && byJunction(edge[i], path)) continue;
                final double o = out[i];
                double h = level[i] + 1 + RAISED_RISE * Math.min(o, RAISED_HOLD) - RAISED_SPUR * Math.max(0.0, o - RAISED_HOLD);

                final double give = rl + 1 + RAISED_GIVE * Math.max(0.0, lowOut);
                final double escarp = lowOut >= ESCARP_FOOT ? escarpAt(edge[i], run[i], x, z, o) : 0.0;
                h = Math.min(h, give + escarp * Math.max(0.0, h - give));
                if (o <= RAISED_KEEP) h = Math.max(h, level[i] + 1);
                hold = Math.max(hold, (int) Math.floor(h));
            }
            return hold;
        }

        private static double escarpAt(com.AdamNew.dynamicwaters.river.RiverGraphEdge river, int run, double x, double z,
                double out) {
            final float[] s = river.steps();
            if (s == null || run + 1 >= river.runs()) return 0.0;
            final int k = com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS * run;
            if (k + 5 >= s.length || s[k + 2] < STEP_RAPID) return 0.0;
            final double up = -((x - s[k]) * s[k + 4] + (z - s[k + 1]) * s[k + 5]);
            if (up < 0.0) return 0.0;
            final double side = out + ESCARP_SIDE_JITTER * riverNoise(x * ESCARP_SIDE_SCALE, z * ESCARP_SIDE_SCALE);
            return (1.0 - Mth.clamp((up - ESCARP_HOLD) / ESCARP_FADE, 0.0, 1.0))
                    * (1.0 - Mth.clamp((side - ESCARP_SIDE) / ESCARP_SIDE_FADE, 0.0, 1.0));
        }

        private boolean overFall(com.AdamNew.dynamicwaters.river.RiverGraphEdge from,
                com.AdamNew.dynamicwaters.river.RiverGraphEdge path, int high, int rl) {
            com.AdamNew.dynamicwaters.river.RiverGraphEdge e = from;
            for (int hops = 0; e != null && hops < RAISED_HOLD_HOPS; hops++, e = e.drainEdge()) {
                final float[] s = e.steps();
                final int own = s == null ? 0
                        : Math.min(s.length, com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS * (e.runs() - 1));
                for (int k = 0; k < own; k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
                    if (s[k + 2] < STEP_RAPID || seaLevel - 1 + s[k + 3] <= rl) continue;
                    final int top = seaLevel - 1 + e.runRaise(k / com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS);
                    if (top <= high) return true;
                }
                if (e == path) break;
            }
            return false;
        }

        private boolean byJunction(com.AdamNew.dynamicwaters.river.RiverGraphEdge from,
                com.AdamNew.dynamicwaters.river.RiverGraphEdge to) {
            com.AdamNew.dynamicwaters.river.RiverGraphEdge e = from;
            for (int hops = 0; e != null && e != to && hops < RAISED_HOLD_HOPS; hops++) {
                if (e.drainEdge() == to) {
                    final double[] course = e.fractal().segments;
                    final double jx = course[course.length - 2], jz = course[course.length - 1];
                    final double reach = waterRadiusAt(to, jx, jz) + JUNCTION_FREE;
                    final double dx = x - jx, dz = z - jz;
                    return dx * dx + dz * dz < reach * reach;
                }
                e = e.drainEdge();
            }
            return true;
        }

        private static boolean drainsInto(com.AdamNew.dynamicwaters.river.RiverGraphEdge from,
                com.AdamNew.dynamicwaters.river.RiverGraphEdge to) {
            com.AdamNew.dynamicwaters.river.RiverGraphEdge e = from;
            for (int hops = 0; e != null && hops < RAISED_HOLD_HOPS; hops++, e = e.drainEdge()) {
                if (e == to) return true;
            }
            return false;
        }
    }

    private static final class Levels {
        private static final int MOST = 16;

        boolean raised;

        int water;

        int lip;
        final int[] level = new int[MOST], cut = new int[MOST];

        final int[] shoal = new int[MOST];
        int count;

        final int[] edgeLevel = new int[MOST];
        final double[] edgeOut = new double[MOST];

        final boolean[] edgeFace = new boolean[MOST];
        int edges;

        Levels clear() {
            raised = false;
            water = Integer.MAX_VALUE;
            lip = Integer.MIN_VALUE;
            count = 0;
            edges = 0;
            return this;
        }

        void edge(int y, double out, boolean face) {
            for (int k = 0; k < edges; k++) {
                if (edgeLevel[k] == y) {
                    edgeOut[k] = Math.min(edgeOut[k], out);
                    edgeFace[k] &= face;
                    return;
                }
            }
            if (edges < MOST) {
                edgeLevel[edges] = y;
                edgeOut[edges] = out;
                edgeFace[edges] = face;
                edges++;
            }
        }

        double lowerOut(int w) {
            double o = Double.MAX_VALUE;
            for (int k = 0; k < edges; k++) {
                if (edgeLevel[k] < w) o = Math.min(o, Math.max(0.0, edgeOut[k]));
            }
            return o;
        }

        double fallOut(int w) {
            double fall = Double.MAX_VALUE, step = Double.MAX_VALUE;
            for (int k = 0; k < edges; k++) {
                if (edgeLevel[k] >= w) continue;
                final double out = Math.max(0.0, edgeOut[k]);
                if (w - edgeLevel[k] >= STEP_RAPID) fall = Math.min(fall, out);
                else step = Math.min(step, out);
            }
            return step + STEP_SILL_NEXT < fall ? Double.MAX_VALUE : fall;
        }

        boolean underRapid(int w) {
            for (int k = 0; k < edges; k++) {
                if (edgeLevel[k] > w && edgeLevel[k] - w < STEP_RAPID && edgeOut[k] < 0.0) return true;
            }
            return false;
        }

        int coverOver(int w) {
            int c = Integer.MIN_VALUE;
            for (int k = 0; k < edges; k++) {
                if (edgeLevel[k] > w && edgeOut[k] < 0.0) c = Math.max(c, edgeLevel[k]);
            }
            return c;
        }

        double coverIn(int w) {
            double in = 0.0;
            for (int k = 0; k < edges; k++) {
                if (edgeLevel[k] > w) in = Math.max(in, -edgeOut[k]);
            }
            return in;
        }

        double outOf(int w) {
            double o = Double.MAX_VALUE;
            for (int k = 0; k < edges; k++) {
                if (edgeLevel[k] == w) o = Math.min(o, edgeOut[k]);
            }
            return o;
        }

        int lowerGive(int w) {
            double g = Double.MAX_VALUE;
            for (int k = 0; k < edges; k++) {
                if (edgeLevel[k] < w && !edgeFace[k]) {
                    g = Math.min(g, edgeLevel[k] + 1 + RAISED_GIVE * Math.max(0.0, edgeOut[k]));
                }
            }
            return g == Double.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.floor(g);
        }

        int bankWater(int w) {
            int at = w;
            for (int k = 0; k < edges; k++) {
                if (edgeLevel[k] != w || !edgeFace[k]) continue;
                for (int j = 0; j < edges; j++) {
                    if (edgeLevel[j] > at && edgeOut[j] < RAISED_BANK_REACH) at = edgeLevel[j];
                }
            }
            return at;
        }

        double inside(int w) {
            double in = 0.0;
            for (int k = 0; k < edges; k++) {
                if (edgeLevel[k] == w) in = Math.max(in, -edgeOut[k]);
            }
            return in;
        }

        void water(int y) {
            water = Math.min(water, y);
        }

        void lip(int y) {
            lip = Math.max(lip, y);
        }

        void cut(int y, int to) {
            for (int k = 0; k < count; k++) {
                if (level[k] == y) {
                    cut[k] = Math.min(cut[k], to);
                    return;
                }
            }
            if (count < MOST) {
                level[count] = y;
                cut[count] = to;
                shoal[count] = Integer.MIN_VALUE;
                count++;
            }
        }

        void shoal(int y, int bed) {
            for (int k = 0; k < count; k++) {
                if (level[k] == y) {
                    shoal[k] = Math.max(shoal[k], bed);
                    return;
                }
            }
        }

        int shoalUnder(int w) {
            int s = Integer.MIN_VALUE;
            for (int k = 0; k < count; k++) {
                if (level[k] <= w) s = Math.max(s, shoal[k]);
            }
            return s;
        }

        int settle(int none) {
            if (water == Integer.MAX_VALUE) {
                int low = Integer.MAX_VALUE, ground = Integer.MAX_VALUE;
                for (int k = 0; k < count; k++) {
                    low = Math.min(low, level[k]);
                    ground = Math.min(ground, cut[k]);
                }
                if (low == Integer.MAX_VALUE) return none;
                int bank = Integer.MIN_VALUE, under = Integer.MIN_VALUE;
                for (int k = 0; k < count; k++) {
                    if (level[k] > ground) continue;
                    under = Math.max(under, level[k]);
                    if (cut[k] == ground) bank = Math.max(bank, level[k]);
                }
                return bank != Integer.MIN_VALUE ? bank : under != Integer.MIN_VALUE ? under : low;
            }
            int w = water;
            for (boolean lowered = true; lowered; ) {
                lowered = false;
                for (int k = 0; k < count; k++) {
                    if (level[k] < w && cut[k] < w) {
                        w = level[k];
                        lowered = true;
                    }
                }
            }
            return w;
        }
    }

    private static boolean overTunnel(com.AdamNew.dynamicwaters.river.RiverGraphEdge path, double x, double z) {
        final double[] on = new double[3];
        path.fractal().nearestPointAlong(x, z, on);
        return path.tunnelAt(on[2]);
    }

    static double lowlandBowl(double radius) {
        return Math.min(NORMAL_RIVER_DEPTH, HEAD_DEPTH_PER_RADIUS * radius) * RIVER_SCALE.lowlandDepth();
    }

    static int sillAt(int level, double out) {
        return level - FALL_LIP_DEPTH - (int) Math.floor(Math.max(0.0, out - 1.0) * FALL_LIP_DEEPEN);
    }

    private static void lowlandPass(RiverCarving result, double x, double z, int originalY, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, boolean whole,
            double jitter, double floorNoise, WatershedLake columnLake, WatershedLake rimLake) {
        {
            int lakeHold = Integer.MIN_VALUE;
            boolean lakeHoldAsked = !whole || generator == null || level == null || randomState == null;

            MainRivers.buildForNearest(x, z, generator, level, randomState);

            WatershedContext mCtx = whole
                    ? evaluateWatershedContext(x, z, generator, level, randomState, generator == null)
                    : NO_MOUNTAIN_RIVER;

            final boolean gorgeMode = !Config.oldRiverTunnels();

            final boolean valleys = gorgeMode && com.AdamNew.dynamicwaters.terrain.LowlandCut.anyValley();
            final boolean cutTunnels = gorgeMode && com.AdamNew.dynamicwaters.terrain.LowlandCut.anyTunnel();
            final double[] cutShares = new double[2];

            final boolean beaches = Config.RIVER_BEACHES.get();
            final double[] onRiver = new double[3];

            final boolean terraced = com.AdamNew.dynamicwaters.river.RiverNetworkBuilder.terraced();
            final Levels levels = terraced ? new Levels().clear() : null;

            java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> nearbyRivers = com.AdamNew.dynamicwaters.MainRivers
                    .riversAt(x, z);

            double ragged = Double.NaN;

            int splitTop = Integer.MAX_VALUE, splitBed = Integer.MIN_VALUE;

            int splitLevel = Integer.MIN_VALUE;

            double fordDrop = Double.POSITIVE_INFINITY;
            double fordRock = Double.NEGATIVE_INFINITY;
            final double[] fordRockHere = new double[1];
            final boolean shallows = Config.RIVER_SHALLOWS.get() != Config.RiverShallows.OFF;
            final double[] riffle = {Double.POSITIVE_INFINITY, 0.0};
            double riffleDrop = Double.POSITIVE_INFINITY;

            double seaShoal = Double.NaN;
            final int nearbyCount = nearbyRivers.size();

            final boolean mayHold = terraced && com.AdamNew.dynamicwaters.river.RiverGraphEdge.anyRaised();
            boolean highAsked = false;
            HighWaters high = null;

            double runRadius = 0.0;
            for (int pathIndex = 0, nextRun = 0; pathIndex < nearbyCount; ) {
                final com.AdamNew.dynamicwaters.river.RiverGraphEdge path = nearbyRivers.get(pathIndex);

                final boolean raisedPath = terraced && path.levelled();
                final int run = raisedPath ? nextRun : -1;
                nextRun = raisedPath && nextRun + 1 < path.runs() ? nextRun + 1 : 0;
                if (nextRun == 0) pathIndex++;

                if (run <= 0) runRadius = waterRadiusAt(path, x, z);
                double maxRadius = runRadius;
                if (path.delta()) {
                    if (Double.isNaN(ragged)) ragged = deltaRagged(x, z);
                    maxRadius *= ragged;
                }

                final boolean valleyHere = valleys && !path.delta();
                double furthest = valleyHere ? maxRadius + valleyReach() + VALLEY_WARP + 1.0
                        : gorgeMode ? maxRadius + GORGE_REACH + GORGE_ROUGH + 6.0 : maxRadius * 2.0 + 1.0;
                if (path.delta()) {
                    furthest = Math.max(furthest + (gorgeMode ? DELTA_GORGE_FLATS : 0.0), maxRadius + DELTA_PLAIN + 1.0);
                }

                if (gorgeMode && !path.sourceEdge()) furthest += HEAD_END_MAX;

                if (raisedPath) furthest = Math.max(furthest, maxRadius + GORGE_REACH + GORGE_ROUGH + 6.0);
                if (path.fractal().boxDistanceSq(x, z) >= furthest * furthest) {
                    if (LAB_CARVE_AT != null && labCarveHere(Mth.floor(x), Mth.floor(z))) {
                        com.mojang.logging.LogUtils.getLogger().info("Dynamic Waters lab: drop {} {} edge {},{} run {} box {} furthest {}",
                                Mth.floor(x), Mth.floor(z), path.source().x(), path.source().y(), run,
                                Math.sqrt(path.fractal().boxDistanceSq(x, z)), furthest);
                    }
                    continue;
                }

                double runLimit = Double.MAX_VALUE;
                if (raisedPath && (path.headEdge() == null || run > 0
                        || path.headEdge().headRaise() != path.runRaise(run))) {
                    final double far = Math.max(furthest,
                            maxRadius + Math.max(maxRadius, bankMeet(maxRadius) + OPEN_BANK_MEET_MARGIN) + 1.0);
                    runLimit = far * far;
                }

                final boolean tunnelled = path.nearTunnel();
                final double runSq = tunnelled ? path.nearestOpen(run, x, z, runLimit, onRiver)
                        : raisedPath ? path.nearestInRun(run, x, z, runLimit, onRiver) : 0.0;
                if (runSq >= runLimit) {
                    if (raisedPath) levels.raised = true;
                    continue;
                }
                final boolean overVault = tunnelled && overTunnel(path, x, z);
                double rawDistance = Math.sqrt(raisedPath || tunnelled ? runSq
                        : gorgeMode ? path.fractal().nearestPoint(x, z, onRiver)
                        : path.fractal().intersectDistance(x, z));

                final int rl = seaLevel - 1 + (raisedPath ? path.runRaise(run) : 0);
                double stepGorge = 0.0, plunge = 0.0;
                boolean lip = false;

                boolean aboveStep = false;
                if (raisedPath) {
                    stepGorge = stepGorgeAt(path, rl - (seaLevel - 1), x, z, rawDistance);
                    plunge = stepPlungeAt(path, rl - (seaLevel - 1), x, z);
                    lip = overStepLip(path, run, x, z, maxRadius);
                    levels.raised = true;
                    final double plainDistance = rawDistance;
                    rawDistance = stepFaceDistance(path, rl - (seaLevel - 1), x, z, rawDistance, maxRadius);
                    aboveStep = rawDistance > plainDistance;

                    if (rawDistance == Double.POSITIVE_INFINITY) {
                        final double up = stepFaceUp(path, rl - (seaLevel - 1), x, z, maxRadius);
                        if (up < STEP_SILL_RUN) levels.edge(rl, up, true);
                        if (LAB_CARVE_AT != null && labCarveHere(Mth.floor(x), Mth.floor(z))) {
                            com.mojang.logging.LogUtils.getLogger().info("Dynamic Waters lab: drop {} {} edge {},{} run {} face",
                                    Mth.floor(x), Mth.floor(z), path.source().x(), path.source().y(), run);
                        }
                        continue;
                    }
                }

                final double mouth = tunnelled ? mouthGorgeAt(path, x, z, Math.sqrt(runSq)) : 0.0;
                stepGorge = Math.max(stepGorge, mouth);

                final double valleyDistance = rawDistance;

                double canyonRadius = maxRadius;
                double waterRadius = maxRadius;

                double pastTip = 0.0;
                double headSlot = 1.0;

                double wallRadius = maxRadius;

                boolean stepHead = false;

                final com.AdamNew.dynamicwaters.river.RiverGraphEdge head = path.headEdge();
                final boolean underStep = head != null && terraced
                        && (run > 0 || head.headRaise() != rl - (seaLevel - 1));
                if (head != null) {
                    double sx = head.source().x();
                    double sz = head.source().y();
                    double distToSource = Math.sqrt((x - sx) * (x - sx) + (z - sz) * (z - sz));

                    if (distToSource < HEAD_TAPER + (gorgeMode ? HEAD_FEED_WIDEN : 0.0)) {
                        final HeadFeed feed = whole ? headFeed(head, generator, level, randomState) : NO_FEED;
                        final double fedFrom = feed.distToSource() - feed.width();

                        final double[] under = gorgeMode ? feedUnderStep(head, feed) : null;
                        final boolean fed = gorgeMode && feed != NO_FEED && (under == null || rl - (seaLevel - 1) <= under[1]);
                        final double widen = fed ? Math.max(HEAD_FEED_WIDEN, HEAD_TAPER - fedFrom) : 0.0;
                        final double least = Math.min(maxRadius, feed.width() * HEAD_FEED_MARGIN);
                        final double tipLen = fed ? fedTipLen(least, fedFrom, under) : 0.0;

                        if (fed && tipLen > fedFrom && !underStep) {
                            final double[] past = new double[2];
                            if (pastSource(head, x, z, tipLen - fedFrom, feed, least, past) && past[0] < rawDistance) {
                                rawDistance = past[0];
                                distToSource = past[1];
                            }
                        }

                        final double dryTo = fed && under != null ? feed.distToSource()
                                : (fed ? Math.min(fedFrom - tipLen, HEAD_WATER_FROM) : HEAD_WATER_FROM) + HEAD_STEP_WET;
                        final double fromStep = underStep ? dryStepFrom(path, head, rl - (seaLevel - 1), dryTo, x, z)
                                : Double.NaN;

                        stepHead = !Double.isNaN(fromStep);
                        if (stepHead && !fed) {
                            if (fromStep < STEP_HEAD_TAPER) {
                                final double taper = Mth.clamp(
                                        (fromStep - STEP_HEAD_TIP) / (STEP_HEAD_TAPER - STEP_HEAD_TIP), 0.0, 1.0);
                                waterRadius = headWater(maxRadius, taper, gorgeMode);
                                canyonRadius = gorgeMode ? waterRadius
                                        : maxRadius * Mth.clamp(fromStep / STEP_HEAD_TAPER, 0.01, 1.0);
                                wallRadius = waterRadius;
                                if (gorgeMode) {
                                    pastTip = Math.max(0.0, STEP_HEAD_TIP - fromStep);
                                    headSlot = HEAD_SLOT + (1.0 - HEAD_SLOT) * wallRadius / maxRadius;
                                }
                            }
                        } else if (distToSource < (fed ? fedFrom + widen : HEAD_TAPER)) {
                            canyonRadius = maxRadius * Mth.clamp(distToSource / HEAD_TAPER, 0.01, 1.0);

                            final double taper = Mth.clamp(
                                    (distToSource - HEAD_WATER_FROM) / (HEAD_TAPER - HEAD_WATER_FROM), 0.0, 1.0);
                            waterRadius = headWater(maxRadius, taper, gorgeMode);

                            final double routeRadius = waterRadius;
                            double tipAt = HEAD_WATER_FROM;
                            if (!fed && raisedPath && dryAbove(path, head, rl - (seaLevel - 1), dryTo)) {
                                waterRadius = 0.0;
                                pastTip = Math.max(1.0, dryTo - distToSource);
                            }
                            if (fed) {
                                tipAt = fedFrom - tipLen;
                                waterRadius = fedWater(distToSource, fedFrom, tipLen, least, maxRadius, widen,
                                        under == null && !stepHead ? waterRadius : 0.0);
                            } else if (under == null && distToSource >= fedFrom) {
                                waterRadius = Math.max(waterRadius, least);
                                canyonRadius = Math.max(canyonRadius, least);
                            }
                            wallRadius = waterRadius;
                            if (gorgeMode) {
                                canyonRadius = waterRadius;

                                wallRadius = Math.max(waterRadius, routeRadius);

                                if (!underStep) pastTip = Math.max(pastTip, Math.min(tipAt, HEAD_WATER_FROM) - distToSource);
                                else if (stepHead) pastTip = Math.max(0.0, tipAt - distToSource);
                                headSlot = HEAD_SLOT + (1.0 - HEAD_SLOT) * wallRadius / maxRadius;
                            }
                        }
                    }
                }

                if (stepHead) plunge = 0.0;
                if (raisedPath && !stepHead) {
                    final double pool = stepPoolWiden(path, rl - (seaLevel - 1), x, z, waterRadius);
                    if (pool > 0.0) {
                        waterRadius += pool;
                        canyonRadius += pool;
                        wallRadius += pool;
                    }
                }

                double gorge = 0.0;
                double gorgeDepth = 0.0;

                final double gorgeReach = path.delta()
                        ? Math.max(waterRadius, wallRadius) + GORGE_REACH + GORGE_ROUGH + 3.0 + DELTA_GORGE_FLATS
                        : Math.max(Math.max(waterRadius, wallRadius) + GORGE_REACH + GORGE_ROUGH + 3.0,
                                maxRadius + bankMeet(maxRadius) + OPEN_BANK_MEET_MARGIN);

                double valleyShare = 0.0, tunnelShare = 0.0;
                double riverGround = Double.NaN;
                if ((valleyHere || cutTunnels) && !path.delta()) {
                    if (com.AdamNew.dynamicwaters.terrain.LowlandCut.allValley()) {
                        valleyShare = 1.0;
                    } else {
                        riverGround = generator != null && randomState != null
                                ? coarseGroundAt(onRiver[0], onRiver[1], generator, randomState)
                                : originalY;

                        cutSharesAt(path, x, z, onRiver[0], onRiver[1], riverGround - (rl - (seaLevel - 1)), generator,
                                randomState, cutShares);
                        valleyShare = cutShares[0];
                        tunnelShare = cutShares[1];
                    }
                }

                if (stepGorge > 0.0) valleyShare *= 1.0 - stepGorge;
                final boolean valley = valleyShare > 0.0;
                if (gorgeMode && valleyShare + tunnelShare < 1.0 && rawDistance < gorgeReach) {
                    if (Double.isNaN(riverGround)) {
                        riverGround = generator != null && randomState != null
                                ? coarseGroundAt(onRiver[0], onRiver[1], generator, randomState)
                                : originalY;
                    }

                    final double gorgeGround = path.delta() ? Math.max(riverGround, originalY) : riverGround;

                    final double t = Mth.clamp((gorgeGround - GORGE_FROM - (rl - (seaLevel - 1))) / GORGE_RAMP, 0.0, 1.0);
                    gorge = Math.max(t * t * (3.0 - 2.0 * t), stepGorge) * (1.0 - valleyShare - tunnelShare);

                    gorgeDepth = Math.max(8.0, (gorgeGround - rl) * 1.1 + 6.0);
                }
                final boolean inReach = rawDistance < (path.delta() ? maxRadius + DELTA_PLAIN
                        : valley ? maxRadius + valleyReach() + VALLEY_WARP
                        : gorgeMode ? maxRadius + Math.max(maxRadius, bankMeet(maxRadius) + OPEN_BANK_MEET_MARGIN)
                        : maxRadius * 2.0);
                if (!inReach && !(gorge > 0.0 && rawDistance < gorgeReach)) {
                    if (LAB_CARVE_AT != null && labCarveHere(Mth.floor(x), Mth.floor(z))) {
                        com.mojang.logging.LogUtils.getLogger().info("Dynamic Waters lab: drop {} {} edge {},{} run {} reach d {} valley {} stepGorge {} gorge {} water {} max {}",
                                Mth.floor(x), Mth.floor(z), path.source().x(), path.source().y(), run, rawDistance,
                                valleyShare, stepGorge, gorge, waterRadius, maxRadius);
                    }
                    continue;
                }
                double distance = Math.max(0, rawDistance + jitter * (canyonRadius / 10.0));

                double baselineY = rl;
                double heightDiffForWidth = originalY - baselineY;
                double widthFactor = Math.min(1.0, Math.max(0.0, (heightDiffForWidth - 3.0) / 10.0));

                double tunnelFactor = gorgeMode ? tunnelShare
                        : Math.min(1.0, Math.max(0.0, (originalY - Config.NORMAL_RIVER_CANYON_HEIGHT.get()) / 8.0));

                final double split = gorgeMode && tunnelShare < 0.5 && rawDistance < waterRadius && !overVault && riverSplits(path)
                        ? riverSplitDepth(path, x, z, maxRadius) - (maxRadius - waterRadius) : RIVER_SPLIT_NONE;

                if (!gorgeMode && mCtx.bestPath != null) {
                    double distToWatershed = mCtx.distance - mCtx.width;
                    if (distToWatershed < 25.0 && distToWatershed > -10.0) {
                        double forceTunnel;
                        if (distToWatershed < 15.0) {
                            forceTunnel = 1.0;
                        } else {
                            forceTunnel = 1.0 - ((distToWatershed - 15.0) / 10.0);
                        }

                        double mRiverHeightAboveSea = Math.max(0, mCtx.bestY - rl);
                        double heightFade = Math.min(1.0, mRiverHeightAboveSea / 8.0);

                        double nodeFade = Math.min(1.0, mCtx.bestNodeIndex / 15.0);
                        double combinedFade = Math.max(heightFade, nodeFade);

                        forceTunnel *= combinedFade;
                        tunnelFactor = Math.max(tunnelFactor, forceTunnel);
                    }
                }

                double bankNoise = RIVER_BED_NOISE.getValue(x * 0.05, z * 0.05) * 3.0;

                double reqBankWidth;
                double hDiff = Math.max(0.0, originalY - baselineY);

                double oldBaseWidth = 16.0 * (1.0 - widthFactor) + 4.0 * widthFactor;
                if (originalY - (rl - (seaLevel - 1)) < 80) {
                    double reqNormSq = hDiff / 5.6;
                    double reqNorm = Math.sqrt(Math.max(1.0, reqNormSq));

                    double valleyBankWidth = (reqNorm - 1.0) * canyonRadius;
                    reqBankWidth = valleyBankWidth * (1.0 - tunnelFactor) + oldBaseWidth * tunnelFactor;
                } else {
                    reqBankWidth = oldBaseWidth;
                }

                double baseWidth = Math.min(70.0, reqBankWidth + 5.0);

                double bankMultiplier = 1.0 - Math.min(1.0, tunnelFactor * 1.5);
                double targetBankWidth = (baseWidth + bankNoise) * bankMultiplier;

                final int tunnelLedge = tunnelFactor > 0.0 ? Config.NORMAL_TUNNEL_LEDGE.get() : 0;
                targetBankWidth = Math.max(targetBankWidth, tunnelLedge * tunnelFactor);

                if (mCtx.bestPath != null) {
                    double distToMouth = mCtx.distance;
                    double mRiverHeightAboveSea = Math.max(0, mCtx.bestY - rl);

                    if (distToMouth < 25.0 && mRiverHeightAboveSea < 8.0 && mCtx.bestNodeIndex < 12) {
                        double distFade = Math.max(0.0, 1.0 - distToMouth / 25.0);
                        double heightFadeMouth = Math.max(0.0, 1.0 - mRiverHeightAboveSea / 8.0);
                        double mouthNodeFade = Math.max(0.0, 1.0 - mCtx.bestNodeIndex / 12.0);
                        double mouthFlare = distFade * heightFadeMouth * mouthNodeFade;

                        targetBankWidth = Math.max(targetBankWidth, 12.0 * mouthFlare);
                    }
                }

                if (targetBankWidth < 0.0)
                    targetBankWidth = 0.0;

                if (path.delta()) targetBankWidth = Math.max(targetBankWidth, DELTA_PLAIN);

                if (valley) targetBankWidth = valleyReach() + VALLEY_WARP;

                if (gorgeMode && valleyShare < 1.0 && !path.delta() && tunnelFactor <= 0.0
                        && (mCtx.bestPath == null || mCtx.distance > mCtx.width + GORGE_HOLD + OPEN_BANK_STREAM_CLEAR)) {
                    targetBankWidth = Math.max(targetBankWidth, Math.min(bankMeet(canyonRadius), hDiff / BANK_TALUS) + 1.0);
                }

                final double close = (stepHead ? STEP_HEAD_CLOSE : HEAD_CLOSE) * pastTip;
                final double edgeOut = distance - canyonRadius + close;
                if (waterRadius > 0.0) result.rock(distance - waterRadius + close, rl, 0.0);
                final boolean inCanyon = inReach && (edgeOut < targetBankWidth || edgeOut < 0.0);
                if (inCanyon || (gorge > 0.0 && distance >= waterRadius)) {
                    double totalWidth = canyonRadius + targetBankWidth;
                    double totalNormDist = (totalWidth > 0) ? Math.min(1.0, distance / totalWidth) : 1.0;

                    double tunnelArch = Math.cos(totalNormDist * Math.PI / 2.0);

                    double t2 = totalNormDist * totalNormDist;
                    double canyonArch = 1.0 - (t2 * t2);

                    double arch = canyonArch * (1.0 - tunnelFactor) + tunnelArch * tunnelFactor;

                    double canyonNoise = Math.max(0.0, RIVER_BED_NOISE.getValue(x * 0.02, z * 0.02));

                    double openH = Math.max(20.0, heightDiffForWidth + 15.0);
                    double tunnelH = tunnelFactor > 0.0 ? Config.NORMAL_TUNNEL_HEIGHT.get() + 4.0 * canyonNoise : 0.0;
                    double H = openH * (1.0 - tunnelFactor) + tunnelH * tunnelFactor;

                    if (distance < result.distanceFromCenter) {
                        result.distanceFromCenter = distance;
                        result.channelWidth = canyonRadius;
                        result.waterRadius = waterRadius;
                    }

                    final double waterOut = overVault ? Math.max(0.0, distance - waterRadius) : distance - waterRadius;
                    if (waterRadius > 0.0) result.waterEdge = Math.min(result.waterEdge, waterOut);

                    if (terraced && waterRadius > 0.0) levels.edge(rl, waterOut, aboveStep);

                    int absoluteRoofY = (int) Math.floor(baselineY + H * arch);

                    if (gorge > 0.0) {
                        absoluteRoofY = inCanyon ? (int) Math.round(absoluteRoofY + (skyY - absoluteRoofY) * gorge) : skyY;
                    }

                    if (valleyShare >= 0.5 || path.delta()) absoluteRoofY = skyY;

                    if (split > 0.0 && originalY >= rl) {
                        final boolean gravelBar = beaches && grassyStretch(path);
                        final int top = Math.min(originalY, rl + (gravelBar ? (split >= GRAVEL_BAR_HUMP ? 1 : 0)
                                : Math.min(RIVER_SPLIT_TOP, (int) (split * RIVER_SPLIT_RISE))));
                        splitTop = Math.min(splitTop, top);
                        splitLevel = Math.max(splitLevel, rl);
                        if (terraced) levels.cut(rl, top);
                        result.modifies = true;
                        result.cavernRoofY = Math.max(result.cavernRoofY, absoluteRoofY);
                        result.skinLevel = Math.max(result.skinLevel, rl);
                        result.sealFloorY = Math.min(result.sealFloorY, top - 3);
                        if (gravelBar) {
                            result.gravelBar = true;
                            result.pointBar = true;
                        }

                        double bars = RIVER_SPLIT_BAR;
                        if (beaches && !gravelBar && !path.delta() && tunnelFactor < 0.5) {
                            final double shore = beachWidth(x, z);
                            bars = Math.min(bars, shore);
                            final byte b = split < BEACH_EDGE_OUT ? BEACH_EDGE : split < shore ? BEACH_SHORE
                                    : split < shore + BEACH_RIM ? BEACH_TOP : 0;
                            if (b != 0 && (result.beach == 0 || result.beach == BEACH_TOP || result.beach == BEACH_DEEP)) {
                                result.beach = b;
                            }
                        }
                        if (split < bars) result.pointBar = true;
                        if (top < originalY - 1) result.dressCut = true;
                    } else if (distance < waterRadius && !overVault) {
                        result.isMainRiverWater = true;
                        if (path.delta()) result.deltaWater = true;
                        result.modifies = true;

                        if (tunnelFactor >= 0.99 && Config.NORMAL_TUNNEL_PILLARS.get()) {
                            int hash = (int) (x * 31337 + z * 42069);
                            hash ^= (hash >> 16);
                            if (Math.abs(hash % 1000) < 2) {
                                result.isPillar = true;
                            }
                        }

                        double tBed = (waterRadius > 0) ? distance / waterRadius : 1.0;
                        if (tBed > 1.0)
                            tBed = 1.0;
                        double clampedFloorNoise = floorNoise * Math.max(0.0, 1.0 - tBed * 2.0);

                        double bowl = Math.min(NORMAL_RIVER_DEPTH, HEAD_DEPTH_PER_RADIUS * waterRadius)
                                * RIVER_SCALE.lowlandDepth() * (1.0 - tBed * tBed);
                        double riverHeight = lowlandBed(rl, bowl, clampedFloorNoise);
                        if (shallows && !path.delta() && tunnelFactor < 0.5 && split <= 0.0) {
                            RiverRiffles.at(path, x, z, waterRadius, riffle);
                            plunge = Math.max(plunge, riffle[1]);
                            riffleDrop = Math.min(riffleDrop, riffle[0]);
                        }

                        if (plunge > 0.0) riverHeight -= plunge * (1.0 - tBed * tBed);
                        int localTargetY = (int) Math.floor(Math.min(riverHeight, originalY));

                        final boolean underSea = rl == seaLevel - 1 && originalY <= seaLevel - 1 - SEA_DEPTH && !path.inland();
                        if (underSea && Double.isNaN(seaShoal)) {
                            seaShoal = seaShoal(x, z, seaLevel, generator, randomState);
                        }
                        final boolean outAtSea = underSea && seaShoal >= 0.0;
                        if (outAtSea) {
                            result.atSea = true;
                            if (localTargetY < originalY) {
                                localTargetY = (int) Math.floor(localTargetY + (originalY - localTargetY) * seaShoal);
                            }
                        }

                        if (!path.delta() && tunnelFactor < 0.5 && split <= 0.0 && !outAtSea && Config.RIVER_FORDS.get()) {
                            fordDrop = Math.min(fordDrop, RiverFords.shallow(path, x, z, waterRadius, fordRockHere));
                            fordRock = Math.max(fordRock, fordRockHere[0]);
                        }

                        final int shoal = Math.min(rl - 1, (int) Math.floor(rl
                                + Math.min(0.0, split) * RIVER_SPLIT_SHOAL * Math.max(1.0, RIVER_SCALE.lowlandDepth())));
                        splitBed = Math.max(splitBed, shoal);
                        if (split > -RIVER_SPLIT_FADE) splitLevel = Math.max(splitLevel, rl);

                        if (absoluteRoofY < originalY - 2 && tunnelFactor > 0.8 && Config.NORMAL_TUNNEL_FORMATIONS.get()) {
                            double sNoise = SPELEOTHEM_NOISE.getValue(x * 0.4, z * 0.4);
                            if (sNoise > 0.65)
                                localTargetY += (int) ((sNoise - 0.65) * 12.0);
                            if (sNoise < -0.65)
                                absoluteRoofY -= (int) ((Math.abs(sNoise) - 0.65) * 12.0);
                        }

                        result.targetY = Math.min(result.targetY, localTargetY);
                        if (terraced) {
                            levels.water(rl);
                            levels.cut(rl, localTargetY);
                            levels.shoal(rl, shoal);
                            if (lip) levels.lip(rl);
                        }
                        result.cavernRoofY = Math.max(result.cavernRoofY, absoluteRoofY);

                        if (beaches && !path.delta() && tunnelFactor < 0.5 && split <= 0.0 && !outAtSea) {
                            if (waterRadius - distance < BEACH_BED_IN || split > -BEACH_BED_IN) {
                                if (result.beach == 0 || result.beach == BEACH_DEEP) result.beach = BEACH_BED;
                            } else if (result.beach == 0) {
                                result.beach = BEACH_DEEP;
                            }
                        }

                        if (!outAtSea) result.skinLevel = Math.max(result.skinLevel, rl);
                    } else {
                        if (((inCanyon && targetBankWidth > 0.0) || gorge > 0.0)
                                && !(raisedPath && rl > seaLevel - 1 && originalY <= rl)) {
                            int slopeY = originalY;

                            int bankBase = originalY;
                            if (inCanyon && targetBankWidth > 0.0) {
                                final double dOut = Math.max(0.0, edgeOut);

                                int valleyY = originalY, bankY = originalY;

                                if (valley && valleyRiseLeast(Math.max(0.0, valleyDistance - maxRadius), maxRadius)
                                        < originalY - baselineY) {
                                    final double valleyOut = Math.max(0.0, valleyDistance - maxRadius);

                                    final double climbOver = (generator != null && randomState != null
                                            ? coarseGroundAt(x, z, generator, randomState) : originalY) - baselineY;
                                    final double rise = valleyRise(x, z, valleyOut, maxRadius, originalY - baselineY, climbOver);
                                    valleyY = rise == Double.MAX_VALUE ? originalY : (int) Math.floor(baselineY + rise);

                                    int hold = Integer.MIN_VALUE;

                                    if (mCtx.bestPath != null && valleyStreamLevel(mCtx) > rl) {
                                        hold = (int) Math.floor(valleyStreamLevel(mCtx) + 1
                                                - Math.max(0.0, mCtx.distance - mCtx.width - VALLEY_SPUR_HOLD) * VALLEY_SPUR);
                                        if (hold > valleyY && atRavineRim(mCtx, seaLevel, generator, level, randomState)) {
                                            hold = Integer.MIN_VALUE;
                                        }
                                    }
                                    if (valleyY < originalY && !lakeHoldAsked) {
                                        lakeHold = lakeRimHold(x, z, seaLevel, rimLake, generator, level, randomState);
                                        lakeHoldAsked = true;
                                    }
                                    hold = Math.max(hold, lakeHold);
                                    valleyY = Math.min(originalY, Math.max(valleyY, hold));
                                }
                                if (valleyShare < 1.0) {
                                    final double bankReach = path.delta() ? DELTA_PLAIN : bankMeet(canyonRadius);
                                    final double talus = path.delta() ? DELTA_PLAIN_SLOPE : BANK_TALUS;
                                    bankY = Math.min(originalY, (int) Math.floor(baselineY
                                            + ChannelForm.bankRise(dOut, originalY - baselineY, bankReach, talus)));
                                }
                                slopeY = valleyShare >= 1.0 ? valleyY : valleyShare <= 0.0 ? bankY
                                        : (int) Math.round(bankY + (valleyY - bankY) * valleyShare);
                                if (slopeY < originalY) {
                                    if (!lakeHoldAsked) {
                                        lakeHold = lakeRimHold(x, z, seaLevel, rimLake, generator, level, randomState);
                                        lakeHoldAsked = true;
                                    }
                                    slopeY = Math.min(originalY, Math.max(slopeY, lakeHold));
                                }
                                bankBase = bankY;

                                if (valley && slopeY < originalY) result.gorgeSeal = true;

                                if (valley && !result.gorgeSeal
                                        && valleyRiseLeast(Math.max(0.0, valleyDistance - maxRadius - GORGE_SEAL), maxRadius)
                                                < originalY - baselineY) {
                                    final double behind = valleyRise(x, z, Math.max(0.0, valleyDistance - maxRadius - GORGE_SEAL),
                                            maxRadius, originalY - baselineY, (generator != null && randomState != null
                                                    ? coarseGroundAt(x, z, generator, randomState) : originalY) - baselineY);
                                    if (behind != Double.MAX_VALUE && baselineY + behind < originalY) result.gorgeSeal = true;
                                }

                                if (tunnelLedge > 0 && tunnelFactor > 0.8) {
                                    final double s = Math.min(1.0, dOut / targetBankWidth);
                                    slopeY = Math.min(slopeY, rl + 1 + (int) Math.round(
                                            TUNNEL_WAIST * (1.0 - Math.cos(s * Math.PI / 2.0))));
                                }

                                slopeY = Math.min(slopeY, originalY);

                                if (path.delta() && slopeY <= baselineY + DELTA_FLAT_ABOVE) {
                                    result.deltaFlat = true;
                                    result.deltaShore = Math.min(result.deltaShore, dOut);
                                }
                            }

                            final boolean shoreHere = beaches && !path.delta() && tunnelFactor < 0.5 && split <= 0.0 && !overVault
                                    && columnLake == null && waterRadius >= BEACH_WATER_MIN
                                    && (mCtx.bestPath == null || mCtx.distance > mCtx.width + GORGE_HOLD + 2.0
                                            || mCtx.bestY <= rl);
                            final double shore = shoreHere ? beachWidth(x, z) : 0.0;
                            if (gorge > 0.0) {
                                final double headOut = distance - wallRadius - shore + close;
                                final double flats = path.delta() ? DELTA_GORGE_FLATS : 0.0;
                                final double wallOut = headOut / headSlot - flats;

                                final double wallDepth = path.delta() || generator == null || randomState == null
                                        ? gorgeDepth
                                        : gorgeClimb(gorgeDepth, coarseGroundAt(x, z, generator, randomState), rl);
                                int wallY = gorgeWallY(x, z, Math.max(0.0, wallOut), originalY, rl, wallDepth, mouth);
                                boolean steep = GORGE_PROFILE.get().lastSteep;

                                if (headSlot < 1.0 && !stepHead && wallY > rl + HEAD_SLOT_DEPTH) {
                                    final double openOut = headOut - flats;
                                    final int openY = gorgeWallY(x, z, Math.max(0.0, openOut), originalY, rl, wallDepth, mouth);
                                    final int slotTop = rl + HEAD_SLOT_DEPTH;
                                    if (openY < wallY) {
                                        wallY = Math.max(slotTop, openY);
                                        steep = openY > slotTop && GORGE_PROFILE.get().lastSteep;
                                    }
                                }

                                final int gorgeY = path.delta() ? Math.min(wallY, slopeY) : wallY;

                                slopeY = valleyShare > 0.0 && valleyShare < 1.0 && !path.delta()
                                        ? (int) Math.round(slopeY + (gorgeY - bankBase) * gorge)
                                        : (int) Math.round(slopeY + (gorgeY - slopeY) * gorge);

                                int hold = Integer.MIN_VALUE;
                                if (mCtx.bestPath != null && mCtx.distance < mCtx.width + GORGE_HOLD && mCtx.bestY > rl
                                        && !atRavineRim(mCtx, seaLevel, generator, level, randomState)) {
                                    hold = mCtx.bestY + 1;
                                }
                                if (slopeY < originalY && !lakeHoldAsked) {
                                    lakeHold = lakeRimHold(x, z, seaLevel, rimLake, generator, level, randomState);
                                    lakeHoldAsked = true;
                                }
                                hold = Math.max(hold, lakeHold);
                                slopeY = Math.min(originalY, Math.max(slopeY, hold));
                                if (gorge >= 0.5) {
                                    if (slopeY < originalY) {
                                        if (!result.gorgeWall || slopeY < result.targetY) result.gorgeSteep = steep;
                                        result.gorgeWall = true;
                                        result.gorgeSeal = true;
                                    } else if (gorgeWallY(x, z, wallOut - GORGE_SEAL, originalY,
                                            rl, wallDepth, mouth) < originalY) {
                                        result.gorgeSeal = true;
                                    }
                                }
                            }

                            final double shoreOut = distance - waterRadius + close;
                            if (shoreHere && slopeY >= rl && originalY >= rl) {
                                if (shoreOut < shore) {
                                    slopeY = rl;
                                    result.beach = shoreOut < BEACH_EDGE_OUT ? BEACH_EDGE : BEACH_SHORE;
                                } else {
                                    if (shoreOut < shore + BEACH_STEPS && gorge < 0.5) {
                                        slopeY = Math.min(slopeY, rl + 1 + (int) Math.floor(shoreOut - shore));
                                    }
                                    if (shoreOut < shore + BEACH_RIM && slopeY <= rl + BEACH_RIM_RISE
                                            && result.beach == 0) {
                                        result.beach = BEACH_TOP;
                                    }
                                }
                            }

                            if (mayHold && slopeY < originalY && !highAsked) {
                                highAsked = true;
                                high = HighWaters.near(nearbyRivers, x, z, seaLevel, new double[3]);
                            }
                            if (high != null && slopeY < originalY) {
                                final int held = high.hold(path, rl, shoreOut);
                                if (held > slopeY) slopeY = Math.min(originalY, held);
                            }

                            if (slopeY < originalY && !lakeHoldAsked) {
                                lakeHold = lakeRimHold(x, z, seaLevel, rimLake, generator, level, randomState);
                                lakeHoldAsked = true;
                            }
                            if (lakeHold > slopeY) slopeY = Math.min(originalY, lakeHold);

                            if (LAB_CARVE_AT != null) labPass(x, z, path, run, rl, distance, valleyShare, gorge, slopeY, originalY);

                            if (valleyShare >= 0.5 ? slopeY < originalY : inCanyon || slopeY < originalY) {
                                result.modifies = true;
                                result.targetY = Math.min(result.targetY, slopeY);
                                if (terraced) levels.cut(rl, slopeY);
                                result.cavernRoofY = Math.max(result.cavernRoofY, absoluteRoofY);

                                if (pastTip < HEAD_SKIN && (valleyShare < 0.5 || shoreOut < VALLEY_SKIN)) {
                                    result.skinLevel = Math.max(result.skinLevel, rl);
                                }

                                if (slopeY < originalY - 1 && !(tunnelLedge > 0 && tunnelFactor > 0.8)) result.dressCut = true;

                                if (gorge > 0.0) {
                                    result.sealFloorY = Math.min(result.sealFloorY, slopeY - 3);
                                }
                            }
                        }
                    }
                }
            }

            int waterSea = seaLevel;
            if (terraced && levels.raised) {
                final int w = levels.settle(seaLevel - 1);
                if (LAB_CARVE_AT != null && labCarveHere(Mth.floor(x), Mth.floor(z))) {
                    final StringBuilder sb = new StringBuilder("Dynamic Waters lab: levels ").append(Mth.floor(x)).append(' ')
                            .append(Mth.floor(z)).append(" water ").append(levels.water).append(" settled ").append(w);
                    for (int k = 0; k < levels.count; k++) sb.append(" [").append(levels.level[k]).append(" cut ").append(levels.cut[k]).append(']');
                    com.mojang.logging.LogUtils.getLogger().info(sb.toString());
                }
                result.waterLevel = w;
                result.raisedWater = w;
                result.raisedBank = levels.water == Integer.MAX_VALUE;

                if (result.raisedBank && w > seaLevel - 1) {
                    final int bank = levels.bankWater(w);
                    final double out = levels.outOf(bank);
                    if (out != Double.MAX_VALUE) {
                        result.raisedBankOut = Math.max(0.0, out);
                        result.raisedBankWater = bank;
                        result.raisedBankGive = levels.lowerGive(bank);
                    }
                }
                waterSea = w + 1;

                if (levels.water != Integer.MAX_VALUE && levels.water > w && result.targetY >= w && result.targetY <= originalY) {
                    result.targetY = w - 1;
                    result.modifies = true;
                }

                if (levels.water == w && result.targetY < w) {
                    final double out = levels.fallOut(w);
                    if (out < STEP_SILL_RUN) {
                        final int sill = w - FALL_LIP_DEPTH - (int) Math.floor(Math.max(0.0, out - 1.0) * FALL_LIP_DEEPEN);
                        if (sill > result.targetY) result.targetY = Math.min(sill, originalY);
                    }
                    if (levels.lowerOut(w) < STEP_SILL_TICK) levels.lip(w);

                    final int over = levels.coverOver(w);
                    final double in = levels.inside(w);
                    final double behind = levels.coverIn(w) - in;
                    if (over != Integer.MIN_VALUE && in < STEP_SILL_FOOT && behind > 0.0 && !levels.underRapid(w)) {
                        final double deep = Math.min(STEP_PLUNGE_MOST, 1.0 + STEP_PLUNGE_PER * (over - w))
                                * (1.0 - in / STEP_SILL_FOOT) * Math.min(1.0, behind / STEP_SILL_BEHIND);
                        result.targetY = Math.min(result.targetY, (int) Math.floor(w - 1 - deep));
                    }
                    RiverFallFaces.lay(result, nearbyRivers, x, z, originalY, w, seaLevel, levels.inside(w));
                }
                if (result.targetY >= w) result.isMainRiverWater = false;
                if (levels.lip == w && result.isMainRiverWater) result.fallLip = true;

                if (splitLevel > w) {
                    splitTop = Integer.MAX_VALUE;
                    splitBed = Integer.MIN_VALUE;
                }
                splitBed = Math.min(splitBed, levels.shoalUnder(w));
            }
            if (splitTop != Integer.MAX_VALUE) {
                result.isMainRiverWater = false;
                result.riverSplit = true;
                result.targetY = splitTop;
            } else if (splitBed > result.targetY && result.isMainRiverWater) {
                result.targetY = Math.min(splitBed, originalY);
                if (splitBed >= waterSea - 3) result.pointBar = true;
            }
            fordDrop = Math.min(fordDrop, riffleDrop);
            if (fordDrop < Double.POSITIVE_INFINITY && result.isMainRiverWater && !result.riverSplit && result.targetY < waterSea - 1) {
                result.targetY = Math.min(originalY, Math.max(result.targetY, (int) Math.round(waterSea - 2 - fordDrop)));
                result.riffle = riffleDrop < RiverRiffles.BED;
                if (fordRock > Double.NEGATIVE_INFINITY) {
                    final int top = (int) Math.round(waterSea - 1 + fordRock);
                    if (top > result.targetY) result.fordRock = top;
                }
            }

            if (Config.OXBOW_LAKES.get() && !result.isMainRiverWater && !result.riverSplit && !nearbyRivers.isEmpty()
                    && waterSea == seaLevel) {
                RiverOxbows.carve(result, nearbyRivers, x, z, originalY, seaLevel, generator, randomState);
            }

            if (headLakes && !result.riverSplit && !nearbyRivers.isEmpty() && generator != null && randomState != null) {
                RiverHeadLakes.carve(result, nearbyRivers, x, z, originalY, seaLevel, generator, randomState);
            }

            if (beaches && fordDrop == Double.POSITIVE_INFINITY && columnLake == null) {
                com.AdamNew.dynamicwaters.shore.RiverBeach.ragged(result, x, z, originalY, waterSea,
                        randomState != null ? randomState : getGlobalRandomState());
            }
        }
    }

    private static RiverCarving carveOn(RiverCarving result, double x, double z, int originalY, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, boolean overTunnels, long carveStart,
            WatershedLake foundLake, boolean dugShore, WatershedLake columnLake) {
        final int lowlandTargetY = result.overGround != Integer.MIN_VALUE ? result.overGround : result.targetY;

        final boolean lowlandBank = result.modifies && !result.isMainRiverWater && lowlandTargetY < originalY;
        int mountainTargetY = skyY;
        int mountainWaterLevel = Integer.MAX_VALUE;

        int mountainWetLevel = Integer.MAX_VALUE;

        int mountainAnyLevel = Integer.MIN_VALUE;

        double riverEdgeGap = Double.MAX_VALUE;
        int riverEdgeY = Integer.MIN_VALUE;

        int riverRim = Integer.MIN_VALUE;

        int mountainLakeBedY = Integer.MAX_VALUE;

        int vaultPaths = 0;

        int leanTop = Integer.MAX_VALUE, leanFloor = Integer.MIN_VALUE;

        final RiverCarving under = result.low != null ? result.low
                : overTunnels && tunnelHere(result, originalY) ? result : null;
        if (under == result) result = uncut(originalY, seaLevel);

        final boolean columnInLake = columnLake != null && columnLake.inside(x, z)
                && (columnLake.bedColumn(originalY) || originalY < columnLake.waterY
                        && columnLake.shoreDistance(Mth.floor(x), Mth.floor(z)) >= LAKE_HOLE_INSET);

        final boolean columnInShore = columnLake != null && !columnInLake
                && originalY < columnLake.waterY
                && columnLake.holdsColumn(originalY)
                && columnLake.shoreBand(x, z)
                && !columnLake.touchesInside(x, z)
                && !lakeDrainsHere(columnLake, x, z, generator, randomState);

        final boolean lakeWater = columnInLake
                || ((columnLake != null && columnLake.holdsColumn(originalY) && columnLake.touchesInside(x, z))
                        || columnInShore)
                && !lakeRimBeside(columnLake, Mth.floor(x), Mth.floor(z), generator, randomState);

        WatershedLake hollowLake = null;
        LakeHollows.Kind hollow = LakeHollows.Kind.NONE;
        if (!lakeWater && generator != null && randomState != null) {
            hollowLake = columnLake != null ? columnLake
                    : lakeBeside(x, z, originalY, generator, level, randomState, false);
            if (hollowLake != null && laysLake(hollowLake, seaLevel) && originalY < hollowLake.waterY) {
                hollow = LakeHollows.kind(hollowLake, Mth.floor(x), Mth.floor(z), originalY, LAKE_SHORE_LIP,
                        generator, randomState);
            }
        }
        final boolean columnIsLakeWater = lakeWater || hollow == LakeHollows.Kind.FLOODED;

        boolean isMountainWater = false;

        final int groundBefore = Math.min(originalY, lowlandTargetY);

        final int idleRoof = Config.MOUNTAIN_RIVER_TUNNELS.get() && !result.isMainRiverWater && result.cavernRoofY >= originalY
                && result.targetY >= originalY ? result.cavernRoofY : Integer.MIN_VALUE;
        if (idleRoof != Integer.MIN_VALUE) result.cavernRoofY = -999;

        int vaultLevel = Integer.MIN_VALUE;

        int ravineSide = Integer.MAX_VALUE, ravineHold = Integer.MIN_VALUE;

        int heldFor = Integer.MIN_VALUE;
        WatershedPath heldBy = null;
        boolean heldNearMouth = false;

        int shoulderFor = Integer.MIN_VALUE;
        double shoulderEase = 0.0;
        boolean shoulderOff = false;

        int nearShoulderFor = Integer.MIN_VALUE;
        double nearShoulderEase = 0.0;
        java.util.List<PartingHit> nearMouthBanks = null;
        int lowNearY = Integer.MAX_VALUE, lowNearY2 = Integer.MAX_VALUE;
        WatershedPath lowNearPath = null;

        java.util.List<PartingHit> partingHits = null;

        int channelPaths = 0;
        java.util.List<PartingHit> rimLows = null;
        boolean ravineWater = false;
        final double centerBefore = result.distanceFromCenter, widthBefore = result.channelWidth;
        final double slopeBefore = result.channelSlope;
        final boolean barBefore = result.pointBar;
        if (generator != null && level != null && randomState != null && !result.riverSplit) {
            final int colX = Mth.floor(x), colZ = Mth.floor(z);
            final int homeRx = Math.floorDiv(colX, WATERSHED_REGION_SIZE);
            final int homeRz = Math.floorDiv(colZ, WATERSHED_REGION_SIZE);
            for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
                for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                    final int mrx = homeRx + dx;
                    final int mrz = homeRz + dz;
                    final WatershedRegionData regionData = getWatershedRegion(mrx, mrz, generator, level, randomState);
                    for (WatershedPath mountainPath : regionData.grid.getPathsNear(colX, colZ, mrx, mrz)) {
                        WatershedPath.RiverNodeData data = mountainPath.getClosestNodeData(x, z);
                        if (data.distance == Double.MAX_VALUE) {
                            continue;
                        }

                        if (feedsDelta(mountainPath, generator, level, randomState)) continue;

                        final boolean rims = !Config.oldRiverTunnels()
                                && cutGorgeAt(mountainPath.segmentsX[0], mountainPath.segmentsZ[0], generator, randomState) >= 0.5;
                        if (rims && leftDry(mountainPath, seaLevel, generator, level, randomState)) continue;

                        final boolean overRim = rims && !result.isMainRiverWater
                                && entersGorge(mountainPath, seaLevel, generator, level, randomState);
                        final Ravine ravine = overRim ? ravineOf(mountainPath, seaLevel, generator, level, randomState) : null;

                        final Ravine fed = ravine == null && rims && !result.isMainRiverWater
                                ? feederRavine(mountainPath, seaLevel, generator, level, randomState) : null;
                        if (fed != null) {
                            final double ox = x - fed.px, oz = z - fed.pz;
                            final double fedAlong = ox * fed.ux + oz * fed.uz;
                            if (fedAlong > 0.0 && Math.abs(fed.lateral(ox, oz, fedAlong)) < fed.width + RAVINE_SIDE) {
                                continue;
                            }
                        }
                        if (ravine != null) {
                            final double ox = x - ravine.px, oz = z - ravine.pz;
                            final double along = ox * ravine.ux + oz * ravine.uz;

                            final double across = ravine.across(x, z, ox, oz, along);

                            final boolean behind = along < 0.0 && along > -(ravine.width + RAVINE_NEAR)
                                    && data.nodeIndex < ravine.start && data.distance < ravine.width + RAVINE_NEAR;
                            if ((along >= 0.0 || behind) && along <= ravine.length + RAVINE_INTO
                                    && across < ravine.width + RAVINE_SIDE) {
                                int w = ravine.poolLevel(x, z, along);
                                boolean inPool = across < ravine.width;

                                int beside = Integer.MIN_VALUE;
                                if (!inPool && across < ravine.width + RAVINE_NEAR) {
                                    final int east = ravine.waterAt(x + 1.0, z), west = ravine.waterAt(x - 1.0, z);
                                    final int south = ravine.waterAt(x, z + 1.0), north = ravine.waterAt(x, z - 1.0);
                                    beside = Math.max(Math.max(east, west), Math.max(south, north));

                                    if (east != Integer.MIN_VALUE && west != Integer.MIN_VALUE
                                            || south != Integer.MIN_VALUE && north != Integer.MIN_VALUE) {
                                        inPool = true;
                                        w = beside;
                                    }
                                }
                                boolean cut = false;
                                final double u = Math.min(1.0, across / ravine.width);
                                final int bowl = Mth.clamp(
                                        (int) Math.round(STREAM_DEPTH_RATIO * ravine.width * RIVER_SCALE.mountainDepth()
                                                * (1.0 - u * u)), 1, maxBowl());

                                if (inPool && w - bowl > groundBefore) {
                                    final int fallen = ravine.fallenLevel(x, z, along, groundBefore, bowl);
                                    if (fallen != Integer.MIN_VALUE) w = fallen;
                                }
                                if (inPool && w - bowl <= groundBefore) {
                                    isMountainWater = true;
                                    ravineWater = true;
                                    result.isWatershedWall = false;
                                    mountainWaterLevel = Math.min(mountainWaterLevel, w);
                                    mountainWetLevel = Math.min(mountainWetLevel, w);
                                    mountainTargetY = Math.min(mountainTargetY, w - bowl);
                                    if (across < result.distanceFromCenter) {
                                        result.distanceFromCenter = across;
                                        result.channelWidth = ravine.width;
                                        result.channelSlope = 1.0;
                                    }
                                    cut = true;
                                } else if (!inPool) {
                                    final double noise = RIVER_BED_NOISE.getValue(x * 0.15, z * 0.15) * 1.5;
                                    final double out = across - ravine.width;
                                    final int line = Mth.floor(ravine.sideLine(along)) + 1
                                            + Math.max(0, Mth.floor(out * RAVINE_GRADE + noise));
                                    final int bank = ravine.levelAt(along - RAVINE_LEDGE - RAVINE_LEDGE_SPREAD * out) + 1
                                            + Math.max(0, Mth.floor(out * RAVINE_BANK + noise));
                                    ravineSide = Math.min(ravineSide, ravineSideMeets(Math.min(line, bank), out, groundBefore));

                                    if (beside > seaLevel - 1) ravineHold = Math.max(ravineHold, beside + RAVINE_RIM_HOLD);
                                }
                                if (cut) {
                                    result.modifies = true;
                                    result.isWatershed = true;
                                    result.isMountainRiver = true;
                                    result.cavernRoofY = skyY;
                                    mountainAnyLevel = Math.max(mountainAnyLevel, w);
                                }
                            } else if (along < 0.0 && along > -RAVINE_SIDE && across < ravine.width + RAVINE_SIDE) {
                                final double out = Math.hypot(Math.max(0.0, across - ravine.width), along);
                                if (out < RAVINE_SIDE) {
                                    final double noise = RIVER_BED_NOISE.getValue(x * 0.15, z * 0.15) * 1.5;
                                    ravineSide = Math.min(ravineSide, ravineSideMeets(Mth.floor(ravine.sideLine(0.0)) + 1
                                            + Math.max(0, Mth.floor(out * RAVINE_GRADE + noise)), out, groundBefore));
                                }
                            }

                            final int roundStart = ravine.start + Mth.ceil((ravine.width + RAVINE_NEAR) / WatershedPath.NODE_SPACING);
                            if (data.nodeIndex < ravine.start
                                    || data.nodeIndex <= roundStart && along > 0.0 && across < ravine.width + RAVINE_SIDE) continue;
                        }
                        boolean atRim = false;
                        if (overRim && ravine == null && data.y <= seaLevel + 1) {
                            final int lip = rimLevel(mountainPath, data.nodeIndex, seaLevel);
                            if (lip != Integer.MIN_VALUE) {
                                if (Math.min(originalY, result.targetY) < lip) continue;
                                data = data.atLevel(lip);
                                atRim = true;
                            }

                            final Ravine above = atRim ? null : ravineAbove(mountainPath, seaLevel, generator, level, randomState);
                            if (above != null) {
                                final double ox = x - above.px, oz = z - above.pz;
                                final double along = ox * above.ux + oz * above.uz;
                                if (along > -RAVINE_RIM && along < above.length + RAVINE_INTO
                                        && Math.abs(above.lateral(ox, oz, along)) < above.width + RAVINE_SIDE) continue;
                            }
                        }

                        final double gorge = data.terrainY - data.y;
                        final double fullW = channelFullWidth(data, x, z);

                        final double outletW = ravine != null ? Math.min(fullW, ravine.width)
                                : Math.min(fullW, Math.max(GORGE_RIM_OUTLET_MIN, GORGE_RIM_OUTLET * fullW));
                        double chanW = atRim ? outletW : fullW;
                        if (overRim && !atRim && outletW < fullW) {
                            final double funnel = Math.max(GORGE_RIM_FUNNEL_MIN, GORGE_RIM_FUNNEL * fullW);

                            final double d = ravine != null
                                    ? funnelDistance(mountainPath, data.nodeIndex, ravine.start, x, z, funnel)
                                    : rimDistance(mountainPath, data.nodeIndex, x, z, seaLevel, funnel);
                            if (!Double.isNaN(d)) {
                                final double t = Math.max(0.0, d - (ravine != null ? outletW + 1.0 : 0.0)) / funnel;
                                chanW = Mth.lerp(t * t * (3.0 - 2.0 * t), outletW, fullW);
                            }
                        } else if (fed != null && fed.width < fullW) {
                            final double funnel = Math.max(GORGE_RIM_FUNNEL_MIN, GORGE_RIM_FUNNEL * fullW);
                            final double d = funnelDistance(mountainPath, data.nodeIndex, 0, x, z, funnel);
                            if (!Double.isNaN(d)) {
                                final double t = Math.max(0.0, d - (fed.width + 1.0)) / funnel;
                                chanW = Mth.lerp(t * t * (3.0 - 2.0 * t), fed.width, fullW);
                            }
                        }

                        final boolean tunnel = Config.MOUNTAIN_RIVER_TUNNELS.get() && gorge > roofDepth(data.width)
                                && (roofedNode(mountainPath, data.nodeIndex) || roofedNode(mountainPath, data.nodeIndex - 1)
                                || roofedNode(mountainPath, data.nodeIndex + 1));

                        final Vault vaultHere = tunnel ? vaultAt(mountainPath, data, chanW, Config.MOUNTAIN_TUNNEL_LEDGE.get(),
                                x, z, groundBefore) : null;
                        final Mouth mouth = vaultHere != null ? vaultHere.mouth : null;
                        final double vaultR = vaultHere != null ? vaultHere.r : chanW + 1.0;
                        final double vaultH = vaultHere != null ? vaultHere.h : TUNNEL_WAIST + 2.0;
                        result.rock(data.distance - (tunnel ? vaultR : chanW), data.y, tunnel ? vaultH : 0.0);
                        if (tunnel) {
                            leanTop = Math.min(leanTop,
                                    tunnelLean(result, mountainPath, data, mouth, vaultR, vaultH, x, z, groundBefore));
                        } else if (!data.beyondEnd) {
                            leanFloor = Math.max(leanFloor, data.y + 1 - (int) Math.max(0.0, data.distance - chanW - 3.0));
                        }

                        final boolean atLakeLevel = columnLake != null
                                && columnLake.covers(x, z)
                                && data.y >= columnLake.waterY - 2
                                && data.y <= columnLake.waterY + 1;

                        final double isle = !tunnel && ravine == null && fed == null && !atRim && !atLakeLevel
                                && !columnInLake && !columnIsLakeWater && !result.isMainRiverWater && !data.beyondEnd
                                && data.distance < chanW ? isleDepth(mountainPath, data, chanW, x, z, null) : ISLE_NONE;
                        final int isleGround = Math.min(originalY, Math.max(data.y, groundBefore));
                        final boolean onIsle = isle > 0.0 && isleGround > data.y && data.bankFloor == Integer.MIN_VALUE
                                && originalY > seaLevel - 1;

                        if (result.isMainRiverWater && data.distance >= chanW) {
                            if (result.cavernRoofY < originalY - 2 || result.targetY <= (result.raisedWater != Integer.MIN_VALUE
                                    ? result.raisedWater : seaLevel - 1)) {
                                continue;
                            }
                        }

                        double distToOutlet = data.nodeIndex * WatershedPath.NODE_SPACING;
                        boolean isNearOutlet = distToOutlet < 24.0;

                        double reach = Math.max(BANK_ZONE_MIN, BANK_ZONE_PER_WIDTH * chanW);

                        final boolean tallGorge = !tunnel && ravine == null && fed == null && !atRim
                                && mountainPath.gorgeFallAt(data.nodeIndex) > 0;

                        final double ravineCut = tallGorge ? 1.0 : Config.MOUNTAIN_RIVER_TUNNELS.get() && !tunnel
                                && ravine == null && fed == null && !atRim ? portalCut(mountainPath, data, gorge) : 0.0;
                        final int gorgeFace = tallGorge ? mountainPath.gorgeFaceAt(data.nodeIndex)
                                : ravineCut > 0.0 ? mountainPath.cutFaceAt(data.nodeIndex) : -1;
                        final int gorgeFall = tallGorge ? mountainPath.gorgeFallAt(data.nodeIndex)
                                : ravineCut > 0.0 ? mountainPath.cutFallAt(data.nodeIndex) : 0;
                        final double gorgeSide = ravineCut > 0.0 ? GORGE_RISE + GORGE_RISE_SPREAD
                                * RIVER_BED_NOISE.getValue(x * 0.03 + 17.0, z * 0.03 - 41.0) : 0.0;
                        final double gorgeRise = ravineCut > 0.0
                                ? gorgeHeadRise(mountainPath, gorgeFace, gorgeFall, chanW, x, z, gorgeSide) : 0.0;

                        final int fallFloor = tallGorge || ravineCut >= 1.0 && gorgeFace >= 0 ? Integer.MIN_VALUE : data.bankFloor;

                        final double gorgeShoreEnd = ravineCut > 0.0 && data.y <= seaLevel - 1 && Config.RIVER_BEACHES.get()
                                && !(columnLake != null && columnLake.covers(x, z)) ? beachWidth(x, z) + BEACH_STEPS : 0.0;
                        final double gorgeFoot = gorgeShoreEnd > 0.0 ? BEACH_STEPS : 0.0;
                        if (ravineCut > 0.0 && groundBefore > data.y) {
                            reach = Math.max(reach, gorgeShoreEnd + (groundBefore - data.y - gorgeFoot + GORGE_RIM_ROUND)
                                    / gorgeRise + 1.0);
                        }

                        if (data.y > originalY && !tunnel && ravine == null && fed == null && !atRim) reach = leveeReach(data, originalY, chanW, reach);

                        if (data.beyondEnd && (data.distance >= chanW || channelBowl(data, chanW) == 0)
                                && data.distance < chanW + Math.max(reach, RAVINE_NEAR)
                                && (capYields(mountainPath, data, x, z, colX, colZ, homeRx, homeRz, generator, level, randomState)
                                || capGoesOn(mountainPath, x, z, colX, colZ, homeRx, homeRz, Integer.MIN_VALUE, generator,
                                        level, randomState))) {
                            continue;
                        }

                        if (data.beyondEnd && data.distance < chanW && capGoesOn(mountainPath, x, z, colX, colZ,
                                homeRx, homeRz, data.y, generator, level, randomState)) {
                            continue;
                        }

                        if (data.distance < chanW + RAVINE_NEAR) riverRim = Math.max(riverRim, data.y);
                        if (data.distance < chanW + reach) {
                            mountainAnyLevel = Math.max(mountainAnyLevel, data.y);
                            if (data.distance - chanW < riverEdgeGap) {
                                riverEdgeGap = data.distance - chanW;
                                riverEdgeY = data.y;
                            }
                            result.modifies = true;
                            result.isWatershed = true;
                            result.isMountainRiver = true;

                            final double edge = onIsle ? isle : Math.max(data.distance - chanW, isle);

                            if (!tunnel && ravine == null && !atLakeLevel && !columnIsLakeWater
                                    && edge < result.mountainEdge && !barAtSea(mountainPath, data, originalY, seaLevel)) {
                                result.mountainEdge = edge;
                                result.mountainEdgeY = data.y;
                                result.mountainEdgeSlope = data.slope;
                            }

                            if (data.distance < chanW && !onIsle) {
                                isMountainWater = true;
                                channelPaths++;
                                result.isWatershedWall = false;

                                final double lat = Mth.clamp(data.lateral / chanW, -1.0, 1.0);
                                final double skew = ChannelForm.bendSkew(data.curvature, chanW);
                                int bowl = channelBowl(data, chanW);

                                if (isle > ISLE_NONE) bowl = Math.min(bowl, Math.max(1, 1 + (int) Math.floor(-isle * ISLE_SHOAL)));

                                double lipAhead = fallLipAhead(mountainPath, data, x, z);

                                if (data.along < 2.0) {
                                    final boolean falls = mouthFalls(mountainPath, seaLevel, generator, level, randomState);
                                    if (mountainPath.hitMainRiver) {
                                        if (falls && result.waterEdge != Double.MAX_VALUE) {
                                            lipAhead = Math.min(lipAhead, Math.max(0.0, result.waterEdge));
                                        }
                                    } else if (mountainPath.mouthInto != null) {
                                        final WatershedPath.RiverNodeData d = mountainPath.mouthInto.getClosestNodeData(x, z);
                                        lipAhead = Math.min(lipAhead, fallLipAhead(mountainPath.mouthInto, d, x, z));
                                        if (falls) lipAhead = Math.min(lipAhead, Math.max(0.0, d.distance - channelFullWidth(d, x, z)));
                                    }
                                }
                                if (lipAhead < FALL_LIP_RUN) {
                                    bowl = Math.min(bowl, FALL_LIP_DEPTH + (int) Math.floor(lipAhead * FALL_LIP_DEEPEN));
                                }

                                if (!columnInLake && !atLakeLevel && ChannelForm.onBar(lat, skew)) {
                                    result.pointBar = true;
                                }

                                int localTargetY = columnInLake
                                        ? Math.min(originalY - 1, Math.min(columnLake.waterY, data.y) - bowl)
                                        : data.y - bowl;

                                if (!columnInLake && originalY >= seaLevel - 1) {
                                    localTargetY = Math.max(localTargetY, (seaLevel - 1) - bowl);
                                }

                                if (!columnInLake && originalY <= seaLevel - 1 - SEA_DEPTH && data.y <= seaLevel - 1) {
                                    final double past = pastCoast(mountainPath, data.nodeIndex, seaLevel);
                                    if (past > 0.0) {
                                        result.atSea = true;
                                        if (localTargetY < originalY) {
                                            final double t = Math.min(1.0, past / SEA_SHOAL_REACH);
                                            localTargetY = (int) Math.floor(localTargetY
                                                    + (originalY - localTargetY) * t * t * (3.0 - 2.0 * t));
                                        }
                                    }
                                }

                                if (!columnInLake && data.y <= seaLevel - 1 && originalY <= seaLevel - 1 - SEA_DEPTH
                                        && localTargetY > originalY) {
                                    localTargetY = originalY;
                                }

                                int targetWaterLevel = data.y;

                                if (isNearOutlet && !result.isMainRiverWater && !atRim && ravine == null) {
                                    final int eased = outletEased(mountainPath, data, targetWaterLevel);
                                    if (eased < targetWaterLevel) {
                                        targetWaterLevel = eased;
                                        if (!columnInLake) {
                                            localTargetY = targetWaterLevel - bowl;
                                        }
                                    }
                                }

                                if (data.along < 3.0 && !mountainPath.hitMainRiver) {
                                    mouthFalls(mountainPath, seaLevel, generator, level, randomState);
                                    final WatershedPath down = mountainPath.mouthInto;
                                    final WatershedPath.RiverNodeData past = down == null ? null
                                            : down.belowFace(x, z, mountainPath.segmentsX[0], mountainPath.segmentsZ[0]);
                                    if (past != null) {
                                        final int below = result.isMainRiverWater ? past.y : outletEased(down, past, past.y);
                                        if (below < targetWaterLevel) {
                                            targetWaterLevel = below;
                                            if (!columnInLake) localTargetY = Math.min(localTargetY, below - bowl);
                                        }
                                    }
                                }

                                if (result.isMainRiverWater) {
                                    targetWaterLevel = Math.min(targetWaterLevel,
                                            result.raisedWater != Integer.MIN_VALUE ? result.raisedWater : seaLevel - 1);
                                }

                                if (data.bankFloor != Integer.MIN_VALUE && localTargetY >= targetWaterLevel
                                        && !columnInLake && !atLakeLevel && !tunnel) {
                                    localTargetY = targetWaterLevel - 1;
                                }

                                if (localTargetY >= targetWaterLevel && !columnInLake && !atLakeLevel && !tunnel && !atRim
                                        && ravine == null && !result.isMainRiverWater) {
                                    final int rimHold = bankHold(mountainPath, data.nodeIndex,
                                            outletEased(mountainPath, data, data.y), x, z, chanW, null, fed, overRim, seaLevel, true);
                                    if (rimHold > localTargetY && originalY < rimHold && rimHold - originalY <= BANK_HOLD_OVER) {
                                        localTargetY = rimHold;
                                    }
                                }
                                mountainWaterLevel = Math.min(mountainWaterLevel, targetWaterLevel);
                                if (localTargetY < targetWaterLevel) mountainWetLevel = Math.min(mountainWetLevel, targetWaterLevel);

                                if (!tunnel && ravine == null && fed == null && !atRim && !overRim && !atLakeLevel && !columnInLake) {
                                    if (partingHits == null) partingHits = new java.util.ArrayList<>(2);
                                    partingHits.add(new PartingHit(mountainPath, data, targetWaterLevel, localTargetY < targetWaterLevel));
                                }

                                if (atLakeLevel) {
                                    mountainLakeBedY = Math.min(mountainLakeBedY,
                                            Math.min(columnLake.waterY, targetWaterLevel) - bowl);
                                }

                                mountainTargetY = Math.min(mountainTargetY, localTargetY);
                                if (tunnel) {
                                    result.cavernRoofY = Math.max(result.cavernRoofY,
                                            vaultOver(result, mountainPath, data, mouth, vaultR, vaultH, groundBefore, x, z));
                                    vaultPaths++;
                                } else {
                                    result.cavernRoofY = skyY;
                                    result.openChannel = true;
                                }

                                if (data.distance < result.distanceFromCenter) {
                                    result.distanceFromCenter = data.distance;
                                    result.channelWidth = chanW;
                                    result.channelSlope = data.slope;
                                }
                            } else if (tunnel) {
                                if (data.distance >= vaultR) continue;
                                final int roofY = vaultOver(result, mountainPath, data, mouth, vaultR, vaultH, groundBefore, x, z);
                                final int floorY = data.y + ledgeRise((data.distance - chanW) / (vaultR - chanW));

                                if (floorY >= roofY || floorY >= groundBefore) continue;
                                if (result.targetY >= originalY || floorY < result.targetY) {
                                    result.targetY = floorY;
                                }
                                result.vaultFloor = Math.min(result.vaultFloor, floorY);
                                result.cavernRoofY = Math.max(result.cavernRoofY, roofY);

                                vaultLevel = vaultLevel == Integer.MIN_VALUE ? data.y : Math.min(vaultLevel, data.y);
                                vaultPaths++;
                            } else {
                                if (columnIsLakeWater || atLakeLevel) {
                                    continue;
                                }

                                if (result.oxbow && result.targetY < result.waterLevel
                                        && data.y >= result.waterLevel - 2 && data.y <= result.waterLevel + 1) {
                                    continue;
                                }
                                double dOut = onIsle ? isle : data.distance - chanW;

                                double extraReach = 6.0;
                                double outerReach = reach + extraReach;

                                if (dOut <= outerReach) {
                                    if (originalY <= seaLevel - 1) {
                                        continue;
                                    }

                                    if (barAtSea(mountainPath, data, originalY, seaLevel)) {
                                        continue;
                                    }

                                    boolean needsBerm = originalY < data.y + 1;
                                    if (isNearOutlet && data.y <= seaLevel) {
                                        needsBerm = false;
                                    }

                                    if (columnLake != null && data.y <= columnLake.waterY + 1) {
                                        double distToHead = (mountainPath.nodeCount - 1 - data.nodeIndex)
                                                * WatershedPath.NODE_SPACING;
                                        if (isNearOutlet || distToHead < 24.0) {
                                            needsBerm = false;
                                        }
                                    }

                                    final int hold = !onIsle && dOut < BANK_HOLD_REACH && !atRim && (needsBerm || originalY >= data.y + 1)
                                            ? bankHold(mountainPath, data.nodeIndex, outletEased(mountainPath, data, data.y), x, z, chanW,
                                                    ravine, fed, overRim, seaLevel, false)
                                            : Integer.MIN_VALUE;
                                    if (hold > heldFor) {
                                        heldFor = hold;
                                        heldBy = mountainPath;
                                        heldNearMouth = isNearOutlet;
                                    }

                                    if (!onIsle && dOut < BANK_HOLD_REACH && ravine == null && fed == null && !atRim && !overRim) {
                                        if (partingHits == null) partingHits = new java.util.ArrayList<>(2);
                                        partingHits.add(new PartingHit(mountainPath, data, outletEased(mountainPath, data, data.y), false));
                                    }

                                    if (!onIsle && dOut < RIM_FALL_REACH && ravine == null && fed == null && !atRim && !overRim) {
                                        if (rimLows == null) rimLows = new java.util.ArrayList<>(2);
                                        rimLows.add(new PartingHit(mountainPath, data, outletEased(mountainPath, data, data.y), false));
                                    }
                                    if (!onIsle && dOut < BANK_HOLD_NEAR) {
                                        if (data.y < lowNearY) {
                                            if (lowNearPath != mountainPath) lowNearY2 = lowNearY;
                                            lowNearY = data.y;
                                            lowNearPath = mountainPath;
                                        } else if (data.y < lowNearY2 && mountainPath != lowNearPath) {
                                            lowNearY2 = data.y;
                                        }
                                    }

                                    final double bankWidth = bankMeet(chanW);

                                    final double wallNoise = RIVER_BED_NOISE.getValue(x * 0.15, z * 0.15) * 0.25;

                                    int finalTargetY = originalY;

                                    if (onIsle) {
                                        finalTargetY = Math.min(isleGround,
                                                data.y + Math.min(ISLE_TOP, (int) Math.floor(0.5 + dOut * ISLE_RISE)));
                                        if (dOut < ISLE_BAR) result.pointBar = true;
                                    } else if (needsBerm) {
                                        finalTargetY = levee(mountainPath, data, originalY, chanW, dOut, bankWidth, extraReach, wallNoise);
                                    } else {
                                        finalTargetY = cutBank(mountainPath, data, x, z, originalY, groundBefore, seaLevel, columnLake,
                                                ravine == null && fed == null && !atRim, gorge, dOut, bankWidth, extraReach, outerReach,
                                                wallNoise, ravineCut, gorgeFace, gorgeRise, gorgeFoot, gorgeShoreEnd, fallFloor);
                                    }

                                    if (hold > finalTargetY) {
                                        finalTargetY = hold;
                                        if (hold > originalY) needsBerm = true;
                                    }

                                    final boolean shoulderBarred = onIsle || atRim || overRim || ravine != null || fed != null
                                            || columnLake != null && columnLake.covers(x, z);
                                    if (isNearOutlet && shoulderBarred) {
                                        shoulderOff = true;
                                    } else {
                                        if (isNearOutlet) {
                                            if (nearMouthBanks == null) nearMouthBanks = new java.util.ArrayList<>(2);
                                            nearMouthBanks.add(new PartingHit(mountainPath, data, data.y, false));
                                        }
                                        final double u = Math.max(0.0, dOut - RIM_SHOULDER_FLAT);
                                        final double run = Math.min(RIM_SHOULDER_RUN, outerReach - RIM_SHOULDER_FLAT);
                                        if (u < run && !data.beyondEnd) {
                                            final int top = Math.max(hold, mountainPath.levelUpFrom(data.along,
                                                    RIM_SHOULDER_SPREAD) > data.y ? data.y + 1 : data.y);
                                            final int shoulder = Math.min(Math.min(finalTargetY, originalY),
                                                    top - (int) Math.floor(u * RIM_SHOULDER_SLOPE));
                                            final double t = u / run;
                                            final double ease = 1.0 - t * t * (3.0 - 2.0 * t);
                                            if (isNearOutlet) {
                                                if (shoulder > nearShoulderFor || shoulder == nearShoulderFor && ease > nearShoulderEase) {
                                                    nearShoulderFor = shoulder;
                                                    nearShoulderEase = ease;
                                                }
                                            } else if (shoulder > shoulderFor || shoulder == shoulderFor && ease > shoulderEase) {
                                                shoulderFor = shoulder;
                                                shoulderEase = ease;
                                            }
                                        }
                                    }

                                    if (needsBerm) {
                                        if (result.targetY < originalY) {
                                        } else {
                                            result.targetY = Math.max(result.targetY, finalTargetY);
                                        }
                                    } else {
                                        if (result.targetY >= originalY || finalTargetY < result.targetY) {
                                            result.targetY = finalTargetY;
                                        }

                                        if (finalTargetY < originalY - 1) result.dressCut = true;
                                    }

                                    if (finalTargetY > originalY || originalY > data.y) {
                                        result.isWatershedWall = true;
                                        result.wallTopY = Math.max(result.wallTopY, finalTargetY);
                                    }
                                    result.bankOver = Math.min(result.bankOver, finalTargetY);
                                    result.cavernRoofY = skyY;
                                }
                            }
                        }
                    }
                }
            }
        }

        if (ravineSide != Integer.MAX_VALUE) {
            final int top = Math.max(Math.max(ravineSide, ravineHold), riverRim + 1);
            if (labCarveHere(Mth.floor(x), Mth.floor(z))) {
                com.mojang.logging.LogUtils.getLogger().info("[labRavine] {} {} side {} hold {} rim {} groundBefore {} top {} target {}", x, z, ravineSide,
                        ravineHold, riverRim, groundBefore, top, result.targetY);
            }
            if (top < groundBefore && (result.lowRoof == Integer.MIN_VALUE || top < result.lowRoof + TUNNEL_UNDER_CRUST)) {
                if (result.targetY >= originalY || top < result.targetY) result.targetY = top;
                result.modifies = true;
                result.cavernRoofY = skyY;
                result.gorgeWall = true;
                result.gorgeSteep = false;
                result.gorgeSeal = true;
                result.dressCut = true;
            } else if (ravineHold > groundBefore && ravineHold - groundBefore <= RAVINE_RIM_BUILD && !isMountainWater) {
                result.targetY = Math.max(result.targetY, ravineHold);
                result.modifies = true;
                result.cavernRoofY = skyY;
                result.isWatershed = true;
                result.isWatershedWall = true;
                result.wallTopY = Math.max(result.wallTopY, ravineHold);
                result.skinLevel = Math.max(result.skinLevel, ravineHold - 2);
            }
        }

        if (isMountainWater && !ravineWater && partingHits != null && partingHits.size() >= 2
                && !result.isMainRiverWater && !columnIsLakeWater) {
            final int part = partingHold(partingHits,
                    mountainWetLevel != Integer.MAX_VALUE ? mountainWetLevel : mountainWaterLevel, x, z);
            labParting(partingHits, x, z, mountainWetLevel, mountainWaterLevel, originalY, part);
            if (part != Integer.MIN_VALUE && part - originalY <= BANK_PARTING_OVER) {
                isMountainWater = false;
                result.distanceFromCenter = centerBefore;
                result.channelWidth = widthBefore;
                result.channelSlope = slopeBefore;
                result.pointBar = barBefore;
                if (result.targetY < part) result.targetY = part;
                result.modifies = true;
                result.isWatershed = true;
                result.isWatershedWall = true;
                result.wallTopY = Math.max(result.wallTopY, part);
                result.cavernRoofY = skyY;
            }
        }

        if (isMountainWater && mountainWetLevel == Integer.MAX_VALUE && !ravineWater && partingHits != null
                && rimLows != null && !result.isMainRiverWater && !columnIsLakeWater
                && rimFalls(partingHits, rimLows, channelPaths, x, z)) {
            isMountainWater = false;
            result.distanceFromCenter = centerBefore;
            result.channelWidth = widthBefore;
            result.channelSlope = slopeBefore;
            result.pointBar = barBefore;
            result.modifies = true;
            result.isWatershed = true;
            result.isWatershedWall = true;
            result.cavernRoofY = skyY;
        }

        if (!isMountainWater && rimLows != null && !result.isMainRiverWater && !columnIsLakeWater) {
            result.fallLedge = fallLedge(partingHits, rimLows) || fallLedge(rimLows, rimLows);
        }

        final int lowerBeside = lowNearPath != heldBy ? lowNearY : lowNearY2;

        if (heldNearMouth && heldBy != null && mouthApart(heldBy, heldFor, lowerBeside, rimLows,
                seaLevel, generator, level, randomState)) {
            heldNearMouth = false;
        }
        if (nearMouthBanks != null) {
            boolean apart = true;
            for (PartingHit h : nearMouthBanks) {
                final int low = lowNearPath != h.path() ? lowNearY : lowNearY2;
                if (low == Integer.MAX_VALUE || h.level() >= low + BANK_PARTING_DROP && !mouthApart(h.path(), h.level(), low,
                        rimLows, seaLevel, generator, level, randomState)) {
                    apart = false;
                    break;
                }
            }
            if (!apart) {
                shoulderOff = true;
            } else if (nearShoulderFor > shoulderFor || nearShoulderFor == shoulderFor && nearShoulderEase > shoulderEase) {
                shoulderFor = nearShoulderFor;
                shoulderEase = nearShoulderEase;
            }
        }
        if (heldFor > result.targetY && !isMountainWater && !result.isMainRiverWater
                && heldFor - originalY <= BANK_HOLD_OVER && (lowerBeside >= heldFor - 1 || !heldNearMouth)) {
            result.targetY = heldFor;
            result.modifies = true;
            result.isWatershed = true;
            result.isWatershedWall = true;
            result.wallTopY = Math.max(result.wallTopY, heldFor);
            result.skinLevel = Math.max(result.skinLevel, mountainAnyLevel);
            result.cavernRoofY = skyY;
        }

        if (shoulderFor > result.targetY && !shoulderOff && !isMountainWater && !result.isMainRiverWater
                && vaultPaths == 0 && ravineSide == Integer.MAX_VALUE) {
            final int shoulder = result.targetY + (int) Math.floor((shoulderFor - result.targetY) * shoulderEase);
            if (shoulder > result.targetY) {
                result.targetY = shoulder;
                result.modifies = true;
                result.isWatershed = true;
                result.isWatershedWall = true;
                result.wallTopY = Math.max(result.wallTopY, shoulder);
                result.cavernRoofY = skyY;
            }
        }

        if (idleRoof != Integer.MIN_VALUE && result.cavernRoofY == -999) result.cavernRoofY = idleRoof;

        if (vaultPaths >= 2 && result.cavernRoofY > -999 && result.cavernRoofY < skyY) {
            result.cavernRoofY += JUNCTION_CHAMBER;
        }
        if (leanTop != Integer.MAX_VALUE) leanTop = Math.max(Math.max(leanTop, leanFloor), heldFor);
        if (lowlandBank && vaultPaths > 0) result.bankOver = Math.min(result.bankOver, lowlandTargetY);
        result.bankOver = Math.max(result.bankOver, heldFor);
        return settle(result, x, z, originalY, seaLevel, generator, level, randomState, carveStart, foundLake, dugShore, columnLake,
                hollowLake, hollow, columnIsLakeWater, columnInShore, under, groundBefore, lowlandTargetY, isMountainWater, ravineWater,
                mountainTargetY, mountainWaterLevel, mountainWetLevel, mountainAnyLevel, mountainLakeBedY, vaultPaths, vaultLevel,
                leanTop, riverEdgeY, riverEdgeGap).rockOf(result);
    }

    private static RiverCarving settle(RiverCarving result, double x, double z, int originalY, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            net.minecraft.world.level.levelgen.RandomState randomState, long carveStart,
            WatershedLake foundLake, boolean dugShore, WatershedLake columnLake, WatershedLake hollowLake, LakeHollows.Kind hollow,
            boolean columnIsLakeWater, boolean columnInShore, RiverCarving under, int groundBefore, int lowlandTargetY,
            boolean isMountainWater, boolean ravineWater, int mountainTargetY, int mountainWaterLevel, int mountainWetLevel,
            int mountainAnyLevel, int mountainLakeBedY, int vaultPaths, int vaultLevel, int leanTop, int riverEdgeY,
            double riverEdgeGap) {
        final boolean low = result.overGround != Integer.MIN_VALUE;
        if (low) leanTop = Math.min(leanTop, result.overGround);

        boolean leans = leanTop != Integer.MAX_VALUE && (low || !result.isMainRiverWater) && !result.oxbow && !ravineWater
                && !columnIsLakeWater && !(columnLake != null && columnLake.covers(x, z)) && (under == null || vaultPaths == 0);
        if (vaultPaths > 0 && (under == null || result.bankOver >= groundBefore - 1) && !ravineWater && !columnIsLakeWater
                && !(columnLake != null && columnLake.covers(x, z)) && vaultKept(result)) {
            leanTop = Math.min(leanTop, Math.min(result.bankOver, groundBefore));
            leans = true;
            result.cavernRoofY = Math.max(result.vaultArch, result.lowRoof);
            if (!isMountainWater) result.targetY = Math.min(result.vaultFloor, result.lowFloor);
        }

        final boolean leanOver = leans && (vaultPaths > 0 || low) && result.cavernRoofY < groundBefore
                && result.cavernRoofY > (isMountainWater ? Math.min(mountainTargetY, result.targetY) : result.targetY);
        if (leans && !leanOver && vaultPaths == 0 && !isMountainWater && leanTop < groundBefore && leanTop < result.targetY) {
            result.targetY = leanTop;
            result.modifies = true;
            result.isWatershed = true;
            result.isMountainRiver = true;
            result.isWatershedWall = true;
            result.wallTopY = Math.max(result.wallTopY, leanTop);
            result.sealFloorY = Math.min(result.sealFloorY, leanTop - PORTAL_LEAN_SEAL);
            result.dressCut = true;
            result.gorgeSteep = result.lipSide;
            result.cavernRoofY = skyY;
        }

        if (isMountainWater) {
            result.isWatershedWall = false;

            final int own = mountainWetLevel != Integer.MAX_VALUE ? mountainWetLevel : mountainWaterLevel;

            final boolean underRaised = result.isMainRiverWater && result.raisedWater != Integer.MIN_VALUE
                    && own < result.raisedWater;

            if (result.raisedBank) {
                result.waterLevel = Math.max(seaLevel - 1, own);
                result.raisedWater = result.waterLevel;
            } else {
                result.waterLevel = Math.max(result.waterLevel, own);
            }

            boolean isOceanFloor = originalY < getSeaLevel() - 2 && mountainTargetY <= getSeaLevel();

            if ((result.isMainRiverWater || result.oxbow) && (result.targetY < mountainTargetY || underRaised)) {
            } else if (isOceanFloor) {
                result.isMountainRiver = false;

                if (!result.isMainRiverWater && !result.oxbow) {
                    result.modifies = false;
                    result.isWatershed = false;
                }
                result.targetY = Math.min(result.targetY, originalY);
                result.waterLevel = Math.max(result.waterLevel, getSeaLevel() - 1);
            } else {
                result.targetY = mountainTargetY;
            }
        } else if (vaultLevel > Integer.MIN_VALUE) {
            if (result.raisedBank) {
                result.waterLevel = Math.max(seaLevel - 1, vaultLevel);
                result.raisedWater = result.waterLevel;
            } else {
                result.waterLevel = Math.max(result.waterLevel, vaultLevel);
            }
        }

        if (result.raisedBankOut < RAISED_BANK_REACH && !isMountainWater && !result.isMainRiverWater) {
            final int keep = Math.min(result.raisedBankGive, (int) Math.floor(result.raisedBankWater + 1
                    - RAISED_SPUR * Math.max(0.0, result.raisedBankOut - RAISED_KEEP)));
            final int floor = Math.min(keep, Math.min(originalY, lowlandTargetY));
            if (result.targetY < floor) {
                result.targetY = floor;
                result.modifies = true;
                result.isWatershedWall = true;
                result.wallTopY = Math.max(result.wallTopY, floor);
            }
        }

        if (isMountainWater) {
            if (!result.atSea) result.skinLevel = result.waterLevel;
        } else if (mountainAnyLevel > Integer.MIN_VALUE && originalY > seaLevel - 1 - SEA_DEPTH) {
            result.skinLevel = mountainAnyLevel;
        }

        lakePass(result, x, z, originalY, seaLevel, generator, randomState, columnLake, foundLake, dugShore, hollowLake, hollow,
                columnIsLakeWater, columnInShore, isMountainWater, mountainWaterLevel, mountainAnyLevel, mountainLakeBedY,
                riverEdgeY, riverEdgeGap);

        if (under != null) {
            final int crustFoot = Math.min(result.targetY, originalY)
                    - (under.lipThick < MOUTH_LIP ? MOUTH_LIP_LEAST : TUNNEL_UNDER_CRUST);

            final int least = under.waterLevel + (under.overGround != Integer.MIN_VALUE ? TUNNEL_LEAST_CLEAR : 0);
            if (!result.modifies) {
                result = under;
            } else if (crustFoot > least && !(result.vaultEnds && vaultPaths > 0)
                    && !(vaultPaths == 0 && wayInOpen(under, Math.min(result.targetY, originalY)))) {
                result.underBed = under.targetY;
                result.underWater = under.waterLevel;
                result.underRoof = Math.min(under.cavernRoofY, crustFoot);
                result.underWall = under.distanceFromCenter >= under.channelWidth + 2.0;
                if (result.low != null) result.vault = under;
            } else {
                final boolean open = vaultPaths == 0 && !isMountainWater && result.cavernRoofY >= skyY;
                result = carve(x, z, originalY, seaLevel, generator, level, randomState, true, false);
                if (open && result.overGround != Integer.MIN_VALUE) {
                    result.cavernRoofY = skyY;
                    result.dressCut = result.gorgeSteep = !result.isMainRiverWater;
                }
            }
        } else if (leanOver) {
            final boolean lip = result.lipThick < MOUTH_LIP;
            int top = lip ? leanTop - (int) Math.round(lipWear(result.lipThick)) : leanTop;
            final boolean bankOver = result.bankOver != Integer.MAX_VALUE;
            if (result.raisedBankOut < RAISED_BANK_REACH) {
                top = Math.max(top, Math.min(result.raisedBankGive, (int) Math.floor(result.raisedBankWater + 1
                        - RAISED_SPUR * Math.max(0.0, result.raisedBankOut - RAISED_KEEP))));
            }

            top = Math.min(result.bankOver, Math.max(top, lip ? result.cavernRoofY + MOUTH_LIP_LEAST
                    : Math.max(result.targetY, result.waterLevel) + TUNNEL_LEAST_CLEAR + TUNNEL_UNDER_CRUST));
            if (top < groundBefore || bankOver) {
                final RiverCarving vault = result;
                result = uncut(originalY, seaLevel);
                result.targetY = top;
                result.modifies = true;
                result.isWatershed = true;
                result.isMountainRiver = true;
                result.isWatershedWall = true;
                result.wallTopY = top;
                result.sealFloorY = top - PORTAL_LEAN_SEAL;
                result.skinLevel = lip ? Integer.MIN_VALUE : vault.skinLevel;
                result.mountainEdge = vault.mountainEdge;
                result.mountainEdgeY = vault.mountainEdgeY;
                result.mountainEdgeSlope = vault.mountainEdgeSlope;

                result.dressCut = !lip || vault.lipThick > MOUTH_LIP_BARE + 1.5 * RIVER_BED_NOISE.getValue(x * 0.2 + 71.0, z * 0.2);
                result.gorgeSteep = lip;
                result.cavernRoofY = skyY;
                result.raisedWater = vault.raisedWater;
                result.raisedBank = vault.raisedBank;
                result.raisedBankOut = vault.raisedBankOut;
                result.raisedBankGive = vault.raisedBankGive;
                result.raisedBankWater = vault.raisedBankWater;
                result.vault = vault;
                result.underBed = vault.targetY;
                result.underWater = vault.waterLevel;
                result.underRoof = Math.min(vault.cavernRoofY, top - (lip ? MOUTH_LIP_LEAST : TUNNEL_UNDER_CRUST));
            }
        }

        WatershedStats.carveCalls.increment();
        WatershedStats.carveNanos.add(System.nanoTime() - carveStart);
        return result;
    }

    private static boolean wayInOpen(RiverCarving under, int ground) {
        if (under.wayIn <= 0.0 || ground >= under.overGround) return false;
        final double shell = under.waterLevel + TUNNEL_LEAST_CLEAR + TUNNEL_UNDER_CRUST;
        return ground < Mth.lerp(under.wayIn, shell, Math.max(shell, under.cavernRoofY + 0.5 * MOUTH_LIP));
    }

    private static double leveeFlat(double chanW) {
        return Math.max(LEVEE_SHOULDER, chanW * 2.0 / 3.0);
    }

    private static double leveeReach(WatershedPath.RiverNodeData data, int originalY, double chanW, double reach) {
        final int below = data.y - originalY;
        return below >= LEVEE_HIGH || data.bankFloor != Integer.MIN_VALUE ? reach
                : Math.max(reach, 1.0 + leveeFlat(chanW) + leveeRun(below, chanW, bankMeet(chanW)));
    }

    private static double leveeRun(int below, double chanW, double bankWidth) {
        final double common = Math.max(2.0, bankWidth - 1.0 - leveeFlat(chanW));
        if (below <= LEVEE_LOW) return Math.max(common, LEVEE_RUN * below);
        return Mth.lerp((double) (below - LEVEE_LOW) / (LEVEE_HIGH - LEVEE_LOW), Math.max(common, LEVEE_RUN * LEVEE_LOW), common);
    }

    private static int levee(WatershedPath path, WatershedPath.RiverNodeData data, int originalY, double chanW, double dOut, double bankWidth,
            double extraReach, double wallNoise) {
        final double dEff = dOut - 1.0;
        final int below = data.y - originalY;
        final int fall = Mth.clamp((int) Math.floor(ChannelForm.leveeFall(
                dEff, below, bankWidth - 1.0, LEVEE_TALUS) + wallNoise), 0, Math.max(0, below));

        final double flat = leveeFlat(chanW);
        final int over = dOut >= 1.0 && dEff <= LEVEE_SHOULDER && path.levelUpFrom(data.along, RIM_SHOULDER_SPREAD) > data.y ? 1 : 0;
        if (below < LEVEE_HIGH && data.bankFloor == Integer.MIN_VALUE) {
            final double t = below <= 0 ? 0.0 : Mth.clamp((dEff - flat) / leveeRun(below, chanW, bankWidth), 0.0, 1.0);
            return Math.max(originalY, data.y + over - (int) Math.floor(below * t + 0.5 + (t < 1.0 ? wallNoise : 0.0)));
        }
        int bermTop = Math.min(data.y, data.y + 1 - fall);
        if (dEff <= flat) bermTop = data.y + over;

        if (data.bankFloor != Integer.MIN_VALUE) {
            bermTop = Math.max(bermTop, data.bankFloor - (int) Math.floor(Math.max(0.0, dEff) * LEVEE_TALUS));
        }

        if (dOut > bankWidth) {
            double tOuter = Math.min(1.0, (dOut - bankWidth) / extraReach);
            double outerBlend = tOuter * tOuter * (3.0 - 2.0 * tOuter);
            bermTop = (int) Math.floor(bermTop + outerBlend * (originalY - bermTop));
        }
        return bermTop;
    }

    private static void labParting(java.util.List<PartingHit> hits, double x, double z, int wet, int water, int originalY, int part) {
        if (!labCarveHere(Mth.floor(x), Mth.floor(z))) return;
        final StringBuilder sb = new StringBuilder();
        for (PartingHit h : hits) {
            sb.append(' ').append((int) h.path().segmentsX[0]).append(',').append((int) h.path().segmentsZ[0]).append('n')
                    .append(h.path().validNodeCount).append(':').append(h.level()).append(h.wet() ? "w" : "b")
                    .append(partsFrom(h, hits, x, z) ? "" : "!");
        }
        com.mojang.logging.LogUtils.getLogger().info("[labParting] {} {} wet {} water {} orig {} part {}{}", x, z,
                wet, water, originalY, part, sb);
    }

    private static int cutBank(WatershedPath path, WatershedPath.RiverNodeData data, double x, double z, int originalY,
            int groundBefore, int seaLevel, WatershedLake columnLake, boolean plainBank, double gorge, double dOut,
            double bankWidth, double extraReach, double outerReach, double wallNoise, double ravineCut, int gorgeFace,
            double gorgeRise, double gorgeFoot, double gorgeShoreEnd, int fallFloor) {
        final boolean byLake = columnLake != null && columnLake.covers(x, z);

        final double shelf = plainBank && !byLake ? bankShelf(path, data, gorge, seaLevel, x, z) : 0.0;
        final double shelfShore = shelf > 0.0 && Config.RIVER_BEACHES.get() ? shelf * beachWidth(x, z) : 0.0;
        final double shelfOut = shelf > 0.0 ? shelfShore + shelf * shelfWidth(x, z) : 0.0;

        final int cutInto = Math.min(originalY, Math.max(data.y, groundBefore));
        int bankTop = (int) Math.floor(data.y
                + ChannelForm.bankRise(dOut, cutInto - data.y, bankWidth, BANK_TALUS) + wallNoise);

        if (cutInto <= seaLevel + 1 && bankTop < seaLevel + 1) {
            bankTop = Math.max(bankTop, seaLevel + 1);
        }

        final int maxCut = (int) Math.round(MAX_BANK_CUT * (1.0 - Math.min(1.0, dOut / bankWidth)));
        final int steepest = (int) Math.floor(data.y + STEEP_BANK_TALUS * dOut + wallNoise);
        bankTop = Math.max(bankTop, Math.min(cutInto - maxCut, steepest));

        if (ravineCut > 0.0) {
            final double side = data.y + gorgeFoot
                    + gorgeRise * Math.max(0.0, dOut - gorgeShoreEnd)
                    + RIVER_BED_NOISE.getValue(x * 0.2 - 7.0, z * 0.2 + 3.0) * 1.2;

            final double h = Math.max(0.0, GORGE_RIM_ROUND - Math.abs(side - cutInto)) / GORGE_RIM_ROUND;
            final int sideTop = (int) Math.floor(Math.min(side, cutInto) - GORGE_RIM_ROUND * h * h * 0.25);
            if (ravineCut >= 1.0) {
                bankTop = sideTop;
            } else {
                final double tOuter = Mth.clamp((dOut - bankWidth) / extraReach, 0.0, 1.0);
                final double plain = Mth.lerp(tOuter * tOuter * (3.0 - 2.0 * tOuter),
                        Math.min(bankTop, cutInto), cutInto);
                bankTop = (int) Math.round(Mth.lerp(ravineCut, plain, sideTop));
            }
        }

        if (byLake && data.y < columnLake.waterY) {
            bankTop = Math.max(bankTop, columnLake.waterY + 1);
        }
        bankTop = Math.max(data.y, Math.min(bankTop, Math.max(data.y, cutInto)));

        if (fallFloor != Integer.MIN_VALUE) {
            bankTop = Math.max(bankTop, Math.min(cutInto,
                    fallFloor - (int) Math.floor(Math.max(0.0, dOut - 1.0) * LEVEE_TALUS)));
        }

        if (dOut > bankWidth && ravineCut <= 0.0) {
            double tOuter = Math.min(1.0, (dOut - bankWidth) / extraReach);
            double outerBlend = tOuter * tOuter * (3.0 - 2.0 * tOuter);
            bankTop = (int) Math.floor(bankTop + outerBlend * (cutInto - bankTop));
        }

        if (data.y <= seaLevel - 1 && fallFloor == Integer.MIN_VALUE && Config.RIVER_BEACHES.get() && !byLake) {
            final double shore = beachWidth(x, z);
            if (dOut < shore) {
                bankTop = Math.min(bankTop, data.y);
            } else if (dOut < shore + BEACH_STEPS) {
                bankTop = Math.min(bankTop, data.y + 1 + (int) Math.floor(dOut - shore));
            }
        }

        if (shelfOut > 0.0) {
            final int shelfTop = dOut < shelfShore ? data.y : dOut < shelfOut ? data.y + 1
                    : (int) Math.floor(data.y + 1 + SHELF_RISER * (dOut - shelfOut) + wallNoise);
            if (shelfTop < bankTop) {
                final double keep = dOut < shelfOut ? 1.0 : shelfMove(dOut, shelfOut, outerReach);
                bankTop = Math.max(data.y, (int) Math.round(bankTop - (bankTop - shelfTop) * keep));
            }
        }

        if (ravineCut >= 1.0 && gorgeFace >= 0) {
            bankTop = Math.max(bankTop, path.gorgeRampAt(gorgeFace, x, z, data.distance, dOut, cutInto));
        }
        return bankTop;
    }

    private static void lakePass(RiverCarving result, double x, double z, int originalY, int seaLevel,
            net.minecraft.world.level.chunk.ChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState randomState,
            WatershedLake columnLake, WatershedLake foundLake, boolean dugShore, WatershedLake hollowLake,
            LakeHollows.Kind hollow, boolean columnIsLakeWater, boolean columnInShore, boolean isMountainWater,
            int mountainWaterLevel, int mountainAnyLevel, int mountainLakeBedY, int riverEdgeY, double riverEdgeGap) {
        final WatershedLake lakeHere = columnLake != null ? columnLake
                : hollow != LakeHollows.Kind.NONE ? hollowLake : dugShore ? foundLake : null;
        if (lakeHere != null && laysLake(lakeHere, seaLevel)) {
            final int lakeWaterY = lakeHere.waterY;

            final boolean columnIsWater = columnIsLakeWater;

            if (columnIsWater) {
                final boolean riverAbove = mountainAnyLevel > lakeWaterY + 1;
                if (!result.isWatershedWall || result.wallTopY <= lakeWaterY || !riverAbove) {
                    result.modifies = true;
                    result.isWatershed = true;
                    result.isLake = true;
                    result.isWatershedWall = false;
                    result.cavernRoofY = skyY;

                    final boolean channelAbove = isMountainWater && mountainWaterLevel > lakeWaterY + 1;
                    result.waterLevel = channelAbove ? Math.max(result.waterLevel, lakeWaterY) : lakeWaterY;
                    result.skinLevel = channelAbove ? Math.max(result.skinLevel, lakeWaterY) : lakeWaterY;
                    LakeHollows.counted(hollow, false);
                  if (columnInShore || hollow == LakeHollows.Kind.FLOODED
                          && originalY >= lakeHere.floorY() - WatershedLake.FLOOR_SLACK) {
                    result.targetY = Math.min(result.targetY, originalY);
                  } else {
                    final int bed = lakeWaterY - lakeDepth(lakeHere.shoreDistance(Mth.floor(x), Mth.floor(z)));
                    result.targetY = result.isMainRiverWater ? Math.min(result.targetY, bed) : bed;
                  }

                    if (mountainLakeBedY < result.targetY) result.targetY = mountainLakeBedY;
                }
            } else if ((!isMountainWater || result.targetY >= lakeWaterY) && riverEdgeY == lakeWaterY
                    && riverEdgeGap < LAKE_LIP_RIVER_GAP && lakeHere.covers(x, z)
                    && Math.min(originalY, result.modifies ? result.targetY : originalY) <= lakeWaterY
                    && originalY >= lakeWaterY - LAKE_SHORE_LIP) {
                LakeHollows.counted(hollow, false);
                result.modifies = true;
                result.isWatershed = true;
                result.isLake = true;
                result.isWatershedWall = false;
                result.targetY = Math.min(result.targetY, Math.min(originalY, lakeWaterY - 1));
                result.waterLevel = lakeWaterY;
                result.skinLevel = lakeWaterY;
                result.cavernRoofY = skyY;
            } else if (originalY <= lakeWaterY && originalY >= lakeWaterY - lipDepth(lakeHere, columnLake != null,
                            hollow, x, z, originalY, generator, randomState)
                    && !isMountainWater
                    && (!result.modifies || result.targetY >= originalY)) {
                final int lip = lipTop(lakeHere, x, z, originalY, riverEdgeGap, generator, randomState);
                LakeHollows.counted(hollow, columnLake == null || originalY < lakeWaterY - LAKE_SHORE_LIP);
                result.modifies = true;
                result.isWatershed = true;
                result.isWatershedWall = true;
                result.targetY = Math.max(result.targetY, lip);
                result.wallTopY = Math.max(result.wallTopY, lip);
                result.skinLevel = Math.max(result.skinLevel, lakeWaterY);
                result.cavernRoofY = skyY;
            } else if (originalY > lakeWaterY && !isMountainWater
                    && (!result.modifies || result.targetY >= originalY)
                    && lakeHere.covers(x, z)) {
                final double grade = lakeHere.shoreGrade(Mth.floor(x), Mth.floor(z));
                int shoreTop = lakeWaterY + (int) Math.round((originalY - lakeWaterY) * grade);
                shoreTop = Math.max(shoreTop, originalY - LAKE_SHORE_CUT);
                if (shoreTop < originalY) {
                    result.modifies = true;
                    result.isWatershed = true;
                    result.isWatershedWall = true;
                    result.targetY = shoreTop;
                    result.wallTopY = Math.max(result.wallTopY, shoreTop);
                    result.skinLevel = Math.max(result.skinLevel, lakeWaterY);
                    result.cavernRoofY = skyY;
                }
            }
        }
    }

    public static double getRiverBedNoise(double x, double z) {
        return RIVER_BED_NOISE.getValue(x * 0.05, z * 0.05) * 1.5;
    }

    public static double getRiverJitter(double x, double z) {
        double jitter = Math.sin(x * 0.04 + z * 0.02) * 0.8;
        jitter += Math.sin(x * -0.02 + z * 0.04) * 0.6;
        return jitter;
    }

    public static net.minecraft.world.phys.Vec3 getRiverFlow(double x, int y, double z) {
        return getRiverFlow(x, y, z, null);
    }

    public static boolean isMountainRiverWater(int x, int y, int z) {
        final double cx = x + 0.5, cz = z + 0.5;
        if (isInLake(cx, cz)) return false;
        if (ravineFlow(cx, y, cz) != null) return true;
        final WatershedContext ctx = evaluateWatershedContext(cx, cz, getGlobalGenerator(), dummyAccessor,
                getGlobalRandomState(), true);
        if (ctx.bestPath == null || ctx.distance >= ctx.width * 1.5) return false;
        final WatershedPath.RiverNodeData data = ctx.bestPath.getClosestNodeData(cx, cz);
        return y >= data.y - 20 && y <= Math.max(data.y + 20, WORLD_SEA_LEVEL);
    }

    public static int riverWaterAt(int x, int y, int z) {
        final double cx = x + 0.5, cz = z + 0.5;
        if (!MainRivers.builtAround(cx, cz) || !watershedBuiltAround(cx, cz)) return RIVER_WATER_UNKNOWN;
        final int seaLevel = getSeaLevel();
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge edge : MainRivers.riversAt(cx, cz)) {
            final double reach = (edge.delta() ? edge.deltaRadius(cx, cz) : flowWaterRadius(edge, cx, cz))
                    + RIVER_WATER_BEYOND;
            if (edge.fractal().boxDistanceSq(cx, cz) >= reach * reach
                    || edge.fractal().intersectDistance(cx, cz) >= reach * reach) continue;
            final int level = edgeWaterNear(edge, cx, cz, seaLevel, y, RIVER_WATER_DEPTH, 0);
            if (y <= level + RIVER_WATER_OVER && level - y <= RIVER_WATER_DEPTH) return RIVER_WATER;
        }
        if (mountainRiverOwnWater(x, y, z)) return RIVER_WATER;
        final WatershedLake lake = findLake(cx, cz, null, null, null, true);
        if (lake != null && lake.inside(cx, cz) && y <= lake.waterY + RIVER_WATER_OVER && lake.waterY - y <= RIVER_WATER_DEPTH
                && laysLake(lake, WORLD_SEA_LEVEL)) return RIVER_WATER;
        return RiverHeadLakes.knownWater(cx, y, cz, seaLevel, RIVER_WATER_DEPTH, RIVER_WATER_OVER);
    }

    public static boolean riversKnownAt(int x, int z) {
        return MainRivers.builtAround(x + 0.5, z + 0.5) && watershedBuiltAround(x + 0.5, z + 0.5);
    }

    public static final int RIVER_WATER = 1, NOT_RIVER_WATER = 0, RIVER_WATER_UNKNOWN = -1;

    public static void warmRiverWater(int x, int z, net.minecraft.server.level.ServerLevel level) {
        final net.minecraft.world.level.chunk.ChunkGenerator generator = level.getChunkSource().getGenerator();
        final net.minecraft.world.level.levelgen.RandomState randomState = level.getChunkSource().randomState();
        MainRivers.prefetchAround(x, z, generator, level, randomState);
        prefetchWatershedsAround(x, z, generator, level, randomState);
    }

    private static boolean watershedBuiltAround(double x, double z) {
        if (!com.AdamNew.dynamicwaters.Config.ENABLE_watersheds.get() || !terrainRivers) return true;
        final int mrx = Math.floorDiv(Mth.floor(x), WATERSHED_REGION_SIZE);
        final int mrz = Math.floorDiv(Mth.floor(z), WATERSHED_REGION_SIZE);
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                if (!WATERSHED_REGION_CACHE.containsKey(regionCacheKey(mrx + dx, mrz + dz))) return false;
            }
        }
        return true;
    }

    private static final double RIVER_WATER_BEYOND = 4.0;
    private static final int RIVER_WATER_DEPTH = 40;

    private static final int RIVER_WATER_OVER = 2;

    private static boolean mountainRiverOwnWater(int x, int y, int z) {
        final double cx = x + 0.5, cz = z + 0.5;
        if (isInLake(cx, cz)) return false;
        if (ravineFlow(cx, y, cz) != null) return true;
        final int bx = Mth.floor(cx), bz = Mth.floor(cz);
        final int mrx = Math.floorDiv(bx, WATERSHED_REGION_SIZE), mrz = Math.floorDiv(bz, WATERSHED_REGION_SIZE);
        for (int dx = -WATERSHED_SCAN_RADIUS; dx <= WATERSHED_SCAN_RADIUS; dx++) {
            for (int dz = -WATERSHED_SCAN_RADIUS; dz <= WATERSHED_SCAN_RADIUS; dz++) {
                final WatershedRegionData data = WATERSHED_REGION_CACHE.get(regionCacheKey(mrx + dx, mrz + dz));
                if (data == null) continue;
                for (WatershedPath path : data.grid.getPathsNear(bx, bz, mrx + dx, mrz + dz)) {
                    final WatershedPath.RiverNodeData node = path.getClosestNodeData(cx, cz);
                    if (node.distance >= node.width * 1.5 || y < node.y - RIVER_WATER_DEPTH) continue;
                    int top = Math.max(node.y, WORLD_SEA_LEVEL);
                    final int last = Math.min(node.nodeIndex + MOUNTAIN_FALL_NODES, Math.min(path.validNodeCount, path.segmentsY.length) - 1);
                    for (int i = Math.max(node.nodeIndex - 1, 0); i <= last; i++) top = Math.max(top, path.segmentsY[i]);
                    if (y <= top + MOUNTAIN_WATER_OVER) return true;
                }
            }
        }
        return false;
    }

    private static final int MOUNTAIN_FALL_NODES = 4;
    private static final int MOUNTAIN_WATER_OVER = 4;

    private static final double RIVER_BIOME_MIDDLE = 0.75;
    private static final double RIVER_BIOME_MIN = 2.9;

    public static boolean inMountainRiverMiddle(double x, int y, double z) {
        if (isInLake(x, z)) return false;
        if (ravineFlow(x, y, z) != null) return true;
        final WatershedContext ctx = evaluateWatershedContext(x, z, getGlobalGenerator(), dummyAccessor,
                getGlobalRandomState(), false);
        if (ctx.bestPath == null || ctx.distance >= Math.max(ctx.width * RIVER_BIOME_MIDDLE, RIVER_BIOME_MIN)) return false;
        final WatershedPath.RiverNodeData data = ctx.bestPath.getClosestNodeData(x, z);

        if (data.y <= getSeaLevel() - 1 && seaTakesRiverBiome(x, z, getGlobalGenerator(), getGlobalRandomState())) return false;
        return y >= data.y - 20 && y <= Math.max(data.y + 20, WORLD_SEA_LEVEL);
    }

    public static boolean inLowlandWater(double x, double z) {
        return inLowlandWater(x, z, 0.0);
    }

    public static boolean inLowlandWater(double x, double z, double beyond) {
        final double[] on = new double[2];
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge edge : MainRivers.riversAt(x, z)) {
            final double d = Math.sqrt(edge.fractal().nearestPoint(x, z, on));
            final double r = flowWaterRadius(edge, on[0], on[1]);
            if (d < r + beyond) return true;
        }
        return false;
    }

    public static java.util.List<double[]> mountainRiverNodesNear(double x, double z, double minDist, double maxDist) {
        final java.util.List<double[]> near = new java.util.ArrayList<>();
        final int rx0 = Math.floorDiv(Mth.floor(x - maxDist), WATERSHED_REGION_SIZE);
        final int rx1 = Math.floorDiv(Mth.floor(x + maxDist), WATERSHED_REGION_SIZE);
        final int rz0 = Math.floorDiv(Mth.floor(z - maxDist), WATERSHED_REGION_SIZE);
        final int rz1 = Math.floorDiv(Mth.floor(z + maxDist), WATERSHED_REGION_SIZE);
        for (int rx = rx0; rx <= rx1; rx++) {
            for (int rz = rz0; rz <= rz1; rz++) {
                final WatershedRegionData data = WATERSHED_REGION_CACHE.get(regionCacheKey(rx, rz));
                if (data == null) continue;
                for (WatershedPath p : data.allPaths) {
                    if (x < p.minX - maxDist || x > p.maxX + maxDist || z < p.minZ - maxDist || z > p.maxZ + maxDist) continue;
                    for (int i = 0; i < p.validNodeCount; i += 2) {
                        final double d = Math.hypot(p.segmentsX[i] - x, p.segmentsZ[i] - z);
                        if (d >= minDist && d <= maxDist) near.add(new double[] { p.segmentsX[i], p.segmentsZ[i] });
                    }
                }
            }
        }
        return near;
    }

    public static java.util.List<double[]> lowlandRiverPointsNear(double x, double z, double minDist, double maxDist) {
        final java.util.List<double[]> near = new java.util.ArrayList<>();
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge edge : MainRivers.riversAt(x, z)) {
            if (edge.fractal().boxDistanceSq(x, z) > maxDist * maxDist) continue;
            final double[] s = edge.fractal().segments;
            for (int i = 0; i + 1 < s.length; i += 4) {
                final double d = Math.hypot(s[i] - x, s[i + 1] - z);
                if (d >= minDist && d <= maxDist) near.add(new double[] { s[i], s[i + 1] });
            }
        }
        return near;
    }

    private static final double FALL_OPEN = 6.0;

    public static boolean nearLowlandFall(int x, int y, int z) {
        if (!Config.dynamicNormalRivers()) return false;
        final double cx = x + 0.5, cz = z + 0.5;
        final int seaLevel = getSeaLevel();
        double open = Double.NaN;
        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge edge : MainRivers.riversAt(cx, cz)) {
            final float[] s = edge.steps();
            if (s == null) continue;
            double radius = -1.0;
            for (int k = 0; k + com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS <= s.length;
                    k += com.AdamNew.dynamicwaters.river.RiverGraphEdge.STEP_FLOATS) {
                final int below = seaLevel - 1 + Math.round(s[k + 3]), above = below + Math.round(s[k + 2]);
                if (y < below - 1 || y > above + 1) continue;
                final double dx = cx - s[k], dz = cz - s[k + 1];
                if (radius < 0.0) radius = waterRadiusAt(edge, cx, cz) + STEP_POOL_WIDEN;
                final double along = dx * s[k + 4] + dz * s[k + 5], across = dx * s[k + 5] - dz * s[k + 4];
                if (Math.abs(across) > radius) continue;
                if (Double.isNaN(open)) {
                    open = FALL_OPEN + (RIVER_BED_NOISE == null ? 0.0 : FALL_OPEN_WANDER * RIVER_BED_NOISE.getValue(cx * 0.15, cz * 0.15));
                }
                if (along >= -open && along <= open + Math.min(FALL_OPEN_POOL, s[k + 2] * 0.5)) return true;
            }
        }
        return false;
    }

    private static final double FALL_OPEN_POOL = 8.0, FALL_OPEN_WANDER = 2.0;

    public static boolean nearMountainFall(int x, int y, int z) {
        final double cx = x + 0.5, cz = z + 0.5;
        if (ravineFlow(cx, y, cz) != null) return true;
        final WatershedContext ctx = evaluateWatershedContext(cx, cz, getGlobalGenerator(), dummyAccessor,
                getGlobalRandomState(), true);
        final WatershedPath p = ctx.bestPath;
        if (p == null || ctx.bestNodeIndex < 0) return false;
        final double reach = ctx.width + FALL_OPEN;
        if (ctx.distance >= reach) return false;
        int lo = ctx.bestY, hi = ctx.bestY;
        double s = 0.0;
        for (int i = ctx.bestNodeIndex; i > 0 && s <= reach; i--) {
            s += Math.hypot(p.segmentsX[i] - p.segmentsX[i - 1], p.segmentsZ[i] - p.segmentsZ[i - 1]);
            lo = Math.min(lo, p.segmentsY[i - 1]);
            hi = Math.max(hi, p.segmentsY[i - 1]);
        }
        s = 0.0;
        for (int i = ctx.bestNodeIndex; i + 1 < p.validNodeCount && s <= reach; i++) {
            s += Math.hypot(p.segmentsX[i + 1] - p.segmentsX[i], p.segmentsZ[i + 1] - p.segmentsZ[i]);
            lo = Math.min(lo, p.segmentsY[i + 1]);
            hi = Math.max(hi, p.segmentsY[i + 1]);
        }

        if (y < lo - 20 || y > hi + 2) return false;
        return hi > lo;
    }

    private static boolean stillDelta(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge) {
        return edge.delta() && !edge.deltaMain() && !(edge.flareLength() > 0.0 && edge.tipLength() <= 0.0);
    }

    private static final double WATER_EDGE_REACH = 8.0;

    private static final double DELTA_ARM_PACE = 0.85;

    public static net.minecraft.world.phys.Vec3 getRiverFlow(double x, int y, double z,
            net.minecraft.world.level.Level level) {
        return riverFlow(x, y, z, level, true);
    }

    public static net.minecraft.world.phys.Vec3 steadyRiverFlow(double x, int y, double z,
            net.minecraft.world.level.Level level) {
        return riverFlow(x, y, z, level, false);
    }

    private static net.minecraft.world.phys.Vec3 riverFlow(double x, int y, double z,
            net.minecraft.world.level.Level level, boolean wobbling) {
        if (level != null) {
            net.minecraft.core.BlockPos scanPos = new net.minecraft.core.BlockPos((int) x, y + 1, (int) z);
            for (int i = 0; i < 16; i++) {
                net.minecraft.world.level.block.state.BlockState scanState = level.getBlockState(scanPos);
                if (scanState.getBlock() instanceof com.AdamNew.dynamicwaters.block.FlowOverrideBlock) {
                    boolean flowEnabled = scanState
                            .getValue(com.AdamNew.dynamicwaters.block.FlowOverrideBlock.FLOW_ENABLED);
                    if (!flowEnabled) {
                        return net.minecraft.world.phys.Vec3.ZERO;
                    }
                    return com.AdamNew.dynamicwaters.block.FlowOverrideBlock.flowOf(scanState);
                }

                if (!scanState.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) {
                    break;
                }
                scanPos = scanPos.above();
            }
        }

        final net.minecraft.world.phys.Vec3 zoneFlow = FlowZones.flowAt(level, x, y, z);
        if (zoneFlow != null) return zoneFlow;

        if (!riversIn(level)) return net.minecraft.world.phys.Vec3.ZERO;

        final net.minecraft.world.phys.Vec3 flow = LivingCurrent.apply(level, x, y, z,
                level instanceof net.minecraft.server.level.ServerLevel server && !SEEING.get()[0]
                        ? keptRiverFlow(x, y, z, server) : plannedRiverFlow(x, y, z, level));
        return wobbling ? wobble(level, x, z, flow) : flow;
    }

    private static final class KeptFlows {
        static final int SIZE = 1 << 12;
        final long[] blocks = new long[SIZE], since = new long[SIZE];
        final net.minecraft.world.phys.Vec3[] flows = new net.minecraft.world.phys.Vec3[SIZE];
        long generation = -1;
        int clears = -1;
    }

    private static final ThreadLocal<KeptFlows> KEPT_FLOWS = ThreadLocal.withInitial(KeptFlows::new);
    private static final long KEPT_FLOW_TICKS = 40L;

    private static net.minecraft.world.phys.Vec3 keptRiverFlow(double x, int y, double z,
            net.minecraft.server.level.ServerLevel level) {
        final KeptFlows kept = KEPT_FLOWS.get();
        final long generation = regionGeneration();
        final int clears = MainRivers.clears();
        if (kept.generation != generation || kept.clears != clears) {
            java.util.Arrays.fill(kept.flows, null);
            kept.generation = generation;
            kept.clears = clears;
        }
        final int bx = Mth.floor(x), bz = Mth.floor(z);
        final long block = net.minecraft.core.BlockPos.asLong(bx, y, bz), now = level.getGameTime();
        final int slot = (int) it.unimi.dsi.fastutil.HashCommon.mix(block) & (KeptFlows.SIZE - 1);
        final net.minecraft.world.phys.Vec3 known = kept.flows[slot];
        if (known != null && kept.blocks[slot] == block && now - kept.since[slot] >= 0L
                && now - kept.since[slot] < KEPT_FLOW_TICKS) return known;
        final net.minecraft.world.phys.Vec3 flow = plannedRiverFlow(bx, y, bz, level);
        kept.blocks[slot] = block;
        kept.since[slot] = now;
        kept.flows[slot] = flow;
        return flow;
    }

    private static final int CURRENT_DEEPEST = 40;

    public static boolean mayRunAt(net.minecraft.world.level.Level level, int y) {
        return y >= WORLD_SEA_LEVEL - CURRENT_DEEPEST && riversIn(level);
    }

    private static final double CURRENT_MIDDLE = 1.3;
    private static final double CURRENT_BANK = 0.5;
    private static final double CURRENT_BED = 0.4;
    private static final double CURRENT_BED_DEPTH = 6.0;
    private static final double CURRENT_BEND = 0.4;
    private static final double PACE_LEAST = 0.75;
    private static final double PACE_MOST = 1.6;
    private static final double PACE_PER_SLOPE = 4.0;
    private static final double LOWLAND_PACE_NARROW = 0.95;
    private static final double LOWLAND_PACE_BROAD = 0.8;

    private static boolean realisticCurrent() {
        try {
            return Config.REALISTIC_CURRENT.get();
        } catch (IllegalStateException notLoadedYet) {
            return false;
        }
    }

    private static double pace(double across, double down, double bend, double inside) {
        final double a = Mth.clamp(across, 0.0, 1.0);
        final double d = Mth.clamp(down / CURRENT_BED_DEPTH, 0.0, 1.0);
        final double bed = 1.0 - CURRENT_BED * d * d * (3.0 - 2.0 * d);
        return (CURRENT_BANK + (CURRENT_MIDDLE - CURRENT_BANK) * (1.0 - a * a)) * bed
                * (1.0 - CURRENT_BEND * Mth.clamp(bend, 0.0, 1.0) * Mth.clamp(inside, -1.0, 1.0));
    }

    private static double mountainPace(WatershedPath.RiverNodeData data, double x, int y, double z) {
        if (!realisticCurrent() || RIVER_BED_NOISE == null) return 1.0;

        final double half = Math.max(1.0, channelFullWidth(data, x, z));
        final double inside = data.paceCurvature >= 0.0 ? data.lateral / half : -data.lateral / half;
        final double fall = Mth.clamp(PACE_LEAST + PACE_PER_SLOPE * Math.abs(data.paceSlope), PACE_LEAST, PACE_MOST);
        return fall * narrowed(data.width / half)
                * pace(Math.abs(data.lateral) / half, 0.0, Math.abs(data.paceCurvature) * half * 1.5, inside);
    }

    private static double narrowed(double ratio) {
        if (!(ratio > 0.0)) return 1.0;
        return Mth.clamp(Math.pow(ratio, NARROWED_POWER), NARROWED_LEAST, NARROWED_MOST);
    }

    private static final double NARROWED_POWER = 0.7;
    private static final double NARROWED_LEAST = 0.75;
    private static final double NARROWED_MOST = 1.45;

    private static double lowlandPace(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, double x, int y, double z,
            double waterRadius) {
        if (!realisticCurrent()) return 1.0;
        final double[] on = new double[4];
        final double dist = Math.sqrt(edge.fractal().nearestBend(x, z, on));
        final double r = Math.max(1.0, waterRadius);
        final double bend = Math.hypot(on[2], on[3]);
        final double inside = bend < 1.0E-6 ? 0.0 : ((x - on[0]) * on[2] + (z - on[1]) * on[3]) / bend / r;
        final double broad = Mth.clamp((edge.width - com.AdamNew.dynamicwaters.river.RiverGraphEdge.MIN_WIDTH)
                / (double) (com.AdamNew.dynamicwaters.river.RiverGraphEdge.MAX_WIDTH
                        - com.AdamNew.dynamicwaters.river.RiverGraphEdge.MIN_WIDTH), 0.0, 1.0);

        final double lazy = Mth.lerp(broad, LOWLAND_PACE_NARROW, LOWLAND_PACE_BROAD)
                * (edge.delta() && !edge.deltaMain() ? DELTA_ARM_PACE : 1.0);
        return lazy * pace(dist / r, edgeWaterNear(edge, x, z, WORLD_SEA_LEVEL, y, FLOW_UNDER, FLOW_OVER) - y,
                bend * r * 1.5, inside);
    }

    private static boolean configOn(java.util.function.BooleanSupplier value) {
        try {
            return value.getAsBoolean();
        } catch (IllegalStateException notLoadedYet) {
            return false;
        }
    }

    private static final double FALL_DRAW = 14.0;
    private static final double FALL_DRAW_BOOST = 0.9;

    private static final double FALL_DRAW_MOST = 2.2;

    public static final double FALL_PULL = 0.04;
    public static final double FALL_ON = 0.3;

    private static final double WATER_PUSH = 0.014;

    public static boolean inWaterfall(net.minecraft.world.level.BlockGetter level, net.minecraft.core.BlockPos pos) {
        if (!configOn(Config.WATERFALL_CURRENTS::get)) return false;
        final net.minecraft.world.level.material.FluidState water = level.getFluidState(pos);
        return water.is(net.minecraft.tags.FluidTags.WATER)
                && water.hasProperty(net.minecraft.world.level.material.FlowingFluid.FALLING)
                && water.getValue(net.minecraft.world.level.material.FlowingFluid.FALLING);
    }

    public static net.minecraft.world.phys.Vec3 pushOf(net.minecraft.world.phys.Vec3 flow) {
        if (!realisticCurrent()) return flow;
        final double pace = Math.sqrt(flow.x * flow.x + flow.z * flow.z);
        final double k = Math.min(pace, PUSH_MOST / Math.max(pace, 1.0E-6));
        return new net.minecraft.world.phys.Vec3(flow.x * k, flow.y, flow.z * k);
    }

    private static final double PUSH_MOST = 3.0;

    public static net.minecraft.world.phys.Vec3 paceMakeup(net.minecraft.world.phys.Vec3 flow) {
        if (!realisticCurrent()) return net.minecraft.world.phys.Vec3.ZERO;
        final double pace = Math.sqrt(flow.x * flow.x + flow.z * flow.z);
        if (pace < 1.0E-6) return net.minecraft.world.phys.Vec3.ZERO;
        final double k = (Math.min(pace * pace, PUSH_MOST) - 1.0) * WATER_PUSH / pace;
        return new net.minecraft.world.phys.Vec3(flow.x * k, 0.0, flow.z * k);
    }
    private static final double POOL_PER_DROP = 0.8;
    private static final double POOL_LEAST = 6.0;
    private static final double POOL_MOST = 16.0;
    private static final double POOL_BOIL = 0.4;
    private static final double POOL_SPREAD = 0.6;
    private static final double POOL_EDDY_FROM = 0.5;
    private static final double POOL_BACK = 0.5;
    private static final double POOL_BACK_SHARE = 0.75;
    private static final double POOL_VEER = 0.5;

    private static net.minecraft.world.phys.Vec3 waterfallCurrent(WatershedPath path, WatershedPath.RiverNodeData data,
            double x, int y, double z, net.minecraft.world.phys.Vec3 flow) {
        if (!configOn(Config.WATERFALL_CURRENTS::get) || flow.lengthSqr() < 1.0E-6 || data.flowDir.lengthSqr() < 1.0E-6) {
            return flow;
        }
        final int[] ys = path.segmentsY;
        final int n = path.validNodeCount;
        final double along = data.along;
        final int at = (int) Math.floor(along);
        final int span = (int) Math.ceil(Math.max(FALL_DRAW, POOL_MOST) / WatershedPath.NODE_SPACING) + 1;

        for (int f = Math.min(at, n - 2); f >= Math.max(0, at - span); f--) {
            if (!WatershedPath.isFall(ys, f)) continue;
            final double lip = f + WatershedPath.FALL_FACE_T;
            if (along <= lip) break;
            final double dist = (along - lip) * WatershedPath.NODE_SPACING;
            if (dist >= FALL_DRAW) break;
            final double k = 1.0 - dist / FALL_DRAW;
            final double speed = Math.sqrt(flow.x * flow.x + flow.z * flow.z);
            return flow.scale(Math.min(1.0 + FALL_DRAW_BOOST * k * Math.sqrt(k), Math.max(1.0, FALL_DRAW_MOST / speed)));
        }

        for (int f = Math.max(0, at); f <= Math.min(n - 2, at + span); f++) {
            if (!WatershedPath.isFall(ys, f)) continue;
            final double face = f + WatershedPath.FALL_FACE_T;
            if (along >= face) break;
            final double dist = (face - along) * WatershedPath.NODE_SPACING;
            final double pool = Mth.clamp(POOL_PER_DROP * (ys[f + 1] - ys[f]), POOL_LEAST, POOL_MOST);
            if (dist >= pool || y < ys[f] - 1) break;
            final double u = dist / pool;
            final double half = Math.max(1.0, RIVER_BED_NOISE != null ? channelFullWidth(data, x, z) : data.width);
            final double lat = Mth.clamp(data.lateral / half, -1.0, 1.0);
            final double fx = data.flowDir.x, fz = data.flowDir.z;
            final double speed = Math.sqrt(flow.x * flow.x + flow.z * flow.z);

            final double near = 1.0 - smooth01(u);
            final double boil = speed * (1.0 + POOL_BOIL * near);
            final double spread = POOL_SPREAD * near * lat;
            final double ox = fx - fz * spread, oz = fz + fx * spread;
            final double ol = Math.sqrt(ox * ox + oz * oz);
            final double outX = ox / ol * boil, outZ = oz / ol * boil;

            final double eddy = smooth01((Math.abs(lat) - POOL_EDDY_FROM) / (1.0 - POOL_EDDY_FROM))
                    * Math.max(0.0, 1.0 - u / POOL_BACK_SHARE);
            if (eddy <= 0.0) return new net.minecraft.world.phys.Vec3(outX, flow.y, outZ);
            final double in = POOL_VEER * lat;
            final double bx = -fx + fz * in, bz = -fz - fx * in;
            final double bl = Math.sqrt(bx * bx + bz * bz);
            final double back = speed * POOL_BACK;
            return new net.minecraft.world.phys.Vec3(outX * (1.0 - eddy) + bx / bl * back * eddy, flow.y,
                    outZ * (1.0 - eddy) + bz / bl * back * eddy);
        }
        return flow;
    }

    static double smooth01(double t) {
        final double c = Mth.clamp(t, 0.0, 1.0);
        return c * c * (3.0 - 2.0 * c);
    }

    private static final double PLUME_REACH = 24.0;
    private static final double PLUME_REACH_PER_RADIUS = 1.5;
    private static final double PLUME_START = 0.9;
    private static final double PLUME_SPREAD = 1.2;
    private static final double PLUME_FAN = 0.5;
    private static final double LAKE_DRAW = 16.0;

    private static final double PLUME_STEP = 3.0;

    private static final double PLUME_LEAST = 0.05;

    private static boolean stillAt(net.minecraft.world.level.Level level, double x, double z, boolean lake) {
        if (lake) return isInLake(x, z);
        final net.minecraft.world.level.Level at = level != null ? level : drawnLevel.get();
        return at != null && isOceanAt(at, new net.minecraft.core.BlockPos(Mth.floor(x), WORLD_SEA_LEVEL - 1, Mth.floor(z)));
    }

    private static final double PLUME_START_MOST = 1.3;

    private static final ThreadLocal<boolean[]> PLUME_STARTING = ThreadLocal.withInitial(() -> new boolean[1]);

    private static double plumeStart(double x, int y, double z, net.minecraft.world.level.Level level) {
        final boolean[] starting = PLUME_STARTING.get();
        if (starting[0]) return PLUME_START;
        starting[0] = true;
        try {
            final net.minecraft.world.phys.Vec3 f = plannedRiverFlow(Math.floor(x), y, Math.floor(z), level);
            final double s = Math.sqrt(f.x * f.x + f.z * f.z);
            return s > 1.0E-6 ? Math.min(s, PLUME_START_MOST) : PLUME_START;
        } finally {
            starting[0] = false;
        }
    }

    private static boolean riverWaterAt(net.minecraft.world.level.Level level, boolean lake,
            com.AdamNew.dynamicwaters.river.RiverGraphEdge edge, WatershedPath path, double x, double z) {
        if (stillAt(level, x, z, lake)) return false;
        if (edge != null) {
            final double[] on = new double[2];
            return Math.sqrt(edge.fractal().nearestPoint(x, z, on)) <= waterRadiusAt(edge, on[0], on[1]);
        }
        final WatershedPath.RiverNodeData data = path.getClosestNodeData(x, z);
        return data.distance <= data.width;
    }

    private static final ThreadLocal<boolean[]> SEEING = ThreadLocal.withInitial(() -> new boolean[1]);

    public static net.minecraft.world.phys.Vec3 seenRiverFlow(double x, int y, double z, net.minecraft.world.level.Level level) {
        final boolean[] seeing = SEEING.get();
        final boolean was = seeing[0];
        seeing[0] = true;
        try {
            return getRiverFlow(x, y, z, level);
        } finally {
            seeing[0] = was;
        }
    }

    private static boolean inSea(net.minecraft.world.level.Level level, double x, double z) {
        final net.minecraft.world.level.Level at = level != null ? level : drawnLevel.get();
        return at != null && isOceanAt(at, new net.minecraft.core.BlockPos(Mth.floor(x), WORLD_SEA_LEVEL - 1, Mth.floor(z)));
    }

    private static net.minecraft.world.phys.Vec3 stillWaterFlow(double x, int y, double z,
            net.minecraft.world.level.Level level, boolean lake) {
        if (!configOn(Config.RIVER_PLUMES::get)) return net.minecraft.world.phys.Vec3.ZERO;

        if (level == null || SEEING.get()[0]) return net.minecraft.world.phys.Vec3.ZERO;

        double fx = 0.0, fz = 0.0, d = Double.MAX_VALUE, radius = 0.0, ox = 0.0, oz = 0.0, near = Double.MAX_VALUE;
        com.AdamNew.dynamicwaters.river.RiverGraphEdge edge = null;
        WatershedPath path = null;
        if (y >= WORLD_SEA_LEVEL - 6 && y <= WORLD_SEA_LEVEL + 1) {
            final com.AdamNew.dynamicwaters.river.RiverContext ctx = MainRivers.findNearest(x, z, getGlobalGenerator(),
                    getDummyAccessor(), getGlobalRandomState());
            if (ctx != null && !stillDelta(ctx.edge())) {
                final double[] on = new double[2];
                final double dist = Math.sqrt(ctx.edge().fractal().nearestPoint(x, z, on));
                final net.minecraft.world.phys.Vec3 dir = ctx.edge().fractal().calculateContinuousFlow(on[0], on[1]);
                final double r = waterRadiusAt(ctx.edge(), on[0], on[1]);
                if (dir.lengthSqr() > 1.0E-6 && dist - r < PLUME_REACH + PLUME_REACH_PER_RADIUS * r) {
                    fx = dir.x;
                    fz = dir.z;
                    radius = r;
                    near = dist - r;
                    edge = ctx.edge();
                    ox = x - on[0];
                    oz = z - on[1];

                    d = Math.abs(fx * oz - fz * ox);
                }
            }
        }
        final WatershedContext mountain = evaluateWatershedContext(x, z, getGlobalGenerator(),
                level != null ? level : dummyAccessor, getGlobalRandomState(), true);
        if (mountain.bestPath != null) {
            final WatershedPath.RiverNodeData data = mountain.bestPath.getClosestNodeData(x, z);
            if (data.flowDir.lengthSqr() > 1.0E-6 && Math.abs(data.y - y) <= 4 && data.distance - data.width < near
                    && data.distance - data.width < PLUME_REACH + PLUME_REACH_PER_RADIUS * data.width) {
                fx = data.flowDir.x;
                fz = data.flowDir.z;
                radius = data.width;
                edge = null;
                path = mountain.bestPath;

                ox = x - data.x;
                oz = z - data.z;
                d = Math.abs(fx * oz - fz * ox);
            }
        }
        if (d == Double.MAX_VALUE) return net.minecraft.world.phys.Vec3.ZERO;
        final double reach = PLUME_REACH + PLUME_REACH_PER_RADIUS * radius;
        if (d > radius * (1.0 + PLUME_SPREAD) + 2.0) return net.minecraft.world.phys.Vec3.ZERO;

        final double cross = fx * oz - fz * ox;
        final double footX = x + fz * cross, footZ = z - fx * cross;
        double into = 0.0;
        while (into < reach && !riverWaterAt(level, lake, edge, path, footX - fx * into, footZ - fz * into)) {
            into += PLUME_STEP;
        }

        while (into >= 1.0 && into < reach && riverWaterAt(level, lake, edge, path, footX - fx * (into - 1.0), footZ - fz * (into - 1.0))) {
            into -= 1.0;
        }
        double speed = 0.0, vx = fx, vz = fz;
        if (into < reach) {
            final double t = into / reach;
            final double wide = radius * (1.0 + PLUME_SPREAD * t);
            final double across = Mth.clamp(d / Math.max(1.0, wide), 0.0, 1.0);
            final double start = plumeStart(footX - fx * into, y, footZ - fz * into, level);
            speed = start * (1.0 - smooth01(t)) * (1.0 - smooth01(across));

            final double turn = PLUME_FAN * t * across * Math.signum(cross);
            final double c = Math.cos(turn), s = Math.sin(turn);
            vx = fx * c - fz * s;
            vz = fx * s + fz * c;
        }
        if (lake) {
            double ahead = 0.0;
            while (ahead < LAKE_DRAW && stillAt(level, x + fx * ahead, z + fz * ahead, true)) ahead += PLUME_STEP;
            if (ahead < LAKE_DRAW) {
                final double k = 1.0 - ahead / LAKE_DRAW;
                final double draw = PLUME_START * k * k * (1.0 - smooth01(d / Math.max(1.0, radius * 1.5)));
                if (draw > speed) {
                    speed = draw;
                    vx = fx;
                    vz = fz;
                }
            }
        }
        if (speed < PLUME_LEAST) return net.minecraft.world.phys.Vec3.ZERO;
        return new net.minecraft.world.phys.Vec3(vx * speed, 0.0, vz * speed);
    }

    private static final double WOBBLE_FROM = 1.25;
    private static final double WOBBLE_TURN = 0.22;
    private static final double WOBBLE_SURGE = 0.15;

    private static net.minecraft.world.phys.Vec3 wobble(net.minecraft.world.level.Level level, double x, double z,
            net.minecraft.world.phys.Vec3 flow) {
        if (level == null || RIVER_BED_NOISE == null || !configOn(Config.CURRENT_WOBBLE::get)) return flow;
        final double speed = Math.sqrt(flow.x * flow.x + flow.z * flow.z);
        if (speed < WOBBLE_FROM) return flow;
        final double t = level.getGameTime() * 0.02;
        final double gate = smooth01((RIVER_BED_NOISE.getValue(x * 0.01 + t * 0.05, z * 0.01 - 300.0) - 0.15) / 0.3)
                * smooth01((speed - WOBBLE_FROM) / 0.4);
        if (gate <= 0.0) return flow;
        final double turn = RIVER_BED_NOISE.getValue(x * 0.06 + t, z * 0.06 - t * 0.7) * WOBBLE_TURN * gate;
        final double surge = 1.0 + RIVER_BED_NOISE.getValue(z * 0.06 - 40.0 + t * 0.8, x * 0.06 + 40.0) * WOBBLE_SURGE * gate;
        final double c = Math.cos(turn) * surge, s = Math.sin(turn) * surge;
        return new net.minecraft.world.phys.Vec3(flow.x * c - flow.z * s, flow.y, flow.x * s + flow.z * c);
    }

    public static net.minecraft.world.phys.Vec3 plannedRiverFlow(double x, int y, double z,
            net.minecraft.world.level.Level level) {
        final double lake = RiverHeadLakes.current(x + 0.5, y, z + 0.5);
        if (lake <= 0.0) return net.minecraft.world.phys.Vec3.ZERO;
        final net.minecraft.world.phys.Vec3 flow = riversFlow(x, y, z, level);
        return lake < 1.0 ? flow.scale(lake) : flow;
    }

    private static net.minecraft.world.phys.Vec3 riversFlow(double x, int y, double z,
            net.minecraft.world.level.Level level) {
        if (y >= WORLD_SEA_LEVEL - 6 && y <= WORLD_SEA_LEVEL + 1) {
            final net.minecraft.world.phys.Vec3 vanilla = VanillaRiverFlow.flowAt(level, x, y, z);
            if (vanilla != null) return vanilla;
        }

        net.minecraft.world.level.chunk.ChunkGenerator generator = getGlobalGenerator();
        net.minecraft.world.level.levelgen.RandomState randomState = getGlobalRandomState();
        net.minecraft.world.level.LevelHeightAccessor accessor = level != null ? level : dummyAccessor;
        boolean useCacheOnly = (generator == null || randomState == null);

        if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            generator = serverLevel.getChunkSource().getGenerator();
            randomState = serverLevel.getChunkSource().randomState();
            accessor = level;
            useCacheOnly = true;
        } else if (level != null && level.isClientSide()) {
            useCacheOnly = true;
        }

        double cx = x + 0.5;
        double cz = z + 0.5;

        if (isInLake(cx, cz)) {
            return stillWaterFlow(cx, y, cz, level, true);
        }

        net.minecraft.world.phys.Vec3 mountainFlow = ravineFlow(cx, y, cz);

        boolean pastLowlandMouth = false;
        if (mountainFlow == null) {
            WatershedContext mountainCtx = evaluateWatershedContext(cx, cz, generator, accessor, randomState,
                    useCacheOnly);

            final double outside = mountainCtx.bestPath == null ? 0.0 : mountainCtx.distance - mountainCtx.width * 1.5;
            if (mountainCtx.bestPath != null && outside < WATER_EDGE_REACH && (outside <= 0.0 || !inSea(level, cx, cz))) {
                WatershedPath.RiverNodeData data = mountainCtx.bestPath.getClosestNodeData(cx, cz);

                int top = Math.max(data.y + 20, WORLD_SEA_LEVEL);
                if (data.y <= WORLD_SEA_LEVEL + 1) {
                    final int lip = rimLevel(mountainCtx.bestPath, data.nodeIndex, WORLD_SEA_LEVEL);
                    if (lip != Integer.MIN_VALUE) top = Math.max(top, lip + 1);
                }
                if (y >= data.y - 20 && y <= top) {
                    mountainFlow = aroundIsle(mountainCtx.bestPath, data, cx, cz, waterfallCurrent(mountainCtx.bestPath, data, cx, y, cz,
                            data.flowDir.scale(mountainPace(data, cx, y, cz))));
                    if (outside > 0.0) mountainFlow = mountainFlow.scale(1.0 - smooth01(outside / WATER_EDGE_REACH));
                    pastLowlandMouth = mountainCtx.bestPath.hitMainRiver && data.beyondEnd && data.nodeIndex == 0
                            && (cx - data.x) * data.flowDir.x + (cz - data.z) * data.flowDir.z > 0.0;
                }
            }
        }

        if (mountainFlow != null && level != null) mountainFlow = mountainFlow.scale(SeasonsCompat.thawPace(level, cx, y, cz));
        if (mountainFlow != null) {
            if (y <= WORLD_SEA_LEVEL + 1 || com.AdamNew.dynamicwaters.river.RiverGraphEdge.anyRaised()) {
                final com.AdamNew.dynamicwaters.river.RiverContext parent = com.AdamNew.dynamicwaters.MainRivers
                        .findNearest(x, z, getGlobalGenerator(), getDummyAccessor(), getGlobalRandomState());
                if (parent != null && y <= edgeWaterNear(parent.edge(), x, z, WORLD_SEA_LEVEL, y, Integer.MAX_VALUE / 2, 2) + 2) {
                    final double into = flowWaterRadius(parent.edge(), x, z) - Math.sqrt(parent.distSq());
                    if (into > 0.0) {
                        final net.minecraft.world.phys.Vec3 lowland = aroundRiverSplit(x, z, lowlandFlow(x, y, z, level));
                        if (into >= MOUTH_FLOW_BLEND) return lowland;
                        if (lowland.lengthSqr() < 1.0E-6) return mountainFlow;
                        final double t = into / MOUTH_FLOW_BLEND;
                        return turnTowards(mountainFlow, lowland, t * t * (3.0 - 2.0 * t));
                    }
                    if (pastLowlandMouth) return intoLowland(parent.edge(), x, z, mountainFlow);
                }
            }
            return mountainFlow;
        }
        return aroundRiverSplit(x, z, lowlandFlow(x, y, z, level));
    }

    private static final double MOUTH_FLOW_LEAD = 12.0;

    private static net.minecraft.world.phys.Vec3 intoLowland(com.AdamNew.dynamicwaters.river.RiverGraphEdge edge,
            double x, double z, net.minecraft.world.phys.Vec3 fallback) {
        final double[] on = new double[2];
        edge.fractal().nearestPoint(x, z, on);
        final net.minecraft.world.phys.Vec3 down = edge.fractal().calculateContinuousFlow(on[0], on[1]);
        final double dx = on[0] + down.x * MOUTH_FLOW_LEAD - x, dz = on[1] + down.z * MOUTH_FLOW_LEAD - z;
        final double len = Math.hypot(dx, dz);
        return len < 1.0E-6 ? fallback : new net.minecraft.world.phys.Vec3(dx / len, 0.0, dz / len);
    }

    private static final double MOUTH_FLOW_BLEND = 6.0;

    private static net.minecraft.world.phys.Vec3 turnTowards(net.minecraft.world.phys.Vec3 from,
            net.minecraft.world.phys.Vec3 to, double t) {
        if (from.lengthSqr() < 1.0E-6) return to;
        final double a = Math.atan2(from.z, from.x);
        double diff = Math.atan2(to.z, to.x) - a;
        while (diff < -Math.PI) diff += Math.PI * 2.0;
        while (diff >= Math.PI) diff -= Math.PI * 2.0;
        final double c = a + diff * t;
        return new net.minecraft.world.phys.Vec3(Math.cos(c), 0.0, Math.sin(c));
    }

    private static final int FLOW_UNDER = 5, FLOW_OVER = 2;

    private static net.minecraft.world.phys.Vec3 lowlandFlow(double x, int y, double z,
            net.minecraft.world.level.Level level) {
        final net.minecraft.world.level.Level seen = level != null ? level : drawnLevel.get();
        if (seen != null && isOceanAt(seen, new net.minecraft.core.BlockPos(Mth.floor(x), y, Mth.floor(z)))) {
            return stillWaterFlow(x, y, z, level, false);
        }

        com.AdamNew.dynamicwaters.river.RiverContext ctx = com.AdamNew.dynamicwaters.MainRivers.findNearest(x, z,
                HydrologyManager.getGlobalGenerator(), HydrologyManager.getDummyAccessor(),
                HydrologyManager.getGlobalRandomState());

        final int riverTop = ctx != null ? edgeWaterNear(ctx.edge(), x, z, WORLD_SEA_LEVEL, y, FLOW_UNDER, FLOW_OVER) + 1
                : WORLD_SEA_LEVEL;
        if ((y < riverTop - 6 || y > riverTop + 1)) {
            return net.minecraft.world.phys.Vec3.ZERO;
        }

        if (level != null
                && isOceanBiome(level.getBiome(new net.minecraft.core.BlockPos(net.minecraft.util.Mth.floor(x),
                        net.minecraft.util.Mth.floor(y), net.minecraft.util.Mth.floor(z))))) {
            return stillWaterFlow(x, y, z, level, false);
        }

        com.AdamNew.dynamicwaters.river.RiverGraphEdge edge = ctx != null ? ctx.edge() : null;
        double edgeDistSq = ctx != null ? ctx.distSq() : 0.0;
        if (edge != null && stillDelta(edge)) {
            edge = null;
            double deepest = 0.0;
            final double[] on = new double[2];
            for (com.AdamNew.dynamicwaters.river.RiverGraphEdge path : com.AdamNew.dynamicwaters.MainRivers.riversAt(x, z)) {
                if (stillDelta(path) || path.fractal().boxDistanceSq(x, z) >= (path.width * 2.0 + 4.0) * (path.width * 2.0 + 4.0)) {
                    continue;
                }
                final double dSq = path.fractal().nearestPoint(x, z, on);
                final double in = flowWaterRadius(path, x, z) + 1.0 - Math.sqrt(dSq);
                if (in > deepest) {
                    deepest = in;
                    edge = path;
                    edgeDistSq = dSq;
                }
            }

            if (edge == null) return stillWaterFlow(x, y, z, level, false);
        }

        if (edge != null) {
            double rawDistance = Math.sqrt(edgeDistSq);
            double jitter = getRiverJitter(x, z);
            jitter *= (Math.sqrt(edge.widthSq(x, z)) / 10.0);

            double distance = Math.max(0, rawDistance + jitter);

            final double waterRadius = flowWaterRadius(edge, x, z);

            final double outside = distance - (waterRadius + 1.0);
            if (outside < WATER_EDGE_REACH) {
                int rx = (int) Math.floor(x / REGION_SIZE);
                int rz = (int) Math.floor(z / REGION_SIZE);

                double sinSum = 0;
                double cosSum = 0;
                double totalWeight = 0;

                double minRatioFlow = Double.MAX_VALUE;
                java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> regionPaths = com.AdamNew.dynamicwaters.MainRivers
                        .riversAt(x, z);
                for (com.AdamNew.dynamicwaters.river.RiverGraphEdge path : regionPaths) {
                    if (stillDelta(path)) continue;
                    if (path.fractal().boxDistanceSq(x, z) >= (path.width * 2.0) * (path.width * 2.0))
                        continue;
                    double dSq = path.fractal().intersectDistance(x, z);
                    if (dSq >= (path.width * 2.0) * (path.width * 2.0))
                        continue;
                    double ratio = Math.sqrt(dSq) / path.width;
                    if (ratio < minRatioFlow)
                        minRatioFlow = ratio;
                }
                double ratioThreshold = minRatioFlow * 1.3;

                for (com.AdamNew.dynamicwaters.river.RiverGraphEdge path : regionPaths) {
                    if (stillDelta(path)) continue;
                    if (path.fractal().boxDistanceSq(x, z) >= (path.width * 2.0) * (path.width * 2.0))
                        continue;

                    double dSq = path.fractal().intersectDistance(x, z);
                    if (dSq >= (path.width * 2.0) * (path.width * 2.0))
                        continue;

                    double d = Math.sqrt(dSq);
                    double ratio = d / path.width;

                    if (ratio > ratioThreshold)
                        continue;

                    double normDist = Math.min(1.0, d / path.width);
                    double wDist = 1.0 - normDist;
                    double w = wDist * wDist;

                    double drainX = path.fractal().segments[path.fractal().segments.length - 2];
                    double drainZ = path.fractal().segments[path.fractal().segments.length - 1];
                    double srcX = path.fractal().segments[0];
                    double srcZ = path.fractal().segments[1];
                    double totalLenSq = (drainX - srcX) * (drainX - srcX) + (drainZ - srcZ) * (drainZ - srcZ);
                    double toDrainSq = (drainX - x) * (drainX - x) + (drainZ - z) * (drainZ - z);
                    double drainProximity = (totalLenSq > 0) ? Math.sqrt(toDrainSq / totalLenSq) : 1.0;
                    double drainFade = Math.min(1.0, drainProximity / 0.4);
                    w *= drainFade;

                    if (w > 0) {
                        net.minecraft.world.phys.Vec3 flowVec = path.fractal().calculateContinuousFlow(x, z);
                        double angle = Math.atan2(flowVec.z, flowVec.x);
                        cosSum += Math.cos(angle) * w;
                        sinSum += Math.sin(angle) * w;
                        totalWeight += w;
                    }
                }

                net.minecraft.world.phys.Vec3 finalFlow = null;
                if (totalWeight > 0) {
                    double blendedAngle = Math.atan2(sinSum, cosSum);
                    finalFlow = new net.minecraft.world.phys.Vec3(Math.cos(blendedAngle), 0, Math.sin(blendedAngle));
                } else {
                    finalFlow = edge.fractal().calculateContinuousFlow(x, z);
                }

                double share = lowlandPace(edge, x, y, z, waterRadius)
                        * (outside > 0.0 ? 1.0 - smooth01(outside / WATER_EDGE_REACH) : 1.0);

                if (RIVER_BED_NOISE != null && !edge.delta()) {
                    final double slack = com.AdamNew.dynamicwaters.shore.RiverBeach.raggedCurrent(x, z, outside + 1.0,
                            waterRadius);
                    if (slack <= 0.0) return net.minecraft.world.phys.Vec3.ZERO;
                    share *= slack;
                }
                return share != 1.0 ? finalFlow.scale(share) : finalFlow;
            }
        }

        return stillWaterFlow(x, y, z, level, false);
    }

    public static net.minecraft.world.phys.Vec3 findNearestRiverNode(double px, double pz) {
        int rx = (int) Math.floor(px / REGION_SIZE);
        int rz = (int) Math.floor(pz / REGION_SIZE);

        double minDist = Double.MAX_VALUE;
        double bestX = px;
        double bestZ = pz;

        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> regionPaths = java.util.Collections
                        .emptyList();
                for (com.AdamNew.dynamicwaters.river.RiverGraphEdge fractal : regionPaths) {
                    for (int i = 0; i < fractal.fractal().segments.length - 2; i += 2) {
                        double sx = fractal.fractal().segments[i];
                        double sz = fractal.fractal().segments[i + 1];
                        double ex = fractal.fractal().segments[i + 2];
                        double ez = fractal.fractal().segments[i + 3];

                        double segmentDx = ex - sx;
                        double segmentDz = ez - sz;
                        double len2 = segmentDx * segmentDx + segmentDz * segmentDz;

                        double t = 0;
                        if (len2 != 0) {
                            t = Math.max(0, Math.min(1, ((px - sx) * segmentDx + (pz - sz) * segmentDz) / len2));
                        }
                        double closestX = sx + t * segmentDx;
                        double closestZ = sz + t * segmentDz;

                        double d = (px - closestX) * (px - closestX) + (pz - closestZ) * (pz - closestZ);
                        if (d < minDist) {
                            minDist = d;
                            bestX = closestX;
                            bestZ = closestZ;
                        }
                    }
                }
            }
        }

        return new net.minecraft.world.phys.Vec3((int) bestX, 0, (int) bestZ);
    }

    public static boolean isNearMountainWater(int x, int z, int radius) {
        return isNearWatershed(x, z, radius);
    }

    private static boolean isNearWatershed(int x, int z, int radius) {
        final int reach = radius + WATERSHED_REGION_SIZE;
        final int r0x = Math.floorDiv(x - reach, WATERSHED_REGION_SIZE);
        final int r1x = Math.floorDiv(x + reach, WATERSHED_REGION_SIZE);
        final int r0z = Math.floorDiv(z - reach, WATERSHED_REGION_SIZE);
        final int r1z = Math.floorDiv(z + reach, WATERSHED_REGION_SIZE);
        for (int rz = r0z; rz <= r1z; rz++) {
            for (int rx = r0x; rx <= r1x; rx++) {
                WatershedRegionData data = WATERSHED_REGION_CACHE.get(regionCacheKey(rx, rz));
                if (data == null) continue;
                for (WatershedPath p : data.allPaths) {
                    if (x >= p.influenceMinX() - radius && x <= p.influenceMaxX() + radius
                            && z >= p.influenceMinZ() - radius && z <= p.influenceMaxZ() + radius) {
                        return true;
                    }
                }
                for (WatershedLake lake : data.lakes) {
                    if (x >= lake.minX - radius && x <= lake.maxX + radius
                            && z >= lake.minZ - radius && z <= lake.maxZ + radius) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
