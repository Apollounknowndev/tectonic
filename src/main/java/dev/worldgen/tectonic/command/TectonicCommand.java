package dev.worldgen.tectonic.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.worldgen.lithostitched.api.worldgen.util.DensityFunctionWrapper;
import dev.worldgen.tectonic.Tectonic;
import dev.worldgen.tectonic.config.ConfigState;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static net.minecraft.commands.Commands.literal;

public class TectonicCommand {
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> locate = literal("locate");
        addTarget(locate, "mountain_range", LocateTargets.MOUNTAIN_RANGE, _ -> true);
        addTarget(locate, "underground_river", LocateTargets.UNDERGROUND_RIVER, s -> s.continents.undergroundRivers);
        addTarget(locate, "jungle_pillars", LocateTargets.JUNGLE_PILLARS, s -> s.continents.junglePillars);
        addTarget(locate, "rolling_hills", LocateTargets.ROLLING_HILLS, s -> s.continents.rollingHills);
        addTarget(locate, "badlands_canyon", LocateTargets.BADLANDS_CANYON, _ -> true);
        addTarget(locate, "badlands_plateaus", LocateTargets.BADLANDS_PLATEAUS, _ -> true);
        addTarget(locate, "desert_dunes", LocateTargets.DESERT_DUNES, _ -> true);
        addTarget(locate, "cherry_valley", LocateTargets.CHERRY_VALLEY, _ -> true);
        addTarget(locate, "volcano_standalone", LocateTargets.VOLCANO_STANDALONE, s -> s.islands.volcanoes);
        addTarget(locate, "volcano_jungle", LocateTargets.VOLCANO_JUNGLE, s -> s.islands.volcanoes);
        addTarget(locate, "caldera", LocateTargets.CALDERA, s -> s.islands.calderas);
        addTarget(locate, "atoll", LocateTargets.ATOLL, s -> s.islands.atolls);
        addTarget(locate, "mushroom_a", LocateTargets.MUSHROOM_A, s -> s.islands.mushroomIslands);
        addTarget(locate, "mushroom_b", LocateTargets.MUSHROOM_B, s -> s.islands.mushroomIslands);

        dispatcher.register(
            literal("tectonic").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
            .then(literal("debug").executes(TectonicCommand::debugOutput))
            .then(locate)
        );
    }
    
    private static void addTarget(LiteralArgumentBuilder<CommandSourceStack> locate, String name, Map<String, InclusiveRange<Double>> target, Predicate<ConfigState> enabled) {
        locate.then(literal(name).executes(context -> locate(context, name, target, enabled)));
    }

    private static int debugOutput(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerLevel level = source.getLevel();
        BlockPos origin = BlockPos.containing(source.getPosition());
        var dfRegistry = level.registryAccess().lookupOrThrow(Registries.DENSITY_FUNCTION);
        
        RandomState randomState = getRandomState(source);
        if (randomState == null) return 0;
        SamplerContext samplerContext = SamplerContext.builder().enableCaches().build();

        message(source, Component.literal("Tectonic debug info:"));

        message(source, getRegion(
            get(dfRegistry.getOrThrow(key("noise/continent/erosion")), randomState, samplerContext, origin),
            get(dfRegistry.getOrThrow(key("noise/region_selector")), randomState, samplerContext, origin)
        ));

        message(source, Component.translatableWithFallback(
            "command.tectonic.depth_cutoff",
            "Depth cutoff: %s",
            get(dfRegistry.getOrThrow(key("__constants/cave/depth_cutoff")), randomState, samplerContext, origin)
        ));

        return 1;
    }

    private static int locate(CommandContext<CommandSourceStack> context, String name, Map<String, InclusiveRange<Double>> targets, Predicate<ConfigState> enabled) {
        CommandSourceStack source = context.getSource();
        ServerLevel level = source.getLevel();
        BlockPos origin = BlockPos.containing(source.getPosition());
        HolderLookup.RegistryLookup<DensityFunction> registry = level.registryAccess().lookupOrThrow(Registries.DENSITY_FUNCTION);

        if (!enabled.test(Tectonic.CONFIG.getState())) {
            failure(source, "Tectonic terrain feature " + name + " is not enabled.");
            return 0;
        }
        
        RandomState randomState = getRandomState(source);
        if (randomState == null) return 0;
        SamplerContext samplerContext = SamplerContext.builder().enableCaches().build();

        for (BlockPos.MutableBlockPos offset : BlockPos.spiralAround(BlockPos.ZERO, 800, Direction.EAST, Direction.SOUTH)) {
            int x = origin.getX() + offset.getX() * 32;
            int z = origin.getZ() + offset.getZ() * 32;
            BlockPos pos = new BlockPos(x, 0, z);

            boolean allMatch = true;
            for (var target : targets.entrySet()) {
                if (!target.getValue().isValueInRange(get(registry.getOrThrow(key(target.getKey())), randomState, samplerContext, pos))) {
                    allMatch = false;
                }
            }
            if (allMatch) {
                MutableComponent component = ComponentUtils.wrapInSquareBrackets(Component.translatable("chat.coordinates", pos.getX(), "~", pos.getZ()))
                    .withStyle(style -> style.withColor(ChatFormatting.GREEN)
                    .withClickEvent(new ClickEvent.SuggestCommand("/tp @s " + pos.getX() + " ~ " + pos.getZ()))
                    .withHoverEvent(new HoverEvent.ShowText(Component.translatable("chat.coordinates.tooltip"))));
                
                int dist = Mth.floor(dist(origin.getX(), origin.getZ(), pos.getX(), pos.getZ()));

                message(source, Component.translatableWithFallback(
                    "command.tectonic.locate." + name,
                    "The nearest " + name + " is at %s (%s blocks away)",
                    component,
                    dist
                ));
                return 1;
            }
        }

        message(source, Component.translatableWithFallback(
            "command.tectonic.locate_failed",
            "Couldn't find " + name + " within a 25,000 block radius."
        ).withColor(TextColor.RED));
        return 0;
    }

    private static float dist(int x1, int z1, int x2, int z2) {
        int i = x2 - x1;
        int j = z2 - z1;
        return Mth.sqrt(i * i + j * j);
    }

    private static RandomState getRandomState(CommandSourceStack source) {
        ServerLevel level = source.getLevel();

        if (!Tectonic.CONFIG.getState().general.modEnabled) {
            failure(source, "Tectonic is not currently enabled.");
            return null;
        }
        if (!(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator)) {
            failure(source, "Tectonic generation is not present here.");
            return null;
        }
        NoiseGeneratorSettings settings = generator.generatorSettings().value();
	    return RandomState.createForTesting(level.registryAccess().lookupOrThrow(Registries.NOISE), level.getSeed(), settings);
    }

    private static void message(CommandSourceStack source, Component message) {
        source.sendSystemMessage(message);
    }

    private static void failure(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal(message).withStyle(ChatFormatting.RED));
    }

    private static double get(Holder<DensityFunction> holder, RandomState randomState, SamplerContext context, BlockPos pos) {
        double d = randomState.getSampler(holder.value()).sampleValue(context, pos.getX(), pos.getY(), pos.getZ());
        return (double) Math.round(d * 1000) / 1000;
    }

    private static Component getRegion(double erosion, double regionSelector) {
        String iconText;
        String nameText;
        if (erosion < 0) {
            if (regionSelector < 0) {
                iconText = "♣";
                nameText = "Club";
            } else {
                iconText = "♥";
                nameText = "Heart";
            }
        } else {
            if (regionSelector < 0) {
                iconText = "♠";
                nameText = "Spade";
            } else {
                iconText = "♦";
                nameText = "Diamond";
            }
        }
        MutableComponent icon = Component.literal(iconText);
        icon.withStyle(regionSelector < 0 ? ChatFormatting.DARK_GRAY : ChatFormatting.RED);

        MutableComponent name = Component.literal(nameText);

        return Component.translatableWithFallback("command.tectonic.region", "Region: %s %s (Erosion %s / Region Selector %s)", icon, name, erosion, regionSelector);
    }

    private static ResourceKey<DensityFunction> key(String name) {
        return ResourceKey.create(Registries.DENSITY_FUNCTION, Tectonic.id(name));
    }

    private interface LocateTargets {
        Map<String, InclusiveRange<Double>> UNDERGROUND_RIVER = Map.of(
            "noise/continent/ridges_folded", range(0.0, 0.025),
            "noise/raw_continents", range(-0.1, 64),
            "noise/continent/erosion_folded", range(0.0, 0.225)
        );
        Map<String, InclusiveRange<Double>> MOUNTAIN_RANGE = Map.of(
            "noise/continent/erosion_folded", range(0.0, 0.05),
            "noise/raw_continents", range(0.1, 64)
        );
        Map<String, InclusiveRange<Double>> JUNGLE_PILLARS = Map.of(
            "noise/continent/ridges", range(-0.75, -0.2),
            "noise/vegetation_index", range(4, 5),
            "noise/temperature_index", range(4, 4),
            "noise/region_selector", range(0.1, 64),
            "noise/continent/erosion", range(-0.8, -0.45),
            "noise/raw_continents", range(0.1, 64)
        );
        Map<String, InclusiveRange<Double>> ROLLING_HILLS = Map.of(
            "noise/continent/ridges_folded", range(0.2, 64),
            "noise/vegetation_index", range(0, 2),
            "noise/temperature_index", range(0, 3),
            "noise/region_selector", range(0.1, 64),
            "noise/continent/erosion", range(-0.8, -0.45),
            "noise/raw_continents", range(0.1, 64)
        );
        Map<String, InclusiveRange<Double>> BADLANDS_CANYON = Map.of(
            "noise/continent/ridges_folded", range(0.2, 64),
            "noise/temperature_index", range(5, 5),
            "noise/region_selector", range(-64, 0),
            "noise/continent/erosion", range(0.45, 0.8),
            "noise/raw_continents", range(0.35, 64)
        );
        Map<String, InclusiveRange<Double>> BADLANDS_PLATEAUS = Map.of(
            "noise/continent/ridges_folded", range(0.2, 64),
            "noise/temperature_index", range(5, 5),
            "noise/region_selector", range(-64, 0),
            "noise/continent/erosion", range(-8, -0.45),
            "noise/raw_continents", range(0.35, 64)
        );
        Map<String, InclusiveRange<Double>> DESERT_DUNES = Map.of(
            "noise/continent/ridges_folded", range(0.2, 64),
            "noise/temperature_index", range(5, 5),
            "noise/region_selector", range(0.1, 64),
            "noise/continent/erosion", range(0.45, 0.8),
            "noise/raw_continents", range(0.1, 64)
        );
        Map<String, InclusiveRange<Double>> CHERRY_VALLEY = Map.of(
            "noise/continent/ridges_folded", range(0.4, 64),
            "noise/vegetation_index", range(0, 2),
            "noise/temperature_index", range(3, 3),
            "noise/region_selector", range(-64, 0),
            "noise/continent/erosion", range(-0.8, -0.45),
            "noise/raw_continents", range(0.35, 64)
        );
        Map<String, InclusiveRange<Double>> VOLCANO_STANDALONE = Map.of(
            "noise/raw_continents", range(-64, -0.5),
            "noise/island/center_distance", range(0, 64),
            "noise/island/selector", range(0, 0.3)
        );
        Map<String, InclusiveRange<Double>> CALDERA = Map.of(
            "noise/raw_continents", range(-64, -0.5),
            "noise/island/center_distance", range(0, 64),
            "noise/island/selector", range(0.3, 0.6)
        );
        Map<String, InclusiveRange<Double>> VOLCANO_JUNGLE = Map.of(
            "noise/raw_continents", range(-64, -0.5),
            "noise/island/center_distance", range(0, 64),
            "noise/island/selector", range(1, 1.3)
        );
        Map<String, InclusiveRange<Double>> ATOLL = Map.of(
            "noise/raw_continents", range(-64, -0.5),
            "noise/island/center_distance", range(0, 64),
            "noise/island/selector", range(1.3, 1.6)
        );
	    Map<String, InclusiveRange<Double>> MUSHROOM_A = Map.of(
		    "noise/raw_continents", range(-64, -0.5),
		    "noise/island/center_distance", range(0, 64),
		    "noise/island/selector", range(0.6, 1)
	    );
	    Map<String, InclusiveRange<Double>> MUSHROOM_B = Map.of(
		    "noise/raw_continents", range(-64, -0.5),
		    "noise/island/center_distance", range(0, 64),
		    "noise/island/selector", range(1.6, 2)
	    );

        private static InclusiveRange<Double> range(double min, double max) {
            return new InclusiveRange<>(min, max);
        }
    }
}
