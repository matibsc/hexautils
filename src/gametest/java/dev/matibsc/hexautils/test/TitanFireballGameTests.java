package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import dev.matibsc.hexautils.entity.titan.*;
import dev.matibsc.hexautils.registry.ModEntities;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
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
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import java.util.UUID;

public final class TitanFireballGameTests implements FabricGameTest {
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-fireball-settings")
    public void fireballSettingsPersistAtomicallyAndInvocationIsSnapshotTracked(TestContext ctx) {
        var settings = new TitanSettings();
        ctx.assertTrue(settings.fireballGhosts == 10 && settings.setFireball(24, 2.5, 17),
                "Fireball defaults to ten summons and accepts bounded per-boss settings");
        for (double[] invalid : new double[][]{{Double.NaN, 1, 10}, {24, Double.POSITIVE_INFINITY, 10},
                {24, 1, 10.5}, {24, 1, 41}, {24, 1, -1}}) {
            ctx.assertTrue(!settings.setFireball(invalid[0], invalid[1], invalid[2])
                            && settings.fireballDamage == 24 && settings.fireballSpeed == 2.5 && settings.fireballGhosts == 17,
                    "Invalid edits must not partially change damage, speed or summon count");
        }
        var restored = new TitanSettings();
        restored.read(settings.write());
        ctx.assertTrue(restored.fireballDamage == 24 && restored.fireballSpeed == 2.5 && restored.fireballGhosts == 17,
                "All Fireball controls survive an NBT round trip");
        restored.read(new NbtCompound());
        ctx.assertTrue(restored.fireballGhosts == 17, "An older save without Fireball settings keeps compatible defaults");
        ctx.assertTrue(TitanFireballGeometry.duration(0.25) > TitanFireballGeometry.duration(4)
                        && TitanFireballGeometry.length(30, 4, 48) > TitanFireballGeometry.length(30, 0.25, 48),
                "Speed changes both the progressing breath front and the total ability duration");

        var boss = ctx.spawnEntity(ModEntities.LIMBO_TITAN, new BlockPos(3, 2, 3));
        boss.setAiDisabled(true);
        boss.settings().setFireball(24, 2.5, boss.settings().fireballGhosts);
        ctx.assertTrue(boss.combat().startFireball() && boss.animationName().equals("fire_ball"),
                "Fireball starts the supplied mouth-opening animation");
        var ghostType = Registries.ENTITY_TYPE.get(Identifier.of("hexasafio", "fantasma"));
        var summons = ctx.getWorld().getEntitiesByClass(Entity.class, boss.getBoundingBox().expand(16), entity -> entity.getType() == ghostType);
        ctx.assertTrue(summons.size() == 10, "The default invocation reuses exactly ten real Hexasafio ghosts");
        for (var ghost : summons) {
            var ghostNbt = new NbtCompound();
            ghost.writeNbt(ghostNbt);
            ctx.assertTrue("rojo".equals(ghostNbt.getString("Variant")), "The original ghost uses its red variant");
            if (ghost instanceof MobEntity mob) mob.setAiDisabled(true);
        }
        int revision = boss.attackRevision();
        boss.settings().setFireball(12, 1, 3);
        ctx.assertTrue(boss.attackGhostCount() == 10 && boss.attackSpeed() == 2.5 && boss.attackRevision() == revision,
                "Editing future settings cannot summon more ghosts per tick or replace a running invocation");
        ctx.assertTrue(!boss.combat().startPunch() && !boss.combat().startJump() && !boss.combat().toggleRoll()
                        && !boss.combat().startFireball(), "No other ability may overlap an active breath");
        var observer = ModEntities.LIMBO_TITAN.create(ctx.getWorld());
        var buffer = new RegistryByteBuf(Unpooled.buffer(), ctx.getWorld().getRegistryManager());
        try {
            EntityTrackerUpdateS2CPacket.CODEC.encode(buffer,
                    new EntityTrackerUpdateS2CPacket(boss.getId(), boss.getDataTracker().getDirtyEntries()));
            observer.getDataTracker().writeUpdatedEntries(EntityTrackerUpdateS2CPacket.CODEC.decode(buffer).trackedValues());
        } finally { buffer.release(); }
        ctx.assertTrue(observer.attackGhostCount() == 10 && observer.attackRevision() == revision
                        && observer.attackOrigin().equals(boss.attackOrigin()) && observer.animationName().equals("fire_ball"),
                "A newly observing client receives the same one-off ghosts, source and Fireball animation");
        ctx.runAtTick(30, () -> {
            ctx.assertTrue(ctx.getWorld().getEntitiesByClass(Entity.class, boss.getBoundingBox().expand(16), entity -> entity.getType() == ghostType).size() == 10,
                    "The ongoing breath never respawns its original ghosts each server tick");
            boss.stopTasks();
            ctx.assertTrue(!boss.combat().active() && boss.visualAttack() == TitanCombat.NONE
                            && boss.attackGhostCount() == 0 && boss.attackRevision() > revision,
                    "Stop Tasks clears the attack and invalidates its visual invocation");
            ctx.assertTrue(boss.combat().startPunch()
                            && ctx.getWorld().getEntitiesByClass(Entity.class, boss.getBoundingBox().expand(16), entity -> entity.getType() == ghostType).size() == 10,
                    "Existing attacks must not invoke Fireball's ghosts");
            boss.stopTasks();
            ctx.assertTrue(boss.combat().startFireball()
                            && ctx.getWorld().getEntitiesByClass(Entity.class, boss.getBoundingBox().expand(16), entity -> entity.getType() == ghostType).size() == 13,
                    "A later invocation uses the edited ghost count once");
            boss.stopTasks();
            ctx.getWorld().getEntitiesByClass(Entity.class, boss.getBoundingBox().expand(16), entity -> entity.getType() == ghostType).forEach(Entity::discard);
            boss.discard(); ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-fireball-mouth")
    public void mouthFollowsAnimatedJawAndBodyRatherThanTheTopOfTheHead(TestContext ctx) {
        Vec3d base = new Vec3d(0, 0, 0);
        var opening = TitanFireballGeometry.pose(10, 0, base);
        var held = TitanFireballGeometry.pose(40, 0, base);
        ctx.assertTrue(opening.origin().distanceTo(held.origin()) > 1,
                "The emission origin must follow the body's animated lean and opening jaw");
        ctx.assertTrue(Math.abs(held.origin().y - 4.22652657) < 0.002
                        && Math.abs(held.origin().z - 3.03975339) < 0.002,
                "The held outlet lies in the model's mouth aperture below its face, using all five real bones");
        for (float yaw : new float[]{0, 90, -90, 180}) {
            var pose = TitanFireballGeometry.pose(40, yaw, base);
            ctx.assertTrue(Math.abs(pose.direction().length() - 1) < 0.00001
                            && pose.direction().dotProduct(TitanWaveGeometry.direction(yaw, 0)) > 0.99,
                    "The fire follows the body's yaw and shoots forward instead of behind or in every direction");
            var translated = TitanFireballGeometry.pose(40, yaw, new Vec3d(17, 6, -11));
            ctx.assertTrue(translated.origin().subtract(pose.origin()).squaredDistanceTo(new Vec3d(17, 6, -11)) < 0.00001,
                    "The same mouth pose works at arbitrary world coordinates without moving above the head");
        }
        ctx.assertTrue(TitanFireballGeometry.length(17.99, 4, 48) == 0
                        && TitanFireballGeometry.radiusAt(48) < 5,
                "No damaging fire precedes the opened mouth, and the breath is much longer than it is wide");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-fireball-obstacle")
    public void breathContactIsOnlyForwardAndCannotPassThroughSolidWalls(TestContext ctx) {
        var boss = arena(ctx);
        var pose = TitanFireballGeometry.pose(40, 0, boss.getPos());
        Vec3d front = pose.origin().add(pose.direction().multiply(30));
        Vec3d rear = pose.origin().subtract(pose.direction().multiply(10));
        Vec3d side = front.add(9, 0, 0);
        ctx.assertTrue(TitanFireballGeometry.touches(ctx.getWorld(), boss, pose, 48, box(front)),
                "A distant player inside the long breath is in its damaging volume");
        ctx.assertTrue(!TitanFireballGeometry.touches(ctx.getWorld(), boss, pose, 48, box(rear))
                        && !TitanFireballGeometry.touches(ctx.getWorld(), boss, pose, 48, box(side)),
                "Players behind or outside the narrow cone must remain untouched");
        BlockPos wall = BlockPos.ofFloored(pose.origin().add(pose.direction().multiply(12)));
        for (int x = -5; x <= 5; x++) for (int y = -5; y <= 5; y++)
            ctx.getWorld().setBlockState(wall.add(x, y, 0), Blocks.STONE.getDefaultState());
        double clipped = TitanFireballGeometry.clippedLength(ctx.getWorld(), boss, pose, 48);
        ctx.assertTrue(clipped > 9 && clipped < 13
                        && !TitanFireballGeometry.touches(ctx.getWorld(), boss, pose, 48, box(front)),
                "The shared front clips to walls and server contacts cannot reach a target through them");
        boss.discard(); ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-fireball-contact", tickLimit = 170)
    public void realBreathHasWindupSpacedHitsLongRangeAndCleanCancellation(TestContext ctx) {
        var boss = arena(ctx);
        var victim = player(ctx, boss.getPos().add(0, 0, 30));
        var rear = player(ctx, boss.getPos().add(0, 0, -10));
        boss.settings().setFireball(12, 1.25, 0);
        at(ctx, 66, () -> ctx.assertTrue(boss.combat().startFireball(), "Fireball begins after vanilla login protection expires"), victim, rear);
        at(ctx, 83, () -> ctx.assertTrue(victim.getHealth() == 100 && rear.getHealth() == 100,
                "Opening the mouth does not cause premature contact damage"), victim, rear);
        float[] previous = {100};
        int[] hits = {0}, lastHit = {-100};
        for (int tick = 84; tick <= 126; tick++) {
            final int now = tick;
            at(ctx, tick, () -> {
                if (victim.getHealth() < previous[0] - 0.001f) {
                    ctx.assertTrue(Math.abs(previous[0] - victim.getHealth() - 12) < 0.01
                                    && now - lastHit[0] >= TitanFireballGeometry.HIT_INTERVAL,
                            "The held long-range breath deals configured damage at spaced contacts");
                    hits[0]++; lastHit[0] = now;
                }
                previous[0] = victim.getHealth();
                ctx.assertTrue(rear.getHealth() == 100, "The rear player receives no radial Fireball damage");
            }, victim, rear);
        }
        at(ctx, 127, () -> {
            ctx.assertTrue(hits[0] >= 2 && boss.animationName().equals("fire_ball"),
                    "The distant player receives sustained contacts while the animation holds its mouth open");
            boss.stopTasks();
            previous[0] = victim.getHealth();
        }, victim, rear);
        at(ctx, 149, () -> {
            ctx.assertTrue(victim.getHealth() == previous[0] && rear.getHealth() == 100 && !boss.combat().active(),
                    "Cancellation stops future fire contacts and keeps normal controls available");
            cleanup(victim, rear); boss.discard(); ctx.complete();
        }, victim, rear);
    }

    private static Box box(Vec3d center) { return new Box(center.x - 0.3, center.y - 0.9, center.z - 0.3,
            center.x + 0.3, center.y + 0.9, center.z + 0.3); }

    private static LimboTitanEntity arena(TestContext ctx) {
        ChunkPos first = new ChunkPos(ctx.getAbsolutePos(new BlockPos(-9, 1, -14)));
        ChunkPos last = new ChunkPos(ctx.getAbsolutePos(new BlockPos(13, 1, 55)));
        for (int x = first.x; x <= last.x; x++) for (int z = first.z; z <= last.z; z++) ctx.getWorld().setChunkForced(x, z, true);
        for (int x = -9; x <= 13; x++) for (int z = -14; z <= 55; z++) {
            ctx.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 11; y++) ctx.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        var boss = ctx.spawnEntity(ModEntities.LIMBO_TITAN, new BlockPos(2, 2, 2));
        boss.setPosition(ctx.getAbsolute(new Vec3d(2.5, 2, 2.5)));
        boss.setYaw(0); boss.setAiDisabled(true);
        if (boss.isTargeting()) boss.toggleTargeting();
        return boss;
    }

    private static ServerPlayerEntity player(TestContext ctx, Vec3d position) {
        UUID id = UUID.randomUUID();
        var data = ConnectedClientData.createDefault(new GameProfile(id, "titan-" + id.toString().substring(0, 8)), false);
        var player = new ServerPlayerEntity(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions());
        var connection = new ClientConnection(NetworkSide.SERVERBOUND);
        new EmbeddedChannel(connection);
        player.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
        player.changeGameMode(GameMode.SURVIVAL);
        player.teleport(ctx.getWorld(), position.x, position.y, position.z, 0, 0);
        player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(100);
        player.setHealth(100); player.setVelocity(Vec3d.ZERO);
        return player;
    }

    private static void cleanup(ServerPlayerEntity... players) {
        for (var player : players) player.getServer().getPlayerManager().remove(player);
    }
    private static void at(TestContext ctx, long tick, Runnable action, ServerPlayerEntity... players) {
        ctx.runAtTick(tick, () -> {
            try { action.run(); } catch (RuntimeException | Error failure) { cleanup(players); throw failure; }
        });
    }
}
