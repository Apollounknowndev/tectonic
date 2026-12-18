package net.shiroha233.roadweaver.network.platform;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.shiroha233.roadweaver.core.model.MapSnapshotPatch;

/**
 * 服务端地图 patch 推送桥接。
 */
public final class ServerMapPatchBridge {
    private ServerMapPatchBridge() {}

    public static void broadcast(ServerLevel level, ResourceLocation dimensionId, MapSnapshotPatch patch) {
        net.shiroha233.roadweaver.network.platform.neoforge.ServerMapPatchBridgeImpl.broadcast(level, dimensionId, patch);
    }
}