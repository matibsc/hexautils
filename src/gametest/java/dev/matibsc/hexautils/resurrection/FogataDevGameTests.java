package dev.matibsc.hexautils.resurrection;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.server.BannedPlayerEntry;
import net.minecraft.server.BannedPlayerList;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

public final class FogataDevGameTests implements FabricGameTest {
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "fogata-dev-mode")
    public void developerCommandIsDeniedOnDedicatedAndPublishedLan(TestContext ctx) {
        ctx.assertTrue(FogataDevCommands.allowedMode(true, false), "An unpublished singleplayer world may use the test tool");
        for (var flags : List.of(new boolean[]{false, false}, new boolean[]{false, true}, new boolean[]{true, true}))
            ctx.assertTrue(!FogataDevCommands.allowedMode(flags[0], flags[1]), "Dedicated and published LAN worlds cannot use the developer tool");
        var server = ctx.getWorld().getServer();
        var root = server.getCommandManager().getDispatcher().getRoot();
        ctx.assertTrue(root.getChild("hexautils").getChild("dev").getChild("fogata") != null,
                "The canonical developer command remains registered");
        var externalRoot = root.getChild("hexasafio");
        ctx.assertTrue(externalRoot == null || externalRoot.getChild("dev") == null,
                "The duplicate hexasafio dev command must not be registered");
        ctx.assertTrue(!FogataDevCommands.allowed(server), "The actual dedicated GameTest server must fail the local-mode guard");
        int executed;
        try { executed = server.getCommandManager().getDispatcher().execute("hexautils dev fogata", server.getCommandSource()); }
        catch (CommandSyntaxException expected) { executed = 0; }
        ctx.assertEquals(0, executed, "Even a dedicated console with OP4 cannot generate fake banned players");
        boolean denied = false;
        try { FogataDevPlayers.reset(server); } catch (IllegalStateException expected) { denied = true; }
        catch (java.io.IOException unexpected) { throw new AssertionError(unexpected); }
        ctx.assertTrue(denied, "The execution path checks local mode independently of the command tree"); ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "fogata-dev-mode")
    public void exactlyTwentySyntheticUuidsCannotCollideWithOrdinaryOfflineAccounts(TestContext ctx) {
        var profiles = FogataDevPlayers.profiles(); var seen = new HashSet<UUID>();
        ctx.assertEquals(20, profiles.size(), "There are exactly twenty test identities");
        for (int i = 0; i < 20; i++) {
            var profile = profiles.get(i); String name = String.format(Locale.ROOT, "TestSoul%02d", i + 1);
            ctx.assertEquals(name, profile.getName(), "Each fake row has a recognizable sequential name");
            ctx.assertEquals(UUID.nameUUIDFromBytes(("OfflineHexaDev:" + name).getBytes(StandardCharsets.UTF_8)), profile.getId(), "Development UUIDs remain deterministic across restarts");
            ctx.assertTrue(!profile.getId().equals(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8))), "An actual offline account with the same display name must have another UUID");
            ctx.assertTrue(seen.add(profile.getId()) && FogataDevPlayers.owns(profile.getId()), "Every reserved identity is unique and recognized");
        }
        ctx.assertTrue(!FogataDevPlayers.owns(UUID.randomUUID()), "No unrelated player may be selected for synthetic cleanup"); ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "fogata-dev-bans")
    public void twentyFixtureBansPersistAndCleanupPreservesEveryRealBan(TestContext ctx) {
        var file = ctx.getWorld().getServer().getSavePath(WorldSavePath.ROOT).resolve("fogata-dev-bans-" + UUID.randomUUID() + ".json");
        var bans = new BannedPlayerList(file.toFile()); var real = new GameProfile(UUID.randomUUID(), "RealBannedUser");
        try {
            bans.add(new BannedPlayerEntry(real)); FogataDevPlayers.createBans(bans);
            ctx.assertEquals(21, bans.values().size(), "Twenty fake bans are added without overwriting the actual user's ban");
            var loaded = new BannedPlayerList(file.toFile()); loaded.load();
            ctx.assertTrue(loaded.contains(real), "The real ban is retained by the persisted file");
            for (var profile : FogataDevPlayers.profiles()) ctx.assertTrue(loaded.contains(profile), "Every fake profile persists in the actual JSON ban format");
            FogataDevPlayers.createBans(loaded);
            ctx.assertEquals(21, loaded.values().size(), "Repeated setup never duplicates a twenty-first fake identity");
            ctx.assertEquals(20, FogataDevPlayers.clearBans(loaded), "Cleanup removes exactly the owned twenty bans");
            loaded = new BannedPlayerList(file.toFile()); loaded.load();
            ctx.assertTrue(loaded.values().size() == 1 && loaded.contains(real), "The actual user's ban survives developer cleanup unchanged");
        } catch (java.io.IOException failure) { throw new AssertionError(failure); }
        finally { try { Files.deleteIfExists(file); } catch (java.io.IOException ignored) { } }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "fogata-dev-bans")
    public void conflictingForeignBanIsNeverOverwrittenOrRemoved(TestContext ctx) {
        var file = ctx.getWorld().getServer().getSavePath(WorldSavePath.ROOT).resolve("fogata-dev-conflict-" + UUID.randomUUID() + ".json");
        var bans = new BannedPlayerList(file.toFile()); var reserved = FogataDevPlayers.profiles().get(0);
        var original = new BannedPlayerEntry(reserved, new Date(), "AnotherAdministrator", null, "Untouched ban");
        try {
            bans.add(original); boolean denied = false;
            try { FogataDevPlayers.createBans(bans); } catch (IllegalStateException expected) { denied = true; }
            ctx.assertTrue(denied && bans.values().size() == 1, "A foreign ban conflict aborts before any fake identities are added");
            FogataDevPlayers.clearBans(bans);
            ctx.assertTrue(bans.contains(reserved) && bans.get(reserved).getSource().equals("AnotherAdministrator"), "The developer tool cannot remove or replace another administrator's ban");
        } catch (java.io.IOException failure) { throw new AssertionError(failure); }
        finally { try { Files.deleteIfExists(file); } catch (java.io.IOException ignored) { } }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "fogata-dev-simulation", tickLimit = 1600)
    public void simulatedConnectionCompletesRealRitualAndLeavesNoPlayerSaveGhost(TestContext ctx) {
        var server = ctx.getWorld().getServer(); var data = SoulData.get(server); var profile = FogataDevPlayers.profiles().get(19);
        var fire = ctx.getAbsolutePos(new BlockPos(2, 150, 2)); var changed = new HashMap<BlockPos, BlockState>();
        for (var pos : BlockPos.iterate(fire.add(-8, -1, -8), fire.add(8, 3, 8))) {
            changed.put(pos.toImmutable(), ctx.getWorld().getBlockState(pos));
            ctx.getWorld().setBlockState(pos, pos.getY() == fire.getY() - 1 ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState(), 3);
        }
        ctx.getWorld().setBlockState(fire, Registries.BLOCK.get(ResurrectionManager.CAMPFIRE_ID).getDefaultState(), 3);
        var reviver = UUID.randomUUID();
        var pending = new PendingResurrection(UUID.randomUUID(), profile.getId(), profile.getName(), reviver, "DevelopmentTest", ctx.getWorld().getRegistryKey().getValue(), fire);
        data.prepare(pending); pending.status = PendingResurrection.Status.PENDING; data.markDirty();
        var connection = new FogataDevPlayers.FakeConnection(server, profile); final boolean[] started = {false}, closed = {false};
        Runnable close = () -> {
            if (closed[0]) return; closed[0] = true; connection.close(); data.completed(profile.getId());
            changed.forEach((pos, state) -> ctx.getWorld().setBlockState(pos, state, 3));
            try { FogataDevPlayers.eraseSyntheticFiles(server, profile.getId()); }
            catch (java.io.IOException failure) { throw new AssertionError(failure); }
        };
        ctx.runAtEveryTick(() -> {
            if (closed[0]) return;
            try {
                connection.drain();
                if (ResurrectionManager.controlsPlayer(profile.getId())) started[0] = true;
                if (started[0] && data.pending(profile.getId()) == null) {
                    ctx.assertTrue(connection.player.interactionManager.getGameMode() == GameMode.SURVIVAL, "The fake player uses the real production ritual and finishes in Survival");
                    ctx.assertTrue(connection.channel.outboundMessages().isEmpty(), "The synthetic client drains packets and acknowledges position messages");
                    ctx.assertEquals(0, data.souls(reviver), "A synthetic test still pays exactly one alma through the real ledger");
                    close.run();
                    ctx.assertTrue(server.getPlayerManager().getPlayer(profile.getId()) == null, "The fake player is removed from server tracking after the ritual");
                    ctx.assertTrue(!Files.exists(server.getSavePath(WorldSavePath.PLAYERDATA).resolve(profile.getId() + ".dat")), "Synthetic cleanup removes its own player-data file rather than leaving a saved ghost");
                    ctx.complete();
                }
                if (ctx.getTick() > 1500) { close.run(); ctx.throwGameTestException("The synthetic local client did not complete its production ritual"); }
            } catch (Throwable failure) { close.run(); throw failure; }
        });
    }
}
