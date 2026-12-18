package net.shiroha233.roadweaver.network.platform;

import net.minecraft.resources.ResourceLocation;
import net.shiroha233.roadweaver.core.model.MapLoadPhase;

/**
 * 客户端网络桥接
 */
public final class ClientNetBridge {
    private ClientNetBridge() {}

    public static void requestSnapshot(int requestSeq,
                                       ResourceLocation dimensionId,
                                       MapLoadPhase phase,
                                       int responseIndex,
                                       int minX,
                                       int minZ,
                                       int maxX,
                                       int maxZ) {
        net.shiroha233.roadweaver.network.platform.neoforge.ClientNetBridgeImpl.requestSnapshot(requestSeq, dimensionId, phase, responseIndex, minX, minZ, maxX, maxZ);
    }

    public static void requestTeleport(int x, int y, int z) {
        net.shiroha233.roadweaver.network.platform.neoforge.ClientNetBridgeImpl.requestTeleport(x, y, z);
    }

    public static void requestManualConnect(int ax, int az, int bx, int bz) {
        net.shiroha233.roadweaver.network.platform.neoforge.ClientNetBridgeImpl.requestManualConnect(ax, az, bx, bz);
    }

    public static void requestSearch(int requestSeq, ResourceLocation dimensionId, String query) {
        net.shiroha233.roadweaver.network.platform.neoforge.ClientNetBridgeImpl.requestSearch(requestSeq, dimensionId, query);
    }

    public static void requestRawPathDebug(int requestSeq, ResourceLocation dimensionId) {
        net.shiroha233.roadweaver.network.platform.neoforge.ClientNetBridgeImpl.requestRawPathDebug(requestSeq, dimensionId);
    }
}
