package dev.matibsc.hexautils.client.entity;

import dev.matibsc.hexautils.entity.GrimReaperEntity;
import net.minecraft.client.render.entity.EntityRendererFactory;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class GrimReaperRenderer<T extends GrimReaperEntity> extends GeoEntityRenderer<T> {
    public GrimReaperRenderer(EntityRendererFactory.Context context, String variant, float scale, float shadow) {
        super(context, new GrimReaperModel<T>(variant));
        withScale(scale);
        shadowRadius = shadow;
    }
}
