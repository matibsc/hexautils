package dev.matibsc.hexautils.entity;

import dev.matibsc.hexautils.config.GuardianTikiConfig;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import java.util.EnumSet;

/** Priority movement orders and modest defensive steps, never teleportation. */
final class TikiControlGoal extends Goal {
    private final GuardianTikiEntity tiki;
    private int dodgeCooldown;
    private int pathCooldown, progressTicks;
    private Vec3d lastDestination, lastProgress;
    TikiControlGoal(GuardianTikiEntity tiki) {
        this.tiki = tiki;
        setControls(EnumSet.of(Control.MOVE, Control.JUMP, Control.LOOK));
    }
    @Override public boolean canStart() { return tiki.isStunned() || tiki.isStopped() || tiki.isDefending() || tiki.walkTarget() != null || tiki.combat().active(); }
    @Override public boolean shouldContinue() { return canStart(); }
    @Override public boolean shouldRunEveryTick() { return true; }
    @Override public void start() {
        pathCooldown = progressTicks = dodgeCooldown = 0;
        lastDestination = null; lastProgress = tiki.getPos();
    }
    @Override public void tick() {
        if (tiki.isStunned()) { tiki.stopMovement(); tiki.setVelocity(Vec3d.ZERO); return; }
        if (tiki.isStopped()) { tiki.stopMovement(); return; }
        if (tiki.combat().active()) { tiki.getNavigation().stop(); return; }
        if (tiki.walkTarget() != null) {
            var player = ((ServerWorld) tiki.getWorld()).getServer().getPlayerManager().getPlayer(tiki.walkTarget());
            if (player == null || player.getWorld() != tiki.getWorld() || !player.isAlive() || player.isSpectator()
                    || player.squaredDistanceTo(tiki) > 128 * 128) { tiki.clearWalk(); return; }
            follow(player);
            tiki.getLookControl().lookAt(player, 30, 30);
            return;
        }
        if (tiki.isDefending()) defend();
    }

    private void follow(PlayerEntity player) {
        Vec3d destination = player.getPos();
        Vec3d delta = destination.subtract(tiki.getPos());
        double arrival = tiki.getWidth() / 2d + 0.7;
        if (delta.horizontalLengthSquared() <= arrival * arrival && Math.abs(delta.y) <= 1.25) {
            tiki.stopMovement(); pathCooldown = 0; progressTicks = 0; lastProgress = tiki.getPos();
            return;
        }
        if (pathCooldown > 0) pathCooldown--;
        boolean stuck = false;
        if (++progressTicks >= 20) {
            stuck = lastProgress != null && lastProgress.squaredDistanceTo(tiki.getPos()) < 0.16;
            lastProgress = tiki.getPos(); progressTicks = 0;
        }
        boolean moved = lastDestination == null || lastDestination.squaredDistanceTo(destination) >= 1;
        if (pathCooldown == 0 && (moved || stuck || tiki.getNavigation().isIdle())) {
            if (stuck) tiki.getNavigation().stop();
            boolean found = tiki.getNavigation().startMovingTo(player, 1);
            lastDestination = destination;
            pathCooldown = found ? 5 : 20;
        }
    }

    private void defend() {
        tiki.getNavigation().stop();
        if (dodgeCooldown-- > 0 || tiki.age % 5 != 0 || !tiki.isOnGround()) return;
        Vec3d threat = null;
        for (ProjectileEntity projectile : tiki.getWorld().getEntitiesByClass(ProjectileEntity.class,
                tiki.getBoundingBox().expand(12), entity -> entity.getOwner() != tiki)) {
            Vec3d velocity = projectile.getVelocity();
            Vec3d toBoss = tiki.getPos().add(0, 2, 0).subtract(projectile.getPos());
            if (velocity.lengthSquared() > 0.04 && velocity.dotProduct(toBoss) > 0
                    && tiki.getBoundingBox().expand(0.8).raycast(projectile.getPos(), projectile.getPos().add(velocity.multiply(6))).isPresent()) {
                threat = velocity.normalize(); break;
            }
        }
        if (threat == null) {
            PlayerEntity player = tiki.getWorld().getClosestPlayer(tiki.getX(), tiki.getY(), tiki.getZ(), 4,
                    candidate -> candidate instanceof PlayerEntity p && GuardianTikiEntity.validPlayer(p) && p.handSwinging);
            if (player != null) threat = tiki.getPos().subtract(player.getPos()).multiply(1, 0, 1).normalize();
        }
        if (threat == null) return;
        double strength = GuardianTikiConfig.get().defendingDodgeStrength;
        double side = (tiki.age / 5 % 2 == 0) ? 1 : -1;
        Vec3d step = new Vec3d(-threat.z * side, 0, threat.x * side).normalize().multiply(strength);
        if (!tiki.getWorld().isSpaceEmpty(tiki, tiki.getBoundingBox().offset(step.multiply(3)))) step = step.negate();
        if (tiki.getWorld().isSpaceEmpty(tiki, tiki.getBoundingBox().offset(step.multiply(3)))) {
            tiki.addVelocity(step.x, 0.08, step.z);
            tiki.velocityModified = true;
            dodgeCooldown = GuardianTikiConfig.get().defendingDodgeCooldown;
        }
    }
}
