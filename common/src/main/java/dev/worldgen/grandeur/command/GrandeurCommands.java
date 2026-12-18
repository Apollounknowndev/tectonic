package dev.worldgen.grandeur.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.worldgen.grandeur.Grandeur;
import dev.worldgen.grandeur.biome.BiomeCensus;
import dev.worldgen.grandeur.biome.HybridBiomeSource;
import dev.worldgen.grandeur.biome.Major;
import dev.worldgen.grandeur.biome.RegionDifficulty;
import dev.worldgen.grandeur.biome.WorldState;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Climate;

import java.util.concurrent.CompletableFuture;

/**
 * {@code /grandeur biomestats [radius] [stride]}: land share of each major around you, the column
 * split and the most common biomes. {@code /grandeur region}: your IOPP region and its difficulty.
 */
public final class GrandeurCommands {
    private static final int MAX_SAMPLES = 1_000_000;

    private GrandeurCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("grandeur")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("biomestats")
                .executes(ctx -> stats(ctx, 2048, 32))
                .then(Commands.argument("radius", IntegerArgumentType.integer(64, 32768))
                    .executes(ctx -> stats(ctx, IntegerArgumentType.getInteger(ctx, "radius"), 32))
                    .then(Commands.argument("stride", IntegerArgumentType.integer(4, 2048))
                        .executes(ctx -> stats(ctx, IntegerArgumentType.getInteger(ctx, "radius"), IntegerArgumentType.getInteger(ctx, "stride"))))))
            .then(Commands.literal("region").executes(GrandeurCommands::region)));
    }

    private static HybridBiomeSource hybrid(CommandSourceStack source) {
        if (source.getLevel().getChunkSource().getGenerator().getBiomeSource() instanceof HybridBiomeSource hybrid) {
            return hybrid;
        }
        source.sendFailure(Component.literal("This dimension doesn't use Grandeur's hybrid biome source (worlds created before it keep their old generator)."));
        return null;
    }

    private static int stats(CommandContext<CommandSourceStack> ctx, int radius, int stride) {
        CommandSourceStack source = ctx.getSource();
        HybridBiomeSource hybrid = hybrid(source);
        if (hybrid == null) {
            return 0;
        }
        long steps = radius * 2L / stride + 1;
        if (steps * steps > MAX_SAMPLES) {
            source.sendFailure(Component.literal("Too many samples (" + steps * steps + "); use a larger stride."));
            return 0;
        }
        ServerLevel level = source.getLevel();
        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        BlockPos pos = BlockPos.containing(source.getPosition());
        source.sendSuccess(() -> Component.literal("Sampling " + steps * steps + " columns within " + radius + " blocks..."), false);

        CompletableFuture.supplyAsync(() -> BiomeCensus.run(hybrid, sampler, pos.getX(), pos.getZ(), radius, stride, true), Util.backgroundExecutor())
            .whenComplete((census, error) -> level.getServer().execute(() -> {
                if (error != null) {
                    Grandeur.LOGGER.error("biomestats failed", error);
                    source.sendFailure(Component.literal("biomestats failed: " + error.getMessage()));
                    return;
                }
                report(source, census, hybrid.isDevMap());
            }));
        return 1;
    }

    private static void report(CommandSourceStack source, BiomeCensus census, boolean devMap) {
        double low = devMap ? 0.11 : 0.05;
        double high = devMap ? 0.14 : 0.20;
        source.sendSuccess(() -> Component.literal("Major biome share of landmass (" + census.landmass + " of " + census.samples + " samples"
            + (devMap ? ", dev map target 12.5%" : ", target 5-20%") + "):").withStyle(ChatFormatting.GOLD), false);
        MutableComponent line = Component.empty();
        census.majorShares().forEach((major, share) -> {
            ChatFormatting colour = share < low || share > high ? ChatFormatting.RED : ChatFormatting.GREEN;
            line.append(Component.literal(" " + major.getSerializedName() + " ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(BiomeCensus.pct(share)).withStyle(colour));
        });
        source.sendSuccess(() -> line, false);

        MutableComponent cols = Component.literal("Columns (target 45/20/15/15/5):").withStyle(ChatFormatting.GOLD);
        census.columnShares().forEach((column, share) ->
            cols.append(Component.literal(" " + column.name().toLowerCase() + " " + BiomeCensus.pct(share)).withStyle(ChatFormatting.WHITE)));
        source.sendSuccess(() -> cols, false);

        int oceans = census.categories[Major.Category.OCEAN.ordinal()] + census.categories[Major.Category.DEEP_OCEAN.ordinal()];
        source.sendSuccess(() -> Component.literal("Ocean " + BiomeCensus.pct(oceans / (double) census.samples)
            + ", mountains " + BiomeCensus.pct(census.categories[Major.Category.MOUNTAIN.ordinal()] / (double) census.samples)
            + ", IOPP-placed " + BiomeCensus.pct(census.claimed / (double) census.samples)
            + ", ocean/coast temperature clashes " + census.oceanGroupClashes).withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.literal("Top biomes: " + census.topBiomes(12)).withStyle(ChatFormatting.GRAY), false);
    }

    private static int region(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        HybridBiomeSource hybrid = hybrid(source);
        if (hybrid == null) {
            return 0;
        }
        WorldState ws = hybrid.state(source.getLevel().getChunkSource().randomState().sampler());
        BlockPos pos = BlockPos.containing(source.getPosition());
        int size = ws.regionSize();
        int rx = Math.floorDiv(pos.getX(), size);
        int rz = Math.floorDiv(pos.getZ(), size);
        RegionDifficulty difficulty = RegionDifficulty.ofRegion(ws.seed, rx, rz);
        source.sendSuccess(() -> Component.literal("Region " + rx + ", " + rz + " (blocks " + rx * size + ", " + rz * size
            + " to " + ((rx + 1) * size - 1) + ", " + ((rz + 1) * size - 1) + "): " + difficulty.name().toLowerCase()), false);
        return difficulty.ordinal() + 1;
    }
}
