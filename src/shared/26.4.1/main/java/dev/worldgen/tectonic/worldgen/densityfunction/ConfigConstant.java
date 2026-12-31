package dev.worldgen.tectonic.worldgen.densityfunction;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.worldgen.tectonic.Tectonic;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;

public record ConfigConstant(String key) implements DelegatingDensityFunction {
    public static final MapCodec<ConfigConstant> DATA_CODEC = Codec.STRING.fieldOf("key").xmap(ConfigConstant::new, ConfigConstant::key);

    @Override
    public DensityFunction delegate() {
        return DensityFunctions.constant((float) Tectonic.CONFIG.getState().getValue(key));
    }

    @Override
    public MapCodec<ConfigConstant> codec() {
        return DATA_CODEC;
    }
}
