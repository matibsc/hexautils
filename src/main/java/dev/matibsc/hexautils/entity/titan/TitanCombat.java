package dev.matibsc.hexautils.entity.titan;

/** Server-owned mutually exclusive abilities. Visual fields are a compact deterministic snapshot. */
public final class TitanCombat {
    public static final byte NONE = 0, ROLL = 1, PUNCH = 2, JUMP = 3, FIREBALL = 4;
    private final LimboTitanEntity titan;
    private TitanAbility ability;
    private long started;
    private int cooldown;

    TitanCombat(LimboTitanEntity titan) { this.titan = titan; }
    public boolean active() { return ability != null; }
    public boolean rolling() { return ability != null && ability.type() == ROLL; }
    public int cooldown() { return cooldown; }
    public boolean physicallyRolling() { return rolling() && titan.getWorld().getTime() - started >= TitanWaveGeometry.ROLL_INTRO_TICKS; }

    private boolean available(boolean manual) {
        return !titan.getWorld().isClient && titan.canStartManualAttack() && !active() && (manual || cooldown == 0);
    }

    public boolean toggleRoll() {
        if (titan.getWorld().isClient) return false;
        if (rolling()) { cancel(); return true; }
        if (!available(true)) return false;
        begin(ROLL, Integer.MAX_VALUE, titan.settings().rollSpeed, titan.getWidth());
        ability = new TitanRollAttack(titan);
        return true;
    }

    public boolean startPunch() { return startPunch(true); }
    public boolean startPunch(boolean manual) {
        if (!available(manual)) return false;
        int duration = TitanWaveGeometry.PUNCH_IMPACT_TICK + (int) Math.ceil(titan.settings().punchRange / titan.settings().punchSpeed) + 2;
        begin(PUNCH, duration, titan.settings().punchSpeed, titan.settings().punchRange);
        ability = new TitanPunchAttack(titan);
        return true;
    }

    public boolean startJump() {
        if (!available(true)) return false;
        int duration = TitanWaveGeometry.JUMP_IMPACT_TICK + (int) Math.ceil(TitanWaveGeometry.MAX_JUMP_RANGE / titan.settings().jumpSpeed) + 2;
        begin(JUMP, duration, titan.settings().jumpSpeed, TitanWaveGeometry.MAX_JUMP_RANGE);
        ability = new TitanJumpAttack(titan);
        return true;
    }

    public boolean startFireball() {
        if (!available(true)) return false;
        begin(FIREBALL, TitanFireballGeometry.duration(titan.settings().fireballSpeed),
                titan.settings().fireballSpeed, TitanFireballGeometry.MAX_RANGE);
        ability = new TitanFireballAttack(titan);
        return true;
    }

    private void begin(byte type, int duration, double speed, double range) {
        titan.clearWalk();
        titan.setTarget(null);
        titan.stopMovement();
        started = titan.getWorld().getTime();
        cooldown = Math.max(120, duration == Integer.MAX_VALUE ? 120 : duration + 40);
        titan.trackAttack(type, duration, speed, range);
    }

    public void cancel() {
        if (titan.getWorld().isClient) return;
        if (ability != null) ability.cancel();
        ability = null;
        titan.endAttack(true);
        titan.stopMovement();
    }

    public void resetTimers() { cancel(); cooldown = 0; }
    void restoreCooldown(int value) { cooldown = Math.clamp(value, 0, 12000); }

    void beforeMovement() {
        if (cooldown > 0) cooldown--;
        if (!active()) return;
        if (!titan.canStartManualAttack()) { cancel(); return; }
        if (rolling()) titan.trackRollSpeed(titan.settings().rollSpeed);
        ability.beforeMovement(titan.getWorld().getTime() - started);
    }

    void afterMovement() {
        if (!active()) return;
        long elapsed = titan.getWorld().getTime() - started;
        ability.afterMovement(elapsed);
        if (ability.finished(elapsed)) {
            ability = null;
            titan.endAttack(false);
            titan.stopMovement();
        }
    }
}
