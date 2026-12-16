package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Real command dispatch and player dimension transitions, using connected test players. */
public final class DimensionTeleportGameTests implements FabricGameTest {
    private static final class Player extends ServerPlayerEntity {
        final boolean operator;
        String feedback = "";

        Player(TestContext context, ConnectedClientData data, boolean operator) {
            super(context.getWorld().getServer(), context.getWorld(), data.gameProfile(), data.syncedOptions());
            this.operator = operator;
        }

        @Override protected int getPermissionLevel() { return operator ? 2 : 0; }
        @Override public void sendMessage(Text message) {
            feedback = message.getString();
            super.sendMessage(message);
        }
    }

    private static final class Players implements AutoCloseable {
        final TestContext context;
        final String tag = "limbotp_" + UUID.randomUUID().toString().replace("-", "");
        final List<Player> players = new ArrayList<>();
        final Map<Player, EmbeddedChannel> channels = new HashMap<>();

        Players(TestContext context) {
            this.context = context;
            for (int x = 1; x < 7; x++) for (int z = 1; z < 5; z++) {
                context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
                for (int y = 2; y < 6; y++) context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
            }
        }

        Player create(boolean operator) {
            var data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(),
                    "limbotp" + UUID.randomUUID().toString().substring(0, 8)), false);
            var player = new Player(context, data, operator);
            var connection = new ClientConnection(NetworkSide.SERVERBOUND);
            channels.put(player, new EmbeddedChannel(connection));
            player.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
            player.changeGameMode(GameMode.CREATIVE);
            var position = context.getAbsolutePos(new BlockPos(2, 2, 2));
            player.teleport(context.getWorld(), position.getX() + 0.5, position.getY(), position.getZ() + 0.5, 0, 0);
            player.addCommandTag(tag);
            players.add(player);
            return player;
        }

        @Override public void close() {
            for (var player : players) {
                player.getServer().getPlayerManager().remove(player);
                channels.get(player).finishAndReleaseAll();
            }
        }
    }

    private static int execute(ServerCommandSource source, String command) {
        try { return source.getServer().getCommandManager().getDispatcher().execute(command, source); }
        catch (CommandSyntaxException expected) { return 0; }
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void operatorsOnlyAndInvalidCommandsDoNotMovePlayers(TestContext context) {
        try (var group = new Players(context)) {
            var operator = group.create(true);
            var player = group.create(false);
            var before = player.getPos();
            context.assertEquals(0, execute(player.getCommandSource(), "hexautils tp @s limbo 0 80 0"),
                    "A non-operator must not dispatch teleport");
            context.assertEquals(before, player.getPos(), "Denied teleport must leave position untouched");
            context.assertEquals(0, execute(operator.getCommandSource().withLevel(1), "hexautils tp @s limbo 0 80 0"),
                    "Permission level 1 must not satisfy the operator level 2 requirement");
            before = operator.getPos();
            for (String command : List.of(
                    "hexautils tp @s limbo 0 80",
                    "hexautils tp @s limbo 0 80 0 trailing",
                    "hexautils tp @s limbo NaN 80 0",
                    "hexautils tp @s limbo 30000000 80 0",
                    "hexautils tp @s minecraft:limbo 0 80 0",
                    "hexautils tp @s hexautils:missing_dimension 0 80 0")) {
                context.assertEquals(0, execute(operator.getCommandSource(), command), "Invalid command must reject: " + command);
                context.assertEquals(before, operator.getPos(), "Invalid teleport must not move its target");
            }
        }
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void playerSelectorsAndNamesKeepCoordinatesExact(TestContext context) {
        try (var group = new Players(context)) {
            var operator = group.create(true);
            var other = group.create(false);
            context.assertEquals(2, execute(operator.getCommandSource(),
                    "hexautils tp @a[tag=" + group.tag + "] overworld 0 100 0"), "@a must move both selected players");
            for (var player : group.players) context.assertEquals(new Vec3d(0, 100, 0), player.getPos(),
                    "Integer coordinates must not be centered on a block");

            for (String selector : List.of("@p[tag=" + group.tag + "]", "@r[tag=" + group.tag + "]")) {
                context.assertEquals(1, execute(operator.getCommandSource(),
                        "hexautils tp " + selector + " overworld -0.125 101.75 4.875"),
                        "Nearest/random player selectors must execute: " + selector);
            }
            context.assertEquals(1, execute(operator.getCommandSource(),
                    "hexautils tp @s overworld -12.25 102.5 9.125"), "@s must target the executing player");
            context.assertEquals(new Vec3d(-12.25, 102.5, 9.125), operator.getPos(), "Fractional coordinates must remain exact");
            context.assertEquals(1, execute(operator.getCommandSource(),
                    "hexautils tp " + other.getGameProfile().getName() + " overworld 3.25 103.125 -5.75"),
                    "Explicit player names must resolve");
            context.assertEquals(new Vec3d(3.25, 103.125, -5.75), other.getPos(), "Named player's fractional coordinates must remain exact");
            context.assertTrue(operator.feedback.startsWith("Se teletransportó a ") && operator.feedback.contains("Overworld"),
                    "Teleport success feedback must be Spanish");
        }
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 200)
    public void limboRoundTripPreservesPlayerStateAndRotation(TestContext context) {
        try (var group = new Players(context)) {
            var player = group.create(true);
            var limbo = player.getServer().getWorld(RegistryKey.of(RegistryKeys.WORLD, Identifier.of("hexautils", "limbo")));
            context.assertTrue(limbo != null, "Limbo must be an actual loaded ServerWorld");
            var relic = new ItemStack(Items.DIAMOND, 13);
            relic.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Reliquia de prueba"));
            player.getInventory().setStack(7, relic);
            player.setHealth(13);
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 600, 0));
            player.getHungerManager().setFoodLevel(12);
            player.experienceLevel = 17;
            player.totalExperience = 431;
            player.experienceProgress = 0.375f;
            player.getAbilities().flying = true;
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 600, 2));
            player.setYaw(137.25f);
            player.setPitch(-32.5f);
            player.setHeadYaw(137.25f);
            player.setVelocity(0.125, -0.05, 0.25);
            player.fallDistance = 2.5f;
            var inventory = player.getInventory().getStack(7).copy();
            var velocity = player.getVelocity();
            context.assertEquals(4.0f, player.getAbsorptionAmount(), "Absorption fixture must begin with four valid points");
            for (String dimension : List.of("limbo", "overworld", "hexautils:limbo", "minecraft:overworld")) {
                context.assertEquals(1, execute(player.getCommandSource(),
                        "hexautils tp @s " + dimension + " 0.125 180.75 -0.25"), "Dimension alias or full ID must execute: " + dimension);
                context.assertTrue(player.getServerWorld() == (dimension.contains("limbo") ? limbo : player.getServer().getOverworld()),
                        "Teleport must change the player's real server world");
                context.assertEquals(new Vec3d(0.125, 180.75, -0.25), player.getPos(), "Dimension transition must use exact coordinates");
                context.assertEquals(137.25f, player.getYaw(), "Yaw must survive teleport");
                context.assertEquals(-32.5f, player.getPitch(), "Pitch must survive teleport");
                context.assertTrue(ItemStack.areEqual(inventory, player.getInventory().getStack(7)), "Inventory must survive teleport");
                context.assertEquals(13.0f, player.getHealth(), "Health must survive teleport");
                context.assertEquals(4.0f, player.getAbsorptionAmount(), "Absorption must survive teleport");
                context.assertEquals(600, player.getStatusEffect(StatusEffects.ABSORPTION).getDuration(),
                        "Absorption effect must survive teleport");
                context.assertEquals(12, player.getHungerManager().getFoodLevel(), "Food level must survive teleport");
                context.assertEquals(17, player.experienceLevel, "Experience level must survive teleport");
                context.assertEquals(431, player.totalExperience, "Total experience must survive teleport");
                context.assertEquals(0.375f, player.experienceProgress, "Experience progress must survive teleport");
                context.assertEquals(2, player.getStatusEffect(StatusEffects.RESISTANCE).getAmplifier(), "Status effects must survive teleport");
                context.assertEquals(600, player.getStatusEffect(StatusEffects.RESISTANCE).getDuration(), "Effect duration must survive teleport");
                context.assertEquals(GameMode.CREATIVE, player.interactionManager.getGameMode(), "Game mode must survive teleport");
                context.assertTrue(player.getAbilities().allowFlying && player.getAbilities().invulnerable && player.getAbilities().flying,
                        "Abilities and current flight state must survive teleport");
                context.assertEquals(velocity, player.getVelocity(), "Velocity must survive teleport");
                context.assertEquals(2.5f, player.fallDistance, "Fall state must survive teleport");
            }
        }
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 200)
    public void registeredVanillaDimensionIdsRemainExtensible(TestContext context) {
        try (var group = new Players(context)) {
            var player = group.create(true);
            var nether = player.getServer().getWorld(World.NETHER);
            context.assertTrue(nether != null, "The test server must also expose the Nether registry key");
            context.assertEquals(1, execute(player.getCommandSource(),
                    "hexautils tp @s minecraft:the_nether 0.25 100.5 -1.75"), "A loaded dimension ID must work without special command code");
            context.assertTrue(player.getServerWorld() == nether, "Full registry ID must resolve the actual Nether world");
            context.assertEquals(new Vec3d(0.25, 100.5, -1.75), player.getPos(), "Cross-dimension coordinates must remain exact");
        }
        context.complete();
    }
}
