package dev.worldgen.tectonic.worldgen.densityfunction;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;

public record ConfigClamp(DensityFunction input, DensityFunction min, DensityFunction max) implements DelegatingDensityFunction {
    public static final MapCodec<ConfigClamp> DATA_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        DensityFunction.CODEC.fieldOf("input").forGetter(ConfigClamp::input),
        DensityFunction.CODEC.fieldOf("min").forGetter(ConfigClamp::min),
        DensityFunction.CODEC.fieldOf("max").forGetter(ConfigClamp::max)
    ).apply(instance, ConfigClamp::new));

    @Override
    public DensityFunction delegate() {
        var lower = min.range();
        var upper = max.range();
        // Configured height limits are constant for a world. Use the vanilla clamp
        // so the compiler can skip inactive bounds without warning.
        if (lower.min() == lower.max() && upper.min() == upper.max()
            && Float.isFinite(lower.min()) && Float.isFinite(upper.max())
            && Float.compare(lower.min(), upper.max()) <= 0) {
            return DensityFunctions.clamp(input, lower.min(), upper.max());
        }
        return DensityFunctions.min(DensityFunctions.max(input, min), max);
    }

    @Override
    public MapCodec<ConfigClamp> codec() {
        return DATA_CODEC;
    }
}
