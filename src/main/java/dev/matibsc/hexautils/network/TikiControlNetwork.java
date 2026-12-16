package dev.matibsc.hexautils.network;

import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import java.util.*;
import static dev.matibsc.hexautils.network.TikiActionPayload.*;

/** One short-lived, boss-bound admin session per player. All mutations run on the server thread. */
public final class TikiControlNetwork {
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final int RANGE = 128, SESSION_TICKS = 6000, KILL_CONFIRMATION_TICKS = 200;
    private static final class Session {
        final UUID boss, token;
        final int entityId;
        int expires, lastAction = -1, lastRefresh = -20, killUntil = -1;
        boolean kingStats;
        Session(GuardianTikiEntity tiki, int now) {
            boss = tiki.getUuid(); entityId = tiki.getId(); token = UUID.randomUUID(); expires = now + SESSION_TICKS;
        }
    }
    private TikiControlNetwork() {}
    public static void initialize() {
        PayloadTypeRegistry.playC2S().register(TikiActionPayload.ID, TikiActionPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(TikiStatePayload.ID, TikiStatePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(TikiActionPayload.ID, (payload, context) -> {
            // Fabric's typed receiver executes on the server thread.
            TikiStatePayload response = process(context.player(), payload);
            if (response != null) ServerPlayNetworking.send(context.player(), response);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SESSIONS.remove(handler.player.getUuid()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SESSIONS.clear());
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(
                CommandManager.literal("hexautils").requires(source -> source.hasPermissionLevel(AdminPanelNetwork.PERMISSION_LEVEL))
                        .then(CommandManager.literal("bosses").then(CommandManager.literal("tiki_king").executes(context -> {
                            ServerPlayerEntity player = context.getSource().getPlayerOrThrow();
                            TikiStatePayload response = openNearest(player);
                            if (response == null) { context.getSource().sendError(Text.translatable("hexautils.message.no_guardian")); return 0; }
                            ServerPlayNetworking.send(player, response);
                            return 1;
                        })))));
    }

    public static TikiStatePayload openNearest(ServerPlayerEntity player) {
        if (!AdminPanelNetwork.canUse(player)) return null;
        GuardianTikiEntity tiki = player.getWorld().getEntitiesByClass(GuardianTikiEntity.class,
                player.getBoundingBox().expand(RANGE), entity -> entity.isAlive() && !entity.isRemoved()
                        && entity.squaredDistanceTo(player) <= RANGE * RANGE)
                .stream().min(Comparator.comparingDouble(entity -> entity.squaredDistanceTo(player))).orElse(null);
        return tiki == null ? null : TikiStatePayload.of(tiki, createSession(player, tiki), true, "");
    }

    public static UUID createSession(ServerPlayerEntity player, GuardianTikiEntity tiki) {
        if (!eligible(player, tiki)) throw new IllegalArgumentException("Admin must be in range and in the boss's world");
        Session session = new Session(tiki, player.getServer().getTicks());
        SESSIONS.put(player.getUuid(), session);
        return session.token;
    }
    private static boolean eligible(ServerPlayerEntity player, GuardianTikiEntity tiki) {
        return AdminPanelNetwork.canUse(player) && tiki.isAlive() && !tiki.isRemoved()
                && tiki.getWorld() == player.getWorld() && tiki.squaredDistanceTo(player) <= RANGE * RANGE;
    }

    /** Returns null for unauthorized/stale requests, so they cannot mutate or query another boss. */
    public static TikiStatePayload process(ServerPlayerEntity player, TikiActionPayload request) {
        Session session = SESSIONS.get(player.getUuid());
        int now = player.getServer().getTicks();
        var entity = player.getWorld().getEntityById(request.entityId());
        if (session == null || !session.token.equals(request.session()) || !session.boss.equals(request.boss())
                || session.entityId != request.entityId() || now > session.expires
                || !(entity instanceof GuardianTikiEntity tiki) || !tiki.getUuid().equals(request.boss()) || !eligible(player, tiki)) {
            return null;
        }
        if (request.action() == REFRESH_STATS) {
            if (now - session.lastRefresh < 10) return null;
            session.lastRefresh = now;
            session.expires = now + SESSION_TICKS;
            return response(tiki, session, now, "");
        }
        if (request.action() == SELECT_STATS) {
            if (request.a() != 0 && request.a() != 1) return response(tiki, session, now, "hexautils.message.invalid_stats_target");
            session.kingStats = request.a() == 1;
            session.killUntil = -1;
            session.expires = now + SESSION_TICKS;
            return response(tiki, session, now, "");
        }
        if (session.lastAction == now) return null;
        session.lastAction = now;
        session.expires = now + SESSION_TICKS;
        if(tiki.isCrushed() && Set.of(WALK_ADMIN,WALK_PLAYER,DEFENDING,TARGETING,STOP,RELOAD_AI).contains(request.action()))
            return response(tiki,session,now,"hexautils.message.guardian_crushed");
        String message = switch (request.action()) {
            case WALK_ADMIN -> { if (tiki.isStunned()) yield "hexautils.message.walk_blocked_stun"; tiki.walkTo(player); yield ""; }
            case WALK_PLAYER -> {
                if (tiki.isStunned()) yield "hexautils.message.walk_blocked_stun";
                var target = player.getServerWorld().getPlayers().stream().filter(GuardianTikiEntity::validPlayer)
                        .filter(candidate -> candidate.squaredDistanceTo(tiki) <= RANGE * RANGE)
                        .min(Comparator.comparingDouble(candidate -> candidate.squaredDistanceTo(tiki))).orElse(null);
                if (target == null) yield "hexautils.message.no_eligible_player";
                tiki.walkTo(target); yield "";
            }
            case CLEAR_WALK -> { tiki.clearWalk(); yield ""; }
            case DEFENDING -> { tiki.toggleDefending(); yield ""; }
            case TARGETING -> { tiki.toggleTargeting(); yield ""; }
            case STOP -> { tiki.toggleStop(); yield ""; }
            case SPIN -> tiki.combat().startSpin() ? "" : "hexautils.message.spin_blocked";
            case DASH -> tiki.combat().startDash() ? "" : tiki.isStunned() ? "hexautils.message.dash_blocked_stun" : tiki.isStopped() ? "hexautils.message.dash_blocked_stop"
                    : tiki.isDefending() ? "hexautils.message.dash_blocked_defending" : tiki.combat().active() ? "hexautils.message.dash_blocked_attack"
                    : "hexautils.message.dash_no_player|" + tiki.settings().dashMinimumDistance;
            case STOP_TASKS -> { tiki.stopTasks(); yield ""; }
            case RELOAD_AI -> { tiki.reloadAi(); yield ""; }
            case STUN -> tiki.encounter().manualCrush();
            case REMOVE_STUN -> tiki.encounter().manualRecover();
            case RESET_ANIMATION -> { tiki.resetAnimation(); yield ""; }
            case SAVE_PLATES -> tiki.settings().setPlatePosition(tiki.getWorld(), request.a(), request.b(), request.c()) ? ""
                    : "hexautils.message.invalid_plate_coordinates";
            case SAVE_ANVIL -> tiki.settings().setAnvilHome(tiki.getWorld(),request.a(),request.b(),request.c()) ? ""
                    : "hexautils.message.invalid_anvil_coordinates";
            case SPAWN_ANVIL -> tiki.encounter().spawnAnvil();
            case PLACE_PLATE -> tiki.encounter().placePlate();
            case REMOVE_PLATE -> { tiki.encounter().removePlate(); yield ""; }
            case SAVE_SPIN -> tiki.settings().setSpin(request.a(), request.b()) ? "" : "hexautils.message.invalid_spin";
            case SAVE_DASH -> tiki.settings().setDash(request.a(), request.b(), request.c()) ? ""
                    : "hexautils.message.invalid_dash";
            case HEALTH_MINUS, HEALTH_PLUS -> {
                int direction = request.action() == HEALTH_MINUS ? -1 : 1;
                if (session.kingStats) {
                    if (!tiki.encounter().canAdjustKingHealth()) yield "hexautils.message.king_health_locked";
                    tiki.encounter().adjustKingHealth(direction);
                } else tiki.adjustHealth(direction);
                yield "";
            }
            case RESISTANCE_MINUS, RESISTANCE_PLUS -> {
                int direction = request.action() == RESISTANCE_MINUS ? -1 : 1;
                if (session.kingStats) tiki.encounter().adjustKingResistance(direction);
                else tiki.adjustResistance(direction);
                yield "";
            }
            case SET_MAX_HEALTH -> (session.kingStats ? tiki.encounter().setKingMaxHealth(request.a()) : tiki.setEffectiveMaxHealth(request.a()))
                    ? "" : "hexautils.message.invalid_max_health";
            case REQUEST_KILL -> { session.killUntil = now + KILL_CONFIRMATION_TICKS; yield ""; }
            case CANCEL_KILL -> { session.killUntil = -1; yield ""; }
            case CONFIRM_KILL -> {
                if (now > session.killUntil) yield "hexautils.message.confirmation_expired";
                session.killUntil = -1;
                if (session.kingStats) tiki.encounter().adminKillKing();
                else tiki.adminKill();
                yield "";
            }
            default -> "hexautils.message.unknown_action";
        };
        return response(tiki, session, now, message);
    }
    private static TikiStatePayload response(GuardianTikiEntity tiki, Session session, int now, String message) {
        return TikiStatePayload.of(tiki, session.token, false, now <= session.killUntil, session.kingStats, message);
    }
}
