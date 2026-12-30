package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.StreetGround;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.templatesystem.GravityProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GravityProcessor.class)
public abstract class GravityProcessorMixin {
    @Shadow
    @Final
    private Heightmap.Types heightmap;

    @Inject(method = "processBlock", at = @At("RETURN"), cancellable = true)
    private void dynamicwaters$onTheGround(LevelReader level, BlockPos offset, BlockPos pivot,
            //? if >=26.2 {
            /*BlockPos raw,
            *///?} else {
            StructureBlockInfo raw,
            //?}
            StructureBlockInfo block, StructurePlaceSettings settings, CallbackInfoReturnable<StructureBlockInfo> cir) {
        if (heightmap != Heightmap.Types.WORLD_SURFACE_WG || !(level instanceof net.minecraft.server.level.WorldGenRegion region)) return;
        final StructureBlockInfo laid = cir.getReturnValue();
        final StructureBlockInfo on = StreetGround.lay((WorldGenLevel) region, laid, settings.getBoundingBox(), info -> {
            for (final StructureProcessor processor : settings.getProcessors()) {
                if (info == null) break;
                if (processor instanceof RuleProcessor) info = processor.processBlock(level, offset, pivot, raw, info, settings);
            }
            return info;
        });
        if (on != laid) cir.setReturnValue(on);
    }
}
