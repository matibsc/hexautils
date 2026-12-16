package dev.matibsc.hexautils.config;

import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;
import java.nio.file.Files;

/** Server defaults. Delays use game ticks (20 ticks = one second). */
public final class TikiEncounterConfig {
    private static TikiEncounterConfig instance = new TikiEncounterConfig();
    public static final double ANVIL_RESIZE_FACTOR = 0.9;
    public int schemaVersion = 5;
    public double anvilScale = 14.4, anvilGravity = 0.16, anvilTerminalSpeed = 3;
    public int anvilReturnDelay = 100;
    public double guardianCrushedScaleY = 0.12;
    public double kingMaxHealth = 900;
    public int kingExplosionDelay = 100;
    public double kingPhase1Threshold = 2d / 3, kingPhase2Threshold = 1d / 3;
    public double kingFleeSpeed = 1.2, kingReturnSpeed = 1.2;
    public double kingFleeRadius = 80;
    public double kingAvoidGuardianRadius = 6;
    public int kingExplosionParticleCount = 64;
    public double kingExplosionRadius = 7;
    public int kingExplosionDuration = 24;
    // Diamond=20 armor, 8 toughness, Protection III x4=12 EPF:
    // 0.52 * D * (0.2 + D/100) = 16 HP. No armor/enchantment bypass or difficulty scaling.
    public double kingExplosionDamage = 46.364200312991905;
    public double kingExplosionKnockback = 2.6, kingExplosionKnockbackUp = 0.28;
    public static TikiEncounterConfig get() { return instance; }
    public static void load() {
        var path = FabricLoader.getInstance().getConfigDir().resolve("hexautils-tiki-encounter.json");
        var gson = new GsonBuilder().setPrettyPrinting().create();
        try {
            boolean migrated=false;
            if (Files.exists(path)) {
                var json=com.google.gson.JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                instance = gson.fromJson(json, TikiEncounterConfig.class);
                if(!json.has("schemaVersion")||instance.schemaVersion<2){
                    if(instance.kingFleeSpeed==1.8)instance.kingFleeSpeed=1.2;
                    if(instance.kingReturnSpeed==2)instance.kingReturnSpeed=1.2;
                    if(instance.kingExplosionRadius==5)instance.kingExplosionRadius=7;
                    instance.schemaVersion=2;migrated=true;
                }
                if (!json.has("schemaVersion") || json.get("schemaVersion").getAsInt() < 3) {
                    if (json.has("kingMaxHealth") && range(instance.kingMaxHealth, 3, 1000000000))
                        instance.kingMaxHealth = Math.min(1000000000, instance.kingMaxHealth * 3);
                    instance.schemaVersion = 3; migrated = true;
                }
                if (!json.has("schemaVersion") || json.get("schemaVersion").getAsInt() < 4) {
                    if (json.has("anvilScale") && range(instance.anvilScale, 4, 24))
                        instance.anvilScale = Math.max(4, instance.anvilScale * ANVIL_RESIZE_FACTOR);
                    instance.schemaVersion = 4; migrated = true;
                }
                if (!json.has("schemaVersion") || json.get("schemaVersion").getAsInt() < 5) {
                    if (instance.kingFleeRadius == 30) instance.kingFleeRadius = 80;
                    instance.schemaVersion = 5; migrated = true;
                }
            }
            if (instance == null) throw new IllegalArgumentException("Empty encounter config");
            instance.validate();
            if (!Files.exists(path)||migrated) Files.writeString(path, gson.toJson(instance) + "\n");
        } catch (Exception error) {
            LoggerFactory.getLogger("hexautils").error("Invalid encounter config {}; using defaults", path, error);
            instance = new TikiEncounterConfig();
        }
    }
    private void validate() {
        if (!range(anvilScale, 4, 24) || !range(anvilGravity, 0.04, 0.5) || !range(anvilTerminalSpeed, 0.5, 6)
                || anvilReturnDelay < 20 || anvilReturnDelay > 1200 || !range(guardianCrushedScaleY, 0.05, 0.3)
                || !range(kingMaxHealth, 3, 1000000000) || kingExplosionDelay < 1 || kingExplosionDelay > 1200
                || !range(kingPhase2Threshold, 0.01, 0.49) || !range(kingPhase1Threshold, kingPhase2Threshold + 0.01, 0.99)
                || !range(kingFleeSpeed, 0.5, 4) || !range(kingReturnSpeed, 0.5, 4) || !range(kingAvoidGuardianRadius, 3, 16)
                || !range(kingFleeRadius,kingAvoidGuardianRadius+2,128)
                || kingExplosionParticleCount < 8 || kingExplosionParticleCount > 128 || !range(kingExplosionRadius, 1, 16)
                || kingExplosionDuration<8||kingExplosionDuration>80||!range(kingExplosionDamage,0,500)
                || !range(kingExplosionKnockback,0,10)||!range(kingExplosionKnockbackUp,0,2))
            throw new IllegalArgumentException("Encounter values out of range");
    }
    private static boolean range(double v, double min, double max) { return Double.isFinite(v) && v >= min && v <= max; }
}
