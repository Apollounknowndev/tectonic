package dev.worldgen.grandeur.biome;

import net.minecraft.util.Mth;

/** Stateless, seedable hashing and value noise, so every pass is deterministic per world. */
public final class Hashing {
    private Hashing() {
    }

    public static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    public static long hash(long seed, long a, long b) {
        return mix(seed ^ mix(a * 0x9E3779B97F4A7C15L ^ mix(b * 0xC2B2AE3D27D4EB4FL)));
    }

    public static long hash(long seed, long a, long b, long c) {
        return hash(hash(seed, a, b), c, 0x632BE59BD9B4E019L);
    }

    /** Uniform in [0, 1). */
    public static float unit(long hash) {
        return (hash >>> 40) * 0x1.0p-24f;
    }

    /** Smooth value noise in [-1, 1] with features about one unit apart. */
    public static float valueNoise(long seed, float x, float z) {
        int x0 = Mth.floor(x);
        int z0 = Mth.floor(z);
        float fx = x - x0;
        float fz = z - z0;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        float a = unit(hash(seed, x0, z0));
        float b = unit(hash(seed, x0 + 1, z0));
        float c = unit(hash(seed, x0, z0 + 1));
        float d = unit(hash(seed, x0 + 1, z0 + 1));
        return 2 * Mth.lerp(fz, Mth.lerp(fx, a, b), Mth.lerp(fx, c, d)) - 1;
    }

    /** A small splittable generator for per-region decisions. */
    public static final class Rng {
        private long state;

        public Rng(long seed) {
            this.state = seed;
        }

        public long nextLong() {
            state += 0x9E3779B97F4A7C15L;
            return mix(state);
        }

        public float nextFloat() {
            return unit(nextLong());
        }

        public int nextInt(int bound) {
            return (int) ((nextLong() >>> 33) % bound);
        }

        /** Inclusive range. */
        public int range(int min, int max) {
            return min + nextInt(max - min + 1);
        }
    }
}
