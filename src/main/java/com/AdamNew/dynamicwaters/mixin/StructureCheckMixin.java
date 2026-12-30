package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.HydrologyManager;
import com.AdamNew.dynamicwaters.RiverBiomes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(StructureCheck.class)
public abstract class StructureCheckMixin {
    @Shadow
    @Final
    private ChunkGenerator chunkGenerator;

    @Shadow
    private boolean canCreateStructure(ChunkPos chunkPos, Structure structure) {
        throw new AssertionError();
    }

    @Inject(method = "canCreateStructure", at = @At("HEAD"), cancellable = true)
    private void dynamicwaters$guessWithoutRivers(ChunkPos chunkPos, Structure structure, CallbackInfoReturnable<Boolean> cir) {
        if (HydrologyManager.isGeneratingRivers() || chunkGenerator != HydrologyManager.getGlobalGenerator()) return;
        final boolean can;
        HydrologyManager.setGeneratingRivers(true);
        try {
            can = canCreateStructure(chunkPos, structure);
        } finally {
            HydrologyManager.setGeneratingRivers(false);
        }
        if (can || !RiverBiomes.among(structure.biomes())) cir.setReturnValue(can);
    }
}
