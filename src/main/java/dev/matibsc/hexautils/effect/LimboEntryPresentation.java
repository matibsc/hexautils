package dev.matibsc.hexautils.effect;

/** Presentation timing and the nontransparent region of the supplied, unchanged title PNG. */
public final class LimboEntryPresentation {
    public static final int TEXTURE_WIDTH = 2200, TEXTURE_HEIGHT = 1700;
    public static final int SOURCE_X = 70, SOURCE_Y = 550, SOURCE_WIDTH = 2100, SOURCE_HEIGHT = 510;
    public static final double FADE_IN_SECONDS = 0.2, HOLD_SECONDS = 3, FADE_OUT_SECONDS = 0.6;
    public static final double DURATION_SECONDS = FADE_IN_SECONDS + HOLD_SECONDS + FADE_OUT_SECONDS;
    public record Layout(double x, double y, double scale) {}
    private LimboEntryPresentation() {}

    public static float opacity(double elapsedSeconds) {
        if (!Double.isFinite(elapsedSeconds) || elapsedSeconds <= 0 || elapsedSeconds >= DURATION_SECONDS) return 0;
        if (elapsedSeconds < FADE_IN_SECONDS) return (float)smooth(elapsedSeconds / FADE_IN_SECONDS);
        if (elapsedSeconds <= FADE_IN_SECONDS + HOLD_SECONDS) return 1;
        return (float)smooth((DURATION_SECONDS - elapsedSeconds) / FADE_OUT_SECONDS);
    }
    private static double smooth(double value) { return value * value * (3 - 2 * value); }

    public static Layout layout(int windowWidth, int windowHeight) {
        double width = Math.max(1, windowWidth), height = Math.max(1, windowHeight);
        double scale = Math.min(width * 0.68 / SOURCE_WIDTH, height * 0.18 / SOURCE_HEIGHT) * 0.70;
        return new Layout((width - SOURCE_WIDTH * scale) / 2, height * 0.06, scale);
    }
}
