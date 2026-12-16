package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import dev.matibsc.hexautils.config.GrimReaperConfig;
import dev.matibsc.hexautils.entity.GrimReaperEntity;
import dev.matibsc.hexautils.entity.SmallGrimReaperEntity;
import dev.matibsc.hexautils.limbo.LimboTeleportManager;
import dev.matibsc.hexautils.registry.ModEntities;
import dev.matibsc.hexautils.registry.ModItems;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.registry.Registries;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Real entity factories, physical melee damage and connected players; no fake teleport implementation. */
public final class GrimReaperGameTests implements FabricGameTest {
    private static final class Arena implements AutoCloseable {
        final TestContext ctx;
        final BlockPos center;
        final Map<BlockPos, BlockState> previous = new HashMap<>();
        final List<ServerPlayerEntity> players = new ArrayList<>();
        final List<EmbeddedChannel> channels = new ArrayList<>();
        final List<GrimReaperEntity> reapers = new ArrayList<>();

        Arena(TestContext ctx, int playerCount) {
            this.ctx = ctx;
            center = ctx.getAbsolutePos(new BlockPos(3, 80, 3));
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
                put(center.add(x, -1, z), Blocks.STONE.getDefaultState());
                for (int y = 0; y <= 5; y++) put(center.add(x, y, z), Blocks.AIR.getDefaultState());
            }
            for (int i = 0; i < playerCount; i++) {
                var data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(),
                        "reaper" + UUID.randomUUID().toString().substring(0, 8)), false);
                var player = new ServerPlayerEntity(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions());
                var connection = new ClientConnection(NetworkSide.SERVERBOUND);
                channels.add(new EmbeddedChannel(connection));
                player.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
                player.changeGameMode(GameMode.SURVIVAL);
                player.setNoGravity(true);
                player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(100);
                player.setHealth(100);
                players.add(player);
                place(player, 0.9, i);
            }
        }

        void put(BlockPos pos, BlockState state) {
            previous.putIfAbsent(pos.toImmutable(), ctx.getWorld().getBlockState(pos));
            ctx.getWorld().setBlockState(pos, state, 3);
        }

        void place(ServerPlayerEntity player, double x, double z) {
            player.teleport(ctx.getWorld(), center.getX() + 0.5 + x, center.getY(), center.getZ() + 0.5 + z, 0, 0);
            player.setVelocity(Vec3d.ZERO);
            player.timeUntilRegen = 0;
        }

        GrimReaperEntity large() {
            var entity = ModEntities.GRIM_REAPER.create(ctx.getWorld());
            return prepare(entity);
        }

        SmallGrimReaperEntity small() {
            var entity = ModEntities.SMALL_GRIM_REAPER.create(ctx.getWorld());
            prepare(entity);
            return entity;
        }

        private <T extends GrimReaperEntity> T prepare(T entity) {
            entity.setPosition(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
            entity.setAiDisabled(true);
            entity.setNoGravity(true);
            reapers.add(entity);
            return entity;
        }

        @Override public void close() {
            for (var entity : reapers) entity.discard();
            for (var player : players) {
                ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(player.networkHandler, player.getServer());
                player.getServer().getPlayerManager().remove(player);
            }
            for (var channel : channels) channel.finishAndReleaseAll();
            for (var entry : previous.entrySet()) ctx.getWorld().setBlockState(entry.getKey(), entry.getValue(), 3);
        }
    }

    private static void afterJoinProtection(TestContext ctx, int playerCount, Consumer<Arena> assertions) {
        var arena = new Arena(ctx, playerCount);
        ctx.runAtTick(66, () -> {
            var difficulty = ctx.getWorld().getDifficulty();
            ctx.getWorld().getServer().setDifficulty(Difficulty.NORMAL, true);
            try (arena) {
                for (int i = 0; i < arena.players.size(); i++) arena.place(arena.players.get(i), 0.9, i);
                assertions.accept(arena);
                ctx.complete();
            } finally { ctx.getWorld().getServer().setDifficulty(difficulty, true); }
        });
    }

    private static void notPending(TestContext ctx, ServerPlayerEntity player, String message) {
        ctx.assertTrue(!LimboTeleportManager.isPending(player.getUuid()), message);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "grim-reaper-entities")
    public void registeredEntitiesHaveDistinctDefaultsAndBothEggsAppearInTheCreativeGroup(TestContext ctx) {
        var large = ModEntities.GRIM_REAPER.create(ctx.getWorld());
        var small = ModEntities.SMALL_GRIM_REAPER.create(ctx.getWorld());
        ctx.assertTrue(large.getMaxHealth() == 80 && large.getHealth() == 80
                        && large.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) == 12
                        && Math.abs(large.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED) - 0.28) < 0.0001,
                "The large hostile defaults must be 80 HP, twelve damage and 0.28 movement speed");
        ctx.assertTrue(small.getMaxHealth() == 50 && small.getHealth() == 50
                        && small.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) == 8
                        && Math.abs(small.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED) - 0.31) < 0.0001,
                "The small hostile defaults must be fifty HP, eight damage and 0.31 movement speed");
        ctx.assertTrue(small.getHeight() == SmallGrimReaperEntity.HEIGHT && large.getHeight() == GrimReaperEntity.HEIGHT
                        && small.getHeight() < large.getHeight(), "The small actor must have a smaller physical silhouette");
        ctx.assertTrue(Registries.ENTITY_TYPE.get(Identifier.of("hexautils", "grim_reaper")) == ModEntities.GRIM_REAPER
                        && Registries.ENTITY_TYPE.get(Identifier.of("hexautils", "small_grim_reaper")) == ModEntities.SMALL_GRIM_REAPER,
                "Both documented entity IDs must resolve to their real registered types");
        ctx.assertTrue(((SpawnEggItem) ModItems.GRIM_REAPER_SPAWN_EGG).getEntityType(new ItemStack(ModItems.GRIM_REAPER_SPAWN_EGG)) == ModEntities.GRIM_REAPER
                        && ((SpawnEggItem) ModItems.SMALL_GRIM_REAPER_SPAWN_EGG).getEntityType(new ItemStack(ModItems.SMALL_GRIM_REAPER_SPAWN_EGG)) == ModEntities.SMALL_GRIM_REAPER,
                "Each egg must spawn its own registered Reaper type");
        ModItems.MAIN_GROUP.updateEntries(new ItemGroup.DisplayContext(FeatureFlags.DEFAULT_ENABLED_FEATURES, true, ctx.getWorld().getRegistryManager()));
        ctx.assertTrue(ModItems.MAIN_GROUP.getDisplayStacks().stream().anyMatch(stack -> stack.isOf(ModItems.GRIM_REAPER_SPAWN_EGG))
                        && ModItems.MAIN_GROUP.getDisplayStacks().stream().anyMatch(stack -> stack.isOf(ModItems.SMALL_GRIM_REAPER_SPAWN_EGG)),
                "Both spawn eggs must be available in the actual Hexa Utils creative group");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "grim-reaper-entities")
    public void partialServerConfigurationPreservesOmittedDefaultsAndClampsInvalidValues(TestContext ctx) {
        var path = FabricLoader.getInstance().getConfigDir().resolve("hexautils-grim-reaper.json");
        byte[] backup = null;
        try {
            if (Files.exists(path)) backup = Files.readAllBytes(path);
            Files.writeString(path, "{\"grimReaper\":{\"maxHealth\":120},\"smallGrimReaper\":{\"attackDamage\":10}}", StandardCharsets.UTF_8);
            GrimReaperConfig.load();
            var config = GrimReaperConfig.get();
            ctx.assertTrue(config.grimReaper.maxHealth == 120 && config.grimReaper.attackDamage == 12
                            && config.grimReaper.movementSpeed == 0.28 && config.smallGrimReaper.maxHealth == 50
                            && config.smallGrimReaper.attackDamage == 10 && config.smallGrimReaper.movementSpeed == 0.31,
                    "Partial entity configuration must retain distinct original values for every omitted statistic");
            ctx.assertTrue(GrimReaperEntity.createAttributes().build().getValue(EntityAttributes.GENERIC_MAX_HEALTH) == 120
                            && SmallGrimReaperEntity.createAttributes().build().getValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) == 10,
                    "Attribute builders must consume the server's configured entity statistics");
            Files.writeString(path, "{\"grimReaper\":{\"maxHealth\":50000,\"attackDamage\":10000,\"movementSpeed\":0},\"smallGrimReaper\":{\"followRange\":-1,\"knockbackResistance\":3,\"movementSpeed\":\"NaN\"}}", StandardCharsets.UTF_8);
            GrimReaperConfig.load(); config = GrimReaperConfig.get();
            ctx.assertTrue(config.grimReaper.maxHealth == 1024 && config.grimReaper.attackDamage == 2048
                            && config.grimReaper.movementSpeed == 0.01 && config.smallGrimReaper.followRange == 4
                            && config.smallGrimReaper.knockbackResistance == 1 && config.smallGrimReaper.movementSpeed == 0.31,
                    "Invalid configured attributes must remain finite and inside Minecraft's supported bounds");
        } catch (java.io.IOException error) { throw new AssertionError("The server entity configuration could not be tested", error); }
        finally {
            try { if (backup == null) Files.deleteIfExists(path); else Files.write(path, backup); }
            catch (java.io.IOException error) { throw new AssertionError("The original server entity configuration could not be restored", error); }
            GrimReaperConfig.load();
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "grim-reaper-entities", tickLimit = 95)
    public void outsideMeleeReachAndObstructedPhysicalHitsCannotDamageOrQueueLimbo(TestContext ctx) {
        afterJoinProtection(ctx, 1, arena -> {
            var player = arena.players.getFirst();
            var remote = arena.small(); arena.place(player, 8, 0);
            ctx.assertTrue(!remote.tryAttack(player) && player.getHealth() == 100, "A distant target must receive neither damage nor a transfer request");
            notPending(ctx, player, "Out-of-range attacks cannot queue Limbo");
            var blocked = arena.small();
            blocked.setPosition(arena.center.getX() + 0.95, arena.center.getY(), arena.center.getZ() + 0.5);
            arena.place(player, 1.45, 0);
            for (int y = 0; y <= 3; y++) arena.put(arena.center.east().up(y), Blocks.GLASS_PANE.getDefaultState());
            ctx.assertTrue(blocked.isInAttackRange(player) && !blocked.getVisibilityCache().canSee(player),
                    "The obstruction fixture must be physically in melee range but separated by a real collision pane");
            ctx.assertTrue(!blocked.tryAttack(player) && player.getHealth() == 100, "A physical obstruction must reject the hit");
            notPending(ctx, player, "A hit through a wall cannot queue Limbo");
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "grim-reaper-entities", tickLimit = 95)
    public void invulnerableCreativeAndSpectatorTargetsCannotQueueLimbo(TestContext ctx) {
        afterJoinProtection(ctx, 1, arena -> {
            var player = arena.players.getFirst(); var small = arena.small();
            player.setInvulnerable(true);
            ctx.assertTrue(!small.tryAttack(player) && player.getHealth() == 100, "Damage immunity must make the melee hit unsuccessful");
            notPending(ctx, player, "An invulnerable player cannot trigger a transfer");
            player.setInvulnerable(false); player.changeGameMode(GameMode.CREATIVE);
            ctx.assertTrue(!small.tryAttack(player) && player.getHealth() == 100, "Creative immunity must remain intact");
            notPending(ctx, player, "Creative players must not be sent by an unsuccessful melee hit");
            player.changeGameMode(GameMode.SPECTATOR);
            ctx.assertTrue(!small.tryAttack(player), "Spectators must not take a physical melee hit");
            notPending(ctx, player, "Spectators cannot queue a transfer");
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "grim-reaper-entities", tickLimit = 95)
    public void theLargeReaperDealsRealMeleeDamageWithoutRequestingLimbo(TestContext ctx) {
        afterJoinProtection(ctx, 1, arena -> {
            var player = arena.players.getFirst(); var large = arena.large();
            ctx.assertTrue(ctx.getWorld().spawnEntity(large), "The actual large hostile entity must be spawnable");
            ctx.assertTrue(large.tryAttack(player) && Math.abs(player.getHealth() - 88) < 0.001,
                    "Normal-difficulty unarmored melee damage from the large Reaper must be exactly twelve HP");
            notPending(ctx, player, "The large Reaper must use ordinary melee without the small variant's Limbo ability");
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "grim-reaper-entities", tickLimit = 95)
    public void oneSuccessfulSmallHitQueuesExactlyOneTransferAndOtherSmallReapersWait(TestContext ctx) {
        afterJoinProtection(ctx, 1, arena -> {
            var player = arena.players.getFirst(); var first = arena.small();
            ctx.assertTrue(ctx.getWorld().spawnEntity(first), "The actual small hostile entity must be spawnable");
            ctx.assertTrue(first.tryAttack(player) && Math.abs(player.getHealth() - 92) < 0.001,
                    "The small Reaper must deal exactly eight HP on a successful physical hit");
            ctx.assertTrue(LimboTeleportManager.isPending(player.getUuid()), "One real successful small hit must queue the server's arrival manager");
            arena.place(player, 0.9, 0); var second = arena.small();
            ctx.assertTrue(!first.tryAttack(player) && !second.tryAttack(player) && player.getHealth() == 92,
                    "During the asynchronous arrival neither the same nor another small Reaper may apply another melee hit");
            ctx.assertTrue(!LimboTeleportManager.send(player), "The manager must refuse another request for a queued player");
            var tag = new NbtCompound(); first.writeCustomDataToNbt(tag);
            var otherTag = new NbtCompound(); second.writeCustomDataToNbt(otherTag);
            ctx.assertTrue(!tag.contains("LimboTransferCooldown") && !otherTag.contains("LimboTransferCooldown"),
                    "Entity saves must not retain a global ability cooldown that would block attacks on other players");
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "grim-reaper-entities", tickLimit = 95)
    public void aLethalSmallHitCannotQueueADeadPlayer(TestContext ctx) {
        afterJoinProtection(ctx, 1, arena -> {
            var player = arena.players.getFirst(); var small = arena.small(); player.setHealth(1);
            ctx.assertTrue(small.tryAttack(player) && !player.isAlive(), "The fixture must actually receive a lethal successful melee hit");
            notPending(ctx, player, "A lethal blow cannot queue a dead player for a later transfer");
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "grim-reaper-entities", tickLimit = 95)
    public void theSameSmallReaperCanSendDifferentPlayersAndLegacyEntityCooldownNeverBlocksNewHits(TestContext ctx) {
        afterJoinProtection(ctx, 3, arena -> {
            var firstPlayer = arena.players.get(0); var otherPlayer = arena.players.get(1); var thirdPlayer = arena.players.get(2);
            var small = arena.small();
            ctx.assertTrue(small.tryAttack(firstPlayer) && firstPlayer.getHealth() == 92
                            && LimboTeleportManager.isPending(firstPlayer.getUuid()),
                    "The first successful physical hit must queue that player's arrival");
            arena.place(otherPlayer, 0.9, 0);
            ctx.assertTrue(small.tryAttack(otherPlayer) && otherPlayer.getHealth() == 92
                            && LimboTeleportManager.isPending(otherPlayer.getUuid()),
                    "The same small Reaper must also send a different player struck immediately afterward");
            ctx.assertTrue(LimboTeleportManager.isPending(firstPlayer.getUuid())
                            && !LimboTeleportManager.send(firstPlayer) && !LimboTeleportManager.send(otherPlayer),
                    "Both distinct players must keep independent pending arrivals, each protected against duplicate requests");
            var nbt = new NbtCompound(); small.writeCustomDataToNbt(nbt);
            nbt.putInt("LimboTransferCooldown", 40);
            var restored = arena.small(); restored.readCustomDataFromNbt(nbt);
            arena.place(thirdPlayer, 0.9, 0);
            ctx.assertTrue(restored.tryAttack(thirdPlayer) && thirdPlayer.getHealth() == 92
                            && LimboTeleportManager.isPending(thirdPlayer.getUuid()),
                    "Legacy saved entity cooldowns must not stop a new player's successful hit from requesting Limbo");
            var resaved = new NbtCompound(); restored.writeCustomDataToNbt(resaved);
            ctx.assertTrue(!resaved.contains("LimboTransferCooldown"), "A new save must discard the obsolete entity cooldown field");
        });
    }
}
