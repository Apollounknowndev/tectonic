package dev.worldgen.tectonic.worldgen.densityfunction;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.worldgen.tectonic.Tectonic;
import dev.worldgen.tectonic.config.object.NoiseState;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

public record ConfigNoise(String key, Holder<NormalNoise> noise, DensityFunction shiftX, DensityFunction shiftZ) implements DelegatingDensityFunction {
    public static final MapCodec<ConfigNoise> DATA_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        Codec.STRING.fieldOf("key").forGetter(ConfigNoise::key),
        NormalNoise.CODEC.fieldOf("noise").forGetter(ConfigNoise::noise),
        DensityFunction.CODEC.fieldOf("shift_x").forGetter(ConfigNoise::shiftX),
        DensityFunction.CODEC.fieldOf("shift_z").forGetter(ConfigNoise::shiftZ)
    ).apply(instance, ConfigNoise::new));

    @Override
    public DensityFunction delegate() {
        NoiseState state = Tectonic.CONFIG.getState().getNoiseState(key);
        float shiftScale = state.smootherScaling ? (float) state.scale : 1;
        return DensityFunctions.shiftedNoise2d(shiftX.mul(shiftScale), shiftZ.mul(shiftScale), state.scale, noise)
            .mul((float) state.multiplier)
            .add((float) state.offset);
    }

    @Override
    public MapCodec<ConfigNoise> codec() {
        return DATA_CODEC;
    }
}
