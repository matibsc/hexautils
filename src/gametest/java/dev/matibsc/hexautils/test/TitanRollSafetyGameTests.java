package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import dev.matibsc.hexautils.registry.ModEntities;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Real rolling movement against terrain, including complete swept footprints at maximum speed. */
public final class TitanRollSafetyGameTests implements FabricGameTest {
    private static final class Admin extends ServerPlayerEntity {
        int titanDamageAttempts;
        Admin(TestContext ctx, ConnectedClientData data) {
            super(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions());
        }
        @Override protected int getPermissionLevel() { return 2; }
        @Override public boolean damage(DamageSource source, float amount) {
            if (source.getAttacker() instanceof LimboTitanEntity) titanDamageAttempts++;
            return super.damage(source, amount);
        }
    }

    private static final class Arena implements AutoCloseable {
        final TestContext ctx;
        final LimboTitanEntity titan;
        final Vec3d origin;
        final List<Admin> admins = new ArrayList<>();
        final List<EmbeddedChannel> channels = new ArrayList<>();
        boolean closed;
        Arena(TestContext ctx, int radius) {
            this.ctx = ctx;
            ChunkPos first = new ChunkPos(ctx.getAbsolutePos(new BlockPos(-radius, 1, -radius)));
            ChunkPos last = new ChunkPos(ctx.getAbsolutePos(new BlockPos(radius, 1, radius)));
            for (int x = first.x; x <= last.x; x++) for (int z = first.z; z <= last.z; z++)
                ctx.getWorld().setChunkForced(x, z, true);
            for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
                ctx.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
                for (int y = 2; y <= 13; y++) ctx.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
                ctx.setBlockState(new BlockPos(x, 4, z), Blocks.STONE);
            }
            titan = ctx.spawnEntity(ModEntities.LIMBO_TITAN, new BlockPos(4, 5, 4));
            titan.setPosition(ctx.getAbsolute(new Vec3d(4.5, 5, 4.5)));
            titan.setYaw(0);
            titan.setAiDisabled(true);
            if (titan.isTargeting()) titan.toggleTargeting();
            titan.getRandom().setSeed(0x71A7L);
            titan.settings().setRoll(titan.settings().rollDamage, 2);
            origin = titan.getPos();
        }
        void removePlatform(int x, int z) { ctx.setBlockState(new BlockPos(x, 4, z), Blocks.AIR); }
        void start() { ctx.assertTrue(titan.combat().toggleRoll(), "The existing Roll must activate on the terrain fixture"); }
        void at(long tick, Runnable action) {
            ctx.runAtTick(tick, () -> {
                try { action.run(); }
                catch (RuntimeException | Error error) { close(); throw error; }
            });
        }
        Admin admin(Vec3d position) {
            var data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(),
                    "troll" + UUID.randomUUID().toString().substring(0, 8)), false);
            var admin = new Admin(ctx, data);
            var connection = new ClientConnection(NetworkSide.SERVERBOUND);
            channels.add(new EmbeddedChannel(connection));
            admin.getServer().getPlayerManager().onPlayerConnect(connection, admin, data);
            admins.add(admin);
            admin.changeGameMode(GameMode.CREATIVE);
            admin.teleport(ctx.getWorld(), position.x, position.y, position.z, 0, 0);
            return admin;
        }
        void complete() { close(); ctx.complete(); }
        @Override public void close() {
            if (closed) return;
            closed = true;
            titan.discard();
            for (var admin : admins) admin.getServer().getPlayerManager().remove(admin);
            for (var channel : channels) channel.finishAndReleaseAll();
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-roll-three-block-edge", tickLimit = 150)
    public void maximumSpeedBrakesAndTurnsBeforeAThreeBlockCliff(TestContext ctx) {
        var arena = new Arena(ctx, 30);
        for (int x = -30; x <= 30; x++) for (int z = 10; z <= 30; z++) arena.removePlatform(x, z);
        var border = ctx.getAbsolute(new Vec3d(0, 0, 10)).z;
        arena.start();
        for (int tick = 40; tick <= 140; tick++) arena.at(tick, () -> {
            ctx.assertTrue(arena.titan.getY() >= arena.origin.y - 0.1
                            && arena.titan.getBoundingBox().maxZ <= border + 0.0001,
                    "A maximum-speed swept body must not advance any part of its footprint over a three-block cliff");
            ctx.assertTrue(arena.titan.combat().rolling(), "Avoidance must retain Roll instead of canceling the ability");
        });
        arena.at(141, () -> {
            ctx.assertTrue(arena.titan.getPos().subtract(arena.origin).horizontalLength() > 1,
                    "A cliff must cause supported steering, rather than permanently freezing the boss");
            arena.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-roll-diagonal-edge", tickLimit = 135)
    public void diagonalLeadingCornersCannotCrossDeepSteps(TestContext ctx) {
        var arena = new Arena(ctx, 24);
        for (int x = -24; x <= 24; x++) for (int z = -24; z <= 24; z++)
            if (x + z >= 18) arena.removePlatform(x, z);
        arena.titan.setYaw(-45);
        Vec3d base = ctx.getAbsolute(Vec3d.ZERO);
        arena.start();
        for (int tick = 40; tick <= 125; tick++) {
            final int checkTick = tick;
            arena.at(tick, () -> {
                Box box = arena.titan.getBoundingBox().offset(base.negate());
                // Only these cells contain the constructed cliff; adjacent fixtures can have solid terrain.
                for (int x = Math.max(-24, (int)Math.floor(box.minX + 0.00001));
                        x <= Math.min(24, (int)Math.floor(box.maxX - 0.00001)); x++)
                    for (int z = Math.max(-24, (int)Math.floor(box.minZ + 0.00001));
                            z <= Math.min(24, (int)Math.floor(box.maxZ - 0.00001)); z++)
                        ctx.assertTrue(x + z < 18,
                                "The diagonal sweep must include all leading corners [tick=" + checkTick + ", cell=" + x + "," + z + "]");
                ctx.assertTrue(arena.titan.getY() >= arena.origin.y - 0.1 && arena.titan.combat().rolling(),
                        "Diagonal obstacle avoidance must preserve altitude and the Roll state");
            });
        }
        arena.at(126, arena::complete);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-roll-narrow-hole", tickLimit = 135)
    public void fullFootprintDetectsADeepOneBlockHoleAtMaximumSpeed(TestContext ctx) {
        var arena = new Arena(ctx, 24);
        arena.removePlatform(5, 8);
        Vec3d hole = ctx.getAbsolute(new Vec3d(5, 0, 8));
        arena.start();
        for (int tick = 40; tick <= 125; tick++) arena.at(tick, () -> {
            Box box = arena.titan.getBoundingBox();
            boolean crosses = box.minX < hole.x + 1 - 0.00001 && box.maxX > hole.x + 0.00001
                    && box.minZ < hole.z + 1 - 0.00001 && box.maxZ > hole.z + 0.00001;
            ctx.assertTrue(!crosses, "The server must sweep interior footprint cells, including a one-block deep hole");
            ctx.assertTrue(arena.titan.combat().rolling(), "A narrow hole must steer the existing Roll");
        });
        arena.at(126, arena::complete);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-roll-two-block-step", tickLimit = 165)
    public void aTwoBlockDescentRemainsTraversable(TestContext ctx) {
        var arena = new Arena(ctx, 30);
        for (int x = -30; x <= 30; x++) for (int z = 8; z <= 30; z++) {
            arena.removePlatform(x, z);
            ctx.setBlockState(new BlockPos(x, 2, z), Blocks.STONE);
        }
        arena.titan.settings().setRoll(14, 1.2);
        arena.start();
        boolean[] descended = {false};
        for (int tick = 40; tick <= 155; tick++) arena.at(tick, () -> {
            if (arena.titan.getY() < arena.origin.y - 1) descended[0] = true;
            ctx.assertTrue(arena.titan.getY() >= arena.origin.y - 2.1 && arena.titan.combat().rolling(),
                    "Safe smaller steps remain normal collision-aware rolling terrain");
        });
        arena.at(156, () -> {
            ctx.assertTrue(descended[0], "The three-block threshold must not reject an ordinary two-block descent");
            arena.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-roll-no-route", tickLimit = 145)
    public void noSupportedRouteStopsThrustAndResumesWhenTerrainBecomesSafe(TestContext ctx) {
        var arena = new Arena(ctx, 20);
        for (int x = -20; x <= 20; x++) for (int z = -20; z <= 20; z++)
            if (x < 3 || x > 6 || z < 3 || z > 6) arena.removePlatform(x, z);
        arena.titan.setPosition(ctx.getAbsolute(new Vec3d(5, 5, 5)));
        Vec3d initial = arena.titan.getPos();
        arena.start();
        for (int tick = 40; tick <= 95; tick++) arena.at(tick, () -> ctx.assertTrue(
                arena.titan.getPos().subtract(initial).horizontalLengthSquared() < 0.0001
                        && arena.titan.getVelocity().horizontalLengthSquared() < 0.0001
                        && arena.titan.combat().rolling(),
                "Without a supported escape, Roll must hold horizontal movement and retain its animation/state"));
        arena.at(96, () -> {
            for (int x = -20; x <= 20; x++) for (int z = -20; z <= 20; z++)
                ctx.setBlockState(new BlockPos(x, 4, z), Blocks.STONE);
        });
        arena.at(130, () -> {
            ctx.assertTrue(arena.titan.getPos().subtract(initial).horizontalLength() > 2 && arena.titan.combat().rolling(),
                    "A held Roll must reconsider safety and resume when a supported route becomes available");
            arena.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-roll-admin-follow", tickLimit = 250)
    public void creativeWalkOrdersKeepRollRetargetImmediatelyAndClearNormally(TestContext ctx) {
        var arena = new Arena(ctx, 48);
        arena.titan.settings().setRoll(14, 1);
        var admin = arena.admin(arena.origin.add(0, 0, 22));
        var other = arena.admin(arena.origin.add(0, 0, -22));
        arena.start();
        long started = arena.titan.attackStart();
        double[] firstDistance = {0}, secondDistance = {0};
        float[] clearYaw = {0};
        arena.at(45, () -> {
            arena.titan.walkTo(admin);
            firstDistance[0] = arena.titan.distanceTo(admin);
            ctx.assertTrue(arena.titan.combat().rolling() && arena.titan.attackStart() == started,
                    "Walk to Admin during Roll must retain the running ability and its original animation time");
        });
        arena.at(100, () -> {
            ctx.assertTrue(arena.titan.distanceTo(admin) < firstDistance[0] - 3,
                    "A creative administrator must steer curved rolling movement despite being excluded from combat targets");
            Vec3d destination = arena.titan.getPos().add(0, 0, -24);
            other.teleport(ctx.getWorld(), destination.x, destination.y, destination.z, 0, 0);
            arena.titan.walkTo(other);
            secondDistance[0] = arena.titan.distanceTo(other);
            ctx.assertTrue(arena.titan.combat().rolling() && arena.titan.attackStart() == started,
                    "Changing the order cannot restart or cancel Roll");
        });
        arena.at(160, () -> {
            ctx.assertTrue(arena.titan.distanceTo(other) < secondDistance[0] - 3,
                    "Changing the selected administrator must discard the previous steering target");
            arena.titan.clearWalk();
            ctx.assertTrue(arena.titan.walkTarget() == null && arena.titan.combat().rolling(),
                    "Clear Walk Pos must return to ordinary rolling without canceling the animation");
        });
        arena.at(164, () -> clearYaw[0] = arena.titan.getYaw());
        arena.at(184, () -> {
            double turn = Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(arena.titan.getYaw() - clearYaw[0]));
            ctx.assertTrue(turn > 45 && turn < 60,
                    "With no survival target and no walk order, normal free circular steering must replace the old administrator chase");
            Vec3d overlap = arena.titan.getPos();
            admin.teleport(ctx.getWorld(), overlap.x, overlap.y, overlap.z, 0, 0);
            arena.titan.walkTo(admin);
        });
        arena.at(210, () -> {
            ctx.assertTrue(admin.titanDamageAttempts == 0 && other.titanDamageAttempts == 0,
                    "Following creative administrators must not even attempt rolling contact damage on them");
            admin.changeGameMode(GameMode.SPECTATOR);
        });
        arena.at(212, () -> {
            ctx.assertTrue(admin.getUuid().equals(arena.titan.walkTarget()) && arena.titan.combat().rolling(),
                    "An explicit spectator follow order is a destination, while contact damage still excludes spectators");
            arena.titan.walkTo(other);
            ctx.assertTrue(other.getUuid().equals(arena.titan.walkTarget()) && arena.titan.combat().rolling(),
                    "A valid creative administrator remains an allowed replacement order");
            Vec3d tooFar = arena.titan.getPos().add(300, 180, 0);
            other.teleport(ctx.getWorld(), tooFar.x, tooFar.y, tooFar.z, 0, 0);
        });
        arena.at(215, () -> {
            ctx.assertTrue(other.getUuid().equals(arena.titan.walkTarget()) && arena.titan.combat().rolling(),
                    "An explicit online-player order must survive long distances and large height differences");
            other.getServer().getPlayerManager().remove(other);
            arena.admins.remove(other);
        });
        arena.at(218, () -> {
            ctx.assertTrue(arena.titan.walkTarget() == null && arena.titan.combat().rolling(),
                    "A disconnected destination must clear the stale order while retaining Roll");
            arena.titan.stopTasks();
            ctx.assertTrue(!arena.titan.combat().rolling() && arena.titan.walkTarget() == null,
                    "Existing Stop Tasks must still cancel Roll and its walk order cleanly");
            arena.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-roll-brief-carry", tickLimit = 150)
    public void doubledContactDamageBrieflyCarriesWithoutRestartingItsWindowOrMovingThePlayer(TestContext ctx) {
        var arena = new Arena(ctx, 30);
        ctx.assertTrue(arena.titan.settings().rollDamage == 28, "Default rolling contact damage must be twice the original fourteen");
        arena.titan.settings().setRoll(28, 0.8);
        var guide = arena.admin(arena.origin.add(0, 0, 100));
        var victim = arena.admin(arena.origin.add(0, 0, 12));
        victim.changeGameMode(GameMode.SURVIVAL);
        victim.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(100);
        victim.setHealth(100);
        arena.at(66, () -> { arena.start(); arena.titan.walkTo(guide); });
        arena.at(105, () -> victim.setPosition(arena.titan.getPos()));
        int[] firstHit = {-1}, pulses = {0};
        Vec3d[] expectedPosition = {null};
        Vec3d[] previousBossPosition = {arena.titan.getPos()};
        for (int tick = 106; tick <= 140; tick++) {
            final int checkTick = tick;
            arena.at(tick, () -> {
                Vec3d movement = arena.titan.getPos().subtract(previousBossPosition[0]).multiply(1, 0, 1);
                previousBossPosition[0] = arena.titan.getPos();
                if (firstHit[0] < 0 && victim.getHealth() < 100) {
                    firstHit[0] = checkTick;
                    ctx.assertTrue(victim.getHealth() == 72, "The first accepted contact must deal exactly twenty-eight damage");
                }
                if (firstHit[0] >= 0) {
                    int age = checkTick - firstHit[0];
                    ctx.assertTrue(victim.getHealth() == 72 && victim.getVehicle() == null,
                            "Brief carrying cannot duplicate damage or mount its victim inside the eighteen-tick hit interval");
                    if (expectedPosition[0] != null)
                        ctx.assertTrue(victim.getPos().squaredDistanceTo(expectedPosition[0]) < 0.0001,
                                "Carrying must use synchronized velocity, never position correction or teleportation");
                    Vec3d direction = new Vec3d(-Math.sin(Math.toRadians(arena.titan.getYaw())), 0,
                            Math.cos(Math.toRadians(arena.titan.getYaw())));
                    double forward = victim.getVelocity().dotProduct(direction);
                    if (age > 0 && age <= 10 && age % 3 == 0) {
                        double carriedForward = victim.getVelocity().dotProduct(movement.normalize());
                        double expectedForward = Math.min(1.15, movement.horizontalLength() * 0.85);
                        ctx.assertTrue(expectedForward > 0.001 && Math.abs(carriedForward - expectedForward) < 0.015
                                        && Math.abs(victim.getVelocity().y - 0.17) < 0.001,
                                "An accepted contact must briefly carry forward while preserving vertical player motion"
                                        + " [tick=" + checkTick + ", hit=" + firstHit[0] + ", age=" + age
                                        + ", forward=" + carriedForward + ", expected=" + expectedForward + ", velocity=" + victim.getVelocity()
                                        + ", bossVelocity=" + arena.titan.getVelocity() + ", bodyContact="
                                        + arena.titan.getBoundingBox().intersects(victim.getBoundingBox()) + "]");
                        pulses[0]++;
                    } else if (age > 10) {
                        ctx.assertTrue(forward < 0.16,
                                "Remaining in contact must not refresh the ten-tick carry window indefinitely");
                    }
                    if (age == 13) {
                        ctx.assertTrue(pulses[0] == 3, "The short window must contain only three spaced carrying impulses");
                        arena.titan.stopTasks(); arena.complete(); return;
                    }
                    // Client walking remains an ordinary free lateral input between the spaced impulses.
                    Vec3d lateral = new Vec3d(-direction.z, 0, direction.x);
                    victim.setVelocity(lateral.multiply(0.4).add(0, 0.17, 0));
                    victim.setPosition(arena.titan.getPos().add(lateral.multiply(0.3)));
                    expectedPosition[0] = victim.getPos();
                } else if (checkTick == 125) {
                    arena.close(); ctx.throwGameTestException("A real overlapping survival player must receive rolling contact damage");
                }
            });
        }
    }
}
