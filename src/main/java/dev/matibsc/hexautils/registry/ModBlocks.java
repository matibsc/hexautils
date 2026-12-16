package dev.matibsc.hexautils.registry;

import dev.matibsc.hexautils.HexaUtils;
import dev.matibsc.hexautils.block.TikiPressurePlateBlock;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class ModBlocks {
    public static final TikiPressurePlateBlock TIKI_PRESSURE_PLATE = Registry.register(Registries.BLOCK,
            Identifier.of(HexaUtils.MOD_ID, "tiki_pressure_plate"),
            new TikiPressurePlateBlock(AbstractBlock.Settings.copy(Blocks.STONE_PRESSURE_PLATE)));
    private ModBlocks() { }
    public static void initialize() { }
}
