package com.AdamNew.dynamicwaters.mixin;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PackRepository.class)
public class PackRepositoryMixin {
    @Inject(method = "rebuildSelected", at = @At("RETURN"), cancellable = true)
    private void dynamicwaters$compatPacksOnTop(CallbackInfoReturnable<List<Pack>> cir) {
        final List<Pack> selected = cir.getReturnValue();
        final List<Pack> own = new ArrayList<>(), ordered = new ArrayList<>(selected.size());
        int after = 0;
        for (Pack pack : selected) {
            if (dynamicwaters$own(pack.getId())) {
                own.add(pack);
                continue;
            }
            ordered.add(pack);
            if (!pack.getId().startsWith("file/")) after = ordered.size();
        }
        if (own.isEmpty()) return;
        ordered.addAll(after, own);
        if (!ordered.equals(selected)) cir.setReturnValue(List.copyOf(ordered));
    }

    @Unique
    private static boolean dynamicwaters$own(String id) {
        return id.startsWith("dynamicwaters:dynamicwaters_") || id.startsWith("mod/dynamicwaters:resourcepacks/dynamicwaters_");
    }
}
