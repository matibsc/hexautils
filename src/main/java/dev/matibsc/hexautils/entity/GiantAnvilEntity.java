package dev.matibsc.hexautils.entity;

import dev.matibsc.hexautils.config.TikiEncounterConfig;
import net.minecraft.entity.*;
import net.minecraft.entity.data.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import java.util.UUID;

/** Independent model/entity, with a rectangular footprint and physical swept falling collision. */
public final class GiantAnvilEntity extends Entity {
    public static final byte HOME = 0, FALLING = 1, LANDED = 2;
    private static final TrackedData<Byte> MODE = DataTracker.registerData(GiantAnvilEntity.class, TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Float> SCALE = DataTracker.registerData(GiantAnvilEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private UUID guardian;
    private Vec3d home = Vec3d.ZERO;
    private long returnAt;
    public GiantAnvilEntity(EntityType<? extends GiantAnvilEntity> type, World world) { super(type, world); setNoGravity(true); }
    @Override protected void initDataTracker(DataTracker.Builder builder) {
        builder.add(MODE, HOME); builder.add(SCALE, (float)TikiEncounterConfig.get().anvilScale);
    }
    public UUID guardianId() { return guardian; }
    public Vec3d home() { return home; }
    public byte mode() { return dataTracker.get(MODE); }
    public float scale() { return dataTracker.get(SCALE); }
    public void suspend(GuardianTikiEntity owner, Vec3d position) {
        guardian = owner.getUuid(); home = position; returnHome();
    }
    public boolean drop() {
        if (mode() != HOME || getPos().squaredDistanceTo(home) > 0.0001) return false;
        dataTracker.set(MODE, FALLING); setNoGravity(false); setVelocity(Vec3d.ZERO); return true;
    }
    public void returnHome() {
        dataTracker.set(MODE, HOME); setNoGravity(true); setVelocity(Vec3d.ZERO);
        refreshPositionAndAngles(home.x, home.y, home.z, 0, 0); returnAt = 0; velocityModified = true;
    }
    @Override public EntityDimensions getDimensions(EntityPose pose) { return EntityDimensions.fixed(scale() * 1.4f, scale() * 0.8f); }
    @Override protected Box calculateBoundingBox() {
        double s = scale(); return new Box(getX()-s*0.45, getY(), getZ()-s*0.7, getX()+s*0.45, getY()+s*0.8, getZ()+s*0.7);
    }
    @Override public void calculateDimensions() {
        super.calculateDimensions();
        // EntityDimensions has one width for X/Z; retain our independent rectangular collision mesh after reload/scale updates.
        setBoundingBox(calculateBoundingBox());
    }
    @Override public void onTrackedDataSet(TrackedData<?> data) { super.onTrackedDataSet(data); if (SCALE.equals(data)) calculateDimensions(); }
    @Override public boolean isAttackable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public void tick() {
        super.tick();
        if (!(getWorld() instanceof ServerWorld world)) return;
        if (mode() == LANDED) { if (world.getTime() >= returnAt) returnHome(); return; }
        if (mode() != FALLING) return;
        double down = Math.max(-TikiEncounterConfig.get().anvilTerminalSpeed, getVelocity().y - TikiEncounterConfig.get().anvilGravity);
        Box before = getBoundingBox(); Vec3d old = getPos();
        setVelocity(0, down, 0); move(MovementType.SELF, getVelocity());
        GuardianTikiEntity owner = guardian != null && world.getEntity(guardian) instanceof GuardianTikiEntity tiki ? tiki : null;
        boolean hit = false;
        if (owner != null && owner.isAlive() && !owner.isCrushed()) {
            Box target = owner.getBoundingBox();
            // Test only the path actually travelled before world collision, never the intended path through a roof.
            Box contact = new Box(target.minX-before.getLengthX()/2, target.minY-before.getLengthY(), target.minZ-before.getLengthZ()/2,
                    target.maxX+before.getLengthX()/2, target.maxY, target.maxZ+before.getLengthZ()/2);
            var intersection = contact.raycast(old, getPos());
            hit = before.intersects(target) || getBoundingBox().intersects(target) || intersection.isPresent();
            if (hit && intersection.isPresent()) setPosition(intersection.get());
        }
        boolean groundContact = isOnGround() || Math.abs(getY()-old.y-down) > 0.001;
        if (hit || groundContact || getY() < world.getBottomY()-32) {
            setVelocity(Vec3d.ZERO); setNoGravity(true); dataTracker.set(MODE, LANDED);
            returnAt = world.getTime() + TikiEncounterConfig.get().anvilReturnDelay;
            if (owner != null) owner.encounter().onAnvilLanded(this, hit);
            if (hit && owner != null && owner.isCrushed()) {
                // Compress the body to ground level rather than leaving the anvil floating at its former head height.
                move(MovementType.SELF,new Vec3d(0,Math.min(0,owner.getY()+owner.getHeight()-getY()),0));
            }
            if (hit || groundContact)
                for (var player : world.getServer().getPlayerManager().getPlayerList())
                    player.playSoundToPlayer(SoundEvents.BLOCK_ANVIL_LAND, SoundCategory.BLOCKS, 1f, 1f);
        }
        velocityModified = true;
    }
    @Override protected void writeCustomDataToNbt(NbtCompound nbt) {
        if (guardian != null) nbt.putUuid("Guardian", guardian);
        nbt.putDouble("HomeX",home.x); nbt.putDouble("HomeY",home.y); nbt.putDouble("HomeZ",home.z);
        nbt.putByte("Mode",mode()); nbt.putFloat("AnvilScale",scale()); nbt.putInt("AnvilSizeVersion",2);
        nbt.putLong("ReturnRemaining",Math.max(0,returnAt-getWorld().getTime()));
    }
    @Override protected void readCustomDataFromNbt(NbtCompound nbt) {
        guardian=nbt.containsUuid("Guardian") ? nbt.getUuid("Guardian") : null;
        home=new Vec3d(nbt.getDouble("HomeX"),nbt.getDouble("HomeY"),nbt.getDouble("HomeZ"));
        if (!Double.isFinite(home.lengthSquared())) home=getPos();
        float savedScale = nbt.getFloat("AnvilScale");
        if (TikiSettings.between(savedScale,4,24)) {
            if (nbt.getInt("AnvilSizeVersion") < 2)
                savedScale = (float)Math.max(4, savedScale * TikiEncounterConfig.ANVIL_RESIZE_FACTOR);
            dataTracker.set(SCALE,savedScale);
        }
        dataTracker.set(MODE,(byte)Math.clamp(nbt.getByte("Mode"),0,2));
        returnAt=getWorld().getTime()+Math.clamp(nbt.getLong("ReturnRemaining"),0,1200);
        setNoGravity(mode()!=FALLING); calculateDimensions();
    }
}
