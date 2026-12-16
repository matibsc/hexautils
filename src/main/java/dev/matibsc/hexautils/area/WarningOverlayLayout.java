package dev.matibsc.hexautils.area;

public record WarningOverlayLayout(double scale, double x, double y) {
    public static WarningOverlayLayout cover(int width, int height) {
        double scale = Math.max(width / 1920.0, height / 1080.0);
        return new WarningOverlayLayout(scale, (width - 1920 * scale) / 2, (height - 1080 * scale) / 2);
    }
}
