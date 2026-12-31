package dev.worldgen.tectonic.worldgen.densityfunction;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;

public record Invert(DensityFunction input) implements DelegatingDensityFunction {
    public static final MapCodec<Invert> DATA_CODEC = DensityFunction.CODEC.fieldOf("argument").xmap(Invert::new, Invert::input);

    @Override
    public DensityFunction delegate() {
        return input.reciprocal();
    }

    @Override
    public MapCodec<Invert> codec() {
        return DATA_CODEC;
    }
}
