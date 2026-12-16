package dev.matibsc.hexautils.encounter;

/** One-way king progression. Anvil landing/reset is an independent lifecycle. */
public enum TikiEncounterState {
    NORMAL_GUARDIAN, ANVIL_FALLING, GUARDIAN_CRUSHED,
    KING_PHASE_1_FLEE, KING_PHASE_1_RETURN, GUARDIAN_RECOVERED_1,
    KING_PHASE_2_FLEE, KING_PHASE_2_RETURN, GUARDIAN_RECOVERED_2,
    KING_PHASE_3_FLEE, KING_DEFEATED, ENCOUNTER_CANCELLED;

    public boolean fleeing() { return this == KING_PHASE_1_FLEE || this == KING_PHASE_2_FLEE || this == KING_PHASE_3_FLEE; }
    public boolean returning() { return this == KING_PHASE_1_RETURN || this == KING_PHASE_2_RETURN; }
    public boolean kingActive() { return fleeing() || returning(); }
    public boolean crushed() { return this == GUARDIAN_CRUSHED || kingActive() || this == KING_DEFEATED; }
    public boolean guardianActive() { return this == NORMAL_GUARDIAN || this == GUARDIAN_RECOVERED_1 || this == GUARDIAN_RECOVERED_2; }
}
