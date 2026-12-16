package dev.matibsc.hexautils.fluid;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.FluidBlock;
import net.minecraft.fluid.FlowableFluid;

public final class LimboWaterBlock extends FluidBlock {
    public LimboWaterBlock(FlowableFluid fluid, AbstractBlock.Settings settings) {
        super(fluid, settings);
    }
}
