package dev.matibsc.hexautils.area;

import dev.matibsc.hexautils.network.AreaWarningPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.*;

public final class AreaWarningManager {
    private static final AreaWarningTracker TRACKER = new AreaWarningTracker();
    public static void initialize() {
        PayloadTypeRegistry.playS2C().register(AreaWarningPayload.ID, AreaWarningPayload.CODEC);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            var manager = AreaManager.get(server);
            for (var p : server.getPlayerManager().getPlayerList()) {
                if (!ServerPlayNetworking.canSend(p, AreaWarningPayload.ID)) continue;
                var dim = p.getWorld().getRegistryKey().getValue();
                var change = TRACKER.update(p.getUuid(), dim, p.isAlive() && manager.warningAt(dim, p.getBlockPos()));
                if (change != null) ServerPlayNetworking.send(p, change);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            TRACKER.forget(handler.player.getUuid()); AreaProtection.forget(handler.player.getUuid());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { TRACKER.clear(); AreaProtection.clear(); });
    }
}
