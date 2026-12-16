package dev.matibsc.hexautils.entity;

import dev.matibsc.hexautils.config.GuardianTikiConfig;
import dev.matibsc.hexautils.config.TikiEncounterConfig;
import dev.matibsc.hexautils.encounter.TikiEncounterController;
import net.minecraft.entity.*;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.*;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.World;
import net.minecraft.world.event.GameEvent;
import net.minecraft.util.math.Vec3d;
import net.minecraft.entity.ai.pathing.MobNavigation;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.util.GeckoLibUtil;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server owns combat, settings and effective health; tracking carries only visual state. */
public class GuardianTikiEntity extends HostileEntity implements GeoEntity {
    public static final double HEALTH_STEP_FRACTION = 0.05;
    public static final int RESISTANCE_STEP_PERCENT = 5, MAX_RESISTANCE_PERCENT = 95;
    private static final TrackedData<Float> HEALTH_FRACTION = DataTracker.registerData(GuardianTikiEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<Boolean> STUNNED = DataTracker.registerData(GuardianTikiEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> CRUSHED = DataTracker.registerData(GuardianTikiEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Float> CRUSHED_SCALE = DataTracker.registerData(GuardianTikiEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<Integer> ANIMATION_RESET = DataTracker.registerData(GuardianTikiEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> RESISTANCE = DataTracker.registerData(GuardianTikiEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Byte> ATTACK = DataTracker.registerData(GuardianTikiEntity.class, TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Long> ATTACK_START = DataTracker.registerData(GuardianTikiEntity.class, TrackedDataHandlerRegistry.LONG);
    private static final TrackedData<Integer> ATTACK_DURATION = DataTracker.registerData(GuardianTikiEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Float> ATTACK_SPEED = DataTracker.registerData(GuardianTikiEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<Float> ATTACK_RADIUS = DataTracker.registerData(GuardianTikiEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<Float> ATTACK_YAW = DataTracker.registerData(GuardianTikiEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<net.minecraft.util.math.BlockPos> ATTACK_ORIGIN = DataTracker.registerData(GuardianTikiEntity.class,TrackedDataHandlerRegistry.BLOCK_POS);
    private static final TrackedData<org.joml.Vector3f> ATTACK_OFFSET = DataTracker.registerData(GuardianTikiEntity.class,TrackedDataHandlerRegistry.VECTOR3F);
    private static final TrackedData<Integer> ATTACK_DENSITY = DataTracker.registerData(GuardianTikiEntity.class,TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Float> ATTACK_INTENSITY = DataTracker.registerData(GuardianTikiEntity.class,TrackedDataHandlerRegistry.FLOAT);
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("run");
    private static final RawAnimation SPIN = RawAnimation.begin().thenPlay("spin_king");
    private static final RawAnimation DASH = RawAnimation.begin().thenLoop("dash");
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private final TikiSettings settings = new TikiSettings();
    private final TikiCombat combat = new TikiCombat(this);
    private final TikiEncounterController encounter = new TikiEncounterController(this);
    private final Map<UUID, Long> attackerHitTicks = new HashMap<>();
    private double effectiveMaxHealth, effectiveHealth, incomingDamageMultiplier;
    private boolean defending, targeting = true, stopped;
    private UUID walkTarget;
    private long animationAttackStart = Long.MIN_VALUE;
    private int animationResetRevision = -1;

    public GuardianTikiEntity(EntityType<? extends GuardianTikiEntity> type, World world) {
        super(type, world);
        var config = GuardianTikiConfig.get();
        effectiveMaxHealth = effectiveHealth = config.effectiveMaxHealth;
        incomingDamageMultiplier = config.incomingDamageMultiplier;
        experiencePoints = 30;
        getNavigation().setCanSwim(true);
        if (getNavigation() instanceof MobNavigation groundNavigation) {
            groundNavigation.setCanPathThroughDoors(true);
            groundNavigation.setCanEnterOpenDoors(true);
        }
        setPersistent();
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        var config = GuardianTikiConfig.get();
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, config.maxHealth)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, config.movementSpeed)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, config.spinDamage)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, config.followRange)
                .add(EntityAttributes.GENERIC_STEP_HEIGHT, 1.05)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.8);
    }

    @Override protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(HEALTH_FRACTION, 1f);
        builder.add(STUNNED, false);
        builder.add(CRUSHED, false);
        builder.add(CRUSHED_SCALE,(float)TikiEncounterConfig.get().guardianCrushedScaleY);
        builder.add(ANIMATION_RESET, 0);
        builder.add(RESISTANCE, 0);
        builder.add(ATTACK, (byte) 0);
        builder.add(ATTACK_START, -1000L);
        builder.add(ATTACK_DURATION, 0);
        builder.add(ATTACK_SPEED, 1f);
        builder.add(ATTACK_RADIUS, 5f);
        builder.add(ATTACK_YAW, 0f);
        builder.add(ATTACK_ORIGIN,net.minecraft.util.math.BlockPos.ORIGIN);builder.add(ATTACK_OFFSET,new org.joml.Vector3f());
        builder.add(ATTACK_DENSITY,10);builder.add(ATTACK_INTENSITY,1f);
    }

    @Override protected void initGoals() {
        goalSelector.add(0, new TikiControlGoal(this));
        goalSelector.add(1, new SwimGoal(this));
        goalSelector.add(2, new GuardianTikiMeleeGoal(this));
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.8) {
            @Override public boolean canStart() { return canMoveNormally() && super.canStart(); }
            @Override public boolean shouldContinue() { return canMoveNormally() && super.shouldContinue(); }
        });
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 12));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new ActiveTargetGoal<PlayerEntity>(this, PlayerEntity.class, true) {
            @Override public boolean canStart() { return canTargetNaturally() && super.canStart(); }
            @Override public boolean shouldContinue() { return canTargetNaturally() && super.shouldContinue(); }
        });
    }

    public TikiSettings settings() { return settings; }
    public TikiCombat combat() { return combat; }
    public TikiEncounterController encounter() { return encounter; }
    public boolean isCrushed() { return dataTracker.get(CRUSHED); }
    public float crushedScaleY() { return dataTracker.get(CRUSHED_SCALE); }
    public void setCrushed(boolean value) {
        dataTracker.set(CRUSHED,value); calculateDimensions(); if(value)setStunned(true);
    }
    public void recoverFromCrush() {
        setCrushed(false); stopped=defending=false; targeting=true; reloadAi();
    }
    @Override protected EntityDimensions getBaseDimensions(EntityPose pose) {
        return isCrushed()?EntityDimensions.fixed(2.8f,5.5f*crushedScaleY()).withEyeHeight(0.4f):super.getBaseDimensions(pose);
    }
    @Override public void onTrackedDataSet(TrackedData<?> data) { super.onTrackedDataSet(data); if(CRUSHED.equals(data)||CRUSHED_SCALE.equals(data))calculateDimensions(); }
    @Override public boolean isPushable() { return !isCrushed() && super.isPushable(); }
    public boolean isDefending() { return defending; }
    public boolean isTargeting() { return targeting; }
    public boolean isStopped() { return stopped; }
    public boolean isStunned() { return dataTracker.get(STUNNED) || isCrushed(); }
    public int animationResetRevision() { return dataTracker.get(ANIMATION_RESET); }
    public UUID walkTarget() { return walkTarget; }
    public boolean canMoveNormally() { return !isStunned() && !stopped && !defending && walkTarget == null && !combat.active(); }
    public boolean canTargetNaturally() { return targeting && canMoveNormally(); }
    public boolean canAttack() { return isAlive() && !isStunned() && !stopped && !defending && walkTarget == null; }
    public boolean canStartManualAttack() { return isAlive() && !isStunned() && !stopped && !defending; }
    @Override public boolean canMoveVoluntarily() {
        // NoAI suppresses vanilla travel as well as goals. An explicit admin ability still needs physical movement.
        return !isStunned() && (super.canMoveVoluntarily() || (!getWorld().isClient && combat != null && combat.active() && isAlive()));
    }
    public static boolean validPlayer(PlayerEntity player) { return player.isAlive() && !player.isRemoved() && !player.isCreative() && !player.isSpectator(); }

    public void toggleDefending() { if(isCrushed())return; defending = !defending; if (defending) { combat.cancel(); stopMovement(); } setTarget(null); }
    public void toggleTargeting() { if(isCrushed())return; targeting = !targeting; if (!targeting) { setTarget(null); getNavigation().stop(); } }
    public void toggleStop() { if(isCrushed())return; stopped = !stopped; if (stopped) { combat.cancel(); stopMovement(); setTarget(null); } }
    public void walkTo(ServerPlayerEntity player) { if (isStunned()) return; combat.cancel(); walkTarget = player.getUuid(); setTarget(null); getNavigation().stop(); }
    public void clearWalk() { walkTarget = null; getNavigation().stop(); }
    public void stopTasks() { combat.cancel(); clearWalk(); setTarget(null); stopMovement(); }
    public void reloadAi() {
        if(isCrushed())return;
        // GoalSelector.clear removes registrations but leaves running control owners behind.
        // Stop the existing instances instead, so its next cleanup releases every control.
        goalSelector.getGoals().forEach(PrioritizedGoal::stop);
        targetSelector.getGoals().forEach(PrioritizedGoal::stop);
        stopTasks();
        combat.resetTimers();
        setStunned(false);
        setAiDisabled(false);
        for (Goal.Control control : Goal.Control.values()) {
            goalSelector.enableControl(control);
            targetSelector.enableControl(control);
        }
        resetAnimation();
    }
    public void setStunned(boolean value) {
        if (getWorld().isClient) return;
        if(!value && isCrushed())return;
        dataTracker.set(STUNNED, value);
        if (value) {
            goalSelector.getGoals().forEach(PrioritizedGoal::stop);
            targetSelector.getGoals().forEach(PrioritizedGoal::stop);
            stopTasks();
            setVelocity(Vec3d.ZERO);
            resetAnimation();
        }
    }
    public void resetAnimation() {
        if (getWorld().isClient) return;
        combat.cancel();
        combat.clearSpinWaves();
        dataTracker.set(ATTACK, TikiCombat.NONE);
        dataTracker.set(ATTACK_START, -1000L);
        dataTracker.set(ATTACK_DURATION, 0);
        dataTracker.set(ANIMATION_RESET, dataTracker.get(ANIMATION_RESET) + 1);
    }
    public void stopMovement() {
        getNavigation().stop();
        setMovementSpeed(0);
        setForwardSpeed(0);
        setSidewaysSpeed(0);
        setVelocity(0, getVelocity().y, 0);
        velocityModified = true;
    }

    public boolean isSpinning() { return visualAttack() == TikiCombat.SPIN && attackAge(0) < attackDuration(); }
    public byte visualAttack() { return dataTracker.get(ATTACK); }
    public long attackStart() { return dataTracker.get(ATTACK_START); }
    public int attackDuration() { return dataTracker.get(ATTACK_DURATION); }
    public float attackSpeed() { return dataTracker.get(ATTACK_SPEED); }
    public float attackRadius() { return dataTracker.get(ATTACK_RADIUS); }
    public float attackYaw() { return dataTracker.get(ATTACK_YAW); }
    public int attackVfxDensity(){return dataTracker.get(ATTACK_DENSITY);}
    public float attackVfxIntensity(){return dataTracker.get(ATTACK_INTENSITY);}
    public Vec3d attackOrigin(){var block=dataTracker.get(ATTACK_ORIGIN);var offset=dataTracker.get(ATTACK_OFFSET);return new Vec3d(block.getX()+offset.x,block.getY()+offset.y,block.getZ()+offset.z);}
    public double attackAge(float delta) { return getWorld().getTime() - attackStart() + delta; }
    void trackAttack(byte type, int duration, double speed, double radius) {
        dataTracker.set(ATTACK, type);
        dataTracker.set(ATTACK_START, getWorld().getTime());
        dataTracker.set(ATTACK_DURATION, duration);
        dataTracker.set(ATTACK_SPEED, (float) speed);
        dataTracker.set(ATTACK_RADIUS, (float) radius);
        dataTracker.set(ATTACK_YAW, getYaw());
        var block=getBlockPos();dataTracker.set(ATTACK_ORIGIN,block);
        dataTracker.set(ATTACK_OFFSET,new org.joml.Vector3f((float)(getX()-block.getX()),(float)(getY()-block.getY()),(float)(getZ()-block.getZ())));
        dataTracker.set(ATTACK_DENSITY,GuardianTikiConfig.get().vfxDensity);dataTracker.set(ATTACK_INTENSITY,(float)GuardianTikiConfig.get().spinVfxIntensity);
    }
    void trackAttackEnd() {
        // Keep the last start event for a short client-side fade, including late tracking.
        dataTracker.set(ATTACK_DURATION, Math.min(attackDuration(), (int) Math.max(0, attackAge(0))));
    }
    public void beginSpin(LivingEntity target) {
        if (target != null && target.isAlive() && isInAttackRange(target) && getVisibilityCache().canSee(target)) combat.startSpin(false);
    }

    @Override public void tick() {
        if (!getWorld().isClient) combat.beforeMovement();
        super.tick();
        if (!getWorld().isClient) {
            combat.afterMovement();
            encounter.tick();
            if (age % 100 == 0) attackerHitTicks.entrySet().removeIf(entry -> getWorld().getTime() - entry.getValue() > 40);
        }
    }

    @Override public void travel(Vec3d input) {
        if (isStunned()) {
            setVelocity(Vec3d.ZERO);
        } else if (!getWorld().isClient && combat.dashing()) {
            // Controlled 3D thrust still goes through vanilla block collisions, including ceilings.
            // Gravity and fluid drag resume after the ability; they must not bend its aimed trajectory.
            move(MovementType.SELF, getVelocity());
        } else super.travel(input);
    }

    public double effectiveHealth() { return effectiveHealth; }
    public double effectiveMaxHealth() { return effectiveMaxHealth; }
    public float effectiveHealthFraction() { return dataTracker.get(HEALTH_FRACTION); }
    public int resistancePercent() { return dataTracker.get(RESISTANCE); }
    public boolean setEffectiveMaxHealth(double maximum) {
        if (getWorld().isClient || !isAlive() || !TikiSettings.between(maximum, 1, 1000000000)) return false;
        double fraction = effectiveHealth / effectiveMaxHealth;
        effectiveMaxHealth = maximum;
        effectiveHealth = fraction * maximum;
        syncHealth();
        return true;
    }
    public void adjustHealth(int direction) {
        if (getWorld().isClient || !isAlive() || (direction != -1 && direction != 1)) return;
        double health = Math.clamp(effectiveHealth + direction * effectiveMaxHealth * HEALTH_STEP_FRACTION, 0, effectiveMaxHealth);
        if (health <= 0) { adminKill(); return; }
        effectiveHealth = health;
        syncHealth();
    }
    public void adjustResistance(int direction) {
        if (!getWorld().isClient && isAlive() && (direction == -1 || direction == 1))
            dataTracker.set(RESISTANCE, Math.clamp(resistancePercent() + direction * RESISTANCE_STEP_PERCENT, 0, MAX_RESISTANCE_PERCENT));
    }
    /** Direct administrative death, bypassing damage immunity while retaining vanilla death cleanup. */
    public void adminKill() {
        if (getWorld().isClient || isRemoved() || !isAlive()) return;
        stopTasks();
        effectiveHealth = 0;
        syncHealth();
        onDeath(getDamageSources().genericKill());
    }
    private void syncHealth() {
        float fraction = (float) Math.clamp(effectiveHealth / effectiveMaxHealth, 0, 1);
        dataTracker.set(HEALTH_FRACTION, fraction);
        super.setHealth(effectiveHealth <= 0 ? 0 : Math.max(0.001f, getMaxHealth() * fraction));
    }

    @Override public boolean damage(DamageSource source, float amount) {
        if(isCrushed() && !source.isOf(DamageTypes.GENERIC_KILL))return false;
        if (!Float.isFinite(amount) || amount <= 0) return false;
        // A shared vanilla hurt window discards most hits from a raid. Use ten ticks per attacker.
        if (!getWorld().isClient && source.getAttacker() != null && !source.isOf(DamageTypes.GENERIC_KILL)) {
            UUID id = source.getAttacker().getUuid();
            long now = getWorld().getTime();
            Long previous = attackerHitTicks.get(id);
            if (previous != null && now - previous < 10) return false;
            if (attackerHitTicks.size() >= 256 && previous == null) return false;
            timeUntilRegen = 0;
            boolean accepted = super.damage(source, amount);
            if (accepted) attackerHitTicks.put(id, now);
            return accepted;
        }
        return super.damage(source, amount);
    }

    @Override protected void applyDamage(DamageSource source, float amount) {
        if (isInvulnerableTo(source)) return;
        float mitigated = modifyAppliedDamage(source, applyArmorToDamage(source, amount));
        float absorbed = Math.min(getAbsorptionAmount(), mitigated);
        setAbsorptionAmount(getAbsorptionAmount() - absorbed);
        float remaining = mitigated - absorbed;
        if (remaining <= 0) return;
        getDamageTracker().onDamage(source, remaining);
        effectiveHealth = source.isOf(DamageTypes.GENERIC_KILL) || source.isOf(DamageTypes.OUT_OF_WORLD)
                ? 0 : Math.max(0, effectiveHealth - remaining * incomingDamageMultiplier * (1 - resistancePercent() / 100d));
        syncHealth();
        emitGameEvent(GameEvent.ENTITY_DAMAGE);
    }

    @Override public void heal(float amount) {
        if (!getWorld().isClient && !isCrushed() && isAlive() && Float.isFinite(amount) && amount > 0) {
            effectiveHealth = Math.min(effectiveMaxHealth, effectiveHealth + amount);
            syncHealth();
        }
    }

    @Override public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putDouble("TikiEffectiveMaxHealth", effectiveMaxHealth);
        nbt.putDouble("TikiEffectiveHealth", effectiveHealth);
        nbt.putDouble("TikiIncomingDamageMultiplier", incomingDamageMultiplier);
        nbt.put("TikiSettings", settings.write());
        nbt.putBoolean("TikiDefending", defending);
        nbt.putBoolean("TikiTargeting", targeting);
        nbt.putBoolean("TikiStopped", stopped);
        nbt.putInt("TikiAttackCooldown", combat.cooldown());
        nbt.putInt("TikiResistance", resistancePercent());
        nbt.putInt("TikiSchemaVersion", 8);
        nbt.put("TikiEncounter",encounter.write());
        nbt.putFloat("TikiCrushedScaleY",crushedScaleY());
    }

    @Override public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        double vanillaFraction = Math.clamp(getHealth() / getMaxHealth(), 0, 1);
        if (!nbt.contains("TikiSchemaVersion")) {
            var speed = getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
            speed.setBaseValue(Math.min(2, speed.getBaseValue() * 1.5));
        }
        if (nbt.contains("TikiEffectiveMaxHealth")) {
            double max = nbt.getDouble("TikiEffectiveMaxHealth");
            double health = nbt.getDouble("TikiEffectiveHealth");
            double multiplier = nbt.getDouble("TikiIncomingDamageMultiplier");
            if (TikiSettings.between(max, 1, 1000000000)) effectiveMaxHealth = max;
            effectiveHealth = TikiSettings.between(health, 0, effectiveMaxHealth) ? health : effectiveMaxHealth;
            if (TikiSettings.between(multiplier, 0.0001, 100)) incomingDamageMultiplier = multiplier;
            if (nbt.getInt("TikiSchemaVersion") < 7) {
                double fraction = effectiveHealth / effectiveMaxHealth;
                effectiveMaxHealth = Math.max(1, effectiveMaxHealth * GuardianTikiConfig.HEALTH_SCALE);
                effectiveHealth = effectiveMaxHealth * fraction;
            }
        } else effectiveHealth = effectiveMaxHealth * vanillaFraction;
        if (nbt.getInt("TikiSchemaVersion") < 7) {
            var attributes = nbt.getList("attributes", 10);
            String maximumId = EntityAttributes.GENERIC_MAX_HEALTH.getKey().orElseThrow().getValue().toString();
            for (int i = 0; i < attributes.size(); i++) {
                if (attributes.getCompound(i).getString("id").equals(maximumId)) {
                    var maximum = getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
                    maximum.setBaseValue(Math.max(1, maximum.getBaseValue() * GuardianTikiConfig.HEALTH_SCALE));
                    break;
                }
            }
        }
        dataTracker.set(RESISTANCE, Math.clamp(nbt.getInt("TikiResistance"), 0, MAX_RESISTANCE_PERCENT));
        if (nbt.contains("TikiSettings")) settings.read(nbt.getCompound("TikiSettings"));
        if (settings.platePosition() != null && !getWorld().isInBuildLimit(settings.platePosition())) settings.clearPlatePosition();
        if (nbt.getInt("TikiSchemaVersion") < 3 && settings.spinSpeed == 2) settings.spinSpeed = 1;
        if (nbt.getInt("TikiSchemaVersion") < 6) {
            var step = getAttributeInstance(EntityAttributes.GENERIC_STEP_HEIGHT);
            if (step.getBaseValue() <= 0.6) step.setBaseValue(1.05);
        }
        defending = nbt.getBoolean("TikiDefending");
        targeting = !nbt.contains("TikiTargeting") || nbt.getBoolean("TikiTargeting");
        stopped = nbt.getBoolean("TikiStopped");
        walkTarget = null;
        combat.cancel();
        combat.restoreCooldown(Math.clamp(nbt.getInt("TikiAttackCooldown"), 0, 12000));
        if(TikiSettings.between(nbt.getFloat("TikiCrushedScaleY"),0.05,0.3))dataTracker.set(CRUSHED_SCALE,nbt.getFloat("TikiCrushedScaleY"));
        if(nbt.contains("TikiEncounter",10))encounter.read(nbt.getCompound("TikiEncounter"));
        if(encounter.state().crushed())setCrushed(true);
        syncHealth();
    }
    @Override public void onDeath(DamageSource source) {
        if(!getWorld().isClient)encounter.cleanup();
        super.onDeath(source);
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<GuardianTikiEntity>(this, "movement_and_combat", 0, state -> {
            if (animationResetRevision != dataTracker.get(ANIMATION_RESET)) {
                animationResetRevision = dataTracker.get(ANIMATION_RESET);
                animationAttackStart = Long.MIN_VALUE;
                state.getController().forceAnimationReset();
            }
            if (isStunned()) { state.getController().forceAnimationReset(); return PlayState.STOP; }
            boolean attacking = attackAge(0) >= 0 && attackAge(0) < attackDuration();
            if (attacking && animationAttackStart != attackStart()) {
                state.getController().forceAnimationReset();
                animationAttackStart = attackStart();
            }
            // Attack time is scaled exactly once in adjustTick below; Gecko's own multiplier stays at 1.
            state.getController().setAnimationSpeed(1);
            if (attacking && visualAttack() == TikiCombat.SPIN) return state.setAndContinue(SPIN);
            if (attacking && visualAttack() == TikiCombat.DASH) return state.setAndContinue(DASH);
            if (state.isMoving()) return state.setAndContinue(RUN);
            state.getController().forceAnimationReset();
            return PlayState.STOP; // Supplied asset has no idle; retain its neutral pose.
        }) {
            @Override protected double adjustTick(double tick) {
                boolean resetting = shouldResetTick || getAnimationState() != State.RUNNING;
                double normalTick = super.adjustTick(tick);
                if (resetting) return normalTick;
                double elapsed = attackAge((float) (tick - Math.floor(tick)));
                // Start events can arrive after several frames; seek to server time rather than lagging behind the hitbox.
                if (elapsed >= 0 && elapsed < attackDuration()) return TikiAttackMotion.animationTick(elapsed, attackSpeed());
                return normalTick;
            }
        });
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }
}
