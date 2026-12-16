package dev.matibsc.hexautils.entity.titan;

import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Deterministic shared wave front: client meshes and server hits use the same scalloped edge. */
public final class TitanWaveGeometry {
    public static final int ROLL_INTRO_TICKS = 40, PUNCH_IMPACT_TICK = 40, JUMP_IMPACT_TICK = 68;
    public static final int PUNCH_ANIMATION_TICKS = 40, JUMP_ANIMATION_TICKS = 74, DEATH_TICKS = 60;
    public static final double HALF_ANGLE = Math.PI * 0.36;
    public static final double FRONT_THICKNESS = 1.65, WAVE_HEIGHT = 5, MAX_JUMP_RANGE = 40;

    private TitanWaveGeometry() {}

    public static int impactTick(byte type) {
        return type == TitanCombat.PUNCH ? PUNCH_IMPACT_TICK : JUMP_IMPACT_TICK;
    }

    public static double radius(byte type, double attackAge, double speed, double range) {
        return Math.clamp((attackAge - impactTick(type)) * speed, 0, range);
    }

    public static double edgeRadius(byte type, double radius, double relativeAngle, int seed) {
        double phase = (seed & 65535) * (Math.PI * 2 / 65536d);
        return Math.max(0, radius * (0.945 + 0.027 * Math.sin(relativeAngle * 3 + phase)
                + 0.028 * Math.sin(relativeAngle * 7 - phase * 1.7)));
    }

    public static Vec3d direction(float yaw, double relativeAngle) {
        double radians = Math.toRadians(yaw) + relativeAngle;
        return new Vec3d(-Math.sin(radians), 0, Math.cos(radians));
    }

    public static boolean touches(byte type, Vec3d origin, float yaw, int seed,
                                  double previousRadius, double currentRadius, Box target) {
        if (type != TitanCombat.PUNCH && type != TitanCombat.JUMP) return false;
        if (target.maxY < origin.y - 1.5 || target.minY > origin.y + WAVE_HEIGHT) return false;
        if (!Double.isFinite(previousRadius) || !Double.isFinite(currentRadius) || currentRadius < previousRadius) return false;
        double centerX = (target.minX + target.maxX) * 0.5;
        double centerZ = (target.minZ + target.maxZ) * 0.5;
        double closestX = Math.clamp(origin.x, target.minX, target.maxX);
        double closestZ = Math.clamp(origin.z, target.minZ, target.maxZ);
        if (sample(type, origin, yaw, seed, previousRadius, currentRadius, closestX, closestZ)) return true;
        // Centers and all four corners/edge centers cover a player's finite footprint at sector boundaries.
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) {
            double px = x == 0 ? target.minX : x == 1 ? centerX : target.maxX;
            double pz = z == 0 ? target.minZ : z == 1 ? centerZ : target.maxZ;
            if (sample(type, origin, yaw, seed, previousRadius, currentRadius, px, pz)) return true;
        }
        return false;
    }

    private static boolean sample(byte type, Vec3d origin, float yaw, int seed,
                                  double previous, double current, double x, double z) {
        double dx = x - origin.x, dz = z - origin.z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        double angle = Math.atan2(-dx, dz) - Math.toRadians(yaw);
        angle = MathHelper.wrapDegrees(angle * 180 / Math.PI) * Math.PI / 180;
        if (type == TitanCombat.PUNCH && (dz * Math.cos(Math.toRadians(yaw)) - dx * Math.sin(Math.toRadians(yaw)) < 0
                || Math.abs(angle) > HALF_ANGLE)) return false;
        double inner = Math.max(0, edgeRadius(type, previous, angle, seed) - FRONT_THICKNESS * 0.5);
        double outer = edgeRadius(type, current, angle, seed) + FRONT_THICKNESS * 0.5;
        return distance >= inner && distance <= outer;
    }
}
