package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import dev.matibsc.hexautils.entity.titan.*;
import dev.matibsc.hexautils.registry.ModEntities;
import dev.matibsc.hexautils.registry.ModItems;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.packet.s2c.play.EntityTrackerUpdateS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import java.util.UUID;

/** Real server impacts and shared geometry used by client VFX, isolated from production. */
public final class TitanCombatGameTests implements FabricGameTest {
    private static void deliverTracking(TestContext ctx, LimboTitanEntity source, LimboTitanEntity... observers) {
        var entries = source.getDataTracker().getDirtyEntries();
        ctx.assertTrue(entries != null && !entries.isEmpty(), "Attack changes must produce actual entity tracking updates");
        var packet = new EntityTrackerUpdateS2CPacket(source.getId(), entries);
        var buffer = new RegistryByteBuf(Unpooled.buffer(), ctx.getWorld().getRegistryManager());
        try {
            EntityTrackerUpdateS2CPacket.CODEC.encode(buffer, packet);
            for (var observer : observers) {
                buffer.readerIndex(0);
                var received = EntityTrackerUpdateS2CPacket.CODEC.decode(buffer);
                ctx.assertTrue(received.id() == source.getId(), "Tracking packets retain the server entity identity");
                observer.getDataTracker().writeUpdatedEntries(received.trackedValues());
            }
        } finally { buffer.release(); }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-tracking")
    public void observersDecodeIdenticalWaveAnimationHealthAndCancellation(TestContext ctx) {
        var boss = ctx.spawnEntity(ModEntities.LIMBO_TITAN, new BlockPos(3, 2, 3));
        boss.setPosition(ctx.getAbsolute(new Vec3d(3.125, 2.25, 3.875)));
        boss.setYaw(117);
        if (boss.isTargeting()) boss.toggleTargeting();
        var one = ModEntities.LIMBO_TITAN.create(ctx.getWorld());
        var two = ModEntities.LIMBO_TITAN.create(ctx.getWorld());
        boss.adjustHealth(-1);
        boss.settings().setPunch(24, 2.2, 48);
        ctx.assertTrue(boss.combat().startPunch(), "A manual attack produces a new tracking revision");
        deliverTracking(ctx, boss, one, two);
        for (var observer : new LimboTitanEntity[]{one, two}) {
            ctx.assertTrue(observer.visualAttack() == boss.visualAttack() && observer.attackStart() == boss.attackStart()
                            && observer.attackRevision() == boss.attackRevision() && observer.attackSeed() == boss.attackSeed()
                            && observer.attackYaw() == boss.attackYaw() && observer.attackSpeed() == boss.attackSpeed()
                            && observer.attackRadius() == boss.attackRadius() && observer.attackOrigin().equals(boss.attackOrigin())
                            && observer.effectiveHealthFraction() == boss.effectiveHealthFraction(),
                    "Two observers must decode exactly the same authoritative position, timing, geometry and life snapshot");
            ctx.assertTrue(observer.animationName().equals("meteorite_attack"),
                    "Tracking begins the supplied punch animation, including for a newly observing client");
        }
        boss.stopTasks();
        deliverTracking(ctx, boss, one, two);
        ctx.assertTrue(one.visualAttack() == TitanCombat.NONE && two.visualAttack() == TitanCombat.NONE
                        && one.attackRevision() == boss.attackRevision() && two.attackRevision() == boss.attackRevision(),
                "Cancellation must reach every observer and clear their previous VFX snapshot");
        boss.discard(); ctx.complete();
    }

    private static Box footprint(Vec3d position) {
        return new Box(position.x - 0.3, position.y, position.z - 0.3,
                position.x + 0.3, position.y + 1.8, position.z + 0.3);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-wave-geometry")
    public void punchSweepsItsFullFrontalSectorWithoutRearOrOldRadiusHits(TestContext ctx) {
        Vec3d origin = new Vec3d(0, 2, 0);
        for (float yaw : new float[]{0, 90, -90, 179}) {
            Vec3d ahead = origin.add(TitanWaveGeometry.direction(yaw, 0).multiply(24));
            Vec3d behind = origin.subtract(TitanWaveGeometry.direction(yaw, 0).multiply(24));
            Vec3d side = origin.add(TitanWaveGeometry.direction(yaw, 0.75).multiply(24));
            ctx.assertTrue(TitanWaveGeometry.touches(TitanCombat.PUNCH, origin, yaw, 418,
                    22, 28, footprint(ahead)), "Fast fronts must sweep distant players without skipping them");
            ctx.assertTrue(TitanWaveGeometry.touches(TitanCombat.PUNCH, origin, yaw, 418,
                    22, 28, footprint(side)), "The entire fan, including its sides, must inflict hits");
            ctx.assertTrue(!TitanWaveGeometry.touches(TitanCombat.PUNCH, origin, yaw, 418,
                    0, 30, footprint(behind)), "Punch must never affect the rear of the Titan");
            ctx.assertTrue(!TitanWaveGeometry.touches(TitanCombat.PUNCH, origin, yaw, 418,
                    28, 32, footprint(ahead)), "Players behind the advancing front must not be hit again");
            ctx.assertTrue(!TitanWaveGeometry.touches(TitanCombat.PUNCH, origin, yaw, 418,
                    22, 28, footprint(ahead.add(0, 8, 0))), "The contact must also respect vertical separation");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-wave-geometry")
    public void jumpFrontIsRadialDelayedAndDeterministicAcrossClients(TestContext ctx) {
        Vec3d origin = new Vec3d(12, 7, -4);
        ctx.assertTrue(TitanWaveGeometry.JUMP_IMPACT_TICK == (int)Math.ceil(3.38 * 20),
                "The jump impact must occur on the first server tick at 3.38 seconds");
        ctx.assertTrue(TitanWaveGeometry.radius(TitanCombat.JUMP, 67.99, 1.5, 40) == 0,
                "There must be no expanding front before the animation's impact");
        ctx.assertTrue(TitanWaveGeometry.radius(TitanCombat.JUMP, 70, 1.5, 40) == 3,
                "The radial wave must expand gradually after the impact");
        for (int index = 0; index < 16; index++) {
            double angle = index * Math.PI / 8;
            Vec3d position = origin.add(TitanWaveGeometry.direction(0, angle).multiply(19));
            ctx.assertTrue(TitanWaveGeometry.touches(TitanCombat.JUMP, origin, 0, 733,
                    17, 22, footprint(position)), "Jump must sweep players on every side");
            double edge = TitanWaveGeometry.edgeRadius(TitanCombat.JUMP, 24, angle, 733);
            ctx.assertTrue(edge >= 24 * 0.89 && edge <= 24,
                    "Turbulent edges must stay within the shared authoritative radius");
            ctx.assertTrue(edge == TitanWaveGeometry.edgeRadius(TitanCombat.JUMP, 24, angle, 733),
                    "Observers and the server must reconstruct exactly the same edge");
        }
        ctx.assertTrue(!TitanWaveGeometry.touches(TitanCombat.JUMP, origin, 0, 733, 20, 19, footprint(origin)),
                "Invalid decreasing radii cannot create a contact");
        ctx.complete();
    }

    private static LimboTitanEntity titan(TestContext ctx) {
        ChunkPos first = new ChunkPos(ctx.getAbsolutePos(new BlockPos(-12, 1, -12)));
        ChunkPos last = new ChunkPos(ctx.getAbsolutePos(new BlockPos(16, 1, 16)));
        for (int x = first.x; x <= last.x; x++) for (int z = first.z; z <= last.z; z++)
            ctx.getWorld().setChunkForced(x, z, true);
        for (int x = -12; x <= 16; x++) for (int z = -12; z <= 16; z++) {
            ctx.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y < 12; y++) ctx.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        var boss = ctx.spawnEntity(ModEntities.LIMBO_TITAN, new BlockPos(2, 2, 2));
        boss.setPosition(ctx.getAbsolute(new Vec3d(2.5, 2, 2.5)));
        boss.setYaw(0);
        if (boss.isTargeting()) boss.toggleTargeting();
        return boss;
    }

    private static ServerPlayerEntity player(TestContext ctx, LimboTitanEntity titan, double dx, double dz) {
        UUID id = UUID.randomUUID();
        var data = ConnectedClientData.createDefault(new GameProfile(id, "titan-" + id.toString().substring(0, 8)), false);
        var player = new ServerPlayerEntity(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions());
        var connection = new ClientConnection(NetworkSide.SERVERBOUND);
        new EmbeddedChannel(connection);
        player.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
        player.changeGameMode(GameMode.SURVIVAL);
        Vec3d position = titan.getPos().add(dx, 0, dz);
        player.teleport(ctx.getWorld(), position.x, position.y, position.z, 0, 0);
        player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(100);
        player.setHealth(100);
        player.setVelocity(Vec3d.ZERO);
        return player;
    }

    private static void cleanup(ServerPlayerEntity... players) {
        for (var player : players) player.getServer().getPlayerManager().remove(player);
    }
    private static void at(TestContext ctx, long tick, Runnable action, ServerPlayerEntity... players) {
        ctx.runAtTick(tick, () -> {
            try { action.run(); }
            catch (RuntimeException | Error failure) { cleanup(players); throw failure; }
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-stats", tickLimit = 30)
    public void upgradedTitanStatsApplyOnceAndPreserveSavedHealthFraction(TestContext ctx) {
        var boss = ModEntities.LIMBO_TITAN.create(ctx.getWorld());
        ctx.assertTrue(boss.effectiveMaxHealth() == 2400 && boss.effectiveHealth() == 2400
                        && boss.settings().rollDamage == 28 && boss.settings().punchDamage == 27,
                "Fresh Titans have doubled life and the requested Roll and Punch damage");
        var tag = new NbtCompound(); boss.writeCustomDataToNbt(tag);
        tag.putInt("TitanSchemaVersion", 1); tag.putDouble("TitanMaxHealth", 1200); tag.putDouble("TitanHealth", 600);
        var oldSettings = tag.getCompound("TitanSettings");
        oldSettings.putDouble("RollDamage", 14); oldSettings.putDouble("PunchDamage", 18);
        boss.readCustomDataFromNbt(tag);
        ctx.assertTrue(boss.effectiveMaxHealth() == 2400 && boss.effectiveHealth() == 1200
                        && boss.settings().rollDamage == 28 && boss.settings().punchDamage == 27,
                "Existing Titans upgrade once, retain their life fraction and receive the new default damage");
        var saved = new NbtCompound(); boss.writeCustomDataToNbt(saved);
        var restored = ModEntities.LIMBO_TITAN.create(ctx.getWorld()); restored.readCustomDataFromNbt(saved);
        ctx.assertTrue(restored.effectiveMaxHealth() == 2400 && restored.effectiveHealth() == 1200,
                "Reloading an upgraded Titan cannot multiply its health again");
        oldSettings.putDouble("RollDamage", 32); oldSettings.putDouble("PunchDamage", 41);
        restored.readCustomDataFromNbt(tag);
        ctx.assertTrue(restored.settings().rollDamage == 32 && restored.settings().punchDamage == 41,
                "Previously customized attack settings remain configured by their administrator");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-stats", tickLimit = 30)
    public void registeredHostileEggStatsResistanceAndSettingsPersist(TestContext ctx) {
        var boss = titan(ctx);
        ctx.assertTrue(boss instanceof HostileEntity && ModItems.LIMBO_TITAN_SPAWN_EGG != null,
                "The Titan must be registered as hostile and have its registered spawn egg");
        ctx.assertTrue(Registries.ITEM.getId(ModItems.LIMBO_TITAN_SPAWN_EGG).getPath().equals("limbo_titan_spawn_egg"),
                "The creative egg must use the Titan registration");
        double maximum = boss.effectiveMaxHealth();
        ctx.assertTrue(boss.resistancePercent() == 0 && maximum >= 500, "Boss starts healthy and without resistance");
        boss.adjustHealth(-1);
        ctx.assertTrue(Math.abs(boss.effectiveHealth() - maximum * 0.95) < 0.01, "Health changes in five percent steps");
        boss.adjustHealth(1);
        ctx.assertTrue(Math.abs(boss.effectiveHealth() - maximum) < 0.01, "Health plus restores one step");
        for (int step = 0; step < 10; step++) boss.adjustResistance(1);
        boss.damage(boss.getDamageSources().generic(), 100);
        ctx.assertTrue(Math.abs(boss.effectiveHealth() - (maximum - 50)) < 0.1, "Fifty percent resistance mitigates real damage");
        ctx.assertTrue(boss.settings().setRoll(23, 1.3) && boss.settings().setPunch(37, 2.2, 48)
                        && boss.settings().setJump(31, 1.7), "Valid controls must update the boss");
        ctx.assertTrue(!boss.settings().setPunch(Double.NaN, 2, 48) && boss.settings().punchDamage == 37
                        && boss.settings().punchSpeed == 2.2 && boss.settings().punchRange == 48,
                "Invalid settings must leave all existing values intact");
        boss.toggleDefending();
        var tag = new NbtCompound(); boss.writeCustomDataToNbt(tag);
        var restored = ModEntities.LIMBO_TITAN.create(ctx.getWorld()); restored.readCustomDataFromNbt(tag);
        ctx.assertTrue(Math.abs(restored.effectiveHealth() - boss.effectiveHealth()) < 0.01
                        && restored.resistancePercent() == 50 && restored.isDefending()
                        && restored.settings().rollDamage == 23 && restored.settings().rollSpeed == 1.3
                        && restored.settings().punchRange == 48 && restored.settings().jumpDamage == 31,
                "Life, resistance, control flags and all attack settings survive save/load");
        boss.discard();
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-roll-state", tickLimit = 95)
    public void rollWaitsForTransformationCurvesAndCancelsCleanly(TestContext ctx) {
        var boss = titan(ctx);
        Vec3d origin = boss.getPos();
        ctx.assertTrue(boss.combat().toggleRoll(), "Roll can start manually without an eligible player");
        ctx.assertTrue(!boss.combat().startPunch() && !boss.combat().startJump(), "Incompatible abilities cannot overlap Roll");
        at(ctx, 36, () -> ctx.assertTrue(boss.getPos().squaredDistanceTo(origin) < 0.1
                && !boss.combat().physicallyRolling(), "The supplied roll_1 transformation must finish before moving"));
        final float[] yaw = {0};
        at(ctx, 48, () -> {
            ctx.assertTrue(boss.combat().physicallyRolling() && boss.getPos().squaredDistanceTo(origin) > 0.1,
                    "Roll begins real terrain movement after roll_1");
            yaw[0] = boss.getYaw();
        });
        at(ctx, 62, () -> {
            ctx.assertTrue(boss.combat().rolling() && Math.abs(boss.getYaw() - yaw[0]) > 1,
                    "The persistent trajectory must keep curving, rather than chasing straight ahead");
            ctx.assertTrue(boss.combat().toggleRoll() && !boss.combat().active(), "Pressing Roll again cancels it");
            ctx.assertTrue(boss.getVelocity().horizontalLengthSquared() < 0.0001, "Cancellation clears rolling velocity");
            ctx.assertTrue(boss.combat().startJump(), "Normal ability control recovers after rolling");
            boss.stopTasks();
            ctx.assertTrue(!boss.combat().active() && boss.visualAttack() == TitanCombat.NONE,
                    "Stop Tasks cancels the new ability and its synchronized visual state");
            boss.discard(); ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-roll-contact", tickLimit = 900)
    public void rollMakesSpacedRealContactsAndAllowsAPlayerToMoveOut(TestContext ctx) {
        var boss = titan(ctx);
        boss.setAiDisabled(true);
        // Enough clear terrain for broad orbits, including when the player moves away.
        ChunkPos first = new ChunkPos(ctx.getAbsolutePos(new BlockPos(-24, 1, -24)));
        ChunkPos last = new ChunkPos(ctx.getAbsolutePos(new BlockPos(28, 1, 28)));
        for (int x = first.x; x <= last.x; x++) for (int z = first.z; z <= last.z; z++)
            ctx.getWorld().setChunkForced(x, z, true);
        for (int x = -24; x <= 28; x++) for (int z = -24; z <= 28; z++) {
            ctx.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y < 12; y++) ctx.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        var victim = player(ctx, boss, 0, 6);
        ctx.assertTrue(!boss.getBoundingBox().intersects(victim.getBoundingBox()),
                "The stationary player starts outside the Titan's body");
        boss.settings().setRoll(14, 0.8);
        at(ctx, 66, () -> {
            // Use one repeatable steering seed, while retaining real goals, collisions and damage.
            boss.getRandom().setSeed(0x71A7L);
            ctx.assertTrue(boss.combat().toggleRoll() && boss.animationName().equals("roll_1"),
                    "Roll begins its transformation after vanilla login protection expires");
        }, victim);
        at(ctx, 104, () -> ctx.assertTrue(victim.getHealth() == 100 && boss.animationName().equals("roll_1"),
                "The transformation must not produce movement contact damage"), victim);
        at(ctx, 108, () -> ctx.assertTrue(boss.animationName().equals("roll_2") && boss.combat().physicallyRolling(),
                "The actual rolling animation starts after the complete introduction"), victim);

        float[] previousHealth = {100};
        int[] hits = {0}, lastHit = {-100}, escapeStarted = {-1};
        Vec3d[] escapeDirection = {Vec3d.ZERO}, escapeOrigin = {Vec3d.ZERO}, previousPosition = {null};
        for (int tick = 109; tick <= 860; tick++) {
            final int checkTick = tick;
            at(ctx, tick, () -> {
                String details = " [tick=" + checkTick + ", hp=" + victim.getHealth() + ", hits=" + hits[0]
                        + ", player=" + victim.getPos() + ", boss=" + boss.getPos() + ", age=" + boss.attackAge(0) + "]";
                ctx.assertTrue(victim.isAlive() && boss.combat().rolling(),
                        "Roll remains active while a live player is testing its contacts" + details);
                if (victim.getHealth() < previousHealth[0] - 0.01f) {
                    ctx.assertTrue(Math.abs(previousHealth[0] - victim.getHealth() - 14) < 0.01,
                            "A real rolling contact deals the configured damage exactly once" + details);
                    ctx.assertTrue(checkTick - lastHit[0] >= 18,
                            "Continuous contact cannot cause damage every server tick" + details);
                    lastHit[0] = checkTick;
                    hits[0]++;
                    if (hits[0] == 2) {
                        escapeStarted[0] = checkTick;
                        escapeOrigin[0] = victim.getPos();
                        Vec3d heading = TitanWaveGeometry.direction(boss.getYaw(), 0);
                        Vec3d lateral = new Vec3d(-heading.z, 0, heading.x);
                        if (lateral.dotProduct(victim.getPos().subtract(boss.getPos())) < 0) lateral = lateral.negate();
                        escapeDirection[0] = lateral.multiply(0.4);
                    }
                }
                previousHealth[0] = victim.getHealth();
                ctx.assertTrue(victim.getVehicle() == null, "Rolling cannot attach or mount its victim" + details);
                if (escapeStarted[0] >= 0) {
                    if (previousPosition[0] != null)
                        ctx.assertTrue(victim.getPos().squaredDistanceTo(previousPosition[0]) < 0.01,
                                "The next server tick cannot pull an escaping player back to the boss" + details);
                    // Ordinary collision-aware walking steps stand in for a client's movement packets.
                    victim.setVelocity(escapeDirection[0]);
                    Vec3d before = victim.getPos();
                    victim.move(net.minecraft.entity.MovementType.SELF, escapeDirection[0]);
                    ctx.assertTrue(victim.getPos().subtract(before).horizontalLength() > 0.39,
                            "The player retains control of sideways movement while Roll is active" + details);
                    previousPosition[0] = victim.getPos();
                    if (checkTick - escapeStarted[0] >= 12) {
                        ctx.assertTrue(victim.getPos().subtract(escapeOrigin[0]).horizontalLength() > 4.7
                                        && !boss.getBoundingBox().expand(0.15).intersects(victim.getBoundingBox()),
                                "A player can escape the rolling body through ordinary movement" + details);
                        boss.stopTasks(); cleanup(victim); boss.discard(); ctx.complete();
                    }
                } else if (checkTick == 860) {
                    cleanup(victim); boss.stopTasks(); boss.discard();
                    ctx.throwGameTestException("Curved Roll must actually reach the nearby player for repeated spaced impacts" + details);
                }
            }, victim);
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-punch-contact", tickLimit = 185)
    public void punchHitsDistantFrontOnceAndLeavesRearUntouched(TestContext ctx) {
        var boss = titan(ctx);
        var ahead = player(ctx, boss, 0, 10);
        var rear = player(ctx, boss, 0, -10);
        boss.setAiDisabled(true);
        ctx.assertTrue(boss.settings().punchDamage == 27, "Default Punch damage is fifty percent above eighteen");
        // Real connecting players receive vanilla's sixty-tick login protection.
        at(ctx, 66, () -> ctx.assertTrue(boss.combat().startPunch(), "Punch starts on the selected entity"), ahead, rear);
        at(ctx, 104, () -> ctx.assertTrue(ahead.getHealth() == 100 && rear.getHealth() == 100,
                "There must be no damage during the punch windup"), ahead, rear);
        at(ctx, 123, () -> {
            ctx.assertTrue(Math.abs(ahead.getHealth() - 73) < 0.01,
                    "The advancing front damages a distant player once [health=" + ahead.getHealth()
                            + ", player=" + ahead.getPos() + ", origin=" + boss.attackOrigin()
                            + ", yaw=" + boss.attackYaw() + ", age=" + boss.attackAge(0)
                            + ", active=" + boss.combat().active() + ", rearHp=" + rear.getHealth() + "]");
            ctx.assertTrue(rear.getHealth() == 100, "Punch never damages players behind the boss");
            ctx.assertTrue(ahead.getVelocity().horizontalLength() > 2.4 && ahead.getVelocity().z > 0,
                    "An accepted hit applies the large outward synchronized impulse");
        }, ahead, rear);
        at(ctx, 149, () -> {
            ctx.assertTrue(ahead.getHealth() >= 73 && rear.getHealth() == 100,
                    "The same wave cannot deal damage every tick");
            ctx.assertTrue(!boss.combat().active(), "Punch returns to normal controls after the front completes");
            cleanup(ahead, rear); boss.discard(); ctx.complete();
        }, ahead, rear);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-jump-contact", tickLimit = 125)
    public void jumpWaitsUntil338AndLaunchesPlayersOnlyWhenFrontArrives(TestContext ctx) {
        var boss = titan(ctx);
        var east = player(ctx, boss, 8, 0);
        var west = player(ctx, boss, -8, 0);
        boss.settings().setJump(18, 1.5);
        ctx.assertTrue(boss.combat().startJump(), "Jump begins its supplied animation");
        at(ctx, 67, () -> ctx.assertTrue(east.getHealth() == 100 && west.getHealth() == 100,
                "The boss must not damage by mere proximity before the 3.38-second landing"), east, west);
        at(ctx, 78, () -> {
            ctx.assertTrue(east.getHealth() < 100 && west.getHealth() < 100,
                    "The moving radial front reaches players on both sides");
            ctx.assertTrue(east.getVelocity().y >= 1.69 && west.getVelocity().y >= 1.69
                            && east.getVelocity().x > 0.9 && west.getVelocity().x < -0.9,
                    "Wave contacts apply the intended upward and outward impulses");
        }, east, west);
        at(ctx, 111, () -> {
            ctx.assertTrue(east.getHealth() >= 82 && west.getHealth() >= 82 && !boss.combat().active(),
                    "Each wave has only one hit per player and clears after its full expansion");
            cleanup(east, west); boss.discard(); ctx.complete();
        }, east, west);
    }
}
