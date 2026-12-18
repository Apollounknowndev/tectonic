package net.shiroha233.roadweaver.map.permission;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class MapAccessPlatformBridge {
    private MapAccessPlatformBridge() {
    }

    public static MapAccessPolicy getPolicy(MinecraftServer server) {
        return net.shiroha233.roadweaver.map.permission.neoforge.MapAccessPlatformBridgeImpl.getPolicy(server);
    }

    public static void setPolicy(MinecraftServer server, MapAccessPolicy policy) {
        net.shiroha233.roadweaver.map.permission.neoforge.MapAccessPlatformBridgeImpl.setPolicy(server, policy);
    }

    public static void syncPlayer(ServerPlayer player) {
        net.shiroha233.roadweaver.map.permission.neoforge.MapAccessPlatformBridgeImpl.syncPlayer(player);
    }

    public static void syncAll(MinecraftServer server) {
        net.shiroha233.roadweaver.map.permission.neoforge.MapAccessPlatformBridgeImpl.syncAll(server);
    }
}
