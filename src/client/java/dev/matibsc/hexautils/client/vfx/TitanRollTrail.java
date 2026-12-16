package dev.matibsc.hexautils.client.vfx;

import dev.matibsc.hexautils.config.GuardianTikiConfig;
import dev.matibsc.hexautils.entity.TikiSpinWave;
import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import dev.matibsc.hexautils.entity.titan.TitanCombat;
import dev.matibsc.hexautils.entity.titan.TitanWaveGeometry;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayDeque;

/** Guardian DASH wake, using its original meshes and emission parameters along the Titan's physical roll. */
final class TitanRollTrail {
    private static final int MAX_PARTICLES = 240, LIFE = 28;
    private static final double SPACING = 0.9;
    private record Wake(Vec3d position, Vec3d velocity, double birth, double lifetime,
                        double size, double seed, boolean spark) {}

    private final ArrayDeque<Wake> wakes = new ArrayDeque<>();
    private Vec3d previous;
    private long start = Long.MIN_VALUE;
    private double seed;
    private int emission;

    void tick(LimboTitanEntity titan, long now) {
        Vec3d position = titan.getPos();
        if (!titan.isAlive()) { wakes.clear(); previous = position; return; }
        if (start != titan.attackStart()) {
            start = titan.attackStart(); previous = titan.getLerpedPos(0); emission = 0;
            seed = (titan.getUuid().getLeastSignificantBits() ^ start) & 0xFFFF;
        }
        while (!wakes.isEmpty() && now > wakes.peekFirst().birth + LIFE + 1) wakes.removeFirst();
        Vec3d movement = position.subtract(previous);
        double age = titan.attackAge(0);
        if (titan.visualAttack() == TitanCombat.ROLL && age >= TitanWaveGeometry.ROLL_INTRO_TICKS
                && age < titan.attackDuration() && movement.lengthSquared() > 0.0025 && movement.lengthSquared() < 144)
            emit(titan, movement, now);
        previous = position;
    }

    private void emit(LimboTitanEntity titan, Vec3d movement, long now) {
        double speed = movement.length();
        Vec3d forward = movement.normalize();
        Vec3d side = new Vec3d(-forward.z, 0, forward.x);
        side = side.lengthSquared() < 0.001 ? new Vec3d(1, 0, 0) : side.normalize();
        int density = GuardianTikiConfig.get().vfxDensity;
        int samples = Math.min(8, Math.max(1, (int) Math.ceil(speed / SPACING)));
        int perSample = Math.max(3, density / 3);
        for (int sample = 0; sample < samples; sample++) {
            double fraction = (sample + 0.5) / samples;
            Vec3d path = previous.add(movement.multiply(fraction));
            for (int layer = 0; layer < perSample; layer++) {
                int index = emission++;
                double n = TikiSpinWave.variation(seed, index * 5);
                double lateral = (layer % 2 == 0 ? -1 : 1) * (0.22 + n * 0.72);
                double height = switch (index % 7) {
                    case 0, 1, 2, 3 -> 0.20 + n * 0.7;
                    case 4, 5 -> titan.getHeight() * (0.20 + n * 0.29);
                    default -> titan.getHeight() * (0.53 + n * 0.22);
                };
                Vec3d spawn = path.subtract(forward.multiply(titan.getWidth() * 0.35))
                        .add(side.multiply(lateral * titan.getWidth() * 0.55)).add(0, height, 0);
                Vec3d velocity = forward.multiply(-0.04 - Math.min(speed, 4) * 0.015)
                        .add(side.multiply(lateral * 0.055)).add(0, 0.025 + n * 0.075, 0);
                boolean spark = layer == perSample - 1 && (index & 3) == 0;
                wakes.addLast(new Wake(spawn, velocity, now - 1 + fraction,
                        spark ? 16 + n * 6 : LIFE - n * 6,
                        spark ? 0.10 + n * 0.07 : 0.70 + n * 0.44 + Math.min(speed, 4) * 0.09, n * 19, spark));
                if (wakes.size() > MAX_PARTICLES) wakes.removeFirst();
            }
        }
    }

    void render(VertexConsumer energy, VertexConsumer dust, Matrix4f matrix, double now, boolean distant,
            Frustum frustum, Vector3f right, Vector3f up, TitanVfxRenderer.Budget budget) {
        int index = 0;
        for (Wake wake : wakes) {
            if (distant && (index++ & 1) == 1) continue;
            double local = now - wake.birth;
            if (local < 0 || local >= wake.lifetime) continue;
            double life = local / wake.lifetime;
            float alpha = (float) (Math.min(1, local * 2) * Math.clamp((1 - life) / 0.45, 0, 1));
            Vec3d pos = wake.position.add(wake.velocity.multiply(local));
            double size = wake.size * (0.85 + life * 0.4);
            if (frustum != null && !frustum.isVisible(new Box(pos, pos).expand(wake.spark ? wake.size * 4 : size))) continue;
            if (!budget.take(wake.spark ? 1 : 30)) break;
            if (wake.spark) TikiVfxRenderer.streak(energy, matrix, pos, wake.velocity, wake.size,
                    0xFFE4A5, alpha * 0.8f, right, up);
            else TikiVfxRenderer.blockCloud(dust, matrix, pos, size, wake.seed, alpha * 0.92f, right, up);
        }
    }
}
