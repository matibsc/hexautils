package dev.matibsc.hexautils.limbo;

import net.minecraft.block.*;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;

public final class LimboSafePosition {
    private LimboSafePosition() { }
    public static boolean isSafe(ServerWorld world, Entity entity, BlockPos feet) {
        return isSafe(world, feet, entity.getWidth(), entity.getHeight());
    }
    public static boolean isSafe(ServerWorld world, BlockPos feet, float width, float height) {
        if (feet.getY() <= world.getBottomY() || feet.getY() + height >= world.getTopY()) return false;
        // Never turn a safety check into a synchronous terrain generation request.
        for (int x = (feet.getX() - 1) >> 4; x <= (feet.getX() + 1) >> 4; x++)
            for (int z = (feet.getZ() - 1) >> 4; z <= (feet.getZ() + 1) >> 4; z++)
                if (world.getChunkManager().getWorldChunk(x, z) == null) return false;
        double x = feet.getX() + 0.5, z = feet.getZ() + 0.5;
        var body = new Box(x - width / 2, feet.getY(), z - width / 2,
                x + width / 2, feet.getY() + height, z + width / 2);
        if (!world.getWorldBorder().contains(body) || !world.isSpaceEmpty(body)) return false;
        var floor = world.getBlockState(feet.down());
        if (!floor.isSideSolidFullSquare(world, feet.down(), Direction.UP)) return false;
        for (var pos : BlockPos.iterate(feet.add(-1, -1, -1), feet.add(1, (int)Math.ceil(height), 1))) {
            var state = world.getBlockState(pos);
            if (!state.getFluidState().isEmpty() || hazardous(state)) return false;
        }
        return true;
    }
    private static boolean hazardous(BlockState state) {
        return state.getBlock() instanceof AbstractFireBlock || state.isOf(Blocks.MAGMA_BLOCK)
                || state.isOf(Blocks.CACTUS) || state.isOf(Blocks.SWEET_BERRY_BUSH)
                || state.isOf(Blocks.POWDER_SNOW) || state.isOf(Blocks.WITHER_ROSE)
                || state.getBlock() instanceof CampfireBlock && state.get(CampfireBlock.LIT);
    }
}
