/* SPDX-License-Identifier: AGPL-3.0-only */

package com.fexl.circumnavigate.network;

import com.fexl.circumnavigate.core.DimensionTransformer;
import com.fexl.circumnavigate.network.packet.DimensionWrappingPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.neoforged.neoforge.network.configuration.ICustomConfigurationTask;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.function.Consumer;

/**
 * Sends every wrapped dimension's settings to a joining client during the configuration phase.
 */
public record WrappingDataConfigurationTask(ServerConfigurationPacketListenerImpl listener) implements ICustomConfigurationTask {
	public static final ConfigurationTask.Type TYPE = new ConfigurationTask.Type(ResourceLocation.fromNamespaceAndPath("circumnavigate", "wrapping_data"));

	public WrappingDataConfigurationTask(net.minecraft.network.protocol.configuration.ServerConfigurationPacketListener listener) {
		this((ServerConfigurationPacketListenerImpl) listener);
	}

	@Override
	public void run(Consumer<CustomPacketPayload> sender) {
		var server = ServerLifecycleHooks.getCurrentServer();
		if (server != null) {
			for (ServerLevel level : server.getAllLevels()) {
				if (level.getTransformer().equals(DimensionTransformer.DISABLED)) continue;
				sender.accept(new DimensionWrappingPayload(level.dimension(), level.getTransformer().wrappingSettings));
			}
		}
		listener.finishCurrentTask(TYPE);
	}

	@Override
	public ConfigurationTask.Type type() {
		return TYPE;
	}
}
