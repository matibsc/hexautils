package dev.matibsc.hexautils.entity.titan;

import dev.matibsc.hexautils.entity.TikiPlayerImpact;
import dev.matibsc.hexautils.network.TikiKnockbackNetwork;
import net.minecraft.entity.Entity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Curved physical steering, swept contact hits and brief contact-limited carrying impulses. */
final class TitanRollAttack implements TitanAbility {
    static final int HIT_INTERVAL = 18;
    private static final int CARRY_TICKS = 10, CARRY_INTERVAL = 3;
    private static final double DANGEROUS_DROP = 3, STEP_HEIGHT = 1.1, PATH_SAMPLE = 0.25, EDGE_EPSILON = 0.00001;
    private static final double[] AVOIDANCE_ANGLES = {0.35, 0.7, 1.1, Math.PI * 0.5, 2.1, 2.6, Math.PI};
    private final LimboTitanEntity titan;
    private final Map<UUID, Long> lastHit = new HashMap<>();
    private final Map<UUID, Long> carrying = new HashMap<>();
    private final Map<Long, VoxelShape> support = new HashMap<>();
    private Entity target;
    private UUID orderedTarget;
    private Vec3d previousPosition, lastProgress;
    private Box previousBox;
    private double heading;
    private int turnSide, stuckTicks, avoidanceTicks;

    TitanRollAttack(LimboTitanEntity titan) {
        this.titan = titan;
        heading = Math.toRadians(titan.getYaw());
        turnSide = (titan.attackSeed() & 1) == 0 ? 1 : -1;
        previousPosition = lastProgress = titan.getPos();
        previousBox = titan.getBoundingBox();
    }

    @Override public byte type() { return TitanCombat.ROLL; }
    @Override public boolean finished(long elapsed) { return false; }

    @Override public void beforeMovement(long elapsed) {
        titan.getNavigation().stop();
        titan.setForwardSpeed(0);
        titan.setSidewaysSpeed(0);
        previousPosition = titan.getPos();
        previousBox = titan.getBoundingBox();
        if (elapsed < TitanWaveGeometry.ROLL_INTRO_TICKS) {
            titan.setVelocity(0, titan.getVelocity().y, 0);
            return;
        }
        updateTarget(elapsed);
        support.clear();
        if (elapsed % 15 == 0) {
            if (lastProgress.squaredDistanceTo(titan.getPos()) < 0.25) stuckTicks += 15;
            else stuckTicks = 0;
            lastProgress = titan.getPos();
        }
        double desired = heading + turnSide * 0.045;
        double speed = titan.settings().rollSpeed;
        double maximumTurn = 0.12;
        if (target != null) {
            Vec3d prediction = target.getPos().add(target.getVelocity().multiply(5, 0, 5));
            Vec3d toward = prediction.subtract(titan.getPos()).multiply(1, 0, 1);
            double distance = toward.horizontalLength();
            if (distance > 0.001) {
                Vec3d radial = toward.normalize();
                Vec3d tangent = new Vec3d(-radial.z * turnSide, 0, radial.x * turnSide);
                double orbit = 1.2 + 10.8 * (0.5 + 0.5 * Math.sin(elapsed * 0.028 + (titan.attackSeed() & 255)));
                double inward = Math.clamp((distance - orbit) / Math.max(3, orbit), -1.4, 2.5);
                Vec3d curve = tangent.add(radial.multiply(inward));
                desired = Math.atan2(-curve.x, curve.z);
                // Tight circles need a tighter turning radius. Brake modestly rather than orbiting
                // forever outside the victim's body at a fixed high-speed steering limit.
                speed *= Math.clamp(orbit / 4, 0.38, 1);
                maximumTurn = Math.clamp(speed / Math.max(1.25, orbit) * 1.4, 0.045, 0.45);
            }
        }
        if (titan.horizontalCollision || stuckTicks >= 30) {
            if (avoidanceTicks == 0 && stuckTicks >= 30) turnSide = -turnSide;
            avoidanceTicks = 18;
            desired = heading + turnSide * 1.2;
        }
        double difference = MathHelper.wrapDegrees((desired - heading) * 180 / Math.PI) * Math.PI / 180;
        if (avoidanceTicks > 0) maximumTurn = Math.max(0.19, Math.min(0.55, speed / 0.9));
        heading += Math.clamp(difference, -maximumTurn, maximumTurn);
        // Ease into full speed after the supplied two-second transformation.
        double acceleration = Math.clamp((elapsed - TitanWaveGeometry.ROLL_INTRO_TICKS + 1) / 8d, 0.15, 1);
        double thrust = speed * acceleration;
        if (!safeRoute(heading, thrust)) {
            // Rotate towards an actually supported route; an intermediate unsafe heading must brake.
            // This replaces the old obstacle leap, which could launch the Titan into a deep hole.
            double safeHeading = alternativeHeading(thrust);
            if (Double.isFinite(safeHeading)) {
                double turn = MathHelper.wrapDegrees((safeHeading - heading) * 180 / Math.PI) * Math.PI / 180;
                if (Math.abs(turn) > 0.01) turnSide = turn > 0 ? 1 : -1;
                heading += Math.clamp(turn, -0.55, 0.55);
            } else heading += turnSide * 0.35;
            avoidanceTicks = 18;
            if (!safeRoute(heading, thrust)) thrust = 0;
        }
        if (avoidanceTicks > 0) avoidanceTicks--;
        Vec3d direction = TitanWaveGeometry.direction((float) Math.toDegrees(heading), 0);
        titan.setVelocity(direction.x * thrust, titan.getVelocity().y, direction.z * thrust);
        titan.setYaw((float) Math.toDegrees(heading));
        titan.setBodyYaw(titan.getYaw());
        titan.setHeadYaw(titan.getYaw());
        titan.velocityModified = true;
    }

    private void updateTarget(long elapsed) {
        UUID order = titan.walkTarget();
        boolean changed = !java.util.Objects.equals(order, orderedTarget);
        orderedTarget = order;
        if (order != null) {
            Entity requested = titan.walkTargetEntity();
            if (requested != null) {
                target = requested;
                return;
            }
        }
        if (order != null) {
            titan.clearWalk();
            orderedTarget = null;
            changed = true;
        }
        if (changed || !(target instanceof PlayerEntity player) || !LimboTitanEntity.validPlayer(player)
                || target.getWorld() != titan.getWorld() || target.squaredDistanceTo(titan) > 64 * 64 || elapsed % 10 == 0)
            acquireTarget();
    }

    private void acquireTarget() {
        target = titan.getWorld().getEntitiesByClass(PlayerEntity.class, titan.getBoundingBox().expand(64),
                LimboTitanEntity::validPlayer).stream()
                .min(java.util.Comparator.comparingDouble(titan::squaredDistanceTo)).orElse(null);
    }

    private double alternativeHeading(double speed) {
        for (double angle : AVOIDANCE_ANGLES) {
            double preferred = heading + turnSide * angle;
            if (safeRoute(preferred, speed)) return preferred;
            double opposite = heading - turnSide * angle;
            if (safeRoute(opposite, speed)) return opposite;
        }
        return Double.NaN;
    }

    private boolean safeRoute(double yaw, double speed) {
        Vec3d direction = TitanWaveGeometry.direction((float) Math.toDegrees(yaw), 0);
        double distance = Math.max(speed * 2.5, speed + 0.65);
        int steps = Math.max(1, (int) Math.ceil(distance / PATH_SAMPLE));
        Box body = titan.getBoundingBox();
        Box previous = body;
        for (int step = 1; step <= steps; step++) {
            double offset = distance * step / steps;
            Box footprint = body.offset(direction.x * offset, 0, direction.z * offset);
            // The union also covers corner grazes between stations on diagonal trajectories.
            // Testing only the endpoints can miss a thin unsafe overlap even with short samples.
            Box sweep = previous.union(footprint);
            if (!supportedFootprint(sweep)) return false;
            // Vanilla movement resolves the sweep and normal one-block steps. Never jump over a gap.
            Box clearance = new Box(sweep.minX + 0.08, sweep.minY + STEP_HEIGHT,
                    sweep.minZ + 0.08, sweep.maxX - 0.08, sweep.maxY - 0.02, sweep.maxZ - 0.08);
            if (!titan.getWorld().isSpaceEmpty(titan, clearance)) return false;
            previous = footprint;
        }
        return true;
    }

    private boolean supportedFootprint(Box footprint) {
        int firstX = MathHelper.floor(footprint.minX + EDGE_EPSILON), lastX = MathHelper.floor(footprint.maxX - EDGE_EPSILON);
        int firstZ = MathHelper.floor(footprint.minZ + EDGE_EPSILON), lastZ = MathHelper.floor(footprint.maxZ - EDGE_EPSILON);
        for (int x = firstX; x <= lastX; x++) for (int z = firstZ; z <= lastZ; z++) {
            long key = BlockPos.asLong(x, 0, z);
            VoxelShape mask = support.get(key);
            if (mask == null) {
                mask = supportMask(x, z, footprint.minY);
                support.put(key, mask);
            }
            if (mask.isEmpty()) return false;
            VoxelShape area = VoxelShapes.cuboid(Math.max(0, footprint.minX - x), 0, Math.max(0, footprint.minZ - z),
                    Math.min(1, footprint.maxX - x), 1, Math.min(1, footprint.maxZ - z));
            if (VoxelShapes.matchesAnywhere(area, mask, BooleanBiFunction.ONLY_FIRST)) return false;
        }
        return true;
    }

    private VoxelShape supportMask(int x, int z, double feetY) {
        VoxelShape mask = VoxelShapes.empty();
        BlockPos.Mutable probe = new BlockPos.Mutable();
        double minimum = feetY - DANGEROUS_DROP + EDGE_EPSILON;
        for (int y = MathHelper.floor(feetY + STEP_HEIGHT); y >= MathHelper.floor(minimum); y--) {
            probe.set(x, y, z);
            if (!titan.getWorld().isChunkLoaded(probe)) return VoxelShapes.empty();
            var state = titan.getWorld().getBlockState(probe);
            // An exposed fluid surface is not a rolling route. A solid covering floor returns above it.
            if (!state.getFluidState().isEmpty()) break;
            for (Box box : state.getCollisionShape(titan.getWorld(), probe).getBoundingBoxes()) {
                double top = y + box.maxY;
                if (top <= minimum || top > feetY + STEP_HEIGHT + EDGE_EPSILON) continue;
                double minX = Math.max(0, box.minX), minZ = Math.max(0, box.minZ);
                double maxX = Math.min(1, box.maxX), maxZ = Math.min(1, box.maxZ);
                if (maxX > minX && maxZ > minZ)
                    mask = VoxelShapes.union(mask, VoxelShapes.cuboid(minX, 0, minZ, maxX, 1, maxZ));
            }
            if (!VoxelShapes.matchesAnywhere(VoxelShapes.fullCube(), mask, BooleanBiFunction.ONLY_FIRST)) break;
        }
        return mask;
    }

    @Override public void afterMovement(long elapsed) {
        if (elapsed < TitanWaveGeometry.ROLL_INTRO_TICKS) return;
        Vec3d movement = titan.getPos().subtract(previousPosition).multiply(1, 0, 1);
        if (movement.horizontalLengthSquared() < 0.0001) return;
        Vec3d direction = movement.normalize();
        Box swept = previousBox.union(titan.getBoundingBox()).expand(0.15, 0, 0.15);
        long now = titan.getWorld().getTime();
        carrying.entrySet().removeIf(entry -> {
            Entity carried = ((ServerWorld)titan.getWorld()).getEntity(entry.getKey());
            return now - entry.getValue() > CARRY_TICKS || !(carried instanceof PlayerEntity player)
                    || !LimboTitanEntity.validPlayer(player) || !titan.getBoundingBox().intersects(player.getBoundingBox());
        });
        for (PlayerEntity player : titan.getWorld().getEntitiesByClass(PlayerEntity.class, swept, LimboTitanEntity::validPlayer)) {
            Box expanded = player.getBoundingBox().expand(titan.getWidth() * 0.5 + 0.15,
                    titan.getHeight() * 0.5, titan.getWidth() * 0.5 + 0.15);
            boolean contact = titan.getBoundingBox().intersects(player.getBoundingBox()) || previousBox.intersects(player.getBoundingBox())
                    || expanded.raycast(previousPosition.add(0, titan.getHeight() * 0.5, 0),
                    titan.getPos().add(0, titan.getHeight() * 0.5, 0)).isPresent();
            if (!contact) continue;
            Long carryStart = carrying.get(player.getUuid());
            if (carryStart != null && now > carryStart && (now - carryStart) % CARRY_INTERVAL == 0)
                carry(player, direction, movement.horizontalLength());
            Long last = lastHit.get(player.getUuid());
            if (last != null && now - last < HIT_INTERVAL) continue;
            lastHit.put(player.getUuid(), now);
            double previousY = player.getVelocity().y;
            if (player.damage(titan.getDamageSources().mobAttack(titan), (float) titan.settings().rollDamage)) {
                // Match actual rolling thrust so the victim is carried with the body, rather than thrown clear of it.
                TikiPlayerImpact.push(player, direction, Math.min(1.15, movement.horizontalLength() * 0.85), 0.08, previousY, false);
                carrying.put(player.getUuid(), now);
            }
        }
        if (elapsed % 100 == 0) lastHit.entrySet().removeIf(entry -> now - entry.getValue() > 100);
    }

    private void carry(PlayerEntity player, Vec3d direction, double speed) {
        Vec3d velocity = player.getVelocity();
        double forward = velocity.x * direction.x + velocity.z * direction.z;
        Vec3d lateral = velocity.multiply(1, 0, 1).subtract(direction.multiply(forward));
        Vec3d inward = titan.getPos().subtract(player.getPos()).multiply(1, 0, 1);
        inward = inward.subtract(direction.multiply(inward.dotProduct(direction)));
        if (inward.horizontalLengthSquared() > 0.001) inward = inward.normalize().multiply(0.08);
        Vec3d desired = direction.multiply(Math.max(forward, Math.min(1.15, speed * 0.85)))
                .add(lateral.multiply(0.8)).add(inward);
        double strength = 1 - player.getAttributeValue(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE);
        Vec3d carried = velocity.multiply(1, 0, 1).lerp(desired, Math.clamp(strength, 0, 1));
        player.setVelocity(carried.x, velocity.y, carried.z);
        player.velocityModified = true;
        player.velocityDirty = true;
        if (player instanceof ServerPlayerEntity serverPlayer) TikiKnockbackNetwork.queue(serverPlayer);
    }
}
