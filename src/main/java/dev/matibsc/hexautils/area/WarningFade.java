package dev.matibsc.hexautils.area;

import dev.matibsc.hexautils.effect.EarthquakeMotion;

/** A reversible fade preserves the current opacity when quickly exiting and reentering. */
public final class WarningFade {
    private double from, target, started;
    public void set(boolean active, double now, double seconds) {
        double next = active ? 1 : 0; if (target == next) return;
        from = opacity(now, seconds); target = next; started = now;
    }
    public double opacity(double now, double seconds) {
        return from + (target - from) * EarthquakeMotion.ease((now - started) / seconds);
    }
    public void clear() { from = target = started = 0; }
}
