package dev.matibsc.hexautils.entity;

import dev.matibsc.hexautils.config.GrimReaperConfig;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Ordinary server-authoritative hostile melee AI with the provided GeckoLib animation set. */
public class GrimReaperEntity extends HostileEntity implements GeoEntity {
    public static final float WIDTH = 0.85f, HEIGHT = 3f, MODEL_SCALE = 0.65f;
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("attack");
    private static final RawAnimation WALKING_ATTACK = RawAnimation.begin().thenPlay("attack_walking");
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);

    public GrimReaperEntity(EntityType<? extends GrimReaperEntity> type, World world) {
        super(type, world);
        experiencePoints = 15;
        getNavigation().setCanSwim(true);
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return attributes(GrimReaperConfig.get().grimReaper);
    }

    protected static DefaultAttributeContainer.Builder attributes(GrimReaperConfig.Stats stats) {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, stats.maxHealth)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, stats.attackDamage)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, stats.movementSpeed)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, stats.followRange)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, stats.knockbackResistance)
                .add(EntityAttributes.GENERIC_STEP_HEIGHT, 1);
    }

    @Override protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(2, new MeleeAttackGoal(this, 1, true));
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.8));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 10));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new RevengeGoal(this));
        targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    protected boolean hasWalkingAttackAnimation() { return true; }

    @Override public boolean tryAttack(Entity target) {
        if (getWorld().isClient || !isAlive() || !(target instanceof LivingEntity living) || !living.isAlive()
                || living.getWorld() != getWorld() || !isInAttackRange(living)
                || !getVisibilityCache().canSee(living)) return false;
        triggerAnim("movement", hasWalkingAttackAnimation() && getVelocity().horizontalLengthSquared() > 0.0004
                ? "moving_strike" : "strike");
        return super.tryAttack(target);
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        var movement = new AnimationController<GrimReaperEntity>(this, "movement", 2,
                state -> state.setAndContinue(state.isMoving() ? WALK : IDLE))
                .triggerableAnim("strike", ATTACK);
        if (hasWalkingAttackAnimation()) movement.triggerableAnim("moving_strike", WALKING_ATTACK);
        controllers.add(movement);
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }
}
