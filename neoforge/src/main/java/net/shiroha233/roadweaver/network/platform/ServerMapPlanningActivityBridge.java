package net.shiroha233.roadweaver.network.platform;

import net.minecraft.server.level.ServerLevel;

/**
 * 自动规划采样活动的服务端地图同步端口。
 */
public final class ServerMapPlanningActivityBridge {
    private ServerMapPlanningActivityBridge() {}

    public static void broadcast(ServerLevel level) {
        net.shiroha233.roadweaver.network.platform.neoforge.ServerMapPlanningActivityBridgeImpl.broadcast(level);
    }
}
