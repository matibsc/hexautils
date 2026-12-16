package dev.matibsc.hexautils.client.resurrection;

import net.minecraft.client.render.VertexConsumer;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/** Camera-facing world-space ribbons and radial falloffs, independent of view direction. */
final class ResurrectionMesh {
    final VertexConsumer vertices;
    final Matrix4f matrix;
    final Vec3d camera, right, up;
    ResurrectionMesh(VertexConsumer vertices, Matrix4f matrix, Vec3d camera, Vec3d right, Vec3d up) {
        this.vertices = vertices; this.matrix = matrix; this.camera = camera; this.right = right; this.up = up;
    }
    void quad(Vec3d a, Vec3d b, Vec3d c, Vec3d d, int color, double alpha) {
        vertex(a, color, alpha); vertex(b, color, alpha); vertex(c, color, alpha); vertex(d, color, alpha);
    }
    void vertex(Vec3d position, int color, double alpha) {
        vertices.vertex(matrix, (float)position.x, (float)position.y, (float)position.z)
                .color(color >> 16 & 255, color >> 8 & 255, color & 255, (int)(Math.clamp(alpha, 0, 1) * 255));
    }
    void ribbon(Vec3d[] path, double width, double alpha, int primary, int secondary, double phase) {
        if (alpha < .002) return;
        for (int i = 0; i < path.length - 1; i++) {
            Vec3d a = path[i], b = path[i + 1], mid = a.add(b).multiply(.5);
            Vec3d side = b.subtract(a).crossProduct(camera.subtract(mid)).normalize();
            if (side.lengthSquared() < .01) side = right;
            double localWidth = width * (.82 + .18 * Math.sin(i * .63 + phase));
            int color = mix(primary, secondary, .5 + .5 * Math.sin(i * .10 + phase));
            for (int layer = 0; layer < 3; layer++) {
                double half = localWidth * switch (layer) { case 0 -> 4.5; case 1 -> 1.9; default -> .55; };
                double intensity = alpha * switch (layer) { case 0 -> .09; case 1 -> .23; default -> .92; };
                Vec3d edge = side.multiply(half);
                quad(a.subtract(edge), b.subtract(edge), b.add(edge), a.add(edge), color, intensity);
            }
        }
    }
    void disc(Vec3d center, double radius, int color, double alpha, boolean horizontal) {
        if (radius <= 0 || alpha < .002) return;
        Vec3d x = horizontal ? new Vec3d(1, 0, 0) : right;
        Vec3d y = horizontal ? new Vec3d(0, 0, 1) : up;
        for (int ring = 0; ring < 10; ring++) {
            double inner = radius * ring / 10, outer = radius * (ring + 1) / 10;
            double innerAlpha = alpha * Math.pow(1 - ring / 10.0, 2.7);
            double outerAlpha = alpha * Math.pow(1 - (ring + 1) / 10.0, 2.7);
            for (int segment = 0; segment < 24; segment++) {
                double a = segment * Math.PI / 12, b = (segment + 1) * Math.PI / 12;
                vertex(radial(center, x, y, inner, a), color, innerAlpha);
                vertex(radial(center, x, y, inner, b), color, innerAlpha);
                vertex(radial(center, x, y, outer, b), color, outerAlpha);
                vertex(radial(center, x, y, outer, a), color, outerAlpha);
            }
        }
    }
    void star(Vec3d center, double size, int color, double alpha) {
        Vec3d x = right.multiply(size), y = up.multiply(size);
        quad(center.subtract(x).subtract(y), center.add(x).subtract(y), center.add(x).add(y), center.subtract(x).add(y), color, alpha);
        Vec3d glowX = x.multiply(3), glowY = y.multiply(.65);
        quad(center.subtract(glowX).subtract(glowY), center.add(glowX).subtract(glowY), center.add(glowX).add(glowY), center.subtract(glowX).add(glowY), color, alpha * .22);
        glowX = x.multiply(.65); glowY = y.multiply(3);
        quad(center.subtract(glowX).subtract(glowY), center.add(glowX).subtract(glowY), center.add(glowX).add(glowY), center.subtract(glowX).add(glowY), color, alpha * .22);
    }
    private static Vec3d radial(Vec3d center, Vec3d x, Vec3d y, double r, double angle) {
        return center.add(x.multiply(Math.cos(angle) * r)).add(y.multiply(Math.sin(angle) * r));
    }
    static int mix(int a, int b, double t) {
        int r = (int)((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = (int)((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        int blue = (int)((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | blue;
    }
}
