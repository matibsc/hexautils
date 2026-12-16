package dev.matibsc.hexautils.config;

import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;
import java.nio.file.Files;

/** Independent from the Guardian Tiki configuration. Server owns bypass; client owns visuals. */
public final class AreaEffectsConfig {
    private static AreaEffectsConfig instance = new AreaEffectsConfig();
    public boolean operatorAreaBypass = false;
    public double warningFadeSeconds = 0.3;
    public double warningVolume = 1;
    public double earthquakeVolume = 1;
    public double earthquakeRampSoft = 1.5;
    public double earthquakeFullIntensityAt = 3;
    public double earthquakeFadeOut = 2;
    public double cameraTranslationStrength = 0.055;
    public double cameraRotationStrength = 0.75;
    public double cameraShakeFrequency = 8;
    public static AreaEffectsConfig get() { return instance; }
    public static void load() {
        var gson = new GsonBuilder().setPrettyPrinting().create();
        var path = FabricLoader.getInstance().getConfigDir().resolve("hexautils-area-effects.json");
        try {
            if (Files.exists(path)) {
                var read = gson.fromJson(Files.readString(path), AreaEffectsConfig.class);
                if (read == null) throw new IllegalArgumentException("Empty configuration");
                instance = read;
            }
            instance.warningFadeSeconds = safe(instance.warningFadeSeconds, 0.05, 2, 0.3);
            instance.warningVolume = safe(instance.warningVolume, 0, 1, 1);
            instance.earthquakeVolume = safe(instance.earthquakeVolume, 0, 1, 1);
            instance.earthquakeRampSoft = safe(instance.earthquakeRampSoft, 0.1, 2.5, 1.5);
            instance.earthquakeFullIntensityAt = safe(instance.earthquakeFullIntensityAt, instance.earthquakeRampSoft + 0.1, 5, 3);
            instance.earthquakeFadeOut = safe(instance.earthquakeFadeOut, 0.1, 3, 2);
            instance.cameraTranslationStrength = safe(instance.cameraTranslationStrength, 0, 0.25, 0.055);
            instance.cameraRotationStrength = safe(instance.cameraRotationStrength, 0, 3, 0.75);
            instance.cameraShakeFrequency = safe(instance.cameraShakeFrequency, 0.5, 20, 8);
            Files.createDirectories(path.getParent());
            Files.writeString(path, gson.toJson(instance) + "\n");
        } catch (Exception error) {
            LoggerFactory.getLogger("hexautils").error("Cannot load area/effect configuration; using defaults", error);
            instance = new AreaEffectsConfig();
        }
    }
    private static double safe(double value, double min, double max, double fallback) {
        return Double.isFinite(value) ? Math.clamp(value, min, max) : fallback;
    }
}
