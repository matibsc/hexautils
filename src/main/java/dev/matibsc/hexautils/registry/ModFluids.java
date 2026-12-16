package dev.matibsc.hexautils.registry;

import dev.matibsc.hexautils.HexaUtils;
import dev.matibsc.hexautils.fluid.LimboWaterBlock;
import dev.matibsc.hexautils.fluid.LimboWaterFluid;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.FlowableFluid;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class ModFluids {
    public static final FlowableFluid LIMBO_WATER = Registry.register(Registries.FLUID,
            Identifier.of(HexaUtils.MOD_ID, "limbo_water"), new LimboWaterFluid.Still());
    public static final FlowableFluid FLOWING_LIMBO_WATER = Registry.register(Registries.FLUID,
            Identifier.of(HexaUtils.MOD_ID, "flowing_limbo_water"), new LimboWaterFluid.Flowing());
    public static final LimboWaterBlock LIMBO_WATER_BLOCK = Registry.register(Registries.BLOCK,
            Identifier.of(HexaUtils.MOD_ID, "limbo_water"),
            new LimboWaterBlock(LIMBO_WATER, AbstractBlock.Settings.copy(Blocks.WATER)));

    private ModFluids() { }
    public static void initialize() { }
}
