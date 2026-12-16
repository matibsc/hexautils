package dev.matibsc.hexautils.limbo;

import dev.matibsc.hexautils.network.LimboEntryNetwork;
import dev.matibsc.hexautils.mixin.ServerChunkManagerInvoker;
import dev.matibsc.hexautils.world.limbo.LimboWorldgen;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.OptionalChunk;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import org.slf4j.LoggerFactory;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import static dev.matibsc.hexautils.world.limbo.LimboWorldgenParameters.*;

/** One server-owned arrival per hit. Terrain previews avoid generating rejected ocean chunks. */
public final class LimboTeleportManager {
    public static final int RANDOM_RADIUS = 2048;
    public static final int MAX_RANDOM_ATTEMPTS = 128;
    public static final int ARRIVAL_COOLDOWN_TICKS = 100;
    private static final int SEARCHES_PER_TICK = 8, MAX_ACTIVE_LOADS = 4;
    private static final long TIMEOUT_NANOS = 20_000_000_000L;
    private static final ChunkTicketType<Integer> TICKET = ChunkTicketType.create("hexautils_limbo_arrival", Integer::compare);
    private static final Map<UUID, Pending> PENDING = new LinkedHashMap<>();
    private static final Map<UUID, Integer> LAST_ARRIVAL = new HashMap<>();
    private static int nextTicket;

    private LimboTeleportManager() { }
    public static void initialize() {
        ServerTickEvents.END_SERVER_TICK.register(LimboTeleportManager::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> cancel(handler.player.getUuid()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            PENDING.values().forEach(Pending::release); PENDING.clear(); LAST_ARRIVAL.clear(); nextTicket = 0;
        });
    }
    public static boolean send(ServerPlayerEntity player) {
        if (!player.isAlive() || player.isSpectator() || player.getWorld().getRegistryKey().equals(LimboWorldgen.WORLD_KEY)) return false;
        var server = player.getServer();
        var world = server.getWorld(LimboWorldgen.WORLD_KEY);
        if (world == null || PENDING.containsKey(player.getUuid())) return false;
        var previous = LAST_ARRIVAL.get(player.getUuid());
        if (previous != null && server.getTicks() - previous < ARRIVAL_COOLDOWN_TICKS) return false;
        var point = LimboRtpManager.get(server).choose(world.random);
        PENDING.put(player.getUuid(), new Pending(player, world, point, server.getTicks()));
        return true;
    }
    public static boolean isPending(UUID player) { return PENDING.containsKey(player); }

    private static void cancel(UUID id) {
        var pending = PENDING.remove(id);
        if (pending != null) pending.release();
        LAST_ARRIVAL.remove(id);
    }
    private static void tick(MinecraftServer server) {
        for (var iterator = PENDING.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            var pending = entry.getValue();
            var player = server.getPlayerManager().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || player.isSpectator()
                    || !player.getWorld().getRegistryKey().equals(pending.origin)) {
                pending.release(); iterator.remove(); continue;
            }
            if (System.nanoTime() - pending.startedAt > TIMEOUT_NANOS) {
                fail(player, pending, "La búsqueda del destino del Limbo excedió el tiempo disponible.");
                pending.release(); iterator.remove(); continue;
            }
            if (pending.future == null) {
                long loads = PENDING.values().stream().filter(job -> job.future != null).count();
                if (loads >= MAX_ACTIVE_LOADS) continue;
                if (pending.destination == null) pending.destination = findRandomCandidate(pending);
                if (pending.destination == null) {
                    if (pending.attempts >= MAX_RANDOM_ATTEMPTS) {
                        fail(player, pending, "No se encontró un destino seguro en el Limbo."); iterator.remove();
                    }
                    continue;
                }
                if (!pending.world.getWorldBorder().contains(pending.destination)) {
                    fail(player, pending, "El punto de aparición está fuera del límite del Limbo."); iterator.remove(); continue;
                }
                var manager = pending.world.getChunkManager();
                var futures = new ArrayList<CompletableFuture<OptionalChunk<Chunk>>>();
                // Load the complete safety halo before any block/collision reads at chunk edges.
                for (int x = (pending.destination.getX() - 1) >> 4; x <= (pending.destination.getX() + 1) >> 4; x++)
                    for (int z = (pending.destination.getZ() - 1) >> 4; z <= (pending.destination.getZ() + 1) >> 4; z++) {
                        var chunk = new ChunkPos(x, z); pending.chunks.add(chunk);
                        manager.addTicket(TICKET, chunk, 0, pending.ticket);
                        futures.add(((ServerChunkManagerInvoker) manager).hexautils$requestChunkFuture(x, z, ChunkStatus.FULL, true));
                    }
                pending.future = CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                        .thenApply(unused -> futures.stream().map(CompletableFuture::join).toList());
            }
            if (!pending.future.isDone()) continue;
            if (pending.future.isCompletedExceptionally()) {
                fail(player, pending, "No se pudo cargar el destino del Limbo.");
                pending.release(); iterator.remove(); continue;
            }
            var result = pending.future.getNow(null);
            boolean loaded = result != null && result.stream().allMatch(chunk -> OptionalChunk.orElse(chunk, null) != null);
            if (loaded && LimboSafePosition.isSafe(pending.world, player, pending.destination)) {
                var target = pending.destination;
                boolean moved = player.teleport(pending.world, target.getX() + 0.5, target.getY(), target.getZ() + 0.5,
                        Set.of(), player.getYaw(), player.getPitch());
                if (moved) {
                    player.setVelocity(Vec3d.ZERO); player.fallDistance = 0;
                    LAST_ARRIVAL.put(player.getUuid(), server.getTicks());
                    LimboEntryNetwork.send(player);
                    server.getPlayerManager().broadcast(Text.literal("⌛ ").formatted(Formatting.GRAY)
                            .append(Text.literal(player.getGameProfile().getName()).formatted(Formatting.LIGHT_PURPLE))
                            .append(Text.literal(" ha sido enviado al Limbo.").formatted(Formatting.DARK_PURPLE)), false);
                } else fail(player, pending, "No se pudo completar la entrada al Limbo.");
                pending.release(); iterator.remove();
            } else {
                pending.release(); pending.future = null; pending.destination = null;
                if (pending.point != null || !loaded) {
                    fail(player, pending, loaded ? "El punto de aparición del Limbo no tiene suelo y espacio seguros."
                            : "No se pudo cargar el destino del Limbo."); iterator.remove();
                }
            }
        }
        LAST_ARRIVAL.entrySet().removeIf(entry -> server.getTicks() - entry.getValue() >= ARRIVAL_COOLDOWN_TICKS);
    }

    private static BlockPos findRandomCandidate(Pending pending) {
        var world = pending.world;
        var generator = world.getChunkManager().getChunkGenerator();
        var noise = world.getChunkManager().getNoiseConfig();
        int centerX = (int)Math.floor(world.getWorldBorder().getCenterX());
        int centerZ = (int)Math.floor(world.getWorldBorder().getCenterZ());
        int radius = (int)Math.min(RANDOM_RADIUS, Math.max(0, world.getWorldBorder().getSize() / 2 - 3));
        for (int i = 0; i < SEARCHES_PER_TICK && pending.attempts < MAX_RANDOM_ATTEMPTS; i++) {
            pending.attempts++;
            int x = centerX + world.random.nextInt(radius * 2 + 1) - radius;
            int z = centerZ + world.random.nextInt(radius * 2 + 1) - radius;
            var sample = generator.getColumnSample(x, z, world, noise);
            // Surface heightmaps point at the sealed roof, so search only the interior terrain.
            for (int y = SEA_LEVEL + (int)Math.ceil(MOUNTAIN_MAX_HEIGHT) + 2; y >= SEA_LEVEL; y--) {
                if (sample.getState(y - 1).isSolid() && sample.getState(y).isAir() && sample.getState(y + 1).isAir())
                    return new BlockPos(x, y, z);
            }
        }
        return null;
    }
    private static void fail(ServerPlayerEntity player, Pending pending, String reason) {
        player.sendMessage(Text.literal(reason).formatted(Formatting.LIGHT_PURPLE), false);
        LoggerFactory.getLogger("hexautils/limbo").warn("Limbo arrival rejected for {} at {}: {}",
                player.getUuid(), pending.point == null ? pending.destination : pending.point.name(), reason);
    }
    private static final class Pending {
        final ServerWorld world;
        final RegistryKey<World> origin;
        final LimboRtpPoint point;
        final int ticket;
        final long startedAt = System.nanoTime();
        int attempts;
        BlockPos destination;
        final List<ChunkPos> chunks = new ArrayList<>();
        CompletableFuture<List<OptionalChunk<Chunk>>> future;
        Pending(ServerPlayerEntity player, ServerWorld world, LimboRtpPoint point, int started) {
            this.world = world; this.origin = player.getWorld().getRegistryKey(); this.point = point;
            ticket = nextTicket++;
            destination = point == null ? null : point.position();
        }
        void release() {
            for (var chunk : chunks) world.getChunkManager().removeTicket(TICKET, chunk, 0, ticket);
            chunks.clear();
        }
    }
}
