package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.matibsc.hexautils.resurrection.*;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.*;
import net.minecraft.nbt.*;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.registry.Registries;
import net.minecraft.server.BannedPlayerEntry;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.*;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.GameMode;
import java.util.*;

public final class ResurrectionGameTests implements FabricGameTest {
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-ledger")
    public void soulsAreUuidOwnedAndPendingDebitIsAtomicAndUnique(TestContext ctx) {
        var data = new SoulData(); var reviver = UUID.randomUUID(); var target = UUID.randomUUID();
        ctx.assertEquals(1, data.souls(reviver), "Every new UUID starts with exactly one soul");
        data.remember(reviver, "same_uuid"); data.setSouls(reviver, "same_uuid", 5);
        data.remember(reviver, "renamed");
        ctx.assertEquals(5, data.souls(reviver), "Changing a name, reconnecting or replacing a player entity must not reset UUID-owned souls");
        var operation = intent(reviver, target, BlockPos.ORIGIN);
        ctx.assertTrue(data.prepare(operation), "A paid intent must be accepted with available souls");
        ctx.assertEquals(4, data.souls(reviver), "Preparing one resurrection consumes exactly one soul");
        ctx.assertTrue(!data.prepare(intent(reviver, target, new BlockPos(3, 0, 4))), "A second campfire cannot debit for the same pending target");
        ctx.assertEquals(4, data.souls(reviver), "Concurrent target duplication cannot consume a second soul");
        var loaded = SoulData.readNbt(data.writeNbt(new NbtCompound(), ctx.getWorld().getRegistryManager()), ctx.getWorld().getRegistryManager());
        ctx.assertEquals(4, loaded.souls(reviver), "All balances must survive NBT reload");
        ctx.assertEquals(operation.operationId, loaded.pending(target).operationId, "The paid intent nonce survives restart");
        ctx.assertEquals(operation.dimension, loaded.pending(target).dimension, "The exact campfire dimension survives restart");
        loaded.rollbackPrepared(target);
        ctx.assertEquals(5, loaded.souls(reviver), "Rolling back a never-committed intent refunds exactly once");
        loaded.rollbackPrepared(target);
        ctx.assertEquals(5, loaded.souls(reviver), "Repeated rollback cannot duplicate a soul"); ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-ledger")
    public void checkedWorldSaveRetainsSoulAndExactPendingCampfireTogether(TestContext ctx) {
        var server = ctx.getWorld().getServer(); var data = SoulData.get(server);
        var reviver = UUID.randomUUID(); var target = UUID.randomUUID(); var position = new BlockPos(-124, 81, 452);
        try {
            data.setSouls(reviver, "saved_reviver", 9); var intent = intent(reviver, target, position); data.prepare(intent); data.flush(server);
            var file = server.getSavePath(WorldSavePath.ROOT).resolve("data/" + SoulData.SAVE_ID + ".dat");
            var loaded = SoulData.readNbt(NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes()).getCompound("data"), server.getRegistryManager());
            ctx.assertEquals(8, loaded.souls(reviver), "The checked atomic file contains the debit");
            ctx.assertEquals(position, loaded.pending(target).campfire, "The same atomic file contains exact campfire XYZ");
            ctx.assertEquals(PendingResurrection.Status.PREPARED, loaded.pending(target).status, "A restart can resume the unfinished ban transaction");
        } catch (java.io.IOException error) { throw new AssertionError(error); }
        finally { data.rollbackPrepared(target); }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-ledger")
    public void malformedBalancesAndPendingEntriesCannotGrantSoulsOrCrashReload(TestContext ctx) {
        var nbt = new NbtCompound(); var list = new NbtList(); var account = new NbtCompound(); var id = UUID.randomUUID();
        account.putUuid("Uuid", id); account.putString("Name", "invalid"); account.putInt("Souls", -50); list.add(account); nbt.put("Accounts", list);
        var pending = new NbtList(); pending.add(new NbtCompound()); nbt.put("Pending", pending);
        var loaded = SoulData.readNbt(nbt, ctx.getWorld().getRegistryManager());
        ctx.assertEquals(0, loaded.souls(id), "Malformed negative saved balances clamp to zero rather than reset to one");
        ctx.assertTrue(loaded.pending().isEmpty(), "Missing UUIDs or dimensions cannot create phantom paid intents");
        for (int invalid : new int[]{-1, SoulData.MAX_SOULS + 1}) {
            boolean rejected = false; try { loaded.setSouls(id, "invalid", invalid); } catch (IllegalArgumentException expected) { rejected = true; }
            ctx.assertTrue(rejected, "Balances outside supported bounds are rejected");
        }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-ledger")
    public void administrativeSoulCommandsValidatePermissionQuantitiesAndOfflinePlayers(TestContext ctx) {
        var server = ctx.getWorld().getServer(); var data = SoulData.get(server); var id = UUID.randomUUID();
        String name = "soul" + id.toString().substring(0, 8); data.remember(id, name); var source = server.getCommandSource();
        for (int level : new int[]{0, 1}) ctx.assertEquals(0, execute(source.withLevel(level), "hexautils user " + name + " alma give 2"), "Soul edits require OP level two");
        ctx.assertEquals(1, execute(source.withLevel(2), "hexautils user " + name + " alma give 2"), "Known offline players can receive souls");
        ctx.assertEquals(3, data.souls(id), "Give starts at the default one soul");
        for (String suffix : List.of("give -1", "give 0", "remove -2", "remove 4", "give 1000000"))
            ctx.assertEquals(0, execute(source, "hexautils user " + name + " alma " + suffix), "Invalid quantities cannot mutate the balance: " + suffix);
        ctx.assertEquals(3, data.souls(id), "Invalid commands must leave the actual ledger unchanged");
        ctx.assertEquals(0, execute(source, "hexautils user player_that_never_joined alma reset"), "Unrecognized names cannot invent new player accounts");
        ctx.assertEquals(1, execute(source, "hexautils user " + name + " alma remove 3"), "Remove can reach exactly zero");
        ctx.assertEquals(0, data.souls(id), "Zero remains a durable usable account state");
        ctx.assertEquals(1, execute(source, "hexautils user " + name + " alma reset"), "Reset dispatches without a quantity");
        ctx.assertEquals(1, data.souls(id), "Reset returns exactly one soul"); ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-ledger")
    public void crashRecoveryFinishesPreparedUnbanWithoutDebitingTwice(TestContext ctx) {
        var server = ctx.getWorld().getServer(); var data = SoulData.get(server); var reviver = UUID.randomUUID(); var target = profile("recover");
        try {
            data.setSouls(reviver, "recovery", 2); var pending = intent(reviver, target.getId(), new BlockPos(-100, 90, 300));
            server.getPlayerManager().getUserBanList().add(new BannedPlayerEntry(target));
            ctx.assertTrue(data.prepare(pending), "The soul and PREPARED intent represent the crash before ban removal");
            data.flush(server); ResurrectionManager.recoverPrepared(server); ResurrectionManager.recoverPrepared(server);
            ctx.assertTrue(!server.getPlayerManager().getUserBanList().contains(target), "Recovery completes the original durable unban");
            ctx.assertEquals(1, data.souls(reviver), "Repeated recovery never charges again");
            ctx.assertEquals(PendingResurrection.Status.PENDING, pending.status, "Recovery waits for the target reconnect");
        } catch (java.io.IOException error) { throw new AssertionError(error); }
        finally { data.completed(target.getId()); server.getPlayerManager().getUserBanList().remove(target); }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-ledger")
    public void crashBetweenUnbanAndLedgerCommitKeepsPaidPendingIntent(TestContext ctx) {
        var server = ctx.getWorld().getServer(); var data = SoulData.get(server); var reviver = UUID.randomUUID(); var target = profile("unbanned");
        try {
            data.setSouls(reviver, "recovery", 1); var pending = intent(reviver, target.getId(), new BlockPos(120, 90, 310)); data.prepare(pending); data.flush(server);
            // The ban file already lacks the target, but the last durable ledger state is PREPARED.
            ctx.assertTrue(!server.getPlayerManager().getUserBanList().contains(target), "The simulated ban removal is already durable");
            ResurrectionManager.recoverPrepared(server);
            ctx.assertEquals(0, data.souls(reviver), "An already-unbanned target still costs exactly the original one soul");
            ctx.assertEquals(PendingResurrection.Status.PENDING, pending.status, "A paid operation is neither discarded nor charged again");
            ctx.assertEquals(new BlockPos(120, 90, 310), pending.campfire, "Crash recovery preserves the exact original campfire");
        } catch (java.io.IOException error) { throw new AssertionError(error); }
        finally { data.completed(target.getId()); }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-confirm")
    public void realBanConfirmationConsumesExactlyOnceAndRevalidatesNonceWorldAndTool(TestContext ctx) {
        try (var fixture = new Fixture(ctx, 80)) {
            var actor = fixture.actor.player; var data = SoulData.get(actor.getServer()); var target = fixture.target;
            ctx.assertTrue(ResurrectionManager.open(actor, ctx.getWorld(), fixture.fire), "A real external utensil and actual campfire open a server session");
            var session = ResurrectionManager.session(actor.getUuid());
            ctx.assertTrue(session.targets().stream().anyMatch(profile -> profile.getId().equals(target.getId())), "The GUI list derives UUIDs from the actual server ban list");
            ctx.assertTrue(ResurrectionManager.session(actor, session.nonce()) != null, "A legitimate page session must validate");
            actor.setStackInHand(Hand.MAIN_HAND, net.minecraft.item.ItemStack.EMPTY);
            ctx.assertTrue(ResurrectionManager.session(actor, session.nonce()) != null, "Page browsing stays available with empty hands");
            ctx.assertTrue(!ResurrectionManager.confirm(actor, session.nonce(), target.getId()), "Removing the utensil must also reject confirmation");
            ctx.assertEquals(1, data.souls(actor.getUuid()), "Rejected tools cannot consume an alma");
            fixture.equip(actor);
            ctx.assertTrue(!ResurrectionManager.confirm(actor, UUID.randomUUID(), target.getId()), "Forged session nonces are rejected");
            ctx.assertTrue(ResurrectionManager.confirm(actor, session.nonce(), target.getId()), "One valid request must unban and persist a paid target");
            ctx.assertEquals(0, data.souls(actor.getUuid()), "Exactly one soul is debited");
            ctx.assertTrue(actor.getMainHandStack().isEmpty(), "Confirmation consumes the single original resurrection item even in creative");
            ctx.assertTrue(!actor.getServer().getPlayerManager().getUserBanList().contains(target), "The authoritative ban list has removed the target");
            ctx.assertEquals(PendingResurrection.Status.PENDING, data.pending(target.getId()).status, "A disconnected target waits persistently for rejoin");
            ctx.assertTrue(!ResurrectionManager.confirm(actor, session.nonce(), target.getId()), "A replayed confirmation cannot run the operation twice");
            ctx.assertEquals(0, data.souls(actor.getUuid()), "Double click does not consume another soul");
            ctx.assertTrue(actor.getMainHandStack().isEmpty(), "A replay cannot consume another item");
        }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-confirm")
    public void anyHandOpensTheWholeModelButOrdinaryCutleryCannotPay(TestContext ctx) {
        try (var fixture = new Fixture(ctx, 90)) {
            var actor = fixture.actor.player; var server = actor.getServer(); var data = SoulData.get(server);
            actor.getInventory().clear();
            actor.teleport(ctx.getWorld(), fixture.fire.getX() + .5, fixture.fire.getY(), fixture.fire.getZ() + 4.5, 180, 0);
            actor.setHeadYaw(180);
            ctx.assertTrue(dev.matibsc.hexautils.network.ResurrectionNetworking.openLookedAt(actor, fixture.fire),
                    "Bare hands can open an elevated outer part of the model after the server checks the ray");
            var session = ResurrectionManager.session(actor.getUuid());
            ctx.assertTrue(!dev.matibsc.hexautils.network.ResurrectionNetworking.openLookedAt(actor, fixture.fire.add(20, 0, 0)),
                    "The open packet cannot substitute a distant campfire coordinate");
            for (var id : List.of(Identifier.of("hexasafio", "cuchara_de_madera"), Identifier.of("hexasafio", "tenedor_de_metal"))) {
                actor.setStackInHand(Hand.MAIN_HAND, Registries.ITEM.get(id).getDefaultStack());
                ctx.assertTrue(ResurrectionManager.session(actor, session.nonce()) != null, "Ordinary cutlery does not close or invalidate browsing");
                ctx.assertTrue(!ResurrectionManager.confirm(actor, session.nonce(), fixture.target.getId()), "Normal cutlery cannot revive anyone");
                ctx.assertEquals(1, actor.getMainHandStack().getCount(), "An invalid item is never consumed");
                ctx.assertEquals(1, data.souls(actor.getUuid()), "Missing the required item keeps the alma");
                ctx.assertTrue(server.getPlayerManager().getUserBanList().contains(fixture.target)
                        && data.pending(fixture.target.getId()) == null, "Item rejection preserves the ban and creates no pending resurrection");
            }
        }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-confirm")
    public void originalForkInInventoryPaysExactlyOneUnitAndReplayedConfirmationCannotConsumeAgain(TestContext ctx) {
        try (var fixture = new Fixture(ctx, 95)) {
            var actor = fixture.actor.player; actor.getInventory().clear();
            actor.setStackInHand(Hand.MAIN_HAND, new net.minecraft.item.ItemStack(net.minecraft.item.Items.STICK, 4));
            var forks = new net.minecraft.item.ItemStack(Registries.ITEM.get(ResurrectionManager.FORK_ID), 3);
            actor.getInventory().setStack(7, forks);
            ctx.assertTrue(ResurrectionManager.open(actor, ctx.getWorld(), fixture.fire), "An unrelated held object can open the panel");
            var nonce = ResurrectionManager.session(actor.getUuid()).nonce();
            ctx.assertTrue(ResurrectionManager.confirm(actor, nonce, fixture.target.getId()), "A real resurrection fork in the inventory is sufficient");
            ctx.assertEquals(2, forks.getCount(), "Exactly one unit is consumed");
            ctx.assertEquals(4, actor.getMainHandStack().getCount(), "Other held items are untouched");
            ctx.assertTrue(!ResurrectionManager.confirm(actor, nonce, fixture.target.getId()), "An already-consumed nonce cannot revive twice");
            ctx.assertEquals(2, forks.getCount(), "Duplicate confirmation cannot consume another unit");
            ctx.assertEquals(0, SoulData.get(actor.getServer()).souls(actor.getUuid()), "The existing alma cost remains exactly one");
        }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-confirm")
    public void originalSpoonInOffhandIsConsumedEvenWithEmptyMainhand(TestContext ctx) {
        try (var fixture = new Fixture(ctx, 100)) {
            var actor = fixture.actor.player; actor.getInventory().clear();
            actor.setStackInHand(Hand.OFF_HAND, new net.minecraft.item.ItemStack(Registries.ITEM.get(ResurrectionManager.SPOON_ID), 2));
            ResurrectionManager.open(actor, ctx.getWorld(), fixture.fire);
            ctx.assertTrue(ResurrectionManager.confirm(actor, ResurrectionManager.session(actor.getUuid()).nonce(), fixture.target.getId()), "An original offhand spoon can pay");
            ctx.assertEquals(1, actor.getOffHandStack().getCount(), "The offhand pays one unit, without requiring the mainhand");
        }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-confirm")
    public void zeroSoulChangedBanOrDestroyedCampfireCannotDebitOrUnban(TestContext ctx) {
        try (var fixture = new Fixture(ctx, 110)) {
            var actor = fixture.actor.player; var server = actor.getServer(); var data = SoulData.get(server);
            ResurrectionManager.open(actor, ctx.getWorld(), fixture.fire); var nonce = ResurrectionManager.session(actor.getUuid()).nonce();
            data.setSouls(actor.getUuid(), actor.getGameProfile().getName(), 0);
            ctx.assertTrue(!ResurrectionManager.confirm(actor, nonce, fixture.target.getId()), "Zero almas cannot revive");
            ctx.assertTrue(server.getPlayerManager().getUserBanList().contains(fixture.target), "Zero-soul failure cannot unban the target");
            data.setSouls(actor.getUuid(), actor.getGameProfile().getName(), 1);
            server.getPlayerManager().getUserBanList().remove(fixture.target);
            ctx.assertTrue(!ResurrectionManager.confirm(actor, nonce, fixture.target.getId()), "Targets are rechecked after the panel opened");
            server.getPlayerManager().getUserBanList().add(new BannedPlayerEntry(fixture.target));
            ctx.getWorld().setBlockState(fixture.fire, Blocks.AIR.getDefaultState(), 3);
            ctx.assertTrue(!ResurrectionManager.confirm(actor, nonce, fixture.target.getId()), "Destroying the campfire invalidates confirmation");
            ctx.assertEquals(1, data.souls(actor.getUuid()), "All invalid requests retain the caller's soul");
            ctx.assertTrue(data.pending(fixture.target.getId()) == null, "Invalid requests do not create any pending state");
            ctx.assertEquals(1, actor.getMainHandStack().getCount(), "A failed alma/ban/campfire check never consumes a valid item");
        }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-confirm")
    public void anotherReviverCannotReserveTheSameTargetAtAnotherCampfire(TestContext ctx) {
        try (var fixture = new Fixture(ctx, 140); var other = new Connected(ctx, profile("other"))) {
            var actor = fixture.actor.player; var fire2 = fixture.fire.add(0, 0, 12);
            fixture.put(fire2, Registries.BLOCK.get(ResurrectionManager.CAMPFIRE_ID).getDefaultState());
            fixture.equip(other.player); other.player.teleport(ctx.getWorld(), fire2.getX() + .5, fire2.getY(), fire2.getZ() + 4.5, 0, 0);
            ResurrectionManager.open(actor, ctx.getWorld(), fixture.fire); ResurrectionManager.open(other.player, ctx.getWorld(), fire2);
            var first = ResurrectionManager.session(actor.getUuid()); var second = ResurrectionManager.session(other.player.getUuid());
            ctx.assertTrue(ResurrectionManager.confirm(actor, first.nonce(), fixture.target.getId()), "The first caller reserves the target");
            ctx.assertTrue(!ResurrectionManager.confirm(other.player, second.nonce(), fixture.target.getId()), "The second caller sees an already-unbanned or pending target");
            ctx.assertEquals(1, SoulData.get(actor.getServer()).souls(other.player.getUuid()), "The losing caller retains their soul");
            ctx.assertEquals(fixture.fire, SoulData.get(actor.getServer()).pending(fixture.target.getId()).campfire, "The durable first campfire cannot be replaced by a racing request");
        }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-flow", tickLimit = 1600)
    public void rejoinRunsFullThirtySixSecondRitualThenSurvivalAndCleansPending(TestContext ctx) {
        var fixture = new Fixture(ctx, 170); var actor = fixture.actor.player;
        ResurrectionManager.open(actor, ctx.getWorld(), fixture.fire);
        var nonce = ResurrectionManager.session(actor.getUuid()).nonce();
        ctx.assertTrue(ResurrectionManager.confirm(actor, nonce, fixture.target.getId()), "The real banned player must be paid and unbanned first");
        var target = new Connected(ctx, fixture.target); final long[] started = {-1}; final boolean[] closed = {false};
        Runnable close = () -> { if (closed[0]) return; closed[0] = true; target.close(); fixture.close(); };
        ctx.runAtEveryTick(() -> {
            if (closed[0]) return;
            try {
                var pending = SoulData.get(actor.getServer()).pending(fixture.target.getId());
                if (ResurrectionManager.controlsPlayer(fixture.target.getId()) && started[0] < 0) {
                    started[0] = ctx.getTick();
                    ctx.assertTrue(target.player.hasNoGravity() && target.player.isInvulnerable(), "Suspended players cannot fall or take damage");
                    ctx.assertTrue(!target.player.getAbilities().allowModifyWorld, "The ritual cannot be interrupted by building");
                }
                if (pending != null && pending.elapsedTicks > 500 && pending.elapsedTicks < 620)
                    ctx.assertTrue(target.player.getY() > fixture.fire.getY(), "The visible player descends continuously above the original campfire");
                if (started[0] >= 0 && pending == null) {
                    ctx.assertTrue(ctx.getTick() - started[0] >= 718, "The complete world event lasts approximately 720 server ticks, including its gradual tail");
                    ctx.assertTrue(target.player.interactionManager.getGameMode() == GameMode.SURVIVAL, "The resurrected player finishes in Survival");
                    ctx.assertTrue(!target.player.hasNoGravity() && !target.player.isInvulnerable() && !target.player.isInvisible(), "No temporary resurrection flags remain");
                    ctx.assertTrue(!ResurrectionManager.controlsPlayer(fixture.target.getId()), "Normal player input is restored");
                    ctx.assertEquals(1, actor.announcements, "One global announcement reaches the reviver");
                    ctx.assertEquals(1, target.player.announcements, "One global announcement reaches the revived player");
                    ctx.assertTrue(target.player.squaredDistanceTo(Vec3d.ofCenter(fixture.fire)) < 85, "The final location belongs to the same campfire");
                    close.run(); ctx.complete();
                }
                if (ctx.getTick() > 1500) { close.run(); ctx.throwGameTestException("The reconnect ritual did not finish: " + (pending == null ? "not started" : pending.status + " at " + pending.elapsedTicks)); }
            } catch (Throwable failure) { close.run(); throw failure; }
        });
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-interrupt", tickLimit = 1000)
    public void disconnectAndDestroyedAreaRetainPendingWithoutSecondSoulOrStickyFlags(TestContext ctx) {
        var fixture = new Fixture(ctx, 200); var actor = fixture.actor.player;
        ResurrectionManager.open(actor, ctx.getWorld(), fixture.fire);
        ResurrectionManager.confirm(actor, ResurrectionManager.session(actor.getUuid()).nonce(), fixture.target.getId());
        final Connected[] target = {new Connected(ctx, fixture.target)}; final int[] stage = {0}; final long[] paused = {0}; final boolean[] closed = {false};
        Runnable close = () -> { if (closed[0]) return; closed[0] = true; if (target[0] != null) target[0].close(); fixture.close(); };
        ctx.runAtEveryTick(() -> {
            if (closed[0]) return;
            try {
                var pending = SoulData.get(actor.getServer()).pending(fixture.target.getId());
                if (stage[0] == 0 && ResurrectionManager.controlsPlayer(fixture.target.getId()) && pending.elapsedTicks >= 20) {
                    var disconnected = target[0].player; target[0].close(); target[0] = null;
                    ctx.assertTrue(!disconnected.hasNoGravity() && !disconnected.isInvulnerable() && !disconnected.isInvisible(), "Disconnect restores flags before the vanilla player file is saved");
                    ctx.assertEquals(PendingResurrection.Status.PENDING, pending.status, "A disconnected ritual remains resumable");
                    fixture.put(fixture.fire, Blocks.AIR.getDefaultState()); target[0] = new Connected(ctx, fixture.target); stage[0] = 1; paused[0] = ctx.getTick();
                } else if (stage[0] == 1 && ctx.getTick() - paused[0] >= 120) {
                    ctx.assertTrue(!ResurrectionManager.controlsPlayer(fixture.target.getId()), "A missing campfire must not start or control a player");
                    ctx.assertTrue(pending != null, "Restoring the area can still finish the already-paid resurrection");
                    fixture.put(fixture.fire, Registries.BLOCK.get(ResurrectionManager.CAMPFIRE_ID).getDefaultState()); stage[0] = 2;
                } else if (stage[0] == 2 && ResurrectionManager.controlsPlayer(fixture.target.getId())) {
                    ctx.assertEquals(0, SoulData.get(actor.getServer()).souls(actor.getUuid()), "Resuming never charges a second alma");
                    ctx.assertTrue(pending.elapsedTicks >= 20, "The ritual resumes its saved clock");
                    close.run(); ctx.complete();
                }
                if (ctx.getTick() > 950) { close.run(); ctx.throwGameTestException("Interrupted ritual failed to resume: stage " + stage[0]); }
            } catch (Throwable failure) { close.run(); throw failure; }
        });
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-concurrent", tickLimit = 600)
    public void distinctCampfiresRunIndependentRitualClocksWithoutCrossingTargets(TestContext ctx) {
        var fixture = new Fixture(ctx, 140); var secondFire = fixture.fire.add(20, 0, 0);
        for (var pos : BlockPos.iterate(secondFire.add(-8, -1, -8), secondFire.add(8, 3, 8)))
            fixture.put(pos, pos.getY() == secondFire.getY() - 1 ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState());
        fixture.put(secondFire, Registries.BLOCK.get(ResurrectionManager.CAMPFIRE_ID).getDefaultState());
        var secondTarget = profile("second"); var server = ctx.getWorld().getServer();
        var data = SoulData.get(server); data.setSouls(fixture.actor.player.getUuid(), fixture.actor.player.getGameProfile().getName(), 2);
        server.getPlayerManager().getUserBanList().add(new BannedPlayerEntry(secondTarget));
        var firstActor = fixture.actor.player;
        firstActor.getMainHandStack().setCount(2);
        ResurrectionManager.open(firstActor, ctx.getWorld(), fixture.fire);
        ResurrectionManager.confirm(firstActor, ResurrectionManager.session(firstActor.getUuid()).nonce(), fixture.target.getId());
        firstActor.teleport(ctx.getWorld(), secondFire.getX() + .5, secondFire.getY(), secondFire.getZ() + 4.5, 0, 0);
        ResurrectionManager.open(firstActor, ctx.getWorld(), secondFire);
        ResurrectionManager.confirm(firstActor, ResurrectionManager.session(firstActor.getUuid()).nonce(), secondTarget.getId());
        var first = new Connected(ctx, fixture.target); var second = new Connected(ctx, secondTarget); final boolean[] closed = {false};
        Runnable close = () -> {
            if (closed[0]) return; closed[0] = true; first.close(); second.close(); fixture.close();
            data.completed(secondTarget.getId()); server.getPlayerManager().getUserBanList().remove(secondTarget);
        };
        ctx.runAtEveryTick(() -> {
            if (closed[0]) return;
            try {
                if (ResurrectionManager.controlsPlayer(fixture.target.getId()) && ResurrectionManager.controlsPlayer(secondTarget.getId())) {
                    ctx.assertEquals(fixture.fire, data.pending(fixture.target.getId()).campfire, "The first target belongs to the first physical campfire");
                    ctx.assertEquals(secondFire, data.pending(secondTarget.getId()).campfire, "The second target belongs to the second physical campfire");
                    ctx.assertTrue(ResurrectionManager.activeRituals().size() >= 2, "The server synchronizes independent concurrent world events");
                    ctx.assertTrue(first.player.getPos().distanceTo(second.player.getPos()) > 15, "Two suspended players cannot cross between event centers");
                    ctx.assertEquals(0, data.souls(firstActor.getUuid()), "Two distinct revivals cost exactly two souls");
                    close.run(); ctx.complete();
                }
                if (ctx.getTick() > 550) { close.run(); ctx.throwGameTestException("Distinct campfires could not run concurrently"); }
            } catch (Throwable error) { close.run(); throw error; }
        });
    }
    private static PendingResurrection intent(UUID reviver, UUID target, BlockPos fire) {
        return new PendingResurrection(UUID.randomUUID(), target, "target", reviver, "reviver", Identifier.ofVanilla("overworld"), fire);
    }
    private static GameProfile profile(String prefix) {
        var id = UUID.randomUUID(); return new GameProfile(id, prefix + id.toString().substring(0, 7));
    }
    private static int execute(ServerCommandSource source, String command) {
        try { return source.getServer().getCommandManager().getDispatcher().execute(command, source); }
        catch (CommandSyntaxException expected) { return 0; }
    }
    private static final class Player extends ServerPlayerEntity {
        int announcements;
        Player(TestContext ctx, ConnectedClientData data) { super(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions()); }
        @Override public void sendMessageToClient(Text message, boolean overlay) {
            if (message.getString().startsWith("✦ El jugador ") && message.getString().contains(" ha revivido a ")) {
                announcements++;
                if (message.getStyle().getColor() == null || message.getStyle().getColor().getRgb() != Formatting.WHITE.getColorValue())
                    throw new AssertionError("The resurrection announcement icon must be white");
                if (overlay) throw new AssertionError("Resurrection completion belongs to global chat, not an overlay");
            }
            super.sendMessageToClient(message, overlay);
        }
    }
    private static final class Connected implements AutoCloseable {
        final Player player; final EmbeddedChannel channel; boolean closed;
        Connected(TestContext ctx, GameProfile profile) {
            var data = ConnectedClientData.createDefault(profile, false); player = new Player(ctx, data);
            var connection = new ClientConnection(NetworkSide.SERVERBOUND); channel = new EmbeddedChannel(connection);
            player.getServer().getPlayerManager().onPlayerConnect(connection, player, data); player.changeGameMode(GameMode.CREATIVE);
        }
        @Override public void close() {
            if (closed) return; closed = true;
            ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(player.networkHandler, player.getServer());
            player.getServer().getPlayerManager().remove(player); channel.finishAndReleaseAll();
        }
    }
    private static final class Fixture implements AutoCloseable {
        final TestContext ctx; final Connected actor; final GameProfile target = profile("target"); final BlockPos fire;
        final Map<BlockPos, BlockState> changed = new HashMap<>();
        Fixture(TestContext ctx, int height) {
            this.ctx = ctx; actor = new Connected(ctx, profile("reviver")); fire = ctx.getAbsolutePos(new BlockPos(2, height, 2));
            for (var pos : BlockPos.iterate(fire.add(-8, -1, -8), fire.add(8, 3, 8)))
                put(pos, pos.getY() == fire.getY() - 1 ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState());
            put(fire, Registries.BLOCK.get(ResurrectionManager.CAMPFIRE_ID).getDefaultState());
            actor.player.teleport(ctx.getWorld(), fire.getX() + .5, fire.getY(), fire.getZ() + 4.5, 0, 0); equip(actor.player);
            actor.player.getServer().getPlayerManager().getUserBanList().add(new BannedPlayerEntry(target));
        }
        void put(BlockPos pos, BlockState state) { changed.putIfAbsent(pos.toImmutable(), ctx.getWorld().getBlockState(pos)); ctx.getWorld().setBlockState(pos, state, 3); }
        void equip(ServerPlayerEntity player) { player.setStackInHand(Hand.MAIN_HAND, Registries.ITEM.get(ResurrectionManager.SPOON_ID).getDefaultStack()); }
        @Override public void close() {
            actor.close(); SoulData.get(ctx.getWorld().getServer()).completed(target.getId());
            ctx.getWorld().getServer().getPlayerManager().getUserBanList().remove(target);
            changed.forEach((pos, state) -> ctx.getWorld().setBlockState(pos, state, 3));
        }
    }
}
