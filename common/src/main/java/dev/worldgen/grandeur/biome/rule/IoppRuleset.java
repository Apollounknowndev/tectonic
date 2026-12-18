package dev.worldgen.grandeur.biome.rule;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.worldgen.grandeur.Grandeur;
import dev.worldgen.grandeur.biome.Major;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.RegistryFileCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A complete biome layout: the zone tables the noise pass fills in, the ocean and mountain tables,
 * and the IOPP rules. Loaded from the datapack registry {@code grandeur:iopp_ruleset}
 * ({@code data/<namespace>/grandeur/iopp_ruleset/<name>.json}).
 *
 * @param regionSize  side of a quota region in blocks: a multiple of 16, at least 4x the largest rule radius
 * @param blendRadius decorative edge jitter in blocks: at most 16 and below the smallest scale class
 * @param calibrationRadius half-width, in blocks, of the area around the origin whose land the
 *                    major shares are equalised over. Smaller means fairer near spawn, larger
 *                    lets individual seeds lean further. A wrapped world uses its bounds instead.
 */
public record IoppRuleset(
    int regionSize,
    int blendRadius,
    int calibrationRadius,
    Map<Major, ZoneColumns> zones,
    Map<Major.Group, OceanPair> oceans,
    List<MountainMapping> mountains,
    List<IoppRule> rules
) {
    public static final ResourceKey<Registry<IoppRuleset>> REGISTRY_KEY = ResourceKey.createRegistryKey(Grandeur.id("iopp_ruleset"));

    public static final Codec<IoppRuleset> CODEC = RecordCodecBuilder.<IoppRuleset>create(instance -> instance.group(
        Codec.INT.optionalFieldOf("region_size", 512).forGetter(IoppRuleset::regionSize),
        Codec.INT.optionalFieldOf("blend_radius", 12).forGetter(IoppRuleset::blendRadius),
        Codec.intRange(1024, 65536).optionalFieldOf("calibration_radius", 16384).forGetter(IoppRuleset::calibrationRadius),
        Codec.unboundedMap(Major.CODEC, ZoneColumns.CODEC).fieldOf("zones").forGetter(IoppRuleset::zones),
        Codec.unboundedMap(Major.Group.CODEC, OceanPair.CODEC).fieldOf("oceans").forGetter(IoppRuleset::oceans),
        MountainMapping.CODEC.listOf().optionalFieldOf("mountains", List.of()).forGetter(IoppRuleset::mountains),
        IoppRule.CODEC.listOf().optionalFieldOf("rules", List.of()).forGetter(IoppRuleset::rules)
    ).apply(instance, IoppRuleset::new)).validate(IoppRuleset::validate);

    public static final Codec<Holder<IoppRuleset>> HOLDER_CODEC = RegistryFileCodec.create(REGISTRY_KEY, CODEC);

    private static DataResult<IoppRuleset> validate(IoppRuleset set) {
        if (set.regionSize <= 0 || set.regionSize % 16 != 0) {
            return DataResult.error(() -> "region_size must be a positive multiple of 16 (chunk aligned), got " + set.regionSize);
        }
        int largest = set.rules.stream().mapToInt(IoppRuleset::footprint).max().orElse(ScaleClass.S128.maxRadius);
        if (set.regionSize < 4 * largest) {
            return DataResult.error(() -> "region_size " + set.regionSize + " must be at least 4x the largest rule radius (" + largest + ")");
        }
        if (set.blendRadius < 0 || set.blendRadius > 16 || set.blendRadius >= ScaleClass.SMALLEST_RADIUS) {
            return DataResult.error(() -> "blend_radius must be between 0 and 16 blocks, got " + set.blendRadius);
        }
        for (Major major : Major.VALUES) {
            if (!set.zones.containsKey(major)) {
                return DataResult.error(() -> "zones is missing \"" + major.getSerializedName() + "\"");
            }
        }
        for (Major.Group group : Major.Group.VALUES) {
            if (!set.oceans.containsKey(group)) {
                return DataResult.error(() -> "oceans is missing \"" + group.getSerializedName() + "\"");
            }
        }
        Set<String> ids = new HashSet<>();
        for (IoppRule rule : set.rules) {
            if (!ids.add(rule.id())) {
                return DataResult.error(() -> "duplicate IOPP rule id \"" + rule.id() + "\"");
            }
        }
        return DataResult.success(set);
    }

    /** Farthest a rule reaches from its anchor, in blocks. */
    private static int footprint(IoppRule rule) {
        int radius = rule.quota().patch().map(IoppRule.IntRange::max).orElse(rule.scaleClass().maxRadius);
        if (rule.type() == IoppRule.Type.BORDER) {
            radius = Math.max(radius, rule.border().orElseThrow().thicknessClass().maxRadius);
        }
        return radius;
    }

    public record ZoneColumns(Holder<Biome> flat, Holder<Biome> forest, Holder<Biome> elevated, Holder<Biome> weird, Holder<Biome> riverMesh) {
        public static final Codec<ZoneColumns> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Biome.CODEC.fieldOf("flat").forGetter(ZoneColumns::flat),
            Biome.CODEC.fieldOf("forest").forGetter(ZoneColumns::forest),
            Biome.CODEC.fieldOf("elevated").forGetter(ZoneColumns::elevated),
            Biome.CODEC.fieldOf("weird").forGetter(ZoneColumns::weird),
            Biome.CODEC.fieldOf("river_mesh").forGetter(ZoneColumns::riverMesh)
        ).apply(instance, ZoneColumns::new));

        public Holder<Biome> get(Major.Column column) {
            return switch (column) {
                case FLAT -> flat;
                case FOREST -> forest;
                case ELEVATED -> elevated;
                case WEIRD -> weird;
                case RIVER_MESH -> riverMesh;
            };
        }
    }

    public record OceanPair(Holder<Biome> shallow, Holder<Biome> deep) {
        public static final Codec<OceanPair> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Biome.CODEC.fieldOf("shallow").forGetter(OceanPair::shallow),
            Biome.CODEC.fieldOf("deep").forGetter(OceanPair::deep)
        ).apply(instance, OceanPair::new));
    }

    /** Replaces a summit biome from the terrain with a mountain biome (the same biome keeps it). */
    public record MountainMapping(Holder<Biome> from, Holder<Biome> to) {
        public static final Codec<MountainMapping> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Biome.CODEC.fieldOf("from").forGetter(MountainMapping::from),
            Biome.CODEC.fieldOf("to").forGetter(MountainMapping::to)
        ).apply(instance, MountainMapping::new));
    }
}
