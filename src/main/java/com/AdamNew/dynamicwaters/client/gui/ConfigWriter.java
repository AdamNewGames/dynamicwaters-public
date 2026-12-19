package com.AdamNew.dynamicwaters.client.gui;

import com.AdamNew.dynamicwaters.TerrainPreset;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class ConfigWriter {
    private static final long SETTLED = 500L;
    private static final int TRIES = 8;

    private static final Map<ModConfigSpec.ConfigValue<?>, Object> WANTED = new LinkedHashMap<>();
    private static long due;
    private static int tries;

    private ConfigWriter() {
    }

    public static <T> void set(ModConfigSpec.ConfigValue<T> value, T to) {
        value.set(to);
        value.save();
        WANTED.put(value, to);
        tries = TRIES;
        checkLater();
    }

    public static void apply(TerrainPreset preset) {
        for (TerrainPreset.Setting<?> s : preset.settings) set(s);
    }

    private static <E extends Enum<E>> void set(TerrainPreset.Setting<E> s) {
        set(s.value(), s.to());
    }

    private static void checkLater() {
        due = System.currentTimeMillis() + SETTLED;
        CompletableFuture.runAsync(ConfigWriter::check,
                CompletableFuture.delayedExecutor(SETTLED + 50L, TimeUnit.MILLISECONDS, Minecraft.getInstance()));
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static void check() {
        if (System.currentTimeMillis() < due) return;
        boolean lost = false;
        for (Map.Entry<ModConfigSpec.ConfigValue<?>, Object> e : WANTED.entrySet()) {
            final ModConfigSpec.ConfigValue value = e.getKey();
            //? if <1.20.5 {
            /*            value.clearCache();
            *///?}
            if (same(value.get(), e.getValue())) continue;
            value.set(e.getValue());
            value.save();
            lost = true;
        }
        if (lost && --tries > 0) checkLater();
        else WANTED.clear();
    }

    private static boolean same(Object a, Object b) {
        if (a instanceof Number x && b instanceof Number y) return Math.abs(x.doubleValue() - y.doubleValue()) < 1e-9;
        return Objects.equals(a, b);
    }
}
