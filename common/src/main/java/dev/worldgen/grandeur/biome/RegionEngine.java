package dev.worldgen.grandeur.biome;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import dev.worldgen.grandeur.biome.rule.IoppRule;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Climate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/**
 * Resolves IOPP claims on a grid of 8-block cells.
 * <p>
 * Quotas, patch seeds and border segment anchors belong to quota regions ({@code region_size}).
 * They are cheap to compute: a few climate samples per rule, or pure hashing. The per-cell work is
 * cached in 16x16-cell tiles (128 blocks), and each tile stage reads only a small neighbourhood of
 * earlier stages:
 * <ol>
 *     <li>base: climate, terrain category, major and unclaimed biome per cell</li>
 *     <li>pre-main rings: cells on the inside edge of hosts that exist before the main pass</li>
 *     <li>main: pre-main borders first, then normal patches, largest scale class first</li>
 *     <li>post-main rings: the same, around biomes the main pass placed</li>
 *     <li>final: post-main borders, then isles carved into their hosts</li>
 * </ol>
 * Every stage is a pure function of the seed and position, so the result doesn't depend on which
 * order worldgen threads ask in. A cell keeps the first claim it gets within a pass.
 */
final class RegionEngine {
    static final int CELL = 8;
    private static final int TILE = 16;
    private static final int TILE_CELLS = TILE * TILE;
    private static final int TILE_CACHE = 4096;
    private static final int REGION_CACHE = 1024;
    /** Segment anchors sit on a jittered lattice; this keeps neighbours at least min_distance apart. */
    private static final float ANCHOR_JITTER = 0.3f;

    private final WorldState ws;
    private final Tables tb;
    private final long seed;
    /** Cells per region side. */
    final int rc;
    /** Neighbouring cells a border ring needs to see, and the tiles that covers. */
    private final int margin;
    private final int marginTiles;
    private final int jitter;
    /** Palette biomes some border or isle could claim when they are a cell's unclaimed biome. */
    private final boolean[] hostable;

    private final LoadingCache<Long, Base> base;
    private final LoadingCache<Long, Seeds> seeds;
    private final LoadingCache<Long, List<float[]>[]> anchors;
    private final LoadingCache<Long, boolean[][]> preRings;
    private final LoadingCache<Long, short[]> main;
    private final LoadingCache<Long, boolean[][]> postRings;
    private final LoadingCache<Long, short[]> fin;

    RegionEngine(WorldState ws) {
        this.ws = ws;
        this.tb = ws.tables;
        this.seed = ws.seed;
        this.rc = ws.regionSize() / CELL;
        int thickest = 0;
        this.hostable = new boolean[tb.palette.size()];
        for (Tables.CompiledRule rule : tb.rules) {
            if (rule.rule.type() == IoppRule.Type.BORDER) {
                thickest = Math.max(thickest, rule.rule.border().orElseThrow().thicknessClass().maxRadius);
            }
            if (rule.host != null) {
                for (int i = 0; i < hostable.length; i++) {
                    hostable[i] |= rule.host[i];
                }
            }
        }
        this.margin = Mth.ceil(thickest / (float) CELL) + 2;
        this.marginTiles = Mth.ceil(margin / (float) TILE);
        this.jitter = tb.ruleset.blendRadius() / 4;

        this.base = cache(TILE_CACHE, key -> computeBase(hi(key), lo(key)));
        this.seeds = cache(REGION_CACHE, key -> computeSeeds(hi(key), lo(key)));
        this.anchors = cache(REGION_CACHE, key -> computeAnchors(hi(key), lo(key)));
        this.preRings = cache(TILE_CACHE, key -> computeRings(hi(key), lo(key), false));
        this.main = cache(TILE_CACHE, key -> computeMain(hi(key), lo(key)));
        this.postRings = cache(TILE_CACHE, key -> computeRings(hi(key), lo(key), true));
        this.fin = cache(TILE_CACHE, key -> computeFinal(hi(key), lo(key)));
    }

    private static <V> LoadingCache<Long, V> cache(int size, Function<Long, V> loader) {
        return CacheBuilder.newBuilder().maximumSize(size).build(CacheLoader.from(loader::apply));
    }

    private static long key(int a, int b) {
        return ((long) a << 32) | (b & 0xFFFFFFFFL);
    }

    private static int hi(long key) {
        return (int) (key >> 32);
    }

    private static int lo(long key) {
        return (int) key;
    }

    private Base base(int tx, int tz) {
        return base.getUnchecked(key(tx, tz));
    }

    /**
     * The claim covering a quart position, or -1. A claim only applies where the terrain at this
     * height is the same kind of place the claim was made on (land, ocean, river, beach...).
     */
    int claim(int qx, int qz, Major.Category actual, int delegateIdx) {
        // Beaches and shores are narrow strips; jittering would mostly miss them.
        if (jitter > 0 && actual != Major.Category.PASSTHROUGH) {
            float fx = qx / 6f;
            float fz = qz / 6f;
            qx += Math.round(Hashing.valueNoise(seed ^ 0x1B1EL, fx, fz) * jitter);
            qz += Math.round(Hashing.valueNoise(seed ^ 0x2B1EL, fx, fz) * jitter);
        }
        int cx = Math.floorDiv(qx, 2);
        int cz = Math.floorDiv(qz, 2);
        int tx = cx >> 4;
        int tz = cz >> 4;
        int i = (cz & 15) * TILE + (cx & 15);
        Base b = base(tx, tz);
        Major.Category made = Major.Category.VALUES[b.cat[i]];
        // Most cells can't be claimed at all; skip resolving the tile for them.
        if (!(made == Major.Category.LAND && !(tb.normals.isEmpty() && tb.postBorders.isEmpty())) && !hostable[b.view[i]]) {
            return -1;
        }
        short claimed = fin.getUnchecked(key(tx, tz))[i];
        if (claimed < 0) {
            return -1;
        }
        if (actual == Major.Category.PASSTHROUGH) {
            return made == actual && b.view[i] == delegateIdx ? claimed : -1;
        }
        if (actual.isOcean() && made.isOcean()) {
            return claimed;
        }
        return actual == made ? claimed : -1;
    }

    // ---- 1. base ---------------------------------------------------------------------------

    static final class Base {
        final byte[] cat;
        final byte[] major;
        final short[] view;
        final short[] t, h, c, e, w;

        Base(int n) {
            cat = new byte[n];
            major = new byte[n];
            view = new short[n];
            t = new short[n];
            h = new short[n];
            c = new short[n];
            e = new short[n];
            w = new short[n];
        }

        boolean eligible(Tables.CompiledRule rule, int i) {
            return rule.eligible(Major.VALUES[major[i]], t[i] / 10000f, h[i] / 10000f, c[i] / 10000f, e[i] / 10000f, w[i] / 10000f);
        }
    }

    private static short q(long quantized) {
        return (short) Mth.clamp(quantized, Short.MIN_VALUE, Short.MAX_VALUE);
    }

    /** Samples one cell (at its centre quart) into slot i. */
    private void fillCell(Base b, int i, int cx, int cz) {
        int qx = cx * 2 + 1;
        int qz = cz * 2 + 1;
        Climate.TargetPoint tp = WorldState.surface(ws.sampler, qx, qz);
        int v = tb.idx(ws.delegate(tp, qx, 0, qz));
        Major.Category cat = tb.category[v];
        float t = WorldState.f(tp.temperature());
        float h = WorldState.f(tp.humidity());
        Major major = ws.major(t, h, qx, qz);
        Major.Column column = cat == Major.Category.LAND ? ws.column(major, h, WorldState.f(tp.erosion()), WorldState.f(tp.weirdness())) : Major.Column.FLAT;
        b.cat[i] = (byte) cat.ordinal();
        b.major[i] = (byte) major.ordinal();
        b.view[i] = (short) tb.unclaimed(cat, v, major, column);
        b.t[i] = q(tp.temperature());
        b.h[i] = q(tp.humidity());
        b.c[i] = q(tp.continentalness());
        b.e[i] = q(tp.erosion());
        b.w[i] = q(tp.weirdness());
    }

    private Base computeBase(int tx, int tz) {
        Base b = new Base(TILE_CELLS);
        for (int lz = 0; lz < TILE; lz++) {
            for (int lx = 0; lx < TILE; lx++) {
                fillCell(b, lz * TILE + lx, tx * TILE + lx, tz * TILE + lz);
            }
        }
        return b;
    }

    // ---- quota regions: patch seeds and segment anchors -------------------------------------

    /** A patch centre and radius, in absolute cell units. */
    record Patch(Tables.CompiledRule rule, float x, float z, float r, long noise, long tiebreak) {
        static final Comparator<Patch> ORDER = Comparator.<Patch>comparingInt(p -> p.rule.order).thenComparingLong(Patch::tiebreak);
    }

    static final class Seeds {
        final List<Patch> normals = new ArrayList<>();
        final List<Patch> isles = new ArrayList<>();
    }

    private Seeds computeSeeds(int rx, int rz) {
        Seeds out = new Seeds();
        Base probe = new Base(1);
        for (Tables.CompiledRule rule : tb.normals) {
            place(rule, rx, rz, probe, out.normals);
        }
        for (Tables.CompiledRule rule : tb.isles) {
            place(rule, rx, rz, probe, out.isles);
        }
        return out;
    }

    private void place(Tables.CompiledRule rule, int rx, int rz, Base probe, List<Patch> out) {
        Hashing.Rng rng = new Hashing.Rng(Hashing.hash(seed ^ rule.salt, rx, rz));
        int slots = 0;
        int tries;
        if (rule.binary()) {
            // Once per region or not at all; a passing roll keeps looking for a valid centre.
            slots = rng.nextFloat() < rule.probability() && rule.rule.quota().perRegion().orElse(1) > 0 ? 1 : 0;
            tries = 32;
        } else {
            int quota = rule.rule.quota().perRegion().orElse(1);
            for (int k = 0; k < quota; k++) {
                if (rng.nextFloat() < rule.probability()) {
                    slots++;
                }
            }
            tries = 4;
        }
        for (int s = 0; s < slots; s++) {
            for (int attempt = 0; attempt < tries; attempt++) {
                float x = rx * rc + rng.nextFloat() * rc;
                float z = rz * rc + rng.nextFloat() * rc;
                fillCell(probe, 0, Mth.floor(x), Mth.floor(z));
                if (!validCentre(rule, probe)) {
                    continue;
                }
                float radius = rng.range(rule.minRadius(), rule.maxRadius()) / (float) CELL;
                out.add(new Patch(rule, x, z, radius, rng.nextLong(), Hashing.hash(seed, key(rx, rz), s)));
                break;
            }
        }
    }

    private static boolean validCentre(Tables.CompiledRule rule, Base b) {
        if (!b.eligible(rule, 0)) {
            return false;
        }
        if (rule.rule.type() == IoppRule.Type.NORMAL) {
            return b.cat[0] == Major.Category.LAND.ordinal();
        }
        // Isles: the host is only known here if it exists before the main pass.
        return !rule.preMain || rule.host[b.view[0]];
    }

    /**
     * Segment anchors of each segmented border rule whose anchor point falls in this region, indexed
     * by rule order. Anchors come from a jittered lattice spaced so that neighbours are at least
     * min_distance apart; the region's quota keeps the first few by hash.
     */
    @SuppressWarnings("unchecked")
    private List<float[]>[] computeAnchors(int rx, int rz) {
        List<float[]>[] out = new List[tb.rules.size()];
        for (Tables.CompiledRule rule : tb.rules) {
            if (rule.rule.type() != IoppRule.Type.BORDER || rule.rule.border().orElseThrow().minDistance() == 0) {
                continue;
            }
            float spacing = rule.rule.border().orElseThrow().minDistance() / (float) CELL / (1 - ANCHOR_JITTER);
            float ox = Hashing.unit(rule.salt) * spacing;
            float oz = Hashing.unit(Hashing.mix(rule.salt)) * spacing;
            int x0 = rx * rc;
            int z0 = rz * rc;
            List<long[]> found = new ArrayList<>();
            for (int j = Mth.floor((z0 - oz) / spacing) - 1; j <= Mth.floor((z0 + rc - oz) / spacing) + 1; j++) {
                for (int i = Mth.floor((x0 - ox) / spacing) - 1; i <= Mth.floor((x0 + rc - ox) / spacing) + 1; i++) {
                    long h = Hashing.hash(seed ^ rule.salt ^ 0xA9C4L, i, j);
                    float px = ox + (i + 0.5f - ANCHOR_JITTER / 2 + ANCHOR_JITTER * Hashing.unit(h)) * spacing;
                    float pz = oz + (j + 0.5f - ANCHOR_JITTER / 2 + ANCHOR_JITTER * Hashing.unit(Hashing.mix(h))) * spacing;
                    if (px < x0 || px >= x0 + rc || pz < z0 || pz >= z0 + rc) {
                        continue;
                    }
                    if (Hashing.unit(Hashing.mix(h ^ 0x5EL)) >= rule.probability()) {
                        continue;
                    }
                    found.add(new long[]{h, Float.floatToIntBits(px), Float.floatToIntBits(pz)});
                }
            }
            found.sort(Comparator.comparingLong(a -> a[0]));
            int cap = rule.rule.quota().perRegion().orElse(Integer.MAX_VALUE);
            List<float[]> list = new ArrayList<>();
            for (long[] a : found) {
                if (list.size() >= cap) {
                    break;
                }
                Hashing.Rng rng = new Hashing.Rng(a[0]);
                list.add(new float[]{Float.intBitsToFloat((int) a[1]), Float.intBitsToFloat((int) a[2]),
                    rng.range(rule.minRadius(), rule.maxRadius()) / (float) CELL});
            }
            out[rule.order] = list;
        }
        return out;
    }

    /** Quota regions whose patches or anchors can reach tile (tx, tz). */
    private int[] regionsAround(int tx, int tz) {
        return new int[]{
            Math.floorDiv(tx * TILE, rc) - 1, Math.floorDiv(tx * TILE + TILE - 1, rc) + 1,
            Math.floorDiv(tz * TILE, rc) - 1, Math.floorDiv(tz * TILE + TILE - 1, rc) + 1
        };
    }

    private List<Patch> gather(int tx, int tz, Function<Seeds, List<Patch>> pick) {
        int[] r = regionsAround(tx, tz);
        List<Patch> all = new ArrayList<>();
        for (int rz = r[2]; rz <= r[3]; rz++) {
            for (int rx = r[0]; rx <= r[1]; rx++) {
                all.addAll(pick.apply(seeds.getUnchecked(key(rx, rz))));
            }
        }
        all.sort(Patch.ORDER);
        return all;
    }

    private List<float[]> anchorsNear(int tx, int tz, Tables.CompiledRule rule) {
        int[] r = regionsAround(tx, tz);
        List<float[]> all = new ArrayList<>();
        for (int rz = r[2]; rz <= r[3]; rz++) {
            for (int rx = r[0]; rx <= r[1]; rx++) {
                all.addAll(anchors.getUnchecked(key(rx, rz))[rule.order]);
            }
        }
        return all;
    }

    /** Applies op to cells of tile (tx, tz) inside a noise-perturbed disk. */
    private static void paint(Patch p, int tx, int tz, IntPredicate test, IntConsumer op) {
        float reach = p.r * 1.3f + 1;
        int ox = tx * TILE;
        int oz = tz * TILE;
        int x0 = Math.max(0, Mth.floor(p.x - reach) - ox);
        int x1 = Math.min(TILE - 1, Mth.ceil(p.x + reach) - ox);
        int z0 = Math.max(0, Mth.floor(p.z - reach) - oz);
        int z1 = Math.min(TILE - 1, Mth.ceil(p.z + reach) - oz);
        float freq = 1f / Math.max(2f, p.r * 0.6f);
        for (int lz = z0; lz <= z1; lz++) {
            for (int lx = x0; lx <= x1; lx++) {
                float x = ox + lx + 0.5f;
                float z = oz + lz + 0.5f;
                float r = p.r * (1 + 0.3f * Hashing.valueNoise(p.noise, x * freq, z * freq));
                float dx = x - p.x;
                float dz = z - p.z;
                int i = lz * TILE + lx;
                if (dx * dx + dz * dz <= r * r && test.test(i)) {
                    op.accept(i);
                }
            }
        }
    }

    // ---- borders ---------------------------------------------------------------------------

    private List<Tables.CompiledRule> borders(boolean post) {
        return post ? tb.postBorders : tb.preBorders;
    }

    /**
     * View biomes of tile (tx, tz) plus margin cells around it: before the main pass the
     * unclaimed biome, after it the main pass's claim.
     */
    private int[] extendedView(int tx, int tz, boolean post) {
        int w = TILE + 2 * margin;
        int span = 2 * marginTiles + 1;
        Base[] bases = new Base[span * span];
        short[][] claims = new short[span * span][];
        for (int dz = -marginTiles; dz <= marginTiles; dz++) {
            for (int dx = -marginTiles; dx <= marginTiles; dx++) {
                int k = (dz + marginTiles) * span + dx + marginTiles;
                bases[k] = base(tx + dx, tz + dz);
                if (post) {
                    claims[k] = main.getUnchecked(key(tx + dx, tz + dz));
                }
            }
        }
        int[] view = new int[w * w];
        for (int ez = 0; ez < w; ez++) {
            int gz = tz * TILE - margin + ez;
            int nz = (gz >> 4) - tz + marginTiles;
            for (int ex = 0; ex < w; ex++) {
                int gx = tx * TILE - margin + ex;
                int k = nz * span + (gx >> 4) - tx + marginTiles;
                int i = (gz & 15) * TILE + (gx & 15);
                int v = bases[k].view[i];
                if (post && claims[k][i] >= 0) {
                    v = claims[k][i];
                }
                view[ez * w + ex] = v;
            }
        }
        return view;
    }

    /** Per border rule (in pass order), which cells of the tile lie on its ring. */
    private boolean[][] computeRings(int tx, int tz, boolean post) {
        List<Tables.CompiledRule> rules = borders(post);
        boolean[][] rings = new boolean[rules.size()][];
        if (rules.isEmpty()) {
            return rings;
        }
        int w = TILE + 2 * margin;
        int[] view = extendedView(tx, tz, post);
        Base b = base(tx, tz);
        for (int k = 0; k < rules.size(); k++) {
            Tables.CompiledRule rule = rules.get(k);
            IoppRule.BorderSpec spec = rule.rule.border().orElseThrow();
            boolean[] host = new boolean[w * w];
            boolean[] nonHost = new boolean[w * w];
            boolean[] near = rule.notNear == null ? null : new boolean[w * w];
            boolean anyHost = false;
            for (int j = 0; j < w * w; j++) {
                host[j] = rule.host[view[j]];
                nonHost[j] = !host[j];
                anyHost |= host[j];
                if (near != null) {
                    near[j] = rule.notNear[view[j]];
                }
            }
            boolean[] ring = new boolean[TILE_CELLS];
            rings[k] = ring;
            if (!anyHost) {
                continue;
            }
            float[] toEdge = distance(nonHost, w);
            float[] toNear = near == null ? null : distance(near, w);
            float minT = spec.thicknessClass().minRadius / (float) CELL;
            float maxT = spec.thicknessClass().maxRadius / (float) CELL;
            for (int lz = 0; lz < TILE; lz++) {
                for (int lx = 0; lx < TILE; lx++) {
                    int j = (lz + margin) * w + lx + margin;
                    if (!host[j]) {
                        continue;
                    }
                    float thickness = Mth.lerp(0.5f + 0.5f * Hashing.valueNoise(rule.salt ^ 0x7417L, (tx * TILE + lx) / 6f, (tz * TILE + lz) / 6f), minT, maxT);
                    if (toEdge[j] > thickness || (toNear != null && toNear[j] <= thickness)) {
                        continue;
                    }
                    int i = lz * TILE + lx;
                    ring[i] = b.eligible(rule, i);
                }
            }
        }
        return rings;
    }

    private void applyBorders(int tx, int tz, boolean post, short[] claim, boolean[] taken) {
        List<Tables.CompiledRule> rules = borders(post);
        boolean[][] rings = (post ? postRings : preRings).getUnchecked(key(tx, tz));
        for (int k = 0; k < rules.size(); k++) {
            Tables.CompiledRule rule = rules.get(k);
            boolean segmented = rule.rule.border().orElseThrow().minDistance() > 0;
            List<float[]> anchorList = segmented ? anchorsNear(tx, tz, rule) : List.of();
            boolean[] ring = rings[k];
            for (int i = 0; i < TILE_CELLS; i++) {
                if (taken[i] || !ring[i]) {
                    continue;
                }
                float x = tx * TILE + (i & 15) + 0.5f;
                float z = tz * TILE + (i >> 4) + 0.5f;
                if (segmented) {
                    boolean inside = false;
                    for (float[] a : anchorList) {
                        float dx = a[0] - x;
                        float dz = a[1] - z;
                        if (dx * dx + dz * dz <= a[2] * a[2]) {
                            inside = true;
                            break;
                        }
                    }
                    if (!inside) {
                        continue;
                    }
                } else if (rule.probability() < 1f
                    && 0.5f + 0.5f * Hashing.valueNoise(rule.salt ^ 0x6A7EL, x / 24f, z / 24f) >= rule.probability()) {
                    // Continuous rings thin out in organic stretches rather than per cell.
                    continue;
                }
                claim[i] = (short) rule.result;
                taken[i] = true;
            }
        }
    }

    /** Approximate Euclidean distance (in cells) from each cell to the nearest source cell. */
    private static float[] distance(boolean[] source, int w) {
        float inf = 1e9f;
        float diag = 1.4142135f;
        float[] d = new float[w * w];
        for (int j = 0; j < d.length; j++) {
            d[j] = source[j] ? 0f : inf;
        }
        for (int z = 0; z < w; z++) {
            for (int x = 0; x < w; x++) {
                int j = z * w + x;
                float v = d[j];
                if (x > 0) v = Math.min(v, d[j - 1] + 1);
                if (z > 0) {
                    v = Math.min(v, d[j - w] + 1);
                    if (x > 0) v = Math.min(v, d[j - w - 1] + diag);
                    if (x < w - 1) v = Math.min(v, d[j - w + 1] + diag);
                }
                d[j] = v;
            }
        }
        for (int z = w - 1; z >= 0; z--) {
            for (int x = w - 1; x >= 0; x--) {
                int j = z * w + x;
                float v = d[j];
                if (x < w - 1) v = Math.min(v, d[j + 1] + 1);
                if (z < w - 1) {
                    v = Math.min(v, d[j + w] + 1);
                    if (x < w - 1) v = Math.min(v, d[j + w + 1] + diag);
                    if (x > 0) v = Math.min(v, d[j + w - 1] + diag);
                }
                d[j] = v;
            }
        }
        return d;
    }

    // ---- main and final --------------------------------------------------------------------

    private short[] computeMain(int tx, int tz) {
        short[] claim = new short[TILE_CELLS];
        Arrays.fill(claim, (short) -1);
        boolean[] taken = new boolean[TILE_CELLS];
        if (!tb.preBorders.isEmpty()) {
            applyBorders(tx, tz, false, claim, taken);
        }
        if (!tb.normals.isEmpty()) {
            Base b = base(tx, tz);
            for (Patch p : gather(tx, tz, s -> s.normals)) {
                paint(p, tx, tz,
                    i -> !taken[i] && b.cat[i] == Major.Category.LAND.ordinal() && b.eligible(p.rule, i),
                    i -> {
                        claim[i] = (short) p.rule.result;
                        taken[i] = true;
                    });
            }
        }
        return claim;
    }

    private short[] computeFinal(int tx, int tz) {
        short[] mainClaims = main.getUnchecked(key(tx, tz));
        if (tb.postBorders.isEmpty() && tb.isles.isEmpty()) {
            return mainClaims;
        }
        short[] claim = mainClaims.clone();
        if (!tb.postBorders.isEmpty()) {
            applyBorders(tx, tz, true, claim, new boolean[TILE_CELLS]);
        }
        if (!tb.isles.isEmpty()) {
            Base b = base(tx, tz);
            boolean[] taken = new boolean[TILE_CELLS];
            for (Patch p : gather(tx, tz, s -> s.isles)) {
                paint(p, tx, tz,
                    i -> !taken[i] && p.rule.host[claim[i] >= 0 ? claim[i] : b.view[i]] && b.eligible(p.rule, i),
                    i -> {
                        claim[i] = (short) p.rule.result;
                        taken[i] = true;
                    });
            }
        }
        return claim;
    }
}
