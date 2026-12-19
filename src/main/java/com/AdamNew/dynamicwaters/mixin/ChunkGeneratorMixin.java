package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.MountainRiverBiome;
import com.AdamNew.dynamicwaters.RiverBiomeSource;
import com.AdamNew.dynamicwaters.RiverBiomes;
import com.AdamNew.dynamicwaters.RiverLogs;
import java.util.List;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkGenerator.class)
public class ChunkGeneratorMixin {
    @Unique
    private volatile RiverBiomes dynamicwaters$rivers;

    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"))
    private void dynamicwaters$layingFeatures(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager,
            CallbackInfo ci) {
        com.AdamNew.dynamicwaters.HydrologyManager.layingChunk(chunk.getPos().x, chunk.getPos().z);
    }

    @Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
    private void dynamicwaters$containAcrossChunks(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager,
            CallbackInfo ci) {
        if (!com.AdamNew.dynamicwaters.HydrologyManager.riversIn(level.getLevel())) return;
        com.AdamNew.dynamicwaters.HydrologyManager.containAcrossChunks(level, chunk, (ChunkGenerator) (Object) this);
    }

    @Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
    private void dynamicwaters$riverLogs(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager,
            CallbackInfo ci) {
        if (RiverLogs.wanted(level)) RiverLogs.lay(level, chunk);
        com.AdamNew.dynamicwaters.RiverFords.decorated(level, chunk);
    }

    @Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
    private void dynamicwaters$waterfallCaves(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager,
            CallbackInfo ci) {
        com.AdamNew.dynamicwaters.WaterfallCaves.carve(level, chunk);
        com.AdamNew.dynamicwaters.RiverArches.place(level, chunk);
        com.AdamNew.dynamicwaters.RiverCaves.dress(level, chunk);
        com.AdamNew.dynamicwaters.shore.SprayZone.lay(level, chunk, structureManager);
    }

    @Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
    private void dynamicwaters$mountainRiverBiome(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager,
            CallbackInfo ci) {
        if (!MountainRiverBiome.wanted(level)) return;
        RiverBiomes rivers = dynamicwaters$rivers;
        if (rivers == null) {
            final BiomeSource source = ((ChunkGenerator) (Object) this).getBiomeSource();
            rivers = source instanceof RiverBiomeSource own ? own.dynamicwaters$riverBiomes()
                    : RiverBiomes.of(source.possibleBiomes(), List.of());
            dynamicwaters$rivers = rivers;
        }
        if (!rivers.none()) MountainRiverBiome.paint(level, chunk, rivers);
    }

    @Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
    private void dynamicwaters$laidFeatures(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager,
            CallbackInfo ci) {
        com.AdamNew.dynamicwaters.HydrologyManager.laidChunk(chunk.getPos().x, chunk.getPos().z, true);
    }
}
