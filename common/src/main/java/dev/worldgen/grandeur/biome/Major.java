package dev.worldgen.grandeur.biome;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * The eight major biomes (zones). Each temperature group is split in two by humidity, drier half
 * first, so {@code ordinal() / 2} is the group and {@code ordinal() % 2} is the humidity half.
 */
public enum Major implements StringRepresentable {
    TUNDRA, TAIGA,
    PLAINS, SWAMP,
    SAVANNA, JUNGLE,
    DESERT, BADLANDS;

    public static final Codec<Major> CODEC = StringRepresentable.fromEnum(Major::values);
    public static final Major[] VALUES = values();

    public Group group() {
        return Group.VALUES[ordinal() / 2];
    }

    public static Major of(Group group, boolean wet) {
        return VALUES[group.ordinal() * 2 + (wet ? 1 : 0)];
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase();
    }

    /**
     * The spec's Biome Groups: coarse thermal regions, coldest first. A zone filter may name a
     * group instead of a major.
     */
    public enum Group implements StringRepresentable {
        FROZEN, TEMPERATE, TROPICAL, ARID;

        public static final Codec<Group> CODEC = StringRepresentable.fromEnum(Group::values);
        public static final Group[] VALUES = values();

        @Override
        public String getSerializedName() {
            return name().toLowerCase();
        }
    }

    /** Sub-biome slot within a zone, with its target share of the zone's land. */
    public enum Column {
        FLAT(0.45f), FOREST(0.20f), ELEVATED(0.15f), WEIRD(0.15f), RIVER_MESH(0.05f);

        public static final Column[] VALUES = values();
        public final float share;

        Column(float share) {
            this.share = share;
        }
    }

    /** What the multi-noise delegate (Tectonic's terrain) says a spot is. */
    public enum Category {
        LAND, RIVER, OCEAN, DEEP_OCEAN, MOUNTAIN, PASSTHROUGH;

        public static final Category[] VALUES = values();

        public boolean isOcean() {
            return this == OCEAN || this == DEEP_OCEAN;
        }

        /** Counts as landmass for the major-biome shares. */
        public boolean isLandmass() {
            return this == LAND || this == RIVER || this == MOUNTAIN;
        }
    }
}
