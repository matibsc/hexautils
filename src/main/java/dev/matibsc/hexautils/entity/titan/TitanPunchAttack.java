package dev.matibsc.hexautils.entity.titan;

final class TitanPunchAttack extends TitanWaveAttack {
    TitanPunchAttack(LimboTitanEntity titan) { super(titan); }
    @Override public byte type() { return TitanCombat.PUNCH; }
    @Override protected double damage() { return titan.settings().punchDamage; }
    @Override protected double horizontalImpulse() { return 2.45; }
    @Override protected double upwardImpulse() { return 0.42; }
}
