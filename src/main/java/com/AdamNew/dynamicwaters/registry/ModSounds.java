package com.AdamNew.dynamicwaters.registry;

import com.AdamNew.dynamicwaters.DynamicWaters;
import com.AdamNew.dynamicwaters.platform.Registrar;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.core.registries.Registries;

public class ModSounds {
    public static final Registrar<SoundEvent> SOUND_EVENTS = Registrar.create(Registries.SOUND_EVENT);

    public static final List<Supplier<SoundEvent>> WATERFALLS = List.of(registerSoundEvent("waterfall"));
    public static final List<Supplier<SoundEvent>> SMALL_FALLS = List.of(registerSoundEvent("small_fall"));
    public static final List<Supplier<SoundEvent>> STREAMS = List.of(registerSoundEvent("stream1"),
            registerSoundEvent("stream2"), registerSoundEvent("stream3"));
    public static final List<Supplier<SoundEvent>> RIVERS = List.of(registerSoundEvent("river1"),
            registerSoundEvent("river3"));

    public static final List<Supplier<SoundEvent>> NARROW_RIVERS = List.of(registerSoundEvent("river2"));

    private static Supplier<SoundEvent> registerSoundEvent(String name) {
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(DynamicWaters.MODID, name)));
    }
}
