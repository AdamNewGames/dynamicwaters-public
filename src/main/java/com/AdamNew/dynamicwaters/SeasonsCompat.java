package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.platform.Platform;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.ref.WeakReference;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

public final class SeasonsCompat {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static final MethodHandles.Lookup LOOKUP = MethodHandles.publicLookup();

    private static final int LAND_REACH = 24;

    private SeasonsCompat() {
    }

    private static final boolean SERENE = Platform.isModLoaded("sereneseasons");
    private static volatile boolean sereneChecked;
    private static volatile MethodHandle sereneState;
    private static MethodHandle sereneSub, sereneTropical;

    private static boolean serene() {
        if (!SERENE) return false;
        if (!sereneChecked) {
            synchronized (SeasonsCompat.class) {
                if (!sereneChecked) {
                    try {
                        final Class<?> helper = Class.forName("sereneseasons.api.season.SeasonHelper");
                        final Class<?> state = Class.forName("sereneseasons.api.season.ISeasonState");
                        final Class<?> sub = Class.forName("sereneseasons.api.season.Season$SubSeason");
                        sereneSub = LOOKUP.findVirtual(state, "getSubSeason", MethodType.methodType(sub));
                        sereneTropical = LOOKUP.findStatic(helper, "usesTropicalSeasons",
                                MethodType.methodType(boolean.class, Holder.class));
                        sereneState = LOOKUP.findStatic(helper, "getSeasonState", MethodType.methodType(state, Level.class));
                    } catch (Throwable t) {
                        sereneState = null;
                        LOG.warn("Dynamic Waters: Serene Seasons' API not as expected, its seasons are ignored: {}", t.toString());
                    }
                    sereneChecked = true;
                }
            }
        }
        return sereneState != null;
    }

    private static final boolean ECLIPTIC = Platform.isModLoaded("eclipticseasons");
    private static volatile boolean eclipticChecked;
    private static volatile Object ecliptic;
    private static MethodHandle eclipticEnabled, eclipticSub, eclipticTerm, eclipticSnowTerm, eclipticMaySnow,
            eclipticWeather;

    private static Object eclipticColdest;

    private static boolean ecliptic() {
        if (!ECLIPTIC) return false;
        if (!eclipticChecked) {
            synchronized (SeasonsCompat.class) {
                if (!eclipticChecked) {
                    try {
                        final Class<?> api = Class.forName("com.teamtea.eclipticseasons.api.EclipticSeasonsApi");
                        final Class<?> sub = Class.forName("com.teamtea.eclipticseasons.api.constant.solar.Season$Sub");
                        final Class<?> term = Class.forName("com.teamtea.eclipticseasons.api.constant.solar.SolarTerm");
                        final Class<?> snowTerm = Class.forName("com.teamtea.eclipticseasons.api.constant.climate.ISnowTerm");
                        eclipticEnabled = LOOKUP.findVirtual(api, "isSeasonEnabled", MethodType.methodType(boolean.class, Level.class));
                        eclipticSub = LOOKUP.findVirtual(api, "getSubSeason", MethodType.methodType(sub, Level.class));
                        eclipticTerm = LOOKUP.findVirtual(api, "getSolarTerm", MethodType.methodType(term, Level.class));
                        eclipticSnowTerm = LOOKUP.findStatic(term, "getSnowTerm", MethodType.methodType(snowTerm, Biome.class));
                        eclipticMaySnow = LOOKUP.findVirtual(snowTerm, "maySnow", MethodType.methodType(boolean.class, term));
                        eclipticWeather = LOOKUP.findVirtual(api, "getCurrentPrecipitationAt",
                                MethodType.methodType(Biome.Precipitation.class, Level.class, BlockPos.class));
                        eclipticColdest = coldest(term);
                        ecliptic = LOOKUP.findStatic(api, "getInstance", MethodType.methodType(api)).invoke();
                        LOG.info("Dynamic Waters: Ecliptic Seasons found, its winters bring ice down the rivers.");
                    } catch (Throwable t) {
                        ecliptic = null;
                        LOG.warn("Dynamic Waters: Ecliptic Seasons' API not as expected, its seasons are ignored: {}", t.toString());
                    }
                    eclipticChecked = true;
                }
            }
        }
        return ecliptic != null;
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static Object coldest(Class<?> term) {
        return Enum.valueOf((Class) term, "GREATER_COLD");
    }

    private static void eclipticBroke(Throwable t) {
        if (ecliptic == null) return;
        ecliptic = null;
        LOG.warn("Dynamic Waters: Ecliptic Seasons' season could not be read, its seasons are ignored: {}", t.toString());
    }

    private static boolean eclipticOn(Level level) throws Throwable {
        if (!ecliptic()) return false;
        final Object api = ecliptic;
        return api != null && (boolean) eclipticEnabled.invoke(api, level);
    }

    public static String subSeason(Level level) {
        if (serene()) {
            try {
                final Object state = sereneState.invoke(level);
                final Object sub = state == null ? null : sereneSub.invoke(state);
                return sub instanceof Enum<?> e ? e.name() : null;
            } catch (Throwable t) {
                sereneState = null;
                LOG.warn("Dynamic Waters: Serene Seasons' season could not be read, its seasons are ignored: {}", t.toString());
                return null;
            }
        }
        try {
            if (!eclipticOn(level)) return null;
            final Object sub = eclipticSub.invoke(ecliptic, level);
            return sub instanceof Enum<?> e ? e.name() : null;
        } catch (Throwable t) {
            eclipticBroke(t);
            return null;
        }
    }

    public static boolean iceSeason(Level level) {
        if (!Config.SEASONAL_ICE_FLOES.get()) return false;
        final String sub = subSeason(level);
        return sub != null && sub.endsWith("_WINTER");
    }

    public static boolean iceSeasonAt(Level level, BlockPos pos) {
        return iceSeason(level) && landWintry(level, pos, solarTerm(level));
    }

    private static boolean landWintry(Level level, BlockPos pos, Object term) {
        boolean land = false;
        for (int k = 0; k < 5; k++) {
            final BlockPos at = k == 0 ? pos : pos.offset(k == 1 ? LAND_REACH : k == 2 ? -LAND_REACH : 0, 0,
                    k == 3 ? LAND_REACH : k == 4 ? -LAND_REACH : 0);
            final Holder<Biome> biome = level.getBiome(at);
            if (biome.is(BiomeTags.IS_RIVER) || RiverBiomeRules.gives(biome) || biome.is(BiomeTags.IS_OCEAN)) continue;
            if (!wintry(biome, term)) return false;
            land = true;
        }
        return land || wintry(level.getBiome(pos), term);
    }

    private static Object solarTerm(Level level) {
        if (serene()) return null;
        try {
            return eclipticOn(level) ? eclipticTerm.invoke(ecliptic, level) : null;
        } catch (Throwable t) {
            eclipticBroke(t);
            return null;
        }
    }

    private static boolean wintry(Holder<Biome> biome, Object term) {
        if (!biome.value().hasPrecipitation()) return false;
        if (term != null) {
            try {
                return (boolean) eclipticMaySnow.invoke(eclipticSnowTerm.invoke(biome.value()), term);
            } catch (Throwable t) {
                eclipticBroke(t);
                return biome.value().getBaseTemperature() <= 0.8F;
            }
        }
        if (serene()) {
            try {
                return !(boolean) sereneTropical.invoke(biome);
            } catch (Throwable t) {
                return biome.value().getBaseTemperature() <= 0.8F;
            }
        }
        return biome.value().getBaseTemperature() <= 0.8F;
    }

    public static final double THAW_PACE = 1.35;

    private static final int THAW_SEASON_TICKS = 40;

    private static final int THAW_CELL = 32;
    private static final int THAW_CELLS_KEPT = 16384;

    private record ThawSeen(WeakReference<Level> level, long until, boolean on) {
    }

    private record ThawLand(WeakReference<Level> level, ConcurrentHashMap<Long, Boolean> cells) {
    }

    private static volatile ThawSeen thawClient = new ThawSeen(new WeakReference<>(null), 0L, false);
    private static volatile ThawSeen thawServer = thawClient;
    private static volatile ThawLand landClient = new ThawLand(new WeakReference<>(null), new ConcurrentHashMap<>());
    private static volatile ThawLand landServer = new ThawLand(new WeakReference<>(null), new ConcurrentHashMap<>());

    public static boolean thawSeason(Level level) {
        if (!SERENE && !ECLIPTIC || level == null) return false;
        final boolean client = level.isClientSide();
        final ThawSeen seen = client ? thawClient : thawServer;
        final long now = level.getGameTime();
        if (seen.level().get() == level && now < seen.until() && now >= seen.until() - THAW_SEASON_TICKS) return seen.on();
        boolean on;
        try {
            on = Config.SPRING_THAW.get() && "EARLY_SPRING".equals(subSeason(level));
        } catch (IllegalStateException notLoadedYet) {
            on = false;
        }
        final ThawSeen fresh = new ThawSeen(new WeakReference<>(level), now + THAW_SEASON_TICKS, on);
        if (client) thawClient = fresh;
        else thawServer = fresh;
        return on;
    }

    public static boolean thawAt(Level level, int x, int y, int z) {
        return thawSeason(level) && thawLand(level, x, y, z);
    }

    public static double thawPace(Level level, double x, int y, double z) {
        return thawAt(level, (int) Math.floor(x), y, (int) Math.floor(z)) ? THAW_PACE : 1.0;
    }

    private static boolean thawLand(Level level, int x, int y, int z) {
        final boolean client = level.isClientSide();
        ThawLand land = client ? landClient : landServer;
        if (land.level().get() != level) {
            land = new ThawLand(new WeakReference<>(level), new ConcurrentHashMap<>());
            if (client) landClient = land;
            else landServer = land;
        }
        final int cx = Math.floorDiv(x, THAW_CELL), cz = Math.floorDiv(z, THAW_CELL);
        final long key = ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
        final Boolean known = land.cells().get(key);
        if (known != null) return known;
        final Object coldest = serene() ? null : ecliptic() ? eclipticColdest : null;
        final boolean winter = landWintry(level,
                new BlockPos(cx * THAW_CELL + THAW_CELL / 2, y, cz * THAW_CELL + THAW_CELL / 2), coldest);
        if (land.cells().size() >= THAW_CELLS_KEPT) land.cells().clear();
        land.cells().put(key, winter);
        return winter;
    }

    public static Boolean raining(Level level, BlockPos pos) {
        try {
            if (!eclipticOn(level)) return null;
            return eclipticWeather.invoke(ecliptic, level, pos) == Biome.Precipitation.RAIN;
        } catch (Throwable t) {
            eclipticBroke(t);
            return null;
        }
    }
}
