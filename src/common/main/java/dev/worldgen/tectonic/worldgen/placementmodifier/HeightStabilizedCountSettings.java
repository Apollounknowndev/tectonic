package dev.worldgen.tectonic.worldgen.placementmodifier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.VerticalAnchor;

import java.util.function.Consumer;

record HeightStabilizedCountSettings(VerticalAnchor maxY, float countPerSection, boolean biasedToBottom) {
    static final MapCodec<HeightStabilizedCountSettings> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        VerticalAnchor.CODEC.fieldOf("max_y").forGetter(HeightStabilizedCountSettings::maxY),
        ExtraCodecs.POSITIVE_FLOAT.fieldOf("count_per_section").forGetter(HeightStabilizedCountSettings::countPerSection),
        Codec.BOOL.fieldOf("biased_to_bottom").forGetter(HeightStabilizedCountSettings::biasedToBottom)
    ).apply(instance, HeightStabilizedCountSettings::new));

    void place(int minY, int maxY, RandomSource random, BlockPos pos, Consumer<BlockPos> output) {
        int spanY = maxY - minY;
        int count = (int) Math.ceil((spanY / 16f) * this.countPerSection);
        for (int i = 0; i < count; i++) {
            int y = this.biasedToBottom
                ? minY + random.nextInt(random.nextIntBetweenInclusive(spanY / 2, spanY))
                : random.nextIntBetweenInclusive(minY, maxY);
            output.accept(pos.atY(y));
        }
    }
}
