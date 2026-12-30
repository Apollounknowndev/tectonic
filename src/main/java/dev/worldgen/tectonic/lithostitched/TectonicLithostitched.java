package dev.worldgen.tectonic.lithostitched;

import dev.worldgen.apollib.Apollib;
import dev.worldgen.lithostitched.api.worldgen.biomeinjector.BiomeInjector;
import dev.worldgen.lithostitched.api.worldgen.biomeinjector.ParameterBuilder;
import dev.worldgen.lithostitched.api.worldgen.densityfunction.LithostitchedDensityFunctions;
import dev.worldgen.lithostitched.api.worldgen.densityfunction.cellular.ReturnType;
import dev.worldgen.lithostitched.api.worldgen.modifier.WorldgenModifier;
import dev.worldgen.tectonic.compat.ForeignBiomes;
import it.unimi.dsi.fastutil.floats.FloatList;
import net.minecraft.core.Holder;
import net.minecraft.core.Holder.Reference;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DistanceMetric;

import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;

import static dev.worldgen.tectonic.Tectonic.CONFIG;
import static dev.worldgen.tectonic.Tectonic.id;
import static dev.worldgen.tectonic.config.ConfigState.*;

public class TectonicLithostitched {
	public static void applyModifiers(RegistryAccess registries, BiConsumer<Identifier, WorldgenModifier> consumer) {
		var dfs = registries.lookupOrThrow(Registries.DENSITY_FUNCTION);
		var rawCenterDistance = dfs.get(id("noise/island/raw_center_distance"));
		var rawCenterValue = dfs.get(id("noise/island/raw_center_value"));
		var selector = dfs.get(id("noise/island/selector"));
		var condition = dfs.get(id("noise/island/condition"));
		if (rawCenterDistance.isEmpty() || rawCenterValue.isEmpty() || selector.isEmpty() || condition.isEmpty()) return;
		Islands islands = CONFIG.getState().islands;
		
		// Average distance config
		
		int gridSize = islands.averageDistance;
		int jitter = 1 - (640 / gridSize);
		
		consumer.accept(
			id("apply_island_config_distance"),
			WorldgenModifier.builder().wrapDensityFunction(
				rawCenterDistance.get(),
				DensityFunctions.cache(
					LithostitchedDensityFunctions.cellular2d(
						condition.get().value(), 1, 1, 16384,
						gridSize, DistanceMetric.EUCLIDEAN, jitter, ReturnType.DISTANCE_1, 896234
					)
				)
			)
		);
		
		consumer.accept(
			id("apply_island_config_value"),
			WorldgenModifier.builder().wrapDensityFunction(
				rawCenterValue.get(),
				LithostitchedDensityFunctions.cellular2d(
					condition.get().value(), 1, 1, -64,
					gridSize, DistanceMetric.EUCLIDEAN, jitter, ReturnType.CELL_VALUE, 896234
				)
			)
		);
		
		// Island type toggles
		
		if (!(islands.volcanoes && islands.calderas && islands.atolls && islands.mushroomIslands)) {
			DensityFunction noIsland = DensityFunctions.constant(-1);
			
			consumer.accept(
				id("apply_island_toggles"),
				WorldgenModifier.builder().wrapDensityFunction(
					selector.get(),
					DensityFunctions.intervalSelect(
						LithostitchedDensityFunctions.wrappedMarker(),
						FloatList.of(0.0f, 0.3f, 0.6f, 1.0f, 1.3f, 1.6f, 2.0f),
						List.of(
							LithostitchedDensityFunctions.wrappedMarker(),
							islands.volcanoes ? LithostitchedDensityFunctions.wrappedMarker() : noIsland,
							islands.calderas ? LithostitchedDensityFunctions.wrappedMarker() : noIsland,
							islands.mushroomIslands ? LithostitchedDensityFunctions.wrappedMarker() : noIsland,
							islands.volcanoes ? LithostitchedDensityFunctions.wrappedMarker() : noIsland,
							islands.atolls ? LithostitchedDensityFunctions.wrappedMarker() : noIsland,
							islands.mushroomIslands ? LithostitchedDensityFunctions.wrappedMarker() : noIsland,
							LithostitchedDensityFunctions.wrappedMarker()
						)
					)
				)
			);
		}
	}
	
	public static void applyInjectors(RegistryAccess registries, BiConsumer<Identifier, BiomeInjector> consumer) {
		var dfs = registries.lookupOrThrow(Registries.DENSITY_FUNCTION);
		var rawContinents = dfs.get(id("noise/raw_continents"));
		var selector = dfs.get(id("noise/island/selector"));
		var centerDistance = dfs.get(id("noise/island/center_distance"));
		if (rawContinents.isEmpty() || selector.isEmpty() || centerDistance.isEmpty()) return;
		
		Islands islands = CONFIG.getState().islands;
		
		// Volcano compat stuff
		
		if (islands.volcanoes) {
			Optional<Reference<Biome>> volcanoCave = Optional.empty();
			
			for (var entry : ForeignBiomes.VOLCANO_CAVES.entrySet()) {
				if (Apollib.isModLoaded(entry.getKey())) {
					volcanoCave = registries.lookupOrThrow(Registries.BIOME).get(entry.getValue());
					if (volcanoCave.isPresent()) break;
				}
			}
			
			volcanoCave.ifPresent(biome -> {
				consumer.accept(
					id("volcano_jungle/caves"),
					BiomeInjector.builder(Level.OVERWORLD).priority(500).forcePlacement(biome, ParameterBuilder.create()
						.climateMin(BiomeInjector.ClimateParameter.DEPTH, 0.5f)
						.densityFunctionRange(rawContinents.get(), -64, -0.5f)
						.densityFunctionRange(selector.get(), 1, 1.3f)
						.densityFunctionRange(centerDistance.get(), 0, 144)
					)
				);
				consumer.accept(
					id("volcano_standalone/caves"),
					BiomeInjector.builder(Level.OVERWORLD).priority(500).forcePlacement(biome, ParameterBuilder.create()
						.climateMin(BiomeInjector.ClimateParameter.DEPTH, 0.5f)
						.densityFunctionRange(rawContinents.get(), -64, -0.5f)
						.densityFunctionRange(selector.get(), 0, 0.3f)
						.densityFunctionRange(centerDistance.get(), 0, 144)
					)
				);
			});
		}
	}
}
