package dev.matibsc.hexautils.entity.titan;

import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.util.math.Vec3d;
import java.util.EnumSet;

/** Administrative movement keeps vanilla pathfinding and releases goal ownership when orders end. */
final class TitanControlGoal extends Goal {
    private final LimboTitanEntity titan;
    private int pathCooldown, progressTicks, dodgeCooldown;
    private Vec3d destination, progress;

    TitanControlGoal(LimboTitanEntity titan) {
        this.titan = titan;
        setControls(EnumSet.of(Control.MOVE, Control.JUMP, Control.LOOK));
    }

    @Override public boolean canStart() {
        return titan.isStopped() || titan.isDefending() || titan.walkTarget() != null || titan.combat().active();
    }
    @Override public boolean shouldContinue() { return canStart(); }
    @Override public boolean shouldRunEveryTick() { return true; }
    @Override public void start() { pathCooldown = progressTicks = dodgeCooldown = 0; destination = null; progress = titan.getPos(); }

    @Override public void tick() {
        if (titan.isStopped()) { titan.stopMovement(); return; }
        if (titan.combat().active()) { titan.getNavigation().stop(); return; }
        if (titan.walkTarget() != null) {
            Entity target = titan.walkTargetEntity();
            if (target == null) {
                titan.clearWalk();
                return;
            }
            follow(target);
            titan.getLookControl().lookAt(target, 30, 30);
            return;
        }
        if (titan.isDefending()) defend();
    }

    private void follow(Entity target) {
        Vec3d position = target.getPos();
        Vec3d delta = position.subtract(titan.getPos());
        double arrival = titan.getWidth() * 0.5 + target.getWidth() * 0.5 + 0.5;
        if (delta.horizontalLengthSquared() <= arrival * arrival && Math.abs(delta.y) <= 1.25) {
            titan.stopMovement();
            pathCooldown = progressTicks = 0;
            progress = titan.getPos();
            return;
        }
        if (pathCooldown > 0) pathCooldown--;
        boolean stuck = false;
        if (++progressTicks >= 20) {
            stuck = progress != null && progress.squaredDistanceTo(titan.getPos()) < 0.16;
            progress = titan.getPos();
            progressTicks = 0;
        }
        boolean moved = destination == null || destination.squaredDistanceTo(position) >= 1;
        if (pathCooldown == 0 && (moved || stuck || titan.getNavigation().isIdle())) {
            if (stuck) titan.getNavigation().stop();
            boolean found = delta.lengthSquared() <= 32 * 32
                    && titan.getNavigation().startMovingTo(position.x, position.y, position.z, 1);
            if (!found && delta.horizontalLengthSquared() > arrival * arrival) {
                // Ground navigation follows distant or airborne players through local reachable waypoints.
                Vec3d waypoint = titan.getPos().add(delta.multiply(1, 0, 1).normalize()
                        .multiply(Math.min(24, delta.horizontalLength())));
                found = titan.getNavigation().startMovingTo(waypoint.x, waypoint.y, waypoint.z, 1);
            }
            destination = position;
            pathCooldown = found ? 5 : 20;
        }
    }

    private void defend() {
        titan.getNavigation().stop();
        if (dodgeCooldown-- > 0 || titan.age % 5 != 0 || !titan.isOnGround()) return;
        Vec3d threat = null;
        for (ProjectileEntity projectile : titan.getWorld().getEntitiesByClass(ProjectileEntity.class,
                titan.getBoundingBox().expand(12), entity -> entity.getOwner() != titan)) {
            Vec3d velocity = projectile.getVelocity();
            Vec3d toBoss = titan.getPos().add(0, 2, 0).subtract(projectile.getPos());
            if (velocity.lengthSquared() > 0.04 && velocity.dotProduct(toBoss) > 0
                    && titan.getBoundingBox().expand(0.8).raycast(projectile.getPos(), projectile.getPos().add(velocity.multiply(6))).isPresent()) {
                threat = velocity.normalize();
                break;
            }
        }
        if (threat == null) {
            PlayerEntity player = titan.getWorld().getClosestPlayer(titan.getX(), titan.getY(), titan.getZ(), 5,
                    candidate -> candidate instanceof PlayerEntity p && LimboTitanEntity.validPlayer(p) && p.handSwinging);
            if (player != null) threat = titan.getPos().subtract(player.getPos()).multiply(1, 0, 1).normalize();
        }
        if (threat == null) return;
        double side = titan.age / 5 % 2 == 0 ? 1 : -1;
        Vec3d step = new Vec3d(-threat.z * side, 0, threat.x * side).normalize().multiply(0.36);
        if (!titan.getWorld().isSpaceEmpty(titan, titan.getBoundingBox().offset(step.multiply(3)))) step = step.negate();
        if (titan.getWorld().isSpaceEmpty(titan, titan.getBoundingBox().offset(step.multiply(3)))) {
            titan.addVelocity(step.x, 0.08, step.z);
            titan.velocityModified = true;
            dodgeCooldown = 25;
        }
    }
}
