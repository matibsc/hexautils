package dev.matibsc.hexautils.resurrection;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.WorldSavePath;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import static net.minecraft.server.command.CommandManager.*;

public final class SoulCommands {
    private SoulCommands() { }
    public static void initialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(
                literal("hexautils").requires(source -> source.hasPermissionLevel(2))
                        .then(literal("user").then(argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    var names = new HashSet<>(SoulData.get(ctx.getSource().getServer()).knownPlayers().values());
                                    Collections.addAll(names, ctx.getSource().getServer().getPlayerManager().getPlayerNames());
                                    Collections.addAll(names, ctx.getSource().getServer().getPlayerManager().getUserBanList().getNames());
                                    return CommandSource.suggestMatching(names, builder);
                                }).then(literal("alma")
                                        .then(literal("give").then(argument("cantidad", IntegerArgumentType.integer(1, SoulData.MAX_SOULS)).executes(ctx -> change(ctx, 1))))
                                        .then(literal("remove").then(argument("cantidad", IntegerArgumentType.integer(1, SoulData.MAX_SOULS)).executes(ctx -> change(ctx, -1))))
                                        .then(literal("reset").executes(ctx -> change(ctx, 0))))))));
    }
    private static int change(CommandContext<ServerCommandSource> ctx, int direction) throws CommandSyntaxException {
        var server = ctx.getSource().getServer(); var data = SoulData.get(server);
        String name = StringArgumentType.getString(ctx, "player");
        var online = server.getPlayerManager().getPlayer(name);
        GameProfile profile = online == null ? null : online.getGameProfile();
        if (profile == null) {
            for (var entry : data.knownPlayers().entrySet()) if (entry.getValue().equalsIgnoreCase(name)) {
                profile = new GameProfile(entry.getKey(), entry.getValue()); break;
            }
        }
        if (profile == null) for (var banned : ResurrectionManager.bannedPlayers(server))
            if (banned.getName().equalsIgnoreCase(name)) { profile = banned; break; }
        // Worlds created before this feature already have UUID player files. Resolve their cached profiles
        // without a remote Mojang lookup or inventing an offline UUID for a name that never joined.
        if (profile == null && server.getUserCache() != null) {
            var directory = server.getSavePath(WorldSavePath.PLAYERDATA);
            if (Files.isDirectory(directory)) try (var files = Files.list(directory)) {
                for (var file : files.filter(path -> path.getFileName().toString().endsWith(".dat")).toList()) {
                    String uuid = file.getFileName().toString().replaceFirst("\\.dat$", "");
                    try {
                        var cached = server.getUserCache().getByUuid(UUID.fromString(uuid));
                        if (cached.isPresent() && cached.get().getName().equalsIgnoreCase(name)) { profile = cached.get(); break; }
                    } catch (IllegalArgumentException ignored) { }
                }
            } catch (IOException ignored) { }
        }
        if (profile == null) throw error("No se encontró al jugador \"" + name + "\". Debe haber entrado antes al servidor.");
        int previous = data.souls(profile.getId()), amount = direction == 0 ? 1 : IntegerArgumentType.getInteger(ctx, "cantidad");
        long next = direction == 0 ? SoulData.DEFAULT_SOULS : (long)previous + (long)direction * amount;
        if (next < 0) throw error("El jugador " + profile.getName() + " solo dispone de " + previous + " alma(s).");
        if (next > SoulData.MAX_SOULS) throw error("El saldo de almas supera el límite permitido.");
        data.setSouls(profile.getId(), profile.getName(), (int)next);
        try { data.flush(server); }
        catch (IOException failure) {
            data.setSouls(profile.getId(), profile.getName(), previous);
            throw error("No se pudo guardar el saldo de almas. No se aplicó el cambio.");
        }
        String message = direction == 0 ? "Las almas de " + profile.getName() + " se restablecieron a 1."
                : (direction > 0 ? "Se añadieron " : "Se retiraron ") + amount + " alma(s) "
                + (direction > 0 ? "a " : "de ") + profile.getName() + ". Saldo: " + next + ".";
        ctx.getSource().sendFeedback(() -> Text.literal(message).formatted(Formatting.AQUA), false); return 1;
    }
    private static CommandSyntaxException error(String message) {
        return new SimpleCommandExceptionType(Text.literal(message).formatted(Formatting.RED)).create();
    }
}
