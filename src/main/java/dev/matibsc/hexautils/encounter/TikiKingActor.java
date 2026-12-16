package dev.matibsc.hexautils.encounter;

import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import java.util.UUID;

/** The encounter controls a king through its body, shared health and pulse. */
public interface TikiKingActor {
    PathAwareEntity body();
    UUID guardianId();
    void bind(GuardianTikiEntity guardian);
    void syncHealth(double current, double maximum);
    float healthFraction();
    void emitPulse();
    long pulseStart();
    int pulseCount();
    float pulseRadius();
}
