package dev.matibsc.hexautils.resurrection;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.util.math.BlockPos;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/** The vanilla block state persists and synchronizes its animation mode to every tracking client. */
public final class ResurrectionCampfireBlockEntity extends BlockEntity implements GeoBlockEntity {
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation REVIVE = RawAnimation.begin().thenLoop("revive");
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);

    public ResurrectionCampfireBlockEntity(BlockPos pos, BlockState state) {
        super(ResurrectionBlocks.CAMPFIRE_ENTITY, pos, state);
    }

    public boolean isRitualActive() {
        return getCachedState().contains(ResurrectionCampfireBlock.RITUAL)
                && getCachedState().get(ResurrectionCampfireBlock.RITUAL);
    }

    /** Server only: block-state packets also cover players who begin tracking a ritual late. */
    public void setRitualActive(boolean active) {
        if (world == null || world.isClient || !(world.getBlockState(pos).getBlock() instanceof ResurrectionCampfireBlock)) return;
        BlockState state = world.getBlockState(pos);
        if (state.get(ResurrectionCampfireBlock.RITUAL) != active) {
            world.setBlockState(pos, state.with(ResurrectionCampfireBlock.RITUAL, active), Block.NOTIFY_ALL);
            markDirty();
        }
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<ResurrectionCampfireBlockEntity>(this, "fire", 3,
                state -> state.setAndContinue(isRitualActive() ? REVIVE : IDLE)));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }
}
