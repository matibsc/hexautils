package dev.matibsc.hexautils.mixin;

import net.minecraft.server.world.OptionalChunk;
import net.minecraft.server.world.ServerChunkManager;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import java.util.concurrent.CompletableFuture;

/** Server-thread-only chunk request that returns without pumping tasks until generation finishes. */
@Mixin(ServerChunkManager.class)
public interface ServerChunkManagerInvoker {
    @Invoker("getChunkFuture")
    CompletableFuture<OptionalChunk<Chunk>> hexautils$requestChunkFuture(int chunkX, int chunkZ,
                                                                       ChunkStatus status, boolean create);
}
