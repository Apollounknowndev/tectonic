package dev.worldgen.tectonic;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.worldgen.apollib.Apollib;
import dev.worldgen.apollib.config.ApollibConfigHolder;
import dev.worldgen.tectonic.config.state.ConfigState;
import dev.worldgen.tectonic.worldgen.densityfunction.ConfigClamp;
import dev.worldgen.tectonic.worldgen.densityfunction.ConfigConstant;
import dev.worldgen.tectonic.worldgen.densityfunction.ConfigNoise;
import dev.worldgen.tectonic.worldgen.densityfunction.Invert;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.msrandom.multiplatform.annotations.Actual;

import java.util.function.Predicate;

public class TectonicActual {
    @Actual
    public static int getBlendingVersion(CompoundTag tag) {
        return tag.getInt(Tectonic.BLENDING_KEY);
    }

    @Actual
    public static Predicate<CommandSourceStack> commandPermission() {
        return stack -> stack.hasPermission(2);
    }
    
    @Actual
    public static void registerDensityFunctionTypes() {
        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Tectonic.id("config_clamp"), ConfigClamp.DATA_CODEC);
        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Tectonic.id("config_constant"), ConfigConstant.DATA_CODEC);
        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Tectonic.id("config_noise"), ConfigNoise.DATA_CODEC);
        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Tectonic.id("invert"), Invert.DATA_CODEC);
    }
}
