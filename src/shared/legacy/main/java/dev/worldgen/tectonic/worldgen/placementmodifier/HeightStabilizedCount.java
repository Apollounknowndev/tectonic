package dev.worldgen.tectonic.worldgen.placementmodifier;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;

import java.util.stream.Stream;

public class HeightStabilizedCount extends PlacementModifier {
    public static final MapCodec<HeightStabilizedCount> CODEC = HeightStabilizedCountSettings.CODEC.xmap(HeightStabilizedCount::new, count -> count.settings);
    public static final PlacementModifierType<HeightStabilizedCount> TYPE = () -> CODEC;

    private final HeightStabilizedCountSettings settings;

    private HeightStabilizedCount(HeightStabilizedCountSettings settings) {
        this.settings = settings;
    }

    @Override
    public Stream<BlockPos> getPositions(PlacementContext context, RandomSource random, BlockPos pos) {
        Stream.Builder<BlockPos> positions = Stream.builder();
        settings.place(context.getMinGenY(), settings.maxY().resolveY(context), random, pos, positions);
        return positions.build();
    }

    @Override
    public PlacementModifierType<?> type() {
        return TYPE;
    }
}
