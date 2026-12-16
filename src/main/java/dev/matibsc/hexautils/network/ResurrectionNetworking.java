package dev.matibsc.hexautils.network;

import dev.matibsc.hexautils.resurrection.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import java.util.*;

public final class ResurrectionNetworking implements ResurrectionManager.Bridge {
    private static final Map<UUID, Integer> LAST_PAGE = new HashMap<>();
    private static final Map<UUID, ResurrectionManager.OpenSession> OPENED = new HashMap<>();
    private static final Map<UUID, ResurrectionManager.Snapshot> RITUALS = new HashMap<>();
    private ResurrectionNetworking() {}
    public static void initialize() {
        PayloadTypeRegistry.playS2C().register(ResurrectionPanelPayload.ID, ResurrectionPanelPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ResurrectionPanelActionPayload.ID, ResurrectionPanelActionPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ResurrectionOpenPayload.ID, ResurrectionOpenPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(ResurrectionRitualPayload.ID, ResurrectionRitualPayload.CODEC);
        ResurrectionManager.setBridge(new ResurrectionNetworking());
        ResurrectionCampfireBlock.setInteraction((player, pos, hand) ->
                ResurrectionManager.open(player, player.getServerWorld(), pos));
        ServerPlayNetworking.registerGlobalReceiver(ResurrectionPanelActionPayload.ID, (request, context) -> process(context.player(), request));
        ServerPlayNetworking.registerGlobalReceiver(ResurrectionOpenPayload.ID, (request, context) -> openLookedAt(context.player(), request.campfire()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> { LAST_PAGE.remove(handler.player.getUuid()); OPENED.remove(handler.player.getUuid()); });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { LAST_PAGE.clear(); OPENED.clear(); RITUALS.clear(); });
    }
    public static boolean openLookedAt(ServerPlayerEntity player, BlockPos requested) {
        if (!player.isAlive() || player.isSpectator()) return false;
        var eye = player.getEyePos();
        var end = eye.add(player.getRotationVec(1).multiply(Math.min(6, player.getBlockInteractionRange())));
        var anchor = ResurrectionCampfireInteraction.findLookedAt(player.getServerWorld(), eye, end, player);
        return requested.equals(anchor) && ResurrectionManager.open(player, player.getServerWorld(), anchor);
    }
    public static void process(ServerPlayerEntity player, ResurrectionPanelActionPayload request) {
        if (request.action() == ResurrectionPanelActionPayload.CLOSE) {
            ResurrectionManager.close(player, request.session());
            var open = OPENED.get(player.getUuid());
            if (open != null && open.nonce().equals(request.session())) OPENED.remove(player.getUuid());
            return;
        }
        var session = ResurrectionManager.session(player, request.session());
        if (session == null) {
            if (ServerPlayNetworking.canSend(player, ResurrectionPanelPayload.ID)) ServerPlayNetworking.send(player,
                    new ResurrectionPanelPayload(request.session(), player.getBlockPos(), player.getWorld().getRegistryKey().getValue(),
                            0, 0, SoulData.get(player.getServer()).souls(player.getUuid()), List.of(), ResurrectionPanelPayload.CLOSED,
                            "La sesión de resurrección dejó de ser válida. Vuelve a interactuar con la fogata."));
            return;
        }
        if (request.action() == ResurrectionPanelActionPayload.REVIVE) { ResurrectionManager.confirm(player, request.session(), request.target()); return; }
        if (request.action() != ResurrectionPanelActionPayload.PAGE || request.page() < 0) return;
        int now = player.getServer().getTicks();
        if (now - LAST_PAGE.getOrDefault(player.getUuid(), -100) < 2) return;
        LAST_PAGE.put(player.getUuid(), now); sendPage(player, session, request.page(), ResurrectionPanelPayload.UPDATE, "");
    }
    public static ResurrectionPanelPayload page(ResurrectionManager.OpenSession session, int requested, int souls, int status, String message) {
        int count = session.targets().size();
        int page = Math.clamp(requested, 0, Math.max(0, (count - 1) / ResurrectionPanelPayload.PAGE_SIZE));
        int from = page * ResurrectionPanelPayload.PAGE_SIZE, to = Math.min(count, from + ResurrectionPanelPayload.PAGE_SIZE);
        var entries = session.targets().subList(from, to).stream().map(p -> new ResurrectionPanelPayload.Entry(p.getId(), p.getName())).toList();
        return new ResurrectionPanelPayload(session.nonce(), session.campfire(), session.dimension(), page, count, souls, entries, status, message);
    }
    private static void sendPage(ServerPlayerEntity player, ResurrectionManager.OpenSession session, int requested, int status, String message) {
        if (ServerPlayNetworking.canSend(player, ResurrectionPanelPayload.ID)) ServerPlayNetworking.send(player,
                page(session, requested, SoulData.get(player.getServer()).souls(player.getUuid()), status, message));
    }
    @Override public void open(ServerPlayerEntity player, ResurrectionManager.OpenSession session) {
        OPENED.put(player.getUuid(), session);
        sendPage(player, session, 0, ResurrectionPanelPayload.OPEN, "");
    }
    @Override public void result(ServerPlayerEntity player, boolean successful, String message, int souls) {
        var session = OPENED.get(player.getUuid());
        if (session != null) sendPage(player, session, 0, successful ? ResurrectionPanelPayload.SUCCESS :
                ResurrectionManager.session(player.getUuid()) == null ? ResurrectionPanelPayload.CLOSED : ResurrectionPanelPayload.ERROR, message);
        if (successful || ResurrectionManager.session(player.getUuid()) == null) OPENED.remove(player.getUuid());
    }
    @Override public void sequence(MinecraftServer server, ResurrectionManager.Snapshot state) {
        RITUALS.put(state.operation(), state); broadcast(server, ResurrectionRitualPayload.from(ResurrectionRitualPayload.SYNC, state), false);
    }
    @Override public void stop(MinecraftServer server, UUID operation, boolean completed) {
        var state = RITUALS.remove(operation);
        if (state != null) broadcast(server, ResurrectionRitualPayload.from(ResurrectionRitualPayload.STOP, state), true);
    }
    @Override public void completed(MinecraftServer server, ServerPlayerEntity player, PendingResurrection pending) {
        var state = RITUALS.get(pending.operationId);
        if (state != null) broadcast(server, ResurrectionRitualPayload.from(ResurrectionRitualPayload.LANDED, state), true);
    }
    private static void broadcast(MinecraftServer server, ResurrectionRitualPayload payload, boolean all) {
        for (var player : server.getPlayerManager().getPlayerList()) {
            if (!ServerPlayNetworking.canSend(player, ResurrectionRitualPayload.ID)) continue;
            if (all || player.getUuid().equals(payload.target()) || (player.getWorld().getRegistryKey().getValue().equals(payload.dimension())
                    && player.squaredDistanceTo(payload.campfire().getX() + .5, payload.campfire().getY(), payload.campfire().getZ() + .5) <= 160 * 160))
                ServerPlayNetworking.send(player, payload);
        }
    }
    @Override public void campfireState(ServerWorld world, BlockPos pos, boolean ritual) {
        if (world.getBlockEntity(pos) instanceof ResurrectionCampfireBlockEntity fire) fire.setRitualActive(ritual);
    }
}
