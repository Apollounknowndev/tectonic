/* SPDX-License-Identifier: AGPL-3.0-only */

package com.fexl.circumnavigate;

import com.fexl.circumnavigate.command.SeamCommand;
import com.fexl.circumnavigate.network.WrappingDataConfigurationTask;
import com.fexl.circumnavigate.network.packet.DimensionWrappingPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Common setup for Circumnavigate's world wrapping. Ported from Fabric to NeoForge;
 * called from the main NeoForge mod class instead of being its own mod.
 */
public class Circumnavigate {
	public static final String MOD_ID = "circumnavigate";
	public static final Logger LOGGER = LogManager.getLogger(StringUtils.capitalize(MOD_ID));

	public static final boolean DEV_MODE = System.getProperty("env", "").equals("dev");

	public static void init(IEventBus modEventBus) {
		modEventBus.addListener(Circumnavigate::registerPayloads);
		modEventBus.addListener(Circumnavigate::registerConfigurationTasks);
		NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> SeamCommand.register(event.getDispatcher()));
	}

	private static void registerPayloads(RegisterPayloadHandlersEvent event) {
		PayloadRegistrar registrar = event.registrar("1").optional();

		//Sent by the server during configuration so the client knows each dimension's wrapping settings.
		registrar.configurationToClient(DimensionWrappingPayload.TYPE, DimensionWrappingPayload.STREAM_CODEC,
			(payload, context) -> CircumnavigateClient.receiveWrappingData(payload));
	}

	private static void registerConfigurationTasks(RegisterConfigurationTasksEvent event) {
		//Replaces the Fabric version's ServerConfigurationPacketListenerImplMixin.
		if (event.getListener().hasChannel(DimensionWrappingPayload.TYPE)) {
			event.register(new WrappingDataConfigurationTask(event.getListener()));
		}
	}
}
