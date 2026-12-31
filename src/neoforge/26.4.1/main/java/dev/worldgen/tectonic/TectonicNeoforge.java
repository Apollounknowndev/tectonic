package dev.worldgen.tectonic;

import dev.worldgen.lithostitched.api.registry.LithostitchedRegistries;
import dev.worldgen.tectonic.command.TectonicCommand;
import dev.worldgen.tectonic.lithostitched.ConfigLoadPredicate;
import dev.worldgen.tectonic.lithostitched.SetHeightLimitsModifier;
import dev.worldgen.tectonic.worldgen.densityfunction.ConfigClamp;
import dev.worldgen.tectonic.worldgen.densityfunction.ConfigConstant;
import dev.worldgen.tectonic.worldgen.densityfunction.ConfigNoise;
import dev.worldgen.tectonic.worldgen.densityfunction.Invert;
import dev.worldgen.tectonic.worldgen.placementmodifier.HeightStabilizedCount;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.OverlayedPackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.resource.JarContentsPackResources;

import java.util.Optional;
import java.util.stream.Stream;

import static dev.worldgen.tectonic.Tectonic.id;

@Mod(Tectonic.MOD_ID)
public class TectonicNeoforge {
    private static final String PACK_PATH = "resourcepacks/tectonic";

    public TectonicNeoforge(IEventBus bus) {
        Tectonic.init();

        bus.addListener(this::registerTypes);
        bus.addListener(this::registerEnabledPacks);
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
    }

    private void registerTypes(final RegisterEvent event) {
        event.register(Registries.DENSITY_FUNCTION_TYPE, helper -> {
            helper.register(id("config_clamp"), ConfigClamp.DATA_CODEC);
            helper.register(id("config_constant"), ConfigConstant.DATA_CODEC);
            helper.register(id("config_noise"), ConfigNoise.DATA_CODEC);
            helper.register(id("invert"), Invert.DATA_CODEC);
        });
        event.register(Registries.PLACEMENT_MODIFIER_TYPE, id("height_stabilized_count"), () -> HeightStabilizedCount.CODEC);
        event.register(LithostitchedRegistries.MODIFIER_TYPE, id("set_height_limits"), () -> SetHeightLimitsModifier.CODEC);
        event.register(LithostitchedRegistries.LOAD_PREDICATE_TYPE, id("config"), () -> ConfigLoadPredicate.CODEC);
        event.register(NeoForgeRegistries.CONDITION_SERIALIZERS.key(), id("config"), () -> ConfigResourceCondition.CODEC);
    }

    private void registerEnabledPacks(final AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA || !Tectonic.isEnabled()) {
            return;
        }

        var modInfo = ModList.get().getModContainerById(Tectonic.MOD_ID).orElseThrow().getModInfo();
        var contents = modInfo.getOwningFile().getFile().getContents();
        String packId = "mod/" + id(PACK_PATH);
        var knownPack = new KnownPack("neoforge", packId, modInfo.getVersion().toString());
        var location = new PackLocationInfo(packId, Component.literal("Tectonic"), PackSource.BUILT_IN, Optional.of(knownPack));

        // NeoForge #2724: the default supplier reads overlays from the JAR root.
        var supplier = new JarContentsPackResources.JarContentsResourcesSupplier(contents, PACK_PATH) {
            @Override
            public Stream<PackResources> openResources(PackLocationInfo info, Pack.Metadata metadata) {
                if (metadata.overlays().isEmpty()) {
                    return super.openResources(info, metadata);
                }
                var overlays = metadata.overlays().stream()
                    .<PackResources>map(overlay -> new JarContentsPackResources(info, contents, PACK_PATH + "/" + overlay))
                    .toList();
                return Stream.of(new OverlayedPackResources(openMetadata(info), overlays));
            }
        };
        var pack = Pack.readMetaAndCreate(location, supplier, PackType.SERVER_DATA, new PackSelectionConfig(true, Pack.Position.TOP, false));
        if (pack != null) {
            event.addRepositorySource(consumer -> consumer.accept(pack));
        }
    }

    private void registerCommands(final RegisterCommandsEvent event) {
        TectonicCommand.register(event.getDispatcher());
    }
}
