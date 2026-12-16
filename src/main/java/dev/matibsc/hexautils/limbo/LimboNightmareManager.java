package dev.matibsc.hexautils.limbo;

import dev.matibsc.hexautils.entity.SmallGrimReaperEntity;
import dev.matibsc.hexautils.registry.ModEntities;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/** Accepted bed entries are rolled once, then processed outside the sleep transition. */
public final class LimboNightmareManager {
    public static final int MIN_SPAWN_DISTANCE = 3;
    public static final int MAX_SPAWN_DISTANCE = 7;
    public static final int MAX_SPAWN_ATTEMPTS = 32;
    private static final int[] HEIGHT_OFFSETS = {0, -1, 1, -2, 2};
    private static final List<BlockPos> HORIZONTAL_OFFSETS = offsets();
    private static final Map<ServerPlayerEntity, Cycle> CYCLES = new WeakHashMap<>();

    private static final class Cycle {
        final ServerWorld world;
        final BlockPos bed;
        final boolean chosen;
        boolean processed;
        Cycle(ServerWorld world, BlockPos bed, boolean chosen) {
            this.world = world;
            this.bed = bed.toImmutable();
            this.chosen = chosen;
        }
    }

    private LimboNightmareManager() {}

    public static void initialize() {
        EntitySleepEvents.START_SLEEPING.register(LimboNightmareManager::onStartSleeping);
        EntitySleepEvents.STOP_SLEEPING.register((entity, position) -> {
            if (entity instanceof ServerPlayerEntity player) CYCLES.remove(player);
        });
        ServerTickEvents.END_SERVER_TICK.register(LimboNightmareManager::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> CYCLES.remove(handler.player));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> CYCLES.clear());
    }

    private static void onStartSleeping(LivingEntity entity, BlockPos bed) {
        if (!(entity instanceof ServerPlayerEntity player) || !player.isAlive() || player.isSpectator()
                || !player.isSleeping() || CYCLES.containsKey(player)
                || !player.getWorld().getBlockState(bed).isIn(BlockTags.BEDS)) return;
        var world = player.getServerWorld();
        CYCLES.put(player, new Cycle(world, bed, LimboNightmareConfig.get(player.getServer()).roll(world.random)));
    }

    public static void tick(MinecraftServer server) {
        // A successful spawn wakes the player and removes its cycle through STOP_SLEEPING.
        for (var entry : List.copyOf(CYCLES.entrySet())) {
            var player = entry.getKey();
            var cycle = entry.getValue();
            if (player.getServer() != server || cycle.processed) continue;
            cycle.processed = true;
            if (!cycle.chosen || !player.isAlive() || player.isSpectator() || !player.isSleeping()
                    || player.getWorld() != cycle.world || cycle.world.getDifficulty() == Difficulty.PEACEFUL
                    || !player.getSleepingPosition().filter(cycle.bed::equals).isPresent()) continue;
            var reaper = ModEntities.SMALL_GRIM_REAPER.create(cycle.world);
            if (reaper == null) continue;
            var destination = findNearbySpawn(cycle.world, player, reaper, cycle.bed);
            if (destination.isEmpty()) { reaper.discard(); continue; }
            var point = destination.get();
            reaper.refreshPositionAndAngles(point.x, point.y, point.z, cycle.world.random.nextFloat() * 360, 0);
            reaper.setPersistent();
            if (!cycle.world.spawnEntity(reaper)) { reaper.discard(); continue; }
            player.wakeUp(false, false);
            reaper.setTarget(player);
            reaper.getNavigation().startMovingTo(player, 1);
        }
    }

    /** Bounded local search, using the real entity body and requiring a reachable route to the bed. */
    public static Optional<Vec3d> findNearbySpawn(ServerWorld world, ServerPlayerEntity player,
                                                 SmallGrimReaperEntity reaper, BlockPos bed) {
        var candidates = new ArrayList<>(HORIZONTAL_OFFSETS);
        // Shuffle without replacement: cramped rooms do not waste every attempt on the same wall.
        for (int index = candidates.size() - 1; index > 0; index--) {
            int other = world.random.nextInt(index + 1);
            var swap = candidates.get(index);
            candidates.set(index, candidates.get(other));
            candidates.set(other, swap);
        }
        for (int attempt = 0; attempt < Math.min(MAX_SPAWN_ATTEMPTS, candidates.size()); attempt++) {
            var horizontal = candidates.get(attempt);
            for (int height : HEIGHT_OFFSETS) {
                var feet = bed.add(horizontal.getX(), height, horizontal.getZ());
                if (!world.isChunkLoaded(feet) || !LimboSafePosition.isSafe(world, reaper, feet)) continue;
                var point = Vec3d.ofBottomCenter(feet);
                reaper.setPosition(point);
                // New entities have not had a physics tick yet. The validated solid floor allows
                // ground navigation to evaluate its route immediately rather than reject every candidate.
                reaper.setOnGround(true);
                if (reaper.getBoundingBox().intersects(player.getBoundingBox().expand(1))) continue;
                var path = reaper.getNavigation().findPathTo(player, 1);
                if (path != null && path.reachesTarget()) return Optional.of(point);
            }
        }
        return Optional.empty();
    }

    private static List<BlockPos> offsets() {
        var offsets = new ArrayList<BlockPos>();
        for (int x = -MAX_SPAWN_DISTANCE; x <= MAX_SPAWN_DISTANCE; x++)
            for (int z = -MAX_SPAWN_DISTANCE; z <= MAX_SPAWN_DISTANCE; z++) {
                int distance = x * x + z * z;
                if (distance >= MIN_SPAWN_DISTANCE * MIN_SPAWN_DISTANCE
                        && distance <= MAX_SPAWN_DISTANCE * MAX_SPAWN_DISTANCE)
                    offsets.add(new BlockPos(x, 0, z));
            }
        return List.copyOf(offsets);
    }
}
