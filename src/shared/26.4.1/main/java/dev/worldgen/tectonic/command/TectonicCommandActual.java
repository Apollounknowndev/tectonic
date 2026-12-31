package dev.worldgen.tectonic.command;

import dev.worldgen.tectonic.Tectonic;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.msrandom.multiplatform.annotations.Actual;

import java.util.function.ToDoubleBiFunction;

public class TectonicCommandActual {
    @Actual
    private static ClickEvent getClickEvent(BlockPos pos) {
        return new ClickEvent.SuggestCommand("/tp @s " + pos.getX() + " ~ " + pos.getZ());
    }

    @Actual
    private static HoverEvent getHoverEvent() {
        return new HoverEvent.ShowText(Component.translatable("chat.coordinates.tooltip"));
    }

    @Actual
    private static ToDoubleBiFunction<String, BlockPos> createSampler(ServerLevel level) {
        var randomState = level.getChunkSource().randomState();
        var registry = level.registryAccess().lookupOrThrow(Registries.DENSITY_FUNCTION);
        return (name, pos) -> {
            var function = registry.getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION, Tectonic.id(name))).value();
            return randomState.sampleBlockValueUncached(function, pos.getX(), pos.getY(), pos.getZ());
        };
    }
}
