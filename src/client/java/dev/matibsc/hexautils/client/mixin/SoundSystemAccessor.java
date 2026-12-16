package dev.matibsc.hexautils.client.mixin;

import net.minecraft.client.sound.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.Map;

@Mixin(SoundSystem.class)
public interface SoundSystemAccessor {
    @Accessor("sources") Map<SoundInstance, Channel.SourceManager> hexautils$sources();
}
