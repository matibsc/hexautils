package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.matibsc.hexautils.entity.SmallGrimReaperEntity;
import dev.matibsc.hexautils.limbo.LimboNightmareConfig;
import dev.matibsc.hexautils.limbo.LimboNightmareManager;
import dev.matibsc.hexautils.limbo.LimboSafePosition;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.enums.BedPart;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Actual sleep transitions, command dispatch, persistent saves and safe hostile spawning. */
public final class LimboNightmareGameTests implements FabricGameTest {
    private static final class Bedroom implements AutoCloseable {
        final TestContext ctx;
        final BlockPos bed;
        final LimboNightmareConfig config;
        final boolean enabled;
        final int probability;
        final long time;
        final Difficulty difficulty;
        final Map<BlockPos, BlockState> previous = new HashMap<>();
        final ServerPlayerEntity player;
        final EmbeddedChannel channel;

        Bedroom(TestContext ctx) {
            this.ctx = ctx;
            bed = ctx.getAbsolutePos(new BlockPos(3, 100, 3));
            config = LimboNightmareConfig.get(ctx.getWorld().getServer());
            enabled = config.enabled(); probability = config.probability();
            time = ctx.getWorld().getTimeOfDay(); difficulty = ctx.getWorld().getDifficulty();
            ctx.getWorld().getServer().setDifficulty(Difficulty.NORMAL, true);
            ctx.getWorld().setTimeOfDay(13000);
            ctx.getWorld().calculateAmbientDarkness();
            config.setEnabled(true); config.setProbability(100);
            for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
                put(bed.add(x, -1, z), Blocks.STONE.getDefaultState());
                for (int y = 0; y <= 4; y++) put(bed.add(x, y, z), Blocks.AIR.getDefaultState());
            }
            put(bed.south(), Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.NORTH).with(BedBlock.PART, BedPart.FOOT));
            put(bed, Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.NORTH).with(BedBlock.PART, BedPart.HEAD));
            var data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(),
                    "night" + UUID.randomUUID().toString().substring(0, 8)), false);
            player = new ServerPlayerEntity(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions());
            var connection = new ClientConnection(NetworkSide.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            player.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
            player.changeGameMode(GameMode.SURVIVAL);
            player.teleport(ctx.getWorld(), bed.getX() + 0.5, bed.getY(), bed.getZ() + 0.5, 0, 0);
        }

        void put(BlockPos pos, BlockState state) {
            previous.putIfAbsent(pos.toImmutable(), ctx.getWorld().getBlockState(pos));
            ctx.getWorld().setBlockState(pos, state, 3);
        }

        List<SmallGrimReaperEntity> reapers() {
            return ctx.getWorld().getEntitiesByClass(SmallGrimReaperEntity.class, new Box(bed).expand(12), entity -> !entity.isRemoved());
        }

        void sleep() {
            var result = player.trySleep(bed);
            ctx.assertTrue(result.right().isPresent() && player.isSleeping(), "The real vanilla bed entry must succeed; failure="
                    + result.left().map(Enum::name).orElse("none") + "; day=" + ctx.getWorld().isDay());
        }

        void tick() { LimboNightmareManager.tick(ctx.getWorld().getServer()); }

        @Override public void close() {
            if (player.isSleeping()) player.wakeUp(false, false);
            for (var entity : reapers()) entity.discard();
            player.getServer().getPlayerManager().remove(player);
            channel.finishAndReleaseAll();
            config.setEnabled(enabled); config.setProbability(probability);
            ctx.getWorld().setTimeOfDay(time);
            ctx.getWorld().calculateAmbientDarkness();
            ctx.getWorld().getServer().setDifficulty(difficulty, true);
            for (var entry : previous.entrySet()) ctx.getWorld().setBlockState(entry.getKey(), entry.getValue(), 3);
        }
    }

    private static int execute(ServerCommandSource source, String command) {
        try { return source.getServer().getCommandManager().getDispatcher().execute(command, source); }
        catch (CommandSyntaxException expected) { return 0; }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-nightmare")
    public void defaultProbabilityAndBothBoundariesUseExactlyOneUniformRoll(TestContext ctx) {
        var config = new LimboNightmareConfig();
        ctx.assertTrue(config.enabled() && config.probability() == 10, "A new world enables nightmares at exactly ten percent");
        config.setProbability(1);
        var random = Random.create(739214); var reference = Random.create(739214);
        int wins = 0;
        for (int i = 0; i < 10000; i++) {
            boolean expected = reference.nextInt(100) == 0;
            boolean actual = config.roll(random);
            ctx.assertTrue(actual == expected, "One percent must select precisely one outcome out of 100, with one draw");
            if (actual) wins++;
        }
        ctx.assertTrue(wins > 0 && wins < 200, "The seeded one-percent series must contain both successes and failures");
        config.setProbability(100);
        for (int i = 0; i < 100; i++) ctx.assertTrue(config.roll(random), "One hundred percent must always choose the nightmare");
        config.setEnabled(false);
        for (int i = 0; i < 100; i++) ctx.assertTrue(!config.roll(random), "Disabled nightmares must never win");
        for (int invalid : List.of(0, -1, 101, Integer.MAX_VALUE)) {
            boolean rejected = false;
            try { config.setProbability(invalid); } catch (IllegalArgumentException expected) { rejected = true; }
            ctx.assertTrue(rejected && config.probability() == 100, "The server state must reject out-of-range probability without mutation");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-nightmare")
    public void savedConfigurationRoundTripsAndMalformedProbabilityIsClamped(TestContext ctx) {
        var lookup = ctx.getWorld().getRegistryManager();
        var state = new LimboNightmareConfig(); state.setEnabled(false); state.setProbability(25);
        var copy = LimboNightmareConfig.readNbt(state.writeNbt(new NbtCompound(), lookup), lookup);
        ctx.assertTrue(!copy.enabled() && copy.probability() == 25, "Enabled state and probability must survive saved NBT reload");
        var empty = LimboNightmareConfig.readNbt(new NbtCompound(), lookup);
        ctx.assertTrue(empty.enabled() && empty.probability() == 10, "Missing legacy fields must keep safe defaults");
        var nbt = new NbtCompound(); nbt.putInt("pesadillaLimboProbability", -12);
        ctx.assertTrue(LimboNightmareConfig.readNbt(nbt, lookup).probability() == 1, "Malformed saved low values are clamped server-side");
        nbt.putInt("pesadillaLimboProbability", 800);
        ctx.assertTrue(LimboNightmareConfig.readNbt(nbt, lookup).probability() == 100, "Malformed saved high values are clamped server-side");
        var worldState = LimboNightmareConfig.get(ctx.getWorld().getServer());
        boolean enabled = worldState.enabled(); int probability = worldState.probability();
        try {
            worldState.setEnabled(false); worldState.setProbability(37);
            var manager = ctx.getWorld().getServer().getOverworld().getPersistentStateManager();
            manager.save();
            var file = ctx.getWorld().getServer().getSavePath(WorldSavePath.ROOT)
                    .resolve("data/" + LimboNightmareConfig.SAVE_ID + ".dat");
            var stored = NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes());
            var loaded = LimboNightmareConfig.readNbt(stored.getCompound("data"), lookup);
            ctx.assertTrue(!loaded.enabled() && loaded.probability() == 37, "The real compressed world save must preserve this server configuration");
        } catch (java.io.IOException error) {
            throw new AssertionError("The persistent state file could not be reloaded", error);
        } finally { worldState.setEnabled(enabled); worldState.setProbability(probability); }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-nightmare")
    public void commandsRequireOperatorsAndValidateProbabilityBeforeMutation(TestContext ctx) {
        var source = ctx.getWorld().getServer().getCommandSource();
        var config = LimboNightmareConfig.get(ctx.getWorld().getServer());
        boolean enabled = config.enabled(); int probability = config.probability();
        try {
            for (int denied : List.of(0, 1)) ctx.assertTrue(execute(source.withLevel(denied),
                    "hexautils cambios pesadilla_limbo set disable") == 0, "Only operator level two or greater may modify world changes");
            ctx.assertTrue(execute(source.withLevel(2), "hexautils cambios pesadilla_limbo set disable") == 1 && !config.enabled(), "Disable must mutate the server-owned state");
            ctx.assertTrue(execute(source.withLevel(2), "hexautils cambios pesadilla_limbo set enable") == 1 && config.enabled(), "Enable must mutate the server-owned state");
            for (int value : List.of(1, 100)) ctx.assertTrue(execute(source.withLevel(2),
                    "hexautils cambios pesadilla_limbo modify probability " + value) == 1 && config.probability() == value, "Both valid probability boundaries must dispatch");
            for (String value : List.of("0", "101", "-1", "NaN", "1.5")) ctx.assertTrue(execute(source.withLevel(2),
                    "hexautils cambios pesadilla_limbo modify probability " + value) == 0 && config.probability() == 100, "Invalid probability must be rejected without changing the configuration");
        } finally { config.setEnabled(enabled); config.setProbability(probability); }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-nightmare")
    public void successfulBedEntrySpawnsOnceWakesPlayerAndNeverTeleportsDirectly(TestContext ctx) {
        try (var room = new Bedroom(ctx)) {
            room.sleep();
            for (int i = 0; i < 10; i++) EntitySleepEvents.START_SLEEPING.invoker().onStartSleeping(room.player, room.bed);
            ctx.assertTrue(room.reapers().isEmpty(), "The spawn must wait until the sleep transition has completed");
            room.tick();
            var entities = room.reapers();
            ctx.assertTrue(entities.size() == 1, "Repeated callbacks in one accepted sleep cycle must create exactly one nightmare");
            var reaper = entities.getFirst();
            double x = reaper.getX() - room.bed.getX() - 0.5, z = reaper.getZ() - room.bed.getZ() - 0.5;
            ctx.assertTrue(x * x + z * z >= 9 && x * x + z * z <= 49, "Nightmare spawn must remain between three and seven horizontal blocks from the bed");
            ctx.assertTrue(!room.player.isSleeping() && room.player.getWorld() == ctx.getWorld(), "Successful spawn must wake the sleeper without teleporting it");
            ctx.assertTrue(reaper.getTarget() == room.player && LimboSafePosition.isSafe(ctx.getWorld(), reaper, reaper.getBlockPos()), "The spawned hostile must stand safely and target the awakened player");
            for (int i = 0; i < 10; i++) { room.tick(); EntitySleepEvents.START_SLEEPING.invoker().onStartSleeping(room.player, room.bed); }
            ctx.assertTrue(room.reapers().size() == 1, "After waking, stale callbacks and later server ticks must not duplicate the entity");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-nightmare")
    public void failedBedAttemptAndLeavingBeforeDeferredSpawnDoNotProduceNightmares(TestContext ctx) {
        try (var room = new Bedroom(ctx)) {
            ctx.getWorld().setTimeOfDay(1000);
            ctx.getWorld().calculateAmbientDarkness();
            ctx.assertTrue(room.player.trySleep(room.bed).left().isPresent() && !room.player.isSleeping(), "Daytime vanilla sleep must fail");
            room.tick();
            ctx.assertTrue(room.reapers().isEmpty(), "An unsuccessful bed attempt must not create a nightmare");
            ctx.getWorld().setTimeOfDay(13000); ctx.getWorld().calculateAmbientDarkness();
            room.sleep(); room.player.wakeUp(false, false); room.tick();
            ctx.assertTrue(room.reapers().isEmpty(), "A player who left before deferred processing must not spawn a stale nightmare");
            room.sleep(); room.tick();
            ctx.assertTrue(room.reapers().size() == 1, "A fresh accepted sleep after leaving must be eligible again");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-nightmare")
    public void disabledSleepDoesNotRerollWhenConfigurationChangesMidCycle(TestContext ctx) {
        try (var room = new Bedroom(ctx)) {
            room.config.setEnabled(false); room.sleep(); room.tick();
            room.config.setEnabled(true);
            for (int i = 0; i < 10; i++) { EntitySleepEvents.START_SLEEPING.invoker().onStartSleeping(room.player, room.bed); room.tick(); }
            ctx.assertTrue(room.reapers().isEmpty() && room.player.isSleeping(), "Enabling during an existing sleep must not add another roll");
            room.player.wakeUp(false, false); room.sleep(); room.tick();
            ctx.assertTrue(room.reapers().size() == 1, "After wake-up the next cycle must use the newly enabled configuration");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-nightmare")
    public void unsafeCandidatesFailWithoutWakingOrMovingPlayer(TestContext ctx) {
        try (var room = new Bedroom(ctx)) {
            for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++)
                if (x * x + z * z >= 9) room.put(room.bed.add(x, -1, z), Blocks.MAGMA_BLOCK.getDefaultState());
            room.sleep(); var before = room.player.getPos(); room.tick();
            ctx.assertTrue(room.reapers().isEmpty() && room.player.isSleeping() && room.player.getPos().equals(before), "With no safe ground, the chosen event must leave the sleeper alone");
            for (int i = 0; i < 20; i++) room.tick();
            ctx.assertTrue(room.reapers().isEmpty(), "A failed placement must not retry or perform another probability roll each tick");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-nightmare")
    public void safeGroundOutsideASealedBedroomMustNotSpawnAnUnreachableNightmare(TestContext ctx) {
        try (var room = new Bedroom(ctx)) {
            for (int x = -2; x <= 2; x++) for (int z = -3; z <= 3; z++) {
                if (Math.abs(x) == 2 || Math.abs(z) == 3)
                    for (int y = 0; y <= 3; y++) room.put(room.bed.add(x, y, z), Blocks.STONE.getDefaultState());
                room.put(room.bed.add(x, 3, z), Blocks.STONE.getDefaultState());
            }
            room.sleep(); room.tick();
            ctx.assertTrue(room.reapers().isEmpty() && room.player.isSleeping(),
                    "Collision-free ground outside a sealed room is insufficient when the hostile cannot navigate to the sleeper");
        }
        ctx.complete();
    }
}
