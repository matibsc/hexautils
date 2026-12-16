package dev.matibsc.hexautils.client.vfx;

import dev.matibsc.hexautils.config.GuardianTikiConfig;
import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import dev.matibsc.hexautils.entity.titan.TitanFireballGeometry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Deterministic breath meshes use the server's animated mouth, cone and occlusion. */
final class TitanFireballVfx {
    private static final double TAU = Math.PI * 2;
    private static final int[] EMBERS = {0xF13C09, 0xFF6D0D, 0xFFAE27, 0xFFE4A3};

    private final float yaw;
    private final int seed;
    private final long start;
    private final double speed, range, duration;

    TitanFireballVfx(LimboTitanEntity titan) {
        yaw = titan.attackYaw(); seed = titan.attackSeed(); start = titan.attackStart();
        speed = titan.attackSpeed(); range = titan.attackRadius(); duration = titan.attackDuration();
    }

    boolean alive(long time) { return time - start < duration; }

    void render(WorldRenderContext context, LimboTitanEntity titan, VertexConsumer energy, Matrix4f matrix,
            Vec3d camera, Vector3f right, Vector3f up, float delta, TitanVfxRenderer.Budget budget) {
        double age = context.world().getTime() + delta - start;
        if (age < 0 || age >= duration) return;
        Vec3d base = titan.getLerpedPos(delta);
        double distance = camera.squaredDistanceTo(base);
        double renderRange = GuardianTikiConfig.get().vfxRenderDistance + range;
        if (distance > renderRange * renderRange) return;
        if (context.frustum() != null && !context.frustum().isVisible(new Box(base, base).expand(range + 5, 18, range + 5)))
            return;
        int lod = distance > 60 * 60 ? 2 : distance > 32 * 32 ? 1 : 0;
        var pose = TitanFireballGeometry.pose(age, yaw, base);
        Vec3d mouth = pose.origin(), forward = pose.direction();
        Vec3d side = forward.crossProduct(new Vec3d(0, 1, 0)).normalize();
        Vec3d vertical = side.crossProduct(forward).normalize();
        double elapsed = age - TitanFireballGeometry.START_TICK;
        if (elapsed < 0) {
            // Gathering embers mark the mouth during the animated inhale, rather than firing from the torso.
            float charge = (float) Math.clamp(age / TitanFireballGeometry.START_TICK, 0, 1);
            TitanVfxRenderer.flare(energy, matrix, mouth, 0.18 + charge * 0.28, seed,
                    charge * 0.68f, right, up, budget);
            for (int i = 0; i < (lod == 2 ? 4 : 8); i++) {
                double phase = (age * 0.07 + noise(i * 31 + 900)) % 1;
                double angle = i * TAU / 8 + age * 0.06;
                Vec3d pos = mouth.add(side.multiply(Math.cos(angle) * phase * 1.3))
                        .add(vertical.multiply(Math.sin(angle) * phase * 1.3));
                TitanVfxRenderer.pixel(energy, matrix, pos, 0.035 + phase * 0.025, EMBERS[i % 4],
                        charge * (float) (1 - phase), right, up, budget);
            }
            return;
        }
        double desired = TitanFireballGeometry.length(age, speed, range);
        double length = TitanFireballGeometry.clippedLength(context.world(), titan, pose, desired);
        if (length < 0.05) return;
        float alpha = (float) Math.min(1, Math.max(0.2, (duration - age) / 6));
        double flow = (elapsed * speed * 0.28) % 1;
        int samples = lod == 0 ? 46 : lod == 1 ? 32 : 22;
        int lanes = lod == 0 ? 4 : 3;
        // A narrow bright heart and ragged swirling outer flame occupy the same cone as server collisions.
        for (int section = 0; section < samples && budget.remaining > 80; section++) {
            double along = length * (section + flow) / samples;
            double radius = TitanFireballGeometry.radiusAt(along);
            Vec3d axis = mouth.add(forward.multiply(along));
            double n = noise(section * 37 + 400);
            double pulse = 0.85 + Math.sin(elapsed * 0.7 - along * 0.85 + n * TAU) * 0.15;
            for (int lane = 0; lane < lanes; lane++) {
                double angle = lane * TAU / (lanes - 1) + along * 0.5 - elapsed * speed * 0.17 + n * 2;
                double spread = lane == 0 ? 0.10 : 0.28 + noise(section * 37 + lane * 5 + 401) * 0.49;
                Vec3d pos = axis.add(side.multiply(Math.cos(angle) * radius * spread))
                        .add(vertical.multiply(Math.sin(angle) * radius * spread));
                double size = (0.28 + radius * (lane == 0 ? 0.29 : 0.20)) * pulse;
                float opacity = alpha * (lane == 0 ? 0.90f : 0.53f);
                TitanVfxRenderer.flare(energy, matrix, pos, size, section + lane * 19 + (int) (elapsed * 0.5),
                        opacity, right, up, budget);
                if (lane == 0 || (section + lane) % 3 == 0) {
                    Vec3d trail = forward.multiply(0.4 + radius * 0.25).add(vertical.multiply(0.08 + n * 0.15));
                    if (budget.take(1)) TikiVfxRenderer.streak(energy, matrix, pos, trail,
                            0.08 + radius * 0.042, lane == 0 ? EMBERS[3] : EMBERS[1],
                            opacity * 0.67f, right, up);
                }
            }
            // Discrete cinders and thin trails maintain readable flow inside and around the turbulent mantle.
            for (int spark = 0; spark < (lod == 2 ? 1 : 2); spark++) {
                double phase = noise(section * 37 + spark * 7 + 421);
                double angle = phase * TAU + elapsed * 0.045;
                Vec3d pos = axis.add(side.multiply(Math.cos(angle) * radius * (0.55 + phase * 0.33)))
                        .add(vertical.multiply(Math.sin(angle) * radius * (0.55 + phase * 0.33)));
                TitanVfxRenderer.pixel(energy, matrix, pos, 0.035 + phase * 0.085, EMBERS[(section + spark) % 4],
                        alpha * 0.85f, right, up, budget);
                if (phase > 0.55 && budget.take(1)) TikiVfxRenderer.streak(energy, matrix, pos,
                        forward.multiply(0.35 + phase * 0.9).add(vertical.multiply(0.10)),
                        0.04 + phase * 0.04, EMBERS[2], alpha * 0.66f, right, up);
            }
            if (section % 4 == 0) heatArc(energy, matrix, axis, side, vertical, radius * 0.91,
                    elapsed * 0.13 + n * TAU, alpha * 0.14f, right, up, budget);
        }
        TitanVfxRenderer.flare(energy, matrix, mouth.add(forward.multiply(0.20)),
                0.65 + Math.sin(age * 1.7) * 0.08, seed + (int) age, alpha, right, up, budget);
        // A collision terminates the stream and produces an animated hot splash against the wall/floor.
        if (length + 0.1 < desired) impact(energy, matrix, mouth.add(forward.multiply(length)),
                side, vertical, age, TitanFireballGeometry.radiusAt(length), alpha, lod, right, up, budget);
    }

    private void impact(VertexConsumer energy, Matrix4f matrix, Vec3d center, Vec3d side, Vec3d vertical,
            double age, double radius, float alpha, int lod, Vector3f right, Vector3f up,
            TitanVfxRenderer.Budget budget) {
        int count = lod == 0 ? 12 : 7;
        for (int i = 0; i < count; i++) {
            double n = noise(i * 17 + 1200);
            double angle = i * TAU / count + n * 0.5;
            double phase = (age * 0.10 + n) % 1;
            Vec3d pos = center.add(side.multiply(Math.cos(angle) * radius * phase * 0.76))
                    .add(vertical.multiply(Math.sin(angle) * radius * phase * 0.76));
            TitanVfxRenderer.flare(energy, matrix, pos, 0.32 + radius * phase * 0.17,
                    seed + i + (int) age, alpha * (float) (1 - phase) * 0.75f, right, up, budget);
            if (budget.take(1)) TikiVfxRenderer.streak(energy, matrix, pos,
                    side.multiply(Math.cos(angle) * 0.30).add(vertical.multiply(Math.sin(angle) * 0.30)),
                    0.07, EMBERS[3], alpha * (float) (1 - phase), right, up);
        }
    }

    private static void heatArc(VertexConsumer energy, Matrix4f matrix, Vec3d center, Vec3d side,
            Vec3d vertical, double radius, double phase, float alpha, Vector3f right, Vector3f up,
            TitanVfxRenderer.Budget budget) {
        for (int arc = 0; arc < 5; arc++) {
            double angle = phase + arc * 0.20;
            Vec3d pos = center.add(side.multiply(Math.cos(angle) * radius))
                    .add(vertical.multiply(Math.sin(angle) * radius));
            TitanVfxRenderer.pixel(energy, matrix, pos, 0.10 + radius * 0.025, 0xFF6929,
                    alpha * (1 - arc * 0.13f), right, up, budget);
        }
    }

    private double noise(int index) { return TitanVfxRenderer.noise(seed, index); }
}
