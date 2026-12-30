package com.AdamNew.dynamicwaters.mixin.compat;

import com.AdamNew.dynamicwaters.TurboCompat;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.pockyl.dhturbo.surface.ColumnBuilder", remap = false)
public abstract class TurboColumnsMixin {
    @Inject(method = "build(IIIIZLcom/pockyl/dhturbo/surface/ColumnBuilder$Sink;)J", remap = false,
            at = @At(value = "INVOKE", target = "Lcom/pockyl/dhturbo/surface/SurfaceTile;run", shift = At.Shift.AFTER, remap = false))
    private void dynamicwaters$tile(int minX, int minZ, int spacing, int width, boolean preview, @Coerce Object sink,
            CallbackInfoReturnable<Long> cir) {
        TurboCompat.tile(this, minX, minZ, spacing, width, preview);
    }

    @ModifyArg(method = "build(IIIIZLcom/pockyl/dhturbo/surface/ColumnBuilder$Sink;)J", index = 3, remap = false,
            at = @At(value = "INVOKE", target = "Lcom/pockyl/dhturbo/surface/ColumnBuilder$Sink;column", remap = false))
    private List<?> dynamicwaters$riverColumn(int i, int j, Holder<Biome> biome, List<?> layers) {
        return TurboCompat.column(i, j, biome, layers);
    }
}
