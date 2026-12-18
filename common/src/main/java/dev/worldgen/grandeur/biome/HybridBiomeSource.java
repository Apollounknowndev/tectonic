package dev.worldgen.grandeur.biome;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.worldgen.grandeur.biome.rule.IoppRuleset;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * {@code grandeur:hybrid}: noise-shaped macro geography with IOPP rule placement on top.
 * <p>
 * The delegate (normally the vanilla overworld multi-noise source over Tectonic's terrain) still
 * decides what kind of place a spot is: land, river, ocean, summit, cave or beach. That keeps
 * biomes in step with the terrain. This source then decides which biome that place gets:
 * <ol>
 *     <li>noise fields: the world's climate sampler</li>
 *     <li>major biome: calibrated temperature and humidity cut points (or Voronoi cells on the dev map)</li>
 *     <li>column: flat, forest, elevated or weird from erosion, weirdness and humidity; river mesh where the terrain has rivers</li>
 *     <li>IOPP: border, normal and isle rules claim cells over that ({@link RegionEngine})</li>
 * </ol>
 * Oceans follow the temperature group of the same climate, so they match the coast beside them.
 */
public final class HybridBiomeSource extends BiomeSource {
    public static final MapCodec<HybridBiomeSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        BiomeSource.CODEC.fieldOf("delegate").forGetter(source -> source.delegate),
        IoppRuleset.HOLDER_CODEC.fieldOf("ruleset").forGetter(source -> source.ruleset),
        DevVoronoi.CODEC.optionalFieldOf("dev_voronoi").forGetter(source -> source.devVoronoi)
    ).apply(instance, HybridBiomeSource::new));

    /** Worlds (samplers) kept at once; tests and tools may create many. */
    private static final int MAX_WORLDS = 4;

    private final BiomeSource delegate;
    private final Holder<IoppRuleset> ruleset;
    private final Optional<DevVoronoi> devVoronoi;

    private volatile Tables tables;
    private volatile WorldState last;
    private final ArrayDeque<WorldState> worlds = new ArrayDeque<>();
    /** Sampler object to world, by identity; chunk samplers are dropped with their chunks. */
    private final Cache<Climate.Sampler, WorldState> bySampler = CacheBuilder.newBuilder().weakKeys().build();
    /** Last F3 lines, keyed by quart column, so the overlay doesn't resolve every frame. */
    private volatile DebugLines debugLines;

    private record DebugLines(WorldState ws, int qx, int qz, String zone, String region) {
    }

    public HybridBiomeSource(BiomeSource delegate, Holder<IoppRuleset> ruleset, Optional<DevVoronoi> devVoronoi) {
        this.delegate = delegate;
        this.ruleset = ruleset;
        this.devVoronoi = devVoronoi;
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        IoppRuleset set = ruleset.value();
        Stream<Holder<Biome>> zones = set.zones().values().stream()
            .flatMap(z -> Stream.of(z.flat(), z.forest(), z.elevated(), z.weird(), z.riverMesh()));
        Stream<Holder<Biome>> oceans = set.oceans().values().stream().flatMap(o -> Stream.of(o.shallow(), o.deep()));
        Stream<Holder<Biome>> mountains = set.mountains().stream().flatMap(m -> Stream.of(m.from(), m.to()));
        Stream<Holder<Biome>> rules = set.rules().stream().map(r -> r.resultBiome());
        return Stream.of(delegate.possibleBiomes().stream(), zones, oceans, mountains, rules).flatMap(s -> s);
    }

    public boolean isDevMap() {
        return devVoronoi.isPresent();
    }

    private Tables tables() {
        Tables t = tables;
        if (t == null) {
            synchronized (this) {
                t = tables;
                if (t == null) {
                    tables = t = new Tables(ruleset.value(), possibleBiomes());
                }
            }
        }
        return t;
    }

    /**
     * Calibrates eagerly against a level's shared sampler ({@code RandomState.sampler()}), which is
     * thread-safe. Call at level load, so chunk generation never pays for calibration.
     */
    public void bind(Climate.Sampler shared) {
        state(shared);
    }

    /**
     * Per-world state for a sampler. Every chunk being generated brings its own sampler object
     * (with per-chunk caches that are not thread-safe), so samplers are matched to worlds by a
     * cheap noise fingerprint and each world keeps the first sampler it saw: the level's shared
     * one when {@link #bind} ran at load. Calibration runs once per world, not once per chunk.
     */
    public WorldState state(Climate.Sampler sampler) {
        WorldState l = last;
        if (l != null && l.sampler == sampler) {
            return l;
        }
        WorldState known = bySampler.getIfPresent(sampler);
        if (known != null) {
            return known;
        }
        long fp = WorldState.fingerprint(sampler);
        WorldState ws;
        synchronized (worlds) {
            ws = null;
            for (WorldState w : worlds) {
                if (w.seed == fp) {
                    ws = w;
                    break;
                }
            }
            if (ws == null) {
                ws = new WorldState(sampler, delegate, tables(), devVoronoi.orElse(null));
                worlds.addFirst(ws);
                while (worlds.size() > MAX_WORLDS) {
                    worlds.removeLast();
                }
            }
        }
        bySampler.put(sampler, ws);
        if (ws.sampler == sampler) {
            last = ws;
        }
        return ws;
    }

    @Override
    public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
        WorldState ws = state(sampler);
        return ws.tables.palette.get(resolve(ws, sampler.sample(x, y, z), x, y, z, true).biome);
    }

    /**
     * Where a column's surface would be: depth 0, so caves don't show. For tools and statistics.
     */
    public Sample sampleSurface(int qx, int qz, Climate.Sampler sampler, boolean withClaims) {
        WorldState ws = state(sampler);
        Resolved r = resolve(ws, WorldState.surface(sampler, qx, qz), qx, 0, qz, withClaims);
        return new Sample(ws.tables.palette.get(r.biome), r.category, r.major, r.column, r.claimed);
    }

    private record Resolved(int biome, Major.Category category, Major major, Major.Column column, boolean claimed) {
    }

    /**
     * @param biome    final biome
     * @param claimed  whether an IOPP rule placed it
     * @param column   for land and rivers, the zone column the noise pass chose
     */
    public record Sample(Holder<Biome> biome, Major.Category category, Major major, Major.Column column, boolean claimed) {
    }

    private static Resolved resolve(WorldState ws, Climate.TargetPoint tp, int x, int y, int z, boolean withClaims) {
        Tables tb = ws.tables;
        int v = tb.idx(ws.delegate(tp, x, y, z));
        Major.Category cat = tb.category[v];
        float h = WorldState.f(tp.humidity());
        Major major = ws.major(WorldState.f(tp.temperature()), h, x, z);
        Major.Column column = switch (cat) {
            case LAND -> ws.column(major, h, WorldState.f(tp.erosion()), WorldState.f(tp.weirdness()));
            case RIVER -> Major.Column.RIVER_MESH;
            default -> Major.Column.FLAT;
        };
        if (withClaims && !tb.rules.isEmpty()) {
            int claimed = ws.engine().claim(x, z, cat, v);
            if (claimed >= 0) {
                return new Resolved(claimed, cat, major, column, true);
            }
        }
        return new Resolved(tb.unclaimed(cat, v, major, column), cat, major, column, false);
    }

    @Override
    public void addDebugInfo(List<String> info, BlockPos pos, Climate.Sampler sampler) {
        delegate.addDebugInfo(info, pos, sampler);
        WorldState ws = state(sampler);
        int qx = QuartPos.fromBlock(pos.getX());
        int qz = QuartPos.fromBlock(pos.getZ());
        DebugLines d = debugLines;
        if (d == null || d.ws != ws || d.qx != qx || d.qz != qz) {
            Sample s = sampleSurface(qx, qz, sampler, true);
            int rx = Math.floorDiv(pos.getX(), ws.regionSize());
            int rz = Math.floorDiv(pos.getZ(), ws.regionSize());
            String zone = "Grandeur: " + s.major().getSerializedName() + " (" + s.major().group().getSerializedName() + ") "
                + s.category().name().toLowerCase() + "/" + s.column().name().toLowerCase() + (s.claimed() ? " [IOPP]" : "")
                + (isDevMap() ? " [dev map]" : "");
            String region = "Grandeur region " + rx + ", " + rz + ": " + RegionDifficulty.ofRegion(ws.seed, rx, rz).name().toLowerCase();
            debugLines = d = new DebugLines(ws, qx, qz, zone, region);
        }
        info.add(d.zone);
        info.add(d.region);
    }
}
