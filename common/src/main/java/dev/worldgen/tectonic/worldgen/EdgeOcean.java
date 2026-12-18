package dev.worldgen.tectonic.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Blends a continentalness value towards ocean near the edges of a wrapped (finite) world, so the
 * seam where the world wraps around is open ocean on both sides.
 * <p>
 * The world bounds come from {@link #boundsProvider}, which the loader sets (NeoForge reads them from
 * Circumnavigate's world wrapping settings). Until bounds are known, or in a world without wrapping, the
 * input passes through unchanged.
 */
public final class EdgeOcean implements DensityFunction {
    public static final MapCodec<EdgeOcean> DATA_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        DensityFunction.HOLDER_HELPER_CODEC.fieldOf("argument").forGetter(EdgeOcean::argument),
        Codec.doubleRange(0.0, 0.5).optionalFieldOf("falloff_fraction", 0.12).forGetter(EdgeOcean::falloffFraction),
        Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("min_falloff", 64).forGetter(EdgeOcean::minFalloff),
        Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("max_falloff", 512).forGetter(EdgeOcean::maxFalloff),
        Codec.DOUBLE.optionalFieldOf("ocean_value", -0.75).forGetter(EdgeOcean::oceanValue)
    ).apply(instance, EdgeOcean::new));

    public static final KeyDispatchDataCodec<EdgeOcean> CODEC_HOLDER = KeyDispatchDataCodec.of(DATA_CODEC);

    /**
     * Wrapping bounds in block coordinates. An axis with {@code wrapX}/{@code wrapZ} false does not wrap
     * and gets no ocean band.
     */
    public record Bounds(int minX, int maxX, int minZ, int maxZ, boolean wrapX, boolean wrapZ) {
    }

    /**
     * Returns the overworld's wrapping bounds, or null while they aren't known yet (for example before the
     * overworld exists). A world that doesn't wrap returns bounds with both axes switched off.
     */
    public static volatile Supplier<Bounds> boundsProvider = () -> null;

    private final DensityFunction argument;
    private final double falloffFraction;
    private final int minFalloff;
    private final int maxFalloff;
    private final double oceanValue;

    // Bounds don't change while a world is loaded, so look them up once per instance.
    private volatile boolean resolved = false;
    private @Nullable Bounds bounds = null;

    public EdgeOcean(DensityFunction argument, double falloffFraction, int minFalloff, int maxFalloff, double oceanValue) {
        this.argument = argument;
        this.falloffFraction = falloffFraction;
        this.minFalloff = minFalloff;
        this.maxFalloff = maxFalloff;
        this.oceanValue = oceanValue;
    }

    public DensityFunction argument() {
        return argument;
    }

    public double falloffFraction() {
        return falloffFraction;
    }

    public int minFalloff() {
        return minFalloff;
    }

    public int maxFalloff() {
        return maxFalloff;
    }

    /**
     * How far the ocean band reaches in from the seam on an axis of the given width: a fraction of the world's
     * width, so small worlds keep most of their land, clamped between the minimum and maximum.
     */
    private double falloff(int axisWidth) {
        double band = Math.min(maxFalloff, Math.max(minFalloff, axisWidth * falloffFraction));
        // Never let the bands from opposite seams reach past the middle of the world
        return Math.min(band, axisWidth / 2.0);
    }

    public double oceanValue() {
        return oceanValue;
    }

    private @Nullable Bounds bounds() {
        if (!resolved) {
            Bounds b = boundsProvider.get();
            if (b != null) {
                bounds = b;
                resolved = true;
            }
        }
        return bounds;
    }

    @Override
    public double compute(@NotNull FunctionContext context) {
        Bounds b = bounds();
        if (b == null) return argument.compute(context);

        // t is 0 at a seam and reaches 1 at the inner edge of that axis' ocean band
        double t = 1.0;
        if (b.wrapX()) {
            int x = context.blockX();
            t = Math.min(t, Math.min(x - b.minX(), b.maxX() - x) / falloff(b.maxX() - b.minX()));
        }
        if (b.wrapZ()) {
            int z = context.blockZ();
            t = Math.min(t, Math.min(z - b.minZ(), b.maxZ() - z) / falloff(b.maxZ() - b.minZ()));
        }

        if (t >= 1.0) return argument.compute(context);
        if (t <= 0.0) return oceanValue;

        // Smoothstep for a gradual coastline instead of a straight ramp
        double blend = t * t * (3.0 - 2.0 * t);
        double value = argument.compute(context);
        return oceanValue + blend * (value - oceanValue);
    }

    @Override
    public void fillArray(double @NotNull [] doubles, ContextProvider contextProvider) {
        contextProvider.fillAllDirectly(doubles, this);
    }

    @Override
    @NotNull
    public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(new EdgeOcean(argument.mapAll(visitor), falloffFraction, minFalloff, maxFalloff, oceanValue));
    }

    @Override
    public double minValue() {
        return Math.min(argument.minValue(), oceanValue);
    }

    @Override
    public double maxValue() {
        return Math.max(argument.maxValue(), oceanValue);
    }

    @Override
    @NotNull
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC_HOLDER;
    }
}
