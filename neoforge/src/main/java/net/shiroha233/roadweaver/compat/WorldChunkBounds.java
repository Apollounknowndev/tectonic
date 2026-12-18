/* SPDX-License-Identifier: MIT */
/* GRANDEUR addition to RoadWeaver; see NOTICE.md. */

package net.shiroha233.roadweaver.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.function.Function;

/**
 * The chunk area a level really generates, for worlds that wrap around (GRANDEUR's world wrapping).
 * <p>
 * Outside that area every chunk is a copy of one inside it, so a structure predicted out there does
 * not exist and a road to it would lead nowhere. RoadWeaver's structure prediction asks this class
 * which chunks are real; GRANDEUR's world wrapping installs the {@link #provider}.
 */
public final class WorldChunkBounds {

    /**
     * Chunks {@code minX <= x < maxX} and {@code minZ <= z < maxZ} are real. An axis that does not wrap
     * uses {@link Integer#MIN_VALUE} and {@link Integer#MAX_VALUE}.
     */
    public record Bounds(int minX, int maxX, int minZ, int maxZ) {
        public boolean containsChunk(int chunkX, int chunkZ) {
            return chunkX >= minX && chunkX < maxX && chunkZ >= minZ && chunkZ < maxZ;
        }
    }

    /** Returns a level's bounds, or {@code null} if the level does not wrap. */
    public static volatile Function<ServerLevel, Bounds> provider = level -> null;

    private WorldChunkBounds() {
    }

    public static Bounds of(ServerLevel level) {
        try {
            return provider.apply(level);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static boolean containsBlock(ServerLevel level, BlockPos pos) {
        Bounds bounds = of(level);
        return bounds == null || bounds.containsChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }
}
