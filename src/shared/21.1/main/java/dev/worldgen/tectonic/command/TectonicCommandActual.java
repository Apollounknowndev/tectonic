package dev.worldgen.tectonic.command;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerLevel;
import net.msrandom.multiplatform.annotations.Actual;

import java.util.function.ToDoubleBiFunction;

public class TectonicCommandActual {
    @Actual
    private static ClickEvent getClickEvent(BlockPos pos) {
        return new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tp @s " + pos.getX() + " ~ " + pos.getZ());
    }

    @Actual
    private static HoverEvent getHoverEvent() {
        return new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("chat.coordinates.tooltip"));
    }

    @Actual
    private static ToDoubleBiFunction<String, BlockPos> createSampler(ServerLevel level) {
        return LegacyDensitySampler.createSampler(level);
    }
}
