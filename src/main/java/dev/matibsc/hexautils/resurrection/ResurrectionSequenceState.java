package dev.matibsc.hexautils.resurrection;

/** The shared clock is server-owned; clients interpolate between these phase boundaries. */
public final class ResurrectionSequenceState {
    public static final int DURATION_TICKS = 720;
    public static final int APPEAR_TICKS = 350, DESCENT_TICKS = 500, LANDING_TICKS = 620;
    public enum Phase { ACTIVATION, ORBITS, BEAM, APPEARANCE, DESCENT, APPROACH, RESURRECTED, DISSIPATION }
    private ResurrectionSequenceState() { }
    public static Phase phase(double tick) {
        if (tick < 100) return Phase.ACTIVATION;
        if (tick < 200) return Phase.ORBITS;
        if (tick < APPEAR_TICKS) return Phase.BEAM;
        if (tick < DESCENT_TICKS) return Phase.APPEARANCE;
        if (tick < 560) return Phase.DESCENT;
        if (tick < LANDING_TICKS) return Phase.APPROACH;
        if (tick < 660) return Phase.RESURRECTED;
        return Phase.DISSIPATION;
    }
    public static double descent(double elapsed) {
        double t = Math.clamp((elapsed - DESCENT_TICKS) / (LANDING_TICKS - DESCENT_TICKS), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
