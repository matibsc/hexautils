package dev.matibsc.hexautils.network;

import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import java.util.*;
import static dev.matibsc.hexautils.network.TitanActionPayload.*;

/** Server authority for an expiring, world/range/entity-bound control session. */
public final class TitanControlNetwork {
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final int RANGE = 128, SESSION_TICKS = 6000, KILL_CONFIRMATION_TICKS = 200;
    private static final class Session {
        final UUID boss, token;
        final int entityId;
        int expires, lastAction = -1, lastRefresh = -20, killUntil = -1;
        long lastSequence;
        UUID killNonce = NO_CONFIRMATION;
        Session(LimboTitanEntity titan, int now) {
            boss = titan.getUuid(); entityId = titan.getId(); token = UUID.randomUUID(); expires = now + SESSION_TICKS;
        }
        void cancelKill() { killUntil = -1; killNonce = NO_CONFIRMATION; }
    }
    private TitanControlNetwork() {}
    public static void initialize() {
        PayloadTypeRegistry.playC2S().register(TitanActionPayload.ID, TitanActionPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(TitanStatePayload.ID, TitanStatePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(TitanActionPayload.ID, (payload, context) -> {
            TitanStatePayload response = process(context.player(), payload);
            if (response != null) ServerPlayNetworking.send(context.player(), response);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SESSIONS.remove(handler.player.getUuid()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SESSIONS.clear());
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(
                CommandManager.literal("hexautils").requires(source -> source.hasPermissionLevel(AdminPanelNetwork.PERMISSION_LEVEL))
                        .then(CommandManager.literal("bosses").then(CommandManager.literal("limbo_titan").executes(context -> {
                            ServerPlayerEntity player = context.getSource().getPlayerOrThrow();
                            TitanStatePayload response = openNearest(player);
                            if (response == null) { context.getSource().sendError(Text.translatable("hexautils.message.no_titan")); return 0; }
                            ServerPlayNetworking.send(player, response);
                            return 1;
                        })))));
    }
    public static TitanStatePayload openNearest(ServerPlayerEntity player) {
        if (!AdminPanelNetwork.canUse(player)) return null;
        LimboTitanEntity titan = player.getWorld().getEntitiesByClass(LimboTitanEntity.class,
                player.getBoundingBox().expand(RANGE), entity -> entity.isAlive() && !entity.isRemoved()
                        && entity.squaredDistanceTo(player) <= RANGE * RANGE)
                .stream().min(Comparator.comparingDouble(entity -> entity.squaredDistanceTo(player))).orElse(null);
        return titan == null ? null : TitanStatePayload.of(titan, createSession(player, titan), true, false, NO_CONFIRMATION, "");
    }
    public static UUID createSession(ServerPlayerEntity player, LimboTitanEntity titan) {
        if (!eligible(player, titan)) throw new IllegalArgumentException("Admin must be in range and in the boss's world");
        Session session = new Session(titan, player.getServer().getTicks());
        SESSIONS.put(player.getUuid(), session);
        return session.token;
    }
    private static boolean eligible(ServerPlayerEntity player, LimboTitanEntity titan) {
        return AdminPanelNetwork.canUse(player) && titan.isAlive() && !titan.isRemoved()
                && titan.getWorld() == player.getWorld() && titan.squaredDistanceTo(player) <= RANGE * RANGE;
    }
    public static TitanStatePayload process(ServerPlayerEntity player, TitanActionPayload request) {
        Session session = SESSIONS.get(player.getUuid());
        int now = player.getServer().getTicks();
        var entity = player.getWorld().getEntityById(request.entityId());
        if (session == null || !session.token.equals(request.session()) || !session.boss.equals(request.boss())
                || session.entityId != request.entityId() || now > session.expires
                || !(entity instanceof LimboTitanEntity titan) || !titan.getUuid().equals(request.boss()) || !eligible(player, titan)
                || request.sequence() <= session.lastSequence || request.sequence() <= 0) return null;
        session.lastSequence = request.sequence();
        if (request.action() == REFRESH_STATS) {
            if (now - session.lastRefresh < 10) return null;
            session.lastRefresh = now; session.expires = now + SESSION_TICKS;
            return response(titan, session, now, "");
        }
        if (session.lastAction == now) return null;
        session.lastAction = now; session.expires = now + SESSION_TICKS;
        if (!Double.isFinite(request.a()) || !Double.isFinite(request.b()) || !Double.isFinite(request.c()))
            return response(titan, session, now, "hexautils.message.valid_numbers");
        String message = switch (request.action()) {
            case WALK_ADMIN -> { titan.walkTo(player); yield ""; }
            case WALK_PLAYER -> {
                var target = player.getServerWorld().getPlayers().stream()
                        .filter(candidate -> candidate != player && candidate.isAlive() && !candidate.isRemoved())
                        .min(Comparator.comparingDouble(candidate -> candidate.squaredDistanceTo(titan))).orElse(null);
                if (target == null && player.isAlive()) target = player;
                if (target == null) yield "hexautils.message.no_eligible_player";
                titan.walkTo(target); yield "";
            }
            case CLEAR_WALK -> { titan.clearWalk(); yield ""; }
            case DEFENDING -> { titan.toggleDefending(); yield ""; }
            case TARGETING -> { titan.toggleTargeting(); yield ""; }
            case STOP -> { titan.toggleStop(); yield ""; }
            case ROLL -> titan.combat().toggleRoll() ? "" : "hexautils.message.titan_attack_blocked";
            case FIREBALL -> titan.combat().startFireball() ? "" : "hexautils.message.titan_attack_blocked";
            case PUNCH -> titan.combat().startPunch() ? "" : "hexautils.message.titan_attack_blocked";
            case JUMP -> titan.combat().startJump() ? "" : "hexautils.message.titan_attack_blocked";
            case STOP_TASKS -> { titan.stopTasks(); yield ""; }
            case RELOAD_AI -> { titan.reloadAi(); yield ""; }
            case SAVE_ROLL -> titan.settings().setRoll(request.a(), request.b()) ? "" : "hexautils.message.invalid_titan_roll";
            case SAVE_PUNCH -> titan.settings().setPunch(request.a(), request.b(), request.c()) ? "" : "hexautils.message.invalid_titan_punch";
            case SAVE_JUMP -> titan.settings().setJump(request.a(), request.b()) ? "" : "hexautils.message.invalid_titan_jump";
            case SAVE_FIREBALL -> titan.settings().setFireball(request.a(), request.b(), request.c()) ? "" : "hexautils.message.invalid_titan_fireball";
            case HEALTH_MINUS, HEALTH_PLUS -> { titan.adjustHealth(request.action() == HEALTH_MINUS ? -1 : 1); yield ""; }
            case RESISTANCE_MINUS, RESISTANCE_PLUS -> { titan.adjustResistance(request.action() == RESISTANCE_MINUS ? -1 : 1); yield ""; }
            case WALK_SPEED_MINUS, WALK_SPEED_PLUS -> { titan.adjustWalkingSpeed(request.action() == WALK_SPEED_MINUS ? -1 : 1); yield ""; }
            case REQUEST_KILL -> { session.killUntil = now + KILL_CONFIRMATION_TICKS; session.killNonce = UUID.randomUUID(); yield ""; }
            case CANCEL_KILL -> { session.cancelKill(); yield ""; }
            case CONFIRM_KILL -> {
                if (now > session.killUntil || session.killNonce.equals(NO_CONFIRMATION)
                        || !session.killNonce.equals(request.killNonce())) yield "hexautils.message.confirmation_expired";
                session.cancelKill(); titan.adminKill(); yield "";
            }
            default -> "hexautils.message.unknown_action";
        };
        return response(titan, session, now, message);
    }
    private static TitanStatePayload response(LimboTitanEntity titan, Session session, int now, String message) {
        boolean confirmation = now <= session.killUntil && !session.killNonce.equals(NO_CONFIRMATION);
        return TitanStatePayload.of(titan, session.token, false, confirmation, session.killNonce, message);
    }
}
