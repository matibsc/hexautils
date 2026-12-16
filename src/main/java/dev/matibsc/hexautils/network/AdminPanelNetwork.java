package dev.matibsc.hexautils.network;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Opening permission is checked here, and every entity action is checked again by its session. */
public final class AdminPanelNetwork {
    public static final int PERMISSION_LEVEL = 2;
    private record Opening(int panel, int tick) {}
    private static final Map<UUID, Opening> LAST_REQUEST = new HashMap<>();
    private AdminPanelNetwork() {}
    public static boolean canUse(ServerPlayerEntity player) { return player.isAlive() && player.hasPermissionLevel(PERMISSION_LEVEL); }
    public static void initialize() {
        PayloadTypeRegistry.playC2S().register(AdminPanelPayload.ID, AdminPanelPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(AdminPanelPayload.ID, AdminPanelPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(AdminPanelPayload.ID, (request, context) -> {
            CustomPayload response = process(context.player(), request);
            if (response != null) ServerPlayNetworking.send(context.player(), response);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST_REQUEST.remove(handler.player.getUuid()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST_REQUEST.clear());
    }
    public static CustomPayload process(ServerPlayerEntity player, AdminPanelPayload request) {
        int now = player.getServer().getTicks();
        Opening previous = LAST_REQUEST.get(player.getUuid());
        if (previous != null && previous.panel == request.panel() && now - previous.tick < 5) return null;
        LAST_REQUEST.put(player.getUuid(), new Opening(request.panel(), now));
        if (!canUse(player)) {
            player.sendMessage(Text.translatable("hexautils.message.operator_required"), true);
            return null;
        }
        return switch (request.panel()) {
            case AdminPanelPayload.GLOBAL -> new AdminPanelPayload(AdminPanelPayload.GLOBAL);
            case AdminPanelPayload.GUARDIAN_TIKI -> {
                var response = TikiControlNetwork.openNearest(player);
                if (response == null) player.sendMessage(Text.translatable("hexautils.message.no_guardian"), true);
                yield response;
            }
            case AdminPanelPayload.LIMBO_TITAN -> {
                var response = TitanControlNetwork.openNearest(player);
                if (response == null) player.sendMessage(Text.translatable("hexautils.message.no_titan"), true);
                yield response;
            }
            default -> null;
        };
    }
}
