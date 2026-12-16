package dev.matibsc.hexautils.world.limbo;

import dev.matibsc.hexautils.HexaUtils;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

public final class LimboWorldgen {
    public static final Identifier ID = Identifier.of(HexaUtils.MOD_ID, "limbo");
    public static final RegistryKey<World> WORLD_KEY = RegistryKey.of(RegistryKeys.WORLD, ID);

    private LimboWorldgen() {}

    public static void initialize() {
        Registry.register(Registries.CHUNK_GENERATOR, ID, LimboChunkGenerator.CODEC);
    }
}
