package dev.worldgen.grandeur.biome.rule;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.worldgen.grandeur.Grandeur;
import dev.worldgen.grandeur.biome.Major;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.biome.Biome;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * One IOPP rule. Rules resolve largest {@link ScaleClass} first, then by ascending {@code priority};
 * a cell claimed by an earlier rule can't be taken by a later one.
 *
 * @param zone        a major ({@code badlands}) or group ({@code tropical}); empty means any zone
 * @param probability density, applied after zone, climate and quota checks
 * @param host        isle rules only: the biomes the isle is carved into
 */
public record IoppRule(
    String id,
    Type type,
    int priority,
    ScaleClass scaleClass,
    Optional<String> zone,
    ClimateFilter climate,
    float probability,
    RarityMode rarityMode,
    Quota quota,
    Optional<BorderSpec> border,
    Optional<HolderSet<Biome>> host,
    Holder<Biome> resultBiome
) {
    public static final Codec<IoppRule> CODEC = RecordCodecBuilder.<IoppRule>create(instance -> instance.group(
        Codec.STRING.fieldOf("id").forGetter(IoppRule::id),
        Type.CODEC.optionalFieldOf("type", Type.NORMAL).forGetter(IoppRule::type),
        Codec.INT.optionalFieldOf("priority", 0).forGetter(IoppRule::priority),
        ScaleClass.CODEC.fieldOf("scale_class").forGetter(IoppRule::scaleClass),
        Codec.STRING.optionalFieldOf("zone").forGetter(IoppRule::zone),
        ClimateFilter.CODEC.optionalFieldOf("climate", ClimateFilter.ANY).forGetter(IoppRule::climate),
        Codec.floatRange(0f, 1f).optionalFieldOf("probability", 1f).forGetter(IoppRule::probability),
        RarityMode.CODEC.optionalFieldOf("rarity_mode", RarityMode.WEIGHTED).forGetter(IoppRule::rarityMode),
        Quota.CODEC.optionalFieldOf("quota", Quota.DEFAULT).forGetter(IoppRule::quota),
        BorderSpec.CODEC.optionalFieldOf("border").forGetter(IoppRule::border),
        Biome.LIST_CODEC.optionalFieldOf("host").forGetter(IoppRule::host),
        Biome.CODEC.fieldOf("result_biome").forGetter(IoppRule::resultBiome)
    ).apply(instance, IoppRule::new)).validate(IoppRule::validate);

    private static DataResult<IoppRule> validate(IoppRule rule) {
        String at = "IOPP rule '" + rule.id + "': ";
        if (rule.type == Type.BORDER && rule.border.isEmpty()) {
            return DataResult.error(() -> at + "type \"border\" requires a \"border\" object");
        }
        if (rule.type == Type.ISLE && rule.host.isEmpty() && rule.border.isEmpty()) {
            return DataResult.error(() -> at + "type \"isle\" requires a \"host\"");
        }
        if (rule.zone.isPresent() && zoneMatcher(rule.zone.get()) == null) {
            return DataResult.error(() -> at + "unknown zone \"" + rule.zone.get() + "\"; use a major ("
                + String.join(", ", Arrays.stream(Major.VALUES).map(Major::getSerializedName).toList())
                + ") or a group (" + String.join(", ", Arrays.stream(Major.Group.VALUES).map(Major.Group::getSerializedName).toList()) + ")");
        }
        if (rule.quota.patch.isPresent() && rule.quota.patch.get().max > rule.scaleClass.maxRadius) {
            return DataResult.error(() -> at + "quota.patch max " + rule.quota.patch.get().max
                + " is larger than scale_class " + rule.scaleClass.name() + " (" + rule.scaleClass.maxRadius + ")");
        }
        if (rule.rarityMode == RarityMode.BINARY && rule.quota.perRegion.orElse(1) > 1) {
            Grandeur.LOGGER.warn("{}rarity_mode \"binary\" only means something when quota.per_region <= 1; placing at most one patch per region", at);
        }
        if (rule.type == Type.NORMAL && rule.border.isPresent()) {
            Grandeur.LOGGER.debug("{}\"border\" is ignored on a normal rule", at);
        }
        return DataResult.success(rule);
    }

    /** Host set for border and isle rules. Isles may also give it inside "border". */
    public HolderSet<Biome> hostSet() {
        return host.orElseGet(() -> border.orElseThrow().host());
    }

    /**
     * Returns a mask over {@link Major#VALUES} for a zone name, or null if the name is unknown.
     */
    public static boolean[] zoneMatcher(String zone) {
        boolean[] mask = new boolean[Major.VALUES.length];
        for (Major major : Major.VALUES) {
            if (major.getSerializedName().equals(zone)) {
                mask[major.ordinal()] = true;
                return mask;
            }
        }
        for (Major.Group group : Major.Group.VALUES) {
            if (group.getSerializedName().equals(zone)) {
                for (Major major : Major.VALUES) {
                    mask[major.ordinal()] = major.group() == group;
                }
                return mask;
            }
        }
        return null;
    }

    public enum Type implements StringRepresentable {
        /** Primary biome claimant. */
        NORMAL,
        /** Ring along the inside edge of a host. */
        BORDER,
        /** Patch carved inside a host. */
        ISLE;

        public static final Codec<Type> CODEC = StringRepresentable.fromEnum(Type::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase();
        }
    }

    public enum RarityMode implements StringRepresentable {
        /** Each of the region's quota slots is rolled against probability. */
        WEIGHTED,
        /** One roll per region; on success the patch is guaranteed (TerrainControl rarity). */
        BINARY;

        public static final Codec<RarityMode> CODEC = StringRepresentable.fromEnum(RarityMode::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase();
        }
    }

    /** Inclusive [min, max] climate range within [-1, 1]. */
    public record Range(float min, float max) {
        public static final Codec<Range> CODEC = Codec.floatRange(-1f, 1f).listOf().comapFlatMap(list -> {
            if (list.size() != 2) {
                return DataResult.error(() -> "climate range must be [min, max], got " + list);
            }
            if (list.get(0) > list.get(1)) {
                return DataResult.error(() -> "climate range min > max: " + list);
            }
            return DataResult.success(new Range(list.get(0), list.get(1)));
        }, range -> List.of(range.min, range.max));

        public boolean contains(float value) {
            return value >= min && value <= max;
        }
    }

    /** Inclusive [min, max] block radius. */
    public record IntRange(int min, int max) {
        public static final Codec<IntRange> CODEC = Codec.intRange(1, 4096).listOf().comapFlatMap(list -> {
            if (list.size() != 2 || list.get(0) > list.get(1)) {
                return DataResult.error(() -> "patch must be [min, max] with min <= max, got " + list);
            }
            return DataResult.success(new IntRange(list.get(0), list.get(1)));
        }, range -> List.of(range.min, range.max));
    }

    /** Continuous eligibility ranges over the raw climate noise. Omitted fields accept anything. */
    public record ClimateFilter(
        Optional<Range> temperature,
        Optional<Range> humidity,
        Optional<Range> continentalness,
        Optional<Range> erosion,
        Optional<Range> weirdness
    ) {
        public static final ClimateFilter ANY = new ClimateFilter(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        public static final Codec<ClimateFilter> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Range.CODEC.optionalFieldOf("temperature").forGetter(ClimateFilter::temperature),
            Range.CODEC.optionalFieldOf("humidity").forGetter(ClimateFilter::humidity),
            Range.CODEC.optionalFieldOf("continentalness").forGetter(ClimateFilter::continentalness),
            Range.CODEC.optionalFieldOf("erosion").forGetter(ClimateFilter::erosion),
            Range.CODEC.optionalFieldOf("weirdness").forGetter(ClimateFilter::weirdness)
        ).apply(instance, ClimateFilter::new));

        public boolean test(float t, float h, float c, float e, float w) {
            return ok(temperature, t) && ok(humidity, h) && ok(continentalness, c) && ok(erosion, e) && ok(weirdness, w);
        }

        private static boolean ok(Optional<Range> range, float value) {
            return range.isEmpty() || range.get().contains(value);
        }
    }

    /**
     * @param perRegion most patches (or border segments) one region may own; unset means one patch,
     *                  or no limit on border segments
     * @param patch     block radius range; defaults to the scale class's range (border segments: the
     *                  thickness class's)
     */
    public record Quota(Optional<Integer> perRegion, Optional<IntRange> patch) {
        public static final Quota DEFAULT = new Quota(Optional.empty(), Optional.empty());
        public static final Codec<Quota> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.intRange(0, 1024).optionalFieldOf("per_region").forGetter(Quota::perRegion),
            IntRange.CODEC.optionalFieldOf("patch").forGetter(Quota::patch)
        ).apply(instance, Quota::new));
    }

    /**
     * @param thicknessClass ring width, as a block radius tier
     * @param notNear        no ring cell may lie within its thickness of these biomes
     * @param minDistance    0 for a continuous ring; otherwise the ring is split into segments
     *                       whose anchors are at least this many blocks apart
     */
    public record BorderSpec(HolderSet<Biome> host, ScaleClass thicknessClass, List<HolderSet<Biome>> notNear, int minDistance) {
        public static final Codec<BorderSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Biome.LIST_CODEC.fieldOf("host").forGetter(BorderSpec::host),
            ScaleClass.CODEC.fieldOf("thickness_class").forGetter(BorderSpec::thicknessClass),
            Biome.LIST_CODEC.listOf().optionalFieldOf("not_near", List.of()).forGetter(BorderSpec::notNear),
            Codec.intRange(0, 4096).optionalFieldOf("min_distance", 0).forGetter(BorderSpec::minDistance)
        ).apply(instance, BorderSpec::new));
    }
}
