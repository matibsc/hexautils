package dev.matibsc.hexautils.resurrection;

import com.mojang.authlib.GameProfile;
import dev.matibsc.hexautils.limbo.LimboSafePosition;
import dev.matibsc.hexautils.mixin.ServerChunkManagerInvoker;
import dev.matibsc.hexautils.mixin.ServerConfigEntryAccessor;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.registry.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.*;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkStatus;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Ban changes, soul debits, world locations and the ritual clock are exclusively server-owned. */
public final class ResurrectionManager {
    public static final Identifier CAMPFIRE_ID = Identifier.of("hexautils", "resurrection_campfire");
    public static final Identifier SPOON_ID = Identifier.of("hexasafio", "cuchara_de_resurreccion");
    public static final Identifier FORK_ID = Identifier.of("hexasafio", "tenedor_de_resurreccion");
    public static final int INTERACTION_RANGE = 10;
    private static final int SESSION_TICKS = 12_000, RETRY_TICKS = 100;
    private static final ChunkTicketType<UUID> TICKET = ChunkTicketType.create("hexautils_resurrection", UUID::compareTo);
    private static final Map<UUID, OpenSession> SESSIONS = new HashMap<>();
    private static final Map<UUID, Loading> LOADING = new LinkedHashMap<>();
    private static final Map<UUID, Active> ACTIVE = new LinkedHashMap<>();
    private static final Map<UUID, Integer> RETRY_AT = new HashMap<>();
    private record WaitingReason(String message, int tick) { }
    private static final Map<UUID, WaitingReason> WAITING_REASON = new HashMap<>();
    private static Bridge bridge = new Bridge() { };
    private ResurrectionManager() { }

    public record OpenSession(UUID nonce, UUID actor, Identifier dimension, BlockPos campfire, int souls,
                              List<GameProfile> targets, int expires) {
        public UUID session() { return nonce; }
        public BlockPos pos() { return campfire; }
        public List<GameProfile> players() { return targets; }
    }
    public record Snapshot(UUID operation, UUID target, String targetName, Identifier dimension, BlockPos campfire,
                           int elapsedTicks, long startWorldTick, Vec3d landing, double highY) {
        public UUID targetUUID() { return target; }
        public Identifier dim() { return dimension; }
        public BlockPos pos() { return campfire; }
        public long worldTick() { return startWorldTick + elapsedTicks; }
    }
    public interface Bridge {
        default void open(ServerPlayerEntity player, OpenSession session) { }
        default void result(ServerPlayerEntity player, boolean successful, String message, int souls) { }
        default void sequence(Snapshot state) { }
        default void sequence(MinecraftServer server, Snapshot state) { sequence(state); }
        default void stop(UUID operation, boolean completed) { }
        default void stop(MinecraftServer server, UUID operation, boolean completed) { stop(operation, completed); }
        default void completed(ServerPlayerEntity player, PendingResurrection pending) { }
        default void completed(MinecraftServer server, ServerPlayerEntity player, PendingResurrection pending) { completed(player, pending); }
        default void campfireState(ServerWorld world, BlockPos position, boolean ritual) { }
    }
    public static void setBridge(Bridge implementation) { bridge = Objects.requireNonNull(implementation); }
    public static void initialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(ResurrectionManager::recoverPrepared);
        ServerTickEvents.END_SERVER_TICK.register(ResurrectionManager::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            SoulData.get(server).remember(handler.player.getUuid(), handler.player.getGameProfile().getName());
            // Reconnecting observers receive current rituals, including elapsed phase, rather than restarting them.
            for (var active : ACTIVE.values()) bridge.sequence(server, snapshot(active));
            var pending = SoulData.get(server).pending(handler.player.getUuid());
            if (pending != null && pending.snapshotCaptured) restoreInterrupted(handler.player, pending);
            RETRY_AT.remove(handler.player.getUuid()); WAITING_REASON.remove(handler.player.getUuid());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            SESSIONS.remove(handler.player.getUuid()); cancel(server, handler.player.getUuid(), handler.player);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (server.getOverworld() == null) return;
            for (var id : List.copyOf(ACTIVE.keySet())) cancel(server, id, server.getPlayerManager().getPlayer(id));
            LOADING.values().forEach(Loading::release); LOADING.clear();
            saveQuietly(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            SESSIONS.clear(); ACTIVE.clear(); LOADING.clear(); RETRY_AT.clear(); WAITING_REASON.clear();
        });
    }
    public static List<GameProfile> bannedPlayers(MinecraftServer server) {
        var bans = server.getPlayerManager().getUserBanList();
        var profiles = new ArrayList<GameProfile>();
        for (var entry : List.copyOf(bans.values())) {
            Object key = ((ServerConfigEntryAccessor)entry).hexautils$getKey();
            if (key instanceof GameProfile profile && profile.getId() != null && profile.getName() != null
                    && bans.get(profile) != null) profiles.add(profile);
        }
        profiles.sort(Comparator.comparing(GameProfile::getName, String.CASE_INSENSITIVE_ORDER)); return List.copyOf(profiles);
    }
    public static boolean isCampfire(ServerWorld world, BlockPos position) {
        return Registries.BLOCK.getId(world.getBlockState(position).getBlock()).equals(CAMPFIRE_ID);
    }
    public static boolean controlsPlayer(UUID id) {
        var active = ACTIVE.get(id); return active != null && active.sequence.controlsPlayer();
    }
    public static boolean isCampfireOccupied(ServerWorld world, BlockPos position) {
        return ACTIVE.values().stream().anyMatch(active -> active.sequence.world() == world && active.sequence.pending().campfire.equals(position));
    }
    /** Called by the custom block after vanilla has accepted an actual hand interaction. */
    public static boolean open(ServerPlayerEntity player, ServerWorld world, BlockPos position) {
        if (!eligible(player, world, position) || controlsPlayer(player.getUuid())) return false;
        var old = SESSIONS.get(player.getUuid());
        if (old != null && old.campfire.equals(position) && old.dimension.equals(world.getRegistryKey().getValue())
                && old.expires > player.getServer().getTicks() && player.getServer().getTicks() < old.expires - SESSION_TICKS + 5) return true;
        var data = SoulData.get(player.getServer());
        var session = new OpenSession(UUID.randomUUID(), player.getUuid(), world.getRegistryKey().getValue(),
                position.toImmutable(), data.souls(player.getUuid()), bannedPlayers(player.getServer()), player.getServer().getTicks() + SESSION_TICKS);
        SESSIONS.put(player.getUuid(), session); bridge.open(player, session); return true;
    }
    public static OpenSession session(UUID actor) { return SESSIONS.get(actor); }
    public static OpenSession session(ServerPlayerEntity player, UUID nonce) {
        var session = SESSIONS.get(player.getUuid());
        if (session == null || !session.nonce.equals(nonce) || session.expires < player.getServer().getTicks()) return null;
        var world = world(player.getServer(), session.dimension);
        return world != null && eligible(player, world, session.campfire) ? session : null;
    }
    public static void close(ServerPlayerEntity player, UUID nonce) {
        var session = SESSIONS.get(player.getUuid());
        if (session != null && session.nonce.equals(nonce)) SESSIONS.remove(player.getUuid());
    }
    /** Nonce and target UUID are intentions, never client-provided names, locations or balances. */
    public static boolean confirm(ServerPlayerEntity actor, UUID nonce, UUID targetId) {
        var session = SESSIONS.get(actor.getUuid()); var server = actor.getServer(); var data = SoulData.get(server);
        if (session == null || !session.nonce.equals(nonce)) return false;
        var world = world(server, session.dimension);
        if (session.expires < server.getTicks() || world == null || !eligible(actor, world, session.campfire))
            return reject(actor, "La fogata ya no está disponible o estás demasiado lejos.");
        if (data.souls(actor.getUuid()) < 1) return reject(actor, "No dispones de un alma para revivir a otro jugador.");
        var target = session.targets.stream().filter(profile -> profile.getId().equals(targetId)).findFirst().orElse(null);
        if (target == null || !server.getPlayerManager().getUserBanList().contains(target))
            return reject(actor, "El jugador seleccionado ya no está baneado.");
        if (data.pending(targetId) != null) return reject(actor, "Ese jugador ya tiene una resurrección pendiente.");
        int itemSlot = ResurrectionItems.findSlot(actor);
        if (itemSlot < 0) return reject(actor, "Necesitas una Cuchara de Resurrección o un Tenedor de Resurrección para revivir a este jugador.");
        var operation = new PendingResurrection(nonce, targetId, target.getName(), actor.getUuid(), actor.getGameProfile().getName(), session.dimension, session.campfire);
        if (!data.prepare(operation)) return reject(actor, "La resurrección no pudo confirmarse.");
        try { data.flush(server); }
        catch (IOException failure) {
            data.rollbackPrepared(targetId); return reject(actor, "No se pudo guardar la resurrección. Conservas tu alma.");
        }
        // Once the intent is durable, the session can never debit again, even after a lost response packet.
        SESSIONS.remove(actor.getUuid());
        actor.getInventory().getStack(itemSlot).decrement(1);
        actor.getInventory().markDirty();
        actor.currentScreenHandler.sendContentUpdates();
        ((dev.matibsc.hexautils.mixin.PlayerManagerResurrectionInvoker)server.getPlayerManager()).hexautils$saveResurrectionInventory(actor);
        if (!finishPrepared(server, operation)) {
            bridge.result(actor, false, "La resurrección quedó registrada; el servidor está reintentando el desbaneo.", data.souls(actor.getUuid()));
            return false;
        }
        actor.sendMessage(Text.literal("Has revivido a ").formatted(Formatting.GREEN)
                .append(Text.literal(target.getName()).formatted(Formatting.GREEN))
                .append(Text.literal(".").formatted(Formatting.GREEN)), false);
        actor.sendMessage(Text.literal("Has perdido tu alma por revivir a alguien.").formatted(Formatting.WHITE), false);
        bridge.result(actor, true, "Has revivido a " + target.getName() + ".", data.souls(actor.getUuid())); return true;
    }
    private static boolean eligible(ServerPlayerEntity player, ServerWorld world, BlockPos pos) {
        return player.isAlive() && !player.isSpectator() && player.getServerWorld() == world
                && player.squaredDistanceTo(Vec3d.ofCenter(pos)) <= INTERACTION_RANGE * INTERACTION_RANGE
                && world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4) != null && isCampfire(world, pos);
    }
    private static boolean reject(ServerPlayerEntity player, String message) {
        player.sendMessage(Text.literal(message).formatted(Formatting.RED), false);
        bridge.result(player, false, message, SoulData.get(player.getServer()).souls(player.getUuid())); return false;
    }
    private static ServerWorld world(MinecraftServer server, Identifier dimension) {
        return server.getWorld(RegistryKey.of(RegistryKeys.WORLD, dimension));
    }
    /** Replays already-paid intents after a crash without charging the caller again. */
    public static void recoverPrepared(MinecraftServer server) {
        for (var pending : SoulData.get(server).pending()) {
            if (pending.status == PendingResurrection.Status.PREPARED) finishPrepared(server, pending);
            else if (pending.status == PendingResurrection.Status.RUNNING) pending.status = PendingResurrection.Status.PENDING;
        }
        saveQuietly(server);
    }
    private static boolean finishPrepared(MinecraftServer server, PendingResurrection pending) {
        var bans = server.getPlayerManager().getUserBanList();
        try {
            var profile = new GameProfile(pending.targetId, pending.targetName);
            if (bans.contains(profile)) bans.remove(profile);
            bans.save(); // Vanilla remove logs and swallows IOException; explicitly check durability.
            pending.status = PendingResurrection.Status.PENDING; SoulData.get(server).markDirty(); SoulData.get(server).flush(server); return true;
        } catch (IOException failure) {
            pending.status = PendingResurrection.Status.PREPARED; SoulData.get(server).markDirty();
            LoggerFactory.getLogger("hexautils/resurrection").error("Resurrection {} remains in its paid write-ahead intent for retry", pending.operationId, failure); return false;
        }
    }
    private static void tick(MinecraftServer server) {
        SESSIONS.entrySet().removeIf(entry -> entry.getValue().expires < server.getTicks());
        var data = SoulData.get(server);
        for (var pending : data.pending()) {
            if (pending.status == PendingResurrection.Status.PREPARED) {
                if (server.getTicks() % RETRY_TICKS == 0) finishPrepared(server, pending); continue;
            }
            var player = server.getPlayerManager().getPlayer(pending.targetId);
            if (player == null || ACTIVE.containsKey(pending.targetId) || LOADING.containsKey(pending.targetId)) continue;
            if (RETRY_AT.getOrDefault(pending.targetId, 0) > server.getTicks()) continue;
            var world = world(server, pending.dimension);
            if (world == null) { postpone(server, player, "La dimensión de tu fogata todavía no está disponible."); continue; }
            if (isCampfireOccupied(world, pending.campfire)) continue;
            // A small ticketed halo loads without synchronously generating a distant dimension on the tick thread.
            if (LOADING.size() < 4) LOADING.put(pending.targetId, new Loading(world, pending));
        }
        for (var iterator = LOADING.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next(); var load = entry.getValue(); var player = server.getPlayerManager().getPlayer(entry.getKey());
            if (player == null || System.nanoTime() - load.started > 30_000_000_000L || load.future.isCompletedExceptionally()) {
                load.release(); iterator.remove(); if (player != null) postpone(server, player, "No se pudo cargar la zona de tu fogata. Se reintentará automáticamente."); continue;
            }
            if (!load.future.isDone()) continue;
            if (isCampfireOccupied(load.world, load.pending.campfire)) { load.release(); iterator.remove(); continue; }
            var feet = findLanding(load.world, player, load.pending.campfire);
            if (!isCampfire(load.world, load.pending.campfire) || feet == null) {
                load.release(); iterator.remove(); postpone(server, player, "Tu resurrección sigue pendiente: restaura la fogata y un suelo seguro a su alrededor."); continue;
            }
            if (!player.isAlive()) player = server.getPlayerManager().respawnPlayer(player, false, net.minecraft.entity.Entity.RemovalReason.KILLED);
            load.pending.landing = feet;
            var sequence = new ResurrectionSequence(load.pending, load.world);
            // Save original control flags before changing them, so a process crash never leaves invulnerability behind.
            if (!load.pending.snapshotCaptured) {
                load.pending.snapshotCaptured = true; load.pending.originalGameMode = player.interactionManager.getGameMode().getId();
                load.pending.originalNoGravity = player.hasNoGravity(); load.pending.originalInvulnerable = player.isInvulnerable();
                load.pending.originalInvisible = player.isInvisible();
            }
            data.markDirty();
            try { data.flush(server); }
            catch (IOException failure) { load.release(); iterator.remove(); postpone(server, player, "No se pudo guardar el inicio del ritual. Se reintentará sin gastar otra alma."); continue; }
            sequence.begin(player); var active = new Active(sequence, load);
            ACTIVE.put(entry.getKey(), active); iterator.remove(); bridge.campfireState(load.world, load.pending.campfire, true);
            bridge.sequence(server, snapshot(active)); data.markDirty();
        }
        for (var iterator = ACTIVE.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next(); var active = entry.getValue(); var pending = active.sequence.pending();
            var player = server.getPlayerManager().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || !isCampfire(active.sequence.world(), pending.campfire)) {
                interrupt(server, active, player); iterator.remove(); continue;
            }
            // Final landing is rechecked because builders, fluids or explosions can change the area mid-ritual.
            if (active.sequence.controlsPlayer() && pending.elapsedTicks >= ResurrectionSequenceState.LANDING_TICKS - 1
                    && !active.sequence.isLandingSafe(player)) {
                var replacement = findLanding(active.sequence.world(), player, pending.campfire);
                if (replacement == null) { interrupt(server, active, player); iterator.remove(); postpone(server, player, "El suelo de la fogata dejó de ser seguro. Tu resurrección se conservará."); continue; }
                pending.landing = replacement;
            }
            boolean landed = active.sequence.tick(player); data.markDirty();
            if (landed) {
                // LANDED is a durable one-time announcement marker. A reconnect only resumes the tail/fade.
                if (saveQuietly(server)) {
                    server.getPlayerManager().broadcast(Text.literal("✦ ").formatted(Formatting.WHITE)
                            .append(Text.literal("El jugador ").formatted(Formatting.AQUA))
                            .append(Text.literal(pending.reviverName).formatted(Formatting.WHITE))
                            .append(Text.literal(" ha revivido a ").formatted(Formatting.AQUA))
                            .append(Text.literal(pending.targetName).formatted(Formatting.WHITE))
                            .append(Text.literal(".").formatted(Formatting.AQUA)), false);
                    bridge.completed(server, player, pending);
                }
            }
            if (pending.elapsedTicks % 20 == 0) bridge.sequence(server, snapshot(active));
            if (pending.elapsedTicks % 100 == 0) saveQuietly(server);
            if (pending.elapsedTicks >= ResurrectionSequenceState.DURATION_TICKS) {
                active.sequence.restore(player, true);
                // Persist the normal player flags before removing the pending record.
                server.getPlayerManager().saveAllPlayerData();
                data.completed(pending.targetId); saveQuietly(server);
                bridge.stop(server, pending.operationId, true); bridge.campfireState(active.sequence.world(), pending.campfire, false);
                active.loading.release(); iterator.remove();
            }
        }
    }
    private static void postpone(MinecraftServer server, ServerPlayerEntity player, String reason) {
        RETRY_AT.put(player.getUuid(), server.getTicks() + RETRY_TICKS);
        // Report the first failure immediately; repeated retries stay quiet for a minute.
        var previous = WAITING_REASON.get(player.getUuid());
        if (previous == null || !previous.message.equals(reason) || server.getTicks() - previous.tick >= 1200) {
            WAITING_REASON.put(player.getUuid(), new WaitingReason(reason, server.getTicks()));
            player.sendMessage(Text.literal(reason).formatted(Formatting.YELLOW), false);
        }
    }
    private static BlockPos findLanding(ServerWorld world, ServerPlayerEntity player, BlockPos center) {
        for (int radius = 4; radius <= 6; radius++) for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3})
            for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
                var feet = center.add(x, dy, z);
                if (LimboSafePosition.isSafe(world, player, feet)) return feet;
            }
        return null;
    }
    private static Snapshot snapshot(Active active) {
        var sequence = active.sequence; var pending = sequence.pending();
        return new Snapshot(pending.operationId, pending.targetId, pending.targetName, pending.dimension, pending.campfire,
                pending.elapsedTicks, sequence.world().getTime() - pending.elapsedTicks, sequence.landing(), sequence.highY());
    }
    public static List<Snapshot> activeRituals() { return ACTIVE.values().stream().map(ResurrectionManager::snapshot).toList(); }
    private static void cancel(MinecraftServer server, UUID target, ServerPlayerEntity player) {
        var loading = LOADING.remove(target); if (loading != null) loading.release();
        var active = ACTIVE.remove(target); if (active != null) interrupt(server, active, player);
    }
    private static void interrupt(MinecraftServer server, Active active, ServerPlayerEntity player) {
        var pending = active.sequence.pending();
        if (player != null) {
            active.sequence.restore(player, pending.status == PendingResurrection.Status.LANDED);
            var landing = findLanding(active.sequence.world(), player, pending.campfire);
            if (landing != null) player.teleport(active.sequence.world(), landing.getX() + .5, landing.getY(), landing.getZ() + .5, player.getYaw(), 0);
            else fallbackSpawn(player);
        }
        if (pending.status != PendingResurrection.Status.LANDED) pending.status = PendingResurrection.Status.PENDING;
        SoulData.get(server).markDirty(); saveQuietly(server);
        bridge.stop(server, pending.operationId, false); bridge.campfireState(active.sequence.world(), pending.campfire, false);
        active.loading.release(); RETRY_AT.put(pending.targetId, server.getTicks() + RETRY_TICKS);
    }
    private static void restoreInterrupted(ServerPlayerEntity player, PendingResurrection pending) {
        // A process crash can save the player suspended above the fire. Put them on validated ground
        // before removing flight protection, rather than letting chunk loading become a fatal fall.
        if (player.getY() > pending.campfire.getY() + 3 && player.getWorld().getRegistryKey().getValue().equals(pending.dimension)) {
            var destinationWorld = world(player.getServer(), pending.dimension);
            var safe = destinationWorld == null ? null : findLanding(destinationWorld, player, pending.campfire);
            if (safe != null) player.teleport(destinationWorld, safe.getX() + .5, safe.getY(), safe.getZ() + .5, player.getYaw(), 0);
            else fallbackSpawn(player);
        }
        player.setNoGravity(pending.originalNoGravity); player.setInvulnerable(pending.originalInvulnerable); player.setInvisible(pending.originalInvisible);
        player.changeGameMode(pending.status == PendingResurrection.Status.LANDED ? net.minecraft.world.GameMode.SURVIVAL
                : net.minecraft.world.GameMode.byId(pending.originalGameMode));
        player.setVelocity(Vec3d.ZERO); player.fallDistance = 0; player.sendAbilitiesUpdate();
    }
    private static void fallbackSpawn(ServerPlayerEntity player) {
        var overworld = player.getServer().getOverworld();
        var spawn = player.getWorldSpawnPos(overworld, overworld.getSpawnPos());
        player.teleport(overworld, spawn.getX() + .5, spawn.getY(), spawn.getZ() + .5, player.getYaw(), 0);
    }
    private static boolean saveQuietly(MinecraftServer server) {
        try { SoulData.get(server).flush(server); return true; }
        catch (IOException failure) { LoggerFactory.getLogger("hexautils/resurrection").error("Could not flush the resurrection ledger", failure); return false; }
    }
    private record Active(ResurrectionSequence sequence, Loading loading) { }
    private static final class Loading {
        final ServerWorld world; final PendingResurrection pending; final long started = System.nanoTime();
        final List<ChunkPos> chunks = new ArrayList<>(); final CompletableFuture<Void> future;
        Loading(ServerWorld world, PendingResurrection pending) {
            this.world = world; this.pending = pending; var futures = new ArrayList<CompletableFuture<?>>();
            for (int x = (pending.campfire.getX() - 8) >> 4; x <= (pending.campfire.getX() + 8) >> 4; x++)
                for (int z = (pending.campfire.getZ() - 8) >> 4; z <= (pending.campfire.getZ() + 8) >> 4; z++) {
                    var chunk = new ChunkPos(x, z); chunks.add(chunk); world.getChunkManager().addTicket(TICKET, chunk, 0, pending.operationId);
                    futures.add(((ServerChunkManagerInvoker)world.getChunkManager()).hexautils$requestChunkFuture(x, z, ChunkStatus.FULL, true));
                }
            future = CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));
        }
        void release() { for (var chunk : chunks) world.getChunkManager().removeTicket(TICKET, chunk, 0, pending.operationId); chunks.clear(); }
    }
}
