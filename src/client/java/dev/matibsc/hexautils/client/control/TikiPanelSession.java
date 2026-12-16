package dev.matibsc.hexautils.client.control;

import dev.matibsc.hexautils.network.TikiActionPayload;
import dev.matibsc.hexautils.network.TikiStatePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;

final class TikiPanelSession {
    TikiStatePayload state;
    String message = "";
    TikiPanelSession(TikiStatePayload state) { this.state = state; }
    void send(int action) { send(action, 0, 0, 0); }
    void send(int action, double a, double b, double c) {
        if (!ClientPlayNetworking.canSend(TikiActionPayload.ID)) { message = "hexautils.message.connection_unavailable"; return; }
        ClientPlayNetworking.send(new TikiActionPayload(state.boss(), state.entityId(), state.session(), action, a, b, c));
        if (action != TikiActionPayload.REFRESH_STATS) message = "";
    }
    static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(TikiStatePayload.ID, (payload, context) -> {
            MinecraftClient client = context.client();
            if (payload.open()) client.setScreen(new TikiControlScreen(new TikiPanelSession(payload)));
            else if (client.currentScreen instanceof TikiScreen screen
                    && screen.session.state.session().equals(payload.session()) && screen.session.state.boss().equals(payload.boss())) {
                screen.session.state = payload;
                if (!payload.message().isEmpty()) screen.session.message = payload.message();
            }
        });
    }
}
