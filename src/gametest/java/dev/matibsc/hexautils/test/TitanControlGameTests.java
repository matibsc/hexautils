package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import dev.matibsc.hexautils.network.*;
import dev.matibsc.hexautils.registry.ModEntities;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import java.util.*;
import static dev.matibsc.hexautils.network.TitanActionPayload.*;

/** Real server sessions and connected players, including hostile/replayed client requests. */
public final class TitanControlGameTests implements FabricGameTest {
    private static final class Player extends ServerPlayerEntity {
        int permission;
        Player(TestContext ctx, ConnectedClientData data, int permission) {
            super(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions());
            this.permission = permission;
        }
        @Override protected int getPermissionLevel() { return permission; }
    }
    private static final class Arena implements AutoCloseable {
        final TestContext ctx;
        final List<Player> players = new ArrayList<>();
        final List<EmbeddedChannel> channels = new ArrayList<>();
        final List<LimboTitanEntity> bosses = new ArrayList<>();
        boolean closed;
        Arena(TestContext ctx) {
            this.ctx = ctx;
            for (int x = 0; x < 10; x++) for (int z = 0; z < 10; z++) {
                ctx.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
                for (int y = 2; y < 14; y++) ctx.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
            }
        }
        LimboTitanEntity boss() {
            var titan = ctx.spawnEntity(ModEntities.LIMBO_TITAN, new BlockPos(4, 2, 4));
            titan.setPosition(ctx.getAbsolute(new Vec3d(4.5, 2, 4.5)));
            titan.setAiDisabled(true);
            if (titan.isTargeting()) titan.toggleTargeting();
            bosses.add(titan);
            return titan;
        }
        Player player(int permission) {
            var data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(),
                    "titanc" + UUID.randomUUID().toString().substring(0, 8)), false);
            var player = new Player(ctx, data, permission);
            var connection = new ClientConnection(NetworkSide.SERVERBOUND);
            channels.add(new EmbeddedChannel(connection));
            player.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
            players.add(player);
            player.changeGameMode(GameMode.CREATIVE);
            var position = ctx.getAbsolute(new Vec3d(5.5, 2, 5.5));
            player.teleport(ctx.getWorld(), position.x, position.y, position.z, 0, 0);
            player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(100);
            player.setHealth(100);
            return player;
        }
        void at(long tick, Runnable action) {
            ctx.runAtTick(tick, () -> {
                try { action.run(); }
                catch (RuntimeException | Error error) { close(); throw error; }
            });
        }
        void complete() { close(); ctx.complete(); }
        @Override public void close() {
            if (closed) return;
            closed = true;
            for (var boss : bosses) {
                for (var ghost : boss.getWorld().getOtherEntities(boss, boss.getBoundingBox().expand(24),
                        entity -> Registries.ENTITY_TYPE.getId(entity.getType()).equals(Identifier.of("hexasafio", "fantasma"))))
                    ghost.discard();
                boss.discard();
            }
            for (var player : players) player.getServer().getPlayerManager().remove(player);
            for (var channel : channels) channel.finishAndReleaseAll();
        }
    }
    private static TitanActionPayload action(LimboTitanEntity titan, UUID token, long sequence, int action,
            double a, double b, double c) {
        return new TitanActionPayload(titan.getUuid(), titan.getId(), token, sequence, action, a, b, c, NO_CONFIRMATION);
    }
    private static TitanActionPayload action(LimboTitanEntity titan, UUID token, long sequence, int action) {
        return action(titan, token, sequence, action, 0, 0, 0);
    }
    private static TitanActionPayload confirm(LimboTitanEntity titan, UUID token, long sequence, UUID nonce) {
        return new TitanActionPayload(titan.getUuid(), titan.getId(), token, sequence, CONFIRM_KILL, 0, 0, 0, nonce);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-control", tickLimit = 30)
    public void permissionsRangeWorldAndIdentityCannotBypassBossSession(TestContext ctx) {
        try (var arena = new Arena(ctx)) {
            var titan = arena.boss(); var admin = arena.player(2); var other = arena.player(2); var regular = arena.player(0);
            UUID token = TitanControlNetwork.createSession(admin, titan);
            TitanControlNetwork.createSession(other, titan);
            ctx.assertTrue(TitanControlNetwork.openNearest(regular) == null,
                    "A non-operator cannot open a boss panel");
            ctx.assertTrue(AdminPanelNetwork.process(regular, new AdminPanelPayload(AdminPanelPayload.LIMBO_TITAN)) == null,
                    "Administrative panel opening must enforce operator permission");
            ctx.assertTrue(TitanControlNetwork.process(other, action(titan, token, 1, RESISTANCE_PLUS)) == null,
                    "Another operator cannot borrow a session token");
            ctx.assertTrue(TitanControlNetwork.process(admin, action(titan, UUID.randomUUID(), 1, RESISTANCE_PLUS)) == null,
                    "A forged session cannot mutate the boss");
            ctx.assertTrue(TitanControlNetwork.process(admin,
                    new TitanActionPayload(UUID.randomUUID(), titan.getId(), token, 1, RESISTANCE_PLUS, 0, 0, 0, NO_CONFIRMATION)) == null,
                    "An entity ID cannot replace the bound boss UUID");
            ctx.assertTrue(TitanControlNetwork.process(admin,
                    new TitanActionPayload(titan.getUuid(), titan.getId() + 1, token, 1, RESISTANCE_PLUS, 0, 0, 0, NO_CONFIRMATION)) == null,
                    "A boss UUID cannot replace its bound entity ID");
            admin.permission = 1;
            ctx.assertTrue(TitanControlNetwork.process(admin, action(titan, token, 1, RESISTANCE_PLUS)) == null,
                    "Losing operator permission must immediately invalidate actions");
            admin.permission = 2;
            Vec3d original = admin.getPos();
            admin.setPosition(titan.getPos().add(130, 0, 0));
            ctx.assertTrue(TitanControlNetwork.process(admin, action(titan, token, 1, RESISTANCE_PLUS)) == null,
                    "A valid token cannot bypass the 128-block range");
            admin.setPosition(original);
            var nether = admin.getServer().getWorld(World.NETHER);
            ctx.assertTrue(nether != null, "The test server must have a second dimension");
            admin.teleport(nether, 0, 100, 0, 0, 0);
            ctx.assertTrue(TitanControlNetwork.process(admin, action(titan, token, 1, RESISTANCE_PLUS)) == null,
                    "A valid token cannot query a boss from another dimension");
            admin.teleport(ctx.getWorld(), original.x, original.y, original.z, 0, 0);
            ctx.assertTrue(titan.resistancePercent() == 0, "All denied requests must preserve the boss state");
            var accepted = TitanControlNetwork.process(admin, action(titan, token, 1, RESISTANCE_PLUS));
            ctx.assertTrue(accepted != null && accepted.resistance() == 5,
                    "The still-authorized owner must receive one successful five-percent change");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-control", tickLimit = 25)
    public void settingsAndStatsAreLiveAndInvalidNumbersPreserveCompleteConfiguration(TestContext ctx) {
        var arena = new Arena(ctx); var titan = arena.boss(); var admin = arena.player(2);
        UUID token = TitanControlNetwork.createSession(admin, titan);
        arena.at(1, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 1, SAVE_ROLL, 30, 1.2, 0));
            ctx.assertTrue(response.rollDamage() == 30 && response.rollSpeed() == 1.2,
                    "The response must expose applied Roll settings on the selected boss");
        });
        arena.at(2, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 2, SAVE_PUNCH, 40, 2, 64));
            ctx.assertTrue(response.punchDamage() == 40 && response.punchSpeed() == 2 && response.punchRange() == 64,
                    "Punch settings must change together");
        });
        arena.at(3, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 3, SAVE_JUMP, 50, 3, 0));
            ctx.assertTrue(response.jumpDamage() == 50 && response.jumpSpeed() == 3, "Jump settings must update immediately");
        });
        arena.at(4, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 4, SAVE_ROLL, 80, 100, 0));
            ctx.assertTrue(!response.message().isEmpty() && titan.settings().rollDamage == 30 && titan.settings().rollSpeed == 1.2,
                    "An invalid speed must reject the complete Roll mutation");
        });
        arena.at(5, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 5, SAVE_PUNCH, 90, 3, 0));
            ctx.assertTrue(!response.message().isEmpty() && titan.settings().punchDamage == 40
                    && titan.settings().punchSpeed == 2 && titan.settings().punchRange == 64,
                    "An invalid range must reject every Punch field atomically");
        });
        arena.at(6, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 6, SAVE_JUMP, 100, 0.01, 0));
            ctx.assertTrue(!response.message().isEmpty() && titan.settings().jumpDamage == 50 && titan.settings().jumpSpeed == 3,
                    "Invalid Jump speed must not partially change damage");
        });
        arena.at(7, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 7, SAVE_ROLL, Double.NaN, 0.5, 0));
            ctx.assertTrue(!response.message().isEmpty() && titan.settings().rollDamage == 30 && titan.settings().rollSpeed == 1.2,
                    "NaN must be rejected at the server boundary");
        });
        arena.at(8, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 8, SAVE_PUNCH, 30, Double.POSITIVE_INFINITY, 30));
            ctx.assertTrue(!response.message().isEmpty() && titan.settings().punchDamage == 40 && titan.settings().punchSpeed == 2,
                    "Infinity cannot enter the attack configuration");
        });
        arena.at(9, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 9, RESISTANCE_PLUS));
            ctx.assertTrue(response.resistance() == 5, "Resistance must start at zero and move in five-percent steps");
        });
        arena.at(10, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 10, HEALTH_MINUS));
            ctx.assertTrue(Math.abs(response.health() / response.maxHealth() - 0.95) < 0.00001,
                    "Health minus must reduce exactly five percent of the effective maximum");
        });
        arena.at(11, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 11, HEALTH_PLUS));
            ctx.assertTrue(response.health() == response.maxHealth(), "Health plus must restore exactly one step");
            arena.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-control", tickLimit = 30)
    public void sequencesAndOneUseKillNonceRejectReplaysAndForgedConfirmation(TestContext ctx) {
        var arena = new Arena(ctx); var titan = arena.boss(); var admin = arena.player(2); var other = arena.player(2);
        UUID token = TitanControlNetwork.createSession(admin, titan);
        TitanControlNetwork.createSession(other, titan);
        UUID[] nonces = {NO_CONFIRMATION, NO_CONFIRMATION};
        var first = action(titan, token, 1, HEALTH_MINUS);
        arena.at(1, () -> {
            var response = TitanControlNetwork.process(admin, first);
            ctx.assertTrue(response != null && response.health() < response.maxHealth(), "The first mutation must succeed");
        });
        arena.at(2, () -> {
            double health = titan.effectiveHealth();
            ctx.assertTrue(TitanControlNetwork.process(admin, first) == null && titan.effectiveHealth() == health,
                    "Replaying the same payload on a later tick cannot repeat its mutation");
            ctx.assertTrue(TitanControlNetwork.process(admin, action(titan, token, 1, RESISTANCE_PLUS)) == null
                    && titan.resistancePercent() == 0, "Changing the action cannot reuse an old sequence");
        });
        arena.at(3, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 2, REQUEST_KILL));
            ctx.assertTrue(response.killConfirmation() && !response.killNonce().equals(NO_CONFIRMATION),
                    "Kill must require a nonce issued by this boss session");
            nonces[0] = response.killNonce();
        });
        arena.at(4, () -> {
            ctx.assertTrue(TitanControlNetwork.process(other, confirm(titan, token, 3, nonces[0])) == null,
                    "A second operator cannot use another player's confirmation nonce");
            var response = TitanControlNetwork.process(admin, confirm(titan, token, 3, UUID.randomUUID()));
            ctx.assertTrue(titan.isAlive() && !response.message().isEmpty(), "A forged nonce cannot kill the boss");
        });
        arena.at(5, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 4, CANCEL_KILL));
            ctx.assertTrue(!response.killConfirmation() && response.killNonce().equals(NO_CONFIRMATION),
                    "Cancel must invalidate the issued nonce");
        });
        arena.at(6, () -> {
            TitanControlNetwork.process(admin, confirm(titan, token, 5, nonces[0]));
            ctx.assertTrue(titan.isAlive(), "A canceled confirmation cannot be revived by a new sequence");
        });
        arena.at(7, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 6, REQUEST_KILL));
            nonces[1] = response.killNonce();
            ctx.assertTrue(!nonces[1].equals(nonces[0]), "A new confirmation must have a new nonce");
        });
        arena.at(8, () -> {
            TitanControlNetwork.process(admin, confirm(titan, token, 7, nonces[0]));
            ctx.assertTrue(titan.isAlive(), "The old nonce cannot confirm a newer request");
        });
        arena.at(9, () -> {
            TitanControlNetwork.process(admin, confirm(titan, token, 8, nonces[1]));
            ctx.assertTrue(!titan.isAlive(), "Only the current issued nonce may kill the selected boss");
        });
        arena.at(10, () -> {
            ctx.assertTrue(TitanControlNetwork.process(admin, confirm(titan, token, 8, nonces[1])) == null
                    && TitanControlNetwork.process(admin, confirm(titan, token, 9, nonces[1])) == null,
                    "A confirmed kill nonce is single-use, including changed sequence replay");
            arena.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-control", tickLimit = 25)
    public void reloadPreservesWalkTargetAndStopTasksCancelsRoll(TestContext ctx) {
        var arena = new Arena(ctx); var titan = arena.boss(); var admin = arena.player(2);
        UUID token = TitanControlNetwork.createSession(admin, titan);
        arena.at(1, () -> {
            TitanControlNetwork.process(admin, action(titan, token, 1, WALK_ADMIN));
            ctx.assertTrue(admin.getUuid().equals(titan.walkTarget()), "Walk to Admin must retain the chosen player identity");
        });
        arena.at(2, () -> {
            TitanControlNetwork.process(admin, action(titan, token, 2, RELOAD_AI));
            ctx.assertTrue(admin.getUuid().equals(titan.walkTarget()), "Reload AI must preserve the existing walk target");
        });
        arena.at(3, () -> {
            TitanControlNetwork.process(admin, action(titan, token, 3, CLEAR_WALK));
            ctx.assertTrue(titan.walkTarget() == null, "Clear Walk Pos must clear the manual destination");
        });
        arena.at(4, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 4, ROLL));
            ctx.assertTrue(response.message().isEmpty() && titan.combat().rolling(), "The manual Roll button must activate the ability");
        });
        arena.at(5, () -> {
            var response = TitanControlNetwork.process(admin, action(titan, token, 5, STOP_TASKS));
            ctx.assertTrue(!titan.combat().active() && !titan.combat().rolling() && !response.rolling(),
                    "Stop Tasks must cancel Roll and return the inactive state to the panel");
            arena.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-control", tickLimit = 25)
    public void fireballConfigurationIsAtomicAndGhostInvocationIsBoundToOneAttack(TestContext ctx) {
        var arena = new Arena(ctx); var titan = arena.boss(); var admin = arena.player(2);
        UUID token = TitanControlNetwork.createSession(admin, titan);
        ctx.assertTrue(titan.settings().fireballGhosts == 10, "Fireball starts with ten summoned visual ghosts");
        arena.at(1, () -> {
            var state = TitanControlNetwork.process(admin, action(titan, token, 1, SAVE_FIREBALL, 26, 1.5, 14));
            ctx.assertTrue(state.fireballDamage() == 26 && state.fireballSpeed() == 1.5 && state.fireballGhosts() == 14,
                    "The selected boss and its panel receive all three Fireball settings");
        });
        arena.at(2, () -> {
            var state = TitanControlNetwork.process(admin, action(titan, token, 2, SAVE_FIREBALL, 80, 2, 14.5));
            ctx.assertTrue(!state.message().isEmpty() && titan.settings().fireballDamage == 26
                            && titan.settings().fireballSpeed == 1.5 && titan.settings().fireballGhosts == 14,
                    "A fractional ghost count cannot partially mutate Fireball settings");
        });
        arena.at(3, () -> {
            var state = TitanControlNetwork.process(admin, action(titan, token, 3, SAVE_FIREBALL, 80, 2, 41));
            ctx.assertTrue(!state.message().isEmpty() && state.fireballGhosts() == 14 && state.fireballDamage() == 26,
                    "Excessive ghost counts are rejected by the server");
        });
        arena.at(4, () -> {
            var state = TitanControlNetwork.process(admin, action(titan, token, 4, SAVE_FIREBALL, 80, 2, Double.NaN));
            ctx.assertTrue(!state.message().isEmpty() && state.fireballGhosts() == 14,
                    "Non-finite values cannot enter the Fireball configuration");
        });
        arena.at(5, () -> {
            var state = TitanControlNetwork.process(admin, action(titan, token, 5, SAVE_FIREBALL, 80, 8, 4));
            ctx.assertTrue(!state.message().isEmpty() && state.fireballSpeed() == 1.5 && state.fireballGhosts() == 14,
                    "A rejected speed leaves the full configuration intact");
        });
        arena.at(6, () -> TitanControlNetwork.process(admin, action(titan, token, 6, ROLL)));
        arena.at(7, () -> {
            int revision = titan.attackRevision();
            var state = TitanControlNetwork.process(admin, action(titan, token, 7, FIREBALL));
            ctx.assertTrue(!state.message().isEmpty() && titan.combat().rolling() && titan.attackRevision() == revision,
                    "Fireball cannot interrupt Roll or summon a second incompatible effect");
        });
        arena.at(8, () -> TitanControlNetwork.process(admin, action(titan, token, 8, STOP_TASKS)));
        arena.at(9, () -> {
            var state = TitanControlNetwork.process(admin, action(titan, token, 9, FIREBALL));
            ctx.assertTrue(state.message().isEmpty() && titan.animationName().equals("fire_ball") && titan.attackGhostCount() == 14,
                    "The enabled Fireball button starts the supplied animation and snapshots its invocation count");
        });
        arena.at(10, () -> {
            int revision = titan.attackRevision();
            TitanControlNetwork.process(admin, action(titan, token, 10, SAVE_FIREBALL, 50, 2, 3));
            ctx.assertTrue(titan.settings().fireballGhosts == 3 && titan.attackGhostCount() == 14
                            && titan.attackRevision() == revision && titan.attackSpeed() == 1.5f,
                    "Changing configuration cannot respawn ghosts or replace an active breath's snapshot");
        });
        arena.at(11, () -> TitanControlNetwork.process(admin, action(titan, token, 11, STOP_TASKS)));
        arena.at(12, () -> {
            TitanControlNetwork.process(admin, action(titan, token, 12, FIREBALL));
            ctx.assertTrue(titan.attackGhostCount() == 3 && titan.attackSpeed() == 2,
                    "The next invocation uses the new ghost count and speed exactly once");
            arena.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-control", tickLimit = 20)
    public void walkAdminAndClearWalkLeaveAnExistingRollActive(TestContext ctx) {
        var arena = new Arena(ctx); var titan = arena.boss(); var admin = arena.player(2);
        UUID token = TitanControlNetwork.createSession(admin, titan);
        arena.at(1, () -> TitanControlNetwork.process(admin, action(titan, token, 1, ROLL)));
        arena.at(2, () -> {
            int revision = titan.attackRevision();
            var state = TitanControlNetwork.process(admin, action(titan, token, 2, WALK_ADMIN));
            ctx.assertTrue(state.rolling() && titan.combat().rolling() && admin.getUuid().equals(titan.walkTarget())
                            && titan.attackRevision() == revision,
                    "An operator's Walk to Admin request changes the rolling destination without restarting or canceling Roll");
        });
        arena.at(3, () -> {
            var state = TitanControlNetwork.process(admin, action(titan, token, 3, CLEAR_WALK));
            ctx.assertTrue(titan.walkTarget() == null && state.rolling() && titan.combat().rolling(),
                    "Clearing the admin destination returns to normal rolling while preserving the ability");
            arena.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-control", tickLimit = 20)
    public void walkingSpeedIsAuthorizedBoundedLiveAndPersisted(TestContext ctx) {
        var arena = new Arena(ctx); var titan = arena.boss(); var admin = arena.player(2);
        UUID token = TitanControlNetwork.createSession(admin, titan);
        arena.at(1, () -> {
            var state = TitanControlNetwork.process(admin, action(titan, token, 1, WALK_SPEED_PLUS));
            ctx.assertTrue(Math.abs(state.walkingSpeed() - 0.33) < 0.000001
                            && state.walkingSpeed() == titan.walkingSpeed(),
                    "Speed plus updates the real navigation attribute and synchronized Stats state");
        });
        arena.at(2, () -> {
            ctx.assertTrue(TitanControlNetwork.process(admin, action(titan, token, 1, WALK_SPEED_PLUS)) == null
                            && Math.abs(titan.walkingSpeed() - 0.33) < 0.000001,
                    "A replayed speed change cannot raise the boss's walking speed again");
            var state = TitanControlNetwork.process(admin, action(titan, token, 2, WALK_SPEED_MINUS));
            ctx.assertTrue(Math.abs(state.walkingSpeed() - 0.28) < 0.000001, "Speed minus restores one step");
            for (int i = 0; i < 100; i++) titan.adjustWalkingSpeed(1);
            ctx.assertTrue(titan.walkingSpeed() == LimboTitanEntity.MAX_WALK_SPEED, "Speed cannot exceed its maximum");
            var nbt = new net.minecraft.nbt.NbtCompound(); titan.writeCustomDataToNbt(nbt);
            var restored = ModEntities.LIMBO_TITAN.create(ctx.getWorld()); restored.readCustomDataFromNbt(nbt);
            ctx.assertTrue(restored.walkingSpeed() == titan.walkingSpeed(), "Walking speed survives world save and load");
            for (int i = 0; i < 100; i++) titan.adjustWalkingSpeed(-1);
            ctx.assertTrue(titan.walkingSpeed() == LimboTitanEntity.MIN_WALK_SPEED, "Speed cannot become zero or negative");
            arena.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-control-follow-height", tickLimit = 85)
    public void walkPlayerDetectsAnAirborneCreativePlayerAndKeepsDistantOrders(TestContext ctx) {
        var arena = new Arena(ctx); var titan = arena.boss(); var admin = arena.player(2); var remote = arena.player(0);
        for (int x = 10; x <= 23; x++) for (int z = 0; z < 10; z++) {
            ctx.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y < 14; y++) ctx.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        Vec3d origin = titan.getPos();
        remote.setNoGravity(true); remote.setPosition(origin.add(8, 250, 0));
        titan.setAiDisabled(false);
        UUID token = TitanControlNetwork.createSession(admin, titan);
        arena.at(1, () -> {
            var state = TitanControlNetwork.process(admin, action(titan, token, 1, WALK_PLAYER));
            ctx.assertTrue(state.message().isEmpty() && remote.getUuid().equals(titan.walkTarget()),
                    "Walk to Player detects another connected creative player above the former 128-block sphere");
        });
        arena.at(45, () -> {
            ctx.assertTrue(remote.getUuid().equals(titan.walkTarget()) && titan.getX() > origin.x + 1,
                    "The ground boss approaches an airborne player's horizontal position without losing its order");
            remote.setPosition(origin.add(300, 250, 0));
        });
        arena.at(65, () -> {
            ctx.assertTrue(remote.getUuid().equals(titan.walkTarget()), "A live target moving far away keeps the explicit follow order");
            remote.getServer().getPlayerManager().remove(remote);
        });
        arena.at(75, () -> {
            ctx.assertTrue(titan.walkTarget() == null, "Disconnecting the requested player releases the follow order");
            arena.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "titan-control", tickLimit = 20)
    public void codecsPreserveBossIdentityConfigurationSequenceAndKillNonce(TestContext ctx) {
        try (var arena = new Arena(ctx)) {
            var titan = arena.boss(); var token = UUID.randomUUID(); var nonce = UUID.randomUUID();
            titan.adjustWalkingSpeed(1);
            var state = TitanStatePayload.of(titan, token, true, true, nonce, "hexautils.message.titan_attack_blocked");
            var action = new TitanActionPayload(titan.getUuid(), titan.getId(), token, 42000, SAVE_PUNCH, 36.5, 2.25, 60, nonce);
            var buffer = new RegistryByteBuf(Unpooled.buffer(), ctx.getWorld().getRegistryManager());
            try {
                TitanStatePayload.CODEC.encode(buffer, state);
                ctx.assertTrue(state.equals(TitanStatePayload.CODEC.decode(buffer)), "Titan state must survive the wire codec without losing confirmation data");
                buffer.clear(); TitanActionPayload.CODEC.encode(buffer, action);
                ctx.assertTrue(action.equals(TitanActionPayload.CODEC.decode(buffer)), "Action must preserve exact boss UUID, session, sequence and parameters");
                buffer.clear(); var opening = new AdminPanelPayload(AdminPanelPayload.LIMBO_TITAN);
                AdminPanelPayload.CODEC.encode(buffer, opening);
                ctx.assertTrue(opening.equals(AdminPanelPayload.CODEC.decode(buffer)), "The admin panel protocol must preserve the independent Titan entry");
            } finally { buffer.release(); }
        }
        ctx.complete();
    }
}
