package dev.matibsc.hexautils.entity;

import dev.matibsc.hexautils.config.GuardianTikiConfig;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayDeque;

/** One server-side ability at a time. Movement uses vanilla collision physics. */
public final class TikiCombat {
    public static final double DASH_HEIGHT_TOLERANCE = 0.5;
    public static final byte NONE = 0, SPIN = 1, DASH = 2;
    private final GuardianTikiEntity tiki;
    private final Set<UUID> hitPlayers = new HashSet<>();
    private byte attack;
    private int cooldown, duration, impactTick;
    private long start;
    private double damage, radius, knockback, knockbackUp, dashSpeed;
    private double spinSpeed;
    private Vec3d direction = Vec3d.ZERO, previousPosition = Vec3d.ZERO;
    private PlayerEntity dashTarget;
    private Vec3d dashDestination = Vec3d.ZERO;
    private double plannedDistance;
    private boolean dashArrivesThisTick;
    private Box previousBox;
    private final ArrayDeque<SpinStrike> spinWaves=new ArrayDeque<>();
    private static final class SpinStrike {
        final TikiSpinWave wave;
        final double damage,knockback,up;
        final Set<UUID> hit=new HashSet<>();
        double previousAge,cutoff;
        SpinStrike(TikiCombat combat){wave=new TikiSpinWave(combat.tiki);damage=combat.damage;knockback=combat.knockback;up=combat.knockbackUp;cutoff=combat.duration;}
    }

    TikiCombat(GuardianTikiEntity tiki) { this.tiki = tiki; }
    public boolean active() { return attack != NONE; }
    public boolean dashing() { return attack == DASH; }
    public int cooldown() { return cooldown; }
    void restoreCooldown(int ticks) { cooldown = ticks; }
    private boolean available(boolean manual) {
        return !tiki.getWorld().isClient && (manual ? tiki.canStartManualAttack() : tiki.canAttack())
                && !active() && (manual || cooldown == 0);
    }

    public boolean startSpin() {
        return startSpin(true);
    }
    public boolean startSpin(boolean manual) {
        if (!available(manual)) return false;
        var config = GuardianTikiConfig.get();
        var settings = tiki.settings();
        damage = settings.spinDamage;
        radius = config.spinRadius;
        knockback = config.spinKnockback;
        knockbackUp = config.spinKnockbackUp;
        // Original spin_king: 4-second clip, with its actual sword sweep at 0.75-1.25 seconds.
        spinSpeed = settings.spinSpeed;
        duration = TikiAttackMotion.spinDuration(spinSpeed);
        impactTick = (int) Math.ceil(TikiAttackMotion.SPIN_SWEEP_START_TICK / spinSpeed);
        start(SPIN, spinSpeed);
        spinWaves.addLast(new SpinStrike(this));
        if(spinWaves.size()>TikiSpinWave.MAX_ACTIVE)spinWaves.removeFirst();
        return true;
    }

    public boolean startDash() {
        if (!available(true)) return false;
        var settings = tiki.settings();
        double minimum = settings.dashMinimumDistance;
        PlayerEntity target = tiki.getWorld().getPlayers().stream()
                .filter(player -> player.isAlive() && !player.isRemoved())
                .filter(this::atDashHeight)
                .filter(player -> horizontalDistanceSquared(player) >= minimum * minimum)
                .min(java.util.Comparator.comparingDouble(this::horizontalDistanceSquared)).orElse(null);
        if (target == null) return false;
        Vec3d delta = target.getPos().subtract(tiki.getPos()).multiply(1, 0, 1);
        dashTarget = target;
        dashDestination = new Vec3d(target.getX(), tiki.getY(), target.getZ());
        direction = delta.normalize();
        faceDash();
        var config = GuardianTikiConfig.get();
        damage = settings.spinDamage * config.dashDamageMultiplier;
        knockback = config.dashKnockback;
        knockbackUp = 0;
        dashSpeed = settings.dashSpeed;
        // Keep the configured speed. Allow enough travel ticks to reach the selected target.
        // The configured duration is a minimum travel budget; arrival always ends it early.
        duration = Math.max((int) Math.ceil(settings.dashDuration / 50d), (int) Math.ceil(delta.length() / dashSpeed) + 2);
        radius = tiki.getWidth() / 2;
        start(DASH, 40d / duration);
        return true;
    }

    private boolean atDashHeight(PlayerEntity player) {
        return Math.abs(player.getY() - tiki.getY()) <= DASH_HEIGHT_TOLERANCE + 1e-8;
    }
    private double horizontalDistanceSquared(PlayerEntity player) {
        double x = player.getX() - tiki.getX(), z = player.getZ() - tiki.getZ();
        return x * x + z * z;
    }

    private void start(byte type, double playbackSpeed) {
        attack = type;
        start = tiki.getWorld().getTime();
        cooldown = Math.max(duration + 1, GuardianTikiConfig.get().attackCooldown);
        hitPlayers.clear();
        tiki.clearWalk();
        tiki.setTarget(null);
        tiki.stopMovement();
        tiki.trackAttack(type, duration, playbackSpeed, radius);
        previousPosition = tiki.getPos();
        previousBox = tiki.getBoundingBox();
    }

    public void cancel() {
        if (active()) {
            boolean wasDash = dashing();
            if(attack==SPIN)for(var strike:spinWaves)if(strike.wave.start==start)strike.cutoff=Math.min(strike.cutoff,tiki.getWorld().getTime()-start);
            attack = NONE;
            tiki.trackAttackEnd();
            tiki.stopMovement();
            if (wasDash) { tiki.setVelocity(Vec3d.ZERO); tiki.setPitch(0); }
        }
        hitPlayers.clear(); previousBox = null; direction = Vec3d.ZERO; dashTarget = null;
    }
    void resetTimers() {
        cancel(); cooldown = duration = impactTick = 0; start = 0;
        clearSpinWaves();
        plannedDistance = 0; dashArrivesThisTick = false;
        previousPosition = dashDestination = Vec3d.ZERO;
    }
    public void clearSpinWaves(){spinWaves.clear();}

    void beforeMovement() {
        if (cooldown > 0) cooldown--;
        if (!active()) return;
        if (!tiki.isAlive() || !tiki.canAttack() || tiki.getWorld().getTime() - start >= duration) { cancel(); return; }
        tiki.getNavigation().stop(); tiki.setForwardSpeed(0); tiki.setSidewaysSpeed(0);
        previousPosition = tiki.getPos(); previousBox = tiki.getBoundingBox();
        if (attack == DASH) {
            if (dashTarget == null || !dashTarget.isAlive() || dashTarget.isRemoved()
                    || dashTarget.getWorld() != tiki.getWorld() || !atDashHeight(dashTarget)) { cancel(); return; }
            dashDestination = new Vec3d(dashTarget.getX(), tiki.getY(), dashTarget.getZ());
            Vec3d step = TikiAttackMotion.dashStep(tiki.getPos(), dashDestination, dashSpeed);
            // Aim at the player, but brake just outside the combined body volumes.
            // This avoids both overshoot and vanilla entity pushing after the stop.
            Box targetBox = dashTarget.getBoundingBox();
            double clearance = tiki.getWidth() / 2d + 0.12;
            Box arrival = new Box(targetBox.minX - clearance, targetBox.minY - tiki.getHeight() - 0.12,
                    targetBox.minZ - clearance, targetBox.maxX + clearance, targetBox.maxY + 0.12, targetBox.maxZ + clearance);
            var contact = arrival.raycast(tiki.getPos(), tiki.getPos().add(step));
            dashArrivesThisTick = arrival.contains(tiki.getPos()) || contact.isPresent();
            if (contact.isPresent()) step = contact.get().subtract(tiki.getPos());
            plannedDistance = step.length();
            if (plannedDistance < 0.001) { cancel(); return; }
            direction = step.normalize();
            faceDash();
            tiki.setVelocity(step);
            tiki.velocityModified = true;
        } else tiki.setVelocity(0, tiki.getVelocity().y, 0);
    }

    void afterMovement() {
        tickSpinWaves();
        if (!active()) return;
        long elapsed = tiki.getWorld().getTime() - start;
        if (attack == SPIN) {
            int end = Math.max(impactTick, (int) Math.floor(TikiAttackMotion.SPIN_SWEEP_END_TICK / spinSpeed));
            if (elapsed < impactTick || elapsed > end) return;
            for (PlayerEntity player : tiki.getWorld().getEntitiesByClass(PlayerEntity.class,
                    tiki.getBoundingBox().expand(radius, 1, radius), GuardianTikiEntity::validPlayer)) {
                double dx = player.getX() - tiki.getX(), dz = player.getZ() - tiki.getZ();
                if (dx * dx + dz * dz <= radius * radius && tiki.getVisibilityCache().canSee(player)) {
                    var strike=spinWaves.peekLast();if(strike!=null&&strike.wave.start==start)hitSpin(strike,player,new Vec3d(dx,0,dz));
                }
            }
        } else {
            Vec3d motion = tiki.getPos().subtract(previousPosition);
            // Includes the 0.12 arrival clearance, without hitting a target that actually dodged.
            Box swept = previousBox.union(tiki.getBoundingBox()).expand(0.13);
            for (PlayerEntity player : tiki.getWorld().getEntitiesByClass(PlayerEntity.class, swept,
                    player -> GuardianTikiEntity.validPlayer(player) && atDashHeight(player))) {
                Box expanded = player.getBoundingBox().expand(tiki.getWidth() / 2d + 0.13, tiki.getHeight() / 2d + 0.13, tiki.getWidth() / 2d + 0.13);
                if (tiki.getBoundingBox().intersects(player.getBoundingBox()) || previousBox.intersects(player.getBoundingBox())
                        || expanded.raycast(previousPosition.add(0, tiki.getHeight() / 2d, 0), tiki.getPos().add(0, tiki.getHeight() / 2d, 0)).isPresent()) {
                    Vec3d lateral = new Vec3d(-direction.z, 0, direction.x);
                    if (player.getPos().subtract(tiki.getPos()).dotProduct(lateral) < 0) lateral = lateral.negate();
                    hit(player, direction.multiply(1, 0, 1).add(lateral.multiply(0.25)));
                }
            }
            // Stop before passing the target, including a shortened final step.
            boolean reached = tiki.getPos().squaredDistanceTo(dashDestination)
                    <= TikiAttackMotion.DASH_ARRIVAL_DISTANCE * TikiAttackMotion.DASH_ARRIVAL_DISTANCE;
            boolean blocked = motion.length() < plannedDistance * 0.8;
            if (reached || dashArrivesThisTick || blocked) cancel();
        }
    }
    private void tickSpinWaves(){
        long now=tiki.getWorld().getTime();
        for(var strike:spinWaves){
            double age=now-strike.wave.start;
            if(age>=TikiAttackMotion.SPIN_SWEEP_START_TICK/strike.wave.speed){
                double reach=strike.wave.reach();var origin=strike.wave.origin;
                var players=tiki.getWorld().getEntitiesByClass(PlayerEntity.class,new Box(origin,origin).expand(reach),
                        p->GuardianTikiEntity.validPlayer(p)&&!strike.hit.contains(p.getUuid()));
                if(!players.isEmpty()){
                    var shapes=strike.wave.hitShapes(strike.previousAge,age,strike.cutoff);
                    for(var player:players)if(shapes.stream().anyMatch(shape->shape.touches(player.getBoundingBox())))
                        hitSpin(strike,player,player.getPos().subtract(origin));
                }
            }
            strike.previousAge=age;
        }
        spinWaves.removeIf(strike->strike.cutoff<strike.wave.birth(0)||now-strike.wave.start>TikiAttackMotion.SPIN_SWEEP_END_TICK/strike.wave.speed+TikiSpinWave.LIFE);
    }
    private void hitSpin(SpinStrike strike,PlayerEntity player,Vec3d away){
        if(!strike.hit.add(player.getUuid()))return;
        double y=player.getVelocity().y;
        if(player.damage(tiki.getDamageSources().mobAttack(tiki),(float)strike.damage))
            TikiPlayerImpact.push(player,away,strike.knockback,strike.up,y,false);
    }

    private void faceDash() {
        if (direction.horizontalLengthSquared() > 0.0001) {
            float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
            tiki.setYaw(yaw); tiki.setBodyYaw(yaw); tiki.setHeadYaw(yaw);
        }
        tiki.setPitch((float) -Math.toDegrees(Math.atan2(direction.y, direction.horizontalLength())));
    }

    private void hit(PlayerEntity player, Vec3d away) {
        if (!hitPlayers.add(player.getUuid())) return;
        double previousY = player.getVelocity().y;
        if (!player.damage(tiki.getDamageSources().mobAttack(tiki), (float) damage)) return;
        away = away.multiply(1, 0, 1);
        if (away.lengthSquared() < 0.001) away = player.getPos().subtract(tiki.getPos()).multiply(1, 0, 1);
        if (away.lengthSquared() < 0.001) away = new Vec3d(-Math.sin(Math.toRadians(tiki.getYaw())), 0, Math.cos(Math.toRadians(tiki.getYaw())));
        // Replace vanilla's hurt knockback (which otherwise adds a 0.4 vertical hop).
        TikiPlayerImpact.push(player,away,knockback,knockbackUp,previousY,attack==DASH);
    }
}
