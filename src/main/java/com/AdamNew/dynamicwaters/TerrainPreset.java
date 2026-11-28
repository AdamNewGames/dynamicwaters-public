package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.platform.Platform;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.ArrayList;
import java.util.List;

public enum TerrainPreset {
    VANILLA(Group.TERRAIN, null,
            terrain(Config.LowlandRiverLength.NORMAL, Config.MountainRiversInland.ALL)),
    TECTONIC(Group.TERRAIN, "tectonic",
            terrain(Config.LowlandRiverLength.LONG, Config.MountainRiversInland.FEWER)),
    LITHOSPHERE(Group.TERRAIN, "mr_lithosphere",
            terrain(Config.LowlandRiverLength.VERY_LONG, Config.MountainRiversInland.FEW)),
    STILL_LIFE(Group.TERRAIN, "mr_still_life",
            terrain(Config.LowlandRiverLength.HUGE, Config.MountainRiversInland.HARDLY_ANY)),
    HUGE_LAND(Group.TERRAIN, null,
            terrain(Config.LowlandRiverLength.HUGE, Config.MountainRiversInland.FEW)),

    FEW_RIVERS(Group.AMOUNT, null,
            amount(Config.DensityLevel.MEDIUM, Config.MountainRiverSystems.RARE, Config.MountainRiverMinLength.BLOCKS_128)),
    USUAL_RIVERS(Group.AMOUNT, null,
            amount(Config.DensityLevel.HIGH, Config.MountainRiverSystems.OFTEN, Config.MountainRiverMinLength.OFF)),
    MANY_RIVERS(Group.AMOUNT, null,
            amount(Config.DensityLevel.ULTRA, Config.MountainRiverSystems.VERY_OFTEN, Config.MountainRiverMinLength.OFF));

    public enum Group { TERRAIN, AMOUNT }

    public record Setting<E extends Enum<E>>(ModConfigSpec.EnumValue<E> value, String key, E to) {
        public boolean set() {
            return value.get() == to;
        }

        private void apply() {
            value.set(to);
        }
    }

    private static final String LAB_PRESET = System.getProperty("dynamicwaters.labPreset");

    public final Group group;

    public final String modId;
    public final List<Setting<?>> settings;

    TerrainPreset(Group group, String modId, List<Setting<?>> settings) {
        this.group = group;
        this.modId = modId;
        this.settings = settings;
    }

    private static List<Setting<?>> terrain(Config.LowlandRiverLength length, Config.MountainRiversInland inland) {
        return List.of(
                new Setting<>(Config.LOWLAND_RIVER_LENGTH, "lowlandRiverLength", length),
                new Setting<>(Config.MOUNTAIN_RIVERS_INLAND, "mountainRiversInland", inland));
    }

    private static List<Setting<?>> amount(Config.DensityLevel density, Config.MountainRiverSystems systems,
            Config.MountainRiverMinLength minLength) {
        return List.of(
                new Setting<>(Config.NORMAL_RIVER_DENSITY, "normalRiverDensity", density),
                new Setting<>(Config.MOUNTAIN_RIVER_DENSITY, "mountainRiverDensity", density),
                new Setting<>(Config.MOUNTAIN_RIVER_SYSTEMS, "mountainRiverSystems", systems),
                new Setting<>(Config.MOUNTAIN_RIVER_MIN_LENGTH, "mountainRiverMinLength", minLength),
                new Setting<>(Config.LAKE_DENSITY, "lakeDensity", density));
    }

    public boolean applied() {
        for (Setting<?> s : settings) {
            if (!s.set()) return false;
        }
        return true;
    }

    public void apply() {
        for (Setting<?> s : settings) s.apply();
        Config.LOWLAND_RIVER_LENGTH.save();
    }

    public boolean installed() {
        return modId != null && (name().equals(LAB_PRESET) || Platform.isModLoaded(modId));
    }

    public boolean slower() {
        for (Setting<?> s : settings) {
            if (s.to() instanceof Config.LowlandRiverLength length && length.factor > 1.0) return true;
            if (s.to() instanceof Config.DensityLevel density && density.ordinal() > Config.DensityLevel.HIGH.ordinal()) return true;
        }
        return false;
    }

    public static TerrainPreset current(Group group) {
        for (TerrainPreset p : values()) {
            if (p.group == group && p.applied()) return p;
        }
        return null;
    }

    public static TerrainPreset recommended() {
        TerrainPreset found = null;
        for (TerrainPreset p : values()) {
            if (p.installed()) found = p;
        }
        return found;
    }

    public static boolean toAsk(TerrainPreset preset) {
        if (preset == null || !Config.PRESET_QUESTION.get() || Config.PRESETS_ASKED.get().contains(preset.modId)) return false;
        if (!preset.applied()) return true;
        markAsked(preset);
        return false;
    }

    public static void markAsked(TerrainPreset preset) {
        final List<String> asked = new ArrayList<>(Config.PRESETS_ASKED.get());
        if (asked.contains(preset.modId)) return;
        asked.add(preset.modId);
        Config.PRESETS_ASKED.set(asked);
        Config.PRESETS_ASKED.save();
    }

    public static void logRecommended() {
        final TerrainPreset preset = recommended();
        if (preset == null || preset.applied() || !Config.PRESET_QUESTION.get()) return;
        final StringBuilder settings = new StringBuilder();
        for (Setting<?> s : preset.settings) {
            settings.append(settings.length() == 0 ? "" : ", ").append(s.key()).append(" = \"").append(s.to().name()).append('"');
        }
        com.mojang.logging.LogUtils.getLogger().info(
                "Dynamic Waters: for the terrain of {} its config's preset is {}. The length holds for worlds made after it is set; "
                        + "longer rivers may generate slower.",
                preset.modId, settings);
    }
}
