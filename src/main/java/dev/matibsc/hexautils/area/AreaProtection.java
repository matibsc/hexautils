package dev.matibsc.hexautils.area;

import dev.matibsc.hexautils.config.AreaEffectsConfig;
import dev.matibsc.hexautils.network.AdminPanelNetwork;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import java.util.*;
import net.minecraft.block.BlockState;
import net.minecraft.block.enums.*;
import net.minecraft.state.property.Properties;

/** Enforced at the actual server mutation, including creative and operator interactions. */
public final class AreaProtection {
    private static final Map<UUID, Integer> LAST_MESSAGE = new HashMap<>();
    public static boolean allows(PlayerEntity player, World world, BlockPos pos, AreaPermissions.Rule rule) {
        if (!(player instanceof ServerPlayerEntity serverPlayer) || world.isClient) return true;
        if (AreaEffectsConfig.get().operatorAreaBypass && serverPlayer.hasPermissionLevel(AdminPanelNetwork.PERMISSION_LEVEL)) return true;
        return AreaManager.get(serverPlayer.getServer()).allows(world.getRegistryKey().getValue(), pos, rule);
    }
    public static boolean check(PlayerEntity player, World world, BlockPos pos, AreaPermissions.Rule rule) {
        if (allows(player, world, pos, rule)) return true;
        if (player instanceof ServerPlayerEntity p) {
            int now = p.getServer().getTicks();
            if (now - LAST_MESSAGE.getOrDefault(p.getUuid(), -20) >= 20) {
                LAST_MESSAGE.put(p.getUuid(), now);
                p.sendMessage(Text.translatable(switch (rule) {
                    case BUILD_BLOCKS -> "area.hexautils.blocked.build";
                    case BREAK_BLOCKS -> "area.hexautils.blocked.break";
                    case THROW_ENDER_PEARL -> "area.hexautils.blocked.pearl";
                }).formatted(Formatting.RED), true);
            }
        }
        return false;
    }
    public static void forget(UUID id) { LAST_MESSAGE.remove(id); }
    public static void clear() { LAST_MESSAGE.clear(); }
    /** Doors, tall plants and beds must not modify the second block across a region boundary. */
    public static boolean checkCompanion(PlayerEntity player, World world, BlockPos pos, BlockState state, AreaPermissions.Rule rule) {
        if (state.contains(Properties.DOUBLE_BLOCK_HALF))
            return check(player, world, state.get(Properties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? pos.up() : pos.down(), rule);
        if (state.contains(Properties.BED_PART)) {
            var direction = state.get(Properties.HORIZONTAL_FACING);
            return check(player, world, pos.offset(state.get(Properties.BED_PART) == BedPart.FOOT ? direction : direction.getOpposite()), rule);
        }
        return true;
    }
}
