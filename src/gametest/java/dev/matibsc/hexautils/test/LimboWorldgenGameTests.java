package dev.matibsc.hexautils.test;

import dev.matibsc.hexautils.compat.HexasafioBlocks;
import dev.matibsc.hexautils.registry.ModFluids;
import dev.matibsc.hexautils.world.limbo.LimboChunkGenerator;
import dev.matibsc.hexautils.world.limbo.LimboWorldgen;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import org.slf4j.LoggerFactory;

import static dev.matibsc.hexautils.world.limbo.LimboWorldgenParameters.*;

public final class LimboWorldgenGameTests implements FabricGameTest {
    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
    public void dimensionAndRealChunksMatchColumnSamplesWithSealedBounds(TestContext ctx) {
        var world = ctx.getWorld().getServer().getWorld(LimboWorldgen.WORLD_KEY);
        ctx.assertTrue(world != null, "Limbo dimension must be loaded from its data files");
        ctx.assertTrue(world.getBottomY() == MIN_WORLD_Y && world.getHeight() == WORLD_HEIGHT,
                "Dimension type and generator must share vertical bounds");
        ctx.assertTrue(!world.getDimension().ultrawarm() && world.getDimension().hasCeiling()
                && !world.getDimension().hasSkyLight(), "Liquid-compatible enclosed dimension");
        var generator = world.getChunkManager().getChunkGenerator();
        ctx.assertTrue(generator instanceof LimboChunkGenerator && generator.getSeaLevel() == SEA_LEVEL,
                "Custom generator registered and sea level is 63");
        var stone = HexasafioBlocks.require(HexasafioBlocks.BLACK_LIMBO_STONE);
        ctx.assertTrue(Registries.BLOCK.getId(stone).equals(HexasafioBlocks.BLACK_LIMBO_STONE), "Exact external registry ID");
        var noise = world.getChunkManager().getNoiseConfig();
        int[][] samples = new int[3][];
        // Use fresh regions when checking the revised terrain against previously saved test worlds.
        for (int x = 6144; x <= 10240 && (samples[0] == null || samples[1] == null || samples[2] == null); x += 96) {
            for (int z = 6144; z <= 10240; z += 96) {
                var column = generator.getColumnSample(x, z, world, noise);
                int floor = SEA_LEVEL + (int) MOUNTAIN_MAX_HEIGHT + 2;
                while (floor > MIN_WORLD_Y && !column.getState(floor).isOf(stone)
                        && !column.getState(floor).isOf(Blocks.BLACKSTONE)) floor--;
                if (samples[0] == null && floor <= 30) samples[0] = new int[]{x, z, floor};
                if (samples[1] == null && floor >= 45 && floor < SEA_LEVEL - 1) samples[1] = new int[]{x, z, floor};
                if (samples[2] == null && floor + 1 >= SEA_LEVEL + 30) samples[2] = new int[]{x, z, floor};
                if (samples[0] != null && samples[1] != null && samples[2] != null) break;
            }
        }
        var position = new BlockPos.Mutable();
        for (int i = 0; i < samples.length; i++) {
            var sample = samples[i];
            ctx.assertTrue(sample != null, "Find representative deep lake, shelf and moderate hill");
            int x = sample[0], z = sample[1], floor = sample[2];
            var chunk = world.getChunk(x >> 4, z >> 4);
            var expected = generator.getColumnSample(x, z, world, noise);
            for (int y = MIN_WORLD_Y; y < MIN_WORLD_Y + WORLD_HEIGHT; y++) {
                var actual = chunk.getBlockState(position.set(x, y, z));
                ctx.assertTrue(actual.equals(expected.getState(y)), "Generated chunk must match preview at Y=" + y);
            }
            for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
                int px = chunk.getPos().getStartX() + dx, pz = chunk.getPos().getStartZ() + dz;
                for (int layer = 0; layer < BEDROCK_THICKNESS; layer++) {
                    ctx.assertTrue(chunk.getBlockState(position.set(px, MIN_WORLD_Y + layer, pz)).isOf(Blocks.BEDROCK), "Sealed bottom");
                    ctx.assertTrue(chunk.getBlockState(position.set(px, MIN_WORLD_Y + WORLD_HEIGHT - 1 - layer, pz)).isOf(Blocks.BEDROCK), "Sealed top");
                }
            }
            ctx.assertTrue(generator.getHeight(x, z, Heightmap.Type.WORLD_SURFACE_WG, world, noise)
                    == chunk.sampleHeightmap(Heightmap.Type.WORLD_SURFACE, x & 15, z & 15) + 1,
                    "Generator and final chunk heightmaps agree on solid ceiling");
            if (i < 2) {
                for (int y = floor + 1; y < SEA_LEVEL; y++)
                    ctx.assertTrue(expected.getState(y).getFluidState().isOf(ModFluids.LIMBO_WATER), "Ocean filled with real Limbo sources");
                ctx.assertTrue(expected.getState(SEA_LEVEL).isAir(), "Open interior above sea level 63");
            } else {
                ctx.assertTrue(floor + 1 <= SEA_LEVEL + 45,
                        "Actual generated hill surface must stay within 45 blocks above the water");
                for (int y = MIN_WORLD_Y + BEDROCK_THICKNESS; y <= floor; y++)
                    ctx.assertTrue(expected.getState(y).isOf(stone), "Whole mountain contains only external Limbo stone");
            }
            LoggerFactory.getLogger("hexautils/limbo-test").info("Generated Limbo test chunk ({}, {}): x={} z={} floor={} waterDepth={}",
                    x >> 4, z >> 4, x, z, floor, Math.max(0, SEA_LEVEL - floor - 1));
        }
        ctx.complete();
    }
}
