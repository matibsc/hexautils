package dev.matibsc.hexautils.area;

import dev.matibsc.hexautils.network.AdminPanelNetwork;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.*;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import java.util.*;

public final class AreaSelectionManager {
    private static final String MARKER = "hexautils_area_selector";
    public record Selection(Identifier dimension, BlockPos first, BlockPos second) {}
    private static final Map<UUID, Selection> SELECTIONS = new HashMap<>();
    public static Selection get(UUID player) { return SELECTIONS.get(player); }
    public static ItemStack selector() {
        var stack = new ItemStack(Items.STICK);
        var data = new NbtCompound(); data.putBoolean(MARKER, true);
        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(data));
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.translatable("item.hexautils.area_selector").formatted(Formatting.AQUA).styled(s -> s.withItalic(false)));
        stack.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                Text.translatable("tooltip.hexautils.area_selector.description").formatted(Formatting.GRAY).styled(s -> s.withItalic(false)),
                Text.translatable("tooltip.hexautils.area_selector.left").formatted(Formatting.DARK_GRAY).styled(s -> s.withItalic(false)),
                Text.translatable("tooltip.hexautils.area_selector.right").formatted(Formatting.DARK_GRAY).styled(s -> s.withItalic(false)))));
        return stack;
    }
    public static boolean isSelector(ItemStack stack) {
        var data = stack.get(DataComponentTypes.CUSTOM_DATA);
        return stack.isOf(Items.STICK) && data != null && data.copyNbt().getBoolean(MARKER);
    }
    public static void select(ServerPlayerEntity player, BlockPos pos, boolean first) {
        if (!AdminPanelNetwork.canUse(player)) return;
        var dimension = player.getServerWorld().getRegistryKey().getValue();
        var previous = SELECTIONS.get(player.getUuid());
        if (previous == null || !previous.dimension.equals(dimension)) previous = new Selection(dimension, null, null);
        // Holding the attack/use button can send the same selection repeatedly.
        if (pos.equals(first ? previous.first : previous.second)) return;
        var next = new Selection(dimension, first ? pos.toImmutable() : previous.first, first ? previous.second : pos.toImmutable());
        SELECTIONS.put(player.getUuid(), next);
        player.sendMessage(Text.translatable(first ? "area.hexautils.pos1" : "area.hexautils.pos2", pos.getX(), pos.getY(), pos.getZ()).formatted(Formatting.AQUA), false);
    }
    public static void initialize() {
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (!isSelector(player.getStackInHand(hand))) return ActionResult.PASS;
            if (player instanceof ServerPlayerEntity serverPlayer) select(serverPlayer, pos, true);
            return ActionResult.SUCCESS; // Client sends the attack packet, server cancels breaking.
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!isSelector(player.getStackInHand(hand))) return ActionResult.PASS;
            if (player instanceof ServerPlayerEntity serverPlayer) select(serverPlayer, hit.getBlockPos(), false);
            return ActionResult.SUCCESS;
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SELECTIONS.remove(handler.player.getUuid()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SELECTIONS.clear());
    }
}
