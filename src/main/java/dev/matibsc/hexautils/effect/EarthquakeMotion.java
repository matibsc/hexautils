package dev.matibsc.hexautils.effect;

import dev.matibsc.hexautils.config.AreaEffectsConfig;

/** Frame-rate independent coherent waves and interpolated noise; never changes a player entity. */
public final class EarthquakeMotion {
    public record Offset(double x, double y, double yaw, double pitch) {
        public static final Offset ZERO = new Offset(0, 0, 0, 0);
    }
    public static double envelope(double seconds, double duration, AreaEffectsConfig c) {
        if (seconds <= 0 || seconds >= duration) return 0;
        double attack = seconds < c.earthquakeRampSoft ? 0.3 * ease(seconds / c.earthquakeRampSoft)
                : seconds < c.earthquakeFullIntensityAt ? 0.3 + 0.7 * ease((seconds - c.earthquakeRampSoft) / (c.earthquakeFullIntensityAt - c.earthquakeRampSoft)) : 1;
        return attack * ease(Math.min(1, (duration - seconds) / c.earthquakeFadeOut));
    }
    public static Offset at(double seconds, double duration, long seed, AreaEffectsConfig c) {
        double gain = envelope(seconds, duration, c); if (gain == 0) return Offset.ZERO;
        double variation = 0.9 + 0.1 * noise(seconds * 0.9, seed);
        double translate = gain * variation * c.cameraTranslationStrength, rotate = gain * variation * c.cameraRotationStrength;
        return new Offset(wave(seconds, seed, c.cameraShakeFrequency) * translate,
                wave(seconds, seed + 71, c.cameraShakeFrequency * 1.13) * translate * 0.7,
                wave(seconds, seed + 139, c.cameraShakeFrequency * 0.77) * rotate,
                wave(seconds, seed + 227, c.cameraShakeFrequency * 0.93) * rotate * 0.65);
    }
    private static double wave(double t, long seed, double frequency) {
        double phase = hash(seed) * Math.PI;
        return 0.3 * Math.sin(t * 2 * Math.PI * 1.7 + phase)
                + 0.28 * Math.sin(t * 2 * Math.PI * frequency + phase * 0.7)
                + 0.3 * noise(t * frequency * 1.4, seed)
                + 0.12 * Math.pow(Math.sin(t * 2 * Math.PI * 2.9 + phase), 7);
    }
    private static double noise(double t, long seed) {
        long cell = (long)Math.floor(t); double mix = ease(t - cell);
        return hash(cell + seed) * (1 - mix) + hash(cell + seed + 1) * mix;
    }
    private static double hash(long x) {
        x = (x ^ x >>> 30) * 0xbf58476d1ce4e5b9L; x = (x ^ x >>> 27) * 0x94d049bb133111ebL;
        return ((x ^ x >>> 31) >>> 11) * 0x1.0p-53 * 2 - 1;
    }
    public static double ease(double t) { t = Math.clamp(t, 0, 1); return t * t * (3 - 2 * t); }
}
