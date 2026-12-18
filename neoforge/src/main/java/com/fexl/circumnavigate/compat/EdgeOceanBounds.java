/* SPDX-License-Identifier: AGPL-3.0-only */

package com.fexl.circumnavigate.compat;

import com.fexl.circumnavigate.core.CoordinateConstants;
import com.fexl.circumnavigate.core.DimensionTransformer;
import com.fexl.circumnavigate.options.DimensionWrappingSettings;
import dev.worldgen.tectonic.worldgen.EdgeOcean;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * Gives Tectonic's {@link EdgeOcean} density function the overworld's wrapping bounds, so the land
 * fades into ocean towards the wrapping seam.
 */
public final class EdgeOceanBounds {
	private static final EdgeOcean.Bounds NO_WRAPPING = new EdgeOcean.Bounds(0, 0, 0, 0, false, false);

	private EdgeOceanBounds() {
	}

	public static void install() {
		EdgeOcean.boundsProvider = EdgeOceanBounds::overworldBounds;
	}

	private static EdgeOcean.Bounds overworldBounds() {
		MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
		if (server == null) return null;

		ServerLevel overworld = server.overworld();
		if (overworld == null) return null;

		DimensionTransformer transformer = overworld.getTransformer();
		if (transformer == null) return null;
		if (transformer == DimensionTransformer.DISABLED) return NO_WRAPPING;

		DimensionWrappingSettings settings = transformer.wrappingSettings;
		boolean wrapX = settings.xChunkBoundMax() != CoordinateConstants.DISABLING_CHUNK_POS && settings.xChunkBoundMin() != -CoordinateConstants.DISABLING_CHUNK_POS;
		boolean wrapZ = settings.zChunkBoundMax() != CoordinateConstants.DISABLING_CHUNK_POS && settings.zChunkBoundMin() != -CoordinateConstants.DISABLING_CHUNK_POS;

		return new EdgeOcean.Bounds(
			settings.xChunkBoundMin() * CoordinateConstants.CHUNK_WIDTH,
			settings.xChunkBoundMax() * CoordinateConstants.CHUNK_WIDTH,
			settings.zChunkBoundMin() * CoordinateConstants.CHUNK_WIDTH,
			settings.zChunkBoundMax() * CoordinateConstants.CHUNK_WIDTH,
			wrapX, wrapZ);
	}
}
