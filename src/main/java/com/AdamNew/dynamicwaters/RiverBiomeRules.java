package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.mixin.BiomeSourceAccessor;
import com.AdamNew.dynamicwaters.mixin.ChunkGeneratorAccessor;
import com.AdamNew.dynamicwaters.terrain.BiomeRule;
import com.AdamNew.dynamicwaters.terrain.CoarseHeightField;
import com.AdamNew.dynamicwaters.terrain.PointMemo;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

public final class RiverBiomeRules {
    public record Rule(List<String> biomes, String river) implements BiomeRule {
        @Override
        public String text() {
            return String.join(" ", biomes) + " -> " + river;
        }

        public static Rule parse(String text) {
            final List<String> biomes = BiomeRule.biomesOf(text);
            if (biomes.isEmpty()) return null;
            final String river = text.substring(text.indexOf("->") + 2).trim();
            return river.isEmpty() || ResourceLocation.tryParse(river) == null ? null : new Rule(biomes, river);
        }
    }

    private static volatile Set<ResourceLocation> given = Set.of();

    private RiverBiomeRules() {
    }

    static List<Rule> rules() {
        final List<Rule> rules = new ArrayList<>();
        if (!Config.dynamicNormalRivers()) return rules;
        for (String entry : Config.RIVER_BIOMES.get()) {
            final Rule rule = Rule.parse(entry);
            if (rule != null) rules.add(rule);
        }
        return rules;
    }

    public static boolean gives(Holder<Biome> biome) {
        final Set<ResourceLocation> ids = given;
        return !ids.isEmpty() && biome.unwrapKey().isPresent() && ids.contains(biome.unwrapKey().get().location());
    }

    public static Holder<Biome> land(BiomeSource source, int qx, int qz, Climate.Sampler sampler) {
        final int cell = CoarseHeightField.CELL_SIZE;
        final int ground = CoarseHeightField.sample(Math.floorDiv(qx * 4 + 2, cell), Math.floorDiv(qz * 4 + 2, cell),
                HydrologyManager.getGlobalGenerator(), HydrologyManager.getGlobalRandomState());
        final boolean was = HydrologyManager.isGeneratingRivers();
        HydrologyManager.setGeneratingRivers(true);
        try {
            return PointMemo.biome(source, qx, Math.floorDiv(Math.max(ground + 2, HydrologyManager.getSeaLevel()), 4), qz, sampler);
        } finally {
            HydrologyManager.setGeneratingRivers(was);
        }
    }

    public static void prepare(MinecraftServer server) {
        given = Set.of();
        final ChunkGenerator generator = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).holders()
                .filter(h -> h.key().equals(LevelStem.OVERWORLD)).findFirst().map(h -> h.value().generator()).orElse(null);
        if (generator == null) return;
        final BiomeSource source = generator.getBiomeSource();
        final List<Rule> rules = rules();
        for (String entry : Config.RIVER_BIOMES.get()) {
            if (Rule.parse(entry) == null) LogUtils.getLogger().warn("[Dynamic Waters] riverBiomes: \"{}\" is no rule, it is left out", entry);
        }
        if (!rules.isEmpty()) {
            final Map<String, Holder<Biome>> named = new HashMap<>();
            for (Rule rule : rules) named.put(rule.river(), null);
            server.registryAccess().registryOrThrow(Registries.BIOME).holders()
                    .filter(h -> named.containsKey(h.key().location().toString()))
                    .forEach(h -> named.put(h.key().location().toString(), h));
            final List<Holder<Biome>> all = new ArrayList<>(source.possibleBiomes()), added = new ArrayList<>();
            named.forEach((id, biome) -> {
                if (biome == null) LogUtils.getLogger().warn("[Dynamic Waters] riverBiomes: there is no biome {} here", id);
                else if (!all.contains(biome)) added.add(biome);
            });
            if (!added.isEmpty()) add(generator, source, all, added);
            final Set<ResourceLocation> ids = new HashSet<>();
            for (Holder<Biome> biome : named.values()) {
                if (biome != null) ids.add(biome.unwrapKey().orElseThrow().location());
            }
            given = Set.copyOf(ids);
            LogUtils.getLogger().info("[Dynamic Waters] rivers take their biome by the land's: {} rules, {}", rules.size(), ids);
        }
        if (source instanceof RiverBiomeSource rivers) rivers.dynamicwaters$forgetRiverBiomes();
    }

    private static void add(ChunkGenerator generator, BiomeSource source, List<Holder<Biome>> all, List<Holder<Biome>> added) {
        final List<Object> entries = new ArrayList<>(all);
        List<FeatureSorter.StepFeatureData> order = null;
        for (Holder<Biome> biome : added) {
            entries.add(biome);
            try {
                order = order(generator, entries);
            } catch (IllegalStateException e) {
                entries.remove(entries.size() - 1);
                final List<HolderSet<PlacedFeature>> steps = features(generator, biome);
                for (int step = 0; step < steps.size(); step++) {
                    for (Holder<PlacedFeature> feature : steps.get(step)) entries.add(new Alone(step, feature));
                }
                order = order(generator, entries);
            }
        }
        final List<FeatureSorter.StepFeatureData> found = order;
        final Set<Holder<Biome>> possible = com.google.common.collect.ImmutableSet.<Holder<Biome>>builder().addAll(all).addAll(added).build();
        ((BiomeSourceAccessor) source).dynamicwaters$setPossibleBiomes(() -> possible);
        ((ChunkGeneratorAccessor) generator).dynamicwaters$setFeaturesPerStep(() -> found);
    }

    private record Alone(int step, Holder<PlacedFeature> feature) {
        List<HolderSet<PlacedFeature>> steps() {
            final List<HolderSet<PlacedFeature>> steps = new ArrayList<>();
            for (int i = 0; i < step; i++) steps.add(HolderSet.direct(List.of()));
            steps.add(HolderSet.direct(List.of(feature)));
            return steps;
        }
    }

    private static List<FeatureSorter.StepFeatureData> order(ChunkGenerator generator, List<Object> entries) {
        return FeatureSorter.buildFeaturesPerStep(entries,
                e -> e instanceof Alone one ? one.steps() : features(generator, (Holder<Biome>) e), true);
    }

    private static List<HolderSet<PlacedFeature>> features(ChunkGenerator generator, Holder<Biome> biome) {
        return ((ChunkGeneratorAccessor) generator).dynamicwaters$generationSettingsGetter().apply(biome).features();
    }
}
