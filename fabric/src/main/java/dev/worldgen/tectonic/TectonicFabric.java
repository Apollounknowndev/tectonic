package dev.worldgen.tectonic;

import dev.worldgen.grandeur.Grandeur;
import dev.worldgen.grandeur.biome.HybridBiomeSource;
import dev.worldgen.grandeur.biome.rule.IoppRuleset;
import dev.worldgen.grandeur.command.GrandeurCommands;
import dev.worldgen.tectonic.config.ConfigHandler;
import dev.worldgen.tectonic.worldgen.ConfigConstant;
import dev.worldgen.tectonic.worldgen.ConfigNoise;
import dev.worldgen.tectonic.worldgen.EdgeOcean;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

import static dev.worldgen.tectonic.Tectonic.id;

public class TectonicFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        Tectonic.init(FabricLoader.getInstance().getConfigDir().resolve("tectonic.json"));
        ResourceConditions.register(ConfigResourceCondition.TYPE);

        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, id("config"), ConfigConstant.CODEC_HOLDER.codec());
        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, id("config_noise"), ConfigNoise.CODEC_HOLDER.codec());
        // No wrapping on Fabric yet, so this passes continentalness through unchanged
        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, id("edge_ocean"), EdgeOcean.CODEC_HOLDER.codec());

        // Hybrid biome generation (noise + IOPP rules)
        Registry.register(BuiltInRegistries.BIOME_SOURCE, Grandeur.id("hybrid"), HybridBiomeSource.CODEC);
        DynamicRegistries.register(IoppRuleset.REGISTRY_KEY, IoppRuleset.CODEC);
        CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> GrandeurCommands.register(dispatcher));
        ServerWorldEvents.LOAD.register((server, level) -> Grandeur.onLevelLoad(level));

        if (ConfigHandler.getConfig().enabled()) {
            ResourceManagerHelper.registerBuiltinResourcePack(
                id("tectonic"),
                FabricLoader.getInstance().getModContainer("tectonic").get(),
                Component.literal("Tectonic"),
                ResourcePackActivationType.ALWAYS_ENABLED
            );
        }
    }
}
