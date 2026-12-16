package dev.matibsc.hexautils.resurrection;

import dev.matibsc.hexautils.HexaUtils;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.block.enums.NoteBlockInstrument;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;

/** Standalone registrations keep the campfire's block, item and animation renderer together. */
public final class ResurrectionBlocks {
    public static final Identifier ID = Identifier.of(HexaUtils.MOD_ID, "resurrection_campfire");
    public static final ResurrectionCampfireBlock CAMPFIRE = Registry.register(Registries.BLOCK, ID,
            new ResurrectionCampfireBlock(AbstractBlock.Settings.create().strength(3.0f)
                    .sounds(BlockSoundGroup.WOOD).instrument(NoteBlockInstrument.BASS)
                    .nonOpaque().luminance(state -> state.get(ResurrectionCampfireBlock.RITUAL) ? 15 : 12)));
    public static final BlockItem CAMPFIRE_ITEM = Registry.register(Registries.ITEM, ID,
            new BlockItem(CAMPFIRE, new Item.Settings()));
    public static final BlockEntityType<ResurrectionCampfireBlockEntity> CAMPFIRE_ENTITY = Registry.register(
            Registries.BLOCK_ENTITY_TYPE, ID,
            FabricBlockEntityTypeBuilder.create(ResurrectionCampfireBlockEntity::new, CAMPFIRE).build());

    private ResurrectionBlocks() { }
    public static void initialize() { ResurrectionCampfireInteraction.initialize(); }
}
