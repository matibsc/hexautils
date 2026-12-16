package dev.matibsc.hexautils.client.entity;

import dev.matibsc.hexautils.entity.GrimReaperEntity;
import dev.matibsc.hexautils.entity.SmallGrimReaperEntity;
import dev.matibsc.hexautils.registry.ModEntities;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class GrimReaperRendering {
    private GrimReaperRendering() {}

    public static void initialize() {
        EntityRendererRegistry.register(ModEntities.GRIM_REAPER,
                context -> new GrimReaperRenderer<GrimReaperEntity>(context, "grim_reaper", GrimReaperEntity.MODEL_SCALE, 0.65f));
        EntityRendererRegistry.register(ModEntities.SMALL_GRIM_REAPER,
                context -> new GrimReaperRenderer<SmallGrimReaperEntity>(context, "small_grim_reaper", SmallGrimReaperEntity.MODEL_SCALE, 0.4f));
    }
}
