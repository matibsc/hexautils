package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import dev.matibsc.hexautils.limbo.LimboNightmareConfig;
import dev.matibsc.hexautils.limbo.LimboRtpManager;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.command.CommandOutput;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class LimboCommandFeedbackGameTests implements FabricGameTest {
    private static final class Player extends ServerPlayerEntity {
        final List<String> messages = new ArrayList<>();
        Player(TestContext ctx, ConnectedClientData data) {
            super(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions());
        }
        @Override protected int getPermissionLevel() { return 2; }
        @Override public void sendMessageToClient(Text message, boolean overlay) {
            if (overlay) throw new AssertionError("Command replies belong in chat");
            messages.add(message.getString());
            super.sendMessageToClient(message, false);
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-command-feedback")
    public void playerGetsOneReplyWithFeedbackEnabledOrDisabled(TestContext ctx) {
        var server = ctx.getWorld().getServer();
        var rule = server.getGameRules().get(GameRules.SEND_COMMAND_FEEDBACK);
        boolean originalRule = rule.get();
        var config = LimboNightmareConfig.get(server);
        boolean enabled = config.enabled(); int probability = config.probability();
        var points = LimboRtpManager.get(server); var originalPoints = points.list();
        var data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "limbocmd" + UUID.randomUUID().toString().substring(0, 8)), false);
        var player = new Player(ctx, data);
        var connection = new ClientConnection(NetworkSide.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        server.getPlayerManager().onPlayerConnect(connection, player, data);
        player.changeGameMode(GameMode.CREATIVE);
        try {
            originalPoints.forEach(point -> points.remove(point.name()));
            for (boolean visible : List.of(true, false)) {
                rule.set(visible, server);
                reply(ctx, player, "hexautils limbo rtp list", "No hay puntos de aparición del Limbo registrados.");
                reply(ctx, player, "hexautils limbo rtp create feedback_probe 10 80 20", "Punto de aparición del Limbo \"feedback_probe\" creado en (10, 80, 20).");
                player.messages.clear();
                execute(player.getCommandSource(), "hexautils limbo rtp list");
                ctx.assertEquals(List.of("Puntos de aparición del Limbo: 1.", "• feedback_probe · (10, 80, 20)"), player.messages,
                        "A list must show its heading and each actual point once");
                player.messages.clear();
                execute(player.getCommandSource(), "hexautils limbo rtp create feedback_probe 10 80 20");
                ctx.assertTrue(player.messages.stream().anyMatch(message -> message.contains("Ya existe un punto")), "Duplicate creation must still report its error");
                reply(ctx, player, "hexautils limbo rtp remove feedback_probe", "Punto de aparición del Limbo \"feedback_probe\" eliminado.");
                reply(ctx, player, "hexautils cambios pesadilla_limbo set disable", "Pesadilla del Limbo desactivada.");
                reply(ctx, player, "hexautils cambios pesadilla_limbo set enable", "Pesadilla del Limbo activada.");
                reply(ctx, player, "hexautils cambios pesadilla_limbo modify probability 25", "Probabilidad de aparición establecida en 25%.");
                reply(ctx, player, "hexautils cambios pesadilla_limbo", "Pesadilla del Limbo: activada · Probabilidad: 25%.");
                reply(ctx, player, "hexautils tp @s overworld 0 100 0", "Se teletransportó a 1 jugador al Overworld (0, 100, 0).");
                player.messages.clear();
                execute(player.getCommandSource().withSilent(), "hexautils cambios pesadilla_limbo");
                ctx.assertTrue(player.messages.isEmpty(), "An explicitly silent command source must remain silent");
            }
        } finally {
            rule.set(originalRule, server); config.setEnabled(enabled); config.setProbability(probability);
            points.list().forEach(point -> points.remove(point.name())); originalPoints.forEach(points::create);
            server.getPlayerManager().remove(player); channel.finishAndReleaseAll();
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-command-feedback")
    public void consoleGetsRepliesAndSilentExecutionStaysSilent(TestContext ctx) {
        var messages = new ArrayList<String>();
        CommandOutput console = new CommandOutput() {
            @Override public void sendMessage(Text text) { messages.add(text.getString()); }
            @Override public boolean shouldReceiveFeedback() { return true; }
            @Override public boolean shouldTrackOutput() { return true; }
            @Override public boolean shouldBroadcastConsoleToOps() { return false; }
        };
        var source = ctx.getWorld().getServer().getCommandSource().withOutput(console);
        var config = LimboNightmareConfig.get(source.getServer());
        execute(source, "hexautils cambios pesadilla_limbo");
        ctx.assertEquals(List.of("Pesadilla del Limbo: " + (config.enabled() ? "activada" : "desactivada")
                + " · Probabilidad: " + config.probability() + "%."), messages, "Console must receive one status reply");
        messages.clear();
        execute(source, "hexautils limbo rtp list");
        ctx.assertTrue(!messages.isEmpty(), "Console must receive an RTP list or its empty-state reply");
        messages.clear();
        execute(source.withSilent(), "hexautils limbo rtp list");
        ctx.assertTrue(messages.isEmpty(), "Explicitly silent console execution must remain silent");
        ctx.complete();
    }

    private static void execute(ServerCommandSource source, String command) {
        source.getServer().getCommandManager().executeWithPrefix(source, command);
    }
    private static void reply(TestContext ctx, Player player, String command, String expected) {
        player.messages.clear(); execute(player.getCommandSource(), command);
        ctx.assertEquals(List.of(expected), player.messages, "Command must answer its actor exactly once: " + command);
    }
}
