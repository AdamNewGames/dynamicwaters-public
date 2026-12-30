package com.AdamNew.dynamicwaters;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

public record RiverBandFunction(DensityFunction input, double band, double out) implements DensityFunction {
    public static final MapCodec<RiverBandFunction> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            DensityFunction.HOLDER_HELPER_CODEC.fieldOf("input").forGetter(RiverBandFunction::input),
            Codec.DOUBLE.fieldOf("band").forGetter(RiverBandFunction::band),
            Codec.DOUBLE.fieldOf("out").forGetter(RiverBandFunction::out)).apply(i, RiverBandFunction::new));

    public static final KeyDispatchDataCodec<RiverBandFunction> DISPATCH = KeyDispatchDataCodec.of(CODEC);

    private static final double FAR_BELOW = -1000000.0;

    private double moved(double v) {
        if (v >= -band && v < band) return out * (v >= FAR_BELOW && v < 0.0 ? -1.0 : 1.0);
        return v;
    }

    @Override
    public double compute(FunctionContext context) {
        return moved(input.compute(context));
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        input.fillArray(array, provider);
        for (int i = 0; i < array.length; i++) array[i] = moved(array[i]);
    }

    //? if >=26.2 {
    /*@Override
    public DensityFunction mapChildren(Visitor visitor) {
        return new RiverBandFunction(visitor.apply(input), band, out);
    }
    *///?} else {
    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(new RiverBandFunction(input.mapAll(visitor), band, out));
    }
    //?}

    @Override
    public double minValue() {
        return Math.min(-out, input.minValue());
    }

    @Override
    public double maxValue() {
        return Math.max(out, input.maxValue());
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return DISPATCH;
    }
}
