package dev.matibsc.hexautils.entity;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;

/** Reuses vanilla pathfinding, while the entity owns windup, damage and cooldown. */
public final class GuardianTikiMeleeGoal extends MeleeAttackGoal {
    private final GuardianTikiEntity guardian;

    public GuardianTikiMeleeGoal(GuardianTikiEntity guardian) {
        super(guardian, 1, true);
        this.guardian = guardian;
    }

    @Override public boolean canStart() { return guardian.canTargetNaturally() && super.canStart(); }
    @Override public boolean shouldContinue() { return guardian.canTargetNaturally() && super.shouldContinue(); }

    @Override
    public void tick() {
        if (guardian.isSpinning()) {
            guardian.getNavigation().stop();
            return;
        }
        super.tick();
    }

    @Override
    protected void attack(LivingEntity target) { guardian.beginSpin(target); }
}
