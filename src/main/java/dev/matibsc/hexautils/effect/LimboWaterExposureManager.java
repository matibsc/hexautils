package dev.matibsc.hexautils.effect;

import dev.matibsc.hexautils.registry.ModFluids;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

public final class LimboWaterExposureManager {
    private LimboWaterExposureManager() { }

    public static void initialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (var player : server.getPlayerManager().getPlayerList()) tickPlayer(player);
        });
        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            var exposure = getExposure(newPlayer);
            var nbt = new NbtCompound();
            getExposure(oldPlayer).writeNbt(nbt);
            exposure.readNbt(nbt);
            exposure.apply(newPlayer);
        });
    }

    public static LimboWaterExposure getExposure(ServerPlayerEntity player) {
        return ((LimboWaterExposureAccess) player).hexautils$getLimboWaterExposure();
    }

    public static void tickPlayer(ServerPlayerEntity player) {
        if (!player.isAlive()) return;
        getExposure(player).tick(player, !player.isSpectator() && isTouchingLimboWater(player));
    }

    public static boolean isTouchingLimboWater(ServerPlayerEntity player) {
        var bounds = player.getBoundingBox().contract(0.001);
        var world = player.getWorld();
        var pos = new BlockPos.Mutable();
        for (int y = MathHelper.floor(bounds.minY); y <= MathHelper.floor(bounds.maxY); y++) {
            for (int x = MathHelper.floor(bounds.minX); x <= MathHelper.floor(bounds.maxX); x++) {
                for (int z = MathHelper.floor(bounds.minZ); z <= MathHelper.floor(bounds.maxZ); z++) {
                    pos.set(x, y, z);
                    var fluid = world.getFluidState(pos);
                    if ((fluid.isOf(ModFluids.LIMBO_WATER) || fluid.isOf(ModFluids.FLOWING_LIMBO_WATER))
                            && y + fluid.getHeight(world, pos) > bounds.minY) return true;
                }
            }
        }
        return false;
    }
}
