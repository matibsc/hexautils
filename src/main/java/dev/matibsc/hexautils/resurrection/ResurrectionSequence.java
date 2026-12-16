package dev.matibsc.hexautils.resurrection;

import dev.matibsc.hexautils.limbo.LimboSafePosition;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import static dev.matibsc.hexautils.resurrection.ResurrectionSequenceState.*;

/** Controls one player, while the client draws all ribbons, stars, beam and sky light. */
public final class ResurrectionSequence {
    private final PendingResurrection pending;
    private final ServerWorld world;
    private final double highY;
    private boolean control;

    ResurrectionSequence(PendingResurrection pending, ServerWorld world) {
        this.pending = pending; this.world = world;
        this.highY = Math.min(world.getTopY() - 4, pending.campfire.getY() + 22.0);
    }
    public PendingResurrection pending() { return pending; }
    public ServerWorld world() { return world; }
    public boolean controlsPlayer() { return control; }
    public double highY() { return highY; }
    public Vec3d landing() { return Vec3d.ofBottomCenter(pending.landing); }
    public Vec3d position(double elapsed) {
        var center = Vec3d.ofBottomCenter(pending.campfire);
        if (elapsed <= DESCENT_TICKS) {
            double rise = Math.clamp((elapsed - APPEAR_TICKS) / (DESCENT_TICKS - APPEAR_TICKS), 0, 1);
            rise = rise * rise * (3 - 2 * rise);
            double lowY = Math.min(highY, pending.campfire.getY() + 6.0);
            return new Vec3d(center.x, lowY + (highY - lowY) * rise, center.z);
        }
        double descent = ResurrectionSequenceState.descent(elapsed);
        // Horizontal travel only occurs near the last descent, keeping the figure inside the shaft.
        double approach = Math.clamp((elapsed - 540) / (LANDING_TICKS - 540), 0, 1);
        approach = approach * approach * (3 - 2 * approach);
        return new Vec3d(center.x + (landing().x - center.x) * approach,
                highY + (landing().y - highY) * descent,
                center.z + (landing().z - center.z) * approach);
    }
    void begin(ServerPlayerEntity player) {
        if (!pending.snapshotCaptured) {
            pending.snapshotCaptured = true; pending.originalGameMode = player.interactionManager.getGameMode().getId();
            pending.originalNoGravity = player.hasNoGravity(); pending.originalInvulnerable = player.isInvulnerable();
            pending.originalInvisible = player.isInvisible();
        }
        player.closeHandledScreen(); player.stopRiding(); player.wakeUp(true, false);
        if (pending.status == PendingResurrection.Status.LANDED || pending.elapsedTicks >= LANDING_TICKS) {
            restore(player, true); player.teleport(world, landing().x, landing().y, landing().z, player.getYaw(), 0); return;
        }
        control = true;
        player.changeGameMode(GameMode.ADVENTURE);
        player.getAbilities().allowModifyWorld = false; player.getAbilities().invulnerable = true;
        player.setInvulnerable(true); player.setNoGravity(true); player.setInvisible(pending.elapsedTicks < APPEAR_TICKS);
        player.sendAbilitiesUpdate(); player.setHealth(player.getMaxHealth()); player.fallDistance = 0;
        var position = position(pending.elapsedTicks);
        player.teleport(world, position.x, position.y, position.z, player.getYaw(), 0);
        player.setVelocity(Vec3d.ZERO); pending.status = PendingResurrection.Status.RUNNING;
    }
    /** True exactly once at landing. Unsafe terrain is handled by the manager before calling. */
    boolean tick(ServerPlayerEntity player) {
        pending.elapsedTicks++;
        if (!control) return false;
        player.setNoGravity(true); player.setInvulnerable(true);
        player.setInvisible(pending.elapsedTicks < APPEAR_TICKS);
        player.setVelocity(Vec3d.ZERO); player.fallDistance = 0;
        var position = position(pending.elapsedTicks);
        if (player.getServerWorld() != world) player.teleport(world, position.x, position.y, position.z, player.getYaw(), 0);
        else {
            player.setPosition(position);
            // Continuous 20 Hz trajectory, never block-sized steps; remote renderers interpolate the shared clock.
            player.networkHandler.requestTeleport(position.x, position.y, position.z, player.getYaw(), 0);
        }
        if (pending.elapsedTicks < LANDING_TICKS) return false;
        restore(player, true); pending.status = PendingResurrection.Status.LANDED;
        player.setPosition(landing()); player.networkHandler.requestTeleport(landing().x, landing().y, landing().z, player.getYaw(), 0);
        player.setOnGround(true); return true;
    }
    void restore(ServerPlayerEntity player, boolean successful) {
        control = false;
        if (pending.snapshotCaptured) {
            player.setNoGravity(pending.originalNoGravity); player.setInvulnerable(pending.originalInvulnerable);
            player.setInvisible(pending.originalInvisible);
            player.changeGameMode(successful ? GameMode.SURVIVAL : GameMode.byId(pending.originalGameMode));
        } else player.changeGameMode(successful ? GameMode.SURVIVAL : player.interactionManager.getGameMode());
        // Game-mode change owns vanilla permissions. Retain only original entity flags.
        player.sendAbilitiesUpdate();
        player.setVelocity(Vec3d.ZERO); player.fallDistance = 0;
    }
    boolean isLandingSafe(ServerPlayerEntity player) { return LimboSafePosition.isSafe(world, player, pending.landing); }
}
