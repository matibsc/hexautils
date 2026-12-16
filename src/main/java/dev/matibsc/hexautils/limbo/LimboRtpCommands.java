package dev.matibsc.hexautils.limbo;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.*;
import dev.matibsc.hexautils.network.AdminPanelNetwork;
import dev.matibsc.hexautils.world.limbo.LimboWorldgen;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import static net.minecraft.server.command.CommandManager.*;

public final class LimboRtpCommands {
    private LimboRtpCommands() { }
    public static void initialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(
                literal("hexautils").requires(source -> source.hasPermissionLevel(AdminPanelNetwork.PERMISSION_LEVEL))
                        .then(literal("limbo").then(literal("rtp")
                                .then(literal("create").then(argument("nombre", StringArgumentType.string())
                                        .then(argument("x", IntegerArgumentType.integer(-29_999_984, 29_999_984))
                                                .then(argument("y", IntegerArgumentType.integer(1, 253))
                                                        .then(argument("z", IntegerArgumentType.integer(-29_999_984, 29_999_984))
                                                                .executes(LimboRtpCommands::create))))))
                                .then(literal("list").executes(LimboRtpCommands::list))
                                .then(literal("remove").then(argument("nombre", StringArgumentType.string())
                                        .suggests((ctx, builder) -> CommandSource.suggestMatching(
                                                LimboRtpManager.get(ctx.getSource().getServer()).list().stream()
                                                        .map(point -> StringArgumentType.escapeIfRequired(point.name())), builder))
                                        .executes(LimboRtpCommands::remove)))))));
    }
    private static int create(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        String name = StringArgumentType.getString(ctx, "nombre");
        if (!LimboRtpManager.validName(name)) throw error("Nombre inválido: usa hasta 64 letras, números, guiones o guiones bajos.");
        var position = new BlockPos(IntegerArgumentType.getInteger(ctx, "x"),
                IntegerArgumentType.getInteger(ctx, "y"), IntegerArgumentType.getInteger(ctx, "z"));
        var world = ctx.getSource().getServer().getWorld(LimboWorldgen.WORLD_KEY);
        if (world == null) throw error("La dimensión Limbo no está disponible.");
        if (!world.getWorldBorder().contains(position)) throw error("Las coordenadas están fuera del límite del Limbo.");
        if (!LimboRtpManager.get(ctx.getSource().getServer()).create(new LimboRtpPoint(name, position)))
            throw error("Ya existe un punto de aparición del Limbo llamado \"" + name + "\".");
        feedback(ctx, "Punto de aparición del Limbo \"" + name + "\" creado en " + coordinates(position) + ".");
        return 1;
    }
    private static int remove(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        String name = StringArgumentType.getString(ctx, "nombre");
        if (!LimboRtpManager.get(ctx.getSource().getServer()).remove(name))
            throw error("No existe un punto de aparición del Limbo llamado \"" + name + "\".");
        feedback(ctx, "Punto de aparición del Limbo \"" + name + "\" eliminado."); return 1;
    }
    private static int list(CommandContext<ServerCommandSource> ctx) {
        var points = LimboRtpManager.get(ctx.getSource().getServer()).list();
        if (points.isEmpty()) { feedback(ctx, "No hay puntos de aparición del Limbo registrados."); return 0; }
        feedback(ctx, "Puntos de aparición del Limbo: " + points.size() + ".");
        for (var point : points) feedback(ctx, "• " + point.name() + " · " + coordinates(point.position()));
        return points.size();
    }
    private static String coordinates(BlockPos pos) { return "(" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + ")"; }
    private static void feedback(CommandContext<ServerCommandSource> ctx, String text) {
        ctx.getSource().sendMessage(Text.literal(text).formatted(Formatting.LIGHT_PURPLE));
    }
    private static CommandSyntaxException error(String text) {
        return new SimpleCommandExceptionType(Text.literal(text).formatted(Formatting.LIGHT_PURPLE)).create();
    }
}
