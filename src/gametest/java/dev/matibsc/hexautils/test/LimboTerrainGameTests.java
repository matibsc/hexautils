package dev.matibsc.hexautils.test;

import dev.matibsc.hexautils.world.limbo.LimboTerrain;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import java.util.stream.IntStream;
import java.util.ArrayDeque;
import static dev.matibsc.hexautils.world.limbo.LimboWorldgenParameters.*;

/** Checks geometry and generation invariants without depending on the friend's client-only registry. */
public final class LimboTerrainGameTests implements FabricGameTest {
    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="limbo-terrain", tickLimit=30)
    public void samplesAreDeterministicAcrossWorkersAndChunkBoundaries(TestContext ctx) {
        var terrain = new LimboTerrain(123456789L);
        var copy = new LimboTerrain(123456789L);
        var other = new LimboTerrain(-987654321L);
        var columns = new LimboTerrain.Column[256];
        IntStream.range(0, columns.length).parallel().forEach(i ->
                columns[i] = terrain.sample(i * 79 - 12000, i * -113 + 9000));
        int differentSeedColumns = 0;
        for (int i = 0; i < columns.length; i++) {
            int x = i * 79 - 12000, z = i * -113 + 9000;
            var sampled = columns[i];
            var expected = copy.sample(x, z);
            ctx.assertTrue(sampled.floorY() == expected.floorY()
                    && sampled.ceilingBottomY() == expected.ceilingBottomY()
                    && sampled.mountain() == expected.mountain(), "Seed and coordinates must fully determine terrain");
            for (int y = 5; y < WORLD_HEIGHT - 5; y += 7) {
                ctx.assertTrue(sampled.isFloorBlackstone(y) == expected.isFloorBlackstone(y)
                        && sampled.isCeilingBlackstone(y) == expected.isCeilingBlackstone(y),
                        "Geological patches must not depend on worker ordering");
            }
            if (sampled.floorY() != other.sample(x, z).floorY()) differentSeedColumns++;
        }
        ctx.assertTrue(differentSeedColumns > 200, "Different seeds must create substantially different terrain");
        for (int chunk = -64; chunk <= 64; chunk++) {
            int edgeX = chunk * 16;
            for (int z = -512; z <= 512; z += 64) {
                var left = terrain.sample(edgeX - 1, z);
                var right = terrain.sample(edgeX, z);
                ctx.assertTrue(Math.abs(left.floorY() - right.floorY()) <= 8
                        && Math.abs(left.ceilingBottomY() - right.ceilingBottomY()) <= 3,
                        "Noise must stay continuous across positive and negative chunk seams");
            }
        }
        ctx.complete();
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="limbo-terrain", tickLimit=30)
    public void lakesRetainCoastalShelvesDeepBasinsAndAnIrregularRoof(TestContext ctx) {
        int samples = 0, ocean = 0, deep = 0, shallow = 0, raisedHills = 0;
        int minOceanFloor = SEA_LEVEL, maxOceanFloor = 0;
        int roofMin = WORLD_HEIGHT, roofMax = 0;
        int coastalColumns = 0, offshoreColumns = 0;
        long coastalFloorSum = 0, offshoreFloorSum = 0;
        double threshold = 1 - MOUNTAIN_FREQUENCY;
        double shelfWidth = SHALLOW_SHELF_RADIUS * LAND_NOISE_SCALE / MOUNTAIN_WIDTH;
        for (long seed : new long[]{0, 1, 123456789, -982451653}) {
            var terrain = new LimboTerrain(seed);
            int seedSamples = 0, seedOcean = 0;
            for (int x = -4096; x < 4096; x += 64) for (int z = -4096; z < 4096; z += 64) {
                var c = terrain.sample(x, z);
                samples++; seedSamples++;
                ctx.assertTrue(c.floorY() >= MIN_WORLD_Y + BEDROCK_THICKNESS
                        && c.floorY() < c.ceilingBottomY() - 30,
                        "Floor must stay above bottom bedrock with a generous playable gap below the roof");
                ctx.assertTrue(c.ceilingBottomY() < MIN_WORLD_Y + WORLD_HEIGHT - BEDROCK_THICKNESS,
                        "Solid roof must hide the upper bedrock");
                roofMin = Math.min(roofMin, c.ceilingBottomY()); roofMax = Math.max(roofMax, c.ceilingBottomY());
                if (c.floorY() < SEA_LEVEL - 1) {
                    ocean++; seedOcean++;
                    if (c.floorY() <= 30) deep++;
                    if (c.floorY() >= 45) shallow++;
                    minOceanFloor = Math.min(minOceanFloor, c.floorY());
                    maxOceanFloor = Math.max(maxOceanFloor, c.floorY());
                    if (c.landMask() >= threshold - shelfWidth * 0.25) {
                        coastalColumns++; coastalFloorSum += c.floorY();
                    } else if (c.landMask() < threshold - shelfWidth) {
                        offshoreColumns++; offshoreFloorSum += c.floorY();
                    }
                }
                if (c.floorY() + 1 >= SEA_LEVEL + 30) raisedHills++;
            }
            ctx.assertTrue(seedOcean > seedSamples * 0.30 && seedOcean < seedSamples * 0.50,
                    "Each tested seed must mix mostly connected land with substantial lakes and islands");
        }
        ctx.assertTrue(deep > ocean * 0.25 && shallow > ocean * 0.10,
                "Ocean must contain a substantial mix of deep basins and shallow shelves");
        ctx.assertTrue(minOceanFloor <= 10 && maxOceanFloor >= 50,
                "Submarine relief must vary at macro scale rather than fixed water depth");
        ctx.assertTrue(raisedHills > samples * 0.05 && roofMax - roofMin >= 20,
                "Moderate hills and an irregular roof must both be present");
        ctx.assertTrue(coastalColumns > 100 && offshoreColumns > 100
                        && coastalFloorSum / (double) coastalColumns > offshoreFloorSum / (double) offshoreColumns + 20,
                "Shared continentality must raise coastal shelves substantially above offshore basins");
        ctx.complete();
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="limbo-terrain", tickLimit=30)
    public void realTerrainStaysBelowFortyFiveBlocksAndUsesGentleSlopes(TestContext ctx) {
        int aboveWater = 0, gentleSlopes = 0, steepestSlope = 0, tallestSurface = SEA_LEVEL;
        for (long seed : new long[]{0, 1, 123456789, -982451653}) {
            var terrain = new LimboTerrain(seed);
            for (int x = -4096; x < 4096; x += 48) for (int z = -4096; z < 4096; z += 48) {
                var c = terrain.sample(x, z);
                int surface = c.floorY() + 1;
                ctx.assertTrue(surface <= SEA_LEVEL + 45,
                        "Actual solid surface must never exceed 45 blocks above sea level, including local relief");
                tallestSurface = Math.max(tallestSurface, surface);
                if (surface <= SEA_LEVEL) continue;
                aboveWater++;
                int slope = Math.max(Math.abs(c.floorY() - terrain.sample(x + 1, z).floorY()),
                        Math.abs(c.floorY() - terrain.sample(x, z + 1).floorY()));
                steepestSlope = Math.max(steepestSlope, slope);
                if (slope <= 1) gentleSlopes++;
            }
        }
        ctx.assertTrue(tallestSurface >= SEA_LEVEL + 35 && aboveWater > 10000,
                "Representative seeds must still contain substantial hills rather than flat land");
        ctx.assertTrue(steepestSlope <= 3 && gentleSlopes > aboveWater * 0.95,
                "Exposed hills must have predominantly one-block steps without the old abrupt mountain walls");
        ctx.complete();
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="limbo-terrain", tickLimit=30)
    public void waterFormsMultipleMediumAndLargeLakesWithIslands(TestContext ctx) {
        int closedMediumLakes = 0, closedLargeLakes = 0, enclosedIslands = 0;
        int gridSize = 256, step = 32;
        for (long seed : new long[]{1, 123456789}) {
            var terrain = new LimboTerrain(seed);
            boolean[] water = new boolean[gridSize * gridSize];
            for (int gx = 0; gx < gridSize; gx++) for (int gz = 0; gz < gridSize; gz++)
                water[gx * gridSize + gz] = terrain.sample(gx * step - 4096, gz * step - 4096).floorY() < SEA_LEVEL - 1;
            boolean[] visited = new boolean[water.length];
            int waterCells = 0, largestWaterBody = 0;
            for (boolean wet : water) if (wet) waterCells++;
            var queue = new ArrayDeque<Integer>();
            for (int start = 0; start < water.length; start++) {
                if (visited[start]) continue;
                boolean wet = water[start], touchesBoundary = false;
                int size = 0;
                queue.add(start); visited[start] = true;
                while (!queue.isEmpty()) {
                    int current = queue.removeFirst(), x = current / gridSize, z = current % gridSize;
                    size++;
                    if (x == 0 || z == 0 || x == gridSize - 1 || z == gridSize - 1) touchesBoundary = true;
                    if (x > 0) visitComponentNeighbor(current - gridSize, wet, water, visited, queue);
                    if (x + 1 < gridSize) visitComponentNeighbor(current + gridSize, wet, water, visited, queue);
                    if (z > 0) visitComponentNeighbor(current - 1, wet, water, visited, queue);
                    if (z + 1 < gridSize) visitComponentNeighbor(current + 1, wet, water, visited, queue);
                }
                if (wet) {
                    largestWaterBody = Math.max(largestWaterBody, size);
                    if (!touchesBoundary && size >= 64 && size < 256) closedMediumLakes++;
                    if (!touchesBoundary && size >= 256) closedLargeLakes++;
                } else if (!touchesBoundary && size >= 16) enclosedIslands++;
            }
            ctx.assertTrue(largestWaterBody < waterCells * 0.60,
                    "Most water must be divided between several lake systems instead of one dominant ocean");
        }
        ctx.assertTrue(closedMediumLakes >= 4 && closedLargeLakes >= 4 && enclosedIslands >= 2,
                "Geometry must contain several enclosed medium/large lakes and isolated land masses");
        ctx.complete();
    }

    private static void visitComponentNeighbor(int cell, boolean wet, boolean[] water, boolean[] visited,
                                               ArrayDeque<Integer> queue) {
        if (!visited[cell] && water[cell] == wet) {
            visited[cell] = true;
            queue.addLast(cell);
        }
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="limbo-terrain", tickLimit=30)
    public void coherentGeologicalPatchesNeverEnterMountainBases(TestContext ctx) {
        var terrain = new LimboTerrain(1);
        int floorBlocks = 0, floorBlackstone = 0, roofBlocks = 0, roofBlackstone = 0;
        int adjacentSame = 0, adjacentPairs = 0, mountainColumns = 0, underwaterBases = 0;
        for (int x = -3072; x < 3072; x += 48) for (int z = -3072; z < 3072; z += 48) {
            var c = terrain.sample(x, z);
            if (c.mountain()) {
                mountainColumns++;
                if (c.floorY() < SEA_LEVEL) underwaterBases++;
                for (int y = BEDROCK_THICKNESS; y <= c.floorY(); y += 4)
                    ctx.assertTrue(!c.isFloorBlackstone(y), "Entire mountain mass and its submerged base must be Limbo stone");
            } else {
                for (int y = BEDROCK_THICKNESS; y <= c.floorY(); y += 4) {
                    floorBlocks++; if (c.isFloorBlackstone(y)) floorBlackstone++;
                }
                var next = terrain.sample(x + 1, z);
                if (!next.mountain()) {
                    adjacentPairs++;
                    if (c.isFloorBlackstone(10) == next.isFloorBlackstone(10)) adjacentSame++;
                }
            }
            for (int y = c.ceilingBottomY(); y < WORLD_HEIGHT - BEDROCK_THICKNESS; y += 4) {
                roofBlocks++; if (c.isCeilingBlackstone(y)) roofBlackstone++;
            }
        }
        ctx.assertTrue(mountainColumns > 1000 && underwaterBases > 100,
                "Sampling must exercise both exposed mountains and protected submerged bases");
        ctx.assertTrue(floorBlackstone > floorBlocks * 0.10 && floorBlackstone < floorBlocks * 0.40
                        && roofBlackstone > roofBlocks * 0.10 && roofBlackstone < roofBlocks * 0.45,
                "Limbo stone must dominate while blackstone remains visible in both geological regions");
        ctx.assertTrue(adjacentSame > adjacentPairs * 0.95,
                "Blackstone must occur in coherent patches, never alternating checkerboard pixels");
        ctx.complete();
    }
}
