package dev.matibsc.hexautils.client.fluid;

import dev.matibsc.hexautils.registry.ModFluids;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;
import net.fabricmc.fabric.api.client.render.fluid.v1.SimpleFluidRenderHandler;
import net.minecraft.client.render.RenderLayer;

public final class LimboFluidRendering {
    public static final int WATER_COLOR = 0xC37BCF;

    private LimboFluidRendering() { }

    public static void initialize() {
        FluidRenderHandlerRegistry.INSTANCE.register(ModFluids.LIMBO_WATER, ModFluids.FLOWING_LIMBO_WATER,
                SimpleFluidRenderHandler.coloredWater(WATER_COLOR));
        BlockRenderLayerMap.INSTANCE.putFluids(RenderLayer.getTranslucent(),
                ModFluids.LIMBO_WATER, ModFluids.FLOWING_LIMBO_WATER);
    }
}
