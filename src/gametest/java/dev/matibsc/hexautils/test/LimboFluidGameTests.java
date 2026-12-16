package dev.matibsc.hexautils.test;

import dev.matibsc.hexautils.registry.ModFluids;
import dev.matibsc.hexautils.registry.ModItems;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.Fluids;
import net.minecraft.fluid.FlowableFluid;
import net.minecraft.item.BucketItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

public final class LimboFluidGameTests implements FabricGameTest {
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void customBucketPlacesAndDrainsOwnWaterSource(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(new BlockPos(3, 2, 3));
        world.setBlockState(pos.down(), Blocks.STONE.getDefaultState());
        ctx.assertTrue(Registries.FLUID.get(Identifier.of("hexautils", "limbo_water")) == ModFluids.LIMBO_WATER,
                "The source must have its own registered fluid ID");
        ctx.assertTrue(ModFluids.LIMBO_WATER.matchesType(ModFluids.FLOWING_LIMBO_WATER)
                        && !ModFluids.LIMBO_WATER.matchesType(Fluids.WATER),
                "Limbo source and flowing identities must stay distinct from vanilla water");
        ctx.assertTrue(ModFluids.LIMBO_WATER.getDefaultState().isIn(FluidTags.WATER)
                        && ModFluids.FLOWING_LIMBO_WATER.getDefaultState().isIn(FluidTags.WATER),
                "Water tags must enable swimming, drowning and vanilla water interactions");
        ctx.assertTrue(((BucketItem) ModItems.LIMBO_WATER_BUCKET).placeFluid(null, world, pos, null),
                "The custom bucket must place a real fluid block");
        ctx.assertTrue(world.getFluidState(pos).getFluid() == ModFluids.LIMBO_WATER
                        && world.getFluidState(pos).isStill(),
                "Placing the bucket must create a full custom source");
        var drained = ModFluids.LIMBO_WATER_BLOCK.tryDrainFluid(null, world, pos, world.getBlockState(pos));
        ctx.assertTrue(drained.isOf(ModItems.LIMBO_WATER_BUCKET) && world.getFluidState(pos).isEmpty(),
                "Draining a source must return the custom bucket and remove its fluid");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 40)
    public void customWaterFlowsDownAndOutWithoutTurningIntoVanillaWater(TestContext ctx) {
        var world = ctx.getWorld();
        var source = ctx.getAbsolutePos(new BlockPos(3, 3, 3));
        for (int x = 1; x < 6; x++) for (int z = 1; z < 6; z++) {
            ctx.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            ctx.setBlockState(new BlockPos(x, 2, z), Blocks.AIR);
            ctx.setBlockState(new BlockPos(x, 3, z), Blocks.AIR);
        }
        world.setBlockState(source, ModFluids.LIMBO_WATER_BLOCK.getDefaultState());
        world.scheduleFluidTick(source, ModFluids.LIMBO_WATER, ModFluids.LIMBO_WATER.getTickRate(world));
        ctx.runAtTick(20, () -> {
            var below = world.getFluidState(source.down());
            var beside = world.getFluidState(source.down().east());
            ctx.assertTrue(below.getFluid() == ModFluids.FLOWING_LIMBO_WATER && below.get(FlowableFluid.FALLING),
                    "Water must flow down as its own falling fluid");
            ctx.assertTrue(beside.getFluid() == ModFluids.FLOWING_LIMBO_WATER && !beside.isStill(),
                    "Water must spread across the floor as its own flowing fluid");
            ctx.assertTrue(world.getFluidState(source).getFluid() == ModFluids.LIMBO_WATER,
                    "The original source must preserve its custom identity");
            ctx.complete();
        });
    }
}
