package dev.matibsc.hexautils.compat;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import org.slf4j.LoggerFactory;

/** Resolves external blocks after their mod has initialized, without copying or registering content. */
public final class HexasafioBlocks {
    public static final String MOD_ID = "hexasafio";
    public static final Identifier BLACK_LIMBO_STONE = Identifier.of(MOD_ID, "piedra_negra_del_limbo");

    private HexasafioBlocks() {}

    public static void initialize() {
        var loader = FabricLoader.getInstance();
        var metadata = loader.getModContainer(MOD_ID).orElseThrow(() ->
                new IllegalStateException(loader.getEnvironmentType() == EnvType.SERVER
                        ? "Hexa Utils necesita Hexasafio para servidor en mods (hexasafio-server-1.0.0.jar). La version de cliente no se carga en un servidor dedicado."
                        : "Hexa Utils necesita Hexasafio para cliente en mods (hexasafio-client-1.0.0.jar).")).getMetadata();
        // All external main entrypoints have finished before either kind of server starts.
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            var stone = require(BLACK_LIMBO_STONE);
            if (stone == Blocks.AIR) throw new IllegalStateException("Hexasafio's limbo stone resolves to air");
            var ids = Registries.BLOCK.getIds().stream().filter(id -> MOD_ID.equals(id.getNamespace())).sorted().toList();
            LoggerFactory.getLogger("hexautils/hexasafio").info(
                    "Hexasafio {} ready on {} server: {} blocks; resolved {} -> {}",
                    metadata.getVersion().getFriendlyString(), server.isDedicated() ? "dedicated" : "integrated",
                    ids.size(), BLACK_LIMBO_STONE, stone.getClass().getName());
        });
    }

    public static Block require(Identifier id) {
        if (!MOD_ID.equals(id.getNamespace()))
            throw new IllegalArgumentException("Expected a Hexasafio block ID: " + id);
        // BLOCK is a defaulted registry: get() alone would silently return air for a missing ID.
        if (!Registries.BLOCK.containsId(id))
            throw new IllegalStateException("Required external block is not registered: " + id);
        return Registries.BLOCK.get(id);
    }
}
