package dev.worldgen.grandeur;

import dev.worldgen.grandeur.biome.HybridBiomeSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * GRANDEUR's hybrid biome generation: climate noise lays out eight equal-share major biomes,
 * then IOPP (insertion-ordered probability placement) rules place designer biomes on top.
 * Biomes, tags and rule files live in the {@code grandeur} namespace.
 */
public final class Grandeur {
    public static final String NAMESPACE = "grandeur";
    public static final Logger LOGGER = LoggerFactory.getLogger("Grandeur");

    private Grandeur() {
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, path);
    }

    /** Level load hook: calibrate the hybrid source once, against the level's thread-safe sampler. */
    public static void onLevelLoad(ServerLevel level) {
        if (level.getChunkSource().getGenerator().getBiomeSource() instanceof HybridBiomeSource hybrid) {
            hybrid.bind(level.getChunkSource().randomState().sampler());
        }
    }
}
