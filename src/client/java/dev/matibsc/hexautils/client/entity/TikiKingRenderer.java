package dev.matibsc.hexautils.client.entity;

import dev.matibsc.hexautils.entity.TikiKingEntity;
import net.minecraft.client.render.entity.EntityRendererFactory;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class TikiKingRenderer extends GeoEntityRenderer<TikiKingEntity> {
    public TikiKingRenderer(EntityRendererFactory.Context context) {
        super(context, new TikiKingModel());
        shadowRadius = 0.65f;
    }
}
