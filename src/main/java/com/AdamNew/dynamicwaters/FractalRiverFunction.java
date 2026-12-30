package com.AdamNew.dynamicwaters;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import com.AdamNew.dynamicwaters.river.RiverContext;
import com.AdamNew.dynamicwaters.river.RiverShapeNoise;

public record FractalRiverFunction(DensityFunction delegate) implements DensityFunction {
    public static final MapCodec<FractalRiverFunction> CODEC = DensityFunction.HOLDER_HELPER_CODEC
            .fieldOf("delegate").xmap(FractalRiverFunction::new, FractalRiverFunction::delegate);

    public static final KeyDispatchDataCodec<FractalRiverFunction> DISPATCH = KeyDispatchDataCodec.of(CODEC);

    @Override
    public double compute(FunctionContext context) {
        return delegate.compute(context);
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        delegate.fillArray(array, provider);
    }

    //? if >=26.2 {
    /*@Override
    public DensityFunction mapChildren(Visitor visitor) {
        return new FractalRiverFunction(visitor.apply(delegate));
    }
    *///?} else {
    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(new FractalRiverFunction(delegate.mapAll(visitor)));
    }
    //?}

    @Override
    public double minValue() { return -1.0; }
    @Override
    public double maxValue() { return delegate.maxValue(); }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return DISPATCH;
    }
}
