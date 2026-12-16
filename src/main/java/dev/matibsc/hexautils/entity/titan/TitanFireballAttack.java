package dev.matibsc.hexautils.entity.titan;

import net.minecraft.entity.player.PlayerEntity;
import dev.matibsc.hexautils.registry.ModSounds;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A held breath with bounded, spaced server contacts and one synchronized visual invocation. */
final class TitanFireballAttack implements TitanAbility {
    private final LimboTitanEntity titan;
    private final Map<UUID, Long> hitTicks = new HashMap<>();

    TitanFireballAttack(LimboTitanEntity titan) {
        this.titan = titan;
        summonGhosts();
        titan.getWorld().playSound(null, titan.getX(), titan.getY(), titan.getZ(), ModSounds.TITAN_FIREBALL_CHARGE,
                SoundCategory.HOSTILE, 1.8f, 0.95f);
    }

    private void summonGhosts() {
        if (!(titan.getWorld() instanceof ServerWorld world)) return;
        var id = Identifier.of("hexasafio", "fantasma");
        if (!Registries.ENTITY_TYPE.containsId(id)) return;
        var type = Registries.ENTITY_TYPE.get(id);
        var random = titan.getRandom();
        for (int count = 0; count < titan.attackGhostCount(); count++) {
            var ghost = type.create(world);
            if (ghost == null) continue;
            for (int attempt = 0; attempt < 24; attempt++) {
                double angle = random.nextDouble() * Math.PI * 2;
                double radius = 4 + random.nextDouble() * 7;
                double x = titan.getX() + Math.cos(angle) * radius;
                double y = titan.getY() + 0.8 + random.nextDouble() * 6.5;
                double z = titan.getZ() + Math.sin(angle) * radius;
                ghost.refreshPositionAndAngles(x, y, z, random.nextFloat() * 360, 0);
                if (!world.getWorldBorder().contains(BlockPos.ofFloored(x, y, z))
                        || !world.isSpaceEmpty(ghost, ghost.getBoundingBox())) continue;
                // The original Hexasafio entity defaults to its red variant and owns its normal AI/lifetime.
                world.spawnEntity(ghost);
                break;
            }
        }
    }

    @Override public byte type() { return TitanCombat.FIREBALL; }

    @Override public void beforeMovement(long elapsed) {
        titan.getNavigation().stop();
        titan.setForwardSpeed(0);
        titan.setSidewaysSpeed(0);
        titan.setVelocity(0, titan.getVelocity().y, 0);
        titan.setYaw(titan.attackYaw());
        titan.setBodyYaw(titan.attackYaw());
        titan.setHeadYaw(titan.attackYaw());
    }

    @Override public void afterMovement(long elapsed) {
        if (elapsed < TitanFireballGeometry.START_TICK) return;
        var pose = TitanFireballGeometry.pose(elapsed, titan.attackYaw(), titan.getPos());
        double length = TitanFireballGeometry.clippedLength(titan.getWorld(), titan, pose,
                TitanFireballGeometry.length(elapsed, titan.attackSpeed(), titan.attackRadius()));
        if ((elapsed - TitanFireballGeometry.START_TICK) % 20 == 0) {
            titan.getWorld().playSound(null, pose.origin().x, pose.origin().y, pose.origin().z,
                    ModSounds.TITAN_FIREBALL_BREATH, SoundCategory.HOSTILE, 0.72f,
                    1.02f + (float) Math.min(0.16, titan.attackSpeed() * 0.04));
        }
        for (PlayerEntity player : titan.getWorld().getEntitiesByClass(PlayerEntity.class,
                TitanFireballGeometry.bounds(pose, length), LimboTitanEntity::validPlayer)) {
            Long previous = hitTicks.get(player.getUuid());
            if (previous != null && elapsed - previous < TitanFireballGeometry.HIT_INTERVAL) continue;
            if (!TitanFireballGeometry.touches(titan.getWorld(), titan, pose, length, player.getBoundingBox())) continue;
            if (player.damage(titan.getDamageSources().mobAttack(titan), (float) titan.settings().fireballDamage)) {
                hitTicks.put(player.getUuid(), elapsed);
            }
        }
    }

    @Override public boolean finished(long elapsed) { return elapsed >= titan.attackDuration(); }
    @Override public void cancel() { hitTicks.clear(); }
}
