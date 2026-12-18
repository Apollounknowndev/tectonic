package dev.worldgen.grandeur.biome;

import dev.worldgen.grandeur.Grandeur;
import dev.worldgen.grandeur.biome.rule.IoppRule;
import dev.worldgen.grandeur.biome.rule.IoppRuleset;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A ruleset compiled against the biome registry: every biome the source can see gets a palette
 * index, and lookups (category, zone tables, rule host masks) become array reads. Seed independent.
 */
final class Tables {
    static final TagKey<Biome> PASSTHROUGH = TagKey.create(Registries.BIOME, Grandeur.id("passthrough"));

    final IoppRuleset ruleset;
    final List<Holder<Biome>> palette;
    private final Map<Holder<Biome>, Integer> index = new HashMap<>();
    /** Category of each palette biome when the terrain delegate returns it. */
    final Major.Category[] category;
    /** Mountain replacement per palette biome, or -1. */
    final int[] mountainTo;
    final int[][] zone = new int[Major.VALUES.length][Major.Column.VALUES.length];
    final int[][] ocean = new int[Major.Group.VALUES.length][2];

    /** All rules in resolution order: scale class (largest first), priority, file order. */
    final List<CompiledRule> rules = new ArrayList<>();
    final List<CompiledRule> normals = new ArrayList<>();
    final List<CompiledRule> isles = new ArrayList<>();
    /** Borders whose host exists before the main pass (zones, oceans, terrain biomes). */
    final List<CompiledRule> preBorders = new ArrayList<>();
    /** Borders whose host only appears once the main pass has run. */
    final List<CompiledRule> postBorders = new ArrayList<>();

    Tables(IoppRuleset ruleset, Set<Holder<Biome>> possible) {
        this.ruleset = ruleset;
        this.palette = List.copyOf(new LinkedHashSet<>(possible));
        for (int i = 0; i < palette.size(); i++) {
            index.put(palette.get(i), i);
        }

        mountainTo = new int[palette.size()];
        Arrays.fill(mountainTo, -1);
        for (IoppRuleset.MountainMapping mapping : ruleset.mountains()) {
            mountainTo[idx(mapping.from())] = idx(mapping.to());
        }

        category = new Major.Category[palette.size()];
        for (int i = 0; i < palette.size(); i++) {
            Holder<Biome> biome = palette.get(i);
            if (mountainTo[i] >= 0) {
                category[i] = Major.Category.MOUNTAIN;
            } else if (biome.is(PASSTHROUGH)) {
                category[i] = Major.Category.PASSTHROUGH;
            } else if (biome.is(BiomeTags.IS_DEEP_OCEAN)) {
                category[i] = Major.Category.DEEP_OCEAN;
            } else if (biome.is(BiomeTags.IS_OCEAN)) {
                category[i] = Major.Category.OCEAN;
            } else if (biome.is(BiomeTags.IS_RIVER)) {
                category[i] = Major.Category.RIVER;
            } else {
                category[i] = Major.Category.LAND;
            }
        }

        boolean[] baseViews = new boolean[palette.size()];
        for (Major major : Major.VALUES) {
            IoppRuleset.ZoneColumns columns = ruleset.zones().get(major);
            for (Major.Column column : Major.Column.VALUES) {
                zone[major.ordinal()][column.ordinal()] = idx(columns.get(column));
                baseViews[zone[major.ordinal()][column.ordinal()]] = true;
            }
        }
        for (Major.Group group : Major.Group.VALUES) {
            IoppRuleset.OceanPair pair = ruleset.oceans().get(group);
            ocean[group.ordinal()][0] = idx(pair.shallow());
            ocean[group.ordinal()][1] = idx(pair.deep());
            baseViews[ocean[group.ordinal()][0]] = true;
            baseViews[ocean[group.ordinal()][1]] = true;
        }
        for (int i = 0; i < palette.size(); i++) {
            if (category[i] == Major.Category.PASSTHROUGH) {
                baseViews[i] = true;
            }
            if (mountainTo[i] >= 0) {
                baseViews[mountainTo[i]] = true;
            }
        }

        List<IoppRule> source = ruleset.rules();
        for (int i = 0; i < source.size(); i++) {
            rules.add(new CompiledRule(source.get(i), i, baseViews));
        }
        rules.sort(Comparator.<CompiledRule>comparingInt(r -> r.rule.scaleClass().ordinal())
            .thenComparingInt(r -> r.rule.priority())
            .thenComparingInt(r -> r.fileIndex));
        for (int order = 0; order < rules.size(); order++) {
            CompiledRule rule = rules.get(order);
            rule.order = order;
            switch (rule.rule.type()) {
                case NORMAL -> normals.add(rule);
                case ISLE -> isles.add(rule);
                case BORDER -> (rule.preMain ? preBorders : postBorders).add(rule);
            }
        }
    }

    int idx(Holder<Biome> biome) {
        Integer i = index.get(biome);
        if (i == null) {
            throw new IllegalStateException("Biome " + biome.getRegisteredName() + " is not in the hybrid source's biome list");
        }
        return i;
    }

    /** The biome a cell gets when no rule claims it. */
    int unclaimed(Major.Category cat, int delegateIdx, Major major, Major.Column column) {
        return switch (cat) {
            case LAND -> zone[major.ordinal()][column.ordinal()];
            case RIVER -> zone[major.ordinal()][Major.Column.RIVER_MESH.ordinal()];
            case OCEAN -> ocean[major.group().ordinal()][0];
            case DEEP_OCEAN -> ocean[major.group().ordinal()][1];
            case MOUNTAIN -> mountainTo[delegateIdx];
            case PASSTHROUGH -> delegateIdx;
        };
    }

    boolean[] mask(HolderSet<Biome> set) {
        boolean[] mask = new boolean[palette.size()];
        for (int i = 0; i < palette.size(); i++) {
            mask[i] = set.contains(palette.get(i));
        }
        return mask;
    }

    final class CompiledRule {
        final IoppRule rule;
        final int fileIndex;
        int order;
        final long salt;
        /** Per major, or null for any zone. */
        final boolean[] zones;
        /** Palette mask: border and isle hosts. */
        final boolean[] host;
        /** Palette mask of not_near biomes, or null. */
        final boolean[] notNear;
        final int result;
        /** Border: whether every host biome already exists before the main pass. */
        final boolean preMain;

        CompiledRule(IoppRule rule, int fileIndex, boolean[] baseViews) {
            this.rule = rule;
            this.fileIndex = fileIndex;
            this.salt = Hashing.mix(rule.id().hashCode() * 0x2545F4914F6CDD1DL + 0x1F0BL);
            this.zones = rule.zone().map(IoppRule::zoneMatcher).orElse(null);
            this.result = idx(rule.resultBiome());
            this.host = rule.type() == IoppRule.Type.NORMAL ? null : mask(rule.hostSet());

            boolean[] near = null;
            if (rule.type() == IoppRule.Type.BORDER && !rule.border().orElseThrow().notNear().isEmpty()) {
                near = new boolean[palette.size()];
                for (HolderSet<Biome> set : rule.border().orElseThrow().notNear()) {
                    boolean[] m = mask(set);
                    for (int i = 0; i < m.length; i++) {
                        near[i] |= m[i];
                    }
                }
            }
            this.notNear = near;

            boolean pre = true;
            if (host != null) {
                for (int i = 0; i < host.length; i++) {
                    if (host[i] && !baseViews[i]) {
                        pre = false;
                        break;
                    }
                }
            }
            this.preMain = pre;
        }

        float probability() {
            return rule.probability();
        }

        boolean binary() {
            return rule.rarityMode() == IoppRule.RarityMode.BINARY;
        }

        /** Zone and climate eligibility at a cell. */
        boolean eligible(Major major, float t, float h, float c, float e, float w) {
            return (zones == null || zones[major.ordinal()]) && rule.climate().test(t, h, c, e, w);
        }

        /** Patch radius range in blocks. */
        int minRadius() {
            return rule.quota().patch().map(IoppRule.IntRange::min).orElse(rangeClass().minRadius);
        }

        int maxRadius() {
            return rule.quota().patch().map(IoppRule.IntRange::max).orElse(rangeClass().maxRadius);
        }

        private dev.worldgen.grandeur.biome.rule.ScaleClass rangeClass() {
            return rule.type() == IoppRule.Type.BORDER ? rule.border().orElseThrow().thicknessClass() : rule.scaleClass();
        }
    }
}
