package com.AdamNew.dynamicwaters.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

final class SoundPhysicsCompat {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static volatile boolean checked;
    private static volatile MethodHandle process;
    private static boolean byString;

    private SoundPhysicsCompat() {
    }

    private static synchronized void init() {
        if (checked) {
            return;
        }
        try {
            if (com.AdamNew.dynamicwaters.platform.Platform.isModLoaded("sound_physics_remastered")) {
                final Class<?> physics = Class.forName("com.sonicether.soundphysics.SoundPhysics");
                final MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                try {
                    process = lookup.findStatic(physics, "processSound", MethodType.methodType(Vec3.class, int.class,
                            double.class, double.class, double.class, SoundSource.class, ResourceLocation.class));
                } catch (NoSuchMethodException e) {
                    process = lookup.findStatic(physics, "processSound", MethodType.methodType(Vec3.class, int.class,
                            double.class, double.class, double.class, SoundSource.class, String.class));
                    byString = true;
                }
            }
        } catch (Throwable t) {
            process = null;
            LOG.warn("Dynamic Waters: Sound Physics Remastered could not be reached, the sounds of running water keep "
                    + "the echo they start with: {}", t.toString());
        }
        checked = true;
    }

    static boolean present() {
        if (!checked) {
            init();
        }
        return process != null;
    }

    static void reevaluate(int source, double x, double y, double z, SoundSource category, ResourceLocation name) {
        final MethodHandle handle = process;
        if (handle == null) {
            return;
        }
        try {
            if (byString) {
                handle.invoke(source, x, y, z, category, name.toString());
            } else {
                handle.invoke(source, x, y, z, category, name);
            }
        } catch (Throwable t) {
            process = null;
            LOG.warn("Dynamic Waters: Sound Physics Remastered failed on a sound of running water, no longer asked: {}",
                    t.toString());
        }
    }
}
