package dev.matibsc.hexautils.resurrection;

/** Coordinates of the supplied 500×400 artwork; all elements share one uniform scale. */
public final class ResurrectionPanelLayout {
    public static final int TEXTURE_WIDTH = 500, TEXTURE_HEIGHT = 400;
    public static final int SOURCE_X = 0, SOURCE_Y = 0, WIDTH = 500, HEIGHT = 400;
    public static final int VISIBLE_ROWS = 1;
    public static final int HEAD_X = 175, HEAD_Y = 126, HEAD_SIZE = 150, NAME_Y = 50;
    public static final int PREVIOUS_X = 50, NEXT_X = 378, ARROW_Y = 166, ARROW_WIDTH = 72, ARROW_HEIGHT = 63;
    public static final int BUTTON_X = 211, BUTTON_Y = 300, BUTTON_WIDTH = 77, BUTTON_HEIGHT = 74;
    public static final double SCREEN_WIDTH_FRACTION = .265;
    public static final int MAX_WIDTH = 240, MIN_READABLE_WIDTH = 140;
    private ResurrectionPanelLayout() {}
    public static Layout fit(int screenWidth, int screenHeight) {
        double availableWidth = Math.max(1, screenWidth - 16), availableHeight = Math.max(1, screenHeight - 24);
        double preferredWidth = Math.min(MAX_WIDTH, Math.max(MIN_READABLE_WIDTH, screenWidth * SCREEN_WIDTH_FRACTION));
        double scale = Math.min(Math.min(preferredWidth, availableWidth) / WIDTH, availableHeight / HEIGHT);
        return new Layout((screenWidth - WIDTH * scale) / 2, (screenHeight - HEIGHT * scale) / 2, scale);
    }
    public record Layout(double left, double top, double scale) {
        public int x(double x) { return (int)Math.round(left + x * scale); }
        public int y(double y) { return (int)Math.round(top + y * scale); }
        public int size(double size) { return Math.max(1, (int)Math.round(size * scale)); }
        public double sourceX(double x) { return (x - left) / scale; }
        public double sourceY(double y) { return (y - top) / scale; }
        public boolean contains(double x, double y) {
            return sourceX(x) >= 0 && sourceX(x) < WIDTH && sourceY(y) >= 0 && sourceY(y) < HEIGHT;
        }
    }
}
