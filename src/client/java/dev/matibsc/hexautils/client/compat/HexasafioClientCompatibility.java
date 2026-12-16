package dev.matibsc.hexautils.client.compat;

import dev.matibsc.hexautils.compat.HexasafioBlocks;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import org.slf4j.LoggerFactory;
import java.util.Set;

/** The supplied external archive registers its common content from its client entrypoint. */
public final class HexasafioClientCompatibility {
    private HexasafioClientCompatibility() {}

    public static void initialize() {
        // CLIENT_STARTED runs after all client entrypoints, independent of their load order.
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            var log = LoggerFactory.getLogger("hexautils/hexasafio");
            var metadata = FabricLoader.getInstance().getModContainer(HexasafioBlocks.MOD_ID)
                    .orElseThrow().getMetadata();
            var block = HexasafioBlocks.require(HexasafioBlocks.BLACK_LIMBO_STONE);
            if (block == Blocks.AIR) throw new IllegalStateException("Hexasafio's limbo stone resolves to air");
            var ids = Registries.BLOCK.getIds().stream()
                    .filter(id -> HexasafioBlocks.MOD_ID.equals(id.getNamespace())).sorted().toList();
            log.info("Hexasafio {} loaded with Hexa Utils: {} blocks; resolved {} -> {}",
                    metadata.getVersion().getFriendlyString(), ids.size(),
                    HexasafioBlocks.BLACK_LIMBO_STONE, block.getClass().getName());
            var useful = Set.of("piedra_negra_del_limbo", "piedra_rosa_del_limbo", "acero_de_limbo",
                    "agua_del_limbo", "bloque_del_limbo_luminoso", "bloque_de_limbo_luminoso",
                    "heno_de_tiki", "tablones_antiguos", "ladrillos_de_adobe_antiguos", "bloque_borg",
                    "ladrillo_borg", "bloque_de_nereida", "cristal_de_dilitio");
            log.info("Verified external block IDs: {}", ids.stream().filter(id -> useful.contains(id.getPath())).toList());
            log.debug("Registered Hexasafio blocks: {}", ids);
        });
    }
}
