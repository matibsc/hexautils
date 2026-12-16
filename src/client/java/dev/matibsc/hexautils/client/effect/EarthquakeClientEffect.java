package dev.matibsc.hexautils.client.effect;

import dev.matibsc.hexautils.client.mixin.*;
import dev.matibsc.hexautils.config.AreaEffectsConfig;
import dev.matibsc.hexautils.effect.EarthquakeMotion;
import dev.matibsc.hexautils.network.EarthquakePayload;
import dev.matibsc.hexautils.registry.ModSounds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.Source;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.sound.SoundCategory;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import java.util.concurrent.atomic.AtomicBoolean;

/** Reads the actual audio playhead on Minecraft's sound executor. No OpenAL call on the render thread. */
public final class EarthquakeClientEffect {
    private record Sample(double seconds, long observedAt, int state) {}
    private static final class Playback {
        final AtomicBoolean reading = new AtomicBoolean();
        volatile Sample sample;
        void observe(Source source) {
            try {
                int pointer = ((SoundSourceAccessor) source).hexautils$pointer();
                int state = AL10.alGetSourcei(pointer, AL10.AL_SOURCE_STATE);
                sample = new Sample(AL10.alGetSourcef(pointer, AL11.AL_SEC_OFFSET), System.nanoTime(), state);
            } finally { reading.set(false); }
        }
    }
    private static ClientWorld world;
    private static EarthquakePayload event;
    private static LocalEffectSound sound;
    private static Playback playback;
    private static long requestedAt, lastRead;
    private static boolean audibleStarted, fallback;
    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(EarthquakePayload.ID, (payload, context) -> {
            if (!Double.isFinite(payload.duration()) || payload.duration() <= 0 || payload.duration() > 120) return;
            clear(context.client()); world = context.client().world; event = payload;
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world != world || client.player == null) clear(client);
            else frame(client);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear(client));
    }
    public static EarthquakeMotion.Offset frame(MinecraftClient client) {
        if (event == null || client.world == null || client.world != world || client.player == null
                || !client.world.getRegistryKey().getValue().equals(event.dimension())) return EarthquakeMotion.Offset.ZERO;
        long now = System.nanoTime();
        if (sound == null) {
            if (client.world.getTime() < event.startTick() || client.isPaused()) return EarthquakeMotion.Offset.ZERO;
            sound = new LocalEffectSound(ModSounds.EARTHQUAKE, false, AreaEffectsConfig.get().earthquakeVolume);
            playback = new Playback(); requestedAt = now; lastRead = 0;
            fallback = AreaEffectsConfig.get().earthquakeVolume == 0 || client.options.getSoundVolume(SoundCategory.MASTER) == 0
                    || client.options.getSoundVolume(SoundCategory.AMBIENT) == 0;
            client.getSoundManager().play(sound);
        }
        if (client.isPaused()) return EarthquakeMotion.Offset.ZERO;
        var system = ((SoundManagerAccessor)client.getSoundManager()).hexautils$soundSystem();
        var source = ((SoundSystemAccessor)system).hexautils$sources().get(sound);
        if (audibleStarted && (source == null || source.isStopped())) {
            clear(client); return EarthquakeMotion.Offset.ZERO;
        }
        if (source != null && now - lastRead >= 8_000_000 && playback.reading.compareAndSet(false, true)) {
            lastRead = now; source.run(playback::observe);
        }
        Sample sample = playback.sample;
        double seconds;
        if (sample != null && sample.state == AL10.AL_PLAYING) {
            audibleStarted = true; fallback = false;
            seconds = sample.seconds + (now - sample.observedAt) * 1e-9;
        } else if (audibleStarted && (sample == null || sample.state == AL10.AL_STOPPED || source == null || source.isStopped())) {
            clear(client); return EarthquakeMotion.Offset.ZERO;
        } else if (sample != null && sample.state == AL10.AL_PAUSED) return EarthquakeMotion.Offset.ZERO;
        else if (fallback || now - requestedAt > 1_000_000_000L) seconds = (now - requestedAt) * 1e-9;
        else return EarthquakeMotion.Offset.ZERO; // Wait for the preloaded audio to actually start.
        if (seconds >= event.duration()) {
            // Native playback ends at its final sample. Do not truncate its last buffer using an approximate timer.
            if (fallback || !audibleStarted) clear(client);
            return EarthquakeMotion.Offset.ZERO;
        }
        return EarthquakeMotion.at(seconds, event.duration(), event.seed(), AreaEffectsConfig.get());
    }
    public static void clear(MinecraftClient client) {
        if (sound != null) client.getSoundManager().stop(sound);
        world = null; event = null; sound = null; playback = null; audibleStarted = fallback = false;
    }
}
