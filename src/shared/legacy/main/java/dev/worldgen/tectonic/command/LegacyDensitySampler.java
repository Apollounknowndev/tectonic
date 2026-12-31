package dev.worldgen.tectonic.command;

import dev.worldgen.lithostitched.api.worldgen.densityfunction.SimpleContext;
import dev.worldgen.lithostitched.api.worldgen.util.DensityFunctionWrapper;
import dev.worldgen.lithostitched.mixin.common.RandomStateAccessor;
import dev.worldgen.tectonic.Tectonic;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.function.ToDoubleBiFunction;

final class LegacyDensitySampler {
    static ToDoubleBiFunction<String, BlockPos> createSampler(ServerLevel level) {
        var generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        NoiseGeneratorSettings settings = generator.generatorSettings().value();
        RandomState randomState = RandomState.create(settings, level.registryAccess().lookupOrThrow(Registries.NOISE), level.getSeed());
        DensityFunctionWrapper wrapper = new DensityFunctionWrapper(
            level.getSeed(),
            settings.useLegacyRandomSource(),
            randomState,
            ((RandomStateAccessor)(Object)randomState).getRandom()
        );
        var registry = level.registryAccess().lookupOrThrow(Registries.DENSITY_FUNCTION);
        return (name, pos) -> {
            var function = registry.getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION, Tectonic.id(name))).value();
            return function.mapAll(wrapper).compute(SimpleContext.of(pos));
        };
    }
}
