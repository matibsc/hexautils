package dev.matibsc.hexautils.fluid;

import dev.matibsc.hexautils.registry.ModFluids;
import dev.matibsc.hexautils.registry.ModItems;
import net.minecraft.block.BlockState;
import net.minecraft.block.FluidBlock;
import net.minecraft.fluid.Fluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.WaterFluid;
import net.minecraft.item.Item;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.state.StateManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;

/** Water physics with separate source, flowing, block and bucket identities. */
public abstract class LimboWaterFluid extends WaterFluid {
    @Override public Fluid getStill() { return ModFluids.LIMBO_WATER; }
    @Override public Fluid getFlowing() { return ModFluids.FLOWING_LIMBO_WATER; }
    @Override public Item getBucketItem() { return ModItems.LIMBO_WATER_BUCKET; }

    @Override public BlockState toBlockState(FluidState state) {
        return ModFluids.LIMBO_WATER_BLOCK.getDefaultState()
                .with(FluidBlock.LEVEL, getBlockStateLevel(state));
    }

    @Override public boolean matchesType(Fluid fluid) {
        return fluid == ModFluids.LIMBO_WATER || fluid == ModFluids.FLOWING_LIMBO_WATER;
    }

    // The initial Limbo atmosphere intentionally has no ambient fluid particles.
    @Override public void randomDisplayTick(World world, BlockPos pos, FluidState state, Random random) { }
    @Override public ParticleEffect getParticle() { return null; }

    public static final class Still extends LimboWaterFluid {
        @Override public int getLevel(FluidState state) { return 8; }
        @Override public boolean isStill(FluidState state) { return true; }
    }

    public static final class Flowing extends LimboWaterFluid {
        @Override protected void appendProperties(StateManager.Builder<Fluid, FluidState> builder) {
            super.appendProperties(builder);
            builder.add(LEVEL);
        }
        @Override public int getLevel(FluidState state) { return state.get(LEVEL); }
        @Override public boolean isStill(FluidState state) { return false; }
    }
}
