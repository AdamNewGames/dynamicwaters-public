package com.AdamNew.dynamicwaters.mixin.compat;

import com.AdamNew.dynamicwaters.TurboCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.pockyl.dhturbo.dh.TurboWorldGenerator", remap = false)
public abstract class TurboGeneratorMixin {
    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void dynamicwaters$level(@Coerce Object levelWrapper, ServerLevel level, NoiseBasedChunkGenerator generator,
            CallbackInfo ci) {
        TurboCompat.generatorMade(this, level);
    }
}
