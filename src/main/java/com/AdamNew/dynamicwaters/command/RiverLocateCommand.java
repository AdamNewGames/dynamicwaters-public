package com.AdamNew.dynamicwaters.command;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.HydrologyManager;
import com.AdamNew.dynamicwaters.MainRivers;
import com.AdamNew.dynamicwaters.WaterfallCaves;
import com.AdamNew.dynamicwaters.WatershedPath;
import com.AdamNew.dynamicwaters.river.LongRivers;
import com.AdamNew.dynamicwaters.river.RiverGraphEdge;
import com.AdamNew.dynamicwaters.river.RiverNetworkBuilder;
import com.AdamNew.dynamicwaters.terrain.CoarseHeightField;
import com.AdamNew.dynamicwaters.terrain.WatershedLake;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.phys.Vec3;

public final class RiverLocateCommand {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private static final int MOUNTAIN_REACH = 4;

    private static final int LOWLAND_REACH = 1;

    private static final int BRAID_REACH = 2, LONG_REACH = 2;

    private static final int FALL_MIN = 6;

    private static final int LAKE_MIN_CELLS = 8;

    private static final double GORGE_MIN = 0.5;

    private static final double LOWLAND_FALL_BACK = 12.0;

    private enum Kind {
        RIVER, LONG_RIVER, HORSESHOE, DOUBLE_LOOP, BRAIDED_RIVER, WATERFALL, CAVE, LAKE, DELTA, GORGE, TUNNEL;

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        boolean lowland() {
            return this == DELTA || this == GORGE || this == RIVER || this == BRAIDED_RIVER;
        }

        LongRivers.Sight sight() {
            return switch (this) {
                case LONG_RIVER -> LongRivers.Sight.RIVER;
                case HORSESHOE -> LongRivers.Sight.HORSESHOE;
                case DOUBLE_LOOP -> LongRivers.Sight.DOUBLE_LOOP;
                default -> null;
            };
        }

        int reach() {
            if (sight() != null) return LONG_REACH * LongRivers.CELL;
            return lowland() ? (2 * regions() + 1) * MainRivers.REGION_SIZE / 2
                    : MOUNTAIN_REACH * HydrologyManager.WATERSHED_REGION_SIZE;
        }

        int regions() {
            return this == BRAIDED_RIVER ? BRAID_REACH : LOWLAND_REACH;
        }
    }

    private RiverLocateCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        final LiteralArgumentBuilder<CommandSourceStack> locate = Commands.literal("locate").requires(s -> com.AdamNew.dynamicwaters.platform.Compat.hasPermission(s, 2));
        for (Kind kind : Kind.values()) {
            locate.then(Commands.literal(kind.id()).executes(context -> run(context.getSource(), kind)));
        }
        dispatcher.register(Commands.literal("dynamicwaters").then(locate));
    }

    private static int run(CommandSourceStack source, Kind kind) {
        final ServerLevel level = source.getLevel();
        if (!HydrologyManager.riversIn(level)) {
            source.sendFailure(Component.translatable("dynamicwaters.locate.overworld"));
            return 0;
        }
        final Vec3 pos = source.getPosition();
        final ChunkGenerator generator = level.getChunkSource().getGenerator();
        final RandomState randomState = level.getChunkSource().randomState();
        final int seaLevel = level.getSeaLevel();
        final MinecraftServer server = source.getServer();
        final Component what = Component.translatable("dynamicwaters.locate.kind." + kind.id());
        source.sendSystemMessage(Component.translatable("dynamicwaters.locate.searching", what));
        CompletableFuture.supplyAsync(() -> kind.sight() != null ? findLong(kind, pos.x, pos.z, generator, randomState, seaLevel)
                        : kind.lowland()
                        ? findLowland(kind, pos.x, pos.z, generator, randomState, seaLevel)
                        : nearer(kind == Kind.TUNNEL && !Config.MOUNTAIN_RIVER_TUNNELS.get() ? null
                                        : findMountain(kind, pos.x, pos.z, generator, randomState, seaLevel),
                                kind == Kind.TUNNEL ? findLowlandTunnel(pos.x, pos.z, generator, randomState, seaLevel)
                                        : kind == Kind.WATERFALL && RiverNetworkBuilder.terraced()
                                        ? findLowlandFall(pos.x, pos.z, generator, randomState, seaLevel) : null, pos))
                .whenComplete((found, error) -> server.execute(() -> report(source, kind, what, pos, found, error)));
        return 1;
    }

    private static void report(CommandSourceStack source, Kind kind, Component what, Vec3 pos, int[] found, Throwable error) {
        if (error != null || found == null) {
            final int reach = kind.reach();
            LOG.info("Dynamic Waters: no {} within {} blocks of {} {}{}", kind.id(), reach, Mth.floor(pos.x), Mth.floor(pos.z),
                    error != null ? " (" + error + ")" : "");
            source.sendFailure(Component.translatable("dynamicwaters.locate.none", what, reach));
            return;
        }
        final int distance = (int) Math.round(Math.hypot(found[0] + 0.5 - pos.x, found[2] + 0.5 - pos.z));
        LOG.info("Dynamic Waters: nearest {} to {} {} at {} {} {}, {} blocks away", kind.id(), Mth.floor(pos.x),
                Mth.floor(pos.z), found[0], found[1], found[2], distance);
        final String tp = "/tp @s " + found[3] + " " + found[4] + " " + found[5];
        final Component coordinates = ComponentUtils.wrapInSquareBrackets(
                Component.translatable("chat.coordinates", found[0], found[1], found[2])).withStyle(style -> style
                        .withColor(ChatFormatting.GREEN)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, tp))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("chat.coordinates.tooltip"))));
        source.sendSuccess(() -> Component.translatable("dynamicwaters.locate.found", what, coordinates, distance), false);
    }

    private static int[] findMountain(Kind kind, double x, double z, ChunkGenerator generator, RandomState randomState,
            int seaLevel) {
        final int size = HydrologyManager.WATERSHED_REGION_SIZE;
        final int hx = Math.floorDiv(Mth.floor(x), size), hz = Math.floorDiv(Mth.floor(z), size);
        int[] best = null;
        double bestSq = Double.MAX_VALUE;
        for (int ring = 0; ring <= MOUNTAIN_REACH; ring++) {
            if (best != null && Math.sqrt(bestSq) <= (ring - 1) * (double) size) break;
            for (int rx = hx - ring; rx <= hx + ring; rx++) {
                for (int rz = hz - ring; rz <= hz + ring; rz++) {
                    if (Math.max(Math.abs(rx - hx), Math.abs(rz - hz)) != ring) continue;
                    final HydrologyManager.WatershedRegionData data = HydrologyManager.getWatershedRegion(rx, rz, generator,
                            HydrologyManager.getDummyAccessor(), randomState);
                    if (kind == Kind.LAKE) {
                        for (WatershedLake lake : data.lakes) {
                            final int[] at = nearestOfLake(lake, x, z, seaLevel);
                            if (at == null) continue;
                            final double d = sq(at[0] - x, at[2] - z);
                            if (d < bestSq) {
                                bestSq = d;
                                best = at;
                            }
                        }
                        continue;
                    }
                    for (WatershedPath p : data.allPaths) {
                        if (kind == Kind.TUNNEL) {
                            final int[] mouth = HydrologyManager.mouthNear(p, x, z, bestSq);
                            if (mouth == null || !HydrologyManager.carvedRiver(p, generator, randomState)) continue;
                            bestSq = sq(mouth[0] - x, mouth[2] - z);
                            best = mouth;
                            continue;
                        }
                        Boolean carved = null;
                        for (int f = 0; f + 1 < p.validNodeCount; f++) {
                            if (!WatershedPath.isFall(p.segmentsY, f) || p.segmentsY[f + 1] - p.segmentsY[f] < FALL_MIN) continue;
                            final double dx = p.segmentsX[f + 1] - p.segmentsX[f], dz = p.segmentsZ[f + 1] - p.segmentsZ[f];
                            final double len = Math.hypot(dx, dz);
                            if (len < 1.0E-6) continue;
                            final double fx = p.segmentsX[f] + WatershedPath.FALL_FACE_T * dx;
                            final double fz = p.segmentsZ[f] + WatershedPath.FALL_FACE_T * dz;
                            final double d = sq(fx - x, fz - z);
                            if (d >= bestSq) continue;
                            if (kind == Kind.CAVE && !WaterfallCaves.planned(p, f)) continue;
                            if (carved == null) carved = HydrologyManager.carvedRiver(p, generator, randomState);
                            if (!carved) break;
                            final double ux = dx / len, uz = dz / len;
                            final int low = p.segmentsY[f], high = p.segmentsY[f + 1];
                            bestSq = d;

                            final double back = kind == Kind.CAVE ? 2.0 : 8.0;
                            best = new int[] { Mth.floor(fx), kind == Kind.CAVE ? low + 1 : high, Mth.floor(fz),
                                    Mth.floor(fx - ux * back), low + 1, Mth.floor(fz - uz * back) };
                        }
                    }
                }
            }
        }
        return best;
    }

    private static int[] nearestOfLake(WatershedLake lake, double x, double z, int seaLevel) {
        if (!(lake.waterY > seaLevel - 1 || lake.dig > WatershedLake.SHAVE)) return null;
        final int cell = CoarseHeightField.CELL_SIZE;
        int cells = 0, bx = 0, bz = 0;
        double near = Double.MAX_VALUE;
        for (int j = 0; j < lake.cellsH; j++) {
            for (int i = 0; i < lake.cellsW; i++) {
                final int k = j * lake.cellsW + i;
                if ((lake.bits[k >>> 6] & (1L << (k & 63))) == 0) continue;
                cells++;
                final int cx = (lake.minCellX + i) * cell + cell / 2, cz = (lake.minCellZ + j) * cell + cell / 2;
                final double d = sq(cx - x, cz - z);
                if (d < near) {
                    near = d;
                    bx = cx;
                    bz = cz;
                }
            }
        }
        if (cells < LAKE_MIN_CELLS) return null;
        return new int[] { bx, lake.waterY, bz, bx, lake.waterY + 1, bz };
    }

    private static int[] findLong(Kind kind, double x, double z, ChunkGenerator generator, RandomState randomState, int seaLevel) {
        final double[] at = MainRivers.nearestLong(kind.sight(), x, z, LONG_REACH, generator, randomState);
        if (at == null) return null;
        MainRivers.findNearest(at[0], at[1], generator, HydrologyManager.getDummyAccessor(), randomState);
        final double[] on = new double[2];
        int water = seaLevel - 1;
        double near = Double.MAX_VALUE;
        for (RiverGraphEdge edge : MainRivers.riversAt(at[0], at[1])) {
            if (edge.delta()) continue;
            final double d = edge.fractal().nearestPoint(at[0], at[1], on);
            if (d >= near) continue;
            near = d;
            water = HydrologyManager.edgeWaterY(edge, on[0], on[1], seaLevel);
        }
        final boolean land = kind == Kind.HORSESHOE;
        final int sx = Mth.floor(land ? at[2] : at[0]), sz = Mth.floor(land ? at[3] : at[1]);
        final int sy = land ? Math.max(water, CoarseHeightField.surfaceAt(sx, sz, generator, randomState)) + 1 : water + 2;
        return new int[] { Mth.floor(at[0]), water, Mth.floor(at[1]), sx, sy, sz };
    }

    private static int[] findLowland(Kind kind, double x, double z, ChunkGenerator generator, RandomState randomState,
            int seaLevel) {
        final int size = MainRivers.REGION_SIZE;
        final int hx = Math.floorDiv(Mth.floor(x), size), hz = Math.floorDiv(Mth.floor(z), size);
        final double[] on = new double[2], ground = new double[1];
        int[] best = null;
        double bestSq = Double.MAX_VALUE;
        final int reach = kind.regions();
        for (int rx = hx - reach; rx <= hx + reach; rx++) {
            for (int rz = hz - reach; rz <= hz + reach; rz++) {
                for (RiverGraphEdge edge : MainRivers.getRegion(rx, rz, generator, HydrologyManager.getDummyAccessor(), randomState)) {
                    if (kind == Kind.RIVER || kind == Kind.BRAIDED_RIVER) {
                        if (edge.delta() || kind == Kind.BRAIDED_RIVER && edge.braid() == null) continue;
                        final double d = edge.fractal().nearestPoint(x, z, on);
                        if (d >= bestSq) continue;
                        bestSq = d;
                        final int water = HydrologyManager.edgeWaterY(edge, on[0], on[1], seaLevel);
                        best = new int[] { Mth.floor(on[0]), water, Mth.floor(on[1]),
                                Mth.floor(on[0]), water + 2, Mth.floor(on[1]) };
                        continue;
                    }
                    if (kind == Kind.DELTA) {
                        if (!edge.delta()) continue;
                        final double d = edge.fractal().nearestPoint(x, z, on);
                        if (d >= bestSq) continue;
                        bestSq = d;
                        best = new int[] { Mth.floor(on[0]), seaLevel - 1, Mth.floor(on[1]),
                                Mth.floor(on[0]), seaLevel + 1, Mth.floor(on[1]) };
                        continue;
                    }
                    if (edge.delta() || edge.fractal().boxDistanceSq(x, z) >= bestSq) continue;
                    final double[] s = edge.fractal().segments;
                    for (int i = 0; i + 1 < s.length; i += 2) {
                        final double d = sq(s[i] - x, s[i + 1] - z);
                        if (d >= bestSq) continue;
                        if (HydrologyManager.lowlandGorgeAt(edge, s[i], s[i + 1], generator, randomState, ground) < GORGE_MIN) continue;
                        bestSq = d;
                        final int water = HydrologyManager.edgeWaterY(edge, s[i], s[i + 1], seaLevel);
                        best = new int[] { Mth.floor(s[i]), water, Mth.floor(s[i + 1]),
                                Mth.floor(s[i]), water + 2, Mth.floor(s[i + 1]) };
                    }
                }
            }
        }
        return best;
    }

    private static int[] findLowlandFall(double x, double z, ChunkGenerator generator, RandomState randomState, int seaLevel) {
        final int size = MainRivers.REGION_SIZE;
        final int hx = Math.floorDiv(Mth.floor(x), size), hz = Math.floorDiv(Mth.floor(z), size);
        final int n = RiverGraphEdge.STEP_FLOATS;
        int[] best = null;
        double bestSq = Double.MAX_VALUE;
        for (int rx = hx - LOWLAND_REACH; rx <= hx + LOWLAND_REACH; rx++) {
            for (int rz = hz - LOWLAND_REACH; rz <= hz + LOWLAND_REACH; rz++) {
                for (RiverGraphEdge edge : MainRivers.getRegion(rx, rz, generator, HydrologyManager.getDummyAccessor(), randomState)) {
                    final float[] steps = edge.steps();
                    if (steps == null) continue;
                    for (int i = 0; i + n <= steps.length; i += n) {
                        final double sx = steps[i], sz = steps[i + 1];
                        final int drop = Math.round(steps[i + 2]), low = seaLevel - 1 + Math.round(steps[i + 3]);
                        if (drop < FALL_MIN) continue;
                        final double d = sq(sx - x, sz - z);
                        if (d >= bestSq) continue;
                        bestSq = d;

                        best = new int[] { Mth.floor(sx), low + drop, Mth.floor(sz),
                                Mth.floor(sx + steps[i + 4] * LOWLAND_FALL_BACK), low + 1,
                                Mth.floor(sz + steps[i + 5] * LOWLAND_FALL_BACK) };
                    }
                }
            }
        }
        return best;
    }

    private static int[] findLowlandTunnel(double x, double z, ChunkGenerator generator, RandomState randomState, int seaLevel) {
        final int size = MainRivers.REGION_SIZE;
        final int hx = Math.floorDiv(Mth.floor(x), size), hz = Math.floorDiv(Mth.floor(z), size);
        int[] best = null;
        double bestSq = Double.MAX_VALUE;
        for (int rx = hx - LOWLAND_REACH; rx <= hx + LOWLAND_REACH; rx++) {
            for (int rz = hz - LOWLAND_REACH; rz <= hz + LOWLAND_REACH; rz++) {
                for (RiverGraphEdge edge : MainRivers.getRegion(rx, rz, generator, HydrologyManager.getDummyAccessor(), randomState)) {
                    if (edge.delta() || edge.fractal().boxDistanceSq(x, z) >= bestSq) continue;
                    int[] mouth = edge.tunnelCourse() == null ? null
                            : HydrologyManager.mouthNear(edge.tunnelCourse(), x, z, bestSq);
                    if (mouth == null) mouth = mainPassTunnel(edge, x, z, bestSq, generator, randomState, seaLevel);
                    if (mouth == null) continue;
                    bestSq = sq(mouth[0] - x, mouth[2] - z);
                    best = mouth;
                }
            }
        }
        return best;
    }

    private static int[] mainPassTunnel(RiverGraphEdge edge, double x, double z, double limitSq, ChunkGenerator generator,
            RandomState randomState, int seaLevel) {
        final double[] s = edge.fractal().segments;
        int[] best = null;
        double bestSq = limitSq;
        for (int i = 0; i + 1 < s.length; i += 2) {
            final double d = sq(s[i] - x, s[i + 1] - z);
            if (d >= bestSq || !HydrologyManager.lowlandTunnelAt(edge, s[i], s[i + 1], generator, randomState)) continue;
            bestSq = d;
            final int water = HydrologyManager.edgeWaterY(edge, s[i], s[i + 1], seaLevel);
            best = new int[] { Mth.floor(s[i]), water, Mth.floor(s[i + 1]), Mth.floor(s[i]), water + 1, Mth.floor(s[i + 1]) };
        }
        return best;
    }

    private static int[] nearer(int[] a, int[] b, Vec3 pos) {
        if (a == null) return b;
        if (b == null) return a;
        return sq(a[0] - pos.x, a[2] - pos.z) <= sq(b[0] - pos.x, b[2] - pos.z) ? a : b;
    }

    private static double sq(double dx, double dz) {
        return dx * dx + dz * dz;
    }
}
