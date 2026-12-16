package dev.matibsc.hexautils.mixin;

import net.minecraft.server.ServerConfigEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Ban-list UUIDs are authoritative and must not be reconstructed from display names. */
@Mixin(ServerConfigEntry.class)
public interface ServerConfigEntryAccessor {
    @Accessor("key") Object hexautils$getKey();
}
