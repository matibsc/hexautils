package dev.matibsc.hexautils.client.effect;

import net.minecraft.client.sound.AbstractSoundInstance;
import net.minecraft.sound.*;
import net.minecraft.util.math.random.Random;

/** Listener-relative audio. OpenAL loops the preloaded static buffer without tick restarts. */
public final class LocalEffectSound extends AbstractSoundInstance {
    public LocalEffectSound(SoundEvent event, boolean looping, double level) {
        super(event, SoundCategory.AMBIENT, Random.create());
        relative = true; attenuationType = AttenuationType.NONE;
        repeat = looping; repeatDelay = 0; pitch = 1; volume = (float)level;
    }
}
