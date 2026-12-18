package dev.worldgen.tectonic;

import com.fexl.circumnavigate.Circumnavigate;
import com.mojang.serialization.MapCodec;
import dev.worldgen.grandeur.Grandeur;
import dev.worldgen.grandeur.biome.HybridBiomeSource;
import dev.worldgen.grandeur.biome.rule.IoppRuleset;
import dev.worldgen.grandeur.command.GrandeurCommands;
import dev.worldgen.tectonic.config.ConfigHandler;
import dev.worldgen.tectonic.worldgen.ConfigConstant;
import dev.worldgen.tectonic.worldgen.ConfigNoise;
import dev.worldgen.tectonic.worldgen.EdgeOcean;
import com.fexl.circumnavigate.compat.EdgeOceanBounds;
import com.fexl.circumnavigate.compat.RoadWeaverBounds;
import net.shiroha233.roadweaver.RoadWeaver;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.nio.file.Path;
import java.util.Optional;

import static dev.worldgen.tectonic.Tectonic.id;

@Mod(Tectonic.MOD_ID)
public class TectonicNeoforge {
    public static final DeferredRegister<MapCodec<? extends ICondition>> CONDITION_TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS, Tectonic.MOD_ID);
    public static final DeferredHolder<MapCodec<? extends ICondition>, MapCodec<TectonicResourceCondition>> TECTONIC = CONDITION_TYPES.register("config", () -> TectonicResourceCondition.CODEC);

    public TectonicNeoforge(IEventBus modEventBus) {
        Tectonic.init(FMLPaths.CONFIGDIR.get().resolve("tectonic.json"));

        CONDITION_TYPES.register(modEventBus);

        // World wrapping, merged from Circumnavigate (AGPL-3.0)
        Circumnavigate.init(modEventBus);
        EdgeOceanBounds.install();

        // Road generation, merged from RoadWeaver (MIT, shiroha-233)
        RoadWeaver.init(modEventBus);
        RoadWeaverBounds.install();

        modEventBus.addListener(this::registerDensityFunctionTypes);
        // Hybrid biome generation (noise + IOPP rules)
        modEventBus.addListener(this::registerBiomeSources);
        modEventBus.addListener((DataPackRegistryEvent.NewRegistry event) -> event.dataPackRegistry(IoppRuleset.REGISTRY_KEY, IoppRuleset.CODEC));
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> GrandeurCommands.register(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Load event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                Grandeur.onLevelLoad(level);
            }
        });
        modEventBus.addListener(this::registerEnabledPacks);
    }

    private void registerDensityFunctionTypes(final RegisterEvent event) {
        event.register(Registries.DENSITY_FUNCTION_TYPE, helper -> {
            helper.register(id("config"), ConfigConstant.CODEC_HOLDER.codec());
            helper.register(id("config_noise"), ConfigNoise.CODEC_HOLDER.codec());
            helper.register(id("edge_ocean"), EdgeOcean.CODEC_HOLDER.codec());
        });
    }

    private void registerBiomeSources(final RegisterEvent event) {
        event.register(Registries.BIOME_SOURCE, helper -> helper.register(Grandeur.id("hybrid"), HybridBiomeSource.CODEC));
    }

    private void registerEnabledPacks(final AddPackFindersEvent event) {
        if (event.getPackType() == PackType.SERVER_DATA && ConfigHandler.getConfig().enabled()) {
            Path resourcePath = ModList.get().getModFileById("tectonic").getFile().findResource("resourcepacks/tectonic");

            Pack dataPack = Pack.readMetaAndCreate(
                new PackLocationInfo(
                    resourcePath.getFileName().toString(),
                    Component.literal("Tectonic"),
                    PackSource.BUILT_IN,
                    Optional.empty()
                ),
                new PathPackResources.PathResourcesSupplier(resourcePath),
                PackType.SERVER_DATA,
                new PackSelectionConfig(
                    true,
                    Pack.Position.TOP,
                    false
                )
            );

            event.addRepositorySource((packConsumer) -> packConsumer.accept(dataPack));
        }
    }
}