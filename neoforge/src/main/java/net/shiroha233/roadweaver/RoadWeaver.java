/* SPDX-License-Identifier: MIT */
/* Copyright (c) 2025 shiroha-233. Merged into GRANDEUR; see NOTICE.md and licenses/roadweaver-MIT.txt. */

package net.shiroha233.roadweaver;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PermissionsChangedEvent;
import net.shiroha233.roadweaver.command.MapAccessCommand;
import net.shiroha233.roadweaver.config.ConfigService;
import net.shiroha233.roadweaver.network.neoforge.MapNetwork;
import net.shiroha233.roadweaver.persistence.files.FileBackedAccurateSampleStore;
import net.shiroha233.roadweaver.planning.neoforge.ServerPlanningHooks;
import net.shiroha233.roadweaver.terrain.accurate.AccurateSampleStoreProviders;
import net.shiroha233.roadweaver.worldgen.road.neoforge.RoadFeatureRegistry;
import net.shiroha233.roadweaver.worldgen.structure.neoforge.StructureRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Road generation, merged from RoadWeaver (MIT, shiroha-233).
 * <p>
 * RoadWeaver was its own mod; in GRANDEUR it is started from the main NeoForge mod class
 * instead. Its registry entries, data, assets and config folder keep the {@code roadweaver}
 * namespace so existing worlds, datapacks and configs carry over.
 */
public final class RoadWeaver {

    /** Namespace for RoadWeaver's registry entries, data and assets. No longer a separate mod id. */
    public static final String MOD_ID = "roadweaver";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private RoadWeaver() {
    }

    public static void init(IEventBus modEventBus) {
        LOGGER.info("Initializing RoadWeaver road generation...");

        ConfigService.load();
        AccurateSampleStoreProviders.install(level -> FileBackedAccurateSampleStore.create(level));

        StructureRegistry.register(modEventBus);
        RoadFeatureRegistry.register(modEventBus);
        MapNetwork.register(modEventBus);

        NeoForge.EVENT_BUS.addListener(RoadWeaver::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(RoadWeaver::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(RoadWeaver::onPermissionsChanged);

        ServerPlanningHooks.register(modEventBus);

        if (FMLLoader.getDist() == Dist.CLIENT) {
            NeoForge.EVENT_BUS.addListener(RoadWeaver::onClientLoggingIn);
            NeoForge.EVENT_BUS.addListener(RoadWeaver::onClientLoggingOut);
        }
    }

    public static Logger getLogger() {
        return LOGGER;
    }

    private static void onClientLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        net.shiroha233.roadweaver.client.map.cache.MapSnapshotCache.clearNow();
    }

    private static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        net.shiroha233.roadweaver.client.map.cache.MapSnapshotCache.clearNow();
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        MapAccessCommand.register(event.getDispatcher());
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            MapNetwork.syncMapAccess(player);
        }
    }

    private static void onPermissionsChanged(PermissionsChangedEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            MapNetwork.syncMapAccess(player);
        }
    }
}
