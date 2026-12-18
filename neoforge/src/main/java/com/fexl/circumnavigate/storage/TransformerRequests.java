/* SPDX-License-Identifier: AGPL-3.0-only */

package com.fexl.circumnavigate.storage;

import com.fexl.circumnavigate.core.DimensionTransformer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.ArrayList;
import java.util.List;

/**
 * Storage for context propagation down call stacks.
 */
public class TransformerRequests {
	/**
	 * Transformer used by ChunkTrackingView's static distance checks. Kept per thread: in singleplayer the
	 * render thread (client view culling) and the server thread (chunk tracking) both set it, and sharing one
	 * field let each side read the other's transformer, so chunks were sent or culled wrongly.
	 */
	private static final ThreadLocal<DimensionTransformer> CHUNK_MAP_TRANSFORMER = ThreadLocal.withInitial(() -> DimensionTransformer.DISABLED);

	public static DimensionTransformer getChunkMapTransformer() {
		return CHUNK_MAP_TRANSFORMER.get();
	}

	public static void setChunkMapTransformer(DimensionTransformer transformer) {
		CHUNK_MAP_TRANSFORMER.set(transformer != null ? transformer : DimensionTransformer.DISABLED);
	}

	public static MinecraftServer server = null;
	public static ServerLevel noiseLevel;
	public static List<ChunkAccess> structureChunks = new ArrayList<>();
}
