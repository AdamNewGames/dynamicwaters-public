package com.AdamNew.dynamicwaters.client.gui;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.TerrainPreset;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

public final class DWConfigCategories {
    public enum When { NOW, CHUNKS, WORLD }

    public record Option(ModConfigSpec.ConfigValue<?> value, String key, When when, String unit, BooleanSupplier live) {
        private String lang(String end) {
            return "dynamicwaters.configuration." + key + end;
        }

        public Component label() {
            return Component.translatable(lang(""));
        }

        public Component name() {
            return Language.getInstance().has(lang(".name")) ? Component.translatable(lang(".name")) : label();
        }

        public Component brief() {
            return Language.getInstance().has(lang(".short")) ? Component.translatable(lang(".short")) : Component.empty();
        }

        Option unit(String unit) {
            return new Option(value, key, when, unit, live);
        }

        Option needs(BooleanSupplier live) {
            return new Option(value, key, when, unit, live);
        }
    }

    private static Option now(ModConfigSpec.ConfigValue<?> value, String key) {
        return new Option(value, key, When.NOW, "", () -> true);
    }

    private static Option chunks(ModConfigSpec.ConfigValue<?> value, String key) {
        return new Option(value, key, When.CHUNKS, "", () -> true);
    }

    private static Option world(ModConfigSpec.ConfigValue<?> value, String key) {
        return new Option(value, key, When.WORLD, "", () -> true);
    }

    public record Section(String id, List<Option> options) {
        public Component title() {
            return Component.translatable("dynamicwaters.gui.section." + id);
        }
    }

    private static Section section(String id, Option... options) {
        return new Section(id, List.of(options));
    }

    public enum Group { TOP, WORLD, WATER, MOD }

    public record Category(String id, Group group, Item icon, Option master, BooleanSupplier enabled, List<Section> sections,
            List<Option> advanced) {
        public Component title() {
            return Component.translatable("dynamicwaters.gui.category." + id);
        }

        public Component description() {
            return Component.translatable("dynamicwaters.gui.category." + id + ".desc");
        }

        public List<Option> options() {
            final List<Option> out = new ArrayList<>();
            if (master != null) out.add(master);
            for (Section s : sections) out.addAll(s.options());
            out.addAll(advanced);
            return out;
        }
    }

    public static final String PRESETS = "presets";

    public static final String WELCOME = "welcome";

    public record News(String key, List<String> points) {
        public Component title() {
            return Component.translatable("dynamicwaters.gui.news." + key);
        }

        public Component lead(String point) {
            final String k = "dynamicwaters.gui.news." + key + "." + point;
            return net.minecraft.locale.Language.getInstance().has(k) ? Component.translatable(k) : null;
        }

        public Component text(String point) {
            return Component.translatable("dynamicwaters.gui.news." + key + "." + point + ".desc");
        }
    }

    private DWConfigCategories() {
    }

    public static List<News> news() {
        return List.of(
                new News("before", List.of("world", "length", "tunnels")),
                new News("rivers", List.of("streams", "heads", "falls", "lakes", "caves", "tunnels")),
                new News("mods", List.of("create", "dh", "biomes", "versions")),
                new News("speed", List.of("load", "colour", "search", "server")),
                new News("fixes", List.of("packs", "message", "boats", "bed", "ice", "rims", "ends", "villages", "dams")));
    }

    private static boolean realistic() {
        return Config.LOWLAND_RIVER_STYLE.get() == Config.LowlandRiverStyle.REALISTIC;
    }

    private static boolean caveTunnels() {
        return Config.MOUNTAIN_RIVER_TUNNELS.get() || Config.newRiverTunnels();
    }

    private static boolean terraced() {
        return Config.LOWLAND_RIVER_LEVELS.get() == Config.LowlandRiverLevels.TERRACED;
    }

    public static List<Category> all() {
        final BooleanSupplier always = () -> true;
        final BooleanSupplier lowland = () -> Config.normalRiverMode() != Config.NormalRiverMode.NONE;
        final BooleanSupplier mountain = Config.ENABLE_watersheds::get;

        final BooleanSupplier mixedCut = () -> Config.LOWLAND_RIVER_VALLEY.get() != Config.LowlandValley.GORGE
                && Config.LOWLAND_RIVER_VALLEY.get() != Config.LowlandValley.VALLEY;
        final BooleanSupplier cutByHeight = () -> mixedCut.getAsBoolean() && Config.LOWLAND_CUT_BY.get() == Config.LowlandCutBy.HEIGHT;
        return List.of(
                new Category(WELCOME, Group.TOP, Items.HEART_OF_THE_SEA, null, always, List.of(), List.of()),
                new Category(PRESETS, Group.TOP, Items.MAP, null, always, List.of(), List.of()),

                new Category("lowlandRivers", Group.WORLD, Items.WATER_BUCKET, chunks(Config.NORMAL_RIVER_MODE, "normalRiverMode"),
                        lowland, List.of(
                        section(null,
                                chunks(Config.NORMAL_RIVER_DENSITY, "normalRiverDensity"),
                                world(Config.LOWLAND_RIVER_STYLE, "lowlandRiverStyle"),
                                world(Config.LOWLAND_RIVER_LENGTH, "lowlandRiverLength"),
                                world(Config.LOWLAND_RIVER_WIDTH, "lowlandRiverWidth").unit("x"),
                                world(Config.LOWLAND_RIVER_DEPTH, "lowlandRiverDepth").unit("x")),
                        section("longRivers",
                                world(Config.LONG_RIVERS, "longRivers").needs(DWConfigCategories::realistic),
                                world(Config.LONG_RIVER_SHAPES, "longRiverShapes")
                                        .needs(() -> realistic() && Config.LONG_RIVERS.get() != Config.LongRivers.OFF)),
                        section("heights",
                                world(Config.LOWLAND_RIVER_LEVELS, "lowlandRiverLevels"),
                                world(Config.LOWLAND_RIVER_GORGES, "lowlandRiverGorges").unit("%").needs(DWConfigCategories::terraced),
                                world(Config.LOWLAND_RIVER_VALLEY, "lowlandRiverValley")),
                        section("extras",
                                chunks(Config.RIVER_SPLITS, "riverSplits"),
                                world(Config.RIVER_BRAIDS, "riverBraids").needs(DWConfigCategories::realistic),
                                chunks(Config.DELTA_INLAND_REACH, "deltaInlandReach"))),
                        List.of(
                                world(Config.LOWLAND_RIVER_CLIMB, "lowlandRiverClimb").needs(DWConfigCategories::realistic),
                                world(Config.LOWLAND_CUT_BY, "lowlandRiverCutBy").needs(mixedCut),
                                world(Config.LOWLAND_VALLEY_BELOW, "lowlandValleyBelow").unit("y").needs(cutByHeight),
                                world(Config.LOWLAND_TUNNEL_ABOVE, "lowlandTunnelAbove").unit("y").needs(cutByHeight))),

                new Category("mountainRivers", Group.WORLD, Items.STONE, chunks(Config.ENABLE_watersheds, "enableWatersheds"),
                        mountain, List.of(
                        section(null,
                                chunks(Config.MOUNTAIN_RIVER_SYSTEMS, "mountainRiverSystems"),
                                chunks(Config.MOUNTAIN_RIVER_DENSITY, "mountainRiverDensity"),
                                chunks(Config.MOUNTAIN_STREAMS, "mountainStreams"),
                                world(Config.MOUNTAIN_RIVER_WIDTH, "mountainRiverWidth").unit("x"),
                                world(Config.MOUNTAIN_RIVER_DEPTH, "mountainRiverDepth").unit("x")),
                        section("banksAndIslands",
                                chunks(Config.MOUNTAIN_RIVER_ISLANDS, "mountainRiverIslands"),
                                chunks(Config.MOUNTAIN_RIVER_SHELF, "mountainRiverShelf"))),
                        List.of(
                                chunks(Config.MOUNTAIN_RIVER_MIN_LENGTH, "mountainRiverMinLength"),
                                chunks(Config.MOUNTAIN_RIVERS_INLAND, "mountainRiversInland"),
                                chunks(Config.MOUNTAIN_RIVER_BIOME, "mountainRiverBiome"))),

                new Category("waterfalls", Group.WORLD, Items.BLUE_ICE, null, always, List.of(
                        section("mountain",
                                chunks(Config.MOUNTAIN_RIVER_WATERFALLS, "mountainRiverWaterfalls").needs(mountain),
                                chunks(Config.MOUNTAIN_TALL_FALLS, "mountainTallFalls").needs(mountain),
                                chunks(Config.MOUNTAIN_TALL_FALL_MAX, "mountainTallFallMax")
                                        .needs(() -> mountain.getAsBoolean() && Config.MOUNTAIN_TALL_FALLS.get() != Config.TallFalls.NEVER),
                                chunks(Config.WATERFALL_CAVES, "waterfallCaves").needs(mountain)),
                        section("lowland",
                                world(Config.LOWLAND_RIVER_RAPIDS, "lowlandRiverRapids").unit("%").needs(DWConfigCategories::terraced)),
                        section("spray",
                                chunks(Config.WATERFALL_SPRAY_ZONE, "waterfallSprayZone"),
                                chunks(Config.WATERFALL_SPRAY_REACH, "waterfallSprayReach").unit("x").needs(Config.WATERFALL_SPRAY_ZONE::get),
                                chunks(Config.WATERFALL_SPRAY_DENSITY, "waterfallSprayDensity").unit("x")
                                        .needs(Config.WATERFALL_SPRAY_ZONE::get))),
                        List.of()),

                new Category("tunnels", Group.WORLD, Items.POINTED_DRIPSTONE, null, always, List.of(
                        section("mountain",
                                chunks(Config.MOUNTAIN_RIVER_TUNNELS, "mountainRiverTunnels"),
                                chunks(Config.MOUNTAIN_TUNNEL_FREQUENCY, "mountainTunnelFrequency").needs(Config.MOUNTAIN_RIVER_TUNNELS::get),
                                chunks(Config.MOUNTAIN_TUNNEL_HEIGHT, "mountainTunnelHeight").needs(DWConfigCategories::caveTunnels)),
                        section("lowland",
                                chunks(Config.LOWLAND_RIVER_TUNNELS, "lowlandRiverTunnels"),
                                chunks(Config.NORMAL_RIVER_CANYON_HEIGHT, "normalRiverCanyonHeight").unit("y")
                                        .needs(Config::oldRiverTunnels),
                                chunks(Config.NORMAL_TUNNEL_HEIGHT, "normalTunnelHeight").needs(Config::oldRiverTunnels))),
                        List.of(
                                chunks(Config.MOUNTAIN_TUNNEL_LENGTH, "mountainTunnelLength").needs(Config.MOUNTAIN_RIVER_TUNNELS::get),
                                chunks(Config.MOUNTAIN_TUNNEL_DEPTH, "mountainTunnelDepth").needs(Config.MOUNTAIN_RIVER_TUNNELS::get),
                                chunks(Config.MOUNTAIN_TUNNEL_LEDGE, "mountainTunnelLedge").needs(DWConfigCategories::caveTunnels),
                                chunks(Config.NORMAL_TUNNEL_LEDGE, "normalTunnelLedge").needs(Config::oldRiverTunnels),
                                chunks(Config.NORMAL_TUNNEL_PILLARS, "normalTunnelPillars").needs(Config::oldRiverTunnels),
                                chunks(Config.NORMAL_TUNNEL_FORMATIONS, "normalTunnelFormations").needs(Config::oldRiverTunnels))),

                new Category("lakes", Group.WORLD, Items.LILY_PAD, null, always, List.of(
                        section("mountainLakes",
                                chunks(Config.ENABLE_MOUNTAIN_LAKES, "enableMountainLakes"),
                                chunks(Config.LAKE_DENSITY, "lakeDensity").needs(Config.ENABLE_MOUNTAIN_LAKES::get)),
                        section("riverLakes",
                                world(Config.LOWLAND_HEAD_LAKES, "lowlandRiverHeadLakes"),
                                chunks(Config.OXBOW_LAKES, "oxbowLakes"))),
                        List.of(chunks(Config.LAKE_BIOME, "lakeBiome"))),

                new Category("shores", Group.WORLD, Items.GRAVEL, null, always, List.of(
                        section("banks",
                                chunks(Config.RIVERBANK_PALETTES, "riverbankPalettes"),
                                chunks(Config.RIVER_BEACHES, "riverBeaches"),
                                chunks(Config.RAGGED_SHORES, "raggedShores").needs(Config.RIVER_BEACHES::get)),
                        section("bed",
                                chunks(Config.RIVER_SHALLOWS, "riverShallows"),
                                chunks(Config.RIVER_FORDS, "riverFords"),
                                chunks(Config.RIVER_BOULDERS, "riverBoulders"),
                                chunks(Config.RIVER_FALLEN_LOGS, "riverFallenLogs"),
                                chunks(Config.RIVER_ARCHES, "riverArches"))),
                        List.of()),

                new Category("plants", Group.WORLD, Items.FERN, null, always, List.of(
                        section("inWater", chunks(Config.WATER_PLANTS, "waterPlants")),
                        section("onBanks",
                                chunks(Config.RIVERBANK_PLANTS, "riverbankPlants").needs(Config.RIVER_BEACHES::get),
                                chunks(Config.RIVERBANK_PLANT_DENSITY, "riverbankPlantDensity").unit("x")
                                        .needs(() -> Config.RIVER_BEACHES.get() && Config.RIVERBANK_PLANTS.get()),
                                chunks(Config.RIVERBANK_OWN_PLANTS, "riverbankOwnPlants")
                                        .needs(() -> Config.RIVER_BEACHES.get() && Config.RIVERBANK_PLANTS.get()))),
                        List.of()),

                new Category("flow", Group.WATER, Items.OAK_BOAT, null, always, List.of(
                        section("how",
                                now(Config.REALISTIC_CURRENT, "realisticCurrent"),
                                now(Config.LIVING_CURRENT, "livingCurrent"),
                                now(Config.WATERFALL_CURRENTS, "waterfallCurrents"),
                                now(Config.RIVER_PLUMES, "riverPlumes")),
                        section("carries",
                                now(Config.PLAYER_SPEED, "playerSpeed").unit("x"),
                                now(Config.ITEM_SPEED, "itemSpeed").unit("x"),
                                now(Config.ANIMAL_SPEED, "animalSpeed").unit("x"),
                                now(Config.CREATE_WATER_WHEELS, "createWaterWheels")),
                        section("weather",
                                now(Config.RAIN_CURRENT_BOOST, "rainCurrentBoost").unit("+%"),
                                now(Config.STORM_CURRENT_BOOST, "stormCurrentBoost").unit("+%"))),
                        List.of(
                                now(Config.WATER_MOB_SPEED, "waterMobSpeed").unit("x"),
                                now(Config.SABLE_SHIP_SPEED, "sableShipSpeed").unit("x"),
                                now(Config.DEFAULT_SPEED, "defaultSpeed").unit("x"),
                                now(Config.CURRENT_WOBBLE, "currentWobble"),
                                now(Config.VANILLA_RIVER_FLOW, "vanillaRiverFlow"))),

                new Category("visuals", Group.WATER, Items.PAINTING, null, always, List.of(
                        section("colour",
                                now(Config.ENABLE_RIVER_VISUAL_FLOW, "enableRiverVisualFlow"),
                                now(Config.RIVER_WATER_COLOR, "riverWaterColor"),
                                now(Config.MUDDY_RAIN_RIVERS, "muddyRainRivers"),
                                now(Config.CLEAR_RIVER_WATER, "clearRiverWater")),
                        section("ice",
                                now(Config.MOUNTAIN_RIVER_ICE, "mountainRiverIce"),
                                now(Config.RIVER_ICE_FLOES, "riverIceFloes"),
                                now(Config.SEASONAL_ICE_FLOES, "seasonalIceFloes"),
                                now(Config.SPRING_THAW, "springThaw"))),
                        List.of(now(Config.BUILT_IN_WATER_COLORS, "builtInWaterColors"))),

                new Category("effects", Group.WATER, Items.GLOWSTONE_DUST, null, always, List.of(
                        section("foam",
                                now(Config.ENABLE_RIVER_FOAM, "enableRiverFoam"),
                                now(Config.RIVER_FOAM_AMOUNT, "riverFoamAmount").unit("%")
                                        .needs(() -> Config.ENABLE_RIVER_FOAM.get() || Config.OLD_RIVER_PARTICLES.get()),
                                now(Config.ENABLE_RIVER_MIST, "enableRiverMist"),
                                now(Config.RIVER_MIST_AMOUNT, "riverMistAmount").unit("%").needs(Config.ENABLE_RIVER_MIST::get)),
                        section("sounds",
                                now(Config.ENABLE_RIVER_SOUND, "enableRiverSound"),
                                now(Config.RIVER_SOUND_VOLUME, "riverSoundVolume").unit("%").needs(Config.ENABLE_RIVER_SOUND::get))),
                        List.of(
                                now(Config.RIVER_BANK_SPRAY, "riverBankSpray").needs(Config.ENABLE_RIVER_MIST::get),
                                now(Config.OLD_RIVER_PARTICLES, "oldRiverParticles").needs(() -> !Config.ENABLE_RIVER_FOAM.get()))),

                new Category("performance", Group.MOD, Items.CLOCK, null, always, List.of(
                        section(null,
                                chunks(Config.MOUNTAIN_RIVER_REACH, "mountainRiverReach").needs(mountain),
                                now(Config.DISTANT_HORIZONS_RIVERS, "distantHorizonsRivers"),
                                chunks(Config.DISABLE_TECTONIC_UNDERGROUND_RIVERS, "disableTectonicUndergroundRivers"))),
                        List.of()),

                new Category("general", Group.MOD, Items.COMPASS, null, always, List.of(
                        section("menu",
                                now(Config.SHOW_MAIN_MENU_BUTTON, "showMainMenuButton"),
                                now(Config.CUSTOM_MAIN_MENU_PANORAMA, "customMainMenuPanorama")),
                        section("messages",
                                now(Config.SHOW_WELCOME_MESSAGE, "showWelcomeMessage"),
                                now(Config.PRESET_QUESTION, "presetQuestion"),
                                now(Config.RIVER_QUESTIONS, "riverQuestions"))),
                        List.of()));
    }

    static Component presetName(TerrainPreset preset) {
        return Component.translatable("dynamicwaters.gui.presets." + preset.name());
    }

    static Component presetChanges(TerrainPreset preset) {
        final net.minecraft.network.chat.MutableComponent out = Component.empty();
        for (TerrainPreset.Setting<?> s : preset.settings) {
            final String enumName = s.to().getDeclaringClass().getSimpleName();
            final Component label = Component.translatable("dynamicwaters.configuration." + s.key());
            if (!out.getSiblings().isEmpty()) out.append("\n");
            out.append(Component.literal("• ").append(label).append(": ").withStyle(ChatFormatting.GRAY));
            if (!s.set()) {
                out.append(enumStatusShort(enumName, s.value().get()).copy().withStyle(ChatFormatting.GRAY))
                        .append(Component.literal(" → ").withStyle(ChatFormatting.GRAY));
            }
            out.append(enumStatusShort(enumName, s.to()));
        }
        return out;
    }

    static Component enumStatusShort(String enumName, Enum<?> value) {
        final String full = enumStatus(enumName, value).getString();
        final int paren = full.indexOf(" (");
        return Component.literal(paren > 0 ? full.substring(0, paren) : full).withStyle(ChatFormatting.AQUA);
    }

    static Component enumStatus(String enumName, Enum<?> value) {
        final String key = "dynamicwaters.configuration." + enumName + "." + value.name();
        return net.minecraft.locale.Language.getInstance().has(key)
                ? Component.translatable(key).withStyle(ChatFormatting.AQUA)
                : Component.literal(value.name()).withStyle(ChatFormatting.AQUA);
    }
}
