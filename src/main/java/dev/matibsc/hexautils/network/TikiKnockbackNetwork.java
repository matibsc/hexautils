package dev.matibsc.hexautils.network;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.server.network.ServerPlayerEntity;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class TikiKnockbackNetwork {
    private static final Map<UUID, TikiKnockbackPayload> PENDING = new HashMap<>();
    private TikiKnockbackNetwork() {}
    public static void initialize() {
        PayloadTypeRegistry.playS2C().register(TikiKnockbackPayload.ID, TikiKnockbackPayload.CODEC);
        // Send after the world's normal entity tracking, so its capped packet cannot overwrite this impulse.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            PENDING.forEach((id, payload) -> {
                var player = server.getPlayerManager().getPlayer(id);
                if (player != null && player.isAlive() && player.getWorld().getRegistryKey().getValue().equals(payload.dimension())
                        && ServerPlayNetworking.canSend(player, TikiKnockbackPayload.ID)) ServerPlayNetworking.send(player, payload);
            });
            PENDING.clear();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PENDING.remove(handler.player.getUuid()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> PENDING.clear());
    }
    public static void queue(ServerPlayerEntity player) {
        if (ServerPlayNetworking.canSend(player, TikiKnockbackPayload.ID))
            PENDING.put(player.getUuid(), new TikiKnockbackPayload(player.getWorld().getRegistryKey().getValue(), player.getVelocity()));
    }
}
