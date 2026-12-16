package dev.matibsc.hexautils.client.area;

import dev.matibsc.hexautils.area.WarningFade;
import dev.matibsc.hexautils.client.effect.LocalEffectSound;
import dev.matibsc.hexautils.config.AreaEffectsConfig;
import dev.matibsc.hexautils.network.AreaWarningPayload;
import dev.matibsc.hexautils.registry.ModSounds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;

public final class AreaWarningClient {
    private static final WarningFade FADE = new WarningFade();
    private static ClientWorld world;
    private static AreaWarningPayload pending;
    private static boolean active;
    private static LocalEffectSound sound;
    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(AreaWarningPayload.ID, (payload, context) -> {
            pending = payload;
            tick(context.client());
        });
        ClientTickEvents.END_CLIENT_TICK.register(AreaWarningClient::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear(client));
        AreaWarningHudRenderer.initialize();
    }
    private static void tick(MinecraftClient client) {
        if (world != client.world) {
            stop(client); active = false; FADE.clear(); world = client.world;
        }
        if (client.world == null || client.player == null) return;
        if (pending != null && pending.dimension().equals(client.world.getRegistryKey().getValue())) {
            boolean next = pending.active(); pending = null;
            if (next == active) return;
            active = next;
            FADE.set(active, now(), AreaEffectsConfig.get().warningFadeSeconds);
            if (active) {
                stop(client); sound = new LocalEffectSound(ModSounds.AREA_WARNING, true, AreaEffectsConfig.get().warningVolume);
                client.getSoundManager().play(sound);
            } else stop(client);
        }
    }
    private static void stop(MinecraftClient client) {
        if (sound != null) client.getSoundManager().stop(sound); sound = null;
    }
    public static void clear(MinecraftClient client) { stop(client); world = null; pending = null; active = false; FADE.clear(); }
    public static float opacity() { return (float)FADE.opacity(now(), AreaEffectsConfig.get().warningFadeSeconds); }
    private static double now() { return System.nanoTime() * 1e-9; }
}
