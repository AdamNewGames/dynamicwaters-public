package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.platform.Nbt;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

public final class WorldShape {
    private static final String DATA_NAME = "dynamicwaters_world";

    public record Scale(double lowlandWidth, double lowlandDepth, double mountainWidth, double mountainDepth) {
        public static final Scale DEFAULT = new Scale(1.0, 1.0, 1.0, 1.0);
    }

    private WorldShape() {
    }

    public static Config.LowlandValley valley(ServerLevel overworld) {
        final Data data = data(overworld);
        if (data.valley == null) {
            data.valley = overworld.getGameTime() == 0L ? Config.LOWLAND_RIVER_VALLEY.get() : Config.LowlandValley.GORGE;
            data.setDirty();
        }
        return data.valley;
    }

    public static com.AdamNew.dynamicwaters.terrain.LowlandCut.Settings cut(ServerLevel overworld) {
        final Config.LowlandValley mode = valley(overworld);
        final Data data = data(overworld);
        if (data.cutBy == null) {
            final boolean fresh = overworld.getGameTime() == 0L;
            data.cutBy = fresh ? Config.LOWLAND_CUT_BY.get() : Config.LowlandCutBy.HEIGHT;
            data.valleyBelow = fresh ? Config.LOWLAND_VALLEY_BELOW.get() : 100.0;
            data.tunnelAbove = fresh ? Config.LOWLAND_TUNNEL_ABOVE.get() : 150.0;
            data.valleyBiomes = fresh ? java.util.List.copyOf(Config.LOWLAND_VALLEY_BIOMES.get()) : java.util.List.of();
            data.tunnelBiomes = fresh ? java.util.List.copyOf(Config.LOWLAND_TUNNEL_BIOMES.get()) : java.util.List.of();
            data.setDirty();
        }
        return new com.AdamNew.dynamicwaters.terrain.LowlandCut.Settings(mode, data.cutBy, data.valleyBelow,
                data.tunnelAbove, data.valleyBiomes, data.tunnelBiomes);
    }

    public static Scale scale(ServerLevel overworld) {
        final Data data = data(overworld);
        if (data.scale == null) {
            data.scale = overworld.getGameTime() == 0L
                    ? new Scale(Config.LOWLAND_RIVER_WIDTH.get(), Config.LOWLAND_RIVER_DEPTH.get(),
                            Config.MOUNTAIN_RIVER_WIDTH.get(), Config.MOUNTAIN_RIVER_DEPTH.get())
                    : Scale.DEFAULT;
            data.setDirty();
        }
        return data.scale;
    }

    public static Config.LowlandRiverLength length(ServerLevel overworld) {
        final Data data = data(overworld);
        if (data.length == null) {
            data.length = overworld.getGameTime() == 0L ? Config.LOWLAND_RIVER_LENGTH.get() : Config.LowlandRiverLength.NORMAL;
            data.setDirty();
        }
        return data.length;
    }

    public static Config.LowlandRiverStyle style(ServerLevel overworld) {
        final Data data = data(overworld);
        if (data.style == null) {
            data.style = overworld.getGameTime() == 0L ? Config.LOWLAND_RIVER_STYLE.get() : Config.LowlandRiverStyle.CLASSIC;
            data.setDirty();
        }
        return data.style;
    }

    public static Config.LowlandRiverClimb climb(ServerLevel overworld) {
        final Data data = data(overworld);
        if (data.climb == null) {
            data.climb = overworld.getGameTime() == 0L ? Config.LOWLAND_RIVER_CLIMB.get() : Config.LowlandRiverClimb.NORMAL;
            data.setDirty();
        }
        return data.climb;
    }

    public static Config.RiverBraids braids(ServerLevel overworld) {
        final Data data = data(overworld);
        if (data.braids == null) {
            data.braids = overworld.getGameTime() == 0L ? Config.RIVER_BRAIDS.get() : Config.RiverBraids.OFF;
            data.setDirty();
        }
        return data.braids;
    }

    public static Config.LongRivers longRivers(ServerLevel overworld) {
        final Data data = data(overworld);
        if (data.longRivers == null) {
            data.longRivers = overworld.getGameTime() == 0L ? Config.LONG_RIVERS.get() : Config.LongRivers.OFF;
            data.setDirty();
        }
        return data.longRivers;
    }

    public static Config.LongRiverShapes longShapes(ServerLevel overworld) {
        final Data data = data(overworld);
        if (data.longShapes == null) {
            data.longShapes = overworld.getGameTime() == 0L ? Config.LONG_RIVER_SHAPES.get() : Config.LongRiverShapes.OFF;
            data.setDirty();
        }
        return data.longShapes;
    }

    public static Config.LowlandRiverLevels levels(ServerLevel overworld) {
        final Data data = data(overworld);
        if (data.levels == null) {
            final boolean fresh = overworld.getGameTime() == 0L;
            data.levels = fresh ? Config.LOWLAND_RIVER_LEVELS.get() : Config.LowlandRiverLevels.SEA;
            data.gorges = fresh ? Config.LOWLAND_RIVER_GORGES.get() : 0;
            data.rapids = fresh ? Config.LOWLAND_RIVER_RAPIDS.get() : 0;
            data.setDirty();
        }
        return data.levels;
    }

    public static int gorges(ServerLevel overworld) {
        levels(overworld);
        return data(overworld).gorges;
    }

    public static int rapids(ServerLevel overworld) {
        levels(overworld);
        return data(overworld).rapids;
    }

    public static boolean headLakes(ServerLevel overworld) {
        final Data data = data(overworld);
        if (data.headLakes == null) {
            data.headLakes = overworld.getGameTime() == 0L && Config.LOWLAND_HEAD_LAKES.get();
            data.setDirty();
        }
        return data.headLakes;
    }

    //? if >=1.21.11 {
    /*    private static final net.minecraft.world.level.saveddata.SavedDataType<Data> TYPE =
            new net.minecraft.world.level.saveddata.SavedDataType<>(
                    //? if >=26 {
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("dynamicwaters", DATA_NAME), Data::new,
                    //?} else {
                    DATA_NAME, Data::new,
                    //?}
                    CompoundTag.CODEC.xmap(Data::load, d -> d.save(new CompoundTag())), null);
    *///?}

    private static Data data(ServerLevel level) {
        //? if >=1.21.11 {
        /*return level.getDataStorage().computeIfAbsent(TYPE);
        *///?} else if >=1.20.5 {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), DATA_NAME);
        //?} else {
        /*return level.getDataStorage().computeIfAbsent(Data::load, Data::new, DATA_NAME);
        *///?}
    }

    public static final class Data extends SavedData {
        Config.LowlandValley valley;
        Config.LowlandCutBy cutBy;
        double valleyBelow, tunnelAbove;
        java.util.List<String> valleyBiomes = java.util.List.of(), tunnelBiomes = java.util.List.of();
        Scale scale;
        Config.LowlandRiverLength length;
        Config.LowlandRiverStyle style;
        Config.LowlandRiverClimb climb;
        Config.LongRivers longRivers;
        Config.LongRiverShapes longShapes;
        Config.RiverBraids braids;
        Boolean headLakes;
        Config.LowlandRiverLevels levels;
        int gorges;
        int rapids;

        //? if >=1.20.5 && <1.21.11 {
        static Data load(CompoundTag tag, HolderLookup.Provider registries) {
        //?} else {
        /*static Data load(CompoundTag tag) {
        *///?}
            final Data data = new Data();
            final String valley = Nbt.string(tag, "LowlandRiverValley");
            for (Config.LowlandValley v : Config.LowlandValley.values()) {
                if (v.name().equals(valley)) data.valley = v;
            }
            if (tag.contains("LowlandRiverWidth")) {
                data.scale = new Scale(Nbt.getDouble(tag, "LowlandRiverWidth"), Nbt.getDouble(tag, "LowlandRiverDepth"),
                        Nbt.getDouble(tag, "MountainRiverWidth"), Nbt.getDouble(tag, "MountainRiverDepth"));
            }
            final String length = Nbt.string(tag, "LowlandRiverLength");
            for (Config.LowlandRiverLength l : Config.LowlandRiverLength.values()) {
                if (l.name().equals(length)) data.length = l;
            }
            final String style = Nbt.string(tag, "LowlandRiverStyle");
            for (Config.LowlandRiverStyle s : Config.LowlandRiverStyle.values()) {
                if (s.name().equals(style)) data.style = s;
            }
            final String climb = Nbt.string(tag, "LowlandRiverClimb");
            for (Config.LowlandRiverClimb c : Config.LowlandRiverClimb.values()) {
                if (c.name().equals(climb)) data.climb = c;
            }
            final String braids = Nbt.string(tag, "LowlandRiverBraids");
            for (Config.RiverBraids b : Config.RiverBraids.values()) {
                if (b.name().equals(braids)) data.braids = b;
            }
            final String longRivers = Nbt.string(tag, "LongRivers");
            for (Config.LongRivers l : Config.LongRivers.values()) {
                if (l.name().equals(longRivers)) data.longRivers = l;
            }
            final String longShapes = Nbt.string(tag, "LongRiverShapes");
            for (Config.LongRiverShapes l : Config.LongRiverShapes.values()) {
                if (l.name().equals(longShapes)) data.longShapes = l;
            }
            if (tag.contains("LowlandRiverHeadLakes")) data.headLakes = Nbt.getBoolean(tag, "LowlandRiverHeadLakes");
            final String levels = Nbt.string(tag, "LowlandRiverLevels");
            for (Config.LowlandRiverLevels l : Config.LowlandRiverLevels.values()) {
                if (l.name().equals(levels)) data.levels = l;
            }
            if (data.levels != null) {
                data.gorges = Nbt.getInt(tag, "LowlandRiverGorges");
                data.rapids = Nbt.getInt(tag, "LowlandRiverRapids");
            }
            final String by = Nbt.string(tag, "LowlandRiverCutBy");
            for (Config.LowlandCutBy b : Config.LowlandCutBy.values()) {
                if (b.name().equals(by)) data.cutBy = b;
            }
            if (data.cutBy != null) {
                data.valleyBelow = Nbt.getDouble(tag, "LowlandValleyBelow");
                data.tunnelAbove = Nbt.getDouble(tag, "LowlandTunnelAbove");
                data.valleyBiomes = splitList(Nbt.string(tag, "LowlandValleyBiomes"));
                data.tunnelBiomes = splitList(Nbt.string(tag, "LowlandTunnelBiomes"));
            }
            return data;
        }

        //? if >=1.20.5 && <1.21.11 {
        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        //?} else if >=1.21.11 {
        /*public CompoundTag save(CompoundTag tag) {
        *///?} else {
        /*@Override
        public CompoundTag save(CompoundTag tag) {
        *///?}
            if (valley != null) tag.putString("LowlandRiverValley", valley.name());
            if (scale != null) {
                tag.putDouble("LowlandRiverWidth", scale.lowlandWidth());
                tag.putDouble("LowlandRiverDepth", scale.lowlandDepth());
                tag.putDouble("MountainRiverWidth", scale.mountainWidth());
                tag.putDouble("MountainRiverDepth", scale.mountainDepth());
            }
            if (length != null) tag.putString("LowlandRiverLength", length.name());
            if (style != null) tag.putString("LowlandRiverStyle", style.name());
            if (climb != null) tag.putString("LowlandRiverClimb", climb.name());
            if (braids != null) tag.putString("LowlandRiverBraids", braids.name());
            if (longRivers != null) tag.putString("LongRivers", longRivers.name());
            if (longShapes != null) tag.putString("LongRiverShapes", longShapes.name());
            if (headLakes != null) tag.putBoolean("LowlandRiverHeadLakes", headLakes);
            if (levels != null) {
                tag.putString("LowlandRiverLevels", levels.name());
                tag.putInt("LowlandRiverGorges", gorges);
                tag.putInt("LowlandRiverRapids", rapids);
            }
            if (cutBy != null) {
                tag.putString("LowlandRiverCutBy", cutBy.name());
                tag.putDouble("LowlandValleyBelow", valleyBelow);
                tag.putDouble("LowlandTunnelAbove", tunnelAbove);
                tag.putString("LowlandValleyBiomes", String.join(",", valleyBiomes));
                tag.putString("LowlandTunnelBiomes", String.join(",", tunnelBiomes));
            }
            return tag;
        }

        private static java.util.List<String> splitList(String saved) {
            if (saved.isEmpty()) return java.util.List.of();
            final java.util.List<String> out = new java.util.ArrayList<>();
            for (String s : saved.split(",")) {
                if (!s.isBlank()) out.add(s.trim());
            }
            return java.util.List.copyOf(out);
        }
    }
}
