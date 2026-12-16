package dev.matibsc.hexautils.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerPlayerEntity;
import java.util.UUID;

public final class LimboEntryNetwork {
    private LimboEntryNetwork() {}
    public static void initialize() {
        PayloadTypeRegistry.playS2C().register(LimboEntryPayload.ID, LimboEntryPayload.CODEC);
    }
    /** Called once after a successful server-side teleport, only for its recipient. */
    public static void send(ServerPlayerEntity player) {
        if (player.networkHandler != null && ServerPlayNetworking.canSend(player, LimboEntryPayload.ID))
            ServerPlayNetworking.send(player, new LimboEntryPayload(UUID.randomUUID()));
    }
}
