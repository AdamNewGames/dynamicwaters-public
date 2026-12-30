package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.HydrologyManager;
import com.AdamNew.dynamicwaters.MainRivers;
import com.AdamNew.dynamicwaters.RiverBiomeSource;
import com.AdamNew.dynamicwaters.RiverBiomes;
import com.AdamNew.dynamicwaters.river.RiverContext;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MultiNoiseBiomeSource.class, priority = 800)
public class MultiNoiseBiomeSourceMixin implements RiverBiomeSource {
    @Unique
    private volatile RiverBiomes dynamicwaters$riverBiomes;

    @Shadow
    private Climate.ParameterList<Holder<Biome>> parameters() {
        throw new AssertionError();
    }

    @Override
    public RiverBiomes dynamicwaters$riverBiomes() {
        RiverBiomes found = dynamicwaters$riverBiomes;
        if (found == null) {
            found = RiverBiomes.of(((MultiNoiseBiomeSource) (Object) this).possibleBiomes(), parameters().values());
            dynamicwaters$riverBiomes = found;
        }
        return found;
    }

    @Override
    public void dynamicwaters$forgetRiverBiomes() {
        dynamicwaters$riverBiomes = null;
    }

    @Unique
    private static final float DYNAMICWATERS_FROZEN_BELOW = 0.15f;

    @Unique
    private static final int DYNAMICWATERS_FROZEN_REACH = 3;

    @Unique
    private static final double DYNAMICWATERS_BIOME_OUT = 2.0, DYNAMICWATERS_BIOME_CORE = 2.5,
            DYNAMICWATERS_BIOME_LEAST = 2.9, DYNAMICWATERS_BIOME_DRY = 1.0;

    @Unique
    private static final int DYNAMICWATERS_BIOME_TOP = 80;

    @Unique
    private static int dynamicwaters$riverReach(RiverContext info, double x, double z) {
        final double r = HydrologyManager.routeWaterRadius(info.edge(), x, z);
        if (r < DYNAMICWATERS_BIOME_DRY) return 0;
        final double d = info.distSq();
        if (d < Math.pow(Math.max(r - DYNAMICWATERS_BIOME_CORE, DYNAMICWATERS_BIOME_LEAST), 2.0)) return 2;
        return d < Math.pow(Math.max(r + DYNAMICWATERS_BIOME_OUT, DYNAMICWATERS_BIOME_LEAST), 2.0) ? 1 : 0;
    }

    @Unique
    private boolean dynamicwaters$grassBank(int x, int z, net.minecraft.world.level.biome.Climate.Sampler sampler) {
        final int ground = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.sample(
                Math.floorDiv(x * 4 + 2, com.AdamNew.dynamicwaters.terrain.CoarseHeightField.CELL_SIZE),
                Math.floorDiv(z * 4 + 2, com.AdamNew.dynamicwaters.terrain.CoarseHeightField.CELL_SIZE),
                HydrologyManager.getGlobalGenerator(), HydrologyManager.getGlobalRandomState());
        final Holder<Biome> land = com.AdamNew.dynamicwaters.terrain.PointMemo.biome(
                (MultiNoiseBiomeSource) (Object) this, x, Math.floorDiv(ground + 2, 4), z, sampler);
        return com.AdamNew.dynamicwaters.shore.RiverBeach.grassBank(land,
                new net.minecraft.core.BlockPos(x * 4 + 2, ground, z * 4 + 2));
    }

    @Unique
    private boolean dynamicwaters$coldLand(int x, int z, net.minecraft.world.level.biome.Climate.Sampler sampler) {
        final MultiNoiseBiomeSource source = (MultiNoiseBiomeSource) (Object) this;
        final int r = DYNAMICWATERS_FROZEN_REACH;
        final int cell = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.CELL_SIZE;
        int cold = 0;
        for (int k = 0; k < 5; k++) {
            final int qx = x + (k == 1 ? r : k == 2 ? -r : 0), qz = z + (k == 3 ? r : k == 4 ? -r : 0);
            final int ground = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.sample(
                    Math.floorDiv(qx * 4 + 2, cell), Math.floorDiv(qz * 4 + 2, cell),
                    HydrologyManager.getGlobalGenerator(), HydrologyManager.getGlobalRandomState());
            if (com.AdamNew.dynamicwaters.terrain.PointMemo.biome(source, qx, Math.floorDiv(ground + 2, 4), qz, sampler).value().getBaseTemperature()
                    < DYNAMICWATERS_FROZEN_BELOW && ++cold >= 2) {
                return true;
            }
        }
        return false;
    }

    @Inject(method = "getNoiseBiome", at = @At("HEAD"), cancellable = true)
    private void dynamicwaters$injectRiverBiome(int x, int y, int z, net.minecraft.world.level.biome.Climate.Sampler sampler, CallbackInfoReturnable<Holder<Biome>> cir) {
        if (!com.AdamNew.dynamicwaters.Config.dynamicNormalRivers()) {
            return;
        }
        if (!HydrologyManager.isGeneratingRivers() && HydrologyManager.getGlobalGenerator() != null && HydrologyManager.getGlobalRandomState() != null) {
            final RiverBiomes rivers = dynamicwaters$riverBiomes();

            if (!rivers.none()) {
                double worldX = x * 4.0 + 2.0;
                double worldY = y * 4.0 + 2.0;
                double worldZ = z * 4.0 + 2.0;

                final boolean terraced = com.AdamNew.dynamicwaters.river.RiverNetworkBuilder.terraced();
                if (worldY > DYNAMICWATERS_BIOME_TOP && !terraced) {
                    return;
                }

                final com.AdamNew.dynamicwaters.RiverBiomeColumns columns = com.AdamNew.dynamicwaters.RiverBiomeColumns.get();
                final Object kept = columns.find(this, sampler, x, z);
                if (kept != null) {
                    if (kept != com.AdamNew.dynamicwaters.RiverBiomeColumns.NONE && worldY <= columns.top(x, z)) {
                        cir.setReturnValue((Holder<Biome>) kept);
                    }
                    return;
                }
                final int clears = MainRivers.clears();
                Object answer = com.AdamNew.dynamicwaters.RiverBiomeColumns.NONE;
                int top = DYNAMICWATERS_BIOME_TOP;
                HydrologyManager.setGeneratingRivers(true);
                try {
                    RiverContext info = MainRivers.findNearest(worldX, worldZ, HydrologyManager.getGlobalGenerator(), HydrologyManager.getDummyAccessor(), HydrologyManager.getGlobalRandomState());

                    final int reach = info == null ? 0 : dynamicwaters$riverReach(info, worldX, worldZ);
                    if (reach > 0 && (reach == 2 || dynamicwaters$grassBank(x, z, sampler))
                            && !HydrologyManager.riverSplitLand(worldX, worldZ)
                            && (info.edge().inland() || !HydrologyManager.seaTakesRiverBiome(worldX, worldZ,
                                    HydrologyManager.getGlobalGenerator(), HydrologyManager.getGlobalRandomState()))) {
                        final Holder<Biome> byLand = rivers.byLand() ? rivers.forLand(com.AdamNew.dynamicwaters.RiverBiomeRules.land(
                                (MultiNoiseBiomeSource) (Object) this, x, z, sampler)) : null;
                        final Holder<Biome> river;
                        if (byLand != null) {
                            river = byLand;
                        } else if (rivers.ownRivers()) {
                            river = rivers.at(com.AdamNew.dynamicwaters.terrain.PointMemo.climate(
                                    HydrologyManager.getGlobalRandomState(), x, Math.floorDiv(HydrologyManager.getSeaLevel(), 4), z));
                        } else {
                            river = rivers.frozen() != null && dynamicwaters$coldLand(x, z, sampler) ? rivers.frozen() : rivers.river();
                        }
                        if (river != null) answer = river;
                        if (terraced && info.edge().raised()) {
                            final double[] along = new double[3];
                            info.edge().fractal().nearestPointAlong(worldX, worldZ, along);
                            top += info.edge().raiseAt(along[2]);
                        }
                        if (river != null && worldY <= top) cir.setReturnValue(river);
                    }
                } finally {
                    HydrologyManager.setGeneratingRivers(false);
                }
                columns.keep(this, sampler, x, z, clears, answer, top);
            }
        }
    }

    @Inject(method = "getNoiseBiome", at = @At("RETURN"), cancellable = true)
    private void dynamicwaters$surfaceBiomeInGorges(int x, int y, int z, net.minecraft.world.level.biome.Climate.Sampler sampler, CallbackInfoReturnable<Holder<Biome>> cir) {
        if (com.AdamNew.dynamicwaters.Config.oldRiverTunnels() || !com.AdamNew.dynamicwaters.Config.dynamicNormalRivers()) {
            return;
        }
        final Holder<Biome> found = cir.getReturnValue();
        if (found == null || HydrologyManager.isGeneratingRivers()
                || !found.is(com.AdamNew.dynamicwaters.platform.ModTags.IS_UNDERGROUND)
                || y * 4 + 2 < HydrologyManager.getSeaLevel() - 4
                || HydrologyManager.getGlobalGenerator() == null || HydrologyManager.getGlobalRandomState() == null) {
            return;
        }
        HydrologyManager.setGeneratingRivers(true);
        try {
            final double worldX = x * 4.0 + 2.0, worldZ = z * 4.0 + 2.0;
            if (!HydrologyManager.inGorgeReach(worldX, worldZ)) return;
            final int ground = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.sample(
                    Math.floorDiv(x * 4 + 2, com.AdamNew.dynamicwaters.terrain.CoarseHeightField.CELL_SIZE),
                    Math.floorDiv(z * 4 + 2, com.AdamNew.dynamicwaters.terrain.CoarseHeightField.CELL_SIZE),
                    HydrologyManager.getGlobalGenerator(), HydrologyManager.getGlobalRandomState());
            final int surface = Math.floorDiv(ground + 2, 4);
            if (y >= surface) return;
            cir.setReturnValue(com.AdamNew.dynamicwaters.terrain.PointMemo.biome((MultiNoiseBiomeSource) (Object) this,
                    x, surface, z, sampler));
        } finally {
            HydrologyManager.setGeneratingRivers(false);
        }
    }
}
