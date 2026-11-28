package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.terrain.PointMemo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.world.level.biome.Climate$RTree")
public abstract class ClimateRTreeMixin {
    @Redirect(method = "search", at = @At(value = "INVOKE", target = "Ljava/lang/ThreadLocal;get()Ljava/lang/Object;", remap = false),
            require = 0)
    private Object dynamicwaters$whateverWasLast(ThreadLocal<?> last) {
        return PointMemo.lookingUp() ? null : last.get();
    }
}
