package dev.matibsc.hexautils.client.entity;

import dev.matibsc.hexautils.entity.TikiWarriorEntity;
import net.minecraft.client.render.entity.EntityRendererFactory;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class TikiWarriorRenderer extends GeoEntityRenderer<TikiWarriorEntity> {
    public TikiWarriorRenderer(EntityRendererFactory.Context context) {
        super(context, new TikiWarriorModel());
        shadowRadius = 0.45f;
    }
}
