package dev.matibsc.hexautils.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Common/server defaults for newly spawned Reapers; vanilla persists each entity's attributes. */
public final class GrimReaperConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static GrimReaperConfig instance = new GrimReaperConfig();
    public Stats grimReaper = new Stats(80, 12, 0.28, 32, 0.45);
    public Stats smallGrimReaper = new Stats(50, 8, 0.31, 32, 0.3);

    public static GrimReaperConfig get() { return instance; }

    public static void load() {
        var path = FabricLoader.getInstance().getConfigDir().resolve("hexautils-grim-reaper.json");
        try {
            if (Files.exists(path)) {
                var json = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), JsonObject.class);
                if (json == null) throw new IllegalArgumentException("Empty configuration");
                instance = new GrimReaperConfig();
                readStats(json, "grimReaper", instance.grimReaper);
                readStats(json, "smallGrimReaper", instance.smallGrimReaper);
            }
            var defaults = new GrimReaperConfig();
            if (instance.grimReaper == null) instance.grimReaper = defaults.grimReaper;
            if (instance.smallGrimReaper == null) instance.smallGrimReaper = defaults.smallGrimReaper;
            instance.grimReaper.validate(defaults.grimReaper);
            instance.smallGrimReaper.validate(defaults.smallGrimReaper);
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(instance) + "\n", StandardCharsets.UTF_8);
        } catch (Exception error) {
            LoggerFactory.getLogger("hexautils").error("Cannot load Grim Reaper configuration; using defaults", error);
            instance = new GrimReaperConfig();
        }
    }

    private static void readStats(JsonObject root, String name, Stats stats) {
        if (!root.has(name) || root.get(name).isJsonNull()) return;
        var json = root.getAsJsonObject(name);
        if (json.has("maxHealth")) stats.maxHealth = json.get("maxHealth").getAsDouble();
        if (json.has("attackDamage")) stats.attackDamage = json.get("attackDamage").getAsDouble();
        if (json.has("movementSpeed")) stats.movementSpeed = json.get("movementSpeed").getAsDouble();
        if (json.has("followRange")) stats.followRange = json.get("followRange").getAsDouble();
        if (json.has("knockbackResistance")) stats.knockbackResistance = json.get("knockbackResistance").getAsDouble();
    }

    public static final class Stats {
        public double maxHealth;
        public double attackDamage;
        public double movementSpeed;
        public double followRange;
        public double knockbackResistance;

        private Stats(double health, double damage, double speed, double range, double resistance) {
            maxHealth = health; attackDamage = damage; movementSpeed = speed;
            followRange = range; knockbackResistance = resistance;
        }

        private void validate(Stats defaults) {
            maxHealth = safe(maxHealth, 1, 1024, defaults.maxHealth);
            attackDamage = safe(attackDamage, 0, 2048, defaults.attackDamage);
            movementSpeed = safe(movementSpeed, 0.01, 1, defaults.movementSpeed);
            followRange = safe(followRange, 4, 128, defaults.followRange);
            knockbackResistance = safe(knockbackResistance, 0, 1, defaults.knockbackResistance);
        }

        private static double safe(double value, double min, double max, double fallback) {
            return Double.isFinite(value) ? Math.clamp(value, min, max) : fallback;
        }
    }
}
