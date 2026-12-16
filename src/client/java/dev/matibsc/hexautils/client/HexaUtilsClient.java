package dev.matibsc.hexautils.client;

import net.fabricmc.api.ClientModInitializer;
import dev.matibsc.hexautils.client.entity.GuardianTikiRenderer;
import dev.matibsc.hexautils.client.hud.GuardianTikiHud;
import dev.matibsc.hexautils.registry.ModEntities;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

/** Client entrypoint for future HUDs, rendering and visual effects. */
public final class HexaUtilsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        dev.matibsc.hexautils.client.compat.HexasafioClientCompatibility.initialize();
        dev.matibsc.hexautils.client.fluid.LimboFluidRendering.initialize();
        dev.matibsc.hexautils.client.world.LimboDimensionEffects.initialize();
        dev.matibsc.hexautils.client.particle.LimboAmbientParticles.initialize();
        dev.matibsc.hexautils.client.entity.GrimReaperRendering.initialize();
        dev.matibsc.hexautils.client.effect.LimboEntryClientEffect.initialize();
        dev.matibsc.hexautils.client.resurrection.ResurrectionBlockRendering.initialize();
        dev.matibsc.hexautils.client.resurrection.ResurrectionPanelClient.initialize();
        dev.matibsc.hexautils.client.resurrection.ResurrectionClientEffect.initialize();
        dev.matibsc.hexautils.client.area.AreaWarningClient.initialize();
        dev.matibsc.hexautils.client.effect.EarthquakeClientEffect.initialize();
        EntityRendererRegistry.register(ModEntities.GUARDIAN_TIKI, GuardianTikiRenderer::new);
        EntityRendererRegistry.register(ModEntities.TIKI_WARRIOR, dev.matibsc.hexautils.client.entity.TikiWarriorRenderer::new);
        EntityRendererRegistry.register(ModEntities.IRON_TIKI_WARRIOR, dev.matibsc.hexautils.client.entity.TikiWarriorRenderer::new);
        EntityRendererRegistry.register(ModEntities.LIMBO_TITAN, dev.matibsc.hexautils.client.entity.LimboTitanRenderer::new);
        EntityRendererRegistry.register(ModEntities.GIANT_ANVIL, dev.matibsc.hexautils.client.entity.GiantAnvilRenderer::new);
        EntityRendererRegistry.register(ModEntities.TIKI_KING, dev.matibsc.hexautils.client.entity.TikiKingRenderer::new);
        EntityRendererRegistry.register(ModEntities.LEGACY_TIKI_KING, dev.matibsc.hexautils.client.entity.TikiKingRenderer::new);
        GuardianTikiHud.initialize();
        dev.matibsc.hexautils.client.control.TikiControlScreen.initialize();
        dev.matibsc.hexautils.client.control.TitanControlScreen.initialize();
        dev.matibsc.hexautils.client.control.AdminPanelClient.initialize();
        dev.matibsc.hexautils.client.vfx.TikiVfxRenderer.initialize();
        dev.matibsc.hexautils.client.vfx.TitanVfxRenderer.initialize();
        dev.matibsc.hexautils.client.vfx.TikiKingPulseVfx.initialize();
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                dev.matibsc.hexautils.network.TikiKnockbackPayload.ID, (payload, context) -> {
                    var client = context.client();
                    if (client.player != null && client.world != null
                            && client.world.getRegistryKey().getValue().equals(payload.dimension()))
                        client.player.setVelocity(payload.velocity());
                });
    }
}

