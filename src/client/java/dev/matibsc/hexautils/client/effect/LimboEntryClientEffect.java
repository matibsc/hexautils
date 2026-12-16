package dev.matibsc.hexautils.client.effect;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.matibsc.hexautils.effect.LimboEntryPresentation;
import dev.matibsc.hexautils.network.LimboEntryPayload;
import dev.matibsc.hexautils.registry.ModSounds;
import dev.matibsc.hexautils.world.limbo.LimboWorldgen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.DownloadingTerrainScreen;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import java.util.UUID;

/** One local title and nonlooping sound per server-confirmed arrival. */
public final class LimboEntryClientEffect {
    private static final Identifier TEXTURE = Identifier.of("hexautils", "textures/gui/limbo_entry.png");
    private static final long PENDING_TIMEOUT_NANOS = 60_000_000_000L;
    private static UUID lastEvent, pending;
    private static ClientWorld activeWorld;
    private static ClientWorld pendingWorld;
    private static LocalEffectSound sound;
    private static long receivedAt, startedAt;
    private LimboEntryClientEffect() {}

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(LimboEntryPayload.ID, (payload, context) -> {
            if (payload.eventId().equals(lastEvent)) return;
            lastEvent = payload.eventId(); pending = payload.eventId(); pendingWorld = null; receivedAt = System.nanoTime();
            tick(context.client());
        });
        ClientTickEvents.END_CLIENT_TICK.register(LimboEntryClientEffect::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear(client));
        HudRenderCallback.EVENT.register((context, counter) -> render(context));
    }
    private static void tick(MinecraftClient client) {
        if (activeWorld != null && activeWorld != client.world) stopActive(client);
        if (pending == null) return;
        if (System.nanoTime() - receivedAt > PENDING_TIMEOUT_NANOS) { clearPending(); return; }
        if (client.world == null) return;
        // Retain the event during the incoming world transition, but cancel if that arrival is left unseen.
        if (pendingWorld != null && pendingWorld != client.world) { clearPending(); return; }
        if (client.world.getRegistryKey().equals(LimboWorldgen.WORLD_KEY)) pendingWorld = client.world;
    }
    private static void startWhenVisible(MinecraftClient client) {
        if (pending == null || client.world == null || client.player == null
                || !client.world.getRegistryKey().equals(LimboWorldgen.WORLD_KEY)
                || client.currentScreen instanceof DownloadingTerrainScreen || client.getOverlay() != null
                || client.isPaused() || !client.world.isChunkLoaded(client.player.getBlockPos())) return;
        // Start on the first presentable HUD frame, never behind the terrain-loading screen.
        clearPending(); stopActive(client); activeWorld = client.world; startedAt = System.nanoTime();
        sound = new LocalEffectSound(ModSounds.LIMBO_ENTRY, false, 1);
        client.getSoundManager().play(sound);
    }
    private static void render(DrawContext context) {
        var client = MinecraftClient.getInstance();
        if (client.options.hudHidden) return;
        startWhenVisible(client);
        if (activeWorld == null || activeWorld != client.world || client.player == null) return;
        float alpha = LimboEntryPresentation.opacity((System.nanoTime() - startedAt) * 1e-9);
        if (alpha <= 0) return;
        var layout = LimboEntryPresentation.layout(context.getScaledWindowWidth(), context.getScaledWindowHeight());
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.setShaderColor(1, 1, 1, alpha);
        context.getMatrices().push();
        try {
            context.getMatrices().translate(layout.x(), layout.y(), 0);
            context.getMatrices().scale((float)layout.scale(), (float)layout.scale(), 1);
            context.drawTexture(TEXTURE, 0, 0, LimboEntryPresentation.SOURCE_X, LimboEntryPresentation.SOURCE_Y,
                    LimboEntryPresentation.SOURCE_WIDTH, LimboEntryPresentation.SOURCE_HEIGHT,
                    LimboEntryPresentation.TEXTURE_WIDTH, LimboEntryPresentation.TEXTURE_HEIGHT);
        } finally {
            context.getMatrices().pop(); RenderSystem.setShaderColor(1, 1, 1, 1); RenderSystem.disableBlend();
        }
    }
    private static void stopActive(MinecraftClient client) {
        if (sound != null) client.getSoundManager().stop(sound);
        activeWorld = null; sound = null; startedAt = 0;
    }
    private static void clearPending() { pending = null; pendingWorld = null; receivedAt = 0; }
    public static void clear(MinecraftClient client) {
        stopActive(client); clearPending(); lastEvent = null;
    }
}
