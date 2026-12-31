package dev.worldgen.tectonic.worldgen.placementmodifier;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;

import java.util.function.Consumer;

public record HeightStabilizedCount(HeightStabilizedCountSettings settings) implements PlacementModifier {
    public static final MapCodec<HeightStabilizedCount> CODEC = HeightStabilizedCountSettings.CODEC.xmap(HeightStabilizedCount::new, HeightStabilizedCount::settings);

    @Override
    public void modify(PlacementContext context, RandomSource random, BlockPos pos, Consumer<BlockPos> output) {
        var anchors = context.verticalAnchorContext();
        settings.place(anchors.minY(), settings.maxY().resolveY(anchors), random, pos, output);
    }

    @Override
    public InclusiveRange<Integer> modifyXzDomain(InclusiveRange<Integer> domain) {
        return domain;
    }

    @Override
    public MapCodec<HeightStabilizedCount> codec() {
        return CODEC;
    }
}
