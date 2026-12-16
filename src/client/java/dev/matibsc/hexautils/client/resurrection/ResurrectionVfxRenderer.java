package dev.matibsc.hexautils.client.resurrection;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;
import java.util.*;
import static dev.matibsc.hexautils.client.resurrection.ResurrectionClientEffect.smooth;

/** Geometry follows all 90 storyboard frames: portal, three ground scales, crossing ribbons, ascent/descent, residual arcs. */
public final class ResurrectionVfxRenderer {
    private static final int CYAN = 0x66FFF5, LIME = 0xCAFF58;
    private static final Map<UUID, List<Star>> STAR_FIELDS = new HashMap<>();
    private record Star(Vec3d position, double size, double phase, int color) {}
    private ResurrectionVfxRenderer() {}
    public static void initialize() {
        var allocator = new BufferAllocator(4_194_304);
        var buffers = VertexConsumerProvider.immediate(allocator);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> allocator.close());
        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            var rituals = ResurrectionClientEffect.visible();
            if (rituals.isEmpty() || context.matrixStack() == null) { STAR_FIELDS.clear(); return; }
            Set<UUID> visibleIds = new HashSet<>();
            var camera = context.camera(); Vec3d cameraPos = camera.getPos();
            var right = new Vector3f(1, 0, 0).rotate(camera.getRotation());
            var up = new Vector3f(0, 1, 0).rotate(camera.getRotation());
            var matrices = context.matrixStack(); matrices.push(); matrices.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);
            var mesh = new ResurrectionMesh(buffers.getBuffer(ResurrectionRenderLayer.ENERGY), matrices.peek().getPositionMatrix(),
                    cameraPos, new Vec3d(right.x, right.y, right.z), new Vec3d(up.x, up.y, up.z));
            for (var ritual : rituals) {
                visibleIds.add(ritual.snapshot.operation());
                double t = ritual.elapsed(context.tickCounter().getTickDelta(false)) / 20;
                render(mesh, ritual, t);
            }
            buffers.draw();
            // A separate pass ensures emissive ribbons do not replace the actual skinned figure.
            for (var ritual : rituals) {
                double tick = ritual.elapsed(context.tickCounter().getTickDelta(false)), seconds = tick / 20;
                if (seconds < 18 || tick >= 620) continue;
                var position = ritual.position(tick); matrices.push(); matrices.translate(position.x, position.y, position.z);
                ritual.avatar.render(matrices, buffers, LightmapTextureManager.MAX_LIGHT_COORDINATE,
                        ResurrectionClientEffect.skin(ritual.snapshot.target()),
                        ResurrectionAvatarRenderer.animationSecondsForSequence(seconds), (float)smooth((seconds - 18) / .7));
                matrices.pop();
            }
            buffers.draw(); matrices.pop(); STAR_FIELDS.keySet().retainAll(visibleIds);
        });
    }
    private static void render(ResurrectionMesh mesh, ResurrectionClientEffect.Ritual ritual, double t) {
        Vec3d center = ritual.center();
        double portal = smooth(t / 4) * (1 - smooth((t - 30.5) / 3.5));
        double rings = smooth((t - 8.7) / 2.3) * (1 - smooth((t - 27.5) / 4.5));
        double orbits = smooth((t - 9.2) / 2.4) * (1 - smooth((t - 33) / 3));
        double stars = smooth((t - 1) / 10) * (1 - smooth((t - 27.5) / 5));
        double beam = smooth((t - 7.5) / 3) * (1 - smooth((t - 29.5) / 2.5));
        double focus = smooth((t - 18) / 4) * (1 - smooth((t - 28) / 3.5));
        sky(mesh, center, t, portal, beam);
        for (int i = 0; i < 3; i++) {
            double radius = new double[]{3.9, 9.2, 21.0}[i];
            Vec3d origin = center.add(0, .12 + i * .025, 0);
            mesh.ribbon(ring(origin, radius, t * .06 + i, 128, .025), .10 + i * .06, rings, CYAN, LIME, t * .6 + i * 2.5);
            // The broad inward halo in frames 27–65 fades to a clean border in frames 73–78.
            if (rings > .01) mesh.ribbon(ring(origin, radius - .5, t * .06 + i, 128, .025), .45 + i * .5,
                    rings * .08 * (1 - smooth((t - 25) / 4)), CYAN, LIME, t * .6 + i * 2.5);
        }
        for (int i = 0; i < 11; i++) {
            double offset = i * 1.137;
            double cycle = (.5 + .5 * Math.sin(t * .75 + offset));
            double radius = (2.3 + i % 4 * .8 + cycle * 1.4) * (1 - .40 * smooth((t - 29) / 7));
            double presence = .42 + .58 * smooth(cycle);
            if (i > 6) presence *= 1 - smooth((t - 30) / 3);
            mesh.ribbon(orbit(center.add(0, 2.1, 0), radius, t, offset, i), .052 + (i % 3) * .018,
                    orbits * presence, i % 2 == 0 ? CYAN : LIME, i % 2 == 0 ? 0xC0FFFF : 0xE1FF8E, offset + t);
        }
        if (stars > .001) {
            var field = STAR_FIELDS.computeIfAbsent(ritual.snapshot.operation(), id -> stars(center, id));
            int budget = switch (MinecraftClient.getInstance().options.getParticles().getValue()) {
                case MINIMAL -> 220; case DECREASED -> 420; default -> 640;
            };
            for (int i = 0; i < Math.min(budget, field.size()); i++) {
                Star star = field.get(i);
                double twinkle = .38 + .62 * (.5 + .5 * Math.sin(t * 1.7 + star.phase));
                Vec3d position = star.position.add(Math.sin(t * .14 + star.phase) * .35, Math.sin(t * .1 + star.phase) * .3, 0);
                mesh.star(position, star.size, star.color, stars * twinkle);
            }
        }
        if (focus > .001) {
            Vec3d figure = ritual.position(t * 20).add(0, 1, 0);
            mesh.disc(figure, 9.5, LIME, focus * .27, false);
            mesh.disc(figure, 2.5, 0xEAFF97, focus * .50, false);
            // A luminous cross and taper around the moving figure, rather than a solid cylinder.
            mesh.ribbon(new Vec3d[]{figure.add(-10, 0, 0), figure, figure.add(10, 0, 0)}, .15, focus * .20, LIME, CYAN, t);
            for (int i = 0; i < 26; i++) {
                double angle = i * 2.39996 + t * .4, radius = .6 + (i % 6) * .32;
                mesh.star(figure.add(Math.cos(angle) * radius, Math.sin(i * 1.1 + t) * 2.4, Math.sin(angle) * radius),
                        .035 + i % 3 * .02, i % 4 == 0 ? CYAN : LIME, focus * .8);
            }
        }
    }
    private static void sky(ResurrectionMesh mesh, Vec3d center, double t, double portal, double beam) {
        Vec3d top = center.add(0, 40, 0);
        for (int i = 0; i < 4; i++) mesh.ribbon(ring(top.add(0, .18 * i, 0), 8.4 + i * .85, t * .09 + i,
                128, .13), .12, portal * .35, i % 2 == 0 ? CYAN : LIME, 0x1E5968, t * .07 + i);
        mesh.disc(top, 12.5, 0x68CAD2, portal * .12, true);
        Vec3d[] diamond = new Vec3d[5];
        for (int i = 0; i < 5; i++) { double a = i * Math.PI / 2 + t * .19; diamond[i] = top.add(Math.cos(a) * 1.1, -.3, Math.sin(a) * 1.1); }
        mesh.ribbon(diamond, .06, portal * (1 - smooth((t - 7) / 3)), LIME, CYAN, t);
        if (beam < .001) return;
        // Eight intersecting gradient planes: a soft shaft and a very broad, faint sky cone.
        for (int plane = 0; plane < 8; plane++) {
            double angle = Math.PI * plane / 8;
            Vec3d direction = new Vec3d(Math.cos(angle), 0, Math.sin(angle));
            for (int band = 0; band < 8; band++) {
                double inner = band / 8.0, outer = (band + 1) / 8.0;
                for (int sign : new int[]{-1, 1}) {
                    Vec3d lower = center.add(0, .2, 0);
                    double alpha = beam * .018 * Math.pow(1 - inner, 2) * (.9 + .1 * Math.sin(t * 1.2 + plane));
                    mesh.quad(lower.add(direction.multiply(sign * inner * 2)), lower.add(direction.multiply(sign * outer * 2)),
                            top.add(direction.multiply(sign * outer * 11)), top.add(direction.multiply(sign * inner * 11)),
                            ResurrectionMesh.mix(CYAN, LIME, .25 + .6 * smooth((t - 17) / 7)), alpha);
                }
            }
        }
    }
    private static Vec3d[] ring(Vec3d center, double radius, double phase, int segments, double irregularity) {
        var path = new Vec3d[segments + 1];
        for (int i = 0; i <= segments; i++) {
            double angle = i * Math.PI * 2 / segments;
            double r = radius * (1 + irregularity * (.55 * Math.sin(angle * 3 + phase) + .45 * Math.sin(angle * 5 - phase)));
            path[i] = center.add(Math.cos(angle) * r, 0, Math.sin(angle) * r);
        }
        return path;
    }
    private static Vec3d[] orbit(Vec3d center, double radius, double t, double offset, int index) {
        var path = new Vec3d[89];
        double tilt = .50 + index % 5 * .28, azimuth = offset + t * (.10 + index % 3 * .02);
        double start = t * (.40 + index % 4 * .08) + offset;
        double span = Math.PI * (1.25 + .52 * Math.sin(t * .17 + offset));
        for (int i = 0; i < path.length; i++) {
            double a = start + span * i / (path.length - 1), organic = 1 + .075 * Math.sin(a * 3 + offset + t * .3) + .03 * Math.sin(a * 7 - t * .2);
            double x = Math.cos(a) * radius * organic, z = Math.sin(a) * radius * organic;
            double y = z * Math.sin(tilt), flatZ = z * Math.cos(tilt);
            path[i] = center.add(x * Math.cos(azimuth) - flatZ * Math.sin(azimuth), y,
                    x * Math.sin(azimuth) + flatZ * Math.cos(azimuth));
        }
        return path;
    }
    private static List<Star> stars(Vec3d center, UUID id) {
        var random = new Random(id.getMostSignificantBits() ^ id.getLeastSignificantBits()); var stars = new ArrayList<Star>(640);
        for (int i = 0; i < 640; i++) {
            double angle = random.nextDouble() * Math.PI * 2, radius = 8 + Math.sqrt(random.nextDouble()) * 62;
            Vec3d position = center.add(Math.cos(angle) * radius, 1 + random.nextDouble() * 70, Math.sin(angle) * radius);
            stars.add(new Star(position, .025 + Math.pow(random.nextDouble(), 4) * .13, random.nextDouble() * 20,
                    switch (i % 7) { case 0 -> LIME; case 1, 2 -> CYAN; default -> 0xE8FFFF; }));
        }
        return List.copyOf(stars);
    }
}
