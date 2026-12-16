package dev.matibsc.hexautils.resurrection;

import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.jetbrains.annotations.Nullable;

/** Targets the supplied large model's outer logs without reserving dozens of invisible blocks. */
public final class ResurrectionCampfireInteraction {
    private ResurrectionCampfireInteraction() { }

    public static void initialize() {
        UseItemCallback.EVENT.register((player, world, hand) -> {
            var stack = player.getStackInHand(hand);
            if (!player.isAlive() || player.isSpectator())
                return TypedActionResult.pass(stack);
            Vec3d eye = player.getEyePos();
            Vec3d end = eye.add(player.getRotationVec(1).multiply(Math.min(6, player.getBlockInteractionRange())));
            BlockPos anchor = findLookedAt(world, eye, end, player);
            if (anchor == null) return TypedActionResult.pass(stack);
            if (player instanceof ServerPlayerEntity serverPlayer) ResurrectionCampfireBlock.openFromTool(serverPlayer, anchor, hand);
            return TypedActionResult.success(stack, world.isClient);
        });
    }

    @Nullable public static BlockPos findLookedAt(World world, Vec3d eye, Vec3d end, net.minecraft.entity.Entity viewer) {
        BlockPos selected = null;
        double best = eye.squaredDistanceTo(end);
        int minX = ((int)Math.floor(Math.min(eye.x, end.x) - 3)) >> 4;
        int maxX = ((int)Math.floor(Math.max(eye.x, end.x) + 3)) >> 4;
        int minZ = ((int)Math.floor(Math.min(eye.z, end.z) - 3)) >> 4;
        int maxZ = ((int)Math.floor(Math.max(eye.z, end.z) + 3)) >> 4;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            WorldChunk chunk = world.getChunkManager().getWorldChunk(x, z);
            if (chunk == null) continue;
            for (BlockEntity block : chunk.getBlockEntities().values()) {
                if (!(block instanceof ResurrectionCampfireBlockEntity) || block.isRemoved()) continue;
                BlockPos pos = block.getPos();
                Box bounds = modelBounds(pos);
                var hit = bounds.raycast(eye, end);
                if (hit.isEmpty() && !bounds.contains(eye)) continue;
                Vec3d point = bounds.contains(eye) ? eye : hit.orElseThrow();
                double distance = eye.squaredDistanceTo(point);
                if (distance > best) continue;
                BlockHitResult obstruction = world.raycast(new RaycastContext(eye, point,
                        RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, viewer));
                if (obstruction.getType() != HitResult.Type.MISS && !obstruction.getBlockPos().equals(pos)
                        && eye.squaredDistanceTo(obstruction.getPos()) + 0.001 < distance) continue;
                best = distance; selected = pos.toImmutable();
            }
        }
        return selected;
    }

    public static Box modelBounds(BlockPos pos) {
        return new Box(pos.getX() - 2.5, pos.getY(), pos.getZ() - 2.5,
                pos.getX() + 3.5, pos.getY() + 4.85, pos.getZ() + 3.5);
    }
}
