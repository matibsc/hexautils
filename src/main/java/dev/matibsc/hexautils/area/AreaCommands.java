package dev.matibsc.hexautils.area;

import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.*;
import dev.matibsc.hexautils.network.AdminPanelNetwork;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.command.*;
import net.minecraft.command.CommandSource;
import net.minecraft.text.*;
import net.minecraft.util.Formatting;
import static net.minecraft.server.command.CommandManager.*;

public final class AreaCommands {
    private static final int PAGE_SIZE = 8;
    private static RequiredArgumentBuilder<ServerCommandSource, String> name() {
        return argument("nombre", StringArgumentType.string()).suggests((ctx, builder) ->
                CommandSource.suggestMatching(AreaManager.get(ctx.getSource().getServer()).list().stream()
                        .map(r -> StringArgumentType.escapeIfRequired(r.name())), builder));
    }
    public static void initialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            var modify = name();
            var perms = literal("perms");
            for (var rule : AreaPermissions.Rule.values()) {
                String id = switch (rule) { case THROW_ENDER_PEARL -> "throwenderpearl"; case BUILD_BLOCKS -> "buildblocks"; case BREAK_BLOCKS -> "breakblocks"; };
                perms.then(literal(id).then(literal("enable").executes(ctx -> permission(ctx, rule, true)))
                        .then(literal("disable").executes(ctx -> permission(ctx, rule, false))));
            }
            modify.then(perms).then(literal("warning")
                    .then(literal("enable").executes(ctx -> warning(ctx, true)))
                    .then(literal("disable").executes(ctx -> warning(ctx, false))));
            dispatcher.register(literal("hexautils").requires(s -> s.hasPermissionLevel(AdminPanelNetwork.PERMISSION_LEVEL))
                    .then(literal("area")
                            .then(literal("give").then(literal("stick").executes(ctx -> {
                                var p = ctx.getSource().getPlayerOrThrow(); var stack = AreaSelectionManager.selector();
                                if (!p.getInventory().insertStack(stack)) p.dropItem(stack, false);
                                success(ctx, "area.hexautils.given"); return 1;
                            })))
                            .then(literal("create").then(argument("nombre", StringArgumentType.string()).executes(AreaCommands::create)))
                            .then(literal("list").executes(ctx -> list(ctx, 1)).then(argument("pagina", IntegerArgumentType.integer(1)).executes(ctx -> list(ctx, IntegerArgumentType.getInteger(ctx, "pagina")))))
                            .then(literal("info").then(name().executes(AreaCommands::info)))
                            .then(literal("remove").then(name().executes(ctx -> {
                                var r = region(ctx); AreaManager.get(ctx.getSource().getServer()).remove(r.name());
                                success(ctx, "area.hexautils.removed", r.name()); return 1;
                            })))
                            .then(literal("modify").then(modify))));
        });
    }
    private static int create(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        var player = ctx.getSource().getPlayerOrThrow();
        String name = StringArgumentType.getString(ctx, "nombre");
        if (!AreaManager.validName(name)) throw error("area.hexautils.invalid_name");
        var manager = AreaManager.get(ctx.getSource().getServer());
        if (manager.find(name) != null) throw error("area.hexautils.duplicate", name);
        var selection = AreaSelectionManager.get(player.getUuid());
        if (selection == null || selection.first() == null || selection.second() == null) throw error("area.hexautils.incomplete");
        if (!selection.dimension().equals(player.getWorld().getRegistryKey().getValue())) throw error("area.hexautils.wrong_dimension");
        manager.create(AreaRegion.between(name, selection.dimension(), selection.first(), selection.second()));
        success(ctx, "area.hexautils.created", name); return 1;
    }
    private static int permission(CommandContext<ServerCommandSource> ctx, AreaPermissions.Rule rule, boolean enabled) throws CommandSyntaxException {
        var r = region(ctx); AreaManager.get(ctx.getSource().getServer()).update(r.withPermission(rule, enabled));
        success(ctx, enabled ? "area.hexautils.permission_enabled" : "area.hexautils.permission_disabled", label(rule), r.name()); return 1;
    }
    private static int warning(CommandContext<ServerCommandSource> ctx, boolean enabled) throws CommandSyntaxException {
        var r = region(ctx); AreaManager.get(ctx.getSource().getServer()).update(r.withWarning(enabled));
        success(ctx, enabled ? "area.hexautils.warning_enabled" : "area.hexautils.warning_disabled", r.name()); return 1;
    }
    private static int info(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        var r = region(ctx);
        line(ctx, Text.translatable("area.hexautils.info.name", r.name()).formatted(Formatting.AQUA));
        line(ctx, Text.translatable("area.hexautils.info.dimension", r.dimension().toString()).formatted(Formatting.GRAY));
        line(ctx, Text.translatable("area.hexautils.info.min", r.min().getX(), r.min().getY(), r.min().getZ()).formatted(Formatting.GRAY));
        line(ctx, Text.translatable("area.hexautils.info.max", r.max().getX(), r.max().getY(), r.max().getZ()).formatted(Formatting.GRAY));
        for (var rule : AreaPermissions.Rule.values()) line(ctx, Text.empty().append(label(rule)).append(": ").append(
                Text.translatable(r.permissions().allows(rule) ? "area.hexautils.allowed" : "area.hexautils.blocked")
                        .formatted(r.permissions().allows(rule) ? Formatting.GREEN : Formatting.RED)));
        line(ctx, Text.translatable("area.hexautils.info.warning", Text.translatable(r.warning() ? "hexautils.enabled" : "hexautils.disabled")).formatted(Formatting.GRAY));
        return 1;
    }
    private static int list(CommandContext<ServerCommandSource> ctx, int page) {
        var regions = AreaManager.get(ctx.getSource().getServer()).list();
        if (regions.isEmpty()) { line(ctx, Text.translatable("area.hexautils.empty").formatted(Formatting.GRAY)); return 0; }
        int pages = (regions.size() + PAGE_SIZE - 1) / PAGE_SIZE; page = Math.min(page, pages);
        line(ctx, Text.translatable("area.hexautils.list", page, pages, regions.size()).formatted(Formatting.AQUA));
        for (var r : regions.subList((page - 1) * PAGE_SIZE, Math.min(page * PAGE_SIZE, regions.size())))
            line(ctx, Text.literal("• " + r.name() + " · " + r.dimension()).formatted(Formatting.GRAY)
                    .styled(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/hexautils area info " + StringArgumentType.escapeIfRequired(r.name())))));
        int nextPage = page + 1;
        if (page < pages) line(ctx, Text.translatable("area.hexautils.next").formatted(Formatting.AQUA)
                .styled(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/hexautils area list " + nextPage))));
        return regions.size();
    }
    private static AreaRegion region(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        String name = StringArgumentType.getString(ctx, "nombre");
        var r = AreaManager.get(ctx.getSource().getServer()).find(name);
        if (r == null) throw error("area.hexautils.missing", name); return r;
    }
    private static Text label(AreaPermissions.Rule rule) { return Text.translatable("area.hexautils.rule." + rule.name().toLowerCase(java.util.Locale.ROOT)); }
    private static CommandSyntaxException error(String key, Object... args) { return new SimpleCommandExceptionType(Text.translatable(key, args)).create(); }
    private static void success(CommandContext<ServerCommandSource> ctx, String key, Object... args) { line(ctx, Text.translatable(key, args).formatted(Formatting.GREEN)); }
    private static void line(CommandContext<ServerCommandSource> ctx, Text text) { ctx.getSource().sendFeedback(() -> text, false); }
}
