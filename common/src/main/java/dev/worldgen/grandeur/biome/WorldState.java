package dev.worldgen.grandeur.biome;

import dev.worldgen.grandeur.Grandeur;
import dev.worldgen.tectonic.worldgen.EdgeOcean;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Everything the hybrid source knows about one world (one climate sampler): a seed fingerprint,
 * the calibrated noise cut points, and the IOPP region engine.
 * <p>
 * Calibration samples the world's own climate over a wide area of land and picks quantile cut
 * points, so each major gets an equal share of land on average, whatever the noise settings
 * (default, large biomes, Terratonic) do to the raw value ranges.
 */
public final class WorldState {
    /** Quart Y used for the 2D surface layer; depth is forced to 0 there anyway. */
    private static final int SURFACE_QUART = 63 >> 2;

    final Climate.Sampler sampler;
    final BiomeSource delegate;
    final Tables tables;
    final @Nullable DevVoronoi voronoi;
    public final long seed;
    final Calibration calibration;
    private volatile @Nullable RegionEngine engine;

    WorldState(Climate.Sampler sampler, BiomeSource delegate, Tables tables, @Nullable DevVoronoi voronoi) {
        this.sampler = sampler;
        this.delegate = delegate;
        this.tables = tables;
        this.voronoi = voronoi;
        this.seed = fingerprint(sampler);
        long start = System.nanoTime();
        this.calibration = calibrate();
        Grandeur.LOGGER.info("Calibrated hybrid biome layout in {} ms: {}", (System.nanoTime() - start) / 1_000_000, calibration);
    }

    RegionEngine engine() {
        RegionEngine e = engine;
        if (e == null) {
            synchronized (this) {
                e = engine;
                if (e == null) {
                    engine = e = new RegionEngine(this);
                }
            }
        }
        return e;
    }

    public int regionSize() {
        return tables.ruleset.regionSize();
    }

    /**
     * The sampler takes no seed, but its noises differ per seed, so a few samples identify the world.
     */
    static long fingerprint(Climate.Sampler sampler) {
        long h = 0x6A09E667F3BCC908L;
        int[][] points = {{0, 0}, {3089, -1697}, {-7853, 5417}, {12011, 9973}};
        for (int[] p : points) {
            Climate.TargetPoint tp = sampler.sample(p[0], SURFACE_QUART, p[1]);
            h = Hashing.hash(h, tp.temperature() * 31 + tp.humidity(), tp.continentalness() * 31 + tp.erosion(), tp.weirdness());
        }
        return h;
    }

    static Climate.TargetPoint surface(Climate.Sampler sampler, int qx, int qz) {
        Climate.TargetPoint tp = sampler.sample(qx, SURFACE_QUART, qz);
        return new Climate.TargetPoint(tp.temperature(), tp.humidity(), tp.continentalness(), tp.erosion(), 0L, tp.weirdness());
    }

    Holder<Biome> delegate(Climate.TargetPoint tp, int qx, int qy, int qz) {
        if (delegate instanceof MultiNoiseBiomeSource multiNoise) {
            return multiNoise.getNoiseBiome(tp);
        }
        return delegate.getNoiseBiome(qx, qy, qz, sampler);
    }

    Major major(float t, float h, int qx, int qz) {
        return majorWith(calibration, t, h, qx, qz);
    }

    Major.Column column(Major major, float h, float e, float w) {
        Calibration c = calibration;
        if (e < c.erosionCut) {
            return Major.Column.ELEVATED;
        }
        if (w > c.weirdCut) {
            return Major.Column.WEIRD;
        }
        if (h > c.forestCut[major.ordinal()]) {
            return Major.Column.FOREST;
        }
        return Major.Column.FLAT;
    }

    static float f(long quantized) {
        return Climate.unquantizeCoord(quantized);
    }

    /**
     * @param tCuts      temperature quartile cuts between the four groups
     * @param hSplit     per group, the humidity median that splits it into its dry and wet major
     * @param erosionCut erosion below this is the Elevated column
     * @param weirdCut   weirdness above this is the Weird column
     * @param forestCut  per major, humidity above this is the Forest column
     */
    record Calibration(float[] tCuts, float[] hSplit, float erosionCut, float weirdCut, float[] forestCut, int samples) {
        static final Calibration FALLBACK = new Calibration(
            new float[]{-0.45f, -0.15f, 0.2f}, new float[]{-0.1f, 0f, 0f, 0f}, -0.4f, 0.55f,
            new float[]{0.2f, 0.5f, 0.0f, 0.4f, 0.1f, 0.5f, -0.2f, 0.3f}, 0);

        @Override
        public String toString() {
            return "temperature cuts " + Arrays.toString(tCuts) + ", humidity splits " + Arrays.toString(hSplit)
                + ", erosion < " + erosionCut + ", weirdness > " + weirdCut + ", forest humidity " + Arrays.toString(forestCut)
                + " (" + samples + " land samples)";
        }
    }

    private record Sample(float t, float h, float e, float w, int qx, int qz, Major.Category cat) {
    }

    private Calibration calibrate() {
        // A 128x128 grid over the calibration area, or over the whole world if it wraps.
        int minX = -tables.ruleset.calibrationRadius();
        int maxX = -minX;
        int minZ = minX;
        int maxZ = maxX;
        EdgeOcean.Bounds bounds = EdgeOcean.boundsProvider.get();
        if (bounds != null && bounds.wrapX()) {
            minX = bounds.minX();
            maxX = bounds.maxX();
        }
        if (bounds != null && bounds.wrapZ()) {
            minZ = bounds.minZ();
            maxZ = bounds.maxZ();
        }
        List<Sample> land = sampleLand(minX, maxX, minZ, maxZ, 128);
        if (land.size() < 2000) {
            land = sampleLand(minX, maxX, minZ, maxZ, 512);
        }
        if (land.size() < 200) {
            Grandeur.LOGGER.warn("Only {} land samples found; using fallback biome cut points", land.size());
            return Calibration.FALLBACK;
        }

        FloatArrayList ts = new FloatArrayList();
        for (Sample s : land) {
            ts.add(s.t);
        }
        float[] tCuts = {quantile(ts, 0.25f), quantile(ts, 0.5f), quantile(ts, 0.75f)};

        FloatArrayList[] hByGroup = new FloatArrayList[4];
        for (int g = 0; g < 4; g++) {
            hByGroup[g] = new FloatArrayList();
        }
        for (Sample s : land) {
            int g = s.t < tCuts[0] ? 0 : s.t < tCuts[1] ? 1 : s.t < tCuts[2] ? 2 : 3;
            hByGroup[g].add(s.h);
        }
        float[] hSplit = new float[4];
        for (int g = 0; g < 4; g++) {
            hSplit[g] = hByGroup[g].isEmpty() ? 0f : quantile(hByGroup[g], 0.5f);
        }
        // Majors need cut points before the columns can be calibrated per major.
        Calibration partial = new Calibration(tCuts, hSplit, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, new float[8], land.size());

        // Columns are shares of a zone's land including its rivers (which the terrain decides).
        List<Sample> plain = new ArrayList<>();
        int rivers = 0;
        for (Sample s : land) {
            if (s.cat == Major.Category.LAND) {
                plain.add(s);
            } else if (s.cat == Major.Category.RIVER) {
                rivers++;
            }
        }
        int zoneLand = plain.size() + rivers;
        if (plain.isEmpty()) {
            return Calibration.FALLBACK;
        }

        FloatArrayList es = new FloatArrayList();
        for (Sample s : plain) {
            es.add(s.e);
        }
        float erosionCut = quantile(es, clamp(Major.Column.ELEVATED.share * zoneLand / plain.size()));

        FloatArrayList ws = new FloatArrayList();
        List<Sample> rest = new ArrayList<>();
        for (Sample s : plain) {
            if (s.e >= erosionCut) {
                ws.add(s.w);
                rest.add(s);
            }
        }
        float weirdCut = rest.isEmpty() ? Float.POSITIVE_INFINITY
            : quantile(ws, 1 - clamp(Major.Column.WEIRD.share * zoneLand / rest.size()));

        FloatArrayList[] hByMajor = new FloatArrayList[8];
        int[] majorLand = new int[8];
        for (int m = 0; m < 8; m++) {
            hByMajor[m] = new FloatArrayList();
        }
        for (Sample s : land) {
            if (s.cat == Major.Category.LAND || s.cat == Major.Category.RIVER) {
                majorLand[majorWith(partial, s.t, s.h, s.qx, s.qz).ordinal()]++;
            }
        }
        for (Sample s : rest) {
            if (s.w <= weirdCut) {
                hByMajor[majorWith(partial, s.t, s.h, s.qx, s.qz).ordinal()].add(s.h);
            }
        }
        float[] forestCut = new float[8];
        for (int m = 0; m < 8; m++) {
            forestCut[m] = hByMajor[m].isEmpty() ? Float.POSITIVE_INFINITY
                : quantile(hByMajor[m], 1 - clamp(Major.Column.FOREST.share * majorLand[m] / hByMajor[m].size()));
        }
        return new Calibration(tCuts, hSplit, erosionCut, weirdCut, forestCut, land.size());
    }

    private Major majorWith(Calibration c, float t, float h, int qx, int qz) {
        if (voronoi != null) {
            return voronoi.major(seed, qx << 2, qz << 2);
        }
        int g = t < c.tCuts[0] ? 0 : t < c.tCuts[1] ? 1 : t < c.tCuts[2] ? 2 : 3;
        return Major.of(Major.Group.VALUES[g], h > c.hSplit[g]);
    }

    private List<Sample> sampleLand(int minX, int maxX, int minZ, int maxZ, int steps) {
        List<Sample> out = new ArrayList<>();
        for (int sz = 0; sz < steps; sz++) {
            for (int sx = 0; sx < steps; sx++) {
                int qx = (minX + (int) ((long) (maxX - minX) * sx / steps)) >> 2;
                int qz = (minZ + (int) ((long) (maxZ - minZ) * sz / steps)) >> 2;
                Climate.TargetPoint tp = surface(sampler, qx, qz);
                Major.Category cat = tables.category[tables.idx(delegate(tp, qx, 0, qz))];
                if (cat.isLandmass()) {
                    out.add(new Sample(f(tp.temperature()), f(tp.humidity()), f(tp.erosion()), f(tp.weirdness()), qx, qz, cat));
                }
            }
        }
        return out;
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static float quantile(FloatArrayList values, float q) {
        float[] sorted = values.toFloatArray();
        Arrays.sort(sorted);
        if (q <= 0) {
            return Float.NEGATIVE_INFINITY;
        }
        if (q >= 1) {
            return Float.POSITIVE_INFINITY;
        }
        return sorted[Math.min(sorted.length - 1, (int) (q * sorted.length))];
    }
}
