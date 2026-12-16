package dev.matibsc.hexautils.resurrection;

/** Pure palette math: lower actual scene lighting while retaining emissive/fullbright texels. */
public final class ResurrectionAtmospherePalette {
    private ResurrectionAtmospherePalette() { }

    public static float clamp(float intensity) {
        return Float.isFinite(intensity) ? Math.max(0, Math.min(1, intensity)) : 0;
    }

    public static double skyFactor(float intensity) { return 1 - 0.997 * clamp(intensity); }
    public static double cloudFactor(float intensity) { return 1 - 0.998 * clamp(intensity); }
    public static double fogFactor(float intensity) { return 1 - 0.994 * clamp(intensity); }
    public static float celestialAlpha(float alpha, float intensity) { return alpha * (1 - clamp(intensity)); }

    /** Storyboard envelope: fully dark at10–26s, then restores the world by33s. */
    public static float darknessForSequence(double seconds) {
        if (!Double.isFinite(seconds) || seconds <= 0 || seconds >= 33) return 0;
        double in = smoothstep(0, 10, seconds);
        double out = 1 - smoothstep(26, 33, seconds);
        return (float)(in * out);
    }

    public static int skyColor(int argb, float intensity) {
        double factor = skyFactor(intensity);
        if (factor == 1) return argb;
        return (argb & 0xFF000000) | channel((argb >>> 16) & 255, factor) << 16
                | channel((argb >>> 8) & 255, factor) << 8 | channel(argb & 255, factor);
    }

    /** Minecraft 1.21.1 NativeImage lightmap texels are ABGR, with X representing block light. */
    public static int lightmapColor(int abgr, int blockLight, float intensity) {
        float darkness = clamp(intensity);
        if (darkness == 0 || blockLight >= 15) return abgr;
        double blockEmission = Math.pow(Math.max(0, blockLight) / 15.0, 4);
        double minimum = 0.012 + blockEmission * 0.42;
        double factor = 1 - darkness + minimum * darkness;
        int red = channel(abgr & 255, factor * (1 - darkness * 0.08));
        int green = channel((abgr >>> 8) & 255, factor * (1 - darkness * 0.02));
        int blue = channel((abgr >>> 16) & 255, factor * (1 + darkness * 0.08));
        return (abgr & 0xFF000000) | blue << 16 | green << 8 | red;
    }

    private static int channel(int channel, double factor) {
        return Math.max(0, Math.min(255, (int)Math.round(channel * factor)));
    }

    private static double smoothstep(double start, double end, double value) {
        double t = Math.max(0, Math.min(1, (value - start) / (end - start)));
        return t * t * (3 - 2 * t);
    }
}
