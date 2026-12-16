package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.matibsc.hexautils.limbo.*;
import dev.matibsc.hexautils.world.limbo.LimboWorldgen;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.*;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.GameMode;
import java.util.*;

public final class LimboArrivalGameTests implements FabricGameTest {
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-rtp-state")
    public void emptySingleAndManyPointsUseOneEqualProbabilityChoice(TestContext ctx) {
        var manager = new LimboRtpManager(); var random = Random.create(71356);
        ctx.assertTrue(manager.choose(random) == null, "An empty registry must request safe random terrain");
        var one = new LimboRtpPoint("Entrada", new BlockPos(12, 70, -3));
        ctx.assertTrue(manager.create(one), "The first named destination must be accepted");
        ctx.assertTrue(!manager.create(new LimboRtpPoint("ENTRADA", BlockPos.ORIGIN)), "Names cannot duplicate through letter case");
        for (int i = 0; i < 100; i++) ctx.assertEquals(one, manager.choose(random), "A single point is always selected");
        for (int i = 1; i < 20; i++) manager.create(new LimboRtpPoint("point_" + i, new BlockPos(i, 80, -i)));
        var choices = manager.list(); var actual = Random.create(572345); var reference = Random.create(572345);
        var seen = new HashSet<LimboRtpPoint>();
        for (int i = 0; i < 2000; i++) {
            var selected = manager.choose(actual);
            ctx.assertEquals(choices.get(reference.nextInt(20)), selected,
                    "Selection must match exactly one uniform draw across all twenty entries"); seen.add(selected);
        }
        ctx.assertEquals(20, seen.size(), "Every configured point must be reachable by the same selection rule");
        ctx.assertTrue(manager.remove("entrada") && manager.find("Entrada") == null, "Remove must use the same unique-name semantics");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-rtp-state")
    public void rtpSaveFileRetainsNamesCoordinatesAndRemoval(TestContext ctx) {
        var server = ctx.getWorld().getServer(); var manager = LimboRtpManager.get(server);
        var original = manager.list(); clear(manager);
        try {
            var point = new LimboRtpPoint("save_probe", new BlockPos(-123, 81, 456)); manager.create(point);
            server.getOverworld().getPersistentStateManager().save();
            var path = server.getSavePath(WorldSavePath.ROOT).resolve("data/" + LimboRtpManager.SAVE_ID + ".dat");
            var loaded = LimboRtpManager.readNbt(NbtIo.readCompressed(path, NbtSizeTracker.ofUnlimitedBytes()).getCompound("data"), server.getRegistryManager());
            ctx.assertEquals(List.of(point), loaded.list(), "The actual world save must preserve name and exact XYZ");
            manager.remove(point.name()); server.getOverworld().getPersistentStateManager().save();
            loaded = LimboRtpManager.readNbt(NbtIo.readCompressed(path, NbtSizeTracker.ofUnlimitedBytes()).getCompound("data"), server.getRegistryManager());
            ctx.assertTrue(loaded.list().isEmpty(), "Deletion must persist to the actual compressed world save");
        } catch (java.io.IOException error) { throw new AssertionError(error); }
        finally { clear(manager); original.forEach(manager::create); }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-rtp-state")
    public void commandsValidatePermissionsNamesCoordinatesAndDuplicates(TestContext ctx) {
        var server = ctx.getWorld().getServer(); var source = server.getCommandSource(); var manager = LimboRtpManager.get(server);
        var original = manager.list(); clear(manager);
        try {
            for (int level : List.of(0, 1)) ctx.assertEquals(0, execute(source.withLevel(level), "hexautils limbo rtp create probe 0 80 0"), "RTP mutation requires OP level two");
            ctx.assertEquals(1, execute(source.withLevel(2), "hexautils limbo rtp create probe -20 75 30"), "Valid create must dispatch");
            ctx.assertEquals(new BlockPos(-20, 75, 30), manager.find("probe").position(), "Command coordinate values must remain exact");
            ctx.assertEquals(0, execute(source, "hexautils limbo rtp create PROBE 5 70 6"), "Case-insensitive duplicate command must fail");
            for (String tail : List.of("bad! 0 80 0", "outside 30000000 80 0", "low 0 0 0", "high 0 255 0", "nan 0 NaN 0"))
                ctx.assertEquals(0, execute(source, "hexautils limbo rtp create " + tail), "Invalid values cannot mutate the registry: " + tail);
            ctx.assertEquals(1, execute(source, "hexautils limbo rtp list"), "List must return the actual point count");
            ctx.assertEquals(1, execute(source, "hexautils limbo rtp remove probe"), "Remove must dispatch");
            ctx.assertEquals(0, execute(source, "hexautils limbo rtp remove probe"), "Missing entries must fail clearly");
            ctx.assertTrue(manager.list().isEmpty(), "Create, invalid commands and remove must leave no phantom points");
        } finally { clear(manager); original.forEach(manager::create); }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-rtp-state")
    public void landingSafetyRejectsFluidsHazardsHeadCollisionAndMissingGround(TestContext ctx) {
        var feet = ctx.getAbsolutePos(new BlockPos(3, 100, 3)); var world = ctx.getWorld();
        for (var pos : BlockPos.iterate(feet.add(-2, -1, -2), feet.add(2, 4, 2)))
            world.setBlockState(pos, pos.getY() == feet.getY() - 1 ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState(), 3);
        ctx.assertTrue(LimboSafePosition.isSafe(world, feet, .6f, 1.8f), "Solid ground and standing room are safe");
        for (var hazard : List.of(Blocks.WATER, Blocks.LAVA, Blocks.FIRE, Blocks.POWDER_SNOW, Blocks.WITHER_ROSE)) {
            world.setBlockState(feet.east(), hazard.getDefaultState(), 3);
            ctx.assertTrue(!LimboSafePosition.isSafe(world, feet, .6f, 1.8f), "Adjacent hazards are rejected: " + hazard);
            world.setBlockState(feet.east(), Blocks.AIR.getDefaultState(), 3);
        }
        world.setBlockState(feet.up(), Blocks.STONE.getDefaultState(), 3);
        ctx.assertTrue(!LimboSafePosition.isSafe(world, feet, .6f, 1.8f), "A standing player may not intersect the ceiling");
        world.setBlockState(feet.up(), Blocks.AIR.getDefaultState(), 3);
        world.setBlockState(feet.down(), Blocks.AIR.getDefaultState(), 3);
        ctx.assertTrue(!LimboSafePosition.isSafe(world, feet, .6f, 1.8f), "An unsupported arrival may not fall into a pit");
        world.setBlockState(feet.down(), Blocks.MAGMA_BLOCK.getDefaultState(), 3);
        ctx.assertTrue(!LimboSafePosition.isSafe(world, feet, .6f, 1.8f), "A full solid collision shape still must not be dangerous");
        ctx.complete();
    }

    private static final class Player extends ServerPlayerEntity {
        int announcements;
        String feedback = "";
        Player(TestContext ctx, ConnectedClientData data) { super(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions()); }
        @Override public void sendMessage(Text message, boolean overlay) {
            feedback = message.getString(); super.sendMessage(message, overlay);
        }
        @Override public void sendMessageToClient(Text message, boolean overlay) {
            if (message.getString().contains("ha sido enviado al Limbo")) {
                if (overlay) throw new AssertionError("Arrival announcements must be chat, not HUD");
                announcements++;
            }
            super.sendMessageToClient(message, overlay);
        }
    }
    private static final class Connected implements AutoCloseable {
        final Player player; final EmbeddedChannel channel;
        Connected(TestContext ctx) {
            var data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "arrival" + UUID.randomUUID().toString().substring(0, 7)), false);
            player = new Player(ctx, data); var connection = new ClientConnection(NetworkSide.SERVERBOUND);
            channel = new EmbeddedChannel(connection); player.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
            player.changeGameMode(GameMode.CREATIVE);
        }
        @Override public void close() {
            ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(player.networkHandler, player.getServer());
            player.getServer().getPlayerManager().remove(player); channel.finishAndReleaseAll();
        }
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-real-arrivals", tickLimit = 12000)
    public void fixedThenRandomArrivalMovesRealPlayerOnceAndBroadcastsToEveryone(TestContext ctx) {
        var server = ctx.getWorld().getServer(); var manager = LimboRtpManager.get(server); var original = manager.list(); clear(manager);
        var actor = new Connected(ctx); var observer = new Connected(ctx); var player = actor.player;
        var limbo = server.getWorld(LimboWorldgen.WORLD_KEY); var destination = new BlockPos(10000, 150, 10000);
        var changed = new HashMap<BlockPos, net.minecraft.block.BlockState>();
        for (var pos : BlockPos.iterate(destination.add(-2, -1, -2), destination.add(2, 3, 2))) {
            changed.put(pos.toImmutable(), limbo.getBlockState(pos));
            limbo.setBlockState(pos, pos.getY() == 149 ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState(), 3);
        }
        manager.create(new LimboRtpPoint("test_arrival", destination));
        final int[] phase = {0}; final long[] firstArrival = {0}; final boolean[] closed = {false};
        Runnable close = () -> {
            if (closed[0]) return; closed[0] = true; actor.close(); observer.close();
            clear(manager); original.forEach(manager::create);
            changed.forEach((pos, state) -> limbo.setBlockState(pos, state, 3));
        };
        ctx.assertTrue(LimboTeleportManager.send(player), "The server must accept a first arrival request");
        ctx.assertTrue(!LimboTeleportManager.send(player), "Concurrent hits must not enqueue a second arrival for the same player");
        ctx.runAtEveryTick(() -> {
            if (closed[0]) return;
            try {
                if (phase[0] == 0 && player.getServerWorld() == limbo) {
                    ctx.assertEquals(new Vec3d(10000.5, 150, 10000.5), player.getPos(), "A sole configured RTP must be the exact selected landing");
                    ctx.assertTrue(actor.player.announcements == 1 && observer.player.announcements == 1, "One successful arrival must broadcast once to both affected and observing players");
                    player.teleport(ctx.getWorld(), 0, 160, 0, 0, 0);
                    ctx.assertTrue(!LimboTeleportManager.send(player), "A recent arrival may not be repeated immediately after leaving Limbo");
                    firstArrival[0] = ctx.getTick(); phase[0] = 1;
                } else if (phase[0] == 1 && ctx.getTick() - firstArrival[0] > LimboTeleportManager.ARRIVAL_COOLDOWN_TICKS) {
                    clear(manager); ctx.assertTrue(LimboTeleportManager.send(player), "No points must switch the next arrival to safe random terrain"); phase[0] = 2;
                } else if (phase[0] == 2 && player.getServerWorld() == limbo) {
                    ctx.assertTrue(player.getY() >= 63 && player.getY() <= 110, "Random arrival must use interior terrain, never the dimension's closed roof");
                    ctx.assertTrue(LimboSafePosition.isSafe(limbo, player, player.getBlockPos()), "The actual generated random destination must have dry, safe ground and standing room");
                    ctx.assertTrue(actor.player.announcements == 2 && observer.player.announcements == 2, "Each distinct arrival must add exactly one global chat announcement");
                    ctx.assertTrue(!LimboTeleportManager.isPending(player.getUuid()), "Completed chunk loads must release their queued request");
                    close.run(); ctx.complete();
                }
                if (ctx.getTick() >= 11950) { close.run(); ctx.throwGameTestException("Real asynchronous Limbo arrivals did not complete: phase=" + phase[0] + ", pending=" + LimboTeleportManager.isPending(player.getUuid()) + ", feedback=" + player.feedback); }
            } catch (Throwable error) { close.run(); throw error; }
        });
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-arrival-rejections", tickLimit = 600)
    public void unsafeFixedRtpDoesNotMovePlayerOrRerollToAnotherDestination(TestContext ctx) {
        var manager = LimboRtpManager.get(ctx.getWorld().getServer()); var original = manager.list(); clear(manager);
        var actor = new Connected(ctx); var player = actor.player;
        // The sealed floor at Y=1 has no standing room: a configured point must fail, not reroll.
        manager.create(new LimboRtpPoint("unsafe", new BlockPos(10001, 1, 10001)));
        ctx.assertTrue(LimboTeleportManager.send(player), "A configured point is validated after its terrain has loaded");
        final boolean[] closed = {false};
        Runnable close = () -> { if (closed[0]) return; closed[0] = true; actor.close(); clear(manager); original.forEach(manager::create); };
        ctx.runAtEveryTick(() -> {
            if (closed[0]) return;
            try {
                if (!LimboTeleportManager.isPending(player.getUuid())) {
                    ctx.assertTrue(player.getServerWorld() == ctx.getWorld(), "An unsafe sole RTP may not redirect or move the player");
                    ctx.assertTrue(player.announcements == 0 && player.feedback.contains("no tiene suelo y espacio seguros"), "Rejected arrivals require Spanish feedback and no global success announcement");
                    close.run(); ctx.complete();
                }
                if (ctx.getTick() >= 550) { close.run(); ctx.throwGameTestException("Invalid RTP validation did not finish"); }
            } catch (Throwable error) { close.run(); throw error; }
        });
    }
    private static void clear(LimboRtpManager manager) { manager.list().forEach(point -> manager.remove(point.name())); }
    private static int execute(net.minecraft.server.command.ServerCommandSource source, String command) {
        try { return source.getServer().getCommandManager().getDispatcher().execute(command, source); }
        catch (CommandSyntaxException expected) { return 0; }
    }
}
