package dev.matibsc.hexautils.client.resurrection;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;

final class ResurrectionPanelSounds {
    private ResurrectionPanelSounds() {}
    static void play(SoundEvent sound) {
        var client = MinecraftClient.getInstance();
        if (client != null) client.getSoundManager().play(PositionedSoundInstance.master(sound, 1, .65f));
    }
}
