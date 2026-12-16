package dev.matibsc.hexautils.limbo;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.matibsc.hexautils.network.AdminPanelNetwork;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class LimboChangesCommands {
    private LimboChangesCommands() {}

    public static void initialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
                dispatcher.register(literal("hexautils")
                        .requires(source -> source.hasPermissionLevel(AdminPanelNetwork.PERMISSION_LEVEL))
                        .then(literal("cambios").then(literal("pesadilla_limbo")
                                .executes(LimboChangesCommands::status)
                                .then(literal("set")
                                        .then(literal("enable").executes(ctx -> enabled(ctx, true)))
                                        .then(literal("disable").executes(ctx -> enabled(ctx, false))))
                                .then(literal("modify").then(literal("probability")
                                        .then(argument("porcentaje", IntegerArgumentType.integer(1, 100))
                                                .executes(LimboChangesCommands::probability))))))));
    }

    private static int enabled(CommandContext<ServerCommandSource> ctx, boolean enabled) {
        LimboNightmareConfig.get(ctx.getSource().getServer()).setEnabled(enabled);
        feedback(ctx, "Pesadilla del Limbo " + (enabled ? "activada." : "desactivada."));
        return 1;
    }

    private static int probability(CommandContext<ServerCommandSource> ctx) {
        int probability = IntegerArgumentType.getInteger(ctx, "porcentaje");
        LimboNightmareConfig.get(ctx.getSource().getServer()).setProbability(probability);
        feedback(ctx, "Probabilidad de aparición establecida en " + probability + "%.");
        return 1;
    }

    private static int status(CommandContext<ServerCommandSource> ctx) {
        var config = LimboNightmareConfig.get(ctx.getSource().getServer());
        feedback(ctx, "Pesadilla del Limbo: " + (config.enabled() ? "activada" : "desactivada")
                + " · Probabilidad: " + config.probability() + "%.");
        return 1;
    }

    private static void feedback(CommandContext<ServerCommandSource> ctx, String message) {
        ctx.getSource().sendMessage(Text.literal(message).formatted(Formatting.GOLD));
    }
}
