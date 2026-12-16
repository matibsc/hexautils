package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import dev.matibsc.hexautils.entity.TikiWarriorEntity;
import dev.matibsc.hexautils.registry.ModEntities;
import dev.matibsc.hexautils.registry.ModItems;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.BlockState;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.Registries;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Combat calibration uses real armor, enchantments and fully charged player critical attacks. */
public final class TikiWarriorGameTests implements FabricGameTest {
    private static final class Arena implements AutoCloseable {
        final TestContext ctx;
        final Vec3d origin;
        final ServerPlayerEntity player;
        final EmbeddedChannel channel;
        final Difficulty difficulty;
        final List<TikiWarriorEntity> warriors = new ArrayList<>();
        final Map<BlockPos, BlockState> previousBlocks = new HashMap<>();
        boolean closed;

        Arena(TestContext ctx) {
            this.ctx = ctx;
            origin = ctx.getAbsolute(new Vec3d(3.5, 80, 3.5));
            for (int x = -3; x <= 14; x++) for (int z = -3; z <= 5; z++) {
                put(new BlockPos(x, 79, z), Blocks.STONE.getDefaultState());
                for (int y = 80; y <= 84; y++) put(new BlockPos(x, y, z), Blocks.AIR.getDefaultState());
            }
            difficulty = ctx.getWorld().getDifficulty();
            ctx.getWorld().getServer().setDifficulty(Difficulty.NORMAL, true);
            var data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(),
                    "warrior" + UUID.randomUUID().toString().substring(0, 8)), false);
            player = new ServerPlayerEntity(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions());
            var connection = new ClientConnection(NetworkSide.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            player.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
            player.changeGameMode(GameMode.SURVIVAL);
            player.setNoGravity(true);
            player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(100);
            player.setHealth(100);
            placePlayer(origin.add(0.9, 0, 0));
        }

        void put(BlockPos relative, BlockState state) {
            BlockPos absolute = ctx.getAbsolutePos(relative);
            previousBlocks.putIfAbsent(absolute, ctx.getWorld().getBlockState(absolute));
            ctx.getWorld().setBlockState(absolute, state, 3);
        }

        TikiWarriorEntity warrior(boolean iron, Vec3d position, boolean ai) {
            var entity = (iron ? ModEntities.IRON_TIKI_WARRIOR : ModEntities.TIKI_WARRIOR).create(ctx.getWorld());
            entity.setPosition(position);
            entity.setAiDisabled(!ai);
            ctx.getWorld().spawnEntity(entity);
            warriors.add(entity);
            return entity;
        }

        void placePlayer(Vec3d position) {
            player.teleport(ctx.getWorld(), position.x, position.y, position.z, 0, 0);
            player.setVelocity(Vec3d.ZERO);
            player.timeUntilRegen = 0;
        }

        void diamondProtection() {
            var protection = ctx.getWorld().getRegistryManager().get(RegistryKeys.ENCHANTMENT)
                    .getEntry(Enchantments.PROTECTION).orElseThrow();
            var items = new net.minecraft.item.Item[]{Items.DIAMOND_BOOTS, Items.DIAMOND_LEGGINGS, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_HELMET};
            var slots = new EquipmentSlot[]{EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
            for (int i = 0; i < items.length; i++) {
                var stack = new ItemStack(items[i]); stack.addEnchantment(protection, 4); player.equipStack(slots[i], stack);
            }
            player.playerTick();
        }

        void critical(TikiWarriorEntity target) {
            placePlayer(target.getPos().add(0.9, 0, 0));
            for (int tick = 0; tick < 25; tick++) player.playerTick();
            player.setOnGround(false);
            player.setSprinting(false);
            player.fallDistance = 1;
            target.timeUntilRegen = 0;
            ctx.assertTrue(player.getAttackCooldownProgress(0.5f) > 0.99f, "The sword must be fully charged before the real critical attack");
            player.attack(target);
            target.setVelocity(Vec3d.ZERO);
        }

        void at(long tick, Runnable action) {
            ctx.runAtTick(tick, () -> {
                try { action.run(); }
                catch (RuntimeException | Error error) { close(); throw error; }
            });
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            for (var entity : warriors) entity.discard();
            player.getServer().getPlayerManager().remove(player);
            channel.finishAndReleaseAll();
            previousBlocks.forEach((pos, state) -> ctx.getWorld().setBlockState(pos, state, 3));
            ctx.getWorld().getServer().setDifficulty(difficulty, true);
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "warrior-registration")
    public void bothVariantsHaveDistinctStatsAndCreativeEggs(TestContext ctx) {
        var normal = ModEntities.TIKI_WARRIOR.create(ctx.getWorld());
        var iron = ModEntities.IRON_TIKI_WARRIOR.create(ctx.getWorld());
        ctx.assertTrue(!normal.isIron() && iron.isIron() && normal.getMaxHealth() == 30 && iron.getMaxHealth() == 36
                        && normal.getArmor() == 0 && iron.getArmor() == 2,
                "The two registered hostile types must retain their own durability and texture variant");
        ctx.assertTrue(Registries.ENTITY_TYPE.getId(normal.getType()).getPath().equals("tiki_guerrero")
                        && Registries.ENTITY_TYPE.getId(iron.getType()).getPath().equals("tiki_guerrero_de_hierro")
                        && Registries.ITEM.getId(ModItems.TIKI_WARRIOR_SPAWN_EGG).getPath().equals("huevo_tiki_guerrero")
                        && Registries.ITEM.getId(ModItems.IRON_TIKI_WARRIOR_SPAWN_EGG).getPath().equals("huevo_tiki_guerrero_de_hierro"),
                "Both entities and their spawn eggs must have Spanish registry IDs");
        ctx.assertTrue(normal.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) == 16.0161125
                        && iron.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) == 16.0161125,
                "Both variants must deal exactly fifty percent of their previous base melee damage");
        ctx.assertTrue(((SpawnEggItem)ModItems.TIKI_WARRIOR_SPAWN_EGG).getEntityType(new ItemStack(ModItems.TIKI_WARRIOR_SPAWN_EGG)) == normal.getType()
                        && ((SpawnEggItem)ModItems.IRON_TIKI_WARRIOR_SPAWN_EGG).getEntityType(new ItemStack(ModItems.IRON_TIKI_WARRIOR_SPAWN_EGG)) == iron.getType(),
                "Each egg must spawn its actual warrior variant");
        ModItems.MAIN_GROUP.updateEntries(new ItemGroup.DisplayContext(FeatureFlags.DEFAULT_ENABLED_FEATURES, true, ctx.getWorld().getRegistryManager()));
        ctx.assertTrue(ModItems.MAIN_GROUP.getDisplayStacks().stream().anyMatch(s -> s.isOf(ModItems.TIKI_WARRIOR_SPAWN_EGG))
                        && ModItems.MAIN_GROUP.getDisplayStacks().stream().anyMatch(s -> s.isOf(ModItems.IRON_TIKI_WARRIOR_SPAWN_EGG)),
                "Both spawn eggs must be available in the real Hexa Utils creative tab");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "warrior-protection", tickLimit = 95)
    public void reducedDamageStillUsesFullDiamondProtectionFourMitigation(TestContext ctx) {
        var arena = new Arena(ctx);
        arena.diamondProtection();
        var normal = arena.warrior(false, arena.origin, false);
        var iron = arena.warrior(true, arena.origin.add(0, 0, 3), false);
        arena.at(66, () -> {
            try (arena) {
                ctx.assertTrue(arena.player.getArmor() == 20
                                && arena.player.getAttributeValue(EntityAttributes.GENERIC_ARMOR_TOUGHNESS) == 8,
                        "All vanilla diamond equipment modifiers must be applied");
                for (var warrior : new TikiWarriorEntity[]{normal, iron}) {
                    arena.placePlayer(warrior.getPos().add(0.9, 0, 0));
                    arena.player.setHealth(100);
                    ctx.assertTrue(warrior.tryAttack(arena.player), "A physical melee hit must succeed");
                    float actual = 100 - arena.player.getHealth();
                    ctx.assertTrue(Math.abs(actual - 2.07658) < 0.02,
                            "The halved base damage must still respect ordinary armor and Protection IV mitigation, got " + actual);
                    arena.placePlayer(warrior.getPos().add(10, 0, 0));
                    ctx.assertTrue(!warrior.tryAttack(arena.player), "Ordinary melee cannot damage a distant player");
                }
                ctx.complete();
            }
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "warrior-critical", tickLimit = 95)
    public void bothSurviveTwoAndDieOnTheThirdDiamondSharpnessThreeCritical(TestContext ctx) {
        var arena = new Arena(ctx);
        var sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.addEnchantment(ctx.getWorld().getRegistryManager().get(RegistryKeys.ENCHANTMENT)
                .getEntry(Enchantments.SHARPNESS).orElseThrow(), 3);
        arena.player.equipStack(EquipmentSlot.MAINHAND, sword);
        arena.player.playerTick();
        var normal = arena.warrior(false, arena.origin, false);
        var iron = arena.warrior(true, arena.origin.add(0, 0, 3), false);
        arena.at(66, () -> {
            try (arena) {
                float[] afterTwo = new float[2];
                int index = 0;
                for (var warrior : new TikiWarriorEntity[]{normal, iron}) {
                    for (int hit = 1; hit <= 3; hit++) {
                        arena.critical(warrior);
                        if (hit < 3) ctx.assertTrue(warrior.isAlive(), "Either variant must survive " + hit + " critical hits");
                        if (hit == 2) afterTwo[index] = warrior.getHealth();
                    }
                    ctx.assertTrue(!warrior.isAlive(), "The third real diamond Sharpness III critical must kill either variant");
                    index++;
                }
                ctx.assertTrue(afterTwo[1] > afterTwo[0], "The iron warrior must have more life remaining after identical critical hits");
                ctx.complete();
            }
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "warrior-ai", tickLimit = 165)
    public void normalHostileAiAcquiresApproachesAndAttacksAPlayer(TestContext ctx) {
        var arena = new Arena(ctx);
        arena.diamondProtection();
        var warrior = arena.warrior(false, arena.origin.add(8, 0, 0), true);
        double initialDistance = warrior.squaredDistanceTo(arena.player);
        arena.at(135, () -> {
            try (arena) {
                ctx.assertTrue(warrior.getTarget() == arena.player && warrior.squaredDistanceTo(arena.player) < initialDistance / 2,
                        "Normal hostile AI must acquire and physically approach its player target");
                ctx.assertTrue(arena.player.getHealth() < 100, "The vanilla melee goal must deliver real server damage after approaching");
                ctx.complete();
            }
        });
    }
}
