package dev.matibsc.hexautils.entity.titan;

final class TitanJumpAttack extends TitanWaveAttack {
    TitanJumpAttack(LimboTitanEntity titan) { super(titan); }
    @Override public byte type() { return TitanCombat.JUMP; }
    @Override protected double damage() { return titan.settings().jumpDamage; }
    @Override protected double horizontalImpulse() { return 0.93; }
    @Override protected double upwardImpulse() { return 1.7; }
}
