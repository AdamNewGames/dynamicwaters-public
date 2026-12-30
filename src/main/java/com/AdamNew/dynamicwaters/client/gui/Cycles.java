package com.AdamNew.dynamicwaters.client.gui;

import java.util.function.Function;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.network.chat.Component;

public final class Cycles {
    private Cycles() {
    }

    public static <T> CycleButton.Builder<T> of(Function<T, Component> names, T initial) {
        //? if >=1.21.11 {
        /*return CycleButton.builder(names, initial);
        *///?} else {
        return CycleButton.<T>builder(names).withInitialValue(initial);
        //?}
    }

    public static CycleButton.Builder<Boolean> bool(Component on, Component off, boolean initial) {
        //? if >=1.21.11 {
        /*return CycleButton.booleanBuilder(on, off, initial);
        *///?} else {
        return CycleButton.booleanBuilder(on, off).withInitialValue(initial);
        //?}
    }
}
