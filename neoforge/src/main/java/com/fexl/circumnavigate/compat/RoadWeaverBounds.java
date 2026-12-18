/* SPDX-License-Identifier: AGPL-3.0-only */

package com.fexl.circumnavigate.compat;

import com.fexl.circumnavigate.core.CoordinateConstants;
import com.fexl.circumnavigate.core.DimensionTransformer;
import com.fexl.circumnavigate.options.DimensionWrappingSettings;
import net.minecraft.server.level.ServerLevel;
import net.shiroha233.roadweaver.compat.WorldChunkBounds;

/**
 * Tells RoadWeaver's structure prediction which chunks a wrapped level really generates, so it does not
 * plan roads to structures in the repeated copies of the world past the wrapping seam.
 */
public final class RoadWeaverBounds {
	private RoadWeaverBounds() {
	}

	public static void install() {
		WorldChunkBounds.provider = RoadWeaverBounds::boundsOf;
	}

	private static WorldChunkBounds.Bounds boundsOf(ServerLevel level) {
		DimensionTransformer transformer = level.getTransformer();
		if (transformer == null || transformer == DimensionTransformer.DISABLED) return null;

		DimensionWrappingSettings settings = transformer.wrappingSettings;
		boolean wrapX = settings.xChunkBoundMax() != CoordinateConstants.DISABLING_CHUNK_POS && settings.xChunkBoundMin() != -CoordinateConstants.DISABLING_CHUNK_POS;
		boolean wrapZ = settings.zChunkBoundMax() != CoordinateConstants.DISABLING_CHUNK_POS && settings.zChunkBoundMin() != -CoordinateConstants.DISABLING_CHUNK_POS;
		if (!wrapX && !wrapZ) return null;

		return new WorldChunkBounds.Bounds(
			wrapX ? settings.xChunkBoundMin() : Integer.MIN_VALUE,
			wrapX ? settings.xChunkBoundMax() : Integer.MAX_VALUE,
			wrapZ ? settings.zChunkBoundMin() : Integer.MIN_VALUE,
			wrapZ ? settings.zChunkBoundMax() : Integer.MAX_VALUE);
	}
}
