package dev.matibsc.hexautils.effect;

import java.io.IOException;
import java.nio.*;

/** Duration from the packaged Vorbis stream's final sample, never a rounded stopwatch value. */
public final class EffectAudio {
    public static final double EARTHQUAKE_DURATION = duration("earthquake");
    public static final double WARNING_DURATION = duration("area_warning");
    private static double duration(String sound) {
        try (var stream = EffectAudio.class.getResourceAsStream("/assets/hexautils/sounds/" + sound + ".ogg")) {
            if (stream == null) throw new IOException("Missing sound " + sound);
            var bytes = stream.readAllBytes(); var b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            int p = 0, rate = 0; long samples = 0;
            while (p < bytes.length) {
                if (p + 27 > bytes.length || b.getInt(p) != 0x5367674f) throw new IOException("Invalid Ogg page");
                int n = bytes[p + 26] & 255, body = p + 27 + n;
                if (body > bytes.length) throw new IOException("Invalid segment table");
                int size = 0; for (int i = 0; i < n; i++) size += bytes[p + 27 + i] & 255;
                if (body + size > bytes.length) throw new IOException("Truncated Ogg page");
                long granule = b.getLong(p + 6); if (granule >= 0) samples = Math.max(samples, granule);
                if (size >= 16 && bytes[body] == 1 && bytes[body + 1] == 'v' && bytes[body + 2] == 'o'
                        && bytes[body + 3] == 'r' && bytes[body + 4] == 'b' && bytes[body + 5] == 'i' && bytes[body + 6] == 's') rate = b.getInt(body + 12);
                p = body + size;
            }
            if (rate <= 0 || samples <= 0) throw new IOException("No Vorbis duration");
            return (double) samples / rate;
        } catch (IOException error) { throw new IllegalStateException("Cannot measure effect audio", error); }
    }
}
