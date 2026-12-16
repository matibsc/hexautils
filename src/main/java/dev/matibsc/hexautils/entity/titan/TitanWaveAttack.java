package dev.matibsc.hexautils.entity.titan;

import dev.matibsc.hexautils.entity.TikiPlayerImpact;
import dev.matibsc.hexautils.registry.ModSounds;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** One swept front with a bounded per-player hit set; no server-side cosmetic particles. */
abstract class TitanWaveAttack implements TitanAbility {
    protected final LimboTitanEntity titan;
    protected final Vec3d origin;
    protected final float yaw;
    protected final int seed;
    protected final double speed, range;
    private final Set<UUID> hit = new HashSet<>();
    private double previousRadius;
    private int soundStage;

    TitanWaveAttack(LimboTitanEntity titan) {
        this.titan = titan;
        this.origin = titan.attackOrigin();
        this.yaw = titan.attackYaw();
        this.seed = titan.attackSeed();
        this.speed = titan.attackSpeed();
        this.range = titan.attackRadius();
    }

    protected abstract double damage();
    protected abstract double horizontalImpulse();
    protected abstract double upwardImpulse();

    @Override public void beforeMovement(long elapsed) {
        titan.getNavigation().stop();
        titan.setForwardSpeed(0);
        titan.setSidewaysSpeed(0);
        titan.setVelocity(0, titan.getVelocity().y, 0);
        titan.setYaw(yaw);
        titan.setBodyYaw(yaw);
        titan.setHeadYaw(yaw);
    }

    @Override public void afterMovement(long elapsed) {
        if (elapsed < TitanWaveGeometry.impactTick(type())) return;
        double radius = TitanWaveGeometry.radius(type(), elapsed, speed, range);
        // A few distance-triggered sounds remain synchronized even at the fastest expansion setting.
        int stage = Math.min(2, (int) Math.floor(radius / Math.max(1, range / 3)));
        if (soundStage <= stage) {
            titan.getWorld().playSound(null, origin.x, origin.y, origin.z,
                    soundStage == 0 ? ModSounds.TITAN_IMPACT : ModSounds.TITAN_FIREBALL_BREATH,
                    SoundCategory.HOSTILE, soundStage == 0 ? 0.9f : 0.3f,
                    (type() == TitanCombat.JUMP ? 0.85f : 1.02f) + soundStage * 0.12f);
            soundStage = stage + 1;
        }
        var search = new Box(origin.x - radius - 2, origin.y - 1.5, origin.z - radius - 2,
                origin.x + radius + 2, origin.y + TitanWaveGeometry.WAVE_HEIGHT, origin.z + radius + 2);
        for (PlayerEntity player : titan.getWorld().getEntitiesByClass(PlayerEntity.class, search,
                p -> LimboTitanEntity.validPlayer(p) && !hit.contains(p.getUuid()))) {
            if (!TitanWaveGeometry.touches(type(), origin, yaw, seed, previousRadius, radius, player.getBoundingBox())) continue;
            hit.add(player.getUuid());
            double previousY = player.getVelocity().y;
            if (player.damage(titan.getDamageSources().mobAttack(titan), (float) damage())) {
                Vec3d away = player.getPos().subtract(origin).multiply(1, 0, 1);
                if (away.horizontalLengthSquared() < 0.001) away = TitanWaveGeometry.direction(yaw, 0);
                TikiPlayerImpact.push(player, away, horizontalImpulse(), upwardImpulse(), previousY, false);
            }
        }
        previousRadius = radius;
    }

    @Override public boolean finished(long elapsed) {
        return elapsed > TitanWaveGeometry.impactTick(type()) + Math.ceil(range / speed) + 1;
    }
}
