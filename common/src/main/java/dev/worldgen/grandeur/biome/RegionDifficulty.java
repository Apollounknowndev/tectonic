package dev.worldgen.grandeur.biome;

/**
 * Difficulty of an IOPP region, set by which faction dominates it. Regions near the world origin
 * (where players spawn) are Safe and get harder with distance; a seeded roll moves some regions one
 * tier, so the map isn't a set of perfect rings. Structure gating will read this; nothing does yet.
 */
public enum RegionDifficulty {
    SAFE, NEUTRAL, CHAOTIC;

    /** Distance, in regions, at which the base tier changes. */
    private static final double NEUTRAL_FROM = 3.0;
    private static final double CHAOTIC_FROM = 8.0;
    /** Within this many regions of the origin every region is Safe. */
    private static final double SPAWN_GUARANTEE = 1.5;

    public static RegionDifficulty at(long seed, int regionSize, int blockX, int blockZ) {
        int rx = Math.floorDiv(blockX, regionSize);
        int rz = Math.floorDiv(blockZ, regionSize);
        return ofRegion(seed, rx, rz);
    }

    public static RegionDifficulty ofRegion(long seed, int rx, int rz) {
        double distance = Math.sqrt((rx + 0.5) * (rx + 0.5) + (rz + 0.5) * (rz + 0.5));
        if (distance < SPAWN_GUARANTEE) {
            return SAFE;
        }
        int tier = distance < NEUTRAL_FROM ? 0 : distance < CHAOTIC_FROM ? 1 : 2;
        float roll = Hashing.unit(Hashing.hash(seed ^ 0xD1FFL, rx, rz));
        if (roll < 0.15f) {
            tier++;
        } else if (roll > 0.90f) {
            tier--;
        }
        return values()[Math.max(0, Math.min(2, tier))];
    }
}
