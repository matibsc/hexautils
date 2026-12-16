package dev.matibsc.hexautils.registry;

import net.minecraft.registry.*;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

public final class ModSounds {
    public static final SoundEvent AREA_WARNING = register("area_warning");
    public static final SoundEvent EARTHQUAKE = register("earthquake");
    public static final SoundEvent LIMBO_ENTRY = register("limbo_entry");
    public static final SoundEvent REVIVE_CLICK = register("revive_click");
    public static final SoundEvent REVIVE_SUCCESS = register("revive_success");
    public static final SoundEvent REVIVE_OPEN = register("revive_open");
    public static final SoundEvent REVIVE_ERROR = register("revive_error");
    public static final SoundEvent REVIVE_CLOSE = register("revive_close");
    public static final SoundEvent TITAN_FIREBALL_CHARGE = registerTitan("titan_fireball_charge");
    public static final SoundEvent TITAN_FIREBALL_BREATH = registerTitan("titan_fireball_breath");
    public static final SoundEvent TITAN_IMPACT = registerTitan("titan_impact");
    private static SoundEvent register(String name) {
        var id = Identifier.of("hexautils", name);
        return Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id));
    }
    private static SoundEvent registerTitan(String name) {
        var id = Identifier.of("hexautils", name);
        return Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id, 64));
    }
    public static void initialize() {}
}
