package dev.matibsc.hexautils.entity.titan;

import net.minecraft.nbt.NbtCompound;

/** Per-boss settings. Only validated server commands change these values. */
public final class TitanSettings {
    public double rollDamage = 28, rollSpeed = 0.8;
    public double punchDamage = 27, punchSpeed = 1.25, punchRange = 36;
    public double jumpDamage = 18, jumpSpeed = 1.5;
    public double fireballDamage = 12, fireballSpeed = 1.25;
    public int fireballGhosts = 10;

    public static boolean between(double value, double min, double max) {
        return Double.isFinite(value) && value >= min && value <= max;
    }

    public boolean setRoll(double damage, double speed) {
        if (!between(damage, 0, 200) || !between(speed, 0.1, 2)) return false;
        rollDamage = damage;
        rollSpeed = speed;
        return true;
    }

    public boolean setPunch(double damage, double speed, double range) {
        if (!between(damage, 0, 200) || !between(speed, 0.25, 4) || !between(range, 4, 96)) return false;
        punchDamage = damage;
        punchSpeed = speed;
        punchRange = range;
        return true;
    }

    public boolean setJump(double damage, double speed) {
        if (!between(damage, 0, 200) || !between(speed, 0.25, 4)) return false;
        jumpDamage = damage;
        jumpSpeed = speed;
        return true;
    }

    public boolean setFireball(double damage, double speed, double ghosts) {
        if (!between(damage, 0, 200) || !between(speed, 0.25, 4)
                || !between(ghosts, 0, 40) || ghosts != Math.rint(ghosts)) return false;
        fireballDamage = damage;
        fireballSpeed = speed;
        fireballGhosts = (int) ghosts;
        return true;
    }

    public NbtCompound write() {
        var tag = new NbtCompound();
        tag.putDouble("RollDamage", rollDamage);
        tag.putDouble("RollSpeed", rollSpeed);
        tag.putDouble("PunchDamage", punchDamage);
        tag.putDouble("PunchSpeed", punchSpeed);
        tag.putDouble("PunchRange", punchRange);
        tag.putDouble("JumpDamage", jumpDamage);
        tag.putDouble("JumpSpeed", jumpSpeed);
        tag.putDouble("FireballDamage", fireballDamage);
        tag.putDouble("FireballSpeed", fireballSpeed);
        tag.putInt("FireballGhosts", fireballGhosts);
        return tag;
    }

    public void read(NbtCompound tag) {
        if (tag.contains("RollDamage")) setRoll(tag.getDouble("RollDamage"), tag.getDouble("RollSpeed"));
        if (tag.contains("PunchDamage")) setPunch(tag.getDouble("PunchDamage"), tag.getDouble("PunchSpeed"), tag.getDouble("PunchRange"));
        if (tag.contains("JumpDamage")) setJump(tag.getDouble("JumpDamage"), tag.getDouble("JumpSpeed"));
        if (tag.contains("FireballDamage")) setFireball(tag.getDouble("FireballDamage"), tag.getDouble("FireballSpeed"), tag.getDouble("FireballGhosts"));
    }
}
