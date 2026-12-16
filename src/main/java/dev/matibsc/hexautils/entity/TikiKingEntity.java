package dev.matibsc.hexautils.entity;

import dev.matibsc.hexautils.config.TikiEncounterConfig;
import dev.matibsc.hexautils.encounter.*;
import net.minecraft.entity.*;
import net.minecraft.entity.attribute.*;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.*;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;
import java.util.Optional;
import java.util.UUID;

/** The encounter owns health and phases; this actor owns movement and idle/walk animation. */
public final class TikiKingEntity extends PathAwareEntity implements TikiKingActor, GeoEntity {
    public static final float WIDTH = 0.9f, HEIGHT = 2.5f;
    private static final TrackedData<Optional<UUID>> OWNER = DataTracker.registerData(TikiKingEntity.class, TrackedDataHandlerRegistry.OPTIONAL_UUID);
    private static final TrackedData<Float> HEALTH = DataTracker.registerData(TikiKingEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<Long> PULSE = DataTracker.registerData(TikiKingEntity.class, TrackedDataHandlerRegistry.LONG);
    private static final TrackedData<Integer> PULSE_COUNT = DataTracker.registerData(TikiKingEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Float> PULSE_RADIUS = DataTracker.registerData(TikiKingEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), WALK = RawAnimation.begin().thenLoop("walk");
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);

    public TikiKingEntity(EntityType<? extends TikiKingEntity> type, World world) {
        super(type, world);
        setPersistent();
    }
    public static DefaultAttributeContainer.Builder createAttributes() {
        return PathAwareEntity.createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 100)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 32)
                .add(EntityAttributes.GENERIC_STEP_HEIGHT, 1);
    }
    @Override protected void initGoals() { goalSelector.add(0, new TikiKingController(this)); }
    @Override protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(OWNER, Optional.empty()); builder.add(HEALTH, 1f); builder.add(PULSE, -1000L);
        builder.add(PULSE_COUNT, TikiEncounterConfig.get().kingExplosionParticleCount);
        builder.add(PULSE_RADIUS, (float)TikiEncounterConfig.get().kingExplosionRadius);
    }
    @Override public TikiKingEntity body() { return this; }
    @Override public void move(MovementType type, Vec3d movement) {
        super.move(type, TikiKingController.constrainFleeMovement(this, movement));
    }
    @Override public UUID guardianId() { return dataTracker.get(OWNER).orElse(null); }
    private GuardianTikiEntity guardian() {
        return guardianId() != null && getWorld() instanceof ServerWorld world
                && world.getEntity(guardianId()) instanceof GuardianTikiEntity tiki ? tiki : null;
    }
    private void updateName() {
        setCustomName(Text.translatableWithFallback("entity.hexautils.tiki_king", "Rey Tiki")
                .styled(style -> style.withColor(0xAA55FF)));
        setCustomNameVisible(true);
    }
    @Override public void bind(GuardianTikiEntity guardian) {
        dataTracker.set(OWNER, Optional.of(guardian.getUuid())); updateName();
    }
    @Override public void syncHealth(double current, double maximum) {
        dataTracker.set(HEALTH, (float)Math.clamp(current / maximum, 0, 1));
        getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(100);
        super.setHealth(current <= 0 ? 0 : Math.max(0.001f, 100 * healthFraction()));
    }
    @Override public float healthFraction() { return dataTracker.get(HEALTH); }
    @Override public void emitPulse() { dataTracker.set(PULSE, getWorld().getTime()); }
    @Override public long pulseStart() { return dataTracker.get(PULSE); }
    @Override public int pulseCount() { return dataTracker.get(PULSE_COUNT); }
    @Override public float pulseRadius() { return dataTracker.get(PULSE_RADIUS); }
    @Override public boolean damage(DamageSource source, float amount) {
        var guardian = guardian();
        return Float.isFinite(amount) && amount > 0 && guardian != null
                && guardian.encounter().state().fleeing() && super.damage(source, amount);
    }
    @Override protected void applyDamage(DamageSource source, float amount) {
        var guardian = guardian();
        if (guardian == null || isInvulnerableTo(source)) return;
        float mitigated = modifyAppliedDamage(source, applyArmorToDamage(source, amount));
        float absorbed = Math.min(getAbsorptionAmount(), mitigated);
        setAbsorptionAmount(getAbsorptionAmount() - absorbed);
        float remaining = (float)((mitigated - absorbed) * (1 - guardian.encounter().kingResistancePercent() / 100d));
        if (guardian.encounter().damageKing(remaining)) getDamageTracker().onDamage(source, remaining);
    }
    @Override public void heal(float amount) { }
    @Override public ActionResult interactMob(PlayerEntity player, Hand hand) { return ActionResult.PASS; }
    @Override public boolean handleFallDamage(float distance, float multiplier, DamageSource source) { return false; }
    @Override public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        if (guardianId() != null) nbt.putUuid("TikiGuardian", guardianId());
        nbt.putLong("TikiPulse", pulseStart());
    }
    @Override public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.containsUuid("TikiGuardian")) dataTracker.set(OWNER, Optional.of(nbt.getUuid("TikiGuardian")));
        dataTracker.set(HEALTH, Math.clamp(getHealth() / getMaxHealth(), 0, 1));
        dataTracker.set(PULSE, nbt.contains("TikiPulse") ? nbt.getLong("TikiPulse") : -1000L);
        updateName();
    }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<TikiKingEntity>(this, "movement", 3,
                state -> state.setAndContinue(state.isMoving() ? WALK : IDLE)));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }
}
