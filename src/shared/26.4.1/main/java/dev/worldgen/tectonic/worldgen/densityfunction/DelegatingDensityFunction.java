package dev.worldgen.tectonic.worldgen.densityfunction;

import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;

interface DelegatingDensityFunction extends DensityFunction {
    DensityFunction delegate();

    @Override
    default DensitySampler compileSampler(CompileContext context) {
        return delegate().compileSampler(context);
    }

    @Override
    default DensityFunction rewriteChildren(DfRewriteRule rule) {
        return rule.rewrite(delegate());
    }

    @Override
    default Interval range() {
        return delegate().range();
    }

    @Override
    default int domainAxes() {
        return delegate().domainAxes();
    }
}
