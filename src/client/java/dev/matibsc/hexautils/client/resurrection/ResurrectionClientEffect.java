package dev.matibsc.hexautils.client.resurrection;

import dev.matibsc.hexautils.network.ResurrectionRitualPayload;
import dev.matibsc.hexautils.resurrection.ResurrectionAtmospherePalette;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import java.util.*;

/** Small client-only render records, never world entities. Authority remains in the server ledger. */
public final class ResurrectionClientEffect {
    private static final Map<UUID, Ritual> RITUALS = new LinkedHashMap<>();
    private static ClientWorld world;
    private ResurrectionClientEffect() {}

    public static final class Ritual {
        public ResurrectionRitualPayload snapshot;
        public final ResurrectionAvatarRenderer avatar = new ResurrectionAvatarRenderer();
        private double anchorElapsed;
        private long anchorTick;
        Ritual(ResurrectionRitualPayload snapshot, ClientWorld world) { update(snapshot, world); }
        void update(ResurrectionRitualPayload snapshot, ClientWorld world) {
            double previous = this.snapshot == null || world == null ? snapshot.elapsed() : elapsed(0);
            this.snapshot = snapshot; anchorElapsed = Math.max(previous, snapshot.elapsed());
            anchorTick = world == null ? snapshot.worldTick() : world.getTime();
        }
        public double elapsed(float partial) {
            var client = MinecraftClient.getInstance();
            if (client.world == null) return anchorElapsed;
            return Math.clamp(anchorElapsed + Math.max(0, client.world.getTime() - anchorTick) + partial, 0, 720);
        }
        public Vec3d center() { return Vec3d.ofBottomCenter(snapshot.campfire()); }
        public Vec3d position(double tick) {
            Vec3d center = center(), landing = snapshot.landing();
            if (tick <= 500) {
                double rise = smooth((tick - 350) / 150), lowY = Math.min(snapshot.highY(), center.y + 6);
                return new Vec3d(center.x, lowY + (snapshot.highY() - lowY) * rise, center.z);
            }
            double descent = smooth((tick - 500) / 120), approach = smooth((tick - 540) / 80);
            return new Vec3d(center.x + (landing.x - center.x) * approach,
                    snapshot.highY() + (landing.y - snapshot.highY()) * descent, center.z + (landing.z - center.z) * approach);
        }
    }
    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(ResurrectionRitualPayload.ID, (payload, context) -> {
            var client = context.client();
            if (payload.event() == ResurrectionRitualPayload.STOP) { RITUALS.remove(payload.operation()); return; }
            // The server's existing global chat broadcast announces completion.
            if (payload.event() == ResurrectionRitualPayload.LANDED) return;
            if (payload.event() != ResurrectionRitualPayload.SYNC || payload.elapsed() < 0 || payload.elapsed() > 720) return;
            if (client.world != null && !client.world.getRegistryKey().getValue().equals(payload.dimension())) return;
            var existing = RITUALS.get(payload.operation());
            if (existing != null) existing.update(payload, client.world);
            else { if (RITUALS.size() >= 64) RITUALS.remove(RITUALS.keySet().iterator().next()); RITUALS.put(payload.operation(), new Ritual(payload, client.world)); }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world != world) {
                world = client.world;
                if (world != null) RITUALS.values().removeIf(r -> !world.getRegistryKey().getValue().equals(r.snapshot.dimension()));
            }
            RITUALS.values().removeIf(r -> r.elapsed(0) >= 720 || (client.player != null && r.center().squaredDistanceTo(client.player.getPos()) > 190 * 190));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { RITUALS.clear(); world = null; });
        ResurrectionVfxRenderer.initialize();
    }
    public static List<Ritual> visible() {
        var client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) return List.of();
        return RITUALS.values().stream().filter(r -> r.snapshot.dimension().equals(client.world.getRegistryKey().getValue()))
                .sorted(Comparator.comparingDouble(r -> r.center().squaredDistanceTo(client.player.getPos()))).limit(4).toList();
    }
    public static boolean isControlled(UUID id) {
        return RITUALS.values().stream().anyMatch(r -> r.snapshot.target().equals(id) && r.elapsed(0) < 620);
    }
    public static float darkness() {
        var client = MinecraftClient.getInstance(); if (client.player == null || client.world == null) return 0;
        double darkness = 0;
        for (var r : visible()) {
            double distance = r.center().distanceTo(client.player.getPos());
            double intensity = ResurrectionAtmospherePalette.darknessForSequence(r.elapsed(client.getRenderTickCounter().getTickDelta(false)) / 20);
            darkness = Math.max(darkness, intensity * (1 - smooth((distance - 80) / 65)));
        }
        return (float)darkness;
    }
    public static Identifier skin(UUID id) {
        var client = MinecraftClient.getInstance();
        var entry = client.getNetworkHandler() == null ? null : client.getNetworkHandler().getPlayerListEntry(id);
        return entry == null ? DefaultSkinHelper.getSkinTextures(id).texture() : entry.getSkinTextures().texture();
    }
    static double smooth(double x) { x = Math.clamp(x, 0, 1); return x * x * (3 - 2 * x); }
}
