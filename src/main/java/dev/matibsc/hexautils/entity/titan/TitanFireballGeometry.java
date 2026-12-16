package dev.matibsc.hexautils.entity.titan;

import net.minecraft.entity.Entity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Shared mouth transform and narrow advancing breath used by both renderer and server contacts. */
public final class TitanFireballGeometry {
    public static final int START_TICK = 18, ANIMATION_TICKS = 40, HIT_INTERVAL = 10;
    public static final double MAX_RANGE = 48;
    private static final float RAD = (float) (Math.PI / 180);

    private TitanFireballGeometry() {}

    public record MouthPose(Vec3d origin, Vec3d direction) {}

    public static int duration(double speed) {
        return START_TICK + (int) Math.ceil(MAX_RANGE / (2 * speed)) + Math.max(16, (int) Math.ceil(40 / speed));
    }

    public static double length(double age, double speed, double range) {
        return Math.clamp((age - START_TICK) * speed * 2, 0, range);
    }

    public static double radiusAt(double distance) { return 0.55 + Math.max(0, distance) * 0.09; }

    public static MouthPose pose(double age, float yaw, Vec3d base) {
        double seconds = Math.clamp(age / 20, 0, 2);
        double bodyRotation;
        if (seconds < 0.25) bodyRotation = lerp(25, -10, Math.sin(seconds / 0.25 * Math.PI * 0.5));
        else if (seconds < 0.5) bodyRotation = lerp(-10, -17.5, Math.sin((seconds - 0.25) / 0.25 * Math.PI * 0.5));
        else bodyRotation = lerp(-17.5, 35, Math.pow(Math.clamp((seconds - 0.5) / 0.375, 0, 1), 4));
        double headRotation = -22.5 * (1 - Math.pow(1 - Math.clamp(seconds / 0.375, 0, 1), 2));
        double headY = 5 * Math.clamp(seconds / 0.8333, 0, 1);
        double headZ = seconds < 0.8333 ? Math.clamp(seconds / 0.8333, 0, 1)
                : lerp(1, -2, Math.clamp((seconds - 0.8333) / (0.875 - 0.8333), 0, 1));
        double jawRotation = 37.5 * Math.clamp(seconds / 0.875, 0, 1);

        // GeckoLib's bone coordinates are (-x,y,z)/16 and animation X/Y rotations are negated.
        // This is the real all -> body -> 2 -> head -> boca hierarchy in the supplied assets.
        Matrix4f head = new Matrix4f().rotateY((180 - yaw) * RAD).translate(0, 0.01f, 0);
        bone(head, 0, 43, -41, 0, 1, 0, 0, 0.01);
        bone(head, 0, 37, 0, 0, 3, 3, bodyRotation, 0);
        bone(head, 4, 49, 9, 0, 0, 0, 0, 0);
        bone(head, 0, 76, -11, 0, headY, headZ, headRotation, 0);
        Matrix4f jaw = new Matrix4f(head);
        bone(jaw, 0, 79, -14, 0, 0, 0, jawRotation, 0);

        Vector3f upperLip = head.transformPosition(new Vector3f(0, 82f / 16, -26.5f / 16));
        Vector3f lowerLip = jaw.transformPosition(new Vector3f(0, 82f / 16, -28.3f / 16));
        Vec3d mouth = base.add((upperLip.x + lowerLip.x) * 0.5,
                (upperLip.y + lowerLip.y) * 0.5, (upperLip.z + lowerLip.z) * 0.5);
        // The jet follows the head, through the opening above the lowered jaw, rather than the jaw's downward normal.
        Vector3f normal = head.transformDirection(new Vector3f(0, (float) Math.sin(8 * RAD), -(float) Math.cos(8 * RAD)));
        return new MouthPose(mouth, new Vec3d(normal.x, normal.y, normal.z).normalize());
    }

    private static void bone(Matrix4f matrix, double px, double py, double pz,
                             double ox, double oy, double oz, double rx, double rz) {
        matrix.translate((float) -ox / 16, (float) oy / 16, (float) oz / 16)
                .translate((float) -px / 16, (float) py / 16, (float) pz / 16)
                .rotateZYX((float) rz * RAD, 0, (float) -rx * RAD)
                .translate((float) px / 16, (float) -py / 16, (float) -pz / 16);
    }

    private static double lerp(double start, double end, double fraction) { return start + (end - start) * fraction; }

    public static double clippedLength(World world, Entity source, MouthPose pose, double desired) {
        if (desired <= 0) return 0;
        var hit = world.raycast(new RaycastContext(pose.origin(), pose.origin().add(pose.direction().multiply(desired)),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, source));
        return hit.getType() == HitResult.Type.MISS ? desired : Math.max(0, pose.origin().distanceTo(hit.getPos()) - 0.12);
    }

    public static Box bounds(MouthPose pose, double length) {
        Vec3d end = pose.origin().add(pose.direction().multiply(length));
        double width = radiusAt(length);
        return new Box(Math.min(pose.origin().x, end.x), Math.min(pose.origin().y, end.y), Math.min(pose.origin().z, end.z),
                Math.max(pose.origin().x, end.x), Math.max(pose.origin().y, end.y), Math.max(pose.origin().z, end.z)).expand(width);
    }

    public static boolean touches(World world, Entity source, MouthPose pose, double length, Box target) {
        if (length <= 0) return false;
        Vec3d center = target.getCenter();
        double along = Math.clamp(center.subtract(pose.origin()).dotProduct(pose.direction()), 0, length);
        Vec3d axisPoint = pose.origin().add(pose.direction().multiply(along));
        Vec3d closest = new Vec3d(Math.clamp(axisPoint.x, target.minX, target.maxX),
                Math.clamp(axisPoint.y, target.minY, target.maxY), Math.clamp(axisPoint.z, target.minZ, target.maxZ));
        if (sample(world, source, pose, length, closest)) return true;
        // A finite player at the cone edge can touch it with a head, foot or side rather than its center.
        for (int y = 0; y < 3; y++) {
            double py = y == 0 ? target.minY : y == 1 ? center.y : target.maxY;
            if (sample(world, source, pose, length, new Vec3d(center.x, py, center.z))) return true;
        }
        return false;
    }

    private static boolean sample(World world, Entity source, MouthPose pose, double length, Vec3d point) {
        Vec3d difference = point.subtract(pose.origin());
        double along = difference.dotProduct(pose.direction());
        if (along < 0 || along > length) return false;
        double radius = radiusAt(along);
        if (difference.lengthSquared() - along * along > radius * radius) return false;
        var hit = world.raycast(new RaycastContext(pose.origin(), point, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, source));
        return hit.getType() == HitResult.Type.MISS || hit.getPos().squaredDistanceTo(point) < 0.01;
    }
}
