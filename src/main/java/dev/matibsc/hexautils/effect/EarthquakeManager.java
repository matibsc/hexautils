package dev.matibsc.hexautils.effect;

import dev.matibsc.hexautils.network.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import java.util.*;
import static net.minecraft.server.command.CommandManager.*;

public final class EarthquakeManager {
    public static final int START_LEAD_TICKS = 5;
    /** @e is intentionally an entity selection; mobs are filtered after Brigadier resolves it. */
    public static List<ServerPlayerEntity> players(Collection<? extends Entity> targets) {
        return targets.stream().filter(ServerPlayerEntity.class::isInstance).map(ServerPlayerEntity.class::cast).distinct().toList();
    }
    public static EarthquakePayload event(ServerPlayerEntity player, long seed) {
        return new EarthquakePayload(player.getWorld().getRegistryKey().getValue(), player.getWorld().getTime() + START_LEAD_TICKS, seed, EffectAudio.EARTHQUAKE_DURATION);
    }
    public static void initialize() {
        PayloadTypeRegistry.playS2C().register(EarthquakePayload.ID, EarthquakePayload.CODEC);
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(
                literal("hexautils").requires(s -> s.hasPermissionLevel(AdminPanelNetwork.PERMISSION_LEVEL))
                        .then(literal("effect").then(literal("earthquake").then(argument("targets", EntityArgumentType.entities()).executes(ctx -> {
                            var targets = players(EntityArgumentType.getEntities(ctx, "targets"));
                            if (targets.isEmpty()) { ctx.getSource().sendError(Text.translatable("effect.hexautils.no_players")); return 0; }
                            long seed = UUID.randomUUID().getMostSignificantBits(); int delivered = 0;
                            for (var player : targets) if (ServerPlayNetworking.canSend(player, EarthquakePayload.ID)) {
                                ServerPlayNetworking.send(player, event(player, seed)); delivered++;
                            }
                            int count = delivered;
                            ctx.getSource().sendFeedback(() -> Text.translatable("effect.hexautils.earthquake_started", count).formatted(Formatting.GREEN), false);
                            return count;
                        }))))));
    }
}
