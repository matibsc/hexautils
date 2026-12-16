package dev.matibsc.hexautils.client.resurrection;

import dev.matibsc.hexautils.network.ResurrectionPanelActionPayload;
import dev.matibsc.hexautils.network.ResurrectionPanelPayload;
import dev.matibsc.hexautils.registry.ModSounds;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import java.util.UUID;

/** A server-authorized session is the only way to open this screen. */
public final class ResurrectionPanelClient {
    static final UUID NO_TARGET = new UUID(0, 0);
    private ResurrectionPanelClient() {}

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(ResurrectionPanelPayload.ID, (payload, context) -> {
            var client = context.client();
            if (payload.status() == ResurrectionPanelPayload.OPEN) {
                if (client.currentScreen instanceof ResurrectionScreen screen && screen.session().equals(payload.session())) {
                    screen.update(payload);
                    return;
                }
                client.setScreen(new ResurrectionScreen(payload));
                ResurrectionPanelSounds.play(ModSounds.REVIVE_OPEN);
                return;
            }
            if (!(client.currentScreen instanceof ResurrectionScreen screen) || !screen.session().equals(payload.session())) return;
            if (payload.status() == ResurrectionPanelPayload.SUCCESS) {
                screen.finish();
                ResurrectionPanelSounds.play(ModSounds.REVIVE_SUCCESS);
            } else if (payload.status() == ResurrectionPanelPayload.CLOSED) {
                screen.finish();
                if (!payload.message().isBlank() && client.player != null) {
                    client.player.sendMessage(Text.literal(payload.message()).formatted(Formatting.RED), false);
                    ResurrectionPanelSounds.play(ModSounds.REVIVE_ERROR);
                }
            } else {
                screen.update(payload);
                if (payload.status() == ResurrectionPanelPayload.ERROR) ResurrectionPanelSounds.play(ModSounds.REVIVE_ERROR);
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ResurrectionHeadCache.clear();
            if (client.currentScreen instanceof ResurrectionScreen screen) screen.finish();
        });
    }

    static boolean send(UUID session, int action, int page, UUID target) {
        var client = MinecraftClient.getInstance();
        if (client.player == null || !ClientPlayNetworking.canSend(ResurrectionPanelActionPayload.ID)) return false;
        ClientPlayNetworking.send(new ResurrectionPanelActionPayload(session, action, page, target));
        return true;
    }
}
