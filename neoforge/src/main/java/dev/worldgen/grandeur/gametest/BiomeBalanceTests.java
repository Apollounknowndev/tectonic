package dev.worldgen.grandeur.gametest;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.worldgen.grandeur.Grandeur;
import dev.worldgen.grandeur.biome.BiomeCensus;
import dev.worldgen.grandeur.biome.Hashing;
import dev.worldgen.grandeur.biome.HybridBiomeSource;
import dev.worldgen.grandeur.biome.Major;
import dev.worldgen.tectonic.Tectonic;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Statistical checks of the hybrid biome layout over many seeds. Run with
 * {@code ./gradlew :neoforge:runGameTestServer}; results also go to {@code grandeur-balance.json}
 * in the run directory.
 * <p>
 * The goal is fairness across seeds, not symmetry within one: a seed may lean towards a biome, but
 * the same biome must not lean the same way seed after seed.
 */
@GameTestHolder(Tectonic.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BiomeBalanceTests {
    private static final int TIMEOUT = 20 * 60 * 30;
    private static final ResourceKey<WorldPreset> DEV_MAP = ResourceKey.create(Registries.WORLD_PRESET, Grandeur.id("dev_test_map"));
    private static final JsonObject REPORT = new JsonObject();

    private BiomeBalanceTests() {
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void biomeBalanceNormal(GameTestHelper helper) {
        async(helper, () -> balance(helper.getLevel(), WorldPresets.NORMAL, "normal", 64, 4096, 64));
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void biomeBalanceLargeBiomes(GameTestHelper helper) {
        // Biomes are 4x larger, so sample 4x the distance for the same number of biome "draws".
        async(helper, () -> balance(helper.getLevel(), WorldPresets.LARGE_BIOMES, "large_biomes", 64, 16384, 256));
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void devMapEqualShares(GameTestHelper helper) {
        async(helper, () -> devMap(helper.getLevel()));
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void ioppRulesPlaceAndAreDeterministic(GameTestHelper helper) {
        async(helper, () -> iopp(helper.getLevel()));
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void scatteredQueriesAreFast(GameTestHelper helper) {
        async(helper, () -> scattered(helper.getLevel()));
    }

    /** Runs the check off the server thread; the test passes or fails when it finishes. */
    private static void async(GameTestHelper helper, Supplier<List<String>> check) {
        CompletableFuture<List<String>> result = CompletableFuture.supplyAsync(check, Util.backgroundExecutor());
        helper.onEachTick(() -> {
            if (!result.isDone()) {
                // The test server ticks as fast as it can; pace it so the timeout is wall-clock time.
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return;
            }
            List<String> failures;
            try {
                failures = result.join();
            } catch (Exception e) {
                Grandeur.LOGGER.error("Biome balance check crashed", e);
                throw new GameTestAssertException("crashed: " + e);
            }
            writeReport(helper.getLevel());
            if (!failures.isEmpty()) {
                throw new GameTestAssertException(String.join("; ", failures));
            }
            helper.succeed();
        });
    }

    private static HybridBiomeSource source(RegistryAccess access, ResourceKey<WorldPreset> key) {
        WorldPreset preset = access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(key);
        if (preset.overworld().orElseThrow().generator().getBiomeSource() instanceof HybridBiomeSource hybrid) {
            return hybrid;
        }
        throw new IllegalStateException("World preset " + key.location() + " doesn't use grandeur:hybrid; is the Tectonic pack enabled?");
    }

    private static Climate.Sampler sampler(RegistryAccess access, ResourceKey<WorldPreset> key, long seed) {
        WorldPreset preset = access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(key);
        NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) preset.overworld().orElseThrow().generator();
        return RandomState.create(generator.generatorSettings().value(), access.lookupOrThrow(Registries.NOISE), seed).sampler();
    }

    private static long seed(int i) {
        return 0x5DEECE66DL * (i + 1) ^ 0x2545F4914F6CDD1DL * i;
    }

    private static List<String> balance(ServerLevel level, ResourceKey<WorldPreset> preset, String name, int seeds, int radius, int stride) {
        RegistryAccess access = level.registryAccess();
        HybridBiomeSource source = source(access, preset);
        Holder<Biome> warmOcean = access.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.WARM_OCEAN);

        double[] meanShare = new double[8];
        int[] outOfBand = new int[8];
        int[] dominant = new int[8];
        double[] meanColumn = new double[Major.Column.VALUES.length];
        int warm = 0;
        int clashes = 0;
        JsonArray perSeed = new JsonArray();
        for (int i = 0; i < seeds; i++) {
            BiomeCensus census = BiomeCensus.run(source, sampler(access, preset, seed(i)), 0, 0, radius, stride, false);
            Map<Major, Double> shares = census.majorShares();
            JsonObject row = new JsonObject();
            row.addProperty("seed", seed(i));
            row.addProperty("landmass", census.landmass);
            for (Major m : Major.VALUES) {
                double share = shares.get(m);
                meanShare[m.ordinal()] += share / seeds;
                if (share < 0.05 || share > 0.20) {
                    outOfBand[m.ordinal()]++;
                }
                row.addProperty(m.getSerializedName(), share);
            }
            dominant[census.dominant().ordinal()]++;
            census.columnShares().forEach((c, share) -> meanColumn[c.ordinal()] += share / seeds);
            warm += census.count(warmOcean);
            clashes += census.oceanGroupClashes;
            perSeed.add(row);
        }

        List<String> failures = new ArrayList<>();
        JsonObject summary = new JsonObject();
        for (Major m : Major.VALUES) {
            int k = m.ordinal();
            JsonObject entry = new JsonObject();
            entry.addProperty("mean_share", meanShare[k]);
            entry.addProperty("seeds_outside_5_20", outOfBand[k]);
            entry.addProperty("seeds_dominant", dominant[k]);
            summary.add(m.getSerializedName(), entry);
            if (meanShare[k] < 0.10 || meanShare[k] > 0.15) {
                failures.add(name + ": " + m.getSerializedName() + " mean share " + BiomeCensus.pct(meanShare[k]) + " is outside 10-15%");
            }
            if (outOfBand[k] > seeds / 10) {
                failures.add(name + ": " + m.getSerializedName() + " is outside 5-20% on " + outOfBand[k] + "/" + seeds + " seeds");
            }
            if (dominant[k] > seeds / 4) {
                failures.add(name + ": " + m.getSerializedName() + " is the largest major on " + dominant[k] + "/" + seeds + " seeds");
            }
        }
        JsonObject columns = new JsonObject();
        for (Major.Column c : Major.Column.VALUES) {
            columns.addProperty(c.name().toLowerCase(), meanColumn[c.ordinal()]);
            if (Math.abs(meanColumn[c.ordinal()] - c.share) > 0.05) {
                failures.add(name + ": column " + c.name().toLowerCase() + " averages " + BiomeCensus.pct(meanColumn[c.ordinal()])
                    + ", target " + BiomeCensus.pct(c.share));
            }
        }
        if (warm > 0) {
            failures.add(name + ": warm_ocean appeared " + warm + " times");
        }
        if (clashes > 0) {
            failures.add(name + ": " + clashes + " ocean samples touch land two or more temperature groups away");
        }
        JsonObject out = new JsonObject();
        out.add("majors", summary);
        out.add("columns", columns);
        out.addProperty("warm_ocean_samples", warm);
        out.addProperty("ocean_group_clashes", clashes);
        out.add("seeds", perSeed);
        out.add("failures", strings(failures));
        record(name, out);
        Grandeur.LOGGER.info("Biome balance ({}): {}", name, summary);
        return failures;
    }

    private static List<String> devMap(ServerLevel level) {
        RegistryAccess access = level.registryAccess();
        HybridBiomeSource source = source(access, DEV_MAP);
        int seeds = 8;
        double[] mean = new double[8];
        for (int i = 0; i < seeds; i++) {
            BiomeCensus census = BiomeCensus.run(source, sampler(access, DEV_MAP, seed(i)), 0, 0, 16384, 128, false);
            census.majorShares().forEach((m, share) -> mean[m.ordinal()] += share / seeds);
        }
        List<String> failures = new ArrayList<>();
        JsonObject out = new JsonObject();
        for (Major m : Major.VALUES) {
            out.addProperty(m.getSerializedName(), mean[m.ordinal()]);
            if (Math.abs(mean[m.ordinal()] - 0.125) > 0.015) {
                failures.add("dev map: " + m.getSerializedName() + " averages " + BiomeCensus.pct(mean[m.ordinal()]) + ", target 12.5% +/- 1.5");
            }
        }
        out.add("failures", strings(failures));
        record("dev_test_map", out);
        return failures;
    }

    private static List<String> iopp(ServerLevel level) {
        RegistryAccess access = level.registryAccess();
        HybridBiomeSource source = source(access, WorldPresets.NORMAL);
        long seed = seed(3);
        List<String> failures = new ArrayList<>();

        BiomeCensus census = BiomeCensus.run(source, sampler(access, WorldPresets.NORMAL, seed), 0, 0, 6144, 32, true);
        JsonObject out = new JsonObject();
        out.addProperty("claimed_share", census.claimed / (double) census.samples);
        out.addProperty("top_biomes", census.topBiomes(40));
        if (census.claimed == 0) {
            failures.add("iopp: no IOPP rule placed anything in a 12k x 12k area");
        }
        Holder<Biome> birch = access.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.BIRCH_FOREST);
        if (census.count(birch) == 0) {
            failures.add("iopp: birch_forest (probability 0.35 per region) never appeared");
        }

        // Two fresh worlds with the same seed, resolved in opposite orders, must agree everywhere.
        Climate.Sampler a = sampler(access, WorldPresets.NORMAL, seed);
        Climate.Sampler b = sampler(access, WorldPresets.NORMAL, seed);
        int span = 1024;
        int stride = 4;
        int steps = span / stride;
        Holder<?>[] forward = new Holder<?>[steps * steps];
        for (int i = 0; i < forward.length; i++) {
            forward[i] = source.sampleSurface(QuartPos.fromBlock((i % steps) * stride), QuartPos.fromBlock((i / steps) * stride), a, true).biome();
        }
        int mismatches = 0;
        for (int i = forward.length - 1; i >= 0; i--) {
            if (source.sampleSurface(QuartPos.fromBlock((i % steps) * stride), QuartPos.fromBlock((i / steps) * stride), b, true).biome() != forward[i]) {
                mismatches++;
            }
        }
        // Vanilla's multi-noise lookup starts from the thread's previous result, so exact ties can
        // resolve differently by query order. Measure that baseline with IOPP off: the IOPP layer
        // must not add order dependence of its own.
        Climate.Sampler c = sampler(access, WorldPresets.NORMAL, seed);
        Climate.Sampler d = sampler(access, WorldPresets.NORMAL, seed);
        Holder<?>[] plain = new Holder<?>[steps * steps];
        for (int i = 0; i < plain.length; i++) {
            plain[i] = source.sampleSurface(QuartPos.fromBlock((i % steps) * stride), QuartPos.fromBlock((i / steps) * stride), c, false).biome();
        }
        int baseline = 0;
        for (int i = plain.length - 1; i >= 0; i--) {
            if (source.sampleSurface(QuartPos.fromBlock((i % steps) * stride), QuartPos.fromBlock((i / steps) * stride), d, false).biome() != plain[i]) {
                baseline++;
            }
        }
        out.addProperty("order_mismatches", mismatches);
        out.addProperty("order_mismatches_without_iopp", baseline);
        if (mismatches > baseline) {
            failures.add("iopp: " + mismatches + " samples differ when regions resolve in a different order ("
                + baseline + " from the vanilla lookup alone)");
        }
        out.add("failures", strings(failures));
        record("iopp", out);
        return failures;
    }

    /**
     * RoadWeaver's structure prediction asks for biomes at scattered points over a huge area, about
     * one per quota region. Each cold query must stay cheap.
     */
    private static List<String> scattered(ServerLevel level) {
        RegistryAccess access = level.registryAccess();
        HybridBiomeSource source = source(access, WorldPresets.NORMAL);
        Climate.Sampler sampler = sampler(access, WorldPresets.NORMAL, seed(7));
        source.sampleSurface(0, 0, sampler, false); // calibrate outside the timing
        int span = 32768;
        int step = 512;
        long start = System.nanoTime();
        int queries = 0;
        for (int z = -span / 2; z < span / 2; z += step) {
            for (int x = -span / 2; x < span / 2; x += step) {
                int jx = x + (int) (Hashing.unit(Hashing.hash(1, x, z)) * step);
                int jz = z + (int) (Hashing.unit(Hashing.hash(2, x, z)) * step);
                source.sampleSurface(QuartPos.fromBlock(jx), QuartPos.fromBlock(jz), sampler, true);
                queries++;
            }
        }
        double seconds = (System.nanoTime() - start) / 1e9;
        JsonObject out = new JsonObject();
        out.addProperty("queries", queries);
        out.addProperty("seconds", seconds);
        out.addProperty("ms_per_query", seconds * 1000 / queries);
        List<String> failures = new ArrayList<>();
        if (seconds > 60) {
            failures.add("scattered: " + queries + " cold queries took " + String.format("%.1f", seconds) + " s (limit 60 s)");
        }
        out.add("failures", strings(failures));
        record("scattered_queries", out);
        Grandeur.LOGGER.info("Scattered IOPP queries: {} in {} s", queries, seconds);
        return failures;
    }

    private static JsonArray strings(List<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        return array;
    }

    private static synchronized void record(String key, JsonObject value) {
        REPORT.add(key, value);
    }

    private static synchronized void writeReport(ServerLevel level) {
        Path file = level.getServer().getServerDirectory().resolve("grandeur-balance.json");
        try {
            Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(REPORT));
        } catch (IOException e) {
            Grandeur.LOGGER.warn("Couldn't write {}", file, e);
        }
    }
}
