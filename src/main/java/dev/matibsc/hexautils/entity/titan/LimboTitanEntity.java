package dev.matibsc.hexautils.entity.titan;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.event.GameEvent;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A persistent server-authoritative boss with a synchronized GeckoLib/wave snapshot. */
public final class LimboTitanEntity extends HostileEntity implements GeoEntity {
    public static final float WIDTH = 3.4f, HEIGHT = 6.5f;
    public static final double HEALTH_STEP_FRACTION = 0.05;
    public static final int RESISTANCE_STEP_PERCENT = 5, MAX_RESISTANCE_PERCENT = 95;
    public static final double MIN_WALK_SPEED = 0.05, MAX_WALK_SPEED = 1, WALK_SPEED_STEP = 0.05;
    public static final int BOSSBAR_RANGE = 128;
    private static final double INITIAL_EFFECTIVE_HEALTH = 2400;
    private static final TrackedData<Float> HEALTH_FRACTION = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<Integer> RESISTANCE = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Byte> ATTACK = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Long> ATTACK_START = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.LONG);
    private static final TrackedData<Integer> ATTACK_DURATION = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Float> ATTACK_SPEED = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<Float> ATTACK_RADIUS = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<Float> ATTACK_YAW = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<BlockPos> ATTACK_ORIGIN = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.BLOCK_POS);
    private static final TrackedData<Vector3f> ATTACK_OFFSET = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.VECTOR3F);
    private static final TrackedData<Integer> ATTACK_SEED = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> ATTACK_REVISION = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> ATTACK_GHOST_COUNT = DataTracker.registerData(LimboTitanEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation ROLL_INTRO = RawAnimation.begin().thenPlay("roll_1");
    private static final RawAnimation ROLL_LOOP = RawAnimation.begin().thenLoop("roll_2");
    private static final RawAnimation PUNCH = RawAnimation.begin().thenPlay("meteorite_attack");
    private static final RawAnimation JUMP = RawAnimation.begin().thenPlay("ultimate_jump");
    private static final RawAnimation FIREBALL = RawAnimation.begin().thenPlayAndHold("fire_ball");
    private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("death");
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private final TitanSettings settings = new TitanSettings();
    private final TitanCombat combat = new TitanCombat(this);
    private final Map<UUID, Long> attackerHitTicks = new HashMap<>();
    private double effectiveMaxHealth = INITIAL_EFFECTIVE_HEALTH, effectiveHealth = INITIAL_EFFECTIVE_HEALTH;
    private boolean defending, targeting = true, stopped;
    private UUID walkTarget;
    private int animationRevision = -1, animationPhase = -1;

    public LimboTitanEntity(EntityType<? extends LimboTitanEntity> type, World world) {
        super(type, world);
        experiencePoints = 100;
        setPersistent();
        getNavigation().setCanSwim(true);
        if (getNavigation() instanceof MobNavigation ground) {
            ground.setCanPathThroughDoors(true);
            ground.setCanEnterOpenDoors(true);
        }
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        // The effective pool is normalized onto a legal vanilla health attribute, as with the Guardian.
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 1000)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.28)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 18)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 64)
                .add(EntityAttributes.GENERIC_STEP_HEIGHT, 1.1)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.9);
    }

    @Override protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(HEALTH_FRACTION, 1f);
        builder.add(RESISTANCE, 0);
        builder.add(ATTACK, TitanCombat.NONE);
        builder.add(ATTACK_START, -1000L);
        builder.add(ATTACK_DURATION, 0);
        builder.add(ATTACK_SPEED, 1f);
        builder.add(ATTACK_RADIUS, 0f);
        builder.add(ATTACK_YAW, 0f);
        builder.add(ATTACK_ORIGIN, BlockPos.ORIGIN);
        builder.add(ATTACK_OFFSET, new Vector3f());
        builder.add(ATTACK_SEED, 0);
        builder.add(ATTACK_REVISION, 0);
        builder.add(ATTACK_GHOST_COUNT, 0);
    }

    @Override protected void initGoals() {
        goalSelector.add(0, new TitanControlGoal(this));
        goalSelector.add(1, new SwimGoal(this));
        goalSelector.add(2, new MeleeAttackGoal(this, 1, true) {
            @Override public boolean canStart() { return canTargetNaturally() && super.canStart(); }
            @Override public boolean shouldContinue() { return canTargetNaturally() && super.shouldContinue(); }
            @Override protected void attack(LivingEntity target) {
                if (isInAttackRange(target) && getVisibilityCache().canSee(target)) combat.startPunch(false);
            }
        });
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.8) {
            @Override public boolean canStart() { return canMoveNormally() && super.canStart(); }
            @Override public boolean shouldContinue() { return canMoveNormally() && super.shouldContinue(); }
        });
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 16));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new ActiveTargetGoal<PlayerEntity>(this, PlayerEntity.class, true) {
            @Override public boolean canStart() { return canTargetNaturally() && super.canStart(); }
            @Override public boolean shouldContinue() { return canTargetNaturally() && super.shouldContinue(); }
        });
    }

    public TitanSettings settings() { return settings; }
    public TitanCombat combat() { return combat; }
    public boolean isDefending() { return defending; }
    public boolean isTargeting() { return targeting; }
    public boolean isStopped() { return stopped; }
    public UUID walkTarget() { return walkTarget; }
    public UUID walkTargetId() { return walkTarget; }
    public Entity walkTargetEntity() {
        if (walkTarget == null || !(getWorld() instanceof ServerWorld world)) return null;
        var online = world.getServer().getPlayerManager().getPlayer(walkTarget);
        Entity target = online != null ? online : world.getEntity(walkTarget);
        if (target instanceof ServerPlayerEntity && target != online) return null;
        return target != null && target.isAlive() && !target.isRemoved() && target.getWorld() == world ? target : null;
    }
    public boolean canMoveNormally() { return !stopped && !defending && walkTarget == null && !combat.active(); }
    public boolean canTargetNaturally() { return targeting && canMoveNormally(); }
    public boolean canStartManualAttack() { return isAlive() && !isRemoved() && !stopped && !defending; }
    public static boolean validPlayer(PlayerEntity player) {
        return player.isAlive() && !player.isRemoved() && !player.isCreative() && !player.isSpectator();
    }

    public void toggleDefending() {
        if (getWorld().isClient || !isAlive()) return;
        defending = !defending;
        if (defending) { combat.cancel(); stopMovement(); }
        setTarget(null);
    }
    public void toggleTargeting() {
        if (getWorld().isClient || !isAlive()) return;
        targeting = !targeting;
        if (!targeting) { setTarget(null); getNavigation().stop(); }
    }
    public void toggleStop() {
        if (getWorld().isClient || !isAlive()) return;
        stopped = !stopped;
        if (stopped) { combat.cancel(); stopMovement(); setTarget(null); }
    }
    public void walkTo(Entity target) {
        if (getWorld().isClient || !isAlive() || target == null || !target.isAlive() || target.getWorld() != getWorld()) return;
        if (!combat.rolling()) combat.cancel();
        walkTarget = target.getUuid();
        setTarget(null);
        getNavigation().stop();
    }
    public void clearWalk() { if (!getWorld().isClient) { walkTarget = null; getNavigation().stop(); } }
    public void stopTasks() {
        if (getWorld().isClient) return;
        combat.cancel();
        clearWalk();
        setTarget(null);
        stopMovement();
    }

    public void reloadAi() {
        if (getWorld().isClient || !isAlive()) return;
        UUID savedWalk = walkTarget;
        LivingEntity savedTarget = getTarget();
        goalSelector.getGoals().forEach(PrioritizedGoal::stop);
        targetSelector.getGoals().forEach(PrioritizedGoal::stop);
        combat.resetTimers();
        getNavigation().stop();
        stopMovement();
        setAiDisabled(false);
        for (Goal.Control control : Goal.Control.values()) {
            goalSelector.enableControl(control);
            targetSelector.enableControl(control);
        }
        walkTarget = savedWalk;
        if (savedTarget != null && savedTarget.isAlive() && !savedTarget.isRemoved() && savedTarget.getWorld() == getWorld()) setTarget(savedTarget);
    }

    public void stopMovement() {
        getNavigation().stop();
        setMovementSpeed(0);
        setForwardSpeed(0);
        setSidewaysSpeed(0);
        setVelocity(0, getVelocity().y, 0);
        velocityModified = true;
    }

    @Override public boolean canMoveVoluntarily() {
        return super.canMoveVoluntarily() || !getWorld().isClient && combat != null && combat.active() && isAlive();
    }

    @Override public void tick() {
        if (!getWorld().isClient) combat.beforeMovement();
        super.tick();
        if (!getWorld().isClient) {
            combat.afterMovement();
            if (age % 100 == 0) attackerHitTicks.entrySet().removeIf(entry -> getWorld().getTime() - entry.getValue() > 40);
        }
    }

    @Override public void travel(Vec3d input) {
        if (!getWorld().isClient && combat.physicallyRolling()) {
            // Controlled horizontal thrust still respects vanilla swept block collisions and stepping.
            move(MovementType.SELF, getVelocity());
            double vertical = (getVelocity().y - 0.08) * 0.98;
            setVelocity(getVelocity().x * 0.91, vertical, getVelocity().z * 0.91);
        } else super.travel(input);
    }

    public byte visualAttack() { return dataTracker.get(ATTACK); }
    public long attackStart() { return dataTracker.get(ATTACK_START); }
    public int attackDuration() { return dataTracker.get(ATTACK_DURATION); }
    public float attackSpeed() { return dataTracker.get(ATTACK_SPEED); }
    public float attackRadius() { return dataTracker.get(ATTACK_RADIUS); }
    public float attackYaw() { return dataTracker.get(ATTACK_YAW); }
    public int attackSeed() { return dataTracker.get(ATTACK_SEED); }
    public int attackRevision() { return dataTracker.get(ATTACK_REVISION); }
    public int attackGhostCount() { return dataTracker.get(ATTACK_GHOST_COUNT); }
    public double attackAge(float delta) { return getWorld().getTime() - attackStart() + delta; }
    public Vec3d attackOrigin() {
        BlockPos block = dataTracker.get(ATTACK_ORIGIN);
        Vector3f offset = dataTracker.get(ATTACK_OFFSET);
        return new Vec3d(block.getX() + offset.x, block.getY() + offset.y, block.getZ() + offset.z);
    }

    void trackAttack(byte type, int duration, double speed, double range) {
        dataTracker.set(ATTACK, type);
        dataTracker.set(ATTACK_START, getWorld().getTime());
        dataTracker.set(ATTACK_DURATION, duration);
        dataTracker.set(ATTACK_SPEED, (float) speed);
        dataTracker.set(ATTACK_RADIUS, (float) range);
        dataTracker.set(ATTACK_YAW, getYaw());
        BlockPos block = getBlockPos();
        dataTracker.set(ATTACK_ORIGIN, block);
        dataTracker.set(ATTACK_OFFSET, new Vector3f((float) (getX() - block.getX()), (float) (getY() - block.getY()), (float) (getZ() - block.getZ())));
        dataTracker.set(ATTACK_SEED, random.nextInt());
        dataTracker.set(ATTACK_GHOST_COUNT, type == TitanCombat.FIREBALL ? settings.fireballGhosts : 0);
        dataTracker.set(ATTACK_REVISION, attackRevision() + 1);
    }

    void endAttack(boolean cancelled) {
        if (cancelled) {
            dataTracker.set(ATTACK, TitanCombat.NONE);
            dataTracker.set(ATTACK_DURATION, 0);
            dataTracker.set(ATTACK_GHOST_COUNT, 0);
            dataTracker.set(ATTACK_REVISION, attackRevision() + 1);
        } else dataTracker.set(ATTACK_DURATION, (int) Math.max(0, attackAge(0)));
    }

    void trackRollSpeed(double speed) { dataTracker.set(ATTACK_SPEED, (float) speed); }

    public double effectiveHealth() { return effectiveHealth; }
    public double effectiveMaxHealth() { return effectiveMaxHealth; }
    public float effectiveHealthFraction() { return dataTracker.get(HEALTH_FRACTION); }
    public int resistancePercent() { return dataTracker.get(RESISTANCE); }
    public double walkingSpeed() { return getAttributeBaseValue(EntityAttributes.GENERIC_MOVEMENT_SPEED); }
    public void adjustWalkingSpeed(int direction) {
        if (getWorld().isClient || !isAlive() || direction != -1 && direction != 1) return;
        getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED).setBaseValue(
                Math.clamp(Math.round((walkingSpeed() + direction * WALK_SPEED_STEP) * 100) / 100d,
                        MIN_WALK_SPEED, MAX_WALK_SPEED));
        getNavigation().stop();
    }
    public boolean setEffectiveMaxHealth(double maximum) {
        if (getWorld().isClient || !isAlive() || !TitanSettings.between(maximum, 1, 1_000_000_000)) return false;
        double fraction = effectiveHealth / effectiveMaxHealth;
        effectiveMaxHealth = maximum;
        effectiveHealth = fraction * maximum;
        syncHealth();
        return true;
    }
    public void adjustHealth(int direction) {
        if (getWorld().isClient || !isAlive() || direction != -1 && direction != 1) return;
        double updated = Math.clamp(effectiveHealth + direction * effectiveMaxHealth * HEALTH_STEP_FRACTION, 0, effectiveMaxHealth);
        if (updated <= 0) { adminKill(); return; }
        effectiveHealth = updated;
        syncHealth();
    }
    public void adjustResistance(int direction) {
        if (!getWorld().isClient && isAlive() && (direction == -1 || direction == 1))
            dataTracker.set(RESISTANCE, Math.clamp(resistancePercent() + direction * RESISTANCE_STEP_PERCENT, 0, MAX_RESISTANCE_PERCENT));
    }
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
        if (!Float.isFinite(amount) || amount <= 0) return false;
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
                ? 0 : Math.max(0, effectiveHealth - remaining * (1 - resistancePercent() / 100d));
        syncHealth();
        emitGameEvent(GameEvent.ENTITY_DAMAGE);
    }

    @Override public void heal(float amount) {
        if (!getWorld().isClient && isAlive() && Float.isFinite(amount) && amount > 0) {
            effectiveHealth = Math.min(effectiveMaxHealth, effectiveHealth + amount);
            syncHealth();
        }
    }

    @Override public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("TitanSchemaVersion", 2);
        nbt.putDouble("TitanMaxHealth", effectiveMaxHealth);
        nbt.putDouble("TitanHealth", effectiveHealth);
        nbt.putInt("TitanResistance", resistancePercent());
        nbt.put("TitanSettings", settings.write());
        nbt.putBoolean("TitanDefending", defending);
        nbt.putBoolean("TitanTargeting", targeting);
        nbt.putBoolean("TitanStopped", stopped);
        nbt.putInt("TitanCooldown", combat.cooldown());
        if (walkTarget != null) nbt.putUuid("TitanWalkTarget", walkTarget);
    }

    @Override public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (TitanSettings.between(nbt.getDouble("TitanMaxHealth"), 1, 1_000_000_000)) effectiveMaxHealth = nbt.getDouble("TitanMaxHealth");
        if (nbt.contains("TitanHealth")) {
            double health = nbt.getDouble("TitanHealth");
            effectiveHealth = TitanSettings.between(health, 0, effectiveMaxHealth) ? health : effectiveMaxHealth;
        } else effectiveHealth = effectiveMaxHealth * Math.clamp(getHealth() / getMaxHealth(), 0, 1);
        dataTracker.set(RESISTANCE, Math.clamp(nbt.getInt("TitanResistance"), 0, MAX_RESISTANCE_PERCENT));
        if (nbt.contains("TitanSettings", 10)) settings.read(nbt.getCompound("TitanSettings"));
        if (nbt.getInt("TitanSchemaVersion") < 2) {
            // Upgrade existing Titans once while retaining their health fraction and custom attack settings.
            double fraction = effectiveHealth / effectiveMaxHealth;
            effectiveMaxHealth = Math.min(1_000_000_000, effectiveMaxHealth * (nbt.contains("TitanMaxHealth") ? 2 : 1));
            effectiveHealth = fraction * effectiveMaxHealth;
            if (settings.rollDamage == 14) settings.rollDamage = 28;
            if (settings.punchDamage == 18) settings.punchDamage = 27;
        }
        defending = nbt.getBoolean("TitanDefending");
        targeting = !nbt.contains("TitanTargeting") || nbt.getBoolean("TitanTargeting");
        stopped = nbt.getBoolean("TitanStopped");
        walkTarget = nbt.containsUuid("TitanWalkTarget") ? nbt.getUuid("TitanWalkTarget") : null;
        combat.cancel();
        combat.restoreCooldown(nbt.getInt("TitanCooldown"));
        syncHealth();
    }

    @Override public void onDeath(DamageSource source) {
        if (!getWorld().isClient) combat.cancel();
        super.onDeath(source);
    }
    @Override protected void updatePostDeath() {
        deathTime++;
        if (deathTime >= TitanWaveGeometry.DEATH_TICKS && !getWorld().isClient && !isRemoved()) {
            getWorld().sendEntityStatus(this, (byte) 60);
            remove(RemovalReason.KILLED);
        }
    }

    private int animationPhase() {
        if (!isAlive()) return 5;
        double elapsed = attackAge(0);
        if (elapsed < 0 || elapsed >= attackDuration()) return 0;
        return switch (visualAttack()) {
            case TitanCombat.ROLL -> elapsed < TitanWaveGeometry.ROLL_INTRO_TICKS ? 1 : 2;
            case TitanCombat.PUNCH -> elapsed < TitanWaveGeometry.PUNCH_ANIMATION_TICKS ? 3 : 0;
            case TitanCombat.JUMP -> elapsed < TitanWaveGeometry.JUMP_ANIMATION_TICKS ? 4 : 0;
            case TitanCombat.FIREBALL -> 6;
            default -> 0;
        };
    }

    public String animationName() {
        return switch (animationPhase()) {
            case 1 -> "roll_1";
            case 2 -> "roll_2";
            case 3 -> "meteorite_attack";
            case 4 -> "ultimate_jump";
            case 5 -> "death";
            case 6 -> "fire_ball";
            default -> getVelocity().horizontalLengthSquared() > 0.0004 ? "walk" : "idle";
        };
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<LimboTitanEntity>(this, "movement_and_combat", 0, state -> {
            int phase = animationPhase();
            if (animationRevision != attackRevision() || animationPhase != phase) {
                animationRevision = attackRevision();
                animationPhase = phase;
                state.getController().forceAnimationReset();
            }
            state.getController().setAnimationSpeed(1);
            return state.setAndContinue(switch (phase) {
                case 1 -> ROLL_INTRO;
                case 2 -> ROLL_LOOP;
                case 3 -> PUNCH;
                case 4 -> JUMP;
                case 5 -> DEATH;
                case 6 -> FIREBALL;
                default -> state.isMoving() ? WALK : IDLE;
            });
        }) {
            @Override protected double adjustTick(double tick) {
                boolean resetting = shouldResetTick || getAnimationState() != State.RUNNING;
                double normal = super.adjustTick(tick);
                if (resetting) return normal;
                int phase = animationPhase();
                double elapsed = attackAge((float) (tick - Math.floor(tick)));
                return switch (phase) {
                    case 1, 3, 4 -> Math.max(0, elapsed);
                    case 6 -> Math.clamp(elapsed, 0, TitanFireballGeometry.ANIMATION_TICKS);
                    case 2 -> Math.max(0, elapsed - TitanWaveGeometry.ROLL_INTRO_TICKS);
                    case 5 -> deathTime + tick - Math.floor(tick);
                    default -> normal;
                };
            }
        });
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }
}
