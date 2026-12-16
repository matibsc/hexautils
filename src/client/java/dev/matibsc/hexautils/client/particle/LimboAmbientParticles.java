package dev.matibsc.hexautils.client.particle;

import dev.matibsc.hexautils.registry.ModFluids;
import dev.matibsc.hexautils.registry.ModParticles;
import dev.matibsc.hexautils.world.limbo.LimboWorldgen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.block.enums.CameraSubmersionType;
import net.minecraft.client.option.ParticlesMode;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;

/** Local atmosphere only: no server ticking, broadcasts, entities or terrain scans. */
public final class LimboAmbientParticles {
    public static final int PARTICLES_PER_TICK = 3;
    public static final int DECREASED_PARTICLES_PER_TICK = 1;
    public static final double HORIZONTAL_RADIUS = 5;
    public static final double VERTICAL_RADIUS = 4;
    private static ClientWorld world;

    private LimboAmbientParticles() { }

    public static void initialize() {
        ParticleFactoryRegistry.getInstance().register(ModParticles.LIMBO_AMBIENT, LimboAmbientParticle.Factory::new);
        ClientTickEvents.END_CLIENT_TICK.register(LimboAmbientParticles::tick);
    }

    private static void tick(MinecraftClient client) {
        world = client.world;
        if (world == null || client.player == null || client.isPaused()
                || !world.getTickManager().shouldTick()
                || !world.getRegistryKey().equals(LimboWorldgen.WORLD_KEY)) return;
        var setting = client.options.getParticles().getValue();
        if (setting == ParticlesMode.MINIMAL) return;
        var camera = client.gameRenderer.getCamera();
        if (!camera.isReady()) return;
        var origin = camera.getPos();
        var random = world.random;
        var cameraFluid = world.getFluidState(BlockPos.ofFloored(origin)).getFluid();
        boolean underwater = camera.getSubmersionType() == CameraSubmersionType.WATER
                && (cameraFluid == ModFluids.LIMBO_WATER || cameraFluid == ModFluids.FLOWING_LIMBO_WATER);
        int budget = setting == ParticlesMode.DECREASED ? DECREASED_PARTICLES_PER_TICK : PARTICLES_PER_TICK;
        int emitted = 0;
        // Bounded local sampling keeps specks near the view, including below the water surface.
        for (int attempt = 0; attempt < budget * 2 && emitted < budget; attempt++) {
            double x = origin.x + (random.nextDouble() - 0.5) * HORIZONTAL_RADIUS * 2;
            double y = origin.y + (random.nextDouble() - 0.5) * VERTICAL_RADIUS * 2;
            double z = origin.z + (random.nextDouble() - 0.5) * HORIZONTAL_RADIUS * 2;
            var position = BlockPos.ofFloored(x, y, z);
            if (world.isOutOfHeightLimit(position) || !world.isChunkLoaded(position.getX() >> 4, position.getZ() >> 4)) continue;
            var state = world.getBlockState(position);
            var fluid = state.getFluidState().getFluid();
            boolean limboWater = fluid == ModFluids.LIMBO_WATER || fluid == ModFluids.FLOWING_LIMBO_WATER;
            if (underwater ? !limboWater : !state.isAir() && !limboWater) continue;
            world.addParticle(ModParticles.LIMBO_AMBIENT, x, y, z, 0, 0, 0);
            emitted++;
        }
    }
}
