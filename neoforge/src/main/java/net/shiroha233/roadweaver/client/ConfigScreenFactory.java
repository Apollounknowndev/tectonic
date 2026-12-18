package net.shiroha233.roadweaver.client;

import net.minecraft.client.gui.screens.Screen;

/**
 * 配置屏幕工厂 - 平台抽象接口
 * GRANDEUR: delegates directly to the NeoForge implementation (Architectury removed)
 */
public class ConfigScreenFactory {
    
    public static Screen createConfigScreen(Screen parent) {
        return net.shiroha233.roadweaver.client.neoforge.ConfigScreenFactoryImpl.createConfigScreen(parent);
    }
}
