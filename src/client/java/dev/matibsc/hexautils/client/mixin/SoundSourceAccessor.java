package dev.matibsc.hexautils.client.mixin;

import net.minecraft.client.sound.Source;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Source.class)
public interface SoundSourceAccessor {
    @Accessor("pointer") int hexautils$pointer();
}
