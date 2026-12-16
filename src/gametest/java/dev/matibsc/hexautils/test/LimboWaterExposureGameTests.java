package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import dev.matibsc.hexautils.effect.LimboWaterExposureManager;
import dev.matibsc.hexautils.registry.ModFluids;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.GameMode;

import java.util.UUID;

/** Permanent heart loss: real attributes, fluid contact, player saves, copy events and hit packets. */
public final class LimboWaterExposureGameTests implements FabricGameTest {
    private static final class Player extends ServerPlayerEntity {
        int damageCalls;
        boolean spectator;
        Player(TestContext ctx, ConnectedClientData data) {
            super(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions());
            setNoGravity(true);
        }
        @Override public boolean damage(DamageSource source, float amount) {
            damageCalls++;
            return super.damage(source, amount);
        }
        @Override public boolean isSpectator() { return spectator || super.isSpectator(); }
    }

    private static Player player(TestContext ctx, double maximum) {
        var data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(),
                "limbow" + UUID.randomUUID().toString().substring(0, 8)), false);
        var player = new Player(ctx, data);
        player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(maximum);
        player.setHealth((float) maximum);
        dry(ctx, player);
        return player;
    }

    private static BlockPos wetCell(TestContext ctx) {
        var pos = ctx.getAbsolutePos(new BlockPos(2, 2, 2));
        ctx.getWorld().setBlockState(pos.down(), Blocks.STONE.getDefaultState());
        ctx.getWorld().setBlockState(pos, ModFluids.LIMBO_WATER_BLOCK.getDefaultState());
        return pos;
    }

    private static void wet(TestContext ctx, Player player) {
        var pos = wetCell(ctx);
        player.setPosition(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
    }

    private static void dry(TestContext ctx, Player player) {
        var pos = ctx.getAbsolutePos(new BlockPos(5, 4, 5));
        ctx.getWorld().setBlockState(pos, Blocks.AIR.getDefaultState());
        player.setPosition(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
    }

    private static void tick(Player player, int count) {
        for (int i = 0; i < count; i++) LimboWaterExposureManager.tickPlayer(player);
    }

    private static void maximum(TestContext ctx, Player player, double expected, String message) {
        ctx.assertTrue(Math.abs(player.getMaxHealth() - expected) < 0.001,
                message + "; expected=" + expected + ", actual=" + player.getMaxHealth());
    }

    private static void noAdditionalDamage(TestContext ctx, Player player) {
        ctx.assertTrue(player.damageCalls == 0 && player.timeUntilRegen == 0,
                "The client hit cue must not call real server damage or create server damage invulnerability");
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-water-exposure")
    public void sourceRemovesOneHeartEveryFiftyTicksAndLeavingNeverRestoresIt(TestContext ctx) {
        var player = player(ctx, 20); wet(ctx, player);
        tick(player, 49); maximum(ctx, player, 20, "Less than 2.5 seconds must not remove a heart");
        tick(player, 1); maximum(ctx, player, 18, "The fiftieth wet tick permanently removes exactly one heart");
        ctx.assertTrue(player.getHealth() == 18, "Current health is clamped to the reduced maximum without extra damage");
        tick(player, 50); maximum(ctx, player, 16, "Continuous contact removes another heart at tick 100");
        dry(ctx, player); tick(player, 2000);
        ctx.assertTrue(player.getMaxHealth() == 16 && player.getHealth() == 16,
                "Even prolonged dry time must restore neither heart capacity nor actual health");
        noAdditionalDamage(ctx, player); ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-water-exposure")
    public void flowingContactUsesActualFluidHeightAndOrdinaryWaterNeverDecaysHearts(TestContext ctx) {
        var pos = wetCell(ctx);
        ctx.getWorld().setBlockState(pos, ModFluids.FLOWING_LIMBO_WATER.getFlowing(1, false).getBlockState());
        var aboveShallow = player(ctx, 20);
        aboveShallow.setPosition(pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5);
        ctx.assertTrue(!LimboWaterExposureManager.isTouchingLimboWater(aboveShallow),
                "A player above the surface of a thin flow must not count as immersed");
        tick(aboveShallow, 100); maximum(ctx, aboveShallow, 20, "Same block alone is not fluid contact");
        var flowing = player(ctx, 20);
        flowing.setPosition(pos.getX() + 0.5, pos.getY() + 0.02, pos.getZ() + 0.5);
        ctx.assertTrue(LimboWaterExposureManager.isTouchingLimboWater(flowing), "Feet inside a thin flow must count");
        tick(flowing, 50); maximum(ctx, flowing, 18, "Flowing water permanently removes the same heart as a source");
        var edge = player(ctx, 20);
        edge.setPosition(pos.getX() + 1.31, pos.getY() + 0.02, pos.getZ() + 0.5);
        ctx.assertTrue(!LimboWaterExposureManager.isTouchingLimboWater(edge), "A fluid cell outside the body bounds is harmless");
        edge.setPosition(pos.getX() + 1.29, pos.getY() + 0.02, pos.getZ() + 0.5);
        ctx.assertTrue(LimboWaterExposureManager.isTouchingLimboWater(edge), "The body entering the water edge must count");
        ctx.getWorld().setBlockState(pos, Blocks.WATER.getDefaultState());
        var ordinary = player(ctx, 20);
        ordinary.setPosition(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        ctx.assertTrue(!LimboWaterExposureManager.isTouchingLimboWater(ordinary), "The vanilla water tag must not cause Limbo exposure");
        tick(ordinary, 150); maximum(ctx, ordinary, 20, "Ordinary water never removes maximum-health hearts");
        noAdditionalDamage(ctx, flowing); noAdditionalDamage(ctx, ordinary); ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-water-exposure")
    public void leavingResetsIncompleteWetIntervalsButKeepsEveryAlreadyLostHeart(TestContext ctx) {
        var player = player(ctx, 20); wet(ctx, player); tick(player, 49);
        dry(ctx, player); tick(player, 1); wet(ctx, player); tick(player, 49);
        maximum(ctx, player, 20, "Interrupted wet fragments must not accumulate an early loss");
        tick(player, 1); maximum(ctx, player, 18, "A continuous fifty-tick interval permanently removes one heart");
        dry(ctx, player); tick(player, 2000); maximum(ctx, player, 18, "Leaving water must retain completed heart losses");
        wet(ctx, player); tick(player, 49); maximum(ctx, player, 18, "A later visit starts its own full contact interval");
        tick(player, 1); maximum(ctx, player, 16, "The next completed interval adds a second permanent lost heart");
        noAdditionalDamage(ctx, player); ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-water-exposure")
    public void foreignMaximumHealthAndPercentageChangesPreserveThePermanentAbsoluteLoss(TestContext ctx) {
        var player = player(ctx, 40);
        var attribute = player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
        var add = new EntityAttributeModifier(Identifier.of("othermod", "bonus_hearts"), 10,
                EntityAttributeModifier.Operation.ADD_VALUE);
        var basePercent = new EntityAttributeModifier(Identifier.of("othermod", "base_percent"), 0.25,
                EntityAttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        var totalPercent = new EntityAttributeModifier(Identifier.of("othermod", "total_percent"), 0.20,
                EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        attribute.addPersistentModifier(add); attribute.addPersistentModifier(basePercent); attribute.addPersistentModifier(totalPercent);
        player.setHealth(player.getMaxHealth()); maximum(ctx, player, 75, "External bonuses create a seventy-five-HP baseline");
        wet(ctx, player); tick(player, 50); maximum(ctx, player, 73, "One lost heart is two final HP even with percentage bonuses");
        tick(player, 50); maximum(ctx, player, 71, "The second permanent loss is still exactly two HP");
        attribute.setBaseValue(60); tick(player, 1); maximum(ctx, player, 101,
                "An external baseline increase must preserve the absolute four-HP permanent loss");
        dry(ctx, player); tick(player, 2000); maximum(ctx, player, 101, "Dry time must not forgive the four lost HP");
        ctx.assertTrue(attribute.getBaseValue() == 60 && add.equals(attribute.getModifier(add.id()))
                        && basePercent.equals(attribute.getModifier(basePercent.id()))
                        && totalPercent.equals(attribute.getModifier(totalPercent.id())) && attribute.getModifiers().size() == 4,
                "Every foreign modifier and the new baseline must survive alongside the single permanent Limbo penalty");
        ctx.assertTrue(player.getHealth() == 71, "Changing maximum capacity must not heal actual health");
        noAdditionalDamage(ctx, player); ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-water-exposure")
    public void injuredPlayersLoseCapacityWithoutExtraInjuryOrHealingAfterLeaving(TestContext ctx) {
        var player = player(ctx, 20); player.setHealth(10); wet(ctx, player); tick(player, 50);
        ctx.assertTrue(player.getMaxHealth() == 18 && player.getHealth() == 10,
                "A player already below the reduced maximum must not take ordinary extra damage");
        dry(ctx, player); tick(player, 2000);
        ctx.assertTrue(player.getMaxHealth() == 18 && player.getHealth() == 10,
                "The lost heart stays permanent and the prior wound stays unhealed outside water");
        wet(ctx, player); tick(player, 8 * 50); dry(ctx, player); tick(player, 2000);
        ctx.assertTrue(player.getMaxHealth() == 2 && player.getHealth() == 2,
                "Further exposure clamps injured health only at the reduced capacity, which remains permanent");
        noAdditionalDamage(ctx, player); ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-water-exposure")
    public void prolongedContactStopsAtOneHeartAndTheMinimumPersistsOnDryLand(TestContext ctx) {
        var player = player(ctx, 20); wet(ctx, player); tick(player, 700);
        ctx.assertTrue(player.isAlive() && player.getMaxHealth() == 2 && player.getHealth() == 2,
                "Prolonged water contact must stop at one actual heart rather than kill the player");
        dry(ctx, player); tick(player, 2000);
        ctx.assertTrue(player.getMaxHealth() == 2 && player.getHealth() == 2,
                "The last-heart capacity remains permanently reduced after leaving the water");
        noAdditionalDamage(ctx, player); ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-water-exposure")
    public void savedPlayerDataAndBothCopyEventsKeepThePenaltyAcrossDeathAndRespawn(TestContext ctx) {
        var original = player(ctx, 40); wet(ctx, original); tick(original, 100);
        var saved = new NbtCompound(); original.writeCustomDataToNbt(saved);
        var restored = player(ctx, 20); restored.readCustomDataFromNbt(saved);
        LimboWaterExposureManager.getExposure(restored).apply(restored);
        maximum(ctx, restored, 36, "Saved player data restores the permanent four-HP loss on a forty-HP baseline");
        ctx.assertTrue(restored.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).getBaseValue() == 40,
                "Saved data must retain the original custom base maximum");
        dry(ctx, restored); tick(restored, 2000);
        ctx.assertTrue(restored.getMaxHealth() == 36 && restored.getHealth() == 36, "Reloaded loss never recovers on dry land");
        var transferred = player(ctx, 40);
        transferred.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH)
                .setFrom(original.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH));
        transferred.setHealth(original.getHealth());
        ServerPlayerEvents.COPY_FROM.invoker().copyFromPlayer(original, transferred, true);
        dry(ctx, transferred); tick(transferred, 2000); maximum(ctx, transferred, 36, "An alive copy retains the permanent penalty");
        original.setHealth(0); LimboWaterExposureManager.tickPlayer(original);
        ctx.assertTrue(original.getMaxHealth() == 36 && original.getHealth() == 0,
                "Death must neither erase the heart penalty nor revive the old player");
        var respawned = player(ctx, 40);
        ServerPlayerEvents.COPY_FROM.invoker().copyFromPlayer(original, respawned, false);
        ctx.assertTrue(respawned.getMaxHealth() == 36 && respawned.getHealth() == 36,
                "A death copy must reapply the permanent loss and clamp respawn health to its allowed maximum");
        dry(ctx, respawned); tick(respawned, 2000); maximum(ctx, respawned, 36, "Respawn cannot bypass permanent heart loss");
        noAdditionalDamage(ctx, restored); noAdditionalDamage(ctx, respawned); ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-water-exposure")
    public void reconnectBeforeTemporaryEquipmentReturnsDoesNotEraseThePermanentDebt(TestContext ctx) {
        var equipment = new EntityAttributeModifier(Identifier.of("othermod", "equipped_bonus_hearts"), 20,
                EntityAttributeModifier.Operation.ADD_VALUE);
        var original = player(ctx, 20);
        original.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).addTemporaryModifier(equipment);
        original.setHealth(original.getMaxHealth()); wet(ctx, original); tick(original, 950);
        var saved = new NbtCompound(); original.writeCustomDataToNbt(saved);
        var restored = player(ctx, 20); restored.readCustomDataFromNbt(saved); dry(ctx, restored); tick(restored, 2000);
        ctx.assertTrue(restored.getMaxHealth() == 2 && restored.getHealth() == 2,
                "Relogging without temporarily reapplied equipment must not restore any hearts");
        ctx.assertTrue(restored.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).getModifier(equipment.id()) == null,
                "The fixture must model equipment modifiers being absent during player NBT loading");
        restored.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).addTemporaryModifier(equipment);
        tick(restored, 1); maximum(ctx, restored, 2, "Equipment returning must still account for all thirty-eight permanently lost HP");
        tick(restored, 2000); maximum(ctx, restored, 2, "Dry time after equipment restoration still cannot recover capacity");
        ctx.assertTrue(equipment.equals(restored.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).getModifier(equipment.id())),
                "The system must not delete the foreign equipment modifier");
        noAdditionalDamage(ctx, restored); ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-water-exposure")
    public void legacyRecoveryFieldsAreIgnoredWithoutRestoringHeartsOrHealth(TestContext ctx) {
        var original = player(ctx, 20); wet(ctx, original); tick(original, 100);
        var saved = new NbtCompound(); original.writeCustomDataToNbt(saved);
        var legacy = saved.getCompound("HexaUtilsLimboWaterExposure");
        legacy.putFloat("HealthToRestore", 4); legacy.putInt("RecoveryTicks", 39);
        var restored = player(ctx, 20); restored.readCustomDataFromNbt(saved); dry(ctx, restored); tick(restored, 2000);
        ctx.assertTrue(restored.getMaxHealth() == 16 && restored.getHealth() == 16,
                "Old pending healing or recovery intervals must not undo permanent heart loss after migration");
        noAdditionalDamage(ctx, restored); ctx.complete();
    }

    private static int damageNotifications(EmbeddedChannel channel, Player player) {
        channel.runPendingTasks(); channel.flushOutbound();
        int notifications = 0; Object packet;
        while ((packet = channel.readOutbound()) != null)
            if (packet instanceof EntityDamageS2CPacket damage && damage.entityId() == player.getId()) notifications++;
        return notifications;
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-water-exposure")
    public void eachLostHeartSendsOneHitCueWithNoExtraDamageDryHitsOrLastHeartSpam(TestContext ctx) {
        var player = player(ctx, 20);
        var connection = new ClientConnection(NetworkSide.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var data = ConnectedClientData.createDefault(player.getGameProfile(), false);
        player.networkHandler = new ServerPlayNetworkHandler(player.getServer(), connection, player, data);
        try {
            wet(ctx, player); tick(player, 49);
            ctx.assertTrue(damageNotifications(channel, player) == 0, "Contact must not send an early hit cue");
            tick(player, 1); ctx.assertTrue(damageNotifications(channel, player) == 1, "The first lost heart sends one client hit cue");
            ctx.assertTrue(player.getHealth() == 18 && player.getMaxHealth() == 18, "Hit feedback must not subtract extra HP");
            tick(player, 8 * 50);
            ctx.assertTrue(damageNotifications(channel, player) == 8, "Each remaining lost heart sends exactly one cue");
            tick(player, 150);
            ctx.assertTrue(damageNotifications(channel, player) == 0 && player.getHealth() == 2 && player.getMaxHealth() == 2,
                    "The last heart must not generate repeated damage cues or extra health loss");
            dry(ctx, player); tick(player, 2000);
            ctx.assertTrue(damageNotifications(channel, player) == 0 && player.getHealth() == 2 && player.getMaxHealth() == 2,
                    "Dry land produces no hit feedback and does not restore the permanent lost hearts");
            noAdditionalDamage(ctx, player); ctx.complete();
        } finally { channel.finishAndReleaseAll(); }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-water-exposure")
    public void changingDimensionsKeepsTheSamePermanentPlayerPenaltyAndInventory(TestContext ctx) {
        var player = player(ctx, 20); wet(ctx, player); tick(player, 50);
        player.getInventory().setStack(0, new ItemStack(Items.DIAMOND, 3));
        var other = ctx.getWorld().getServer().getWorld(World.NETHER);
        ctx.assertTrue(other != null && other != ctx.getWorld(), "The fixture needs a second loaded dimension");
        player.setServerWorld(other);
        player.setPosition(0, other.getTopY() + 8, 0); tick(player, 2000);
        ctx.assertTrue(player.getMaxHealth() == 18 && player.getHealth() == 18,
                "Leaving the original dimension must never reset permanent heart loss");
        player.setServerWorld(ctx.getWorld()); dry(ctx, player); tick(player, 2000);
        ctx.assertTrue(player.getMaxHealth() == 18 && player.getInventory().getStack(0).isOf(Items.DIAMOND)
                        && player.getInventory().getStack(0).getCount() == 3,
                "Returning dimensions preserves both the heart penalty and unrelated player inventory");
        noAdditionalDamage(ctx, player); ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-water-exposure-events", tickLimit = 65)
    public void registeredServerTickAffectsCreativePlayersButSpectatorsDoNotLoseNewHearts(TestContext ctx) {
        var player = player(ctx, 20);
        var spectator = player(ctx, 20); spectator.spectator = true; wet(ctx, spectator); tick(spectator, 150);
        maximum(ctx, spectator, 20, "Spectators must not accumulate new permanent losses");
        var untouched = player(ctx, 20);
        var connection = new ClientConnection(NetworkSide.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var data = ConnectedClientData.createDefault(player.getGameProfile(), false);
        player.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
        player.changeGameMode(GameMode.CREATIVE);
        ctx.assertTrue(player.isCreative(), "The connected fixture must use the real Creative game mode");
        dry(ctx, player);
        var first = new ChunkPos(ctx.getAbsolutePos(new BlockPos(1, 1, 1)));
        var last = new ChunkPos(ctx.getAbsolutePos(new BlockPos(6, 1, 6)));
        for (int x = first.x; x <= last.x; x++) for (int z = first.z; z <= last.z; z++) ctx.getWorld().setChunkForced(x, z, true);
        ctx.runAtTick(1, () -> wet(ctx, player));
        ctx.runAtTick(50, () -> {
            try { maximum(ctx, player, 20, "Before the fiftieth end-of-server tick there must be no early loss"); }
            catch (RuntimeException | Error failure) {
                player.getServer().getPlayerManager().remove(player); channel.finishAndReleaseAll(); throw failure;
            }
        });
        ctx.runAtTick(51, () -> {
            try {
                maximum(ctx, player, 18, "The registered server event removes a heart from Creative players too");
                maximum(ctx, untouched, 20, "Exposure state must not leak into another dry player's attributes");
                player.spectator = true; tick(player, 150);
                maximum(ctx, player, 18, "Switching to spectator stops new losses without restoring an existing permanent penalty");
                noAdditionalDamage(ctx, player); ctx.complete();
            } finally { player.getServer().getPlayerManager().remove(player); channel.finishAndReleaseAll(); }
        });
    }
}
