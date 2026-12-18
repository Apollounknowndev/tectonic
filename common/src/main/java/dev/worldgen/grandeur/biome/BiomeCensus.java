package dev.worldgen.grandeur.biome;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Samples a square of a hybrid-source world on a grid and tallies what it finds: major shares of the
 * landmass, the column split inside zones, and every biome. The {@code /grandeur biomestats} command
 * and the balance GameTest both use it.
 */
public final class BiomeCensus {
    public final int[] majors = new int[Major.VALUES.length];
    public final int[] columns = new int[Major.Column.VALUES.length];
    public final int[] categories = new int[Major.Category.VALUES.length];
    public final Map<Holder<Biome>, Integer> biomes = new LinkedHashMap<>();
    /** Ocean samples beside land whose temperature group is more than one step away. */
    public int oceanGroupClashes;
    public int landmass;
    /** Samples whose biome an IOPP rule placed. */
    public int claimed;
    public int samples;

    /**
     * @param withClaims include IOPP claims (slower: resolves the region layers); without them
     *                   the biome tally shows only the noise layout
     */
    public static BiomeCensus run(HybridBiomeSource source, Climate.Sampler sampler, int centerX, int centerZ, int radius, int stride, boolean withClaims) {
        BiomeCensus census = new BiomeCensus();
        int steps = radius * 2 / stride;
        HybridBiomeSource.Sample[] previousRow = new HybridBiomeSource.Sample[steps + 1];
        for (int sz = 0; sz <= steps; sz++) {
            HybridBiomeSource.Sample left = null;
            for (int sx = 0; sx <= steps; sx++) {
                int x = centerX - radius + sx * stride;
                int z = centerZ - radius + sz * stride;
                HybridBiomeSource.Sample s = source.sampleSurface(QuartPos.fromBlock(x), QuartPos.fromBlock(z), sampler, withClaims);
                census.add(s);
                census.checkOceanEdge(s, left);
                census.checkOceanEdge(s, previousRow[sx]);
                previousRow[sx] = s;
                left = s;
            }
        }
        return census;
    }

    private void add(HybridBiomeSource.Sample s) {
        samples++;
        categories[s.category().ordinal()]++;
        biomes.merge(s.biome(), 1, Integer::sum);
        if (s.claimed()) {
            claimed++;
        }
        if (s.category().isLandmass()) {
            landmass++;
            majors[s.major().ordinal()]++;
        }
        if (s.category() == Major.Category.LAND || s.category() == Major.Category.RIVER) {
            columns[s.column().ordinal()]++;
        }
    }

    private void checkOceanEdge(HybridBiomeSource.Sample a, HybridBiomeSource.Sample b) {
        if (b == null || a.category().isOcean() == b.category().isOcean()) {
            return;
        }
        HybridBiomeSource.Sample ocean = a.category().isOcean() ? a : b;
        HybridBiomeSource.Sample land = ocean == a ? b : a;
        if (!land.category().isLandmass()) {
            return;
        }
        if (Math.abs(ocean.major().group().ordinal() - land.major().group().ordinal()) > 1) {
            oceanGroupClashes++;
        }
    }

    /** Share of the landmass per major, 0..1. */
    public Map<Major, Double> majorShares() {
        Map<Major, Double> out = new EnumMap<>(Major.class);
        for (Major m : Major.VALUES) {
            out.put(m, landmass == 0 ? 0 : majors[m.ordinal()] / (double) landmass);
        }
        return out;
    }

    /** Share of zone land (land and rivers) per column, 0..1. */
    public Map<Major.Column, Double> columnShares() {
        int total = 0;
        for (int c : columns) {
            total += c;
        }
        Map<Major.Column, Double> out = new EnumMap<>(Major.Column.class);
        for (Major.Column c : Major.Column.VALUES) {
            out.put(c, total == 0 ? 0 : columns[c.ordinal()] / (double) total);
        }
        return out;
    }

    public Major dominant() {
        Major best = Major.VALUES[0];
        for (Major m : Major.VALUES) {
            if (majors[m.ordinal()] > majors[best.ordinal()]) {
                best = m;
            }
        }
        return best;
    }

    public int count(Holder<Biome> biome) {
        return biomes.getOrDefault(biome, 0);
    }

    /** Biomes by count, most common first, as "id: percent of all samples". */
    public String topBiomes(int limit) {
        return biomes.entrySet().stream()
            .sorted(Map.Entry.<Holder<Biome>, Integer>comparingByValue().reversed())
            .limit(limit)
            .map(e -> e.getKey().getRegisteredName() + " " + pct(e.getValue() / (double) samples))
            .collect(Collectors.joining(", "));
    }

    public static String pct(double share) {
        return String.format("%.1f%%", share * 100);
    }
}
