package dev.matibsc.hexautils.resurrection;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Hand;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.ItemActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/** Physical ritual anchor. All menu and resurrection decisions are delegated to the server. */
public final class ResurrectionCampfireBlock extends BlockWithEntity {
    public static final MapCodec<ResurrectionCampfireBlock> CODEC = createCodec(ResurrectionCampfireBlock::new);
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    public static final BooleanProperty RITUAL = BooleanProperty.of("ritual");
    public static final Identifier SPOON = Identifier.of("hexasafio", "cuchara_de_resurreccion");
    public static final Identifier FORK = Identifier.of("hexasafio", "tenedor_de_resurreccion");
    public static final Identifier WOODEN_SPOON = Identifier.of("hexasafio", "cuchara_de_madera");
    public static final Identifier METAL_FORK = Identifier.of("hexasafio", "tenedor_de_metal");
    // The supplied tent-shaped logs surround an open central cavity. Keep that cavity navigable.
    private static final VoxelShape COLLISION = Block.createCuboidShape(1, 0, 1, 15, 10, 15);
    private static final VoxelShape OUTLINE = Block.createCuboidShape(-36, 0, -36, 60, 77, 60);
    private static Interaction interaction = (player, pos, hand) -> { };

    public ResurrectionCampfireBlock(Settings settings) {
        super(settings);
        setDefaultState(getStateManager().getDefaultState().with(FACING, Direction.NORTH).with(RITUAL, false));
    }

    @Override protected MapCodec<? extends BlockWithEntity> getCodec() { return CODEC; }

    @Override protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING, RITUAL);
    }

    @Override public BlockState getPlacementState(ItemPlacementContext context) {
        return getDefaultState().with(FACING, context.getHorizontalPlayerFacing().getOpposite());
    }

    @Override public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new ResurrectionCampfireBlockEntity(pos, state);
    }

    @Override protected BlockRenderType getRenderType(BlockState state) { return BlockRenderType.ENTITYBLOCK_ANIMATED; }

    @Override protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return OUTLINE;
    }

    @Override protected VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return COLLISION;
    }

    @Override protected ItemActionResult onUseWithItem(ItemStack stack, BlockState state, World world, BlockPos pos,
                                                      PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (!player.isAlive() || player.isSpectator()) return ItemActionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (player instanceof ServerPlayerEntity serverPlayer) interaction.open(serverPlayer, pos, hand);
        return ItemActionResult.success(world.isClient);
    }

    @Override protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        if (!player.isAlive() || player.isSpectator()) return ActionResult.PASS;
        if (player instanceof ServerPlayerEntity serverPlayer) interaction.open(serverPlayer, pos, Hand.MAIN_HAND);
        return ActionResult.success(world.isClient);
    }

    public static boolean isResurrectionTool(ItemStack stack) {
        return ResurrectionItems.isValid(stack);
    }

    public static void setInteraction(Interaction callback) { interaction = java.util.Objects.requireNonNull(callback); }

    static void openFromTool(ServerPlayerEntity player, BlockPos pos, Hand hand) { interaction.open(player, pos, hand); }

    @FunctionalInterface public interface Interaction {
        void open(ServerPlayerEntity player, BlockPos pos, Hand hand);
    }
}
