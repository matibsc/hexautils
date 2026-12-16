package dev.matibsc.hexautils.resurrection;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import java.io.IOException;
import static net.minecraft.server.command.CommandManager.literal;

/** A deliberately local developer tool, absent from dedicated and published LAN command trees. */
public final class FogataDevCommands {
    private FogataDevCommands() { }
    public static boolean allowedMode(boolean singleplayer, boolean publishedLan) { return singleplayer && !publishedLan; }
    public static boolean allowed(MinecraftServer server) { return allowedMode(server.isSingleplayer(), server.isRemote()); }
    public static void initialize() {
        FogataDevPlayers.initialize();
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(
                literal("hexautils").requires(source -> source.hasPermissionLevel(2))
                        .then(literal("dev").requires(source -> source.hasPermissionLevel(2) && allowed(source.getServer()))
                                .then(literal("fogata").executes(ctx -> setup(ctx))
                                        .then(literal("reset").executes(ctx -> setup(ctx)))
                                        .then(literal("clear").executes(FogataDevCommands::clear))))));
    }
    private static void check(ServerCommandSource source) throws CommandSyntaxException {
        if (!source.hasPermissionLevel(2) || !allowed(source.getServer()))
            throw error("La prueba de fogata solo está disponible en un mundo de un jugador, sin publicar en LAN.");
    }
    private static int setup(CommandContext<ServerCommandSource> context) throws CommandSyntaxException {
        var source = context.getSource(); check(source);
        try { FogataDevPlayers.reset(source.getServer()); }
        catch (IOException | IllegalStateException failure) { throw error("No se pudo preparar la prueba de fogata: " + failure.getMessage()); }
        source.sendFeedback(() -> Text.literal("Modo Development activado.").formatted(Formatting.AQUA), false);
        return FogataDevPlayers.PROFILE_COUNT;
    }
    private static int clear(CommandContext<ServerCommandSource> context) throws CommandSyntaxException {
        var source = context.getSource(); check(source);
        try { FogataDevPlayers.clear(source.getServer()); }
        catch (IOException failure) { throw error("No se pudo completar la limpieza de la prueba de fogata."); }
        source.sendFeedback(() -> Text.literal("Modo Development desactivado.").formatted(Formatting.AQUA), false); return 1;
    }
    private static CommandSyntaxException error(String message) {
        return new SimpleCommandExceptionType(Text.literal(message).formatted(Formatting.RED)).create();
    }
}
