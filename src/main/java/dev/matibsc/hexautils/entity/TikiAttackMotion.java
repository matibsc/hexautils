package dev.matibsc.hexautils.entity;

import net.minecraft.util.math.Vec3d;

/** Geometry shared by server movement and client effects, in world units and ticks. */
public final class TikiAttackMotion {
    public static final double DASH_ARRIVAL_DISTANCE = 0.15;
    public static final int SPIN_ANIMATION_TICKS = 80;
    public static final double SPIN_SWEEP_START_TICK = 15, SPIN_SWEEP_END_TICK = 25;
    private TikiAttackMotion() {}

    public static Vec3d dashStep(Vec3d position, Vec3d destination, double speed) {
        Vec3d delta = destination.subtract(position);
        double distance = delta.length();
        if (distance <= DASH_ARRIVAL_DISTANCE) return Vec3d.ZERO;
        return delta.multiply(Math.min(speed, distance) / distance);
    }

    public static int spinDuration(double speed) {
        return (int) Math.ceil(SPIN_ANIMATION_TICKS / speed);
    }

    public static double animationTick(double age, double speed) { return age * speed; }

    public static double sweepProgress(double age, double speed) {
        double t = Math.clamp((animationTick(age, speed) - SPIN_SWEEP_START_TICK)
                / (SPIN_SWEEP_END_TICK - SPIN_SWEEP_START_TICK), 0, 1);
        // Original waist Catmull-Rom keys: 0, 0, 360, 420 degrees around the active segment.
        return 0.5 * t + (17d / 12) * t * t - (11d / 12) * t * t * t;
    }

    public static double sectionBirth(int section, int count, double speed) {
        return (SPIN_SWEEP_START_TICK + (section + 0.5) / count * (SPIN_SWEEP_END_TICK - SPIN_SWEEP_START_TICK)) / speed;
    }

    public static Vec3d spinVelocity(double angle, double radialSpeed, double tangentSpeed, double rise) {
        // Tangent follows the corrected right-to-left angular sweep.
        return new Vec3d(Math.cos(angle) * radialSpeed - Math.sin(angle) * tangentSpeed,
                rise, Math.sin(angle) * radialSpeed + Math.cos(angle) * tangentSpeed);
    }

    public static Vec3d ribbonSide(Vec3d tangent, Vec3d view, Vec3d cameraRight) {
        Vec3d side = tangent.crossProduct(view);
        if (side.lengthSquared() < 1e-8)
            side = cameraRight.subtract(tangent.multiply(cameraRight.dotProduct(tangent) / tangent.lengthSquared()));
        return side.normalize();
    }
}
