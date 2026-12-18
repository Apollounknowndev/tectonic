package dev.worldgen.grandeur.biome;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Developer Testing Map layout: majors come from jittered Voronoi cells instead of climate noise.
 * The grid is tiled 4x2, and each tile holds one cell of every major in a seeded random order, so
 * every major covers exactly 12.5% of the area over any whole number of tiles.
 * Not representative of player worlds; it exists to check the distribution math and transitions.
 */
public record DevVoronoi(int cellSize) {
    public static final Codec<DevVoronoi> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        Codec.intRange(128, 8192).optionalFieldOf("cell_size", 768).forGetter(DevVoronoi::cellSize)
    ).apply(instance, DevVoronoi::new));

    private static final long SALT = 0x5EEDF00DL;

    public Major major(long seed, int blockX, int blockZ) {
        int gx0 = Math.floorDiv(blockX, cellSize);
        int gz0 = Math.floorDiv(blockZ, cellSize);
        long bestDist = Long.MAX_VALUE;
        int bestX = gx0;
        int bestZ = gz0;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                int gx = gx0 + dx;
                int gz = gz0 + dz;
                long h = Hashing.hash(seed ^ SALT, gx, gz);
                double cx = (gx + 0.15 + 0.7 * Hashing.unit(h)) * cellSize;
                double cz = (gz + 0.15 + 0.7 * Hashing.unit(Hashing.mix(h))) * cellSize;
                long dist = (long) ((cx - blockX) * (cx - blockX) + (cz - blockZ) * (cz - blockZ));
                if (dist < bestDist) {
                    bestDist = dist;
                    bestX = gx;
                    bestZ = gz;
                }
            }
        }
        return assignment(seed, bestX, bestZ);
    }

    private static Major assignment(long seed, int gx, int gz) {
        int tx = Math.floorDiv(gx, 4);
        int tz = Math.floorDiv(gz, 2);
        int[] order = {0, 1, 2, 3, 4, 5, 6, 7};
        Hashing.Rng rng = new Hashing.Rng(Hashing.hash(seed ^ SALT ^ 0x7113L, tx, tz));
        for (int i = order.length - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            int tmp = order[i];
            order[i] = order[j];
            order[j] = tmp;
        }
        return Major.VALUES[order[(gx - 4 * tx) + 4 * (gz - 2 * tz)]];
    }
}
