package com.AdamNew.dynamicwaters;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;

public final class RiverBiomes {
    private final Holder<Biome> river, frozen;
    private final List<Pair<Climate.ParameterPoint, Holder<Biome>>> own;

    private RiverBiomes(Holder<Biome> river, Holder<Biome> frozen, List<Pair<Climate.ParameterPoint, Holder<Biome>>> own) {
        this.river = river;
        this.frozen = frozen;
        this.own = own;
    }

    public static RiverBiomes of(Iterable<Holder<Biome>> possible, List<Pair<Climate.ParameterPoint, Holder<Biome>>> points) {
        Holder<Biome> river = null, frozen = null;
        for (Holder<Biome> holder : possible) {
            if (holder.unwrapKey().isEmpty()) continue;
            final String path = holder.unwrapKey().get().location().getPath();
            if (river == null && path.equals("river")) {
                river = holder;
            } else if (frozen == null && path.equals("frozen_river")) {
                frozen = holder;
            }
        }

        final List<Pair<Climate.ParameterPoint, Holder<Biome>>> own = new ArrayList<>();
        boolean laid = false;
        for (Pair<Climate.ParameterPoint, Holder<Biome>> point : points) {
            if (point.getSecond().is(net.minecraft.world.level.biome.Biomes.RIVER)) {
                laid = true;
                break;
            }
            if (isRiver(point.getSecond())) own.add(point);
        }
        if (laid || own.isEmpty()) return new RiverBiomes(river, frozen, List.of());
        return new RiverBiomes(null, frozen, List.copyOf(own));
    }

    private static boolean isRiver(Holder<Biome> holder) {
        return holder.is(BiomeTags.IS_RIVER)
                || holder.unwrapKey().isPresent() && holder.unwrapKey().get().location().getPath().endsWith("_river");
    }

    public boolean none() {
        return river == null && own.isEmpty();
    }

    public boolean ownRivers() {
        return river == null && !own.isEmpty();
    }

    public Holder<Biome> river() {
        return river;
    }

    public Holder<Biome> frozen() {
        return frozen;
    }

    public List<Holder<Biome>> own() {
        final List<Holder<Biome>> biomes = new ArrayList<>(own.size());
        for (Pair<Climate.ParameterPoint, Holder<Biome>> point : own) {
            if (!biomes.contains(point.getSecond())) biomes.add(point.getSecond());
        }
        return biomes;
    }

    public Holder<Biome> at(Climate.TargetPoint here) {
        Holder<Biome> best = null;
        long least = Long.MAX_VALUE;
        for (Pair<Climate.ParameterPoint, Holder<Biome>> point : own) {
            final Climate.ParameterPoint p = point.getFirst();
            final long t = p.temperature().distance(here.temperature()), h = p.humidity().distance(here.humidity());
            final long c = p.continentalness().distance(here.continentalness()), e = p.erosion().distance(here.erosion());
            final long d = t * t + h * h + c * c + e * e + p.offset() * p.offset();
            if (d < least) {
                least = d;
                best = point.getSecond();
            }
        }
        return best;
    }
}
