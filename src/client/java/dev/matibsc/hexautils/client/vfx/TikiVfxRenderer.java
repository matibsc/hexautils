package dev.matibsc.hexautils.client.vfx;

import dev.matibsc.hexautils.config.GuardianTikiConfig;
import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import dev.matibsc.hexautils.entity.TikiAttackMotion;
import dev.matibsc.hexautils.entity.TikiCombat;
import dev.matibsc.hexautils.entity.TikiSpinWave;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.render.*;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Box;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;

/** World-space wakes and one-shot sword discharges. Bounded, batched, entirely client-side. */
public final class TikiVfxRenderer {
    private static final int MAX_BOSSES = 8, MAX_TRAIL_PARTICLES = 240;
    private static final int DASH_TRAIL_TICKS = 28, SPIN_PLUME_TICKS = TikiSpinWave.LIFE;
    private static final double TRAIL_SAMPLE_SPACING = 0.9, TAU = Math.PI * 2;
    private static ClientWorld world;
    private static List<GuardianTikiEntity> nearby = List.of();
    private static final Map<UUID, EffectState> effects = new HashMap<>();
    private static int selectionTick;
    // Same energy shader/blend as before, but both faces are visible and effects cannot occlude each other.
    private static final RenderLayer ENERGY_LAYER = RenderLayer.of("hexautils_tiki_energy", VertexFormats.POSITION_COLOR,
            VertexFormat.DrawMode.QUADS, 262144, false, true, RenderLayer.MultiPhaseParameters.builder()
                    .program(RenderPhase.LIGHTNING_PROGRAM).transparency(RenderPhase.LIGHTNING_TRANSPARENCY)
                    .cull(RenderPhase.DISABLE_CULLING).writeMaskState(RenderPhase.COLOR_MASK)
                    .depthTest(RenderPhase.LEQUAL_DEPTH_TEST).target(RenderPhase.WEATHER_TARGET).build(false));
    private static final RenderLayer SMOKE_LAYER = RenderLayer.getDebugQuads();
    private static BufferAllocator energyAllocator, smokeAllocator, fallbackAllocator;
    private static VertexConsumerProvider.Immediate buffers;

    private static final class EffectState {
        long start = Long.MIN_VALUE;
        int reset = -1;
        Vec3d previous;
        double seed;
        int emission;
        final ArrayDeque<Wake> wake = new ArrayDeque<>();
        final ArrayDeque<Sweep> sweeps = new ArrayDeque<>();
    }
    private static final class Sweep {
        final Vec3d origin;
        final long start;
        final double seed, speed, radius, facing;
        final TikiSpinWave geometry;
        double cutoff;
        Sweep(GuardianTikiEntity tiki, double seed) {
            geometry=new TikiSpinWave(tiki);
            origin=geometry.origin;start=geometry.start;this.seed=geometry.seed;
            speed=geometry.speed;radius=geometry.radius;facing=geometry.facing;
            cutoff=tiki.attackDuration();
        }
    }
    private record Wake(Vec3d position, Vec3d velocity, double birth, double lifetime,
                        double size, double seed, boolean spark) {}
    private TikiVfxRenderer() {}

    public static void initialize() {
        // Both consumers remain live while Spin interleaves energy and dust vertices.
        // The world's fallback buffer ends the previous layer when another layer is requested.
        energyAllocator = new BufferAllocator(262144);
        smokeAllocator = new BufferAllocator(262144);
        fallbackAllocator = new BufferAllocator(256);
        var layers = new LinkedHashMap<RenderLayer, BufferAllocator>();
        layers.put(ENERGY_LAYER, energyAllocator);
        layers.put(SMOKE_LAYER, smokeAllocator);
        buffers = VertexConsumerProvider.immediate(layers, fallbackAllocator);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            energyAllocator.close(); smokeAllocator.close(); fallbackAllocator.close();
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world == null || client.player == null) {
                nearby = List.of(); effects.clear(); world = null; return;
            }
            if (world != client.world) { world = client.world; selectionTick = 5; nearby = List.of(); effects.clear(); }
            if (++selectionTick >= 5) {
                selectionTick = 0;
                double range = GuardianTikiConfig.get().vfxRenderDistance;
                nearby = world.getEntitiesByClass(GuardianTikiEntity.class, client.player.getBoundingBox().expand(range),
                        tiki -> !tiki.isRemoved() && tiki.squaredDistanceTo(client.player) <= range * range)
                        .stream().sorted(Comparator.comparingDouble(tiki -> tiki.squaredDistanceTo(client.player))).limit(MAX_BOSSES).toList();
                effects.keySet().removeIf(id -> nearby.stream().noneMatch(tiki -> tiki.getUuid().equals(id)));
            }
            for (var tiki : nearby) recordMotion(tiki);
        });
        WorldRenderEvents.AFTER_ENTITIES.register(TikiVfxRenderer::render);
    }

    private static void recordMotion(GuardianTikiEntity tiki) {
        EffectState state = effects.computeIfAbsent(tiki.getUuid(), id -> new EffectState());
        long now = world.getTime();
        if (state.reset != tiki.animationResetRevision()) {
            state.reset = tiki.animationResetRevision();
            state.wake.clear(); state.sweeps.clear(); state.previous = tiki.getPos();
        }
        if (state.start != tiki.attackStart()) {
            state.start = tiki.attackStart();
            state.previous = tiki.getLerpedPos(0); state.emission = 0;
            state.seed = (tiki.getUuid().getLeastSignificantBits() ^ state.start) & 0xFFFF;
            if (tiki.visualAttack()==TikiCombat.SPIN) {
                state.sweeps.addLast(new Sweep(tiki,state.seed));
                if(state.sweeps.size()>TikiSpinWave.MAX_ACTIVE)state.sweeps.removeFirst();
            }
            // Existing wake survives a new attack. Its particles retain their own world positions.
        }
        while (!state.wake.isEmpty() && now > state.wake.peekFirst().birth + DASH_TRAIL_TICKS + 1) state.wake.removeFirst();
        for(Sweep sweep:state.sweeps)if(sweep.start==tiki.attackStart())sweep.cutoff=Math.min(sweep.cutoff,tiki.attackDuration());
        state.sweeps.removeIf(sweep -> now-sweep.start > TikiAttackMotion.SPIN_SWEEP_END_TICK/sweep.speed+SPIN_PLUME_TICKS);
        Vec3d position = tiki.getPos();
        Vec3d movement = position.subtract(state.previous);
        if (tiki.visualAttack() == TikiCombat.DASH && tiki.attackAge(0) <= tiki.attackDuration() + 1
                && movement.lengthSquared() > 0.0025 && movement.lengthSquared() < 144) {
            emitWake(state, tiki, movement, now);
        }
        state.previous = position;
    }

    private static void emitWake(EffectState state, GuardianTikiEntity tiki, Vec3d movement, long now) {
        double speed = movement.length();
        Vec3d forward = movement.normalize();
        Vec3d side = new Vec3d(-forward.z, 0, forward.x);
        if (side.lengthSquared() < 0.001) side = new Vec3d(1, 0, 0);
        else side = side.normalize();
        int density = GuardianTikiConfig.get().vfxDensity;
        int samples = Math.min(8, Math.max(1, (int) Math.ceil(speed / TRAIL_SAMPLE_SPACING)));
        int perSample = Math.max(3, density / 3);
        for (int sample = 0; sample < samples; sample++) {
            double fraction = (sample + 0.5) / samples;
            Vec3d path = state.previous.add(movement.multiply(fraction));
            for (int layer = 0; layer < perSample; layer++) {
                int index = state.emission++;
                double n = variation(state.seed, index * 5);
                double lateral = (layer % 2 == 0 ? -1 : 1) * (0.22 + n * 0.72);
                // Dense foot wake, body turbulence, then occasional high fragments.
                double height = switch (index % 7) {
                    case 0, 1, 2, 3 -> 0.20 + n * 0.7;
                    case 4, 5 -> tiki.getHeight() * (0.20 + n * 0.29);
                    default -> tiki.getHeight() * (0.53 + n * 0.22);
                };
                Vec3d spawn = path.subtract(forward.multiply(tiki.getWidth() * 0.35))
                        .add(side.multiply(lateral * tiki.getWidth() * 0.55)).add(0, height, 0);
                Vec3d velocity = forward.multiply(-0.04 - Math.min(speed, 4) * 0.015)
                        .add(side.multiply(lateral * 0.055)).add(0, 0.025 + n * 0.075, 0);
                boolean spark = layer == perSample - 1 && (index & 3) == 0;
                state.wake.addLast(new Wake(spawn, velocity, now - 1 + fraction,
                        spark ? 16 + n * 6 : DASH_TRAIL_TICKS - n * 6,
                        spark ? 0.10 + n * 0.07 : 0.70 + n * 0.44 + Math.min(speed, 4) * 0.09, n * 19, spark));
                if (state.wake.size() > MAX_TRAIL_PARTICLES) state.wake.removeFirst();
            }
        }
    }

    private static void render(WorldRenderContext context) {
        if (nearby.isEmpty() || context.world() != world || context.matrixStack() == null) return;
        var config = GuardianTikiConfig.get();
        Vec3d camera = context.camera().getPos();
        Vector3f right = new Vector3f(1, 0, 0).rotate(context.camera().getRotation());
        Vector3f up = new Vector3f(0, 1, 0).rotate(context.camera().getRotation());
        float delta = context.tickCounter().getTickDelta(false);
        var matrices = context.matrixStack();
        matrices.push(); matrices.translate(-camera.x, -camera.y, -camera.z);
        Matrix4f matrix = matrices.peek().getPositionMatrix();
        VertexConsumer energy = buffers.getBuffer(ENERGY_LAYER);
        VertexConsumer smoke = buffers.getBuffer(SMOKE_LAYER);
        for (var tiki : nearby) {
            EffectState state = effects.get(tiki.getUuid());
            double distance = tiki.getPos().squaredDistanceTo(camera);
            if (state == null || tiki.isRemoved() || distance > config.vfxRenderDistance * config.vfxRenderDistance) continue;
            boolean distant = distance > 32 * 32;
            for(Sweep sweep:state.sweeps) {
                double reach=sweep.geometry.reach();
                if (context.frustum() == null || context.frustum().isVisible(new Box(sweep.origin,sweep.origin).expand(reach)))
                    spin(energy, smoke, matrix, sweep, world.getTime()+delta-sweep.start,
                        distant, distant ? 4 : 7, right, up, camera);
            }
            // The wake stays visible after arrival, independently of the boss's current position or animation.
            int index = 0;
            for (Wake wake : state.wake) {
                if (distant && (index++ & 1) == 1) continue;
                double local = world.getTime() + delta - wake.birth;
                if (local < 0 || local >= wake.lifetime) continue;
                double life = local / wake.lifetime;
                float alpha = (float) (Math.min(1, local * 2) * Math.clamp((1-life)/0.45,0,1));
                Vec3d pos = wake.position.add(wake.velocity.multiply(local));
                if (wake.spark) {
                    streak(energy, matrix, pos, wake.velocity, wake.size, 0xFFE4A5, alpha * 0.8f, right, up);
                } else {
                    blockCloud(smoke, matrix, pos, wake.size * (0.85 + life * 0.4), wake.seed,
                            alpha * 0.92f, right, up);
                }
            }
        }
        buffers.draw();
        matrices.pop();
    }

    private static void spin(VertexConsumer energy, VertexConsumer smoke, Matrix4f m, Sweep sweep,
            double age, boolean distant, int segments, Vector3f right, Vector3f up, Vec3d camera) {
        double radius = sweep.radius;
        int count = sweep.geometry.count;
        // Every section is born as the blade reaches its angle. Nothing loops or orbits after emission.
        for (int section = 0; section < count; section++) {
            // LOD omits fronts without changing their indices, birth times or authoritative trajectories.
            if(distant&&(section&1)==1)continue;
            double birth = sweep.geometry.birth(section);
            if(birth>sweep.cutoff)continue;
            double local = age - birth;
            if (local < 0 || local >= SPIN_PLUME_TICKS) continue;
            double n = variation(sweep.seed, section * 13);
            double angle = sweep.facing + TikiAttackMotion.sweepProgress(birth, sweep.speed) * TAU;
            double life = local / SPIN_PLUME_TICKS;
            float alpha = (float) (Math.min(1, local * 2 + 0.3) * Math.clamp((1-life)/0.65,0,1));
            for(int layer=0;layer<3;layer++) {
                var arc=sweep.geometry.arc(section,layer,local);
                crescent(energy,m,arc.center(),arc.radius(),arc.angle(),arc.span(),arc.width(),arc.tiltX(),arc.tiltZ(),
                        alpha*(layer==0 ? 1 : 0.85f),segments,camera,right);
            }
            int sparks = segments > 4 ? 9 : 4;
            for (int spark = 0; spark < sparks; spark++) {
                var pixel=sweep.geometry.spark(section,spark,local);
                pixelSpark(energy,m,pixel.position(),pixel.velocity(),pixel.size(),pixel.color(),alpha,right,up);
            }
            if((section&1)==0) {
                Vec3d dust=sweep.origin.add(Math.cos(angle)*radius*0.8,0.18+local*0.045,Math.sin(angle)*radius*0.8)
                        .add(TikiAttackMotion.spinVelocity(angle,0.09,0.02,0).multiply(local));
                blockCloud(smoke,m,dust,0.25+life*0.32,n*17,alpha*0.55f,right,up);
            }
        }
    }

    private static void crescent(VertexConsumer v, Matrix4f m, Vec3d center, double radius, double angle,
            double arc, double width, double tiltX, double tiltZ, float alpha, int segments, Vec3d camera, Vector3f right) {
        // Same world-space arc, trajectory and timing. Only the silhouette becomes stepped pixel columns.
        // Three merged color runs per column keep the geometry small; there are no gradient vertices.
        int columns = segments * 2;
        double pixel = Math.max(0.035, width / 4), halfLength = radius * arc / columns * 0.51;
        Vec3d cameraRight = new Vec3d(right.x, right.y, right.z);
        for (int i = 0; i < columns; i++) {
            double t = (i + 0.5) / columns, a = angle + (t - 0.5) * arc;
            int height = Math.max(1, (int)Math.ceil(Math.sin(t * Math.PI) * 4));
            Vec3d p = arcPoint(center, a, radius, tiltX, tiltZ);
            Vec3d tangent = arcTangent(a, tiltX, tiltZ).normalize();
            Vec3d side = TikiAttackMotion.ribbonSide(tangent, camera.subtract(p), cameraRight);
            pixelQuad(v, m, p, tangent.multiply(halfLength), side.multiply(height * pixel), 0xFF9D24, alpha);
            pixelQuad(v, m, p.add(camera.subtract(p).normalize().multiply(0.002)), tangent.multiply(halfLength),
                    side.multiply(Math.max(1, height - 1) * pixel), 0xFFDF27, alpha);
            if (height >= 3) pixelQuad(v, m, p.add(camera.subtract(p).normalize().multiply(0.004)),
                    tangent.multiply(halfLength), side.multiply(pixel), 0xFFFFD7, alpha);
        }
    }
    private static void pixelQuad(VertexConsumer v, Matrix4f m, Vec3d p, Vec3d half, Vec3d side, int color, float alpha) {
        vertex(v,m,p.subtract(half).subtract(side),color,alpha);
        vertex(v,m,p.add(half).subtract(side),color,alpha);
        vertex(v,m,p.add(half).add(side),color,alpha);
        vertex(v,m,p.subtract(half).add(side),color,alpha);
    }
    private static void pixelSpark(VertexConsumer v, Matrix4f m, Vec3d p, Vec3d velocity, double size,
            int color, float alpha, Vector3f cameraRight, Vector3f cameraUp) {
        Vec3d right=new Vec3d(cameraRight.x,cameraRight.y,cameraRight.z), up=new Vec3d(cameraUp.x,cameraUp.y,cameraUp.z);
        double x=velocity.dotProduct(right), y=velocity.dotProduct(up), length=Math.hypot(x,y);
        if (length < 0.0001) { x=0; y=1; length=1; }
        Vec3d forward=right.multiply(x/length).add(up.multiply(y/length));
        Vec3d side=right.multiply(-y/length).add(up.multiply(x/length));
        pixelQuad(v,m,p,forward.multiply(size*2.5),side.multiply(size),color,alpha);
        pixelQuad(v,m,p.add(forward.multiply(size*2.5)),forward.multiply(size),side.multiply(size*0.5),0xFFFFD7,alpha);
    }
    private record CloudRect(double left, double top, double right, double bottom, int color) {}
    // Pixel silhouettes with holes and blocky highlights, merged into row runs once at startup.
    private static final List<List<CloudRect>> CLOUDS=List.of(
            cloud("     ##       ","   #####   #  ","  ###  ##     "," ###    ##    ","###     ###   ","############  "," ++++++++++++ ","    ++++++++  "),
            cloud("       ##     ","     ####     ","    #####     ","   ### ###    ","  ###   ###   ","############# "," ++++++++++++ ","    +++++++   "),
            cloud("  #           ","     ###      ","   ######     ","  ##   ###    "," ###    ####  ","############# "," ++++++++++++ ","  ++++++++    "));
    private static List<CloudRect> cloud(String... rows) {
        var rectangles=new ArrayList<CloudRect>();
        int width=Arrays.stream(rows).mapToInt(String::length).max().orElseThrow();
        for(int row=0;row<rows.length;row++) {
            String line=rows[row];
            for(int x=0;x<line.length();) {
                char cell=line.charAt(x); int end=x+1;
                while(end<line.length()&&line.charAt(end)==cell)end++;
                if(cell!=' ')rectangles.add(new CloudRect((2d*x-width)/width,(rows.length-2d*row)/width,
                        (2d*end-width)/width,(rows.length-2d*(row+1))/width,cell=='+'?0xD8C3A0:0xF3E6CC));
                x=end;
            }
        }
        return List.copyOf(rectangles);
    }
    static void blockCloud(VertexConsumer v, Matrix4f m, Vec3d pos, double size, double seed,
            float alpha, Vector3f right, Vector3f up) {
        for(CloudRect rect:CLOUDS.get(Math.floorMod((int)(seed*7),CLOUDS.size()))) {
            vertex(v,m,billboard(pos,right,up,rect.left*size,rect.bottom*size),rect.color,alpha);
            vertex(v,m,billboard(pos,right,up,rect.right*size,rect.bottom*size),rect.color,alpha);
            vertex(v,m,billboard(pos,right,up,rect.right*size,rect.top*size),rect.color,alpha);
            vertex(v,m,billboard(pos,right,up,rect.left*size,rect.top*size),rect.color,alpha);
        }
    }
    private static Vec3d billboard(Vec3d p, Vector3f right, Vector3f up, double x, double y) {
        return p.add(right.x*x+up.x*y,right.y*x+up.y*y,right.z*x+up.z*y);
    }
    static void streak(VertexConsumer v, Matrix4f m, Vec3d p, Vec3d velocity, double width,
            int color, float alpha, Vector3f cameraRight, Vector3f cameraUp) {
        Vec3d right=new Vec3d(cameraRight.x,cameraRight.y,cameraRight.z), up=new Vec3d(cameraUp.x,cameraUp.y,cameraUp.z);
        double x=velocity.dotProduct(right), y=velocity.dotProduct(up), length=Math.hypot(x,y);
        if (length < 0.0001) { x=0; y=1; length=1; }
        Vec3d half = right.multiply(x/length).add(up.multiply(y/length)).multiply(width*3.5);
        Vec3d side = right.multiply(-y/length).add(up.multiply(x/length)).multiply(width);
        vertex(v,m,p.subtract(half).subtract(side),color,0);
        vertex(v,m,p.add(half).subtract(side),color,alpha);
        vertex(v,m,p.add(half).add(side),color,alpha);
        vertex(v,m,p.subtract(half).add(side),color,0);
    }
    private static double variation(double seed, int index) {
        return TikiSpinWave.variation(seed,index);
    }
    private static Vec3d arcPoint(Vec3d p, double angle, double radius, double tiltX, double tiltZ) {
        double x=Math.cos(angle)*radius, z=Math.sin(angle)*radius;
        return p.add(x,x*tiltX+z*tiltZ,z);
    }
    private static Vec3d arcTangent(double angle, double tiltX, double tiltZ) {
        return new Vec3d(-Math.sin(angle),-Math.sin(angle)*tiltX+Math.cos(angle)*tiltZ,Math.cos(angle));
    }
    private static void vertex(VertexConsumer v, Matrix4f m, Vec3d p, int color, float alpha) {
        v.vertex(m,(float)p.x,(float)p.y,(float)p.z).color(color>>16&255,color>>8&255,color&255,(int)(255*Math.clamp(alpha,0,1)));
    }
}
