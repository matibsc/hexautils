package dev.matibsc.hexautils.client.control;

import dev.matibsc.hexautils.network.TitanActionPayload;
import dev.matibsc.hexautils.network.TitanStatePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;

final class TitanPanelSession {
    TitanStatePayload state;
    String message = "";
    private long sequence;
    TitanPanelSession(TitanStatePayload state) { this.state = state; }
    void send(int action) { send(action, 0, 0, 0); }
    void send(int action, double a, double b, double c) {
        if (!ClientPlayNetworking.canSend(TitanActionPayload.ID)) { message = "hexautils.message.connection_unavailable"; return; }
        var nonce = action == TitanActionPayload.CONFIRM_KILL ? state.killNonce() : TitanActionPayload.NO_CONFIRMATION;
        ClientPlayNetworking.send(new TitanActionPayload(state.boss(), state.entityId(), state.session(), ++sequence, action, a, b, c, nonce));
        if (action != TitanActionPayload.REFRESH_STATS) message = "";
    }
    static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(TitanStatePayload.ID, (payload, context) -> {
            MinecraftClient client = context.client();
            if (payload.open()) client.setScreen(new TitanControlScreen(new TitanPanelSession(payload)));
            else if (client.currentScreen instanceof TitanScreen screen
                    && screen.session.state.session().equals(payload.session()) && screen.session.state.boss().equals(payload.boss())) {
                screen.session.state = payload;
                if (!payload.message().isEmpty()) screen.session.message = payload.message();
            }
        });
    }
}
