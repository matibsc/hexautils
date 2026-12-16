package dev.matibsc.hexautils.entity;

import dev.matibsc.hexautils.config.GuardianTikiConfig;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Mutable only on the server. An attack takes a snapshot when it starts. */
public final class TikiSettings {
    public double spinDamage, spinSpeed, dashMinimumDistance, dashSpeed;
    public int dashDuration;
    private BlockPos platePosition;
    private BlockPos anvilHome;
    public BlockPos anvilHome() { return anvilHome; }
    public boolean setAnvilHome(World world,double x,double y,double z) {
        if(!between(x,-29999984,29999984)||!between(z,-29999984,29999984)||!between(y,world.getBottomY(),world.getTopY()+1024)
                ||x!=Math.rint(x)||y!=Math.rint(y)||z!=Math.rint(z))return false;
        var pos=new BlockPos((int)x,(int)y,(int)z);if(!world.getWorldBorder().contains(pos))return false;
        anvilHome=pos;return true;
    }
    public BlockPos platePosition() { return platePosition; }
    public void clearPlatePosition() { platePosition = null; }
    public boolean setPlatePosition(World world, double x, double y, double z) {
        if (!between(x, -29999984, 29999984) || !between(z, -29999984, 29999984)
                || !between(y, world.getBottomY(), world.getTopY() - 1)
                || x != Math.rint(x) || y != Math.rint(y) || z != Math.rint(z)) return false;
        BlockPos pos = new BlockPos((int)x, (int)y, (int)z);
        if (!world.getWorldBorder().contains(pos.add(-2,0,-2)) || !world.getWorldBorder().contains(pos.add(2,0,2))) return false;
        platePosition = pos; return true;
    }

    public TikiSettings() {
        var config = GuardianTikiConfig.get();
        spinDamage = config.spinDamage;
        spinSpeed = config.spinSpeed;
        dashMinimumDistance = config.dashMinimumDistance;
        dashSpeed = config.dashSpeed;
        dashDuration = config.dashDuration;
    }

    public static boolean between(double value, double min, double max) {
        return Double.isFinite(value) && value >= min && value <= max;
    }

    public boolean setSpin(double damage, double speed) {
        if (!between(damage, 0, 200) || !between(speed, 0.25, 8)) return false;
        spinDamage = damage;
        spinSpeed = speed;
        return true;
    }

    public boolean setDash(double minimumDistance, double speed, double milliseconds) {
        if (!between(minimumDistance, 1, 128) || !between(speed, 0.1, 4)
                || !between(milliseconds, 50, 3000) || milliseconds != Math.rint(milliseconds)) return false;
        dashMinimumDistance = minimumDistance;
        dashSpeed = speed;
        dashDuration = (int) milliseconds;
        return true;
    }

    public NbtCompound write() {
        var tag = new NbtCompound();
        tag.putDouble("SpinDamage", spinDamage);
        tag.putDouble("SpinSpeed", spinSpeed);
        tag.putDouble("DashMinimumDistance", dashMinimumDistance);
        tag.putDouble("DashSpeed", dashSpeed);
        tag.putInt("DashDuration", dashDuration);
        if (platePosition != null) tag.putLong("PlatePosition", platePosition.asLong());
        if (anvilHome != null) { tag.putInt("AnvilHomeX",anvilHome.getX());tag.putInt("AnvilHomeY",anvilHome.getY());tag.putInt("AnvilHomeZ",anvilHome.getZ()); }
        return tag;
    }

    public void read(NbtCompound tag) {
        platePosition = tag.contains("PlatePosition", 4) ? BlockPos.fromLong(tag.getLong("PlatePosition")) : null;
        anvilHome=tag.contains("AnvilHomeX",3)?new BlockPos(tag.getInt("AnvilHomeX"),tag.getInt("AnvilHomeY"),tag.getInt("AnvilHomeZ")):null;
        setSpin(tag.getDouble("SpinDamage"), tag.getDouble("SpinSpeed"));
        double minimum = tag.contains("DashMinimumDistance") ? tag.getDouble("DashMinimumDistance") : tag.getDouble("DashRange");
        if (!tag.contains("DashMinimumDistance") && minimum == 30) minimum = GuardianTikiConfig.get().dashMinimumDistance;
        setDash(minimum, tag.getDouble("DashSpeed"), tag.getInt("DashDuration"));
    }
}
