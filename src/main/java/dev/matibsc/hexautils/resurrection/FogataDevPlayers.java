package dev.matibsc.hexautils.resurrection;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.packet.BundlePacket;
import net.minecraft.network.packet.c2s.common.KeepAliveC2SPacket;
import net.minecraft.network.packet.c2s.play.TeleportConfirmC2SPacket;
import net.minecraft.network.packet.s2c.common.KeepAliveS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.server.BannedPlayerEntry;
import net.minecraft.server.BannedPlayerList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.WorldSavePath;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Twenty deterministic, synthetic identities. No real account UUID is derived from a display name. */
public final class FogataDevPlayers {
    public static final int PROFILE_COUNT = 20;
    public static final String BAN_SOURCE = "HexaUtilsDevFogata";
    private static final List<GameProfile> PROFILES = createProfiles();
    private static final Set<UUID> IDS = PROFILES.stream().map(GameProfile::getId).collect(java.util.stream.Collectors.toUnmodifiableSet());
    private static final Map<UUID, FakeConnection> CONNECTIONS = new LinkedHashMap<>();
    private static final Map<UUID, Integer> RETRY_AT = new HashMap<>();
    private static boolean localFixture;

    private FogataDevPlayers() { }
    private static List<GameProfile> createProfiles() {
        var profiles = new ArrayList<GameProfile>(PROFILE_COUNT);
        for (int i = 1; i <= PROFILE_COUNT; i++) {
            String name = String.format(Locale.ROOT, "TestSoul%02d", i);
            UUID id = UUID.nameUUIDFromBytes(("OfflineHexaDev:" + name).getBytes(StandardCharsets.UTF_8));
            profiles.add(new GameProfile(id, name));
        }
        return List.copyOf(profiles);
    }
    public static List<GameProfile> profiles() { return PROFILES; }
    public static boolean owns(UUID id) { return IDS.contains(id); }
    public static void initialize() {
        ServerTickEvents.END_SERVER_TICK.register(FogataDevPlayers::tick);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (FogataDevCommands.allowed(server)) localFixture = PROFILES.stream().anyMatch(profile -> ownedBan(server.getPlayerManager().getUserBanList(), profile))
                    || SoulData.get(server).pending().stream().anyMatch(pending -> owns(pending.targetId));
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (server.getOverworld() == null) return;
            closeConnections(server);
            // Bans and paid pending records deliberately survive ordinary world close/reopen.
            try { SoulData.get(server).flush(server); } catch (IOException failure) { log("Could not save local campfire test state", failure); }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { CONNECTIONS.clear(); RETRY_AT.clear(); localFixture = false; });
    }
    public static void reset(MinecraftServer server) throws IOException {
        requireLocal(server); checkForeignConflicts(server.getPlayerManager().getUserBanList());
        for (var profile : PROFILES) {
            var online = server.getPlayerManager().getPlayer(profile.getId());
            if (online != null && !CONNECTIONS.containsKey(profile.getId()))
                throw new IllegalStateException("Una identidad de prueba ya está ocupada por otra conexión.");
        }
        clear(server); createBans(server.getPlayerManager().getUserBanList()); localFixture = true;
    }
    public static void clear(MinecraftServer server) throws IOException {
        requireLocal(server); clearInternal(server);
    }
    private static void clearInternal(MinecraftServer server) throws IOException {
        closeConnections(server);
        for (var profile : PROFILES) {
            SoulData.get(server).completed(profile.getId()); eraseSyntheticFiles(server, profile.getId());
        }
        clearBans(server.getPlayerManager().getUserBanList()); SoulData.get(server).flush(server); RETRY_AT.clear(); localFixture = false;
    }
    private static void requireLocal(MinecraftServer server) {
        if (!FogataDevCommands.allowed(server)) throw new IllegalStateException("Solo disponible en un jugador sin LAN.");
    }
    /** Public pure ban-list operation is also exercised against an isolated JSON file by GameTests. */
    public static void createBans(BannedPlayerList bans) throws IOException {
        checkForeignConflicts(bans);
        for (var profile : PROFILES) bans.add(new BannedPlayerEntry(profile, new Date(), BAN_SOURCE, null, "Jugador falso para probar la Fogata de Resurrección"));
        bans.save();
    }
    private static void checkForeignConflicts(BannedPlayerList bans) {
        for (var profile : PROFILES) if (bans.get(profile) != null && !ownedBan(bans, profile))
            throw new IllegalStateException("Existe un ban ajeno asociado a una identidad de prueba; no se modificó.");
    }
    public static int clearBans(BannedPlayerList bans) throws IOException {
        int removed = 0;
        for (var profile : PROFILES) if (ownedBan(bans, profile)) { bans.remove(profile); removed++; }
        bans.save(); return removed;
    }
    private static boolean ownedBan(BannedPlayerList bans, GameProfile profile) {
        var entry = bans.get(profile); return entry != null && BAN_SOURCE.equals(entry.getSource());
    }
    private static void tick(MinecraftServer server) {
        if (!FogataDevCommands.allowed(server)) {
            if (localFixture || !CONNECTIONS.isEmpty()) try { clearInternal(server); }
            catch (IOException failure) { log("Could not clean local campfire fixtures after LAN publication", failure); }
            return;
        }
        for (var entry : List.copyOf(CONNECTIONS.entrySet())) {
            var pending = SoulData.get(server).pending(entry.getKey());
            if (pending == null || server.getPlayerManager().getPlayer(entry.getKey()) != entry.getValue().currentPlayer()) {
                CONNECTIONS.remove(entry.getKey()); entry.getValue().close();
                try { eraseSyntheticFiles(server, entry.getKey()); } catch (IOException failure) { log("Could not clean synthetic player files", failure); }
            } else entry.getValue().drain();
        }
        if (!localFixture) return;
        for (var pending : SoulData.get(server).pending()) {
            if (!owns(pending.targetId) || pending.status == PendingResurrection.Status.PREPARED || CONNECTIONS.containsKey(pending.targetId)
                    || RETRY_AT.getOrDefault(pending.targetId, 0) > server.getTicks()) continue;
            if (server.getPlayerManager().getPlayer(pending.targetId) != null) continue;
            var profile = PROFILES.stream().filter(candidate -> candidate.getId().equals(pending.targetId)).findFirst().orElseThrow();
            // Re-banning a target must still prevent login; the test does not bypass a later administrator ban.
            if (server.getPlayerManager().getUserBanList().contains(profile)) continue;
            try { CONNECTIONS.put(profile.getId(), new FakeConnection(server, profile)); }
            catch (RuntimeException failure) {
                RETRY_AT.put(profile.getId(), server.getTicks() + 100); log("Could not connect synthetic resurrection player", failure);
            }
        }
    }
    private static void closeConnections(MinecraftServer server) {
        for (var entry : List.copyOf(CONNECTIONS.entrySet())) {
            CONNECTIONS.remove(entry.getKey()); entry.getValue().close();
            try { eraseSyntheticFiles(server, entry.getKey()); } catch (IOException failure) { log("Could not clean synthetic player files", failure); }
        }
    }
    static void eraseSyntheticFiles(MinecraftServer server, UUID id) throws IOException {
        if (!owns(id)) throw new IllegalArgumentException("Only a reserved synthetic UUID may be removed");
        for (var entry : List.of(Map.entry(WorldSavePath.PLAYERDATA, List.of(".dat", ".dat_old")),
                Map.entry(WorldSavePath.STATS, List.of(".json")), Map.entry(WorldSavePath.ADVANCEMENTS, List.of(".json")))) {
            var directory = server.getSavePath(entry.getKey()).toAbsolutePath().normalize();
            for (String suffix : entry.getValue()) {
                var file = directory.resolve(id + suffix).normalize();
                if (!file.getParent().equals(directory)) throw new IOException("Synthetic player cleanup escaped its directory");
                Files.deleteIfExists(file);
            }
        }
    }
    private static void log(String message, Exception failure) { LoggerFactory.getLogger("hexautils/dev-fogata").warn(message, failure); }

    static final class FakeConnection implements AutoCloseable {
        final MinecraftServer server;
        final ServerPlayerEntity player;
        final EmbeddedChannel channel;
        boolean closed;
        FakeConnection(MinecraftServer server, GameProfile profile) {
            this.server = server; var options = ConnectedClientData.createDefault(profile, false);
            player = new ServerPlayerEntity(server, server.getOverworld(), profile, options.syncedOptions());
            var connection = new ClientConnection(NetworkSide.SERVERBOUND); channel = new EmbeddedChannel(connection);
            try {
                server.getPlayerManager().onPlayerConnect(connection, player, options); player.setHealth(player.getMaxHealth()); drain();
            } catch (RuntimeException failure) {
                if (server.getPlayerManager().getPlayer(profile.getId()) == player) {
                    ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(player.networkHandler, server); server.getPlayerManager().remove(player);
                }
                channel.finishAndReleaseAll(); throw failure;
            }
        }
        void drain() {
            Object packet;
            while ((packet = channel.readOutbound()) != null) try { acknowledge(packet); } finally { ReferenceCountUtil.release(packet); }
        }
        ServerPlayerEntity currentPlayer() { return player.networkHandler == null ? player : player.networkHandler.player; }
        private void acknowledge(Object packet) {
            if (packet instanceof KeepAliveS2CPacket keepAlive) player.networkHandler.onKeepAlive(new KeepAliveC2SPacket(keepAlive.getId()));
            else if (packet instanceof PlayerPositionLookS2CPacket position) player.networkHandler.onTeleportConfirm(new TeleportConfirmC2SPacket(position.getTeleportId()));
            else if (packet instanceof BundlePacket<?> bundle) for (var nested : bundle.getPackets()) acknowledge(nested);
        }
        @Override public void close() {
            if (closed) return; closed = true;
            ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(player.networkHandler, server);
            var current = currentPlayer();
            if (server.getPlayerManager().getPlayer(current.getUuid()) == current) server.getPlayerManager().remove(current);
            drain(); channel.finishAndReleaseAll();
        }
    }
}
