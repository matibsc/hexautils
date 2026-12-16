package dev.matibsc.hexautils.entity;

import dev.matibsc.hexautils.registry.ModEntities;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.*;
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

/** Two ordinary melee enemies share one model and animation set. */
public final class TikiWarriorEntity extends HostileEntity implements GeoEntity {
    public static final float WIDTH = 0.8f, HEIGHT = 2.3f;
    // Base melee damage; vanilla armor and enchantments apply their ordinary mitigation.
    private static final double ATTACK_DAMAGE = 16.0161125;
    private static final String ANIMATION_PREFIX = "animation.tiki.guerrero.de.hierro.";
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop(ANIMATION_PREFIX + "idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop(ANIMATION_PREFIX + "walk");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay(ANIMATION_PREFIX + "attack");
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);

    public TikiWarriorEntity(EntityType<? extends TikiWarriorEntity> type, World world) {
        super(type, world);
        experiencePoints = 8;
        getNavigation().setCanSwim(true);
    }

    public boolean isIron() { return getType() == ModEntities.IRON_TIKI_WARRIOR; }

    public static DefaultAttributeContainer.Builder createAttributes(boolean iron) {
        // A fully charged diamond sword critical with Sharpness III deals 12.5 HP before armor.
        // Both variants survive two; the iron variant's extra health and light armor still allow the third to kill.
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, iron ? 36 : 30)
                .add(EntityAttributes.GENERIC_ARMOR, iron ? 2 : 0)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, ATTACK_DAMAGE)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.28)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 32)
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

    @Override public boolean tryAttack(Entity target) {
        if (getWorld().isClient || !isAlive() || !(target instanceof LivingEntity living) || !living.isAlive()
                || living.getWorld() != getWorld() || !isInAttackRange(living)
                || !getVisibilityCache().canSee(living)) return false;
        triggerAnim("movement", "strike");
        return super.tryAttack(target);
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<TikiWarriorEntity>(this, "movement", 2,
                state -> state.setAndContinue(state.isMoving() ? WALK : IDLE))
                .triggerableAnim("strike", ATTACK));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }
}
