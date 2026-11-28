package com.AdamNew.dynamicwaters;

import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class VanillaRiverFlow {
    public static final byte NONE = (byte) 255;

    private static final int FOLLOW = 512;
    private static final double FOLLOW_STEP = 16.0;

    private static final int SIGN_CELL = 4;

    private static final double SMOOTH = 16.0;
    private static final int RING = 8;
    private static final double WIDEST = 4.0;
    private static final double[] RING_X = new double[RING], RING_Z = new double[RING];

    private static final double STEP_GRID = 4.0;
    private static final double SNAP_MOST = 12.0, SNAP_STEP = 4.0;

    private static final double TURN_MOST = 0.5;

    private static final int MIDDLE_TRIES = 3;
    private static final double[] NO_STEP = new double[0];
    private static final int CACHE_LIMIT = 1 << 16;

    static {
        for (int i = 0; i < RING; i++) {
            RING_X[i] = Math.cos(Math.PI * 2.0 * i / RING);
            RING_Z[i] = Math.sin(Math.PI * 2.0 * i / RING);
        }
    }

    private static final class Noise {
        final DensityFunction ridges, continents;
        final int y;

        final ConcurrentHashMap<Long, Float> angles = new ConcurrentHashMap<>();

        final ConcurrentHashMap<Long, Float> downstream = new ConcurrentHashMap<>();

        final ConcurrentHashMap<Long, double[]> steps = new ConcurrentHashMap<>();

        final Set<Long> pending = ConcurrentHashMap.newKeySet();

        Noise(NoiseRouter router, int y) {
            this.ridges = router.ridges();
            this.continents = router.continents();
            this.y = y;
        }
    }

    private static final Map<NoiseRouter, Noise> NOISES = new IdentityHashMap<>();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        final Thread t = new Thread(r, "DynamicWaters-VanillaFlow");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private static final ConcurrentHashMap<Long, byte[]> CLIENT = new ConcurrentHashMap<>();

    private VanillaRiverFlow() {
    }

    public static boolean active() {
        try {
            return Config.VANILLA_RIVER_FLOW.get() && Config.vanillaNormalRivers();
        } catch (IllegalStateException notLoadedYet) {
            return false;
        }
    }

    public static Vec3 flowAt(Level level, double x, int y, double z) {
        final int qx = Mth.floor(x) >> 2, qz = Mth.floor(z) >> 2;
        final double angle;
        if (level instanceof ServerLevel server) {
            if (!active()) return null;
            final Holder<Biome> biome = server.getNoiseBiome(qx, (server.getSeaLevel() - 1) >> 2, qz);
            if (!biome.is(BiomeTags.IS_RIVER)) return null;
            angle = serverAngle(server, qx, qz);
        } else {
            angle = clientAngle(qx, qz);
        }
        if (Double.isNaN(angle)) return null;
        return new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
    }

    private static long cellKey(int x, int z) {
        return it.unimi.dsi.fastutil.HashCommon.mix(((long) x << 32) ^ (z & 0xFFFFFFFFL));
    }

    private static Noise noise(ServerLevel level) {
        final NoiseRouter router = level.getChunkSource().randomState().router();
        synchronized (NOISES) {
            return NOISES.computeIfAbsent(router, r -> new Noise(r, level.getSeaLevel()));
        }
    }

    private static double serverAngle(ServerLevel level, int qx, int qz) {
        final Noise n = noise(level);
        final long key = cellKey(qx, qz);
        final Float known = n.angles.get(key);
        if (known != null) return known;
        if (n.pending.add(key)) {
            WORKER.execute(() -> {
                angle(n, qx, qz);
                n.pending.remove(key);
            });
        }
        return Double.NaN;
    }

    private static float angle(Noise n, int qx, int qz) {
        final long key = cellKey(qx, qz);
        final Float known = n.angles.get(key);
        if (known != null) return known;
        final float angle = (float) computeAngle(n, qx * 4 + 2, qz * 4 + 2);
        if (n.angles.size() > CACHE_LIMIT) n.angles.clear();
        n.angles.put(key, angle);
        return angle;
    }

    private static double computeAngle(Noise n, double x, double z) {
        final double[] t = along(n, x, z);
        if (t == null) return Double.NaN;

        double mx = x, mz = z;
        for (int i = 0; i < MIDDLE_TRIES; i++) {
            final double[] st = step(n, mx, mz);
            if (st.length == 0 || Math.abs(st[4] - mx) + Math.abs(st[5] - mz) < STEP_GRID) break;
            mx = st[4];
            mz = st[5];
        }
        final double down = downstream(n, Mth.floor(mx) >> SIGN_CELL, Mth.floor(mz) >> SIGN_CELL);
        if (Double.isNaN(down)) return Math.atan2(t[1], t[0]);

        final double dx = Math.cos(down), dz = Math.sin(down);
        return t[0] * dx + t[1] * dz >= 0.0 ? Math.atan2(t[1], t[0]) : Math.atan2(-t[1], -t[0]);
    }

    private static double[] along(Noise n, double x, double z) {
        final double mid = sample(n.ridges, x, n.y, z);
        for (double radius = SMOOTH; radius <= SMOOTH * WIDEST; radius *= 2.0) {
            double jxx = 0.0, jxz = 0.0, jzz = 0.0;
            for (int i = 0; i < RING; i++) {
                final double ux = RING_X[i], uz = RING_Z[i];
                final double d = sample(n.ridges, x + radius * ux, n.y, z + radius * uz) - mid;
                final double w = d * d;
                jxx += w * ux * ux;
                jxz += w * ux * uz;
                jzz += w * uz * uz;
            }
            if (Math.sqrt((jxx - jzz) * (jxx - jzz) + 4.0 * jxz * jxz) < 1.0E-12) continue;

            final double across = 0.5 * Math.atan2(2.0 * jxz, jxx - jzz);
            final double nx = Math.cos(across), nz = Math.sin(across);
            return new double[] {-nz, nx, nx, nz, mid};
        }
        return null;
    }

    private static double downstream(Noise n, int cellX, int cellZ) {
        final long key = cellKey(cellX, cellZ);
        final Float known = n.downstream.get(key);
        if (known != null) return known;
        final double mx = (cellX << SIGN_CELL) + (1 << SIGN_CELL) * 0.5, mz = (cellZ << SIGN_CELL) + (1 << SIGN_CELL) * 0.5;
        final double[] t = along(n, mx, mz);
        float angle = Float.NaN;
        if (t != null) {
            final double ahead = follow(n, mx, mz, t[0], t[1]), behind = follow(n, mx, mz, -t[0], -t[1]);
            angle = (float) (ahead <= behind ? Math.atan2(t[1], t[0]) : Math.atan2(-t[1], -t[0]));
        }
        if (n.downstream.size() > CACHE_LIMIT) n.downstream.clear();
        n.downstream.put(key, angle);
        return angle;
    }

    private static double follow(Noise n, double x, double z, double wx, double wz) {
        double px = x, pz = z, dx = wx, dz = wz, sum = 0.0;
        int steps = 0;
        for (int s = 0; s < FOLLOW / FOLLOW_STEP; s++) {
            final double[] t = step(n, px, pz);
            if (t.length > 0) {
                px = t[4];
                pz = t[5];
                sum += t[6];
                steps++;
                final double dot = t[0] * dx + t[1] * dz;
                if (Math.abs(dot) >= TURN_MOST) {
                    dx = dot < 0.0 ? -t[0] : t[0];
                    dz = dot < 0.0 ? -t[1] : t[1];
                }
            }
            px += FOLLOW_STEP * dx;
            pz += FOLLOW_STEP * dz;
        }
        return steps == 0 ? sample(n.continents, x, n.y, z) : sum / steps;
    }

    private static double[] step(Noise n, double x, double z) {
        final int gx = (int) Math.round(x / STEP_GRID), gz = (int) Math.round(z / STEP_GRID);
        final long key = cellKey(gx, gz);
        final double[] known = n.steps.get(key);
        if (known != null) return known;
        final double px = gx * STEP_GRID, pz = gz * STEP_GRID;
        final double[] t = along(n, px, pz);
        double[] out = NO_STEP;
        if (t != null) {
            double off = 0.0, best = Math.abs(t[4]);
            for (double o = -SNAP_MOST; o <= SNAP_MOST; o += SNAP_STEP) {
                if (o == 0.0) continue;
                final double v = Math.abs(sample(n.ridges, px + o * t[2], n.y, pz + o * t[3]));
                if (v < best) {
                    best = v;
                    off = o;
                }
            }
            final double mx = px + off * t[2], mz = pz + off * t[3];
            out = new double[] {t[0], t[1], t[2], t[3], mx, mz, sample(n.continents, mx, n.y, mz)};
        }
        if (n.steps.size() > CACHE_LIMIT) n.steps.clear();
        n.steps.put(key, out);
        return out;
    }

    private static double sample(DensityFunction f, double x, int y, double z) {
        return f.compute(new DensityFunction.SinglePointContext(Mth.floor(x), y, Mth.floor(z)));
    }

    public static void labDump(String spec, ServerLevel level) {
        final String[] p = spec.split(",");
        final int x0 = Integer.parseInt(p[0].trim()), z0 = Integer.parseInt(p[1].trim());
        final int x1 = Integer.parseInt(p[2].trim()), z1 = Integer.parseInt(p[3].trim());
        final String file = p[4].trim();
        final Thread t = new Thread(() -> {
            final StringBuilder sb = new StringBuilder();
            final int qy = (level.getSeaLevel() - 1) >> 2;
            final net.minecraft.world.level.biome.BiomeSource source = level.getChunkSource().getGenerator().getBiomeSource();
            final net.minecraft.world.level.biome.Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
            final Noise n = noise(level);
            int rivers = 0;
            long nanos = 0L;
            for (int qz = z0 >> 2; qz <= z1 >> 2; qz++) {
                for (int qx = x0 >> 2; qx <= x1 >> 2; qx++) {
                    if (!source.getNoiseBiome(qx, qy, qz, sampler).is(BiomeTags.IS_RIVER)) continue;
                    rivers++;
                    final long t0 = System.nanoTime();
                    final double a = angle(n, qx, qz);
                    nanos += System.nanoTime() - t0;
                    sb.append(qx).append(' ').append(qz).append(' ')
                            .append(Double.isNaN(a) ? "NaN" : String.format(java.util.Locale.ROOT, "%.1f", Math.toDegrees(a))).append('\n');
                }
            }
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of(file), sb);
            } catch (java.io.IOException e) {
                com.mojang.logging.LogUtils.getLogger().error("[labVanillaFlow] write failed", e);
            }
            com.mojang.logging.LogUtils.getLogger().info("[labVanillaFlow] done: {} river columns, {} us a column, {} cells",
                    rivers, nanos / 1000L / Math.max(1, rivers), n.downstream.size());
        }, "DynamicWaters-LabVanillaFlow");
        t.setDaemon(true);
        t.start();
    }

    public static void sendWithChunk(ServerPlayer player, ServerLevel level, LevelChunk chunk) {
        if (!active()) return;
        final ChunkPos cp = chunk.getPos();
        final int qy = (level.getSeaLevel() - 1) >> 2;
        final int[] columns = new int[16];
        int count = 0;
        for (int i = 0; i < 16; i++) {
            if (chunk.getNoiseBiome((cp.x << 2) + (i & 3), qy, (cp.z << 2) + (i >> 2)).is(BiomeTags.IS_RIVER)) columns[count++] = i;
        }
        if (count == 0) return;
        final Noise n = noise(level);
        final int rivers = count;
        boolean known = true;
        for (int i = 0; i < rivers && known; i++) {
            known = n.angles.containsKey(cellKey((cp.x << 2) + (columns[i] & 3), (cp.z << 2) + (columns[i] >> 2)));
        }
        if (known) {
            send(player, cp, angles(n, cp, columns, rivers));
            return;
        }
        final MinecraftServer server = level.getServer();
        WORKER.execute(() -> {
            final byte[] out = angles(n, cp, columns, rivers);
            server.execute(() -> {
                if (!player.hasDisconnected()) send(player, cp, out);
            });
        });
    }

    private static byte[] angles(Noise n, ChunkPos cp, int[] columns, int count) {
        final byte[] out = new byte[16];
        Arrays.fill(out, NONE);
        for (int i = 0; i < count; i++) {
            final float a = angle(n, (cp.x << 2) + (columns[i] & 3), (cp.z << 2) + (columns[i] >> 2));
            if (!Float.isNaN(a)) out[columns[i]] = encode(a);
        }
        return out;
    }

    private static void send(ServerPlayer player, ChunkPos cp, byte[] angles) {
        com.AdamNew.dynamicwaters.platform.Platform.sendToPlayer(player,
                new com.AdamNew.dynamicwaters.network.SyncVanillaFlowPacket(cp.x, cp.z, angles));
    }

    public static void putClientChunk(int chunkX, int chunkZ, byte[] angles) {
        if (angles == null || angles.length != 16) return;
        if (CLIENT.size() > CACHE_LIMIT) CLIENT.clear();
        CLIENT.put(ChunkPos.asLong(chunkX, chunkZ), angles);
    }

    public static void clearClient() {
        CLIENT.clear();
    }

    public static void clearServer() {
        synchronized (NOISES) {
            NOISES.clear();
        }
    }

    private static double clientAngle(int qx, int qz) {
        final byte[] angles = CLIENT.get(ChunkPos.asLong(qx >> 2, qz >> 2));
        if (angles == null) return Double.NaN;
        final byte b = angles[(qx & 3) + (qz & 3) * 4];
        return b == NONE ? Double.NaN : decode(b);
    }

    static byte encode(double angle) {
        double a = angle % (Math.PI * 2.0);
        if (a < 0) a += Math.PI * 2.0;
        return (byte) (Math.round(a / (Math.PI * 2.0) * 255.0) % 255);
    }

    static double decode(byte b) {
        return (b & 0xFF) / 255.0 * Math.PI * 2.0;
    }
}
