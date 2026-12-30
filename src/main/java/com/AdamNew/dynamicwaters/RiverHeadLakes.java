package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.river.RiverGraphEdge;
import com.AdamNew.dynamicwaters.terrain.CoarseHeightField;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class RiverHeadLakes {
    static final double DRY = 0.45;

    static final double OUT_SHARE = 0.35;

    static final double BEHIND = 10.0;
    static final double WET_IN = 4.0;
    static final double ALONG = 1.2;
    static final double ACROSS = 0.85;
    static final double WOBBLE = 0.1;

    static final double WOBBLE_MOST = 1.0 + 1.9 * WOBBLE;

    static final double BASE_PER_RIVER = 3.6;
    static final double BASE_MORE = 16.0;
    static final double BASE_LEAST = 34.0;
    static final double BASE_MOST = 66.0;
    static final double BIG_CHANCE = 0.2;
    static final double BIG = 1.3;
    static final double LEAST = 12.0;
    static final double MOST = 86.0;

    static final int DEPTH = 3;
    static final double DEPTH_PER = 10.0;
    static final int MAX_RISE = 12;
    static final int MAX_UNDER = 4;

    static final double BANK = MAX_RISE + 1.0;

    static final double SHORE = 2.0;
    static final double SHORE_MOST = SHORE * 2.6;

    static final double BANK_OUT = SHORE_MOST + BANK;
    public static final double TREE_OFF = 5.0;

    static final double DRESS_OUT = BANK_OUT + 4.0;
    static final double MOUNTAIN_CLEAR = 6.0;

    static final int BANK_LEVEL = (int) (BANK_OUT - SHORE_MOST - MOUNTAIN_CLEAR) - 2;
    static final double GAP = 6.0;

    static final double STEP_KEEP = 16.0;

    static final double STEP_NEAR = 12.0;

    static final double FED_CHANCE = 0.35;
    static final double FEED_IN = 6.0;
    static final double FEED_NEAR = 24.0;

    static final double FUNNEL_MOUTH = 0.45;
    static final double FUNNEL_LENGTH = 1.1;
    static final double FUNNEL_LEAST = 16.0;
    static final double FUNNEL_MOST = 56.0;
    static final double FUNNEL_BACK = 0.3;
    static final double FUNNEL_POWER = 1.8;

    static final double FUNNEL_WOBBLE = 0.15;

    static final double FUNNEL_DEPTH = 0.6;

    static final double FUNNEL_EVERY = 2.0;
    static final double FUNNEL_LEAST_WIDER = 3.0;
    static final double FILLET = 8.0;

    static final double ASK_EVERY = 6.0;
    static final double ASK_INSIDE = 12.0;

    static final double COURSE = 400.0;
    static final double STEP = 1.5;

    static final double SEARCH = 420.0;

    private static final double STILL_BAY = 0.4, STILL_RUN = 10.0, STILL_BESIDE = 2.0;

    private static final int STILL_UNDER = 4;

    private static final double[] NO_BAY = new double[0];

    public static final class HeadLake {
        final double cx, cz, dirX, dirZ, radius, phase;
        final int depth;
        final double[] bayX, bayZ, bayR, bayDepth, bayAt;

        final double reach;

        final double bayEnd;

        HeadLake(double cx, double cz, double dirX, double dirZ, double radius, double phase, int depth) {
            this(cx, cz, dirX, dirZ, radius, phase, depth, NO_BAY, NO_BAY, NO_BAY, NO_BAY, NO_BAY);
        }

        HeadLake(double cx, double cz, double dirX, double dirZ, double radius, double phase, int depth, double[] bayX,
                double[] bayZ, double[] bayR, double[] bayDepth, double[] bayAt) {
            this.cx = cx;
            this.cz = cz;
            this.dirX = dirX;
            this.dirZ = dirZ;
            this.radius = radius;
            this.phase = phase;
            this.depth = depth;
            this.bayX = bayX;
            this.bayZ = bayZ;
            this.bayR = bayR;
            this.bayDepth = bayDepth;
            this.bayAt = bayAt;
            double most = ALONG * radius * WOBBLE_MOST;
            for (int i = 0; i < bayX.length; i++) most = Math.max(most, Math.hypot(bayX[i] - cx, bayZ[i] - cz) + bayR[i]);
            this.reach = most + DRESS_OUT + FILLET;
            double end = 0.0;
            for (int i = 0; i < bayX.length; i++) end = Math.max(end, lakeOutside(bayX[i], bayZ[i]));
            this.bayEnd = end;
        }

        public static HeadLake read(net.minecraft.network.FriendlyByteBuf buffer) {
            final double[] d = new double[6];
            for (int i = 0; i < d.length; i++) d[i] = buffer.readDouble();
            final int depth = buffer.readInt();
            final int n = buffer.readInt();
            final double[][] bay = new double[5][n];
            for (double[] of : bay) {
                for (int i = 0; i < n; i++) of[i] = buffer.readDouble();
            }
            return new HeadLake(d[0], d[1], d[2], d[3], d[4], d[5], depth, bay[0], bay[1], bay[2], bay[3], bay[4]);
        }

        public void write(net.minecraft.network.FriendlyByteBuf buffer) {
            for (double d : new double[] { cx, cz, dirX, dirZ, radius, phase }) buffer.writeDouble(d);
            buffer.writeInt(depth);
            buffer.writeInt(bayX.length);
            for (double[] of : new double[][] { bayX, bayZ, bayR, bayDepth, bayAt }) {
                for (double d : of) buffer.writeDouble(d);
            }
        }

        public double middleX() {
            return cx;
        }

        public double middleZ() {
            return cz;
        }

        public double reach() {
            return reach;
        }

        double current(double x, double z) {
            final double out = lakeOutside(x, z);
            if (out <= 0.0) return 0.0;
            final boolean inBay = bayEnd > STILL_RUN && outside(x, z) < STILL_BESIDE;
            if (!inBay && out >= STILL_RUN) return 1.0;
            final double end = inBay ? bayEnd : STILL_RUN;
            final double t = Mth.clamp((out / end - STILL_BAY) / (1.0 - STILL_BAY), 0.0, 1.0);
            return t * t * (3.0 - 2.0 * t);
        }

        double lakeOutside(double x, double z) {
            final double dx = x - cx, dz = z - cz;
            final double u = dx * dirX + dz * dirZ, v = -dx * dirZ + dz * dirX;
            return Math.hypot(u, v) - shoreDistance(this, Math.atan2(v, u));
        }

        double outside(double x, double z) {
            final double lake = lakeOutside(x, z);
            if (bayX.length == 0) return lake;
            double bay = Double.MAX_VALUE;
            for (int i = 0; i < bayX.length; i++) bay = Math.min(bay, Math.hypot(x - bayX[i], z - bayZ[i]) - bayR[i]);
            return smoothMin(lake, bay, FILLET);
        }
    }

    private record Course(double[] x, double[] z, double[] arc, double[] water, int n, double fullRadius) {
    }

    private record Site(Course course, double mouthAt) {
        boolean fed() {
            return !Double.isNaN(mouthAt);
        }
    }

    private static final HeadLake NONE = new HeadLake(0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0);
    private static final Map<RiverGraphEdge, HeadLake> LAKES = Collections.synchronizedMap(new WeakHashMap<>());

    private static final Map<Head, HeadLake> SENT_HERE = new ConcurrentHashMap<>();

    private static final Map<UUID, Set<Object>> LOOKED = new ConcurrentHashMap<>();

    private record Head(double x, double z) {
    }

    private record Square(int x, int z, int clears) {
    }

    private static final Map<RiverGraphEdge, HeadLake> BASES = Collections.synchronizedMap(new WeakHashMap<>());

    private static final Map<RiverGraphEdge, HeadLake> DRY_BASES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final boolean LAB = Boolean.getBoolean("dynamicwaters.labHeadLakes");

    private RiverHeadLakes() {
    }

    static void carve(HydrologyManager.RiverCarving result, java.util.List<RiverGraphEdge> edges, double x, double z,
            int originalY, int seaLevel, ChunkGenerator generator, RandomState randomState) {
        double best = Double.MAX_VALUE, deep = 0.0;
        boolean inLake = false;
        HeadLake at = null;
        int atRaise = 0;
        RiverGraphEdge last = null;
        for (RiverGraphEdge edge : edges) {
            final RiverGraphEdge head = edge.headEdge();
            if (head == null || head == last || head.delta()) continue;
            last = head;
            final double hx = x - head.source().x(), hz = z - head.source().y();
            if (hx * hx + hz * hz > SEARCH * SEARCH) continue;
            final HeadLake l = lakeOf(head, seaLevel + head.headRaise(), generator, randomState);
            if (l == NONE) continue;
            final double dx = x - l.cx, dz = z - l.cz;
            if (dx * dx + dz * dz > l.reach * l.reach) continue;
            final double u = dx * l.dirX + dz * l.dirZ, v = -dx * l.dirZ + dz * l.dirX;
            final double d = Math.hypot(u, v);
            final double shore = shoreDistance(l, Math.atan2(v, u));
            final double lake = d - shore;
            double out = lake;
            double depth = lake < 0.0 ? l.depth * (1.0 - (d / shore) * (d / shore)) : 0.0;
            if (l.bayX.length > 0) {
                double bay = Double.MAX_VALUE, bayDepth = 0.0;
                for (int i = 0; i < l.bayX.length; i++) {
                    final double to = Math.hypot(x - l.bayX[i], z - l.bayZ[i]);
                    if (to - l.bayR[i] < bay) {
                        bay = to - l.bayR[i];
                        final double s = to / l.bayR[i];
                        bayDepth = l.bayDepth[i] * (1.0 - s * s);
                    }
                }
                out = smoothMin(lake, bay, FILLET);
                if (bay < 0.0) depth = Math.max(depth, bayDepth);
            }
            if (out < best) {
                best = out;
                deep = depth;
                inLake = lake < 0.0;
                at = l;
                atRaise = head.headRaise();
            }
        }
        if (at == null || best >= DRESS_OUT) return;

        final int water = seaLevel - 1 + atRaise;
        final boolean beaches = Config.RIVER_BEACHES.get();

        final boolean nearer = best < result.waterEdge;
        result.rock(best, water, 0.0);
        if (best < 0.0) {
            final int bed = water - Math.max(1, (int) Math.round(deep));
            result.modifies = true;
            result.targetY = Math.min(result.targetY, Math.min(originalY, bed));
            result.waterLevel = water;
            result.skinLevel = Math.max(result.skinLevel, water);
            result.cavernRoofY = Math.max(result.cavernRoofY, HydrologyManager.skyY());
            result.sealFloorY = Math.min(result.sealFloorY, bed - 3);

            if (!inLake && result.isMainRiverWater) return;
            result.oxbow = true;
            result.headLake = true;
            result.waterEdge = Math.min(result.waterEdge, best);

            result.isMainRiverWater = false;
            result.beach = !beaches ? 0
                    : -best < HydrologyManager.beachBedIn() ? HydrologyManager.BEACH_BED : HydrologyManager.BEACH_DEEP;
            result.pointBar = false;
            result.gravelBar = false;
            result.fordRock = Integer.MIN_VALUE;
            return;
        }

        final double shore = beaches ? SHORE * HydrologyManager.beachWidth(x, z) : 0.0;
        final int bank = best < shore ? water : water + 1 + (int) Math.floor(best - shore);
        if (nearer && beaches && originalY >= water) {
            final byte zone = best < shore
                    ? best < HydrologyManager.beachEdgeOut() ? HydrologyManager.BEACH_EDGE : HydrologyManager.BEACH_SHORE
                    : best < shore + HydrologyManager.beachRim()
                            && Math.min(bank, originalY) <= water + HydrologyManager.beachRimRise() ? HydrologyManager.BEACH_TOP
                    : 0;
            if (zone != 0) {
                result.beach = zone;
                result.headLake = true;
                result.pointBar = false;
                result.gravelBar = false;
            }
        }
        if (nearer) result.waterEdge = best;
        if (best >= BANK_OUT || bank >= originalY || bank >= result.targetY) return;
        result.modifies = true;
        result.targetY = bank;

        if (!result.isMainRiverWater) {
            result.waterLevel = water;
            if (result.raisedWater != Integer.MIN_VALUE) result.raisedWater = water;
            result.raisedBankOut = Double.MAX_VALUE;
        }
        result.skinLevel = Math.max(result.skinLevel, water);
        result.cavernRoofY = Math.max(result.cavernRoofY, HydrologyManager.skyY());
        if (bank < originalY - 1) result.dressCut = true;
    }

    public static double outsideAt(double x, double z, int seaLevel, ChunkGenerator generator, RandomState randomState) {
        if (!HydrologyManager.headLakes()) return Double.MAX_VALUE;
        double best = Double.MAX_VALUE;
        RiverGraphEdge last = null;
        for (RiverGraphEdge edge : MainRivers.riversAt(x, z)) {
            final RiverGraphEdge head = edge.headEdge();
            if (head == null || head == last || head.delta()) continue;
            last = head;
            final double hx = x - head.source().x(), hz = z - head.source().y();
            if (hx * hx + hz * hz > SEARCH * SEARCH) continue;
            final HeadLake l = generator == null || randomState == null ? LAKES.get(head)
                    : lakeOf(head, seaLevel + head.headRaise(), generator, randomState);
            if (l == null || l == NONE) continue;
            final double dx = x - l.cx, dz = z - l.cz;
            if (dx * dx + dz * dz > l.reach * l.reach) continue;
            best = Math.min(best, l.outside(x, z));
        }
        return best;
    }

    static final double RIM_FLAT = 2.0;

    static int rimHold(double x, double z, int seaLevel, ChunkGenerator generator, RandomState randomState) {
        if (!HydrologyManager.headLakes()) return Integer.MIN_VALUE;
        int hold = Integer.MIN_VALUE;
        RiverGraphEdge last = null;
        for (RiverGraphEdge edge : MainRivers.riversAt(x, z)) {
            final RiverGraphEdge head = edge.headEdge();
            if (head == null || head == last || head.delta() || head.headRaise() <= 0) continue;
            last = head;
            final double hx = x - head.source().x(), hz = z - head.source().y();
            if (hx * hx + hz * hz > SEARCH * SEARCH) continue;
            final HeadLake l = generator == null || randomState == null ? LAKES.get(head)
                    : lakeOf(head, seaLevel + head.headRaise(), generator, randomState);
            if (l == null || l == NONE) continue;
            final double dx = x - l.cx, dz = z - l.cz;
            if (dx * dx + dz * dz > l.reach * l.reach) continue;
            final int water = seaLevel - 1 + head.headRaise();
            hold = Math.max(hold, water + 1 - (int) Math.floor(Math.max(0.0, l.outside(x, z) - RIM_FLAT)));
        }
        return hold;
    }

    static final double PROTECT_OUT = 4.0;

    public static int protectedWater(double x, double z, int seaLevel) {
        if (!HydrologyManager.headLakes()) return Integer.MIN_VALUE;
        int water = Integer.MIN_VALUE;
        RiverGraphEdge last = null;
        for (RiverGraphEdge edge : MainRivers.riversAt(x, z)) {
            final RiverGraphEdge head = edge.headEdge();
            if (head == null || head == last || head.delta()) continue;
            last = head;
            final double hx = x - head.source().x(), hz = z - head.source().y();
            if (hx * hx + hz * hz > SEARCH * SEARCH) continue;
            final HeadLake l = LAKES.get(head);
            if (l == null || l == NONE) continue;
            final double dx = x - l.cx, dz = z - l.cz;
            if (dx * dx + dz * dz > l.reach * l.reach || l.outside(x, z) >= PROTECT_OUT) continue;
            water = Math.max(water, seaLevel - 1 + head.headRaise());
        }
        return water;
    }

    static double current(double x, int y, double z) {
        double share = 1.0;
        RiverGraphEdge last = null;
        for (RiverGraphEdge edge : MainRivers.riversAt(x, z)) {
            final RiverGraphEdge head = edge.headEdge();
            if (head == null || head == last || head.delta()) continue;
            last = head;
            final double hx = x - head.source().x(), hz = z - head.source().y();
            if (hx * hx + hz * hz > SEARCH * SEARCH) continue;
            HeadLake l = LAKES.get(head);
            if (l == null && !SENT_HERE.isEmpty()) l = SENT_HERE.get(new Head(head.source().x(), head.source().y()));
            if (l == null || l == NONE) continue;
            final int water = HydrologyManager.getSeaLevel() - 1 + head.headRaise();
            if (y > water + 1 || y < water - l.depth - STILL_UNDER) continue;
            final double dx = x - l.cx, dz = z - l.cz;
            if (dx * dx + dz * dz > l.reach * l.reach) continue;
            share = Math.min(share, l.current(x, z));
        }
        return share;
    }

    static boolean inWater(double x, int y, double z, int seaLevel, ChunkGenerator generator, RandomState randomState) {
        if (generator == null || randomState == null) return false;
        return water(x, y, z, seaLevel, generator, randomState, 1, 1) == HydrologyManager.RIVER_WATER;
    }

    static int knownWater(double x, int y, double z, int seaLevel, int under, int over) {
        return water(x, y, z, seaLevel, null, null, under, over);
    }

    private static int water(double x, int y, double z, int seaLevel, ChunkGenerator generator, RandomState randomState,
            int under, int over) {
        if (!HydrologyManager.headLakes()) return HydrologyManager.NOT_RIVER_WATER;
        int answer = HydrologyManager.NOT_RIVER_WATER;
        RiverGraphEdge last = null;
        for (RiverGraphEdge edge : MainRivers.riversAt(x, z)) {
            final RiverGraphEdge head = edge.headEdge();
            if (head == null || head == last || head.delta()) continue;
            last = head;
            final int level = seaLevel - 1 + head.headRaise();
            if (level - y > under || y - level > over) continue;
            final double hx = x - head.source().x(), hz = z - head.source().y();
            if (hx * hx + hz * hz > SEARCH * SEARCH) continue;
            final HeadLake l = generator != null ? lakeOf(head, seaLevel + head.headRaise(), generator, randomState)
                    : LAKES.get(head);
            if (l == null) {
                planLater(head, seaLevel);
                answer = HydrologyManager.RIVER_WATER_UNKNOWN;
                continue;
            }
            if (l == NONE) continue;
            final double dx = x - l.cx, dz = z - l.cz;
            if (dx * dx + dz * dz <= l.reach * l.reach && l.outside(x, z) < 0.0) return HydrologyManager.RIVER_WATER;
        }
        return answer;
    }

    public static void watched(net.minecraft.server.level.ServerPlayer player, net.minecraft.server.level.ServerLevel level,
            int chunkX, int chunkZ) {
        if (!HydrologyManager.headLakes() || !HydrologyManager.riversIn(level) || level.getServer() == null) return;
        final UUID id = player.getUUID();
        final Set<Object> looked = LOOKED.computeIfAbsent(id, k -> ConcurrentHashMap.newKeySet());
        final Square square = new Square(chunkX >> 3, chunkZ >> 3, MainRivers.clears());
        if (!looked.add(square)) return;
        final boolean own = com.AdamNew.dynamicwaters.platform.Platform.isOwnPlayer(player);
        final ChunkGenerator generator = level.getChunkSource().getGenerator();
        final RandomState randomState = level.getChunkSource().randomState();
        final boolean queued = com.AdamNew.dynamicwaters.async.MountainRiverScheduler.run(() -> {
            final double x = (square.x() << 7) + 64.0, z = (square.z() << 7) + 64.0;
            MainRivers.findNearest(x, z, generator, level, randomState);
            RiverGraphEdge last = null;
            for (RiverGraphEdge edge : MainRivers.riversAt(x, z)) {
                final RiverGraphEdge head = edge.headEdge();
                if (head == null || head == last || head.delta()) continue;
                last = head;
                if (Math.hypot(x - head.source().x(), z - head.source().y()) > SEARCH) continue;
                final boolean known = LAKES.containsKey(head);
                final int water = HydrologyManager.getSeaLevel() + head.headRaise();
                final HeadLake l = lakeOf(head, water, generator, randomState);
                if (l == NONE || own && known) continue;
                if (!own && !looked.add(new Head(head.source().x(), head.source().y()))) continue;
                final var packet = new com.AdamNew.dynamicwaters.network.SyncHeadLakePacket(head.source().x(),
                        head.source().y(), water - 1, l);
                level.getServer().execute(() -> {
                    final net.minecraft.server.level.ServerPlayer there = level.getServer().getPlayerList().getPlayer(id);
                    if (there != null) com.AdamNew.dynamicwaters.platform.Platform.sendToPlayer(there, packet);
                });
            }
        });
        if (!queued) looked.remove(square);
    }

    private static final Set<RiverGraphEdge> PLANNING = ConcurrentHashMap.newKeySet();

    private static void planLater(RiverGraphEdge head, int seaLevel) {
        final ChunkGenerator generator = HydrologyManager.getGlobalGenerator();
        final RandomState randomState = HydrologyManager.getGlobalRandomState();
        if (generator == null || randomState == null || !PLANNING.add(head)) return;
        final boolean queued = com.AdamNew.dynamicwaters.async.MountainRiverScheduler.run(() -> {
            try {
                lakeOf(head, seaLevel + head.headRaise(), generator, randomState);
            } finally {
                PLANNING.remove(head);
            }
        });
        if (!queued) PLANNING.remove(head);
    }

    static void forget(UUID player) {
        LOOKED.remove(player);
    }

    public static void received(double headX, double headZ, HeadLake lake) {
        SENT_HERE.put(new Head(headX, headZ), lake);
    }

    public static void clearReceived() {
        SENT_HERE.clear();
    }

    public static boolean dressed(double x, double z, int seaLevel, ChunkGenerator generator, RandomState randomState) {
        return outsideAt(x, z, seaLevel, generator, randomState) < DRESS_OUT;
    }

    static boolean reachesChunk(int startX, int startZ, int seaLevel, ChunkGenerator generator, RandomState randomState) {
        if (!HydrologyManager.headLakes() || generator == null || randomState == null) return false;
        final double cx = startX + 7.5, cz = startZ + 7.5;

        final double corner = 11.4;
        RiverGraphEdge last = null;
        for (RiverGraphEdge edge : MainRivers.riversAt(cx, cz)) {
            final RiverGraphEdge head = edge.headEdge();
            if (head == null || head == last || head.delta()) continue;
            last = head;
            if (Math.hypot(cx - head.source().x(), cz - head.source().y()) > SEARCH + corner) continue;
            final HeadLake l = lakeOf(head, seaLevel + head.headRaise(), generator, randomState);
            if (l != NONE && Math.hypot(cx - l.cx, cz - l.cz) < l.reach + corner) return true;
        }
        return false;
    }

    private static double shoreDistance(HeadLake l, double theta) {
        final double w = 1.0 + WOBBLE * Math.sin(3.0 * theta + l.phase) + 0.5 * WOBBLE * Math.sin(5.0 * theta - l.phase)
                + 0.4 * WOBBLE * Math.sin(2.0 * theta + 2.0 * l.phase);
        final double a = ALONG * l.radius, b = ACROSS * l.radius;
        final double c = Math.cos(theta) / a, s = Math.sin(theta) / b;
        return w / Math.sqrt(c * c + s * s);
    }

    private static double smoothMin(double a, double b, double k) {
        final double h = Math.max(k - Math.abs(a - b), 0.0) / k;
        return Math.min(a, b) - h * h * k * 0.25;
    }

    private static HeadLake lakeOf(RiverGraphEdge head, int seaLevel, ChunkGenerator generator, RandomState randomState) {
        HeadLake known = LAKES.get(head);
        if (known != null) return known;
        final HeadLake planned = plan(head, seaLevel, generator, randomState);
        known = LAKES.putIfAbsent(head, planned);
        return known != null ? known : planned;
    }

    private static HeadLake plan(RiverGraphEdge head, int seaLevel, ChunkGenerator generator, RandomState randomState) {
        final double hx = head.source().x(), hz = head.source().y();
        final long seed = seed(head);
        final double[] mouth = HydrologyManager.headFeedMouth(head, generator, randomState);
        if (mouth != null && draw(seed, 4) >= FED_CHANCE) {
            lab("head {} {} fed", hx, hz, null);
            return NONE;
        }
        final Site site = site(head, mouth);
        if (site == null) {
            lab("head {} {} no water", hx, hz, null);
            return NONE;
        }
        final String kind = site.fed() ? "fed lake" : "lake";
        final double stepAt = firstStepAt(site.course(), head);
        String why = "too small";

        for (double r = baseRadius(site.course(), seed); ; r = Math.max(LEAST, Math.floor(r * 0.9))) {
            final HeadLake l = sized(site, seed, r);
            if (l != null) {
                why = overStep(l, site.course(), stepAt) ? "step" : misfit(l, head, seaLevel, generator, randomState);
                if (why != null) lab("head {} {} " + kind + " radius " + Math.round(r) + ": {}", hx, hz, why);
                if (why == null) {
                    final HeadLake f = funnelled(l, site.course(), stepAt, head, seaLevel, generator, randomState);
                    final double bay = f.bayAt.length == 0 ? 0.0 : f.bayAt[f.bayAt.length - 1] - f.bayAt[0];
                    lab("head {} {} " + kind + " radius " + Math.round(l.radius) + " at " + Math.round(l.cx) + " "
                            + Math.round(l.cz) + " bay " + Math.round(bay), hx, hz, null);
                    return f;
                }
            }
            if (r <= LEAST) break;
        }
        lab("head {} {} none: {}", hx, hz, why);
        return NONE;
    }

    private static boolean clearOf(HeadLake l, RiverGraphEdge other) {
        if (BASES.containsKey(other)) return false;
        HeadLake dry = DRY_BASES.get(other);
        if (dry == null) {
            final Site site = site(other, null);
            dry = site == null ? null : sized(site, seed(other), baseRadius(site.course(), seed(other)));
            if (dry == null) dry = NONE;
            DRY_BASES.put(other, dry);
        }
        if (dry != NONE && Math.hypot(l.cx - dry.cx, l.cz - dry.cz) < ALONG * (l.radius + dry.radius) + GAP) return false;
        if (draw(seed(other), 4) >= FED_CHANCE) return true;
        final double far = 2.0 * HydrologyManager.headFeedReach(other) + ALONG * MOST;
        return Math.hypot(l.cx - other.source().x(), l.cz - other.source().y()) - far >= ALONG * (l.radius + MOST) + GAP;
    }

    private static HeadLake base(RiverGraphEdge head, ChunkGenerator generator, RandomState randomState) {
        HeadLake known = BASES.get(head);
        if (known != null) return known;
        HeadLake planned = NONE;
        final long seed = seed(head);
        final double[] mouth = HydrologyManager.headFeedMouth(head, generator, randomState);
        if (mouth == null || draw(seed, 4) < FED_CHANCE) {
            final Site site = site(head, mouth);
            if (site != null) {
                final HeadLake l = sized(site, seed, baseRadius(site.course(), seed));
                if (l != null) planned = l;
            }
        }
        known = BASES.putIfAbsent(head, planned);
        return known != null ? known : planned;
    }

    private static Site site(RiverGraphEdge head, double[] mouth) {
        final Course c = course(head);
        if (c == null) return null;
        if (mouth == null) return new Site(c, Double.NaN);
        int near = 0;
        double nearest = Double.MAX_VALUE;
        for (int i = 0; i < c.n(); i++) {
            final double d = Math.hypot(c.x()[i] - mouth[0], c.z()[i] - mouth[1]);
            if (d < nearest) {
                nearest = d;
                near = i;
            }
        }
        return new Site(c, c.arc()[near]);
    }

    private static HeadLake funnelled(HeadLake l, Course c, double stepAt, RiverGraphEdge head, int seaLevel,
            ChunkGenerator generator, RandomState randomState) {
        for (double length = Mth.clamp(FUNNEL_LENGTH * l.radius, FUNNEL_LEAST, FUNNEL_MOST);
                length >= 0.4 * FUNNEL_LEAST; length *= 0.5) {
            final HeadLake f = bay(l, c, length);
            if (f == l) return l;
            if (f == null) continue;
            final String why = overStep(f, c, stepAt) ? "step" : bayMisfit(f, head, seaLevel, generator, randomState);
            if (why == null) return f;
            lab("head {} {} bay " + Math.round(length) + ": {}", head.source().x(), head.source().y(), why);
        }
        return l;
    }

    private static HeadLake bay(HeadLake l, Course c, double length) {
        int i = 0;
        double nearest = Double.MAX_VALUE;
        for (int k = 0; k < c.n(); k++) {
            final double d = Math.hypot(c.x()[k] - l.cx, c.z()[k] - l.cz);
            if (d < nearest) {
                nearest = d;
                i = k;
            }
        }
        while (i < c.n() && l.lakeOutside(c.x()[i], c.z()[i]) < 0.0) i++;
        if (i >= c.n()) return null;
        final double exit = c.arc()[i];
        final double mouth = FUNNEL_MOUTH * l.radius;
        if (mouth - waterAt(c, exit) < FUNNEL_LEAST_WIDER) return l;
        final double end = exit + length;
        if (end > c.arc()[c.n() - 1]) return null;
        final double from = Math.max(0.0, exit - FUNNEL_BACK * ALONG * l.radius);
        final int n = (int) Math.ceil((end - from) / FUNNEL_EVERY) + 1;
        final double[] bx = new double[n], bz = new double[n], br = new double[n], bd = new double[n], ba = new double[n];
        for (int k = 0; k < n; k++) {
            final double s = Math.min(end, from + k * FUNNEL_EVERY);
            final double[] p = pointAt(c, s);
            final double water = waterAt(c, s);
            final double t = Mth.clamp((s - exit) / length, 0.0, 1.0);
            final double wider = Math.max(0.0, mouth - water) * Math.pow(1.0 - t, FUNNEL_POWER)
                    * (1.0 + FUNNEL_WOBBLE * Math.sin(0.09 * s + l.phase));
            bx[k] = p[0];
            bz[k] = p[1];
            br[k] = Math.max(1.0, water + wider);
            bd[k] = Mth.lerp(t, FUNNEL_DEPTH * l.depth, 1.0);
            ba[k] = s;
        }
        return new HeadLake(l.cx, l.cz, l.dirX, l.dirZ, l.radius, l.phase, l.depth, bx, bz, br, bd, ba);
    }

    private static String bayMisfit(HeadLake l, RiverGraphEdge head, int seaLevel, ChunkGenerator generator,
            RandomState randomState) {
        final int n = l.bayX.length;
        double last = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            if (i < n - 1 && l.bayAt[i] - last < ASK_EVERY) continue;
            last = l.bayAt[i];

            if (l.lakeOutside(l.bayX[i], l.bayZ[i]) < -l.bayR[i] - BANK_OUT) continue;
            final int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
            final double tx = l.bayX[b] - l.bayX[a], tz = l.bayZ[b] - l.bayZ[a];
            final double len = Math.hypot(tx, tz);
            if (len < 1.0E-6) continue;
            final double nx = -tz / len, nz = tx / len;
            String why = misfitAt(l, l.bayX[i], l.bayZ[i], -1, head, seaLevel, generator, randomState);
            if (why != null) return why;
            for (int side = -1; side <= 1; side += 2) {
                for (int ring = 0; ring <= 1; ring++) {
                    final double d = side * (l.bayR[i] + ring * BANK_OUT);
                    why = misfitAt(l, l.bayX[i] + nx * d, l.bayZ[i] + nz * d, ring, head, seaLevel, generator,
                            randomState);
                    if (why != null) return why;
                }
            }
        }
        return null;
    }

    private static double firstStepAt(Course c, RiverGraphEdge head) {
        double first = Double.MAX_VALUE;
        for (RiverGraphEdge e = head; e != null && e.headEdge() == head; e = e.drainEdge()) {
            final float[] s = e.steps();
            for (int k = 0; s != null && k + RiverGraphEdge.STEP_FLOATS <= s.length; k += RiverGraphEdge.STEP_FLOATS) {
                double nearest = STEP_NEAR;
                double at = Double.MAX_VALUE;
                for (int i = 0; i < c.n(); i++) {
                    final double d = Math.hypot(c.x()[i] - s[k], c.z()[i] - s[k + 1]);
                    if (d < nearest) {
                        nearest = d;
                        at = c.arc()[i];
                    }
                }
                first = Math.min(first, at);
            }
        }
        return first;
    }

    private static boolean overStep(HeadLake l, Course c, double stepAt) {
        if (stepAt == Double.MAX_VALUE) return false;
        for (int i = 0; i < c.n(); i++) {
            if (c.arc()[i] < stepAt - STEP_KEEP) continue;
            if (l.outside(c.x()[i], c.z()[i]) < c.water()[i]) return true;
        }
        return false;
    }

    private static String misfit(HeadLake l, RiverGraphEdge head, int seaLevel, ChunkGenerator generator,
            RandomState randomState) {
        MainRivers.findNearest(l.cx, l.cz, generator, HydrologyManager.getDummyAccessor(), randomState);
        for (RiverGraphEdge e : MainRivers.riversAt(l.cx, l.cz)) {
            final RiverGraphEdge other = e.headEdge();
            if (other == null || other == head || other.delta() || clearOf(l, other)) continue;
            final HeadLake b = base(other, generator, randomState);
            if (b != NONE && Math.hypot(l.cx - b.cx, l.cz - b.cz) < ALONG * (l.radius + b.radius) + GAP) return "head lake";
        }

        final double most = ALONG * l.radius * WOBBLE_MOST + BANK_OUT;
        final int around = Math.max(16, (int) Math.ceil(2.0 * Math.PI * most / ASK_EVERY));
        for (int i = 0; i < around; i++) {
            final double theta = i * (2.0 * Math.PI / around);
            final double shore = shoreDistance(l, theta);
            for (int ring = 0; ring <= 1; ring++) {
                final double d = shore + ring * BANK_OUT;
                final double u = d * Math.cos(theta), v = d * Math.sin(theta);
                final String why = misfitAt(l, l.cx + u * l.dirX - v * l.dirZ, l.cz + u * l.dirZ + v * l.dirX, ring,
                        head, seaLevel, generator, randomState);
                if (why != null) return why;
            }
        }

        final double half = ALONG * l.radius * WOBBLE_MOST;
        for (double u = -half; u <= half; u += ASK_INSIDE) {
            for (double v = -half; v <= half; v += ASK_INSIDE) {
                final double d = Math.hypot(u, v);
                if (d >= shoreDistance(l, Math.atan2(v, u))) continue;
                final String why = misfitAt(l, l.cx + u * l.dirX - v * l.dirZ, l.cz + u * l.dirZ + v * l.dirX, -1,
                        head, seaLevel, generator, randomState);
                if (why != null) return why;
            }
        }
        return null;
    }

    private static String misfitAt(HeadLake l, double x, double z, int ring, RiverGraphEdge head, int seaLevel,
            ChunkGenerator generator, RandomState randomState) {
        final int ground = CoarseHeightField.surfaceAt(Mth.floor(x), Mth.floor(z), generator, randomState);

        if (ground < seaLevel - 1 - MAX_UNDER || ground > seaLevel - 1 + MAX_RISE) return "ground " + ground;
        if (HydrologyManager.mountainChannelAbove(x, z, MOUNTAIN_CLEAR, seaLevel - 1 + (ring > 0 ? BANK_LEVEL : 0),
                (mx, mz) -> l.outside(mx, mz) < 0.0, FEED_NEAR, generator, randomState)) {
            return "mountain river";
        }
        if (HydrologyManager.isInOrBesideLake(x, z)) return "mountain lake";
        if (ring > 0) return null;
        for (RiverGraphEdge e : MainRivers.riversAt(x, z)) {
            if (e.headEdge() == head) continue;
            final double d = Math.sqrt(e.fractal().intersectDistance(x, z));
            final double r = e.delta() ? e.deltaRadius(x, z) : HydrologyManager.routeWaterRadius(e, x, z);
            if (d < r + GAP) return "river";
        }
        return null;
    }

    private static HeadLake sized(Site site, long seed, double r) {
        final Course c = site.course();
        final double length = ALONG * r;
        final double at;
        if (site.fed()) {
            at = site.mouthAt() - FEED_IN + length;
            if (at + length >= c.arc()[c.n() - 1]) return null;
        } else {
            int wet = 0;
            while (wet < c.n() && c.water()[wet] < DRY) wet++;
            int out = wet;
            while (out < c.n() && c.water()[out] < Math.max(DRY, OUT_SHARE * c.fullRadius())) out++;
            if (out >= c.n()) return null;

            at = Math.max(c.arc()[wet] + WET_IN - length, Math.min(c.arc()[out] - length, length - BEHIND));
        }
        final double[] p, a, b;
        if (at >= 4.0) {
            p = pointAt(c, at);
            a = pointAt(c, at - 4.0);
            b = pointAt(c, at + 4.0);
        } else {
            final double[] q = pointAt(c, 8.0);
            final double sx = c.x()[0], sz = c.z()[0];
            final double len = Math.hypot(q[0] - sx, q[1] - sz);
            if (len < 1.0E-6) return null;
            final double dx = (q[0] - sx) / len, dz = (q[1] - sz) / len;
            p = new double[] {sx + dx * at, sz + dz * at};
            a = new double[] {sx, sz};
            b = q;
        }
        final double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
        if (len < 1.0E-6) return null;
        return new HeadLake(p[0], p[1], (b[0] - a[0]) / len, (b[1] - a[1]) / len, r, 2.0 * Math.PI * draw(seed, 3),
                DEPTH + (int) (r / DEPTH_PER));
    }

    private static double baseRadius(Course c, long seed) {
        double r = Mth.clamp(BASE_MORE + BASE_PER_RIVER * c.fullRadius(), BASE_LEAST, BASE_MOST)
                * (0.85 + 0.35 * draw(seed, 1));
        if (draw(seed, 2) < BIG_CHANCE) r *= BIG;
        return Math.floor(Mth.clamp(r, LEAST, MOST));
    }

    private static Course course(RiverGraphEdge head) {
        final int most = (int) (COURSE / STEP) + 2;
        final double[] xs = new double[most], zs = new double[most], arc = new double[most], water = new double[most];
        int n = 0;
        double along = 0.0, full = 0.0;
        boolean wet = false;
        for (RiverGraphEdge e = head; e != null && e.headEdge() == head && n < most; e = e.drainEdge()) {
            final double[] s = e.fractal().segments;
            for (int i = 0; i + 3 < s.length && n < most; i += 2) {
                final double ax = s[i], az = s[i + 1], bx = s[i + 2], bz = s[i + 3];
                final double len = Math.hypot(bx - ax, bz - az);
                final int steps = Math.max(1, (int) Math.ceil(len / STEP));
                for (int k = n == 0 ? 0 : 1; k <= steps && n < most; k++) {
                    final double t = k / (double) steps;
                    final double px = Mth.lerp(t, ax, bx), pz = Mth.lerp(t, az, bz);
                    if (n > 0) along += Math.hypot(px - xs[n - 1], pz - zs[n - 1]);
                    xs[n] = px;
                    zs[n] = pz;
                    arc[n] = along;
                    water[n] = HydrologyManager.routeWaterRadius(e, px, pz);
                    if (water[n] >= DRY) wet = true;
                    full = Math.max(full, e.delta() ? 0.0 : HydrologyManager.waterRadiusAt(e, px, pz));
                    n++;
                }
                if (along >= COURSE) break;
            }
            if (along >= COURSE) break;
        }
        return wet && n > 1 ? new Course(xs, zs, arc, water, n, full) : null;
    }

    private static double[] pointAt(Course c, double at) {
        final double[] arc = c.arc();
        if (at <= 0.0) return new double[] {c.x()[0], c.z()[0]};
        for (int i = 1; i < c.n(); i++) {
            if (arc[i] >= at) {
                final double seg = arc[i] - arc[i - 1];
                final double t = seg > 0.0 ? (at - arc[i - 1]) / seg : 0.0;
                return new double[] {Mth.lerp(t, c.x()[i - 1], c.x()[i]), Mth.lerp(t, c.z()[i - 1], c.z()[i])};
            }
        }
        return new double[] {c.x()[c.n() - 1], c.z()[c.n() - 1]};
    }

    private static double waterAt(Course c, double at) {
        final double[] arc = c.arc();
        if (at <= 0.0) return c.water()[0];
        for (int i = 1; i < c.n(); i++) {
            if (arc[i] >= at) {
                final double seg = arc[i] - arc[i - 1];
                return Mth.lerp(seg > 0.0 ? (at - arc[i - 1]) / seg : 0.0, c.water()[i - 1], c.water()[i]);
            }
        }
        return c.water()[c.n() - 1];
    }

    private static long seed(RiverGraphEdge head) {
        return HydrologyManager.worldSeed() ^ Math.round(head.source().x()) * 0x9E3779B97F4A7C15L
                ^ Math.round(head.source().y()) * 0xC2B2AE3D27D4EB4FL;
    }

    private static double draw(long seed, int k) {
        long v = seed + k * 0xD1B54A32D192ED03L;
        v ^= v >>> 33;
        v *= 0xFF51AFD7ED558CCDL;
        v ^= v >>> 33;
        v *= 0xC4CEB9FE1A85EC53L;
        v ^= v >>> 33;
        return (v >>> 11) * 0x1.0p-53;
    }

    static void labPlan(String spec, net.minecraft.server.level.ServerLevel level) {
        final String[] p = spec.split(",");
        final int x0 = Integer.parseInt(p[0].trim()), z0 = Integer.parseInt(p[1].trim());
        final int x1 = Integer.parseInt(p[2].trim()), z1 = Integer.parseInt(p[3].trim());
        final ChunkGenerator generator = level.getChunkSource().getGenerator();
        final RandomState randomState = level.getChunkSource().randomState();
        final Thread t = new Thread(() -> {
            final java.util.Set<RiverGraphEdge> heads = new java.util.HashSet<>();
            final int size = MainRivers.REGION_SIZE;
            for (int rz = Math.floorDiv(z0, size); rz <= Math.floorDiv(z1, size); rz++) {
                for (int rx = Math.floorDiv(x0, size); rx <= Math.floorDiv(x1, size); rx++) {
                    for (RiverGraphEdge e : MainRivers.getRegion(rx, rz, generator, level, randomState)) {
                        final double sx = e.source().x(), sz = e.source().y();
                        if (!e.sourceEdge() && !e.delta() && sx >= x0 && sx <= x1 && sz >= z0 && sz <= z1) heads.add(e);
                    }
                }
            }
            int lakes = 0;
            for (RiverGraphEdge head : heads) {
                if (lakeOf(head, level.getSeaLevel() + head.headRaise(), generator, randomState) != NONE) lakes++;
            }
            com.mojang.logging.LogUtils.getLogger().info("Dynamic Waters lab: lab head lakes done: {} heads, {} lakes",
                    heads.size(), lakes);
        }, "DynamicWaters-LabHeadLakes");
        t.setDaemon(true);
        t.start();
    }

    private static void lab(String message, double x, double z, String why) {
        if (LAB) {
            com.mojang.logging.LogUtils.getLogger().info("Dynamic Waters lab: " + message, Math.round(x), Math.round(z), why);
        }
    }
}
