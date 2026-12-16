package dev.matibsc.hexautils.registry;

import dev.matibsc.hexautils.HexaUtils;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.particle.SimpleParticleType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class ModParticles {
    public static final SimpleParticleType LIMBO_AMBIENT = Registry.register(Registries.PARTICLE_TYPE,
            Identifier.of(HexaUtils.MOD_ID, "limbo_ambient"), FabricParticleTypes.simple());

    private ModParticles() { }

    public static void initialize() { }
}
