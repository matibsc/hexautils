package dev.matibsc.hexautils.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.matibsc.hexautils.entity.TikiSettings;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Server defaults for new bosses; HUD/VFX settings are local to each client. */
public final class GuardianTikiConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static GuardianTikiConfig instance = new GuardianTikiConfig();
    public static final double HEALTH_SCALE = 0.5;
    public int schemaVersion = 8;
    public double maxHealth = 200 * HEALTH_SCALE;
    public double effectiveMaxHealth = 500000 * HEALTH_SCALE;
    public double incomingDamageMultiplier = 1;
    public double movementSpeed = 0.375;
    public double followRange = 32;
    public double defendingDodgeStrength = 0.35;
    public int defendingDodgeCooldown = 20;
    public int attackCooldown = 50;
    public double spinDamage = 35;
    public double spinSpeed = 1;
    public double spinRadius = 5;
    public double spinKnockback = 2;
    public double spinKnockbackUp = 0.22;
    public double dashMinimumDistance = 10;
    public double dashSpeed = 1.5;
    public int dashDuration = 400;
    public double dashDamageMultiplier = 1;
    public double dashKnockback = 9.1;
    public int vfxDensity = 10;
    public double spinVfxIntensity = 1;
    public double vfxRenderDistance = 64;
    public double bossbarScale = 0.28;
    public int bossbarPositionX = 8;
    public int bossbarPositionY = 8;
    public double bossbarSmoothing = 0.15;
    public double bossbarRange = 50;
    public int entityTrackingRange = 50;

    private GuardianTikiConfig() {}
    public static GuardianTikiConfig get() { return instance; }

    public static void load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("hexautils-guardian-tiki.json");
        try {
            boolean migrate = false;
            if (Files.exists(path)) {
                JsonObject json = GSON.fromJson(Files.readString(path), JsonObject.class);
                if (json == null) throw new IllegalArgumentException("Empty configuration");
                instance = GSON.fromJson(json, GuardianTikiConfig.class);
                // The first shipped configuration used different attack names and a 0.25 speed.
                if (!json.has("schemaVersion")) {
                    migrate = true;
                    if (json.has("movementSpeed")) instance.movementSpeed *= 1.5;
                    if (json.has("attackDamage")) instance.spinDamage = json.get("attackDamage").getAsDouble();
                    if (json.has("spinPlaybackSpeed")) instance.spinSpeed = json.get("spinPlaybackSpeed").getAsDouble();
                }
                if (!json.has("schemaVersion") || json.get("schemaVersion").getAsInt() < 3) {
                    migrate = true;
                    if (instance.spinSpeed == 2) instance.spinSpeed = 1;
                    if (instance.bossbarRange == 32) instance.bossbarRange = 50;
                    if (instance.vfxDensity == 6) instance.vfxDensity = 10;
                    instance.schemaVersion = 3;
                }
                if (!json.has("entityTrackingRange")) instance.entityTrackingRange = (int) Math.max(50, Math.ceil(instance.bossbarRange));
                if (!json.has("schemaVersion") || json.get("schemaVersion").getAsInt() < 4) {
                    migrate = true;
                    if (instance.dashMinimumDistance == 10 || instance.dashMinimumDistance == 20) instance.dashMinimumDistance = 15;
                    instance.schemaVersion = 4;
                }
                if (!json.has("schemaVersion") || json.get("schemaVersion").getAsInt() < 5) {
                    migrate = true;
                    if (instance.dashMinimumDistance == 15 || instance.dashMinimumDistance == 20) instance.dashMinimumDistance = 10;
                    instance.schemaVersion = 5;
                }
                if (!json.has("schemaVersion") || json.get("schemaVersion").getAsInt() < 6) {
                    migrate = true;
                    // The panel's former Range field now means minimum distance; preserve customized values.
                    if (json.has("dashRange") && json.get("dashRange").getAsDouble() != 30)
                        instance.dashMinimumDistance = json.get("dashRange").getAsDouble();
                    instance.schemaVersion = 6;
                }
                if (!json.has("schemaVersion") || json.get("schemaVersion").getAsInt() < 7) {
                    migrate = true;
                    // Existing configured pools are halved once; missing values already use the new defaults.
                    if (json.has("maxHealth")) instance.maxHealth = Math.max(1, instance.maxHealth * HEALTH_SCALE);
                    if (json.has("effectiveMaxHealth")) instance.effectiveMaxHealth = Math.max(1, instance.effectiveMaxHealth * HEALTH_SCALE);
                    instance.schemaVersion = 7;
                }
                if (!json.has("schemaVersion") || json.get("schemaVersion").getAsInt() < 8) {
                    migrate = true;
                    if (instance.spinKnockback == 1.8) instance.spinKnockback = 2;
                    if (instance.spinKnockbackUp == 0.55) instance.spinKnockbackUp = 0.22;
                    if (instance.dashKnockback == 1.8) instance.dashKnockback = 9.1;
                    instance.schemaVersion = 8;
                }
                instance.validate();
            } else migrate = true;
            if (migrate) {
                Files.createDirectories(path.getParent());
                Files.writeString(path, GSON.toJson(instance) + "\n", StandardCharsets.UTF_8);
            }
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger("hexautils").error("Cannot load {}; using Guardian Tiki defaults", path, e);
            instance = new GuardianTikiConfig();
        }
    }

    private static boolean range(double v, double min, double max) { return TikiSettings.between(v, min, max); }
    private void validate() {
        if (!range(maxHealth, 1, 1024) || !range(effectiveMaxHealth, 1, 1000000000)
                || !range(incomingDamageMultiplier, 0.0001, 100) || !range(movementSpeed, 0.01, 2)
                || !range(followRange, 1, 128) || !range(defendingDodgeStrength, 0, 1.5)
                || defendingDodgeCooldown < 10 || defendingDodgeCooldown > 200
                || attackCooldown < 1 || attackCooldown > 12000
                || !range(spinDamage, 0, 200) || !range(spinSpeed, 0.25, 8) || !range(spinRadius, 2, 16)
                || !range(spinKnockback, 0, 4) || !range(spinKnockbackUp, 0, 1.5)
                || !range(dashMinimumDistance, 1, 128)
                || !range(dashSpeed, 0.1, 4) || dashDuration < 50 || dashDuration > 3000
                || !range(dashDamageMultiplier, 0, 5) || !range(dashKnockback, 0, 16)
                || vfxDensity < 1 || vfxDensity > 16 || !range(spinVfxIntensity, 0.1, 2) || !range(vfxRenderDistance, 8, 128)
                || !range(bossbarScale, 0.05, 2) || !range(bossbarSmoothing, 0.001, 1)
                || !range(bossbarRange, 1, 128) || !range(entityTrackingRange, bossbarRange, 256)
                || bossbarPositionX < 0 || bossbarPositionY < 0) {
            throw new IllegalArgumentException("Guardian Tiki configuration values out of range");
        }
    }
}
