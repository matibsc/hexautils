package dev.matibsc.hexautils.client.resurrection;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.SkinTextures;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Only visible heads request profiles. Profile downloads never block the render or server threads. */
public final class ResurrectionHeadCache {
    private static final int MAX_CACHED_HEADS = 256;
    private static final int MAX_PENDING_DOWNLOADS = 8;
    private static final AtomicInteger PENDING_DOWNLOADS = new AtomicInteger();
    private static final ExecutorService PROFILE_DOWNLOADS = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "Hexa Utils resurrection skins");
        thread.setDaemon(true);
        return thread;
    });
    private static final Map<UUID, CompletableFuture<SkinTextures>> CACHE = new LinkedHashMap<>(16, .75f, true);
    private ResurrectionHeadCache() {}

    public static SkinTextures get(MinecraftClient client, UUID uuid, String name) {
        var fallback = DefaultSkinHelper.getSkinTextures(uuid);
        var online = client.getNetworkHandler() == null ? null : client.getNetworkHandler().getPlayerListEntry(uuid);
        if (online != null) return online.getSkinTextures();
        var future = CACHE.get(uuid);
        if (future == null) {
            if (PENDING_DOWNLOADS.get() >= MAX_PENDING_DOWNLOADS) return fallback;
            PENDING_DOWNLOADS.incrementAndGet();
            var sessionService = client.getSessionService();
            var skinProvider = client.getSkinProvider();
            future = CompletableFuture.supplyAsync(() -> {
                var result = sessionService.fetchProfile(uuid, true);
                return result == null ? new GameProfile(uuid, name) : result.profile();
            }, PROFILE_DOWNLOADS).thenCompose(skinProvider::fetchSkinTextures).exceptionally(ignored -> fallback)
                    .whenComplete((texture, failure) -> PENDING_DOWNLOADS.decrementAndGet());
            CACHE.put(uuid, future);
            while (CACHE.size() > MAX_CACHED_HEADS) CACHE.remove(CACHE.keySet().iterator().next());
        }
        return future.getNow(fallback);
    }

    public static void clear() { CACHE.clear(); }
}
