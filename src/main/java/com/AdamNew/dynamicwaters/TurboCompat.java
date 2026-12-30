package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.platform.Compat;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;

public final class TurboCompat {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private static final int MOST_SPACING = 128;

    private static final Map<Object, WeakReference<ServerLevel>> LEVELS = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile boolean announced, broken;

    private static final class Tile {
        ServerLevel level;
        int minX, minZ, spacing;
    }

    private static final ThreadLocal<Tile> TILE = ThreadLocal.withInitial(Tile::new);

    private TurboCompat() {
    }

    public static void generatorMade(Object generator, ServerLevel level) {
        try {
            final Method builder = generator.getClass().getDeclaredMethod("builder");
            builder.setAccessible(true);
            LEVELS.put(builder.invoke(generator), new WeakReference<>(level));
        } catch (ReflectiveOperationException | RuntimeException e) {
            notAsExpected(e);
        }
    }

    public static void tile(Object builder, int minX, int minZ, int spacing, int width, boolean preview) {
        final Tile tile = TILE.get();
        final WeakReference<ServerLevel> of = preview || spacing > MOST_SPACING ? null : LEVELS.get(builder);
        final ServerLevel level = of == null ? null : of.get();
        tile.level = level != null && on(level) ? level : null;
        tile.minX = minX;
        tile.minZ = minZ;
        tile.spacing = spacing;
        if (tile.level == null) return;
        try {
            double x = minX, z = minZ, nearest = Double.MAX_VALUE;
            for (final ServerPlayer player : List.copyOf(level.players())) {
                final double off = Math.hypot(player.getX() - minX, player.getZ() - minZ);
                if (off >= nearest) continue;
                nearest = off;
                x = player.getX();
                z = player.getZ();
            }
            HydrologyManager.planForFarLand(minX, minZ, width * spacing, x, z, level.getChunkSource().getGenerator(), level,
                    level.getChunkSource().randomState());
        } catch (RuntimeException e) {
            LOG.debug("Dynamic Waters: far land's rivers not planned ahead", e);
        }
    }

    private static boolean on(ServerLevel level) {
        try {
            if (broken || !Config.DISTANT_HORIZONS_RIVERS.get() || !HydrologyManager.riversIn(level)) return false;
        } catch (IllegalStateException notLoadedYet) {
            return false;
        }
        if (!announced) {
            announced = true;
            LOG.info("Dynamic Waters: Turbo for Distant Horizons found, its far land gets the rivers and lakes too.");
        }
        return true;
    }

    public static List<?> column(int i, int j, Holder<Biome> biome, List<?> layers) {
        final Tile tile = TILE.get();
        if (tile.level == null || layers.isEmpty()) return layers;
        try {
            return cut(tile, tile.minX + i * tile.spacing, tile.minZ + j * tile.spacing, biome, layers);
        } catch (Throwable e) {
            if (e instanceof VirtualMachineError error) throw error;
            tile.level = null;
            notAsExpected(e);
            return layers;
        }
    }

    private static List<?> cut(Tile tile, int x, int z, Holder<Biome> biome, List<?> layers) throws Throwable {
        final Layers of = Layers.of(layers.get(0));

        final ChunkGenerator generator = tile.level.getChunkSource().getGenerator();
        final int floor = generator.getMinY();
        int ground = 0, sea = 0;
        for (int k = layers.size() - 1; k >= 0 && ground == 0; k--) {
            final Object layer = layers.get(k);
            final BlockState state = of.state(layer);
            if (!state.getFluidState().isEmpty() || state.is(BlockTags.ICE)) sea = Math.max(sea, of.top(layer));
            else if (ground(state)) ground = of.top(layer);
        }
        final int[] left = FarLand.column(tile.level, generator, tile.level.getChunkSource().randomState(), x, z, tile.spacing,
                ground + floor - 1);
        if (left == null) return layers;
        final int to = Math.max(1, left[0] + 1 - floor);
        if (left[1] == FarLand.DRY) return moved(of, layers, ground, to, sea);
        final int top = Math.max(sea, left[1] + 1 - floor), sky = of.top(layers.get(layers.size() - 1));
        if (top <= to || top >= sky) return layers;

        final List<Object> laid = new ArrayList<>(layers.size() + 3);
        for (final Object layer : layers) {
            if (of.bottom(layer) >= to) break;
            laid.add(of.top(layer) <= to ? layer : of.make(of.state(layer), of.skyLight(layer), of.bottom(layer), to));
        }
        final boolean frozen = Compat.coldEnoughToSnow(biome.value(), new BlockPos(x, top + floor - 1, z));
        final int open = frozen ? top - 1 : top;
        if (open > to) laid.add(of.make(Blocks.WATER.defaultBlockState(), FULL_LIGHT, to, open));
        if (frozen) laid.add(of.make(Blocks.ICE.defaultBlockState(), FULL_LIGHT, open, top));
        laid.add(of.make(Blocks.AIR.defaultBlockState(), FULL_LIGHT, top, sky));
        return laid;
    }

    private static final int SOIL = 4;

    private static List<?> moved(Layers of, List<?> layers, int ground, int to, int sea) throws Throwable {
        final int by = to - ground, soil = ground - SOIL, rock = Math.min(soil, to - SOIL);
        final int sky = of.top(layers.get(layers.size() - 1));
        if (by == 0 || rock < 1 || to < sea || to + SOIL >= sky) return layers;
        final boolean bare = sea > ground;
        final List<Object> laid = new ArrayList<>(layers.size() + 2);
        for (final Object layer : layers) {
            final BlockState state = of.state(layer);
            final int light = of.skyLight(layer), bottom = of.bottom(layer), top = of.top(layer);
            if (bottom < rock) laid.add(of.make(state, light, bottom, top < rock ? top : top >= soil ? to - SOIL : rock));
            final int from = Math.max(bottom, soil), end = bare ? Math.min(top, ground) : top;
            if (from < end) laid.add(of.make(state, light, from + by, top == sky && !bare ? sky : Math.min(sky, end + by)));
        }
        if (bare) laid.add(of.make(Blocks.AIR.defaultBlockState(), FULL_LIGHT, to, sky));
        return laid;
    }

    private static final int FULL_LIGHT = 15;

    private static boolean ground(BlockState state) {
        return !state.isAir() && !state.canBeReplaced() && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS)
                && state.getFluidState().isEmpty() && state.canOcclude();
    }

    private static void notAsExpected(Throwable e) {
        if (broken) return;
        broken = true;
        LOG.warn("Dynamic Waters: Turbo for Distant Horizons not as expected, its far land is left without rivers: {}", e.toString());
    }

    private record Layers(Class<?> type, MethodHandle maker, MethodHandle stateOf, MethodHandle lightOf, MethodHandle bottomOf,
            MethodHandle topOf) {
        private static volatile Layers known;

        static Layers of(Object layer) throws ReflectiveOperationException {
            Layers l = known;
            if (l == null || l.type != layer.getClass()) known = l = read(layer.getClass());
            return l;
        }

        private static Layers read(Class<?> type) throws ReflectiveOperationException {
            final MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            final MethodType number = MethodType.methodType(int.class), onLayer = MethodType.methodType(int.class, Object.class);
            return new Layers(type,
                    lookup.findConstructor(type, MethodType.methodType(void.class, BlockState.class, int.class, int.class, int.class))
                            .asType(MethodType.methodType(Object.class, BlockState.class, int.class, int.class, int.class)),
                    lookup.findVirtual(type, "state", MethodType.methodType(BlockState.class))
                            .asType(MethodType.methodType(BlockState.class, Object.class)),
                    lookup.findVirtual(type, "skyLight", number).asType(onLayer),
                    lookup.findVirtual(type, "bottom", number).asType(onLayer),
                    lookup.findVirtual(type, "top", number).asType(onLayer));
        }

        Object make(BlockState state, int light, int bottom, int top) throws Throwable {
            return (Object) maker.invokeExact(state, light, bottom, top);
        }

        BlockState state(Object layer) throws Throwable {
            return (BlockState) stateOf.invokeExact(layer);
        }

        int skyLight(Object layer) throws Throwable {
            return (int) lightOf.invokeExact(layer);
        }

        int bottom(Object layer) throws Throwable {
            return (int) bottomOf.invokeExact(layer);
        }

        int top(Object layer) throws Throwable {
            return (int) topOf.invokeExact(layer);
        }
    }
}
