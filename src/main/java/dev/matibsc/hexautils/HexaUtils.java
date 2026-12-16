package dev.matibsc.hexautils;

import net.fabricmc.api.ModInitializer;
import dev.matibsc.hexautils.config.GuardianTikiConfig;
import dev.matibsc.hexautils.registry.ModEntities;
import dev.matibsc.hexautils.registry.ModItems;

/** Common entrypoint. Keep client-only classes in the client source set. */
public final class HexaUtils implements ModInitializer {
    public static final String MOD_ID = "hexautils";

    @Override
    public void onInitialize() {
        dev.matibsc.hexautils.compat.HexasafioBlocks.initialize();
        GuardianTikiConfig.load();
        dev.matibsc.hexautils.config.GrimReaperConfig.load();
        dev.matibsc.hexautils.config.AreaEffectsConfig.load();
        dev.matibsc.hexautils.config.TikiEncounterConfig.load();
        dev.matibsc.hexautils.registry.ModBlocks.initialize();
        dev.matibsc.hexautils.registry.ModFluids.initialize();
        dev.matibsc.hexautils.registry.ModParticles.initialize();
        dev.matibsc.hexautils.world.limbo.LimboWorldgen.initialize();
        ModEntities.initialize();
        dev.matibsc.hexautils.resurrection.ResurrectionBlocks.initialize();
        ModItems.initialize();
        dev.matibsc.hexautils.registry.ModSounds.initialize();
        dev.matibsc.hexautils.area.AreaSelectionManager.initialize();
        dev.matibsc.hexautils.area.AreaCommands.initialize();
        dev.matibsc.hexautils.command.DimensionTeleportCommands.initialize();
        dev.matibsc.hexautils.area.AreaWarningManager.initialize();
        dev.matibsc.hexautils.effect.EarthquakeManager.initialize();
        dev.matibsc.hexautils.effect.LimboWaterExposureManager.initialize();
        dev.matibsc.hexautils.network.LimboEntryNetwork.initialize();
        dev.matibsc.hexautils.limbo.LimboRtpCommands.initialize();
        dev.matibsc.hexautils.limbo.LimboTeleportManager.initialize();
        dev.matibsc.hexautils.limbo.LimboChangesCommands.initialize();
        dev.matibsc.hexautils.limbo.LimboNightmareManager.initialize();
        dev.matibsc.hexautils.network.TikiControlNetwork.initialize();
        dev.matibsc.hexautils.network.TitanControlNetwork.initialize();
        dev.matibsc.hexautils.network.AdminPanelNetwork.initialize();
        dev.matibsc.hexautils.network.TikiKnockbackNetwork.initialize();
        dev.matibsc.hexautils.encounter.TikiEncounterManager.initialize();
        dev.matibsc.hexautils.encounter.TikiPulseManager.initialize();
        dev.matibsc.hexautils.resurrection.SoulCommands.initialize();
        dev.matibsc.hexautils.resurrection.ResurrectionManager.initialize();
        dev.matibsc.hexautils.network.ResurrectionNetworking.initialize();
        dev.matibsc.hexautils.resurrection.FogataDevCommands.initialize();
    }
}

