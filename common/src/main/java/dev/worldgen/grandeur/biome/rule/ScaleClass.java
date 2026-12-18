package dev.worldgen.grandeur.biome.rule;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * Patch radius tiers (TerrainControl's GenerationDepth). Larger classes resolve first, so small
 * biomes can't break up the shapes of larger ones.
 */
public enum ScaleClass implements StringRepresentable {
    S128(96, 128), S96(64, 96), S64(48, 64), S32(24, 32);

    public static final Codec<ScaleClass> CODEC = StringRepresentable.fromEnum(ScaleClass::values);
    /** The smallest radius of any class; blend_radius must stay below it. */
    public static final int SMALLEST_RADIUS = 24;

    public final int minRadius;
    public final int maxRadius;

    ScaleClass(int minRadius, int maxRadius) {
        this.minRadius = minRadius;
        this.maxRadius = maxRadius;
    }

    @Override
    public String getSerializedName() {
        return name();
    }
}
