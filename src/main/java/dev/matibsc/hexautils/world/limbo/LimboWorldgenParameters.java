package dev.matibsc.hexautils.world.limbo;

/** All distances are blocks, heights are absolute Y unless described as an amplitude. */
public final class LimboWorldgenParameters {
    public static final int SEA_LEVEL = 63;
    public static final int MIN_WORLD_Y = 0;
    public static final int WORLD_HEIGHT = 256;
    public static final int BEDROCK_THICKNESS = 5;

    /** Total terrain surface height above the sea; coastal slopes can be lower. */
    public static final double MOUNTAIN_MIN_HEIGHT = 20;
    public static final double MOUNTAIN_MAX_HEIGHT = 45;
    /** Fraction of the macro mask admitted as land; increase for more mountain masses. */
    public static final double MOUNTAIN_FREQUENCY = 0.53;
    /** Multiplier of mountain/base width, independent of their vertical height. */
    public static final double MOUNTAIN_WIDTH = 1.15;
    /** Inverse macro wavelength. Lower values create larger land masses and lakes. */
    public static final double LAND_NOISE_SCALE = 0.0032;
    public static final double LAND_DOMAIN_WARP_STRENGTH = 75;
    public static final double MOUNTAIN_HEIGHT_NOISE_SCALE = 0.0053;
    public static final double MOUNTAIN_RIDGE_NOISE_SCALE = 0.018;
    public static final double MOUNTAIN_RIDGE_STRENGTH = 2;

    /** Typical open-ocean water depth, modified by the independent depth and basin fields. */
    public static final double SEABED_BASE_DEPTH = 30;
    public static final double SEABED_DEPTH_VARIATION = 18;
    public static final double SEABED_NOISE_SCALE = 0.0035;
    /** Inverse wavelength: larger values put deep depressions closer together. */
    public static final double DEEP_BASIN_FREQUENCY = 0.0019;
    public static final double DEEP_BASIN_STRENGTH = 20;
    public static final double SHALLOW_SHELF_STRENGTH = 1.0;
    /** Approximate coastal transition width, translated into the shared macro field. */
    public static final double SHALLOW_SHELF_RADIUS = 35;
    public static final double UNDERWATER_RELIEF_STRENGTH = 3.5;
    public static final double UNDERWATER_RELIEF_NOISE_SCALE = 0.025;

    /** Desired geological share. Thresholded coherent fields produce patches rather than pixels. */
    public static final double BLACKSTONE_FLOOR_RATIO = 0.23;
    public static final double FLOOR_BLOCK_NOISE_SCALE = 0.03125;
    public static final int FLOOR_MIX_VERTICAL_SCALE = 16;

    public static final int CEILING_BASE_HEIGHT = 225;
    public static final double CEILING_RELIEF_STRENGTH = 15;
    public static final double CEILING_NOISE_SCALE = 0.009;
    public static final double BLACKSTONE_CEILING_RATIO = 0.28;
    public static final double CEILING_BLOCK_NOISE_SCALE = 0.025;
    public static final int CEILING_MIX_VERTICAL_SCALE = 16;

    private LimboWorldgenParameters() {}
}
