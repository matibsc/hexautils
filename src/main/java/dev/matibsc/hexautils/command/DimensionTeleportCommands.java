package dev.matibsc.hexautils.command;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import dev.matibsc.hexautils.network.AdminPanelNetwork;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.command.argument.IdentifierArgumentType;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Stream;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** Server-authoritative teleportation into any loaded dimension, without creating portals. */
public final class DimensionTeleportCommands {
    private static final Identifier LIMBO = Identifier.of("hexautils", "limbo");
    private static final DynamicCommandExceptionType UNKNOWN_DIMENSION = new DynamicCommandExceptionType(
            id -> Text.literal("La dimensión " + id + " no está disponible."));

    private DimensionTeleportCommands() {}

    public static void initialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(
                literal("hexautils").requires(source -> source.hasPermissionLevel(AdminPanelNetwork.PERMISSION_LEVEL))
                        .then(literal("tp")
                                .then(argument("targets", EntityArgumentType.players())
                                        .then(argument("dimension", IdentifierArgumentType.identifier())
                                                .suggests((context, builder) -> CommandSource.suggestMatching(Stream.concat(
                                                        Stream.of("limbo", "overworld"), context.getSource().getWorldKeys()
                                                                .stream().map(key -> key.getValue().toString())).distinct(), builder))
                                                .then(argument("x", DoubleArgumentType.doubleArg(-29_999_984, 29_999_984))
                                                        .then(argument("y", DoubleArgumentType.doubleArg(-20_000_000, 20_000_000))
                                                                .then(argument("z", DoubleArgumentType.doubleArg(-29_999_984, 29_999_984))
                                                                        .executes(DimensionTeleportCommands::teleport)))))))));
    }

    private static int teleport(CommandContext<ServerCommandSource> context) throws CommandSyntaxException {
        Identifier requested = IdentifierArgumentType.getIdentifier(context, "dimension");
        String token = context.getNodes().stream().filter(node -> node.getNode().getName().equals("dimension"))
                .findFirst().map(node -> node.getRange().get(context.getInput())).orElse(requested.toString());
        Identifier id = token.equals("limbo") ? LIMBO : requested;
        var world = context.getSource().getServer().getWorld(RegistryKey.of(RegistryKeys.WORLD, id));
        if (world == null) throw UNKNOWN_DIMENSION.create(id);

        double x = DoubleArgumentType.getDouble(context, "x");
        double y = DoubleArgumentType.getDouble(context, "y");
        double z = DoubleArgumentType.getDouble(context, "z");
        int count = 0;
        for (var player : EntityArgumentType.getPlayers(context, "targets")) {
            var velocity = player.getVelocity();
            float fallDistance = player.fallDistance;
            if (player.teleport(world, x, y, z, Set.of(), player.getYaw(), player.getPitch())) {
                player.setVelocity(velocity);
                player.fallDistance = fallDistance;
                count++;
            }
        }
        int teleported = count;
        String destination = id.equals(LIMBO) ? "al Limbo"
                : id.equals(Identifier.ofVanilla("overworld")) ? "al Overworld" : "a " + id;
        var message = Text.literal("Se teletransportó a " + teleported
                + (teleported == 1 ? " jugador " : " jugadores ") + destination
                + " (" + coordinate(x) + ", " + coordinate(y) + ", " + coordinate(z) + ").");
        var source = context.getSource();
        source.sendFeedback(() -> message, true);
        var player = source.getPlayer();
        if (player != null && !player.shouldReceiveFeedback()) source.sendMessage(message);
        return count;
    }

    private static String coordinate(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
