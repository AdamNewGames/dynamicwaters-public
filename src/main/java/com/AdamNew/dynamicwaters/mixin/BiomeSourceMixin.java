package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.HydrologyManager;
import com.AdamNew.dynamicwaters.terrain.PointMemo;
import com.mojang.datafixers.util.Pair;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BiomeSource.class)
public class BiomeSourceMixin {
    @Unique
    private static final ThreadLocal<Boolean> DYNAMICWATERS_WAS_GENERATING = new ThreadLocal<>();
    @Unique
    private static final ThreadLocal<Boolean> DYNAMICWATERS_LOCATE_WAS_GENERATING = new ThreadLocal<>();

    @Inject(method = "findBiomeHorizontal(IIIIILjava/util/function/Predicate;Lnet/minecraft/util/RandomSource;ZLnet/minecraft/world/level/biome/Climate$Sampler;)Lcom/mojang/datafixers/util/Pair;",
            at = @At("HEAD"))
    private void dynamicwaters$searchWithoutRivers(int x, int y, int z, int radius, int step, Predicate<Holder<Biome>> wanted,
            net.minecraft.util.RandomSource random, boolean absolute, Climate.Sampler sampler,
            CallbackInfoReturnable<Pair<BlockPos, Holder<Biome>>> info) {
        DYNAMICWATERS_WAS_GENERATING.set(HydrologyManager.isGeneratingRivers());
        HydrologyManager.setGeneratingRivers(true);
        PointMemo.open(sampler);
    }

    @Inject(method = "findBiomeHorizontal(IIIIILjava/util/function/Predicate;Lnet/minecraft/util/RandomSource;ZLnet/minecraft/world/level/biome/Climate$Sampler;)Lcom/mojang/datafixers/util/Pair;",
            at = @At("RETURN"))
    private void dynamicwaters$searchDone(CallbackInfoReturnable<Pair<BlockPos, Holder<Biome>>> info) {
        PointMemo.close();
        HydrologyManager.setGeneratingRivers(Boolean.TRUE.equals(DYNAMICWATERS_WAS_GENERATING.get()));
        DYNAMICWATERS_WAS_GENERATING.remove();
    }

    @Inject(method = "findClosestBiome3d", at = @At("HEAD"))
    private void dynamicwaters$locate(BlockPos pos, int radius, int horizontalStep, int verticalStep,
            Predicate<Holder<Biome>> wanted, Climate.Sampler sampler, LevelReader level,
            CallbackInfoReturnable<Pair<BlockPos, Holder<Biome>>> info) {
        DYNAMICWATERS_LOCATE_WAS_GENERATING.set(HydrologyManager.isGeneratingRivers());
        if (!dynamicwaters$wantsRiver(wanted, level)) HydrologyManager.setGeneratingRivers(true);
        PointMemo.open(sampler);
    }

    @Inject(method = "findClosestBiome3d", at = @At("RETURN"))
    private void dynamicwaters$located(CallbackInfoReturnable<Pair<BlockPos, Holder<Biome>>> info) {
        PointMemo.close();
        HydrologyManager.setGeneratingRivers(Boolean.TRUE.equals(DYNAMICWATERS_LOCATE_WAS_GENERATING.get()));
        DYNAMICWATERS_LOCATE_WAS_GENERATING.remove();
    }

    @Unique
    private boolean dynamicwaters$wantsRiver(Predicate<Holder<Biome>> wanted, LevelReader level) {
        try {
            final Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
            if (biomes.getHolder(Biomes.RIVER).map(wanted::test).orElse(false)
                    || biomes.getHolder(Biomes.FROZEN_RIVER).map(wanted::test).orElse(false)) {
                return true;
            }
            if ((Object) this instanceof com.AdamNew.dynamicwaters.RiverBiomeSource source) {
                for (Holder<Biome> own : source.dynamicwaters$riverBiomes().own()) {
                    if (wanted.test(own)) return true;
                }
            }
            for (Holder<Biome> biome : ((BiomeSource) (Object) this).possibleBiomes()) {
                if (com.AdamNew.dynamicwaters.RiverBiomeRules.gives(biome) && wanted.test(biome)) return true;
            }
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }
}
