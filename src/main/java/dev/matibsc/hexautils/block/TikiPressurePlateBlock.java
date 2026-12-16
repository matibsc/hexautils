package dev.matibsc.hexautils.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.BlockSetType;
import net.minecraft.block.PressurePlateBlock;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

/** Only living players press this plate; encounter activation checks their current positions. */
public final class TikiPressurePlateBlock extends PressurePlateBlock {
    public static final MapCodec<PressurePlateBlock> CODEC = createCodec(TikiPressurePlateBlock::new);
    public TikiPressurePlateBlock(Settings settings) { super(BlockSetType.STONE, settings); }
    @Override public MapCodec<PressurePlateBlock> getCodec() { return CODEC; }
    public static Box pressingArea(BlockPos pos) { return BOX.offset(pos); }
    public static boolean isPressing(PlayerEntity player, BlockPos pos) {
        return player.isAlive() && !player.isSpectator() && player.getBoundingBox().intersects(pressingArea(pos));
    }
    @Override protected int getTickRate() { return 2; }
    @Override protected int getRedstoneOutput(World world, BlockPos pos) {
        return world.getEntitiesByClass(PlayerEntity.class, pressingArea(pos), player -> isPressing(player, pos)).isEmpty() ? 0 : 15;
    }
}
