package dev.matibsc.hexautils.client.vfx;

import dev.matibsc.hexautils.config.GuardianTikiConfig;
import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import dev.matibsc.hexautils.entity.titan.TitanFireballGeometry;
import dev.matibsc.hexautils.entity.titan.TitanWaveGeometry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.*;

/** Deterministic pixel meshes follow the authoritative wave; ten visual shards use local collision only. */
public final class TitanVfxRenderer {
    private static final byte PUNCH = 2, JUMP = 3, FIREBALL = 4;
    private static final int MAX_BOSSES = 4, MAX_QUADS = 24000, MAX_SHARDS = 10, SHARD_LIFE = 80;
    private static final double TAU = Math.PI * 2;
    private static final int[] HOT_COLORS = {0xF22A08, 0xFF4E08, 0xFF8C0C, 0xFFBC27, 0xFFECA3};
    private static final RenderLayer ENERGY = RenderLayer.of("hexautils_titan_energy", VertexFormats.POSITION_COLOR,
            VertexFormat.DrawMode.QUADS, 524288, false, true, RenderLayer.MultiPhaseParameters.builder()
                    .program(RenderPhase.LIGHTNING_PROGRAM).transparency(RenderPhase.LIGHTNING_TRANSPARENCY)
                    .cull(RenderPhase.DISABLE_CULLING).writeMaskState(RenderPhase.COLOR_MASK)
                    .depthTest(RenderPhase.LEQUAL_DEPTH_TEST).target(RenderPhase.WEATHER_TARGET).build(false));
    private static final RenderLayer DUST = RenderLayer.getDebugQuads();
    private static BufferAllocator energyAllocator, dustAllocator, fallbackAllocator;
    private static VertexConsumerProvider.Immediate buffers;
    private static ClientWorld world;
    private static int selectionTicks;
    private static List<LimboTitanEntity> nearby = List.of();
    private static final Map<UUID, EffectState> effects = new HashMap<>();

    private static final class EffectState {
        int revision = -1;
        Wave wave;
        TitanFireballVfx fireball;
        final TitanRollTrail rollTrail = new TitanRollTrail();
        final List<Shard> shards = new ArrayList<>(MAX_SHARDS);
        boolean shardsSpawned;
    }

    private record Wave(byte kind, Vec3d origin, float yaw, int seed, long start, double speed, double range,
                        double impact, double end) {
        Wave(LimboTitanEntity titan) {
            this(titan.visualAttack(), titan.attackOrigin(), titan.attackYaw(), titan.attackSeed(), titan.attackStart(),
                    titan.attackSpeed(), titan.attackRadius(),
                    titan.visualAttack() == PUNCH ? TitanWaveGeometry.PUNCH_IMPACT_TICK : TitanWaveGeometry.JUMP_IMPACT_TICK,
                    (titan.visualAttack() == PUNCH ? TitanWaveGeometry.PUNCH_IMPACT_TICK : TitanWaveGeometry.JUMP_IMPACT_TICK)
                            + titan.attackRadius() / Math.max(0.01, titan.attackSpeed()));
        }
        double radius(double age) { return TitanWaveGeometry.radius(kind, age, speed, range); }
        double edge(double radius, double angle) { return TitanWaveGeometry.edgeRadius(kind, radius, angle, seed); }
        Vec3d direction(double angle) { return TitanWaveGeometry.direction(yaw, angle); }
        double noise(int index) { return TitanVfxRenderer.noise(seed, index); }
    }

    private static final class Shard {
        Vec3d previous, position, velocity;
        final double size, spin;
        final int phase;
        int age;
        boolean removed;
        Shard(Wave wave, int index) {
            double angle = wave.noise(index * 19 + 2) * TAU;
            Vec3d outward = new Vec3d(Math.cos(angle), 0, Math.sin(angle));
            position = wave.origin.add(outward.multiply(0.7 + wave.noise(index * 19 + 3) * 1.8))
                    .add(0, 1.4 + wave.noise(index * 19 + 4) * 1.5, 0);
            previous = position;
            velocity = outward.multiply(0.19 + wave.noise(index * 19 + 5) * 0.46)
                    .add(0, 0.63 + wave.noise(index * 19 + 6) * 0.62, 0);
            size = 0.22 + wave.noise(index * 19 + 7) * 0.37;
            spin = 5 + wave.noise(index * 19 + 8) * 10;
            phase = index * 53;
        }
        void tick(ClientWorld clientWorld) {
            previous = position;
            velocity = velocity.add(0, -0.045, 0).multiply(0.991);
            // Short swept steps prevent fast fragments tunnelling through floors or thin walls.
            int steps = Math.max(1, (int) Math.ceil(velocity.length() / 0.24));
            Vec3d step = velocity.multiply(1d / steps);
            for (int sample = 0; sample < steps; sample++) {
                Vec3d next = position.add(step);
                Box box = new Box(next.x - size * 0.45, next.y - size * 0.45, next.z - size * 0.45,
                        next.x + size * 0.45, next.y + size * 0.45, next.z + size * 0.45);
                if (clientWorld.getBlockCollisions(null, box).iterator().hasNext()) { removed = true; break; }
                position = next;
            }
            if (++age >= SHARD_LIFE) removed = true;
        }
    }

    private record Pixel(double left, double bottom, double right, double top, int heat) {}
    private static final List<List<Pixel>> FLARES = List.of(
            pixels("   1    ", "  12 1  ", " 12321  ", "1234321 ", "2345432 ", " 34543  ", "  232   "),
            pixels("  1  1  ", " 121 21 ", "1232321 ", " 345321 ", "2345432 ", " 23432  ", "  121   "),
            pixels("     1  ", " 1  121 ", " 212321 ", "1234321 ", "234543  ", " 34543  ", "  232   "));

    private TitanVfxRenderer() {}

    public static void initialize() {
        energyAllocator = new BufferAllocator(524288);
        dustAllocator = new BufferAllocator(262144);
        fallbackAllocator = new BufferAllocator(256);
        var layers = new LinkedHashMap<RenderLayer, BufferAllocator>();
        layers.put(ENERGY, energyAllocator); layers.put(DUST, dustAllocator);
        buffers = VertexConsumerProvider.immediate(layers, fallbackAllocator);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            energyAllocator.close(); dustAllocator.close(); fallbackAllocator.close();
        });
        ClientTickEvents.END_CLIENT_TICK.register(TitanVfxRenderer::tick);
        WorldRenderEvents.AFTER_ENTITIES.register(TitanVfxRenderer::render);
    }

    private static void tick(MinecraftClient client) {
        if (client.world == null || client.player == null) { clear(); return; }
        if (world != client.world) { clear(); world = client.world; selectionTicks = 5; }
        double range = GuardianTikiConfig.get().vfxRenderDistance;
        if (++selectionTicks >= 5) {
            selectionTicks = 0;
            nearby = world.getEntitiesByClass(LimboTitanEntity.class,
                            client.player.getBoundingBox().expand(range + TitanFireballGeometry.MAX_RANGE),
                            titan -> !titan.isRemoved() && withinSelectionRange(titan, client, range))
                    .stream().sorted(Comparator.comparingDouble(titan -> titan.squaredDistanceTo(client.player)))
                    .limit(MAX_BOSSES).toList();
            effects.keySet().removeIf(id -> nearby.stream().noneMatch(titan -> titan.getUuid().equals(id)));
        }
        for (var titan : nearby) {
            EffectState state = effects.computeIfAbsent(titan.getUuid(), id -> new EffectState());
            state.rollTrail.tick(titan, world.getTime());
            if (state.revision != titan.attackRevision()) {
                state.revision = titan.attackRevision(); state.wave = null; state.fireball = null;
                state.shards.clear(); state.shardsSpawned = false;
                if (titan.visualAttack() == PUNCH || titan.visualAttack() == JUMP) state.wave = new Wave(titan);
                else if (titan.visualAttack() == FIREBALL) state.fireball = new TitanFireballVfx(titan);
            }
            if (state.fireball != null && (!titan.isAlive() || !state.fireball.alive(world.getTime())))
                state.fireball = null;
            if (state.wave == null) continue;
            double age = world.getTime() - state.wave.start;
            boolean bornNow = false;
            if (state.wave.kind == JUMP && !state.shardsSpawned && age >= state.wave.impact) {
                state.shardsSpawned = true;
                int elapsed = (int) Math.floor(age - state.wave.impact);
                if (elapsed < SHARD_LIFE) {
                    for (int shard = 0; shard < MAX_SHARDS; shard++) {
                        Shard debris = new Shard(state.wave, shard);
                        // A client starting to track mid-attack sees the same deterministic trajectory and collisions.
                        for (int tick = 0; tick < elapsed && !debris.removed; tick++) debris.tick(world);
                        if (!debris.removed) state.shards.add(debris);
                    }
                    bornNow = true;
                }
            }
            if (!bornNow) for (Shard debris : state.shards) debris.tick(world);
            state.shards.removeIf(debris -> debris.removed);
            if (age > state.wave.end + SHARD_LIFE) state.wave = null;
        }
    }

    private static boolean withinSelectionRange(LimboTitanEntity titan, MinecraftClient client, double range) {
        // A long breath can reach a nearby observer while its source lies beyond the usual VFX distance.
        if (titan.visualAttack() == FIREBALL && titan.attackAge(0) < titan.attackDuration())
            range += titan.attackRadius();
        return titan.squaredDistanceTo(client.player) <= range * range;
    }

    private static void clear() { world = null; selectionTicks = 0; nearby = List.of(); effects.clear(); }

    private static void render(WorldRenderContext context) {
        if (world == null || world != context.world() || nearby.isEmpty() || context.matrixStack() == null) return;
        Vec3d camera = context.camera().getPos();
        Vector3f right = new Vector3f(1, 0, 0).rotate(context.camera().getRotation());
        Vector3f up = new Vector3f(0, 1, 0).rotate(context.camera().getRotation());
        float delta = context.tickCounter().getTickDelta(false);
        MatrixStack matrices = context.matrixStack();
        matrices.push(); matrices.translate(-camera.x, -camera.y, -camera.z);
        Matrix4f matrix = matrices.peek().getPositionMatrix();
        VertexConsumer energy = buffers.getBuffer(ENERGY), dust = buffers.getBuffer(DUST);
        Budget total = new Budget(MAX_QUADS);
        for (LimboTitanEntity titan : nearby) {
            EffectState state = effects.get(titan.getUuid());
            if (state == null || titan.isRemoved()) continue;
            Budget trailBudget = new Budget(Math.min(total.remaining, 7200));
            state.rollTrail.render(energy, dust, matrix, world.getTime() + delta,
                    titan.squaredDistanceTo(camera) > 32 * 32, context.frustum(), right, up, trailBudget);
            total.remaining -= trailBudget.used;
            if (total.remaining <= 0) break;
            if (state.fireball != null) {
                Budget fireBudget = new Budget(Math.min(total.remaining, 10000));
                state.fireball.render(context, titan, energy, matrix, camera, right, up, delta, fireBudget);
                total.remaining -= fireBudget.used;
                if (total.remaining <= 0) break;
            }
            if (state.wave == null) continue;
            Wave wave = state.wave;
            double distance = camera.squaredDistanceTo(wave.origin);
            double renderDistance = GuardianTikiConfig.get().vfxRenderDistance + wave.range;
            if (distance > renderDistance * renderDistance || context.frustum() != null
                    && !context.frustum().isVisible(new Box(wave.origin, wave.origin).expand(wave.range + 5, 24, wave.range + 5))) continue;
            double age = world.getTime() + delta - wave.start;
            Budget waveBudget = new Budget(Math.min(total.remaining, 10000));
            if (age >= wave.impact && age < wave.end + 14) {
                int lod = distance > 60 * 60 ? 2 : distance > 32 * 32 ? 1 : 0;
                wave(energy, dust, matrix, wave, age, lod, right, up, waveBudget);
                total.remaining -= waveBudget.used;
            }
            if (!state.shards.isEmpty()) renderShards(context, matrices, state.shards, delta);
            if (total.remaining <= 0) break;
        }
        buffers.draw(); matrices.pop();
    }

    private static void wave(VertexConsumer energy, VertexConsumer dust, Matrix4f matrix, Wave wave,
            double age, int lod, Vector3f right, Vector3f up, Budget budget) {
        double elapsed = age - wave.impact;
        double radius = wave.radius(age);
        if (radius <= 0.01) return;
        float opacity = (float) Math.clamp((wave.end + 14 - age) / 14, 0, 1);
        int desired = wave.kind == PUNCH ? (lod == 0 ? 42 : lod == 1 ? 28 : 18) : (lod == 0 ? 72 : lod == 1 ? 48 : 28);
        int count = Math.max(8, Math.min(desired, budget.remaining / 130));
        double span = wave.kind == PUNCH ? TitanWaveGeometry.HALF_ANGLE * 2 : TAU;
        // The radius and jagged edge are exactly the server's collision front. Turbulence stays within that sector.
        for (int section = 0; section < count; section++) {
            double n = wave.noise(section * 41 + 11);
            double angle = -span * 0.5 + span * (section + 0.25 + n * 0.5) / count;
            Vec3d outward = wave.direction(angle);
            double edge = wave.edge(radius, angle);
            double pulse = 0.75 + 0.25 * Math.sin(elapsed * 0.65 + section * 1.7);
            // Three uneven heights keep the explosive front readable from above, on foot and behind the boss.
            for (int layer = 0; layer < (lod == 2 ? 2 : 3); layer++) {
                double noise = wave.noise(section * 41 + layer * 7 + 12);
                double lag = layer * (0.40 + noise * 0.5);
                double height = 0.35 + layer * (0.72 + noise * 0.48) + Math.sin(angle * 11 + elapsed * 0.25) * 0.18;
                Vec3d pos = wave.origin.add(outward.multiply(Math.max(0.05, edge - lag))).add(0, height, 0);
                double size = (0.53 + noise * 0.82) * pulse * (layer == 0 ? 1.12 : 0.92);
                float alpha = opacity * (layer == 0 ? 0.94f : 0.74f);
                flare(energy, matrix, pos, size, section + layer * 37, alpha, right, up, budget);
                if ((section + layer) % 3 == 0 && budget.take(1))
                    TikiVfxRenderer.streak(energy, matrix, pos.add(0, 0.22, 0), outward.multiply(0.32)
                                    .add(0, 0.24 + noise * 0.22, 0), 0.09 + noise * 0.075,
                            HOT_COLORS[layer == 0 ? 4 : 2], alpha, right, up);
            }
            if (section % (lod == 0 ? 2 : 3) == 0 && budget.take(30)) {
                Vec3d plume = wave.origin.add(outward.multiply(Math.max(0.1, edge - 1.1 - n)))
                        .add(0, 0.5 + n * 1.7, 0);
                // This is the original Guardian DASH pixel silhouette, including its holes and block highlights.
                TikiVfxRenderer.blockCloud(dust, matrix, plume, 0.78 + n * 0.97, n * 13,
                        opacity * (float) (0.52 + n * 0.18), right, up);
            }
            // Fragment trails fill the sector behind its front, rather than resembling an evenly spaced outline.
            int sparks = lod == 0 ? 3 : 2;
            for (int spark = 0; spark < sparks; spark++) {
                double randomness = wave.noise(section * 41 + spark * 3 + 24);
                double trailAge = 1.5 + randomness * Math.min(12, elapsed);
                double earlier = wave.radius(age - trailAge);
                if (earlier <= 0.01) continue;
                double trail = wave.edge(earlier, angle);
                Vec3d pos = wave.origin.add(outward.multiply(trail))
                        .add(0, 0.2 + randomness * 2.6 + trailAge * 0.055, 0);
                Vec3d speed = outward.multiply(0.17 + randomness * 0.18).add(0, 0.05 + randomness * 0.1, 0);
                pixel(energy, matrix, pos, 0.045 + randomness * 0.075,
                        HOT_COLORS[(section + spark) % 4], opacity * 0.87f, right, up, budget);
                if (randomness > 0.70 && budget.take(1))
                    TikiVfxRenderer.streak(energy, matrix, pos, speed, 0.075, HOT_COLORS[3], opacity * 0.7f, right, up);
            }
            if (section % 3 == 0) {
                // Each little detonation stays at the ground point reached by an earlier authoritative front.
                double period = 9 + n * 7;
                double detonationBirth = Math.floor((elapsed + n * period) / period) * period - n * period;
                double local = elapsed - detonationBirth;
                double bornRadius = wave.radius(wave.impact + detonationBirth);
                if (detonationBirth >= 0 && local < 9 && bornRadius > 0.2) {
                    Vec3d bloom = wave.origin.add(outward.multiply(wave.edge(bornRadius, angle)))
                            .add(0, 0.35 + local * 0.12, 0);
                    float bloomAlpha = opacity * (float) (Math.min(1, local * 1.8) * (1 - local / 9));
                    flare(energy, matrix, bloom, (0.7 + n * 0.5) * (0.6 + local * 0.13),
                            section + (int) detonationBirth, bloomAlpha, right, up, budget);
                }
            }
        }
        if (wave.kind == JUMP) {
            secondary(energy, matrix, wave, age, count / 2, 6, opacity * 0.53f, right, up, budget);
            secondary(energy, matrix, wave, age, count / 3, 11, opacity * 0.36f, right, up, budget);
        }
        if (elapsed < 9) {
            float flash = opacity * (float) Math.pow(1 - elapsed / 9, 1.25);
            flare(energy, matrix, wave.origin.add(0, 1.45, 0), 3.1 + elapsed * 0.23, wave.seed, flash, right, up, budget);
            for (int flashLayer = 0; flashLayer < 5; flashLayer++) {
                double angle = wave.kind == PUNCH ? -span * 0.4 + span * flashLayer * 0.2 : flashLayer * TAU / 5;
                Vec3d direction = wave.direction(angle);
                if (budget.take(1)) TikiVfxRenderer.streak(energy, matrix,
                        wave.origin.add(direction.multiply(0.9 + elapsed * 0.28)).add(0, 0.9 + flashLayer * 0.27, 0),
                        direction.add(0, 0.12, 0), 0.30 + flash * 0.28,
                        flashLayer % 2 == 0 ? HOT_COLORS[4] : HOT_COLORS[2], flash, right, up);
            }
        }
    }

    private static void secondary(VertexConsumer vertices, Matrix4f matrix, Wave wave, double age, int count,
            int lag, float opacity, Vector3f right, Vector3f up, Budget budget) {
        double radius = wave.radius(age - lag);
        if (radius < 1) return;
        for (int section = 0; section < count; section++) {
            double n = wave.noise(section * 27 + lag * 19);
            double angle = TAU * (section + n * 0.6) / count;
            double edge = wave.edge(radius, angle);
            Vec3d pos = wave.origin.add(wave.direction(angle).multiply(edge))
                    .add(0, 0.18 + n * 0.65 + (lag == 6 ? 0 : 0.3), 0);
            flare(vertices, matrix, pos, 0.3 + n * 0.58, section + lag * 53, opacity, right, up, budget);
        }
    }

    private static void renderShards(WorldRenderContext context, MatrixStack matrices, List<Shard> shards, float delta) {
        if (context.consumers() == null) return;
        for (Shard shard : shards) {
            Vec3d pos = shard.previous.lerp(shard.position, delta);
            if (context.frustum() != null && !context.frustum().isVisible(new Box(pos, pos).expand(shard.size))) continue;
            matrices.push(); matrices.translate(pos.x, pos.y, pos.z);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees((float) ((shard.age + delta) * shard.spin + shard.phase)));
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((float) ((shard.age + delta) * shard.spin * 0.63)));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((float) ((shard.age + delta) * shard.spin * 0.37)));
            matrices.scale((float) shard.size, (float) shard.size, (float) shard.size);
            matrices.translate(-0.5, -0.5, -0.5);
            MinecraftClient.getInstance().getBlockRenderManager().renderBlockAsEntity(Blocks.OBSIDIAN.getDefaultState(),
                    matrices, context.consumers(), LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);
            matrices.pop();
        }
    }

    private static List<Pixel> pixels(String... rows) {
        var pixels = new ArrayList<Pixel>();
        for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length();) {
            char heat = rows[y].charAt(x); int end = x + 1;
            while (end < rows[y].length() && rows[y].charAt(end) == heat) end++;
            if (heat != ' ') pixels.add(new Pixel((x - 4d) / 4, (rows.length - y - 1d) / 4 - 0.6,
                    (end - 4d) / 4, (rows.length - y) / 4d - 0.6, heat - '1'));
            x = end;
        }
        return List.copyOf(pixels);
    }

    static void flare(VertexConsumer vertices, Matrix4f matrix, Vec3d center, double size, int seed,
            float alpha, Vector3f right, Vector3f up, Budget budget) {
        List<Pixel> pixels = FLARES.get(Math.floorMod(seed, FLARES.size()));
        if (!budget.take(pixels.size())) return;
        for (Pixel p : pixels) billboardQuad(vertices, matrix, center, right, up,
                p.left * size, p.bottom * size, p.right * size, p.top * size, HOT_COLORS[p.heat], alpha);
    }

    static void pixel(VertexConsumer vertices, Matrix4f matrix, Vec3d center, double size, int color,
            float alpha, Vector3f right, Vector3f up, Budget budget) {
        if (!budget.take(1)) return;
        billboardQuad(vertices, matrix, center, right, up, -size, -size, size, size, color, alpha);
    }

    private static void billboardQuad(VertexConsumer vertices, Matrix4f matrix, Vec3d center, Vector3f right,
            Vector3f up, double left, double bottom, double rightEdge, double top, int color, float alpha) {
        billboardVertex(vertices, matrix, center, right, up, left, bottom, color, alpha);
        billboardVertex(vertices, matrix, center, right, up, rightEdge, bottom, color, alpha);
        billboardVertex(vertices, matrix, center, right, up, rightEdge, top, color, alpha);
        billboardVertex(vertices, matrix, center, right, up, left, top, color, alpha);
    }

    private static void billboardVertex(VertexConsumer vertices, Matrix4f matrix, Vec3d center, Vector3f right,
            Vector3f up, double x, double y, int color, float alpha) {
        vertices.vertex(matrix, (float) (center.x + right.x * x + up.x * y),
                        (float) (center.y + right.y * x + up.y * y), (float) (center.z + right.z * x + up.z * y))
                .color(color >> 16 & 255, color >> 8 & 255, color & 255, (int) (255 * Math.clamp(alpha, 0, 1)));
    }

    static double noise(int seed, int index) {
        int bits = seed ^ index * 0x9E3779B9;
        bits ^= bits >>> 16; bits *= 0x7FEB352D; bits ^= bits >>> 15; bits *= 0x846CA68B; bits ^= bits >>> 16;
        return (bits & 0xFFFFFF) / (double) 0x1000000;
    }

    static final class Budget {
        int remaining, used;
        Budget(int maximum) { remaining = maximum; }
        boolean take(int quads) {
            if (quads > remaining) return false;
            remaining -= quads; used += quads; return true;
        }
    }
}
