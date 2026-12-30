package com.AdamNew.dynamicwaters.terrain;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.HydrologyManager;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

public final class RiverChance {
    private static final int GRID = 64;
    private static final int PATCH = 192;
    private static final int CACHE_LIMIT = 200_000;

    public enum Kind {
        LOWLAND("lowland"), MOUNTAIN("mountain"), LAKES("lakes");

        public final String word;

        Kind(String word) {
            this.word = word;
        }
    }

    public record Rule(List<String> biomes, float[] chances) implements BiomeRule {
        public float chance(Kind kind) {
            return chances[kind.ordinal()];
        }

        @Override
        public String text() {
            final StringBuilder s = new StringBuilder(String.join(" ", biomes)).append(" ->");
            for (Kind k : Kind.values()) {
                if (k.ordinal() > 0) s.append(',');
                s.append(' ').append(k.word).append(' ').append(number(chances[k.ordinal()]));
            }
            return s.toString();
        }

        public static Rule parse(String text) {
            final int arrow = text.indexOf("->");
            if (arrow < 0) return null;
            final List<String> biomes = new ArrayList<>();
            for (String b : text.substring(0, arrow).trim().split("\\s+")) {
                if (!b.isEmpty()) biomes.add(b);
            }
            if (biomes.isEmpty()) return null;
            final float[] chances = { 1.0f, 1.0f, 1.0f };
            for (String part : text.substring(arrow + 2).split(",")) {
                final String[] w = part.trim().split("\\s+");
                if (w.length != 2) continue;
                for (Kind k : Kind.values()) {
                    if (!k.word.equals(w[0].toLowerCase(Locale.ROOT))) continue;
                    try {
                        chances[k.ordinal()] = Mth.clamp(Float.parseFloat(w[1]), 0.0f, 1.0f);
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            return new Rule(List.copyOf(biomes), chances);
        }

        private static String number(float v) {
            final float r = Math.round(v * 100.0f) / 100.0f;
            return r == Math.rint(r) ? Integer.toString((int) r) : Float.toString(r);
        }
    }

    private record Compiled(BiomeList biomes, float[] chances) {
    }

    private record Rules(List<? extends String> from, List<Compiled> rules) {
    }

    private static volatile Rules RULES = new Rules(null, List.of());
    private static final ConcurrentHashMap<Long, float[]> GRID_CHANCE = new ConcurrentHashMap<>();
    private static final float[] ANYWHERE = { 1.0f, 1.0f, 1.0f };

    private RiverChance() {
    }

    private static List<Compiled> rules() {
        final List<? extends String> config = Config.BIOME_WATER_CHANCE.get();
        final Rules known = RULES;
        if (known.from() == config) return known.rules();
        final List<Compiled> out = new ArrayList<>();
        for (String entry : config) {
            final Rule r = Rule.parse(entry);
            if (r != null) out.add(new Compiled(BiomeList.of(r.biomes()), r.chances()));
        }
        RULES = new Rules(config, List.copyOf(out));
        GRID_CHANCE.clear();
        return out;
    }

    public static boolean any(Kind kind) {
        for (Compiled r : rules()) {
            if (r.chances()[kind.ordinal()] < 1.0f) return true;
        }
        return false;
    }

    public static double at(double x, double z, Kind kind, ChunkGenerator generator, RandomState randomState) {
        final List<Compiled> rules = rules();
        if (rules.isEmpty() || generator == null || randomState == null) return 1.0;
        final int k = kind.ordinal();
        final double fx = x / GRID, fz = z / GRID;
        final int i = Mth.floor(fx), j = Mth.floor(fz);
        final double tx = fx - i, tz = fz - j;
        return Mth.lerp(tz, Mth.lerp(tx, gridChance(i, j, rules, generator, randomState)[k],
                        gridChance(i + 1, j, rules, generator, randomState)[k]),
                Mth.lerp(tx, gridChance(i, j + 1, rules, generator, randomState)[k],
                        gridChance(i + 1, j + 1, rules, generator, randomState)[k]));
    }

    public static boolean lowlandAllows(double x, double z, long seed, ChunkGenerator generator, RandomState randomState) {
        final double chance = at(x, z, Kind.LOWLAND, generator, randomState);
        if (chance >= 1.0) return true;
        if (chance <= 0.0) return false;
        final int px = Mth.floor(x / PATCH), pz = Mth.floor(z / PATCH);
        long h = seed ^ 0x5851F42D4C957F2DL ^ (px * 0x9E3779B97F4A7C15L) ^ (pz * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ (h >>> 31)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 29)) * 0x94D049BB133111EBL;
        h ^= h >>> 32;
        return ((h >>> 40) * 0x1.0p-24) < chance;
    }

    private static float[] gridChance(int gi, int gj, List<Compiled> rules, ChunkGenerator generator, RandomState randomState) {
        final long key = ((long) gi << 32) ^ (gj & 0xFFFFFFFFL);
        final float[] known = GRID_CHANCE.get(key);
        if (known != null) return known;
        final int x = gi * GRID, z = gj * GRID;
        final int ground = CoarseHeightField.sample(Math.floorDiv(x, CoarseHeightField.CELL_SIZE),
                Math.floorDiv(z, CoarseHeightField.CELL_SIZE), generator, randomState);

        final boolean was = HydrologyManager.isGeneratingRivers();
        HydrologyManager.setGeneratingRivers(true);
        float[] chances = ANYWHERE;
        try {
            final Holder<Biome> biome = PointMemo.biome(generator, QuartPos.fromBlock(x),
                    QuartPos.fromBlock(Math.max(ground, HydrologyManager.getSeaLevel())), QuartPos.fromBlock(z),
                    randomState);
            for (Compiled r : rules) {
                if (r.biomes().test(biome)) {
                    chances = r.chances();
                    break;
                }
            }
        } finally {
            HydrologyManager.setGeneratingRivers(was);
        }
        if (GRID_CHANCE.size() >= CACHE_LIMIT) GRID_CHANCE.clear();
        GRID_CHANCE.put(key, chances);
        return chances;
    }

    public static void clearCaches() {
        GRID_CHANCE.clear();
    }
}
