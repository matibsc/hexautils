package dev.matibsc.hexautils.world.limbo;

import static dev.matibsc.hexautils.world.limbo.LimboWorldgenParameters.*;

/**
 * Immutable per-world fields. Each column is sampled once; filling its vertical blocks only
 * interpolates geological samples and reads heights. No registry access or shared mutable RNG.
 */
public final class LimboTerrain {
    private final Noise land;
    private final Noise landWarpX;
    private final Noise landWarpZ;
    private final Noise mountainHeight;
    private final Noise mountainRidges;
    private final Noise seabedDepth;
    private final Noise basin;
    private final Noise underwaterRelief;
    private final Noise floorMix;
    private final Noise ceiling;
    private final Noise ceilingRelief;
    private final Noise ceilingMix;

    public LimboTerrain(long seed) {
        land = new Noise(seed, 0x243f6a8885a308d3L);
        landWarpX = new Noise(seed, 0x72ef6388974ba5d3L);
        landWarpZ = new Noise(seed, 0x31c907f3460c82a9L);
        mountainHeight = new Noise(seed, 0x13198a2e03707344L);
        mountainRidges = new Noise(seed, 0xa4093822299f31d0L);
        seabedDepth = new Noise(seed, 0x082efa98ec4e6c89L);
        basin = new Noise(seed, 0x452821e638d01377L);
        underwaterRelief = new Noise(seed, 0xbe5466cf34e90c6cL);
        floorMix = new Noise(seed, 0xc0ac29b7c97c50ddL);
        ceiling = new Noise(seed, 0x3f84d5b5b5470917L);
        ceilingRelief = new Noise(seed, 0x9216d5d98979fb1bL);
        ceilingMix = new Noise(seed, 0xd1310ba698dfb5acL);
    }

    public Column sample(int blockX, int blockZ) {
        double macroScale = LAND_NOISE_SCALE / MOUNTAIN_WIDTH;
        // Gradient fBm has no lattice-centred maxima. Rotated octaves and gentle domain warping
        // break the round, regularly spaced domes produced by interpolating random corner heights.
        double warpScale = macroScale * 0.8;
        double x = blockX + landWarpX.gradient(blockX * warpScale + 17.4,
                blockZ * warpScale - 9.1, 0) * LAND_DOMAIN_WARP_STRENGTH;
        double z = blockZ + landWarpZ.gradient(blockX * warpScale - 5.8,
                blockZ * warpScale + 13.7, 0) * LAND_DOMAIN_WARP_STRENGTH;
        double macro = land.fractal(x * macroScale, z * macroScale, 4);
        double landMask = clamp(0.5 + macro * 0.5, 0, 1);
        double landThreshold = 1 - MOUNTAIN_FREQUENCY;
        double shelfWidth = clamp(SHALLOW_SHELF_RADIUS * macroScale, 0.025, 0.45);
        double shelf = smooth(landThreshold - shelfWidth, landThreshold, landMask);
        boolean aboveWater = landMask >= landThreshold;
        // The upper shelf belongs to the mountain base, so it is solid Limbo stone too.
        boolean mountain = landMask >= landThreshold - shelfWidth * 0.30;

        double depth = seabedDepth.sample(blockX * SEABED_NOISE_SCALE, blockZ * SEABED_NOISE_SCALE, 0);
        double basinField = smooth(-0.15, 0.8,
                basin.sample(blockX * DEEP_BASIN_FREQUENCY, blockZ * DEEP_BASIN_FREQUENCY, 0));
        double offshore = 1 - smooth(landThreshold - shelfWidth * 1.4, landThreshold, landMask);
        double relief = underwaterRelief.sample(blockX * UNDERWATER_RELIEF_NOISE_SCALE,
                blockZ * UNDERWATER_RELIEF_NOISE_SCALE, 0) * UNDERWATER_RELIEF_STRENGTH;
        double openFloor = SEA_LEVEL - SEABED_BASE_DEPTH + depth * SEABED_DEPTH_VARIATION
                - basinField * offshore * DEEP_BASIN_STRENGTH + relief;
        double floor = lerp(openFloor, SEA_LEVEL - 1,
                clamp(shelf * SHALLOW_SHELF_STRENGTH, 0, 1));

        if (aboveWater) {
            double landInterior = clamp((landMask - landThreshold) / Math.max(0.001, 1 - landThreshold), 0, 1);
            double profile = smooth(0, 0.30, landInterior);
            double heightField = clamp(0.5 + 0.62 * mountainHeight.fractal(
                    blockX * MOUNTAIN_HEIGHT_NOISE_SCALE, blockZ * MOUNTAIN_HEIGHT_NOISE_SCALE, 3), 0, 1);
            double reliefFraction = mountainRidges.fractal(blockX * MOUNTAIN_RIDGE_NOISE_SCALE,
                    blockZ * MOUNTAIN_RIDGE_NOISE_SCALE, 2) * MOUNTAIN_RIDGE_STRENGTH
                    / Math.max(1, MOUNTAIN_MAX_HEIGHT - MOUNTAIN_MIN_HEIGHT);
            // Detail modulates the amplitude inside its range, rather than adding above the cap.
            heightField = clamp(heightField + reliefFraction, 0, 1);
            double amplitude = lerp(MOUNTAIN_MIN_HEIGHT, MOUNTAIN_MAX_HEIGHT, heightField);
            floor = SEA_LEVEL - 1 + profile * amplitude;
        }

        int floorY = (int) Math.floor(clamp(floor, MIN_WORLD_Y + BEDROCK_THICKNESS,
                SEA_LEVEL + MOUNTAIN_MAX_HEIGHT - 1));
        double ceilingY = CEILING_BASE_HEIGHT
                + ceiling.sample(blockX * CEILING_NOISE_SCALE, blockZ * CEILING_NOISE_SCALE, 0) * CEILING_RELIEF_STRENGTH
                + ceilingRelief.sample(blockX * CEILING_NOISE_SCALE * 2.7,
                blockZ * CEILING_NOISE_SCALE * 2.7, 0) * CEILING_RELIEF_STRENGTH * 0.20;
        int ceilingBottom = (int) Math.floor(clamp(ceilingY,
                SEA_LEVEL + MOUNTAIN_MAX_HEIGHT + 35, MIN_WORLD_Y + WORLD_HEIGHT - BEDROCK_THICKNESS - 1));

        int floorSliceStart = Math.floorDiv(MIN_WORLD_Y, FLOOR_MIX_VERTICAL_SCALE) * FLOOR_MIX_VERTICAL_SCALE;
        double[] floorSlices = mountain ? null : geology(floorMix, blockX, blockZ,
                FLOOR_BLOCK_NOISE_SCALE, floorSliceStart, floorY, FLOOR_MIX_VERTICAL_SCALE);
        int ceilingSliceStart = Math.floorDiv(ceilingBottom, CEILING_MIX_VERTICAL_SCALE) * CEILING_MIX_VERTICAL_SCALE;
        double[] ceilingSlices = geology(ceilingMix, blockX, blockZ, CEILING_BLOCK_NOISE_SCALE,
                ceilingSliceStart, MIN_WORLD_Y + WORLD_HEIGHT - 1, CEILING_MIX_VERTICAL_SCALE);
        return new Column(floorY, ceilingBottom, mountain, landMask, floorSliceStart, floorSlices,
                ceilingSliceStart, ceilingSlices);
    }

    private static double[] geology(Noise noise, int x, int z, double scale, int startY, int endY, int verticalScale) {
        int count = Math.floorDiv(endY - startY, verticalScale) + 2;
        double[] slices = new double[count];
        for (int i = 0; i < count; i++) {
            int slice = Math.floorDiv(startY, verticalScale) + i;
            slices[i] = noise.sample(x * scale, z * scale, slice);
        }
        return slices;
    }

    public static final class Column {
        private final int floorY;
        private final int ceilingBottomY;
        private final boolean mountain;
        private final double landMask;
        private final int floorSliceStart;
        private final double[] floorSlices;
        private final int ceilingSliceStart;
        private final double[] ceilingSlices;

        private Column(int floorY, int ceilingBottomY, boolean mountain, double landMask,
                       int floorSliceStart, double[] floorSlices, int ceilingSliceStart, double[] ceilingSlices) {
            this.floorY = floorY;
            this.ceilingBottomY = ceilingBottomY;
            this.mountain = mountain;
            this.landMask = landMask;
            this.floorSliceStart = floorSliceStart;
            this.floorSlices = floorSlices;
            this.ceilingSliceStart = ceilingSliceStart;
            this.ceilingSlices = ceilingSlices;
        }

        /** Last solid floor block; water begins at floorY + 1. */
        public int floorY() { return floorY; }
        /** First solid roof block; the ceiling above it is continuous. */
        public int ceilingBottomY() { return ceilingBottomY; }
        /** Includes the upper submerged mountain base, where blackstone is forbidden. */
        public boolean mountain() { return mountain; }
        public double landMask() { return landMask; }

        public boolean isFloorBlackstone(int y) {
            return !mountain && mixed(floorSlices, y - floorSliceStart,
                    FLOOR_MIX_VERTICAL_SCALE, BLACKSTONE_FLOOR_RATIO);
        }

        public boolean isCeilingBlackstone(int y) {
            return mixed(ceilingSlices, y - ceilingSliceStart,
                    CEILING_MIX_VERTICAL_SCALE, BLACKSTONE_CEILING_RATIO);
        }

        private static boolean mixed(double[] slices, int relativeY, int verticalScale, double ratio) {
            if (ratio <= 0) return false;
            if (ratio >= 1) return true;
            int lower = Math.max(0, Math.min(slices.length - 2, Math.floorDiv(relativeY, verticalScale)));
            double position = clamp((relativeY - lower * verticalScale) / (double) verticalScale, 0, 1);
            double value = lerp(slices[lower], slices[lower + 1], fade(position));
            return smooth(-0.8, 0.8, value) > 1 - ratio;
        }
    }

    private static double clamp(double value, double min, double max) { return Math.max(min, Math.min(max, value)); }
    private static double lerp(double a, double b, double delta) { return a + (b - a) * delta; }
    private static double smooth(double low, double high, double value) {
        double t = clamp((value - low) / (high - low), 0, 1);
        return t * t * (3 - 2 * t);
    }
    private static double fade(double value) { return value * value * value * (value * (value * 6 - 15) + 10); }

    /** Coherent quintic value noise. Lattice values are hashes, never mutable PRNG state. */
    private static final class Noise {
        private final long seed;
        Noise(long worldSeed, long salt) { seed = mix(worldSeed ^ salt); }
        double sample(double x, double z, int layer) {
            long ix = (long) Math.floor(x), iz = (long) Math.floor(z);
            double tx = fade(x - ix), tz = fade(z - iz);
            return lerp(lerp(value(ix, iz, layer), value(ix + 1, iz, layer), tx),
                    lerp(value(ix, iz + 1, layer), value(ix + 1, iz + 1, layer), tx), tz);
        }
        double gradient(double x, double z, int layer) {
            long ix = (long) Math.floor(x), iz = (long) Math.floor(z);
            double dx = x - ix, dz = z - iz;
            return lerp(lerp(dot(ix, iz, layer, dx, dz), dot(ix + 1, iz, layer, dx - 1, dz), fade(dx)),
                    lerp(dot(ix, iz + 1, layer, dx, dz - 1),
                            dot(ix + 1, iz + 1, layer, dx - 1, dz - 1), fade(dx)), fade(dz));
        }
        double fractal(double x, double z, int octaves) {
            double value = 0, weight = 1, total = 0;
            for (int octave = 0; octave < octaves; octave++) {
                value += gradient(x, z, octave) * weight;
                total += weight;
                // Non-axis-aligned octave domains avoid aligned ridges and repetitive square cells.
                double nextX = (x * 0.8 + z * 0.6) * 2.03 + 11.7;
                z = (z * 0.8 - x * 0.6) * 2.03 - 7.3;
                x = nextX;
                weight *= 0.5;
            }
            return value * 1.6 / total;
        }
        private double dot(long x, long z, int layer, double dx, double dz) {
            return switch ((int) (hash(x, z, layer) & 7)) {
                case 0 -> dx;
                case 1 -> -dx;
                case 2 -> dz;
                case 3 -> -dz;
                case 4 -> (dx + dz) * 0.7071067811865476;
                case 5 -> (dx - dz) * 0.7071067811865476;
                case 6 -> (-dx + dz) * 0.7071067811865476;
                default -> (-dx - dz) * 0.7071067811865476;
            };
        }
        private double value(long x, long z, int layer) {
            return (hash(x, z, layer) >>> 11) * 0x1.0p-52 - 1;
        }
        private long hash(long x, long z, int layer) {
            return mix(seed ^ mix(x * 0x9e3779b97f4a7c15L)
                    ^ mix(z * 0xc2b2ae3d27d4eb4fL) ^ mix(layer * 0x165667b19e3779f9L));
        }
        private static long mix(long value) {
            value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
            value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
            return value ^ (value >>> 31);
        }
    }
}
