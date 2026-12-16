package dev.matibsc.hexautils.world.limbo;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.matibsc.hexautils.compat.HexasafioBlocks;
import dev.matibsc.hexautils.registry.ModFluids;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeAccess;
import net.minecraft.world.biome.source.FixedBiomeSource;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.Blender;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.noise.NoiseConfig;

import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static dev.matibsc.hexautils.world.limbo.LimboWorldgenParameters.*;

/** Ocean and mountain columns enclosed by continuous bedrock and a separate rock ceiling. */
public final class LimboChunkGenerator extends ChunkGenerator {
    public static final MapCodec<LimboChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(Biome.REGISTRY_CODEC.fieldOf("biome").forGetter(generator -> generator.biome))
                    .apply(instance, LimboChunkGenerator::new));

    private static final BlockState AIR = Blocks.AIR.getDefaultState();
    private static final BlockState BEDROCK = Blocks.BEDROCK.getDefaultState();
    private static final BlockState BLACKSTONE = Blocks.BLACKSTONE.getDefaultState();
    private final RegistryEntry<Biome> biome;
    private final ConcurrentMap<NoiseConfig, LimboTerrain> terrains = new ConcurrentHashMap<>();
    private volatile BlockState limboStone;

    public LimboChunkGenerator(RegistryEntry<Biome> biome) {
        super(new FixedBiomeSource(biome));
        this.biome = biome;
    }

    private LimboTerrain terrain(NoiseConfig noise) {
        return terrains.computeIfAbsent(noise, config -> new LimboTerrain(config
                .getOrCreateRandomDeriver(LimboWorldgen.ID).split("terrain").nextLong()));
    }

    private BlockState stone() {
        // Registry lookup is deferred until world generation, after external entrypoints finished.
        var state = limboStone;
        if (state == null) limboStone = state = HexasafioBlocks.require(HexasafioBlocks.BLACK_LIMBO_STONE).getDefaultState();
        return state;
    }

    private static BlockState blockAt(LimboTerrain.Column column, int y, BlockState stone, BlockState water) {
        int top = MIN_WORLD_Y + WORLD_HEIGHT;
        if (y < MIN_WORLD_Y || y >= top) return AIR;
        if (y < MIN_WORLD_Y + BEDROCK_THICKNESS || y >= top - BEDROCK_THICKNESS) return BEDROCK;
        if (y >= column.ceilingBottomY()) return column.isCeilingBlackstone(y) ? BLACKSTONE : stone;
        if (y <= column.floorY()) return column.isFloorBlackstone(y) ? BLACKSTONE : stone;
        if (y < SEA_LEVEL) return water;
        return AIR;
    }

    @Override public CompletableFuture<Chunk> populateNoise(Blender blender, NoiseConfig noise,
                                                            StructureAccessor structures, Chunk chunk) {
        var terrain = terrain(noise);
        var stone = stone();
        var water = ModFluids.LIMBO_WATER_BLOCK.getDefaultState();
        return CompletableFuture.supplyAsync(() -> {
            var position = new BlockPos.Mutable();
            int startX = chunk.getPos().getStartX(), startZ = chunk.getPos().getStartZ();
            int bottom = Math.max(MIN_WORLD_Y, chunk.getBottomY());
            int top = Math.min(MIN_WORLD_Y + WORLD_HEIGHT, chunk.getTopY());
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                var column = terrain.sample(startX + x, startZ + z);
                for (int y = bottom; y < top; y++) {
                    var state = blockAt(column, y, stone, water);
                    if (!state.isAir()) chunk.setBlockState(position.set(startX + x, y, startZ + z), state, false);
                }
            }
            Heightmap.populateHeightmaps(chunk, EnumSet.of(Heightmap.Type.WORLD_SURFACE_WG, Heightmap.Type.OCEAN_FLOOR_WG));
            return chunk;
        }, Util.getMainWorkerExecutor());
    }

    @Override public VerticalBlockSample getColumnSample(int x, int z, HeightLimitView world, NoiseConfig noise) {
        var column = terrain(noise).sample(x, z);
        var states = new BlockState[world.getHeight()];
        var stone = stone();
        var water = ModFluids.LIMBO_WATER_BLOCK.getDefaultState();
        for (int i = 0; i < states.length; i++) states[i] = blockAt(column, world.getBottomY() + i, stone, water);
        return new VerticalBlockSample(world.getBottomY(), states);
    }

    @Override public int getHeight(int x, int z, Heightmap.Type heightmap, HeightLimitView world, NoiseConfig noise) {
        // Every heightmap predicate sees the unbroken solid bedrock roof.
        return Math.min(MIN_WORLD_Y + WORLD_HEIGHT, world.getTopY());
    }

    @Override protected MapCodec<? extends ChunkGenerator> getCodec() { return CODEC; }
    @Override public int getMinimumY() { return MIN_WORLD_Y; }
    @Override public int getWorldHeight() { return WORLD_HEIGHT; }
    @Override public int getSeaLevel() { return SEA_LEVEL; }
    @Override public int getSpawnHeight(HeightLimitView world) { return SEA_LEVEL + 1; }
    @Override public void buildSurface(ChunkRegion region, StructureAccessor structures, NoiseConfig noise, Chunk chunk) { }
    @Override public void carve(ChunkRegion region, long seed, NoiseConfig noise, BiomeAccess biomes,
                                StructureAccessor structures, Chunk chunk, GenerationStep.Carver step) { }
    @Override public void populateEntities(ChunkRegion region) { }

    @Override public void getDebugHudText(List<String> lines, NoiseConfig noise, BlockPos pos) {
        var column = terrain(noise).sample(pos.getX(), pos.getZ());
        lines.add("Limbo: floor=" + column.floorY() + " ceiling=" + column.ceilingBottomY()
                + " sea=" + SEA_LEVEL + " land=" + String.format(java.util.Locale.ROOT, "%.3f", column.landMask()));
    }
}
